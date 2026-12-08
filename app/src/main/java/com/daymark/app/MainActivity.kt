package com.daymark.app

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.daymark.app.notifications.ReminderReceiver
import kotlinx.coroutines.flow.MutableStateFlow
import com.daymark.app.ui.DaymarkApp
import com.daymark.app.ui.DaymarkViewModel

class MainActivity : ComponentActivity() {
    private val notificationTarget = MutableStateFlow<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyNotificationTarget(intent)
        val app = application as DaymarkApplication
        val viewModel = ViewModelProvider(this, DaymarkViewModel.Factory(app, app.repository))[DaymarkViewModel::class.java]
        // Hold the splash until saved preferences (theme, accent) are loaded so the first frame
        // isn't the default theme. Capped so a slow or failing database can't block launch.
        val splashDeadline = SystemClock.uptimeMillis() + MAX_SPLASH_HOLD_MILLIS
        splash.setKeepOnScreenCondition {
            !viewModel.preferencesLoaded.value && SystemClock.uptimeMillis() < splashDeadline
        }
        setContent {
            DaymarkApp(viewModel = viewModel, notificationTarget = notificationTarget)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyNotificationTarget(intent)
    }

    private fun applyNotificationTarget(intent: Intent?) {
        val type = intent?.getStringExtra(ReminderReceiver.EXTRA_OWNER_TYPE) ?: return
        val id = intent.getStringExtra(ReminderReceiver.EXTRA_OWNER_ID) ?: return
        intent.removeExtra(ReminderReceiver.EXTRA_OWNER_TYPE)
        intent.removeExtra(ReminderReceiver.EXTRA_OWNER_ID)
        notificationTarget.value = type to id
    }

    private companion object {
        const val MAX_SPLASH_HOLD_MILLIS = 1_500L
    }
}
