package com.ivy.widget.home

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JvyHomeWidgetRenderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun catalogIsTheSingleSharedCardSource() {
        assertEquals(HomeWidgetCardId.entries.toList(), HomeWidgetCatalog.defaultOrder)
        assertEquals(HomeWidgetCatalog.defaultOrder.toSet(), HomeWidgetCatalog.defaultVisible)
        assertEquals(HomeWidgetCardId.entries.map { it.stableId }.toSet(), HomeWidgetCatalog.allStableIds)
        assertEquals(HomeWidgetCardId.entries.map { it.title }, HomeWidgetCardId.entries.map { it.label })
        assertEquals(100, HomeWidgetSettings.MAX_TRANSPARENCY)
        assertTrue(HomeWidgetCardId.entries.all { it.shortTitle.isNotBlank() })
    }

    @Test
    fun pickerPreviewsAreValidRemoteViews() {
        val previews = listOf(
            R.layout.jvy_home_widget_preview_trends,
            R.layout.jvy_home_widget_preview_spending,
            R.layout.jvy_home_widget_preview_recent,
            R.layout.jvy_home_widget_preview_accounts,
            R.layout.jvy_home_widget_preview_safe,
            R.layout.jvy_home_widget_preview_upcoming,
            R.layout.jvy_home_widget_preview_reports,
            R.layout.jvy_home_widget_preview_wealth,
        )
        previews.forEach { layout ->
            val remoteViews = android.widget.RemoteViews(context.packageName, layout)
            remoteViews.apply(context, FrameLayout(context))
        }
    }

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    @Test
    fun rendersAndAppliesEveryWidgetState() = runBlocking {
        val configure = Intent(context, HomeWidgetConfigurationActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 1)
        val open = Intent(Intent.ACTION_MAIN)
        val ready = HomeWidgetData.Ready(
            card = HomeWidgetCardId.ACCOUNT_SUMMARY,
            currency = "USD",
            totalBalance = BigDecimal("1234.56"),
            income = BigDecimal("500.00"),
            expenses = BigDecimal("230.00"),
            accounts = listOf(
                WidgetAccountRow("Checking", BigDecimal("1000.00"), "USD", 0xFF3F51B5.toInt()),
                WidgetAccountRow("Cash", BigDecimal("234.56"), "USD", 0xFF4CAF50.toInt()),
            ),
            trendPoints = (0..6).map { day ->
                WidgetTrendPoint(LocalDate.of(2026, 12, 20).plusDays(day.toLong()), BigDecimal("10"), BigDecimal("5"), BigDecimal("100").add(BigDecimal(day * 10)), true)
            },
            spendingRows = listOf(
                WidgetSpendingRow("Food", BigDecimal("120.00"), 0.52f, 0xFFEF5350.toInt()),
                WidgetSpendingRow("Transport", BigDecimal("110.00"), 0.48f, 0xFF42A5F5.toInt()),
            ),
            spendingTotal = BigDecimal("230.00"),
            recentActivity = listOf(
                WidgetActivityRow("Coffee", "Checking · Food", BigDecimal("4.50"), false, LocalDate.of(2026, 12, 26)),
                WidgetActivityRow("Salary", "Checking", BigDecimal("500.00"), true, LocalDate.of(2026, 12, 25)),
            ),
            events = listOf(
                WidgetEventRow(LocalDate.of(2026, 12, 28), "Rent", BigDecimal("900.00"), false),
                WidgetEventRow(LocalDate.of(2026, 12, 30), "Refund", BigDecimal("25.00"), true),
            ),
            safeToSpend = BigDecimal("300.00"),
            availableNow = BigDecimal("1000.00"),
            upcomingIncome = BigDecimal("25.00"),
            upcomingExpenses = BigDecimal("900.00"),
            lowestProjected = BigDecimal("100.00"),
            shortfall = BigDecimal.ZERO,
            savedReports = listOf("November 2026", "Q3 2026"),
        )

        val states = buildList {
            add(HomeWidgetData.Loading)
            add(HomeWidgetData.Unavailable)
            add(HomeWidgetData.HiddenBySecurity)
            add(HomeWidgetData.HiddenOnHome(HomeWidgetCardId.MONEY_TRENDS))
            HomeWidgetCardId.entries.forEach { card ->
                add(ready.copy(card = card))
            }
        }
        val sizes = listOf(
            DpSize(160.dp, 72.dp),
            DpSize(170.dp, 160.dp),
            DpSize(180.dp, 80.dp),
            DpSize(250.dp, 180.dp),
            DpSize(300.dp, 140.dp),
            DpSize(320.dp, 250.dp),
        )
        val layouts = HomeWidgetLayout.entries

        for (state in states) {
            for (layout in layouts) {
                for (size in sizes) {
                    val settings = HomeWidgetSettings(
                        cardId = (state as? HomeWidgetData.Ready)?.card,
                        layout = layout,
                        transparency = if (layout == HomeWidgetLayout.CHART) 100 else 0,
                    )
                    val result = GlanceRemoteViews().compose(
                        context = context,
                        size = size,
                        state = null,
                        appWidgetOptions = Bundle(),
                    ) {
                        JvyHomeWidgetContent(
                            settings = settings,
                            defaultCard = HomeWidgetCardId.MONEY_TRENDS,
                            data = state,
                            configure = configure,
                            open = open,
                        )
                    }
                    val parent = FrameLayout(context)
                    result.remoteViews.apply(context, parent)
                }
            }
        }
    }

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    @Test
    fun rendersMixedCurrencyAccountSummaryWithBaseEquivalent() = runBlocking {
        val ready = HomeWidgetData.Ready(
            card = HomeWidgetCardId.ACCOUNT_SUMMARY,
            currency = "AED",
            totalBalance = BigDecimal("239.91"),
            accounts = listOf(
                WidgetAccountRow("Everyday AED", BigDecimal("200.00"), "AED", 0xFF168059.toInt(), baseBalance = null),
                WidgetAccountRow("Travel USD", BigDecimal("100.00"), "USD", 0xFF487CCC.toInt(), baseBalance = BigDecimal("27.25")),
                WidgetAccountRow("Holiday EUR", BigDecimal("50.00"), "EUR", 0xFF8964CE.toInt(), baseBalance = BigDecimal("12.66")),
            ),
            spendingRows = emptyList(),
            spendingTotal = BigDecimal.ZERO,
            recentActivity = emptyList(),
            events = emptyList(),
        )
        val configure = Intent(context, HomeWidgetConfigurationActivity::class.java)
        val open = Intent(Intent.ACTION_MAIN)
        for (layout in HomeWidgetLayout.entries) for (size in listOf(DpSize(250.dp, 180.dp), DpSize(320.dp, 250.dp))) {
            val result = GlanceRemoteViews().compose(
                context = context, size = size, state = null, appWidgetOptions = Bundle(),
            ) {
                JvyHomeWidgetContent(
                    settings = HomeWidgetSettings(cardId = HomeWidgetCardId.ACCOUNT_SUMMARY, layout = layout),
                    defaultCard = HomeWidgetCardId.ACCOUNT_SUMMARY,
                    data = ready,
                    configure = configure,
                    open = open,
                )
            }
            result.remoteViews.apply(context, FrameLayout(context))
        }
    }
}
