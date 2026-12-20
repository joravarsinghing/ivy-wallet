package com.ivy.home.financialhealth

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.ivy.design.system.IvyMaterial3Theme
import com.ivy.domain.usecase.financialhealth.EmergencyBaselineResult
import com.ivy.domain.usecase.financialhealth.FinancialHealthInput
import com.ivy.domain.usecase.financialhealth.FinancialHealthUserData
import com.ivy.domain.usecase.financialhealth.calculateFinancialHealthReport
import com.ivy.navigation.FinancialHealthPage
import com.ivy.navigation.FinancialHealthScreen
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class FinancialHealthInteractionPaparazziTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6_PRO.copy(screenWidth = 360, screenHeight = 800, density = Density.MEDIUM),
        showSystemUi = false,
    )

    @Test fun overviewOpensScenarioAndSharedBackReturnsToTheOverview() {
        val date = LocalDate.of(2026, 10, 14)
        val example = FinancialHealthState.Ready(date, "AED", BigDecimal("1000"),
            calculateFinancialHealthReport(FinancialHealthInput(date, "AED")), false)
        val transitions = mutableListOf<FinancialHealthPage>()
        val view = ComposeView(paparazzi.context).apply {
            setContent {
                IvyMaterial3Theme(isTrueBlack = false) {
                    var page by remember { mutableStateOf(FinancialHealthPage.OVERVIEW) }
                    val actualView = LocalView.current
                    FinancialHealthContent(page, example, {
                        page = FinancialHealthPage.OVERVIEW
                        transitions += page
                    }, { destination ->
                        page = (destination as FinancialHealthScreen).page
                        transitions += page
                    }, {})
                    LaunchedEffect(Unit) {
                        fun root() = (actualView as RootForTest).semanticsOwner.rootSemanticsNode
                        delay(100)
                        val scenario = root().find { node ->
                            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Scenario Lab" } == true
                        }
                        assertTrue(scenario?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
                        delay(100)
                        val back = root().find { it.config.getOrNull(SemanticsProperties.TestTag) == "subsection_back" }
                        assertNotNull(back)
                        assertTrue(back?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
                    }
                }
            }
        }
        try {
            paparazzi.gif(view, end = 450, fps = 10)
        } finally {
            view.disposeComposition()
        }
        assertEquals(listOf(FinancialHealthPage.SCENARIO, FinancialHealthPage.OVERVIEW), transitions)
    }

    @Test fun guideSwitchesToolsAndRevealsAssumptions() {
        val date = LocalDate.of(2026, 10, 14)
        val example = FinancialHealthState.Ready(
            date, "AED", BigDecimal("1000"),
            calculateFinancialHealthReport(FinancialHealthInput(date, "AED")), false,
            userData = FinancialHealthUserData(monthlyEmergencyContribution = "100"),
            baseline = EmergencyBaselineResult(BigDecimal("1000"), 3, false, "sample"),
            emergencyReserves = BigDecimal("2000"),
        )
        val view = ComposeView(paparazzi.context).apply {
            setContent {
                IvyMaterial3Theme(isTrueBlack = false) {
                    val actualView = LocalView.current
                    FinancialHealthContent(FinancialHealthPage.GUIDE, example, {}, {}, {})
                    LaunchedEffect(Unit) {
                        fun root() = (actualView as RootForTest).semanticsOwner.rootSemanticsNode
                        fun click(text: String): Boolean = root().find { node ->
                            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
                        }?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke() ?: false
                        delay(100)
                        assertTrue(click("Investment growth planner"))
                        delay(100)
                        assertNotNull(root().find { node ->
                            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Projected value" } == true
                        })
                        assertTrue(click("Adjust assumptions"))
                        delay(100)
                        assertNotNull(root().find { node ->
                            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Annual return assumption (%)" } == true
                        })
                    }
                }
            }
        }
        try {
            paparazzi.gif(view, end = 600, fps = 10)
        } finally {
            view.disposeComposition()
        }
    }

    private fun SemanticsNode.find(predicate: (SemanticsNode) -> Boolean): SemanticsNode? =
        if (predicate(this)) this else children.firstNotNullOfOrNull { it.find(predicate) }
}
