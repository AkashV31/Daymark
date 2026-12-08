package com.daymark.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DesignStyle(val id: String, val title: String, val subtitle: String) {
    CALM_STUDIO(
        id = "CLASSIC",
        title = "Calm Studio",
        subtitle = "Soft slate surfaces & elevated cards"
    ),
    EDITORIAL_PAPER(
        id = "EDITORIAL",
        title = "Editorial Paper",
        subtitle = "Warm ivory & charcoal with hairline rules"
    ),
    CRISP_MINIMAL(
        id = "MINIMAL",
        title = "Crisp Minimal",
        subtitle = "High-contrast studio grid & tight corners"
    );

    companion object {
        fun fromId(id: String?): DesignStyle =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: CALM_STUDIO
    }
}

enum class FontChoice(val id: String, val title: String, val subtitle: String) {
    STYLE_DEFAULT(
        id = "AUTO",
        title = "Match design style",
        subtitle = "Curated pairing for each style"
    ),
    FIGTREE(
        id = "FIGTREE",
        title = "Figtree",
        subtitle = "Friendly, open and easy to read"
    ),
    PLUS_JAKARTA(
        id = "JAKARTA",
        title = "Plus Jakarta Sans",
        subtitle = "Warm geometric clarity"
    ),
    EDITORIAL_SERIF(
        id = "EDITORIAL_SERIF",
        title = "Newsreader & Figtree",
        subtitle = "Editorial serif headings + sans body"
    ),
    INTER_STUDIO(
        id = "INTER",
        title = "Inter Studio",
        subtitle = "Swiss precision & crisp tabular numerals"
    ),
    CLASSIC_SYSTEM(
        id = "SYSTEM",
        title = "System Sans",
        subtitle = "Lightweight Android default sans"
    );

    companion object {
        fun fromId(id: String?): FontChoice =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: STYLE_DEFAULT
    }
}

data class AppearancePreferences(
    val designStyle: DesignStyle = DesignStyle.CALM_STUDIO,
    val fontChoice: FontChoice = FontChoice.STYLE_DEFAULT
)

object AppearancePreferencesStore {
    private const val PREFS_NAME = "daymark_appearance_style"
    private const val KEY_STYLE = "design_style"
    private const val KEY_FONT = "font_choice"

    private val state = MutableStateFlow<AppearancePreferences?>(null)

    fun observe(context: Context): StateFlow<AppearancePreferences> {
        ensureLoaded(context)
        @Suppress("UNCHECKED_CAST")
        return state as StateFlow<AppearancePreferences>
    }

    fun get(context: Context): AppearancePreferences = ensureLoaded(context)

    fun setDesignStyle(context: Context, style: DesignStyle) {
        update(context) { it.copy(designStyle = style) }
    }

    fun setFontChoice(context: Context, fontChoice: FontChoice) {
        update(context) { it.copy(fontChoice = fontChoice) }
    }

    private fun update(context: Context, transform: (AppearancePreferences) -> AppearancePreferences) {
        val updated = transform(ensureLoaded(context))
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STYLE, updated.designStyle.id)
            .putString(KEY_FONT, updated.fontChoice.id)
            .apply()
        state.value = updated
    }

    private fun ensureLoaded(context: Context): AppearancePreferences {
        state.value?.let { return it }
        synchronized(this) {
            state.value?.let { return it }
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val loaded = AppearancePreferences(
                designStyle = DesignStyle.fromId(prefs.getString(KEY_STYLE, DesignStyle.CALM_STUDIO.id)),
                fontChoice = FontChoice.fromId(prefs.getString(KEY_FONT, FontChoice.STYLE_DEFAULT.id))
            )
            state.value = loaded
            return loaded
        }
    }
}
