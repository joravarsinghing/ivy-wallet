package com.ivy.design.system

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** Preserve the chosen hue while keeping the small identifying glyph visible in either theme. */
fun readableAccent(chosen: Color, surface: Color, minimumContrast: Float = 3f): Color {
    val opaque = chosen.compositeOver(surface)
    fun contrast(ink: Color): Float = (maxOf(ink.luminance(), surface.luminance()) + .05f) /
        (minOf(ink.luminance(), surface.luminance()) + .05f)
    if (contrast(opaque) >= minimumContrast) return opaque
    val endpoint = if (surface.luminance() < .179f) Color.White else Color.Black
    return (1..10).asSequence().map { lerp(opaque, endpoint, it / 10f) }.firstOrNull { contrast(it) >= minimumContrast } ?: endpoint
}
