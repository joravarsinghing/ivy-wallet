package com.ivy.home.financialhealth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTextButton
import com.ivy.design.system.JvyTypography
import com.ivy.domain.usecase.financialhealth.FinancialAccountSnapshot
import com.ivy.domain.usecase.financialhealth.FinancialHealthInput
import com.ivy.domain.usecase.financialhealth.FinancialHealthUserData
import com.ivy.domain.usecase.financialhealth.FinancialIndependenceCalculator
import com.ivy.domain.usecase.financialhealth.FinancialIndependenceRequest
import com.ivy.domain.usecase.financialhealth.InvestmentGrowthCalculator
import com.ivy.domain.usecase.financialhealth.InvestmentGrowthRequest
import com.ivy.domain.usecase.financialhealth.UserFinancialPreferences
import com.ivy.domain.usecase.financialhealth.calculateEmergencyPlanner
import com.ivy.home.R
import com.ivy.ui.money.JvyDecimalField
import com.ivy.ui.money.formatDecimalMoney
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private enum class GuideTool(val label: Int) {
    EMERGENCY(R.string.financial_health_emergency),
    INVESTMENT(R.string.financial_health_investment),
    INDEPENDENCE(R.string.financial_health_independence),
}

private fun BigDecimal?.plain(): String = this?.stripTrailingZeros()?.toPlainString().orEmpty()

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FinancialGuide(state: FinancialHealthState.Ready, saveData: (FinancialHealthUserData) -> Unit) {
    var tool by rememberSaveable { mutableStateOf(GuideTool.EMERGENCY) }
    HealthSection {
        Text(stringResource(R.string.financial_health_guide_intro, state.currency))
        Text(
            stringResource(R.string.financial_health_guide_uses_wallet),
            style = JvyTypography.Supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            GuideTool.entries.forEach { candidate ->
                FilterChip(
                    selected = tool == candidate,
                    onClick = { tool = candidate },
                    shape = JvyShapes.Control,
                    label = { Text(stringResource(candidate.label)) },
                )
            }
        }
        when (tool) {
            GuideTool.EMERGENCY -> EmergencyGuide(state, saveData)
            GuideTool.INVESTMENT -> InvestmentGuide(state, saveData)
            GuideTool.INDEPENDENCE -> IndependenceGuide(state, saveData)
        }
    }
}

@Composable
private fun GuideResultCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(JvySpacing.Group),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
            content = content,
        )
    }
}

@Composable
private fun AssumptionToggle(editing: Boolean, onChange: (Boolean) -> Unit) {
    JvyTextButton(
        onClick = { onChange(!editing) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(
            if (editing) R.string.financial_health_hide_assumptions
            else R.string.financial_health_adjust_assumptions,
        ))
    }
}

@Composable
private fun EmergencyGuide(state: FinancialHealthState.Ready, saveData: (FinancialHealthUserData) -> Unit) {
    val currency = state.currency
    val date = state.date
    var essential by remember(date) { mutableStateOf(state.baseline?.monthlyBaseline?.plain().orEmpty()) }
    var reserve by remember(date) { mutableStateOf(state.emergencyReserves?.plain().orEmpty()) }
    var contribution by remember(date) { mutableStateOf(state.userData.monthlyEmergencyContribution) }
    var months by remember(date) { mutableStateOf(state.userData.emergencyMonthsTarget.toString()) }
    var editing by rememberSaveable(date) { mutableStateOf(false) }
    val baseline = essential.toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
    val balance = reserve.toBigDecimalOrNull()
    val plan = contribution.toBigDecimalOrNull()
    val target = months.toIntOrNull()?.takeIf { it in 1..24 }
    val valid = baseline != null && balance != null && plan != null && plan.signum() >= 0 && target != null
    val result = if (valid) {
        calculateEmergencyPlanner(FinancialHealthInput(
            date, currency,
            accounts = listOf(FinancialAccountSnapshot("assumption", "", currency, balance)),
            preferences = UserFinancialPreferences(
                emergencyMonthsTarget = target, baselineOverride = baseline, baselineConfirmed = true,
                monthlyEmergencyContribution = plan,
            ),
        ))
    } else null

    Text(stringResource(R.string.financial_health_emergency), style = JvyTypography.SectionTitle)
    if (result != null) {
        GuideResultCard {
            val targetAmount = result.selectedTarget
            if (targetAmount != null && targetAmount.signum() > 0) {
                val progress = result.currentReserves.divide(targetAmount, 4, RoundingMode.HALF_UP)
                    .toFloat().coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = progress,
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surface,
                )
            }
            HealthMoney(R.string.financial_health_first_milestone, result.firstMilestoneAmount, currency)
            HealthMoney(R.string.financial_health_target_amount, result.selectedTarget, currency)
            HealthMoney(R.string.financial_health_amount_left, result.gap, currency)
            result.estimatedMonthsToTarget?.toDouble()?.takeIf { it <= 1_200 }?.let {
                val finish = date.plusMonths(kotlin.math.ceil(it).toLong())
                HealthAmount(stringResource(R.string.financial_health_target_date),
                    finish.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
            }
            Text(stringResource(R.string.financial_health_emergency_assumptions), style = JvyTypography.Supporting)
        }
        AssumptionToggle(editing) { editing = it }
    }
    if (result == null || editing) {
        HealthDecimal(R.string.financial_health_essential, essential) { essential = it }
        HealthDecimal(R.string.financial_health_reserves, reserve) { reserve = it }
        HealthDecimal(R.string.financial_health_monthly_contribution, contribution) { contribution = it }
        HealthDecimal(R.string.financial_health_coverage_target, months, precision = 0) { months = it }
        if (valid) {
            HealthAction(stringResource(R.string.financial_health_save_assumptions)) {
                saveData(state.userData.copy(
                    baselineOverride = baseline.plain(),
                    baselineConfirmed = true,
                    monthlyEmergencyContribution = plan.plain(),
                    emergencyMonthsTarget = target,
                ))
            }
        } else {
            Text(stringResource(R.string.financial_health_emergency_input_hint), style = JvyTypography.Supporting)
        }
    }
}

@Composable
private fun InvestmentGuide(state: FinancialHealthState.Ready, saveData: (FinancialHealthUserData) -> Unit) {
    val currency = state.currency
    val date = state.date
    var opening by remember(date) { mutableStateOf((state.investableAssets ?: BigDecimal.ZERO).plain()) }
    var monthly by remember(date) { mutableStateOf(state.userData.monthlyInvestmentContribution) }
    var months by remember(date) { mutableStateOf("120") }
    var gain by remember(date) { mutableStateOf(state.userData.expectedAnnualReturnPercent) }
    var loss by remember(date) { mutableStateOf(false) }
    var inflation by remember(date) { mutableStateOf(state.userData.inflationPercent) }
    var drag by remember(date) { mutableStateOf("0") }
    var target by remember(date) { mutableStateOf("") }
    var editing by rememberSaveable(date) { mutableStateOf(false) }
    val signedGain = gain.toBigDecimalOrNull()?.let { if (loss) it.negate() else it }
    val parsedMonthly = monthly.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
    val parsedInflation = inflation.toBigDecimalOrNull()?.takeIf { it > BigDecimal("-100") && it <= BigDecimal("100") }
    val parsedReturn = signedGain?.takeIf { it > BigDecimal("-100") && it <= BigDecimal("100") }
    val result = remember(opening, monthly, months, gain, loss, inflation, drag, target) {
        val principal = opening.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
        val deposit = monthly.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
        val period = months.toIntOrNull()?.takeIf { it in 1..1200 }
        val annual = gain.toBigDecimalOrNull()?.takeIf { it > BigDecimal("-100") && it <= BigDecimal("100") }
            ?.let { if (loss) it.negate() else it }
        val prices = inflation.toBigDecimalOrNull()?.takeIf { it > BigDecimal("-100") && it <= BigDecimal("100") }
        val fees = drag.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 && it <= BigDecimal("100") }
        if (principal == null || deposit == null || period == null || annual == null || prices == null ||
            fees == null || annual.subtract(fees) <= BigDecimal("-100")) null
        else InvestmentGrowthCalculator.calculate(
            InvestmentGrowthRequest(principal, deposit, period, annual, prices, fees),
            target.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 },
        )
    }
    val canSave = parsedReturn != null && parsedMonthly != null && parsedInflation != null && drag.toBigDecimalOrNull()?.let { it.signum() >= 0 && it <= BigDecimal("100") } == true

    Text(stringResource(R.string.financial_health_investment), style = JvyTypography.SectionTitle)
    if (result != null) {
        GuideResultCard {
            HealthMoney(R.string.financial_health_projected_value, result.projectedValue, currency)
            HealthMoney(R.string.financial_health_real_value, result.inflationAdjustedValue, currency)
            HealthMoney(R.string.financial_health_growth, result.illustrativeGrowth, currency)
            HealthMoney(R.string.financial_health_required_contribution, result.requiredMonthlyContributionForTarget, currency)
            result.scenarios.forEach { scenario ->
                HealthAmount(scenario.label, formatDecimalMoney(scenario.projectedValue, currency))
            }
            Text(stringResource(R.string.financial_health_returns_assumptions), style = JvyTypography.Supporting)
        }
        AssumptionToggle(editing) { editing = it }
    }
    if (result == null || editing) {
        HealthDecimal(R.string.financial_health_investable, opening) { opening = it }
        HealthDecimal(R.string.financial_health_monthly_contribution, monthly) { monthly = it }
        HealthDecimal(R.string.financial_health_duration_months, months, precision = 0) { months = it }
        HealthDecimal(if (loss) R.string.financial_health_loss else R.string.financial_health_return, gain) { gain = it }
        HealthAction(stringResource(if (loss) R.string.financial_health_use_gain else R.string.financial_health_use_loss)) {
            loss = !loss
        }
        HealthDecimal(R.string.financial_health_inflation, inflation) { inflation = it }
        HealthDecimal(R.string.financial_health_drag, drag) { drag = it }
        HealthDecimal(R.string.financial_health_optional_goal, target) { target = it }
        if (canSave) {
            HealthAction(stringResource(R.string.financial_health_save_assumptions)) {
                saveData(state.userData.copy(
                    monthlyInvestmentContribution = parsedMonthly!!.plain(),
                    expectedAnnualReturnPercent = parsedReturn!!.plain(),
                    inflationPercent = parsedInflation!!.plain(),
                ))
            }
        }
        if (result == null) {
            Text(stringResource(R.string.financial_health_investment_input_hint), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun IndependenceGuide(state: FinancialHealthState.Ready, saveData: (FinancialHealthUserData) -> Unit) {
    val currency = state.currency
    val date = state.date
    var spending by remember(date) { mutableStateOf(state.userData.annualRetirementSpending.orEmpty()) }
    var income by remember(date) { mutableStateOf(state.userData.reliableAnnualRetirementIncome) }
    var assets by remember(date) { mutableStateOf((state.investableAssets ?: BigDecimal.ZERO).plain()) }
    var monthly by remember(date) { mutableStateOf(state.userData.monthlyInvestmentContribution) }
    var withdrawal by remember(date) { mutableStateOf(state.userData.withdrawalRatePercent) }
    var returns by remember(date) { mutableStateOf(state.userData.expectedAnnualReturnPercent) }
    var inflation by remember(date) { mutableStateOf(state.userData.inflationPercent) }
    var months by remember(date) { mutableStateOf("240") }
    var editing by rememberSaveable(date) { mutableStateOf(false) }
    val parsedSpending = spending.toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
    val parsedIncome = income.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
    val parsedMonthly = monthly.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
    val parsedWithdrawal = withdrawal.toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO && it <= BigDecimal("100") }
    val parsedReturns = returns.toBigDecimalOrNull()?.takeIf { it > BigDecimal("-100") && it <= BigDecimal("100") }
    val parsedInflation = inflation.toBigDecimalOrNull()?.takeIf { it > BigDecimal("-100") && it <= BigDecimal("100") }
    val result = remember(spending, income, assets, monthly, withdrawal, returns, inflation, months) {
        val required = spending.toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
        val otherIncome = income.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
        val starting = assets.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
        val deposit = monthly.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
        val draw = withdrawal.toBigDecimalOrNull()?.takeIf { it.signum() > 0 && it <= BigDecimal("100") }
        val gain = returns.toBigDecimalOrNull()?.takeIf { it > BigDecimal("-100") && it <= BigDecimal("100") }
        val prices = inflation.toBigDecimalOrNull()?.takeIf { it > BigDecimal("-100") && it <= BigDecimal("100") }
        val period = months.toIntOrNull()?.takeIf { it in 1..1200 }
        if (required == null || otherIncome == null || starting == null || deposit == null ||
            draw == null || gain == null || prices == null || period == null) null
        else FinancialIndependenceCalculator.calculate(FinancialIndependenceRequest(
            monthlyEssentialExpenses = BigDecimal.ZERO, annualRetirementSpending = required,
            reliableAnnualRetirementIncome = otherIncome, withdrawalRatePercent = draw,
            currentInvestableAssets = starting, monthlyContribution = deposit,
            expectedAnnualReturnPercent = gain, inflationPercent = prices, horizonMonths = period,
        ))
    }
    val canSave = parsedSpending != null && parsedIncome != null && parsedMonthly != null &&
        parsedWithdrawal != null && parsedReturns != null && parsedInflation != null

    Text(stringResource(R.string.financial_health_independence), style = JvyTypography.SectionTitle)
    if (result != null) {
        GuideResultCard {
            HealthMoney(R.string.financial_health_target_amount, result.fiTarget, currency)
            HealthMoney(R.string.financial_health_required_contribution, result.requiredMonthlyContribution, currency)
            HealthMoney(R.string.financial_health_projected_value, result.projectedValueAtHorizon, currency)
            Text(stringResource(R.string.financial_health_fi_assumptions), style = JvyTypography.Supporting)
        }
        AssumptionToggle(editing) { editing = it }
    }
    if (result == null || editing) {
        HealthDecimal(R.string.financial_health_annual_spending, spending) { spending = it }
        HealthDecimal(R.string.financial_health_annual_income, income) { income = it }
        HealthDecimal(R.string.financial_health_investable, assets) { assets = it }
        HealthDecimal(R.string.financial_health_monthly_contribution, monthly) { monthly = it }
        HealthDecimal(R.string.financial_health_withdrawal, withdrawal) { withdrawal = it }
        HealthDecimal(R.string.financial_health_return, returns) { returns = it }
        HealthDecimal(R.string.financial_health_inflation, inflation) { inflation = it }
        HealthDecimal(R.string.financial_health_duration_months, months, precision = 0) { months = it }
        if (canSave) {
            HealthAction(stringResource(R.string.financial_health_save_assumptions)) {
                saveData(state.userData.copy(
                    annualRetirementSpending = parsedSpending!!.plain(),
                    reliableAnnualRetirementIncome = parsedIncome!!.plain(),
                    monthlyInvestmentContribution = parsedMonthly!!.plain(),
                    withdrawalRatePercent = parsedWithdrawal!!.plain(),
                    expectedAnnualReturnPercent = parsedReturns!!.plain(),
                    inflationPercent = parsedInflation!!.plain(),
                ))
            }
        }
        if (result == null) {
            Text(stringResource(R.string.financial_health_independence_input_hint))
        }
    }
}

@Composable
internal fun HealthDecimal(label: Int, value: String, precision: Int = 2, change: (String) -> Unit) =
    JvyDecimalField(stringResource(label), value, { if (it.length <= 15) change(it) }, precision = precision)

@Composable
internal fun HealthMoney(label: Int, amount: BigDecimal?, currency: String) {
    if (amount != null) HealthAmount(stringResource(label), formatDecimalMoney(amount, currency))
}
