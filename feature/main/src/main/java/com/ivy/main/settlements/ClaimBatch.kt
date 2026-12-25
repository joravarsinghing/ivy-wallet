package com.ivy.main.settlements

import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.SettlementKind
import com.ivy.data.settlements.SettlementPayment
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

internal enum class RepeatFrequency(val label: String) {
    DAILY("Every day"),
    SELECTED_DAYS("Selected days"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
}

internal const val MAX_REPEAT_CLAIMS = 366
internal const val MAX_TAG_NAME_LENGTH = 40

internal enum class BulkClaimStatusAction {
    MARK_SUBMITTED,
    MARK_NOT_SUBMITTED,
    RECORD_FULL_REIMBURSEMENT,
}

internal fun normalizeTagName(raw: String): String =
    raw.trim().take(MAX_TAG_NAME_LENGTH).lowercase(java.util.Locale.getDefault())

internal fun updateClaimTagIds(current: Set<String>, changes: Set<String>, add: Boolean): Set<String> =
    if (add) current + changes else current - changes

internal fun Settlement.withSubmittedState(submitted: Boolean): Settlement =
    if (kind != SettlementKind.REIMBURSEMENT || settled) this else copy(submitted = submitted)

/**
 * Records the remaining incoming claim balance as a payment tracked outside accounts.
 * Account balances and bank transactions are untouched; any separate balance you owe stays open.
 */
internal fun Settlement.withFullReimbursementRecorded(): Settlement {
    if (kind != SettlementKind.REIMBURSEMENT) return this
    val balances = balances.toMutableList()
    val claim = balances.firstOrNull() ?: return this
    if (claim.from != null && claim.outstanding > 0L) {
        balances[0] = claim.copy(payments = claim.payments + SettlementPayment(claim.outstanding))
    }
    return copy(balances = balances, submitted = true)
}

internal fun Settlement.statusLabel(): String = when {
    kind == SettlementKind.SHARED_BILL -> if (settled) "Settled" else "Open"
    settled || balances.firstOrNull()?.outstanding == 0L -> "Reimbursed"
    submitted -> "Submitted"
    else -> "To submit"
}

internal val DEFAULT_SELECTED_DAYS: Set<DayOfWeek> = linkedSetOf(
    DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY,
)

internal val WEEKDAY_PRESET: Set<DayOfWeek> = linkedSetOf(
    DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY,
)

internal val WEEKEND_PRESET: Set<DayOfWeek> = linkedSetOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

internal data class RepeatPlan(
    val dates: List<LocalDate>,
    val duplicateDates: List<LocalDate>,
    val error: String?,
) {
    val isValid: Boolean get() = error == null && dates.isNotEmpty()
}

/** Generates at most [cap] matching dates in [start]..[end], inclusive. */
internal fun repeatDates(
    start: LocalDate,
    end: LocalDate,
    frequency: RepeatFrequency,
    cap: Int = MAX_REPEAT_CLAIMS + 1,
    excludeDate: LocalDate? = null,
    selectedDays: Set<DayOfWeek> = DEFAULT_SELECTED_DAYS,
): List<LocalDate> {
    require(cap > 0)
    if (end.isBefore(start)) return emptyList()
    val result = ArrayList<LocalDate>()
    var current = start
    while (!current.isAfter(end) && result.size < cap) {
        val matched = when (frequency) {
            RepeatFrequency.DAILY -> true
            RepeatFrequency.SELECTED_DAYS -> current.dayOfWeek in selectedDays
            RepeatFrequency.WEEKLY, RepeatFrequency.MONTHLY -> true
        }
        if (matched && current != excludeDate) result += current
        current = when (frequency) {
            RepeatFrequency.DAILY, RepeatFrequency.SELECTED_DAYS -> current.plusDays(1)
            RepeatFrequency.WEEKLY -> current.plusWeeks(1)
            RepeatFrequency.MONTHLY -> {
                val next = YearMonth.from(current).plusMonths(1)
                next.atDay(minOf(start.dayOfMonth, next.lengthOfMonth()))
            }
        }
    }
    return result
}

internal fun repeatPlan(
    source: Settlement,
    start: LocalDate,
    end: LocalDate,
    frequency: RepeatFrequency,
    existing: List<SettlementEntry>,
    excludeDate: LocalDate? = null,
    selectedDays: Set<DayOfWeek> = DEFAULT_SELECTED_DAYS,
): RepeatPlan {
    if (end.isBefore(start)) {
        return RepeatPlan(emptyList(), emptyList(), "End date must be on or after the start date.")
    }
    if (frequency == RepeatFrequency.SELECTED_DAYS && selectedDays.isEmpty()) {
        return RepeatPlan(emptyList(), emptyList(), "Choose at least one day of the week.")
    }
    val generated = repeatDates(start, end, frequency, excludeDate = excludeDate, selectedDays = selectedDays)
    if (generated.size > MAX_REPEAT_CLAIMS) {
        return RepeatPlan(emptyList(), emptyList(), "Choose a range with $MAX_REPEAT_CLAIMS matching dates or fewer.")
    }
    if (generated.isEmpty()) {
        val matchedOnlyExcludedDate = excludeDate != null &&
            !repeatDates(start, end, frequency, cap = 1, selectedDays = selectedDays).isEmpty()
        return RepeatPlan(
            emptyList(),
            emptyList(),
            if (matchedOnlyExcludedDate) {
                "Only the original claim’s date matched. Choose a later end date."
            } else {
                "No dates match this schedule."
            },
        )
    }
    val title = source.title.trim()
    val payer = source.reimbursementPayer?.trim()
    val duplicates = generated.filter { date ->
        existing.any { entry ->
            val record = entry.record
            record.kind == SettlementKind.REIMBURSEMENT &&
                entry.effectiveDate == date &&
                record.title.trim().equals(title, ignoreCase = true) &&
                record.reimbursementPayer?.trim().equals(payer, ignoreCase = true)
        }
    }
    return RepeatPlan(generated, duplicates, error = null)
}

/**
 * A new independent reimbursement: no payments, due dates, transaction links, or submission
 * state are carried over. The caller decides the initial expense date and creation time.
 */
internal fun Settlement.asNewClaim(
    expenseDate: String? = this.expenseDate,
    createdAt: Long = System.currentTimeMillis(),
): Settlement {
    require(kind == SettlementKind.REIMBURSEMENT) { "Only reimbursements can be copied here." }
    val clone = copy(
        id = UUID.randomUUID().toString(),
        createdAt = createdAt,
        expenseDate = expenseDate,
        balances = balances.map { it.copy(payments = emptyList(), dueOn = null) },
        transactionId = null,
        submitted = false,
        orderNum = null,
    )
    clone.validate()
    return clone
}

internal fun buildRepeatClaims(
    source: Settlement,
    dates: List<LocalDate>,
    now: Long = System.currentTimeMillis(),
): List<Settlement> {
    require(source.kind == SettlementKind.REIMBURSEMENT) { "Only reimbursements can be repeated here." }
    require(dates.size in 1..MAX_REPEAT_CLAIMS) { "Choose between 1 and $MAX_REPEAT_CLAIMS dates." }
    require(dates.distinct().size == dates.size) { "Each repeat date must be unique." }
    return dates.mapIndexed { index, date -> source.asNewClaim(date.toString(), now + index) }
}

internal fun repeatTotalMinor(source: Settlement, count: Int): Long? =
    runCatching { Math.multiplyExact(source.total, count.toLong()) }.getOrNull()
