package com.ivy.domain.usecase.cashflow

import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate

/** The only entry kinds that participate in a Money Coming Up forecast. */
enum class PlannedCashflowType {
    INCOME,
    EXPENSE,
}

/** A future, planned cashflow entry. Ledger transactions are intentionally not accepted here. */
data class PlannedCashflowEntry(
    val id: String,
    val date: LocalDate,
    val type: PlannedCashflowType,
    val amount: BigDecimal,
    val accountId: String? = null,
    val isConfirmed: Boolean = true,
    val label: String? = null,
)

/**
 * Money already reserved at forecast opening. It is deducted once, before daily movements.
 * Explicit [id] values deduplicate the same commitment so it cannot be counted twice.
 */
data class ForecastReservation(
    val amount: BigDecimal,
    val id: String = "",
    val accountId: String? = null,
) {
    init {
        require(amount.signum() >= 0) { "Forecast reservations cannot be negative" }
    }
}

data class CashflowForecastRequest(
    val openingDate: LocalDate,
    val openingBalance: BigDecimal,
    val reservations: List<ForecastReservation> = emptyList(),
    val plannedEntries: List<PlannedCashflowEntry> = emptyList(),
    /** Defaults to the established 30-day Home forecast. Other planning horizons opt in. */
    val windowDays: Int = CASHFLOW_FORECAST_DAYS,
    /** Optional opening balances by account for account-specific liquidity shortfalls. */
    val accountOpeningBalances: Map<String, BigDecimal> = emptyMap(),
    /** Explicit disclosures when a forecast lacks a material input. */
    val missingInputs: List<String> = emptyList(),
) {
    init {
        require(windowDays in 1..3660) { "Forecast window must be between 1 and 3660 days" }
    }
}

data class CashflowForecastDay(
    val date: LocalDate,
    val plannedIncome: BigDecimal,
    val plannedExpenses: BigDecimal,
    val netChange: BigDecimal,
    val closingBalance: BigDecimal,
)

data class ForecastShortfall(
    val date: LocalDate,
    /** Positive amount needed to bring the projected balance back to zero. */
    val amount: BigDecimal,
    val accountId: String? = null,
)

/** A read-only projection. Building it never writes to the ledger or any other store. */
data class CashflowForecast(
    val openingDate: LocalDate,
    val closingDate: LocalDate,
    val openingBalance: BigDecimal,
    val reservationsDeductedAtOpening: BigDecimal,
    val openingBalanceAfterReservations: BigDecimal,
    val plannedIncome: BigDecimal,
    val plannedExpenses: BigDecimal,
    val endingBalance: BigDecimal,
    val days: List<CashflowForecastDay>,
    val windowDays: Int = CASHFLOW_FORECAST_DAYS,
    /** Accessible balance less protected funds and valid commitments. May be negative. */
    val availableNow: BigDecimal = openingBalanceAfterReservations,
    /** Lowest projected available balance across the window, floored at zero. */
    val safeToSpend: BigDecimal = BigDecimal.ZERO,
    val lowestProjectedBalance: BigDecimal = endingBalance,
    val firstShortfall: ForecastShortfall? = null,
    val accountShortfalls: List<ForecastShortfall> = emptyList(),
    val isIncomplete: Boolean = false,
    val disclosures: List<String> = emptyList(),
)

typealias MoneyComingUpForecastRequest = CashflowForecastRequest
typealias MoneyComingUpForecast = CashflowForecast

const val CASHFLOW_FORECAST_DAYS: Int = 30

/**
 * Builds the forecast window [openingDate, openingDate + windowDays - 1].
 *
 * Only explicitly supplied planned income and planned expenses are included. The
 * opening reservation total is subtracted once; it is not subtracted again from
 * each daily balance. If explicit reservation IDs repeat, the duplicate is ignored.
 */
fun calculateCashflowForecast(request: CashflowForecastRequest): CashflowForecast {
    require(request.plannedEntries.map { it.id }.toSet().size == request.plannedEntries.size) {
        "Planned cashflow entry IDs must be unique"
    }
    request.plannedEntries.forEach(::requireValidPlannedEntry)
    request.reservations.forEach(::requireValidReservation)
    val effectiveReservations = deduplicateReservations(request.reservations)
    val windowDays = request.windowDays
    val windowEndExclusive = request.openingDate.plusDays(windowDays.toLong())
    val windowEntries = request.plannedEntries.filter { entry ->
        !entry.date.isBefore(request.openingDate) && entry.date.isBefore(windowEndExclusive)
    }
    val disclosures = buildList {
        addAll(request.missingInputs.filter { it.isNotBlank() })
        if (windowEntries.any { !it.isConfirmed }) {
            add("Some planned movements are unconfirmed estimates.")
        }
    }.distinct()
    val entriesByDate = windowEntries
        .sortedWith(compareBy<PlannedCashflowEntry>({ it.date }, { it.id }))
        .groupBy { it.date }

    val reservations = effectiveReservations.fold(BigDecimal.ZERO) { total, reservation ->
        total.add(reservation.amount)
    }
    val openingAfter = request.openingBalance.subtract(reservations)
    var closingBalance = openingAfter
    var conservativeBalance = openingAfter
    var lowest = openingAfter
    var firstShortfall: ForecastShortfall? = if (openingAfter.signum() < 0) {
        ForecastShortfall(
            date = request.openingDate,
            amount = openingAfter.negate(),
        )
    } else null

    val days = (0 until windowDays).map { offset ->
        val date = request.openingDate.plusDays(offset.toLong())
        val entries = entriesByDate[date].orEmpty()
        val income = entries
            .filter { it.type == PlannedCashflowType.INCOME }
            .fold(BigDecimal.ZERO) { total, entry -> total.add(entry.amount) }
        val expenses = entries
            .filter { it.type == PlannedCashflowType.EXPENSE }
            .fold(BigDecimal.ZERO) { total, entry -> total.add(entry.amount) }
        val netChange = income.subtract(expenses)
        closingBalance = closingBalance.add(netChange)
        conservativeBalance = conservativeBalance.add(
            entries.filter { it.type == PlannedCashflowType.INCOME && it.isConfirmed }.sumOf { it.amount },
        ).subtract(expenses)
        if (conservativeBalance < lowest) lowest = conservativeBalance
        if (firstShortfall == null && conservativeBalance.signum() < 0) {
            firstShortfall = ForecastShortfall(date, conservativeBalance.negate())
        }

        CashflowForecastDay(
            date = date,
            plannedIncome = income,
            plannedExpenses = expenses,
            netChange = netChange,
            closingBalance = closingBalance,
        )
    }

    val accountShortfalls = calculateAccountShortfalls(request, effectiveReservations, windowEntries)

    return CashflowForecast(
        openingDate = request.openingDate,
        closingDate = request.openingDate.plusDays((windowDays - 1).toLong()),
        openingBalance = request.openingBalance,
        reservationsDeductedAtOpening = reservations,
        openingBalanceAfterReservations = openingAfter,
        plannedIncome = days.fold(BigDecimal.ZERO) { total, day -> total.add(day.plannedIncome) },
        plannedExpenses = days.fold(BigDecimal.ZERO) { total, day -> total.add(day.plannedExpenses) },
        endingBalance = closingBalance,
        days = days,
        windowDays = windowDays,
        availableNow = openingAfter,
        safeToSpend = lowest.max(BigDecimal.ZERO),
        lowestProjectedBalance = lowest,
        firstShortfall = firstShortfall,
        accountShortfalls = accountShortfalls,
        isIncomplete = disclosures.isNotEmpty(),
        disclosures = disclosures,
    )
}

fun forecastMoneyComingUp(request: MoneyComingUpForecastRequest): MoneyComingUpForecast =
    calculateCashflowForecast(request)

/** Balance less already-reserved commitments, without double counting duplicate reservation IDs. */
fun availableNow(
    balance: BigDecimal,
    reservations: List<ForecastReservation>,
): BigDecimal = balance.subtract(
    deduplicateReservations(reservations).fold(BigDecimal.ZERO) { total, item -> total.add(item.amount) }
)

private fun deduplicateReservations(reservations: List<ForecastReservation>): List<ForecastReservation> {
    val seen = mutableSetOf<String>()
    return reservations.filter { reservation ->
        reservation.id.isBlank() || seen.add(reservation.id)
    }
}

private fun calculateAccountShortfalls(
    request: CashflowForecastRequest,
    reservations: List<ForecastReservation>,
    windowEntries: List<PlannedCashflowEntry>,
): List<ForecastShortfall> {
    if (request.accountOpeningBalances.isEmpty()) return emptyList()
    val results = mutableListOf<ForecastShortfall>()
    val byAccount = windowEntries.groupBy { it.accountId }
    request.accountOpeningBalances.forEach { (accountId, opening) ->
        val accountReservations = reservations
            .filter { it.accountId == accountId }
            .fold(BigDecimal.ZERO) { total, item -> total.add(item.amount) }
        var balance = opening.subtract(accountReservations)
        if (balance.signum() < 0) {
            results += ForecastShortfall(request.openingDate, balance.negate(), accountId)
            return@forEach
        }
        val accountEntries = byAccount[accountId].orEmpty()
            .sortedWith(compareBy({ it.date }, { it.id }))
            .groupBy { it.date }
        var offset = 0
        while (offset < request.windowDays) {
            val date = request.openingDate.plusDays(offset.toLong())
            accountEntries[date].orEmpty().forEach { entry ->
                when {
                    entry.type == PlannedCashflowType.EXPENSE -> balance = balance.subtract(entry.amount)
                    entry.isConfirmed -> balance = balance.add(entry.amount)
                }
            }
            if (balance.signum() < 0) {
                results += ForecastShortfall(date, balance.negate(), accountId)
                return@forEach
            }
            offset++
        }
    }
    return results.sortedWith(compareBy({ it.date }, { it.accountId ?: "" }))
}

private fun requireValidPlannedEntry(entry: PlannedCashflowEntry) {
    require(entry.id.isNotBlank()) { "Planned cashflow entry ID is required" }
    require(entry.amount.signum() > 0) { "Planned cashflow amount must be positive" }
}

private fun requireValidReservation(reservation: ForecastReservation) {
    require(reservation.amount.signum() >= 0) { "Forecast reservations cannot be negative" }
}

/** Boundary helper for callers that still hold a legacy Double amount. */
fun legacyForecastAmount(amount: Double): BigDecimal =
    BigDecimal.valueOf(amount).round(MathContext.DECIMAL128)
