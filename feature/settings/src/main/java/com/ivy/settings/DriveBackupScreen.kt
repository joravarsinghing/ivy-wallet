package com.ivy.settings

import android.accounts.Account
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyFormDialogFrame
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvySubsectionScaffold
import com.ivy.design.system.JvyTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun DriveBackupScreen(
    vm: SettingsViewModel,
    title: String,
    onBack: () -> Unit,
    showDrive: Boolean,
    allowUpload: Boolean,
    allowRestore: Boolean = true,
    importOptions: @Composable (busy: Boolean) -> Unit = {},
    exportOptions: @Composable (busy: Boolean) -> Unit = {},
) {
    val email = vm.googleAccountEmail
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val client = remember(activity) { activity?.let { Identity.getAuthorizationClient(it) } }
    val scope = rememberCoroutineScope()
    var authorizing by remember(email) { mutableStateOf<DriveAction?>(null) }
    var pendingConsent by rememberSaveable(email) { mutableStateOf<DriveAction?>(null) }
    var confirm by rememberSaveable(email) { mutableStateOf(false) }
    val activeAction = pendingConsent ?: authorizing ?: vm.driveAction.takeIf { vm.driveBusy }
    val busy = activeAction != null || vm.fileExportBusy
    BackHandler { if (!busy) onBack() }

    fun accept(result: AuthorizationResult, action: DriveAction) {
        val token = result.accessToken
        if (email == null || token.isNullOrBlank() || DRIVE_FILE_SCOPE !in result.grantedScopes) {
            vm.showDriveError(action, R.string.drive_backup_connect_failed)
        } else when (action) {
            DriveAction.Upload -> vm.authorizeDrive(email, token)
            DriveAction.Restore -> vm.restoreLatestDriveBackup(email, token)
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val action = pendingConsent
        pendingConsent = null
        if (action != null && result.resultCode == Activity.RESULT_OK && client != null) {
            try {
                accept(client.getAuthorizationResultFromIntent(result.data), action)
            } catch (_: Exception) {
                vm.showDriveError(action, R.string.drive_backup_connect_failed)
            }
        }
    }

    fun authorize(action: DriveAction) {
        if (client == null || email == null || busy) return
        vm.showDriveError(action, null)
        authorizing = action
        scope.launch {
            try {
                val request = AuthorizationRequest.builder().setAccount(Account(email, "com.google"))
                    .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE))).build()
                val result = client.authorize(request).await()
                val resolution = result.pendingIntent
                if (result.hasResolution() && resolution != null) {
                    pendingConsent = action
                    launcher.launch(IntentSenderRequest.Builder(resolution).build())
                } else accept(result, action)
            } catch (error: CancellationException) {
                pendingConsent = null
                throw error
            } catch (_: Exception) {
                pendingConsent = null
                vm.showDriveError(action, R.string.drive_backup_connect_failed)
            } finally {
                authorizing = null
            }
        }
    }

    val uploadStatus = activeAction == DriveAction.Upload
    val restoreStatus = activeAction == DriveAction.Restore
    val uploadError = vm.driveError.takeIf { vm.driveAction == DriveAction.Upload }
    val restoreError = vm.driveError.takeIf { vm.driveAction == DriveAction.Restore }

    WalletDataLayout(
        title = title,
        onBack = onBack,
        busy = busy,
        importOptions = { importOptions(busy) },
        exportOptions = { exportOptions(busy) },
        driveOptions = {
            if (showDrive) {
                DriveBackupCard(
                    email = vm.googleAccountEmail,
                    onEmailChange = vm::setGoogleAccountEmail,
                    lastBackup = vm.lastDriveBackup,
                    stage = vm.driveStage,
                    busy = busy,
                    enabled = email != null && client != null && !busy,
                    allowUpload = allowUpload,
                    allowRestore = allowRestore,
                    working = uploadStatus || restoreStatus,
                    error = uploadError ?: restoreError,
                    onUpload = { confirm = true },
                    onRestore = { authorize(DriveAction.Restore) },
                )
            }
        },
    )

    if (confirm && email != null) {
        val close = { confirm = false }
        Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            JvyFormDialogFrame(
                title = stringResource(R.string.drive_backup_upload),
                onClose = close,
                bodyPadding = PaddingValues(horizontal = JvySpacing.PageGutter, vertical = JvySpacing.Group),
                footer = {
                    JvyButton({ close(); authorize(DriveAction.Upload) }, Modifier.fillMaxWidth(), enabled = !busy) {
                        Text(stringResource(R.string.drive_backup_upload))
                    }
                },
            ) { Text(stringResource(R.string.drive_backup_privacy, email), style = JvyTypography.Body) }
        }
    }
}

@Composable
internal fun WalletDataLayout(
    title: String,
    onBack: () -> Unit,
    busy: Boolean,
    importOptions: @Composable () -> Unit,
    driveOptions: @Composable () -> Unit,
    exportOptions: @Composable () -> Unit,
) {
    JvySubsectionScaffold(title, onBack, backEnabled = !busy,
        titleStyle = JvyTypography.SectionTitle.copy(fontSize = 24.sp, lineHeight = 30.sp)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(JvySpacing.PageGutter),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        ) {
            importOptions()
            driveOptions()
            exportOptions()
        }
    }
}

@Composable
internal fun DriveBackupCard(
    email: String?,
    onEmailChange: (String?) -> Unit,
    lastBackup: SavedWalletBackup?,
    stage: Int?,
    busy: Boolean,
    enabled: Boolean,
    allowUpload: Boolean,
    allowRestore: Boolean,
    working: Boolean,
    error: Int?,
    onUpload: () -> Unit,
    onRestore: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            Modifier.padding(JvySpacing.Group),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_google_drive), null, tint = Color.Unspecified)
                Text(stringResource(if (allowUpload) R.string.drive_backup_title else R.string.drive_backup_restore),
                    style = JvyTypography.SectionTitle)
            }
            Text(stringResource(when {
                allowUpload && allowRestore -> R.string.drive_backup_and_restore_help
                allowUpload -> R.string.drive_backup_manual
                else -> R.string.drive_backup_restore_help
            }), style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            GoogleAccountSection(email, onEmailChange, enabled = !busy)
            if (allowUpload) Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                val saved = lastBackup
                if (saved != null) {
                    val date = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
                        .withLocale(LocalConfiguration.current.locales[0])
                        .withZone(ZoneId.systemDefault()).format(saved.savedAt)
                    Text(stringResource(R.string.drive_backup_last_verified, date), style = JvyTypography.Supporting)
                    saved.name?.let { Text(it, style = JvyTypography.Supporting) }
                } else {
                    Text(stringResource(R.string.drive_backup_none), style = JvyTypography.Supporting)
                }
            }
            DriveOperationFeedback(working, stage, error)
            val showUpload = allowUpload && email != null
            val upload: @Composable (Modifier) -> Unit = { modifier ->
                JvyButton(onUpload, modifier, enabled = enabled) {
                    Text(stringResource(R.string.drive_backup_upload))
                }
            }
            val restore: @Composable (Modifier) -> Unit = { modifier ->
                JvyOutlinedButton(onRestore, modifier, enabled = enabled) {
                    Text(stringResource(R.string.drive_restore_latest))
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (showUpload && allowRestore && maxWidth >= 272.dp && LocalDensity.current.fontScale <= 1.3f) {
                    Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                        upload(Modifier.weight(1f))
                        restore(Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                        if (showUpload) upload(Modifier.fillMaxWidth())
                        if (allowRestore) restore(Modifier.fillMaxWidth())
                    }
                }
            }
            if (!allowRestore) {
                Text("To restore from Drive, open Jvy in a separate unlinked installation or profile.",
                    style = JvyTypography.Supporting)
            }
        }
    }
}

@Composable
private fun DriveOperationFeedback(working: Boolean, stage: Int?, error: Int?) {
    if (!working && error == null) return
    Column(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
    ) {
        if (working) {
            Text(stringResource(stage ?: R.string.drive_backup_checking), style = JvyTypography.Supporting)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        error?.let { Text(stringResource(it), style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error) }
    }
}
