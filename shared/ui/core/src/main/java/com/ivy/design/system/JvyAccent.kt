package com.ivy.design.system

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** Opaque sRGB seed. An absent value uses the built-in Jvy palette. */
val LocalJvyAccent = staticCompositionLocalOf<Color?> { null }

fun parseJvyAccent(value: String?): Color? {
    val hex = value?.trim()?.removePrefix("#") ?: return null
    if (hex.length != 6 || hex.any { it !in "0123456789abcdefABCDEF" }) return null
    return Color(0xFF000000 or (hex.toLongOrNull(16) ?: return null))
}

internal fun ColorScheme.withJvyAccent(seed: Color, dark: Boolean): ColorScheme {
    val accent = seed.copy(alpha = 1f)
    val toward = if (dark) Color.White else Color.Black
    val opposite = if (dark) Color.Black else Color.White
    // Include legacy card backgrounds and Material selection surfaces.
    val surfaces = listOf(background, surface, surfaceVariant,
        if (dark) Color(0xFF353539) else Color(0xFFECECF0))
    val primary = accessibleAccent(accent, toward, surfaces)
    val container = lerp(surfaceVariant, accent, if (dark) 0.24f else 0.16f)
    return copy(
        primary = primary,
        onPrimary = if (accentContrast(Color.White, primary) >= accentContrast(Color.Black, primary))
            Color.White else Color.Black,
        primaryContainer = container,
        onPrimaryContainer = accessibleAccent(accent, toward, listOf(container)),
        inversePrimary = accessibleAccent(accent, opposite, listOf(inverseSurface)),
    )
}

private fun accessibleAccent(seed: Color, toward: Color, surfaces: List<Color>): Color {
    if (surfaces.all { accentContrast(seed, it) >= 4.5 }) return seed
    var low = 0f
    var high = 1f
    repeat(16) {
        val mid = (low + high) / 2f
        if (surfaces.all { accentContrast(lerp(seed, toward, mid), it) >= 4.55 }) high = mid else low = mid
    }
    return lerp(seed, toward, high)
}

internal fun accentContrast(first: Color, second: Color): Double {
    val a = first.luminance().toDouble()
    val b = second.luminance().toDouble()
    return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
}
