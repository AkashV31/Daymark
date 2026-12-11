package com.daymark.app

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import androidx.core.content.ContextCompat
import com.daymark.app.data.AiIntegrationConfigStore
import com.daymark.app.notifications.McpBridgeService
import com.daymark.app.notifications.ReminderReceiver
import kotlinx.coroutines.flow.MutableStateFlow
import com.daymark.app.ui.DaymarkApp
import com.daymark.app.ui.DaymarkViewModel

class MainActivity : ComponentActivity() {
    private val notificationTarget = MutableStateFlow<Pair<String, String>?>(null)
    private val launchAction = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.daymark.app.ui.DisplayRefresh.preferHighestRate(window)
        applyNotificationTarget(intent)
        launchAction.value = LaunchActions.consume(intent)
        val app = application as DaymarkApplication
        val viewModel = ViewModelProvider(this, DaymarkViewModel.Factory(app, app.repository))[DaymarkViewModel::class.java]
        // Hold the splash until saved preferences (theme, accent) are loaded so the first frame
        // isn't the default theme. Capped so a slow or failing database can't block launch.
        val splashDeadline = SystemClock.uptimeMillis() + MAX_SPLASH_HOLD_MILLIS
        splash.setKeepOnScreenCondition {
            !viewModel.preferencesLoaded.value && SystemClock.uptimeMillis() < splashDeadline
        }
        setContent {
            DaymarkApp(viewModel = viewModel, notificationTarget = notificationTarget, launchAction = launchAction)
        }
    }

    override fun onStart() {
        super.onStart()
        // The MCP bridge never starts on boot, so after a reboot the "enabled" switch would show on
        // while no server runs. Resume it whenever the user opens Daymark (a foreground start is
        // allowed here, unlike from the background).
        if (AiIntegrationConfigStore.snapshot(this).mcpEnabled) {
            runCatching {
                ContextCompat.startForegroundService(this, Intent(this, McpBridgeService::class.java))
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyNotificationTarget(intent)
        LaunchActions.consume(intent)?.let { launchAction.value = it }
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
