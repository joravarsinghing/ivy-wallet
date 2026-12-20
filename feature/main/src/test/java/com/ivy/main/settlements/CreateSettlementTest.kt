package com.ivy.main.settlements

import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.SettlementBalance
import com.ivy.data.settlements.SettlementKind
import com.ivy.data.settlements.SettlementPayment
import com.ivy.data.settlements.SplitTransfer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CreateSettlementTest {
    @Test
    fun reimbursementHistoryOrdersByExpenseDateEvenWhenOlderExpensesWereAddedLater() {
        val claim = createSettlement(SettlementKind.REIMBURSEMENT, "Lunch", "AED", "25.80", null,
            emptyList(), null, "Company", false, "", emptySet(), null)
        val backdated = claim.copy(title = "Fuel", expenseDate = "2026-12-15",
            createdAt = Instant.parse("2026-12-19T12:00:00Z").toEpochMilli())
        val newer = claim.copy(title = "Lunch", expenseDate = "2026-12-17",
            createdAt = Instant.parse("2026-12-17T12:00:00Z").toEpochMilli())
        val linked = claim.copy(title = "Linked legacy claim", transactionId = "linked-expense",
            createdAt = Instant.parse("2026-12-18T12:00:00Z").toEpochMilli())
        val undated = claim.copy(title = "Undated legacy claim",
            createdAt = Instant.parse("2026-12-14T12:00:00Z").toEpochMilli())
        val sameDay = newer.copy(title = "Same-day claim",
            createdAt = Instant.parse("2026-12-17T10:00:00Z").toEpochMilli())

        val ordered = listOf(backdated, linked, sameDay, newer, undated).byReimbursementExpenseDate(
            linkedExpenseDates = mapOf("linked-expense" to LocalDate.parse("2026-12-16")),
            zone = ZoneOffset.UTC,
        )

        assertEquals(listOf(newer, sameDay, linked, backdated, undated), ordered)
    }

    @Test
    fun claimUsesItsExpenseDateAndFallsBackToTheLinkedExpenseForOlderRecords() {
        val claim = createSettlement(SettlementKind.REIMBURSEMENT, "Lunch", "AED", "25.80", null,
            emptyList(), null, "Company", false, "", emptySet(), null)
        val expenseDate = java.time.LocalDate.of(2026, 12, 14)
        val otherDate = expenseDate.plusDays(1)
        val recorded = claim.copy(createdAt = java.time.Instant.parse("2026-12-15T12:00:00Z").toEpochMilli(),
            expenseDate = expenseDate.toString())
        assertEquals(expenseDate, recorded.reimbursementExpenseDate(otherDate))
        assertEquals(expenseDate, recorded.copy(expenseDate = null).reimbursementExpenseDate(expenseDate))
        assertNull(recorded.copy(expenseDate = null).reimbursementExpenseDate(null))
    }

    @Test fun equalSplitConservesEveryFil() {
        val bill = createSettlement(SettlementKind.SHARED_BILL, "Dinner", "AED", "100.00", null,
            listOf("Maya", "Omar"), null, "", false, "", emptySet(), null)
        assertEquals(listOf(3333L, 3333L), bill.balances.map { it.amount })
        assertEquals(3334L, bill.total - bill.balances.sumOf { it.amount })
    }

    @Test fun exactSplitRequiresTheFullBillAmount() {
        assertThrows(IllegalArgumentException::class.java) {
            createSettlement(SettlementKind.SHARED_BILL, "Dinner", "AED", "100.00", "Maya",
                listOf("Maya"), listOf("70", "20"), "", false, "", emptySet(), null)
        }
    }

    @Test fun namedSelfIsCountedOnceAndThePayerIsMatchedIgnoringCase() {
        val bill = createSettlement(SettlementKind.SHARED_BILL, "Dinner", "AED", "250", "jalaj",
            listOf("Jyoti", "Jalaj"), null, "", false, "", emptySet(), null, selfName = "Joravar")
        assertEquals("Joravar", bill.selfName)
        assertEquals("Jalaj", bill.payer)
        assertEquals(listOf(null, "Jyoti"), bill.balances.map { it.from })
        assertEquals(8334L, bill.editableSplitShares().single { it.person == null }.amount)
        assertEquals(3, bill.splitShares.size)
        assertEquals(bill.total, bill.splitShares.sumOf { it.amount })
        assertEquals(bill.splitShares, bill.copy(splitShares = emptyList()).editableSplitShares())
    }

    @Test fun addingMyNameAgainDoesNotCreateAnotherShare() {
        assertThrows(IllegalArgumentException::class.java) {
            createSettlement(SettlementKind.SHARED_BILL, "Dinner", "AED", "100", null,
                listOf("Joravar", "Jyoti"), null, "", false, "", emptySet(), null, selfName = "joravar")
        }
    }

    @Test fun twoPayersCanCombineCoffeeAndWaterBikeIntoOneSplit() {
        val bill = split("Outing", "", null, listOf("85", "85", "77"), listOf("67", "", "180"))
        assertEquals(24_700L, bill.total)
        assertEquals(listOf(6_700L, 0L, 18_000L), bill.splitContributions.map { it.amount })
        assertEquals(setOf(SettlementBalance(null, "Jalaj", 1800), SettlementBalance("Jyoti", "Jalaj", 8500)),
            bill.balances.toSet())
        assertEquals(bill, Json.decodeFromString<Settlement>(Json.encodeToString(Settlement.serializer(), bill)))
        assertThrows(IllegalArgumentException::class.java) {
            bill.copy(balances = bill.balances.drop(1)).validate()
        }
    }

    @Test fun summaryNetsExistingSplitsAfterRecordedPaymentsAndKeepsCurrenciesSeparate() {
        val coffee = split("Coffee", "67", null, listOf("25", "25", "17"))
        val water = split("Water bike", "180", "jalaj", listOf("60", "60", "60"),
            people = listOf("jyoti", "jalaj"))
        val recorded = coffee.copy(balances = coffee.balances.map {
            if (it.from == "Jyoti") it.copy(payments = listOf(SettlementPayment(500))) else it
        })
        val other = split("Lunch", "30", null, listOf("10", "10", "10"), currency = "USD")
        val summary = summarizeSplits(listOf(recorded, water, other))
        val aed = summary.getValue("AED")
        assertEquals(setOf(SplitTransfer(null, "Jalaj", 2300.toBigInteger()),
            SplitTransfer("Jyoti", "Jalaj", 8000.toBigInteger())), aed.pending.toSet())
        assertEquals(listOf(SplitTransfer("Jyoti", null, 500.toBigInteger())), aed.recorded)
        assertEquals(2, summary.getValue("USD").pending.size)
    }

    @Test fun paidUpfrontAndOwedCanMatchAndAZeroBalanceBillRoundTrips() {
        val bill = split("Coffee", "", null, listOf("1", "2", "3"), listOf("1", "2", "3"))
        assertTrue(bill.settled)
        assertTrue(bill.balances.isEmpty())
        assertTrue(bill.asSplitShareText().contains("Nothing left to pay."))
        assertTrue(bill.asSplitShareText().contains("Shares owed"))
        val legacy = split("Coffee", "6", null, listOf("1", "2", "3"))
        assertEquals(legacy, Json.decodeFromString<Settlement>(Json.encodeToString(Settlement.serializer(), legacy)))
        assertTrue(legacy.asSplitShareText().contains("Paid toward the bill"))
    }

    @Test fun contributionsRejectNegativePrecisionAndOverflow() {
        listOf(listOf("-1", "2", "0"), listOf("1.001", "2", "0"),
            listOf("92233720368547758.07", "0.01", "0")).forEach { paid ->
            assertThrows(IllegalStateException::class.java) {
                split("Dinner", "", null, null, paid)
            }
        }
    }

    private fun split(
        title: String,
        amount: String,
        payer: String?,
        shares: List<String>?,
        paid: List<String>? = null,
        people: List<String> = listOf("Jyoti", "Jalaj"),
        currency: String = "AED",
    ) = createSettlement(SettlementKind.SHARED_BILL, title, currency, amount, payer, people, shares,
        "", false, "Private note", emptySet(), null, selfName = "JV", paidAmounts = paid)

    @Test fun companyCanRepayDadDirectlyOrSendMoneyThroughYou() {
        fun claim(direct: Boolean) = createSettlement(SettlementKind.REIMBURSEMENT, "Supplies", "AED",
            "600", "Dad", emptyList(), null, "Company", direct, "", emptySet(), null)

        val direct = claim(true)
        assertNull(direct.transactionId)
        assertEquals(listOf("Company" to "Dad"), direct.balances.map { it.from to it.to })
        val passThrough = claim(false)
        assertEquals(listOf("Company" to null, null to "Dad"), passThrough.balances.map { it.from to it.to })
        assertEquals(listOf(60_000L, 60_000L), passThrough.balances.map { it.amount })
    }
}
