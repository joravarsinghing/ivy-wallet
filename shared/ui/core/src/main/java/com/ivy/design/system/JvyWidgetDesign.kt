package com.ivy.design.system

import androidx.compose.ui.unit.dp

/**
 * Shared presentation contract for Jvy Home cards and Android home-screen widgets.
 *
 * Both surfaces use these roles so a widget card has the same hierarchy everywhere:
 * short title, one prominent figure, muted supporting metadata, compact metrics,
 * and a thin visual/progress area. Financial meanings stay in the owning reducer.
 */
object JvyWidgetDesign {
    val CardPadding = JvySpacing.Group
    val CompactPadding = 12.dp
    val RowGap = JvySpacing.Related
    val SectionGap = JvySpacing.Group
    val HeroGap = 4.dp
    val ProgressHeight = 6.dp
    val ThinProgressHeight = 4.dp
    val BadgeSize = 28.dp
    val BadgeGlyphSize = 16.dp
    val DividerAlpha = 0.55f

    val Title = JvyTypography.SectionTitle
    val CompactTitle = JvyTypography.Material.titleMedium
    val Hero = JvyTypography.Amount
    val CompactHero = JvyTypography.SectionTitle
    val SmallHero = JvyTypography.AmountSmall
    val Value = JvyTypography.AmountSmall
    val Label = JvyTypography.Supporting
    val Meta = JvyTypography.Label
    val Action = JvyTypography.Material.labelLarge
}
