package com.ivy.domain.usecase.financialhealth

import com.ivy.domain.usecase.savings.calculateSavingsRate
import java.math.BigDecimal
import java.time.YearMonth

internal fun calculateHealthHistory(input: FinancialHealthInput, confidence: MetricConfidence): List<FinancialMetric> {
    val last = YearMonth.from(input.asOfDate).minusMonths(1)
    val byMonth = input.months.groupBy { it.month }.mapNotNull { (period, rows) ->
        rows.singleOrNull()?.takeIf { it.complete && it.reconciled && period <= last }?.let { period to it }
    }.toMap()
    val recent = byMonth[last]
    val earlier = byMonth[last.minusMonths(1)]

    fun metric(
        id: String,
        title: String,
        value: BigDecimal?,
        explanation: String,
        unit: FinancialMetricUnit = FinancialMetricUnit.PERCENT,
        pillar: FinancialPillar = FinancialPillar.CASH_FLOW,
        sources: List<YearMonth> = listOf(last),
        prior: BigDecimal? = null,
    ) = FinancialMetric(
        id, pillar, title, value, unit, currency = input.currency.takeIf { unit == FinancialMetricUnit.CURRENCY },
        period = if (sources.size > 1) "${sources.first()} through ${sources.last()}" else last.toString(),
        sources = sources.filter { it in byMonth }.map(YearMonth::toString),
        explanation = explanation,
        // These are descriptive indicators; a universal threshold would be misleading.
        status = if (value == null) FinancialMetricStatus.INSUFFICIENT_DATA else FinancialMetricStatus.NOT_APPLICABLE,
        confidence = confidence,
        historicalComparison = if (prior != null && value != null) "$prior → $value" else null,
    )

    fun expenseRatio(select: (MonthlyFinancialSnapshot) -> BigDecimal, month: MonthlyFinancialSnapshot?) =
        month?.let { ratioPercent(select(it), it.income) }

    return buildList {
        val expenses = listOf(
            Triple("essential_ratio", "Essential spending", MonthlyFinancialSnapshot::essentialExpenses),
            Triple("discretionary_ratio", "Optional spending", MonthlyFinancialSnapshot::discretionaryExpenses),
            Triple("fixed_obligation_ratio", "Fixed obligations", MonthlyFinancialSnapshot::fixedObligations),
        )
        expenses.forEach { (id, name, select) ->
            add(metric(id, name, expenseRatio(select, recent), "$name divided by take-home income.",
                prior = expenseRatio(select, earlier)))
        }
        listOf(3, 6, 12).forEach { count ->
            val periods = (count - 1 downTo 0).map { last.minusMonths(it.toLong()) }
            val months = periods.mapNotNull(byMonth::get)
            val rate = if (months.size == count) calculateSavingsRate(
                income = months.sumOf { it.income },
                expenses = months.sumOf { essentialOutgoings(it).add(it.discretionaryExpenses) },
            ).savingsRatePercentage else null
            add(metric("rolling_savings_$count", "$count-month savings rate", rate,
                "Total surplus divided by total income across $count consecutive complete, reconciled months.",
                sources = periods))
        }
        add(metric("budget_usage", "Share of budget used", recent?.let { month ->
            month.budgetSpent?.let { spending -> month.budgetLimit?.let { ratioPercent(spending, it) } }
        }, "Budgeted spending divided by the budget limit."))
        add(metric("on_time_obligations", "On-time payments", recent?.let {
            ratioPercent(it.obligationsPaidOnTime.toBigDecimal(), it.obligationsDue.toBigDecimal())
        }, "Obligations paid on time divided by obligations due."))
        val netWorthChange = recent?.netWorth?.let { amount -> earlier?.netWorth?.let(amount::subtract) }
        add(metric("net_worth_change", "Monthly net worth change", netWorthChange,
            "Change between comparable month-end values. Contributions and market changes are included.",
            unit = FinancialMetricUnit.CURRENCY, pillar = FinancialPillar.WEALTH,
            sources = listOf(last.minusMonths(1), last)))
        add(metric("investment_contributions", "Monthly investment contributions", recent?.investmentContributions,
            "Recorded contributions exclude market appreciation.", unit = FinancialMetricUnit.CURRENCY,
            pillar = FinancialPillar.WEALTH, prior = earlier?.investmentContributions))
    }
}
