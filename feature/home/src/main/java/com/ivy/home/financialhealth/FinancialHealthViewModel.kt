package com.ivy.home.financialhealth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivy.base.model.TransactionType
import com.ivy.base.time.TimeProvider
import com.ivy.data.db.dao.read.CategoryDao
import com.ivy.data.db.dao.read.ExchangeRatesDao
import com.ivy.data.db.dao.read.GoalAllocationDao
import com.ivy.data.db.dao.read.GoalDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.model.wealth.isDebt
import com.ivy.data.model.wealth.reviewOn
import com.ivy.data.repository.AccountRepository
import com.ivy.domain.usecase.financialhealth.DebtSnapshot
import com.ivy.domain.usecase.financialhealth.EmergencyBaselineResult
import com.ivy.domain.usecase.financialhealth.FinancialHealthInput
import com.ivy.domain.usecase.financialhealth.FinancialHealthReport
import com.ivy.domain.usecase.financialhealth.FinancialHealthStore
import com.ivy.domain.usecase.financialhealth.FinancialHealthUserData
import com.ivy.domain.usecase.financialhealth.HealthHistoryEntry
import com.ivy.domain.usecase.financialhealth.WalletFlowKind
import com.ivy.domain.usecase.financialhealth.WalletHealthAccount
import com.ivy.domain.usecase.financialhealth.WalletHealthData
import com.ivy.domain.usecase.financialhealth.WalletHealthGoal
import com.ivy.domain.usecase.financialhealth.WalletHealthTransaction
import com.ivy.domain.usecase.financialhealth.calculateEmergencyBaseline
import com.ivy.domain.usecase.financialhealth.calculateFinancialHealthReport
import com.ivy.domain.usecase.financialhealth.mapWalletToFinancialHealth
import com.ivy.domain.usecase.financialhealth.withCheckIn
import com.ivy.domain.usecase.networth.WealthWorkspaceUseCase
import com.ivy.home.MoneyComingUpAdapter
import com.ivy.home.MoneyComingUpStatus
import com.ivy.wallet.domain.action.account.AccountsAct
import com.ivy.wallet.domain.action.account.CalcAccBalanceAct
import com.ivy.wallet.domain.action.settings.SettingsAct
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CategoryOption(val id: String, val name: String)

internal sealed interface FinancialHealthState {
    data object Loading : FinancialHealthState
    data object Failed : FinancialHealthState
    data class Ready(
        val date: LocalDate,
        val currency: String,
        val available: BigDecimal?,
        val report: FinancialHealthReport,
        val forecastUnavailable: Boolean,
        val userData: FinancialHealthUserData = FinancialHealthUserData(),
        val history: List<HealthHistoryEntry> = emptyList(),
        val categories: List<CategoryOption> = emptyList(),
        val baseline: EmergencyBaselineResult? = null,
        val emergencyReserves: BigDecimal? = null,
        val investableAssets: BigDecimal? = null,
        val monthlySurplus: BigDecimal? = null,
    ) : FinancialHealthState
}

@HiltViewModel
internal class FinancialHealthViewModel @Inject constructor(
    private val settings: SettingsAct,
    private val accounts: AccountsAct,
    private val accountRepository: AccountRepository,
    private val balance: CalcAccBalanceAct,
    private val forecasts: MoneyComingUpAdapter,
    private val wealth: WealthWorkspaceUseCase,
    private val time: TimeProvider,
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val goalDao: GoalDao,
    private val goalAllocationDao: GoalAllocationDao,
    private val exchangeRatesDao: ExchangeRatesDao,
    private val store: FinancialHealthStore,
) : ViewModel() {
    private val state = MutableStateFlow<FinancialHealthState>(FinancialHealthState.Loading)
    val uiState = state.asStateFlow()

    init {
        refresh()
    }

    fun saveUserData(data: FinancialHealthUserData) {
        viewModelScope.launch {
            try {
                store.saveUserData(data)
                load()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.value = FinancialHealthState.Failed
            }
        }
    }

    fun recordCheckIn(answers: List<Int>) {
        if (answers.size != 5 || answers.any { it !in 1..5 }) return
        viewModelScope.launch {
            try {
                val data = store.readUserData().withCheckIn(time.localDateNow(), answers)
                store.saveUserData(data)
                load()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.value = FinancialHealthState.Failed
            }
        }
    }

    fun refresh() {
        if (state.value !is FinancialHealthState.Ready) state.value = FinancialHealthState.Loading
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        try {
            val currency = settings(Unit).baseCurrency
            val base = currency.uppercase()
            val date = time.localDateNow()
            val zone = time.getZoneId()
            val walletAccounts = accounts(Unit)
            val balances = accountRepository.findAll().filter { it.includeInBalance }
                .map { balance(CalcAccBalanceAct.Input(it)) }
            val forecast = forecasts.load(currency, walletAccounts, balances)
            val workspace = wealth.load(date, currency, months = 1, allowLegacyMigration = false)
            val debtLines = workspace.current.lines.filter {
                it.included && it.item.parentId == null && it.item.kind.isDebt
            }
            val debtRecordsConfirmed = workspace.data.reviews.reviewOn(date.toString())?.debtsReviewed == true &&
                workspace.candidates.none { it.kind.isDebt } &&
                debtLines.all { it.warning == null && it.reportingAmount?.let { amount -> amount.signum() <= 0 } == true }
            val debts = debtLines.mapNotNull { line ->
                line.reportingAmount?.takeIf { it.signum() < 0 }?.let {
                    DebtSnapshot(line.item.id, line.item.name, it.negate())
                }
            }

            val legacyById = walletAccounts.associateBy { it.id.toString() }
            // Only accounts included in the total balance feed health, matching the Home forecast.
            // Excluded or deleted accounts have no reliable currency/balance context here, so their
            // rows are left out instead of being relabelled as base currency.
            val accountCurrencies = balances.associate { output ->
                val accountId = output.account.id.value.toString()
                accountId to (legacyById[accountId]?.currency ?: output.account.asset.code)
            }
            val rates = mutableMapOf<String, BigDecimal>()
            suspend fun rateFor(currencyCode: String): BigDecimal? {
                val code = currencyCode.uppercase()
                if (code == base) return BigDecimal.ONE
                rates[code]?.let { return it }
                val rate = exchangeRatesDao.findByBaseCurrencyAndCurrency(base, code)?.rate
                    ?.takeIf { it.isFinite() && it > 0 }?.let(BigDecimal::valueOf)
                if (rate != null) rates[code] = rate
                return rate
            }
            suspend fun toBase(amount: BigDecimal, currencyCode: String): BigDecimal? {
                if (currencyCode.equals(base, ignoreCase = true) || amount.signum() == 0) return amount
                return rateFor(currencyCode)?.let { amount.divide(it, MathContext.DECIMAL128) }
            }

            val transactions = transactionDao.findAll().mapNotNull { row ->
                val posted = row.dateTime?.atZone(zone)?.toLocalDate() ?: return@mapNotNull null
                val currencyCode = accountCurrencies[row.accountId.toString()] ?: return@mapNotNull null
                WalletHealthTransaction(
                    date = posted,
                    kind = when (row.type) {
                        TransactionType.INCOME -> WalletFlowKind.INCOME
                        TransactionType.EXPENSE -> WalletFlowKind.EXPENSE
                        else -> WalletFlowKind.TRANSFER
                    },
                    amount = BigDecimal.valueOf(row.amount),
                    currency = currencyCode,
                    categoryId = row.categoryId?.toString(),
                    recurring = row.recurringRuleId != null,
                    linkedToLoan = row.loanId != null || row.loanRecordId != null,
                )
            }
            val allocations = goalAllocationDao.findAll()
            // Seed every currency that can reach the mapper, even if it has no transactions yet.
            val allocationCurrencies = allocations
                .mapNotNull { accountCurrencies[it.accountId.toString()] }
            (accountCurrencies.values + transactions.map { it.currency } + allocationCurrencies)
                .map { it.uppercase() }.distinct().forEach { rateFor(it) }

            val allocationsByGoal = allocations.groupBy { it.goalId.toString() }
            val missingGoalFx = mutableSetOf<String>()
            val goals = goalDao.findAll().map { goal ->
                val reserved = allocationsByGoal[goal.id.toString()].orEmpty().fold(BigDecimal.ZERO) { total, allocation ->
                    // Allocations held in accounts excluded from the balance are outside this scope.
                    val currencyCode = accountCurrencies[allocation.accountId.toString()] ?: return@fold total
                    val converted = toBase(BigDecimal.valueOf(allocation.reservedAmount), currencyCode)
                    if (converted == null) missingGoalFx.add(currencyCode.uppercase())
                    total.add(converted ?: BigDecimal.ZERO)
                }
                WalletHealthGoal(
                    id = goal.id.toString(),
                    name = goal.name,
                    targetAmount = BigDecimal.valueOf(goal.targetAmount),
                    reservedAmount = reserved,
                    deadline = goal.deadline?.atZone(zone)?.toLocalDate(),
                    isEmergencyFund = goal.kind == com.ivy.data.db.entity.GoalKind.EMERGENCY_FUND,
                    active = goal.isActive,
                    currency = base,
                )
            }

            val userData = store.readUserData()
            val mapped = mapWalletToFinancialHealth(
                WalletHealthData(
                    asOfDate = date,
                    currency = currency,
                    accounts = balances.map { output ->
                        val accountId = output.account.id.value.toString()
                        val currencyCode = accountCurrencies.getValue(accountId)
                        WalletHealthAccount(
                            id = accountId.toString(),
                            name = output.account.name.value,
                            currency = currencyCode,
                            balance = output.balance,
                            includeInBalance = output.account.includeInBalance,
                        )
                    },
                    transactions = transactions,
                    goals = goals,
                    debts = debts,
                    rates = rates,
                    missingFxCurrencies = missingGoalFx,
                    userData = userData,
                    debtRecordsConfirmed = debtRecordsConfirmed,
                ),
            )
            val hasForecast = forecast.status != MoneyComingUpStatus.ERROR && forecast.canEstimateSpendability
            val workspaceNetWorth = workspace.current
                .takeIf { result -> result.lines.any { it.included && it.reportingAmount != null } }
                ?.let { it.assets.subtract(it.liabilities) }
            val report = calculateFinancialHealthReport(
                mapped, forecast.projection.takeIf { hasForecast }, netWorth = workspaceNetWorth,
            )
            val history = store.recordSnapshot(report)
            val categories = categoryDao.findAll()
                .filter { category -> transactions.any { it.categoryId == category.id.toString() } }
                .map { CategoryOption(it.id.toString(), it.name) }
                .sortedBy { it.name.lowercase() }
            state.value = FinancialHealthState.Ready(
                date = date,
                currency = currency,
                available = forecast.currentAvailable.takeIf { hasForecast && balances.isNotEmpty() },
                report = report,
                forecastUnavailable = !hasForecast,
                userData = userData,
                history = history,
                categories = categories,
                baseline = calculateEmergencyBaseline(mapped),
                emergencyReserves = mapped.emergencyReserves.takeIf { mapped.accounts.isNotEmpty() },
                investableAssets = mapped.investableAssets.takeIf { mapped.accounts.any { it.investable } },
                monthlySurplus = report.metrics.singleOrNull { it.id == "cash_flow" }?.value,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state.value = FinancialHealthState.Failed
        }
    }
}
