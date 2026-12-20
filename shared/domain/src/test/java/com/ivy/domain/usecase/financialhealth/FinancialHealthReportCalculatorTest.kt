package com.ivy.domain.usecase.financialhealth

import com.ivy.domain.usecase.cashflow.CashflowForecastRequest
import com.ivy.domain.usecase.cashflow.PlannedCashflowEntry
import com.ivy.domain.usecase.cashflow.PlannedCashflowType
import com.ivy.domain.usecase.cashflow.calculateCashflowForecast
import io.kotest.matchers.shouldBe
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Test

class FinancialHealthReportCalculatorTest {
    private val date = LocalDate.of(2026, 1, 15)

    @Test
    fun `an empty wallet has no health score and no invented financial strengths`() {
        val report = calculateFinancialHealthReport(FinancialHealthInput(date))

        report.index.score shouldBe null
        report.confidence.level shouldBe ConfidenceLevel.LOW
        report.metrics.all { it.value == null } shouldBe true
        report.strengths shouldBe emptyList()
        report.priorities shouldBe emptyList()
    }

    @Test
    fun `high income and property do not compensate for an empty emergency reserve`() {
        val input = FinancialHealthInput(
            date,
            accounts = listOf(
                FinancialAccountSnapshot("bank", "Bank"),
                FinancialAccountSnapshot("property", "Property", liquidity = LiquidityClass.PROPERTY,
                    balance = BigDecimal("900000"), investable = true),
            ),
            months = listOf(month(income = "20000", essential = "20000")),
            preferences = UserFinancialPreferences(baselineOverride = BigDecimal("2500"), baselineConfirmed = true),
            debtRecordsConfirmed = true,
            goalRecordsConfirmed = true,
        )
        val report = calculateFinancialHealthReport(input)
        val coverage = report.metrics.single { it.id == "emergency_coverage" }

        coverage.status shouldBe FinancialMetricStatus.AT_RISK
        coverage.value?.signum() shouldBe 0
        report.priorities.first().id shouldBe "emergency_fund"
        report.priorities.first().shortfall?.compareTo(BigDecimal("15000")) shouldBe 0
        input.investableAssets.signum() shouldBe 0
    }

    @Test
    fun `low income with a consistent surplus is a strength`() {
        val input = FinancialHealthInput(date, months = listOf(month("500", "400")))
        val report = calculateFinancialHealthReport(input)

        report.metrics.single { it.id == "cash_flow" }.status shouldBe FinancialMetricStatus.HEALTHY
        report.metrics.single { it.id == "savings_rate" }.value?.compareTo(BigDecimal("20")) shouldBe 0
    }

    @Test
    fun `an old forecast cannot be used as evidence of healthy liquidity`() {
        val input = FinancialHealthInput(date, months = listOf(month("500", "400")))
        val oldForecast = calculateCashflowForecast(CashflowForecastRequest(date.minusDays(1), BigDecimal("500")))
        val report = calculateFinancialHealthReport(input, oldForecast)

        report.metrics.single { it.id == "liquidity_shortfall" }.status shouldBe FinancialMetricStatus.INSUFFICIENT_DATA
        report.confidence.reasons.any { "forecast is out of date" in it } shouldBe true
    }

    @Test
    fun `rolling savings weights by income and withholds results across missing months`() {
        val latest = month("300", "180")
        val previous = month("100", "90").copy(month = latest.month.minusMonths(1))
        val earliest = month("600", "530").copy(month = latest.month.minusMonths(2))
        val input = FinancialHealthInput(date, months = listOf(earliest, previous, latest))

        val complete = calculateFinancialHealthReport(input).metrics.associateBy { it.id }
        complete.getValue("rolling_savings_3").value?.compareTo(BigDecimal("20")) shouldBe 0
        complete.getValue("rolling_savings_6").value shouldBe null
        val gap = calculateFinancialHealthReport(input.copy(months = listOf(latest, earliest)))
        gap.metrics.single { it.id == "rolling_savings_3" }.value shouldBe null
    }

    @Test
    fun `an account shortfall outranks overdue obligations, costly debt and policy review`() {
        val input = FinancialHealthInput(
            date, overdueEssentialAmount = BigDecimal("30"),
            debts = listOf(DebtSnapshot("card", "Card", BigDecimal("200"), BigDecimal("24"))),
            protectionRecords = listOf(ProtectionRecord("policy", ProtectionType.MOTOR,
                expiresOn = date.minusDays(1), adequacy = ProtectionAdequacy.ADEQUATE)),
        )
        val forecast = calculateCashflowForecast(CashflowForecastRequest(
            openingDate = date,
            openingBalance = BigDecimal("500"),
            accountOpeningBalances = mapOf("checking" to BigDecimal("20"), "savings" to BigDecimal("480")),
            plannedEntries = listOf(PlannedCashflowEntry(
                "rent", date.plusDays(1), PlannedCashflowType.EXPENSE, BigDecimal("100"), "checking",
            )),
        ))
        val report = calculateFinancialHealthReport(input, forecast)

        report.priorities.map { it.id } shouldBe listOf("shortfall", "overdue", "costly_debt", "protection")
        report.priorities.first().shortfall?.compareTo(BigDecimal("80")) shouldBe 0
        report.vulnerabilities.any { "checking" in it } shouldBe true
    }

    @Test
    fun `gross income DTI and net affordability use different denominators`() {
        val input = FinancialHealthInput(date, months = listOf(month("3000", "1000").copy(
            grossIncome = BigDecimal("5000"),
        )), debts = listOf(DebtSnapshot(
            "loan", "Loan", BigDecimal("1000"), requiredMonthlyPayment = BigDecimal("600"),
            contractualDataComplete = true,
        )), debtRecordsConfirmed = true)
        val metrics = calculateFinancialHealthReport(input).metrics.associateBy { it.id }

        metrics.getValue("debt_to_income").value?.compareTo(BigDecimal("12")) shouldBe 0
        metrics.getValue("debt_affordability").value?.compareTo(BigDecimal("20")) shouldBe 0
        val noIncome = calculateFinancialHealthReport(input.copy(months = listOf(month("0", "1000"))))
        noIncome.metrics.single { it.id == "debt_affordability" }.value shouldBe null
    }

    @Test
    fun `currency gaps withhold monetary totals and multiple goals compete for the same surplus`() {
        val input = FinancialHealthInput(
            date, currency = "USD", months = listOf(month("100", "0")),
            accounts = listOf(FinancialAccountSnapshot("euro", "Euro", currency = "EUR", balance = BigDecimal("1000"))),
            goals = listOf(
                GoalSnapshot("a", "First", BigDecimal("80"), deadline = date.plusMonths(1)),
                GoalSnapshot("b", "Second", BigDecimal("80"), deadline = date.plusMonths(1)),
            ),
            goalRecordsConfirmed = true,
        )
        val incomplete = calculateFinancialHealthReport(input)

        incomplete.confidence.level shouldBe ConfidenceLevel.LOW
        incomplete.metrics.single { it.id == "investable_assets" }.value shouldBe null
        val complete = calculateFinancialHealthReport(input.copy(accounts = emptyList()))
        complete.priorities.single { it.id == "goal_funding" }.shortfall?.compareTo(BigDecimal("60")) shouldBe 0
    }

    @Test
    fun `index uses fixed weights and withholds the score for unknown pillars or opt out`() {
        val metricIds = FinancialPillar.entries.map { it.name }.toSet()
        val metrics = FinancialPillar.entries.map { pillar ->
            FinancialMetric(
                id = pillar.name, pillar = pillar, title = pillar.label, value = BigDecimal.ONE,
                unit = FinancialMetricUnit.COUNT, explanation = "Fixture indicator",
                status = if (pillar == FinancialPillar.CASH_FLOW) FinancialMetricStatus.AT_RISK
                else FinancialMetricStatus.HEALTHY,
                confidence = MetricConfidence(ConfidenceLevel.HIGH, 100, emptyList()),
            )
        }

        calculateFinancialHealthIndex(metrics, hidden = false, metricIds).score shouldBe 75
        calculateFinancialHealthIndex(metrics, hidden = true, metricIds).score shouldBe null
        calculateFinancialHealthIndex(metrics.dropLast(1), hidden = false, metricIds).score shouldBe null
        val unknown = metrics.dropLast(1) + metrics.last().copy(status = FinancialMetricStatus.INSUFFICIENT_DATA)
        calculateFinancialHealthIndex(unknown, hidden = false, metricIds).score shouldBe null
        calculateFinancialHealthIndex(metrics, hidden = false).score shouldBe null
    }

    private fun month(income: String, essential: String) = MonthlyFinancialSnapshot(
        month = YearMonth.from(date).minusMonths(1), income = BigDecimal(income),
        essentialExpenses = BigDecimal(essential), reconciled = true,
    )
}
