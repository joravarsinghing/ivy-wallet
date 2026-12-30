package com.ivy.design.system

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Custom accent + foreground contrast across buttons, selection controls and dialogs. */
@RunWith(TestParameterInjector::class)
class AccentComponentsPaparazziTest(@TestParameter private val mode: AccentMode) {
    enum class AccentMode { Light, Dark, Amoled }

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6_PRO.copy(
            screenWidth = 360, screenHeight = 800, density = ScreenDensity.MEDIUM,
            orientation = ScreenOrientation.PORTRAIT,
        ),
        showSystemUi = false,
    )

    @Test
    fun customAccentComponents() {
        val accents = listOf("F2C94C", "7B1FA2", "00A86B", "E91E63")
        accents.forEach { hex ->
            val accent = Color(0xFF000000 or hex.toLong(16))
            paparazzi.snapshot(name = "${mode.name}_$hex") {
                CompositionLocalProvider(LocalJvyAccent provides accent) {
                    IvyMaterial3Theme(isTrueBlack = mode == AccentMode.Amoled, dark = mode != AccentMode.Light) {
                        val colors = MaterialTheme.colorScheme
                        Surface(Modifier.fillMaxSize(), color = colors.background) {
                            Column(Modifier.padding(JvySpacing.PageGutter), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                                JvyScreenHeader("Accent ${mode.name}", {}, horizontalPadding = 0.dp)
                                Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                                    JvyButton({}) { Text("Primary") }
                                    JvyOutlinedButton({}) { Text("Outlined") }
                                }
                                JvyTextButton({}) { Text("Text action") }
                                Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related), verticalAlignment = Alignment.CenterVertically) {
                                    FilterChip(true, {}, { Text("Selected") }, colors = jvyFilterChipColors())
                                    FilterChip(false, {}, { Text("Unselected") }, colors = jvyFilterChipColors())
                                    JvySwitch(checked = true, onCheckedChange = null)
                                }
                                Surface(color = colors.primary, contentColor = colors.onPrimary, shape = JvyShapes.Card) {
                                    Text("Selected surface", Modifier.fillMaxWidth().padding(JvySpacing.ActionInset))
                                }
                                Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer, shape = JvyShapes.Card) {
                                    Text("Selected container", Modifier.fillMaxWidth().padding(JvySpacing.ActionInset))
                                }
                                Spacer(Modifier.height(JvySpacing.Related))
                                Box(Modifier.fillMaxWidth().height(330.dp)) {
                                    JvyFormDialogFrame(
                                        title = "Edit item",
                                        onClose = {},
                                        footer = {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                                                JvyOutlinedButton({}, Modifier.weight(1f)) { Text("Cancel") }
                                                JvyButton({}, Modifier.weight(1f)) { Text("Save") }
                                            }
                                        },
                                    ) {
                                        Text("Dialog body uses the theme foreground.", style = JvyTypography.Body)
                                        JvyTextButton({}) { Text("Secondary link") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
