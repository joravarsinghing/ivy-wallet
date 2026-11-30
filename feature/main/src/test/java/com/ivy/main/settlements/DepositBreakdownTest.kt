package com.ivy.main.settlements

import com.ivy.base.model.TransactionType
import com.ivy.data.settlements.SettlementKind
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.util.UUID

class DepositBreakdownTest {
    private val deposit = LedgerChoice(UUID.randomUUID().toString(), "Work deposit", "AED", 309_438,
        "Everyday account", Instant.parse("2026-11-30T14:30:00Z"), TransactionType.INCOME)

    @Test fun combinedDepositSeparatesIncomeReimbursementAndPartialPayback() {
        val record = createDepositRecord(deposit, 59_438, "Employer", "Dad", 44_403, emptySet())
        assertEquals(SettlementKind.REIMBURSEMENT, record.kind)
        assertEquals(250_000L, deposit.amount - record.total)
        assertEquals(listOf(deposit.id), record.transactionLinks)
        assertTrue(record.balances[0].payments.single().allocated)
        assertEquals(0L, record.balances[0].outstanding)
        assertEquals(44_403L, record.balances[1].outstanding)
        assertFalse(record.settled)
    }

    @Test fun allocationCannotExceedTheDepositOrTheAmountReceived() {
        assertThrows(IllegalArgumentException::class.java) {
            createDepositRecord(deposit, deposit.amount + 1, "Employer", "", 0, emptySet())
        }
        assertThrows(IllegalArgumentException::class.java) {
            createDepositRecord(deposit, 100, "Employer", "Dad", 101, emptySet())
        }
    }
}
