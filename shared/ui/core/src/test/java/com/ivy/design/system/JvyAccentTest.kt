package com.ivy.design.system

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JvyAccentTest {
    @Test fun acceptsOpaqueSixDigitColors() {
        assertEquals(Color(0xFF48AFCC), parseJvyAccent(" #48afCC "))
        assertEquals(Color.Black, parseJvyAccent("000000"))
        listOf(null, "", "#FFF", "#00000000", "#ZZZZZZ").forEach { assertNull(parseJvyAccent(it)) }
    }

    @Test fun customAccentsKeepTextReadableInEveryTheme() {
        val channels = (0..255 step 17).toList()
        for (red in channels) for (green in channels) for (blue in channels) {
            val seed = Color(red, green, blue)
            listOf(ivyLightColorScheme(seed), ivyDarkColorScheme(false, seed), ivyDarkColorScheme(true, seed))
                .forEach { scheme ->
                    val pairs = listOf(
                        scheme.primary to scheme.surface,
                        scheme.primary to scheme.background,
                        scheme.primary to scheme.surfaceVariant,
                        scheme.onPrimary to scheme.primary,
                        scheme.onPrimaryContainer to scheme.primaryContainer,
                        scheme.inversePrimary to scheme.inverseSurface,
                    )
                    pairs.forEach { (foreground, background) ->
                        val ratio = accentContrast(Color(foreground.toArgb()), Color(background.toArgb()))
                        assertTrue("$seed produced $ratio for $foreground on $background", ratio >= 4.5)
                    }
                }
        }
    }

    @Test fun customAccentPreservesSurfacesAndFinancialSemanticColors() {
        val baseline = ivyDarkColorScheme(true)
        val custom = ivyDarkColorScheme(true, Color.Blue)
        assertEquals(baseline.background, custom.background)
        assertEquals(baseline.surface, custom.surface)
        assertEquals(baseline.error, custom.error)
        assertEquals(baseline.secondary, custom.secondary)
        assertEquals(baseline.tertiary, custom.tertiary)
    }
}
