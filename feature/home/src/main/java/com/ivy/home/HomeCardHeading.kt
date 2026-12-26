package com.ivy.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.JvyWidgetDesign
import com.ivy.wallet.ui.theme.findContrastTextColor

/** Keep card actions from squeezing headings and date captions at enlarged text. */
@Composable
internal fun HomeCardHeading(
    heading: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit,
) {
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(JvyWidgetDesign.HeroGap)) {
            heading()
            Row(Modifier.align(Alignment.End)) { action() }
        }
    } else {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(JvyWidgetDesign.RowGap)) {
            Column(Modifier.weight(1f)) { heading() }
            action()
        }
    }
}

/** Small status chip shared by the Home cards and mirrored by the Glance widgets. */
@Composable
internal fun HomeWidgetPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    container: Color = color.copy(alpha = 0.12f),
) {
    Text(
        text = text,
        modifier = modifier
            .background(container, JvyShapes.Marker)
            .padding(horizontal = JvyWidgetDesign.RowGap, vertical = JvyWidgetDesign.HeroGap / 2),
        style = JvyWidgetDesign.Meta,
        color = color,
        maxLines = 1,
    )
}

@Composable
internal fun HomeWidgetMetric(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            text = label,
            style = JvyWidgetDesign.Meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = JvyWidgetDesign.Value,
            color = valueColor,
            maxLines = 2,
        )
    }
}

@Composable
internal fun HomeWidgetDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = JvyWidgetDesign.DividerAlpha),
    )
}

@Composable
internal fun HomeWidgetBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = JvyWidgetDesign.BadgeSize,
) {
    val foreground = findContrastTextColor(color)
    Box(
        modifier = modifier.size(size).background(color, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text.trim().take(1).uppercase().ifEmpty { "•" },
            style = JvyWidgetDesign.Meta,
            color = foreground,
            maxLines = 1,
        )
    }
}
