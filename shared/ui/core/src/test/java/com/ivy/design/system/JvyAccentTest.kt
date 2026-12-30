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

    @Test fun selectionAndDialogRolesKeepReadableForegroundsWithCustomAccents() {
        val seeds = listOf(
            Color(0xFFF2C94C), Color(0xFF7B1FA2), Color(0xFF00A86B), Color(0xFFE91E63),
            Color.Black, Color.White, Color(0xFF487CCC), Color(0xFF315C88),
        )
        seeds.forEach { seed ->
            listOf(ivyLightColorScheme(seed), ivyDarkColorScheme(false, seed), ivyDarkColorScheme(true, seed)).forEach { scheme ->
                val pairs = listOf(
                    // selected navigation / chip / switch / filled button
                    scheme.primary to scheme.onPrimary,
                    scheme.onPrimary to scheme.primary,
                    // unselected navigation / chip / dialog body
                    scheme.onSurfaceVariant to scheme.surface,
                    scheme.onSurface to scheme.surface,
                    scheme.onSurface to scheme.surfaceVariant,
                    // selection container (accent dialog previews) and semantic status controls
                    scheme.onPrimaryContainer to scheme.primaryContainer,
                    scheme.onSecondaryContainer to scheme.secondaryContainer,
                    scheme.onErrorContainer to scheme.errorContainer,
                    scheme.onSecondary to scheme.secondary,
                    // outlined / text buttons and links on surfaces
                    scheme.primary to scheme.background,
                    scheme.primary to scheme.surfaceVariant,
                )
                pairs.forEach { (foreground, background) ->
                    val ratio = accentContrast(foreground, background)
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
