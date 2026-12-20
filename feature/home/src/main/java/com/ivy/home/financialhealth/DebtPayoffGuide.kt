package com.ivy.home.financialhealth

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.ivy.base.analytics.AnalyticsCard
import com.ivy.base.analytics.ChartKind
import com.ivy.base.analytics.ChartSeries
import com.ivy.base.analytics.ChartValue
import com.ivy.base.analytics.Ink
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.chart.JvyTrendPlot
import com.ivy.design.system.chart.jvyLineBand
import com.ivy.domain.usecase.financialhealth.DebtPayoffCalculator
import com.ivy.domain.usecase.financialhealth.DebtPayoffRequest
import com.ivy.domain.usecase.financialhealth.DebtPayoffResult
import com.ivy.domain.usecase.financialhealth.DebtRateType
import com.ivy.domain.usecase.financialhealth.DebtRepaymentFrequency
import com.ivy.domain.usecase.financialhealth.DebtSnapshot
import com.ivy.domain.usecase.financialhealth.PayoffStrategy
import com.ivy.home.R
import com.ivy.ui.time.JvyDateField
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private data class DebtDraft(val principal: String = "", val rate: String = "", val payment: String = "") {
    fun asSnapshot(number: Int, due: LocalDate) = DebtSnapshot(
        number.toString(), "Debt $number", principal.toBigDecimal(), rate.toBigDecimal(), payment.toBigDecimal(),
        contractualDataComplete = true, rateType = DebtRateType.FIXED,
        repaymentFrequency = DebtRepaymentFrequency.MONTHLY, nextPaymentDate = due,
    )
}

@Composable
internal fun DebtPayoffGuide(currency: String, asOf: LocalDate) {
    var first by remember { mutableStateOf(DebtDraft()) }
    var second by remember { mutableStateOf<DebtDraft?>(null) }
    var extra by remember { mutableStateOf("0") }
    var due by remember { mutableStateOf<LocalDate?>(null) }
    var results by remember(first, second, extra, due) { mutableStateOf<Map<PayoffStrategy, DebtPayoffResult>?>(null) }
    var invalid by remember(first, second, extra, due) { mutableStateOf(false) }
    Text(stringResource(R.string.financial_health_debt_assumptions), style = JvyTypography.Supporting)
    DebtFields(1, first) { first = it }
    second?.let { DebtFields(2, it) { draft -> second = draft } }
    HealthAction(stringResource(if (second == null) R.string.financial_health_debt_add else R.string.financial_health_debt_remove)) {
        second = if (second == null) DebtDraft() else null
    }
    JvyDateField(stringResource(R.string.financial_health_debt_due), due, { due = it },
        initialDate = asOf, earliestDate = asOf.plusDays(1), latestDate = asOf.plusMonths(1))
    HealthDecimal(R.string.financial_health_debt_extra, extra) { extra = it }
    JvyButton(onClick = {
        results = try {
            val date = requireNotNull(due)
            val debts = listOfNotNull(first.asSnapshot(1, date), second?.asSnapshot(2, date))
            require(debts.all { it.outstandingPrincipal.signum() > 0 && it.requiredMonthlyPayment.signum() > 0 })
            DebtPayoffCalculator.compareStrategies(DebtPayoffRequest(debts, extra.toBigDecimal(), asOfDate = asOf))
        } catch (_: IllegalArgumentException) {
            null
        }
        invalid = results == null
    }) { Text(stringResource(R.string.financial_health_debt_compare)) }
    if (invalid) Text(stringResource(R.string.financial_health_debt_input_hint))
    results?.let { DebtComparison(it, currency) }
}

@Composable
private fun DebtFields(number: Int, draft: DebtDraft, update: (DebtDraft) -> Unit) {
    Text(stringResource(R.string.financial_health_debt_number, number), style = JvyTypography.SectionTitle)
    HealthDecimal(R.string.financial_health_debt_balance, draft.principal) { update(draft.copy(principal = it)) }
    HealthDecimal(R.string.financial_health_debt_rate, draft.rate) { update(draft.copy(rate = it)) }
    HealthDecimal(R.string.financial_health_debt_payment, draft.payment) { update(draft.copy(payment = it)) }
}

@Composable
private fun DebtComparison(results: Map<PayoffStrategy, DebtPayoffResult>, currency: String) {
    val formatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    results.values.forEach { result ->
        Text(result.strategy.label, style = JvyTypography.SectionTitle)
        val date = result.debtFreeDate
        if (date != null) {
            HealthAmount(stringResource(R.string.financial_health_debt_finish), date.format(formatter))
        } else {
            result.reason?.let { Text(it, style = JvyTypography.Supporting) }
        }
        if (result.schedule.isNotEmpty()) {
            HealthMoney(R.string.financial_health_debt_interest, result.totalInterestPaid, currency)
            HealthMoney(R.string.financial_health_debt_remaining, result.remainingBalance, currency)
        }
        if (result.hasNegativeAmortization) Text(stringResource(R.string.financial_health_debt_increasing))
    }
    val scheduled = results.getValue(PayoffStrategy.AVALANCHE).schedule
    if (scheduled.size < 2) return
    val band = remember(scheduled, currency) {
        jvyLineBand(AnalyticsCard("debt-payoff", "", "", ChartKind.LINE, listOf(
            ChartSeries("Principal", Ink.BALANCE, scheduled.map {
                ChartValue(it.date.toString(), it.principalPaid, date = it.date)
            }),
            ChartSeries("Interest", Ink.SPENDING, scheduled.map {
                ChartValue(it.date.toString(), it.interestPaid, date = it.date)
            }),
        ), currency))
    }
    Text(stringResource(R.string.financial_health_debt_chart), style = JvyTypography.SectionTitle)
    Text(stringResource(R.string.financial_health_debt_legend), style = JvyTypography.Supporting)
    JvyTrendPlot(band, scheduled.first().date.format(formatter), scheduled.last().date.format(formatter))
    HealthMoney(R.string.financial_health_debt_first_principal, scheduled.first().principalPaid, currency)
    HealthMoney(R.string.financial_health_debt_first_interest, scheduled.first().interestPaid, currency)
}
