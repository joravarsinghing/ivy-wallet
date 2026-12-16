package com.ivy.main.settlements

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.ivy.data.settlements.validReceiptStem
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.data.settlements.ClaimReceipt
import com.ivy.data.settlements.Settlement
import com.ivy.design.system.*
import com.ivy.ui.time.JvyDateField
import java.time.LocalDate

internal data class ClaimDetails(
    val title: String,
    val notes: String,
    val categoryId: String?,
    val merchant: String,
    val date: String?,
) {
    fun applyTo(record: Settlement) = record.copy(title = title.trim(), notes = notes.trim(),
        categoryId = categoryId, merchant = merchant.trim().ifBlank { null }, expenseDate = date)
}

@Composable
internal fun ClaimCategoryPicker(categories: Map<String, String>, selected: String?, onSelect: (String?) -> Unit) {
    ClaimFilterMenu(
        selected?.let { "Category · ${categories[it] ?: "Deleted category"}" } ?: "Choose category",
        "Uncategorized", categories.toList(), onSelect,
    )
}

@Composable
internal fun ClaimFilterMenu(label: String, clear: String, options: List<Pair<String, String>>, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        JvyOutlinedButton({ open = true }) { Text(label) }
        DropdownMenu(open, { open = false }, Modifier.heightIn(max = 320.dp)) {
            DropdownMenuItem({ Text(clear) }, { onSelect(null); open = false })
            options.forEach { (id, name) ->
                DropdownMenuItem({ Text(name) }, { onSelect(id); open = false })
            }
        }
    }
}

@Composable
internal fun ClaimDate(date: String?, onChange: (String?) -> Unit) {
    JvyDateField("Expense date", date?.let(LocalDate::parse), { onChange(it?.toString()) },
        optional = true, emptyLabel = "Choose expense date", clearLabel = "Clear expense date")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClaimEvidence(
    record: Settlement,
    vm: SettlementsViewModel,
) {
    val loadedReceipts by produceState<List<ClaimReceipt>?>(null, record.id, vm.receiptRevision) {
        value = vm.listReceipts(record.id)
    }
    val receipts = loadedReceipts.orEmpty()
    var downloadId by rememberSaveable(record.id) { mutableStateOf<String?>(null) }
    var removingId by rememberSaveable(record.id) { mutableStateOf<String?>(null) }
    var renamingId by rememberSaveable(record.id) { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.addReceipts(record, uris)
    }
    val onSave: (Uri?) -> Unit = { uri ->
        val receiptId = downloadId
        if (uri != null && receiptId != null) vm.downloadReceipt(record.id, receiptId, uri)
        downloadId = null
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream"), onSave)
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf"), onSave)
    OutlinedCard(shape = JvyShapes.Card) {
        Column(Modifier.fillMaxWidth().padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AttachFile, null, tint = MaterialTheme.colorScheme.primary)
                Text("Receipt attachments", style = MaterialTheme.typography.titleMedium)
            }
            loadedReceipts?.let { ClaimAttachmentCount(it.size) }
            Text("Attach PDFs or images. Export a ZIP to keep copies for another phone.",
                style = JvyTypography.Supporting)
            JvyOutlinedButton({ pick.launch(arrayOf("application/pdf", "image/*")) }, enabled = !vm.busy) { Text("Attach files") }
            receipts.forEach { receipt ->
                HorizontalDivider()
                Text(receipt.name, style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                    JvyTextButton({
                        downloadId = receipt.id
                        val launcher = if (receipt.name.endsWith(".pdf")) savePdf else save
                        launcher.launch(receipt.name)
                    }, enabled = !vm.busy) { JvyExportLabel("Save copy") }
                    JvyTextButton({ vm.clearError(); renamingId = receipt.id }, enabled = !vm.busy) { Text("Rename") }
                    JvyTextButton({ removingId = receipt.id }, enabled = !vm.busy) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
    val renaming = receipts.firstOrNull { it.id == renamingId }
    if (renaming != null) {
        var stem by rememberSaveable(renaming.id) { mutableStateOf(renaming.filenameStem) }
        val valid = validReceiptStem(stem)
        AlertDialog(
            onDismissRequest = { if (!vm.busy) renamingId = null },
            title = { Text("Rename attachment") },
            text = {
                OutlinedTextField(
                    stem, { stem = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("File name") }, suffix = { Text(".${renaming.extension}") },
                    supportingText = {
                        if (!valid) Text("Use up to 48 letters, numbers, spaces, dots, dashes or underscores.")
                        else vm.error?.let { Text(it) }
                    },
                    singleLine = true, isError = !valid || vm.error != null, enabled = !vm.busy, shape = JvyShapes.Control,
                )
            },
            confirmButton = {
                JvyTextButton(
                    { vm.renameReceipt(record, renaming, stem) { renamingId = null } },
                    enabled = valid && !vm.busy,
                ) { Text("Save") }
            },
            dismissButton = { JvyTextButton({ renamingId = null }, enabled = !vm.busy) { Text("Cancel") } },
        )
    }
    val removing = receipts.firstOrNull { it.id == removingId }
    if (removing != null) AlertDialog(
        onDismissRequest = { removingId = null },
        title = { Text("Remove this attachment?") },
        text = { Text("This deletes the copy stored with this claim. Any exported copies stay where you saved them.") },
        confirmButton = { TextButton({ removingId = null; vm.removeReceipt(record, removing) }) { Text("Remove") } },
        dismissButton = { TextButton({ removingId = null }) { Text("Cancel") } },
    )
}

@Composable
internal fun ClaimExportActions(
    claimIds: List<String>,
    visibleClaimIds: List<String>,
    export: (List<String>, ClaimExportFormat, Uri) -> Unit,
    content: @Composable (exportButton: @Composable () -> Unit) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var currentStatus by rememberSaveable { mutableStateOf(false) }
    var pendingIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var pendingFormat by rememberSaveable { mutableStateOf<ClaimExportFormat?>(null) }
    val formats = ClaimExportFormat.entries
    val launchers = formats.map { format ->
        key(format) {
            rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mime)) { uri ->
                if (uri != null && pendingFormat == format && pendingIds.isNotEmpty()) export(pendingIds.toList(), format, uri)
                pendingIds = arrayListOf()
                pendingFormat = null
            }
        }
    }
    content {
        OutlinedIconButton(
            onClick = { currentStatus = false; open = true },
            modifier = Modifier.size(JvySpacing.TouchTarget).semantics { contentDescription = "Export reimbursements" },
            enabled = claimIds.isNotEmpty(),
            shape = JvyShapes.Control,
        ) { JvyExportIcon() }
    }
    if (open) {
        val close = { open = false }
        Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
            JvyFormDialogFrame("Export matching claims", close) {
                Text("Exported files contain private financial details.")
                Column {
                    ExportScope("All matching claims (${claimIds.size})", !currentStatus) { currentStatus = false }
                    ExportScope("Current status (${visibleClaimIds.size})", currentStatus) { currentStatus = true }
                }
                val selectedIds = if (currentStatus) visibleClaimIds else claimIds
                formats.forEachIndexed { index, format ->
                    JvyTextButton({
                        pendingIds = ArrayList(selectedIds)
                        pendingFormat = format
                        close()
                        launchers[index].launch("JvyReimbursements_${LocalDate.now()}.${format.extension}")
                    }, enabled = selectedIds.isNotEmpty()) { JvyExportLabel(when (format) {
                        ClaimExportFormat.EXCEL -> "Excel workbook"
                        ClaimExportFormat.CSV -> "CSV ledger"
                        ClaimExportFormat.BUNDLE -> "ZIP with workbook, CSV and attachments"
                    }) }
                }
            }
        }
    }
}

@Composable
private fun ExportScope(label: String, selected: Boolean, choose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = JvySpacing.TouchTarget)
            .selectable(selected, role = Role.RadioButton, onClick = choose),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Text(label, Modifier.padding(start = JvySpacing.Related))
    }
}
