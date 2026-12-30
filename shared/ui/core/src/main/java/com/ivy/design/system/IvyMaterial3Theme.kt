package com.ivy.design.system

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.ivy.design.system.colors.IvyColors

@Composable
fun IvyMaterial3Theme(
    isTrueBlack: Boolean,
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val accent = LocalJvyAccent.current
    val scheme = remember(dark, isTrueBlack, accent) {
        if (dark) ivyDarkColorScheme(isTrueBlack, accent) else ivyLightColorScheme(accent)
    }
    val warnings = if (dark) JvyWarningPalette.Dark else JvyWarningPalette.Light
    MaterialTheme(
        colorScheme = scheme,
        typography = JvyTypography.Material,
        shapes = JvyShapes.Material,
    ) {
        // Non-legacy destinations intentionally omit a Surface in IvyUI. MaterialTheme alone
        // does not provide a foreground, so unqualified Text would otherwise inherit black.
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            LocalJvyWarningPalette provides warnings,
        ) {
            content()
        }
    }
}

/** Harbour Blue is the built-in light accent; an explicit user seed overrides only action roles. */
fun ivyLightColorScheme(accent: Color? = null): ColorScheme = ColorScheme(
    primary = Color(0xFF315C88),
    onPrimary = Color(0xFFFAFAFC),
    primaryContainer = Color(0xFFDAE8F8),
    onPrimaryContainer = Color(0xFF173B60),
    inversePrimary = Color(0xFFA8C9F1),
    secondary = IvyColors.Green.dark,
    onSecondary = Color(0xFFFAFAFC),
    secondaryContainer = Color(0xFFE7F4ED),
    onSecondaryContainer = Color(0xFF176C50),
    tertiary = IvyColors.Orange.dark,
    onTertiary = Color(0xFFFAFAFC),
    tertiaryContainer = Color(0xFFFBEEE4),
    onTertiaryContainer = Color(0xFF93421C),

    error = Color(0xFFB3262D),
    onError = Color(0xFFFAFAFC),
    errorContainer = Color(0xFFFCE8E7),
    onErrorContainer = Color(0xFF8F2424),

    background = IvorySurface,
    onBackground = IvoryInk,
    surface = IvorySurface,
    onSurface = IvoryInk,
    surfaceVariant = Color(0xFFF0F0F4),
    onSurfaceVariant = Color(0xFF555560),
    surfaceTint = IvoryInk,
    inverseSurface = Color(0xFF303033),
    inverseOnSurface = Color(0xFFFAFAFC),

    outline = Color(0xFF83838E),
    outlineVariant = Color(0xFFDBDBE3),
    scrim = IvyColors.ExtraDarkGray.copy(alpha = 0.8f)
).let { scheme -> accent?.let { scheme.withJvyAccent(it, dark = false) } ?: scheme }

/** Harbour Blue dark pair, including the contrast-corrected dark inversePrimary. */
fun ivyDarkColorScheme(isTrueBlack: Boolean, accent: Color? = null): ColorScheme = ColorScheme(
    primary = Color(0xFFA8C9F1),
    onPrimary = Color(0xFF14344F),
    primaryContainer = Color(0xFF25496D),
    onPrimaryContainer = Color(0xFFDCEAFF),
    inversePrimary = Color(0xFF2B527A),
    secondary = Color(0xFF8ADBBC),
    onSecondary = Color(0xFF10392A),
    secondaryContainer = Color(0xFF19372F),
    onSecondaryContainer = Color(0xFF8ADBBC),
    tertiary = Color(0xFFF0BC92),
    onTertiary = Color(0xFF4B2B13),
    tertiaryContainer = Color(0xFF3E2B23),
    onTertiaryContainer = Color(0xFFF0BC92),

    error = Color(0xFFFFB4AD),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF522323),
    onErrorContainer = Color(0xFFFFDAD5),

    background = if (isTrueBlack) Color(0xFF000000) else Color(0xFF141418),
    onBackground = Color(0xFFFAFAFC),
    surface = if (isTrueBlack) Color(0xFF141418) else Color(0xFF1C1C21),
    onSurface = Color(0xFFFAFAFC),
    surfaceVariant = Color(0xFF28282F),
    onSurfaceVariant = Color(0xFFC5C5D0),
    surfaceTint = Color(0xFFFAFAFC),
    inverseSurface = Color(0xFFCBCBD6),
    inverseOnSurface = if (isTrueBlack) Color(0xFF000000) else Color(0xFF09090A),

    outline = Color(0xFF9696A2),
    outlineVariant = Color(0xFF44444F),
    scrim = IvyColors.ExtraLightGray.copy(alpha = 0.8f)
).let { scheme -> accent?.let { scheme.withJvyAccent(it, dark = true) } ?: scheme }

private val IvorySurface = Color(0xFFFAFAFC)
private val IvoryInk = Color(0xFF09090A)
