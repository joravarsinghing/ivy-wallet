package com.ivy.data.sync

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.AEADBadTagException

class SyncProtocolTest {
    private fun transaction(id: String, amount: Int) = buildJsonObject {
        put("id", id)
        put("amount", amount)
    }

    @Test
    fun independentEditsAndTombstonesMerge() {
        val original = transaction("old", 2)
        val here = transaction("phone", 5)
        val there = transaction("web", 7)
        val base = SyncLedger("AED", transactions = listOf(original))
        val merged = mergeLedger(base, base.copy(transactions = listOf(original, here)),
            base.copy(transactions = listOf(there)), emptyMap())
        assertTrue(merged.conflicts.isEmpty())
        assertEquals(listOf(here, there), merged.ledger.transactions)
    }

    @Test
    fun conflictingAmountsRequireSelection() {
        val base = SyncLedger("AED", transactions = listOf(transaction("entry", 10)))
        val here = base.copy(transactions = listOf(transaction("entry", 12)))
        val there = base.copy(transactions = listOf(transaction("entry", 15)))
        assertEquals(1, mergeLedger(base, here, there, emptyMap()).conflicts.size)
        assertEquals(there, mergeLedger(base, here, there, mapOf("transactions/entry" to false)).ledger)
        assertEquals(here, mergeLedger(base, here, there, mapOf("transactions/entry" to true)).ledger)
    }

    @Test
    fun acknowledgedPullPreservesLaterDeletion() {
        val received = SyncLedger("AED", transactions = listOf(transaction("pulled", 12)))
        val afterDeletion = received.copy(transactions = emptyList())
        val retry = mergeLedger(received, afterDeletion, received, emptyMap())
        assertTrue(retry.conflicts.isEmpty())
        assertEquals(afterDeletion, retry.ledger)
    }

    @Test
    fun receiptBasePreservesNewerEditAfterALostResponse() {
        val committed = SyncLedger("AED", transactions = listOf(transaction("uploaded", 12)))
        val local = committed.copy(transactions = emptyList())
        val remote = committed.copy(transactions = committed.transactions + transaction("peer", 7))
        val retry = mergeLedger(committed, local, remote, emptyMap())
        assertTrue(retry.conflicts.isEmpty())
        assertEquals(listOf(transaction("peer", 7)), retry.ledger.transactions)
    }

    @Test
    fun nativeClaimLinkKeepsItsLedgerRowWhenBrowserEditRaces() {
        val expense = transaction("linked", 12)
        val other = transaction("unrelated", 7)
        val base = SyncLedger("AED", transactions = listOf(expense))
        val local = base.copy(protectedTransactionIds = listOf("linked"))
        val remote = base.copy(transactions = listOf(transaction("linked", 30), other))
        val merged = mergeLedger(base, local, remote, emptyMap())
        assertTrue(merged.conflicts.isEmpty())
        assertEquals(listOf(expense, other), merged.ledger.transactions)
        assertEquals(listOf("linked"), merged.ledger.protectedTransactionIds)
    }

    @Test
    fun authenticatedEncryptionBindsTheWalletAndRevision() {
        val ledger = SyncLedger("AED", transactions = listOf(transaction("entry", 12)))
        val key = syncEncode(syncRandom())
        val encrypted = encryptLedger(ledger, key, "wallet", 5)
        assertEquals(ledger, decryptLedger(SyncSnapshot(5, encrypted), key, "wallet"))
        assertThrows(AEADBadTagException::class.java) { decryptLedger(SyncSnapshot(4, encrypted), key, "wallet") }
        assertThrows(AEADBadTagException::class.java) { decryptLedger(SyncSnapshot(5, encrypted), key, "different") }
    }
}
