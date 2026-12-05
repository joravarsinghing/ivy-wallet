package com.ivy.main.settlements

import com.ivy.data.settlements.SettlementKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CreateSettlementTest {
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
