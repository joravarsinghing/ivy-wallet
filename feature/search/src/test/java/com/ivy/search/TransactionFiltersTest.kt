package com.ivy.search

import com.ivy.base.model.TransactionType
import com.ivy.data.model.*
import com.ivy.data.model.primitive.AssetCode
import com.ivy.data.model.primitive.NotBlankTrimmedString
import com.ivy.data.model.primitive.PositiveDouble
import com.ivy.navigation.TransactionDateRange
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class TransactionFiltersTest {
    private val zone = ZoneId.of("Asia/Dubai")
    private val now = Instant.parse("2026-11-29T12:00:00Z")
    private val source = AccountId(UUID.randomUUID())
    private val destination = AccountId(UUID.randomUUID())
    private val category = CategoryId(UUID.randomUUID())
    private val tag = TagId(UUID.randomUUID())
    private val amount = PositiveValue(PositiveDouble.unsafe(723.0), AssetCode.unsafe("AED"))
    private val row = Transfer(TransactionId(UUID.randomUUID()), NotBlankTrimmedString.unsafe("Team supplies"),
        NotBlankTrimmedString.unsafe("Workshop receipt"), category, now, true, TransactionMetadata(null, null, null, null),
        listOf(tag), source, amount, destination, amount)

    @Test fun filtersCombineAndMatchBothTransferAccounts() {
        val filters = TransactionFilters(LocalDate.parse("2026-11-29"), LocalDate.parse("2026-11-29"),
            destination.value, category.value, tag.value, TransactionType.TRANSFER, TransactionStatus.POSTED)
        assertTrue(filters.matches(row, now, zone))
        assertTrue(filters.copy(account = source.value).matches(row, now, zone))
        assertFalse(filters.copy(tag = UUID.randomUUID()).matches(row, now, zone))
        assertFalse(filters.copy(type = TransactionType.EXPENSE).matches(row, now, zone))
        assertEquals(filters, TransactionFilters.restore(filters.fields()))
    }

    @Test fun statusSeparatesScheduledFromLegacyFutureDatedTransactions() {
        val future = row.copy(time = now.plusSeconds(86_400))
        assertFalse(TransactionFilters(status = TransactionStatus.POSTED).matches(future, now, zone))
        assertTrue(TransactionFilters(status = TransactionStatus.FUTURE_DATED).matches(future, now, zone))
        assertTrue(TransactionFilters(status = TransactionStatus.SCHEDULED).matches(future.copy(settled = false), now, zone))
    }

    @Test fun homeRangeUsesTheLocalCalendarBoundary() {
        val start = Instant.parse("2026-11-28T20:00:00Z")
        val range = TransactionDateRange(start, start.plusSeconds(86_399))
        val filters = TransactionFilters.fromRange(range, zone)
        assertEquals(LocalDate.parse("2026-11-29"), filters.from)
        assertTrue(filters.matches(row.copy(time = start), now, zone))
        assertFalse(filters.matches(row.copy(time = start.minusSeconds(1)), now, zone))
    }

    @Test fun amountSearchMatchesExactLocalizedValuesOnEitherTransferLeg() {
        val receiving = row.copy(toValue = PositiveValue(PositiveDouble.unsafe(1723.50), AssetCode.USD))
        fun matches(query: String, locale: java.util.Locale = java.util.Locale.US) =
            receiving.matchesText(query, emptyMap(), emptyMap(), emptyMap(), TransactionAmountQuery.parse(query, locale))
        assertTrue(matches("1,723.50 USD"))
        assertTrue(matches("1.723,50 USD", java.util.Locale.GERMANY))
        assertTrue(matches("723.00 AED"))
        assertFalse(matches("723.50"))
        assertFalse(matches("1723.50 AED"))
    }

    @Test fun queryMatchesAmountNotesAndMetadata() {
        fun matches(query: String) = row.matchesText(query, mapOf(destination.value to "Travel card"),
            mapOf(category to "Equipment"), mapOf(tag to "Work"))
        listOf("723.00", "receipt", "travel", "equipment", "work").forEach { assertTrue(it, matches(it)) }
        assertFalse(matches("724"))
    }
}
