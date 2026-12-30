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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceModifier
import androidx.glance.ColorFilter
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
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.JvyWidgetDesign
import com.ivy.design.system.ivyDarkColorScheme
import com.ivy.design.system.ivyLightColorScheme
import com.ivy.design.system.readableAccent
import com.ivy.wallet.ui.theme.components.getCustomIconId
import com.ivy.domain.AppStarter
import com.ivy.ui.money.formatDecimalMoney
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToInt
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
    val pad = if (dense) JvyWidgetDesign.CompactPadding else JvyWidgetDesign.CardPadding
    val surface = Color(palette.background).copy(alpha = 1f - settings.transparency / 100f)
    val card = (data as? HomeWidgetData.Ready)?.card ?: settings.cardId ?: defaultCard

    Column(
        modifier = GlanceModifier.fillMaxSize().appWidgetBackground()
            .background(surface)
            .cornerRadius(R.dimen.jvy_home_widget_corner_radius)
            .padding(horizontal = pad, vertical = if (dense) 7.dp else 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalAlignment = Alignment.Start,
    ) {
        WidgetHeader(
            title = if (size.width < 200.dp) card.shortTitle else card.title,
            configure = configure,
            palette = palette,
            dense = dense,
        )
        Spacer(GlanceModifier.height(if (dense) 2.dp else 4.dp))
        Column(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight().clickable(actionStartActivity(open)),
            horizontalAlignment = Alignment.Start,
        ) {
            when (data) {
                HomeWidgetData.Loading -> WidgetMessage(
                    context.getString(R.string.home_widget_loading), palette,
                )
                HomeWidgetData.HiddenBySecurity -> WidgetMessage(
                    context.getString(R.string.home_widget_hidden_security), palette,
                )
                HomeWidgetData.Unavailable -> Text(
                    context.getString(R.string.home_widget_unavailable),
                    style = TextStyle(color = widgetColor(palette.error), fontSize = JvyWidgetDesign.Label.fontSize),
                    maxLines = 2,
                )
                is HomeWidgetData.HiddenOnHome -> WidgetMessage(
                    context.getString(R.string.home_widget_hidden_on_home), palette,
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
        HomeWidgetCardId.MONEY_TRENDS -> TrendsWidget(state, settings.layout, palette, size, context)
        HomeWidgetCardId.SPENDING_BREAKDOWN -> SpendingWidget(state, layout, palette, size, context)
        HomeWidgetCardId.RECENT_ACTIVITY -> RecentWidget(state, layout, palette, size, context)
        HomeWidgetCardId.ACCOUNT_SUMMARY -> AccountsWidget(state, settings.layout, palette, size, context)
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
        WidgetMessage(context.getString(R.string.home_widget_trend_empty), palette)
        return
    }
    val chartFirst = layout == HomeWidgetLayout.CHART && size.height >= 96.dp && size.width >= 140.dp
    val showChart = layout != HomeWidgetLayout.COMPACT && size.width >= 140.dp && when (layout) {
        HomeWidgetLayout.CHART -> size.height >= 96.dp
        HomeWidgetLayout.DETAILS -> size.height >= 110.dp
        HomeWidgetLayout.AUTO, HomeWidgetLayout.COMPACT -> false
    }
    val chartHeight = when {
        size.height >= 175.dp -> 64.dp
        size.height >= 130.dp -> 46.dp
        else -> 32.dp
    }
    if (layout == HomeWidgetLayout.AUTO && size.width >= 140.dp && size.height >= 84.dp) {
        val bitmap = HomeWidgetCharts.trend(
            points, state.trendMetrics, palette,
            widthPx = widthPx(context, size, 24), heightPx = heightPx(context, chartHeight),
        )
        if (bitmap != null) {
            Row(GlanceModifier.fillMaxWidth()) {
                listOf(
                    Triple("BALANCE", R.string.home_widget_balance, palette.balance),
                    Triple("INCOME", R.string.home_widget_income, palette.income),
                    Triple("EXPENSES", R.string.home_widget_spent, palette.expense),
                ).filter { it.first in state.trendMetrics }.forEach { (_, label, color) ->
                    Text(context.getString(label), modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(color = widgetColor(color), fontSize = JvyWidgetDesign.Meta.fontSize),
                        maxLines = 1)
                }
            }
            Spacer(GlanceModifier.height(3.dp))
            Image(ImageProvider(bitmap), "Money trends chart", GlanceModifier.fillMaxWidth().height(chartHeight))
            return
        }
    }
    if (chartFirst && showChart) {
        val bitmap = HomeWidgetCharts.trend(
            points, state.trendMetrics, palette,
            widthPx = widthPx(context, size, 24), heightPx = heightPx(context, chartHeight),
        )
        if (bitmap != null) Image(
            provider = ImageProvider(bitmap),
            contentDescription = "Money trends chart",
            modifier = GlanceModifier.fillMaxWidth().height(chartHeight),
        )
        Spacer(GlanceModifier.height(3.dp))
    }
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                context.getString(R.string.home_widget_balance),
                style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
                maxLines = 1,
            )
            Text(
                formatDecimalMoney(latest?.balance ?: state.totalBalance, state.currency),
                style = TextStyle(
                    color = foreground,
                    fontSize = widgetHeroSize(size, denseSize(size)),
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
        if (layout != HomeWidgetLayout.COMPACT && !denseSize(size) && size.width >= 220.dp) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${context.getString(R.string.home_widget_income)} ${formatDecimalMoney(state.income, state.currency)}",
                    style = TextStyle(color = widgetColor(palette.income), fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(
                    "${context.getString(R.string.home_widget_spent)} ${formatDecimalMoney(state.expenses, state.currency)}",
                    style = TextStyle(color = widgetColor(palette.expense), fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
    }
    if (showChart && !chartFirst) {
        Spacer(GlanceModifier.height(5.dp))
        val bitmap = HomeWidgetCharts.trend(
            points, state.trendMetrics, palette,
            widthPx = widthPx(context, size, 24), heightPx = heightPx(context, chartHeight),
        )
        if (bitmap != null) Image(
            provider = ImageProvider(bitmap),
            contentDescription = "Money trends chart",
            modifier = GlanceModifier.fillMaxWidth().height(chartHeight),
        )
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
        WidgetMessage(context.getString(R.string.home_widget_spending_empty), palette)
        return
    }
    val narrow = size.width < 200.dp
    val showChart = layout != HomeWidgetLayout.COMPACT &&
        size.width >= (if (layout == HomeWidgetLayout.CHART) 110.dp else 160.dp) &&
        size.height >= (if (layout == HomeWidgetLayout.CHART) 84.dp else 100.dp)
    val chartSize = when {
        narrow && size.height >= 160.dp -> 42.dp
        narrow -> 32.dp
        size.height >= 175.dp -> 68.dp
        size.height >= 125.dp -> 48.dp
        else -> 34.dp
    }
    if (layout == HomeWidgetLayout.CHART && showChart) {
        val bitmap = HomeWidgetCharts.spending(
            state.spendingRows, palette,
            widthPx = dp(context, chartSize), heightPx = dp(context, chartSize),
        )
        if (bitmap != null) Box(
            modifier = GlanceModifier.fillMaxWidth().height(chartSize),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(bitmap),
                contentDescription = "Spending breakdown donut chart",
                modifier = GlanceModifier.size(chartSize),
            )
        }
        if (size.height >= 130.dp) {
            Spacer(GlanceModifier.height(3.dp))
            SpendingTotal(state, palette)
        }
    } else {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    context.getString(R.string.home_widget_spent),
                    style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
                    maxLines = 1,
                )
                Text(
                    formatDecimalMoney(state.spendingTotal, state.currency),
                    style = TextStyle(
                        color = foreground,
                        fontSize = widgetHeroSize(size, denseSize(size)),
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
            if (showChart) {
                val bitmap = HomeWidgetCharts.spending(
                    state.spendingRows, palette,
                    widthPx = dp(context, chartSize), heightPx = dp(context, chartSize),
                )
                if (bitmap != null) Image(
                    provider = ImageProvider(bitmap),
                    contentDescription = "Spending breakdown donut chart",
                    modifier = GlanceModifier.size(chartSize),
                )
            }
        }
    }
    if (layout != HomeWidgetLayout.COMPACT && layout != HomeWidgetLayout.CHART && size.height >= 110.dp) {
        Spacer(GlanceModifier.height(4.dp))
        val maxRows = when {
            size.height >= 200.dp -> 4
            size.height >= 155.dp -> 3
            else -> 1
        }
        state.spendingRows.take(maxRows).forEachIndexed { index, row ->
            if (index > 0) WidgetDivider(palette)
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(vertical = if (size.height >= 155.dp) 3.dp else 1.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(GlanceModifier.size(8.dp).background(Color(row.color)).cornerRadius(4.dp)) {}
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    row.label,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
                    maxLines = 1,
                )
                if (size.height >= 155.dp) {
                    Text(
                        "${(row.percentage * 100).roundToInt()}%",
                        modifier = GlanceModifier.padding(end = 8.dp),
                        style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
                        maxLines = 1,
                    )
                }
                Text(
                    formatDecimalMoney(row.amount, state.currency),
                    style = TextStyle(color = foreground, fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SpendingTotal(state: HomeWidgetData.Ready, palette: WidgetPalette) {
    Text(
        formatDecimalMoney(state.spendingTotal, state.currency),
        style = TextStyle(
            color = widgetColor(palette.onSurface),
            fontSize = JvyWidgetDesign.CompactHero.fontSize,
            fontWeight = FontWeight.Bold,
        ),
        maxLines = 1,
    )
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
        WidgetMessage(context.getString(R.string.home_widget_recent_empty), palette)
        return
    }
    val compactRow = layout == HomeWidgetLayout.COMPACT || denseSize(size)
    val maxRows = when {
        compactRow -> 1
        size.height >= 200.dp -> 6
        size.height >= 150.dp -> 4
        size.height >= 100.dp -> 2
        else -> 1
    }
    state.recentActivity.take(maxRows).forEachIndexed { index, row ->
        if (index > 0) WidgetDivider(palette)
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(vertical = if (compactRow) 1.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidgetBadge(
                text = row.title,
                color = row.color,
                size = if (compactRow) 20.dp else 28.dp,
            )
            Spacer(GlanceModifier.width(if (compactRow) 6.dp else 8.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    row.title,
                    style = TextStyle(
                        color = foreground,
                        fontSize = if (compactRow) JvyWidgetDesign.Meta.fontSize else JvyWidgetDesign.Label.fontSize,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                if (!compactRow && row.subtitle.isNotBlank() && size.height >= 120.dp) {
                    Text(
                        row.subtitle,
                        style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
                        maxLines = 1,
                    )
                }
            }
            Text(
                (if (row.income) "+" else "-") + formatDecimalMoney(row.amount, state.currency),
                style = TextStyle(
                    color = widgetColor(if (row.income) palette.income else palette.expense),
                    fontSize = JvyWidgetDesign.Meta.fontSize,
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
    if (layout == HomeWidgetLayout.COMPACT || (layout != HomeWidgetLayout.AUTO && denseSize(size))) {
        Text(
            context.getString(R.string.home_widget_balance),
            style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
            maxLines = 1,
        )
        Text(
            formatDecimalMoney(state.totalBalance, state.currency),
            style = TextStyle(color = foreground, fontSize = widgetHeroSize(size, true), fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        return
    }
    if (layout != HomeWidgetLayout.AUTO) Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                context.getString(R.string.home_widget_balance),
                style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
                maxLines = 1,
            )
            Text(
                formatDecimalMoney(state.totalBalance, state.currency),
                style = TextStyle(color = foreground, fontSize = widgetHeroSize(size, false), fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
        if (state.accounts.isNotEmpty() && size.width >= 230.dp) {
            WidgetPill(
                context.getString(R.string.home_widget_accounts_title),
                palette.secondary,
            )
        }
    }
    if (state.accounts.isEmpty()) {
        Spacer(GlanceModifier.height(4.dp))
        WidgetMessage(context.getString(R.string.home_widget_accounts_empty), palette)
        return
    }
    Spacer(GlanceModifier.height(5.dp))
    val maxRows = when {
        size.height >= 200.dp -> 5
        size.height >= 150.dp -> 3
        size.height >= 115.dp -> 2
        else -> 1
    }
    state.accounts.take(maxRows).forEachIndexed { index, account ->
        if (index > 0) WidgetDivider(palette)
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(vertical = if (size.height >= 150.dp) 4.dp else 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val badgeSize = if (denseSize(size)) 24.dp else 28.dp
            val accent = Color(account.color).takeIf { it.alpha > 0f } ?: Color(palette.primary)
            val badge = accent.copy(alpha = accent.alpha * 0.18f).compositeOver(Color(palette.card))
            val icon = getCustomIconId(context, account.iconName, "s")?.iconId
                ?: com.ivy.ui.R.drawable.ic_custom_account_s
            Box(GlanceModifier.size(badgeSize).background(badge).cornerRadius(9.dp),
                contentAlignment = Alignment.Center) {
                Image(
                    ImageProvider(icon), null, GlanceModifier.size(16.dp),
                    colorFilter = ColorFilter.tint(androidx.glance.unit.ColorProvider(readableAccent(accent, badge))),
                )
            }
            Spacer(GlanceModifier.width(7.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    account.name,
                    style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
                    maxLines = 1,
                )
                if (account.baseBalance != null && !account.currency.equals(state.currency, ignoreCase = true)) {
                    Text(
                        formatDecimalMoney(account.baseBalance, state.currency),
                        style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
                        maxLines = 1,
                    )
                }
            }
            Text(
                formatDecimalMoney(account.balance, account.currency),
                style = TextStyle(color = foreground, fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
    }
    if (state.accounts.size > maxRows && size.height >= 160.dp) {
        Text(
            "+${state.accounts.size - maxRows}",
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
            maxLines = 1,
        )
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
    Text(
        context.getString(R.string.home_widget_next_30),
        style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
        maxLines = 1,
    )
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            formatDecimalMoney(state.safeToSpend, state.currency),
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(
                color = foreground,
                fontSize = widgetHeroSize(size, denseSize(size)),
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        if (state.shortfall.signum() > 0 && !denseSize(size) && size.width >= 200.dp) {
            WidgetPill(
                "${context.getString(R.string.home_widget_shortfall)} ${formatDecimalMoney(state.shortfall, state.currency)}",
                palette.error,
            )
        }
    }
    if (state.shortfall.signum() > 0 && (denseSize(size) || size.width < 200.dp)) {
        Text(
            "${context.getString(R.string.home_widget_shortfall)} ${formatDecimalMoney(state.shortfall, state.currency)}",
            style = TextStyle(color = widgetColor(palette.error), fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
    if (layout != HomeWidgetLayout.COMPACT || size.height >= 90.dp) {
        val fraction = if (state.availableNow.signum() > 0) {
            state.safeToSpend.divide(state.availableNow, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
        } else 0f
        val barColor = if (state.shortfall.signum() > 0) palette.error else palette.secondary
        val barHeight = if (denseSize(size)) JvyWidgetDesign.ThinProgressHeight else JvyWidgetDesign.ProgressHeight
        val bitmap = HomeWidgetCharts.progress(
            fraction, barColor, palette,
            widthPx(context, size, 24), heightPx(context, barHeight),
        )
        if (bitmap != null) {
            Spacer(GlanceModifier.height(if (denseSize(size)) 3.dp else 6.dp))
            Image(
                provider = ImageProvider(bitmap),
                contentDescription = "Safe to spend progress",
                modifier = GlanceModifier.fillMaxWidth().height(barHeight),
            )
        }
    }
    if (layout != HomeWidgetLayout.COMPACT && !denseSize(size) && size.width >= 200.dp && size.height >= 135.dp) {
        Spacer(GlanceModifier.height(6.dp))
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            WidgetMetric(
                label = context.getString(R.string.home_widget_available_now),
                value = formatDecimalMoney(state.availableNow, state.currency),
                valueColor = palette.onSurface,
                palette = palette,
                modifier = GlanceModifier.defaultWeight(),
            )
            WidgetMetric(
                label = context.getString(R.string.home_widget_going_out),
                value = formatDecimalMoney(state.upcomingExpenses, state.currency),
                valueColor = palette.expense,
                palette = palette,
                modifier = GlanceModifier.defaultWeight(),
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
    val foreground = widgetColor(palette.onSurface)
    if (state.events.isEmpty()) {
        WidgetMessage(context.getString(R.string.home_widget_forecast_empty), palette)
        return
    }
    val compact = layout == HomeWidgetLayout.COMPACT || denseSize(size)
    if (compact) {
        if (size.width < 200.dp) {
            Text(
                context.getString(R.string.home_widget_going_out),
                style = TextStyle(color = widgetColor(palette.onSurfaceVariant), fontSize = JvyWidgetDesign.Meta.fontSize),
                maxLines = 1,
            )
            Text(
                formatDecimalMoney(state.upcomingExpenses, state.currency),
                style = TextStyle(
                    color = widgetColor(palette.expense),
                    fontSize = JvyWidgetDesign.SmallHero.fontSize,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 2,
            )
            Text(
                "${context.getString(R.string.home_widget_coming_in)} ${formatDecimalMoney(state.upcomingIncome, state.currency)}",
                style = TextStyle(color = widgetColor(palette.income), fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        } else {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                WidgetMetric(
                    label = context.getString(R.string.home_widget_coming_in),
                    value = formatDecimalMoney(state.upcomingIncome, state.currency),
                    valueColor = palette.income,
                    palette = palette,
                    modifier = GlanceModifier.defaultWeight(),
                    valueSize = JvyWidgetDesign.SmallHero.fontSize,
                )
                WidgetMetric(
                    label = context.getString(R.string.home_widget_going_out),
                    value = formatDecimalMoney(state.upcomingExpenses, state.currency),
                    valueColor = palette.expense,
                    palette = palette,
                    modifier = GlanceModifier.defaultWeight(),
                    valueSize = JvyWidgetDesign.SmallHero.fontSize,
                )
            }
        }
        return
    }
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        if (size.height >= 145.dp && size.width >= 220.dp) {
            WidgetMetric(
                label = context.getString(R.string.home_widget_available_now),
                value = formatDecimalMoney(state.availableNow, state.currency),
                valueColor = palette.onSurface,
                palette = palette,
                modifier = GlanceModifier.defaultWeight(),
            )
        }
        WidgetMetric(
            label = context.getString(R.string.home_widget_coming_in),
            value = formatDecimalMoney(state.upcomingIncome, state.currency),
            valueColor = palette.income,
            palette = palette,
            modifier = GlanceModifier.defaultWeight(),
        )
        WidgetMetric(
            label = context.getString(R.string.home_widget_going_out),
            value = formatDecimalMoney(state.upcomingExpenses, state.currency),
            valueColor = palette.expense,
            palette = palette,
            modifier = GlanceModifier.defaultWeight(),
        )
    }
    val maxRows = when {
        size.height >= 200.dp -> 4
        size.height >= 160.dp -> 2
        size.height >= 135.dp -> 1
        else -> 0
    }
    if (maxRows > 0) {
        Spacer(GlanceModifier.height(5.dp))
        state.events.take(maxRows).forEachIndexed { index, event ->
            if (index > 0) WidgetDivider(palette)
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WidgetBadge(
                    text = event.date.dayOfMonth.toString(),
                    color = if (event.income) palette.income else palette.expense,
                    size = 22.dp,
                )
                Spacer(GlanceModifier.width(7.dp))
                Text(
                    event.title,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = foreground, fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                Text(
                    formatDecimalMoney(event.amount, state.currency),
                    style = TextStyle(
                        color = widgetColor(if (event.income) palette.income else palette.expense),
                        fontSize = JvyWidgetDesign.Meta.fontSize,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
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
    val foreground = widgetColor(palette.onSurface)
    val secondary = widgetColor(palette.onSurfaceVariant)
    if (state.savedReports.isEmpty()) {
        WidgetMessage(context.getString(R.string.home_widget_reports_empty), palette)
        return
    }
    Text(
        state.savedReports.size.toString(),
        style = TextStyle(
            color = foreground,
            fontSize = widgetHeroSize(size, denseSize(size)),
            fontWeight = FontWeight.Bold,
        ),
        maxLines = 1,
    )
    if (layout != HomeWidgetLayout.COMPACT && !denseSize(size) && size.height >= 110.dp) {
        val maxRows = when {
            size.height >= 170.dp -> 4
            size.height >= 130.dp -> 2
            else -> 1
        }
        Spacer(GlanceModifier.height(4.dp))
        state.savedReports.take(maxRows).forEachIndexed { index, name ->
            if (index > 0) WidgetDivider(palette)
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WidgetBadge(name, palette.secondary, size = 22.dp)
                Spacer(GlanceModifier.width(7.dp))
                Text(
                    name,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = foreground, fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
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
    val score = state.wealthScore
    val secondary = widgetColor(palette.onSurfaceVariant)
    if (score == null) {
        WidgetMessage(context.getString(R.string.home_widget_essential_refine), palette)
        return
    }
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
    val dense = denseSize(size)
    val scoreText = context.getString(R.string.home_widget_score_value, score.score)
    val outOfText = context.getString(R.string.home_widget_out_of)
    val scoreStyle = TextStyle(
        color = widgetColor(bandColor),
        fontSize = widgetHeroSize(size, dense),
        fontWeight = FontWeight.Bold,
    )
    val metaStyle = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize)
    val bandStyle = TextStyle(color = widgetColor(bandColor), fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Bold)
    if (!dense && size.width >= 220.dp) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(scoreText, style = scoreStyle, maxLines = 1)
                Spacer(GlanceModifier.width(4.dp))
                Text(outOfText, modifier = GlanceModifier.padding(bottom = 3.dp), style = metaStyle, maxLines = 1)
            }
            Text(
                bandLabel,
                modifier = GlanceModifier.defaultWeight().padding(start = 8.dp),
                style = bandStyle,
                maxLines = 1,
            )
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(scoreText, style = scoreStyle, maxLines = 1)
            Spacer(GlanceModifier.width(4.dp))
            Text(outOfText, modifier = GlanceModifier.padding(bottom = 3.dp), style = metaStyle, maxLines = 1)
        }
        Text(bandLabel, style = bandStyle, maxLines = 1)
    }
    val scale = HomeWidgetCharts.scoreScale(
        score.score, palette, widthPx(context, size, 24), heightPx(context, JvyWidgetDesign.ProgressHeight),
    )
    if (scale != null) {
        Spacer(GlanceModifier.height(4.dp))
        Image(
            provider = ImageProvider(scale),
            contentDescription = "Wealth score scale",
            modifier = GlanceModifier.fillMaxWidth().height(JvyWidgetDesign.ProgressHeight),
        )
    }
    if (layout == HomeWidgetLayout.COMPACT && dense) return
    val target = state.safetyNetTarget
    if (target?.hasTarget == true) {
        Spacer(GlanceModifier.height(5.dp))
        val coverage = target.coverageMonths?.setScale(1, RoundingMode.HALF_UP)?.toPlainString() ?: "0.0"
        val safetyTitle = context.getString(R.string.home_widget_safety_title)
        val coverageLabel = context.getString(R.string.home_widget_safety_coverage, coverage, target.targetMonths)
        val safetyLabel = "$safetyTitle · $coverageLabel"
        val remainingLabel = if (target.remainingAmount?.signum() == 0) context.getString(R.string.home_widget_safety_met)
        else context.getString(
            R.string.home_widget_safety_remaining,
            formatDecimalMoney(target.remainingAmount ?: BigDecimal.ZERO, target.currency),
        )
        if (size.width >= 200.dp) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    safetyLabel,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                Text(
                    remainingLabel,
                    style = TextStyle(color = widgetColor(palette.onSurface), fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        } else {
            Text(
                safetyTitle,
                style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    coverageLabel,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                Text(
                    remainingLabel,
                    style = TextStyle(color = widgetColor(palette.onSurface), fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
        val progress = HomeWidgetCharts.progress(
            target.progressFraction ?: 0f, palette.secondary, palette,
            widthPx(context, size, 24), heightPx(context, JvyWidgetDesign.ThinProgressHeight),
        )
        if (progress != null) {
            Spacer(GlanceModifier.height(3.dp))
            Image(
                provider = ImageProvider(progress),
                contentDescription = "Safety net progress",
                modifier = GlanceModifier.fillMaxWidth().height(JvyWidgetDesign.ThinProgressHeight),
            )
        }
        if (size.height >= 150.dp && target.tentative) {
            Spacer(GlanceModifier.height(2.dp))
            Text(
                context.getString(R.string.home_widget_essential_refine),
                style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
                maxLines = 2,
            )
        }
    } else if (!dense) {
        Text(
            context.getString(R.string.home_widget_essential_refine),
            style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
            maxLines = 2,
        )
    }
    if (size.height >= 200.dp) {
        Spacer(GlanceModifier.height(6.dp))
        WidgetDivider(palette)
        Spacer(GlanceModifier.height(4.dp))
        val metricRows = buildList {
            if (score.hasIncomeData) add(
                context.getString(R.string.home_widget_avg_income) to formatDecimalMoney(score.monthlyIncome, state.currency),
            )
            if (score.hasExpenseData) add(
                context.getString(R.string.home_widget_avg_spending) to formatDecimalMoney(score.monthlyExpenses, state.currency),
            )
            score.netWorth?.let { add(context.getString(R.string.home_widget_net_worth) to formatDecimalMoney(it, state.currency)) }
            if (target?.hasTarget == true) {
                target.targetAmount?.let { add(context.getString(R.string.home_widget_safety_target) to formatDecimalMoney(it, target.currency)) }
            }
        }
        metricRows.take(4).forEach { (label, value) ->
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = secondary, fontSize = JvyWidgetDesign.Meta.fontSize),
                    maxLines = 1,
                )
                Text(
                    value,
                    style = TextStyle(color = widgetColor(palette.onSurface), fontSize = JvyWidgetDesign.Meta.fontSize, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
    }
}

private fun denseSize(size: DpSize): Boolean = size.height < 108.dp || size.width < 160.dp

private fun dp(context: Context, value: androidx.compose.ui.unit.Dp): Int =
    (value.value * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)

private fun widthPx(context: Context, size: DpSize, horizontalPaddingDp: Int): Int =
    dp(context, (size.width.value - horizontalPaddingDp).coerceAtLeast(40f).dp)

private fun heightPx(context: Context, value: androidx.compose.ui.unit.Dp): Int = dp(context, value)
