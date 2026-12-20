package com.ivy.domain.usecase.financialhealth

import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate

enum class PayoffStrategy(val label: String) {
    AVALANCHE("Highest interest rate first"),
    SNOWBALL("Smallest balance first"),
    MINIMUM_ONLY("Required payments only"),
}

data class DebtPayoffRequest(
    val debts: List<DebtSnapshot>,
    val extraMonthlyPayment: BigDecimal = BigDecimal.ZERO,
    val strategy: PayoffStrategy = PayoffStrategy.AVALANCHE,
    val asOfDate: LocalDate,
    val maxMonths: Int = 600,
) {
    init {
        require(extraMonthlyPayment.signum() >= 0) { "Extra payment cannot be negative" }
        require(maxMonths in 1..1200) { "Payoff horizon must be between 1 and 1200 months" }
        require(debts.map { it.id }.distinct().size == debts.size) { "Debt IDs must be unique" }
        require(debts.all { it.outstandingPrincipal.signum() >= 0 && it.requiredMonthlyPayment.signum() >= 0 }) {
            "Debt balances and minimum payments cannot be negative"
        }
    }
}

data class DebtPayoffMonth(
    val monthIndex: Int,
    val date: LocalDate,
    val payment: BigDecimal,
    val principalPaid: BigDecimal,
    val interestPaid: BigDecimal,
    val remainingBalance: BigDecimal,
    val balances: Map<String, BigDecimal>,
    val interestAccrued: BigDecimal,
)

data class DebtPayoffResult(
    val isSupported: Boolean,
    val reason: String?,
    val strategy: PayoffStrategy,
    val debtFreeDate: LocalDate?,
    val monthsToPayoff: Int?,
    val totalInterestPaid: BigDecimal,
    val totalPaid: BigDecimal,
    val schedule: List<DebtPayoffMonth>,
    val hasNegativeAmortization: Boolean,
    val negativeAmortizationDebtIds: Set<String>,
    val remainingBalance: BigDecimal,
)

/** Illustration for fixed monthly contracts: nominal annual rate / 12, no fees or prepayment penalties. */
object DebtPayoffCalculator {
    fun calculate(request: DebtPayoffRequest): DebtPayoffResult {
        val active = request.debts.filter { it.outstandingPrincipal.signum() > 0 }
        if (active.isEmpty()) {
            return DebtPayoffResult(true, null, request.strategy, request.asOfDate, 0,
                BigDecimal.ZERO, BigDecimal.ZERO, emptyList(), false, emptySet(), BigDecimal.ZERO)
        }
        val unsupported = active.filter {
            val due = it.nextPaymentDate
            !it.contractualDataComplete || it.annualRatePercent?.signum()?.let { sign -> sign >= 0 } != true ||
                it.rateType != DebtRateType.FIXED || it.repaymentFrequency != DebtRepaymentFrequency.MONTHLY ||
                it.requiredMonthlyPayment.signum() <= 0 ||
                due == null || due <= request.asOfDate || due > request.asOfDate.plusMonths(1) ||
                (it.maturityDate != null && due > it.maturityDate)
        }
        if (unsupported.isNotEmpty() || active.map { it.nextPaymentDate }.distinct().size > 1) {
            return DebtPayoffResult(
                isSupported = false,
                reason = if (unsupported.isNotEmpty()) {
                    "A verified fixed rate, monthly payment, and next due date are needed for " +
                        "${unsupported.joinToString { it.name }}. Irregular and variable-rate contracts are unsupported."
                } else {
                    "Combined payoff projections require the same monthly due date for all included debts."
                },
                strategy = request.strategy,
                debtFreeDate = null,
                monthsToPayoff = null,
                totalInterestPaid = BigDecimal.ZERO,
                totalPaid = BigDecimal.ZERO,
                schedule = emptyList(),
                hasNegativeAmortization = false,
                negativeAmortizationDebtIds = emptySet(),
                remainingBalance = active.fold(BigDecimal.ZERO) { total, d -> total.add(d.outstandingPrincipal) },
            )
        }
        val balances = active.associate { it.id to it.outstandingPrincipal }.toMutableMap()
        val schedule = mutableListOf<DebtPayoffMonth>()
        var totalInterest = BigDecimal.ZERO
        var totalPaid = BigDecimal.ZERO
        val negativeAmortization = mutableSetOf<String>()
        val monthlyBudget = active.sumOf { it.requiredMonthlyPayment }.add(request.extraMonthlyPayment)
        val firstDue = requireNotNull(active.first().nextPaymentDate)
        // Capitalized interest remains part of the balance but must not be reported as principal paid.
        val unpaidInterest = active.associate { it.id to BigDecimal.ZERO }.toMutableMap()
        var limitation: String? = null
        for (month in 1..request.maxMonths) {
            val owing = active.filter { balances.getValue(it.id).signum() > 0 }
            if (owing.isEmpty()) break
            val date = firstDue.plusMonths((month - 1).toLong())
            if (owing.any { it.maturityDate != null && date > it.maturityDate }) {
                limitation = "An outstanding balance would require a payment after contractual maturity."
                break
            }
            val opening = balances.toMap()
            var accrued = BigDecimal.ZERO
            var interestPaid = BigDecimal.ZERO
            var paid = BigDecimal.ZERO
            fun pay(id: String, amount: BigDecimal) {
                val payment = amount.min(balances.getValue(id))
                val interest = payment.min(unpaidInterest.getValue(id))
                balances[id] = balances.getValue(id).subtract(payment)
                unpaidInterest[id] = unpaidInterest.getValue(id).subtract(interest)
                paid = paid.add(payment)
                interestPaid = interestPaid.add(interest)
            }
            owing.forEach { debt ->
                val balance = opening.getValue(debt.id)
                val interest = balance.multiply(requireNotNull(debt.annualRatePercent))
                    .divide(BigDecimal("1200"), MC)
                accrued = accrued.add(interest)
                unpaidInterest[debt.id] = unpaidInterest.getValue(debt.id).add(interest)
                balances[debt.id] = balance.add(interest)
                pay(debt.id, debt.requiredMonthlyPayment)
            }
            val priority = when (request.strategy) {
                PayoffStrategy.AVALANCHE -> owing.sortedWith(
                    compareByDescending<DebtSnapshot> { it.annualRatePercent }.thenBy { it.id },
                )
                PayoffStrategy.SNOWBALL -> owing.sortedWith(
                    compareBy<DebtSnapshot> { balances.getValue(it.id) }.thenBy { it.id },
                )
                PayoffStrategy.MINIMUM_ONLY -> emptyList()
            }
            priority.forEach { debt -> pay(debt.id, monthlyBudget.subtract(paid)) }
            owing.filter { balances.getValue(it.id) > opening.getValue(it.id) }
                .forEach { negativeAmortization.add(it.id) }
            totalInterest = totalInterest.add(interestPaid)
            totalPaid = totalPaid.add(paid)
            schedule += DebtPayoffMonth(
                monthIndex = month,
                date = date,
                payment = paid,
                principalPaid = paid.subtract(interestPaid),
                interestPaid = interestPaid,
                remainingBalance = balances.values.sumOf { it },
                balances = balances.toMap(),
                interestAccrued = accrued,
            )
        }
        val paidOff = balances.values.all { it.signum() <= 0 }
        val remaining = balances.values.fold(BigDecimal.ZERO, BigDecimal::add).max(BigDecimal.ZERO)
        return DebtPayoffResult(
            isSupported = limitation == null,
            reason = limitation ?: if (paidOff) null else "Payoff extends beyond the ${request.maxMonths}-month projection horizon.",
            strategy = request.strategy,
            debtFreeDate = if (paidOff) schedule.lastOrNull()?.date else null,
            monthsToPayoff = if (paidOff) schedule.size else null,
            totalInterestPaid = totalInterest,
            totalPaid = totalPaid,
            schedule = schedule,
            hasNegativeAmortization = negativeAmortization.isNotEmpty(),
            negativeAmortizationDebtIds = negativeAmortization,
            remainingBalance = remaining,
        )
    }

    fun compareStrategies(request: DebtPayoffRequest): Map<PayoffStrategy, DebtPayoffResult> =
        PayoffStrategy.entries.associateWith { calculate(request.copy(strategy = it)) }
}

data class ScenarioInput(
    val openingReserves: BigDecimal,
    val monthlyIncome: BigDecimal,
    val monthlyEssentialExpenses: BigDecimal,
    val monthlyDiscretionaryExpenses: BigDecimal = BigDecimal.ZERO,
    val monthlyDebtPayments: BigDecimal = BigDecimal.ZERO,
    val totalDebt: BigDecimal = BigDecimal.ZERO,
    val investableAssets: BigDecimal = BigDecimal.ZERO,
    val monthlyGoalContribution: BigDecimal = BigDecimal.ZERO,
) {
    init {
        require(listOf(monthlyEssentialExpenses, monthlyDiscretionaryExpenses, monthlyDebtPayments,
            totalDebt, investableAssets, monthlyGoalContribution).all { it.signum() >= 0 }) {
            "Expenses, debt, investments and goal contributions cannot be negative"
        }
    }
}

data class ScenarioRequest(
    val input: ScenarioInput,
    val asOfDate: LocalDate,
    val horizonDays: Int = 90,
    val incomeChangePercent: BigDecimal = BigDecimal.ZERO,
    val completeIncomeLossMonths: Int = 0,
    val partialIncomeReductionPercent: BigDecimal = BigDecimal.ZERO,
    val delayedIncomeDays: Int = 0,
    val unexpectedExpense: BigDecimal = BigDecimal.ZERO,
    val rentIncreaseMonthly: BigDecimal = BigDecimal.ZERO,
    val marketDeclinePercent: BigDecimal = BigDecimal.ZERO,
    val newBorrowing: BigDecimal = BigDecimal.ZERO,
    val newBorrowingAnnualRatePercent: BigDecimal = BigDecimal("10"),
    val majorPurchase: BigDecimal = BigDecimal.ZERO,
    val delayedReimbursementAmount: BigDecimal = BigDecimal.ZERO,
    val delayedReimbursementDays: Int = 0,
    val livingCostIncreasePercent: BigDecimal = BigDecimal.ZERO,
) {
    init {
        require(horizonDays in 1..3660) { "Scenario horizon must be between 1 and 3660 days" }
        require(completeIncomeLossMonths >= 0) { "Income loss duration cannot be negative" }
        require(delayedIncomeDays >= 0 && delayedReimbursementDays >= 0) { "Delays cannot be negative" }
        require(unexpectedExpense.signum() >= 0 && rentIncreaseMonthly.signum() >= 0 &&
            newBorrowing.signum() >= 0 && majorPurchase.signum() >= 0 &&
            delayedReimbursementAmount.signum() >= 0) { "Shock amounts cannot be negative" }
        require(partialIncomeReductionPercent in BigDecimal.ZERO..BigDecimal("100")) {
            "Partial income reduction must be between 0 and 100%"
        }
        require(marketDeclinePercent in BigDecimal.ZERO..BigDecimal("100")) {
            "Market decline must be between 0 and 100%"
        }
        require(incomeChangePercent >= BigDecimal("-100")) { "Income change cannot be below -100%" }
        require(livingCostIncreasePercent.signum() >= 0 && newBorrowingAnnualRatePercent.signum() >= 0) {
            "Living cost increases and borrowing rates cannot be negative"
        }
    }
}

data class ScenarioTrajectoryPoint(
    val day: Int,
    val date: LocalDate,
    val reserves: BigDecimal,
    val cumulativeNet: BigDecimal,
    val debt: BigDecimal,
)

data class ScenarioShockSummary(
    val label: String,
    val active: Boolean,
)

data class ScenarioComparison(
    val horizonDays: Int,
    val baselineMonthlySurplus: BigDecimal,
    val revisedMonthlySurplus: BigDecimal,
    val baselineTrajectory: List<ScenarioTrajectoryPoint>,
    val scenarioTrajectory: List<ScenarioTrajectoryPoint>,
    val baselineEndingReserves: BigDecimal,
    val scenarioEndingReserves: BigDecimal,
    val remainingReserves: BigDecimal,
    val earliestShortfallDate: LocalDate?,
    val earliestShortfallAmount: BigDecimal?,
    val survivalRunwayDays: Int?,
    val baselineGoalCapacity: BigDecimal,
    val scenarioGoalCapacity: BigDecimal,
    val goalImpact: BigDecimal,
    val baselineDebt: BigDecimal,
    val scenarioDebt: BigDecimal,
    val debtIncrease: BigDecimal,
    val baselineNetWorth: BigDecimal,
    val scenarioNetWorth: BigDecimal,
    val netWorthChange: BigDecimal,
    val baselineTotalExpenses: BigDecimal,
    val scenarioTotalExpenses: BigDecimal,
    val activeShocks: List<ScenarioShockSummary>,
    val baselineGoalFunding: BigDecimal,
    val scenarioGoalFunding: BigDecimal,
    val assumptions: String = "Read-only illustration in 30-day cycles. Expenses are spread daily; " +
        "salary and affordable goal contributions are scheduled every 30 days. Monthly surplus is " +
        "the first cycle's recurring income less recurring expenses and accrued borrowing interest, " +
        "before goal contributions and excluding timing changes. Existing debt balances stay unchanged " +
        "because the principal split is unknown. New debt accrues simple daily interest without repayments.",
)

object ScenarioLabCalculator {
    fun simulate(request: ScenarioRequest): ScenarioComparison {
        val baseline = runTrajectory(request, applyShocks = false)
        val scenario = runTrajectory(request, applyShocks = true)
        val baseInput = request.input
        val baselineSurplus = baseInput.monthlyIncome
            .subtract(baseInput.monthlyEssentialExpenses)
            .subtract(baseInput.monthlyDiscretionaryExpenses)
            .subtract(baseInput.monthlyDebtPayments)
        val revisedIncome = monthlyIncomeFor(request, monthNumber = 1)
        val revisedEssential = baseInput.monthlyEssentialExpenses
            .multiply(BigDecimal.ONE.add(request.livingCostIncreasePercent.divide(BigDecimal("100"), MC)))
            .add(request.rentIncreaseMonthly)
        val extraDebtInterest = request.newBorrowing.multiply(request.newBorrowingAnnualRatePercent)
            .multiply(BigDecimal("30")).divide(BigDecimal("36500"), MC)
        val revisedSurplus = revisedIncome.subtract(revisedEssential)
            .subtract(baseInput.monthlyDiscretionaryExpenses)
            .subtract(baseInput.monthlyDebtPayments)
            .subtract(extraDebtInterest)
        val baselineGoalCapacity = baselineSurplus.max(BigDecimal.ZERO)
        val scenarioGoalCapacity = revisedSurplus.max(BigDecimal.ZERO)
        val shortfallPoint = scenario.trajectory.firstOrNull { it.reserves.signum() < 0 }
        val earliestShortfallDate = shortfallPoint?.date
        val shortfallAmount = shortfallPoint?.reserves?.negate()
        val activeShocks = listOf(
            ScenarioShockSummary("Income reduction", request.incomeChangePercent.signum() != 0 ||
                request.completeIncomeLossMonths > 0 || request.partialIncomeReductionPercent.signum() > 0),
            ScenarioShockSummary("Delayed income", request.delayedIncomeDays > 0),
            ScenarioShockSummary("Unexpected expense", request.unexpectedExpense.signum() > 0),
            ScenarioShockSummary("Rent increase", request.rentIncreaseMonthly.signum() > 0),
            ScenarioShockSummary("Market decline", request.marketDeclinePercent.signum() > 0),
            ScenarioShockSummary("New borrowing", request.newBorrowing.signum() > 0),
            ScenarioShockSummary("Major purchase", request.majorPurchase.signum() > 0),
            ScenarioShockSummary("Delayed reimbursement", request.delayedReimbursementAmount.signum() > 0 &&
                request.delayedReimbursementDays > 0),
            ScenarioShockSummary("Living cost increase", request.livingCostIncreasePercent.signum() > 0),
        )
        val baselineNetWorth = baseline.trajectory.last().reserves.add(baseInput.investableAssets)
            .add(baseline.goalFunding).subtract(baseline.trajectory.last().debt)
        val scenarioInvestments = baseInput.investableAssets.multiply(
            BigDecimal.ONE.subtract(request.marketDeclinePercent.divide(BigDecimal("100"), MC)),
        )
        val scenarioNetWorth = scenario.trajectory.last().reserves.add(scenarioInvestments)
            .add(scenario.goalFunding).subtract(scenario.trajectory.last().debt)
        return ScenarioComparison(
            horizonDays = request.horizonDays,
            baselineMonthlySurplus = baselineSurplus,
            revisedMonthlySurplus = revisedSurplus,
            baselineTrajectory = baseline.trajectory,
            scenarioTrajectory = scenario.trajectory,
            baselineEndingReserves = baseline.trajectory.last().reserves,
            scenarioEndingReserves = scenario.trajectory.last().reserves,
            remainingReserves = scenario.trajectory.last().reserves,
            earliestShortfallDate = earliestShortfallDate,
            earliestShortfallAmount = shortfallAmount,
            // If no shortfall inside the horizon we report null rather than claiming indefinite survival.
            survivalRunwayDays = earliestShortfallDate?.let { java.time.temporal.ChronoUnit.DAYS.between(request.asOfDate, it).toInt() },
            baselineGoalCapacity = baselineGoalCapacity,
            scenarioGoalCapacity = scenarioGoalCapacity,
            goalImpact = scenario.goalFunding.subtract(baseline.goalFunding),
            baselineDebt = baseline.trajectory.last().debt,
            scenarioDebt = scenario.trajectory.last().debt,
            debtIncrease = scenario.trajectory.last().debt.subtract(baseline.trajectory.last().debt),
            baselineNetWorth = baselineNetWorth,
            scenarioNetWorth = scenarioNetWorth,
            netWorthChange = scenarioNetWorth.subtract(baselineNetWorth),
            baselineTotalExpenses = baseline.totalExpenses,
            scenarioTotalExpenses = scenario.totalExpenses,
            activeShocks = activeShocks,
            baselineGoalFunding = baseline.goalFunding,
            scenarioGoalFunding = scenario.goalFunding,
        )
    }

    private data class TrajectoryResult(
        val trajectory: List<ScenarioTrajectoryPoint>,
        val totalExpenses: BigDecimal,
        val goalFunding: BigDecimal,
    )

    private fun monthlyIncomeFor(request: ScenarioRequest, monthNumber: Int): BigDecimal {
        if (request.completeIncomeLossMonths >= monthNumber) return BigDecimal.ZERO
        val afterChange = request.input.monthlyIncome.multiply(
            BigDecimal.ONE.add(request.incomeChangePercent.divide(BigDecimal("100"), MC))
        )
        return afterChange.multiply(
            BigDecimal.ONE.subtract(request.partialIncomeReductionPercent.divide(BigDecimal("100"), MC))
        )
    }

    private fun runTrajectory(request: ScenarioRequest, applyShocks: Boolean): TrajectoryResult {
        val input = request.input
        val horizon = request.horizonDays
        val monthlyExpense = input.monthlyEssentialExpenses
            .multiply(BigDecimal.ONE.add(
                if (applyShocks) request.livingCostIncreasePercent.divide(BigDecimal("100"), MC) else BigDecimal.ZERO
            ))
            .add(if (applyShocks) request.rentIncreaseMonthly else BigDecimal.ZERO)
            .add(input.monthlyDiscretionaryExpenses)
            .add(input.monthlyDebtPayments)
        val borrowing = if (applyShocks) request.newBorrowing else BigDecimal.ZERO
        val borrowingRate = if (applyShocks) request.newBorrowingAnnualRatePercent else BigDecimal.ZERO
        var reserves = input.openingReserves.add(borrowing)
        var debt = input.totalDebt.add(borrowing)
        var totalExpenses = BigDecimal.ZERO
        val reimbursementDay = if (applyShocks) request.delayedReimbursementDays else 0
        if (reimbursementDay == 0) reserves = reserves.add(request.delayedReimbursementAmount)
        if (applyShocks) {
            reserves = reserves.subtract(request.unexpectedExpense).subtract(request.majorPurchase)
            totalExpenses = totalExpenses.add(request.unexpectedExpense).add(request.majorPurchase)
        }
        var goalFunding = BigDecimal.ZERO
        var proratedExpense = BigDecimal.ZERO
        val points = mutableListOf<ScenarioTrajectoryPoint>()
        points += ScenarioTrajectoryPoint(0, request.asOfDate, reserves, reserves.subtract(input.openingReserves), debt)
        for (day in 1..horizon) {
            val date = request.asOfDate.plusDays(day.toLong())
            // Expenses are prorated daily so the first shortfall day is meaningful.
            val dayOfCycle = (day - 1) % 30 + 1
            val throughToday = monthlyExpense.multiply(dayOfCycle.toBigDecimal()).divide(BigDecimal("30"), MC)
            val dailyExpense = throughToday.subtract(proratedExpense)
            reserves = reserves.subtract(dailyExpense)
            totalExpenses = totalExpenses.add(dailyExpense)
            proratedExpense = if (dayOfCycle == 30) BigDecimal.ZERO else throughToday
            // Receipts arrive each 30th day; a salary delay shifts every receipt.
            val cycle = day - (if (applyShocks) request.delayedIncomeDays else 0)
            if (cycle > 0 && cycle % 30 == 0) {
                val monthNumber = cycle / 30
                val inflow = if (applyShocks) monthlyIncomeFor(request, monthNumber) else input.monthlyIncome
                reserves = reserves.add(inflow)
            }
            if (day == reimbursementDay) {
                reserves = reserves.add(request.delayedReimbursementAmount)
            }
            if (day % 30 == 0) {
                val contribution = input.monthlyGoalContribution.min(reserves.max(BigDecimal.ZERO))
                reserves = reserves.subtract(contribution)
                goalFunding = goalFunding.add(contribution)
            }
            if (borrowing.signum() > 0) {
                val dailyInterest = borrowing.multiply(borrowingRate).divide(BigDecimal("36500"), MC)
                debt = debt.add(dailyInterest)
                totalExpenses = totalExpenses.add(dailyInterest)
            }
            points += ScenarioTrajectoryPoint(day, date, reserves, reserves.subtract(input.openingReserves), debt)
        }
        return TrajectoryResult(points, totalExpenses, goalFunding)
    }
}

private val MC = MathContext.DECIMAL128
