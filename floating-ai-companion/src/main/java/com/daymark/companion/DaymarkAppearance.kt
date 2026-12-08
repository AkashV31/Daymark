package com.daymark.companion

import android.content.Context
import org.json.JSONObject

/**
 * Daymark's resolved look (mode, both palettes, fonts, corner sizes) as shared over the bridge's
 * `daymark/appearance` call. Cached so the companion opens in the right colors without waiting on
 * Daymark, then refreshed in the background.
 */
internal data class DaymarkAppearance(
    val mode: String,
    val headingFont: String,
    val bodyFont: String,
    val cardRadiusDp: Int,
    val controlRadiusDp: Int,
    val light: Roles,
    val dark: Roles
) {
    data class Roles(
        val background: Int,
        val surface: Int,
        val surfaceVariant: Int,
        val onSurface: Int,
        val onSurfaceVariant: Int,
        val outline: Int,
        val primary: Int,
        val onPrimary: Int,
        val primaryContainer: Int,
        val error: Int
    )

    fun isDark(systemDark: Boolean): Boolean = when (mode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> systemDark
    }

    companion object {
        fun parse(json: String?): DaymarkAppearance? = runCatching {
            if (json.isNullOrBlank()) return null
            val root = JSONObject(json)
            if (!root.optBoolean("ok", false)) return null
            DaymarkAppearance(
                mode = root.getString("mode"),
                headingFont = root.optString("headingFont", "FIGTREE"),
                bodyFont = root.optString("bodyFont", "FIGTREE"),
                cardRadiusDp = root.optInt("cardRadiusDp", 22),
                controlRadiusDp = root.optInt("controlRadiusDp", 16),
                light = roles(root.getJSONObject("light")),
                dark = roles(root.getJSONObject("dark"))
            )
        }.getOrNull()

        private fun roles(json: JSONObject) = Roles(
            background = json.getInt("background"),
            surface = json.getInt("surface"),
            surfaceVariant = json.getInt("surfaceVariant"),
            onSurface = json.getInt("onSurface"),
            onSurfaceVariant = json.getInt("onSurfaceVariant"),
            outline = json.getInt("outline"),
            primary = json.getInt("primary"),
            onPrimary = json.getInt("onPrimary"),
            primaryContainer = json.getInt("primaryContainer"),
            error = json.getInt("error")
        )
    }
}

internal object DaymarkAppearanceStore {
    private const val PREFS = "daymark_companion_ui"
    private const val KEY_SNAPSHOT = "daymark_appearance_json"

    fun read(context: Context): DaymarkAppearance? = DaymarkAppearance.parse(
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SNAPSHOT, null)
    )

    /**
     * Fetches Daymark's current look; call off the main thread. Returns true when it differs from
     * the cached copy, so callers know to redraw.
     */
    fun refresh(context: Context, config: CompanionConfig): Boolean {
        if (config.daymarkToken.isBlank()) return false
        val latest = DaymarkBridgeClient.forConfig(context.applicationContext, config).appearanceJson()
        if (DaymarkAppearance.parse(latest) == null) return false
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_SNAPSHOT, null) == latest) return false
        prefs.edit().putString(KEY_SNAPSHOT, latest).apply()
        return true
    }
}
