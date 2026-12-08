package com.daymark.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import com.daymark.app.R
import com.daymark.app.data.DesignStyle
import com.daymark.app.data.FontChoice

@OptIn(ExperimentalTextApi::class)
val FigtreeFontFamily = FontFamily(
    Font(
        resId = R.font.figtree,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.figtree,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.figtree,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.figtree,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    )
)

@OptIn(ExperimentalTextApi::class)
val PlusJakartaFontFamily = FontFamily(
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    )
)

@OptIn(ExperimentalTextApi::class)
val NewsreaderFontFamily = FontFamily(
    Font(
        resId = R.font.newsreader,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(400),
            FontVariation.opticalSizing(28.sp)
        )
    ),
    Font(
        resId = R.font.newsreader,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(500),
            FontVariation.opticalSizing(28.sp)
        )
    ),
    Font(
        resId = R.font.newsreader,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(600),
            FontVariation.opticalSizing(24.sp)
        )
    )
)

@OptIn(ExperimentalTextApi::class)
val InterFontFamily = FontFamily(
    Font(
        resId = R.font.inter,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.inter,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.inter,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.inter,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    )
)

@Immutable
data class DaymarkDesignTokens(
    val style: DesignStyle = DesignStyle.CALM_STUDIO,
    val fontChoice: FontChoice = FontChoice.STYLE_DEFAULT,
    val cardCorner: Dp = 22.dp,
    val buttonCorner: Dp = 16.dp,
    val tileCorner: Dp = 18.dp,
    val useHairlineBorders: Boolean = false,
    val cardShadowElevation: Dp = 1.dp,
    val isDark: Boolean = false
)

val LocalDaymarkDesign = staticCompositionLocalOf { DaymarkDesignTokens() }

data class ThemeAccentInfo(val id: String, val name: String, val previewColor: Color)

data class Accent(
    val light: Color,
    val dark: Color,
    val secondary: Color,
    val canvasLight: Color = Color(0xFFF6F6FB),
    val surfaceLight: Color = Color(0xFFFFFFFF),
    val surfaceVariantLight: Color = Color(0xFFF0EFF7),
    val outlineLight: Color = Color(0xFFE1E0EA),
    val canvasDark: Color = Color(0xFF15151F),
    val surfaceDark: Color = Color(0xFF20202C),
    val surfaceVariantDark: Color = Color(0xFF292938),
    val outlineDark: Color = Color(0xFF3D3D4E)
)

val accents: Map<String, Accent> = mapOf(
    "LIGHT" to Accent(
        light = Color(0xFF6458C8), dark = Color(0xFF9F94F4), secondary = Color(0xFF5D788A)
    ),
    "LAVENDER" to Accent(
        light = Color(0xFF7052D4), dark = Color(0xFFB09CF8), secondary = Color(0xFF8472B8),
        canvasLight = Color(0xFFF7F5FC), surfaceVariantLight = Color(0xFFEFEBF9),
        canvasDark = Color(0xFF161421), surfaceDark = Color(0xFF221F32), surfaceVariantDark = Color(0xFF2C2740)
    ),
    "OCEAN" to Accent(
        light = Color(0xFF256E94), dark = Color(0xFF72BEE4), secondary = Color(0xFF548A9E),
        canvasLight = Color(0xFFF3F7FA), surfaceVariantLight = Color(0xFFE5EEF4), outlineLight = Color(0xFFD6E3EC),
        canvasDark = Color(0xFF11171E), surfaceDark = Color(0xFF1A242E), surfaceVariantDark = Color(0xFF22303D), outlineDark = Color(0xFF2F4254)
    ),
    "SAGE" to Accent(
        light = Color(0xFF367362), dark = Color(0xFF7BC0AB), secondary = Color(0xFF5B8678),
        canvasLight = Color(0xFFF3F7F5), surfaceVariantLight = Color(0xFFE6EFEA), outlineLight = Color(0xFFD7E5DC),
        canvasDark = Color(0xFF121815), surfaceDark = Color(0xFF1B2521), surfaceVariantDark = Color(0xFF23322C), outlineDark = Color(0xFF31453D)
    ),
    "ROSE" to Accent(
        light = Color(0xFFA84F73), dark = Color(0xFFE798B9), secondary = Color(0xFF9B687D),
        canvasLight = Color(0xFFFAF4F6), surfaceVariantLight = Color(0xFFF6E8EE), outlineLight = Color(0xFFECDAE2),
        canvasDark = Color(0xFF1B1216), surfaceDark = Color(0xFF291B21), surfaceVariantDark = Color(0xFF38232C), outlineDark = Color(0xFF4C303C)
    ),
    "MONOCHROME" to Accent(
        light = Color(0xFF424B5A), dark = Color(0xFFAEB9CC), secondary = Color(0xFF69768A),
        canvasLight = Color(0xFFF7FAFC), surfaceVariantLight = Color(0xFFEDF2F7), outlineLight = Color(0xFFE2E8F0),
        canvasDark = Color(0xFF111317), surfaceDark = Color(0xFF1A1D23), surfaceVariantDark = Color(0xFF242831), outlineDark = Color(0xFF323844)
    ),
    "EMBER" to Accent(
        light = Color(0xFFBA5427), dark = Color(0xFFF4966A), secondary = Color(0xFFC37A55),
        canvasLight = Color(0xFFFAF5F2), surfaceVariantLight = Color(0xFFF6EAE3), outlineLight = Color(0xFFEBD8CE),
        canvasDark = Color(0xFF1C1410), surfaceDark = Color(0xFF2B1E18), surfaceVariantDark = Color(0xFF3B2A22), outlineDark = Color(0xFF50392E)
    ),
    "MIDNIGHT" to Accent(
        light = Color(0xFF3646A2), dark = Color(0xFF8B9CF5), secondary = Color(0xFF5866B6),
        canvasLight = Color(0xFFF3F5FA), surfaceVariantLight = Color(0xFFE6EBF5), outlineLight = Color(0xFFD7DFEE),
        canvasDark = Color(0xFF0C101A), surfaceDark = Color(0xFF141A29), surfaceVariantDark = Color(0xFF1C2438), outlineDark = Color(0xFF29354F)
    ),
    "MOCHA" to Accent(
        light = Color(0xFF725042), dark = Color(0xFFBCA79C), secondary = Color(0xFF886B5E),
        canvasLight = Color(0xFFF7F5F4), surfaceVariantLight = Color(0xFFEFEBE9), outlineLight = Color(0xFFDED8D5),
        canvasDark = Color(0xFF161312), surfaceDark = Color(0xFF231E1C), surfaceVariantDark = Color(0xFF312B28), outlineDark = Color(0xFF433B37)
    ),
    "AURORA" to Accent(
        light = Color(0xFF1A7064), dark = Color(0xFF54C9B6), secondary = Color(0xFF714EC1),
        canvasLight = Color(0xFFF2F7F6), surfaceVariantLight = Color(0xFFE4F0EE), outlineLight = Color(0xFFD3E5E2),
        canvasDark = Color(0xFF0E1716), surfaceDark = Color(0xFF152422), surfaceVariantDark = Color(0xFF1E322F), outlineDark = Color(0xFF294541)
    )
)

val allAccents: List<ThemeAccentInfo> by lazy {
    buildList {
        add(ThemeAccentInfo("LIGHT", "Indigo", Color(0xFF6458C8)))
        add(ThemeAccentInfo("LAVENDER", "Lavender", Color(0xFF7052D4)))
        add(ThemeAccentInfo("OCEAN", "Ocean", Color(0xFF256E94)))
        add(ThemeAccentInfo("SAGE", "Sage", Color(0xFF367362)))
        add(ThemeAccentInfo("ROSE", "Rose", Color(0xFFA84F73)))
        add(ThemeAccentInfo("MONOCHROME", "Graphite", Color(0xFF424B5A)))
        add(ThemeAccentInfo("EMBER", "Ember", Color(0xFFBA5427)))
        add(ThemeAccentInfo("MIDNIGHT", "Midnight", Color(0xFF3646A2)))
        add(ThemeAccentInfo("MOCHA", "Mocha", Color(0xFF725042)))
        add(ThemeAccentInfo("AURORA", "Aurora", Color(0xFF1A7064)))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(ThemeAccentInfo("DYNAMIC", "Dynamic", Color(0xFF6750A4)))
        }
    }
}

fun resolveTypography(designStyle: DesignStyle, fontChoice: FontChoice): Typography {
    val resolvedFont = when (fontChoice) {
        FontChoice.STYLE_DEFAULT -> when (designStyle) {
            DesignStyle.CALM_STUDIO -> FontChoice.FIGTREE
            DesignStyle.EDITORIAL_PAPER -> FontChoice.EDITORIAL_SERIF
            DesignStyle.CRISP_MINIMAL -> FontChoice.INTER_STUDIO
        }
        else -> fontChoice
    }
    val displayFont = when (resolvedFont) {
        FontChoice.EDITORIAL_SERIF -> NewsreaderFontFamily
        FontChoice.FIGTREE -> FigtreeFontFamily
        FontChoice.PLUS_JAKARTA -> PlusJakartaFontFamily
        FontChoice.INTER_STUDIO -> InterFontFamily
        FontChoice.CLASSIC_SYSTEM, FontChoice.STYLE_DEFAULT -> FontFamily.SansSerif
    }
    val bodyFont = when (resolvedFont) {
        FontChoice.EDITORIAL_SERIF -> FigtreeFontFamily
        FontChoice.FIGTREE -> FigtreeFontFamily
        FontChoice.PLUS_JAKARTA -> PlusJakartaFontFamily
        FontChoice.INTER_STUDIO -> InterFontFamily
        FontChoice.CLASSIC_SYSTEM, FontChoice.STYLE_DEFAULT -> FontFamily.SansSerif
    }
    val isSerifDisplay = displayFont == NewsreaderFontFamily
    return Typography(
        displayMedium = TextStyle(
            fontFamily = displayFont,
            fontSize = if (isSerifDisplay) 46.sp else 40.sp,
            lineHeight = if (isSerifDisplay) 52.sp else 46.sp,
            fontWeight = if (isSerifDisplay) FontWeight.Normal else FontWeight.SemiBold,
            letterSpacing = if (isSerifDisplay) (-0.9).sp else (-0.8).sp
        ),
        headlineLarge = TextStyle(
            fontFamily = displayFont,
            fontSize = if (isSerifDisplay) 32.sp else 29.sp,
            lineHeight = if (isSerifDisplay) 38.sp else 35.sp,
            fontWeight = if (isSerifDisplay) FontWeight.Medium else FontWeight.Bold,
            letterSpacing = (-0.5).sp
        ),
        headlineMedium = TextStyle(
            fontFamily = displayFont,
            fontSize = if (isSerifDisplay) 26.sp else 24.sp,
            lineHeight = 31.sp,
            fontWeight = if (isSerifDisplay) FontWeight.Medium else FontWeight.SemiBold,
            letterSpacing = (-0.35).sp
        ),
        headlineSmall = TextStyle(
            fontFamily = displayFont,
            fontSize = if (isSerifDisplay) 22.sp else 20.sp,
            lineHeight = 27.sp,
            fontWeight = if (isSerifDisplay) FontWeight.Medium else FontWeight.SemiBold,
            letterSpacing = (-0.2).sp
        ),
        titleLarge = TextStyle(
            fontFamily = bodyFont,
            fontSize = 17.sp,
            lineHeight = 23.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.15).sp
        ),
        titleMedium = TextStyle(
            fontFamily = bodyFont,
            fontSize = 15.5.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.SemiBold
        ),
        titleSmall = TextStyle(
            fontFamily = bodyFont,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Medium
        ),
        bodyLarge = TextStyle(
            fontFamily = bodyFont,
            fontSize = 15.5.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Normal
        ),
        bodyMedium = TextStyle(
            fontFamily = bodyFont,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Normal
        ),
        bodySmall = TextStyle(
            fontFamily = bodyFont,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Normal
        ),
        labelLarge = TextStyle(
            fontFamily = bodyFont,
            fontSize = 13.5.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold
        ),
        labelMedium = TextStyle(
            fontFamily = bodyFont,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium
        ),
        labelSmall = TextStyle(
            fontFamily = bodyFont,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.85.sp
        )
    )
}

@Composable
fun DaymarkTheme(
    themeKey: String = "SYSTEM",
    accentKey: String = "LIGHT",
    designStyle: DesignStyle = DesignStyle.CALM_STUDIO,
    fontChoice: FontChoice = FontChoice.STYLE_DEFAULT,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val rawMode = themeKey.uppercase()
    val isLegacyAccent = rawMode in accents.keys && rawMode !in setOf("LIGHT", "DARK", "SYSTEM")
    val mode = if (isLegacyAccent) "SYSTEM" else rawMode
    val activeAccentKey = if (isLegacyAccent) rawMode else accentKey.uppercase()

    val systemDark = isSystemInDarkTheme()
    val dark = mode == "DARK" || (mode == "SYSTEM" && systemDark)

    // Rebuilt only when an input changes, so the animation below keys on a stable instance.
    val targetColors = remember(context, dark, activeAccentKey, designStyle) {
        buildColorScheme(context, dark, activeAccentKey, designStyle)
    }
    val animatedColors = animatedColorScheme(targetColors)

    val cardCorner = animateDpAsState(
        targetValue = when (designStyle) {
            DesignStyle.CALM_STUDIO -> 22.dp
            DesignStyle.EDITORIAL_PAPER -> 18.dp
            DesignStyle.CRISP_MINIMAL -> 14.dp
        },
        label = "cardCorner"
    ).value
    val buttonCorner = animateDpAsState(
        targetValue = when (designStyle) {
            DesignStyle.CALM_STUDIO -> 16.dp
            DesignStyle.EDITORIAL_PAPER -> 12.dp
            DesignStyle.CRISP_MINIMAL -> 10.dp
        },
        label = "buttonCorner"
    ).value
    val tileCorner = animateDpAsState(
        targetValue = when (designStyle) {
            DesignStyle.CALM_STUDIO -> 18.dp
            DesignStyle.EDITORIAL_PAPER -> 14.dp
            DesignStyle.CRISP_MINIMAL -> 12.dp
        },
        label = "tileCorner"
    ).value

    val designTokens = DaymarkDesignTokens(
        style = designStyle,
        fontChoice = fontChoice,
        cardCorner = cardCorner,
        buttonCorner = buttonCorner,
        tileCorner = tileCorner,
        useHairlineBorders = designStyle != DesignStyle.CALM_STUDIO,
        cardShadowElevation = if (designStyle == DesignStyle.CALM_STUDIO) 1.dp else 0.dp,
        isDark = dark
    )
    val typography = remember(designStyle, fontChoice) { resolveTypography(designStyle, fontChoice) }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val insetsController = WindowInsetsControllerCompat(window, view)
                insetsController.isAppearanceLightStatusBars = !dark
                insetsController.isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(LocalDaymarkDesign provides designTokens) {
        MaterialTheme(
            colorScheme = animatedColors,
            typography = typography,
            content = content
        )
    }
}

/**
 * Crossfades every color of the scheme together. Animating only a few roles (as before) let text
 * colors flip instantly while backgrounds faded, briefly drawing light text on a light background.
 * The first composition never animates, so a cold start shows the saved theme straight away.
 */
@Composable
private fun animatedColorScheme(target: ColorScheme): ColorScheme {
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target === to) return@LaunchedEffect
        from = lerpScheme(from, to, progress.value)
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 240))
    }
    val fraction = progress.value
    return if (fraction >= 1f) to else lerpScheme(from, to, fraction)
}

private fun lerpScheme(a: ColorScheme, b: ColorScheme, t: Float): ColorScheme {
    if (t <= 0f) return a
    if (t >= 1f) return b
    fun mix(x: Color, y: Color) = lerp(x, y, t)
    return b.copy(
        primary = mix(a.primary, b.primary),
        onPrimary = mix(a.onPrimary, b.onPrimary),
        primaryContainer = mix(a.primaryContainer, b.primaryContainer),
        onPrimaryContainer = mix(a.onPrimaryContainer, b.onPrimaryContainer),
        inversePrimary = mix(a.inversePrimary, b.inversePrimary),
        secondary = mix(a.secondary, b.secondary),
        onSecondary = mix(a.onSecondary, b.onSecondary),
        secondaryContainer = mix(a.secondaryContainer, b.secondaryContainer),
        onSecondaryContainer = mix(a.onSecondaryContainer, b.onSecondaryContainer),
        tertiary = mix(a.tertiary, b.tertiary),
        onTertiary = mix(a.onTertiary, b.onTertiary),
        tertiaryContainer = mix(a.tertiaryContainer, b.tertiaryContainer),
        onTertiaryContainer = mix(a.onTertiaryContainer, b.onTertiaryContainer),
        background = mix(a.background, b.background),
        onBackground = mix(a.onBackground, b.onBackground),
        surface = mix(a.surface, b.surface),
        onSurface = mix(a.onSurface, b.onSurface),
        surfaceVariant = mix(a.surfaceVariant, b.surfaceVariant),
        onSurfaceVariant = mix(a.onSurfaceVariant, b.onSurfaceVariant),
        surfaceTint = mix(a.surfaceTint, b.surfaceTint),
        inverseSurface = mix(a.inverseSurface, b.inverseSurface),
        inverseOnSurface = mix(a.inverseOnSurface, b.inverseOnSurface),
        error = mix(a.error, b.error),
        onError = mix(a.onError, b.onError),
        errorContainer = mix(a.errorContainer, b.errorContainer),
        onErrorContainer = mix(a.onErrorContainer, b.onErrorContainer),
        outline = mix(a.outline, b.outline),
        outlineVariant = mix(a.outlineVariant, b.outlineVariant),
        scrim = mix(a.scrim, b.scrim),
        surfaceBright = mix(a.surfaceBright, b.surfaceBright),
        surfaceDim = mix(a.surfaceDim, b.surfaceDim),
        surfaceContainer = mix(a.surfaceContainer, b.surfaceContainer),
        surfaceContainerHigh = mix(a.surfaceContainerHigh, b.surfaceContainerHigh),
        surfaceContainerHighest = mix(a.surfaceContainerHighest, b.surfaceContainerHighest),
        surfaceContainerLow = mix(a.surfaceContainerLow, b.surfaceContainerLow),
        surfaceContainerLowest = mix(a.surfaceContainerLowest, b.surfaceContainerLowest)
    )
}

internal fun buildColorScheme(
    context: android.content.Context,
    dark: Boolean,
    activeAccentKey: String,
    designStyle: DesignStyle
): ColorScheme =
    if (activeAccentKey == "DYNAMIC" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        val accent = accents[activeAccentKey] ?: accents.getValue("LIGHT")
        val primary = if (dark) accent.dark else accent.light
        val isEditorial = designStyle == DesignStyle.EDITORIAL_PAPER
        val isMinimal = designStyle == DesignStyle.CRISP_MINIMAL

        if (dark) {
            val bg = when {
                isEditorial -> Color(0xFF161513)
                isMinimal -> Color(0xFF0F1014)
                else -> accent.canvasDark
            }
            val surface = when {
                isEditorial -> Color(0xFF201E1A)
                isMinimal -> Color(0xFF17181E)
                else -> accent.surfaceDark
            }
            val surfaceVar = when {
                isEditorial -> Color(0xFF2A2722)
                isMinimal -> Color(0xFF21232B)
                else -> accent.surfaceVariantDark
            }
            val outline = when {
                isEditorial -> Color(0xFF3E3A33)
                isMinimal -> Color(0xFF2E313D)
                else -> accent.outlineDark
            }
            val ink = if (isEditorial) Color(0xFFF3EFE6) else Color(0xFFF2F2F7)
            val muted = if (isEditorial) Color(0xFFAFA79B) else Color(0xFFA8ABB8)

            darkColorScheme(
                primary = primary,
                onPrimary = Color(0xFF141318),
                primaryContainer = primary.copy(alpha = 0.20f),
                onPrimaryContainer = ink,
                secondary = accent.secondary.lightnessScale(1.18f),
                onSecondary = Color(0xFF11161C),
                secondaryContainer = surfaceVar,
                onSecondaryContainer = ink,
                tertiary = Color(0xFF80C4B1),
                background = bg,
                onBackground = ink,
                surface = surface,
                onSurface = ink,
                surfaceVariant = surfaceVar,
                onSurfaceVariant = muted,
                surfaceContainerLowest = bg,
                surfaceContainerLow = surface,
                surfaceContainer = surface,
                surfaceContainerHigh = surfaceVar,
                surfaceContainerHighest = surfaceVar,
                outline = outline,
                outlineVariant = outline.copy(alpha = 0.78f),
                error = Color(0xFFF08982)
            )
        } else {
            val bg = when {
                isEditorial -> Color(0xFFF7F3EB)
                isMinimal -> Color(0xFFF8F9FB)
                else -> accent.canvasLight
            }
            val surface = when {
                isEditorial -> Color(0xFFFDFBF7)
                isMinimal -> Color(0xFFFFFFFF)
                else -> accent.surfaceLight
            }
            val surfaceVar = when {
                isEditorial -> Color(0xFFEEE8DC)
                isMinimal -> Color(0xFFEFF1F5)
                else -> accent.surfaceVariantLight
            }
            val outline = when {
                isEditorial -> Color(0xFFDCD3C4)
                isMinimal -> Color(0xFFDFE3EA)
                else -> accent.outlineLight
            }
            val ink = if (isEditorial) Color(0xFF1F1D1A) else Color(0xFF1E202B)
            val muted = if (isEditorial) Color(0xFF6B655D) else Color(0xFF686D7E)

            lightColorScheme(
                primary = primary,
                onPrimary = Color(0xFFFDFBF7),
                primaryContainer = primary.copy(alpha = 0.12f),
                onPrimaryContainer = ink,
                secondary = accent.secondary,
                onSecondary = Color.White,
                secondaryContainer = surfaceVar,
                onSecondaryContainer = ink,
                tertiary = Color(0xFF4F8779),
                background = bg,
                onBackground = ink,
                surface = surface,
                onSurface = ink,
                surfaceVariant = surfaceVar,
                onSurfaceVariant = muted,
                surfaceContainerLowest = surface,
                surfaceContainerLow = surface,
                surfaceContainer = surface,
                surfaceContainerHigh = surfaceVar,
                surfaceContainerHighest = surfaceVar,
                outline = outline,
                outlineVariant = outline.copy(alpha = 0.85f),
                error = Color(0xFFB8423F)
            )
        }
    }

private fun Color.lightnessScale(factor: Float): Color = Color(
    red = (red * factor).coerceAtMost(1f),
    green = (green * factor).coerceAtMost(1f),
    blue = (blue * factor).coerceAtMost(1f),
    alpha = alpha
)
