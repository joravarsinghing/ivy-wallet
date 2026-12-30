package com.ivy.design.system

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ivy.ui.R

/** Ivy's original type families, shared by the legacy and Material presentations. */
object JvyFonts {
    val Interface = FontFamily(
        Font(R.font.raleway_regular, FontWeight.Normal),
        Font(R.font.raleway_medium, FontWeight.Medium),
        Font(R.font.raleway_semibold, FontWeight.SemiBold),
        Font(R.font.raleway_bold, FontWeight.Bold),
        Font(R.font.raleway_extrabold, FontWeight.ExtraBold),
        Font(R.font.raleway_black, FontWeight.Black),
    )
    val Numbers = FontFamily(
        Font(R.font.opensans_regular, FontWeight.Normal),
        Font(R.font.opensans_regular, FontWeight.Medium),
        Font(R.font.opensans_semibold, FontWeight.SemiBold),
        Font(R.font.opensans_bold, FontWeight.Bold),
        Font(R.font.opensans_extrabold, FontWeight.ExtraBold),
    )
}

object JvyTypography {
    private fun interfaceStyle(size: Int, line: Int, weight: FontWeight) = TextStyle(
        fontFamily = JvyFonts.Interface, fontWeight = weight,
        fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp,
    )
    val PageTitle = interfaceStyle(28, 36, FontWeight.ExtraBold)
    val SubpageTitle = interfaceStyle(24, 32, FontWeight.Bold)
    val SectionTitle = interfaceStyle(20, 28, FontWeight.Bold)
    val CardTitle = interfaceStyle(18, 24, FontWeight.Bold)
    val StrongRow = interfaceStyle(16, 24, FontWeight.SemiBold)
    val Body = interfaceStyle(16, 24, FontWeight.Medium)
    val Supporting = interfaceStyle(14, 20, FontWeight.Medium)
    val Button = interfaceStyle(14, 20, FontWeight.Bold)
    val Caption = interfaceStyle(12, 16, FontWeight.SemiBold)
    /** Legacy alias for short metadata; the same 12/16 caption role. */
    val Label = Caption
    val Amount = TextStyle(fontFamily = JvyFonts.Numbers, fontSize = 24.sp, lineHeight = 32.sp,
        fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum", letterSpacing = 0.sp)
    val AmountLarge = Amount.copy(fontSize = 32.sp, lineHeight = 40.sp)
    val AmountSmall = Amount.copy(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
    val Material = Typography(
        displayLarge = PageTitle, displayMedium = PageTitle, displaySmall = PageTitle,
        headlineLarge = PageTitle, headlineMedium = SubpageTitle, headlineSmall = SubpageTitle,
        titleLarge = SectionTitle, titleMedium = CardTitle, titleSmall = StrongRow,
        bodyLarge = Body, bodyMedium = Body, bodySmall = Supporting,
        labelLarge = Button, labelMedium = Caption, labelSmall = Caption,
    )
}

object JvyShapes {
    val Logo = RoundedCornerShape(percent = 22)
    val Marker = RoundedCornerShape(8.dp)
    val Control = RoundedCornerShape(16.dp)
    val Card = RoundedCornerShape(20.dp)
    val Sheet = RoundedCornerShape(24.dp)
    val Material = Shapes(extraSmall = Control, small = Control, medium = Card, large = Sheet, extraLarge = Sheet)
}

/** One rhythm for layout ownership; don't add a second gutter inside a padded host. */
object JvySpacing {
    val Tight = 4.dp
    val Related = 8.dp
    val Group = 16.dp
    val Section = 24.dp
    val PageGutter = 24.dp
    val ModalMargin = 16.dp
    val ActionInset = 12.dp
    val TouchTarget = 48.dp
}

object JvyMotion {
    const val FeedbackMillis = 160
    const val TransitionMillis = 240
    const val ChartUpdateMillis = 360
    const val PressedScale = 0.985f
}

/** Semantic financial accents, not replacements for the user's category/account colors. */
object JvyFinanceColors {
    @Composable fun asset(): Color = MaterialTheme.colorScheme.secondary
    @Composable fun assetSurface(): Color = MaterialTheme.colorScheme.secondaryContainer
    @Composable fun debt(): Color = MaterialTheme.colorScheme.tertiary
    @Composable fun debtSurface(): Color = MaterialTheme.colorScheme.tertiaryContainer
}

/** Warning role for genuine warning states; never used for debt or errors. */
object JvyWarningColors {
    @Composable fun warning(): Color = LocalJvyWarningPalette.current.warning
    @Composable fun onWarning(): Color = LocalJvyWarningPalette.current.onWarning
    @Composable fun container(): Color = LocalJvyWarningPalette.current.warningContainer
    @Composable fun onContainer(): Color = LocalJvyWarningPalette.current.onWarningContainer
}

/** Unchanged transparent artwork on white, with a shared proportional runtime corner mask. */
@Composable
fun JvyLogo(modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.jvy_wallet_logo), "Jvy Wallet logo",
        modifier.clip(JvyShapes.Logo).background(Color.White), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
}

@Composable
fun JvyButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
              colors: ButtonColors = ButtonDefaults.buttonColors(), content: @Composable RowScope.() -> Unit) {
    androidx.compose.material3.Button(onClick, modifier.heightIn(min = JvySpacing.TouchTarget), enabled, shape = JvyShapes.Control, colors = colors, content = content)
}

@Composable
fun JvyOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                      colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
                      contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) {
    androidx.compose.material3.OutlinedButton(onClick, modifier.heightIn(min = JvySpacing.TouchTarget), enabled, shape = JvyShapes.Control, colors = colors, contentPadding = contentPadding, content = content)
}

@Composable
fun JvyTextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                  content: @Composable RowScope.() -> Unit) {
    androidx.compose.material3.TextButton(onClick, modifier.heightIn(min = JvySpacing.TouchTarget), enabled, shape = JvyShapes.Control, content = content)
}

/** Shared filter/selection chip palette: selected state follows the user's accent with themed foreground. */
@Composable
fun jvyFilterChipColors(): SelectableChipColors {
    val colors = MaterialTheme.colorScheme
    return FilterChipDefaults.filterChipColors(
        containerColor = colors.surfaceVariant,
        labelColor = colors.onSurface,
        iconColor = colors.onSurface,
        selectedContainerColor = colors.primary,
        selectedLabelColor = colors.onPrimary,
        selectedLeadingIconColor = colors.onPrimary,
        selectedTrailingIconColor = colors.onPrimary,
    )
}

/** Shared Material3 switch: primary/onPrimary checked, outlined unchecked, 48dp touch target. */
@Composable
fun JvySwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.heightIn(min = JvySpacing.TouchTarget),
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            checkedBorderColor = MaterialTheme.colorScheme.primary,
            checkedIconColor = MaterialTheme.colorScheme.primary,
            uncheckedThumbColor = MaterialTheme.colorScheme.outline,
            uncheckedTrackColor = MaterialTheme.colorScheme.surface,
            uncheckedBorderColor = MaterialTheme.colorScheme.outline,
            uncheckedIconColor = MaterialTheme.colorScheme.outline,
            disabledCheckedThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            disabledCheckedTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
            disabledCheckedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
            disabledUncheckedThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            disabledUncheckedTrackColor = MaterialTheme.colorScheme.surface,
            disabledUncheckedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
        ),
    )
}

/** Icon-only square control matching the neutral outlined/chip surface used by adjacent controls. */
@Composable
fun JvyOutlinedIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(JvySpacing.TouchTarget),
        enabled = enabled,
        shape = JvyShapes.Control,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content)
    }
}
