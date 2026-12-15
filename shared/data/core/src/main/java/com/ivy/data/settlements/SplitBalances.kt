package com.ivy.data.settlements

import java.math.BigInteger

data class SplitTransfer(val from: String?, val to: String?, val amount: BigInteger)

/** Offsets what each person owes against what they are owed. Null represents the wallet owner. */
fun simplifySplitBalances(net: Map<String?, BigInteger>): List<SplitTransfer> {
    val debtors = net.entries.filter { it.value.signum() < 0 }.sortedBy { it.value }
    val creditors = net.entries.filter { it.value.signum() > 0 }.sortedByDescending { it.value }
    val debts = debtors.map { it.value.negate() }.toMutableList()
    val credits = creditors.map { it.value }.toMutableList()
    return buildList {
        var debtor = 0
        var creditor = 0
        while (debtor < debts.size && creditor < credits.size) {
            val amount = debts[debtor].min(credits[creditor])
            add(SplitTransfer(debtors[debtor].key, creditors[creditor].key, amount))
            debts[debtor] -= amount
            credits[creditor] -= amount
            if (debts[debtor].signum() == 0) debtor++
            if (credits[creditor].signum() == 0) creditor++
        }
        require(debtor == debts.size && creditor == credits.size)
    }
}

fun splitContributionBalances(
    shares: List<SettlementShare>,
    contributions: List<SettlementShare>,
): List<SettlementBalance> {
    val paid = contributions.associate { it.person to it.amount }
    val net = shares.associate { it.person to (paid.getValue(it.person) - it.amount).toBigInteger() }
    return simplifySplitBalances(net).map { SettlementBalance(it.from, it.to, it.amount.longValueExact()) }
}
