package com.ivy.reports

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.viewModelScope
import com.ivy.base.legacy.LegacyTransaction
import com.ivy.base.legacy.TransactionHistoryItem
import com.ivy.base.legacy.stringRes
import com.ivy.base.model.TransactionType
import com.ivy.base.time.TimeConverter
import com.ivy.base.time.TimeProvider
import com.ivy.data.model.Category
import com.ivy.data.model.CategoryId
import com.ivy.data.model.Expense
import com.ivy.data.model.Income
import com.ivy.data.model.Tag
import com.ivy.data.model.Transaction
import com.ivy.data.model.TransactionId
import com.ivy.data.model.Transfer
import com.ivy.data.db.entity.SavedAnalyticsEntity
import com.ivy.data.repository.SavedAnalyticsRepository
import com.ivy.data.model.primitive.ColorInt
import com.ivy.data.model.primitive.NotBlankTrimmedString
import com.ivy.data.repository.CategoryRepository
import com.ivy.data.repository.TagRepository
import com.ivy.data.repository.TransactionRepository
import com.ivy.data.repository.mapper.TransactionMapper
import com.ivy.data.temp.migration.getTransactionType
import com.ivy.data.temp.migration.getValue
import com.ivy.domain.features.Features
import com.ivy.domain.usecase.csv.ExportCsvUseCase
import com.ivy.frp.filterSuspend
import com.ivy.legacy.IvyWalletCtx
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.datamodel.temp.toLegacy
import com.ivy.base.file.WalletExportName
import com.ivy.legacy.utils.scopedIOThread
import com.ivy.legacy.utils.timeNowUTC
import com.ivy.legacy.utils.toLowerCaseLocal
import com.ivy.legacy.utils.uiThread
import com.ivy.ui.ComposeViewModel
import com.ivy.ui.R
import com.ivy.wallet.domain.action.account.AccountsAct
import com.ivy.wallet.domain.action.exchange.ExchangeAct
import com.ivy.wallet.domain.action.settings.BaseCurrencyAct
import com.ivy.wallet.domain.action.transaction.CalcTrnsIncomeExpenseAct
import com.ivy.wallet.domain.action.transaction.TrnsWithDateDivsAct
import com.ivy.wallet.domain.deprecated.logic.PlannedPaymentsLogic
import com.ivy.wallet.domain.deprecated.logic.PostedPaymentUndo
import com.ivy.wallet.domain.pure.data.IncomeExpenseTransferPair
import com.ivy.wallet.domain.pure.exchange.ExchangeData
import com.ivy.wallet.domain.pure.transaction.trnCurrency
import com.ivy.wallet.domain.pure.util.orZero
import com.ivy.wallet.ui.theme.Gray
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.math.BigDecimal
import java.time.Duration
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

@Stable
@HiltViewModel
class ReportViewModel @Inject constructor(
    private val plannedPaymentsLogic: PlannedPaymentsLogic,
    private val transactionRepository: TransactionRepository,
    private val ivyContext: IvyWalletCtx,
    private val exchangeAct: ExchangeAct,
    private val accountsAct: AccountsAct,
    private val categoryRepository: CategoryRepository,
    private val trnsWithDateDivsAct: TrnsWithDateDivsAct,
    private val calcTrnsIncomeExpenseAct: CalcTrnsIncomeExpenseAct,
    private val baseCurrencyAct: BaseCurrencyAct,
    private val transactionMapper: TransactionMapper,
    private val tagRepository: TagRepository,
    private val exportCsvUseCase: ExportCsvUseCase,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
    private val features: Features,
    private val savedAnalyticsRepository: SavedAnalyticsRepository,
    private val json: Json,
    private val settlements: com.ivy.data.settlements.SettlementRepository,
) : ComposeViewModel<ReportScreenState, ReportScreenEvent>() {
    private val unspecifiedCategoryId =
        UUID.nameUUIDFromBytes("ivy:reports:unspecified-category".toByteArray())
    private val unSpecifiedCategory =
        Category(
            name = NotBlankTrimmedString.unsafe(stringRes(R.string.unspecified)),
            color = ColorInt(Gray.toArgb()),
            icon = null,
            id = CategoryId(unspecifiedCategoryId),
            orderNum = 0.0,
        )
    private var baseCurrency by mutableStateOf("")
    private var categories by mutableStateOf<ImmutableList<Category>>(persistentListOf())
    private var historyIncomeExpense by mutableStateOf(IncomeExpenseTransferPair.zero())
    private var filter by mutableStateOf<ReportFilter?>(null)
    private var balance by mutableDoubleStateOf(0.0)
    private var income by mutableDoubleStateOf(0.0)
    private var expenses by mutableDoubleStateOf(0.0)
    private var previousIncome by mutableStateOf<Double?>(null)
    private var previousExpenses by mutableStateOf<Double?>(null)
    private var upcomingIncome by mutableDoubleStateOf(0.0)
    private var upcomingExpenses by mutableDoubleStateOf(0.0)
    private var overdueIncome by mutableDoubleStateOf(0.0)
    private var overdueExpenses by mutableDoubleStateOf(0.0)
    private var history by mutableStateOf<ImmutableList<TransactionHistoryItem>>(persistentListOf())
    private var upcomingTransactions by
    mutableStateOf<ImmutableList<LegacyTransaction>>(persistentListOf())
    private var overdueTransactions by
    mutableStateOf<ImmutableList<LegacyTransaction>>(persistentListOf())
    private var accounts by mutableStateOf<ImmutableList<Account>>(persistentListOf())
    private var upcomingExpanded by mutableStateOf(false)
    private var overdueExpanded by mutableStateOf(false)
    private var loading by mutableStateOf(false)
    private var accountIdFilters by mutableStateOf<ImmutableList<UUID>>(persistentListOf())
    private var transactions by mutableStateOf<ImmutableList<LegacyTransaction>>(persistentListOf())
    private var filterOverlayVisible by mutableStateOf(false)
    private var showTransfersAsIncExpCheckbox by mutableStateOf(false)
    private var treatTransfersAsIncExp by mutableStateOf(false)
    private var allTags by mutableStateOf<ImmutableList<Tag>>(persistentListOf())
    private var savedAnalytics by mutableStateOf<ImmutableList<SavedAnalyticsEntity>>(persistentListOf())

    private var tagSearchJob: Job? = null
    var readyEntry by mutableStateOf<UUID?>(null)
        private set
    var startupFailed by mutableStateOf(false)
        private set
    var restorationNotice by mutableStateOf(false)
        private set
    fun acknowledgeRestoration() { restorationNotice = false }
    private var startupJob: Job? = null
    private var startingEntry: UUID? = null
    private val reportWrites = kotlinx.coroutines.sync.Mutex()
    private val reportGeneration = java.util.concurrent.atomic.AtomicLong()

    fun savePage(): List<String>? = filter?.let { value ->
        val query = ReportFilterState.save(value) ?: return null
        com.ivy.design.system.ProcessDraftState.encode(mapOf("filter" to Json.encodeToString(query),
            "overlay" to filterOverlayVisible.toString(), "transfers" to treatTransfersAsIncExp.toString(),
            "upcoming" to upcomingExpanded.toString(), "overdue" to overdueExpanded.toString()))
    }
    private val tagSearchDebounceTimeInMills: Long = 500

    @Composable
    fun getShouldShowAccountSpecificColorInTransactions(): Boolean {
        return features.showAccountColorsInTransactions.asEnabledState()
    }

    @Composable
    override fun uiState(): ReportScreenState {
        return currentState(getShouldShowAccountSpecificColorInTransactions())
    }

    internal suspend fun awaitWork() {
        viewModelScope.coroutineContext[Job]?.children?.toList()?.forEach { it.join() }
    }

    internal fun currentState(showAccountColors: Boolean = false): ReportScreenState {
        return ReportScreenState(
            categories = categories,
            accounts = accounts,
            accountIdFilters = accountIdFilters,
            balance = balance,
            baseCurrency = baseCurrency,
            expenses = expenses,
            previousIncome = previousIncome,
            previousExpenses = previousExpenses,
            filter = filter,
            filterOverlayVisible = filterOverlayVisible,
            history = history,
            income = income,
            loading = loading,
            overdueExpanded = overdueExpanded,
            overdueExpenses = overdueExpenses,
            overdueIncome = overdueIncome,
            overdueTransactions = overdueTransactions,
            showTransfersAsIncExpCheckbox = showTransfersAsIncExpCheckbox,
            transactions = transactions,
            treatTransfersAsIncExp = treatTransfersAsIncExp,
            upcomingExpanded = upcomingExpanded,
            upcomingExpenses = upcomingExpenses,
            upcomingIncome = upcomingIncome,
            upcomingTransactions = upcomingTransactions,
            allTags = allTags,
            savedAnalytics = savedAnalytics,
            showAccountColorsInTransactions = showAccountColors
        )
    }

    override fun onEvent(event: ReportScreenEvent) {
        viewModelScope.launch {
            try {
            when (event) {
                is ReportScreenEvent.OnFilter -> setFilter(event.filter)
                is ReportScreenEvent.OnExport -> export(event.context)
                is ReportScreenEvent.OnPayOrGet -> payOrGet(event.transaction)
                is ReportScreenEvent.SkipTransaction -> skipTransaction(event.transaction)
                is ReportScreenEvent.SkipTransactions -> skipTransactions(event.transactions)
                is ReportScreenEvent.OnPayOrGetLegacy -> payOrGetLegacy(event.transaction)
                is ReportScreenEvent.SkipTransactionLegacy -> skipTransactionLegacy(event.transaction)
                is ReportScreenEvent.SkipTransactionsLegacy -> skipTransactionsLegacy(event.transactions)
                is ReportScreenEvent.OnOverdueExpanded -> setOverdueExpandedValue(event.overdueExpanded)
                is ReportScreenEvent.OnUpcomingExpanded -> setUpcomingExpandedValue(event.upcomingExpanded)
                is ReportScreenEvent.OnFilterOverlayVisible -> setFilterOverlayVisibleValue(event.filterOverlayVisible)
                is ReportScreenEvent.OnTreatTransfersAsIncomeExpense -> onTreatTransfersAsIncomeExpense(
                    event.transfersAsIncomeExpense
                )

                is ReportScreenEvent.OnTagSearch -> onTagSearch(event.data)
                is ReportScreenEvent.OnSaveCurrentFilter -> saveCurrentFilter(event.name)
                is ReportScreenEvent.OnApplySavedAnalytics -> applySavedAnalytics(event.id)
                is ReportScreenEvent.OnDeleteSavedAnalytics -> deleteSavedAnalytics(event.id)
            }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { loading = false; restorationNotice = true }
        }
    }

    private suspend fun onTagSearch(query: String) {
        withContext(Dispatchers.IO) {
            tagSearchJob?.cancelAndJoin()
            delay(tagSearchDebounceTimeInMills) // Debounce effect
            tagSearchJob = launch(Dispatchers.IO) {
                NotBlankTrimmedString.from(query.toLowerCaseLocal())
                    .fold(
                        ifRight = {
                            allTags =
                                tagRepository.findByText(text = it.value).toImmutableList()
                        },
                        ifLeft = {
                            allTags = tagRepository.findAll().toImmutableList()
                        }
                    )
            }
        }
    }

    private fun start() { readyEntry?.let { start(it, savePage(), refresh = true) } }

    fun start(entry: UUID?, saved: List<String>?, refresh: Boolean = false) {
        if (entry == null || (startingEntry == entry && startupJob?.isActive == true) || (!refresh && readyEntry == entry)) return
        startupJob?.cancel()
        startingEntry = entry
        startupFailed = false
        startupJob = viewModelScope.launch {
            try {
            withContext(Dispatchers.IO) {
            val loadedBaseCurrency = baseCurrencyAct(Unit)
            val loadedAccounts = accountsAct(Unit)
            val loadedCategories =
                (listOf(unSpecifiedCategory) + categoryRepository.findAll()).toImmutableList()

            baseCurrency = loadedBaseCurrency
            accounts = loadedAccounts
            categories = loadedCategories
            allTags = tagRepository.findAll().toImmutableList()
            savedAnalytics = savedAnalyticsRepository.findAll().toImmutableList()
            }

            val fields = com.ivy.design.system.ProcessDraftState.decode(saved)
            val restored = fields?.get("filter")?.let { encoded -> runCatching {
                ReportFilterState.restore(json.decodeFromString<List<String>>(encoded), accounts, categories, baseCurrency, allTags)
            }.getOrNull() }
            if (saved != null && restored == null) restorationNotice = true
            if (restored != null) {
                filterOverlayVisible = fields?.get("overlay") == "true"
                treatTransfersAsIncExp = fields?.get("transfers") == "true"
                upcomingExpanded = fields?.get("upcoming") == "true"
                overdueExpanded = fields?.get("overdue") == "true"
            }

            // Reports open on the current month with every dimension included.
            // This makes the page useful immediately and gives the filter sheet
            // a complete starting point for narrowing one dimension at a time.
            setFilter(
                restored ?: ReportFilter.emptyFilter(baseCurrency).normalized(
                    defaultPeriod = ivyContext.selectedPeriod,
                    allAccounts = accounts,
                    allCategories = categories
                )
            )
            readyEntry = entry
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { loading = false; startupFailed = true }
        }
    }

    private suspend fun saveCurrentFilter(name: String) {
        val currentFilter = filter ?: return
        val trimmedName = name.trim()
        if (trimmedName.isBlank()) return

        savedAnalyticsRepository.save(
            SavedAnalyticsEntity(
                name = trimmedName,
                kind = SavedAnalyticsEntity.KIND_REPORT,
                definition = json.encodeToString(currentFilter.toSavedDefinition())
            )
        )
        savedAnalytics = savedAnalyticsRepository.findAll().toImmutableList()
    }

    private suspend fun applySavedAnalytics(id: UUID) {
        val saved = savedAnalyticsRepository.findById(id) ?: run { restorationNotice = true; return }
        val definition = runCatching {
            json.decodeFromString<SavedAnalyticsDefinition>(saved.definition)
        }.getOrNull() ?: run { restorationNotice = true; return }

        val restoredFilter = runCatching {
            definition.toReportFilter(
                accounts = accounts,
                categories = categories,
                baseCurrency = baseCurrency,
                tags = tagRepository.findAll(),
            )
        }.getOrNull() ?: run { restorationNotice = true; return }
        setFilter(restoredFilter)
    }

    private suspend fun deleteSavedAnalytics(id: UUID) {
        savedAnalyticsRepository.delete(id)
        savedAnalytics = savedAnalyticsRepository.findAll().toImmutableList()
    }

    private suspend fun setFilter(reportFilter: ReportFilter?) {
        val request = reportGeneration.incrementAndGet()
        loading = true
        reportWrites.lock()
        try {
        if (request != reportGeneration.get()) return
        scopedIOThread { scope ->
            val availableAccounts = accounts.ifEmpty { accountsAct(Unit) }
            val availableCategories = categories.ifEmpty {
                (listOf(unSpecifiedCategory) + categoryRepository.findAll()).toImmutableList()
            }
            val effectiveFilter = (reportFilter ?: ReportFilter.emptyFilter(baseCurrency))
                .normalized(
                    defaultPeriod = ivyContext.selectedPeriod,
                    allAccounts = availableAccounts,
                    allCategories = availableCategories
                )

            if (!effectiveFilter.validate()) {
                loading = false
                return@scopedIOThread
            }

            val tempAccounts = effectiveFilter.accounts
            val baseCurrency = baseCurrency
            loading = true

            val transactionsList = filterTransactions(
                baseCurrency = baseCurrency,
                accounts = tempAccounts,
                filter = effectiveFilter
            )

            val tempHistory = transactionsList
                .sortedByDescending { it.time }

            val historyWithDateDividers = scope.async {
                trnsWithDateDivsAct(
                    TrnsWithDateDivsAct.Input(
                        baseCurrency = baseCurrency,
                        transactions = tempHistory
                    )
                )
            }

            val calculatedIncomeExpense = calcTrnsIncomeExpenseAct(
                CalcTrnsIncomeExpenseAct.Input(
                    transactions = tempHistory,
                    accounts = tempAccounts,
                    baseCurrency = baseCurrency
                )
            )

            val repayments = settlements.nonPersonalCashflowIds()
            val allocations = settlements.depositAllocations()
            val personalTotals = if (tempHistory.none { it.id.value in repayments || it.id.value in allocations }) calculatedIncomeExpense else
                calcTrnsIncomeExpenseAct(CalcTrnsIncomeExpenseAct.Input(
                    transactions = personalReportTransactions(tempHistory, repayments, allocations),
                    accounts = tempAccounts,
                    baseCurrency = baseCurrency,
                ))
            val tempIncome = personalTotals.income.toDouble() +
                    if (treatTransfersAsIncExp) calculatedIncomeExpense.transferIncome.toDouble() else 0.0

            val tempExpenses = personalTotals.expense.toDouble() +
                    if (treatTransfersAsIncExp) calculatedIncomeExpense.transferExpense.toDouble() else 0.0

            val tempBalance = calculateBalance(calculatedIncomeExpense).toDouble()
            val previousPeriodStats = calculatePreviousPeriodStats(
                filter = effectiveFilter,
                accounts = tempAccounts,
                baseCurrency = baseCurrency,
                nonPersonal = repayments,
                allocations = allocations,
            )

            val accountFilterIdList = scope.async { effectiveFilter.accounts.map { it.id } }

            val timeNowUTC = timeNowUTC()

            // Upcoming
            val upcomingTransactionsList = transactionsList
                .filter {
                    !it.settled && it.time.atZone(ZoneId.systemDefault()).toLocalDateTime()
                        .isAfter(timeNowUTC)
                }
                .sortedBy { it.time }
                .toImmutableList()

            val upcomingIncomeExpense = calcTrnsIncomeExpenseAct(
                CalcTrnsIncomeExpenseAct.Input(
                    transactions = upcomingTransactionsList,
                    accounts = tempAccounts,
                    baseCurrency = baseCurrency
                )
            )
            // Overdue
            val overdue = transactionsList.filter {
                !it.settled && it.time.atZone(ZoneId.systemDefault()).toLocalDateTime()
                    .isBefore(timeNowUTC)
            }.sortedByDescending {
                it.time
            }.toImmutableList()
            val overdueIncomeExpense = calcTrnsIncomeExpenseAct(
                CalcTrnsIncomeExpenseAct.Input(
                    transactions = overdue,
                    accounts = tempAccounts,
                    baseCurrency = baseCurrency
                )
            )

            val historyValues = historyWithDateDividers.await().toImmutableList()
            val upcomingValues = upcomingTransactionsList.map { it.toLegacy(transactionMapper) }.toImmutableList()
            val overdueValues = overdue.map { it.toLegacy(transactionMapper) }.toImmutableList()
            val accountIds = accountFilterIdList.await().toImmutableList()
            val transactionValues = transactionsList.map { it.toLegacy(transactionMapper) }.toImmutableList()
            uiThread {
            if (request != reportGeneration.get()) return@uiThread
            historyIncomeExpense = personalTotals
            setReportValues(
                income = tempIncome,
                expense = tempExpenses,
                upcomingIncomeExpenseTransferPair = upcomingIncomeExpense,
                overDueIncomeExpenseTransferPair = overdueIncomeExpense,
                history = historyValues,
                upcomingTransactions = upcomingValues,
                overdueTransactions = overdueValues,
                accounts = tempAccounts.toImmutableList(),
                reportFilter = effectiveFilter,
                accountIdFilters = accountIds,
                transactions = transactionValues,
                balanceValue = tempBalance,
                previousIncomeValue = previousPeriodStats?.first,
                previousExpensesValue = previousPeriodStats?.second,
            )

            loading = false
            }
        }
        } finally { reportWrites.unlock() }
    }

    private fun setReportValues(
        income: Double,
        expense: Double,
        upcomingIncomeExpenseTransferPair: IncomeExpenseTransferPair,
        overDueIncomeExpenseTransferPair: IncomeExpenseTransferPair,
        history: ImmutableList<TransactionHistoryItem>,
        upcomingTransactions: ImmutableList<LegacyTransaction>,
        overdueTransactions: ImmutableList<LegacyTransaction>,
        accounts: ImmutableList<Account>,
        reportFilter: ReportFilter? = null,
        accountIdFilters: ImmutableList<UUID>,
        transactions: ImmutableList<LegacyTransaction>,
        balanceValue: Double,
        previousIncomeValue: Double? = null,
        previousExpensesValue: Double? = null,
    ) {
        this.income = income
        this.expenses = expense
        this.upcomingExpenses = upcomingIncomeExpenseTransferPair.expense.toDouble()
        this.upcomingIncome = upcomingIncomeExpenseTransferPair.income.toDouble()
        this.overdueIncome = overDueIncomeExpenseTransferPair.income.toDouble()
        this.overdueExpenses = overDueIncomeExpenseTransferPair.expense.toDouble()
        this.history = history
        this.upcomingTransactions = upcomingTransactions
        this.overdueTransactions = overdueTransactions
        // Keep all available accounts selectable; accountIdFilters owns the report subset.
        this.filter = reportFilter
        this.accountIdFilters = accountIdFilters
        this.transactions = transactions
        this.balance = balanceValue
        this.previousIncome = previousIncomeValue
        this.previousExpenses = previousExpensesValue
        this.showTransfersAsIncExpCheckbox =
            reportFilter?.trnTypes?.contains(TransactionType.TRANSFER) ?: false
    }

    private suspend fun calculatePreviousPeriodStats(
        filter: ReportFilter,
        accounts: List<Account>,
        baseCurrency: String,
        nonPersonal: Set<UUID>,
        allocations: Map<UUID, BigDecimal>,
    ): Pair<Double, Double>? {
        val currentRange = filter.period?.toRange(
            ivyContext.startDayOfMonth,
            timeConverter,
            timeProvider,
        ) ?: return null
        // An unbounded report has no equal-length preceding period to compare with.
        if (currentRange.from == null || currentRange.to == null) return null
        val duration = Duration.between(currentRange.from(), currentRange.to())
        val previousFilter = filter.copy(
            period = com.ivy.legacy.data.model.TimePeriod(
                fromToRange = com.ivy.legacy.data.model.FromToTimeRange(
                    from = currentRange.from().minus(duration),
                    to = currentRange.to().minus(duration),
                )
            )
        )
        val previousTransactions = filterTransactions(
            baseCurrency = baseCurrency,
            accounts = accounts,
            filter = previousFilter,
        )
        val previousStats = calcTrnsIncomeExpenseAct(
            CalcTrnsIncomeExpenseAct.Input(
                transactions = personalReportTransactions(previousTransactions, nonPersonal, allocations),
                accounts = accounts,
                baseCurrency = baseCurrency,
            )
        )
        val previousIncome = previousStats.income.toDouble() +
            if (treatTransfersAsIncExp) previousStats.transferIncome.toDouble() else 0.0
        val previousExpenses = previousStats.expense.toDouble() +
            if (treatTransfersAsIncExp) previousStats.transferExpense.toDouble() else 0.0
        return previousIncome to previousExpenses
    }

    private suspend fun filterTransactions(
        baseCurrency: String,
        accounts: List<Account>,
        filter: ReportFilter,
    ): ImmutableList<Transaction> {
        val filterAccountIds = filter.accounts.map { it.id }
        val filterCategoryIds =
            filter.categories.map { if (it.id.value == unSpecifiedCategory.id.value) null else it.id }
        val filterRange =
            filter.period?.toRange(ivyContext.startDayOfMonth, timeConverter, timeProvider)

        val transactions = if (filter.includedTags.isNotEmpty()) {
            tagRepository.findByAllAssociatedIdForTagId(filter.includedTags)
                .asSequence()
                .flatMap { it.value }
                .map { TransactionId(it.associatedId.value) }
                .distinct()
                .toList()
                .let {
                    transactionRepository.findByIds(it)
                }
        } else {
            transactionRepository.findAll()
        }

        val excludeableByTagTransactionsIds = if (filter.excludedTags.isNotEmpty()) {
            tagRepository.findByAllAssociatedIdForTagId(filter.excludedTags)
                .asSequence()
                .flatMap { it.value }
                .distinct()
                .map { TransactionId(it.associatedId.value) }
                .toList()
                .let {
                    transactionRepository.findByIds(it)
                }.map {
                    it.id
                }
        } else {
            emptyList()
        }

        return transactions
            .filter { !excludeableByTagTransactionsIds.contains(it.id) }
            .filter {
                with(transactionMapper) {
                    filter.trnTypes.ifEmpty { ReportFilter.allTransactionTypes() }
                        .contains(it.getTransactionType())
                }
            }
            .filter {
                // Filter by Time Period

                filterRange ?: return@filter false

                filterRange.includes(it.time)
            }
            .filter { trn ->
                // Filter by Accounts
                when (trn) {
                    is Transfer -> {
                        filterAccountIds.contains(trn.fromAccount.value) || // Transfers Out
                                (filterAccountIds.contains(trn.toAccount.value)) // Transfers In
                    }

                    is Expense -> {
                        filterAccountIds.contains(trn.account.value)
                    }

                    is Income -> {
                        filterAccountIds.contains(trn.account.value)
                    }
                }
            }
            .filter { trn ->
                // Filter by Categories

                filterCategoryIds.contains(trn.category) || with(transactionMapper) {
                    (trn.getTransactionType() == TransactionType.TRANSFER)
                }
            }
            .filterSuspend {
                // Filter by Amount
                // !NOTE: Amount must be converted to baseCurrency amount

                val trnAmountBaseCurrency = exchangeAct(
                    ExchangeAct.Input(
                        data = ExchangeData(
                            baseCurrency = baseCurrency,
                            fromCurrency = trnCurrency(it, accounts, baseCurrency),
                        ),
                        amount = it.getValue()
                    )
                ).orZero().toDouble()

                (filter.minAmount == null || trnAmountBaseCurrency >= filter.minAmount) &&
                        (filter.maxAmount == null || trnAmountBaseCurrency <= filter.maxAmount)
            }
            .filter {
                // Filter by Included Keywords

                val includeKeywords = filter.includeKeywords
                if (includeKeywords.isEmpty()) return@filter true

                it.title?.let { title ->
                    includeKeywords.forEach { keyword ->
                        if (title.value.containsLowercase(keyword)) {
                            return@filter true
                        }
                    }
                }

                it.description?.let { description ->
                    includeKeywords.forEach { keyword ->
                        if (description.value.containsLowercase(keyword)) {
                            return@filter true
                        }
                    }
                }

                false
            }
            .filter {
                // Filter by Excluded Keywords

                val excludedKeywords = filter.excludeKeywords
                if (excludedKeywords.isEmpty()) return@filter true

                it.title?.let { title ->
                    excludedKeywords.forEach { keyword ->
                        if (title.value.containsLowercase(keyword)) {
                            return@filter false
                        }
                    }
                }
                it.description?.let { description ->
                    excludedKeywords.forEach { keyword ->
                        if (description.value.containsLowercase(keyword)) {
                            return@filter false
                        }
                    }
                }
                true
            }.toImmutableList()
    }

    private fun String.containsLowercase(anotherString: String): Boolean {
        return this.toLowerCaseLocal().contains(anotherString.toLowerCaseLocal())
    }

    private fun calculateBalance(incomeExpenseTransferPair: IncomeExpenseTransferPair): BigDecimal {
        return incomeExpenseTransferPair.income + incomeExpenseTransferPair.transferIncome - incomeExpenseTransferPair.expense - incomeExpenseTransferPair.transferExpense
    }

    private suspend fun export(context: Context) {
        val filter = filter ?: return
        if (!filter.validate()) return

        ivyContext.createNewFile(
            WalletExportName.REPORT.forTime(timeProvider.utcNow().atZone(timeProvider.getZoneId()).toLocalDateTime())
        ) { fileUri ->
            viewModelScope.launch {
                loading = true

                try {
                    val result = exportCsvUseCase.exportToFile(outputFile = fileUri) {
                        filterTransactions(baseCurrency = baseCurrency, accounts = accounts, filter = filter)
                    }
                    val message = if (result.isRight()) com.ivy.ui.R.string.jvy_export_saved
                        else com.ivy.ui.R.string.jvy_export_failed
                    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    android.widget.Toast.makeText(context, com.ivy.ui.R.string.jvy_export_failed,
                        android.widget.Toast.LENGTH_LONG).show()
                } finally {
                    loading = false
                }
            }
        }
    }

    private fun setUpcomingExpandedValue(expanded: Boolean) {
        upcomingExpanded = expanded
    }

    private fun setOverdueExpandedValue(expanded: Boolean) {
        overdueExpanded = expanded
    }

    var paymentUndo by mutableStateOf<PostedPaymentUndo?>(null)
        private set

    fun dismissPaymentUndo(payment: PostedPaymentUndo) {
        if (paymentUndo == payment) paymentUndo = null
    }

    suspend fun undoPayment(payment: PostedPaymentUndo): Boolean {
        val entry = readyEntry
        return try {
            val restored = plannedPaymentsLogic.undoPostedPayment(payment)
            if (restored && readyEntry == entry) start()
            restored
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun payOrGet(transaction: Transaction) {
        uiThread {
            val entry = readyEntry
            plannedPaymentsLogic.payOrGet(
                transaction = transaction
            ) { posted ->
                if (readyEntry != entry) return@payOrGet
                paymentUndo = PostedPaymentUndo(posted.id.value, posted.time)
                start()
                setFilter(filter)
            }
        }
    }

    @Deprecated("Uses legacy Transaction")
    private suspend fun payOrGetLegacy(transaction: com.ivy.base.legacy.Transaction) {
        uiThread {
            val entry = readyEntry
            plannedPaymentsLogic.payOrGetLegacy(transaction = transaction) { posted ->
                if (readyEntry != entry) return@payOrGetLegacy
                posted.dateTime?.let { paymentUndo = PostedPaymentUndo(posted.id, it) }
                start()
                setFilter(filter)
            }
        }
    }

    private fun setFilterOverlayVisibleValue(visible: Boolean) {
        filterOverlayVisible = visible
    }

    private fun onTreatTransfersAsIncomeExpense(transfersAsIncExp: Boolean) {
        income = historyIncomeExpense.income.toDouble() +
                if (transfersAsIncExp) historyIncomeExpense.transferIncome.toDouble() else 0.0
        expenses = historyIncomeExpense.expense.toDouble() +
                if (transfersAsIncExp) historyIncomeExpense.transferExpense.toDouble() else 0.0
        treatTransfersAsIncExp = transfersAsIncExp
    }

    private suspend fun skipTransaction(transaction: Transaction) {
        uiThread {
            plannedPaymentsLogic.payOrGet(
                transaction = transaction,
                skipTransaction = true
            ) {
                start()
                setFilter(filter)
            }
        }
    }

    @Deprecated("Uses legacy Transaction")
    private suspend fun skipTransactionLegacy(transaction: com.ivy.base.legacy.Transaction) {
        uiThread {
            plannedPaymentsLogic.payOrGetLegacy(
                transaction = transaction,
                skipTransaction = true
            ) {
                start()
                setFilter(filter)
            }
        }
    }

    private suspend fun skipTransactions(transactions: List<Transaction>) {
        uiThread {
            plannedPaymentsLogic.payOrGet(
                transactions = transactions,
                skipTransaction = true
            ) {
                start()
                setFilter(filter)
            }
        }
    }

    @Deprecated("Uses legacy Transaction")
    private suspend fun skipTransactionsLegacy(transactions: List<com.ivy.base.legacy.Transaction>) {
        uiThread {
            plannedPaymentsLogic.payOrGetLegacy(
                transactions = transactions,
                skipTransaction = true
            ) {
                start()
                setFilter(filter)
            }
        }
    }
}

private fun personalReportTransactions(rows: List<Transaction>, excluded: Set<UUID>, allocations: Map<UUID, BigDecimal>): List<Transaction> =
    rows.mapNotNull { row ->
        if (row.id.value in excluded) return@mapNotNull null
        val reduction = allocations[row.id.value]
        if (row !is Income || reduction == null) return@mapNotNull row
        val gross = BigDecimal.valueOf(row.value.amount.value)
        if (reduction > gross) return@mapNotNull row
        val remainder = (gross - reduction).toDouble()
        com.ivy.data.model.primitive.PositiveDouble.from(remainder).getOrNull()
            ?.let { row.copy(value = row.value.copy(amount = it)) }
    }
