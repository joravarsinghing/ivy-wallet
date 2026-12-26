package com.ivy.widget.home

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.ivy.wallet.io.persistence.datastore.IvyDataStore

/** Shared by Jvy Home customization and Android widgets; neither surface owns a separate card list. */
enum class HomeWidgetCardId(val stableId: String, val title: String, val shortTitle: String) {
    MONEY_TRENDS("money_trends", "Balance trend", "Balance trend"),
    SPENDING_BREAKDOWN("spending_breakdown", "Spending breakdown", "Spending"),
    RECENT_ACTIVITY("recent_activity", "Recent activity", "Activity"),
    ACCOUNT_SUMMARY("account_summary", "Account summary", "Accounts"),
    SAFE_TO_SPEND("safe_to_spend", "Safe to spend", "Safe to spend"),
    MONEY_COMING_UP("money_coming_up", "Money coming up", "Upcoming"),
    SAVED_REPORTS("saved_reports", "Saved reports", "Reports"),
    FINANCIAL_HEALTH("financial_health", "Wealth score & safety net", "Wealth score"),
    ;

    val label: String get() = title
}

/** Canonical Home order and visibility used by Home and the Android widget picker. */
object HomeWidgetCatalog {
    val defaultOrder: List<HomeWidgetCardId> = listOf(
        HomeWidgetCardId.MONEY_TRENDS,
        HomeWidgetCardId.SPENDING_BREAKDOWN,
        HomeWidgetCardId.RECENT_ACTIVITY,
        HomeWidgetCardId.ACCOUNT_SUMMARY,
        HomeWidgetCardId.SAFE_TO_SPEND,
        HomeWidgetCardId.MONEY_COMING_UP,
        HomeWidgetCardId.SAVED_REPORTS,
        HomeWidgetCardId.FINANCIAL_HEALTH,
    )
    val defaultVisible: Set<HomeWidgetCardId> = defaultOrder.toSet()
    val allStableIds: Set<String> = defaultOrder.mapTo(mutableSetOf()) { it.stableId }
}

enum class HomeWidgetLayout(val label: String) {
    AUTO("Auto – adapt to tile size"),
    COMPACT("Compact – one key figure"),
    CHART("Chart – visual first"),
    DETAILS("Details – values and rows"),
}

enum class HomeWidgetRange(val label: String, val days: Int) {
    WEEK("7 days", 7),
    MONTH("30 days", 30),
    QUARTER("3 months", 90),
    HALF_YEAR("6 months", 182),
    YEAR("1 year", 365),
}

enum class HomeWidgetTheme { SYSTEM, LIGHT, DARK, AMOLED }

data class HomeWidgetSettings(
    val cardId: HomeWidgetCardId? = null,
    val layout: HomeWidgetLayout = HomeWidgetLayout.AUTO,
    val range: HomeWidgetRange = HomeWidgetRange.MONTH,
    val theme: HomeWidgetTheme = HomeWidgetTheme.SYSTEM,
    val transparency: Int = 0,
) {
    companion object {
        const val MAX_TRANSPARENCY = 100
        val cardKey = stringPreferencesKey("home_widget_card")
        val layoutKey = stringPreferencesKey("home_widget_layout")
        val rangeKey = stringPreferencesKey("home_widget_range")
        val themeKey = stringPreferencesKey("home_widget_theme")
        val transparencyKey = intPreferencesKey("home_widget_transparency")
        val refreshKey = longPreferencesKey("home_widget_refresh")

        fun from(prefs: Preferences) = HomeWidgetSettings(
            cardId = HomeWidgetCardId.entries.firstOrNull { it.stableId == prefs[cardKey] },
            layout = HomeWidgetLayout.entries.firstOrNull { it.name == prefs[layoutKey] } ?: HomeWidgetLayout.AUTO,
            range = HomeWidgetRange.entries.firstOrNull { it.name == prefs[rangeKey] } ?: HomeWidgetRange.MONTH,
            theme = HomeWidgetTheme.entries.firstOrNull { it.name == prefs[themeKey] } ?: HomeWidgetTheme.SYSTEM,
            transparency = prefs[transparencyKey]?.coerceIn(0, MAX_TRANSPARENCY) ?: 0,
        )
    }
}

/** Keys shared with Home so changing Home customization immediately changes Android widgets. */
object HomeWidgetSharedPreferences {
    val dashboardCardsKey = stringSetPreferencesKey("home_dashboard_cards")
    val dashboardOrderKey = stringPreferencesKey("home_dashboard_order_v1")
    val trendMetricsKey = stringSetPreferencesKey("home_trend_metrics")
    val periodKey = stringPreferencesKey("home_period_v1")

    val allCardIds: Set<String> = HomeWidgetCatalog.allStableIds
    val defaultTrendMetrics: Set<String> = setOf("INCOME", "EXPENSES", "BALANCE")

    suspend fun visibleCardIds(store: IvyDataStore): Set<String> =
        store.get(dashboardCardsKey) ?: allCardIds

    suspend fun trendMetrics(store: IvyDataStore): Set<String> =
        store.get(trendMetricsKey) ?: defaultTrendMetrics

    suspend fun order(store: IvyDataStore): List<String> =
        store.get(dashboardOrderKey)?.split(',')?.filter { it.isNotBlank() }
            ?: HomeWidgetCatalog.defaultOrder.map { it.stableId }
}

object HomeWidgetRefresh {
    suspend fun refreshAll(context: Context) {
        val manager = GlanceAppWidgetManager(context)
        val appWidgetManager = AppWidgetManager.getInstance(context)
        manager.getGlanceIds(JvyHomeWidget::class.java).forEach { id: GlanceId ->
            val appWidgetId = manager.getAppWidgetId(id)
            val providerName = appWidgetManager.getAppWidgetInfo(appWidgetId)?.provider?.className
            val card = HomeWidgetProviderDefaults.defaultCard(providerName)
            updateAppWidgetState(context, id) { prefs ->
                prefs[HomeWidgetSettings.refreshKey] = System.nanoTime()
            }
            JvyHomeWidget(card).update(context, id)
        }
    }

    fun openConfiguration(context: Context, widgetId: Int): Intent =
        HomeWidgetConfigurationActivity.intent(context, widgetId)
}

internal object HomeWidgetProviderDefaults {
    private val defaults: Map<String, HomeWidgetCardId> = mapOf(
        MoneyTrendsWidgetReceiver::class.java.name to HomeWidgetCardId.MONEY_TRENDS,
        SpendingBreakdownWidgetReceiver::class.java.name to HomeWidgetCardId.SPENDING_BREAKDOWN,
        RecentActivityWidgetReceiver::class.java.name to HomeWidgetCardId.RECENT_ACTIVITY,
        AccountSummaryWidgetReceiver::class.java.name to HomeWidgetCardId.ACCOUNT_SUMMARY,
        SafeToSpendWidgetReceiver::class.java.name to HomeWidgetCardId.SAFE_TO_SPEND,
        MoneyComingUpWidgetReceiver::class.java.name to HomeWidgetCardId.MONEY_COMING_UP,
        SavedReportsWidgetReceiver::class.java.name to HomeWidgetCardId.SAVED_REPORTS,
        WealthScoreWidgetReceiver::class.java.name to HomeWidgetCardId.FINANCIAL_HEALTH,
    )

    fun defaultCard(providerClass: String?): HomeWidgetCardId =
        providerClass?.let(defaults::get) ?: HomeWidgetCardId.MONEY_TRENDS
}
