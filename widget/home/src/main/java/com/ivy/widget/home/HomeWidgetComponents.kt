package com.ivy.widget.home

import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.background
import androidx.glance.appwidget.cornerRadius
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.height
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.ivy.design.system.JvyWidgetDesign
import com.ivy.wallet.ui.theme.findContrastTextColor

/** Shared header used by every linked Home widget. */
@androidx.compose.runtime.Composable
internal fun WidgetHeader(
    title: String,
    configure: Intent,
    palette: WidgetPalette,
    dense: Boolean,
) {
    val context = LocalContext.current
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(
                color = widgetColor(palette.onSurfaceVariant),
                fontSize = JvyWidgetDesign.Meta.fontSize,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Box(
            modifier = GlanceModifier.size(if (dense) 26.dp else 30.dp)
                .clickable(actionStartActivity(configure)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.jvy_home_widget_settings),
                contentDescription = context.getString(R.string.home_widget_configure),
                modifier = GlanceModifier.size(if (dense) 14.dp else 16.dp),
                colorFilter = ColorFilter.tint(widgetColor(palette.onSurfaceVariant)),
            )
        }
    }
}

@androidx.compose.runtime.Composable
internal fun WidgetPill(
    text: String,
    color: Int,
    modifier: GlanceModifier = GlanceModifier,
) {
    Text(
        text = text,
        modifier = modifier
            .background(Color(color).copy(alpha = 0.14f))
            .cornerRadius(8.dp)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        style = TextStyle(
            color = widgetColor(color),
            fontSize = JvyWidgetDesign.Meta.fontSize,
            fontWeight = FontWeight.Bold,
        ),
        maxLines = 1,
    )
}

@androidx.compose.runtime.Composable
internal fun WidgetBadge(
    text: String,
    color: Int,
    modifier: GlanceModifier = GlanceModifier,
    size: Dp = 26.dp,
) {
    val foreground = findContrastTextColor(Color(color))
    Box(
        modifier = modifier.size(size).background(Color(color)).cornerRadius(size / 2),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text.trim().take(1).uppercase().ifEmpty { "•" },
            style = TextStyle(
                color = androidx.glance.unit.ColorProvider(foreground),
                fontSize = JvyWidgetDesign.Meta.fontSize,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
    }
}

@androidx.compose.runtime.Composable
internal fun WidgetDivider(palette: WidgetPalette) {
    Box(
        GlanceModifier.fillMaxWidth().height(1.dp)
            .background(Color(palette.outlineVariant).copy(alpha = JvyWidgetDesign.DividerAlpha)),
    ) {}
}

@androidx.compose.runtime.Composable
internal fun WidgetMetric(
    label: String,
    value: String,
    valueColor: Int,
    palette: WidgetPalette,
    modifier: GlanceModifier = GlanceModifier,
    valueSize: TextUnit = JvyWidgetDesign.Value.fontSize,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = TextStyle(color = widgetColor(palette.onSurfaceVariant), fontSize = JvyWidgetDesign.Meta.fontSize),
            maxLines = 1,
        )
        Text(
            text = value,
            style = TextStyle(color = widgetColor(valueColor), fontSize = valueSize, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

@androidx.compose.runtime.Composable
internal fun WidgetMessage(text: String, palette: WidgetPalette) {
    Text(
        text = text,
        style = TextStyle(color = widgetColor(palette.onSurfaceVariant), fontSize = JvyWidgetDesign.Label.fontSize),
        maxLines = 2,
    )
}

internal fun widgetColor(argb: Int): ColorProvider =
    androidx.glance.unit.ColorProvider(Color(argb))

internal fun widgetHeroSize(size: DpSize, dense: Boolean): TextUnit = when {
    dense -> JvyWidgetDesign.SmallHero.fontSize
    size.height >= 150.dp && size.width >= 220.dp -> JvyWidgetDesign.Hero.fontSize
    else -> JvyWidgetDesign.CompactHero.fontSize
}
