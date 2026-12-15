package com.ivy.data.backup

import com.ivy.data.model.wealth.WealthSource
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Remap only account and category references. Historical snapshot inputs and user text are immutable here. */
internal data class BackupReferenceMap(
    val accounts: Map<UUID, UUID> = emptyMap(),
    val categories: Map<UUID, UUID> = emptyMap(),
)

internal fun IvyWalletCompleteData.remapReferences(ids: BackupReferenceMap, json: Json): IvyWalletCompleteData {
    if (ids.accounts.isEmpty() && ids.categories.isEmpty()) return this
    val accountStrings = ids.accounts.asStringIds()
    val categoryStrings = ids.categories.asStringIds()
    return copy(
        accounts = accounts.map { it.copy(id = ids.accounts[it.id] ?: it.id) },
        categories = categories.map { it.copy(id = ids.categories[it.id] ?: it.id) },
        transactions = transactions.map { row ->
            row.copy(accountId = ids.accounts[row.accountId] ?: row.accountId,
                toAccountId = row.toAccountId?.let { ids.accounts[it] ?: it },
                categoryId = row.categoryId?.let { ids.categories[it] ?: it })
        },
        budgets = budgets.map {
            it.copy(accountIdsSerialized = it.accountIdsSerialized?.remapCsvIds(accountStrings),
                categoryIdsSerialized = it.categoryIdsSerialized?.remapCsvIds(categoryStrings))
        },
        plannedPaymentRules = plannedPaymentRules.map {
            it.copy(accountId = ids.accounts[it.accountId] ?: it.accountId,
                categoryId = it.categoryId?.let { id -> ids.categories[id] ?: id })
        },
        loans = loans.map { it.copy(accountId = it.accountId?.let { id -> ids.accounts[id] ?: id }) },
        loanRecords = loanRecords.map { it.copy(accountId = it.accountId?.let { id -> ids.accounts[id] ?: id }) },
        goalAllocations = goalAllocations.map { it.copy(accountId = ids.accounts[it.accountId] ?: it.accountId) },
        categoryRules = categoryRules.map { it.copy(categoryId = categoryStrings[it.categoryId] ?: it.categoryId) },
        settlements = settlements.map { it.copy(categoryId = it.categoryId?.let { id -> categoryStrings[id] ?: id }) },
        netWorthAssetAccountIds = netWorthAssetAccountIds.map { accountStrings[it] ?: it },
        netWorthLiabilityAccountIds = netWorthLiabilityAccountIds.map { accountStrings[it] ?: it },
        wealth = wealth?.let { data ->
            data.copy(items = data.items.map { item ->
                item.copy(
                    sourceId = item.sourceId?.let { if (item.source == WealthSource.ACCOUNT) accountStrings[it] ?: it else it },
                    duplicateAccountId = item.duplicateAccountId?.let { accountStrings[it] ?: it },
                )
            })
        },
        savedAnalytics = savedAnalytics.map {
            it.copy(definition = it.definition.remapSavedFilter(json, accountStrings, categoryStrings))
        },
    )
}

private fun Map<UUID, UUID>.asStringIds() = entries.associate { it.key.toString() to it.value.toString() }

private fun String.remapCsvIds(ids: Map<String, String>) =
    split(',').joinToString(",") { field -> ids[field.trim()] ?: field }

private fun String.remapSavedFilter(json: Json, accounts: Map<String, String>, categories: Map<String, String>): String {
    val original = try { json.parseToJsonElement(this) as? JsonObject } catch (_: IllegalArgumentException) { null }
        ?: return this
    fun remap(value: JsonElement, ids: Map<String, String>): JsonElement {
        val list = value as? JsonArray ?: return value
        return JsonArray(list.map { item ->
            val id = (item as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content
            ids[id]?.let(::JsonPrimitive) ?: item
        })
    }
    val filter = original["filter"] as? JsonObject ?: return this
    val updated = JsonObject(filter.mapValues { (key, value) ->
        when (key) {
            "accountIds" -> remap(value, accounts)
            "categoryIds" -> remap(value, categories)
            else -> value
        }
    })
    return if (updated == filter) this else JsonObject(original + ("filter" to updated)).toString()
}
