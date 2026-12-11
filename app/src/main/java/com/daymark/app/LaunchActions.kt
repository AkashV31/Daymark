package com.daymark.app

import android.content.Context
import android.content.Intent

/**
 * Ways into Daymark from outside the app: launcher shortcuts, the Quick Settings tile, the
 * home-screen widget and the daily brief notifications. Each action gets its own Intent action
 * string so their PendingIntents never overwrite each other.
 */
object LaunchActions {
    const val EXTRA_ACTION = "com.daymark.app.extra.LAUNCH_ACTION"

    const val QUICK_CAPTURE = "QUICK_CAPTURE"
    const val NEW_TASK = "NEW_TASK"
    const val FOCUS = "FOCUS"
    const val TODAY = "TODAY"
    const val TASKS = "TASKS"

    private val known = setOf(QUICK_CAPTURE, NEW_TASK, FOCUS, TODAY, TASKS)

    fun intent(context: Context, action: String): Intent =
        Intent(context, MainActivity::class.java)
            .setAction("com.daymark.app.action.$action")
            .putExtra(EXTRA_ACTION, action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** Reads (and consumes) the launch action from an incoming intent; unknown values are ignored. */
    fun consume(intent: Intent?): String? {
        val action = intent?.getStringExtra(EXTRA_ACTION) ?: return null
        intent.removeExtra(EXTRA_ACTION)
        return action.takeIf { it in known }
    }
}
