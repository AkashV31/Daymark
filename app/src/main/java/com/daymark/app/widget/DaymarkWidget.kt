package com.daymark.app.widget

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.daymark.app.DaymarkApplication
import com.daymark.app.LaunchActions
import com.daymark.app.R
import com.daymark.app.data.DaymarkDatabase
import com.daymark.app.data.DaymarkRepository
import com.daymark.app.domain.TodaySnapshot
import com.daymark.app.notifications.ReminderScheduler
import com.daymark.app.ui.formatTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Home-screen widget: today's open tasks (tap the circle to complete), the next event and a + button. */
class DaymarkWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = WidgetData.load(context)
        // Glance keeps a widget session alive between updates, so read live data inside the
        // composition: any change to tasks, events or deadlines redraws the widget.
        val live = WidgetData.observe(context)
        provideContent {
            val data by live.collectAsState(initial)
            WidgetContent(context, data)
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Redraws every placed widget; cheap no-op when none are placed. */
        fun requestUpdate(context: Context) {
            val appContext = context.applicationContext
            scope.launch {
                runCatching { DaymarkWidget().updateAll(appContext) }
                    .onFailure { Log.w("DaymarkWidget", "Widget update failed", it) }
            }
        }
    }
}

class DaymarkWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DaymarkWidget()
}

/** Completes a task straight from the widget, then reschedules reminders (which also refreshes the widget). */
class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val taskId = parameters[TASK_ID] ?: return
        val app = context.applicationContext as DaymarkApplication
        app.repository.completeTask(taskId)
        val scheduler = ReminderScheduler(app)
        scheduler.cancelPosted(DaymarkRepository.OWNER_TASK, taskId)
        scheduler.rescheduleAll()
        DaymarkWidget().updateAll(app)
    }

    companion object {
        val TASK_ID = ActionParameters.Key<String>("taskId")
    }
}

internal data class WidgetTask(val id: String, val title: String, val time: String?)

internal data class WidgetData(
    val dateLabel: String,
    val tasks: List<WidgetTask>,
    val done: Int,
    val total: Int,
    val dayComplete: Boolean,
    val nextEvent: String?
) {
    companion object {
        suspend fun load(context: Context): WidgetData {
            val database = DaymarkDatabase.getInstance(context)
            return build(
                database.taskDao().getAll(),
                database.eventDao().getActive(),
                database.deadlineDao().getActive(),
                database.preferenceDao().get()?.use24HourClock ?: false
            )
        }

        fun observe(context: Context): Flow<WidgetData> {
            val database = DaymarkDatabase.getInstance(context)
            return combine(
                database.taskDao().observeActive(),
                database.eventDao().observeActive(),
                database.deadlineDao().observeActive(),
                database.preferenceDao().observe()
            ) { tasks, events, deadlines, prefs -> build(tasks, events, deadlines, prefs?.use24HourClock ?: false) }
        }

        private fun build(
            tasks: List<com.daymark.app.data.TaskEntity>,
            events: List<com.daymark.app.data.EventEntity>,
            deadlines: List<com.daymark.app.data.DeadlineEntity>,
            use24: Boolean
        ): WidgetData {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val snapshot = TodaySnapshot.compute(tasks, events, deadlines, today, zone)
            val nowMinute = java.time.LocalTime.now(zone).let { it.hour * 60 + it.minute }
            val next = snapshot.eventsToday.firstOrNull { it.isAllDay || (it.startMinuteOfDay ?: 0) >= nowMinute }
            return WidgetData(
                dateLabel = today.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())),
                tasks = snapshot.openToday.map { WidgetTask(it.id, it.title, it.dueMinuteOfDay?.let { m -> formatTime(m, use24) }) },
                done = snapshot.completedToday.size.coerceAtMost(snapshot.total),
                total = snapshot.total,
                dayComplete = snapshot.dayComplete,
                nextEvent = next?.let { event ->
                    val time = if (event.isAllDay) "All day" else formatTime(event.startMinuteOfDay, use24)
                    "$time · ${event.title}"
                }
            )
        }
    }
}

private object WidgetColors {
    val background = ColorProvider(day = Color(0xFFF7F2E8), night = Color(0xFF1D1C22))
    val ink = ColorProvider(day = Color(0xFF2E3250), night = Color(0xFFF3EEE4))
    val muted = ColorProvider(day = Color(0xFF7A7568), night = Color(0xFFA29EAA))
    val accent = ColorProvider(day = Color(0xFFE8845A), night = Color(0xFFF2B65A))
    val onAccent = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF1D1C22))
}

@Composable
private fun WidgetContent(context: Context, data: WidgetData) {
    val openToday = actionStartActivity(LaunchActions.intent(context, LaunchActions.TODAY))
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WidgetColors.background)
            .cornerRadius(22.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .clickable(openToday)
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = context.getString(R.string.widget_title),
                    style = TextStyle(color = WidgetColors.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                val progress = if (data.total == 0) data.dateLabel else "${data.dateLabel} · ${data.done} of ${data.total} done"
                Text(text = progress, style = TextStyle(color = WidgetColors.muted, fontSize = 12.sp), maxLines = 1)
            }
            Box(
                modifier = GlanceModifier
                    .size(34.dp)
                    .background(WidgetColors.accent)
                    .cornerRadius(17.dp)
                    .clickable(actionStartActivity(LaunchActions.intent(context, LaunchActions.QUICK_CAPTURE))),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_add),
                    contentDescription = context.getString(R.string.widget_add),
                    colorFilter = ColorFilter.tint(WidgetColors.onAccent),
                    modifier = GlanceModifier.size(20.dp)
                )
            }
        }
        Spacer(GlanceModifier.height(8.dp))
        when {
            data.dayComplete -> Message("✓  Day complete. Nicely done.", WidgetColors.accent)
            data.tasks.isEmpty() -> Message("Your day is clear. Tap + to add something.", WidgetColors.muted)
            else -> LazyColumn(modifier = GlanceModifier.defaultWeight().fillMaxWidth()) {
                items(data.tasks, itemId = { it.id.hashCode().toLong() }) { task -> TaskLine(context, task) }
            }
        }
        data.nextEvent?.let {
            Spacer(GlanceModifier.height(6.dp))
            Text(text = "Next: $it", style = TextStyle(color = WidgetColors.muted, fontSize = 12.sp), maxLines = 1)
        }
    }
}

@Composable
private fun Message(text: String, color: androidx.glance.unit.ColorProvider) {
    Text(text = text, style = TextStyle(color = color, fontSize = 13.sp), maxLines = 2)
}

@Composable
private fun TaskLine(context: Context, task: WidgetTask) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier
                .size(32.dp)
                .cornerRadius(16.dp)
                .clickable(actionRunCallback<CompleteTaskAction>(actionParametersOf(CompleteTaskAction.TASK_ID to task.id))),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_circle),
                contentDescription = context.getString(R.string.widget_complete, task.title),
                colorFilter = ColorFilter.tint(WidgetColors.accent),
                modifier = GlanceModifier.size(20.dp)
            )
        }
        Spacer(GlanceModifier.width(6.dp))
        Text(
            text = task.title,
            style = TextStyle(color = WidgetColors.ink, fontSize = 14.sp),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight()
        )
        task.time?.let {
            Text(text = it, style = TextStyle(color = WidgetColors.muted, fontSize = 12.sp), maxLines = 1)
        }
    }
}
