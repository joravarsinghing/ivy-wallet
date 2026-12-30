package com.ivy.home.financialhealth

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.design.system.FinancialVisibility
import com.ivy.design.system.LocalFinancialVisibility
import com.ivy.domain.usecase.cashflow.CashflowForecastRequest
import com.ivy.domain.usecase.cashflow.PlannedCashflowEntry
import com.ivy.domain.usecase.cashflow.PlannedCashflowType
import com.ivy.domain.usecase.cashflow.calculateCashflowForecast
import com.ivy.domain.usecase.financialhealth.DebtSnapshot
import com.ivy.domain.usecase.financialhealth.FinancialAccountSnapshot
import com.ivy.domain.usecase.financialhealth.FinancialHealthInput
import com.ivy.domain.usecase.financialhealth.MonthlyFinancialSnapshot
import com.ivy.domain.usecase.financialhealth.calculateFinancialHealthReport
import com.ivy.domain.usecase.financialhealth.ScenarioInput
import com.ivy.domain.usecase.financialhealth.ScenarioLabCalculator
import com.ivy.domain.usecase.financialhealth.ScenarioRequest
import com.ivy.navigation.FinancialHealthPage
import com.ivy.ui.testing.JvyAdaptivePreviewTest
import com.ivy.ui.testing.JvyPreviewWindow
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class FinancialHealthCandidatePaparazziTest(
    @TestParameter("SmallPhone", "FoldLargeText", "DeX", "Amoled") window: JvyPreviewWindow,
) : JvyAdaptivePreviewTest(window) {
    private val date = LocalDate.of(2026, 10, 14)
    private val forecast = calculateCashflowForecast(CashflowForecastRequest(
        date, BigDecimal("1000"),
        plannedEntries = listOf(PlannedCashflowEntry(
            "rent", date.plusDays(3), PlannedCashflowType.EXPENSE, BigDecimal("1250"),
        )),
    ))
    private val state = FinancialHealthState.Ready(
        date, "AED", BigDecimal("1000"),
        calculateFinancialHealthReport(FinancialHealthInput(date, "AED"), forecast),
        forecastUnavailable = false,
    )
    private val dialState = FinancialHealthState.Ready(
        date, "AED", BigDecimal("28700"),
        calculateFinancialHealthReport(
            FinancialHealthInput(
                date, "AED",
                accounts = listOf(FinancialAccountSnapshot("checking", "Checking", "AED", BigDecimal("28700"))),
                debts = listOf(DebtSnapshot(
                    id = "car", name = "Car repayment", outstandingPrincipal = BigDecimal("5000"),
                    requiredMonthlyPayment = BigDecimal("800"), contractualDataComplete = true,
                )),
                debtRecordsConfirmed = true,
                months = listOf(
                    java.time.YearMonth.of(2026, 7), java.time.YearMonth.of(2026, 8), java.time.YearMonth.of(2026, 9),
                ).map { month ->
                    MonthlyFinancialSnapshot(
                        month, income = BigDecimal("10000"), essentialExpenses = BigDecimal("7000"),
                        discretionaryExpenses = BigDecimal("2200"),
                        reconciled = month == java.time.YearMonth.of(2026, 9),
                    )
                },
            ),
            calculateCashflowForecast(CashflowForecastRequest(date, BigDecimal("28700"))),
        ),
        forecastUnavailable = false,
    )

    @Test fun overview() = render {
        FinancialHealthContent(FinancialHealthPage.OVERVIEW, dialState, {}, {}, {})
    }

    @Test fun guide() = render {
        FinancialHealthContent(FinancialHealthPage.GUIDE, state, {}, {}, {})
    }

    @Test fun scenario() = render {
        FinancialHealthContent(FinancialHealthPage.SCENARIO, state, {}, {}, {})
    }

    @Test fun profile() = render {
        FinancialHealthContent(FinancialHealthPage.PROFILE, state, {}, {}, {})
    }

    @Test fun scenarioResults() = render {
        val result = ScenarioLabCalculator.simulate(ScenarioRequest(
            ScenarioInput(BigDecimal("1000"), BigDecimal("4200"), BigDecimal("2500")),
            date, unexpectedExpense = BigDecimal("300"), completeIncomeLossMonths = 1,
        ))
        Column(Modifier.verticalScroll(rememberScrollState())) { ScenarioResults(result, "AED") }
    }

    @Test fun hidden() = render {
        CompositionLocalProvider(LocalFinancialVisibility provides FinancialVisibility(hidden = true)) {
            FinancialHealthContent(FinancialHealthPage.OVERVIEW, state, {}, {}, {})
        }
    }
}
