package com.daymark.app

import android.app.Application
import android.util.Log
import com.daymark.app.ai.tools.DaymarkToolRegistry
import com.daymark.app.data.DaymarkDatabase
import com.daymark.app.data.DaymarkRepository
import com.daymark.app.notifications.NotificationChannels
import com.daymark.app.notifications.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DaymarkApplication : Application() {
    val database: DaymarkDatabase by lazy { DaymarkDatabase.getInstance(this) }
    val repository: DaymarkRepository by lazy { DaymarkRepository(database) }

    /** Single shared instance: confirmations, undo, and duplicate suppression depend on it. */
    val toolRegistry: DaymarkToolRegistry by lazy { DaymarkToolRegistry(this) }

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensureBaseChannel(this)
        com.daymark.app.notifications.DailyBriefScheduler.ensureChannel(this)
        LauncherShortcuts.publish(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                repository.initializeDefaults()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not initialize Daymark defaults.", error)
            }
            try {
                ReminderScheduler(this@DaymarkApplication).rescheduleAll()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not restore scheduled reminders.", error)
            }
        }
    }

    private companion object {
        const val TAG = "DaymarkApplication"
    }
}
