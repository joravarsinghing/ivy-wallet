package com.ivy.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewModelScope
import com.ivy.base.legacy.TransactionHistoryItem
import com.ivy.ui.ComposeViewModel
import com.ivy.data.model.Category
import com.ivy.data.repository.CategoryRepository
import com.ivy.domain.features.Features
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.utils.getDefaultFIATCurrency
import com.ivy.base.threading.DispatchersProvider
import com.ivy.design.system.ProcessDraftState
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import java.util.UUID
import com.ivy.wallet.domain.action.account.AccountsAct
import com.ivy.wallet.domain.action.settings.BaseCurrencyAct
import com.ivy.wallet.domain.action.transaction.AllTrnsAct
import com.ivy.wallet.domain.action.transaction.TrnsWithDateDivsAct
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import javax.inject.Inject

@Stable
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val trnsWithDateDivsAct: TrnsWithDateDivsAct,
    private val accountsAct: AccountsAct,
    private val categoryRepository: CategoryRepository,
    private val baseCurrencyAct: BaseCurrencyAct,
    private val allTrnsAct: AllTrnsAct,
    private val features: Features,
    private val dispatchers: DispatchersProvider,
    private val tagRepository: com.ivy.data.repository.TagRepository,
    private val clock: com.ivy.base.time.TimeProvider,
) : ComposeViewModel<SearchState, SearchEvent>() {

    private val transactions =
        mutableStateOf<ImmutableList<TransactionHistoryItem>>(persistentListOf())
    private val baseCurrency = mutableStateOf<String>(getDefaultFIATCurrency().currencyCode)
    private val accounts = mutableStateOf<ImmutableList<Account>>(persistentListOf())
    private val categories = mutableStateOf<ImmutableList<Category>>(persistentListOf())
    private val searchQuery = mutableStateOf("")
    private val loading = mutableStateOf(false)
    private val failed = mutableStateOf(false)
    private val completedQuery = mutableStateOf<String?>(null)
    private val completedFilters = mutableStateOf<TransactionFilters?>(null)
    private var catalog: TransactionCatalog? = null
    private val filters = mutableStateOf(TransactionFilters())
    private val tags = mutableStateOf(emptyList<com.ivy.data.model.Tag>())
    private var searchJob: Job? = null
    private var generation = 0L
    private val startedEntry = mutableStateOf<UUID?>(null)
    val readyEntry: UUID? get() = startedEntry.value

    fun saveQuery(): List<String>? = ProcessDraftState.encode(filters.value.fields() + ("query" to searchQuery.value))
    fun start(entry: UUID?, restored: List<String>?, initialRange: com.ivy.navigation.TransactionDateRange? = null) {
        if (entry == null) return
        if (startedEntry.value == entry) {
            search(searchQuery.value, refresh = true)
            return
        }
        completedQuery.value = null
        completedFilters.value = null
        transactions.value = persistentListOf()
        accounts.value = persistentListOf()
        categories.value = persistentListOf()
        tags.value = emptyList()
        val saved = ProcessDraftState.decode(restored)
        filters.value = saved?.let(TransactionFilters::restore)
            ?: TransactionFilters.fromRange(initialRange, clock.getZoneId())
        val query = saved?.get("query")?.takeIf { it.length <= 4096 }.orEmpty()
        search(query, refresh = true)
        startedEntry.value = entry
    }

    @Composable
    fun getShouldShowAccountSpecificColorInTransactions(): Boolean {
        return features.showAccountColorsInTransactions.asEnabledState()
    }

    @Composable
    override fun uiState(): SearchState {
        return currentState(getShouldShowAccountSpecificColorInTransactions())
    }

    internal fun currentState(showAccountColors: Boolean = false): SearchState {
        return SearchState(
            searchQuery = searchQuery.value,
            transactions = transactions.value,
            baseCurrency = baseCurrency.value,
            accounts = accounts.value,
            categories = categories.value,
            shouldShowAccountSpecificColorInTransactions = showAccountColors,
            loading = loading.value, failed = failed.value,
            resultsMatchQuery = completedQuery.value == searchQuery.value && completedFilters.value == filters.value,
            filters = filters.value, tags = tags.value,
        )
    }

    override fun onEvent(event: SearchEvent) {
        when (event) {
            is SearchEvent.Filter -> {
                filters.value = event.filters
                search(searchQuery.value)
            }
            is SearchEvent.Search -> search(event.query, event.typing, refresh = failed.value && !event.typing)
        }
    }

    private fun search(query: String, typing: Boolean = false, refresh: Boolean = false) {
        searchQuery.value = query
        if (refresh) catalog = null
        val snapshot = catalog
        val applied = filters.value
        val normalizedQuery = query.trim()
        val numericQuery = TransactionAmountQuery.parse(normalizedQuery)
        val request = ++generation
        searchJob?.cancel()
        loading.value = true
        failed.value = false
        searchJob = viewModelScope.launch {
            try {
                if (typing) kotlinx.coroutines.delay(180)
                val (data, rows) = withContext(dispatchers.io) {
                    val data = snapshot ?: TransactionCatalog(
                        baseCurrencyAct(Unit), accountsAct(Unit), categoryRepository.findAll().toImmutableList(),
                        tagRepository.findAll(), allTrnsAct(Unit),
                    )
                    val now = clock.utcNow()
                    val zone = clock.getZoneId()
                    val matches = data.rows.filter { transaction ->
                        applied.matches(transaction, now, zone) && transaction.matchesText(
                            normalizedQuery, data.accountNames, data.categoryNames, data.tagNames, numericQuery,
                        )
                    }
                    data to trnsWithDateDivsAct(TrnsWithDateDivsAct.Input(data.currency, matches, now)).toImmutableList()
                }
                if (request == generation) {
                    catalog = data
                    completedQuery.value = query
                    completedFilters.value = applied
                    transactions.value = rows
                    baseCurrency.value = data.currency
                    accounts.value = data.accounts
                    categories.value = data.categories
                    tags.value = data.tags
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (request == generation) failed.value = true
            } finally {
                if (request == generation) loading.value = false
            }
        }
    }
}

private class TransactionCatalog(
    val currency: String,
    val accounts: ImmutableList<Account>,
    val categories: ImmutableList<Category>,
    val tags: List<com.ivy.data.model.Tag>,
    val rows: List<com.ivy.data.model.Transaction>,
) {
    val accountNames = accounts.associate { it.id to it.name }
    val categoryNames = categories.associate { it.id to it.name.value }
    val tagNames = tags.associate { it.id to it.name.value }
}
