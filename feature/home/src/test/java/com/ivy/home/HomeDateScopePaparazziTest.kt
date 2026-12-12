package com.ivy.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.base.legacy.Theme
import com.ivy.base.legacy.Transaction
import com.ivy.base.model.TransactionType
import com.ivy.legacy.IvyWalletPreview
import com.ivy.legacy.data.AppBaseData
import com.ivy.legacy.data.LegacyDueSection
import com.ivy.legacy.datamodel.Account
import com.ivy.ui.testing.JvyAdaptivePreviewTest
import com.ivy.ui.testing.JvyPreviewWindow
import com.ivy.wallet.domain.pure.data.IncomeExpensePair
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
@RunWith(TestParameterInjector::class)
class HomeDateScopePaparazziTest(@TestParameter window: JvyPreviewWindow) : JvyAdaptivePreviewTest(window) {
    private val scope = HomeDateWindow.ending(HomeTrendRange.THIRTY_DAYS, LocalDate.of(2026, 11, 3))
    private val account = Account(name = "Fictional bank", color = 0, currency = "AED")
    private val emptyDue = LegacyDueSection(persistentListOf(), true, IncomeExpensePair.zero())

    private fun text(node: SemanticsNode): List<String> = buildList {
        addAll(node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text })
        node.children.forEach { addAll(text(it)) }
    }

    @Test fun `account summary uses current native balances and respects privacy`() {
        val fixture = listOf("Bank" to "AED", "Travel" to "EUR", "Cash" to "AED", "Savings" to "AED")
            .mapIndexed { index, (name, currency) ->
                val colors = listOf(0xFFE56764, 0xFF2563EB, 0xFF16A34A, 0xFFE5BD47)
                com.ivy.wallet.domain.action.account.CalcAccBalanceAct.Output(
                    com.ivy.data.model.Account(
                        id = com.ivy.data.model.AccountId(java.util.UUID.randomUUID()),
                        name = com.ivy.data.model.primitive.NotBlankTrimmedString.unsafe(name),
                        asset = checkNotNull(com.ivy.data.model.primitive.AssetCode.from(currency).getOrNull()),
                        color = com.ivy.data.model.primitive.ColorInt(colors[index].toInt()), icon = null,
                        includeInBalance = true, orderNum = 0.0,
                    ), BigDecimal("725.00"),
                )
            }
        var labels = emptyList<String>()
        render {
            IvyWalletPreview(if (window.amoled) Theme.AMOLED_DARK else if (window.dark) Theme.DARK else Theme.LIGHT) {
                val view = LocalView.current
                Column(Modifier.drawWithContent {
                    drawContent()
                    labels = text((view as RootForTest).semanticsOwner.unmergedRootSemanticsNode)
                }) {
                    HomeAccountSummary(fixture, hidden = false)
                    HomeAccountSummary(fixture, hidden = true)
                }
            }
        }
        assertTrue(labels.any { it.contains("725.00 EUR") })
        assertEquals(3, labels.count { it.contains("725.00") })
        assertFalse(labels.contains("Savings"))
        assertTrue(labels.contains("Show all accounts"))
    }

    @Test fun `the same explicit date scope is composed on all three cards`() {
        var labels = emptyList<String>()
        render {
            IvyWalletPreview(if (window.amoled) Theme.AMOLED_DARK else if (window.dark) Theme.DARK else Theme.LIGHT) {
                val view = LocalView.current
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).drawWithContent {
                    drawContent()
                    labels = text((view as RootForTest).semanticsOwner.unmergedRootSemanticsNode)
                }, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    HomeTrendCard(HomeTrendState(window = scope), "AED", false, {}, {}, {}, {})
                    val spending = buildHomeSpendingBreakdown(
                        listOf("Insurance", "Food & Drinks", "Bills & Fees", "Transport", "Coffee").mapIndexed { index, name ->
                            HomeSpendingBreakdownRow(
                                categoryId = name, label = name,
                                color = listOf(0xFF8751CE, 0xFF18BA92, 0xFFDF506F, 0xFF4689CA, 0xFFA58247)[index].toInt(),
                                amount = java.math.BigDecimal.valueOf((5L - index) * 100),
                                percentage = java.math.BigDecimal.ZERO,
                            )
                        },
                    )
                    HomeSpendingBreakdownCard(spending, "AED", false, dateWindow = scope)
                    HomeCompactActivity(AppBaseData("AED", persistentListOf(account), persistentListOf()),
                        emptyDue, emptyDue, emptyList(), false, {}, {}, {}, dateWindow = scope)
                }
            }
        }
        assertEquals(3, labels.count { it.contains(scope.displayLabel()) })
        assertTrue(labels.any { it.contains("No activity in this period") })
        assertFalse(labels.contains("Planned payments"))
    }

    @Test fun `upcoming actions remain a separate panel even with empty selected history`() {
        var labels = emptyList<String>()
        val upcoming = emptyDue.copy(trns = persistentListOf(Transaction(account.id, TransactionType.EXPENSE,
            BigDecimal("42.25"), title = "Fictional upcoming payment", dueDate = Instant.parse("2026-11-10T12:00:00Z"))))
        render {
            IvyWalletPreview(if (window.amoled) Theme.AMOLED_DARK else if (window.dark) Theme.DARK else Theme.LIGHT) {
                val view = LocalView.current
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).drawWithContent {
                    drawContent()
                    labels = text((view as RootForTest).semanticsOwner.unmergedRootSemanticsNode)
                }) {
                    HomeCompactActivity(AppBaseData("AED", persistentListOf(account), persistentListOf()),
                        upcoming, emptyDue, emptyList(), false, {}, {}, {}, dateWindow = scope)
                }
            }
        }
        assertTrue(labels.indexOf("Planned payments") in 0 until labels.indexOf("Recent activity"))
        assertTrue(labels.contains("Fictional upcoming payment"))
        assertTrue(labels.contains("Mark paid"))
        assertTrue(labels.any { it.contains("No activity in this period") })
    }
}
