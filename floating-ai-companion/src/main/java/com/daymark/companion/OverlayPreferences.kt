package com.daymark.companion

import android.content.Context

/** How the companion sits on screen while its chat window is closed. */
enum class IdleStyle { BUBBLE, EDGE }

enum class EdgeSide { LEFT, RIGHT }

data class OverlaySettings(
    val idleStyle: IdleStyle = IdleStyle.BUBBLE,
    val side: EdgeSide = EdgeSide.RIGHT,
    /** Vertical position of the bubble/handle centre as a fraction of screen height. */
    val verticalFraction: Float = 0.35f,
    /** When true, starting the companion shows the bubble/edge instead of the chat window. */
    val startMinimized: Boolean = false
)

object OverlayPreferences {
    private const val PREFS = "daymark_companion_overlay"
    private const val KEY_STYLE = "idle_style"
    private const val KEY_SIDE = "edge_side"
    private const val KEY_FRACTION = "vertical_fraction"
    private const val KEY_START_MINIMIZED = "start_minimized"

    fun read(context: Context): OverlaySettings {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return OverlaySettings(
            idleStyle = runCatching { IdleStyle.valueOf(prefs.getString(KEY_STYLE, null).orEmpty()) }
                .getOrDefault(IdleStyle.BUBBLE),
            side = runCatching { EdgeSide.valueOf(prefs.getString(KEY_SIDE, null).orEmpty()) }
                .getOrDefault(EdgeSide.RIGHT),
            verticalFraction = prefs.getFloat(KEY_FRACTION, 0.35f).coerceIn(0f, 1f),
            startMinimized = prefs.getBoolean(KEY_START_MINIMIZED, false)
        )
    }

    fun write(context: Context, settings: OverlaySettings) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_STYLE, settings.idleStyle.name)
            .putString(KEY_SIDE, settings.side.name)
            .putFloat(KEY_FRACTION, settings.verticalFraction.coerceIn(0f, 1f))
            .putBoolean(KEY_START_MINIMIZED, settings.startMinimized)
            .apply()
    }

    fun update(context: Context, transform: (OverlaySettings) -> OverlaySettings): OverlaySettings =
        transform(read(context)).also { write(context, it) }
}
