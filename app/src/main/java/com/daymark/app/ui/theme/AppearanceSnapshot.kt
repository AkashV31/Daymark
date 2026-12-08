package com.daymark.app.ui.theme

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import com.daymark.app.data.DesignStyle
import com.daymark.app.data.FontChoice
import org.json.JSONObject

/**
 * Daymark's current look, resolved into plain values for other apps (the floating companion) so
 * they can draw with the same colors, fonts and corners. Both light and dark palettes are sent so
 * a "follow system" theme can be resolved by the receiver without asking again.
 */
object AppearanceSnapshot {
    const val VERSION = 1

    fun toJson(
        context: Context,
        themeKey: String,
        accentKey: String,
        designStyle: DesignStyle,
        fontChoice: FontChoice
    ): JSONObject {
        val rawMode = themeKey.uppercase()
        val isLegacyAccent = rawMode in accents.keys && rawMode !in setOf("LIGHT", "DARK", "SYSTEM")
        val mode = if (isLegacyAccent) "SYSTEM" else rawMode
        val activeAccent = if (isLegacyAccent) rawMode else accentKey.uppercase()
        val font = resolvedFont(designStyle, fontChoice)
        return JSONObject()
            .put("ok", true)
            .put("version", VERSION)
            .put("mode", mode)
            .put("style", designStyle.name)
            .put("headingFont", headingFontId(font))
            .put("bodyFont", bodyFontId(font))
            .put("cardRadiusDp", cardRadius(designStyle))
            .put("controlRadiusDp", controlRadius(designStyle))
            .put("hairlineBorders", designStyle != DesignStyle.CALM_STUDIO)
            .put("light", palette(buildColorScheme(context, dark = false, activeAccent, designStyle)))
            .put("dark", palette(buildColorScheme(context, dark = true, activeAccent, designStyle)))
    }

    private fun palette(scheme: ColorScheme): JSONObject {
        // Translucent roles are flattened onto the surface so the receiver gets opaque colors.
        fun opaque(color: Color) = color.compositeOver(scheme.surface).toArgb()
        return JSONObject()
            .put("background", opaque(scheme.background))
            .put("surface", opaque(scheme.surface))
            .put("surfaceVariant", opaque(scheme.surfaceVariant))
            .put("onSurface", opaque(scheme.onSurface))
            .put("onSurfaceVariant", opaque(scheme.onSurfaceVariant))
            .put("outline", opaque(scheme.outline))
            .put("primary", opaque(scheme.primary))
            .put("onPrimary", opaque(scheme.onPrimary))
            .put("primaryContainer", opaque(scheme.primaryContainer))
            .put("error", opaque(scheme.error))
            .put("tertiary", opaque(scheme.tertiary))
    }

    private fun resolvedFont(style: DesignStyle, choice: FontChoice): FontChoice = when (choice) {
        FontChoice.STYLE_DEFAULT -> when (style) {
            DesignStyle.CALM_STUDIO -> FontChoice.FIGTREE
            DesignStyle.EDITORIAL_PAPER -> FontChoice.EDITORIAL_SERIF
            DesignStyle.CRISP_MINIMAL -> FontChoice.INTER_STUDIO
        }
        else -> choice
    }

    private fun headingFontId(font: FontChoice): String = when (font) {
        FontChoice.EDITORIAL_SERIF -> "NEWSREADER"
        FontChoice.FIGTREE -> "FIGTREE"
        FontChoice.PLUS_JAKARTA -> "PLUS_JAKARTA"
        FontChoice.INTER_STUDIO -> "INTER"
        FontChoice.CLASSIC_SYSTEM, FontChoice.STYLE_DEFAULT -> "SYSTEM"
    }

    private fun bodyFontId(font: FontChoice): String =
        if (font == FontChoice.EDITORIAL_SERIF) "FIGTREE" else headingFontId(font)

    private fun cardRadius(style: DesignStyle): Int = when (style) {
        DesignStyle.CALM_STUDIO -> 22
        DesignStyle.EDITORIAL_PAPER -> 18
        DesignStyle.CRISP_MINIMAL -> 14
    }

    private fun controlRadius(style: DesignStyle): Int = when (style) {
        DesignStyle.CALM_STUDIO -> 16
        DesignStyle.EDITORIAL_PAPER -> 12
        DesignStyle.CRISP_MINIMAL -> 10
    }
}
