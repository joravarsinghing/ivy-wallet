package com.ivy.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import com.ivy.design.system.IvyMaterial3Theme
import com.ivy.legacy.data.model.MainTab
import com.ivy.ui.testing.JvyAdaptivePreviewTest
import com.ivy.ui.testing.JvyPreviewWindow
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Test

/** Candidate animation render: the selected-pill indicator moves between tabs. */
class MainNavigationMotionPaparazziTest : JvyAdaptivePreviewTest(JvyPreviewWindow.Phone) {
    @Test
    fun selectedIndicatorMovesAcrossDestinations() {
        var tab by mutableStateOf(MainTab.HOME)
        val view = ComposeView(paparazzi.context).apply {
            setContent {
                IvyMaterial3Theme(isTrueBlack = false, dark = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                            MainNavigation(
                                tab = tab,
                                selectTab = { tab = it },
                                railWidth = 0.dp,
                                destinations = defaultMainTabs.map(mainDestinationByTab::getValue),
                                floating = true,
                            )
                        }
                    }
                }
                LaunchedEffect(Unit) {
                    delay(160)
                    tab = MainTab.MORE
                    delay(520)
                    tab = MainTab.ACCOUNTS
                }
            }
        }
        try {
            paparazzi.gif(view, end = 1100, fps = 20)
            assertEquals(MainTab.ACCOUNTS, tab)
        } finally {
            view.disposeComposition()
        }
    }
}
