package com.daymark.companion

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable

internal enum class CompanionThemeStyle(val id: String, val label: String) {
    AUTO_PAPER("AUTO", "Auto paper"),
    WARM_LIGHT("LIGHT", "Warm light"),
    WARM_DARK("DARK", "Charcoal"),
    CALM_STUDIO("CALM", "Calm light")
}

internal object CompanionStyleStore {
    private const val PREFS = "daymark_companion_ui"
    private const val KEY_STYLE = "theme_style"

    fun read(context: Context): CompanionThemeStyle {
        val id = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, CompanionThemeStyle.AUTO_PAPER.id)
        return CompanionThemeStyle.entries.firstOrNull { it.id == id } ?: CompanionThemeStyle.AUTO_PAPER
    }

    fun write(context: Context, style: CompanionThemeStyle) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STYLE, style.id)
            .apply()
    }
}

internal data class CompanionTypefaces(
    val display: Typeface,
    val regular: Typeface,
    val medium: Typeface,
    val semiBold: Typeface
) {
    companion object {
        fun forContext(context: Context): CompanionTypefaces {
            val res = context.resources
            val newsreader = runCatching {
                Typeface.create(res.getFont(R.font.newsreader), 500, false)
            }.getOrElse { Typeface.SERIF }
            val jakartaBase = runCatching {
                res.getFont(R.font.plus_jakarta_sans)
            }.getOrNull()
            return if (jakartaBase != null) {
                CompanionTypefaces(
                    display = newsreader,
                    regular = Typeface.create(jakartaBase, 400, false),
                    medium = Typeface.create(jakartaBase, 500, false),
                    semiBold = Typeface.create(jakartaBase, 600, false)
                )
            } else {
                CompanionTypefaces(
                    display = newsreader,
                    regular = Typeface.SANS_SERIF,
                    medium = Typeface.SANS_SERIF,
                    semiBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                )
            }
        }
    }
}

internal data class CompanionPalette(
    val isDark: Boolean,
    val canvas: Int,
    val surface: Int,
    val surfaceVariant: Int,
    val ink: Int,
    val mutedInk: Int,
    val outline: Int,
    val primary: Int,
    val onPrimary: Int,
    val userBubble: Int,
    val userBubbleBorder: Int,
    val assistantBubble: Int,
    val toolSuccessBg: Int,
    val toolSuccessBorder: Int,
    val toolSuccessInk: Int,
    val toolErrorBg: Int,
    val toolErrorBorder: Int,
    val toolErrorInk: Int
) {
    fun roundedBox(
        fillColor: Int,
        borderColor: Int? = null,
        cornerRadiusPx: Float,
        borderWidthPx: Int = 1
    ): GradientDrawable = GradientDrawable().apply {
        setColor(fillColor)
        cornerRadius = cornerRadiusPx
        if (borderColor != null && borderWidthPx > 0) {
            setStroke(borderWidthPx, borderColor)
        }
    }

    companion object {
        private val WarmLight = CompanionPalette(
            isDark = false,
            canvas = Color.rgb(247, 243, 235),
            surface = Color.rgb(253, 251, 247),
            surfaceVariant = Color.rgb(238, 232, 220),
            ink = Color.rgb(31, 29, 26),
            mutedInk = Color.rgb(107, 101, 93),
            outline = Color.rgb(220, 211, 196),
            primary = Color.rgb(91, 82, 184),
            onPrimary = Color.rgb(253, 251, 247),
            userBubble = Color.rgb(235, 231, 247),
            userBubbleBorder = Color.rgb(211, 204, 232),
            assistantBubble = Color.WHITE,
            toolSuccessBg = Color.rgb(236, 243, 238),
            toolSuccessBorder = Color.rgb(201, 221, 208),
            toolSuccessInk = Color.rgb(38, 94, 60),
            toolErrorBg = Color.rgb(251, 236, 235),
            toolErrorBorder = Color.rgb(234, 197, 195),
            toolErrorInk = Color.rgb(161, 53, 50)
        )

        private val WarmDark = CompanionPalette(
            isDark = true,
            canvas = Color.rgb(22, 21, 19),
            surface = Color.rgb(32, 30, 27),
            surfaceVariant = Color.rgb(42, 39, 34),
            ink = Color.rgb(243, 239, 230),
            mutedInk = Color.rgb(175, 167, 155),
            outline = Color.rgb(62, 58, 51),
            primary = Color.rgb(159, 148, 244),
            onPrimary = Color.rgb(20, 19, 24),
            userBubble = Color.rgb(41, 37, 62),
            userBubbleBorder = Color.rgb(65, 59, 97),
            assistantBubble = Color.rgb(39, 36, 32),
            toolSuccessBg = Color.rgb(29, 41, 33),
            toolSuccessBorder = Color.rgb(49, 71, 56),
            toolSuccessInk = Color.rgb(135, 206, 160),
            toolErrorBg = Color.rgb(49, 30, 30),
            toolErrorBorder = Color.rgb(87, 51, 50),
            toolErrorInk = Color.rgb(240, 135, 128)
        )

        private val CalmLight = CompanionPalette(
            isDark = false,
            canvas = Color.rgb(246, 246, 251),
            surface = Color.WHITE,
            surfaceVariant = Color.rgb(240, 239, 247),
            ink = Color.rgb(30, 32, 43),
            mutedInk = Color.rgb(104, 109, 126),
            outline = Color.rgb(225, 224, 234),
            primary = Color.rgb(100, 88, 200),
            onPrimary = Color.WHITE,
            userBubble = Color.rgb(236, 234, 252),
            userBubbleBorder = Color.rgb(214, 210, 244),
            assistantBubble = Color.WHITE,
            toolSuccessBg = Color.rgb(236, 245, 239),
            toolSuccessBorder = Color.rgb(202, 224, 209),
            toolSuccessInk = Color.rgb(41, 98, 63),
            toolErrorBg = Color.rgb(252, 237, 237),
            toolErrorBorder = Color.rgb(236, 202, 202),
            toolErrorInk = Color.rgb(168, 42, 42)
        )

        fun forContext(context: Context): CompanionPalette {
            return when (CompanionStyleStore.read(context)) {
                CompanionThemeStyle.WARM_LIGHT -> WarmLight
                CompanionThemeStyle.WARM_DARK -> WarmDark
                CompanionThemeStyle.CALM_STUDIO -> CalmLight
                CompanionThemeStyle.AUTO_PAPER -> {
                    val nightModeFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                    if (nightModeFlags == Configuration.UI_MODE_NIGHT_YES) WarmDark else WarmLight
                }
            }
        }
    }
}
