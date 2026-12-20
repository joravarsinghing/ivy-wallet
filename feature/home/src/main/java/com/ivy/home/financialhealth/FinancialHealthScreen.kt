package com.ivy.home.financialhealth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ivy.base.analytics.AnalyticsCard
import com.ivy.base.analytics.ChartKind
import com.ivy.base.analytics.ChartSeries
import com.ivy.base.analytics.ChartValue
import com.ivy.base.analytics.Ink
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvySubsectionScaffold
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.LocalFinancialVisibility
import com.ivy.design.system.chart.JvyAnalyticsCard
import com.ivy.domain.usecase.financialhealth.FinancialHealthUserData
import com.ivy.domain.usecase.financialhealth.FinancialMetric
import com.ivy.domain.usecase.financialhealth.FinancialMetricStatus
import com.ivy.domain.usecase.financialhealth.FinancialMetricUnit
import com.ivy.domain.usecase.financialhealth.FinancialPillar
import com.ivy.home.R
import com.ivy.navigation.FinancialHealthPage
import com.ivy.navigation.FinancialHealthScreen
import com.ivy.navigation.GoalsScreen
import com.ivy.navigation.LoansScreen
import com.ivy.navigation.PlannedPaymentsScreen
import com.ivy.navigation.ReportScreen
import com.ivy.navigation.Screen
import com.ivy.navigation.navigation
import com.ivy.navigation.screenScopedViewModel
import com.ivy.ui.money.formatDecimalMoney
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun FinancialHealthScreen(screen: FinancialHealthScreen) {
    val navigation = navigation()
    val model: FinancialHealthViewModel = screenScopedViewModel()
    val state by model.uiState.collectAsState()
    FinancialHealthContent(
        screen.page, state, { navigation.back() }, navigation::navigateTo, model::refresh,
        model::saveUserData, model::recordCheckIn,
    )
}

@Composable
internal fun FinancialHealthContent(
    page: FinancialHealthPage,
    state: FinancialHealthState,
    onBack: () -> Unit,
    open: (Screen) -> Unit,
    retry: () -> Unit,
    saveData: (FinancialHealthUserData) -> Unit = {},
    checkIn: (List<Int>) -> Unit = {},
) {
    val title = when (page) {
        FinancialHealthPage.OVERVIEW -> R.string.financial_health_title
        FinancialHealthPage.GUIDE -> R.string.financial_health_guide
        FinancialHealthPage.SCENARIO -> R.string.financial_health_scenario
        FinancialHealthPage.PROFILE -> R.string.financial_health_profile
    }
    val hidden = LocalFinancialVisibility.current.hidden
    JvySubsectionScaffold(stringResource(title), onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = JvySpacing.PageGutter, end = JvySpacing.PageGutter, bottom = JvySpacing.Section,
            ),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Group),
        ) {
            if (hidden) {
                item { Text(stringResource(R.string.financial_health_hidden)) }
            } else when (state) {
                FinancialHealthState.Loading -> item { Text(stringResource(R.string.financial_health_loading)) }
                FinancialHealthState.Failed -> item {
                    Text(stringResource(R.string.financial_health_error))
                    HealthAction(stringResource(R.string.financial_health_retry), retry)
                }
                is FinancialHealthState.Ready -> when (page) {
                    FinancialHealthPage.OVERVIEW -> item {
                        Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Section)) {
                            HealthOverview(state, open)
                        }
                    }
                    FinancialHealthPage.GUIDE -> item { FinancialGuide(state, saveData) }
                    FinancialHealthPage.SCENARIO -> item { ScenarioLab(state) }
                    FinancialHealthPage.PROFILE -> item {
                        FinancialHealthProfile(state, saveData, checkIn)
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthOverview(state: FinancialHealthState.Ready, open: (Screen) -> Unit) {
    HealthSection {
        Text(stringResource(R.string.financial_health_overview_intro))
        if (state.forecastUnavailable) Text(stringResource(R.string.financial_health_forecast_unavailable))
        state.report.metrics.filter { it.value != null && it.unit == FinancialMetricUnit.CURRENCY }
            .forEach { metric ->
                HealthAmount(metric.title, formatDecimalMoney(requireNotNull(metric.value), state.currency))
            }
    }
    HealthSection {
        Text(stringResource(R.string.financial_health_indicators), style = JvyTypography.SectionTitle)
        FinancialPillar.entries.forEach { pillar ->
            val metrics = state.report.metrics.filter { it.pillar == pillar && it.value != null }
            if (metrics.isNotEmpty()) {
                Text(pillar.label, style = JvyTypography.SectionTitle)
                metrics.forEach { metric ->
                    IndicatorRow(metric, state.currency)
                }
            }
        }
    }
    val priorities = state.report.priorities
    if (priorities.isNotEmpty()) {
        priorities.forEach { priority ->
            HealthSection {
                Text(priority.title, style = JvyTypography.SectionTitle)
                Text(priority.observedCondition)
                Text(priority.nextAction)
                val destination: Screen? = when (priority.destination) {
                    "money_coming_up" -> PlannedPaymentsScreen
                    "loans" -> LoansScreen
                    "reports" -> ReportScreen
                    "goals", "emergency_fund" -> GoalsScreen
                    "financial_guide" -> FinancialHealthScreen(FinancialHealthPage.GUIDE)
                    "financial_health" -> FinancialHealthScreen(FinancialHealthPage.PROFILE)
                    else -> null
                }
                destination?.let { HealthAction(stringResource(R.string.financial_health_review)) { open(it) } }
            }
        }
    }
    SavingsHistory(state)
    HealthSection {
        HealthAction(stringResource(R.string.financial_health_guide)) {
            open(FinancialHealthScreen(FinancialHealthPage.GUIDE))
        }
        HealthAction(stringResource(R.string.financial_health_scenario)) {
            open(FinancialHealthScreen(FinancialHealthPage.SCENARIO))
        }
        HealthAction(stringResource(R.string.financial_health_profile)) {
            open(FinancialHealthScreen(FinancialHealthPage.PROFILE))
        }
    }
    HealthSection {
        Text(stringResource(R.string.financial_health_confidence), style = JvyTypography.SectionTitle)
        state.report.confidence.reasons.forEach { Text(it, style = JvyTypography.Supporting) }
        Text(stringResource(R.string.financial_health_overview_limits), style = JvyTypography.Supporting)
    }
}

@Composable
private fun IndicatorRow(metric: FinancialMetric, currency: String) {
    val value = metric.value ?: return
    HealthSection {
        Text(metric.title, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatMetricValue(metric, value, currency), style = JvyTypography.AmountSmall)
        Text(stringResource(statusLabel(metric.status)), style = JvyTypography.Supporting)
        metric.targetValue?.let { target ->
            Text(
                stringResource(R.string.financial_health_target, formatMetricValue(metric, target, currency)),
                style = JvyTypography.Supporting,
            )
        }
        metric.historicalComparison?.let { Text(it, style = JvyTypography.Supporting) }
        metric.recommendedAction?.let { Text(it, style = JvyTypography.Supporting) }
    }
}

@Composable
private fun formatMetricValue(metric: FinancialMetric, value: BigDecimal, currency: String): String =
    when (metric.unit) {
        FinancialMetricUnit.CURRENCY -> formatDecimalMoney(value, currency)
        FinancialMetricUnit.PERCENT -> "${value.stripTrailingZeros().toPlainString()}%"
        FinancialMetricUnit.MONTHS -> stringResource(
            R.string.financial_health_months_value,
            value.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString(),
        )
        FinancialMetricUnit.COUNT, FinancialMetricUnit.SCORE -> value.toBigInteger().toString()
        FinancialMetricUnit.RATIO, FinancialMetricUnit.TEXT -> value.toPlainString()
    }

private fun statusLabel(status: FinancialMetricStatus): Int = when (status) {
    FinancialMetricStatus.HEALTHY -> R.string.financial_health_status_healthy
    FinancialMetricStatus.NEEDS_ATTENTION -> R.string.financial_health_status_attention
    FinancialMetricStatus.AT_RISK -> R.string.financial_health_status_risk
    FinancialMetricStatus.INSUFFICIENT_DATA -> R.string.financial_health_status_insufficient
    FinancialMetricStatus.NOT_APPLICABLE -> R.string.financial_health_status_not_applicable
}

@Composable
private fun SavingsHistory(state: FinancialHealthState.Ready) {
    val title = stringResource(R.string.financial_health_history_title)
    val series = stringResource(R.string.financial_health_history_series)
    val card = remember(state.history, title, series) {
        val points = state.history.takeLast(12).mapNotNull { entry ->
            val value = entry.metricValues["savings_rate"]?.toBigDecimalOrNull() ?: return@mapNotNull null
            val date = runCatching { LocalDate.parse(entry.date) }.getOrNull() ?: return@mapNotNull null
            ChartValue(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)), value, date = date)
        }
        AnalyticsCard(
            id = "financial_health_savings_history",
            title = title,
            explanation = "",
            kind = ChartKind.LINE,
            series = listOf(ChartSeries(series, Ink.INCOME, points)),
            unit = "%",
        )
    }
    if (state.history.size < 2 || card.series.single().values.size < 2) {
        HealthSection {
            Text(title, style = JvyTypography.SectionTitle)
            Text(stringResource(R.string.financial_health_history_empty), style = JvyTypography.Supporting)
        }
    } else {
        JvyAnalyticsCard(card, horizontalPadding = 0.dp)
    }
}

@Composable
internal fun HealthAction(label: String, onClick: () -> Unit) {
    JvyOutlinedButton(onClick, modifier = Modifier.fillMaxWidth()) { Text(label) }
}

@Composable
internal fun HealthSection(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
    ) { content() }
}

@Composable
internal fun HealthAmount(label: String, value: String) {
    Text(label, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = JvyTypography.AmountSmall)
}
