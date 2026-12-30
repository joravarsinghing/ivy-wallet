package com.ivy.widget.home

import android.content.Context
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.legacy.Transaction
import com.ivy.base.model.TransactionType
import com.ivy.base.time.TimeConverter
import com.ivy.base.time.TimeProvider
import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.CategoryDao
import com.ivy.data.db.dao.read.ExchangeRatesDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.model.Account as DomainAccount
import com.ivy.data.repository.AccountRepository
import com.ivy.data.repository.GoalRepository
import com.ivy.data.repository.SavedAnalyticsRepository
import com.ivy.data.settlements.SettlementRepository
import com.ivy.data.settlements.scheduledPayments
import com.ivy.data.settlements.settlementCurrencyScale
import com.ivy.domain.usecase.cashflow.CashflowForecastRequest
import com.ivy.domain.usecase.cashflow.ForecastReservation
import com.ivy.domain.usecase.cashflow.PlannedCashflowEntry
import com.ivy.domain.usecase.cashflow.PlannedCashflowType
import com.ivy.domain.usecase.cashflow.calculateCashflowForecast
import com.ivy.domain.usecase.financialhealth.SafetyNetUseCase
import com.ivy.legacy.datamodel.Account
import com.ivy.wallet.domain.pure.transaction.isWalletCashFlowTransaction
import com.ivy.security.AuthSessionController
import com.ivy.wallet.domain.action.account.CalcAccBalanceAct
import com.ivy.wallet.domain.action.settings.SettingsAct
import com.ivy.wallet.domain.action.transaction.HistoryWithDateDivsAct
import com.ivy.wallet.domain.action.wallet.CalcWalletBalanceAct
import com.ivy.wallet.domain.pure.data.ClosedTimeRange
import com.ivy.wallet.io.persistence.datastore.IvyDataStore
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

internal class HomeWidgetRepository @Inject constructor(
    private val settingsAct: SettingsAct,
    private val accountRepository: AccountRepository,
    private val calcAccBalanceAct: CalcAccBalanceAct,
    private val calcWalletBalanceAct: CalcWalletBalanceAct,
    private val history: HistoryWithDateDivsAct,
    private val categoryDao: CategoryDao,
    private val transactionDao: TransactionDao,
    private val accountDao: AccountDao,
    private val exchangeRatesDao: ExchangeRatesDao,
    private val goalRepository: GoalRepository,
    private val settlements: SettlementRepository,
    private val savedAnalytics: SavedAnalyticsRepository,
    private val safetyNetUseCase: SafetyNetUseCase,
    private val sharedPrefs: SharedPrefs,
    private val authSession: AuthSessionController,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
    private val dataStore: IvyDataStore,
) {
    fun isHidden(): Boolean = authSession.locked.value != false || authSession.settings.value.enabled ||
        authSession.storageError.value != null ||
        sharedPrefs.getBoolean(SharedPrefs.APP_LOCK_ENABLED, false) ||
        sharedPrefs.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false)

    suspend fun load(settings: HomeWidgetSettings, defaultCard: HomeWidgetCardId): HomeWidgetData {
        val card = settings.cardId ?: defaultCard
        if (isHidden()) return HomeWidgetData.HiddenBySecurity
        val visible = try {
            HomeWidgetSharedPreferences.visibleCardIds(dataStore)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            HomeWidgetSharedPreferences.allCardIds
        }
        if (card.stableId !in visible) return HomeWidgetData.HiddenOnHome(card)

        return try {
            build(card, settings.range)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            HomeWidgetData.Unavailable
        }
    }

    private suspend fun build(card: HomeWidgetCardId, range: HomeWidgetRange): HomeWidgetData.Ready {
        val base = settingsAct(Unit).baseCurrency.uppercase()
        val accounts = accountRepository.findAll()
        val included = accounts.filter { it.includeInBalance }
        val accountById = accounts.associateBy { it.id.value }
        val allowedIds = included.mapTo(hashSetOf()) { it.id.value }
        val rateCache = mutableMapOf<String, BigDecimal?>()
        suspend fun toBase(amount: BigDecimal, currency: String?): BigDecimal? {
            val code = currency?.uppercase()?.takeIf { it.isNotBlank() } ?: base
            if (code == base || amount.signum() == 0) return amount
            if (code !in rateCache) {
                val rate = exchangeRatesDao.findByBaseCurrencyAndCurrency(base, code)?.rate
                    ?.takeIf { it.isFinite() && it > 0 }?.let(BigDecimal::valueOf)
                rateCache[code] = rate
            }
            // Never combine an unconverted foreign amount into a base-currency total.
            // Missing or invalid rates drop the row, matching CalcWalletBalanceAct.
            return rateCache[code]?.let { amount.divide(it, MathContext.DECIMAL128) }
        }
        fun closedRange(from: LocalDate, through: LocalDate): ClosedTimeRange = with(timeConverter) {
            ClosedTimeRange(
                from.atStartOfDay().toUTC(),
                through.plusDays(1).atStartOfDay().toUTC().minusNanos(1),
            )
        }
        suspend fun periodTransactions(from: LocalDate, through: LocalDate): List<Pair<Transaction, BigDecimal>> {
            val nonPersonal = settlements.nonPersonalCashflowIds()
            val items = history(HistoryWithDateDivsAct.Input(closedRange(from, through), base))
            return items.filterIsInstance<Transaction>()
                .filter { !it.isDeleted && it.accountId in allowedIds && it.id !in nonPersonal }
                .filter(::isWalletCashFlowTransaction)
                .mapNotNull { transaction ->
                    toBase(transaction.amount, accountById[transaction.accountId]?.asset?.code)
                        ?.let { converted -> transaction to converted }
                }
        }
        val today = timeProvider.localDateNow()
        val start = today.minusDays(range.days.toLong() - 1)

        var totalBalance = BigDecimal.ZERO
        var income = BigDecimal.ZERO
        var expenses = BigDecimal.ZERO
        var accountRows = emptyList<WidgetAccountRow>()
        var trendPoints = emptyList<WidgetTrendPoint>()
        var trendMetrics = HomeWidgetSharedPreferences.defaultTrendMetrics
        var spendingRows = emptyList<WidgetSpendingRow>()
        var spendingTotal = BigDecimal.ZERO
        var recent = emptyList<WidgetActivityRow>()
        var events = emptyList<WidgetEventRow>()
        var safeToSpend = BigDecimal.ZERO
        var availableNow = BigDecimal.ZERO
        var upcomingIncome = BigDecimal.ZERO
        var upcomingExpenses = BigDecimal.ZERO
        var lowestProjected = BigDecimal.ZERO
        var shortfall = BigDecimal.ZERO
        var firstShortfallDate: LocalDate? = null
        var savedReports = emptyList<String>()
        var score: com.ivy.domain.usecase.financialhealth.WealthScore? = null
        var target: com.ivy.domain.usecase.financialhealth.SafetyNetTarget? = null
        var hasEmergencyGoal = false
        var tentative = false

        when (card) {
            HomeWidgetCardId.ACCOUNT_SUMMARY -> {
                totalBalance = calcWalletBalanceAct(CalcWalletBalanceAct.Input(baseCurrency = base))
                accountRows = included.sortedBy { it.orderNum }.map { account ->
                    val balance = calcAccBalanceAct(CalcAccBalanceAct.Input(account)).balance
                    val baseBalance = if (account.asset.code.equals(base, ignoreCase = true)) null
                    else account.asset.code.takeIf { it.isNotBlank() }?.let { currency ->
                        toBase(balance, currency)?.setScale(2, RoundingMode.HALF_UP)
                    }
                    WidgetAccountRow(
                        name = account.name.value,
                        balance = balance,
                        currency = account.asset.code,
                        color = account.color.value,
                        iconName = account.icon?.id,
                        baseBalance = baseBalance,
                    )
                }
            }

            HomeWidgetCardId.SPENDING_BREAKDOWN -> {
                val period = periodTransactions(start, today)
                val categories = categoryDao.findAll().associateBy { it.id }
                val grouped = period.filter { it.first.type == TransactionType.EXPENSE }
                    .groupBy { it.first.categoryId }
                    .mapValues { (_, rows) -> rows.fold(BigDecimal.ZERO) { sum, row -> sum + row.second } }
                spendingTotal = grouped.values.fold(BigDecimal.ZERO, BigDecimal::add)
                    .setScale(2, RoundingMode.HALF_UP)
                val sorted = grouped.entries.sortedByDescending { it.value }
                val top = sorted.take(5)
                val other = sorted.drop(5).fold(BigDecimal.ZERO) { sum, row -> sum + row.value }
                fun percentage(amount: BigDecimal) = if (spendingTotal.signum() > 0)
                    amount.divide(spendingTotal, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f) else 0f
                spendingRows = top.map { (id, amount) ->
                    val category = id?.let(categories::get)
                    WidgetSpendingRow(
                        label = category?.name ?: "Uncategorized",
                        amount = amount.setScale(2, RoundingMode.HALF_UP),
                        percentage = percentage(amount),
                        color = category?.color ?: 0xFF777777.toInt(),
                    )
                } + if (other.signum() > 0) listOf(WidgetSpendingRow(
                    "Other", other.setScale(2, RoundingMode.HALF_UP), percentage(other), 0xFF9E9E9E.toInt(),
                )) else emptyList()
            }

            HomeWidgetCardId.MONEY_TRENDS -> {
                trendMetrics = try {
                    HomeWidgetSharedPreferences.trendMetrics(dataStore)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    HomeWidgetSharedPreferences.defaultTrendMetrics
                }
                val count = if (range.days <= 10) range.days else 12
                trendPoints = (0 until count).map { index ->
                    val from = start.plusDays((range.days.toLong() * index / count))
                    val through = start.plusDays((range.days.toLong() * (index + 1) / count - 1))
                        .let { if (it > today) today else it }
                    val period = periodTransactions(from, through)
                    val periodIncome = period.filter { it.first.type == TransactionType.INCOME }
                        .fold(BigDecimal.ZERO) { sum, row -> sum + row.second }
                    val periodExpenses = period.filter { it.first.type == TransactionType.EXPENSE }
                        .fold(BigDecimal.ZERO) { sum, row -> sum + row.second }
                    val closing = calcWalletBalanceAct(CalcWalletBalanceAct.Input(
                        baseCurrency = base, range = ClosedTimeRange.to(closedRange(from, through).to),
                    ))
                    WidgetTrendPoint(through, periodIncome, periodExpenses, closing, period.isNotEmpty())
                }
                income = trendPoints.fold(BigDecimal.ZERO) { sum, point -> sum + point.income }
                expenses = trendPoints.fold(BigDecimal.ZERO) { sum, point -> sum + point.expenses }
            }

            HomeWidgetCardId.RECENT_ACTIVITY -> {
                val from = today.minusDays(29)
                val period = periodTransactions(from, today)
                    .filter { amount -> amount.first.dateTime != null }
                    .sortedByDescending { it.first.dateTime }
                recent = period.take(12).map { (transaction, converted) ->
                    val account = accountById[transaction.accountId]
                    val category = transaction.categoryId?.let { categoryDao.findById(it) }
                    val assignedColor = category?.color ?: account?.color?.value
                        ?: if (transaction.type == TransactionType.INCOME) 0xFF18A879.toInt() else 0xFFDF506F.toInt()
                    WidgetActivityRow(
                        title = transaction.title?.trim()?.takeIf { it.isNotEmpty() }
                            ?: if (transaction.type == TransactionType.INCOME) "Income" else "Expense",
                        subtitle = listOfNotNull(account?.name?.value, category?.name).joinToString(" · "),
                        amount = converted.abs().setScale(2, RoundingMode.HALF_UP),
                        income = transaction.type == TransactionType.INCOME,
                        date = transaction.dateTime?.atZone(timeProvider.getZoneId())?.toLocalDate() ?: today,
                        color = assignedColor,
                    )
                }
            }

            HomeWidgetCardId.SAFE_TO_SPEND, HomeWidgetCardId.MONEY_COMING_UP -> {
                totalBalance = calcWalletBalanceAct(CalcWalletBalanceAct.Input(baseCurrency = base))
                val openingDate = today
                val endExclusive = openingDate.plusDays(30)
                val zone = timeProvider.getZoneId()
                val goalReserved = goalRepository.findActiveGoals()
                    .flatMap { goalRepository.findAllocations(it.id) }
                    .fold(BigDecimal.ZERO) { sum, allocation ->
                        val currency = accountById[allocation.accountId]?.asset?.code
                        sum + (toBase(BigDecimal.valueOf(allocation.reservedAmount), currency) ?: BigDecimal.ZERO)
                    }
                val scheduled = (transactionDao.findScheduledByType(TransactionType.EXPENSE) +
                    transactionDao.findScheduledByType(TransactionType.INCOME)).mapNotNull { row ->
                    if (row.isDeleted || row.type == TransactionType.TRANSFER || row.accountId !in allowedIds) return@mapNotNull null
                    val due = row.dueDate?.atZone(zone)?.toLocalDate() ?: return@mapNotNull null
                    if (due < openingDate || due >= endExclusive) return@mapNotNull null
                    val amount = toBase(BigDecimal.valueOf(row.amount), accountById[row.accountId]?.asset?.code)
                        ?: return@mapNotNull null
                    PlannedCashflowEntry(
                        id = row.id.toString(),
                        date = due,
                        type = if (row.type == TransactionType.INCOME) PlannedCashflowType.INCOME else PlannedCashflowType.EXPENSE,
                        amount = amount,
                        accountId = row.accountId.toString(),
                        isConfirmed = row.type == TransactionType.EXPENSE,
                        label = row.title?.trim()?.takeIf { it.isNotEmpty() }
                            ?: if (row.type == TransactionType.INCOME) "Planned income" else "Planned expense",
                    )
                }
                val settlementEntries = try {
                    val records = settlements.read()
                    val includedIds = included.mapTo(hashSetOf()) { it.id.value }
                    val committed = records.associate { record ->
                        record.id to BigDecimal.valueOf(
                            settlements.committedMinorUnits(record, includedIds),
                            settlementCurrencyScale(record.currency),
                        )
                    }
                    val remaining = committed.toMutableMap()
                    records.scheduledPayments()
                        .filter { it.date < endExclusive }
                        .mapNotNull { payment ->
                            val record = records.firstOrNull { it.id == payment.recordId } ?: return@mapNotNull null
                            val available = remaining[record.id] ?: BigDecimal.ZERO
                            val reserved = if (record.payer == payment.payee) payment.amount.min(available) else BigDecimal.ZERO
                            remaining[record.id] = available.subtract(reserved)
                            val amount = toBase(payment.amount.subtract(reserved), payment.currency)
                                ?: return@mapNotNull null
                            if (amount.signum() <= 0) null else PlannedCashflowEntry(
                                id = "shared:${payment.recordId}:${payment.balanceIndex}",
                                date = if (payment.date < openingDate) openingDate else payment.date,
                                type = PlannedCashflowType.EXPENSE,
                                amount = amount,
                                label = payment.title.ifBlank { "Scheduled commitment" },
                            )
                        }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
                val entries = scheduled + settlementEntries
                val forecast = calculateCashflowForecast(CashflowForecastRequest(
                    openingDate = openingDate,
                    openingBalance = totalBalance,
                    reservations = listOf(ForecastReservation(goalReserved)),
                    plannedEntries = entries,
                ))
                safeToSpend = forecast.safeToSpend
                availableNow = forecast.openingBalanceAfterReservations
                upcomingIncome = forecast.plannedIncome
                upcomingExpenses = forecast.plannedExpenses
                lowestProjected = forecast.lowestProjectedBalance
                val firstShortfall = forecast.firstShortfall
                shortfall = firstShortfall?.amount ?: BigDecimal.ZERO
                firstShortfallDate = firstShortfall?.date
                events = entries.sortedBy { it.date }.take(8).map {
                    WidgetEventRow(
                        date = it.date,
                        title = it.label ?: if (it.type == PlannedCashflowType.INCOME) "Income" else "Expense",
                        amount = it.amount.abs().setScale(2, RoundingMode.HALF_UP),
                        income = it.type == PlannedCashflowType.INCOME,
                    )
                }
            }

            HomeWidgetCardId.SAVED_REPORTS -> {
                savedReports = try {
                    savedAnalytics.findAll().take(6).map { it.name }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            }

            HomeWidgetCardId.FINANCIAL_HEALTH -> {
                val snapshot = try {
                    safetyNetUseCase(base, today, timeProvider.getZoneId())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                score = snapshot?.wealthScore
                target = snapshot?.target
                hasEmergencyGoal = snapshot?.emergencyGoalIds?.isNotEmpty() == true
                tentative = snapshot?.wealthScore?.tentative == true || target?.tentative == true
            }
        }

        return HomeWidgetData.Ready(
            card = card,
            currency = base,
            totalBalance = totalBalance.setScale(2, RoundingMode.HALF_UP),
            income = income.setScale(2, RoundingMode.HALF_UP),
            expenses = expenses.setScale(2, RoundingMode.HALF_UP),
            accounts = accountRows,
            trendPoints = trendPoints,
            trendMetrics = trendMetrics,
            spendingRows = spendingRows,
            spendingTotal = spendingTotal,
            recentActivity = recent,
            events = events,
            safeToSpend = safeToSpend.setScale(2, RoundingMode.HALF_UP),
            availableNow = availableNow.setScale(2, RoundingMode.HALF_UP),
            upcomingIncome = upcomingIncome.setScale(2, RoundingMode.HALF_UP),
            upcomingExpenses = upcomingExpenses.setScale(2, RoundingMode.HALF_UP),
            lowestProjected = lowestProjected.setScale(2, RoundingMode.HALF_UP),
            shortfall = shortfall.setScale(2, RoundingMode.HALF_UP),
            firstShortfallDate = firstShortfallDate,
            savedReports = savedReports,
            wealthScore = score,
            safetyNetTarget = target,
            safetyNetEmergencyGoal = hasEmergencyGoal,
            isTentative = tentative,
        )
    }
}
