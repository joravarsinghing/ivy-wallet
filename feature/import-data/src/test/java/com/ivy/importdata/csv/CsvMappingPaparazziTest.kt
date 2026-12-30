package com.ivy.importdata.csv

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
class CsvMappingPaparazziTest(@TestParameter window: JvyPreviewWindow) : JvyAdaptivePreviewTest(window) {
    @Test
    fun mappedFile() = render {
        val headers = listOf("Amount", "Type", "Date", "Account", "Currency")
        val values = listOf("24.50", "Expense", "12/28/2026", "Checking", "AED")
        fun <T> mapping(column: Int, metadata: T) =
            ColumnMapping(headers[column], "", headers[column], column, metadata, true)
        fun status(column: Int) = MappingStatus(listOf(values[column]), success = true)

        val state = CSVState(
                uiState = UIState.Idle,
                columns = CSVRow(headers),
                csv = persistentListOf(CSVRow(headers), CSVRow(values)),
                important = ImportantFields(
                    amount = mapping(0, 2),
                    amountStatus = status(0),
                    type = mapping(1, TrnTypeMetadata("Income", "Expense", "Transfer")),
                    typeStatus = status(1),
                    date = mapping(2, DateMetadata.MonthFirst),
                    dateStatus = status(2),
                    account = mapping(3, Unit),
                    accountStatus = status(3),
                    accountCurrency = mapping(4, Unit),
                    accountCurrencyStatus = status(4),
                ),
                transfer = null,
                optional = null,
                continueEnabled = true,
        )
        IvyWalletPreview(if (window.amoled) Theme.AMOLED_DARK else if (window.dark) Theme.DARK else Theme.LIGHT) {
            ImportUI(state = state, launchedFromOnboarding = false, onEvent = {}, onBack = {})
        }
    }
}
