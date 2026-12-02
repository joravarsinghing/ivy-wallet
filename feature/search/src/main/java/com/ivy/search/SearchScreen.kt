package com.ivy.search

import com.ivy.ui.R as HelpStrings
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import com.ivy.legacy.utils.densityScope
import com.ivy.legacy.utils.keyboardOnlyWindowInsets
import com.ivy.legacy.utils.keyboardVisibleState
import com.ivy.legacy.utils.selectEndTextFieldValue
import com.ivy.navigation.IvyPreview
import com.ivy.navigation.SearchScreen
import com.ivy.navigation.screenScopedViewModel
import com.ivy.navigation.navigation
import com.ivy.design.system.JvyScreenHeader
import com.ivy.ui.R
import com.ivy.wallet.ui.theme.modal.DURATION_MODAL_ANIM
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

@Composable
internal fun SearchUi(
    uiState: SearchState,
    focusSearch: Boolean = false,
    onEvent: (SearchEvent) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
    ) {
        val nav = navigation()
        JvyScreenHeader("Transactions", { nav.back() }, horizontalPadding = com.ivy.design.system.JvySpacing.Group, actions = {
            com.ivy.design.system.JvySectionHelp(
                HelpStrings.string.help_transactions_title,
                HelpStrings.string.help_transactions_body,
                HelpStrings.string.help_transactions_example,
                HelpStrings.string.help_transactions_why,
            )
            TransactionAddMenu { type -> nav.navigateTo(com.ivy.navigation.EditTransactionScreen(null, type)) }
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
            onSetSearchQueryTextField = {
                searchQueryTextFieldValue = it
                onEvent(SearchEvent.Search(it.text, typing = true))
            }
        )

        Spacer(Modifier.height(com.ivy.design.system.JvySpacing.Related))
        var filtersOpen by rememberSaveable { mutableStateOf(false) }
        var summaryOpen by rememberSaveable { mutableStateOf(false) }
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().padding(horizontal = com.ivy.design.system.JvySpacing.Group),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(com.ivy.design.system.JvySpacing.Related),
        ) {
            com.ivy.design.system.JvyOutlinedButton({ filtersOpen = true }, Modifier.weight(1f)) {
                androidx.compose.material3.Text(uiState.filters.dateLabel)
            }
            com.ivy.design.system.JvyOutlinedButton({ filtersOpen = true }) {
                val count = uiState.filters.count
                androidx.compose.material3.Text(if (count == 0) "Filters" else "Filters ($count)")
            }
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
            Column(Modifier.fillMaxWidth().padding(horizontal = com.ivy.design.system.JvySpacing.PageGutter)) {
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

            item {
                val keyboardVisible by keyboardVisibleState()
                val keyboardShownInsetDp by animateDpAsState(
                    targetValue = densityScope {
                        if (keyboardVisible) keyboardOnlyWindowInsets().bottom.toDp() else 0.dp
                    },
                    animationSpec = tween(DURATION_MODAL_ANIM)
                )

                Spacer(Modifier.height(keyboardShownInsetDp))
                // add keyboard height margin at bototm so the list can scroll to bottom
            }
        }
    }
}

@Composable
private fun TransactionAddMenu(openTransaction: (com.ivy.base.model.TransactionType) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        androidx.compose.material3.IconButton({ expanded = true }) {
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Add, "Add transaction")
        }
        androidx.compose.material3.DropdownMenu(expanded, { expanded = false }) {
            com.ivy.base.model.TransactionType.entries.forEach { type ->
                val label = when (type) {
                    com.ivy.base.model.TransactionType.INCOME -> R.string.income
                    com.ivy.base.model.TransactionType.EXPENSE -> R.string.expense
                    com.ivy.base.model.TransactionType.TRANSFER -> R.string.transfer
                }
                androidx.compose.material3.DropdownMenuItem({ androidx.compose.material3.Text(stringResource(label)) }, {
                    expanded = false
                    openTransaction(type)
                })
            }
        }
    }
}

@Composable
private fun TransactionActivitySummary(state: SearchState) {
    val totals = state.transactions.filterIsInstance<com.ivy.wallet.domain.data.TransactionHistoryDateDivider>()
    val income = totals.sumOf { it.income }.toBigDecimal()
    val expense = totals.sumOf { kotlin.math.abs(it.expenses) }.toBigDecimal()
    Column(Modifier.padding(horizontal = com.ivy.design.system.JvySpacing.PageGutter)) {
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
fun SearchUiTest(isDark: Boolean) {
    val theme = if (isDark) Theme.DARK else Theme.LIGHT
    IvyComponentPreview(theme = theme) {
        Preview(isDark)
    }
}
