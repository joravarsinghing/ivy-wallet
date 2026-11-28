package com.ivy.main.settlements

import com.ivy.data.settlements.*
import java.util.UUID

internal fun createSettlement(
    kind: SettlementKind,
    title: String,
    currency: String,
    amount: String,
    paidBy: String?,
    participants: List<String>,
    exact: List<String>?,
    reimburser: String,
    paidDirectly: Boolean,
    notes: String,
    tags: Set<String>,
    transactionId: String?,
): Settlement {
    require(title.isNotBlank()) { "Enter a name for this record." }
    require(runCatching { settlementCurrencyScale(currency) }.isSuccess) { "Enter a valid currency code, such as AED." }
    val total = minor(amount, currency)?.takeIf { it > 0 } ?: error("Enter an amount greater than zero.")
    val payer = paidBy?.trim()?.takeIf { it.isNotEmpty() }
    val balances = when (kind) {
        SettlementKind.SHARED_BILL -> splitBalances(total, payer, participants, exact, currency)
        SettlementKind.REIMBURSEMENT -> {
            val company = reimburser.trim()
            require(company.isNotEmpty()) { "Enter who will reimburse you." }
            require(!company.equals(payer, ignoreCase = true)) { "Choose a different payer and reimburser." }
            if (paidDirectly && payer != null) listOf(SettlementBalance(company, payer, total))
            else listOfNotNull(SettlementBalance(company, null, total), payer?.let { SettlementBalance(null, it, total) })
        }
    }
    return Settlement(UUID.randomUUID().toString(), kind, title.trim(), currency, total, payer, balances,
        System.currentTimeMillis(), notes.trim(), tags, transactionId).also(Settlement::validate)
}

private fun splitBalances(
    total: Long,
    payer: String?,
    participants: List<String>,
    exact: List<String>?,
    currency: String,
): List<SettlementBalance> {
    val names = participants.map(String::trim)
    require(names.all(String::isNotEmpty)) { "Enter a name for each person in the split." }
    require(names.distinctBy(String::lowercase).size == names.size) { "Each person should appear only once." }
    val roster = listOf(null) + names
    require(payer == null || names.any { it.equals(payer, ignoreCase = true) }) {
        "Add the person who paid to the split."
    }
    val amounts = if (exact == null) {
        require(total >= roster.size) { "The bill total is too small to split equally." }
        splitEvenly(total, roster.size)
    } else {
        require(exact.size == roster.size)
        exact.map { minor(it, currency)?.takeIf { amount -> amount >= 0 } ?: error("Enter a share for each person.") }
            .also {
                val remainder = it.fold(total) { left, share ->
                    require(share <= left) { "The shares must add up to the bill total." }
                    left - share
                }
                require(remainder == 0L) { "The shares must add up to the bill total." }
            }
    }
    return roster.zip(amounts).filter { (person, share) -> !person.equals(payer, ignoreCase = true) && share > 0 }
        .map { (person, share) -> SettlementBalance(person, payer, share) }
        .also { require(it.isNotEmpty()) { "Give at least one other person a share to track." } }
}
