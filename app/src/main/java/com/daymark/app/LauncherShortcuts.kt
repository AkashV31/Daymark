package com.daymark.app

import android.content.Context
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * Long-press launcher shortcuts. Published dynamically (not from XML) so they work for both
 * the release and the `.debug` application id.
 */
object LauncherShortcuts {
    fun publish(context: Context) {
        val shortcuts = listOf(
            shortcut(context, "quick_capture", R.string.shortcut_quick_capture, R.drawable.ic_shortcut_capture, LaunchActions.QUICK_CAPTURE, 0),
            shortcut(context, "new_task", R.string.shortcut_new_task, R.drawable.ic_shortcut_task, LaunchActions.NEW_TASK, 1),
            shortcut(context, "focus", R.string.shortcut_focus, R.drawable.ic_shortcut_focus, LaunchActions.FOCUS, 2)
        )
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts) }
    }

    private fun shortcut(context: Context, id: String, label: Int, icon: Int, action: String, rank: Int) =
        ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(context.getString(label))
            .setIcon(IconCompat.createWithResource(context, icon))
            .setIntent(LaunchActions.intent(context, action))
            .setRank(rank)
            .build()
}
