package com.ivy.main.settlements

import com.ivy.ui.R as HelpStrings
import android.graphics.Bitmap
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.ivy.main.R
import java.time.LocalDate
import java.time.YearMonth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.base.model.TransactionType
import com.ivy.data.db.entity.TagEntity
import com.ivy.data.settlements.*
import com.ivy.design.system.*
import com.ivy.navigation.EditTransactionScreen
import com.ivy.navigation.SettlementsScreen
import com.ivy.navigation.SettlementWorkspace
import com.ivy.navigation.navigation
import com.ivy.navigation.screenScopedViewModel
import com.ivy.ui.money.JvyDecimalField
import com.ivy.ui.money.formatDecimalMoney
import com.ivy.ui.time.JvyDateField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import com.ivy.wallet.ui.theme.modal.edit.CalculatorModal
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

@Composable
fun SettlementsScreen(route: SettlementsScreen) {
    val vm: SettlementsViewModel = screenScopedViewModel()
    val nav = navigation()
    val listState = rememberSaveableStateHolder()
    val history by vm.history.collectAsState()
    val records = history?.records
    val linkedExpenseDates = history?.linkedExpenseDates.orEmpty()
    val context = vm.context
    var create by rememberSaveable { mutableStateOf<String?>(null) }
    var editingStructure by rememberSaveable { mutableStateOf(false) }
    var editFromList by rememberSaveable { mutableStateOf(false) }
    var duplicateId by rememberSaveable { mutableStateOf<String?>(null) }
    var repeatId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedId by rememberSaveable { mutableStateOf(route.recordId?.toString()) }
    var tag by rememberSaveable { mutableStateOf(route.tagId?.toString()) }
    var showSettled by rememberSaveable { mutableStateOf(false) }
    val linkPurchase = route.purchaseId != null
    val sourceRecord = route.purchaseId?.toString()?.let { id ->
        records?.firstOrNull { id in it.transactionLinks }
    }
    val selected = records?.firstOrNull { it.id == selectedId } ?: sourceRecord.takeIf { create == null }
    val duplicateSource = records?.firstOrNull { it.id == duplicateId && it.kind == SettlementKind.REIMBURSEMENT }
    val repeatSource = records?.firstOrNull { it.id == repeatId && it.kind == SettlementKind.REIMBURSEMENT }
    val currentRecord = selected != null && (selected.id == route.recordId?.toString() || selected.id == sourceRecord?.id)
    val snackbarHost = remember { SnackbarHostState() }
    LaunchedEffect(vm.notice) {
        vm.notice?.let { snackbarHost.showSnackbar(it) }
    }
    val back: () -> Unit = {
        vm.clearError()
        when {
            repeatId != null -> repeatId = null
            editingStructure -> {
                editingStructure = false
                if (editFromList) {
                    editFromList = false
                    selectedId = null
                }
            }
            duplicateId != null -> duplicateId = null
            create != null -> create = null
            selectedId != null && !currentRecord && route.recordId == null -> selectedId = null
            else -> nav.back()
        }
    }
    BackHandler(editingStructure || create != null || repeatId != null || duplicateId != null ||
        (selectedId != null && !currentRecord) || vm.busy && context != null) {
        if (!vm.busy) back()
    }
    LaunchedEffect(route) { vm.load(route.purchaseId) }

    val workspace = route.workspace
    val editingRecord = selected?.takeIf {
        editingStructure && (it.kind == SettlementKind.REIMBURSEMENT || it.canEditStructure())
    }
    val original = editingRecord?.takeIf { it.canEditStructure() }
    val kind = editingRecord?.kind ?: create?.let(SettlementKind::valueOf) ?: duplicateSource?.kind
    val duplicateAttachmentCount by produceState(0, duplicateSource?.id, vm.receiptRevision) {
        value = duplicateSource?.let { vm.countReceipts(it.id) } ?: 0
    }
    val duplicateInitialDate = duplicateSource?.let { record ->
        record.effectiveExpenseDate(
            record.transactionId?.let(linkedExpenseDates::get), ZoneId.systemDefault(),
        )
    }
    JvySubsectionScaffold(
        title = when {
            editingRecord != null -> if (kind == SettlementKind.SHARED_BILL) "Edit split" else "Edit claim"
            duplicateSource != null && create == null -> "Duplicate claim"
            kind != null -> if (kind == SettlementKind.SHARED_BILL) "Split a bill" else "New claim"
            selected != null -> selected.title
            context?.deposit != null -> "Break down deposit"
            workspace != null -> workspace.title
            else -> "Shared costs"
        },
        subtitle = if (selected != null && duplicateSource == null) selected.kind.label() else null,
        onBack = back,
        backEnabled = !vm.busy || context == null,
        showBackAtRoot = kind != null || selected != null,
        modifier = Modifier.padding(bottom = if (kind != null || selected != null) LocalJvyBottomOverlay.current else 0.dp),
        actions = {
            when {
                kind == SettlementKind.SHARED_BILL -> JvySectionHelp(
                    HelpStrings.string.help_split_title,
                    HelpStrings.string.help_split_body,
                    HelpStrings.string.help_split_example,
                    HelpStrings.string.help_split_why,
                )
                kind == SettlementKind.REIMBURSEMENT -> JvySectionHelp(
                    HelpStrings.string.help_claim_title,
                    HelpStrings.string.help_claim_body,
                    HelpStrings.string.help_claim_example,
                    HelpStrings.string.help_claim_why,
                )
                context?.deposit != null -> JvySectionHelp(
                    HelpStrings.string.help_deposit_title,
                    HelpStrings.string.help_deposit_body,
                    HelpStrings.string.help_deposit_example,
                    HelpStrings.string.help_deposit_why,
                )
                selected != null -> JvySectionHelp(
                    HelpStrings.string.help_payment_title,
                    HelpStrings.string.help_payment_body,
                    null,
                    HelpStrings.string.help_payment_why,
                )
                workspace == SettlementWorkspace.REIMBURSEMENTS -> JvySectionHelp(
                    HelpStrings.string.help_claim_title, HelpStrings.string.help_claim_body,
                    HelpStrings.string.help_claim_example, HelpStrings.string.help_claim_why,
                )
                workspace == SettlementWorkspace.SPLITS -> JvySectionHelp(
                    HelpStrings.string.help_split_title, HelpStrings.string.help_split_body,
                    HelpStrings.string.help_split_example, HelpStrings.string.help_split_why,
                )
                else -> JvySectionHelp(
                    HelpStrings.string.help_shared_title,
                    HelpStrings.string.help_shared_body,
                    null,
                    HelpStrings.string.help_shared_why,
                )
            }
        },
    ) {
        when {
            context == null || records == null -> {
                Column(Modifier.align(Alignment.Center).padding(JvySpacing.PageGutter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                    if (vm.error == null) CircularProgressIndicator()
                    else {
                        Text(checkNotNull(vm.error))
                        JvyOutlinedButton({ vm.load(route.purchaseId) }) { Text("Try again") }
                    }
                }
            }
            route.recordId != null && selected == null ||
                route.purchaseId != null && context.purchase == null && context.deposit == null && selected == null -> {
                Text(if (route.recordId != null) "This bill or claim is no longer available."
                    else "This transaction is unavailable. Open a posted transaction to link it.",
                    Modifier.padding(JvySpacing.PageGutter), style = JvyTypography.Body)
            }
            context.deposit != null && selected == null -> {
                DepositBreakdownForm(context.deposit, context.purchaseTags, context.hideAmounts,
                    vm.busy, vm.error) { record ->
                    vm.saveDeposit(record) {
                        selectedId = record.id
                        showSettled = false
                    }
                }
            }
            kind != null -> {
                val template = duplicateSource.takeIf { create == null && editingRecord == null }
                SettlementForm(
                    kind = kind,
                    context = context.copy(
                        purchase = context.purchase.takeIf {
                            editingRecord == null && template == null && linkPurchase
                        },
                        purchaseTags = (if (linkPurchase && template == null && editingRecord == null) {
                            context.purchaseTags
                        } else emptySet()) + listOfNotNull(tag),
                    ),
                    people = records.orEmpty().flatMap { record ->
                        listOfNotNull(record.payer) + record.balances.flatMap { listOfNotNull(it.from, it.to) }
                    }.distinctBy { it.lowercase() }.take(12),
                    busy = vm.busy,
                    error = vm.error,
                    search = vm::search,
                    editing = editingRecord,
                    savedPayers = records.orEmpty().mapNotNull { it.reimbursementPayer }
                        .distinctBy { it.lowercase() }.sortedBy { it.lowercase() },
                    template = template,
                    templateExpenseDate = duplicateInitialDate?.toString(),
                    templateAttachmentCount = if (template != null) duplicateAttachmentCount else 0,
                    onDuplicateSave = if (template != null) {
                        { record, copyAttachments ->
                            vm.duplicateClaim(template, record, copyAttachments) {
                                duplicateId = null
                                create = null
                                selectedId = record.id
                                showSettled = false
                            }
                        }
                    } else null,
                    onSave = { record ->
                        val finishEdit = {
                            editingStructure = false
                            if (editFromList) {
                                editFromList = false
                                selectedId = null
                            }
                        }
                        if (original != null) vm.editStructure(original, record) { finishEdit() }
                        else if (editingRecord != null) {
                            vm.editDetails(
                                editingRecord,
                                ClaimDetails(
                                    title = record.title,
                                    notes = record.notes,
                                    categoryId = record.categoryId,
                                    merchant = record.merchant.orEmpty(),
                                    date = record.expenseDate,
                                    tagIds = record.tagIds,
                                ),
                            ) { finishEdit() }
                        }
                        else vm.save(record) {
                            selectedId = record.id
                            create = null
                            duplicateId = null
                            showSettled = false
                        }
                    },
                )
            }
            selected != null -> {
                SettlementDetails(
                    selected, context, vm.busy, vm.error, vm::clearError, vm::submit, vm::search,
                    onPay = { index, payment, account, done -> vm.pay(selected, index, payment, account, done) },
                    onSchedule = { index, date -> vm.schedule(selected, index, date) },
                    onDelete = { vm.delete(selected) { selectedId = null } },
                    onEditDetails = { details, done -> vm.editDetails(selected, details, done) },
                    evidence = if (selected.kind == SettlementKind.REIMBURSEMENT) {
                        { ClaimEvidence(selected, vm) }
                    } else null,
                    onEditStructure = { vm.clearError(); editFromList = false; editingStructure = true },
                    onRemovePayment = { balance, payment, done -> vm.removePayment(selected, balance, payment, done) },
                    onOpenTransaction = { id ->
                        val type = if (id == selected.transactionId) TransactionType.EXPENSE else TransactionType.INCOME
                        nav.navigateTo(EditTransactionScreen(UUID.fromString(id), type))
                    },
                    linkedExpenseDate = selected.transactionId?.let(linkedExpenseDates::get),
                    onDuplicate = if (selected.kind == SettlementKind.REIMBURSEMENT) {
                        { vm.clearError(); duplicateId = selected.id }
                    } else null,
                    onRepeat = if (selected.kind == SettlementKind.REIMBURSEMENT) {
                        { vm.clearError(); repeatId = selected.id }
                    } else null,
                )
            }
            else -> {
                val all = records.orEmpty()
                listState.SaveableStateProvider("settlement-list") {
                    SettlementList(
                        records = all,
                        context = context,
                        showSettled = showSettled,
                        setShowSettled = { showSettled = it },
                        tag = tag,
                        selectTag = { tag = it },
                        fromPurchase = linkPurchase && context.purchase != null,
                        onCreate = { create = it.name },
                        onSelect = { selectedId = it },
                        onExport = vm::exportClaims,
                        exportError = vm.error,
                        workspace = workspace,
                        linkedExpenseDates = linkedExpenseDates,
                        claimInfoRevision = vm.receiptRevision,
                        onDuplicate = { record -> vm.clearError(); duplicateId = record.id },
                        onRepeat = { record -> vm.clearError(); repeatId = record.id },
                        onEditStructure = { record ->
                            vm.clearError()
                            selectedId = record.id
                            editFromList = true
                            editingStructure = true
                        },
                        onDelete = { record, done -> vm.delete(record, done) },
                        onBulkDelete = vm::deleteMany,
                        onBulkTags = vm::updateTags,
                        onBulkStatus = vm::updateStatus,
                        onCreateTag = vm::createTag,
                        onReorder = vm::reorderSettlements,
                        loadAttachmentSummary = vm::attachmentSummary,
                        loadThumbnail = vm::attachmentThumbnail,
                        busy = vm.busy,
                        clearError = vm::clearError,
                        savedViews = vm.savedViews,
                        onSaveView = vm::saveView,
                        onDeleteView = vm::deleteView,
                    )
                }
            }
        }
        SnackbarHost(snackbarHost, Modifier.align(Alignment.BottomCenter).padding(bottom =
            if (kind == null && selected == null) LocalJvyBottomOverlay.current + JvyFloatingAddClearance else 0.dp))
    }
    if (repeatSource != null) {
        val zone = ZoneId.systemDefault()
        val repeatEntries = remember(records, linkedExpenseDates) {
            records.orEmpty().withEffectiveDates(linkedExpenseDates, zone)
        }
        val initialDate = repeatSource.effectiveExpenseDate(
            repeatSource.transactionId?.let(linkedExpenseDates::get), zone,
        )
        RepeatClaimDialog(
            source = repeatSource,
            initialDate = initialDate,
            existing = repeatEntries,
            busy = vm.busy,
            error = vm.error,
            hideAmounts = context?.hideAmounts == true,
            onDismiss = { if (!vm.busy) { vm.clearError(); repeatId = null } },
            onConfirm = { dates ->
                vm.repeatClaim(repeatSource, dates) {
                    repeatId = null
                    showSettled = false
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettlementList(
    records: List<Settlement>,
    context: SettlementContext,
    showSettled: Boolean,
    setShowSettled: (Boolean) -> Unit,
    tag: String?,
    selectTag: (String?) -> Unit,
    fromPurchase: Boolean,
    onCreate: (SettlementKind) -> Unit,
    onSelect: (String) -> Unit,
    onExport: ((List<String>, ClaimExportFormat, android.net.Uri) -> Unit)? = null,
    exportError: String? = null,
    workspace: SettlementWorkspace? = null,
    linkedExpenseDates: Map<String, LocalDate> = emptyMap(),
    claimInfoRevision: Int = 0,
    countReceipts: (suspend (String) -> Int)? = null,
    onDuplicate: ((Settlement) -> Unit)? = null,
    onRepeat: ((Settlement) -> Unit)? = null,
    onEditStructure: ((Settlement) -> Unit)? = null,
    onDelete: ((Settlement, () -> Unit) -> Unit)? = null,
    onBulkDelete: ((List<Settlement>, () -> Unit) -> Unit)? = null,
    onBulkTags: ((List<Settlement>, Set<String>, Boolean, () -> Unit) -> Unit)? = null,
    onBulkStatus: ((List<Settlement>, BulkClaimStatusAction, () -> Unit) -> Unit)? = null,
    onCreateTag: ((String, (TagEntity) -> Unit) -> Unit)? = null,
    onReorder: ((List<String>, List<String>, () -> Unit) -> Unit)? = null,
    loadAttachmentSummary: (suspend (String) -> ClaimAttachmentSummary?)? = null,
    loadThumbnail: (suspend (String, ClaimReceipt, Int) -> Bitmap?)? = null,
    busy: Boolean = false,
    clearError: (() -> Unit)? = null,
    savedViews: List<SettlementListView> = emptyList(),
    onSaveView: ((SettlementListView) -> Unit)? = null,
    onDeleteView: ((String) -> Unit)? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedWorkspace by rememberSaveable {
        mutableStateOf(if (tag != null && records.none { it.kind == SettlementKind.SHARED_BILL && tag in it.tagIds })
            SettlementWorkspace.REIMBURSEMENTS else SettlementWorkspace.SPLITS)
    }
    val activeWorkspace = workspace ?: selectedWorkspace
    val claim = activeWorkspace == SettlementWorkspace.REIMBURSEMENTS
    val kind = if (claim) SettlementKind.REIMBURSEMENT else SettlementKind.SHARED_BILL
    var payerFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var groupName by rememberSaveable { mutableStateOf(SettlementGroup.NONE.name) }
    var sortName by rememberSaveable { mutableStateOf(SettlementSort.DATE_NEWEST.name) }
    var selectedMonthText by rememberSaveable { mutableStateOf<String?>(null) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var selectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var reorderOpen by rememberSaveable { mutableStateOf(false) }
    var activeViewId by rememberSaveable { mutableStateOf<String?>(null) }
    var saveViewOpen by remember { mutableStateOf(false) }
    var deleteViewId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }

    val group = SettlementGroup.valueOf(groupName).let { if (!claim && it == SettlementGroup.PAYER) SettlementGroup.NONE else it }
    val sort = SettlementSort.valueOf(sortName)
    LaunchedEffect(claim) {
        if (!claim && groupName == SettlementGroup.PAYER.name) groupName = SettlementGroup.NONE.name
    }
    LaunchedEffect(sort, group) {
        if (sort == SettlementSort.CUSTOM && group != SettlementGroup.NONE) groupName = SettlementGroup.NONE.name
    }
    val selectedMonth = selectedMonthText?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
    val entries = remember(records, linkedExpenseDates) { records.withEffectiveDates(linkedExpenseDates) }
    val months = remember(entries, kind) { availableMonths(entries, kind) }
    val monthOptions = months.map { it.toString() to monthLabel(it) }
    LaunchedEffect(kind, months) {
        if (selectedMonth != null && selectedMonth !in months) selectedMonthText = null
    }
    val filterCount = listOf(
        tag != null,
        claim && payerFilter != null,
        claim && categoryFilter != null,
        selectedMonth != null,
    ).count { it }
    val narrowed = filterCount > 0
    val filtersActive = narrowed || group != SettlementGroup.NONE
    val matching = filterSettlementEntries(
        entries = entries,
        kind = kind,
        query = query,
        tagId = tag,
        payer = payerFilter.takeIf { claim },
        categoryId = categoryFilter.takeIf { claim },
        month = selectedMonth,
        settled = null,
    )
    val filtered = matching.filter { it.record.settled == showSettled }
    val ordered = sortSettlementEntries(filtered, sort)
    val sections = groupSettlementEntries(ordered, group, sort, claim)
    val scopeEntries = entries.filter { it.record.kind == kind && it.record.settled == showSettled }
    val baseCustomOrder = sortSettlementEntries(scopeEntries, SettlementSort.CUSTOM).map { it.record.id }
    val customOrderActive = sort == SettlementSort.CUSTOM && group == SettlementGroup.NONE
    val workspaceViews = savedViews.filter { it.claim == claim }
    val activeView = workspaceViews.firstOrNull { it.id == activeViewId }
    LaunchedEffect(activeViewId, activeView, claim, query, tag, payerFilter, categoryFilter,
        selectedMonthText, group, sort, showSettled) {
        if (activeViewId != null && activeView?.matches(
                claim, query, tag, payerFilter.takeIf { claim }, categoryFilter.takeIf { claim },
                selectedMonthText, group, sort, showSettled,
            ) != true
        ) {
            activeViewId = null
        }
    }
    val applyView: (SettlementListView) -> Unit = { view ->
        val clean = view.sanitized(
            claim = claim,
            tagIds = context.tags.mapTo(HashSet()) { it.id.toString() },
            categoryIds = context.categories.keys,
            months = months.toSet(),
        )
        activeViewId = clean.id
        query = clean.query
        selectTag(clean.tag)
        payerFilter = clean.payer
        categoryFilter = clean.category
        selectedMonthText = clean.month
        groupName = clean.group.name
        sortName = clean.sort.name
        setShowSettled(clean.showSettled)
    }
    val filteredIds = ordered.map { it.record.id }
    val selectedSet = selectedIds.toSet()
    val selectedRecords = ordered.map { it.record }.filter { it.id in selectedSet }
    val exportFileName: (List<String>, ClaimExportFormat) -> String = { ids, format ->
        reimbursementExportFileName(ids, format, records, context.categories, context.ownerName)
    }
    val selectionBarVisible = selectionMode && claim && selectedRecords.isNotEmpty()
    val selectedClaimIds = selectedRecords.map { it.id }
    val allSelected = filteredIds.isNotEmpty() && selectedClaimIds.size == filteredIds.size
    val matchingIds = matching.map { it.record.id }
    val visibleIds = filteredIds
    val toggleSelection: (String) -> Unit = { id ->
        val next = ArrayList(selectedIds).apply { if (!remove(id)) add(id) }
        selectedIds = next
        if (next.isEmpty()) selectionMode = false
    }
    val enterSelection: (String) -> Unit = { id ->
        selectionMode = true
        selectedIds = arrayListOf(id)
    }
    val closeSelection = {
        selectionMode = false
        selectedIds = arrayListOf()
    }
    val scopeKey = listOf(
        activeWorkspace.name, showSettled, query, tag.orEmpty(), payerFilter.orEmpty(),
        categoryFilter.orEmpty(), selectedMonthText.orEmpty(), fromPurchase,
    ).joinToString("|")
    LaunchedEffect(scopeKey) {
        if (selectionMode) closeSelection()
    }
    LaunchedEffect(filteredIds) {
        if (selectionMode) {
            val visible = filteredIds.toSet()
            val retained = selectedIds.filter { it in visible }
            if (retained.size != selectedIds.size) selectedIds = ArrayList(retained)
            if (retained.isEmpty()) selectionMode = false
        }
    }
    BackHandler(selectionMode && claim) { closeSelection() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selectionBarVisible) {
                ClaimSelectionBar(
                    modifier = Modifier.padding(horizontal = JvySpacing.PageGutter)
                        .padding(top = JvySpacing.ActionInset, bottom = JvySpacing.Related),
                    selectedRecords = selectedRecords,
                    visibleIds = visibleIds,
                    matchingIds = matchingIds,
                    allSelected = allSelected,
                    tags = context.tags,
                    error = exportError,
                    busy = busy,
                    showSettled = showSettled,
                    onToggleAll = {
                        selectedIds = if (allSelected) arrayListOf() else ArrayList(filteredIds)
                        if (selectedIds.isEmpty()) selectionMode = false
                    },
                    onClose = closeSelection,
                    onExport = onExport,
                    onBulkTags = onBulkTags,
                    onBulkStatus = onBulkStatus,
                    onCreateTag = onCreateTag,
                    onBulkDelete = onBulkDelete,
                    onClearError = clearError,
                    fileNameFor = exportFileName,
                )
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = JvySpacing.PageGutter,
                    end = JvySpacing.PageGutter,
                    top = if (selectionBarVisible) 0.dp else JvySpacing.ActionInset,
                    bottom = JvySpacing.Section + LocalJvyBottomOverlay.current + JvyFloatingAddClearance,
                ),
                verticalArrangement = Arrangement.spacedBy(JvySpacing.Group),
            ) {
                if (workspace == null || fromPurchase) item {
                    Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                        if (workspace == null) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                                SettlementWorkspace.entries.forEach { option ->
                                    WorkspaceChip(activeWorkspace == option, option.title, onClick = {
                                        selectedWorkspace = option
                                        query = ""
                                        setShowSettled(false)
                                        selectTag(null)
                                        payerFilter = null
                                        categoryFilter = null
                                        selectedMonthText = null
                                        groupName = SettlementGroup.NONE.name
                                    })
                                }
                            }
                        }
                        if (fromPurchase) Text("Track ${context.purchase?.title.orEmpty()}.", style = JvyTypography.Supporting)
                    }
                }
                if (!claim && !fromPurchase && entries.any { it.record.kind == SettlementKind.SHARED_BILL }) {
                    item { SplitSummaryCard(records.filter { it.kind == SettlementKind.SHARED_BILL }, context.hideAmounts) }
                }
                if (entries.any { it.record.kind == kind } || query.isNotBlank() || filtersActive) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                                label = { Text(if (claim) "Search claims" else "Search bill splits") },
                                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                                trailingIcon = if (query.isNotEmpty()) {
                                    { IconButton({ query = "" }) { Icon(Icons.Outlined.Close, "Clear search") } }
                                } else null,
                                singleLine = true, shape = JvyShapes.Control)
                            val controls: @Composable ((@Composable () -> Unit)?) -> Unit = { exportButton ->
                                val tools: @Composable () -> Unit = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        if (claim || context.tags.isNotEmpty()) JvyFilterButton(
                                            onClick = { showFilters = !showFilters },
                                            modifier = Modifier.testTag("settlement_filter_button"),
                                            outlined = true,
                                            activeCount = filterCount,
                                        )
                                        exportButton?.invoke()
                                    }
                                }
                                val activeLabel = if (claim) "In progress" else "Open"
                                val settledLabel = if (claim) "Completed" else "Settled"
                                BoxWithConstraints {
                                    if (maxWidth < 288.dp || LocalDensity.current.fontScale > 1.2f) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                                            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                                            WorkspaceChip(!showSettled, activeLabel, { setShowSettled(false) })
                                            WorkspaceChip(showSettled, settledLabel, { setShowSettled(true) })
                                            tools()
                                        }
                                    } else {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            WorkspaceChip(!showSettled, activeLabel, { setShowSettled(false) }, Modifier.weight(1f))
                                            WorkspaceChip(showSettled, settledLabel, { setShowSettled(true) }, Modifier.weight(1f))
                                            tools()
                                        }
                                    }
                                }
                            }
                            if (claim && onExport != null && !selectionMode) {
                                ClaimExportActions(matchingIds, visibleIds, onExport, fileNameFor = exportFileName) { button ->
                                    controls(button)
                                }
                            } else {
                                controls(null)
                            }
                            if (showFilters) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = JvyShapes.Card,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                ) {
                                    Column(
                                        modifier = Modifier.padding(JvySpacing.Group),
                                        verticalArrangement = Arrangement.spacedBy(JvySpacing.Group),
                                    ) {
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                                            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                                        ) {
                                            ClaimFilterMenu(selectedMonth?.let { monthLabel(it) } ?: "All months",
                                                "All months", monthOptions, onSelect = { selectedMonthText = it })
                                            if (claim) {
                                                val payers = entries.filter { it.record.kind == kind }
                                                    .mapNotNull { it.record.reimbursementPayer }
                                                    .distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
                                                ClaimFilterMenu(payerFilter ?: "All payers", "All payers",
                                                    payers.map { it to it }, { payerFilter = it })
                                                ClaimFilterMenu(categoryFilter?.let { context.categories[it] } ?: "All categories",
                                                    "All categories", context.categories.toList(), { categoryFilter = it })
                                            }
                                            if (context.tags.isNotEmpty()) ClaimFilterMenu(
                                                context.tags.firstOrNull { it.id.toString() == tag }?.name ?: "All tags",
                                                "All tags", context.tags.map { it.id.toString() to it.name }, selectTag,
                                            )
                                        }
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                                            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                                        ) {
                                            ClaimFilterMenu("Group · ${group.label}", SettlementGroup.NONE.label,
                                                availableGroups(claim).map { it.name to it.label },
                                                onSelect = {
                                                    groupName = it ?: SettlementGroup.NONE.name
                                                    if (groupName != SettlementGroup.NONE.name && sortName == SettlementSort.CUSTOM.name) {
                                                        sortName = SettlementSort.DATE_NEWEST.name
                                                    }
                                                },
                                                modifier = Modifier.testTag("settlement_group_menu"))
                                            ClaimFilterMenu("Sort · ${sort.label}", SettlementSort.DATE_NEWEST.label,
                                                SettlementSort.entries.map { it.name to it.label },
                                                onSelect = {
                                                    sortName = it ?: SettlementSort.DATE_NEWEST.name
                                                    if (sortName == SettlementSort.CUSTOM.name) {
                                                        groupName = SettlementGroup.NONE.name
                                                    }
                                                },
                                                modifier = Modifier.testTag("settlement_sort_menu"))
                                        }
                                        if (customOrderActive && onReorder != null) {
                                            JvyOutlinedButton(
                                                onClick = { clearError?.invoke(); reorderOpen = true },
                                                modifier = Modifier.testTag("settlement_reorder_button"),
                                                enabled = !busy && !selectionMode && ordered.size > 1,
                                            ) {
                                                Text(
                                                    if (ordered.size > 1) "Reorder shown (${ordered.size})"
                                                    else "Reorder shown · needs at least 2",
                                                )
                                            }
                                        }
                                        if (onSaveView != null || workspaceViews.isNotEmpty()) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                            Text("Saved views", style = MaterialTheme.typography.titleSmall)
                                            if (workspaceViews.isNotEmpty()) {
                                                FlowRow(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                                                    verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                                                ) {
                                                    workspaceViews.forEach { view ->
                                                        FilterChip(
                                                            selected = activeViewId == view.id,
                                                            onClick = { applyView(view) },
                                                            label = {
                                                                Text(
                                                                    view.name,
                                                                    maxLines = 2,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                )
                                                            },
                                                            modifier = Modifier.heightIn(min = JvySpacing.TouchTarget)
                                                                .testTag("settlement_saved_view_${view.id}"),
                                                        )
                                                    }
                                                }
                                            }
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                                                verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                                            ) {
                                                if (onSaveView != null) {
                                                    JvyOutlinedButton(
                                                        onClick = { clearError?.invoke(); saveViewOpen = true },
                                                        modifier = Modifier.testTag("settlement_save_view_button"),
                                                        enabled = !busy,
                                                    ) { Text("Save current view") }
                                                }
                                                if (activeView != null && onDeleteView != null) {
                                                    JvyTextButton(
                                                        onClick = { clearError?.invoke(); deleteViewId = activeView.id },
                                                        enabled = !busy,
                                                    ) { Text("Delete view") }
                                                }
                                            }
                                            Text(
                                                "Saved views stay on this device and are not included in wallet backups.",
                                                style = JvyTypography.Supporting,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (filtersActive) JvyTextButton({
                                            selectTag(null)
                                            payerFilter = null
                                            categoryFilter = null
                                            selectedMonthText = null
                                            groupName = SettlementGroup.NONE.name
                                        }, Modifier.align(Alignment.Start)) { Text("Clear filters") }
                                    }
                                }
                            }
                            if (claim) exportError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
                if (claim && showSettled && ordered.isNotEmpty()) item(key = "completed-history-note", contentType = "note") {
                    Text(
                        stringResource(R.string.claim_completed_history_note),
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (ordered.isEmpty()) item {
                    Text(when {
                        query.isNotBlank() || narrowed -> "No matching records."
                        entries.none { it.record.kind == kind } && claim -> "No reimbursements yet. Add a claim to track what someone will pay back."
                        entries.none { it.record.kind == kind } -> "No bill splits yet. Add a bill to track everyone’s share."
                        claim && showSettled -> "No completed claims yet."
                        claim -> "No claims in progress. Add a claim when someone agrees to pay you back."
                        showSettled -> "No settled bill splits yet."
                        else -> "No open bill splits. Add a bill to track each person’s share."
                    }, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                sections.forEach { section ->
                    if (section.title != null) {
                        item(key = "group-header:${section.key}", contentType = "header") {
                            SettlementGroupHeader(section, claim, context.hideAmounts)
                        }
                    }
                    items(section.entries, key = { it.record.id }, contentType = { it.record.kind }) { entry ->
                        val record = entry.record
                        val summaryState by produceState<ClaimAttachmentSummary?>(null, record.id, claimInfoRevision) {
                            value = if (claim) {
                                loadAttachmentSummary?.invoke(record.id)
                                    ?: countReceipts?.let { count -> ClaimAttachmentSummary(count(record.id), null, false) }
                            } else null
                        }
                        val summary = summaryState
                        val thumbnail by produceState<Bitmap?>(null, record.id, summary?.preview?.id,
                            summary?.preview?.name, claimInfoRevision) {
                            val preview = summary?.preview
                            value = if (preview != null) loadThumbnail?.invoke(record.id, preview, 144) else null
                        }
                        SettlementHistoryCard(
                            record = record,
                            context = context,
                            linkedExpenseDate = record.transactionId?.let(linkedExpenseDates::get),
                            attachmentCount = summary?.count,
                            thumbnail = thumbnail,
                            hasPreviewImage = summary?.preview != null,
                            hasPdf = summary?.hasPdf == true,
                            onOpen = { onSelect(record.id) },
                            selected = claim && record.id in selectedSet,
                            selectionMode = selectionMode && claim,
                            onLongClick = if (claim) {
                                { if (!selectionMode) enterSelection(record.id) }
                            } else null,
                            onToggleSelect = if (claim) {
                                { toggleSelection(record.id) }
                            } else null,
                            actions = if (claim && !selectionMode && (
                                    onEditStructure != null || onDelete != null ||
                                        onDuplicate != null || onRepeat != null
                                    )
                            ) {
                                {
                                    SettlementRowMenu(
                                        record = record,
                                        onEditStructure = onEditStructure?.let { edit -> { edit(record) } },
                                        onDuplicate = onDuplicate,
                                        onRepeat = onRepeat,
                                        onSelect = { enterSelection(record.id) },
                                        onDelete = onDelete?.let { { deletingId = record.id } },
                                    )
                                }
                            } else null,
                        )
                    }
                }
            }
        }
        if (!selectionBarVisible) {
            JvyFloatingAdd(if (claim) "Claim" else "Split", if (claim) "New claim" else "Split a bill", { onCreate(kind) },
                Modifier.align(Alignment.BottomEnd).padding(bottom = LocalJvyBottomOverlay.current))
        }
    }
    if (reorderOpen && customOrderActive && onReorder != null) {
        ReorderSettlementDialog(
            claim = claim,
            entries = ordered,
            context = context,
            busy = busy,
            error = exportError,
            onDismiss = { if (!busy) { clearError?.invoke(); reorderOpen = false } },
            onSave = { visibleOrder ->
                onReorder(baseCustomOrder, visibleOrder) { reorderOpen = false }
            },
        )
    }
    if (saveViewOpen && onSaveView != null) {
        val newViewId = remember { UUID.randomUUID().toString() }
        SaveSettlementViewDialog(
            error = exportError,
            existingNames = workspaceViews.map { it.name }.toSet(),
            onDismiss = { if (!busy) { clearError?.invoke(); saveViewOpen = false } },
            onSave = { name ->
                val view = SettlementListView(
                    id = newViewId,
                    name = name,
                    claim = claim,
                    query = query.trim(),
                    tag = tag,
                    payer = payerFilter.takeIf { claim },
                    category = categoryFilter.takeIf { claim },
                    month = selectedMonthText,
                    group = group,
                    sort = sort,
                    showSettled = showSettled,
                )
                onSaveView(view)
                activeViewId = view.id
                saveViewOpen = false
            },
        )
    }
    val deletingView = workspaceViews.firstOrNull { it.id == deleteViewId }
    if (deletingView != null && onDeleteView != null) {
        AlertDialog(
            onDismissRequest = { if (!busy) deleteViewId = null },
            title = { Text("Delete saved view “${deletingView.name}”?") },
            text = {
                Text("This removes the saved shortcut from this device. Current filters stay applied, and no claims or bill splits are changed.")
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    onDeleteView(deletingView.id)
                    if (activeViewId == deletingView.id) activeViewId = null
                    deleteViewId = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton({ deleteViewId = null }, enabled = !busy) { Text("Cancel") } },
        )
    }
    val deletingRecord = deletingId?.let { id -> records.firstOrNull { it.id == id } }
    if (deletingRecord != null && onDelete != null) {
        val completedClaim = deletingRecord.settled && deletingRecord.kind == SettlementKind.REIMBURSEMENT
        AlertDialog(
            onDismissRequest = { if (!busy) deletingId = null },
            title = {
                Text(stringResource(if (completedClaim) R.string.claim_delete_completed_title else R.string.claim_delete_record_title))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                    Text(stringResource(if (completedClaim) R.string.claim_delete_completed_text else R.string.claim_delete_record_text))
                    exportError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    onDelete(deletingRecord) { deletingId = null }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton({ deletingId = null }, enabled = !busy) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SettlementGroupHeader(section: SettlementGroupSection, claim: Boolean, hideAmounts: Boolean) {
    val count = section.entries.size
    val noun = when {
        claim && count == 1 -> "claim"
        claim -> "claims"
        count == 1 -> "bill split"
        else -> "bill splits"
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(section.title.orEmpty(), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        val totals = section.totals.joinToString(" · ") { money(it.amount, it.currency, hideAmounts) }
        val totalLabel = if (claim) "Claim totals" else "Bill totals"
        Text(
            buildString {
                append("$count $noun")
                if (totals.isNotBlank()) append(" · $totalLabel: $totals")
            },
            style = JvyTypography.Supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private enum class BulkTagAction { ADD, REMOVE }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClaimSelectionBar(
    modifier: Modifier = Modifier,
    selectedRecords: List<Settlement>,
    visibleIds: List<String>,
    matchingIds: List<String>,
    allSelected: Boolean,
    tags: List<TagEntity>,
    error: String?,
    busy: Boolean,
    showSettled: Boolean,
    onToggleAll: () -> Unit,
    onClose: () -> Unit,
    onExport: ((List<String>, ClaimExportFormat, android.net.Uri) -> Unit)?,
    onBulkTags: ((List<Settlement>, Set<String>, Boolean, () -> Unit) -> Unit)?,
    onBulkDelete: ((List<Settlement>, () -> Unit) -> Unit)?,
    onClearError: (() -> Unit)?,
    fileNameFor: ((List<String>, ClaimExportFormat) -> String)? = null,
    onBulkStatus: ((List<Settlement>, BulkClaimStatusAction, () -> Unit) -> Unit)? = null,
    onCreateTag: ((String, (TagEntity) -> Unit) -> Unit)? = null,
) {
    var tagMenu by remember { mutableStateOf(false) }
    var tagAction by remember { mutableStateOf<BulkTagAction?>(null) }
    var statusMenu by remember { mutableStateOf(false) }
    var confirmReimbursement by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val removable = tags.filter { tag -> selectedRecords.any { tag.id.toString() in it.tagIds } }
    val tagUsage = tags.associate { tag -> tag.id.toString() to selectedRecords.count { tag.id.toString() in it.tagIds } }
    val openRecords = selectedRecords.filter { !it.settled }
    val canMarkSubmitted = openRecords.any { !it.submitted }
    val canMarkNotSubmitted = openRecords.any { it.submitted }
    val reimbursable = openRecords.filter { (it.balances.firstOrNull()?.outstanding ?: 0L) > 0L }
    Surface(
        modifier = modifier.fillMaxWidth().testTag("claim_selection_bar"),
        shape = JvyShapes.Card,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.fillMaxWidth()) {
            val countLabel: @Composable (Modifier) -> Unit = { textModifier ->
                Text(
                    "${selectedRecords.size} selected",
                    textModifier,
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            val selectAllAction: @Composable () -> Unit = {
                JvyTextButton(
                    onToggleAll,
                    modifier = Modifier.testTag("claim_selection_all"),
                    enabled = !busy && visibleIds.isNotEmpty(),
                ) { Text(if (allSelected) "Clear all" else "Select all") }
            }
            val closeAction: @Composable () -> Unit = {
                IconButton(onClick = onClose, enabled = !busy) {
                    Icon(JvyIcons.Close, "Exit selection")
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (LocalDensity.current.fontScale > 1.3f || maxWidth < 300.dp) {
                    Column(
                        Modifier.fillMaxWidth().padding(start = JvySpacing.Related, end = JvySpacing.Tight),
                    ) {
                        countLabel(Modifier.padding(top = JvySpacing.Related, end = JvySpacing.Related))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            selectAllAction()
                            closeAction()
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = JvySpacing.Related),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        countLabel(Modifier.weight(1f))
                        selectAllAction()
                        closeAction()
                    }
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = JvySpacing.Related),
                horizontalArrangement = Arrangement.spacedBy(JvySpacing.Tight),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                if (onExport != null) {
                    val selectedIds = selectedRecords.map { it.id }
                    ClaimExportActions(
                        claimIds = matchingIds,
                        visibleClaimIds = visibleIds,
                        export = onExport,
                        selectedClaimIds = selectedIds,
                        initialScope = ClaimExportScope.SELECTED,
                        exportLabel = "Export selected claims",
                        asTextButton = true,
                        fileNameFor = fileNameFor,
                    ) { button -> button() }
                }
                if (onBulkTags != null) {
                    Box {
                        JvyTextButton(
                            { tagMenu = true },
                            modifier = Modifier.testTag("claim_selection_tags"),
                            enabled = !busy,
                        ) {
                            Icon(JvyIcons.Tag, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(JvySpacing.Tight))
                            Text("Tags")
                        }
                        DropdownMenu(tagMenu, { tagMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Add tags…") },
                                onClick = { tagMenu = false; onClearError?.invoke(); tagAction = BulkTagAction.ADD },
                                enabled = !busy,
                            )
                            DropdownMenuItem(
                                text = { Text("Remove tags…") },
                                onClick = { tagMenu = false; onClearError?.invoke(); tagAction = BulkTagAction.REMOVE },
                                enabled = removable.isNotEmpty(),
                            )
                        }
                    }
                }
                if (onBulkStatus != null && !showSettled && openRecords.isNotEmpty()) {
                    Box {
                        JvyTextButton(
                            { statusMenu = true },
                            modifier = Modifier.testTag("claim_selection_status"),
                            enabled = !busy,
                        ) {
                            Icon(JvyIcons.Check, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(JvySpacing.Tight))
                            Text("Status")
                        }
                        DropdownMenu(statusMenu, { statusMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Mark submitted") },
                                onClick = {
                                    statusMenu = false
                                    onClearError?.invoke()
                                    onBulkStatus(openRecords.filter { !it.submitted }, BulkClaimStatusAction.MARK_SUBMITTED) {}
                                },
                                enabled = !busy && canMarkSubmitted,
                                leadingIcon = { Icon(JvyIcons.Check, null, modifier = Modifier.size(20.dp)) },
                            )
                            DropdownMenuItem(
                                text = { Text("Mark not submitted") },
                                onClick = {
                                    statusMenu = false
                                    onClearError?.invoke()
                                    onBulkStatus(openRecords.filter { it.submitted }, BulkClaimStatusAction.MARK_NOT_SUBMITTED) {}
                                },
                                enabled = !busy && canMarkNotSubmitted,
                                leadingIcon = { Icon(JvyIcons.EditPencil, null, modifier = Modifier.size(20.dp)) },
                            )
                            if (reimbursable.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Record full reimbursement…") },
                                    onClick = {
                                        statusMenu = false
                                        onClearError?.invoke()
                                        confirmReimbursement = true
                                    },
                                    enabled = !busy,
                                    leadingIcon = { Icon(JvyIcons.Check, null, modifier = Modifier.size(20.dp)) },
                                )
                            }
                        }
                    }
                }
                if (onBulkDelete != null) {
                    JvyTextButton(
                        onClick = { onClearError?.invoke(); confirmDelete = true },
                        modifier = Modifier.testTag("claim_selection_delete"),
                        enabled = !busy && selectedRecords.isNotEmpty(),
                    ) {
                        Icon(JvyIcons.Trash, null, modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(JvySpacing.Tight))
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
    tagAction?.let { action ->
        BulkTagDialog(
            add = action == BulkTagAction.ADD,
            tags = if (action == BulkTagAction.ADD) tags else removable,
            claimCount = selectedRecords.size,
            busy = busy,
            error = error,
            onDismiss = { if (!busy) { onClearError?.invoke(); tagAction = null } },
            onConfirm = { tagIds ->
                onBulkTags?.invoke(selectedRecords, tagIds, action == BulkTagAction.ADD) { tagAction = null }
            },
            onCreateTag = if (action == BulkTagAction.ADD) onCreateTag else null,
            tagUsage = tagUsage,
        )
    }
    if (confirmReimbursement) {
        val count = reimbursable.size
        AlertDialog(
            onDismissRequest = { if (!busy) confirmReimbursement = false },
            title = { Text("Record full reimbursement?") },
            text = {
                Text(
                    "This marks $count selected ${if (count == 1) "claim" else "claims"} as submitted and records the " +
                        "remaining reimbursement as received, tracked outside accounts. Account balances and bank " +
                        "transactions will not change, and any separate amount you owe the original payer stays open. " +
                        "You can remove an individual payment from a claim later.",
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && count > 0,
                    onClick = {
                        onBulkStatus?.invoke(reimbursable, BulkClaimStatusAction.RECORD_FULL_REIMBURSEMENT) {
                            confirmReimbursement = false
                            onClose()
                        }
                    },
                ) { Text("Record reimbursement") }
            },
            dismissButton = {
                TextButton({ confirmReimbursement = false }, enabled = !busy) { Text("Cancel") }
            },
        )
    }
    if (confirmDelete) {
        val count = selectedRecords.size
        AlertDialog(
            onDismissRequest = { if (!busy) confirmDelete = false },
            title = {
                Text(
                    when {
                        showSettled && count == 1 -> "Delete this completed claim?"
                        showSettled -> "Delete $count completed claims?"
                        count == 1 -> "Delete this claim?"
                        else -> "Delete $count claims?"
                    },
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                    Text(
                        if (showSettled) {
                            "This permanently removes ${if (count == 1) "this claim" else "these $count claims"}, " +
                                "their payment history and any receipt attachments stored in Jvy. Linked account " +
                                "transactions stay in your accounts and return to regular income and spending totals."
                        } else {
                            "This removes ${if (count == 1) "this claim" else "these $count claims"}, " +
                                "their payment history and any receipt attachments stored with them. Linked " +
                                "transactions stay in your accounts and return to regular income and spending totals."
                        },
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        onBulkDelete?.invoke(selectedRecords) {
                            confirmDelete = false
                            onClose()
                        }
                    },
                ) { Text("Delete") }
            },
            dismissButton = { TextButton({ confirmDelete = false }, enabled = !busy) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SettlementRowMenu(
    record: Settlement,
    onEditStructure: (() -> Unit)?,
    onDuplicate: ((Settlement) -> Unit)?,
    onRepeat: ((Settlement) -> Unit)?,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { open = true },
            modifier = Modifier.semantics { contentDescription = "Claim actions for ${record.title}" },
        ) { Icon(JvyIcons.MoreVert, null) }
        DropdownMenu(open, { open = false }) {
            if (onEditStructure != null) {
                DropdownMenuItem(
                    text = { Text("Edit claim") },
                    onClick = { open = false; onEditStructure() },
                    leadingIcon = { Icon(JvyIcons.EditPencil, null, modifier = Modifier.size(20.dp)) },
                )
            }
            if (onDuplicate != null) {
                DropdownMenuItem(
                    text = { Text("Duplicate claim") },
                    onClick = { open = false; onDuplicate(record) },
                    leadingIcon = { Icon(JvyIcons.Copy, null, modifier = Modifier.size(20.dp)) },
                )
            }
            if (onRepeat != null) {
                DropdownMenuItem(
                    text = { Text("Repeat claim…") },
                    onClick = { open = false; onRepeat(record) },
                    leadingIcon = { Icon(JvyIcons.Repeat, null, modifier = Modifier.size(20.dp)) },
                )
            }
            DropdownMenuItem(
                text = { Text("Select") },
                onClick = { open = false; onSelect() },
                leadingIcon = { Icon(JvyIcons.Check, null, modifier = Modifier.size(20.dp)) },
            )
            if (onDelete != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(if (record.settled && record.kind == SettlementKind.REIMBURSEMENT)
                                R.string.claim_delete_completed_action else R.string.claim_delete_record_action),
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = { open = false; onDelete() },
                    leadingIcon = {
                        Icon(JvyIcons.Trash, null, modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.error)
                    },
                )
            }
        }
    }
}

private val SettlementWorkspace.title: String
    get() = if (this == SettlementWorkspace.REIMBURSEMENTS) "Reimbursements" else "Bill splits"

@Composable
private fun WorkspaceChip(selected: Boolean, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = selected, onClick = onClick,
        modifier = modifier.heightIn(min = JvySpacing.TouchTarget),
        shape = JvyShapes.Control,
        color = if (selected) colors.secondaryContainer else colors.surface,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, colors.outline),
    ) {
        Box(Modifier.padding(horizontal = JvySpacing.Related, vertical = JvySpacing.Tight),
            contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun SettlementHistoryCard(
    record: Settlement,
    context: SettlementContext,
    linkedExpenseDate: LocalDate?,
    attachmentCount: Int?,
    thumbnail: Bitmap? = null,
    hasPreviewImage: Boolean = false,
    hasPdf: Boolean = false,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onToggleSelect: (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
    onOpen: () -> Unit,
) {
    val claim = record.kind == SettlementKind.REIMBURSEMENT
    val personalBalances = record.balances.filter { it.from == null || it.to == null }
    val incoming = personalBalances.filter { it.from == null }.sumOf { it.outstanding }
    val outgoing = personalBalances.filter { it.to == null }.sumOf { it.outstanding }
    val category = record.categoryId?.let(context.categories::get)
    val subtitle = if (claim) listOfNotNull(record.reimbursementPayer, category).joinToString(" · ")
    else "${record.splitPayerLabel()} · ${record.historyDate()}"
    val passThrough = claim && incoming == 0L &&
        record.balances.any { it.from != null && it.to != null && it.outstanding > 0L }
    val recordTags = context.tags.filter { it.id.toString() in record.tagIds }
    val amountLabel: String
    val amountValue: Long
    when {
        incoming > 0L -> {
            amountLabel = if (claim) "Expected back" else "You’re owed"
            amountValue = incoming
        }
        outgoing > 0L -> {
            amountLabel = "You owe"
            amountValue = outgoing
        }
        else -> {
            amountLabel = if (claim) "Claim total" else "Bill total"
            amountValue = record.total
        }
    }
    val colors = MaterialTheme.colorScheme
    val interaction = if (selectionMode && onToggleSelect != null) {
        Modifier.toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggleSelect() })
    } else {
        Modifier.combinedClickable(onClick = onOpen, onLongClick = onLongClick, onClickLabel = "Open ${record.title}")
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        color = if (selected) colors.secondaryContainer else colors.surface,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().then(interaction).testTag("settlement_row_${record.id}")) {
            val stackAmount = maxWidth < 360.dp || LocalDensity.current.fontScale > 1.2f
            Row(
                Modifier.fillMaxWidth().padding(horizontal = JvySpacing.Group, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectionMode) {
                    Box(Modifier.size(JvySpacing.TouchTarget), contentAlignment = Alignment.Center) {
                        Checkbox(checked = selected, onCheckedChange = null)
                    }
                } else if (claim && (attachmentCount ?: 0) > 0) {
                    ClaimThumbnailTile(
                        bitmap = thumbnail,
                        isImage = hasPreviewImage,
                        isPdf = hasPdf,
                        size = 52.dp,
                        description = "Receipt preview",
                    )
                } else {
                    Surface(Modifier.size(52.dp), shape = JvyShapes.Control, color = colors.surfaceVariant) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (claim) Icons.Outlined.ReceiptLong else Icons.Outlined.Group,
                                contentDescription = null,
                                tint = colors.primary,
                            )
                        }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(record.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, style = JvyTypography.Supporting, color = colors.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                        verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight),
                    ) {
                        if (claim) {
                            val expenseDate = record.reimbursementExpenseDate(linkedExpenseDate)
                            val date = expenseDate?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                                ?: stringResource(R.string.claim_created_date, record.historyDate())
                            Text("${record.status()} · $date", style = JvyTypography.Label, color = colors.primary)
                            attachmentCount?.takeIf { it > 0 }?.let { ClaimAttachmentCount(it) }
                            if (passThrough) {
                                Text("Pays ${record.payer?.takeIf { it.isNotBlank() } ?: "payer"} directly",
                                    style = JvyTypography.Supporting, color = colors.onSurfaceVariant)
                            }
                        } else {
                            Text(record.status(), style = JvyTypography.Label, color = colors.primary)
                        }
                    }
                    if (recordTags.isNotEmpty()) {
                        ClaimTagChips(recordTags, modifier = Modifier.padding(top = JvySpacing.Tight), maxVisible = 2)
                    }
                    if (stackAmount) SettlementAmount(amountLabel, amountValue, record, context)
                }
                if (!stackAmount || actions != null) {
                    Column(horizontalAlignment = Alignment.End) {
                        if (!stackAmount) SettlementAmount(amountLabel, amountValue, record, context)
                        actions?.invoke()
                    }
                }
            }
        }
    }
}

@Composable
private fun SettlementAmount(label: String, value: Long, record: Settlement, context: SettlementContext) {
    Column {
        Text(label, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(money(value, record.currency, context.hideAmounts), style = JvyTypography.AmountSmall)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettlementForm(
    kind: SettlementKind,
    context: SettlementContext,
    people: List<String>,
    busy: Boolean,
    error: String?,
    search: suspend (String, TransactionType) -> List<LedgerChoice>,
    editing: Settlement? = null,
    savedPayers: List<String> = emptyList(),
    template: Settlement? = null,
    templateExpenseDate: String? = null,
    templateAttachmentCount: Int = 0,
    onDuplicateSave: ((Settlement, Boolean) -> Unit)? = null,
    onSave: (Settlement) -> Unit,
) {
    val purchase = context.purchase
    val source = editing ?: template
    var linkedId by rememberSaveable { mutableStateOf(if (template == null) purchase?.id else null) }
    var linkedAmount by rememberSaveable { mutableStateOf(if (template == null) purchase?.amount else null) }
    val claim = kind == SettlementKind.REIMBURSEMENT
    val lockFinancials = claim && editing != null && !editing.canEditStructure()
    val existingShares = editing?.takeUnless { claim }?.editableSplitShares()
    var copyAttachments by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf(source?.title ?: purchase?.title.orEmpty()) }
    var categoryId by rememberSaveable { mutableStateOf(source?.categoryId ?: purchase?.categoryId) }
    var merchant by rememberSaveable { mutableStateOf(source?.merchant.orEmpty()) }
    var expenseDate by rememberSaveable {
        mutableStateOf(
            templateExpenseDate ?: source?.expenseDate
                ?: purchase?.date?.atZone(ZoneId.systemDefault())?.toLocalDate()?.toString(),
        )
    }
    var currency by rememberSaveable { mutableStateOf(source?.currency ?: purchase?.currency ?: context.currency) }
    var amount by rememberSaveable { mutableStateOf(
        source?.let { decimal(it.total, it.currency) } ?: purchase?.let { decimal(it.amount, it.currency) }.orEmpty()
    ) }
    var payer by rememberSaveable { mutableStateOf(source?.payer.orEmpty()) }
    var paidByMe by rememberSaveable { mutableStateOf(source?.payer == null) }
    var participants by rememberSaveable { mutableStateOf(ArrayList(
        existingShares?.map { it.person ?: editing?.selfName.orEmpty() } ?: listOf("", "")
    )) }
    var me by rememberSaveable { mutableIntStateOf(existingShares?.indexOfFirst { it.person == null } ?: 0) }
    var choosingPayer by remember { mutableStateOf(false) }
    var payerIndex by rememberSaveable { mutableIntStateOf(existingShares?.indexOfFirst { it.person == editing?.payer } ?: 0) }
    var exact by rememberSaveable { mutableStateOf(existingShares != null) }
    var shares by rememberSaveable { mutableStateOf(ArrayList(
        existingShares?.map { decimal(it.amount, currency) } ?: listOf("", "")
    )) }
    var multiPaid by rememberSaveable { mutableStateOf(editing?.splitContributions?.isNotEmpty() == true) }
    var paidAmounts by rememberSaveable { mutableStateOf(ArrayList(
        existingShares?.map { share ->
            editing?.splitContributions?.firstOrNull { it.person == share.person }?.amount
                ?.takeIf { it > 0L }?.let { decimal(it, currency) }.orEmpty()
        } ?: listOf("", "")
    )) }
    var calculator by rememberSaveable { mutableStateOf<String?>(null) }
    val showContributions = !claim && linkedId == null && multiPaid
    var company by rememberSaveable { mutableStateOf(if (claim) source?.balances?.firstOrNull()?.from.orEmpty() else "") }
    var direct by rememberSaveable { mutableStateOf(claim && source?.payer != null && source.balances.size == 1) }
    var notes by rememberSaveable { mutableStateOf(source?.notes.orEmpty()) }
    var tags by rememberSaveable { mutableStateOf(ArrayList(source?.tagIds ?: context.purchaseTags)) }
    var pick by rememberSaveable { mutableStateOf(false) }
    var showMore by rememberSaveable { mutableStateOf(notes.isNotBlank()) }
    var validation by rememberSaveable { mutableStateOf<String?>(null) }
    val precision = runCatching { settlementCurrencyScale(currency) }.getOrNull()
    val duplicateNames = participants.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        .groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    val exactAmounts = shares.map { minor(it, currency) }
    val totalMinor = if (showContributions) splitPaidAmounts(paidAmounts, currency)?.let(::sumSplitPaid)
        else minor(amount, currency)
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun openCalculator(target: String) {
        focus.clearFocus()
        keyboard?.hide()
        calculator = target
    }
    val wrongShares = exact && totalMinor != null && exactAmounts.all { it != null } &&
        exactAmounts.filterNotNull().fold(BigDecimal.ZERO) { sum, value -> sum + BigDecimal.valueOf(value) } !=
        BigDecimal.valueOf(totalMinor)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(JvySpacing.PageGutter),
                verticalArrangement = Arrangement.spacedBy(JvySpacing.Group)) {
                SettlementSectionTitle(if (claim) "Expense details" else "Bill details")
                if (template != null) {
                    Surface(shape = JvyShapes.Control, color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.fillMaxWidth().padding(JvySpacing.Group),
                            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                            Text("Copying “${template.title}” into a new claim", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Payments, linked expense and submitted state are not copied. This claim starts in progress and unpaid.",
                                style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (templateAttachmentCount > 0) {
                                ChoiceRow(
                                    "Copy $templateAttachmentCount ${if (templateAttachmentCount == 1) "attachment" else "attachments"}",
                                    copyAttachments,
                                ) { copyAttachments = it }
                            }
                        }
                    }
                }
                if (lockFinancials && editing != null) {
                    Surface(shape = JvyShapes.Control, color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.fillMaxWidth().padding(JvySpacing.Group),
                            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                            Text(editing.status(), style = MaterialTheme.typography.titleSmall)
                            Text("Claim amount", style = JvyTypography.Supporting,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(money(editing.total, editing.currency, context.hideAmounts),
                                style = JvyTypography.Amount)
                            Text(
                                "Paid by ${editing.payer ?: editing.selfName?.let { "$it (me)" } ?: "you"}",
                                style = JvyTypography.Supporting,
                            )
                            editing.reimbursementPayer?.let { payerName ->
                                val recipient = editing.balances.first().to ?: "you"
                                Text("Reimbursement from $payerName to $recipient", style = JvyTypography.Supporting)
                            }
                            Text(
                                "Amount, payer and payment structure are locked because this claim has payment history, a scheduled payment or a linked expense. You can still edit its name, category, date, vendor, tags and notes.",
                                style = JvyTypography.Supporting,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (linkedId == null && editing == null && template == null && !showContributions) {
                    JvyOutlinedButton({ pick = true }) {
                        Icon(JvyIcons.Plus, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(JvySpacing.Related))
                        Text("Link existing expense")
                    }
                }
                Field(if (claim) "What’s the claim for?" else "Bill name", title, { title = it })
                when {
                    claim && lockFinancials -> Unit
                    claim -> JvyDecimalField("Claim amount · $currency", amount, { amount = it }, precision = precision ?: 2)
                    showContributions -> Text(
                        totalMinor?.takeIf { it > 0L }?.let { "Bill total · ${money(it, currency, context.hideAmounts)}" }
                            ?: "The amounts paid make up the bill total.",
                        style = JvyTypography.Supporting,
                    )
                    linkedAmount != null -> Text("Bill total · ${money(checkNotNull(linkedAmount), currency, context.hideAmounts)}",
                        style = JvyTypography.Amount)
                    else -> SplitAmountField("Bill total · $currency", amount, precision ?: 2,
                        { amount = it }, { openCalculator("total") })
                }
                if (linkedId != null) JvyTextButton({ linkedId = null; linkedAmount = null }) { Text("Unlink expense") }
                if (linkedId == null && !lockFinancials) Field("Currency code", currency, { currency = it.uppercase().take(3) })
                if (claim) {
                    Field("Merchant (optional)", merchant, { merchant = it })
                    ClaimCategoryPicker(context.categories, categoryId) { categoryId = it }
                    ClaimDate(expenseDate) { expenseDate = it }
                    if (!lockFinancials) {
                        SettlementSectionTitle("Who pays and who gets paid back")
                        PersonField("Company or person reimbursing this", company, savedPayers) { company = it }
                        if (savedPayers.isNotEmpty()) ClaimFilterMenu("Choose a saved payer", "Enter a new payer",
                            savedPayers.map { it to it }, onSelect = { company = it.orEmpty() })
                        if (linkedId == null) {
                            ChoiceRow("I paid for the expense", paidByMe) { paidByMe = it }
                            if (!paidByMe) PersonField("Who paid for the expense?", payer, people) { payer = it }
                        }
                        if (!paidByMe && payer.isNotBlank() && linkedId == null) {
                            ChoiceRow("The company or person will pay ${payer.trim()} directly", direct) { direct = it }
                        }
                        if (company.isNotBlank()) {
                            val recipient = if (!paidByMe && direct && linkedId == null && payer.isNotBlank()) payer.trim() else "you"
                            Text("${company.trim()} will pay $recipient.", style = JvyTypography.Supporting)
                            if (recipient == "you" && !paidByMe && payer.isNotBlank() && linkedId == null) {
                                Text("You’ll pay ${payer.trim()} back for the expense.", style = JvyTypography.Supporting)
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("People in this split", Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.titleMedium)
                        IconButton(enabled = participants.size < 21, onClick = {
                            participants = ArrayList(participants).apply { add("") }
                            shares = ArrayList(shares).apply { add("") }
                            paidAmounts = ArrayList(paidAmounts).apply { add("") }
                        }) { Icon(Icons.Outlined.Add, "Add person", tint = JvyFinanceColors.asset()) }
                    }
                    Text("Mark yourself as Me. Your name is optional.", style = JvyTypography.Supporting)
                    if (linkedId == null) ChoiceRow("Enter paid amounts per person", multiPaid) { enabled ->
                        if (enabled && paidAmounts.all(String::isBlank) && payerIndex in participants.indices) {
                            paidAmounts = ArrayList(paidAmounts).apply { set(payerIndex, amount) }
                        }
                        if (!enabled && totalMinor != null && totalMinor > 0) {
                            amount = decimal(totalMinor, currency)
                            payerIndex = paidAmounts.indices.maxByOrNull { minor(paidAmounts[it], currency) ?: 0L } ?: me
                        }
                        multiPaid = enabled
                    }
                    ChoiceRow("Enter exact shares", exact) { exact = it }
                    participants.forEachIndexed { index, name ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Box(Modifier.weight(1f)) {
                                    val otherNames = participants.filterIndexed { other, _ -> other != index }
                                    val suggestions = people.filter { candidate ->
                                        otherNames.none { it.trim().equals(candidate, ignoreCase = true) }
                                    }
                                    PersonField(if (index == me) "Your name" else "Person’s name", name, suggestions,
                                        error = "Use a different name for each person.".takeIf { name.trim().lowercase() in duplicateNames }) {
                                        participants = ArrayList(participants).apply { set(index, it) }
                                    }
                                }
                                FilterChip(index == me, { me = index }, { Text("Me") },
                                    Modifier.padding(start = JvySpacing.Tight).heightIn(min = JvySpacing.TouchTarget)
                                        .semantics { contentDescription = "Mark ${name.ifBlank { "person ${index + 1}" }} as me" })
                                IconButton(
                                    enabled = index != me && participants.size > 2,
                                    onClick = {
                                        participants = ArrayList(participants).apply { removeAt(index) }
                                        shares = ArrayList(shares).apply { removeAt(index) }
                                        paidAmounts = ArrayList(paidAmounts).apply { removeAt(index) }
                                        if (index < me) me--
                                        payerIndex = when {
                                            payerIndex == index -> -1
                                            index < payerIndex -> payerIndex - 1
                                            else -> payerIndex
                                        }
                                    },
                                ) {
                                    Icon(Icons.Outlined.Remove, "Remove ${name.ifBlank { "person ${index + 1}" }}",
                                        tint = if (index != me && participants.size > 2) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f))
                                }
                            }
                            if (showContributions) SplitAmountField("Paid · $currency", paidAmounts[index], precision ?: 2,
                                { value -> paidAmounts = ArrayList(paidAmounts).apply { set(index, value) } },
                                { openCalculator("paid:$index") })
                            if (exact) SplitAmountField("Share owed · $currency", shares[index], precision ?: 2,
                                { value -> shares = ArrayList(shares).apply { set(index, value) } },
                                { openCalculator("share:$index") })
                        }
                    }
                    if (linkedId == null && !showContributions) {
                        Text("Who paid?", style = MaterialTheme.typography.titleSmall)
                        fun payerLabel(index: Int): String = participants[index].trim().let { name ->
                            when {
                                index == me && name.isBlank() -> "Me"
                                index == me -> "$name (me)"
                                else -> name.ifBlank { "Person ${index + 1}" }
                            }
                        }
                        JvyOutlinedButton({ focus.clearFocus(); choosingPayer = true }, Modifier.fillMaxWidth()) {
                            Text(if (payerIndex in participants.indices) payerLabel(payerIndex) else "Choose who paid")
                        }
                        if (choosingPayer) Dialog({ choosingPayer = false }, DialogProperties(usePlatformDefaultWidth = false)) {
                            JvyFormDialogFrame("Who paid?", { choosingPayer = false }) {
                                participants.indices.forEach { index ->
                                    WorkspaceChip(payerIndex == index, payerLabel(index), onClick = {
                                        payerIndex = index
                                        choosingPayer = false
                                    }, modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                    if (wrongShares) Text("The shares must add up to the bill total.", color = MaterialTheme.colorScheme.error)
                    val total = totalMinor
                    if (!exact && total != null && total >= participants.size &&
                        participants.indices.all { it == me || participants[it].isNotBlank() }) {
                        val share = splitEvenly(total, participants.size).first()
                        Text("Your share · ${money(share, currency, context.hideAmounts)}", style = JvyTypography.AmountSmall)
                    }
                }
                if (context.tags.isNotEmpty() || showMore) {
                    if (context.tags.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                            Icon(JvyIcons.Tag, null, modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary)
                            Text("Tags", style = MaterialTheme.typography.titleMedium)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                            context.tags.forEach { item ->
                                val id = item.id.toString()
                                FilterChip(id in tags, {
                                    tags = ArrayList(tags).apply { if (!remove(id)) add(id) }
                                }, { Text(item.name) }, Modifier.heightIn(min = JvySpacing.TouchTarget))
                            }
                        }
                    }
                    if (showMore) Field("Notes", notes, { notes = it }, singleLine = false)
                }
                if (!showMore) JvyTextButton({ showMore = true }) { Text("Add notes") }
                AccountImpactNotice(if (lockFinancials) editing?.transactionId != null else linkedId != null)
            }
            (validation ?: error)?.let {
                Text(it, Modifier.padding(horizontal = JvySpacing.PageGutter),
                    style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error)
            }
            JvyPrimaryAction(when {
                busy -> "Saving…"
                editing != null -> "Save changes"
                claim -> "Save claim"
                else -> "Save split"
            }, onClick = {
                validation = null
                val result = runCatching {
                    linkedAmount?.let { maximum ->
                        require((minor(amount, currency) ?: 0L) <= maximum) { "The claim can’t exceed the linked expense." }
                    }
                    val paidBy = if (claim) {
                        if (linkedId != null || paidByMe) null
                        else payer.trim().also { require(it.isNotEmpty()) { "Enter who paid." } }
                    } else if (showContributions) null else {
                        val index = if (linkedId != null) me else payerIndex
                        require(index in participants.indices) { "Choose who paid the bill." }
                        if (index == me) null else participants[index].trim().also {
                            require(it.isNotEmpty()) { "Enter the payer’s name." }
                        }
                    }
                    val otherPeople = participants.indices.filter { it != me }
                    createSettlement(kind, title, currency, amount, paidBy, otherPeople.map(participants::get),
                        if (!claim && exact) listOf(shares[me]) + otherPeople.map(shares::get) else null,
                        company, direct && !paidByMe, notes, tags.toSet(), linkedId,
                        selfName = participants[me].takeUnless { claim },
                        paidAmounts = if (showContributions) listOf(paidAmounts[me]) + otherPeople.map(paidAmounts::get)
                            else null).let {
                            if (claim) {
                                ClaimDetails(title, notes, categoryId, merchant, expenseDate, tags.toSet()).applyTo(it)
                            } else it
                        }
                }
                result.fold(
                    { record ->
                        if (template != null && onDuplicateSave != null) {
                            onDuplicateSave(record, templateAttachmentCount > 0 && copyAttachments)
                        } else {
                            onSave(record)
                        }
                    },
                    { validation = it.message ?: "Check the amounts and try again." },
                )
            }, enabled = !busy)
        }
        calculator?.let { target ->
            val row = target.substringAfter(':', "").toIntOrNull()
            val input = when {
                row == null -> amount
                target.startsWith("paid:") -> paidAmounts.getOrNull(row).orEmpty()
                else -> shares.getOrNull(row).orEmpty()
            }
            val calculatorId = rememberSaveable(target) { UUID.randomUUID() }
            CalculatorModal(input.toDoubleOrNull(), visible = true, currency = currency,
                dismiss = { calculator = null }, id = calculatorId, decimalPrecision = precision ?: 2) { result ->
                val value = result.takeIf(Double::isFinite)?.let {
                    BigDecimal.valueOf(it).setScale(precision ?: 2, RoundingMode.HALF_UP).toPlainString()
                }
                if (value == null || minor(value, currency)?.let { it >= 0L } != true) {
                    validation = "Enter a valid nonnegative amount."
                } else {
                    validation = null
                    when {
                        row == null -> amount = value
                        target.startsWith("paid:") -> paidAmounts = ArrayList(paidAmounts).apply { set(row, value) }
                        else -> shares = ArrayList(shares).apply { set(row, value) }
                    }
                }
            }
        }
    }
    if (pick) LedgerPicker(TransactionType.EXPENSE, context.hideAmounts, { pick = false }, search) { choice ->
        linkedId = choice.id
        linkedAmount = choice.amount
        title = choice.title
        categoryId = choice.categoryId
        expenseDate = choice.date.atZone(ZoneId.systemDefault()).toLocalDate().toString()
        currency = choice.currency
        amount = decimal(choice.amount, choice.currency)
        payer = ""
        paidByMe = true
        direct = false
        pick = false
    }
}

@Composable
private fun ClaimDetailsDialog(
    record: Settlement,
    context: SettlementContext,
    busy: Boolean,
    error: String?,
    clearError: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (ClaimDetails, () -> Unit) -> Unit,
) {
    var title by rememberSaveable(record.id) { mutableStateOf(record.title) }
    var notes by rememberSaveable(record.id) { mutableStateOf(record.notes) }
    var category by rememberSaveable(record.id) { mutableStateOf(record.categoryId) }
    var merchant by rememberSaveable(record.id) { mutableStateOf(record.merchant.orEmpty()) }
    var date by rememberSaveable(record.id) { mutableStateOf(record.expenseDate) }
    val close = { if (!busy) { clearError(); onDismiss() } }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame("Edit record details", close, closeEnabled = !busy, footer = {
            JvyButton(
                { onSave(ClaimDetails(title, notes, category, merchant, date)) { onDismiss() } },
                Modifier.fillMaxWidth(),
                enabled = title.isNotBlank() && !busy,
            ) { Text("Save") }
        }) {
            Field("Name", title, { title = it })
            if (record.kind == SettlementKind.REIMBURSEMENT) {
                Field("Vendor (optional)", merchant, { merchant = it })
                ClaimCategoryPicker(context.categories, category) { category = it }
                ClaimDate(date) { date = it }
            }
            Field("Notes", notes, { notes = it }, singleLine = false)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
internal fun SettlementDetails(
    record: Settlement,
    context: SettlementContext,
    busy: Boolean,
    error: String?,
    clearError: () -> Unit,
    onSubmit: (Settlement) -> Unit,
    search: suspend (String, TransactionType) -> List<LedgerChoice>,
    onPay: (Int, SettlementPayment, UUID?, () -> Unit) -> Unit,
    onSchedule: (Int, java.time.LocalDate?) -> Unit,
    onDelete: () -> Unit,
    onOpenTransaction: (String) -> Unit,
    onEditDetails: ((ClaimDetails, () -> Unit) -> Unit)? = null,
    evidence: (@Composable () -> Unit)? = null,
    onEditStructure: (() -> Unit)? = null,
    onRemovePayment: ((Int, Int, () -> Unit) -> Unit)? = null,
    linkedExpenseDate: LocalDate? = null,
    onDuplicate: (() -> Unit)? = null,
    onRepeat: (() -> Unit)? = null,
) {
    var index by rememberSaveable { mutableStateOf<Int?>(null) }
    var delete by rememberSaveable { mutableStateOf(false) }
    var scheduleIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var editDetails by rememberSaveable { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }
    var showShares by rememberSaveable { mutableStateOf(false) }
    var confirmShare by rememberSaveable { mutableStateOf(false) }
    var shareError by remember { mutableStateOf(false) }
    val androidContext = LocalContext.current
    val shareSplit: () -> Unit = {
        shareError = try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, record.asSplitShareText())
            }
            androidContext.startActivity(Intent.createChooser(intent, "Share bill split"))
            false
        } catch (_: ActivityNotFoundException) {
            true
        }
    }
    if (confirmShare) Dialog({ confirmShare = false }, DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame("Share bill amounts?", { confirmShare = false }, footer = {
            JvyButton({ confirmShare = false; shareSplit() }, Modifier.fillMaxWidth()) { Text("Share as text") }
        }) {
            Text("The shared text will include the amounts paid and owed.", style = JvyTypography.Supporting)
        }
    }
    var removeBalance by rememberSaveable { mutableIntStateOf(-1) }
    var removePayment by rememberSaveable { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(JvySpacing.PageGutter),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Group)) {
        Surface(shape = JvyShapes.Card, color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.fillMaxWidth().padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(record.status(), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    if (record.kind == SettlementKind.SHARED_BILL) {
                        IconButton({
                            if (context.hideAmounts) confirmShare = true else shareSplit()
                        }, enabled = !busy, modifier = Modifier.semantics { contentDescription = "Share split as text" }) {
                            JvyExportIcon()
                        }
                    }
                    Box {
                        IconButton({ manage = true }, enabled = !busy) {
                            Icon(JvyIcons.MoreVert, "Manage record")
                        }
                        DropdownMenu(manage, { manage = false }) {
                            val editIcon: @Composable () -> Unit = {
                                Icon(JvyIcons.EditPencil, null, modifier = Modifier.size(20.dp))
                            }
                            if (record.kind == SettlementKind.REIMBURSEMENT) {
                                if (onEditStructure != null) DropdownMenuItem(
                                    text = { Text("Edit claim") },
                                    onClick = { manage = false; onEditStructure() },
                                    leadingIcon = editIcon,
                                )
                            } else if (onEditDetails != null) {
                                DropdownMenuItem(
                                    text = { Text("Edit name and notes") },
                                    onClick = { manage = false; clearError(); editDetails = true },
                                    leadingIcon = editIcon,
                                )
                            }
                            if (record.kind == SettlementKind.SHARED_BILL && onEditStructure != null && record.canEditStructure()) {
                                DropdownMenuItem(
                                    text = { Text("Edit split") },
                                    onClick = { manage = false; onEditStructure() },
                                    leadingIcon = editIcon,
                                )
                            }
                            if (onDuplicate != null) DropdownMenuItem(
                                text = { Text("Duplicate claim") },
                                onClick = { manage = false; onDuplicate() },
                                leadingIcon = { Icon(JvyIcons.Copy, null, modifier = Modifier.size(20.dp)) },
                            )
                            if (onRepeat != null) DropdownMenuItem(
                                text = { Text("Repeat claim…") },
                                onClick = { manage = false; onRepeat() },
                                leadingIcon = { Icon(JvyIcons.Repeat, null, modifier = Modifier.size(20.dp)) },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(if (record.settled && record.kind == SettlementKind.REIMBURSEMENT)
                                            R.string.claim_delete_completed_action else R.string.claim_delete_record_action),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = { manage = false; delete = true },
                                leadingIcon = {
                                    Icon(JvyIcons.Trash, null, modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.error)
                                },
                            )
                        }
                    }
                }
                Text(if (record.kind == SettlementKind.REIMBURSEMENT) "Claim total" else "Bill total",
                    style = JvyTypography.Supporting)
                Text(money(record.total, record.currency, context.hideAmounts), style = JvyTypography.Amount)
                if (record.kind == SettlementKind.REIMBURSEMENT) {
                    Text("Paid by ${record.payer ?: record.selfName?.let { "$it (me)" } ?: "you"}")
                    record.reimbursementPayer?.let {
                        val recipient = record.balances.first().to ?: "you"
                        Text("Reimbursement from $it to $recipient", style = JvyTypography.Supporting)
                    }
                    val date = record.reimbursementExpenseDate(linkedExpenseDate)
                        ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                    val metadata = listOfNotNull(record.merchant, record.categoryId?.let(context.categories::get), date)
                    if (metadata.isNotEmpty()) Text(metadata.joinToString(" · "), style = JvyTypography.Supporting)
                }
                if (record.kind == SettlementKind.SHARED_BILL) {
                    val payers = record.effectiveSplitContributions().filter { it.amount > 0L }
                    if (payers.size == 1) Text(record.splitPayerLabel())
                    else Text("Paid toward the bill", style = JvyTypography.Label)
                    if (payers.size > 1) payers.forEach {
                        Text("${record.splitPersonLabel(it.person)} · ${money(it.amount, record.currency, context.hideAmounts)}",
                            style = JvyTypography.Supporting)
                    }
                    val yourShare = record.editableSplitShares().first { it.person == null }.amount
                    Text("Your share · ${money(yourShare, record.currency, context.hideAmounts)}",
                        style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (record.kind == SettlementKind.SHARED_BILL) {
            if (shareError) Text("No app is available to share this split.", style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.error)
            JvyTextButton({ showShares = !showShares }) { Text(if (showShares) "Hide shares" else "See everyone’s share") }
            if (showShares) {
                Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                    record.editableSplitShares().forEach { share ->
                        val label = share.person ?: record.selfName?.let { "$it (me)" } ?: "Me"
                        Text("$label · ${money(share.amount, record.currency, context.hideAmounts)}", style = JvyTypography.Supporting)
                    }
                }
            }
        }
        record.transactionId?.let { id ->
            JvyOutlinedButton({ onOpenTransaction(id) }) {
                Icon(JvyIcons.ArrowUpRight, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(JvySpacing.Related))
                Text("View linked expense")
            }
        }
        if (record.kind == SettlementKind.REIMBURSEMENT && !record.submitted && !record.settled) {
            JvyButton({ onSubmit(record) }, Modifier.fillMaxWidth(), enabled = !busy) {
                Icon(JvyIcons.Check, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(JvySpacing.Related))
                Text("Mark claim submitted")
            }
        }
        val displayBalances = record.balances.withIndex().sortedBy { it.value.from != null && it.value.to != null }
        val nextPayment = if (record.kind == SettlementKind.SHARED_BILL)
            displayBalances.firstOrNull { it.value.outstanding > 0L }?.index ?: -1
        else record.balances.indexOfFirst { it.outstanding > 0L }
        var previousPaymentHeading: String? = null
        displayBalances.forEach { (i, balance) ->
            val personal = balance.from == null || balance.to == null
            val paymentHeading = when {
                record.kind == SettlementKind.REIMBURSEMENT && balance.from == null -> "Pay someone back"
                record.kind == SettlementKind.REIMBURSEMENT -> "Reimbursement payments"
                personal -> "Your payments"
                else -> "Payments between others"
            }
            if (paymentHeading != previousPaymentHeading) {
                SettlementSectionTitle(paymentHeading)
                previousPaymentHeading = paymentHeading
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Text(balance.label(), style = MaterialTheme.typography.titleSmall)
                Text(if (balance.outstanding == 0L) "Settled"
                    else "${money(balance.outstanding, record.currency, context.hideAmounts)} remaining",
                    style = JvyTypography.AmountSmall)
                if (balance.payments.isNotEmpty()) Text("Payment history", style = MaterialTheme.typography.titleSmall)
                balance.payments.forEachIndexed { paymentIndex, payment ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(money(payment.amount, record.currency, context.hideAmounts), style = JvyTypography.AmountSmall)
                            Text(if (payment.transactionId == null) "Tracked outside accounts" else "Linked to an account transaction",
                                style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (onRemovePayment != null) IconButton(enabled = !busy, onClick = {
                            clearError()
                            removeBalance = i
                            removePayment = paymentIndex
                        }) { Icon(Icons.Outlined.Remove, "Remove payment ${paymentIndex + 1}", tint = MaterialTheme.colorScheme.error) }
                    }
                    if (payment.allocated) payment.transactionId?.let { id ->
                        JvyTextButton({ onOpenTransaction(id) }) {
                            Icon(JvyIcons.ArrowUpRight, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(JvySpacing.Tight))
                            Text("View bank deposit")
                        }
                    }
                }
                if (balance.outstanding > 0 && balance.from == null) {
                    if (scheduleIndex == i || balance.dueDate != null) {
                        JvyDateField("Payment date", balance.dueDate, { date ->
                            onSchedule(i, date)
                            scheduleIndex = null
                        }, optional = true, earliestDate = java.time.LocalDate.now(),
                            emptyLabel = "Choose payment date", clearLabel = "Remove payment date")
                    } else JvyTextButton({ scheduleIndex = i }, enabled = !busy) { Text("Schedule payment") }
                }
                if (balance.outstanding > 0L) {
                    val label = when {
                        balance.from == null -> "Record money sent"
                        record.kind == SettlementKind.REIMBURSEMENT -> "Record reimbursement received"
                        balance.to == null -> "Record money received"
                        else -> "Record payment"
                    }
                    val openPayment = { clearError(); index = i }
                    if (i == nextPayment && (record.kind == SettlementKind.SHARED_BILL || record.submitted)) {
                        JvyButton(openPayment, enabled = !busy) { Text(label) }
                    } else JvyOutlinedButton(openPayment, enabled = !busy) { Text(label) }
                }
            }
        }
        evidence?.invoke()
        val recordTags = context.tags.filter { it.id.toString() in record.tagIds }
        if (recordTags.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                    Icon(JvyIcons.Tag, null, modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary)
                    SettlementSectionTitle("Tags")
                }
                ClaimTagChips(recordTags)
            }
        }
        if (record.notes.isNotBlank()) {
            SettlementSectionTitle("Notes")
            Text(record.notes)
        }
        AccountImpactNotice(record.transactionId != null)
        if (index == null) error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    index?.let { i ->
        record.balances.getOrNull(i)?.let { balance ->
            PaymentDialog(record, balance, context.hideAmounts, context.accounts, busy, error, search,
                onClose = { if (!busy) { clearError(); index = null } },
                onSave = { payment, account -> onPay(i, payment, account) { index = null } },
            )
        }
    }
    if (editDetails && onEditDetails != null) {
        ClaimDetailsDialog(
            record = record,
            context = context,
            busy = busy,
            error = error,
            clearError = clearError,
            onDismiss = { editDetails = false },
            onSave = onEditDetails,
        )
    }
    val removing = record.balances.getOrNull(removeBalance)?.payments?.getOrNull(removePayment)
    if (removing != null && onRemovePayment != null) {
        val close = { if (!busy) { clearError(); removeBalance = -1; removePayment = -1 } }
        AlertDialog(onDismissRequest = close, title = { Text("Remove payment from history?") },
            text = {
                val restoredAmount = money(removing.amount, record.currency, context.hideAmounts)
                Text(error ?: if (removing.transactionId != null)
                    "$restoredAmount will be owed again. The bank transaction stays in your account and is counted as regular income or spending."
                else "$restoredAmount will be owed again. Your account balances stay the same.")
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    onRemovePayment(removeBalance, removePayment) { removeBalance = -1; removePayment = -1 }
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(close, enabled = !busy) { Text("Cancel") } },
        )
    }
    if (delete) {
        val completedClaim = record.settled && record.kind == SettlementKind.REIMBURSEMENT
        AlertDialog(onDismissRequest = { if (!busy) delete = false },
            title = { Text(stringResource(if (completedClaim) R.string.claim_delete_completed_title else R.string.claim_delete_record_title)) },
            text = { Text(stringResource(if (completedClaim) R.string.claim_delete_completed_text else R.string.claim_delete_record_text)) },
            confirmButton = { TextButton({ delete = false; onDelete() }, enabled = !busy) { Text("Delete") } },
            dismissButton = { TextButton({ delete = false }, enabled = !busy) { Text("Cancel") } })
    }
}

@Composable
private fun PaymentDialog(
    record: Settlement,
    balance: SettlementBalance,
    hide: Boolean,
    accounts: List<PaymentAccount>,
    busy: Boolean,
    error: String?,
    search: suspend (String, TransactionType) -> List<LedgerChoice>,
    onClose: () -> Unit,
    onSave: (SettlementPayment, UUID?) -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    var linked by rememberSaveable { mutableStateOf<String?>(null) }
    var linkedTotal by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var accountId by rememberSaveable { mutableStateOf<UUID?>(null) }
    var showAccounts by remember { mutableStateOf(false) }
    val matchingAccounts = accounts.filter { it.currency == record.currency }
    val amount = minor(input, record.currency)
    val type = when {
        balance.from == null -> TransactionType.EXPENSE
        balance.to == null -> TransactionType.INCOME
        else -> null
    }
    val canUsePart = type == TransactionType.INCOME && record.kind == SettlementKind.REIMBURSEMENT
    val maxPayment = minOf(balance.outstanding, linkedTotal ?: balance.outstanding)
    if (picking && type != null) {
        LedgerPicker(type, hide, { picking = false },
            search = { query, direction -> search(query, direction).filter {
                it.currency == record.currency && (canUsePart || it.amount <= balance.outstanding)
            } },
        ) { choice ->
            linked = choice.id
            accountId = null
            linkedTotal = choice.amount
            input = if (canUsePart && choice.amount > balance.outstanding) ""
                else decimal(choice.amount, choice.currency)
            picking = false
        }
    } else Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        val title = when (type) {
            TransactionType.INCOME -> if (canUsePart) "Record reimbursement received" else "Record money received"
            TransactionType.EXPENSE -> "Record money sent"
            else -> "Record payment"
        }
        JvyFormDialogFrame(title, onClose, closeEnabled = !busy, footer = {
            JvyButton({ amount?.let { onSave(SettlementPayment(it, linked), accountId) } }, Modifier.fillMaxWidth(),
                enabled = !busy && amount != null && amount in 1..maxPayment) {
                Text(if (busy) "Saving…" else "Save payment")
            }
        }) {
            Text(balance.label(), style = MaterialTheme.typography.titleSmall)
            Text("Amount remaining", style = JvyTypography.Supporting)
            Text(money(balance.outstanding, record.currency, hide), style = JvyTypography.Amount)
            if (linked == null) {
                JvyDecimalField("Amount paid · ${record.currency}", input, { input = it },
                    precision = settlementCurrencyScale(record.currency))
                JvyTextButton({ input = decimal(balance.outstanding, record.currency) }) { Text("Use full balance") }
            } else if (canUsePart) {
                Text("Deposit total: ${money(linkedTotal ?: 0, record.currency, hide)}")
                JvyDecimalField("Amount paid back for expenses · ${record.currency}", input, { input = it },
                    precision = settlementCurrencyScale(record.currency))
                Text("Jvy keeps the rest of this deposit as income.", style = JvyTypography.Supporting)
            } else Text("Linked amount: ${money(amount ?: 0, record.currency, hide)}")
            if (type != null) JvyOutlinedButton({ picking = true }) {
                Text(if (linked == null) "Link existing transaction" else "Choose another transaction")
            }
            if (type != null && matchingAccounts.isNotEmpty()) Box {
                JvyOutlinedButton({ showAccounts = true }) {
                    Text(matchingAccounts.firstOrNull { it.id == accountId }?.let { "Account: ${it.name}" }
                        ?: "Record in an account")
                }
                DropdownMenu(showAccounts, { showAccounts = false }) {
                    matchingAccounts.forEach { account ->
                        DropdownMenuItem({ Text(account.name) }, {
                            accountId = account.id
                            linked = null
                            linkedTotal = null
                            showAccounts = false
                        })
                    }
                }
            }
            if (linked != null || accountId != null) JvyTextButton({ linked = null; linkedTotal = null; accountId = null }) {
                Text("Track outside accounts instead")
            }
            Text(when {
                linked != null -> "This links the existing transaction to the payment."
                accountId != null -> "Jvy will add this payment to the selected account."
                else -> "This updates the balance here without creating an account transaction."
            }, style = MaterialTheme.typography.bodySmall)
            if (amount != null && amount > maxPayment) Text(
                if (maxPayment < balance.outstanding) "Enter no more than the deposit total."
                else "Enter no more than the remaining balance.",
                color = MaterialTheme.colorScheme.error)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun LedgerPicker(
    type: TransactionType,
    hide: Boolean,
    close: () -> Unit,
    search: suspend (String, TransactionType) -> List<LedgerChoice>,
    choose: (LedgerChoice) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<LedgerChoice>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(query, type, retry) {
        failed = false
        results = null
        delay(180)
        try {
            results = search(query, type)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            failed = true
        }
    }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame("Link a transaction", close) {
            Field("Search by title", query, { query = it })
            when {
                failed -> JvyOutlinedButton({ retry++ }) { Text("Retry search") }
                results == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                results.isNullOrEmpty() -> Text("No matching transactions.")
                else -> results.orEmpty().forEach { item ->
                    val date = item.date.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                    Column(Modifier.fillMaxWidth().clickable { choose(item) }.heightIn(min = JvySpacing.TouchTarget)
                        .padding(vertical = JvySpacing.Related)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall)
                        Text("${item.account} · $date", style = MaterialTheme.typography.bodySmall)
                        Text(money(item.amount, item.currency, hide), style = JvyTypography.AmountSmall)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun SettlementSectionTitle(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun AccountImpactNotice(linked: Boolean) {
    Surface(Modifier.fillMaxWidth(), shape = JvyShapes.Control, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (linked) "Linked to an existing expense" else "Tracked separately", style = MaterialTheme.typography.titleSmall)
            Text(if (linked) "The expense already exists in your account. This record adds no second expense."
                else "Tracking this leaves your account balances as they are. A balance changes when you record a payment in an account.",
                style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ClaimAttachmentCount(count: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Tight),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(pluralStringResource(R.plurals.claim_attachment_count, count, count), style = JvyTypography.Label,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun Settlement.historyDate(): String = java.time.Instant.ofEpochMilli(createdAt)
    .atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

@Composable
private fun PersonField(label: String, value: String, people: List<String>, error: String? = null, change: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val matches = if (!focused || value.isBlank()) emptyList() else people.filter {
        it.startsWith(value.trim(), ignoreCase = true) && !it.equals(value.trim(), ignoreCase = true)
    }.take(3)
    Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
        Field(label, value, change, modifier = Modifier.onFocusChanged { focused = it.hasFocus })
        error?.let { Text(it, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error) }
        matches.forEach { name ->
            JvyOutlinedButton({ change(name); focus.clearFocus() }, Modifier.fillMaxWidth()) { Text(name) }
        }
    }
}

@Composable
private fun SplitAmountField(label: String, value: String, precision: Int, change: (String) -> Unit, calculator: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related), verticalAlignment = Alignment.CenterVertically) {
        JvyDecimalField(label, value, change, modifier = Modifier.weight(1f), precision = precision)
        IconButton(calculator) {
            Icon(painterResource(HelpStrings.drawable.ic_custom_calculator_m), "Calculator for $label",
                tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun Field(label: String, value: String, change: (String) -> Unit, singleLine: Boolean = true, modifier: Modifier = Modifier) {
    OutlinedTextField(value, change, modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = singleLine, shape = JvyShapes.Control,
        keyboardOptions = KeyboardOptions(imeAction = if (singleLine) ImeAction.Next else ImeAction.Default))
}

@Composable
private fun ChoiceRow(text: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = JvySpacing.TouchTarget)
        .toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Switch(checked, onCheckedChange = null)
        Text(text, Modifier.padding(start = JvySpacing.Related).weight(1f))
    }
}

private fun SettlementKind.label() = if (this == SettlementKind.SHARED_BILL) "Shared bill" else "Reimbursement"

private fun Settlement.status() = statusLabel()

private fun SettlementBalance.label() = when {
    from == null -> "You owe $to"
    to == null -> "$from owes you"
    else -> "$from pays $to"
}

private fun decimal(amount: Long, currency: String) =
    BigDecimal.valueOf(amount, settlementCurrencyScale(currency)).toPlainString()

internal fun money(amount: Long, currency: String, hide: Boolean) =
    if (hide) "•••• $currency" else formatDecimalMoney(BigDecimal.valueOf(amount, settlementCurrencyScale(currency)), currency,
        maxOf(2, settlementCurrencyScale(currency)))

internal fun minor(value: String, currency: String): Long? = runCatching {
    settlementMinorUnits(value.toBigDecimal(), currency)
}.getOrNull()
