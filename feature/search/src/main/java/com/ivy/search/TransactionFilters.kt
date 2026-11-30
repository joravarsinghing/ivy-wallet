package com.ivy.search

import com.ivy.base.model.TransactionType
import com.ivy.data.model.*
import com.ivy.navigation.TransactionDateRange
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

enum class TransactionStatus { ALL, POSTED, SCHEDULED, FUTURE_DATED }

data class TransactionFilters(
    val from: LocalDate? = null,
    val through: LocalDate? = null,
    val account: UUID? = null,
    val category: UUID? = null,
    val tag: UUID? = null,
    val type: TransactionType? = null,
    val status: TransactionStatus = TransactionStatus.ALL,
) {
    val dateLabel: String get() {
        val formatter = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
        val start = from?.format(formatter)
        val end = through?.format(formatter)
        return when {
            from == null && through == null -> "All dates"
            from == through -> checkNotNull(start)
            from == null -> "Through $end"
            through == null -> "From $start"
            from.year == through.year -> "${from.format(java.time.format.DateTimeFormatter.ofPattern("MMM d"))} – $end"
            else -> "$start – $end"
        }
    }

    val count: Int get() = listOf(account, category, type, tag).count { it != null } +
        (if (from != null || through != null) 1 else 0) + (if (status != TransactionStatus.ALL) 1 else 0)

    fun matches(row: Transaction, now: Instant, zone: ZoneId): Boolean {
        val date = row.time.atZone(zone).toLocalDate()
        if (from?.let { date.isBefore(it) } == true || through?.let { date.isAfter(it) } == true) return false
        if (account != null && row.getFromAccount().value != account && row.getToAccount()?.value != account) return false
        if (category != null && row.category?.value != category) return false
        if (tag != null && row.tags.none { it.value == tag }) return false
        if (type != null && type != when (row) {
            is Income -> TransactionType.INCOME
            is Expense -> TransactionType.EXPENSE
            is Transfer -> TransactionType.TRANSFER
        }) return false
        return when (status) {
            TransactionStatus.ALL -> true
            TransactionStatus.POSTED -> row.settled && !row.time.isAfter(now)
            TransactionStatus.SCHEDULED -> !row.settled
            TransactionStatus.FUTURE_DATED -> row.settled && row.time.isAfter(now)
        }
    }

    fun fields() = mapOf("from" to from?.toString(), "through" to through?.toString(), "account" to account?.toString(),
        "category" to category?.toString(), "tag" to tag?.toString(), "type" to type?.name, "status" to status.name)

    companion object {
        fun fromRange(range: TransactionDateRange?, zone: ZoneId): TransactionFilters =
            TransactionFilters(range?.from?.atZone(zone)?.toLocalDate(), range?.to?.atZone(zone)?.toLocalDate())

        fun restore(fields: Map<String, String?>): TransactionFilters? = runCatching {
            if ("status" !in fields) return null
            TransactionFilters(fields["from"]?.let(LocalDate::parse), fields["through"]?.let(LocalDate::parse),
                fields["account"]?.let(UUID::fromString), fields["category"]?.let(UUID::fromString),
                fields["tag"]?.let(UUID::fromString), fields["type"]?.let(TransactionType::valueOf),
                TransactionStatus.valueOf(requireNotNull(fields["status"]))).also {
                require(it.from == null || it.through == null || !it.through.isBefore(it.from))
            }
        }.getOrNull()
    }
}

internal data class TransactionAmountQuery(val amount: java.math.BigDecimal, val currency: String?) {
    fun matches(value: PositiveValue): Boolean =
        (currency == null || currency.equals(value.asset.code, ignoreCase = true)) &&
            amount.compareTo(java.math.BigDecimal.valueOf(value.amount.value)) == 0

    companion object {
        private val currencySuffix = Regex("""^(.+?)\s+([A-Za-z]{3,8})$""")
        fun parse(query: String, locale: java.util.Locale = java.util.Locale.getDefault()): TransactionAmountQuery? {
            val parts = currencySuffix.matchEntire(query)
            val number = (parts?.groupValues?.get(1) ?: query).removePrefix("-").removePrefix("+")
            val normalized = com.ivy.ui.money.canonicalDecimalInput(number, locale, precision = 18)
            val amount = normalized?.toBigDecimalOrNull() ?: return null
            return TransactionAmountQuery(amount, parts?.groupValues?.get(2))
        }
    }
}

internal fun Transaction.matchesText(
    query: String,
    accountNames: Map<UUID, String>,
    categoryNames: Map<CategoryId, String>,
    tagNames: Map<TagId, String>,
    amountQuery: TransactionAmountQuery? = TransactionAmountQuery.parse(query),
): Boolean {
    if (query.isBlank()) return true
    if (amountQuery?.matches(getFromValue()) == true || this is Transfer && amountQuery?.matches(toValue) == true) return true
    return listOfNotNull(title?.value, description?.value, accountNames[getFromAccount().value],
        getToAccount()?.value?.let(accountNames::get), categoryNames[category])
        .any { it.contains(query, ignoreCase = true) } ||
        tags.mapNotNull(tagNames::get).any { it.contains(query.removePrefix("#"), ignoreCase = true) && query != "#" }
}
