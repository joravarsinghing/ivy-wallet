package com.ivy.home

import com.ivy.base.model.TransactionType
import com.ivy.base.time.TimeProvider
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.datastore.IvyDataStore
import com.ivy.data.repository.GoalRepository
import com.ivy.data.db.dao.read.ExchangeRatesDao
import com.ivy.data.settlements.SettlementRepository
import com.ivy.data.settlements.scheduledPayments
import com.ivy.data.settlements.settlementCurrencyScale
import com.ivy.domain.usecase.cashflow.CashflowForecastRequest
import com.ivy.domain.usecase.cashflow.ForecastReservation
import com.ivy.domain.usecase.cashflow.PlannedCashflowEntry
import com.ivy.domain.usecase.cashflow.PlannedCashflowType
import com.ivy.domain.usecase.cashflow.calculateCashflowForecast
import com.ivy.domain.usecase.exchange.ExchangeRateFreshness
import com.ivy.legacy.datamodel.Account
import com.ivy.wallet.domain.action.account.CalcAccBalanceAct
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.math.MathContext
import javax.inject.Inject

/**
 * Read-only Home adapter for the Money Coming Up forecast.
 *
 * It reads outstanding scheduled occurrences, goal allocations, and tracked settlements. It never generates,
 * settles, deletes, or saves transactions.
 */
class MoneyComingUpAdapter @Inject constructor(
    private val transactionDao: TransactionDao,
    private val goalRepository: GoalRepository,
    private val timeProvider: TimeProvider,
    private val settlements: SettlementRepository,
    private val exchangeRatesDao: ExchangeRatesDao,
    private val dataStore: IvyDataStore,
) {
    suspend fun load(
        baseCurrency: String,
        accounts: List<Account>,
        accountBalances: List<CalcAccBalanceAct.Output>,
    ): MoneyComingUpState {
        return try {
            val openingDate = timeProvider.localDateNow()
            val zone = timeProvider.getZoneId()
            val endExclusive = openingDate.plusDays(30)
            val walletAccounts = accounts.filter { !it.isDeleted }.associateBy { it.id }
            val included = walletAccounts.values.filter { it.includeInBalance }.map { it.id }.toSet()
            val omittedCurrencies = mutableSetOf<String>()
            val referenceCurrencies = mutableSetOf<String>()
            val rates = mutableMapOf<String, BigDecimal?>()
            suspend fun convert(value: BigDecimal, currency: String): BigDecimal? {
                if (currency.equals(baseCurrency, ignoreCase = true) || value.signum() == 0) return value
                if (currency !in rates) {
                    val row = exchangeRatesDao.findByBaseCurrencyAndCurrency(baseCurrency, currency)
                    if (row != null && !row.manualOverride) referenceCurrencies.add(currency)
                    rates[currency] = row?.rate
                        ?.takeIf { it.isFinite() && it > 0 }?.let(BigDecimal::valueOf)
                }
                val rate = rates[currency]
                if (rate == null) omittedCurrencies.add(currency)
                return rate?.let { value.divide(it, MathContext.DECIMAL128) }
            }

            val balancesById = accountBalances.associateBy { it.account.id.value }
            val accountBalancesInBase = included.mapNotNull { id ->
                val balance = balancesById[id]?.balance ?: return@mapNotNull null
                convert(balance, walletAccounts.getValue(id).currency ?: baseCurrency)?.let { id.toString() to it }
            }.toMap()

            // Use persisted occurrences rather than regenerating rules: this respects paid, skipped,
            // deleted and individually edited entries, and includes standalone scheduled transactions.
            val entries = (transactionDao.findScheduledByType(TransactionType.EXPENSE) +
                transactionDao.findScheduledByType(TransactionType.INCOME)).mapNotNull { transaction ->
                val date = forecastDueDate(transaction, openingDate, endExclusive, zone) ?: return@mapNotNull null
                if (transaction.accountId !in included) return@mapNotNull null
                if (!transaction.amount.isFinite() || transaction.amount <= 0) return@mapNotNull null
                val currency = walletAccounts.getValue(transaction.accountId).currency ?: baseCurrency
                val amount = convert(BigDecimal.valueOf(transaction.amount), currency) ?: return@mapNotNull null
                PlannedCashflowEntry(
                    id = transaction.id.toString(), date = date,
                    type = if (transaction.type == TransactionType.INCOME) PlannedCashflowType.INCOME
                    else PlannedCashflowType.EXPENSE,
                    amount = amount, accountId = transaction.accountId.toString(),
                    // A scheduled deposit is expected, but the existing model has no confirmation flag.
                    isConfirmed = transaction.type == TransactionType.EXPENSE,
                )
            }

            val goalReservations = goalRepository.findActiveGoals()
                .flatMap { goal -> goalRepository.findAllocations(goal.id) }
                .mapNotNull { allocation ->
                    val account = walletAccounts[allocation.accountId]?.takeIf { it.id in included }
                        ?: return@mapNotNull null
                    val amount = convert(BigDecimal.valueOf(allocation.reservedAmount), account.currency ?: baseCurrency)
                        ?: return@mapNotNull null
                    ForecastReservation(amount, accountId = account.id.toString())
                }

            val sharedRecords = settlements.read()
            val committed = sharedRecords.associate { record ->
                record.id to BigDecimal.valueOf(
                    settlements.committedMinorUnits(record, included), settlementCurrencyScale(record.currency)
                )
            }
            val sharedReservations = sharedRecords.sumOf { record ->
                convert(committed.getValue(record.id), record.currency) ?: BigDecimal.ZERO
            }
            val payerByRecord = sharedRecords.associate { it.id to it.payer }
            val remainingCommitments = committed.toMutableMap()
            val scheduled = sharedRecords.scheduledPayments()
                .filter { it.date.isBefore(endExclusive) }
                .mapNotNull { payment ->
                    val reserved = if (payerByRecord[payment.recordId] == payment.payee) {
                        val available = remainingCommitments.getValue(payment.recordId)
                        val applied = payment.amount.min(available)
                        remainingCommitments[payment.recordId] = available.subtract(applied)
                        applied
                    } else BigDecimal.ZERO
                    val amount = convert(payment.amount.subtract(reserved), payment.currency)
                        ?: return@mapNotNull null
                    if (amount.signum() == 0) null else PlannedCashflowEntry(
                        id = "shared:${payment.recordId}:${payment.balanceIndex}",
                        date = maxOf(openingDate, payment.date),
                        type = PlannedCashflowType.EXPENSE,
                        amount = amount,
                    )
                }

            val providerDate = if (referenceCurrencies.isEmpty()) null else {
                val metadata = dataStore.data.first()
                metadata[ExchangeRateFreshness.providerDate]
                    .takeIf { metadata[ExchangeRateFreshness.base] == baseCurrency }
                    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            }
            summarizeMoneyComingUp(
                openingDate = openingDate,
                openingBalance = accountBalancesInBase.values.sumOf { it },
                reservations = sharedReservations,
                entries = entries + scheduled,
                goalReservations = goalReservations,
                accountBalances = accountBalancesInBase,
                accountNames = walletAccounts.mapKeys { it.key.toString() }.mapValues { it.value.name },
                missingInputs = buildList {
                    if (omittedCurrencies.isNotEmpty()) {
                        add("Missing exchange rates: ${omittedCurrencies.sorted().joinToString()}.")
                    }
                    if (included.any { it !in balancesById }) add("Some included account balances are unavailable.")
                    if (referenceCurrencies.isNotEmpty() && (providerDate == null ||
                            providerDate !in openingDate.minusDays(3)..openingDate)
                    ) add("Some cached exchange rates are stale or undated. Review the rates before relying on the forecast.")
                },
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            MoneyComingUpState(
                status = MoneyComingUpStatus.ERROR,
                errorMessage = error.message ?: "The forecast could not be loaded.",
            )
        }
    }

}

internal fun forecastDueDate(
    transaction: TransactionEntity,
    openingDate: LocalDate,
    endExclusive: LocalDate,
    zone: ZoneId,
): LocalDate? {
    if (transaction.isDeleted || transaction.dateTime != null || transaction.type == TransactionType.TRANSFER) return null
    val due = transaction.dueDate?.atZone(zone)?.toLocalDate() ?: return null
    if (due >= endExclusive || (due < openingDate && transaction.type == TransactionType.INCOME)) return null
    return maxOf(openingDate, due)
}

internal fun summarizeMoneyComingUp(
    openingDate: LocalDate,
    openingBalance: BigDecimal,
    reservations: BigDecimal,
    entries: List<PlannedCashflowEntry>,
    goalReservations: List<ForecastReservation> = emptyList(),
    accountBalances: Map<String, BigDecimal> = emptyMap(),
    accountNames: Map<String, String> = emptyMap(),
    missingInputs: List<String> = emptyList(),
): MoneyComingUpState {
    val forecast = calculateCashflowForecast(
        CashflowForecastRequest(
            openingDate = openingDate,
            openingBalance = openingBalance,
            reservations = goalReservations + ForecastReservation(reservations),
            plannedEntries = entries,
            accountOpeningBalances = accountBalances,
            missingInputs = missingInputs,
        )
    )
    val firstShortfall = listOfNotNull(forecast.accountShortfalls.firstOrNull(), forecast.firstShortfall)
        .minByOrNull { it.date }

    return MoneyComingUpState(
        status = if (entries.isEmpty()) MoneyComingUpStatus.EMPTY else MoneyComingUpStatus.CONTENT,
        currentAvailable = forecast.openingBalanceAfterReservations,
        upcomingIncome = forecast.plannedIncome,
        upcomingExpenses = forecast.plannedExpenses,
        lowestProjectedAvailable = forecast.lowestProjectedBalance,
        shortfall = firstShortfall?.amount ?: BigDecimal.ZERO,
        safeToSpend = forecast.safeToSpend,
        firstShortfallDate = firstShortfall?.date,
        shortfallAccount = firstShortfall?.accountId?.let(accountNames::get),
        canEstimateSpendability = missingInputs.isEmpty(),
        disclosures = forecast.disclosures.toImmutableList(),
        projection = forecast,
        events = entries.sortedBy { it.date }.map { entry ->
            MoneyComingUpEvent(
                date = entry.date,
                type = entry.type,
                amount = entry.amount,
            )
        }.toImmutableList(),
    )
}
