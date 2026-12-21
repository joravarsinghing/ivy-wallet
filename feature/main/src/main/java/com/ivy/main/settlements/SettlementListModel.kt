package com.ivy.main.settlements

import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.SettlementKind
import java.text.Collator
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.serialization.Serializable

@Serializable
internal enum class SettlementSort(val label: String) {
    DATE_NEWEST("Expense date · newest"),
    DATE_OLDEST("Expense date · oldest"),
    NAME_AZ("Name · A to Z"),
    NAME_ZA("Name · Z to A"),
    RECENTLY_ADDED("Recently added"),
    CUSTOM("Custom order"),
}

@Serializable
internal enum class SettlementGroup(val label: String, val claimOnly: Boolean = false) {
    NONE("None"),
    MONTH("Calendar month"),
    WEEK("Calendar week"),
    PAYER("Payer", claimOnly = true),
}

/** Local list-view preferences; never part of settlement records or wallet backups. */
@Serializable
internal data class SettlementListView(
    val id: String,
    val name: String,
    val claim: Boolean,
    val query: String = "",
    val tag: String? = null,
    val payer: String? = null,
    val category: String? = null,
    val month: String? = null,
    val group: SettlementGroup = SettlementGroup.NONE,
    val sort: SettlementSort = SettlementSort.DATE_NEWEST,
    val showSettled: Boolean = false,
)

internal const val MAX_SETTLEMENT_VIEW_NAME_LENGTH = 40

internal fun SettlementListView.sanitized(
    claim: Boolean,
    tagIds: Set<String>,
    categoryIds: Set<String>,
    months: Set<YearMonth>,
): SettlementListView {
    val normalizedGroup = when {
        sort == SettlementSort.CUSTOM -> SettlementGroup.NONE
        !claim && group == SettlementGroup.PAYER -> SettlementGroup.NONE
        else -> group
    }
    return copy(
        claim = claim,
        query = query.trim(),
        tag = tag?.takeIf { it in tagIds },
        payer = payer?.takeIf { claim },
        category = category?.takeIf { claim && it in categoryIds },
        month = month?.takeIf { runCatching { YearMonth.parse(it) }.getOrNull() in months },
        group = normalizedGroup,
    )
}

internal fun SettlementListView.matches(
    claim: Boolean,
    query: String,
    tag: String?,
    payer: String?,
    category: String?,
    month: String?,
    group: SettlementGroup,
    sort: SettlementSort,
    showSettled: Boolean,
): Boolean = this.claim == claim &&
    this.query == query.trim() &&
    this.tag == tag &&
    this.payer == payer?.takeIf { claim } &&
    this.category == category?.takeIf { claim } &&
    this.month == month &&
    this.group == group &&
    this.sort == sort &&
    this.showSettled == showSettled

internal data class SettlementEntry(
    val record: Settlement,
    val effectiveDate: LocalDate,
)

internal data class SettlementCurrencyTotal(val currency: String, val amount: Long)

internal data class SettlementGroupSection(
    val key: String,
    val title: String?,
    val entries: List<SettlementEntry>,
    val totals: List<SettlementCurrencyTotal>,
)

internal val Settlement.reimbursementPayer: String?
    get() = balances.firstOrNull()?.from.takeIf { kind == SettlementKind.REIMBURSEMENT }

internal fun Settlement.reimbursementExpenseDate(linkedExpenseDate: LocalDate?): LocalDate? =
    expenseDate?.let(LocalDate::parse) ?: linkedExpenseDate

internal fun Settlement.effectiveExpenseDate(
    linkedExpenseDate: LocalDate?,
    zone: ZoneId = ZoneId.systemDefault(),
): LocalDate = reimbursementExpenseDate(linkedExpenseDate)
    ?: Instant.ofEpochMilli(createdAt).atZone(zone).toLocalDate()

/** Resolves every record's displayed date once so filters, sort, and groups agree. */
internal fun List<Settlement>.withEffectiveDates(
    linkedExpenseDates: Map<String, LocalDate>,
    zone: ZoneId = ZoneId.systemDefault(),
): List<SettlementEntry> = map { record ->
    val linkedDate = record.transactionId?.let(linkedExpenseDates::get)
    SettlementEntry(record, record.effectiveExpenseDate(linkedDate, zone))
}

/** Retained for the reimbursement history helper and its existing tests. */
internal fun List<Settlement>.byReimbursementExpenseDate(
    linkedExpenseDates: Map<String, LocalDate>,
    zone: ZoneId = ZoneId.systemDefault(),
): List<Settlement> = withEffectiveDates(linkedExpenseDates, zone)
    .sortedWith(compareByDescending<SettlementEntry> { it.effectiveDate }
        .thenByDescending { it.record.createdAt }
        .thenBy { it.record.id })
    .map { it.record }

internal fun availableMonths(entries: List<SettlementEntry>, kind: SettlementKind): List<YearMonth> =
    entries.asSequence()
        .filter { it.record.kind == kind }
        .map { YearMonth.from(it.effectiveDate) }
        .distinct()
        .sortedDescending()
        .toList()

internal fun monthLabel(month: YearMonth, locale: Locale = Locale.getDefault()): String =
    month.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))

internal fun filterSettlementEntries(
    entries: List<SettlementEntry>,
    kind: SettlementKind,
    query: String,
    tagId: String?,
    payer: String?,
    categoryId: String?,
    month: YearMonth?,
    settled: Boolean?,
): List<SettlementEntry> {
    val claim = kind == SettlementKind.REIMBURSEMENT
    val needle = query.trim()
    return entries.filter { entry ->
        val record = entry.record
        record.kind == kind &&
            (settled == null || record.settled == settled) &&
            (tagId == null || tagId in record.tagIds) &&
            (!claim || payer == null || record.reimbursementPayer.equals(payer, ignoreCase = true)) &&
            (!claim || categoryId == null || record.categoryId == categoryId) &&
            (month == null || YearMonth.from(entry.effectiveDate) == month) &&
            (needle.isEmpty() ||
                record.title.contains(needle, ignoreCase = true) ||
                record.merchant?.contains(needle, ignoreCase = true) == true ||
                record.editableSearchNames().any { it.contains(needle, ignoreCase = true) })
    }
}

internal fun sortSettlementEntries(
    entries: List<SettlementEntry>,
    sort: SettlementSort,
    locale: Locale = Locale.getDefault(),
): List<SettlementEntry> {
    val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
    val byDateNewest = compareByDescending<SettlementEntry> { it.effectiveDate }
        .thenByDescending { it.record.createdAt }
        .thenBy { it.record.id }
    val byRecent = compareByDescending<SettlementEntry> { it.record.createdAt }.thenBy { it.record.id }
    val byName = Comparator<SettlementEntry> { left, right ->
        collator.compare(left.record.title.trim(), right.record.title.trim())
    }
    if (sort == SettlementSort.CUSTOM) {
        val arranged = entries.filter { it.record.orderNum != null }.sortedWith(
            compareBy<SettlementEntry> { it.record.orderNum ?: Double.MAX_VALUE }.then(byDateNewest),
        )
        val unarranged = entries.filter { it.record.orderNum == null }.sortedWith(byDateNewest)
        return arranged + unarranged
    }
    return when (sort) {
        SettlementSort.DATE_NEWEST -> entries.sortedWith(byDateNewest)
        SettlementSort.DATE_OLDEST -> entries.sortedWith(compareBy<SettlementEntry> { it.effectiveDate }
            .thenBy { it.record.createdAt }.thenBy { it.record.id })
        SettlementSort.NAME_AZ -> entries.sortedWith(byName.then(byDateNewest))
        SettlementSort.NAME_ZA -> entries.sortedWith(byName.reversed().then(byDateNewest))
        SettlementSort.RECENTLY_ADDED -> entries.sortedWith(byRecent)
        SettlementSort.CUSTOM -> error("Handled above")
    }
}

/**
 * Reorders only the currently visible subset while every other record keeps its position.
 * [baseOrder] and [visibleOrder] contain unique record IDs; visible IDs must be a subset.
 */
internal fun mergeCustomOrder(baseOrder: List<String>, visibleOrder: List<String>): List<String> {
    require(baseOrder.distinct().size == baseOrder.size) { "Base order contains duplicate records." }
    require(visibleOrder.distinct().size == visibleOrder.size) { "Visible order contains duplicate records." }
    val visible = visibleOrder.toSet()
    require(visible.all { it in baseOrder }) { "Visible order contains an unlisted record." }
    val replacement = ArrayDeque(visibleOrder)
    return baseOrder.map { id -> if (id in visible) replacement.removeFirst() else id }
}

internal fun availableGroups(claim: Boolean): List<SettlementGroup> =
    SettlementGroup.entries.filter { claim || !it.claimOnly }

internal fun groupSettlementEntries(
    entries: List<SettlementEntry>,
    group: SettlementGroup,
    sort: SettlementSort,
    claim: Boolean,
    locale: Locale = Locale.getDefault(),
): List<SettlementGroupSection> {
    if (group == SettlementGroup.NONE || (group == SettlementGroup.PAYER && !claim)) {
        return listOf(section("all", title = null, entries = entries))
    }
    val oldestFirst = sort == SettlementSort.DATE_OLDEST
    return when (group) {
        SettlementGroup.NONE -> listOf(section("all", null, entries))
        SettlementGroup.MONTH -> {
            val grouped = entries.groupBy { YearMonth.from(it.effectiveDate) }
            val months = grouped.keys.sortedWith(if (oldestFirst) compareBy { it } else compareByDescending { it })
            months.map { month ->
                section("month:$month", monthLabel(month, locale), grouped.getValue(month))
            }
        }
        SettlementGroup.WEEK -> {
            val firstDay = WeekFields.of(locale).firstDayOfWeek
            val grouped = entries.groupBy { weekStart(it.effectiveDate, firstDay) }
            val starts = grouped.keys.sortedWith(if (oldestFirst) compareBy { it } else compareByDescending { it })
            starts.map { start ->
                section("week:$start", weekLabel(start, locale), grouped.getValue(start))
            }
        }
        SettlementGroup.PAYER -> {
            val grouped = entries.groupBy { it.record.reimbursementPayer?.trim()?.lowercase(Locale.ROOT).orEmpty() }
            grouped.keys.sortedWith(compareBy { it }).map { key ->
                val label = grouped.getValue(key).first().record.reimbursementPayer?.trim().orEmpty()
                    .ifBlank { "No payer" }
                section("payer:$key", label, grouped.getValue(key))
            }
        }
    }
}

private fun section(key: String, title: String?, entries: List<SettlementEntry>): SettlementGroupSection {
    val totals = entries.groupBy { it.record.currency }
        .map { (currency, rows) -> SettlementCurrencyTotal(currency, rows.sumOf { it.record.total }) }
        .sortedBy { it.currency }
    return SettlementGroupSection(key, title, entries, totals)
}

internal fun weekStart(date: LocalDate, firstDay: DayOfWeek): LocalDate =
    date.with(TemporalAdjusters.previousOrSame(firstDay))

internal fun weekLabel(start: LocalDate, locale: Locale = Locale.getDefault()): String {
    val end = start.plusDays(6)
    val monthDay = DateTimeFormatter.ofPattern("MMM d", locale)
    return when {
        start == end -> start.format(DateTimeFormatter.ofPattern("MMM d, yyyy", locale))
        start.year == end.year && start.month == end.month ->
            "${start.format(monthDay)} – ${end.dayOfMonth}, ${start.year}"
        start.year == end.year -> "${start.format(monthDay)} – ${end.format(monthDay)}, ${end.year}"
        else -> "${start.format(DateTimeFormatter.ofPattern("MMM d, yyyy", locale))} – " +
            end.format(DateTimeFormatter.ofPattern("MMM d, yyyy", locale))
    }
}

internal fun Settlement.editableSearchNames(): List<String> =
    listOfNotNull(selfName, payer) + balances.flatMap { listOfNotNull(it.from, it.to) } + splitShares.mapNotNull { it.person }
