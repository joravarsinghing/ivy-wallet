package com.ivy.domain.usecase.financialhealth

import io.kotest.matchers.shouldBe
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Test

class WealthScoreTest {
    private val date = LocalDate.of(2026, 12, 25)

    private fun month(
        income: String,
        essential: String = "0",
        discretionary: String = "0",
        fixed: String = "0",
        month: YearMonth = YearMonth.of(2026, 11),
        complete: Boolean = true,
    ) = MonthlyFinancialSnapshot(
        month = month,
        income = BigDecimal(income),
        essentialExpenses = BigDecimal(essential),
        discretionaryExpenses = BigDecimal(discretionary),
        fixedObligations = BigDecimal(fixed),
        complete = complete,
    )

    private fun input(
        months: List<MonthlyFinancialSnapshot> = emptyList(),
        current: MonthlyFinancialSnapshot? = null,
    ) = FinancialHealthInput(date, "AED", months = months, currentMonth = current)

    @Test
    fun `score bands map one to four red five white and six to ten green`() {
        WealthScore(score = 1).band shouldBe WealthScoreBand.NEEDS_ATTENTION
        WealthScore(score = 4).band shouldBe WealthScoreBand.NEEDS_ATTENTION
        WealthScore(score = 5).band shouldBe WealthScoreBand.BALANCED
        WealthScore(score = 6).band shouldBe WealthScoreBand.GOOD
        WealthScore(score = 10).band shouldBe WealthScoreBand.GOOD
    }

    @Test
    fun `no data gives neutral five and stays clearly tentative`() {
        val score = calculateWealthScore(input())
        score.score shouldBe 5
        score.band shouldBe WealthScoreBand.BALANCED
        score.tentative shouldBe true
        score.monthsUsed shouldBe 0
    }

    @Test
    fun `income against expenses maps savings and deficits into one to ten`() {
        cashFlowWealthScore(BigDecimal("1000"), BigDecimal("2000")) shouldBe 1
        cashFlowWealthScore(BigDecimal("1000"), BigDecimal("1600")) shouldBe 2
        cashFlowWealthScore(BigDecimal("1000"), BigDecimal("1300")) shouldBe 3
        cashFlowWealthScore(BigDecimal("1000"), BigDecimal("1050")) shouldBe 4
        cashFlowWealthScore(BigDecimal("1000"), BigDecimal("1000")) shouldBe 5
        cashFlowWealthScore(BigDecimal("1000"), BigDecimal("960")) shouldBe 5
        cashFlowWealthScore(BigDecimal("1000"), BigDecimal("940")) shouldBe 6
        cashFlowWealthScore(BigDecimal("1000"), BigDecimal("880")) shouldBe 7
        cashFlowWealthScore(BigDecimal("1000"), BigDecimal("750")) shouldBe 8
        cashFlowWealthScore(BigDecimal("1000"), BigDecimal("600")) shouldBe 9
        cashFlowWealthScore(BigDecimal("1000"), BigDecimal("500")) shouldBe 10
    }

    @Test
    fun `income double expenses reaches ten and positive or negative net worth adjusts by one`() {
        val double = calculateWealthScore(
            input(listOf(month("2000", essential = "500", discretionary = "500"))),
            netWorth = BigDecimal("1000"),
        )
        double.score shouldBe 10
        double.band shouldBe WealthScoreBand.GOOD
        double.savingsRatePercent?.compareTo(BigDecimal("50.0")) shouldBe 0
        double.tentative shouldBe true

        val deficit = calculateWealthScore(
            input(listOf(month("1000", essential = "1500"))),
            netWorth = null,
        )
        deficit.score shouldBe 2
        deficit.band shouldBe WealthScoreBand.NEEDS_ATTENTION

        val withPositiveNetWorth = calculateWealthScore(
            input(listOf(month("1000", essential = "1500"))),
            netWorth = BigDecimal("100"),
        )
        withPositiveNetWorth.score shouldBe 3
        withPositiveNetWorth.netWorthAdjustment shouldBe 1

        val withNegativeNetWorth = calculateWealthScore(
            input(listOf(month("2000", essential = "500", discretionary = "500"))),
            netWorth = BigDecimal("-100"),
        )
        withNegativeNetWorth.score shouldBe 9
        withNegativeNetWorth.netWorthAdjustment shouldBe -1
    }

    @Test
    fun `averages up to three recent complete months including fixed obligations`() {
        val score = calculateWealthScore(
            input(
                listOf(
                    month("1000", essential = "400", fixed = "100", month = YearMonth.of(2026, 9)),
                    month("1000", essential = "500", month = YearMonth.of(2026, 10)),
                    month("1000", essential = "600", month = YearMonth.of(2026, 11)),
                    month("1000", essential = "1000", month = YearMonth.of(2026, 8)),
                ),
            ),
        )
        score.monthsUsed shouldBe 3
        score.monthlyIncome.compareTo(BigDecimal("1000")) shouldBe 0
        score.monthlyExpenses.compareTo(BigDecimal("533.33")) shouldBe 0
        score.score shouldBe 9
        score.band shouldBe WealthScoreBand.GOOD
    }

    @Test
    fun `falls back to current month to date when no complete month exists`() {
        val score = calculateWealthScore(
            input(
                current = month(
                    "1000", essential = "300", discretionary = "200",
                    month = YearMonth.of(2026, 12), complete = false,
                ),
            ),
        )
        score.score shouldBe 10
        score.monthsUsed shouldBe 1
        score.includesCurrentMonth shouldBe true
        score.tentative shouldBe true
        score.basis.contains("month") shouldBe true
    }

    @Test
    fun `wallet mapper exposes current month without changing completed month history`() {
        val mapped = mapWalletToFinancialHealth(
            WalletHealthData(
                asOfDate = date,
                currency = "AED",
                transactions = listOf(
                    WalletHealthTransaction(LocalDate.of(2026, 11, 1), WalletFlowKind.INCOME, BigDecimal("1000"), "AED", null, false, false),
                    WalletHealthTransaction(LocalDate.of(2026, 11, 3), WalletFlowKind.EXPENSE, BigDecimal("500"), "AED", "food", false, false),
                    WalletHealthTransaction(LocalDate.of(2026, 12, 2), WalletFlowKind.INCOME, BigDecimal("1000"), "AED", null, false, false),
                    WalletHealthTransaction(LocalDate.of(2026, 12, 3), WalletFlowKind.EXPENSE, BigDecimal("400"), "AED", "food", false, false),
                ),
                userData = FinancialHealthUserData(essentialCategoryIds = listOf("food")),
            ),
        )
        mapped.months.single { it.month == YearMonth.of(2026, 11) }.complete shouldBe true
        mapped.months.none { it.month == YearMonth.of(2026, 12) } shouldBe true
        val current = mapped.currentMonth!!
        current.month shouldBe YearMonth.of(2026, 12)
        current.complete shouldBe false
        current.income.compareTo(BigDecimal("1000")) shouldBe 0
        current.essentialExpenses.compareTo(BigDecimal("400")) shouldBe 0
    }

    @Test
    fun `automatic safety net starts from one month and does not require essential categories`() {
        val oneMonth = input(listOf(month("1000", essential = "400")))
        val baseline = calculateEmergencyBaseline(oneMonth)
        baseline.monthlyBaseline?.compareTo(BigDecimal("400")) shouldBe 0
        baseline.monthsUsed shouldBe 1
        baseline.tentative shouldBe true
        baseline.usedAllSpendingFallback shouldBe false

        val noEssentials = input(listOf(month("1000", discretionary = "400")))
        val allSpending = calculateEmergencyBaseline(noEssentials)
        allSpending.monthlyBaseline?.compareTo(BigDecimal("400")) shouldBe 0
        allSpending.usedAllSpendingFallback shouldBe true

        val currentOnly = input(current = month("1000", essential = "250", month = YearMonth.of(2026, 12), complete = false))
        val currentBaseline = calculateEmergencyBaseline(currentOnly)
        currentBaseline.monthlyBaseline?.compareTo(BigDecimal("250")) shouldBe 0
        currentBaseline.includesCurrentMonth shouldBe true
        currentBaseline.tentative shouldBe true
        calculateSafetyNetTarget(currentBaseline, "AED", targetMonths = 6, reservedAmount = BigDecimal("500"))
            .remainingAmount?.compareTo(BigDecimal("1000")) shouldBe 0
    }
}
