package com.ivy.loans.loan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.base.analytics.AnalyticsCard
import com.ivy.base.analytics.ChartKind
import com.ivy.base.analytics.ChartSeries
import com.ivy.base.analytics.ChartValue
import com.ivy.base.analytics.Ink
import com.ivy.data.model.LoanType
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyFormDialogFrame
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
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
import com.ivy.loans.R
import com.ivy.loans.loan.data.DisplayLoan
import com.ivy.ui.money.JvyDecimalField
import com.ivy.ui.money.formatDecimalMoney
import com.ivy.ui.time.JvyDateField
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal data class LoanPayoffSeed(
    val id: String,
    val name: String,
    val outstandingBalance: BigDecimal,
    val currency: String,
)

/** A payoff comparison is offered only for an outstanding amount the user borrowed. */
internal fun DisplayLoan.toLoanPayoffSeed(baseCurrency: String): LoanPayoffSeed? {
    if (loan.type != LoanType.BORROW) return null
    val outstanding = loanTotalAmount - amountPaid
    if (!outstanding.isFinite() || outstanding <= 0.0) return null
    return LoanPayoffSeed(
        id = loan.id.toString(),
        name = loan.name,
        outstandingBalance = BigDecimal.valueOf(outstanding).setScale(2, java.math.RoundingMode.HALF_UP),
        currency = currencyCode?.takeIf { it.isNotBlank() } ?: baseCurrency,
    )
}

@Composable
internal fun LoanPayoffDialog(seed: LoanPayoffSeed, asOfDate: LocalDate, onClose: () -> Unit) {
    var rate by rememberSaveable(seed.id) { mutableStateOf("") }
    var payment by rememberSaveable(seed.id) { mutableStateOf("") }
    var extra by rememberSaveable(seed.id) { mutableStateOf("0") }
    var due by rememberSaveable(seed.id) { mutableStateOf<String?>(null) }
    var results by remember(seed.id) { mutableStateOf<Map<PayoffStrategy, DebtPayoffResult>?>(null) }
    var invalid by remember(seed.id) { mutableStateOf(false) }
    val dueDate = due?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame(
            title = stringResource(R.string.loan_payoff_title),
            onClose = onClose,
            footer = {
                JvyButton(
                    onClick = {
                        results = try {
                            val date = requireNotNull(dueDate)
                            val monthlyRate = requireNotNull(rate.toBigDecimalOrNull())
                            val monthlyPayment = requireNotNull(payment.toBigDecimalOrNull())
                            val extraPayment = requireNotNull(extra.toBigDecimalOrNull())
                            require(monthlyRate.signum() >= 0 && monthlyPayment.signum() > 0 && extraPayment.signum() >= 0)
                            val debt = DebtSnapshot(
                                id = seed.id,
                                name = seed.name,
                                outstandingPrincipal = seed.outstandingBalance,
                                annualRatePercent = monthlyRate,
                                requiredMonthlyPayment = monthlyPayment,
                                contractualDataComplete = true,
                                rateType = DebtRateType.FIXED,
                                repaymentFrequency = DebtRepaymentFrequency.MONTHLY,
                                nextPaymentDate = date,
                            )
                            DebtPayoffCalculator.compareStrategies(
                                DebtPayoffRequest(listOf(debt), extraPayment, asOfDate = asOfDate),
                            )
                        } catch (_: IllegalArgumentException) {
                            null
                        }
                        invalid = results == null
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.loan_payoff_compare)) }
            },
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = JvyShapes.Card,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(
                    modifier = Modifier.padding(JvySpacing.Group),
                    verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                ) {
                    Text(seed.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.loan_payoff_source),
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        formatDecimalMoney(seed.outstandingBalance, seed.currency),
                        style = JvyTypography.AmountSmall,
                    )
                    Text(
                        stringResource(R.string.loan_payoff_balance),
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                stringResource(R.string.loan_payoff_manual_note),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            JvyDecimalField(stringResource(R.string.loan_payoff_rate), rate, { rate = it }, precision = 4)
            JvyDecimalField(stringResource(R.string.loan_payoff_payment), payment, { payment = it })
            JvyDecimalField(stringResource(R.string.loan_payoff_extra), extra, { extra = it })
            JvyDateField(
                stringResource(R.string.loan_payoff_due),
                dueDate,
                { due = it?.toString() },
                initialDate = asOfDate,
                earliestDate = asOfDate.plusDays(1),
                latestDate = asOfDate.plusMonths(1),
            )
            if (invalid) Text(
                stringResource(R.string.loan_payoff_input_hint),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.error,
            )
            results?.let { comparison -> LoanPayoffResults(comparison, seed.currency) }
        }
    }
}

@Composable
private fun LoanPayoffResults(results: Map<PayoffStrategy, DebtPayoffResult>, currency: String) {
    val formatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    results.values.forEach { result ->
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = JvyShapes.Card,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(
                modifier = Modifier.padding(JvySpacing.Group),
                verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
            ) {
                Text(result.strategy.label, style = MaterialTheme.typography.titleMedium)
                val date = result.debtFreeDate
                if (date != null) {
                    Text(
                        "${stringResource(R.string.loan_payoff_finish)}: ${date.format(formatter)}",
                        style = JvyTypography.AmountSmall,
                    )
                } else {
                    result.reason?.let { Text(it, style = JvyTypography.Supporting) }
                }
                if (result.schedule.isNotEmpty()) {
                    Text(
                        "${stringResource(R.string.loan_payoff_interest)}: ${formatDecimalMoney(result.totalInterestPaid, currency)}",
                        style = JvyTypography.Supporting,
                    )
                    Text(
                        "${stringResource(R.string.loan_payoff_remaining)}: ${formatDecimalMoney(result.remainingBalance, currency)}",
                        style = JvyTypography.Supporting,
                    )
                }
                if (result.hasNegativeAmortization) Text(
                    stringResource(R.string.loan_payoff_increasing),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    val scheduled = results.getValue(PayoffStrategy.AVALANCHE).schedule
    if (scheduled.size < 2) return
    val principalLabel = stringResource(R.string.loan_payoff_principal_series)
    val interestLabel = stringResource(R.string.loan_payoff_interest_series)
    val band = remember(scheduled, currency, principalLabel, interestLabel) {
        jvyLineBand(AnalyticsCard("loan-payoff-${results.getValue(PayoffStrategy.AVALANCHE).strategy.name}", "", "", ChartKind.LINE, listOf(
            ChartSeries(principalLabel, Ink.BALANCE, scheduled.map {
                ChartValue(it.date.toString(), it.principalPaid, date = it.date)
            }),
            ChartSeries(interestLabel, Ink.SPENDING, scheduled.map {
                ChartValue(it.date.toString(), it.interestPaid, date = it.date)
            }),
        ), currency))
    }
    Text(stringResource(R.string.loan_payoff_chart), style = JvyTypography.SectionTitle)
    Text(stringResource(R.string.loan_payoff_legend), style = JvyTypography.Supporting)
    JvyTrendPlot(band, scheduled.first().date.format(formatter), scheduled.last().date.format(formatter))
    Text(
        "${stringResource(R.string.loan_payoff_first_principal)}: ${formatDecimalMoney(scheduled.first().principalPaid, currency)}",
        style = JvyTypography.Supporting,
    )
    Text(
        "${stringResource(R.string.loan_payoff_first_interest)}: ${formatDecimalMoney(scheduled.first().interestPaid, currency)}",
        style = JvyTypography.Supporting,
    )
}
