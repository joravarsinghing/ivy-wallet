package com.ivy.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.ui.testing.JvyAdaptivePreviewTest
import com.ivy.ui.testing.JvyPreviewWindow
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(TestParameterInjector::class)
class DriveBackupPaparazziTest(@TestParameter window: JvyPreviewWindow) : JvyAdaptivePreviewTest(window) {
    @Test
    fun connectedAccountAndBackupActions() = render {
        Box(Modifier.padding(JvySpacing.PageGutter)) {
            ConnectedBackup()
        }
    }

    @Test
    fun walletDataWithImportAndExport() = render {
        WalletDataLayout(
            title = stringResource(R.string.wallet_data_title),
            onBack = {},
            busy = false,
            importOptions = {
                val title = stringResource(com.ivy.ui.R.string.import_data)
                WalletDataCard(title, stringResource(R.string.wallet_data_import_help)) {
                    JvyOutlinedButton({}) { Text(title) }
                }
            },
            driveOptions = { ConnectedBackup() },
            exportOptions = {
                WalletLocalBackupCard(
                    lastBackup = null, saving = false, failed = false, savingCsv = false,
                    enabled = true, onBackup = {}, onExportCsv = {},
                )
            },
        )
    }

    @Composable
    private fun ConnectedBackup() {
        DriveBackupCard(
                email = "wallet@example.com",
                onEmailChange = {},
                lastBackup = SavedWalletBackup(Instant.parse("2026-12-26T14:00:00Z"), "Jvy backup"),
                stage = null,
                busy = false,
                enabled = true,
                allowUpload = true,
                allowRestore = true,
                working = false,
                error = null,
                onUpload = {},
                onRestore = {},
        )
    }
}
