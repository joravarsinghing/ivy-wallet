package com.ivy.design.system

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class JvyDesignTest {
    @Test fun `logo corners scale proportionally instead of turning small logos into circles`() {
        listOf(44f, 56f, 88f).forEach { edge ->
            val outline = JvyShapes.Logo.createOutline(androidx.compose.ui.geometry.Size(edge, edge),
                androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.unit.Density(1f)) as androidx.compose.ui.graphics.Outline.Rounded
            assertEquals(edge * 0.22f, outline.roundRect.topLeftCornerRadius.x, 0.001f)
        }
    }
    @Test fun `spacing has one gutter and a bounded four-eight dp rhythm`() {
        assertEquals(24.dp, JvySpacing.PageGutter)
        assertEquals(8.dp, JvySpacing.Related)
        assertEquals(16.dp, JvySpacing.Group)
        assertEquals(24.dp, JvySpacing.Section)
        assertEquals(16.dp, JvySpacing.ModalMargin)
        assertEquals(12.dp, JvySpacing.ActionInset)
        assertEquals(48.dp, JvySpacing.TouchTarget)
    }
    @Test fun `chart motion has a finite context-specific duration`() {
        assertEquals(360, JvyMotion.ChartUpdateMillis)
        assertTrue(JvyMotion.FeedbackMillis < JvyMotion.ChartUpdateMillis)
    }
    @Test fun `interface, body and label roles use Raleway and money uses Open Sans`() {
        val type = JvyTypography.Material
        listOf(
            type.displayLarge, type.displayMedium, type.displaySmall,
            type.headlineLarge, type.headlineMedium, type.headlineSmall,
            type.titleLarge, type.titleMedium, type.titleSmall,
            type.bodyLarge, type.bodyMedium, type.bodySmall,
            type.labelLarge, type.labelMedium, type.labelSmall,
        ).forEach {
            assertEquals(JvyFonts.Interface, it.fontFamily)
        }
        listOf(JvyTypography.Amount, JvyTypography.AmountLarge, JvyTypography.AmountSmall).forEach {
            assertEquals(JvyFonts.Numbers, it.fontFamily)
        }
    }
    @Test fun `money keeps Open Sans tabular figures and a bounded scale`() {
        assertEquals(JvyFonts.Numbers, JvyTypography.Amount.fontFamily)
        assertEquals("tnum", JvyTypography.Amount.fontFeatureSettings)
        assertEquals(24.sp, JvyTypography.Amount.fontSize)
        assertEquals(32.sp, JvyTypography.AmountLarge.fontSize)
        assertEquals(16.sp, JvyTypography.AmountSmall.fontSize)
        assertEquals(FontWeight.Bold, JvyTypography.Amount.fontWeight)
    }
    @Test fun `body and page sizes come from the shared readable scale`() {
        assertEquals(28.sp, JvyTypography.PageTitle.fontSize)
        assertEquals(36.sp, JvyTypography.PageTitle.lineHeight)
        assertEquals(FontWeight.ExtraBold, JvyTypography.PageTitle.fontWeight)
        assertEquals(24.sp, JvyTypography.SubpageTitle.fontSize)
        assertEquals(32.sp, JvyTypography.SubpageTitle.lineHeight)
        assertEquals(20.sp, JvyTypography.SectionTitle.fontSize)
        assertEquals(18.sp, JvyTypography.CardTitle.fontSize)
        assertEquals(16.sp, JvyTypography.StrongRow.fontSize)
        assertEquals(FontWeight.SemiBold, JvyTypography.StrongRow.fontWeight)
        assertEquals(14.sp, JvyTypography.Material.labelLarge.fontSize)
        assertEquals(FontWeight.Bold, JvyTypography.Button.fontWeight)
        assertEquals(androidx.compose.foundation.shape.RoundedCornerShape(16.dp), JvyShapes.Control)
        assertEquals(androidx.compose.foundation.shape.RoundedCornerShape(20.dp), JvyShapes.Card)
        assertEquals(androidx.compose.foundation.shape.RoundedCornerShape(24.dp), JvyShapes.Sheet)
        assertEquals(16.sp, JvyTypography.Body.fontSize)
        assertEquals(FontWeight.Medium, JvyTypography.Body.fontWeight)
        assertEquals(14.sp, JvyTypography.Supporting.fontSize)
        assertEquals(FontWeight.Medium, JvyTypography.Supporting.fontWeight)
        assertEquals(12.sp, JvyTypography.Label.fontSize)
        assertEquals(FontWeight.SemiBold, JvyTypography.Label.fontWeight)
        assertEquals(JvyShapes.Control, JvyShapes.Material.extraSmall)
        assertEquals(JvyShapes.Control, JvyShapes.Material.small)
        assertEquals(JvyShapes.Card, JvyShapes.Material.medium)
        assertEquals(JvyShapes.Sheet, JvyShapes.Material.large)
    }
    @Test fun `text and financial accent pairs meet AA in light dark and AMOLED`() {
        listOf(ivyLightColorScheme(), ivyDarkColorScheme(false), ivyDarkColorScheme(true)).forEach { color ->
            listOf(color.onSurface to color.surface, color.onBackground to color.background,
                color.onSurfaceVariant to color.surfaceVariant, color.onSurface to color.surfaceVariant,
                color.primary to color.surfaceVariant, color.secondary to color.surfaceVariant, color.error to color.surfaceVariant,
                color.primary to color.surface,
                color.onPrimary to color.primary, color.onPrimaryContainer to color.primaryContainer,
                color.onError to color.error, color.onErrorContainer to color.errorContainer, color.onSecondary to color.secondary,
                color.onSecondaryContainer to color.secondaryContainer, color.secondary to color.surface,
                color.onTertiaryContainer to color.tertiaryContainer, color.tertiary to color.surface,
                color.error to color.surface).forEach { (ink, paper) ->
                assertTrue("Insufficient contrast $ink on $paper: ${contrast(ink, paper)}", contrast(ink, paper) >= 4.5)
            }
            assertTrue(contrast(color.outline, color.surface) >= 3.0)
        }
    }
    @Test fun `Harbour Blue is the shared default and AMOLED retains a black canvas`() {
        val light = ivyLightColorScheme()
        val dark = ivyDarkColorScheme(false)
        val amoled = ivyDarkColorScheme(true)
        assertEquals(Color(0xFF315C88), light.primary)
        assertEquals(Color(0xFFFAFAFC), light.onPrimary)
        assertEquals(Color(0xFFDAE8F8), light.primaryContainer)
        assertEquals(Color(0xFF173B60), light.onPrimaryContainer)
        assertEquals(Color(0xFFA8C9F1), light.inversePrimary)
        assertEquals(Color(0xFFA8C9F1), dark.primary)
        assertEquals(Color(0xFF14344F), dark.onPrimary)
        assertEquals(Color(0xFF25496D), dark.primaryContainer)
        assertEquals(Color(0xFFDCEAFF), dark.onPrimaryContainer)
        assertEquals(Color(0xFF2B527A), dark.inversePrimary)
        assertEquals(dark.primary, amoled.primary)
        assertEquals(Color.Black, amoled.background)
        assertEquals(Color(0xFF141418), amoled.surface)
        assertEquals(Color.Black, amoled.inverseOnSurface)
        assertNotEquals(dark.background, amoled.background)
        assertNotEquals(amoled.background, amoled.surface)
        assertEquals(Color(0xFF315C88), ivyLightColorScheme(null).primary)
        assertEquals(Color(0xFFA8C9F1), ivyDarkColorScheme(false, null).primary)
        assertEquals(Color(0xFFFAFAFC), light.background)
        assertEquals(Color(0xFF09090A), light.onBackground)
        assertEquals(Color(0xFF141418), dark.background)
        assertEquals(Color(0xFF1C1C21), dark.surface)
    }

    @Test fun `an explicit legacy red seed stays a valid custom preference`() {
        val legacy = Color(0xFF9E343D)
        listOf(ivyLightColorScheme(legacy), ivyDarkColorScheme(false, legacy), ivyDarkColorScheme(true, legacy))
            .forEach { scheme ->
                assertNotEquals(Color(0xFF315C88), scheme.primary)
                assertNotEquals(Color(0xFFA8C9F1), scheme.primary)
            }
    }

    @Test fun `warning roles are separate from error and debt and meet AA`() {
        listOf(
            JvyWarningPalette.Light to ivyLightColorScheme(),
            JvyWarningPalette.Dark to ivyDarkColorScheme(false),
            JvyWarningPalette.Dark to ivyDarkColorScheme(true),
        ).forEach { (warning, scheme) ->
            assertNotEquals(scheme.error, warning.warning)
            assertNotEquals(scheme.tertiary, warning.warning)
            assertTrue(contrast(warning.warning, scheme.surface) >= 4.5)
            assertTrue(contrast(warning.warning, scheme.surfaceVariant) >= 4.5)
            assertTrue(contrast(warning.onWarning, warning.warning) >= 4.5)
            assertTrue(contrast(warning.onWarningContainer, warning.warningContainer) >= 4.5)
            assertTrue(contrast(warning.warningContainer, scheme.surface) >= 1.0)
        }
    }

    @Test fun `chart palette stays purple green red regardless of accent`() {
        assertEquals(Color(0xFF5C3DF5), JvyChartColors.Light.balance)
        assertEquals(Color(0xFF008663), JvyChartColors.Light.income)
        assertEquals(Color(0xFFE0264B), JvyChartColors.Light.spending)
        assertEquals(Color(0xFF9265FF), JvyChartColors.Dark.balance)
        assertEquals(Color(0xFF14CC9E), JvyChartColors.Dark.income)
        assertEquals(Color(0xFFFF4060), JvyChartColors.Dark.spending)
    }

    private fun contrast(a: Color, b: Color): Double {
        fun luminance(c: Color): Double {
            fun channel(v: Float) = if (v <= 0.04045f) v.toDouble() / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
            return channel(c.red) * 0.2126 + channel(c.green) * 0.7152 + channel(c.blue) * 0.0722
        }
        return (maxOf(luminance(a), luminance(b)) + 0.05) / (minOf(luminance(a), luminance(b)) + 0.05)
    }

    @Test fun `vivid chart outlines meet nontext contrast on every insight surface`() {
        listOf(ivyLightColorScheme() to JvyChartColors.Light,
            ivyDarkColorScheme(false) to JvyChartColors.Dark,
            ivyDarkColorScheme(true) to JvyChartColors.Dark).forEach { (scheme, palette) ->
            listOf(palette.balance, palette.income, palette.spending).forEach { ink ->
                assertTrue("Plot $ink on ${scheme.surfaceVariant}", contrast(ink, scheme.surfaceVariant) >= 3.0)
            }
        }
    }
}
