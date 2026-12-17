package com.ivy.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.base.legacy.SharedPrefs
import com.ivy.data.sync.SyncDevice
import com.ivy.data.sync.WalletSync
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyFormDialogFrame
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

@Composable
internal fun WalletSyncCard(sync: WalletSync) {
    val status by sync.status.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val prefs = remember(context) { SharedPrefs(context) }
    val hidden by remember(prefs) { prefs.observeBoolean(SharedPrefs.HIDE_CURRENT_BALANCE) }.collectAsState(initial = prefs.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false))
    var setup by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var devices by remember { mutableStateOf(emptyList<SyncDevice>()) }
    var choices by remember(status.conflicts) { mutableStateOf(emptyMap<String, Boolean>()) }
    fun run(action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // WalletSync exposes a user-safe status message.
            }
        }
    }
    LaunchedEffect(sync) { sync.sync() }
    OutlinedCard(Modifier.fillMaxWidth(), shape = JvyShapes.Card) {
        Column(Modifier.padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            Text("Linked devices", style = JvyTypography.SectionTitle)
            Text(when {
                status.busy -> "Checking linked devices…"
                status.conflicts.isNotEmpty() -> "Review conflicting changes to resume sync."
                status.message != null -> status.message.orEmpty()
                notice != null -> notice.orEmpty()
                status.lastSyncedAt != null -> "Wallet is up to date."
                status.enabled -> "Sync is enabled on this phone."
                else -> "Sync accounts, categories and transactions with a linked browser."
            }, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!status.enabled) {
                JvyOutlinedButton({ setup = true }, enabled = !status.busy) { Text("Set up sync") }
            } else {
                if (status.conflicts.isNotEmpty()) {
                    JvyButton({ review = true }, enabled = !status.busy) { Text("Review conflicts") }
                } else {
                    JvyOutlinedButton({
                        run {
                            val code = sync.invite()
                            val clip = ClipData.newPlainText("Jvy device link", code)
                            clip.description.extras = PersistableBundle().apply {
                                putBoolean("android.content.extra.IS_SENSITIVE", true)
                            }
                            clipboard.setPrimaryClip(clip)
                            notice = "Link code copied. Paste it in the web app within five minutes."
                        }
                    }, enabled = !status.busy) { Text("Copy browser link code") }
                }
                JvyOutlinedButton({ run { sync.sync() } }, enabled = !status.busy) { Text("Sync now") }
                JvyOutlinedButton({ run { devices = sync.devices(); showDevices = true } }, enabled = !status.busy) {
                    Text("Manage devices")
                }
            }
        }
    }
    if (setup) SyncSetupDialog(status.busy, status.message, { setup = false }) { endpoint, key ->
        run { sync.register(endpoint, key); setup = false }
    }
    if (showDevices) Dialog({ showDevices = false }, DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame("Linked devices", { showDevices = false }) {
            devices.forEach { device ->
                Text(device.name, style = JvyTypography.Body)
                if (device.owner == 0) {
                    JvyOutlinedButton({
                        run { sync.revoke(device.id); devices = sync.devices() }
                    }, enabled = !status.busy) { Text("Revoke access") }
                }
            }
            status.message?.let { Text(it, style = JvyTypography.Supporting) }
        }
    }
    if (review) Dialog({ review = false }, DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame("Review sync conflicts", { review = false }, footer = {
            JvyButton({
                run {
                    sync.resolve(choices)
                    if (sync.status.value.conflicts.isEmpty()) review = false
                }
            }, Modifier.fillMaxWidth(), enabled = !status.busy && choices.size == status.conflicts.size &&
                status.conflicts.isNotEmpty()) { Text("Apply choices") }
        }) {
            val describe: (JsonObject?) -> String = { row ->
                if (row == null) "Deleted" else listOfNotNull(row["title"] ?: row["name"], row["amount"].takeUnless { hidden }, row["currency"])
                    .joinToString(" · ") { it.toString().trim('"') }
            }
            status.conflicts.forEach { conflict ->
                val id = "${conflict.table}/${conflict.id}"
                Text(conflict.table.replaceFirstChar(Char::uppercaseChar), style = JvyTypography.SectionTitle)
                JvyOutlinedButton({ choices = choices + (id to true) }, Modifier.fillMaxWidth()) {
                    Text((if (choices[id] == true) "Selected · " else "") + "This phone · " + describe(conflict.local))
                }
                JvyOutlinedButton({ choices = choices + (id to false) }, Modifier.fillMaxWidth()) {
                    Text((if (choices[id] == false) "Selected · " else "") + "Other device · " + describe(conflict.remote))
                }
            }
            status.message?.let { Text(it, style = JvyTypography.Supporting) }
        }
    }
}

@Composable
private fun SyncSetupDialog(busy: Boolean, message: String?, onClose: () -> Unit,
                            onSetup: (String, String) -> Unit) {
    var address by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame("Set up wallet sync", onClose, footer = {
            JvyButton({ onSetup(address.trim(), key.trim()) }, Modifier.fillMaxWidth(),
                enabled = !busy && address.isNotBlank() && key.isNotBlank()) { Text("Enable sync") }
        }) {
            Text("Ask your Jvy host operator for the HTTPS address ending in /sync and a wallet setup code. This phone becomes the owner and can create link codes for other devices.", style = JvyTypography.Supporting)
            OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("Sync address") },
                singleLine = true, shape = JvyShapes.Control, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("Wallet setup key") },
                singleLine = true, shape = JvyShapes.Control, visualTransformation = PasswordVisualTransformation())
            message?.let { Text(it, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error) }
        }
    }
}
