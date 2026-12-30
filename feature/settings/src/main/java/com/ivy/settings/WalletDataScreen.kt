package com.ivy.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.ivy.design.system.JvyExportLabel
import com.ivy.design.system.JvyIcons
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
                val exportingCsv = vm.fileExportBusy && !vm.localBackupSaving
                WalletLocalBackupCard(
                    lastBackup = vm.lastWalletBackup,
                    saving = vm.localBackupSaving,
                    failed = vm.backupFailed,
                    savingCsv = exportingCsv,
                    enabled = !busy,
                    onBackup = { vm.onEvent(SettingsEvent.BackupData) },
                    onExportCsv = { vm.onEvent(SettingsEvent.ExportToCsv) },
                )
            }
        },
    )
}

@Composable
internal fun WalletLocalBackupCard(
    lastBackup: SavedWalletBackup?,
    saving: Boolean,
    failed: Boolean,
    savingCsv: Boolean,
    enabled: Boolean,
    onBackup: () -> Unit,
    onExportCsv: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceVariant),
    ) {
        Column(Modifier.padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(JvySpacing.TouchTarget).clip(JvyShapes.Card).background(colors.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(JvyIcons.Download, contentDescription = null, tint = colors.primary)
                }
                Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
                    Text(stringResource(R.string.wallet_local_title), style = JvyTypography.SectionTitle)
                    Text(
                        stringResource(R.string.wallet_local_body),
                        style = JvyTypography.Supporting,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                if (lastBackup == null) {
                    Text(stringResource(R.string.wallet_backups_none), style = JvyTypography.Supporting)
                } else {
                    val date = java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM)
                        .withLocale(LocalConfiguration.current.locales[0])
                        .withZone(java.time.ZoneId.systemDefault()).format(lastBackup.savedAt)
                    Text(stringResource(R.string.wallet_backups_last_saved, date), style = JvyTypography.Supporting,
                        color = colors.onSurfaceVariant)
                    lastBackup.name?.let { Text(it, style = JvyTypography.Supporting, color = colors.onSurfaceVariant) }
                }
                if (failed) Text(stringResource(R.string.wallet_backups_failed), style = JvyTypography.Supporting,
                    color = colors.error)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
            ) {
                JvyOutlinedButton(onBackup, Modifier.weight(1f), enabled = enabled) {
                    JvyExportLabel(stringResource(if (saving) R.string.wallet_backups_saving else R.string.wallet_backup_wallet))
                }
                JvyOutlinedButton(onExportCsv, Modifier.weight(1f), enabled = enabled) {
                    JvyExportLabel(stringResource(if (savingCsv) R.string.wallet_data_csv_saving else R.string.wallet_export_csv))
                }
            }
        }
    }
}

@Composable
internal fun WalletDataCard(title: String, description: String, action: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            Text(title, style = JvyTypography.SectionTitle)
            Text(description, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
            action()
        }
    }
}
