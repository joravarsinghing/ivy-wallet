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
    selfName: String? = null,
    paidAmounts: List<String>? = null,
): Settlement {
    require(title.isNotBlank()) { "Enter a name for this record." }
    require(runCatching { settlementCurrencyScale(currency) }.isSuccess) { "Enter a valid currency code, such as AED." }
    val paid = paidAmounts?.let {
        require(kind == SettlementKind.SHARED_BILL && transactionId == null && paidBy == null)
        require(it.size == participants.size + 1)
        splitPaidAmounts(it, currency) ?: error("Check the amounts paid and try again.")
    }
    val total = (if (paid == null) minor(amount, currency) else sumSplitPaid(paid))
        ?.takeIf { it > 0 } ?: error("Enter a total greater than zero.")
    val me = selfName?.trim()?.takeIf(String::isNotEmpty)
    var payer = paidBy?.trim()?.takeIf { it.isNotEmpty() }
    val shares = if (kind == SettlementKind.SHARED_BILL) {
        val names = participants.map(String::trim)
        require(me == null || names.none { it.equals(me, ignoreCase = true) }) {
            "Your name is already in the split. Keep one row for yourself."
        }
        if (payer != null) {
            payer = names.firstOrNull { it.equals(payer, ignoreCase = true) }
                ?: error("Choose the person who paid from the split.")
        }
        splitShares(total, names, exact, currency)
    } else emptyList()
    val contributions = paid?.let { shares.map { share -> share.person }.zip(it, ::SettlementShare) }.orEmpty()
    val balances = when (kind) {
        SettlementKind.SHARED_BILL -> if (paid != null) {
            splitContributionBalances(shares, contributions)
        } else {
            shares.filter { it.person != payer && it.amount > 0 }
                .map { SettlementBalance(it.person, payer, it.amount) }
                .also { require(it.isNotEmpty()) { "Give at least one other person a share to track." } }
        }
        SettlementKind.REIMBURSEMENT -> {
            val company = reimburser.trim()
            require(company.isNotEmpty()) { "Enter who will reimburse you." }
            require(!company.equals(payer, ignoreCase = true)) { "Choose a different payer and reimburser." }
            if (paidDirectly && payer != null) listOf(SettlementBalance(company, payer, total))
            else listOfNotNull(SettlementBalance(company, null, total), payer?.let { SettlementBalance(null, it, total) })
        }
    }
    return Settlement(UUID.randomUUID().toString(), kind, title.trim(), currency, total, payer, balances,
        System.currentTimeMillis(), notes.trim(), tags, transactionId, selfName = me, splitShares = shares, splitContributions = contributions).also(Settlement::validate)
}

private fun splitShares(
    total: Long,
    names: List<String>,
    exact: List<String>?,
    currency: String,
): List<SettlementShare> {
    require(names.all(String::isNotEmpty)) { "Enter a name for each person in the split." }
    require(names.distinctBy(String::lowercase).size == names.size) { "Each person should appear only once." }
    val roster = listOf(null) + names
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
    return roster.zip(amounts).map { (person, share) -> SettlementShare(person, share) }
}

internal fun Settlement.editableSplitShares(): List<SettlementShare> {
    if (splitShares.isNotEmpty()) return splitShares
    val inferred = balances.map { SettlementShare(it.from, it.amount) } +
        SettlementShare(payer, total - balances.sumOf { it.amount })
    return inferred.sortedBy { it.person != null }.let { people ->
        if (people.any { it.person == null }) people else listOf(SettlementShare(null, 0L)) + people
    }
}

internal fun Settlement.canEditStructure(): Boolean =
    transactionId == null && balances.all { it.payments.isEmpty() && it.dueOn == null }

internal fun splitPaidAmounts(values: List<String>, currency: String): List<Long>? = values.map { value ->
    if (value.isBlank()) 0L else minor(value, currency)?.takeIf { it >= 0L } ?: return null
}

internal fun sumSplitPaid(values: List<Long>): Long? =
    runCatching { values.fold(0L, Math::addExact) }.getOrNull()

internal fun Settlement.effectiveSplitContributions(): List<SettlementShare> =
    splitContributions.ifEmpty { listOf(SettlementShare(payer, total)) }
