package com.ivy.piechart

import androidx.compose.foundation.ExperimentalFoundationApi
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.base.legacy.Theme
import com.ivy.ui.testing.PaparazziScreenshotTest
import com.ivy.ui.testing.PaparazziTheme
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalFoundationApi::class)
@RunWith(TestParameterInjector::class)
class SpendingBreakdownPaparazziTest(@TestParameter private val theme: PaparazziTheme) : PaparazziScreenshotTest() {
    @Test
    fun spendingBreakdown() = snapshot(theme) {
        SpendingBreakdownPreview(if (theme == PaparazziTheme.Dark) Theme.DARK else Theme.LIGHT)
    }
}
