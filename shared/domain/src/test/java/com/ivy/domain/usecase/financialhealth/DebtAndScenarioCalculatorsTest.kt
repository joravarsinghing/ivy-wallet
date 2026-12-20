package com.ivy.domain.usecase.financialhealth

import io.kotest.matchers.shouldBe
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Test

class DebtAndScenarioCalculatorsTest {
    private val date = LocalDate.of(2026, 1, 15)

    @Test
    fun `payoff carries unused payments to the next debt in the same month`() {
        val request = DebtPayoffRequest(
            listOf(debt("small", "60", "0", "10"), debt("large", "180", "0", "10")),
            extraMonthlyPayment = BigDecimal("100"),
            asOfDate = date,
        )
        val results = DebtPayoffCalculator.compareStrategies(request)
        val snowball = results.getValue(PayoffStrategy.SNOWBALL)

        snowball.monthsToPayoff shouldBe 2
        snowball.debtFreeDate shouldBe date.plusMonths(2)
        snowball.schedule.first().balances.getValue("large").compareTo(BigDecimal("120")) shouldBe 0
        snowball.totalPaid.compareTo(BigDecimal("240")) shouldBe 0
        results.getValue(PayoffStrategy.MINIMUM_ONLY).monthsToPayoff shouldBe 18
    }

    @Test
    fun `avalanche prioritizes the high rate and keeps the released minimum in the budget`() {
        val request = DebtPayoffRequest(
            listOf(debt("cheap", "40", "0", "10"), debt("high", "200", "24", "10")),
            extraMonthlyPayment = BigDecimal("40"),
            asOfDate = date,
        )
        val results = DebtPayoffCalculator.compareStrategies(request)
        val avalanche = results.getValue(PayoffStrategy.AVALANCHE)
        val snowball = results.getValue(PayoffStrategy.SNOWBALL)

        (avalanche.totalInterestPaid < snowball.totalInterestPaid) shouldBe true
        snowball.schedule[1].payment.compareTo(BigDecimal("60")) shouldBe 0
    }

    @Test
    fun `negative amortization keeps the charged and paid interest distinct`() {
        val request = DebtPayoffRequest(listOf(debt("card", "1000", "24", "10")), asOfDate = date, maxMonths = 2)
        val result = DebtPayoffCalculator.calculate(request)
        val first = result.schedule.first()

        result.negativeAmortizationDebtIds shouldBe setOf("card")
        result.debtFreeDate shouldBe null
        first.interestAccrued.compareTo(BigDecimal("20")) shouldBe 0
        first.interestPaid.compareTo(BigDecimal("10")) shouldBe 0
        first.principalPaid.signum() shouldBe 0
        first.remainingBalance.compareTo(BigDecimal("1010")) shouldBe 0
        val rescued = DebtPayoffCalculator.calculate(request.copy(extraMonthlyPayment = BigDecimal("30")))
        rescued.hasNegativeAmortization shouldBe false
    }

    @Test
    fun `variable rate, unconfirmed contracts and maturity overruns do not produce a payoff date`() {
        val fixed = debt("loan", "1000", "12", "100")
        listOf(
            fixed.copy(rateType = DebtRateType.VARIABLE),
            fixed.copy(contractualDataComplete = false),
            fixed.copy(maturityDate = date.plusMonths(1)),
        ).forEach { unsupported ->
            val result = DebtPayoffCalculator.calculate(DebtPayoffRequest(listOf(unsupported), asOfDate = date))

            result.isSupported shouldBe false
            result.debtFreeDate shouldBe null
        }
    }

    @Test
    fun `income loss and a delayed reimbursement expose a shortfall and reduce goal funding`() {
        val input = ScenarioInput(BigDecimal("60"), BigDecimal("300"), BigDecimal("90"),
            monthlyGoalContribution = BigDecimal("40"))
        val request = ScenarioRequest(
            input, date, horizonDays = 30, completeIncomeLossMonths = 1,
            delayedReimbursementAmount = BigDecimal("60"), delayedReimbursementDays = 40,
            unexpectedExpense = BigDecimal("30"),
        )
        val result = ScenarioLabCalculator.simulate(request)

        result.baselineEndingReserves.compareTo(BigDecimal("290")) shouldBe 0
        result.scenarioEndingReserves.compareTo(BigDecimal("-60")) shouldBe 0
        result.goalImpact.compareTo(BigDecimal("-40")) shouldBe 0
        result.earliestShortfallDate shouldBe date.plusDays(11)
        result.earliestShortfallAmount?.compareTo(BigDecimal("3")) shouldBe 0
        result.survivalRunwayDays shouldBe 11
        request.input shouldBe input
    }

    @Test
    fun `no shocks produce identical trajectories, including uneven daily expense`() {
        val request = ScenarioRequest(
            ScenarioInput(BigDecimal("100"), BigDecimal("100"), BigDecimal("100")),
            date, horizonDays = 90,
        )
        val result = ScenarioLabCalculator.simulate(request)

        result.baselineTrajectory shouldBe result.scenarioTrajectory
        result.remainingReserves.compareTo(BigDecimal("100")) shouldBe 0
        result.netWorthChange.signum() shouldBe 0
    }

    @Test
    fun `day zero purchase and borrowing change cash, debt and marked investment value separately`() {
        val request = ScenarioRequest(
            ScenarioInput(BigDecimal("100"), BigDecimal.ZERO, BigDecimal.ZERO,
                totalDebt = BigDecimal("60"), investableAssets = BigDecimal("200")),
            date, horizonDays = 1, majorPurchase = BigDecimal("50"),
            newBorrowing = BigDecimal("100"), newBorrowingAnnualRatePercent = BigDecimal.ZERO,
            marketDeclinePercent = BigDecimal("10"),
        )
        val result = ScenarioLabCalculator.simulate(request)

        result.scenarioTrajectory.first().cumulativeNet.compareTo(BigDecimal("50")) shouldBe 0
        result.debtIncrease.compareTo(BigDecimal("100")) shouldBe 0
        result.netWorthChange.compareTo(BigDecimal("-70")) shouldBe 0
    }

    @Test
    fun `salary delay moves receipts while rent and general living costs increase outgoings`() {
        val request = ScenarioRequest(
            ScenarioInput(BigDecimal("100"), BigDecimal("300"), BigDecimal("100")),
            date, horizonDays = 35, delayedIncomeDays = 5, partialIncomeReductionPercent = BigDecimal("50"),
            rentIncreaseMonthly = BigDecimal("20"), livingCostIncreasePercent = BigDecimal("30"),
        )
        val result = ScenarioLabCalculator.simulate(request)

        result.scenarioTrajectory[30].reserves.compareTo(BigDecimal("-50")) shouldBe 0
        result.scenarioTrajectory[35].reserves.compareTo(BigDecimal("75")) shouldBe 0
        result.revisedMonthlySurplus.signum() shouldBe 0
        result.earliestShortfallDate shouldBe date.plusDays(21)
    }

    private fun debt(id: String, balance: String, rate: String, payment: String) = DebtSnapshot(
        id = id, name = id, outstandingPrincipal = BigDecimal(balance), annualRatePercent = BigDecimal(rate),
        requiredMonthlyPayment = BigDecimal(payment), contractualDataComplete = true,
        rateType = DebtRateType.FIXED, repaymentFrequency = DebtRepaymentFrequency.MONTHLY,
        nextPaymentDate = date.plusMonths(1),
    )
}
