package com.ivy.data.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class SyncLedger(
    val currency: String,
    val accounts: List<JsonObject> = emptyList(),
    val categories: List<JsonObject> = emptyList(),
    val transactions: List<JsonObject> = emptyList(),
    val protectedTransactionIds: List<String>? = null,
    val supportedCurrencies: List<String>? = null,
    val cashFlowExclusions: List<String>? = null,
    val depositAllocations: Map<String, String>? = null,
) {
    fun ordered() = copy(accounts = accounts.sortedBy(::syncId), categories = categories.sortedBy(::syncId),
        transactions = transactions.sortedBy(::syncId))
}

internal fun syncId(row: JsonObject): String = requireNotNull(row["id"]?.jsonPrimitive?.contentOrNull)

data class SyncConflict(val table: String, val id: String, val local: JsonObject?, val remote: JsonObject?)
internal data class LedgerMerge(val ledger: SyncLedger, val conflicts: List<SyncConflict>)

/** A missing row is a deletion relative to the acknowledged common snapshot. */
internal fun mergeLedger(
    base: SyncLedger, local: SyncLedger, remote: SyncLedger, decisions: Map<String, Boolean>,
): LedgerMerge {
    val conflicts = mutableListOf<SyncConflict>()
    fun mergeRows(table: String, before: List<JsonObject>, here: List<JsonObject>, there: List<JsonObject>): List<JsonObject> {
        val baseline = before.associateBy(::syncId)
        val localRows = here.associateBy(::syncId)
        val remoteRows = there.associateBy(::syncId)
        require(baseline.size == before.size && localRows.size == here.size && remoteRows.size == there.size)
        return (baseline.keys + localRows.keys + remoteRows.keys).sorted().mapNotNull { id ->
            val original = baseline[id]
            val localRow = localRows[id]
            val remoteRow = remoteRows[id]
            when {
                table == "transactions" && id in local.protectedTransactionIds.orEmpty() -> localRow
                localRow == remoteRow || remoteRow == original -> localRow
                localRow == original -> remoteRow
                decisions["$table/$id"] == true -> localRow
                decisions["$table/$id"] == false -> remoteRow
                else -> {
                    conflicts.add(SyncConflict(table, id, localRow, remoteRow))
                    localRow
                }
            }
        }
    }
    require(remote.currency == base.currency && local.currency == base.currency) {
        "The wallet currency changed. Sync is paused to protect your balances."
    }
    return LedgerMerge(SyncLedger(local.currency,
        mergeRows("accounts", base.accounts, local.accounts, remote.accounts),
        mergeRows("categories", base.categories, local.categories, remote.categories),
        mergeRows("transactions", base.transactions, local.transactions, remote.transactions),
        local.protectedTransactionIds, local.supportedCurrencies, local.cashFlowExclusions, local.depositAllocations), conflicts)
}
