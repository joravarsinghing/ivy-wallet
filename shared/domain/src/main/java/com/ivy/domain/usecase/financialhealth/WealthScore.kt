package com.ivy.domain.usecase.financialhealth

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth

/** Simple 1-10 automatic score bands. 5 is the neutral balance point. */
enum class WealthScoreBand(val label: String) {
    NEEDS_ATTENTION("Needs attention"),
    BALANCED("Balanced"),
    GOOD("Good"),
}

/**
 * Automatic baseline wealth score derived from recorded income and expenses, with net worth as
 * an optional adjustment. Extra setup (essential categories, goals, protection, credit) is not
 * required; those inputs only refine the result.
 */
data class WealthScore(
    val score: Int = 5,
    val monthlyIncome: BigDecimal = BigDecimal.ZERO,
    val monthlyExpenses: BigDecimal = BigDecimal.ZERO,
    val netWorth: BigDecimal? = null,
    val savingsRatePercent: BigDecimal? = null,
    val monthsUsed: Int = 0,
    val includesCurrentMonth: Boolean = false,
    val hasIncomeData: Boolean = false,
    val hasExpenseData: Boolean = false,
    val netWorthAdjustment: Int = 0,
    val cashFlowScore: Int = 5,
    val basis: String = "No income or spending recorded yet; showing the neutral 5/10 baseline.",
) {
    init {
        require(score in 1..10) { "Wealth score must be between 1 and 10" }
    }

    val band: WealthScoreBand
        get() = when {
            score <= 4 -> WealthScoreBand.NEEDS_ATTENTION
            score == 5 -> WealthScoreBand.BALANCED
            else -> WealthScoreBand.GOOD
        }

    val tentative: Boolean
        get() = monthsUsed < 3 || includesCurrentMonth || !hasIncomeData || !hasExpenseData
}

internal fun totalOutgoings(month: MonthlyFinancialSnapshot): BigDecimal =
    essentialOutgoings(month).add(month.discretionaryExpenses)

/** Score from monthly income versus spending; >=50% savings reaches 10 and a deficit is 1-4. */
internal fun cashFlowWealthScore(income: BigDecimal, expenses: BigDecimal): Int {
    if (income.signum() <= 0) return if (expenses.signum() > 0) 1 else 5
    if (expenses.signum() == 0) return 10
    if (expenses > income) {
        val ratio = expenses.divide(income, 4, RoundingMode.HALF_UP)
        return when {
            ratio >= BigDecimal("2") -> 1
            ratio >= BigDecimal("1.5") -> 2
            ratio >= BigDecimal("1.25") -> 3
            else -> 4
        }
    }
    val savings = income.subtract(expenses).multiply(BigDecimal("100"))
        .divide(income, 2, RoundingMode.HALF_UP)
    return when {
        savings < BigDecimal("5") -> 5
        savings < BigDecimal("10") -> 6
        savings < BigDecimal("20") -> 7
        savings < BigDecimal("35") -> 8
        savings < BigDecimal("50") -> 9
        else -> 10
    }
}

/**
 * Derives the baseline score from up to three recent complete months with activity; if none
 * exist, the current month-to-date is used tentatively. Net worth adds +1 when positive or
 * subtracts 1 when negative. All missing inputs are disclosed rather than blocking the score.
 */
fun calculateWealthScore(
    input: FinancialHealthInput,
    netWorth: BigDecimal? = null,
): WealthScore {
    val currentMonth = YearMonth.from(input.asOfDate)
    val complete = input.months
        .filter { it.complete && it.month <= currentMonth }
        .filter { it.income.signum() > 0 || totalOutgoings(it).signum() > 0 }
        .sortedBy { it.month }
        .takeLast(3)
    val current = input.currentMonth
        ?.takeIf { it.month == currentMonth }
        ?.takeIf { it.income.signum() > 0 || totalOutgoings(it).signum() > 0 }
    val usingCurrent = complete.isEmpty() && current != null
    val samples = if (usingCurrent) listOfNotNull(current) else complete
    val count = samples.size
    val monthlyIncome = average(samples.map { it.income })
    val monthlyExpenses = average(samples.map(::totalOutgoings))
    val hasIncome = monthlyIncome.signum() > 0
    val hasExpense = monthlyExpenses.signum() > 0
    val derivedNetWorth = if (netWorth == null &&
        (input.accounts.any { it.includedInBalance } || input.debts.isNotEmpty())
    ) {
        input.totalAssets.subtract(input.totalDebt)
    } else netWorth
    val cashFlow = if (samples.isEmpty()) 5 else cashFlowWealthScore(monthlyIncome, monthlyExpenses)
    val adjustment = when {
        derivedNetWorth == null -> 0
        derivedNetWorth.signum() > 0 -> 1
        derivedNetWorth.signum() < 0 -> -1
        else -> 0
    }
    val score = (cashFlow + adjustment).coerceIn(1, 10)
    val savingsRate = if (hasIncome) {
        monthlyIncome.subtract(monthlyExpenses).multiply(BigDecimal("100"))
            .divide(monthlyIncome, 1, RoundingMode.HALF_UP)
    } else null
    val flowBasis = when {
        samples.isEmpty() -> "No income or spending recorded yet; showing the neutral 5/10 baseline."
        usingCurrent -> "Tentative estimate from this month’s income and spending so far."
        count == 1 -> "Automatic estimate from your latest month of income and spending."
        else -> "Automatic average of your last $count months of income and spending."
    }
    val netWorthBasis = when (adjustment) {
        1 -> " Positive net worth adds 1."
        -1 -> " Negative net worth subtracts 1."
        else -> ""
    }
    return WealthScore(
        score = score,
        monthlyIncome = monthlyIncome,
        monthlyExpenses = monthlyExpenses,
        netWorth = derivedNetWorth,
        savingsRatePercent = savingsRate,
        monthsUsed = count,
        includesCurrentMonth = usingCurrent,
        hasIncomeData = hasIncome,
        hasExpenseData = hasExpense,
        netWorthAdjustment = adjustment,
        cashFlowScore = cashFlow,
        basis = flowBasis + netWorthBasis,
    )
}

private fun average(values: List<BigDecimal>): BigDecimal =
    if (values.isEmpty()) BigDecimal.ZERO
    else values.fold(BigDecimal.ZERO, BigDecimal::add)
        .divide(BigDecimal.valueOf(values.size.toLong()), 2, RoundingMode.HALF_UP)
