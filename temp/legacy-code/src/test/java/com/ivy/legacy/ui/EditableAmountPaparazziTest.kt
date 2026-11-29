package com.ivy.wallet.ui.theme.modal.edit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.ivy.base.legacy.Theme
import com.ivy.legacy.IvyWalletPreview
import org.junit.Rule
import org.junit.Test

class EditableAmountPaparazziTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6_PRO.copy(screenWidth = 320, screenHeight = 640,
            density = com.android.resources.Density.MEDIUM), showSystemUi = false,
    )

    @Test fun narrowDarkLargeType() = paparazzi.snapshot {
        IvyWalletPreview(Theme.DARK) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                Box(Modifier.padding(16.dp)) {
                    EditableAmountValue(TextFieldValue("12345.67", TextRange(0, 1)), "AED") {}
                }
            }
        }
    }
}
