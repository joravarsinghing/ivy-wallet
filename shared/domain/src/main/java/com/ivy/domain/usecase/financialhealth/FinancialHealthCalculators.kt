package com.ivy.domain.usecase.financialhealth

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import com.ivy.domain.usecase.goal.GoalFundingStatus

private val ZERO = BigDecimal.ZERO
private val HUNDRED = BigDecimal("100")
private val MC = MathContext.DECIMAL128

internal fun ratioPercent(numerator: BigDecimal, denominator: BigDecimal): BigDecimal? {
    if (denominator.signum() <= 0) return null
    return numerator.multiply(HUNDRED).divide(denominator, 2, RoundingMode.HALF_UP)
}

internal fun ratio(numerator: BigDecimal, denominator: BigDecimal, scale: Int = 4): BigDecimal? {
    if (denominator.signum() <= 0) return null
    return numerator.divide(denominator, scale, RoundingMode.HALF_UP)
}

private fun isEligibleRecordedMonth(month: MonthlyFinancialSnapshot): Boolean =
    month.complete && totalOutgoings(month).signum() > 0

/**
 * Automatic essential-cost baseline. Uses up to six recent complete months with recorded
 * spending (more when income is irregular). Fewer than three months and the current month to
 * date still produce a clearly tentative estimate, so new users are not blocked. Essential
 * categories refine the baseline; without essential spending recorded it falls back to all
 * spending instead of withholding the target.
 */
fun calculateEmergencyBaseline(input: FinancialHealthInput): EmergencyBaselineResult {
    val override = input.preferences.baselineOverride
    if (input.preferences.baselineConfirmed && override != null && override.signum() > 0) {
        return EmergencyBaselineResult(
            monthlyBaseline = override,
            monthsUsed = 0,
            usedConfirmedOverride = true,
            explanation = "Using your confirmed monthly essential baseline of $override ${input.currency}.",
        )
    }
    val currentMonth = YearMonth.from(input.asOfDate)
    val complete = input.months.filter(::isEligibleRecordedMonth)
        .filter { it.month < currentMonth }
        .groupBy { it.month }.values.mapNotNull { it.singleOrNull() }
        .sortedBy { it.month }
    val current = input.currentMonth
        ?.takeIf { it.month == currentMonth && totalOutgoings(it).signum() > 0 }
    val usingCurrent = complete.isEmpty() && current != null
    val candidates = if (usingCurrent) listOfNotNull(current) else complete
    if (candidates.isEmpty()) {
        return EmergencyBaselineResult(
            monthlyBaseline = null,
            monthsUsed = 0,
            usedConfirmedOverride = false,
            explanation = "Record expenses in your wallet to estimate a monthly safety-net baseline.",
        )
    }
    val recent = candidates.takeLast(6)
    val incomes = recent.map { it.income }
    val avgIncome = incomes.fold(ZERO, BigDecimal::add)
        .divide(BigDecimal.valueOf(incomes.size.toLong()), 6, RoundingMode.HALF_UP)
    val irregular = recent.size > 1 && avgIncome.signum() > 0 && incomes.any {
        it.subtract(avgIncome).abs().multiply(HUNDRED).divide(avgIncome, 2, RoundingMode.HALF_UP) > BigDecimal("25")
    }
    val window = if (irregular) candidates.takeLast(12) else recent
    val essentialValues = window.map { it to essentialOutgoings(it) }
    val anyEssential = essentialValues.any { (_, amount) -> amount.signum() > 0 }
    val values = if (anyEssential) {
        essentialValues.map { (month, essential) ->
            if (essential.signum() > 0) essential else totalOutgoings(month)
        }
    } else window.map(::totalOutgoings)
    val anyFallback = essentialValues.any { (_, amount) -> amount.signum() <= 0 }
    val average = values.fold(ZERO, BigDecimal::add)
        .divide(BigDecimal.valueOf(values.size.toLong()), 2, RoundingMode.HALF_UP)
    val tentative = usingCurrent || window.size < 3
    val source = when {
        !anyEssential -> "all spending"
        anyFallback -> "essential spending, using all spending where essentials were not recorded"
        else -> "essential spending"
    }
    val basis = when {
        usingCurrent -> "Tentative estimate from this month’s $source so far."
        window.size == 1 -> "Tentative estimate from 1 recorded month of $source."
        window.size < 3 -> "Tentative average of ${window.size} recorded months of $source."
        irregular -> "Average of ${window.size} recorded months of $source (extended for irregular income)."
        else -> "Average of ${window.size} recorded months of $source."
    }
    return EmergencyBaselineResult(
        monthlyBaseline = average,
        monthsUsed = window.size,
        usedConfirmedOverride = false,
        explanation = basis,
        usedAllSpendingFallback = !anyEssential,
        includesCurrentMonth = usingCurrent,
        tentative = tentative,
    )
}

internal fun essentialOutgoings(month: MonthlyFinancialSnapshot): BigDecimal =
    month.essentialExpenses.add(month.fixedObligations).add(month.debtPayments)

fun calculateEmergencyPlanner(
    input: FinancialHealthInput,
    baseline: EmergencyBaselineResult = calculateEmergencyBaseline(input),
    selectedTargetMonths: Int = input.preferences.emergencyMonthsTarget,
    plannedMonthlyContribution: BigDecimal = input.preferences.monthlyEmergencyContribution,
): EmergencyPlannerResult {
    require(selectedTargetMonths >= 1) { "Emergency target months must be positive" }
    require(plannedMonthlyContribution.signum() >= 0) { "Planned contribution cannot be negative" }
    val reserves = input.emergencyReserves.max(ZERO)
    val monthly = baseline.monthlyBaseline
    if (monthly == null || monthly.signum() <= 0) {
        return EmergencyPlannerResult(
            currentReserves = reserves,
            currentCoverageMonths = null,
            firstMilestoneAmount = ZERO,
            firstMilestoneMet = false,
            suggestedLow = null,
            suggestedHigh = null,
            selectedTargetMonths = selectedTargetMonths,
            selectedTarget = null,
            gap = null,
            plannedMonthlyContribution = plannedMonthlyContribution,
            estimatedMonthsToTarget = null,
            explanation = "Add at least 3 complete, reconciled months or confirm a monthly essential baseline before setting a target.",
        )
    }
    val coverage = ratio(reserves, monthly)
    val first = monthly
    val low = monthly.multiply(BigDecimal("3"))
    val high = monthly.multiply(BigDecimal("6"))
    val target = monthly.multiply(BigDecimal.valueOf(selectedTargetMonths.toLong()))
    val gap = target.subtract(reserves).max(ZERO)
    val months = when {
        gap.signum() == 0 -> ZERO
        plannedMonthlyContribution.signum() > 0 -> gap.divide(plannedMonthlyContribution, 2, RoundingMode.CEILING)
        else -> null
    }
    return EmergencyPlannerResult(
        currentReserves = reserves,
        currentCoverageMonths = coverage,
        firstMilestoneAmount = first,
        firstMilestoneMet = reserves >= first,
        suggestedLow = low,
        suggestedHigh = high,
        selectedTargetMonths = selectedTargetMonths,
        selectedTarget = target,
        gap = gap,
        plannedMonthlyContribution = plannedMonthlyContribution,
        estimatedMonthsToTarget = months,
        explanation = when {
            gap.signum() == 0 -> "Your emergency reserves already cover the selected $selectedTargetMonths-month target."
            plannedMonthlyContribution.signum() > 0 ->
                "At $plannedMonthlyContribution ${input.currency} per month, the remaining $gap gap takes about $months months without interest."
            else -> "Enter a monthly contribution to estimate when the $gap gap could be filled."
        },
    )
}

private fun BigDecimal.isPositive() = signum() > 0

/** Exact monthly effective rate derived from an annual effective percentage. */
fun effectiveMonthlyRate(annualReturnPercent: BigDecimal): BigDecimal {
    require(annualReturnPercent > BigDecimal("-100")) { "Annual return must be greater than -100%" }
    val base = BigDecimal.ONE.add(annualReturnPercent.divide(HUNDRED, MC))
    if (base.compareTo(BigDecimal.ONE) == 0) return ZERO
    val seed = Math.pow(base.toDouble(), 1.0 / 12.0).minus(1.0)
    var x = BigDecimal.valueOf(seed)
    repeat(24) {
        val onePlus = BigDecimal.ONE.add(x)
        if (onePlus.signum() <= 0) return@repeat
        val pow11 = onePlus.pow(11, MC)
        val f = pow11.multiply(onePlus, MC).subtract(base, MC)
        val derivative = pow11.multiply(BigDecimal.valueOf(12), MC)
        if (derivative.signum() == 0) return@repeat
        val next = x.subtract(f.divide(derivative, MC), MC)
        if (next.subtract(x).abs() <= BigDecimal("1E-28")) return next
        x = next
    }
    return x
}

data class InvestmentGrowthRequest(
    val initialInvestment: BigDecimal,
    val monthlyContribution: BigDecimal,
    val months: Int,
    val annualReturnPercent: BigDecimal,
    val inflationPercent: BigDecimal = ZERO,
    val annualFeeAndTaxDragPercent: BigDecimal = ZERO,
) {
    init {
        require(initialInvestment.signum() >= 0) { "Initial investment cannot be negative" }
        require(monthlyContribution.signum() >= 0) { "Monthly contribution cannot be negative" }
        require(months >= 0) { "Duration cannot be negative" }
        require(annualReturnPercent > BigDecimal("-100")) { "Annual return must be greater than -100%" }
        require(inflationPercent > BigDecimal("-100")) { "Inflation must be greater than -100%" }
        require(annualFeeAndTaxDragPercent >= ZERO) { "Fee and tax drag cannot be negative" }
    }
}

data class InvestmentGrowthPoint(
    val month: Int,
    val cumulativeContributions: BigDecimal,
    val projectedValue: BigDecimal,
)

data class InvestmentScenario(
    val label: String,
    val annualReturnPercent: BigDecimal,
    val projectedValue: BigDecimal,
    val realValue: BigDecimal,
)

data class InvestmentGrowthResult(
    val request: InvestmentGrowthRequest,
    val netAnnualReturnPercent: BigDecimal,
    val effectiveMonthlyRate: BigDecimal,
    val projectedValue: BigDecimal,
    val totalContributions: BigDecimal,
    val illustrativeGrowth: BigDecimal,
    val inflationAdjustedValue: BigDecimal,
    val requiredMonthlyContributionForTarget: BigDecimal? = null,
    val requiredStartingCapitalForTarget: BigDecimal? = null,
    val points: List<InvestmentGrowthPoint>,
    val scenarios: List<InvestmentScenario>,
    val assumptions: String,
)

object InvestmentGrowthCalculator {
    fun calculate(
        request: InvestmentGrowthRequest,
        targetFutureValue: BigDecimal? = null,
        scenarioRatesPercent: List<Pair<String, BigDecimal>>? = null,
    ): InvestmentGrowthResult {
        val netAnnual = request.annualReturnPercent.subtract(request.annualFeeAndTaxDragPercent)
        require(netAnnual > BigDecimal("-100")) { "Fees and taxes cannot reduce net return below -100%" }
        val monthly = effectiveMonthlyRate(netAnnual)
        val factor = compoundingFactor(monthly, request.months)
        val annuity = annuityFactor(monthly, request.months)
        val future = request.initialInvestment.multiply(factor, MC)
            .add(request.monthlyContribution.multiply(annuity, MC), MC)
            .setScale(2, RoundingMode.HALF_UP)
        val contributions = request.initialInvestment.add(
            request.monthlyContribution.multiply(BigDecimal.valueOf(request.months.toLong()))
        )
        val inflationFactor = compoundingFactor(effectiveMonthlyRate(request.inflationPercent), request.months)
        val real = if (inflationFactor.signum() > 0) future.divide(inflationFactor, 2, RoundingMode.HALF_UP)
        else null
        val requiredContribution = targetFutureValue?.takeIf { request.months > 0 }?.let {
            requiredMonthlyContribution(it, request.initialInvestment, request.months, monthly)
        }
        val requiredStarting = targetFutureValue?.let {
            requiredStartingCapital(it, request.monthlyContribution, request.months, monthly)
        }
        val points = (0..request.months).map { month ->
            val f = compoundingFactor(monthly, month)
            val a = annuityFactor(monthly, month)
            InvestmentGrowthPoint(
                month = month,
                cumulativeContributions = request.initialInvestment.add(
                    request.monthlyContribution.multiply(BigDecimal.valueOf(month.toLong()))
                ),
                projectedValue = request.initialInvestment.multiply(f, MC)
                    .add(request.monthlyContribution.multiply(a, MC), MC)
                    .setScale(2, RoundingMode.HALF_UP),
            )
        }
        val rates = scenarioRatesPercent ?: listOf(
            "Lower return" to maxOf(BigDecimal("-99.99").min(netAnnual), netAnnual.subtract(BigDecimal("3"))),
            "Base assumption" to netAnnual,
            "Higher return" to netAnnual.add(BigDecimal("3")),
        )
        val scenarios = rates.map { (label, rate) ->
            val m = effectiveMonthlyRate(rate)
            val value = request.initialInvestment.multiply(compoundingFactor(m, request.months), MC)
                .add(request.monthlyContribution.multiply(annuityFactor(m, request.months), MC), MC)
                .setScale(2, RoundingMode.HALF_UP)
            val inf = compoundingFactor(effectiveMonthlyRate(request.inflationPercent), request.months)
            InvestmentScenario(label, rate, value,
                if (inf.signum() > 0) value.divide(inf, 2, RoundingMode.HALF_UP) else ZERO)
        }
        return InvestmentGrowthResult(
            request = request,
            netAnnualReturnPercent = netAnnual,
            effectiveMonthlyRate = monthly,
            projectedValue = future,
            totalContributions = contributions.setScale(2, RoundingMode.HALF_UP),
            illustrativeGrowth = future.subtract(contributions).setScale(2, RoundingMode.HALF_UP),
            inflationAdjustedValue = real ?: ZERO,
            requiredMonthlyContributionForTarget = requiredContribution,
            requiredStartingCapitalForTarget = requiredStarting,
            points = points,
            scenarios = scenarios,
            assumptions = "Nominal end-of-month contributions. Monthly return m=(1+r)^(1/12)-1. Return scenarios are illustrative, not guarantees or statistical confidence intervals. Nominal return is reduced by the stated fee and tax drag, then inflation is shown separately.",
        )
    }

    fun projectedValue(initial: BigDecimal, monthly: BigDecimal, months: Int, annualReturnPercent: BigDecimal): BigDecimal {
        val m = effectiveMonthlyRate(annualReturnPercent)
        return initial.multiply(compoundingFactor(m, months), MC)
            .add(monthly.multiply(annuityFactor(m, months), MC), MC)
            .setScale(2, RoundingMode.HALF_UP)
    }

    fun requiredMonthlyContribution(
        targetFutureValue: BigDecimal,
        initialInvestment: BigDecimal,
        months: Int,
        monthlyRate: BigDecimal,
    ): BigDecimal {
        require(months > 0) { "Duration must be at least one month" }
        require(targetFutureValue.signum() >= 0) { "Target cannot be negative" }
        val factor = compoundingFactor(monthlyRate, months)
        val annuity = annuityFactor(monthlyRate, months)
        val remaining = targetFutureValue.subtract(initialInvestment.multiply(factor, MC), MC)
        if (remaining.signum() <= 0) return ZERO
        if (annuity.signum() == 0) return remaining.divide(BigDecimal.valueOf(months.toLong()), 2, RoundingMode.CEILING)
        return remaining.divide(annuity, 2, RoundingMode.CEILING).max(ZERO)
    }

    fun requiredStartingCapital(
        targetFutureValue: BigDecimal,
        monthlyContribution: BigDecimal,
        months: Int,
        monthlyRate: BigDecimal,
    ): BigDecimal {
        require(months >= 0) { "Duration cannot be negative" }
        val factor = compoundingFactor(monthlyRate, months)
        if (factor.signum() <= 0) return ZERO
        val contributions = monthlyContribution.multiply(annuityFactor(monthlyRate, months), MC)
        return targetFutureValue.subtract(contributions, MC).divide(factor, 2, RoundingMode.CEILING).max(ZERO)
    }

    private fun compoundingFactor(monthlyRate: BigDecimal, months: Int): BigDecimal =
        BigDecimal.ONE.add(monthlyRate).pow(months, MC)

    private fun annuityFactor(monthlyRate: BigDecimal, months: Int): BigDecimal {
        if (months == 0) return ZERO
        val factor = compoundingFactor(monthlyRate, months)
        if (monthlyRate.signum() == 0) return BigDecimal.valueOf(months.toLong())
        return factor.subtract(BigDecimal.ONE, MC).divide(monthlyRate, MC)
    }
}

data class FinancialIndependenceRequest(
    val monthlyEssentialExpenses: BigDecimal,
    val annualRetirementSpending: BigDecimal? = null,
    val reliableAnnualRetirementIncome: BigDecimal = ZERO,
    val withdrawalRatePercent: BigDecimal = BigDecimal("4"),
    val currentInvestableAssets: BigDecimal = ZERO,
    val monthlyContribution: BigDecimal = ZERO,
    val expectedAnnualReturnPercent: BigDecimal = BigDecimal("7"),
    val inflationPercent: BigDecimal = BigDecimal("2.5"),
    val horizonMonths: Int = 240,
)

data class FinancialIndependenceResult(
    val fiTarget: BigDecimal,
    val annualSpending: BigDecimal,
    val annualIncomeCovered: BigDecimal,
    val remainingAnnualNeed: BigDecimal,
    val currentInvestableAssets: BigDecimal,
    val progressPercent: BigDecimal?,
    val gap: BigDecimal,
    val requiredMonthlyContribution: BigDecimal?,
    val estimatedMonthsToTarget: Int?,
    val projectedValueAtHorizon: BigDecimal,
    val explanation: String,
)

object FinancialIndependenceCalculator {
    fun calculate(request: FinancialIndependenceRequest): FinancialIndependenceResult {
        require(request.monthlyEssentialExpenses.signum() >= 0) { "Essential expenses cannot be negative" }
        require(request.withdrawalRatePercent > ZERO) { "Withdrawal rate must be positive" }
        require(request.currentInvestableAssets.signum() >= 0) { "Investable assets cannot be negative" }
        require(request.monthlyContribution.signum() >= 0) { "Monthly contribution cannot be negative" }
        require(request.horizonMonths > 0) { "Horizon must be positive" }
        val annualSpending = request.annualRetirementSpending
            ?: request.monthlyEssentialExpenses.multiply(BigDecimal.valueOf(12))
        require(annualSpending.signum() >= 0 && request.reliableAnnualRetirementIncome.signum() >= 0) {
            "Retirement spending and income cannot be negative"
        }
        require(request.expectedAnnualReturnPercent > BigDecimal("-100") &&
            request.inflationPercent > BigDecimal("-100")) { "Return and inflation must be greater than -100%" }
        val realAnnualReturn = request.expectedAnnualReturnPercent.add(HUNDRED)
            .divide(request.inflationPercent.add(HUNDRED), MC).subtract(BigDecimal.ONE).multiply(HUNDRED)
        val remaining = annualSpending.subtract(request.reliableAnnualRetirementIncome).max(ZERO)
        val target = remaining.multiply(HUNDRED).divide(request.withdrawalRatePercent, 2, RoundingMode.CEILING)
        val gap = target.subtract(request.currentInvestableAssets).max(ZERO)
        val progress = if (target.signum() == 0) BigDecimal("100.00") else ratioPercent(request.currentInvestableAssets, target)
        val requiredMonthly = InvestmentGrowthCalculator.requiredMonthlyContribution(
            targetFutureValue = target,
            initialInvestment = request.currentInvestableAssets,
            months = request.horizonMonths,
            monthlyRate = effectiveMonthlyRate(realAnnualReturn),
        )
        val projected = InvestmentGrowthCalculator.projectedValue(
            request.currentInvestableAssets, request.monthlyContribution,
            request.horizonMonths, realAnnualReturn
        )
        val estimatedMonths = estimateMonths(request, target, realAnnualReturn)
        return FinancialIndependenceResult(
            fiTarget = target,
            annualSpending = annualSpending,
            annualIncomeCovered = request.reliableAnnualRetirementIncome,
            remainingAnnualNeed = remaining,
            currentInvestableAssets = request.currentInvestableAssets,
            progressPercent = progress,
            gap = gap,
            requiredMonthlyContribution = requiredMonthly,
            estimatedMonthsToTarget = estimatedMonths,
            projectedValueAtHorizon = projected,
            explanation = if (remaining.signum() == 0) {
                "Reliable retirement income already covers planned spending; no portfolio target is required under these assumptions."
            } else {
                "FI target = annual spending not covered by reliable income / withdrawal rate. " +
                    "Projections use inflation-adjusted returns and contributions in today's money. " +
                    "This is an illustrative target; longevity and return uncertainty remain."
            },
        )
    }

    private fun estimateMonths(
        request: FinancialIndependenceRequest,
        target: BigDecimal,
        realAnnualReturn: BigDecimal,
    ): Int? {
        if (request.currentInvestableAssets >= target) return 0
        if (request.monthlyContribution.signum() == 0 &&
            realAnnualReturn.signum() <= 0) return null
        var low = 0
        var high = 12 * 80
        fun value(months: Int): BigDecimal = InvestmentGrowthCalculator.projectedValue(
            request.currentInvestableAssets, request.monthlyContribution, months, realAnnualReturn
        )
        if (value(high) < target) return null
        while (low < high) {
            val mid = (low + high) / 2
            if (value(mid) >= target) high = mid else low = mid + 1
        }
        return low
    }
}

data class GoalAffordability(
    val goalId: String,
    val name: String,
    val targetAmount: BigDecimal,
    val reservedAmount: BigDecimal,
    val progressPercent: BigDecimal?,
    val remainingAmount: BigDecimal,
    val monthsRemaining: Long?,
    val requiredMonthlyContribution: BigDecimal?,
    val plannedMonthlyContribution: BigDecimal?,
    val status: GoalFundingStatus,
    val projectedCompletionMonth: YearMonth?,
)

fun evaluateGoalAffordability(
    goal: GoalSnapshot,
    asOfDate: java.time.LocalDate,
    monthlyCapacity: BigDecimal?,
): GoalAffordability {
    val target = goal.targetAmount.max(ZERO)
    val reserved = goal.reservedAmount.max(ZERO)
    val remaining = target.subtract(reserved).max(ZERO)
    val months = goal.deadline?.let { due ->
        if (due.isBefore(asOfDate)) 0L else ChronoUnit.MONTHS.between(
            YearMonth.from(asOfDate), YearMonth.from(due)
        ).coerceAtLeast(1L)
    }
    val required = when {
        remaining.signum() == 0 -> ZERO
        months == null -> null
        months == 0L -> remaining
        else -> remaining.divide(BigDecimal.valueOf(months), 2, RoundingMode.CEILING)
    }
    val planned = goal.plannedMonthlyContribution ?: goal.actualMonthlyContribution
    val status = when {
        remaining.signum() == 0 -> GoalFundingStatus.COMPLETE
        goal.deadline?.isBefore(asOfDate) == true -> GoalFundingStatus.OVERDUE
        required == null -> GoalFundingStatus.NO_DEADLINE
        planned != null && planned >= required &&
            (monthlyCapacity == null || planned <= monthlyCapacity) -> GoalFundingStatus.ON_TRACK
        else -> GoalFundingStatus.NEEDS_FUNDING
    }
    val completion = when {
        remaining.signum() == 0 -> YearMonth.from(asOfDate)
        planned != null && planned.signum() > 0 -> {
            val count = remaining.divide(planned, 0, RoundingMode.CEILING).toLong()
            YearMonth.from(asOfDate).plusMonths(count)
        }
        else -> null
    }
    return GoalAffordability(goal.id, goal.name, target, reserved,
        ratioPercent(reserved, target), remaining, months, required, planned, status, completion)
}
