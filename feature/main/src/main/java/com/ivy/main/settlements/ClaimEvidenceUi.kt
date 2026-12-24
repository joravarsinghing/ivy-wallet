package com.ivy.main.settlements

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.ivy.data.settlements.ClaimReceipt
import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.validReceiptStem
import com.ivy.design.system.*
import com.ivy.main.R
import com.ivy.ui.time.JvyDateField
import java.time.LocalDate

internal data class ClaimDetails(
    val title: String,
    val notes: String,
    val categoryId: String?,
    val merchant: String,
    val date: String?,
    val tagIds: Set<String>? = null,
) {
    fun applyTo(record: Settlement) = record.copy(
        title = title.trim(),
        notes = notes.trim(),
        categoryId = categoryId,
        merchant = merchant.trim().ifBlank { null },
        expenseDate = date,
        tagIds = tagIds ?: record.tagIds,
    )
}

@Composable
internal fun ClaimCategoryPicker(categories: Map<String, String>, selected: String?, onSelect: (String?) -> Unit) {
    ClaimFilterMenu(
        selected?.let { "Category · ${categories[it] ?: "Deleted category"}" } ?: "Choose category",
        "Uncategorized", categories.toList(), onSelect,
    )
}

@Composable
internal fun ClaimFilterMenu(
    label: String,
    clear: String,
    options: List<Pair<String, String>>,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        JvyOutlinedButton({ open = true }, modifier) { Text(label) }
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
internal fun ClaimThumbnailTile(
    bitmap: Bitmap?,
    isImage: Boolean,
    isPdf: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
    description: String = "",
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val shape = JvyShapes.Control
    val body: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (bitmap != null && !bitmap.isRecycled) {
                Image(
                    bitmap.asImageBitmap(),
                    contentDescription = description,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    when {
                        isPdf -> Icons.Outlined.PictureAsPdf
                        isImage -> Icons.Outlined.ReceiptLong
                        else -> Icons.Outlined.AttachFile
                    },
                    contentDescription = if (onClick != null && description.isNotBlank()) "Preview $description" else null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.size(size),
            shape = shape,
            color = colors.surfaceVariant,
            content = body,
        )
    } else {
        Surface(
            modifier = modifier.size(size),
            shape = shape,
            color = colors.surfaceVariant,
            content = body,
        )
    }
}

private sealed interface PreviewState {
    data object Loading : PreviewState
    data class Ready(val bitmap: Bitmap) : PreviewState
    data object Failed : PreviewState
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
    var previewingId by rememberSaveable(record.id) { mutableStateOf<String?>(null) }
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
                Icon(JvyIcons.Attachment, null, tint = MaterialTheme.colorScheme.primary)
                Text("Receipt attachments", style = MaterialTheme.typography.titleMedium)
            }
            loadedReceipts?.let { ClaimAttachmentCount(it.size) }
            Text(stringResource(R.string.claim_evidence_export_hint),
                style = JvyTypography.Supporting)
            JvyOutlinedButton({ pick.launch(arrayOf("application/pdf", "image/*")) }, enabled = !vm.busy) {
                Icon(JvyIcons.Plus, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(JvySpacing.Related))
                Text("Attach files")
            }
            receipts.forEach { receipt ->
                key(receipt.id) {
                    HorizontalDivider()
                    val thumbnail by produceState<Bitmap?>(null, record.id, receipt.id, receipt.name, vm.receiptRevision) {
                        value = if (receipt.isImage) vm.attachmentThumbnail(record.id, receipt, 192) else null
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                        verticalAlignment = Alignment.Top) {
                        ClaimThumbnailTile(
                            bitmap = thumbnail,
                            isImage = receipt.isImage,
                            isPdf = receipt.isPdf,
                            size = 64.dp,
                            description = receipt.name,
                            onClick = if (receipt.isImage) {
                                { vm.clearError(); previewingId = receipt.id }
                            } else null,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
                            Text(receipt.name, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                            if (receipt.isPdf) Text("PDF · use the download icon to save a copy", style = JvyTypography.Supporting,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = {
                                        downloadId = receipt.id
                                        val launcher = if (receipt.isPdf) savePdf else save
                                        launcher.launch(receipt.name)
                                    },
                                    enabled = !vm.busy,
                                ) {
                                    Icon(JvyIcons.Download, "Save copy of ${receipt.name}",
                                        tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(
                                    onClick = { vm.clearError(); renamingId = receipt.id },
                                    enabled = !vm.busy,
                                ) {
                                    Icon(JvyIcons.EditPencil, "Rename ${receipt.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(
                                    onClick = { removingId = receipt.id },
                                    enabled = !vm.busy,
                                ) {
                                    Icon(JvyIcons.Trash, "Remove ${receipt.name}",
                                        tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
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
    val previewing = receipts.firstOrNull { it.id == previewingId }
    if (previewing != null) {
        val preview by produceState<PreviewState>(PreviewState.Loading, record.id, previewing.id,
            previewing.name, vm.receiptRevision) {
            value = PreviewState.Loading
            val bitmap = vm.attachmentThumbnail(record.id, previewing, 1600)
            value = if (bitmap != null) PreviewState.Ready(bitmap) else PreviewState.Failed
        }
        val closePreview = { previewingId = null }
        Dialog(closePreview, DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(JvySpacing.PageGutter)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
                            Text("Attachment preview", style = JvyTypography.Supporting,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(previewing.name, style = MaterialTheme.typography.titleMedium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(closePreview) { Icon(JvyIcons.Close, "Close preview") }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = JvySpacing.Group),
                        contentAlignment = Alignment.Center) {
                        when (val state = preview) {
                            PreviewState.Loading -> CircularProgressIndicator()
                            PreviewState.Failed -> Text(
                                "This image can’t be previewed. Save a copy to open it.",
                                style = JvyTypography.Supporting,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            is PreviewState.Ready -> Image(
                                state.bitmap.asImageBitmap(),
                                contentDescription = previewing.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    JvyOutlinedButton(onClick = {
                        downloadId = previewing.id
                        save.launch(previewing.name)
                    }, enabled = !vm.busy) {
                        Icon(JvyIcons.Download, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(JvySpacing.Related))
                        Text("Save copy")
                    }
                }
            }
        }
    }
}

internal enum class ClaimExportScope { ALL_MATCHING, CURRENT_STATUS, SELECTED }

@Composable
internal fun ClaimExportActions(
    claimIds: List<String>,
    visibleClaimIds: List<String>,
    export: (List<String>, ClaimExportFormat, Uri) -> Unit,
    selectedClaimIds: List<String> = emptyList(),
    initialScope: ClaimExportScope = ClaimExportScope.ALL_MATCHING,
    exportLabel: String = "Export reimbursements",
    asTextButton: Boolean = false,
    fileNameFor: ((List<String>, ClaimExportFormat) -> String)? = null,
    content: @Composable (exportButton: @Composable () -> Unit) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var scope by rememberSaveable { mutableStateOf(initialScope) }
    var pendingIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var pendingFormat by rememberSaveable { mutableStateOf<ClaimExportFormat?>(null) }
    val formats = ClaimExportFormat.entries
    LaunchedEffect(selectedClaimIds.isEmpty()) {
        if (scope == ClaimExportScope.SELECTED && selectedClaimIds.isEmpty()) scope = ClaimExportScope.ALL_MATCHING
    }
    val launchers = formats.map { format ->
        key(format) {
            rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mime)) { uri ->
                if (uri != null && pendingFormat == format && pendingIds.isNotEmpty()) export(pendingIds.toList(), format, uri)
                pendingIds = arrayListOf()
                pendingFormat = null
            }
        }
    }
    val hasScope = claimIds.isNotEmpty() || selectedClaimIds.isNotEmpty()
    content {
        val openExport = {
            scope = if (initialScope == ClaimExportScope.SELECTED && selectedClaimIds.isNotEmpty()) {
                ClaimExportScope.SELECTED
            } else {
                ClaimExportScope.ALL_MATCHING
            }
            open = true
        }
        if (asTextButton) {
            JvyTextButton(
                onClick = openExport,
                modifier = Modifier.semantics { contentDescription = exportLabel },
                enabled = hasScope,
            ) {
                Icon(JvyIcons.Upload, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(JvySpacing.Tight))
                Text("Export")
            }
        } else {
            JvyOutlinedIconButton(
                onClick = openExport,
                modifier = Modifier.semantics { contentDescription = exportLabel },
                enabled = hasScope,
            ) { Icon(JvyIcons.Upload, null, modifier = Modifier.size(20.dp)) }
        }
    }
    if (open) {
        val close = { open = false }
        Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
            JvyFormDialogFrame("Export matching claims", close) {
                Text(stringResource(R.string.claim_export_private_note))
                Text(
                    stringResource(R.string.claim_export_restore_note),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column {
                    if (selectedClaimIds.isNotEmpty()) {
                        ExportScope("Selected claims (${selectedClaimIds.size})", scope == ClaimExportScope.SELECTED) {
                            scope = ClaimExportScope.SELECTED
                        }
                    }
                    ExportScope("All matching claims (${claimIds.size})", scope == ClaimExportScope.ALL_MATCHING) {
                        scope = ClaimExportScope.ALL_MATCHING
                    }
                    ExportScope("Current status (${visibleClaimIds.size})", scope == ClaimExportScope.CURRENT_STATUS) {
                        scope = ClaimExportScope.CURRENT_STATUS
                    }
                }
                val selectedIds = when (scope) {
                    ClaimExportScope.ALL_MATCHING -> claimIds
                    ClaimExportScope.CURRENT_STATUS -> visibleClaimIds
                    ClaimExportScope.SELECTED -> selectedClaimIds
                }
                formats.forEachIndexed { index, format ->
                    JvyTextButton({
                        pendingIds = ArrayList(selectedIds)
                        pendingFormat = format
                        close()
                        val suggestedName = fileNameFor?.invoke(selectedIds, format)
                            ?: "JvyReimbursements_${LocalDate.now()}.${format.extension}"
                        launchers[index].launch(suggestedName)
                    }, enabled = selectedIds.isNotEmpty()) { JvyExportLabel(when (format) {
                        ClaimExportFormat.EXCEL -> "Excel expense report"
                        ClaimExportFormat.CSV -> "CSV expense table"
                        ClaimExportFormat.BUNDLE -> "Expense report ZIP with evidence"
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
