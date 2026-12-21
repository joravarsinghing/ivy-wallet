package com.ivy.main.settlements

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.app.ActivityOptionsCompat
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.ivy.data.db.entity.TagEntity
import com.ivy.data.settlements.SettlementKind
import com.ivy.design.system.IvyMaterial3Theme
import com.ivy.navigation.SettlementWorkspace
import kotlinx.coroutines.delay
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Invokes real selection semantics on the laid-out list; not a physical-device long-press test. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SettlementListInteractionPaparazziTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6_PRO.copy(screenWidth = 360, screenHeight = 800, density = Density.MEDIUM),
        showSystemUi = false,
    )

    private fun find(root: SemanticsNode, tag: String): SemanticsNode? =
        if (root.config.getOrNull(SemanticsProperties.TestTag) == tag) root
        else root.children.firstNotNullOfOrNull { find(it, tag) }

    private fun findText(root: SemanticsNode, text: String): SemanticsNode? {
        if (root.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true) return root
        return root.children.firstNotNullOfOrNull { findText(it, text) }
    }

    @Test
    fun longPressEntersSelectionSelectAllAndRowToggleUpdateCount() {
        val context = SettlementContext("AED", emptyList<TagEntity>(), null, emptySet(), false, emptyList())
        val first = createSettlement(
            SettlementKind.REIMBURSEMENT, "Toll", "AED", "25", null, emptyList(), null,
            "Company", false, "", emptySet(), null,
        ).copy(expenseDate = "2026-12-01")
        val second = createSettlement(
            SettlementKind.REIMBURSEMENT, "Lunch", "AED", "40", null, emptyList(), null,
            "Company", false, "", emptySet(), null,
        ).copy(expenseDate = "2026-12-02")
        val view = ComposeView(paparazzi.context).apply {
            setContent {
                IvyMaterial3Theme(isTrueBlack = false) {
                    val actualView = LocalView.current
                    val registry = object : ActivityResultRegistryOwner {
                        override val activityResultRegistry = object : ActivityResultRegistry() {
                            override fun <I, O> onLaunch(
                                requestCode: Int,
                                contract: ActivityResultContract<I, O>,
                                input: I,
                                options: ActivityOptionsCompat?,
                            ) = Unit
                        }
                    }
                    CompositionLocalProvider(LocalActivityResultRegistryOwner provides registry) {
                        SettlementList(
                            records = listOf(first, second),
                            context = context,
                            showSettled = false,
                            setShowSettled = {},
                            tag = null,
                            selectTag = {},
                            fromPurchase = false,
                            onCreate = {},
                            onSelect = {},
                            onExport = { _, _, _ -> },
                            workspace = SettlementWorkspace.REIMBURSEMENTS,
                            onDuplicate = {},
                            onRepeat = {},
                            onBulkDelete = { _, _ -> },
                            onBulkTags = { _, _, _, _ -> },
                            onReorder = { _, _, done -> done() },
                            busy = false,
                            clearError = {},
                        )
                    }
                    LaunchedEffect(Unit) {
                        fun root() = (actualView as RootForTest).semanticsOwner.rootSemanticsNode
                        fun node(tag: String) = checkNotNull(find(root(), tag)) { "Missing $tag" }
                        fun click(tag: String) {
                            val target = node(tag)
                            assertNull(target.config.getOrNull(SemanticsProperties.Disabled))
                            assertTrue(target.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
                        }
                        delay(200)
                        assertNull(find(root(), "claim_selection_bar"))
                        val row = node("settlement_row_${first.id}")
                        assertTrue(row.config.getOrNull(SemanticsActions.OnLongClick)?.action?.invoke() == true)
                        delay(200)
                        assertNotNull(node("claim_selection_bar"))
                        assertNotNull(findText(root(), "1 selected"))
                        click("claim_selection_all")
                        delay(200)
                        assertNotNull(findText(root(), "2 selected"))
                        click("settlement_row_${second.id}")
                        delay(200)
                        assertNotNull(findText(root(), "1 selected"))
                        val exit = root().children.firstNotNullOfOrNull { child ->
                            find(child, "claim_selection_bar")?.let { bar ->
                                bar.children.flatMap { it.children }.firstOrNull {
                                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { label -> label == "Exit selection" } == true
                                }
                            }
                        }
                        assertNotNull(exit)
                        assertTrue(exit?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
                        delay(200)
                        assertNull(find(root(), "claim_selection_bar"))
                    }
                }
            }
        }
        try {
            paparazzi.gif(view, end = 1400, fps = 10)
        } finally {
            view.disposeComposition()
        }
    }
}
