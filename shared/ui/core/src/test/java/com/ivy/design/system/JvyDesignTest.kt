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
    @Test fun `all Material roles retain Ivy's interface family`() {
        val type = JvyTypography.Material
        listOf(type.displayLarge, type.displayMedium, type.displaySmall,
            type.headlineLarge, type.headlineMedium, type.headlineSmall,
            type.titleLarge, type.titleMedium, type.titleSmall,
            type.bodyLarge, type.bodyMedium, type.bodySmall,
            type.labelLarge, type.labelMedium, type.labelSmall).forEach {
            assertEquals(JvyFonts.Interface, it.fontFamily)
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
        assertEquals(20.sp, JvyTypography.SectionTitle.fontSize)
        assertEquals(14.sp, JvyTypography.Material.labelLarge.fontSize)
        assertEquals(androidx.compose.foundation.shape.RoundedCornerShape(16.dp), JvyShapes.Control)
        assertEquals(androidx.compose.foundation.shape.RoundedCornerShape(20.dp), JvyShapes.Card)
        assertEquals(androidx.compose.foundation.shape.RoundedCornerShape(24.dp), JvyShapes.Sheet)
        assertEquals(16.sp, JvyTypography.Body.fontSize)
        assertEquals(14.sp, JvyTypography.Supporting.fontSize)
        assertEquals(12.sp, JvyTypography.Label.fontSize)
        assertEquals(JvyShapes.Control, JvyShapes.Material.extraSmall)
        assertEquals(JvyShapes.Control, JvyShapes.Material.small)
        assertEquals(JvyShapes.Card, JvyShapes.Material.medium)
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
    @Test fun `red accent is shared across dark themes and AMOLED retains a black canvas`() {
        val dark = ivyDarkColorScheme(false)
        val amoled = ivyDarkColorScheme(true)
        assertEquals(Color(0xFF9E343D), ivyLightColorScheme().primary)
        assertEquals(Color(0xFFFFAAA9), dark.primary)
        assertEquals(dark.primary, amoled.primary)
        assertEquals(Color.Black, amoled.background)
        assertNotEquals(dark.background, amoled.background)
        assertNotEquals(amoled.background, amoled.surface)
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
