package com.ivy.domain.usecase.financialhealth

import java.math.BigDecimal

internal fun financialPriorities(
    input: FinancialHealthInput,
    metrics: List<FinancialMetric>,
    emergency: EmergencyPlannerResult,
    monthlyCapacity: BigDecimal?,
    requiredGoalFunding: BigDecimal?,
): List<PriorityRecommendation> = buildList {
    val zero = BigDecimal.ZERO
    val byId = metrics.associateBy { it.id }
    val forecast = byId.getValue("liquidity_shortfall")
    val cashflow = byId.getValue("cash_flow").value
    val cashflowGap = cashflow?.negate()?.max(zero)
    when {
        forecast.status == FinancialMetricStatus.AT_RISK -> add(PriorityRecommendation(
            1, "shortfall", "Plan for a projected cash shortfall", forecast.explanation,
            "A payment may be due before its funding is available.", forecast.value, zero, forecast.value,
            "Review projected payments and the account that will fund them.", "money_coming_up",
        ))
        cashflowGap != null && cashflowGap > zero -> add(PriorityRecommendation(
            1, "cash_flow", "Review the monthly cash deficit", "Outgoings exceeded take-home income.",
            "A continuing deficit can reduce your reserves.", cashflow, zero, cashflowGap,
            "Review which expenses can be shifted or reduced.", "reports",
        ))
    }
    if (input.overdueEssentialAmount > zero) add(PriorityRecommendation(
        2, "overdue", "Review overdue essential payments", "Essential payments are overdue.",
        "Overdue payments may incur charges or interrupt essential services.",
        input.overdueEssentialAmount, zero, input.overdueEssentialAmount,
        "Check the due dates and contact the provider if you need more time.", "money_coming_up",
    ))

    val emergencyCoverage = byId.getValue("emergency_coverage").value
    val emergencyGap = emergency.gap
    if (emergencyCoverage != null && emergencyGap != null && emergencyGap > zero) add(PriorityRecommendation(
        3, "emergency_fund", "Build emergency reserves", emergency.explanation,
        "Eligible reserves can cover essential outgoings if income is interrupted.",
        emergency.currentReserves, emergency.selectedTarget, emergencyGap,
        "Review your coverage target and choose a contribution you can maintain.", "emergency_fund",
    ))

    // Educational screening threshold, not a lending or affordability limit.
    val debtReviewRate = BigDecimal("20")
    val expensiveDebt = input.debts.filter {
        it.outstandingPrincipal > zero && it.annualRatePercent?.let { rate -> rate >= debtReviewRate } == true
    }.maxByOrNull { it.annualRatePercent ?: zero }
    if (expensiveDebt != null) add(PriorityRecommendation(
        4, "costly_debt", "Review interest costs", "A recorded annual rate meets the 20% review threshold.",
        "High interest can leave less of each payment for principal.",
        expensiveDebt.annualRatePercent, null, null,
        "Check the contract and compare repayment options before changing your payments.", "loans",
    ))

    val goalGap = byId.getValue("goal_funding_gap").value
    if (goalGap != null && goalGap > zero) add(PriorityRecommendation(
        5, "goal_funding", "Review competing goal contributions",
        "Your goals require more each month than the available surplus.",
        "Trying to fund every goal at once can leave essential spending uncovered.",
        monthlyCapacity, requiredGoalFunding, goalGap,
        "Review goal deadlines and decide which goals to fund first.", "goals",
    ))

    // Only suggest exploration when the forecast, reserves, debts and goal commitments are known.
    if (isEmpty() && forecast.status == FinancialMetricStatus.HEALTHY && emergencyCoverage != null &&
        emergencyGap?.signum() == 0 && byId.getValue("debt_total").value != null && input.debts.isEmpty() &&
        monthlyCapacity != null && requiredGoalFunding != null
    ) {
        val residual = monthlyCapacity.subtract(requiredGoalFunding.max(input.preferences.monthlyGoalContribution))
        if (residual > zero) add(PriorityRecommendation(
            6, "investment_capacity", "Explore long-term investment contributions",
            "Your recorded monthly surplus exceeds current goal commitments.",
            "Long-term contributions may help fund future goals, while preserving room for other needs.",
            residual, null, null, "Compare illustrative contributions and keep a margin for uncertainty.", "financial_guide",
        ))
    }

    val protection = byId.getValue("protection_review")
    if (protection.status == FinancialMetricStatus.NEEDS_ATTENTION) add(PriorityRecommendation(
        7, "protection", "Review your financial protection", "Some recorded policies are expired or marked for review.",
        "Coverage that no longer meets your needs can leave unexpected costs.",
        protection.value, zero, protection.value, "Check expiry dates and confirm whether coverage is adequate.",
        "financial_health",
    ))
}
