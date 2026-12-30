package com.ivy.home.financialhealth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box as LayoutBox
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ivy.base.analytics.AnalyticsCard
import com.ivy.base.analytics.ChartKind
import com.ivy.base.analytics.ChartSeries
import com.ivy.base.analytics.ChartValue
import com.ivy.base.analytics.Ink
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvySectionHelp
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvySubsectionScaffold
import com.ivy.design.system.JvyTextButton
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.LocalFinancialVisibility
import com.ivy.design.system.chart.JvyAnalyticsCard
import com.ivy.domain.usecase.financialhealth.ConfidenceLevel
import com.ivy.domain.usecase.financialhealth.FinancialHealthUserData
import com.ivy.domain.usecase.financialhealth.FinancialMetric
import com.ivy.domain.usecase.financialhealth.FinancialMetricStatus
import com.ivy.domain.usecase.financialhealth.FinancialMetricUnit
import com.ivy.domain.usecase.financialhealth.FinancialPillar
import com.ivy.domain.usecase.financialhealth.PriorityRecommendation
import com.ivy.home.R
import com.ivy.home.WealthScoreSummary
import com.ivy.home.wealthScoreBandLabel
import com.ivy.home.wealthScoreColor
import com.ivy.ui.R as HelpStrings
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
                    FinancialHealthPage.OVERVIEW -> overviewItems(state, open)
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

private fun LazyListScope.overviewItems(state: FinancialHealthState.Ready, open: (Screen) -> Unit) {
    item(key = "overview-summary", contentType = "summary") { WealthScoreDial(state) }
    item(key = "overview-metrics", contentType = "indicators") { DialMetricList(state) }
    state.report.priorities.firstOrNull()?.let { priority ->
        item(key = "overview-improvement", contentType = "priority") { NextImprovementCard(priority, open) }
    }
    item(key = "overview-tools", contentType = "tools") { DialTools(open) }
    item(key = "overview-footnote", contentType = "coverage") {
        Text(
            stringResource(R.string.financial_health_dial_footnote),
            style = JvyTypography.Supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val GaugeMaxDiameter = 280.dp
private val GaugeLargeTextMaxDiameter = 340.dp
private const val GaugeWidthFraction = 0.73f
private const val GaugeStrokeFraction = 0.074f

@Composable
private fun WealthScoreDial(state: FinancialHealthState.Ready) {
    val score = state.report.wealthScore
    val colors = MaterialTheme.colorScheme
    val bandText = when (score.band) {
        com.ivy.domain.usecase.financialhealth.WealthScoreBand.NEEDS_ATTENTION ->
            stringResource(R.string.financial_health_dial_attention)
        com.ivy.domain.usecase.financialhealth.WealthScoreBand.BALANCED ->
            stringResource(R.string.financial_health_dial_balanced)
        com.ivy.domain.usecase.financialhealth.WealthScoreBand.GOOD ->
            stringResource(R.string.financial_health_dial_good)
    }
    val progress = score.score.coerceIn(1, 10) / 10f
    val description = stringResource(
        R.string.financial_health_wealth_scale_description, score.score, bandText,
    )
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val largeText = LocalDensity.current.fontScale > 1.3f
            val widthFraction = if (largeText) 1f else GaugeWidthFraction
            val maxDiameter = if (largeText) GaugeLargeTextMaxDiameter else GaugeMaxDiameter
            val diameter = (maxWidth * widthFraction).coerceAtMost(maxDiameter)
            val strokeWidth = diameter * GaugeStrokeFraction
            val arcHeight = diameter / 2 + strokeWidth
            val scoreSize = (diameter.value * 0.19f).coerceIn(30f, if (largeText) 40f else 48f)
            val scoreStyle = JvyTypography.AmountLarge.copy(
                fontSize = scoreSize.sp,
                lineHeight = (scoreSize * 1.2f).sp,
            )
            LayoutBox(
                Modifier.width(diameter).heightIn(min = arcHeight)
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.TopCenter,
            ) {
                Canvas(Modifier.matchParentSize()) {
                    val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
                    val diameterPx = diameter.toPx()
                    val arcSpan = (diameterPx - stroke.width).coerceAtLeast(0f)
                    val topLeft = Offset(stroke.width / 2f, stroke.width / 2f)
                    val arcSize = Size(arcSpan, arcSpan)
                    drawArc(colors.outlineVariant, 180f, 180f, false, topLeft, arcSize, style = stroke)
                    drawArc(colors.primary, 180f, 180f * progress, false, topLeft, arcSize, style = stroke)
                }
                LayoutBox(
                    Modifier.width(diameter).heightIn(min = diameter / 2),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Column(
                        Modifier.padding(bottom = JvySpacing.Tight),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "${score.score}.0",
                            style = scoreStyle,
                            color = colors.primary,
                        )
                        Text(
                            stringResource(R.string.financial_health_dial_out_of),
                            style = JvyTypography.Supporting,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Text(
            bandText,
            style = JvyTypography.SectionTitle,
            color = wealthScoreColor(score.band),
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.financial_health_dial_caption),
            style = JvyTypography.Supporting,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        HorizontalDivider(
            Modifier.padding(vertical = JvySpacing.Related),
            color = colors.outlineVariant,
        )
    }
}

@Composable
private fun DialMetricList(state: FinancialHealthState.Ready) {
    val metrics = state.report.metrics.associateBy { it.id }
    val colors = MaterialTheme.colorScheme
    val warning = com.ivy.design.system.LocalJvyWarningPalette.current
    fun statusColor(status: FinancialMetricStatus): Color = when (status) {
        FinancialMetricStatus.HEALTHY -> colors.secondary
        FinancialMetricStatus.NEEDS_ATTENTION -> warning.warning
        FinancialMetricStatus.AT_RISK -> colors.error
        FinancialMetricStatus.NOT_APPLICABLE -> colors.primary
        FinancialMetricStatus.INSUFFICIENT_DATA -> colors.onSurfaceVariant
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(JvySpacing.Group)) {
        metrics["emergency_coverage"]?.let { metric ->
            metric.value?.let { value ->
                val target = metric.targetValue
                val attainment = target?.takeIf { it.signum() > 0 }?.let {
                    value.divide(it, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
                }
                if (attainment != null) {
                    DialMetricRow(
                        title = stringResource(R.string.financial_health_dial_emergency),
                        value = formatMetricValue(metric, value, state.currency),
                        supporting = stringResource(
                            R.string.financial_health_dial_target,
                            formatMetricValue(metric, target, state.currency),
                        ),
                        valueColor = statusColor(metric.status),
                        progress = attainment,
                        barColor = statusColor(metric.status),
                    )
                }
            }
        }
        metrics["savings_rate"]?.let { metric ->
            metric.value?.let { value ->
                DialMetricRow(
                    title = stringResource(R.string.financial_health_dial_savings_rate),
                    value = formatMetricValue(metric, value, state.currency),
                    supporting = stringResource(R.string.financial_health_dial_of_income_saved),
                    valueColor = statusColor(metric.status),
                    progress = (value.toFloat() / 100f).coerceIn(0f, 1f),
                    barColor = statusColor(metric.status),
                )
            }
        }
        metrics["debt_affordability"]?.let { metric ->
            metric.value?.let { value ->
                DialMetricRow(
                    title = stringResource(R.string.financial_health_dial_debt),
                    value = formatMetricValue(metric, value, state.currency),
                    supporting = stringResource(R.string.financial_health_dial_of_income_debt),
                    valueColor = statusColor(metric.status),
                    progress = (value.toFloat() / 100f).coerceIn(0f, 1f),
                    barColor = statusColor(metric.status),
                )
            }
        }
        metrics["cash_flow"]?.let { metric ->
            metric.value?.let { value ->
                val healthy = metric.status == FinancialMetricStatus.HEALTHY
                val amount = formatMetricValue(metric, value, state.currency)
                DialMetricRow(
                    title = stringResource(R.string.financial_health_dial_cash_flow),
                    value = when {
                        healthy && value.signum() > 0 -> stringResource(R.string.financial_health_dial_positive)
                        healthy -> amount
                        value.signum() < 0 -> stringResource(R.string.financial_health_dial_negative)
                        else -> stringResource(R.string.financial_health_dial_balance_state)
                    },
                    supporting = stringResource(
                        R.string.financial_health_dial_cash_score,
                        amount,
                        state.report.wealthScore.cashFlowScore,
                    ),
                    valueColor = statusColor(metric.status),
                    progress = (state.report.wealthScore.cashFlowScore / 10f).coerceIn(0f, 1f),
                    barColor = statusColor(metric.status),
                )
            }
        }
    }
}

@Composable
private fun DialMetricRow(
    title: String,
    value: String,
    supporting: String?,
    valueColor: Color,
    progress: Float,
    barColor: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                modifier = Modifier.weight(1f),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(value, style = JvyTypography.Label, color = valueColor)
        }
        if (supporting != null) {
            Text(
                supporting,
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LinearProgressIndicator(
            progress = progress.coerceIn(0f, 1f),
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(JvyShapes.Control),
            color = barColor,
            trackColor = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

@Composable
private fun NextImprovementCard(priority: PriorityRecommendation, open: (Screen) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        color = colors.primaryContainer,
    ) {
        Column(
            Modifier.padding(JvySpacing.Group),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight),
        ) {
            Text(
                stringResource(R.string.financial_health_next_improvement),
                style = JvyTypography.Label,
                color = colors.onPrimaryContainer,
            )
            Text(priority.title, style = JvyTypography.SectionTitle, color = colors.onPrimaryContainer)
            Text(priority.nextAction, style = JvyTypography.Supporting, color = colors.onPrimaryContainer)
            val destination = priorityDestination(priority.destination)
            val label = priorityDestinationLabel(priority.destination)
            if (destination != null && label != null) {
                JvyTextButton({ open(destination) }) {
                    Text(
                        stringResource(R.string.financial_health_review_in, stringResource(label)) + " →",
                        color = colors.onPrimaryContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun DialTools(open: (Screen) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
    ) {
        JvyOutlinedButton({ open(FinancialHealthScreen(FinancialHealthPage.GUIDE)) }, Modifier.weight(1f)) {
            Text(stringResource(R.string.financial_health_guide))
        }
        JvyOutlinedButton({ open(FinancialHealthScreen(FinancialHealthPage.SCENARIO)) }, Modifier.weight(1f)) {
            Text(stringResource(R.string.financial_health_scenario))
        }
    }
}

@Composable
private fun OverviewSummary(state: FinancialHealthState.Ready) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(JvySpacing.Group),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Group),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.financial_health_wealth_title),
                    modifier = Modifier.weight(1f),
                    style = JvyTypography.SectionTitle,
                )
                Text(
                    wealthScoreBandLabel(state.report.wealthScore.band),
                    style = JvyTypography.Label,
                    color = wealthScoreColor(state.report.wealthScore.band),
                )
                JvySectionHelp(
                    HelpStrings.string.help_financial_health_title,
                    HelpStrings.string.help_financial_health_body,
                    HelpStrings.string.help_financial_health_example,
                    HelpStrings.string.help_financial_health_why,
                    info = true,
                )
            }
            Text(
                stringResource(
                    R.string.financial_health_summary_as_of,
                    state.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                    state.currency,
                ),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.forecastUnavailable) Text(
                stringResource(R.string.financial_health_forecast_unavailable),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            WealthScoreSummary(
                score = state.report.wealthScore,
                currency = state.currency,
                hidden = false,
                showAmounts = true,
                showTitle = false,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val keyMetrics = listOf("cash_flow", "emergency_coverage", "liquidity_shortfall")
                .mapNotNull { id -> state.report.metrics.firstOrNull { it.id == id && it.value != null } }
            if (keyMetrics.isEmpty()) {
                Text(
                    stringResource(R.string.financial_health_empty_metrics),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                keyMetrics.forEach { metric -> OverviewMetricRow(metric, state.currency) }
            }
        }
    }
}

@Composable
private fun OverviewMetricRow(metric: FinancialMetric, currency: String) {
    val value = metric.value ?: return
    Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(metric.title, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatMetricValue(metric, value, currency), style = JvyTypography.AmountSmall)
            }
            Text(
                stringResource(statusLabel(metric.status)),
                style = JvyTypography.Label,
                color = metricStatusColor(metric.status),
            )
        }
        if (metric.id == "emergency_coverage") {
            val target = metric.targetValue
            if (target != null && target.signum() > 0) {
                val progress = value.divide(target, 4, RoundingMode.HALF_UP)
                    .toFloat().coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = progress,
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surface,
                )
                Text(
                    stringResource(R.string.financial_health_target, formatMetricValue(metric, target, currency)),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun metricStatusColor(status: FinancialMetricStatus): Color = when (status) {
    FinancialMetricStatus.HEALTHY -> MaterialTheme.colorScheme.secondary
    FinancialMetricStatus.NEEDS_ATTENTION -> MaterialTheme.colorScheme.tertiary
    FinancialMetricStatus.AT_RISK -> MaterialTheme.colorScheme.error
    FinancialMetricStatus.INSUFFICIENT_DATA,
    FinancialMetricStatus.NOT_APPLICABLE -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun OverviewPriorities(state: FinancialHealthState.Ready, open: (Screen) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.padding(JvySpacing.Group),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Group),
        ) {
            Text(stringResource(R.string.financial_health_priorities), style = JvyTypography.SectionTitle)
            state.report.priorities.take(2).forEachIndexed { index, priority ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PriorityCard(priority, open, primary = index == 0)
            }
        }
    }
}

@Composable
private fun PriorityCard(
    priority: PriorityRecommendation,
    open: (Screen) -> Unit,
    primary: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
        Text(priority.title, style = MaterialTheme.typography.titleMedium)
        Text(priority.observedCondition, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(priority.nextAction, style = JvyTypography.Body)
        val destination = priorityDestination(priority.destination)
        val label = priorityDestinationLabel(priority.destination)
        if (destination != null && label != null) {
            val content: @Composable () -> Unit = {
                Text(stringResource(R.string.financial_health_review_in, stringResource(label)))
            }
            if (primary) JvyButton({ open(destination) }, Modifier.fillMaxWidth()) { content() }
            else JvyOutlinedButton({ open(destination) }, Modifier.fillMaxWidth()) { content() }
        }
    }
}

private fun priorityDestination(destination: String): Screen? = when (destination) {
    "money_coming_up" -> PlannedPaymentsScreen
    "loans" -> LoansScreen
    "reports" -> ReportScreen
    "goals", "emergency_fund" -> GoalsScreen
    "financial_guide" -> FinancialHealthScreen(FinancialHealthPage.GUIDE)
    "financial_health" -> FinancialHealthScreen(FinancialHealthPage.PROFILE)
    else -> null
}

private fun priorityDestinationLabel(destination: String): Int? = when (destination) {
    "money_coming_up" -> R.string.financial_health_destination_upcoming
    "loans" -> R.string.financial_health_destination_loans
    "reports" -> R.string.financial_health_destination_reports
    "goals", "emergency_fund" -> R.string.financial_health_destination_goals
    "financial_guide" -> R.string.financial_health_destination_guide
    "financial_health" -> R.string.financial_health_destination_profile
    else -> null
}

@Composable
private fun OverviewIndicators(state: FinancialHealthState.Ready) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(JvySpacing.Group),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.financial_health_indicators_short),
                    modifier = Modifier.weight(1f),
                    style = JvyTypography.SectionTitle,
                )
                JvyTextButton({ expanded = !expanded }) {
                    Text(stringResource(if (expanded) R.string.financial_health_hide else R.string.financial_health_show))
                }
            }
            if (!expanded) {
                Text(
                    stringResource(R.string.financial_health_indicators_summary),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FinancialPillar.entries.forEach { pillar ->
                    val metrics = state.report.metrics.filter { it.pillar == pillar && it.value != null }
                    if (metrics.isNotEmpty()) {
                        Text(pillar.label, style = MaterialTheme.typography.titleMedium)
                        metrics.forEachIndexed { index, metric ->
                            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            IndicatorRow(metric, state.currency)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IndicatorRow(metric: FinancialMetric, currency: String) {
    val value = metric.value ?: return
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = JvySpacing.Related),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(metric.title, style = MaterialTheme.typography.titleSmall)
                Text(formatMetricValue(metric, value, currency), style = JvyTypography.AmountSmall)
            }
            Text(
                stringResource(statusLabel(metric.status)),
                style = JvyTypography.Label,
                color = metricStatusColor(metric.status),
            )
        }
        metric.targetValue?.let { target ->
            Text(
                stringResource(R.string.financial_health_target, formatMetricValue(metric, target, currency)),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        metric.historicalComparison?.let { Text(it, style = JvyTypography.Supporting) }
        metric.recommendedAction?.let { Text(it, style = JvyTypography.Supporting) }
    }
}

@Composable
private fun OverviewTools(open: (Screen) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.padding(JvySpacing.Group),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight),
        ) {
            Text(stringResource(R.string.financial_health_explore), style = JvyTypography.SectionTitle)
            JvyTextButton({ open(FinancialHealthScreen(FinancialHealthPage.GUIDE)) }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.financial_health_guide))
            }
            JvyTextButton({ open(FinancialHealthScreen(FinancialHealthPage.SCENARIO)) }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.financial_health_scenario))
            }
            JvyTextButton({ open(FinancialHealthScreen(FinancialHealthPage.PROFILE)) }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.financial_health_profile))
            }
        }
    }
}

@Composable
private fun OverviewCoverage(state: FinancialHealthState.Ready) {
    val confidence = state.report.confidence
    val level = when (confidence.level) {
        ConfidenceLevel.HIGH -> R.string.financial_health_confidence_high
        ConfidenceLevel.MEDIUM -> R.string.financial_health_confidence_medium
        ConfidenceLevel.LOW -> R.string.financial_health_confidence_low
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(JvySpacing.Group),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        ) {
            Text(stringResource(R.string.financial_health_confidence), style = JvyTypography.SectionTitle)
            Text(
                stringResource(R.string.financial_health_confidence_value, confidence.scorePercent, stringResource(level)),
                style = JvyTypography.Body,
            )
            confidence.reasons.take(2).forEach { reason ->
                Text(reason, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (confidence.reasons.size > 2) Text(
                stringResource(R.string.financial_health_confidence_more, confidence.reasons.size - 2),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.financial_health_overview_limits),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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
