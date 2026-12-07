package com.ivy.main.settlements

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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

@Composable
internal fun ClaimEvidence(
    record: Settlement,
    vm: SettlementsViewModel,
) {
    val receipts by produceState(emptyList<ClaimReceipt>(), record.id, vm.receiptRevision) {
        value = vm.listReceipts(record.id)
    }
    var downloadId by rememberSaveable(record.id) { mutableStateOf<String?>(null) }
    var removingId by rememberSaveable(record.id) { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.addReceipts(record, uris)
    }
    val onSave: (Uri?) -> Unit = { uri ->
        val receipt = receipts.firstOrNull { it.id == downloadId }
        if (uri != null && receipt != null) vm.downloadReceipt(record, receipt, uri)
        downloadId = null
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream"), onSave)
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf"), onSave)
    OutlinedCard(shape = JvyShapes.Card) {
        Column(Modifier.fillMaxWidth().padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            Text("Receipt attachments", style = MaterialTheme.typography.titleMedium)
            Text("Attach PDFs or images. Export a ZIP to keep copies for another phone.",
                style = JvyTypography.Supporting)
            JvyOutlinedButton({ pick.launch(arrayOf("application/pdf", "image/*")) }, enabled = !vm.busy) { Text("Attach files") }
            receipts.forEach { receipt ->
                HorizontalDivider()
                Text(receipt.name, style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    JvyTextButton({
                        downloadId = receipt.id
                        val launcher = if (receipt.name.endsWith(".pdf")) savePdf else save
                        launcher.launch(receipt.exportName)
                    }, enabled = !vm.busy) { Text("Save copy") }
                    JvyTextButton({ removingId = receipt.id }, enabled = !vm.busy) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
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
internal fun ClaimExportActions(claimIds: List<String>, export: (List<String>, ClaimExportFormat, Uri) -> Unit) {
    var open by remember { mutableStateOf(false) }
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
    JvyOutlinedButton({ open = true }, enabled = claimIds.isNotEmpty()) { Text("Export reimbursements") }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Export matching claims") },
        text = {
            Column {
                Text("Includes open and settled claims matching your filters. The files contain private financial details.")
                formats.forEachIndexed { index, format ->
                    JvyTextButton({
                        pendingIds = ArrayList(claimIds)
                        pendingFormat = format
                        open = false
                        launchers[index].launch("JvyReimbursements_${LocalDate.now()}.${format.extension}")
                    }) { Text(when (format) {
                        ClaimExportFormat.EXCEL -> "Excel workbook"
                        ClaimExportFormat.CSV -> "CSV ledger"
                        ClaimExportFormat.BUNDLE -> "ZIP with workbook, CSV and attachments"
                    }) }
                }
            }
        },
        confirmButton = { TextButton({ open = false }) { Text("Cancel") } },
    )
}
