package com.ivy.home.financialhealth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.ivy.base.analytics.AnalyticsCard
import com.ivy.base.analytics.ChartKind
import com.ivy.base.analytics.ChartSeries
import com.ivy.base.analytics.ChartValue
import com.ivy.base.analytics.Ink
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.chart.JvyTrendPlot
import com.ivy.design.system.chart.jvyLineBand
import com.ivy.domain.usecase.financialhealth.ScenarioComparison
import com.ivy.domain.usecase.financialhealth.ScenarioInput
import com.ivy.domain.usecase.financialhealth.ScenarioLabCalculator
import com.ivy.domain.usecase.financialhealth.ScenarioRequest
import com.ivy.home.R
import com.ivy.ui.money.formatDecimalMoney
import java.math.BigDecimal
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

private enum class ScenarioField(val label: Int, val precision: Int = 2) {
    OPENING(R.string.financial_health_opening_available),
    INCOME(R.string.financial_health_monthly_income),
    ESSENTIALS(R.string.financial_health_essential),
    DISCRETIONARY(R.string.financial_health_discretionary),
    DEBT_PAYMENT(R.string.financial_health_debt_payment),
    DEBT_BALANCE(R.string.financial_health_debt_balance),
    INVESTMENTS(R.string.financial_health_investable),
    GOALS(R.string.financial_health_goal_contribution),
    LOST_MONTHS(R.string.financial_health_lost_months, 0),
    INCOME_REDUCTION(R.string.financial_health_income_reduction),
    INCOME_DELAY(R.string.financial_health_income_delay, 0),
    EMERGENCY_EXPENSE(R.string.financial_health_emergency_expense),
    RENT_INCREASE(R.string.financial_health_rent_increase),
    MARKET_LOSS(R.string.financial_health_market_loss),
    BORROWING(R.string.financial_health_borrowing),
    BORROWING_RATE(R.string.financial_health_borrowing_rate),
    PURCHASE(R.string.financial_health_major_purchase),
    REIMBURSEMENT(R.string.financial_health_reimbursement),
    REIMBURSEMENT_DELAY(R.string.financial_health_reimbursement_delay, 0),
    LIVING_COST_INCREASE(R.string.financial_health_living_cost_increase),
}

private enum class ScenarioPreset(val label: Int) {
    CUSTOM(R.string.financial_health_preset_custom),
    INCOME_STOPS(R.string.financial_health_preset_income_stops),
    INCOME_DROPS(R.string.financial_health_preset_income_drops),
    EMERGENCY_EXPENSE(R.string.financial_health_preset_emergency),
    MAJOR_PURCHASE(R.string.financial_health_preset_purchase),
}

private fun ScenarioPreset.shockField(): ScenarioField? = when (this) {
    ScenarioPreset.CUSTOM -> null
    ScenarioPreset.INCOME_STOPS -> ScenarioField.LOST_MONTHS
    ScenarioPreset.INCOME_DROPS -> ScenarioField.INCOME_REDUCTION
    ScenarioPreset.EMERGENCY_EXPENSE -> ScenarioField.EMERGENCY_EXPENSE
    ScenarioPreset.MAJOR_PURCHASE -> ScenarioField.PURCHASE
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScenarioLab(state: FinancialHealthState.Ready) {
    val initialCash = state.available?.takeIf { it.signum() >= 0 }?.setScale(2, java.math.RoundingMode.DOWN)
    val initialEssentials = state.baseline?.monthlyBaseline?.takeIf { it.signum() > 0 }
    val fields = remember(state) {
        mutableStateMapOf(
            ScenarioField.OPENING to initialCash?.toPlainString().orEmpty(),
            ScenarioField.ESSENTIALS to initialEssentials?.stripTrailingZeros()?.toPlainString().orEmpty(),
        )
    }
    var days by remember { mutableStateOf("90") }
    var advanced by remember { mutableStateOf(false) }
    var preset by remember { mutableStateOf(ScenarioPreset.CUSTOM) }
    var result by remember(state) { mutableStateOf<ScenarioComparison?>(null) }
    var invalid by remember(state) { mutableStateOf(false) }
    fun update(field: ScenarioField, value: String) {
        fields[field] = value
        result = null
        invalid = false
    }
    val ready = listOf(ScenarioField.OPENING, ScenarioField.INCOME, ScenarioField.ESSENTIALS)
        .all { fields[it].orEmpty().toBigDecimalOrNull() != null }

    HealthSection {
        Text(stringResource(R.string.financial_health_scenario_intro, state.currency))
        ScenarioStartingPoint(state)
        Text(
            stringResource(R.string.financial_health_preset_heading),
            style = JvyTypography.SectionTitle,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            ScenarioPreset.entries.forEach { option ->
                FilterChip(
                    selected = preset == option,
                    onClick = {
                        preset = option
                        result = null
                        invalid = false
                    },
                    shape = JvyShapes.Control,
                    label = { Text(stringResource(option.label)) },
                )
            }
        }
        val basics = ScenarioField.entries.take(3)
        val visible = basics + listOfNotNull(preset.shockField().takeUnless { advanced })
        visible.forEach { field ->
            HealthDecimal(field.label, fields[field].orEmpty(), field.precision) { update(field, it) }
        }
        if (advanced) {
            (ScenarioField.entries.drop(3)).forEach { field ->
                HealthDecimal(field.label, fields[field].orEmpty(), field.precision) { update(field, it) }
            }
        }
        HealthAction(stringResource(if (advanced) R.string.financial_health_fewer_inputs else R.string.financial_health_more_inputs)) {
            advanced = !advanced
        }
        HealthDecimal(R.string.financial_health_horizon, days, precision = 0) {
            days = it
            result = null
            invalid = false
        }
        if (!ready) {
            Text(
                stringResource(R.string.financial_health_scenario_required_hint),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        JvyButton(
            onClick = {
                result = runCatching {
                    ScenarioLabCalculator.simulate(scenarioRequest(state, fields, days))
                }.getOrNull()
                invalid = result == null
            },
            enabled = ready,
        ) { Text(stringResource(R.string.financial_health_simulate)) }
        HealthAction(stringResource(R.string.financial_health_reset)) {
            fields.clear()
            fields[ScenarioField.OPENING] = initialCash?.toPlainString().orEmpty()
            fields[ScenarioField.ESSENTIALS] = initialEssentials?.stripTrailingZeros()?.toPlainString().orEmpty()
            days = "90"
            preset = ScenarioPreset.CUSTOM
            result = null
            invalid = false
        }
        if (invalid) Text(stringResource(R.string.financial_health_scenario_input_hint))
        result?.let { ScenarioResults(it, state.currency) }
    }
}

@Composable
private fun ScenarioStartingPoint(state: FinancialHealthState.Ready) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(JvySpacing.Group),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        ) {
            Text(stringResource(R.string.financial_health_starting_point), style = JvyTypography.SectionTitle)
            StartingPointRow(
                stringResource(R.string.financial_health_starting_available),
                state.available?.let { formatDecimalMoney(it, state.currency) }
                    ?: stringResource(R.string.financial_health_starting_available_unavailable),
            )
            StartingPointRow(
                stringResource(R.string.financial_health_starting_surplus),
                state.monthlySurplus?.let { formatDecimalMoney(it, state.currency) }
                    ?: stringResource(R.string.financial_health_starting_surplus_unavailable),
            )
            StartingPointRow(
                stringResource(R.string.financial_health_starting_essentials),
                state.baseline?.monthlyBaseline?.let { baseline ->
                    stringResource(R.string.financial_health_starting_essentials_value, formatDecimalMoney(baseline, state.currency))
                } ?: stringResource(R.string.financial_health_starting_essentials_unavailable),
            )
            Text(
                stringResource(R.string.financial_health_starting_note),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StartingPointRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
        Text(label, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = JvyTypography.AmountSmall)
    }
}

private fun scenarioRequest(
    state: FinancialHealthState.Ready,
    fields: Map<ScenarioField, String>,
    days: String,
): ScenarioRequest {
    fun value(field: ScenarioField) = fields[field].orEmpty().trim().ifEmpty { "0" }.toBigDecimal()
    fun required(field: ScenarioField) = fields[field].orEmpty().toBigDecimal()
    return ScenarioRequest(
        input = ScenarioInput(
            openingReserves = required(ScenarioField.OPENING),
            monthlyIncome = required(ScenarioField.INCOME),
            monthlyEssentialExpenses = required(ScenarioField.ESSENTIALS),
            monthlyDiscretionaryExpenses = value(ScenarioField.DISCRETIONARY),
            monthlyDebtPayments = value(ScenarioField.DEBT_PAYMENT),
            totalDebt = value(ScenarioField.DEBT_BALANCE),
            investableAssets = value(ScenarioField.INVESTMENTS),
            monthlyGoalContribution = value(ScenarioField.GOALS),
        ),
        asOfDate = state.date,
        horizonDays = days.toInt(),
        completeIncomeLossMonths = value(ScenarioField.LOST_MONTHS).intValueExact(),
        partialIncomeReductionPercent = value(ScenarioField.INCOME_REDUCTION),
        delayedIncomeDays = value(ScenarioField.INCOME_DELAY).intValueExact(),
        unexpectedExpense = value(ScenarioField.EMERGENCY_EXPENSE),
        rentIncreaseMonthly = value(ScenarioField.RENT_INCREASE),
        marketDeclinePercent = value(ScenarioField.MARKET_LOSS),
        newBorrowing = value(ScenarioField.BORROWING),
        newBorrowingAnnualRatePercent = value(ScenarioField.BORROWING_RATE),
        majorPurchase = value(ScenarioField.PURCHASE),
        delayedReimbursementAmount = value(ScenarioField.REIMBURSEMENT),
        delayedReimbursementDays = value(ScenarioField.REIMBURSEMENT_DELAY).intValueExact(),
        livingCostIncreasePercent = value(ScenarioField.LIVING_COST_INCREASE),
    )
}

@Composable
internal fun ScenarioResults(result: ScenarioComparison, currency: String) {
    val baseline = stringResource(R.string.financial_health_baseline)
    val scenario = stringResource(R.string.financial_health_alternative)
    val formatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val band = remember(result, currency, baseline, scenario) {
        val before = result.baselineTrajectory.map { ChartValue(it.date.toString(), it.reserves, date = it.date) }
        val after = result.scenarioTrajectory.map { ChartValue(it.date.toString(), it.reserves, date = it.date) }
        jvyLineBand(AnalyticsCard("scenario", "", "", ChartKind.LINE, listOf(
            ChartSeries(baseline, Ink.BALANCE, before), ChartSeries(scenario, Ink.SPENDING, after),
        ), currency))
    }
    var day by remember(result) { mutableIntStateOf(result.horizonDays) }
    Text(stringResource(R.string.financial_health_reserve_comparison), style = JvyTypography.SectionTitle)
    Text(stringResource(R.string.financial_health_scenario_legend))
    JvyTrendPlot(band, stringResource(R.string.financial_health_plot_start),
        stringResource(R.string.financial_health_plot_day, result.horizonDays))
    val dayLabel = stringResource(R.string.financial_health_choose_day, day)
    Text(dayLabel)
    Slider(value = day.toFloat(), onValueChange = { day = it.roundToInt() },
        valueRange = 0f..result.horizonDays.toFloat(), modifier = Modifier.semantics { contentDescription = dayLabel })
    val selected = result.scenarioTrajectory[day]
    Text(selected.date.format(formatter))
    HealthAmount(baseline, com.ivy.ui.money.formatDecimalMoney(result.baselineTrajectory[day].reserves, currency))
    HealthAmount(scenario, com.ivy.ui.money.formatDecimalMoney(selected.reserves, currency))
    HealthMoney(R.string.financial_health_monthly_surplus, result.revisedMonthlySurplus, currency)
    HealthMoney(R.string.financial_health_goal_impact, result.goalImpact, currency)
    HealthMoney(R.string.financial_health_debt_change, result.debtIncrease, currency)
    HealthMoney(R.string.financial_health_wealth_change, result.netWorthChange, currency)
    val shortage = result.earliestShortfallDate
    if (shortage == null) {
        Text(stringResource(R.string.financial_health_no_shortfall))
    } else {
        Text(stringResource(R.string.financial_health_first_shortfall, shortage.format(formatter),
            requireNotNull(result.survivalRunwayDays)))
        HealthMoney(R.string.financial_health_shortfall_amount, result.earliestShortfallAmount, currency)
    }
    Text(result.assumptions, style = JvyTypography.Supporting)
}
