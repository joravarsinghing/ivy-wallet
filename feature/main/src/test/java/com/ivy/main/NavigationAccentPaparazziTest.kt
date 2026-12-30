package com.ivy.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density as ScreenDensity
import com.android.resources.ScreenOrientation
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.design.system.IvyMaterial3Theme
import com.ivy.design.system.LocalJvyAccent
import com.ivy.legacy.data.model.MainTab
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class NavigationAccentPaparazziTest(@TestParameter private val mode: NavAccentMode) {
    enum class NavAccentMode { Light, Dark, Amoled }

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6_PRO.copy(
            screenWidth = 360, screenHeight = 800, density = ScreenDensity.MEDIUM,
            orientation = ScreenOrientation.PORTRAIT,
        ),
        showSystemUi = false,
    )

    @Test
    fun floatingNavigationUsesAccentAndReadableForeground() {
        listOf("F2C94C", "7B1FA2", "00A86B").forEach { hex ->
            val accent = Color(0xFF000000 or hex.toLong(16))
            paparazzi.snapshot(name = "${mode.name}_$hex") {
                CompositionLocalProvider(LocalJvyAccent provides accent) {
                    IvyMaterial3Theme(isTrueBlack = mode == NavAccentMode.Amoled, dark = mode != NavAccentMode.Light) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                                MainNavigation(
                                    tab = MainTab.ACCOUNTS,
                                    selectTab = {},
                                    railWidth = 0.dp,
                                    destinations = defaultMainTabs.map(mainDestinationByTab::getValue),
                                    floating = true,
                                    modifier = Modifier,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
