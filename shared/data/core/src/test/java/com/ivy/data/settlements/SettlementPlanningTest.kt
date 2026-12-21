package com.ivy.data.settlements

import com.ivy.base.di.KotlinxSerializationModule
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal
import java.util.UUID

class SettlementPlanningTest {
    private val depositId = UUID.randomUUID().toString()
    private val claim = Settlement(
        UUID.randomUUID().toString(), SettlementKind.REIMBURSEMENT, "Work supplies", "AED", 60_000L,
        "Dad", listOf(
            SettlementBalance("Company", null, 60_000L, listOf(SettlementPayment(40_000L, depositId))),
            SettlementBalance(null, "Dad", 60_000L, listOf(SettlementPayment(10_000L)), "2026-12-01"),
        ), 1L,
    )

    @Test fun onlyReceivedMoneyStillOwedIsCommitted() {
        assertEquals(30_000L, claim.committedMinorUnits { it.transactionId == depositId })
        assertEquals(0L, claim.committedMinorUnits { false })
        assertEquals(BigDecimal("500.00"), listOf(claim).scheduledPayments().single().amount)
    }

    @Test fun aClaimCanReceivePartOfACombinedDepositAfterAnEarlierPayment() {
        val first = claim.balances.first()
        val combinedDepositId = UUID.randomUUID().toString()
        val incoming = first.copy(payments = first.payments +
            SettlementPayment(10_000L, combinedDepositId, allocated = true))
        val updated = claim.copy(balances = listOf(incoming, claim.balances[1]))

        updated.validate()
        assertEquals(10_000L, updated.balances.first().outstanding)
        assertEquals(40_000L, updated.committedMinorUnits { it.transactionId != null })
        assertEquals(listOf(depositId, combinedDepositId), updated.transactionLinks)
    }

    @Test fun splitIdentityMetadataIsOptionalInStoredRecordsAndBackups() {
        val json = KotlinxSerializationModule.provideJson()
        val split = Settlement(
            id = UUID.randomUUID().toString(), kind = SettlementKind.SHARED_BILL,
            title = "Dinner", currency = "AED", total = 10_000L, payer = "Maya",
            balances = listOf(SettlementBalance(null, "Maya", 5_000L)), createdAt = 1L,
            selfName = "Joravar", splitShares = listOf(SettlementShare(null, 5_000L), SettlementShare("Maya", 5_000L)),
        )
        val encoded = json.encodeToString(split)
        assertEquals(split, json.decodeFromString<Settlement>(encoded).also(Settlement::validate))

        val oldPayload = JsonObject(json.parseToJsonElement(encoded).jsonObject - setOf("selfName", "splitShares"))
        val restored = json.decodeFromString<Settlement>(oldPayload.toString()).also(Settlement::validate)
        assertEquals(split.balances, restored.balances)
        assertNull(restored.selfName)
        assertEquals(emptyList<SettlementShare>(), restored.splitShares)
    }

    @Test fun customOrderIsOptionalInStoredRecordsAndBackupsAndMustBeFinite() {
        val json = KotlinxSerializationModule.provideJson()
        val ordered = claim.copy(orderNum = 2.0).also(Settlement::validate)
        val encoded = json.encodeToString(ordered)
        assertEquals(ordered, json.decodeFromString<Settlement>(encoded).also(Settlement::validate))

        val oldPayload = JsonObject(json.parseToJsonElement(encoded).jsonObject - "orderNum")
        val restored = json.decodeFromString<Settlement>(oldPayload.toString()).also(Settlement::validate)
        assertNull(restored.orderNum)

        listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) {
                ordered.copy(orderNum = invalid).validate()
            }
        }
    }

    @Test fun overpaymentIsRejected() {
        val first = claim.balances.first()
        assertThrows(IllegalArgumentException::class.java) {
            claim.copy(balances = listOf(first.copy(payments = first.payments + SettlementPayment(20_001L)), claim.balances[1])).validate()
        }
    }
}
