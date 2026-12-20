package com.ivy.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.ivy.design.system.JvyExportLabel
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import com.ivy.navigation.ImportScreen
import com.ivy.navigation.WalletDataScreen
import com.ivy.navigation.navigation
import com.ivy.navigation.screenScopedViewModel

fun googleDriveConfigured(): Boolean = BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

@Composable
fun WalletDataScreen(screen: WalletDataScreen) {
    val vm: SettingsViewModel = screenScopedViewModel()
    val nav = navigation()
    val pending = vm.pendingDriveReview
    val syncStatus by vm.walletSync.status.collectAsState()
    LaunchedEffect(pending) {
        pending?.let { id ->
            vm.clearDriveReview()
            nav.navigateTo(ImportScreen(screen.launchedFromOnboarding, driveReviewId = id))
        }
    }
    val showDrive = googleDriveConfigured() || vm.googleAccountEmail != null
    DriveBackupScreen(
        vm = vm,
        title = stringResource(if (screen.restoreOnly) R.string.wallet_data_drive_restore else R.string.wallet_data_title),
        onBack = { nav.back() },
        allowUpload = !screen.restoreOnly,
        allowRestore = !syncStatus.enabled,
        showDrive = showDrive,
        importOptions = { busy ->
            if (!screen.restoreOnly) {
                WalletSyncCard(vm.walletSync)
                WalletDataCard(
                    title = stringResource(com.ivy.ui.R.string.import_data),
                    description = if (syncStatus.enabled) "This wallet is linked. Backups can’t be imported into a linked wallet. Open the backup in a separate unlinked installation or profile."
                    else stringResource(R.string.wallet_data_import_help),
                ) {
                    if (!syncStatus.enabled) JvyOutlinedButton({ nav.navigateTo(ImportScreen(launchedFromOnboarding = false)) }, enabled = !busy) {
                        Text(stringResource(com.ivy.ui.R.string.import_data))
                    }
                }
            } else if (!showDrive) {
                Text(stringResource(R.string.wallet_data_drive_unavailable), style = JvyTypography.Body)
            }
        },
        exportOptions = { busy ->
            if (!screen.restoreOnly) {
                BackupStatus(vm.lastWalletBackup, saving = vm.localBackupSaving, failed = vm.backupFailed, enabled = !busy) {
                    vm.onEvent(SettingsEvent.BackupData)
                }
                WalletDataCard(
                    title = stringResource(com.ivy.ui.R.string.export_to_csv),
                    description = stringResource(R.string.wallet_data_csv_help),
                ) {
                    val exportingCsv = vm.fileExportBusy && !vm.localBackupSaving
                    JvyOutlinedButton({ vm.onEvent(SettingsEvent.ExportToCsv) }, enabled = !busy) {
                        JvyExportLabel(stringResource(if (exportingCsv) R.string.wallet_data_csv_saving else com.ivy.ui.R.string.export_to_csv))
                    }
                }
            }
        },
    )
}

@Composable
private fun WalletDataCard(title: String, description: String, action: @Composable () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth(), shape = JvyShapes.Card) {
        Column(Modifier.padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            Text(title, style = JvyTypography.SectionTitle)
            Text(description, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
            action()
        }
    }
}
