package com.ivy.domain.usecase.financialhealth

import io.kotest.matchers.shouldBe
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Test

class FinancialGuideCalculatorsTest {
    private val date = LocalDate.of(2026, 1, 15)

    @Test
    fun `illustrative emergency plan uses the emergency contribution and only funded reserves`() {
        val input = FinancialHealthInput(
            date, currency = "AED",
            accounts = listOf(FinancialAccountSnapshot("bank", "Bank", "AED", BigDecimal("6000"))),
            goals = listOf(GoalSnapshot("goal", "Reserve", BigDecimal("15000"), isEmergencyFund = true)),
            preferences = UserFinancialPreferences(
                baselineOverride = BigDecimal("2500"), baselineConfirmed = true,
                monthlyEmergencyContribution = BigDecimal("750"), monthlyInvestmentContribution = BigDecimal("10"),
            ),
        )
        val result = calculateEmergencyPlanner(input)

        result.currentCoverageMonths?.compareTo(BigDecimal("2.4")) shouldBe 0
        result.gap?.compareTo(BigDecimal("9000")) shouldBe 0
        result.estimatedMonthsToTarget?.compareTo(BigDecimal("12")) shouldBe 0
    }

    @Test
    fun `irregular income extends the baseline and incomplete months are excluded`() {
        val months = (1..12).map { number ->
            MonthlyFinancialSnapshot(
                YearMonth.of(2025, number), income = (number * 200).toBigDecimal(),
                essentialExpenses = if (number <= 6) BigDecimal("100") else BigDecimal("200"),
                reconciled = true,
            )
        }
        val input = FinancialHealthInput(
            date, months = months + MonthlyFinancialSnapshot(YearMonth.from(date), complete = false, reconciled = true),
            preferences = UserFinancialPreferences(baselineOverride = BigDecimal.ONE),
        )
        val baseline = calculateEmergencyBaseline(input)

        baseline.monthsUsed shouldBe 12
        baseline.monthlyBaseline?.compareTo(BigDecimal("150")) shouldBe 0
        baseline.usedConfirmedOverride shouldBe false
        val twoMonths = calculateEmergencyBaseline(input.copy(months = months.take(2)))
        twoMonths.monthlyBaseline?.compareTo(BigDecimal("100")) shouldBe 0
        twoMonths.monthsUsed shouldBe 2
        twoMonths.tentative shouldBe true
    }

    @Test
    fun `zero return uses contributions exactly and negative return has ordered alternatives`() {
        val request = InvestmentGrowthRequest(BigDecimal("1200"), BigDecimal("100"), 12, BigDecimal.ZERO)
        val zero = InvestmentGrowthCalculator.calculate(request, targetFutureValue = BigDecimal("3600"))

        zero.projectedValue.compareTo(BigDecimal("2400")) shouldBe 0
        zero.requiredMonthlyContributionForTarget?.compareTo(BigDecimal("200")) shouldBe 0
        val loss = InvestmentGrowthCalculator.calculate(request.copy(annualReturnPercent = BigDecimal("-10")))
        loss.illustrativeGrowth.signum() shouldBe -1
        val values = loss.scenarios.map { it.projectedValue }
        (values[0] < values[1] && values[1] < values[2]) shouldBe true
    }

    @Test
    fun `retirement income offsets the target and inflation affects the real projection`() {
        val request = FinancialIndependenceRequest(
            monthlyEssentialExpenses = BigDecimal("2000"),
            reliableAnnualRetirementIncome = BigDecimal("12000"),
            currentInvestableAssets = BigDecimal("100000"),
            expectedAnnualReturnPercent = BigDecimal("5"),
            inflationPercent = BigDecimal("5"),
        )
        val result = FinancialIndependenceCalculator.calculate(request)

        result.fiTarget.compareTo(BigDecimal("300000")) shouldBe 0
        result.projectedValueAtHorizon.compareTo(BigDecimal("100000")) shouldBe 0
        result.estimatedMonthsToTarget shouldBe null
    }

    @Test
    fun `subjective check-ins reverse stress and do not impersonate official scores`() {
        val calmer = WellBeingCheckIn(date, 5, 5, 5, 1, 5)
        val stressed = calmer.copy(financialStress = 5)

        calmer.averageScore?.compareTo(BigDecimal("5")) shouldBe 0
        stressed.averageScore?.compareTo(BigDecimal("4.2")) shouldBe 0
        calmer.copy(methodology = WellBeingMethodology.CFPB_FINANCIAL_WELL_BEING).averageScore shouldBe null
        val assessment = assessFinancialProtection(
            listOf(ProtectionRecord("health", ProtectionType.HEALTH, coverageAmount = BigDecimal("100000"))),
            listOf(CreditProfileSnapshot(score = 720, reportDate = date.plusDays(1))),
            listOf(calmer), date,
        )
        assessment.byType.getValue(ProtectionType.HEALTH) shouldBe ProtectionAdequacy.UNKNOWN
        assessment.latestCreditReport shouldBe null
        assessment.latestCheckIn shouldBe calmer
    }
}
