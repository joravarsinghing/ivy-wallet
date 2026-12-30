package com.ivy.design.system

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Genuine warning states (for example a stale cache or pending action) use this semantic role.
 * Warning is deliberately separate from error and from tertiary/debt.
 */
@Immutable
data class JvyWarningPalette(
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
) {
    companion object {
        val Light = JvyWarningPalette(
            warning = Color(0xFF805200),
            onWarning = Color(0xFFFAFAFC),
            warningContainer = Color(0xFFFFF1D3),
            onWarningContainer = Color(0xFF6B4400),
        )
        val Dark = JvyWarningPalette(
            warning = Color(0xFFF5C26B),
            onWarning = Color(0xFF482C00),
            warningContainer = Color(0xFF42321A),
            onWarningContainer = Color(0xFFFFE0AA),
        )
    }
}

val LocalJvyWarningPalette = staticCompositionLocalOf { JvyWarningPalette.Light }
