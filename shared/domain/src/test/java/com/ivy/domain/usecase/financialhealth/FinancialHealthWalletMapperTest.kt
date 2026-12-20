package com.ivy.domain.usecase.financialhealth

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Test

class FinancialHealthWalletMapperTest {
    private val date = LocalDate.of(2026, 4, 10)

    private fun tx(
        day: LocalDate,
        kind: WalletFlowKind,
        amount: String,
        category: String? = "living",
        currency: String = "AED",
        recurring: Boolean = false,
        loan: Boolean = false,
    ) = WalletHealthTransaction(day, kind, BigDecimal(amount), currency, category, recurring, loan)

    private fun monthDay(month: String, day: Int = 15) = LocalDate.parse("$month-${day.toString().padStart(2, '0')}")

    @Test
    fun `classifies income, essential, recurring obligations and excludes transfers and loans`() {
        val data = WalletHealthData(
            asOfDate = date,
            currency = "AED",
            transactions = listOf(
                tx(LocalDate.of(2025, 12, 1), WalletFlowKind.INCOME, "1000"),
                tx(monthDay("2025-12"), WalletFlowKind.EXPENSE, "300", category = "living"),
                tx(monthDay("2025-12"), WalletFlowKind.EXPENSE, "200", category = "living", recurring = true),
                tx(monthDay("2025-12"), WalletFlowKind.EXPENSE, "150", category = "fun"),
                tx(monthDay("2025-12"), WalletFlowKind.TRANSFER, "500"),
                tx(monthDay("2025-12"), WalletFlowKind.INCOME, "900", loan = true),
                tx(monthDay("2025-12"), WalletFlowKind.EXPENSE, "400", loan = true),
                tx(monthDay("2026-01"), WalletFlowKind.INCOME, "1200"),
                tx(monthDay("2026-01"), WalletFlowKind.EXPENSE, "350", category = "living"),
                tx(monthDay("2026-01"), WalletFlowKind.EXPENSE, "250", category = "living", recurring = true),
                tx(monthDay("2026-01"), WalletFlowKind.EXPENSE, "100", category = "fun"),
            ),
            userData = FinancialHealthUserData(essentialCategoryIds = listOf("living")),
        )
        val input = mapWalletToFinancialHealth(data)
        val december = input.months.single { it.month == YearMonth.of(2025, 12) }
        val january = input.months.single { it.month == YearMonth.of(2026, 1) }

        december.income.compareTo(BigDecimal("1000")) shouldBe 0
        december.essentialExpenses.compareTo(BigDecimal("300")) shouldBe 0
        december.fixedObligations.compareTo(BigDecimal("200")) shouldBe 0
        december.discretionaryExpenses.compareTo(BigDecimal("150")) shouldBe 0
        december.complete shouldBe true
        december.reconciled shouldBe true
        january.income.compareTo(BigDecimal("1200")) shouldBe 0
        input.months.single { it.month == YearMonth.of(2026, 2) }.income.signum() shouldBe 0
        // An empty calendar month inside the history window is a recording gap, not a complete month.
        input.months.single { it.month == YearMonth.of(2026, 2) }.complete shouldBe false
        input.months.single { it.month == YearMonth.of(2026, 2) }.reconciled shouldBe false
    }

    @Test
    fun `uncategorized spending and missing essential classification make a month unreconciled`() {
        val data = WalletHealthData(
            asOfDate = date,
            currency = "AED",
            transactions = listOf(
                tx(LocalDate.of(2025, 12, 1), WalletFlowKind.INCOME, "1000"),
                tx(monthDay("2026-02"), WalletFlowKind.EXPENSE, "200", category = null),
                tx(monthDay("2026-03"), WalletFlowKind.EXPENSE, "100", category = "living"),
            ),
        )
        val input = mapWalletToFinancialHealth(data)
        val february = input.months.single { it.month == YearMonth.of(2026, 2) }
        val march = input.months.single { it.month == YearMonth.of(2026, 3) }

        february.discretionaryExpenses.compareTo(BigDecimal("200")) shouldBe 0
        february.reconciled shouldBe false
        input.dataQuality.uncategorizedTransactions shouldBe 1
        march.reconciled shouldBe false
    }

    @Test
    fun `foreign balances convert using the wallet rate and missing rates are disclosed`() {
        val data = WalletHealthData(
            asOfDate = date,
            currency = "AED",
            accounts = listOf(
                WalletHealthAccount("a", "Local", "AED", BigDecimal("500"), includeInBalance = true),
                WalletHealthAccount("b", "Foreign", "USD", BigDecimal("100"), includeInBalance = true),
                WalletHealthAccount("c", "Unknown", "XYZ", BigDecimal("50"), includeInBalance = true),
                WalletHealthAccount("d", "Excluded", "AED", BigDecimal("999"), includeInBalance = false),
            ),
            rates = mapOf("USD" to BigDecimal("3.6725")),
            missingFxCurrencies = setOf("ABC"),
        )
        val input = mapWalletToFinancialHealth(data)

        input.accounts.size shouldBe 3
        input.dataQuality.missingFxCurrencies shouldContain "XYZ"
        input.dataQuality.missingFxCurrencies shouldContain "ABC"
        val foreign = input.accounts.single { it.id == "b" }
        foreign.currency shouldBe "AED"
        foreign.balance.compareTo(BigDecimal("100").divide(BigDecimal("3.6725"), java.math.MathContext.DECIMAL128)) shouldBe 0
        input.accounts.single { it.id == "c" }.balance.signum() shouldBe 0
        input.accounts.any { it.id == "d" } shouldBe false
    }

    @Test
    fun `partial first month is incomplete and never feeds the emergency baseline`() {
        val data = WalletHealthData(
            asOfDate = date,
            currency = "AED",
            transactions = listOf(
                tx(LocalDate.of(2025, 12, 20), WalletFlowKind.INCOME, "1000"),
                tx(LocalDate.of(2025, 12, 21), WalletFlowKind.EXPENSE, "300"),
                tx(LocalDate.of(2026, 1, 5), WalletFlowKind.INCOME, "1000"),
                tx(LocalDate.of(2026, 1, 6), WalletFlowKind.EXPENSE, "400"),
                tx(LocalDate.of(2026, 2, 5), WalletFlowKind.INCOME, "1000"),
                tx(LocalDate.of(2026, 2, 6), WalletFlowKind.EXPENSE, "500"),
                tx(LocalDate.of(2026, 3, 5), WalletFlowKind.INCOME, "1000"),
                tx(LocalDate.of(2026, 3, 6), WalletFlowKind.EXPENSE, "600"),
            ),
            userData = FinancialHealthUserData(essentialCategoryIds = listOf("living")),
        )
        val input = mapWalletToFinancialHealth(data)
        input.months.single { it.month == YearMonth.of(2025, 12) }.complete shouldBe false
        input.months.filter { it.month > YearMonth.of(2025, 12) }.all { it.complete && it.reconciled } shouldBe true
        val baseline = calculateEmergencyBaseline(input)
        baseline.monthlyBaseline?.compareTo(BigDecimal("500")) shouldBe 0
        baseline.monthsUsed shouldBe 3
    }

    @Test
    fun `goals convert and unsupported currency goals are skipped with disclosure`() {
        val data = WalletHealthData(
            asOfDate = date,
            currency = "AED",
            rates = mapOf("USD" to BigDecimal("2")),
            goals = listOf(
                WalletHealthGoal("g1", "Trip", BigDecimal("100"), BigDecimal("40"), null, false, true, "USD"),
                WalletHealthGoal("g2", "Unknown", BigDecimal("10"), BigDecimal.ZERO, null, false, true, "XYZ"),
            ),
        )
        val input = mapWalletToFinancialHealth(data)

        input.goals.single().targetAmount.compareTo(BigDecimal("50")) shouldBe 0
        input.goals.single().reservedAmount.compareTo(BigDecimal("20")) shouldBe 0
        input.dataQuality.missingFxCurrencies shouldContain "XYZ"
        input.goalRecordsConfirmed shouldBe true
    }

    @Test
    fun `codec round trips and tolerates corrupt or invalid stored values`() {
        val data = FinancialHealthUserData(
            emergencyMonthsTarget = 4,
            monthlyEmergencyContribution = "750",
            essentialCategoryIds = listOf("c1", "c2"),
            protectionRecords = listOf(ProtectionEntry("p1", "HEALTH", "5000", "100", "2020-01-01", "ADEQUATE")),
            creditProfile = CreditEntry(score = 720, bureau = "AECB", country = "AE", reportDate = "2026-01-01"),
            checkIns = listOf(CheckInEntry("2026-02-01", 4, 3, 4, 2, 5)),
        )
        val decoded = FinancialHealthCodec.decodeUserData(FinancialHealthCodec.encodeUserData(data))
        decoded shouldBe data
        decoded.toPreferences().emergencyMonthsTarget shouldBe 4
        decoded.toPreferences().monthlyEmergencyContribution.compareTo(BigDecimal("750")) shouldBe 0
        decoded.toProtectionRecords().single().adequacy shouldBe ProtectionAdequacy.ADEQUATE
        decoded.toCreditProfile()?.score shouldBe 720
        decoded.toCheckIns().single().averageScore?.compareTo(BigDecimal("4")) shouldBe 0

        FinancialHealthCodec.decodeUserData("not json") shouldBe FinancialHealthUserData()
        val broken = FinancialHealthUserData(
            emergencyMonthsTarget = 99,
            withdrawalRatePercent = "0",
            expectedAnnualReturnPercent = "250",
            inflationPercent = "-100",
            monthlyInvestmentContribution = "-5",
            baselineOverride = "-1",
            baselineConfirmed = true,
            creditProfile = CreditEntry(score = 2000, scaleMax = 850),
            checkIns = listOf(CheckInEntry("bad-date", 4, 3, 4, 2, 5)),
            protectionRecords = listOf(ProtectionEntry("p1", "NOT_A_TYPE")),
        )
        val sanitized = broken.toPreferences()
        sanitized.emergencyMonthsTarget shouldBe 6
        sanitized.withdrawalRatePercent.compareTo(BigDecimal("4")) shouldBe 0
        sanitized.expectedAnnualReturnPercent.compareTo(BigDecimal("7")) shouldBe 0
        sanitized.inflationPercent.compareTo(BigDecimal("2.5")) shouldBe 0
        sanitized.monthlyInvestmentContribution.signum() shouldBe 0
        sanitized.baselineConfirmed shouldBe false
        broken.toCreditProfile()?.score shouldBe null
        broken.toCheckIns() shouldBe emptyList()
        broken.toProtectionRecords() shouldBe emptyList()
    }

    @Test
    fun `check-ins replace the same day and history keeps one entry per date`() {
        val first = FinancialHealthUserData().withCheckIn(LocalDate.of(2026, 2, 1), listOf(1, 2, 3, 4, 5))
        val replaced = first.withCheckIn(LocalDate.of(2026, 2, 1), listOf(5, 5, 5, 1, 5))
        replaced.checkIns.size shouldBe 1
        replaced.toCheckIns().single().confidenceManagingMoney shouldBe 5

        val entries = (1..30).map { HealthHistoryEntry("2026-01-${it.toString().padStart(2, '0')}", "v1", "LOW", 0) }
        val merged = mergeHistory(entries.take(20), entries.last(), limit = 20)
        merged.size shouldBe 20
        merged.last().date shouldBe "2026-01-30"
        mergeHistory(listOf(entries[0]), entries[0]).size shouldBe 1
    }
}
