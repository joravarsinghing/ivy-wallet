package com.ivy.search

import com.ivy.base.model.TransactionType
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import com.ivy.design.system.JvyFloatingAddClearance
import com.ivy.design.system.JvyFloatingAddMenu
import com.ivy.ui.R as HelpStrings
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ivy.base.legacy.Theme
import com.ivy.design.utils.IvyComponentPreview
import com.ivy.legacy.data.AppBaseData
import com.ivy.legacy.ui.SearchInput
import com.ivy.legacy.ui.component.transaction.transactions
import com.ivy.legacy.utils.selectEndTextFieldValue
import com.ivy.navigation.IvyPreview
import com.ivy.navigation.SearchScreen
import com.ivy.navigation.screenScopedViewModel
import com.ivy.navigation.navigation
import com.ivy.design.system.JvyScreenHeader
import com.ivy.ui.R
import kotlinx.collections.immutable.persistentListOf

@Composable
fun SearchScreen(screen: SearchScreen) = TransactionBrowser(focusSearch = true)

@Composable
fun TransactionBrowser(
    initialRange: com.ivy.navigation.TransactionDateRange? = null,
    focusSearch: Boolean = false,
) {
    val viewModel: SearchViewModel = screenScopedViewModel()
    val uiState = viewModel.uiState()
    val entry = navigation().currentEntryId
    val saved = com.ivy.design.system.rememberProcessRestoration("search-query") {
        if (viewModel.readyEntry == entry) viewModel.saveQuery() else null
    }
    LaunchedEffect(entry) { viewModel.start(entry, saved.payload, initialRange); saved.consumed = true }
    if (viewModel.readyEntry != entry) {
        val nav = navigation()
        com.ivy.design.system.JvyEditorLoading("Transactions", false, { nav.back() }, {})
        return
    }

    SearchUi(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        focusSearch = focusSearch
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchUi(
    uiState: SearchState,
    focusSearch: Boolean = false,
    onEvent: (SearchEvent) -> Unit,
) {
    val nav = navigation()
    Box(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            JvyScreenHeader(if (focusSearch) "Search" else "Transactions", { nav.back() }, horizontalPadding = com.ivy.design.system.JvySpacing.PageGutter, actions = {
                com.ivy.design.system.JvySectionHelp(
                    HelpStrings.string.help_transactions_title,
                    HelpStrings.string.help_transactions_body,
                    HelpStrings.string.help_transactions_example,
                    HelpStrings.string.help_transactions_why,
                )
            })

            val listState = rememberLazyListState()

            var searchQueryTextFieldValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
                mutableStateOf(selectEndTextFieldValue(uiState.searchQuery))
            }

            var searchFocusUsed by rememberSaveable { mutableStateOf(false) }
            SearchInput(
                searchQueryTextFieldValue = searchQueryTextFieldValue,
                hint = stringResource(R.string.search_transactions),
                focus = focusSearch && !searchFocusUsed,
                onInitialFocus = { searchFocusUsed = true },
                showClearIcon = searchQueryTextFieldValue.text.isNotEmpty(),
                horizontalPadding = com.ivy.design.system.JvySpacing.PageGutter,
                onSetSearchQueryTextField = {
                    searchQueryTextFieldValue = it
                    onEvent(SearchEvent.Search(it.text, typing = true))
                }
            )

            Spacer(Modifier.height(com.ivy.design.system.JvySpacing.Related))
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = com.ivy.design.system.JvySpacing.PageGutter),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(com.ivy.design.system.JvySpacing.Related),
            ) {
                listOf(
                    null to "All",
                    TransactionType.INCOME to stringResource(R.string.income),
                    TransactionType.EXPENSE to stringResource(R.string.expenses),
                    TransactionType.TRANSFER to stringResource(R.string.transfer),
                ).forEach { (type, label) ->
                    androidx.compose.material3.FilterChip(
                        selected = uiState.filters.type == type,
                        onClick = {
                            onEvent(SearchEvent.Filter(uiState.filters.copy(type = type)))
                        },
                        label = { androidx.compose.material3.Text(label) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = com.ivy.design.system.JvyShapes.Control,
                        colors = com.ivy.design.system.jvyFilterChipColors(),
                    )
                }
            }
            if (searchQueryTextFieldValue.text.isNotBlank() && uiState.resultsMatchQuery && !uiState.loading) {
                Spacer(Modifier.height(com.ivy.design.system.JvySpacing.Related))
                val count = uiState.transactions.count { it is com.ivy.base.legacy.Transaction }
                androidx.compose.material3.Text(
                    "$count matches for “${searchQueryTextFieldValue.text}”",
                    Modifier.padding(horizontal = com.ivy.design.system.JvySpacing.PageGutter),
                    style = com.ivy.design.system.JvyTypography.Supporting,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(com.ivy.design.system.JvySpacing.Related))
            var filtersOpen by rememberSaveable { mutableStateOf(false) }
            var summaryOpen by rememberSaveable { mutableStateOf(false) }
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().padding(horizontal = com.ivy.design.system.JvySpacing.PageGutter),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(com.ivy.design.system.JvySpacing.Related),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                com.ivy.design.system.JvyOutlinedButton({ filtersOpen = true }, Modifier.weight(1f)) {
                    androidx.compose.material3.Text(uiState.filters.dateLabel)
                }
                com.ivy.design.system.JvyFilterButton({ filtersOpen = true }, activeCount = uiState.filters.count, outlined = true)
            }
            if (filtersOpen) TransactionFilterDialog(uiState, { filtersOpen = false }) {
                onEvent(SearchEvent.Filter(it))
                filtersOpen = false
            }

            ActiveTransactionFilters(uiState) { onEvent(SearchEvent.Filter(it)) }

            var lastQuery by rememberSaveable { mutableStateOf(searchQueryTextFieldValue.text) }
            var lastFilters by remember { mutableStateOf(uiState.filters) }
            LaunchedEffect(searchQueryTextFieldValue.text, uiState.filters) {
                if (lastQuery != searchQueryTextFieldValue.text || lastFilters != uiState.filters) {
                    lastFilters = uiState.filters
                    lastQuery = searchQueryTextFieldValue.text
                    listState.scrollToItem(index = 0, scrollOffset = 0)
                }
            }

            if (uiState.loading) androidx.compose.material3.LinearProgressIndicator()
            if (uiState.failed) {
                Column(Modifier.fillMaxWidth().padding(horizontal = com.ivy.design.system.JvySpacing.Group)) {
                androidx.compose.material3.Text(stringResource(com.ivy.search.R.string.search_load_failed),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                    style = com.ivy.design.system.JvyTypography.Supporting)
                com.ivy.design.system.JvyTextButton({ onEvent(SearchEvent.Search(searchQueryTextFieldValue.text)) }) {
                    androidx.compose.material3.Text(stringResource(com.ivy.search.R.string.search_retry))
                }
                }
            }

            Spacer(Modifier.height(16.dp))
            val emptyStateTitle = if (uiState.filters.count > 0) "No matching transactions" else stringResource(R.string.no_transactions)
            val emptyStateText = if (uiState.filters.count > 0) "Change the filters or search to see more results." else stringResource(
                R.string.no_transactions_for_query,
                searchQueryTextFieldValue.text
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = JvyFloatingAddClearance),
                state = listState

            ) {
                if (!uiState.failed && uiState.resultsMatchQuery && uiState.transactions.isNotEmpty()) {
                    item(key = "activity-summary", contentType = "summary") {
                        com.ivy.design.system.JvyTextButton({ summaryOpen = !summaryOpen },
                            Modifier.padding(horizontal = com.ivy.design.system.JvySpacing.Group)) {
                            androidx.compose.material3.Text(if (summaryOpen) "Hide activity summary" else "Activity summary")
                        }
                        if (summaryOpen) TransactionActivitySummary(uiState)
                    }
                }
                if (!uiState.failed && (!uiState.loading || (uiState.resultsMatchQuery && uiState.transactions.isNotEmpty()))) transactions(
                    baseData = AppBaseData(
                        baseCurrency = uiState.baseCurrency,
                        accounts = uiState.accounts,
                        categories = uiState.categories
                    ),
                    upcoming = null,
                    setUpcomingExpanded = { },
                    overdue = null,
                    setOverdueExpanded = { },
                    history = uiState.transactions,
                    onPayOrGet = { },
                    showHistoryScheduledActions = false,
                    emptyStateTitle = emptyStateTitle,
                    emptyStateText = emptyStateText,
                    dateDividerMarginTop = 16.dp,
                    shouldShowAccountSpecificColorInTransactions = uiState.shouldShowAccountSpecificColorInTransactions
                )


            }
        }
        JvyFloatingAddMenu("Transaction", "Add transaction", listOf(
            stringResource(R.string.expense) to { nav.navigateTo(com.ivy.navigation.EditTransactionScreen(null, TransactionType.EXPENSE)) },
            stringResource(R.string.income) to { nav.navigateTo(com.ivy.navigation.EditTransactionScreen(null, TransactionType.INCOME)) },
            stringResource(R.string.transfer) to { nav.navigateTo(com.ivy.navigation.EditTransactionScreen(null, TransactionType.TRANSFER)) },
        ), Modifier.align(androidx.compose.ui.Alignment.BottomEnd))
    }
}

@Composable
private fun TransactionActivitySummary(state: SearchState) {
    val totals = state.transactions.filterIsInstance<com.ivy.wallet.domain.data.TransactionHistoryDateDivider>()
    val income = totals.sumOf { it.income }.toBigDecimal()
    val expense = totals.sumOf { kotlin.math.abs(it.expenses) }.toBigDecimal()
    Column(Modifier.padding(horizontal = com.ivy.design.system.JvySpacing.Group)) {
        androidx.compose.material3.Text("Posted totals", style = com.ivy.design.system.JvyTypography.SectionTitle)
        androidx.compose.material3.Text("Income · " + com.ivy.design.system.financialText(
            com.ivy.ui.money.formatDecimalMoney(income, state.baseCurrency)))
        androidx.compose.material3.Text("Expenses · " + com.ivy.design.system.financialText(
            com.ivy.ui.money.formatDecimalMoney(expense, state.baseCurrency)))
    }
    com.ivy.legacy.ui.chart.ContextualActivityChart("search-activity", state.transactions, state.accounts, state.baseCurrency)
}

@Preview
@Composable
private fun Preview(isDark: Boolean = false) {
    IvyPreview(isDark) {
        SearchUi(
            uiState = SearchState(
                searchQuery = "",
                transactions = persistentListOf(),
                baseCurrency = "",
                accounts = persistentListOf(),
                categories = persistentListOf(),
                shouldShowAccountSpecificColorInTransactions = false
            ),
            onEvent = {}
        )
    }
}

/** For screenshot testing */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchUiTest(isDark: Boolean, focusSearch: Boolean = false, populated: Boolean = false) {
    val theme = if (isDark) Theme.DARK else Theme.LIGHT
    com.ivy.legacy.IvyWalletPreview(theme) {
        if (!populated) {
            SearchUi(
                uiState = SearchState(
                    searchQuery = "",
                    transactions = persistentListOf(),
                    baseCurrency = "",
                    accounts = persistentListOf(),
                    categories = persistentListOf(),
                    shouldShowAccountSpecificColorInTransactions = false
                ),
                focusSearch = focusSearch,
                onEvent = {},
            )
        } else {
            val bank = com.ivy.legacy.datamodel.Account("Checking", 0xff168059.toInt(), currency = "AED")
            fun tx(title: String, amount: String) = com.ivy.base.legacy.Transaction(
                bank.id, TransactionType.EXPENSE, java.math.BigDecimal(amount), title = title,
                dateTime = java.time.Instant.parse("2026-12-26T12:00:00Z"),
            )
            SearchUi(
                uiState = SearchState(
                    searchQuery = "coffee",
                    transactions = persistentListOf(
                        com.ivy.wallet.domain.data.TransactionHistoryDateDivider(java.time.LocalDate.parse("2026-12-26"), 0.0, 96.5),
                        tx("Coffee Shop", "18.50"), tx("Coffee beans", "42.00"), tx("Café with Sara", "36.00"),
                    ),
                    baseCurrency = "AED", accounts = persistentListOf(bank),
                    categories = persistentListOf(),
                    shouldShowAccountSpecificColorInTransactions = false,
                ),
                focusSearch = true,
                onEvent = {},
            )
        }
    }
}
