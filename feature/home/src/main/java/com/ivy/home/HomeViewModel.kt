package com.ivy.home

import com.ivy.wallet.domain.deprecated.logic.PostedPaymentUndo
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import android.content.Context
import com.ivy.base.legacy.Theme
import com.ivy.base.legacy.Transaction
import com.ivy.base.legacy.TransactionHistoryItem
import com.ivy.base.time.TimeConverter
import com.ivy.base.time.TimeProvider
import com.ivy.data.datastore.IvyDataStore
import com.ivy.data.model.primitive.AssetCode
import com.ivy.data.repository.CategoryRepository
import com.ivy.data.repository.GoalRepository
import com.ivy.data.repository.SavedAnalyticsRepository
import com.ivy.data.repository.mapper.TransactionMapper
import com.ivy.domain.features.Features
import com.ivy.domain.usecase.exchange.SyncExchangeRatesUseCase
import com.ivy.domain.usecase.financialhealth.SafetyNetSnapshot
import com.ivy.domain.usecase.financialhealth.SafetyNetUseCase
import com.ivy.frp.fixUnit
import com.ivy.frp.then
import com.ivy.frp.thenInvokeAfter
import com.ivy.home.customerjourney.CustomerJourneyCardModel
import com.ivy.home.customerjourney.CustomerJourneyCardsProvider
import com.ivy.legacy.IvyWalletCtx
import com.ivy.legacy.data.AppBaseData
import com.ivy.legacy.data.BufferInfo
import com.ivy.legacy.data.LegacyDueSection
import com.ivy.legacy.data.model.MainTab
import com.ivy.legacy.data.model.Month
import com.ivy.legacy.data.model.TimePeriod
import com.ivy.legacy.data.model.toUTCCloseTimeRange
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.datamodel.Settings
import com.ivy.legacy.datamodel.temp.toLegacyDomain
import com.ivy.legacy.domain.action.settings.UpdateSettingsAct
import com.ivy.legacy.domain.action.viewmodel.home.ShouldHideIncomeAct
import com.ivy.legacy.utils.dateNowUTC
import com.ivy.legacy.utils.ioThread
import com.ivy.navigation.BalanceScreen
import com.ivy.navigation.GoalsScreen
import com.ivy.navigation.MainScreen
import com.ivy.navigation.Navigation
import com.ivy.navigation.ReportScreen
import com.ivy.ui.ComposeViewModel
import com.ivy.wallet.domain.action.account.AccountsAct
import com.ivy.wallet.domain.action.global.StartDayOfMonthAct
import com.ivy.wallet.domain.action.settings.CalcBufferDiffAct
import com.ivy.wallet.domain.action.settings.SettingsAct
import com.ivy.wallet.domain.action.transaction.HistoryWithDateDivsAct
import com.ivy.wallet.domain.action.transaction.LegacyCalcTrnsIncomeExpenseAct
import com.ivy.wallet.domain.action.viewmodel.home.HasTrnsAct
import com.ivy.wallet.domain.action.viewmodel.home.OverdueAct
import com.ivy.wallet.domain.action.viewmodel.home.ShouldHideBalanceAct
import com.ivy.wallet.domain.action.viewmodel.home.UpcomingAct
import com.ivy.wallet.domain.action.viewmodel.home.UpdateAccCacheAct
import com.ivy.wallet.domain.action.viewmodel.home.UpdateCategoriesCacheAct
import com.ivy.wallet.domain.action.wallet.CalcIncomeExpenseAct
import com.ivy.base.model.TransactionType
import com.ivy.wallet.domain.action.wallet.CalcWalletBalanceAct
import com.ivy.wallet.domain.deprecated.logic.PlannedPaymentsLogic
import com.ivy.wallet.domain.pure.data.ClosedTimeRange
import com.ivy.wallet.domain.pure.data.IncomeExpensePair
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

import com.ivy.widget.home.HomeWidgetRefresh
import com.ivy.widget.home.HomeWidgetSharedPreferences

private val HOME_TREND_METRICS_KEY = HomeWidgetSharedPreferences.trendMetricsKey
private val HOME_DASHBOARD_CARDS_KEY = HomeWidgetSharedPreferences.dashboardCardsKey
private val HOME_PERIOD_KEY = HomeWidgetSharedPreferences.periodKey
private val HOME_DASHBOARD_ORDER_KEY = HomeWidgetSharedPreferences.dashboardOrderKey

@Stable
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val ivyContext: IvyWalletCtx,
    private val nav: Navigation,
    private val toaster: com.ivy.base.Toaster,
    private val plannedPaymentsLogic: PlannedPaymentsLogic,
    private val customerJourneyLogic: CustomerJourneyCardsProvider,
    private val historyWithDateDivsAct: HistoryWithDateDivsAct,
    private val calcIncomeExpenseAct: CalcIncomeExpenseAct,
    private val calcTrnsIncomeExpenseAct: LegacyCalcTrnsIncomeExpenseAct,
    private val calcWalletBalanceAct: CalcWalletBalanceAct,
    private val accountRepository: com.ivy.data.repository.AccountRepository,
    private val calcAccountBalance: com.ivy.wallet.domain.action.account.CalcAccBalanceAct,
    private val settingsAct: SettingsAct,
    private val accountsAct: AccountsAct,
    private val categoryRepository: CategoryRepository,
    private val rangeActivityLoader: HomeRangeActivityLoader,
    private val goalRepository: GoalRepository,
    private val settlements: com.ivy.data.settlements.SettlementRepository,
    private val calcBufferDiffAct: CalcBufferDiffAct,
    private val upcomingAct: UpcomingAct,
    private val overdueAct: OverdueAct,
    private val hasTrnsAct: HasTrnsAct,
    private val startDayOfMonthAct: StartDayOfMonthAct,
    private val shouldHideBalanceAct: ShouldHideBalanceAct,
    private val shouldHideIncomeAct: ShouldHideIncomeAct,
    private val updateSettingsAct: UpdateSettingsAct,
    private val updateAccCacheAct: UpdateAccCacheAct,
    private val updateCategoriesCacheAct: UpdateCategoriesCacheAct,
    private val syncExchangeRatesUseCase: SyncExchangeRatesUseCase,
    private val transactionMapper: TransactionMapper,
    private val moneyComingUpAdapter: MoneyComingUpAdapter,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
    private val features: Features,
    private val dataStore: IvyDataStore,
    private val savedAnalyticsRepository: SavedAnalyticsRepository,
    private val transactionRepository: com.ivy.data.repository.TransactionRepository,
    private val timelineLoader: HomeTimelineLoader,
    private val safetyNetUseCase: SafetyNetUseCase,
    @ApplicationContext private val appContext: Context,
) : ComposeViewModel<HomeState, HomeEvent>() {
    private var currentTheme by mutableStateOf(Theme.AUTO)
    private var name by mutableStateOf("")
    private var period by mutableStateOf(ivyContext.selectedPeriod)
    private var periodSelection by mutableStateOf<HomePeriodSelection>(HomePeriodSelection.CurrentCycle)
    private var appliedPeriodSelection by mutableStateOf<HomePeriodSelection>(HomePeriodSelection.CurrentCycle)
    private var periodError by mutableStateOf<String?>(null)
    private var periodCapped by mutableStateOf(false)
    private val timelineGeneration = HomeTimelineGeneration()
    private var lastCalendarDay: LocalDate? = null
    private var lastTimeZone: java.time.ZoneId? = null
    private var baseData by mutableStateOf(
        AppBaseData(
            baseCurrency = "",
            accounts = persistentListOf(),
            categories = persistentListOf()
        )
    )
    private var history by mutableStateOf<ImmutableList<TransactionHistoryItem>>(persistentListOf())
    private var stats by mutableStateOf(IncomeExpensePair.zero())
    private var accountBalances by mutableStateOf<ImmutableList<com.ivy.wallet.domain.action.account.CalcAccBalanceAct.Output>>(persistentListOf())
    private var balance by mutableStateOf(BigDecimal.ZERO)
    private var buffer by mutableStateOf(
        BufferInfo(
            amount = BigDecimal.ZERO,
            bufferDiff = BigDecimal.ZERO,
        )
    )
    private var upcoming by mutableStateOf(
        LegacyDueSection(
            trns = persistentListOf(),
            stats = IncomeExpensePair.zero(),
            expanded = false,
        )
    )
    private var overdue by mutableStateOf(
        LegacyDueSection(
            trns = persistentListOf(),
            stats = IncomeExpensePair.zero(),
            expanded = false,
        )
    )
    private var customerJourneyCards by
    mutableStateOf<ImmutableList<CustomerJourneyCardModel>>(persistentListOf())
    private var paymentUndo by mutableStateOf<PostedPaymentUndo?>(null)
    private var hideBalance by mutableStateOf(false)
    private var hideIncome by mutableStateOf(false)
    private var expanded by mutableStateOf(true)
    private var moneyComingUp by mutableStateOf(MoneyComingUpState())
    private var trend by mutableStateOf(HomeTrendState())
    private var spendingBreakdown by mutableStateOf(HomeSpendingBreakdownState())
    private var visibleDashboardCards by mutableStateOf(defaultVisibleHomeDashboardCards)
    private var dashboardEditorVisible by mutableStateOf(false)
    private var dashboardOrder by mutableStateOf(defaultHomeDashboardCards.map { it.id })
    private var savedAnalytics by mutableStateOf<ImmutableList<com.ivy.data.db.entity.SavedAnalyticsEntity>>(persistentListOf())
    private var safetyNet by mutableStateOf<SafetyNetSnapshot?>(null)

    @Composable
    override fun uiState(): HomeState {
        LaunchedEffect(Unit) {
            start()
        }

        return HomeState(
            theme = getTheme(),
            name = getName(),
            period = getPeriod(),
            baseData = getBaseData(),
            history = getHistory(),
            stats = getStats(),
            balance = getBalance(),
            accountBalances = accountBalances,
            buffer = getBuffer(),
            upcoming = getUpcoming(),
            overdue = getOverdue(),
            customerJourneyCards = getCustomerJourneyCards(),
            hideBalance = getHideBalance(),
            expanded = getExpanded(),
            hideIncome = getHideIncome(),
            shouldShowAccountSpecificColorInTransactions = getShouldShowAccountSpecificColorInTransactions(),
            moneyComingUp = moneyComingUp,
            paymentUndo = paymentUndo,
            trend = trend,
            spendingBreakdown = spendingBreakdown,
            visibleDashboardCards = visibleDashboardCards,
            dashboardEditorVisible = dashboardEditorVisible,
            dashboardOrder = dashboardOrder,
            savedAnalytics = savedAnalytics,
            periodSelection = periodSelection,
            appliedPeriodSelection = appliedPeriodSelection,
            periodError = periodError,
            periodCapped = periodCapped,
            safetyNet = safetyNet,
        )
    }

    @Composable
    fun getShouldShowAccountSpecificColorInTransactions(): Boolean {
        return features.showAccountColorsInTransactions.asEnabledState()
    }

    @Composable
    private fun getTheme(): Theme {
        return currentTheme
    }

    @Composable
    private fun getName(): String {
        return name
    }

    @Composable
    private fun getPeriod(): TimePeriod {
        return period
    }

    @Composable
    private fun getBaseData(): AppBaseData {
        return baseData
    }

    @Composable
    private fun getHistory(): ImmutableList<TransactionHistoryItem> {
        return history
    }

    @Composable
    private fun getStats(): IncomeExpensePair {
        return stats
    }

    @Composable
    private fun getBalance(): BigDecimal {
        return balance
    }

    @Composable
    private fun getBuffer(): BufferInfo {
        return buffer
    }

    @Composable
    private fun getUpcoming(): LegacyDueSection {
        return upcoming
    }

    @Composable
    private fun getOverdue(): LegacyDueSection {
        return overdue
    }

    @Composable
    private fun getCustomerJourneyCards(): ImmutableList<CustomerJourneyCardModel> {
        return customerJourneyCards
    }

    @Composable
    private fun getHideBalance(): Boolean {
        return hideBalance
    }

    @Composable
    private fun getExpanded(): Boolean {
        return expanded
    }

    @Composable
    private fun getHideIncome(): Boolean {
        return hideIncome
    }

    override fun onEvent(event: HomeEvent) {
        viewModelScope.launch {
            when (event) {
                HomeEvent.BalanceClick -> onBalanceClick()
                HomeEvent.HiddenBalanceClick -> onHiddenBalanceClick()
                HomeEvent.HiddenIncomeClick -> onHiddenIncomeClick()
                is HomeEvent.DismissPaymentFeedback -> if (paymentUndo == event.payment) paymentUndo = null
                is HomeEvent.UndoPayment -> {
                    try {
                        if (plannedPaymentsLogic.undoPostedPayment(event.payment)) reload()
                        else toaster.show("This payment changed and could not be undone.")
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        toaster.show("Could not return this payment to Upcoming. Try from the transaction menu.")
                    } finally {
                        if (paymentUndo == event.payment) paymentUndo = null
                    }
                }
                is HomeEvent.PayOrGetPlanned -> payOrGetPlanned(event.transaction)
                is HomeEvent.SkipPlanned -> skipPlanned(event.transaction)
                is HomeEvent.SkipAllPlanned -> skipAllPlanned(event.transactions)
                is HomeEvent.SetPeriod -> setPeriod(event.period)
                is HomeEvent.SetHomePeriod -> selectHomePeriod(event.selection)
                HomeEvent.RefreshHomePeriod -> refreshForCalendarChange()
                HomeEvent.SelectNextMonth -> onSelectNextMonth()
                HomeEvent.SelectPreviousMonth -> onSelectPreviousMonth()
                is HomeEvent.SetUpcomingExpanded -> setUpcomingExpanded(event.expanded)
                is HomeEvent.SetOverdueExpanded -> setOverdueExpanded(event.expanded)
                is HomeEvent.SetBuffer -> setBuffer(event.buffer)
                is HomeEvent.SetCurrency -> setCurrency(event.currency).fixUnit()
                HomeEvent.SwitchTheme -> switchTheme()
                is HomeEvent.DismissCustomerJourneyCard -> dismissCustomerJourneyCard(event.card)
                is HomeEvent.SetExpanded -> setExpanded(event.expanded)
                is HomeEvent.SetTrendRange -> setTrendRange(event.range)
                is HomeEvent.ToggleTrendMetric -> toggleTrendMetric(event.metric)
                HomeEvent.OpenTrendEditor -> trend = trend.copy(editorVisible = true)
                HomeEvent.CloseTrendEditor -> trend = trend.copy(editorVisible = false)
                HomeEvent.OpenDashboardEditor -> dashboardEditorVisible = true
                HomeEvent.CloseDashboardEditor -> dashboardEditorVisible = false
                is HomeEvent.SaveDashboard -> saveDashboard(event.order, event.visibleCards)
                HomeEvent.OpenSavedReports -> nav.navigateTo(ReportScreen)
                HomeEvent.OpenSafetyNet -> nav.navigateTo(GoalsScreen)
            }
        }
    }

    private suspend fun start() {
        loadTrendPreferences()
        periodSelection = decodeHomePeriod(dataStore.data.first()[HOME_PERIOD_KEY])
        period = periodSelection.asTimePeriod(timeConverter)
        loadDashboardPreferences()
        savedAnalytics = savedAnalyticsRepository.findAll().toImmutableList()
        suspend {
            val startDay = startDayOfMonthAct(Unit)
            ivyContext.initSelectedPeriodInMemory(
                startDayOfMonth = startDay
            )
        } thenInvokeAfter ::reload
    }

    // -----------------------------------------------------------------------------------
    private suspend fun reload(
        timePeriod: TimePeriod = period
    ) = suspend {
        val settings = settingsAct(Unit)
        val hideBalance = shouldHideBalanceAct(Unit)
        val hideIncome = shouldHideIncomeAct(Unit)

        currentTheme = settings.theme
        name = settings.name
        period = timePeriod
        this.hideBalance = hideBalance
        this.hideIncome = hideIncome

        // This method is used to restore the theme when user imports locally backed up data
        ivyContext.switchTheme(theme = settings.theme)

        Pair(
            settings,
            HomeDateWindow(timeProvider.localDateNow(), timeProvider.localDateNow().plusDays(30)).toUtcRange(timeConverter)
        )
    } then ::loadAppBaseData then ::loadIncomeExpenseBalance then
            ::loadBuffer then ::loadMoneyComingUp then ::loadSafetyNet then
            ::loadDueTrns thenInvokeAfter ::loadCustomerJourney

    private suspend fun loadAppBaseData(
        input: Pair<Settings, ClosedTimeRange>
    ): Triple<Settings, ClosedTimeRange, List<Account>> =
        suspend {} then accountsAct then updateAccCacheAct then { accounts ->
            accounts
        } then { accounts ->
            val retrievedCategories = categoryRepository.findAll()
            val categories = updateCategoriesCacheAct(retrievedCategories)
            accounts to categories
        } thenInvokeAfter { (accounts, categories) ->
            val (settings, timeRange) = input

            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                if (baseData.baseCurrency != settings.baseCurrency) {
                    // All three cards must discard old-currency values before relabeling.
                    timelineGeneration.next()
                    accountBalances = persistentListOf()
                    moneyComingUp = MoneyComingUpState()
                    safetyNet = null
                    trend = trend.copy(points = persistentListOf(), loading = true, window = null)
                    history = persistentListOf()
                    stats = IncomeExpensePair.zero()
                    spendingBreakdown = HomeSpendingBreakdownState()
                }
                baseData = AppBaseData(
                    baseCurrency = settings.baseCurrency,
                    categories = categories.toImmutableList(),
                    accounts = accounts.toImmutableList()
                )
            }

            Triple(settings, timeRange, accounts)
        }

    private suspend fun loadIncomeExpenseBalance(
        input: Triple<Settings, ClosedTimeRange, List<Account>>
    ): Triple<Settings, ClosedTimeRange, BigDecimal> {
        val (settings, timeRange, accounts) = input

        val balanceAmount = calcWalletBalanceAct(
            CalcWalletBalanceAct.Input(baseCurrency = settings.baseCurrency)
        )

        balance = balanceAmount
        accountBalances = accountRepository.findAll().sortedBy { it.orderNum }.map { account ->
            calcAccountBalance(com.ivy.wallet.domain.action.account.CalcAccBalanceAct.Input(account))
        }.toImmutableList()
        loadTrend(settings.baseCurrency, accounts)

        return Triple(settings, timeRange, balanceAmount)
    }

    private suspend fun loadTrend(baseCurrency: String, accounts: List<Account>) {
        val generation = timelineGeneration.next()
        val selection = periodSelection
        val today = timeProvider.localDateNow()
        lastCalendarDay = today
        lastTimeZone = timeProvider.getZoneId()
        trend = trend.copy(loading = true)
        periodError = null
        try {
            val first = withContext(Dispatchers.IO) {
                transactionRepository.findFirstSettledTime(accounts.map { com.ivy.data.model.AccountId(it.id) })
            }?.let { with(timeConverter) { it.toLocalDate() } }
            val resolved = selection.resolve(today, ivyContext.startDayOfMonth, first)
            val request = HomeTimelineRequest(selection, resolved.window, baseCurrency,
                accounts.toList(), baseData.categories.toList(), first, settlements.nonPersonalCashflowIds(), settlements.depositAllocations())
            val result = withContext(Dispatchers.Default) { timelineLoader.load(request) { timelineGeneration.owns(generation) } }
            if (!timelineGeneration.owns(generation) || selection != periodSelection || baseCurrency != baseData.baseCurrency) return
            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                stats = result.totals
                history = result.activity.history
                spendingBreakdown = result.activity.spending
                appliedPeriodSelection = selection
                periodCapped = resolved.cappedAtToday
                trend = trend.copy(points = result.points.toImmutableList(), loading = false, window = resolved.window)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (timelineGeneration.owns(generation)) {
                trend = trend.copy(loading = false)
                periodError = "Couldn't update this period. Your previous results are still shown. Try again."
            }
        }
    }

    private suspend fun loadTrendPreferences() {
        val preferences = dataStore.data.first()
        trend = trend.copy(visibleMetrics = preferences[HOME_TREND_METRICS_KEY]
            ?.mapNotNull(HomeTrendMetric::fromStoredName)?.toSet()?.takeIf { it.isNotEmpty() }
            ?: HomeTrendState().visibleMetrics)
    }

    private suspend fun setTrendRange(range: HomeTrendRange) {
        selectHomePeriod(HomePeriodSelection.Rolling(range.periodCount,
            if (range.isDaily) com.ivy.data.model.IntervalType.DAY else com.ivy.data.model.IntervalType.MONTH))
    }

    private suspend fun selectHomePeriod(selection: HomePeriodSelection) {
        try {
            // Validate before persisting; unknown all-time coverage is resolved by the loader.
            selection.resolve(timeProvider.localDateNow(), ivyContext.startDayOfMonth, null)
        } catch (_: IllegalArgumentException) {
            periodError = "Choose a period that starts today or earlier."
            return
        }
        val intent = timelineGeneration.next()
        periodSelection = selection
        period = selection.asTimePeriod(timeConverter)
        try {
            dataStore.edit { it[HOME_PERIOD_KEY] = selection.encode() }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (timelineGeneration.owns(intent)) {
                trend = trend.copy(loading = false)
                periodError = "Couldn't save your date choice. Try again."
            }
            return
        }
        if (timelineGeneration.owns(intent) && selection == periodSelection)
            loadTrend(baseData.baseCurrency, baseData.accounts.toList())
    }

    private suspend fun refreshForCalendarChange() {
        if (lastCalendarDay != null && (lastCalendarDay != timeProvider.localDateNow() || lastTimeZone != timeProvider.getZoneId())) reload()
    }

    private suspend fun toggleTrendMetric(metric: HomeTrendMetric) {
        val updated = trend.visibleMetrics.toMutableSet().apply {
            if (contains(metric) && size > 1) remove(metric) else add(metric)
        }.toSet()
        trend = trend.copy(visibleMetrics = updated)
        dataStore.edit { it[HOME_TREND_METRICS_KEY] = updated.map(HomeTrendMetric::name).toSet() }
        runCatching { HomeWidgetRefresh.refreshAll(appContext) }
    }

    private suspend fun loadDashboardPreferences() {
        val preferences = dataStore.data.first()
        val storedOrder = preferences[HOME_DASHBOARD_ORDER_KEY]
        val storedIds = storedOrder.orEmpty().split(',')
        dashboardOrder = normalizedHomeCardOrder(storedIds)
        val stored = preferences[HOME_DASHBOARD_CARDS_KEY]
            ?.mapNotNull { value ->
                HomeDashboardCardId.entries.firstOrNull { it.stableId == value }
            }
            ?.toSet()
        visibleDashboardCards = stored ?: defaultVisibleHomeDashboardCards
        val accountSummary = HomeDashboardCardId.ACCOUNT_SUMMARY
        if (storedOrder == null) visibleDashboardCards = visibleDashboardCards + HomeDashboardCardId.RECENT_ACTIVITY
        if (accountSummary.stableId !in storedIds) {
            visibleDashboardCards = visibleDashboardCards + accountSummary
            dataStore.edit {
                it[HOME_DASHBOARD_ORDER_KEY] = dashboardOrder.joinToString(",") { card -> card.stableId }
                it[HOME_DASHBOARD_CARDS_KEY] = visibleDashboardCards.map { card -> card.stableId }.toSet()
            }
        }
    }

    private suspend fun saveDashboard(order: List<HomeDashboardCardId>, visibleCards: Set<HomeDashboardCardId>) {
        try {
            dataStore.edit { preferences ->
                preferences[HOME_DASHBOARD_ORDER_KEY] = order.joinToString(",") { it.stableId }
                preferences[HOME_DASHBOARD_CARDS_KEY] = visibleCards.map { it.stableId }.toSet()
            }
            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                dashboardOrder = order
                visibleDashboardCards = visibleCards
                dashboardEditorVisible = false
            }
            runCatching { HomeWidgetRefresh.refreshAll(appContext) }
        } catch (_: java.io.IOException) {
            toaster.show("Could not save Home changes. Try again.")
        }
    }

    private suspend fun loadBuffer(
        input: Triple<Settings, ClosedTimeRange, BigDecimal>
    ): Pair<String, ClosedTimeRange> {
        val (settings, timeRange, balance) = input

        // The old global bufferAmount was a target, not money that actually existed.
        // Safe-to-spend now subtracts only real account reservations made in Goals.
        // This keeps a target such as AED 50,000 from becoming fictitious cash or
        // producing the old "155 months covered" result.
        val reservedForGoals = goalRepository.findActiveGoals()
            .flatMap { goalRepository.findAllocations(it.id) }
            .sumOf { allocation -> BigDecimal.valueOf(allocation.reservedAmount) }

        buffer = BufferInfo(
            amount = reservedForGoals,
            bufferDiff = calcBufferDiffAct(
                CalcBufferDiffAct.Input(
                    balance = balance,
                    buffer = reservedForGoals
                )
            )
        )

        return settings.baseCurrency to timeRange
    }

    private suspend fun loadMoneyComingUp(
        input: Pair<String, ClosedTimeRange>
    ): Pair<String, ClosedTimeRange> {
        val forecast = moneyComingUpAdapter.load(
            baseCurrency = input.first,
            accounts = baseData.accounts.toList(),
            accountBalances = accountBalances,
        )
        if (baseData.baseCurrency == input.first) moneyComingUp = forecast
        return input
    }

    private suspend fun loadSafetyNet(input: Pair<String, ClosedTimeRange>): Pair<String, ClosedTimeRange> {
        safetyNet = try {
            safetyNetUseCase(input.first, timeProvider.localDateNow(), timeProvider.getZoneId())
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        return input
    }

    private suspend fun loadDueTrns(
        input: Pair<String, ClosedTimeRange>
    ): Unit = suspend {
        UpcomingAct.Input(baseCurrency = input.first, range = input.second)
    } then upcomingAct then { result ->
        upcoming = LegacyDueSection(
            trns = with(transactionMapper) {
                result.upcomingTrns.map {
                    it.toEntity().toLegacyDomain()
                }.toImmutableList()
            },
            stats = result.upcoming,
            expanded = upcoming.expanded
        )
    } then {
        OverdueAct.Input(baseCurrency = input.first, toRange = input.second.to)
    } then overdueAct thenInvokeAfter { result ->
        overdue = LegacyDueSection(
            trns = with(transactionMapper) {
                result.overdueTrns.map {
                    it.toEntity().toLegacyDomain()
                }.toImmutableList()
            },
            stats = result.overdue,
            expanded = overdue.expanded
        )
    }

    private suspend fun loadCustomerJourney(unit: Unit) {
        customerJourneyCards = ioThread {
            customerJourneyLogic.loadCards().toImmutableList()
        }
    }
// -----------------------------------------------------------------

    private fun setUpcomingExpanded(expanded: Boolean) {
        upcoming = upcoming.copy(expanded = expanded)
    }

    private fun setOverdueExpanded(expanded: Boolean) {
        overdue = overdue.copy(expanded = expanded)
    }

    private suspend fun onBalanceClick() {
        val hasTransactions = hasTrnsAct(Unit)
        if (hasTransactions) {
            // has transactions show him "Balance" screen
            nav.navigateTo(BalanceScreen)
        } else {
            // doesn't have transactions lead him to adjust balance
            ivyContext.selectMainTab(MainTab.ACCOUNTS)
            nav.navigateTo(MainScreen)
        }
    }

    private suspend fun onHiddenBalanceClick() {
        hideBalance = false

        // Showing Balance fow 5s
        delay(5000)

        hideBalance = true
    }

    private suspend fun onHiddenIncomeClick() {
        hideIncome = false

        // Showing Balance fow 5s
        delay(5000)

        hideIncome = true
    }

    private fun switchTheme() {
        viewModelScope.launch {
            settingsAct.getSettingsWithNextTheme().run {
                updateSettingsAct(this)
                ivyContext.switchTheme(this.theme)
                currentTheme = this.theme
            }
        }
    }

    private fun setBuffer(newBuffer: Double) {
        viewModelScope.launch {
            val currentSettings =
                settingsAct.getSettings().copy(bufferAmount = newBuffer.toBigDecimal())
            updateSettingsAct(currentSettings)
            buffer = buffer.copy(amount = currentSettings.bufferAmount)
        }
    }

    private suspend fun setCurrency(newCurrency: String) = settingsAct then {
        it.copy(
            baseCurrency = newCurrency
        )
    } then updateSettingsAct then {
        // update exchange rates from POV of the new base currency
        AssetCode.from(newCurrency).onRight {
            syncExchangeRatesUseCase.sync(it)
        }
    } then {
        reload()
    }

    private suspend fun payOrGetPlanned(transaction: Transaction) {
        plannedPaymentsLogic.payOrGetLegacy(
            transaction = transaction,
            skipTransaction = false
        ) {
            paymentUndo = it.dateTime?.let { postedAt -> PostedPaymentUndo(it.id, postedAt) }
            reload()
        }
    }

    private suspend fun skipPlanned(transaction: Transaction) {
        plannedPaymentsLogic.payOrGetLegacy(
            transaction = transaction,
            skipTransaction = true
        ) {
            reload()
        }
    }

    private suspend fun skipAllPlanned(transactions: List<Transaction>) {
        plannedPaymentsLogic.payOrGetLegacy(
            transactions = transactions,
            skipTransaction = true
        ) {
            reload()
        }
    }

    private suspend fun dismissCustomerJourneyCard(card: CustomerJourneyCardModel) = suspend {
        customerJourneyLogic.dismissCard(card)
    } thenInvokeAfter {
        reload()
    }

    private suspend fun onSelectNextMonth() {
        val month = period.month
        val year = period.year ?: dateNowUTC().year
        val period = month?.incrementMonthPeriod(ivyContext, 1L, year = year)
        if (period != null) {
            setPeriod(period)
        }
    }

    private suspend fun onSelectPreviousMonth() {
        val month = period.month
        val year = period.year ?: dateNowUTC().year
        val period = month?.incrementMonthPeriod(ivyContext, -1L, year = year)
        if (period != null) {
            setPeriod(period)
        }
    }

    private suspend fun setPeriod(period: TimePeriod) {
        selectHomePeriod(homePeriodFromLegacy(period, timeProvider.localDateNow(), timeConverter))
    }

    @JvmName("setExpandedMethod")
    private fun setExpanded(expanded: Boolean) {
        this.expanded = expanded
    }
}
