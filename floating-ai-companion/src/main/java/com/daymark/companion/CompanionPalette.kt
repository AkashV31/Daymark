package com.daymark.companion

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable

internal enum class CompanionThemeStyle(val id: String, val label: String) {
    MATCH_DAYMARK("DAYMARK", "Match Daymark"),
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
            .getString(KEY_STYLE, CompanionThemeStyle.MATCH_DAYMARK.id)
        return CompanionThemeStyle.entries.firstOrNull { it.id == id } ?: CompanionThemeStyle.MATCH_DAYMARK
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
            val appearance = if (CompanionStyleStore.read(context) == CompanionThemeStyle.MATCH_DAYMARK) {
                DaymarkAppearanceStore.read(context)
            } else {
                null
            }
            val res = context.resources
            fun family(id: String): Typeface? = runCatching {
                when (id) {
                    "FIGTREE" -> res.getFont(R.font.figtree)
                    "INTER" -> res.getFont(R.font.inter)
                    "PLUS_JAKARTA" -> res.getFont(R.font.plus_jakarta_sans)
                    "NEWSREADER" -> res.getFont(R.font.newsreader)
                    else -> null
                }
            }.getOrNull()
            fun weight(base: Typeface?, weight: Int): Typeface =
                if (base != null) Typeface.create(base, weight, false)
                else Typeface.create(Typeface.SANS_SERIF, weight, false)

            if (appearance != null) {
                val heading = family(appearance.headingFont)
                val body = family(appearance.bodyFont)
                return CompanionTypefaces(
                    display = weight(heading, if (appearance.headingFont == "NEWSREADER") 500 else 600),
                    regular = weight(body, 400),
                    medium = weight(body, 500),
                    semiBold = weight(body, 600)
                )
            }
            val newsreader = family("NEWSREADER")?.let { Typeface.create(it, 500, false) } ?: Typeface.SERIF
            val jakarta = family("PLUS_JAKARTA")
            return CompanionTypefaces(
                display = newsreader,
                regular = weight(jakarta, 400),
                medium = weight(jakarta, 500),
                semiBold = weight(jakarta, 600)
            )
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
    val toolErrorInk: Int,
    /** Corner scale relative to Daymark's Calm Studio (22dp cards); lower for sharper styles. */
    val radiusScale: Float = 1f
) {
    /** Scales a corner radius designed for the Calm look to the active style. */
    fun radius(baseDp: Int): Int = Math.round(baseDp * radiusScale)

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
            val nightModeFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            val systemDark = nightModeFlags == Configuration.UI_MODE_NIGHT_YES
            return when (CompanionStyleStore.read(context)) {
                CompanionThemeStyle.MATCH_DAYMARK -> DaymarkAppearanceStore.read(context)
                    ?.let { fromDaymark(it, systemDark) }
                    ?: if (systemDark) WarmDark else CalmLight
                CompanionThemeStyle.WARM_LIGHT -> WarmLight
                CompanionThemeStyle.WARM_DARK -> WarmDark
                CompanionThemeStyle.CALM_STUDIO -> CalmLight
                CompanionThemeStyle.AUTO_PAPER -> if (systemDark) WarmDark else WarmLight
            }
        }

        /** Maps Daymark's Material roles onto the companion's palette so both apps read as one. */
        internal fun fromDaymark(appearance: DaymarkAppearance, systemDark: Boolean): CompanionPalette {
            val dark = appearance.isDark(systemDark)
            val roles = if (dark) appearance.dark else appearance.light
            val status = if (dark) WarmDark else CalmLight
            return CompanionPalette(
                isDark = dark,
                canvas = roles.background,
                surface = roles.surface,
                surfaceVariant = roles.surfaceVariant,
                ink = roles.onSurface,
                mutedInk = roles.onSurfaceVariant,
                outline = roles.outline,
                primary = roles.primary,
                onPrimary = roles.onPrimary,
                userBubble = roles.primaryContainer,
                userBubbleBorder = blend(roles.primary, roles.surface, if (dark) 0.38f else 0.26f),
                assistantBubble = roles.surface,
                toolSuccessBg = status.toolSuccessBg,
                toolSuccessBorder = status.toolSuccessBorder,
                toolSuccessInk = status.toolSuccessInk,
                toolErrorBg = blend(roles.error, roles.surface, 0.12f),
                toolErrorBorder = blend(roles.error, roles.surface, 0.32f),
                toolErrorInk = roles.error,
                radiusScale = appearance.cardRadiusDp / 22f
            )
        }

        private fun blend(top: Int, bottom: Int, amount: Float): Int {
            fun mix(a: Int, b: Int) = Math.round(a * amount + b * (1 - amount))
            return Color.rgb(
                mix(Color.red(top), Color.red(bottom)),
                mix(Color.green(top), Color.green(bottom)),
                mix(Color.blue(top), Color.blue(bottom))
            )
        }
    }
}
