package com.ivy.search

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.base.legacy.Theme
import com.ivy.legacy.IvyWalletPreview
import com.ivy.ui.testing.JvyAdaptivePreviewTest
import com.ivy.ui.testing.JvyPreviewWindow
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class SearchAdaptivePaparazziTest(@TestParameter window: JvyPreviewWindow) : JvyAdaptivePreviewTest(window) {
    private fun snapshot(failed: Boolean) = render {
        IvyWalletPreview(if (window.amoled) Theme.AMOLED_DARK else if (window.dark) Theme.DARK else Theme.LIGHT) {
            SearchUi(SearchState("Fictional public transport", persistentListOf(), "AED", persistentListOf(), persistentListOf(),
                false, loading = !failed, failed = failed)) {}
        }
    }
    @Test fun filteredHistoryShowsTransactionsBeforeTheChart() = render {
        IvyWalletPreview(if (window.amoled) Theme.AMOLED_DARK else if (window.dark) Theme.DARK else Theme.LIGHT) {
            val date = java.time.LocalDate.parse("2026-11-27")
            val bank = com.ivy.legacy.datamodel.Account("Everyday account", 0)
            val row = com.ivy.base.legacy.Transaction(
                bank.id, com.ivy.base.model.TransactionType.EXPENSE, java.math.BigDecimal("27.00"),
                title = "Lunch", dateTime = java.time.Instant.parse("2026-11-27T12:00:00Z"),
            )
            SearchUi(SearchState("", persistentListOf(
                com.ivy.wallet.domain.data.TransactionHistoryDateDivider(date, 0.0, 27.0), row,
            ), "AED", persistentListOf(bank), persistentListOf(), false,
                filters = TransactionFilters(date.withDayOfMonth(1), date, account = bank.id))) {}
        }
    }

    @Test fun loadingRetainsQuery() = snapshot(false)
    @Test fun retryRetainsQuery() = snapshot(true)
}
