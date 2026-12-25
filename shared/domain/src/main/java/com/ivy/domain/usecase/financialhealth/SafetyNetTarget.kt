package com.ivy.domain.usecase.financialhealth

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * A live safety-net target derived from recorded essential spending. It is presentation data,
 * not a stored goal or reservation. Creating or updating a goal remains an explicit user action.
 */
data class SafetyNetTarget(
    val currency: String,
    val monthlyEssentialBaseline: BigDecimal?,
    val monthsUsed: Int,
    val usedConfirmedOverride: Boolean,
    val targetMonths: Int,
    val targetAmount: BigDecimal?,
    val reservedAmount: BigDecimal,
    val remainingAmount: BigDecimal?,
    val coverageMonths: BigDecimal?,
    val progressFraction: Float?,
    val hasFinalizedBaseline: Boolean,
    val explanation: String,
    val usedAllSpendingFallback: Boolean = false,
    val includesCurrentMonth: Boolean = false,
    val tentative: Boolean = false,
) {
    val hasTarget: Boolean get() = targetAmount != null && targetAmount.signum() > 0
}

/**
 * Combines a finalized essential-spending baseline with the chosen coverage target and actual
 * emergency reservations. A missing baseline never becomes zero and never creates a target.
 */
fun calculateSafetyNetTarget(
    baseline: EmergencyBaselineResult,
    currency: String,
    targetMonths: Int = 6,
    reservedAmount: BigDecimal = BigDecimal.ZERO,
): SafetyNetTarget {
    require(targetMonths in 1..24) { "Safety-net target months must be between 1 and 24" }
    val normalizedCurrency = currency.uppercase()
    val reserved = reservedAmount.takeIf { it.signum() > 0 } ?: BigDecimal.ZERO
    val monthly = baseline.monthlyBaseline?.takeIf { it.signum() > 0 }
    if (monthly == null) {
        return SafetyNetTarget(
            currency = normalizedCurrency,
            monthlyEssentialBaseline = null,
            monthsUsed = baseline.monthsUsed,
            usedConfirmedOverride = baseline.usedConfirmedOverride,
            targetMonths = targetMonths,
            targetAmount = null,
            reservedAmount = reserved,
            remainingAmount = null,
            coverageMonths = null,
            progressFraction = null,
            hasFinalizedBaseline = false,
            explanation = baseline.explanation,
            usedAllSpendingFallback = baseline.usedAllSpendingFallback,
            includesCurrentMonth = baseline.includesCurrentMonth,
            tentative = baseline.tentative,
        )
    }
    val target = monthly.multiply(BigDecimal.valueOf(targetMonths.toLong()))
        .setScale(2, RoundingMode.HALF_UP)
    val remaining = target.subtract(reserved).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
    val coverage = reserved.divide(monthly, 2, RoundingMode.HALF_UP)
    val progress = reserved.divide(target, 6, RoundingMode.HALF_UP)
        .toFloat().coerceIn(0f, 1f)
    return SafetyNetTarget(
        currency = normalizedCurrency,
        monthlyEssentialBaseline = monthly.setScale(2, RoundingMode.HALF_UP),
        monthsUsed = baseline.monthsUsed,
        usedConfirmedOverride = baseline.usedConfirmedOverride,
        targetMonths = targetMonths,
        targetAmount = target,
        reservedAmount = reserved.setScale(2, RoundingMode.HALF_UP),
        remainingAmount = remaining,
        coverageMonths = coverage,
        progressFraction = progress,
        hasFinalizedBaseline = true,
        explanation = baseline.explanation,
        usedAllSpendingFallback = baseline.usedAllSpendingFallback,
        includesCurrentMonth = baseline.includesCurrentMonth,
        tentative = baseline.tentative,
    )
}
