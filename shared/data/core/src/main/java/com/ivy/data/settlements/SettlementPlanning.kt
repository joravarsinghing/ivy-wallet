package com.ivy.data.settlements

import java.math.BigDecimal
import java.time.LocalDate

data class ScheduledSettlement(
    val recordId: String,
    val balanceIndex: Int,
    val title: String,
    val payee: String,
    val date: LocalDate,
    val currency: String,
    val amount: BigDecimal,
)

fun List<Settlement>.scheduledPayments(): List<ScheduledSettlement> =
    flatMap { record ->
        record.balances.mapIndexedNotNull { index, balance ->
            val date = balance.dueDate ?: return@mapIndexedNotNull null
            val payee = balance.to ?: return@mapIndexedNotNull null
            if (balance.from != null || balance.outstanding <= 0) return@mapIndexedNotNull null
            ScheduledSettlement(record.id, index, record.title, payee, date, record.currency,
                BigDecimal.valueOf(balance.outstanding, settlementCurrencyScale(record.currency)))
        }
    }.sortedBy { it.date }

/** Reserve only company payments received into an included account and still owed to the payer. */
internal fun Settlement.committedMinorUnits(isIncludedDeposit: (SettlementPayment) -> Boolean): Long {
    if (kind != SettlementKind.REIMBURSEMENT || payer == null) return 0
    val repay = balances.firstOrNull { it.from == null && it.to == payer } ?: return 0
    val received = balances.filter { it.from != null && it.to == null }
        .flatMap { it.payments }.filter(isIncludedDeposit).sumOf { it.amount }
    val returned = repay.amount - repay.outstanding
    return (received - returned).coerceIn(0, repay.outstanding)
}
