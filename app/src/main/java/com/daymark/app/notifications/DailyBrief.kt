package com.daymark.app.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.daymark.app.LaunchActions
import com.daymark.app.R
import com.daymark.app.data.DaymarkDatabase
import com.daymark.app.data.EngagementPreferencesStore
import com.daymark.app.domain.DailyBriefComposer
import com.daymark.app.domain.TodaySnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * The optional morning brief and evening "plan tomorrow" nudge. Both are off by default,
 * use a quiet (low-importance, silent) channel and fire at most once a day each.
 * They use exact alarms when Daymark already has that access for reminders, inexact ones otherwise.
 */
object DailyBriefScheduler {
    const val ACTION_MORNING = "com.daymark.app.action.MORNING_BRIEF"
    const val ACTION_EVENING = "com.daymark.app.action.EVENING_PLAN"
    const val CHANNEL_ID = "daymark_daily_brief"
    private const val NOTIFICATION_MORNING = 760_001
    private const val NOTIFICATION_EVENING = 760_002

    /** Sets or cancels both alarms to match the user's choices. Safe to call often. */
    fun sync(context: Context) {
        val prefs = EngagementPreferencesStore.snapshot(context)
        schedule(context, ACTION_MORNING, prefs.morningBriefEnabled, prefs.morningBriefMinute)
        schedule(context, ACTION_EVENING, prefs.eveningPlanEnabled, prefs.eveningPlanMinute)
    }

    internal fun nextTrigger(now: LocalDateTime, minuteOfDay: Int, zone: ZoneId): Long {
        val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
        var candidate = now.toLocalDate().atTime(time)
        if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
        return candidate.atZone(zone).toInstant().toEpochMilli()
    }

    private fun schedule(context: Context, action: String, enabled: Boolean, minuteOfDay: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            Intent(context, DailyBriefReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (!enabled) {
            alarmManager.cancel(pending)
            return
        }
        val zone = ZoneId.systemDefault()
        val at = nextTrigger(LocalDateTime.now(zone), minuteOfDay, zone)
        // Reuse the exact-alarm access reminders already have, so 8:00 means 8:00; otherwise
        // fall back to an inexact alarm (Android may deliver it up to an hour late).
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (exact) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.daily_brief_channel), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.daily_brief_channel_description)
                setShowBadge(false)
            }
        )
    }

    internal suspend fun post(context: Context, action: String) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val database = DaymarkDatabase.getInstance(context)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val tasks = database.taskDao().getAll()
        val events = database.eventDao().getActive()
        val deadlines = database.deadlineDao().getActive()
        val name = database.preferenceDao().get()?.displayName.orEmpty()
        val todaySnapshot = TodaySnapshot.compute(tasks, events, deadlines, today, zone)
        val morning = action == ACTION_MORNING
        val brief = if (morning) {
            DailyBriefComposer.morning(todaySnapshot, name)
        } else {
            DailyBriefComposer.evening(todaySnapshot, TodaySnapshot.compute(tasks, events, deadlines, today.plusDays(1), zone))
        }
        ensureChannel(context)
        val launch = LaunchActions.intent(context, if (morning) LaunchActions.TODAY else LaunchActions.TASKS)
        val contentIntent = PendingIntent.getActivity(
            context, action.hashCode(), launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_daymark)
            .setContentTitle(brief.title)
            .setContentText(brief.body.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(brief.body))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(if (morning) NOTIFICATION_MORNING else NOTIFICATION_EVENING, notification)
        }
    }
}

class DailyBriefReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != DailyBriefScheduler.ACTION_MORNING && action != DailyBriefScheduler.ACTION_EVENING) return
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val prefs = EngagementPreferencesStore.snapshot(appContext)
                val stillOn = if (action == DailyBriefScheduler.ACTION_MORNING) prefs.morningBriefEnabled else prefs.eveningPlanEnabled
                if (stillOn) DailyBriefScheduler.post(appContext, action)
            } catch (error: Exception) {
                Log.e("DailyBrief", "Could not post the daily brief.", error)
            } finally {
                // Alarms are one-shot: line up tomorrow's.
                runCatching { DailyBriefScheduler.sync(appContext) }
                pending.finish()
            }
        }
    }
}
