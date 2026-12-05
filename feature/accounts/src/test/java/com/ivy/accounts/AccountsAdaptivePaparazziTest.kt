package com.ivy.accounts

import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density as ScreenDensity
import com.android.resources.ScreenOrientation
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.base.legacy.Theme
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyFormDialogFrame
import com.ivy.design.system.JvyReorderFrame
import com.ivy.design.system.JvyReorderRow
import com.ivy.legacy.IvyWalletPreview
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class AccountsAdaptivePaparazziTest(@TestParameter private val window: Window) {
    enum class Window(val width: Int, val height: Int, val font: Float = 1f) {
        SmallPhone(320, 640), Phone(360, 800), Fold(720, 720), DeX(1280, 800),
        LargeText(360, 800, 2f), FoldLargeText(720, 720, 2f), Landscape(640, 360),
    }
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6_PRO.copy(
        screenWidth = window.width, screenHeight = window.height, density = ScreenDensity.MEDIUM,
        orientation = if (window.width > window.height) ScreenOrientation.LANDSCAPE else ScreenOrientation.PORTRAIT), showSystemUi = false)
    private fun snapshot(hidden: Boolean = false, empty: Boolean = false, compact: Boolean = false) {
        val data = accountPreviewState(compact).let { sample ->
            sample.copy(hideBalances = hidden, accountsData = if (empty) persistentListOf() else sample.accountsData,
                totalBalanceWithExcluded = if (empty) "0" else sample.totalBalanceWithExcluded,
                totalBalanceWithoutExcluded = if (empty) "0" else sample.totalBalanceWithoutExcluded)
        }
        paparazzi.snapshot {
            IvyWalletPreview(if (window == Window.Fold || window == Window.FoldLargeText) Theme.DARK else Theme.LIGHT) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, window.font)) { AccountsContent(data) }
            }
        }
    }
    @Test fun accounts() = snapshot()
    @Test fun hiddenBalances() = snapshot(hidden = true)
    @Test fun emptyAccounts() = snapshot(empty = true)
    @Test fun compactAccounts() = snapshot(compact = true)

    @Test fun chartHelpHasRoomBelowItsLastLine() {
        paparazzi.snapshot {
            IvyWalletPreview(Theme.DARK) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, window.font)) {
                    JvyFormDialogFrame("Where your everyday money is", onClose = {}) {
                        Text("Each bar shows how much is in one account. Switch currencies to compare accounts that use the same money.")
                    }
                }
            }
        }
    }

    @Test fun sharedReorderRows() {
        paparazzi.snapshot {
            IvyWalletPreview(Theme.DARK) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, window.font)) {
                    JvyReorderFrame("Reorder", onClose = {}, onSave = {}) {
                        listOf("Everyday checking", "Cash", "Emergency fund").forEachIndexed { index, name ->
                            JvyReorderRow(name, index > 0, index < 2, onMove = {}) { Text(name) }
                        }
                    }
                }
            }
        }
    }

    @Test fun reorderFooterStaysVisibleWithMoreRowsThanFit() {
        var listBounds = Rect.Zero
        var saveBounds = Rect.Zero
        paparazzi.snapshot {
            IvyWalletPreview(Theme.DARK) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, window.font)) {
                    JvyFormDialogFrame("Reorder", onClose = {}, scrollBody = false, footer = {
                        JvyButton({}, Modifier.fillMaxWidth().onGloballyPositioned {
                            saveBounds = it.boundsInRoot()
                        }) { Text("Save") }
                    }) {
                        LazyColumn(Modifier.fillMaxWidth().onGloballyPositioned {
                            listBounds = it.boundsInRoot()
                        }) {
                            items(30) { Text("Account ${it + 1}") }
                        }
                    }
                }
            }
        }
        assertTrue("The reorder list has a visible viewport", listBounds.height > 0f)
        assertTrue("Save has a full touch target", saveBounds.height >= 48f)
        assertTrue("The list ends above Save", listBounds.bottom < saveBounds.top)
        assertTrue("Save stays inside the window", saveBounds.bottom < window.height)
    }
}
