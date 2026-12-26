package com.ivy.widget.home

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.ivyDarkColorScheme
import com.ivy.design.system.ivyLightColorScheme
import com.ivy.domain.AppStarter
import com.ivy.ui.money.formatDecimalMoney
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.CancellationException

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface HomeWidgetEntryPoint {
    fun homeWidgetRepository(): HomeWidgetRepository
    fun appStarter(): AppStarter
    fun ivyDataStore(): com.ivy.wallet.io.persistence.datastore.IvyDataStore
}

internal fun homeWidgetDependencies(context: Context): HomeWidgetEntryPoint =
    EntryPointAccessors.fromApplication(context.applicationContext, HomeWidgetEntryPoint::class.java)

class JvyHomeWidget(
    private val defaultCard: HomeWidgetCardId,
) : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: androidx.glance.GlanceId) {
        val dependencies = homeWidgetDependencies(context)
        val repository = dependencies.homeWidgetRepository()
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val configure = HomeWidgetConfigurationActivity.intent(context, widgetId)
        val open = dependencies.appStarter().getRootIntent()
        provideContent {
            val prefs = currentState<Preferences>()
            val settings = HomeWidgetSettings.from(prefs)
            val revision = prefs[HomeWidgetSettings.refreshKey]
            var data by remember(settings.cardId, settings.range, settings.layout, revision) {
                mutableStateOf<HomeWidgetData>(HomeWidgetData.Loading)
            }
            LaunchedEffect(settings.cardId, settings.range, settings.layout, revision) {
                data = try {
                    repository.load(settings, defaultCard)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    HomeWidgetData.Unavailable
                }
            }
            JvyHomeWidgetContent(settings, defaultCard, data, configure, open)
        }
    }
}

class MoneyTrendsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = JvyHomeWidget(HomeWidgetCardId.MONEY_TRENDS)
}

class SpendingBreakdownWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = JvyHomeWidget(HomeWidgetCardId.SPENDING_BREAKDOWN)
}

class RecentActivityWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = JvyHomeWidget(HomeWidgetCardId.RECENT_ACTIVITY)
}

class AccountSummaryWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = JvyHomeWidget(HomeWidgetCardId.ACCOUNT_SUMMARY)
}

class SafeToSpendWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = JvyHomeWidget(HomeWidgetCardId.SAFE_TO_SPEND)
}

class MoneyComingUpWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = JvyHomeWidget(HomeWidgetCardId.MONEY_COMING_UP)
}

class SavedReportsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = JvyHomeWidget(HomeWidgetCardId.SAVED_REPORTS)
}

class WealthScoreWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = JvyHomeWidget(HomeWidgetCardId.FINANCIAL_HEALTH)
}

@Composable
internal fun JvyHomeWidgetContent(
    settings: HomeWidgetSettings,
    defaultCard: HomeWidgetCardId,
    data: HomeWidgetData,
    configure: Intent,
    open: Intent,
) {
    val context = LocalContext.current
    val systemDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    val dark = when (settings.theme) {
        HomeWidgetTheme.SYSTEM -> systemDark
        HomeWidgetTheme.LIGHT -> false
        HomeWidgetTheme.DARK, HomeWidgetTheme.AMOLED -> true
    }
    val colors: ColorScheme = when (settings.theme) {
        HomeWidgetTheme.SYSTEM -> if (Build.VERSION.SDK_INT >= 31) {
            if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else if (systemDark) ivyDarkColorScheme(false) else ivyLightColorScheme()
        HomeWidgetTheme.LIGHT -> ivyLightColorScheme()
        HomeWidgetTheme.DARK -> ivyDarkColorScheme(false)
        HomeWidgetTheme.AMOLED -> ivyDarkColorScheme(true)
    }
    val palette = WidgetPalette.from(colors, amoled = settings.theme == HomeWidgetTheme.AMOLED, dark = dark)
    val size = LocalSize.current
    val dense = size.height < 96.dp || size.width < 140.dp
    val pad = if (dense) 8.dp else 12.dp
    val surface = Color(palette.background).copy(alpha = 1f - settings.transparency / 100f)
    val foreground = widgetColor(palette.onSurface)
    val secondary = widgetColor(palette.onSurfaceVariant)
    val card = (data as? HomeWidgetData.Ready)?.card ?: settings.cardId ?: defaultCard

    Column(
        modifier = GlanceModifier.fillMaxSize().appWidgetBackground()
            .background(surface)
            .cornerRadius(R.dimen.jvy_home_widget_corner_radius)
            .padding(horizontal = pad, vertical = if (dense) 7.dp else 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalAlignment = Alignment.Start,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = card.title,
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(
                    color = foreground,
                    fontSize = JvyTypography.Label.fontSize,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Box(
                modifier = GlanceModifier.size(32.dp).clickable(actionStartActivity(configure)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.jvy_home_widget_settings),
                    contentDescription = context.getString(R.string.home_widget_configure),
                    modifier = GlanceModifier.size(18.dp),
                    colorFilter = ColorFilter.tint(secondary),
                )
            }
        }
        Column(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight().clickable(actionStartActivity(open)),
            horizontalAlignment = Alignment.Start,
        ) {
            when (data) {
                HomeWidgetData.Loading -> Text(
                    context.getString(R.string.home_widget_loading),
                    style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize),
                    maxLines = 1,
                )
                HomeWidgetData.HiddenBySecurity -> Text(
                    context.getString(R.string.home_widget_hidden_security),
                    style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize),
                    maxLines = 2,
                )
                HomeWidgetData.Unavailable -> Text(
                    context.getString(R.string.home_widget_unavailable),
                    style = TextStyle(color = widgetColor(palette.error), fontSize = JvyTypography.Label.fontSize),
                    maxLines = 2,
                )
                is HomeWidgetData.HiddenOnHome -> Text(
                    context.getString(R.string.home_widget_hidden_on_home),
                    style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize),
                    maxLines = 2,
                )
                is HomeWidgetData.Ready -> WidgetReadyContent(
                    state = data,
                    settings = settings,
                    palette = palette,
                    size = size,
                    dense = dense,
                    context = context,
                )
            }
        }
    }
}

@Composable
private fun WidgetReadyContent(
    state: HomeWidgetData.Ready,
    settings: HomeWidgetSettings,
    palette: WidgetPalette,
    size: DpSize,
    dense: Boolean,
    context: Context,
) {
    val layout = when (settings.layout) {
        HomeWidgetLayout.AUTO -> if (dense) HomeWidgetLayout.COMPACT else HomeWidgetLayout.DETAILS
        else -> settings.layout
    }
    when (state.card) {
        HomeWidgetCardId.MONEY_TRENDS -> TrendsWidget(state, layout, palette, size, context)
        HomeWidgetCardId.SPENDING_BREAKDOWN -> SpendingWidget(state, layout, palette, size, context)
        HomeWidgetCardId.RECENT_ACTIVITY -> RecentWidget(state, layout, palette, size, context)
        HomeWidgetCardId.ACCOUNT_SUMMARY -> AccountsWidget(state, layout, palette, size, context)
        HomeWidgetCardId.SAFE_TO_SPEND -> SafeToSpendWidget(state, layout, palette, size, context)
        HomeWidgetCardId.MONEY_COMING_UP -> MoneyComingUpWidget(state, layout, palette, size, context)
        HomeWidgetCardId.SAVED_REPORTS -> SavedReportsWidget(state, layout, palette, size, context)
        HomeWidgetCardId.FINANCIAL_HEALTH -> WealthWidget(state, layout, palette, size, context)
    }
}

@Composable
private fun TrendsWidget(
    state: HomeWidgetData.Ready,
    layout: HomeWidgetLayout,
    palette: WidgetPalette,
    size: DpSize,
    context: Context,
) {
    val foreground = widgetColor(palette.onSurface)
    val secondary = widgetColor(palette.onSurfaceVariant)
    val points = state.trendPoints
    val latest = points.lastOrNull { it.observed }
    if (latest == null && points.isEmpty()) {
        Text(context.getString(R.string.home_widget_trend_empty), style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 2)
        return
    }
    if (layout == HomeWidgetLayout.CHART || (!denseSize(size) && layout != HomeWidgetLayout.COMPACT)) {
        val chartHeight = if (size.height > 165.dp) 78.dp else 48.dp
        val bitmap = HomeWidgetCharts.trend(
            points, state.trendMetrics, palette,
            widthPx = widthPx(context, size, 24), heightPx = heightPx(context, chartHeight),
        )
        if (bitmap != null) {
            Image(
                provider = ImageProvider(bitmap),
                contentDescription = "Balance trend chart",
                modifier = GlanceModifier.fillMaxWidth().height(chartHeight),
            )
        }
    }
    if (layout != HomeWidgetLayout.CHART || size.height >= 130.dp) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(context.getString(R.string.home_widget_balance), style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 1)
                Text(
                    formatDecimalMoney(latest?.balance ?: state.totalBalance, state.currency),
                    style = TextStyle(color = foreground, fontSize = if (denseSize(size)) JvyTypography.AmountSmall.fontSize else JvyTypography.SectionTitle.fontSize, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
            if (layout != HomeWidgetLayout.COMPACT && !denseSize(size)) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${context.getString(R.string.home_widget_income)} ${formatDecimalMoney(state.income, state.currency)}",
                        style = TextStyle(color = widgetColor(palette.income), fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                    )
                    Text(
                        "${context.getString(R.string.home_widget_spent)} ${formatDecimalMoney(state.expenses, state.currency)}",
                        style = TextStyle(color = widgetColor(palette.expense), fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SpendingWidget(
    state: HomeWidgetData.Ready,
    layout: HomeWidgetLayout,
    palette: WidgetPalette,
    size: DpSize,
    context: Context,
) {
    val foreground = widgetColor(palette.onSurface)
    val secondary = widgetColor(palette.onSurfaceVariant)
    if (state.spendingRows.isEmpty()) {
        Text(context.getString(R.string.home_widget_spending_empty), style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 2)
        return
    }
    if (layout == HomeWidgetLayout.CHART || (layout != HomeWidgetLayout.COMPACT && !denseSize(size))) {
        val chartSize = if (size.height > 170.dp) 78.dp else 48.dp
        val bitmap = HomeWidgetCharts.spending(
            state.spendingRows, palette,
            widthPx = dp(context, chartSize), heightPx = dp(context, chartSize),
        )
        if (bitmap != null) {
            Box(modifier = GlanceModifier.fillMaxWidth().height(chartSize), contentAlignment = Alignment.Center) {
                Image(
                    provider = ImageProvider(bitmap),
                    contentDescription = "Spending breakdown donut chart",
                    modifier = GlanceModifier.size(chartSize),
                )
            }
        }
    }
    if (layout != HomeWidgetLayout.CHART || size.height >= 130.dp) {
        Text(
            formatDecimalMoney(state.spendingTotal, state.currency),
            style = TextStyle(color = foreground, fontSize = if (denseSize(size)) JvyTypography.AmountSmall.fontSize else JvyTypography.SectionTitle.fontSize, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
    if (layout != HomeWidgetLayout.COMPACT && layout != HomeWidgetLayout.CHART) {
        val maxRows = if (size.height > 170.dp) 3 else 1
        state.spendingRows.take(maxRows).forEach { row ->
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = GlanceModifier.size(7.dp).background(Color(row.color)).cornerRadius(4.dp)) {}
                Spacer(GlanceModifier.width(5.dp))
                Text(
                    row.label,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize),
                    maxLines = 1,
                )
                Text(
                    formatDecimalMoney(row.amount, state.currency),
                    style = TextStyle(color = foreground, fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun RecentWidget(
    state: HomeWidgetData.Ready,
    layout: HomeWidgetLayout,
    palette: WidgetPalette,
    size: DpSize,
    context: Context,
) {
    val foreground = widgetColor(palette.onSurface)
    val secondary = widgetColor(palette.onSurfaceVariant)
    if (state.recentActivity.isEmpty()) {
        Text(context.getString(R.string.home_widget_recent_empty), style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 1)
        return
    }
    val maxRows = when {
        layout == HomeWidgetLayout.COMPACT || size.height < 100.dp -> 1
        size.height >= 200.dp -> 6
        size.height >= 150.dp -> 4
        else -> 2
    }
    state.recentActivity.take(maxRows).forEach { row ->
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(row.title, style = TextStyle(color = foreground, fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Medium), maxLines = 1)
                if (layout != HomeWidgetLayout.COMPACT && row.subtitle.isNotBlank() && size.height >= 110.dp) {
                    Text(row.subtitle, style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 1)
                }
            }
            Text(
                (if (row.income) "+" else "-") + formatDecimalMoney(row.amount, state.currency),
                style = TextStyle(
                    color = widgetColor(if (row.income) palette.income else palette.expense),
                    fontSize = JvyTypography.Label.fontSize,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AccountsWidget(
    state: HomeWidgetData.Ready,
    layout: HomeWidgetLayout,
    palette: WidgetPalette,
    size: DpSize,
    context: Context,
) {
    val foreground = widgetColor(palette.onSurface)
    val secondary = widgetColor(palette.onSurfaceVariant)
    if (layout == HomeWidgetLayout.COMPACT || (layout == HomeWidgetLayout.AUTO && denseSize(size))) {
        Text(context.getString(R.string.home_widget_balance), style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 1)
        Text(
            formatDecimalMoney(state.totalBalance, state.currency),
            style = TextStyle(color = foreground, fontSize = JvyTypography.SectionTitle.fontSize, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        return
    }
    if (state.accounts.isEmpty()) {
        Text(context.getString(R.string.home_widget_accounts_empty), style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 2)
        return
    }
    val maxRows = when {
        size.height >= 200.dp -> 5
        size.height >= 150.dp -> 4
        else -> 2
    }
    state.accounts.take(maxRows).forEach { account ->
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = GlanceModifier.size(7.dp).background(Color(account.color)).cornerRadius(4.dp)) {}
            Spacer(GlanceModifier.width(5.dp))
            Text(account.name, modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 1)
            Text(
                formatDecimalMoney(account.balance, account.currency),
                style = TextStyle(color = foreground, fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
    }
    if (layout != HomeWidgetLayout.COMPACT && state.accounts.size > maxRows) {
        Text("+${state.accounts.size - maxRows} more", style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 1)
    }
}

@Composable
private fun SafeToSpendWidget(
    state: HomeWidgetData.Ready,
    layout: HomeWidgetLayout,
    palette: WidgetPalette,
    size: DpSize,
    context: Context,
) {
    val foreground = widgetColor(palette.onSurface)
    val secondary = widgetColor(palette.onSurfaceVariant)
    val label = context.getString(R.string.home_widget_safe_to_spend_label)
    val amount = formatDecimalMoney(state.safeToSpend, state.currency)
    Text(label, style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 1)
    Text(amount, style = TextStyle(color = foreground, fontSize = if (denseSize(size)) JvyTypography.SectionTitle.fontSize else JvyTypography.Amount.fontSize, fontWeight = FontWeight.Bold), maxLines = 1)
    if (state.shortfall.signum() > 0) {
        Text(
            "${context.getString(R.string.home_widget_shortfall)} ${formatDecimalMoney(state.shortfall, state.currency)}",
            style = TextStyle(color = widgetColor(palette.error), fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }
    if (layout != HomeWidgetLayout.COMPACT && !denseSize(size)) {
        val fraction = if (state.availableNow.signum() > 0) state.safeToSpend.divide(state.availableNow, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f) else 0f
        val bitmap = HomeWidgetCharts.progress(fraction, palette.secondary, palette, widthPx(context, size, 24), heightPx(context, 6.dp))
        if (bitmap != null) Image(ImageProvider(bitmap), "Safe to spend progress", GlanceModifier.fillMaxWidth().height(6.dp))
        if (size.height >= 145.dp) {
            MetricLine(context.getString(R.string.home_widget_available_now), formatDecimalMoney(state.availableNow, state.currency), palette)
            MetricLine(
                context.getString(R.string.home_widget_going_out),
                formatDecimalMoney(state.upcomingExpenses, state.currency),
                palette,
                valueColor = palette.expense,
            )
        }
    }
}

@Composable
private fun MoneyComingUpWidget(
    state: HomeWidgetData.Ready,
    layout: HomeWidgetLayout,
    palette: WidgetPalette,
    size: DpSize,
    context: Context,
) {
    val secondary = widgetColor(palette.onSurfaceVariant)
    if (state.events.isEmpty()) {
        Text(context.getString(R.string.home_widget_forecast_empty), style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 2)
        return
    }
    if (layout == HomeWidgetLayout.COMPACT || (layout == HomeWidgetLayout.AUTO && denseSize(size))) {
        Text(
            context.getString(R.string.home_widget_going_out),
            style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize),
            maxLines = 1,
        )
        Text(
            formatDecimalMoney(state.upcomingExpenses, state.currency),
            style = TextStyle(color = widgetColor(palette.expense), fontSize = JvyTypography.SectionTitle.fontSize, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Text(
            "${context.getString(R.string.home_widget_coming_in)} ${formatDecimalMoney(state.upcomingIncome, state.currency)}",
            style = TextStyle(color = widgetColor(palette.income), fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
        return
    }
    val maxRows = when {
        size.height >= 210.dp -> 5
        size.height >= 160.dp -> 3
        else -> 2
    }
    if (size.height >= 145.dp) {
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(context.getString(R.string.home_widget_coming_in), style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 1)
                Text(formatDecimalMoney(state.upcomingIncome, state.currency), style = TextStyle(color = widgetColor(palette.income), fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Bold), maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(context.getString(R.string.home_widget_going_out), style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 1)
                Text(formatDecimalMoney(state.upcomingExpenses, state.currency), style = TextStyle(color = widgetColor(palette.expense), fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Bold), maxLines = 1)
            }
        }
    }
    state.events.take(maxRows).forEach { event ->
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${event.date.dayOfMonth}",
                modifier = GlanceModifier.width(24.dp),
                style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Text(event.title, modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = widgetColor(palette.onSurface), fontSize = JvyTypography.Label.fontSize), maxLines = 1)
            Text(
                formatDecimalMoney(event.amount, state.currency),
                style = TextStyle(
                    color = widgetColor(if (event.income) palette.income else palette.expense),
                    fontSize = JvyTypography.Label.fontSize,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SavedReportsWidget(
    state: HomeWidgetData.Ready,
    layout: HomeWidgetLayout,
    palette: WidgetPalette,
    size: DpSize,
    context: Context,
) {
    val secondary = widgetColor(palette.onSurfaceVariant)
    if (state.savedReports.isEmpty()) {
        Text(context.getString(R.string.home_widget_reports_empty), style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 2)
        return
    }
    Text(
        "${state.savedReports.size}",
        style = TextStyle(color = widgetColor(palette.onSurface), fontSize = if (denseSize(size)) JvyTypography.SectionTitle.fontSize else JvyTypography.Amount.fontSize, fontWeight = FontWeight.Bold),
        maxLines = 1,
    )
    Text(
        context.getString(R.string.home_widget_reports_title),
        style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize),
        maxLines = 1,
    )
    if (layout != HomeWidgetLayout.COMPACT && !denseSize(size)) {
        val maxRows = if (size.height >= 170.dp) 4 else 2
        state.savedReports.take(maxRows).forEach { name ->
            Text("• $name", style = TextStyle(color = widgetColor(palette.onSurface), fontSize = JvyTypography.Label.fontSize), maxLines = 1)
        }
    }
}

@Composable
private fun WealthWidget(
    state: HomeWidgetData.Ready,
    layout: HomeWidgetLayout,
    palette: WidgetPalette,
    size: DpSize,
    context: Context,
) {
    val score = state.wealthScore ?: return
    val foreground = widgetColor(palette.onSurface)
    val secondary = widgetColor(palette.onSurfaceVariant)
    val bandColor = when (score.band) {
        com.ivy.domain.usecase.financialhealth.WealthScoreBand.NEEDS_ATTENTION -> palette.error
        com.ivy.domain.usecase.financialhealth.WealthScoreBand.BALANCED -> palette.onSurface
        com.ivy.domain.usecase.financialhealth.WealthScoreBand.GOOD -> palette.secondary
    }
    val bandLabel = context.getString(
        when (score.band) {
            com.ivy.domain.usecase.financialhealth.WealthScoreBand.NEEDS_ATTENTION -> R.string.home_widget_band_low
            com.ivy.domain.usecase.financialhealth.WealthScoreBand.BALANCED -> R.string.home_widget_band_balanced
            com.ivy.domain.usecase.financialhealth.WealthScoreBand.GOOD -> R.string.home_widget_band_good
        },
    )
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(
            context.getString(R.string.home_widget_score_value, score.score),
            style = TextStyle(color = widgetColor(bandColor), fontSize = if (denseSize(size)) JvyTypography.SectionTitle.fontSize else JvyTypography.Amount.fontSize, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Spacer(GlanceModifier.width(6.dp))
        Text(
            bandLabel,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(color = widgetColor(bandColor), fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        if (score.tentative) {
            Text(
                context.getString(R.string.home_widget_tentative),
                style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize),
                maxLines = 1,
            )
        }
    }
    val scale = HomeWidgetCharts.scoreScale(score.score, palette, widthPx(context, size, 24), heightPx(context, 7.dp))
    if (scale != null) Image(ImageProvider(scale), "Wealth score scale", GlanceModifier.fillMaxWidth().height(7.dp))
    if (layout == HomeWidgetLayout.COMPACT && denseSize(size)) return
    val target = state.safetyNetTarget
    if (target?.hasTarget == true) {
        val coverage = target.coverageMonths?.setScale(1, RoundingMode.HALF_UP)?.toPlainString() ?: "0.0"
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${context.getString(R.string.home_widget_safety_title)} · " +
                    context.getString(R.string.home_widget_safety_coverage, coverage, target.targetMonths),
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Text(
                if (target.remainingAmount?.signum() == 0) context.getString(R.string.home_widget_safety_met)
                else context.getString(
                    R.string.home_widget_safety_remaining,
                    formatDecimalMoney(target.remainingAmount ?: BigDecimal.ZERO, target.currency),
                ),
                style = TextStyle(color = foreground, fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
        val progress = HomeWidgetCharts.progress(
            target.progressFraction ?: 0f, palette.secondary, palette,
            widthPx(context, size, 24), heightPx(context, 5.dp),
        )
        if (progress != null) Image(ImageProvider(progress), "Safety net progress", GlanceModifier.fillMaxWidth().height(5.dp))
        if (size.height >= 150.dp && target.tentative) {
            Text(context.getString(R.string.home_widget_essential_refine), style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize), maxLines = 1)
        }
    } else {
        Text(
            context.getString(R.string.home_widget_essential_refine),
            style = TextStyle(color = secondary, fontSize = JvyTypography.Label.fontSize),
            maxLines = 1,
        )
    }
}

@Composable
private fun MetricLine(label: String, value: String, palette: WidgetPalette, valueColor: Int = palette.onSurface) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = widgetColor(palette.onSurfaceVariant), fontSize = JvyTypography.Label.fontSize), maxLines = 1)
        Text(value, style = TextStyle(color = widgetColor(valueColor), fontSize = JvyTypography.Label.fontSize, fontWeight = FontWeight.Bold), maxLines = 1)
    }
}

private fun widgetColor(argb: Int): ColorProvider =
    androidx.glance.unit.ColorProvider(Color(argb))

private fun denseSize(size: DpSize): Boolean = size.height < 108.dp || size.width < 160.dp

private fun dp(context: Context, value: Dp): Int =
    (value.value * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)

private fun widthPx(context: Context, size: DpSize, horizontalPaddingDp: Int): Int =
    dp(context, (size.width.value - horizontalPaddingDp).coerceAtLeast(40f).dp)

private fun heightPx(context: Context, value: Dp): Int = dp(context, value)

internal fun HomeWidgetSettings.saveInto(preferences: Preferences) {
    // Kept for compatibility with previews/tests; configuration writes keys directly.
}
