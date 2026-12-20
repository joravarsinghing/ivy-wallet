package com.ivy.domain.usecase.financialhealth

import com.ivy.domain.usecase.savings.calculateSavingsRate
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class PostedSurplusParityTest {
    @Test
    fun `posted single currency surplus matches shared fixture`() {
        val fixture = generateSequence(File(requireNotNull(System.getProperty("user.dir"))).absoluteFile) { it.parentFile }
            .map { File(it, "artifacts/fixtures/financial-health-posted-surplus.tsv") }
            .first { it.isFile }
        fixture.readLines().drop(1).filter { it.isNotBlank() }.forEach { line ->
            val (profile, income, expenses, surplus) = line.split('\t')
            val amount = calculateSavingsRate(income.toBigDecimal(), expenses.toBigDecimal()).savingsAmount

            assertEquals(profile, 0, surplus.toBigDecimal().compareTo(amount))
        }
    }
}
