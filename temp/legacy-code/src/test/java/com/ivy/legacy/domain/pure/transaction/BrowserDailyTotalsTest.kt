package com.ivy.legacy.domain.pure.transaction

import com.ivy.base.legacy.Transaction
import com.ivy.data.model.AccountId
import com.ivy.data.model.Income
import com.ivy.data.model.PositiveValue
import com.ivy.data.model.TransactionId
import com.ivy.data.model.TransactionMetadata
import com.ivy.data.model.primitive.AssetCode
import com.ivy.data.model.primitive.PositiveDouble
import com.ivy.wallet.domain.data.TransactionHistoryDateDivider
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.util.UUID

class BrowserDailyTotalsTest {
    @Test fun scheduledAndFutureDatedIncomeStayVisibleWithoutEnteringDailyTotals() = runTest {
        val now = Instant.parse("2026-11-29T10:00:00Z")
        val scheduled = Income(TransactionId(UUID.randomUUID()), null, null, null, now.plusSeconds(86400), false,
            TransactionMetadata(null, null, null, null), emptyList(),
            PositiveValue(PositiveDouble.unsafe(723.0), AssetCode.unsafe("AED")), AccountId(UUID.randomUUID()))
        val futureDated = scheduled.copy(id = TransactionId(UUID.randomUUID()), settled = true)
        val result = transactionsWithDateDividers(
            transactions = listOf(scheduled, futureDated), baseCurrencyCode = "AED",
            accountRepository = mockk(), getAccount = { error("No amount should enter the totals") },
            exchange = { _, _ -> error("No amount should enter the totals") }, postedThrough = now,
        )
        val day = result.filterIsInstance<TransactionHistoryDateDivider>().single()
        assertEquals(0.0, day.income, 0.0)
        assertFalse(day.showAmount)
        assertEquals(setOf(scheduled.id.value, futureDated.id.value), result.filterIsInstance<Transaction>().map { it.id }.toSet())
    }
}
