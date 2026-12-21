package com.ivy.data.settlements

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.util.Currency
import java.util.UUID

@Serializable
enum class SettlementKind { SHARED_BILL, REIMBURSEMENT }

@Serializable
data class SettlementPayment(val amount: Long, val transactionId: String? = null, val allocated: Boolean = false)

@Serializable
data class SettlementBalance(
    val from: String?,
    val to: String?,
    val amount: Long,
    val payments: List<SettlementPayment> = emptyList(),
    val dueOn: String? = null,
) {
    val dueDate get() = dueOn?.let(java.time.LocalDate::parse)
    val outstanding: Long get() = payments.fold(amount) { left, payment -> left - payment.amount }
}

@Serializable
data class SettlementShare(val person: String?, val amount: Long)

@Serializable
data class Settlement(
    val id: String,
    val kind: SettlementKind,
    val title: String,
    val currency: String,
    val total: Long,
    val payer: String?,
    val balances: List<SettlementBalance>,
    val createdAt: Long,
    val notes: String = "",
    val tagIds: Set<String> = emptySet(),
    val transactionId: String? = null,
    val submitted: Boolean = false,
    val selfName: String? = null,
    val splitShares: List<SettlementShare> = emptyList(),
    val categoryId: String? = null,
    val merchant: String? = null,
    val expenseDate: String? = null,
    val splitContributions: List<SettlementShare> = emptyList(),
    /** User-defined custom list order; null keeps the default effective-date order. */
    val orderNum: Double? = null,
) {
    val settled: Boolean get() = balances.all { it.outstanding == 0L }

    val transactionLinks: List<String> get() = listOfNotNull(transactionId) + balances.flatMap { balance ->
        balance.payments.mapNotNull { it.transactionId }
    }

    fun validate() {
        require(UUID.fromString(id).toString() == id)
        require(title.isNotBlank() && total > 0)
        if (splitContributions.isEmpty()) require(balances.isNotEmpty())
        settlementCurrencyScale(currency)
        expenseDate?.let(java.time.LocalDate::parse)
        orderNum?.let { require(it.isFinite()) { "Custom order must be a finite number." } }
        categoryId?.let { require(UUID.fromString(it).toString() == it) }
        require(payer == null || payer.isNotBlank())
        require(balances.all { it.from?.isNotBlank() != false && it.to?.isNotBlank() != false })
        when (kind) {
            SettlementKind.SHARED_BILL -> if (splitContributions.isEmpty()) {
                require(balances.all { it.to == payer })
                require(balances.map { it.from?.lowercase() }.distinct().size == balances.size)
                balances.fold(total) { left, balance ->
                    require(balance.amount in 1..left)
                    left - balance.amount
                }
            }
            SettlementKind.REIMBURSEMENT -> {
                require(balances.size in 1..2 && balances.first().amount == total)
                val claim = balances.first()
                require(claim.from != null)
                if (balances.size == 2) {
                    require(payer != null && claim.to == null && balances[1].from == null && balances[1].to == payer)
                } else {
                    require(claim.to == payer)
                }
            }
        }
        if (transactionId != null) require(payer == null)
        require(balances.all { balance ->
            balance.dueDate
            require(balance.dueOn == null || balance.from == null)
            balance.from != balance.to && balance.amount in 1..total &&
                balance.payments.fold(balance.amount) { left, payment ->
                    require(payment.amount in 1..left)
                    left - payment.amount
                } >= 0
        })
        balances.forEachIndexed { index, balance ->
            if (balance.payments.any { it.allocated }) {
                require(kind == SettlementKind.REIMBURSEMENT && index == 0 && balance.to == null)
                require(balance.payments.filter { it.allocated }.all { it.transactionId != null })
            }
        }
        if (splitShares.isNotEmpty()) {
            require(kind == SettlementKind.SHARED_BILL && splitShares.count { it.person == null } == 1)
            require(splitShares.all { it.person?.isNotBlank() != false })
            require(splitShares.map { it.person?.lowercase() }.distinct().size == splitShares.size)
            require(splitShares.any { it.person == payer })
            require(splitShares.fold(total) { left, share ->
                require(share.amount in 0..left)
                left - share.amount
            } == 0L)
            if (splitContributions.isEmpty()) {
                require(splitShares.filter { it.person != payer && it.amount > 0 }
                    .map { it.person to it.amount }.toMap() == balances.associate { it.from to it.amount })
            }
        }
        if (splitContributions.isNotEmpty()) {
            require(kind == SettlementKind.SHARED_BILL && transactionId == null && payer == null)
            require(splitShares.size >= 2 && splitContributions.size == splitShares.size)
            require(splitContributions.map { it.person }.toSet() == splitShares.map { it.person }.toSet())
            require(splitContributions.fold(total) { left, contribution ->
                require(contribution.amount in 0..left)
                left - contribution.amount
            } == 0L)
            require(balances.map { it.copy(payments = emptyList(), dueOn = null) } ==
                splitContributionBalances(splitShares, splitContributions))
        }
        val links = transactionLinks
        require(links.size == links.toSet().size)
        (links + tagIds).forEach { require(UUID.fromString(it).toString() == it) }
    }
}

fun settlementCurrencyScale(code: String): Int =
    Currency.getInstance(code).defaultFractionDigits.also { require(it in 0..3) }

fun settlementMinorUnits(value: BigDecimal, currency: String): Long =
    value.movePointRight(settlementCurrencyScale(currency)).longValueExact()

fun splitEvenly(amount: Long, people: Int): List<Long> {
    require(people > 0 && amount >= people)
    return List(people) { index -> amount / people + if (index < amount % people) 1 else 0 }
}
