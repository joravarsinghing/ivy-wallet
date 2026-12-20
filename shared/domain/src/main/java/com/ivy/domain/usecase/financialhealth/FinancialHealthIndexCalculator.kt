package com.ivy.domain.usecase.financialhealth

import java.math.BigDecimal
import java.math.RoundingMode

/** Provisional mapping for validated, comparable indicators only. */
fun calculateFinancialHealthIndex(
    metrics: List<FinancialMetric>,
    hidden: Boolean,
    validatedMetricIds: Set<String> = emptySet(),
): FinancialHealthIndex {
    val eligible = metrics.filter { it.id in validatedMetricIds }
    val pillars = FinancialPillar.entries.associateWith { pillar ->
        val applicable = eligible.filter {
            it.pillar == pillar && it.status != FinancialMetricStatus.NOT_APPLICABLE
        }
        val points = applicable.map { metric ->
            when {
                metric.value == null || metric.confidence.level == ConfidenceLevel.LOW -> null
                metric.status == FinancialMetricStatus.HEALTHY -> 100
                metric.status == FinancialMetricStatus.NEEDS_ATTENTION -> 50
                metric.status == FinancialMetricStatus.AT_RISK -> 0
                else -> null
            }
        }
        if (hidden || points.isEmpty() || points.any { it == null }) null
        else points.filterNotNull().sum().toBigDecimal()
            .divide(points.size.toBigDecimal(), 0, RoundingMode.HALF_UP).toInt()
    }
    val missing = pillars.filterValues { it == null }.keys.joinToString { it.label }
    val reason = when {
        hidden -> "You chose to hide the Jvy Health Index."
        validatedMetricIds.isEmpty() -> "The indicators are still being validated."
        !eligible.map { it.id }.containsAll(validatedMetricIds) -> "A required indicator is unavailable."
        missing.isNotEmpty() -> "More information is needed for: $missing."
        else -> null
    }
    return FinancialHealthIndex(
        score = if (reason != null) null else pillars.entries
            .sumOf { (pillar, score) -> pillar.indexWeightPercent * requireNotNull(score) }
            .toBigDecimal().divide(BigDecimal("100"), 0, RoundingMode.HALF_UP).toInt(),
        withheldReason = reason,
        pillarScores = pillars,
        explanation = "Illustrative Jvy assessment, not a credit score. Validated indicators score " +
            "100 for healthy, 50 for needs attention and 0 for at risk. Each pillar averages its " +
            "applicable indicators; the overall score uses the published weights without redistribution.",
    )
}
