package com.ivy.domain.usecase.financialhealth

import com.ivy.domain.usecase.cashflow.CashflowForecast
import com.ivy.domain.usecase.goal.GoalFundingStatus
import com.ivy.domain.usecase.savings.calculateSavingsRate
import java.math.BigDecimal
import java.time.YearMonth

/** Derives a report from supplied snapshots in one reporting currency. No wallet records are modified. */
fun calculateFinancialHealthReport(
    input: FinancialHealthInput,
    forecast: CashflowForecast? = null,
    validatedMetricIds: Set<String> = emptySet(),
    netWorth: BigDecimal? = null,
): FinancialHealthReport {
    val quality = input.dataQuality
    val currentMonth = YearMonth.from(input.asOfDate)
    val month = input.months.singleOrNull { it.month == currentMonth.minusMonths(1) }
        ?.takeIf { it.complete && it.reconciled }
    val currentForecast = forecast?.takeIf { it.openingDate == input.asOfDate }
    val missingFx = quality.missingFxCurrencies.isNotEmpty() ||
        input.accounts.any { it.includedInBalance && it.currency != input.currency }
    val reasons = buildList {
        if (missingFx) add("Some balances are not available in the reporting currency.")
        if (quality.staleFxCurrencies.isNotEmpty()) add("Some exchange rates are stale.")
        if (month == null) add("The latest month is missing, incomplete or unreconciled.")
        if (quality.uncategorizedTransactions > 0) add("Some transactions need classification.")
        if (quality.missingLiabilityRecords || !input.debtRecordsConfirmed) add("Confirm which debts are outstanding.")
        if (quality.incompleteDebtContracts > 0) add("Some debt contracts are incomplete.")
        if (forecast != null && currentForecast == null) add("The cash-flow forecast is out of date.")
        addAll(currentForecast?.disclosures.orEmpty())
        quality.importedSnapshotAgeDays?.takeIf { it > 0 }?.let { add("Imported snapshot age: $it days.") }
    }
    val confidence = when {
        missingFx || month == null -> MetricConfidence(ConfidenceLevel.LOW, 0, reasons)
        reasons.isNotEmpty() -> MetricConfidence(ConfidenceLevel.MEDIUM, 50, reasons)
        else -> MetricConfidence(ConfidenceLevel.HIGH, 100, reasons)
    }
    val protection = assessFinancialProtection(
        input.protectionRecords, listOfNotNull(input.creditProfile), input.wellBeingCheckIns, input.asOfDate,
    )
    val initialShortfall = listOfNotNull(currentForecast?.firstShortfall, currentForecast?.accountShortfalls?.firstOrNull())
        .minByOrNull { it.date }
    val emergency = calculateEmergencyPlanner(input)
    val cashflow = month?.let {
        calculateSavingsRate(it.income, essentialOutgoings(it).add(it.discretionaryExpenses))
    }
    val activeDebts = input.debts.filter { it.outstandingPrincipal.signum() > 0 }
    val debtKnown = input.debtRecordsConfirmed && !quality.missingLiabilityRecords && !missingFx
    val payments = activeDebts.takeIf { debtKnown && it.all { debt -> debt.contractualDataComplete } }
        ?.sumOf { it.requiredMonthlyPayment }
    val goals = input.goals.filter { it.active }.map {
        evaluateGoalAffordability(it, input.asOfDate, cashflow?.savingsAmount?.max(BigDecimal.ZERO))
    }
    val required = goals.map { it.requiredMonthlyContribution }
    val goalNeed = required.filterNotNull().sumOf { it }
        .takeIf { input.goalRecordsConfirmed && !missingFx && required.none { it == null } }
    val goalCapacity = cashflow?.savingsAmount?.max(BigDecimal.ZERO)
    val goalGap = goalCapacity?.let { capacity -> goalNeed?.subtract(capacity)?.max(BigDecimal.ZERO) }
    val cashSources = listOfNotNull(month?.month?.toString())
    val debtSources = activeDebts.map { it.id }

    fun metric(
        id: String,
        pillar: FinancialPillar,
        title: String,
        value: BigDecimal?,
        explanation: String,
        unit: FinancialMetricUnit = FinancialMetricUnit.CURRENCY,
        target: BigDecimal? = null,
        status: FinancialMetricStatus? = null,
        sources: List<String> = emptyList(),
        period: String = "As of ${input.asOfDate}",
    ): FinancialMetric {
        // Descriptive metrics (savings rate, debt total, ratios) have no universal good/bad
        // threshold, so a present value is descriptive rather than "insufficient data".
        val resolvedStatus = status ?: if (value != null) {
            FinancialMetricStatus.NOT_APPLICABLE
        } else {
            FinancialMetricStatus.INSUFFICIENT_DATA
        }
        return FinancialMetric(
            id, pillar, title, value, unit, input.currency.takeIf { unit == FinancialMetricUnit.CURRENCY },
            period, sources, explanation, targetValue = target,
            status = if (value != null || resolvedStatus == FinancialMetricStatus.NOT_APPLICABLE) resolvedStatus
                else FinancialMetricStatus.INSUFFICIENT_DATA,
            confidence = confidence,
        )
    }

    val zero = BigDecimal.ZERO
    val metrics = listOf(
        metric("cash_flow", FinancialPillar.CASH_FLOW, "Monthly cash flow",
            cashflow?.savingsAmount, "Take-home income less essential, discretionary and contractual outgoings.",
            target = zero, status = when {
                cashflow == null -> FinancialMetricStatus.INSUFFICIENT_DATA
                cashflow.savingsAmount < zero -> FinancialMetricStatus.AT_RISK
                cashflow.savingsAmount.signum() == 0 -> FinancialMetricStatus.NEEDS_ATTENTION
                else -> FinancialMetricStatus.HEALTHY
            }, sources = cashSources, period = month?.month?.toString() ?: "Latest full month"),
        metric("savings_rate", FinancialPillar.CASH_FLOW, "Savings rate",
            cashflow?.savingsRatePercentage, "Monthly surplus divided by positive take-home income.",
            unit = FinancialMetricUnit.PERCENT, sources = cashSources),
        metric("liquidity_shortfall", FinancialPillar.RESILIENCE, "Projected shortfall",
            initialShortfall?.amount ?: zero.takeIf { currentForecast?.isIncomplete == false },
            initialShortfall?.let {
                "Projected on ${it.date}." + (it.accountId?.let { id -> " Affected account: $id." } ?: "")
            } ?: "Shows the earliest overall or account-specific cash shortage in the supplied forecast.",
            target = zero, status = if (initialShortfall != null) FinancialMetricStatus.AT_RISK
            else FinancialMetricStatus.HEALTHY, sources = listOfNotNull(initialShortfall?.accountId)),
        metric("emergency_coverage", FinancialPillar.RESILIENCE, "Emergency coverage",
            emergency.currentCoverageMonths.takeIf { input.accounts.isNotEmpty() && !missingFx },
            emergency.explanation, FinancialMetricUnit.MONTHS,
            target = emergency.selectedTargetMonths.toBigDecimal(),
            status = when {
                emergency.currentCoverageMonths == null -> FinancialMetricStatus.INSUFFICIENT_DATA
                emergency.currentCoverageMonths < BigDecimal.ONE -> FinancialMetricStatus.AT_RISK
                emergency.currentCoverageMonths < emergency.selectedTargetMonths.toBigDecimal() ->
                    FinancialMetricStatus.NEEDS_ATTENTION
                else -> FinancialMetricStatus.HEALTHY
            }),
        metric("debt_total", FinancialPillar.DEBT, "Outstanding debt",
            input.totalDebt.takeIf { debtKnown }, "Outstanding principal of confirmed debts.",
            sources = debtSources),
        metric("debt_to_income", FinancialPillar.DEBT, "Debt-to-income ratio",
            payments?.let { ratioPercent(it, month?.grossIncome ?: zero) },
            "Contractual monthly debt payments divided by gross monthly income.",
            unit = FinancialMetricUnit.PERCENT, sources = debtSources + cashSources),
        metric("debt_affordability", FinancialPillar.DEBT, "Debt repayment burden",
            payments?.let { ratioPercent(it, month?.income ?: zero) },
            "Contractual monthly debt payments divided by take-home income.",
            unit = FinancialMetricUnit.PERCENT, sources = debtSources + cashSources),
        metric("investable_assets", FinancialPillar.WEALTH, "Investable assets",
            input.investableAssets.takeIf {
                input.accounts.isNotEmpty() && !missingFx && input.accounts.any { account -> account.investable }
            },
            "Accessible investable balances excluding emergency reserves."),
        metric("goal_funding_gap", FinancialPillar.GOALS, "Monthly goal funding gap", goalGap,
            "Combined required contributions less available monthly surplus.",
            target = zero, status = when {
                goals.isEmpty() && input.goalRecordsConfirmed && !missingFx -> FinancialMetricStatus.NOT_APPLICABLE
                goalGap != null && goalGap > zero -> FinancialMetricStatus.NEEDS_ATTENTION
                goals.any { it.status == GoalFundingStatus.OVERDUE } -> FinancialMetricStatus.NEEDS_ATTENTION
                else -> FinancialMetricStatus.HEALTHY
            }, sources = goals.map { it.goalId }),
        metric("protection_review", FinancialPillar.PROTECTION, "Coverage to review",
            protection.recordsToReview.size.toBigDecimal().takeIf { input.protectionRecords.isNotEmpty() },
            "Counts expired policies and policies you marked for review. Unknown coverage is not scored.",
            unit = FinancialMetricUnit.COUNT,
            status = when {
                protection.recordsToReview.isNotEmpty() -> FinancialMetricStatus.NEEDS_ATTENTION
                protection.byType.values.all { it == ProtectionAdequacy.NOT_APPLICABLE } ->
                    FinancialMetricStatus.NOT_APPLICABLE
                else -> FinancialMetricStatus.INSUFFICIENT_DATA
            }, sources = protection.recordsToReview.map { it.id }),
    ) + calculateHealthHistory(input, confidence)
    val priorities = financialPriorities(input, metrics, emergency, goalCapacity, goalNeed)
    val index = calculateFinancialHealthIndex(metrics, input.preferences.hideHealthIndex, validatedMetricIds)
    return FinancialHealthReport(
        input.asOfDate, input.currency, metrics = metrics,
        pillars = FinancialPillar.entries.map { pillar ->
            val indicators = metrics.filter { it.pillar == pillar }
            val statuses = indicators.map { it.status }
            val status = listOf(FinancialMetricStatus.AT_RISK, FinancialMetricStatus.NEEDS_ATTENTION,
                FinancialMetricStatus.INSUFFICIENT_DATA, FinancialMetricStatus.HEALTHY)
                .firstOrNull { it in statuses } ?: FinancialMetricStatus.NOT_APPLICABLE
            FinancialPillarSummary(pillar, index.pillarScores[pillar], status, indicators.map { it.id })
        },
        index = index,
        priorities = priorities,
        strengths = metrics.filter { it.status == FinancialMetricStatus.HEALTHY }.map { it.title },
        vulnerabilities = metrics.filter { it.status == FinancialMetricStatus.AT_RISK }.map {
            "${it.title}: ${it.explanation}"
        },
        confidence = confidence,
        wealthScore = calculateWealthScore(input, netWorth),
    )
}
