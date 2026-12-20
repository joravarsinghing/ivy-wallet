package com.ivy.home

import com.ivy.base.model.TransactionType
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.domain.usecase.cashflow.PlannedCashflowEntry
import com.ivy.domain.usecase.cashflow.PlannedCashflowType
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyComingUpAdapterTest {
    @Test
    fun `only outstanding expenses enter today for past due dates`() {
        val opening = LocalDate.parse("2026-10-14")
        val expense = TransactionEntity(
            dueDate = Instant.parse("2026-10-13T00:00:00Z"),
            type = TransactionType.EXPENSE,
            accountId = UUID.randomUUID(),
            amount = 10.0,
        )
        fun due(transaction: TransactionEntity) =
            forecastDueDate(transaction, opening, opening.plusDays(30), ZoneOffset.UTC)

        assertEquals(opening, due(expense))
        assertNull(due(expense.copy(dateTime = expense.dueDate)))
        assertNull(due(expense.copy(isDeleted = true)))
        assertNull(due(expense.copy(type = TransactionType.INCOME)))
        assertNull(due(expense.copy(dueDate = opening.plusDays(30).atStartOfDay(ZoneOffset.UTC).toInstant())))
    }

    @Test
    fun `summary subtracts reservations once and uses lowest projected balance`() {
        val openingDate = LocalDate.parse("2026-10-14")
        val entries = listOf(
            PlannedCashflowEntry(
                id = "expense",
                date = openingDate.plusDays(1),
                type = PlannedCashflowType.EXPENSE,
                amount = BigDecimal("900.00"),
            ),
            PlannedCashflowEntry(
                id = "income",
                date = openingDate.plusDays(2),
                type = PlannedCashflowType.INCOME,
                amount = BigDecimal("500.00"),
            ),
        )

        val state = summarizeMoneyComingUp(
            openingDate = openingDate,
            openingBalance = BigDecimal("1000.00"),
            reservations = BigDecimal("200.00"),
            entries = entries,
        )

        assertEquals(BigDecimal("800.00"), state.currentAvailable)
        assertEquals(BigDecimal("500.00"), state.upcomingIncome)
        assertEquals(BigDecimal("900.00"), state.upcomingExpenses)
        assertEquals(BigDecimal("-100.00"), state.lowestProjectedAvailable)
        assertEquals(BigDecimal("100.00"), state.shortfall)
        assertEquals(BigDecimal.ZERO, state.safeToSpend)
        assertTrue(state.events.size == 2)
    }

    @Test
    fun `empty window exposes current available and no events`() {
        val state = summarizeMoneyComingUp(
            openingDate = LocalDate.parse("2026-10-14"),
            openingBalance = BigDecimal("1000.00"),
            reservations = BigDecimal("200.00"),
            entries = emptyList(),
        )

        assertEquals(MoneyComingUpStatus.EMPTY, state.status)
        assertEquals(BigDecimal("800.00"), state.currentAvailable)
        assertTrue(state.events.isEmpty())
    }

    @Test
    fun `first account shortfall is visible even when other accounts keep the wallet positive`() {
        val today = LocalDate.parse("2026-10-14")
        val state = summarizeMoneyComingUp(
            openingDate = today, openingBalance = BigDecimal("1100"), reservations = BigDecimal.ZERO,
            accountBalances = mapOf("checking" to BigDecimal("100"), "savings" to BigDecimal("1000")),
            accountNames = mapOf("checking" to "Checking"),
            entries = listOf(
                PlannedCashflowEntry("salary", today, PlannedCashflowType.INCOME, BigDecimal("500"),
                    accountId = "checking", isConfirmed = false),
                PlannedCashflowEntry("bill", today.plusDays(1), PlannedCashflowType.EXPENSE, BigDecimal("300"),
                    accountId = "checking"),
            ),
        )

        assertEquals(BigDecimal("1100"), state.currentAvailable)
        assertEquals(BigDecimal("800"), state.safeToSpend)
        assertEquals(BigDecimal("500"), state.upcomingIncome)
        assertEquals(BigDecimal("200"), state.shortfall)
        assertEquals("Checking", state.shortfallAccount)
        assertEquals(today.plusDays(1), state.firstShortfallDate)
        assertTrue(state.disclosures.isNotEmpty())
    }
}
