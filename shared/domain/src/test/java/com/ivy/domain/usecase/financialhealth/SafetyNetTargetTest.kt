package com.ivy.domain.usecase.financialhealth

import io.kotest.matchers.shouldBe
import java.math.BigDecimal
import org.junit.Test

class SafetyNetTargetTest {
    private fun baseline(monthly: String? = "1000", months: Int = 4, override: Boolean = false) =
        EmergencyBaselineResult(
            monthlyBaseline = monthly?.let(::BigDecimal),
            monthsUsed = months,
            usedConfirmedOverride = override,
            explanation = "Baseline explanation",
        )

    @Test
    fun `target uses finalized essential baseline times selected coverage and actual reservations`() {
        val result = calculateSafetyNetTarget(
            baseline = baseline(),
            currency = "aed",
            targetMonths = 12,
            reservedAmount = BigDecimal("2500.00"),
        )

        result.currency shouldBe "AED"
        result.targetMonths shouldBe 12
        result.hasTarget shouldBe true
        result.targetAmount shouldBe BigDecimal("12000.00")
        result.remainingAmount shouldBe BigDecimal("9500.00")
        result.reservedAmount shouldBe BigDecimal("2500.00")
        result.coverageMonths shouldBe BigDecimal("2.50")
        result.progressFraction shouldBe 0.208333f
        result.monthsUsed shouldBe 4
    }

    @Test
    fun `reservations above target do not produce negative remaining or progress above one`() {
        val result = calculateSafetyNetTarget(
            baseline = baseline(monthly = "500"),
            currency = "AED",
            targetMonths = 3,
            reservedAmount = BigDecimal("2000"),
        )

        result.targetAmount shouldBe BigDecimal("1500.00")
        result.remainingAmount shouldBe BigDecimal("0.00")
        result.coverageMonths shouldBe BigDecimal("4.00")
        result.progressFraction shouldBe 1f
    }

    @Test
    fun `missing baseline never becomes zero or fabricates a target`() {
        val result = calculateSafetyNetTarget(
            baseline = baseline(monthly = null, months = 2),
            currency = "AED",
            targetMonths = 6,
            reservedAmount = BigDecimal("300"),
        )

        result.hasTarget shouldBe false
        result.monthlyEssentialBaseline shouldBe null
        result.targetAmount shouldBe null
        result.remainingAmount shouldBe null
        result.coverageMonths shouldBe null
        result.progressFraction shouldBe null
        result.reservedAmount shouldBe BigDecimal("300")
        result.explanation shouldBe "Baseline explanation"
    }

    @Test
    fun `confirmed override is carried through with zero averaged months`() {
        val result = calculateSafetyNetTarget(
            baseline = baseline(monthly = "750", months = 0, override = true),
            currency = "AED",
            targetMonths = 6,
            reservedAmount = BigDecimal.ZERO,
        )

        result.usedConfirmedOverride shouldBe true
        result.monthsUsed shouldBe 0
        result.targetAmount shouldBe BigDecimal("4500.00")
        result.coverageMonths shouldBe BigDecimal("0.00")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative or excessive target months are rejected`() {
        calculateSafetyNetTarget(baseline(), "AED", targetMonths = 25)
    }
}
