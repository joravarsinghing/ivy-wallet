package com.ivy.main.settlements

import com.ivy.ui.R as HelpStrings
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.ivy.main.R
import java.time.LocalDate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.base.model.TransactionType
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
    var selectedId by rememberSaveable { mutableStateOf(route.recordId?.toString()) }
    var tag by rememberSaveable { mutableStateOf(route.tagId?.toString()) }
    var showSettled by rememberSaveable { mutableStateOf(false) }
    val linkPurchase = route.purchaseId != null
    val sourceRecord = route.purchaseId?.toString()?.let { id ->
        records?.firstOrNull { id in it.transactionLinks }
    }
    val selected = records?.firstOrNull { it.id == selectedId } ?: sourceRecord.takeIf { create == null }
    val currentRecord = selected != null && (selected.id == route.recordId?.toString() || selected.id == sourceRecord?.id)
    val snackbarHost = remember { SnackbarHostState() }
    LaunchedEffect(vm.notice) {
        vm.notice?.let { snackbarHost.showSnackbar(it) }
    }
    val back: () -> Unit = {
        vm.clearError()
        when {
            editingStructure -> editingStructure = false
            create != null -> create = null
            selectedId != null && !currentRecord && route.recordId == null -> selectedId = null
            else -> nav.back()
        }
    }
    BackHandler(editingStructure || create != null || (selectedId != null && !currentRecord) || vm.busy && context != null) {
        if (!vm.busy) back()
    }
    LaunchedEffect(route) { vm.load(route.purchaseId) }

    val workspace = route.workspace
    val original = selected?.takeIf { editingStructure && it.canEditStructure() }
    val kind = original?.kind ?: create?.let(SettlementKind::valueOf)
    JvySubsectionScaffold(
        title = when {
            original != null -> if (kind == SettlementKind.SHARED_BILL) "Edit split" else "Edit reimbursement"
            kind != null -> if (kind == SettlementKind.SHARED_BILL) "Split a bill" else "New claim"
            selected != null -> selected.title
            context?.deposit != null -> "Break down deposit"
            workspace != null -> workspace.title
            else -> "Shared costs"
        },
        subtitle = if (selected != null) selected.kind.label() else null,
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
                    vm.busy, vm.error) { record -> vm.saveDeposit(record) { selectedId = record.id } }
            }
            kind != null -> SettlementForm(
                kind = kind,
                context = context.copy(purchase = context.purchase.takeIf { original == null && linkPurchase },
                    purchaseTags = (if (linkPurchase) context.purchaseTags else emptySet()) + listOfNotNull(tag)),
                people = records.orEmpty().flatMap { record ->
                    listOfNotNull(record.payer) + record.balances.flatMap { listOfNotNull(it.from, it.to) }
                }.distinctBy { it.lowercase() }.take(12),
                busy = vm.busy,
                error = vm.error,
                search = vm::search,
                editing = original,
                savedPayers = records.orEmpty().mapNotNull { it.reimbursementPayer }
                    .distinctBy { it.lowercase() }.sortedBy { it.lowercase() },
                onSave = { record ->
                    if (original != null) vm.editStructure(original, record) { editingStructure = false }
                    else vm.save(record) {
                        selectedId = record.id
                        create = null
                    }
                },
            )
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
                    onEditStructure = { vm.clearError(); editingStructure = true },
                    onRemovePayment = { balance, payment, done -> vm.removePayment(selected, balance, payment, done) },
                    onOpenTransaction = { id ->
                        val type = if (id == selected.transactionId) TransactionType.EXPENSE else TransactionType.INCOME
                        nav.navigateTo(EditTransactionScreen(UUID.fromString(id), type))
                    },
                    linkedExpenseDate = selected.transactionId?.let(linkedExpenseDates::get),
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
                        countReceipts = vm::countReceipts,
                    )
                }
            }
        }
        SnackbarHost(snackbarHost, Modifier.align(Alignment.BottomCenter).padding(bottom =
            if (kind == null && selected == null) LocalJvyBottomOverlay.current + JvyFloatingAddClearance else 0.dp))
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
    var groupByPayer by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val workspaceRecords = remember(records, kind, linkedExpenseDates) {
        val entries = records.filter { it.kind == kind }
        if (claim) entries.byReimbursementExpenseDate(linkedExpenseDates) else entries
    }
    val filterCount = listOf(tag != null, claim && payerFilter != null, claim && categoryFilter != null).count { it }
    val filtersActive = filterCount > 0 || claim && groupByPayer
    val matching = workspaceRecords.filter { record ->
        (tag == null || tag in record.tagIds) &&
            (!claim || payerFilter == null || record.reimbursementPayer.equals(payerFilter, ignoreCase = true)) &&
            (!claim || categoryFilter == null || record.categoryId == categoryFilter) &&
            (query.isBlank() || record.title.contains(query.trim(), ignoreCase = true) ||
                record.merchant?.contains(query.trim(), ignoreCase = true) == true ||
                record.editableSearchNames().any { it.contains(query.trim(), ignoreCase = true) })
    }
    val filtered = matching.filter { it.settled == showSettled }
    val groups = if (groupByPayer && claim) {
        filtered.groupBy { it.reimbursementPayer?.lowercase() }.values.map { it.first().reimbursementPayer to it }
            .sortedBy { it.first?.lowercase() }
    } else listOf(null to filtered)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = JvySpacing.PageGutter, end = JvySpacing.PageGutter,
                top = JvySpacing.PageGutter, bottom = JvySpacing.Section + LocalJvyBottomOverlay.current + JvyFloatingAddClearance),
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
                                })
                            }
                        }
                    }
                    if (fromPurchase) Text("Track ${context.purchase?.title.orEmpty()}.", style = JvyTypography.Supporting)

                }
            }
            if (!claim && !fromPurchase && workspaceRecords.isNotEmpty()) {
                item { SplitSummaryCard(workspaceRecords, context.hideAmounts) }
            }
            if (workspaceRecords.isNotEmpty() || query.isNotBlank() || filtersActive) {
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
                                        outlined = true,
                                        activeCount = filterCount,
                                    )
                                    exportButton?.invoke()
                                }
                            }
                            val activeLabel = if (claim) "In progress" else "Open"
                            val settledLabel = if (claim) "Completed" else "Settled"
                            BoxWithConstraints {
                                if (maxWidth < 288.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f) {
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
                        if (claim && onExport != null) {
                            ClaimExportActions(matching.map { it.id }, filtered.map { it.id }, onExport) { button ->
                                controls(button)
                            }
                        } else {
                            controls(null)
                        }
                        if (showFilters) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                                if (claim) {
                                    val payers = workspaceRecords.mapNotNull { it.reimbursementPayer }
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
                            if (claim) ChoiceRow("Group by payer", groupByPayer) { groupByPayer = it }
                            if (filtersActive) JvyTextButton({
                                selectTag(null)
                                payerFilter = null
                                categoryFilter = null
                                groupByPayer = false
                            }) { Text("Clear filters") }
                        }
                        if (claim) exportError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            if (filtered.isEmpty()) item {
                Text(when {
                    query.isNotBlank() || filtersActive -> "No matching records."
                    workspaceRecords.isEmpty() && claim -> "No reimbursements yet. Add a claim to track what someone will pay back."
                    workspaceRecords.isEmpty() -> "No bill splits yet. Add a bill to track everyone’s share."
                    claim && showSettled -> "No completed claims yet."
                    claim -> "No claims in progress. Add a claim when someone agrees to pay you back."
                    showSettled -> "No settled bill splits yet."
                    else -> "No open bill splits. Add a bill to track each person’s share."
                }, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            groups.forEach { (payer, entries) ->
                if (payer != null) item {
                    Text(payer, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                }
                items(entries, key = { it.id }, contentType = { it.kind }) { record ->
                    val attachmentCount = if (claim && countReceipts != null) {
                        produceState<Int?>(null, record.id, claimInfoRevision) {
                            value = countReceipts(record.id)
                        }.value
                    } else null
                    SettlementHistoryCard(
                        record = record,
                        context = context,
                        linkedExpenseDate = record.transactionId?.let(linkedExpenseDates::get),
                        attachmentCount = attachmentCount,
                        onOpen = { onSelect(record.id) },
                    )
                }
            }
        }
        JvyFloatingAdd(if (claim) "Claim" else "Split", if (claim) "New claim" else "Split a bill", { onCreate(kind) },
            Modifier.align(Alignment.BottomEnd).padding(bottom = LocalJvyBottomOverlay.current))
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettlementHistoryCard(
    record: Settlement,
    context: SettlementContext,
    linkedExpenseDate: LocalDate?,
    attachmentCount: Int?,
    onOpen: () -> Unit,
) {
    val claim = record.kind == SettlementKind.REIMBURSEMENT
    val personalBalances = record.balances.filter { it.from == null || it.to == null }
    val outgoing = personalBalances.filter { it.from == null }.sumOf { it.outstanding }
    val incoming = personalBalances.filter { it.to == null }.sumOf { it.outstanding }
    val category = record.categoryId?.let(context.categories::get)
    val subtitle = if (claim) listOfNotNull(record.reimbursementPayer, category).joinToString(" · ")
    else "${record.splitPayerLabel()} · ${record.historyDate()}"
    OutlinedCard(onClick = onOpen, modifier = Modifier.fillMaxWidth(), shape = JvyShapes.Card) {
        Column(Modifier.padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Icon(if (claim) Icons.Outlined.ReceiptLong else Icons.Outlined.Group, null,
                    tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(record.title, style = MaterialTheme.typography.titleMedium)
                    if (subtitle.isNotBlank()) Text(subtitle, style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (claim) {
                val expenseDate = record.reimbursementExpenseDate(linkedExpenseDate)
                val date = expenseDate?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                    ?: stringResource(R.string.claim_created_date, record.historyDate())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Group),
                    verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
                    Text("${record.status()} · $date",
                        style = JvyTypography.Label, color = MaterialTheme.colorScheme.primary)
                    attachmentCount?.let { ClaimAttachmentCount(it) }
                }
            } else {
                Text(record.status(), style = JvyTypography.Label, color = MaterialTheme.colorScheme.primary)
            }
            if (incoming > 0) SettlementAmount(if (claim) "Expected back" else "You’re owed", incoming, record, context)
            if (claim && incoming == 0L && record.balances.any { it.from != null && it.to != null && it.outstanding > 0L }) {
                Text("Reimbursement goes to the person who paid", style = JvyTypography.Supporting)
            }
            if (outgoing > 0) SettlementAmount("You owe", outgoing, record, context)
            if (incoming == 0L && outgoing == 0L) SettlementAmount(
                if (claim) "Claim total" else "Bill total", record.total, record, context,
            )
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
    onSave: (Settlement) -> Unit,
) {
    val purchase = context.purchase
    var linkedId by rememberSaveable { mutableStateOf(purchase?.id) }
    var linkedAmount by rememberSaveable { mutableStateOf(purchase?.amount) }
    val claim = kind == SettlementKind.REIMBURSEMENT
    val existingShares = editing?.takeUnless { claim }?.editableSplitShares()
    var title by rememberSaveable { mutableStateOf(editing?.title ?: purchase?.title.orEmpty()) }
    var categoryId by rememberSaveable { mutableStateOf(editing?.categoryId ?: purchase?.categoryId) }
    var merchant by rememberSaveable { mutableStateOf(editing?.merchant.orEmpty()) }
    var expenseDate by rememberSaveable { mutableStateOf(editing?.expenseDate ?: purchase?.date?.atZone(ZoneId.systemDefault())?.toLocalDate()?.toString()) }
    var currency by rememberSaveable { mutableStateOf(editing?.currency ?: purchase?.currency ?: context.currency) }
    var amount by rememberSaveable { mutableStateOf(
        editing?.let { decimal(it.total, it.currency) } ?: purchase?.let { decimal(it.amount, it.currency) }.orEmpty()
    ) }
    var payer by rememberSaveable { mutableStateOf(editing?.payer.orEmpty()) }
    var paidByMe by rememberSaveable { mutableStateOf(editing?.payer == null) }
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
    var company by rememberSaveable { mutableStateOf(if (claim) editing?.balances?.firstOrNull()?.from.orEmpty() else "") }
    var direct by rememberSaveable { mutableStateOf(claim && editing?.payer != null && editing.balances.size == 1) }
    var notes by rememberSaveable { mutableStateOf(editing?.notes.orEmpty()) }
    var tags by rememberSaveable { mutableStateOf(ArrayList(editing?.tagIds ?: context.purchaseTags)) }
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
                if (linkedId == null && editing == null && !showContributions) {
                    JvyOutlinedButton({ pick = true }) { Text("Link existing expense") }
                }
                Field(if (claim) "What’s the claim for?" else "Bill name", title, { title = it })
                when {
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
                if (linkedId == null) Field("Currency code", currency, { currency = it.uppercase().take(3) })
                if (claim) {
                    Field("Merchant (optional)", merchant, { merchant = it })
                    ClaimCategoryPicker(context.categories, categoryId) { categoryId = it }
                    ClaimDate(expenseDate) { expenseDate = it }
                    SettlementSectionTitle("Who pays and who gets paid back")
                    PersonField("Company or person reimbursing this", company, savedPayers) { company = it }
                    if (savedPayers.isNotEmpty()) ClaimFilterMenu("Choose a saved payer", "Enter a new payer",
                        savedPayers.map { it to it }) { company = it.orEmpty() }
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
                        Text("Tags", style = MaterialTheme.typography.titleMedium)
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
                AccountImpactNotice(linkedId != null)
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
                            if (claim) ClaimDetails(title, notes, categoryId, merchant, expenseDate).applyTo(it) else it
                        }
                }
                result.fold(onSave) { validation = it.message ?: "Check the amounts and try again." }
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
                            Icon(Icons.Outlined.MoreVert, "Manage record")
                        }
                        DropdownMenu(manage, { manage = false }) {
                            if (onEditDetails != null) DropdownMenuItem({ Text(if (record.kind == SettlementKind.REIMBURSEMENT) "Edit claim details" else "Edit name and notes") }, {
                                manage = false; clearError(); editDetails = true
                            })
                            if (onEditStructure != null && record.canEditStructure()) DropdownMenuItem(
                                { Text(if (record.kind == SettlementKind.SHARED_BILL) "Edit split" else "Edit claim") },
                                { manage = false; onEditStructure() },
                            )
                            DropdownMenuItem({ Text("Delete record", color = MaterialTheme.colorScheme.error) }, {
                                manage = false; delete = true
                            })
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
            JvyOutlinedButton({ onOpenTransaction(id) }) { Text("View linked expense") }
        }
        if (record.kind == SettlementKind.REIMBURSEMENT && !record.submitted && !record.settled) {
            JvyButton({ onSubmit(record) }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Mark claim submitted") }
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
                        JvyTextButton({ onOpenTransaction(id) }) { Text("View bank deposit") }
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
        val labels = context.tags.filter { it.id.toString() in record.tagIds }.joinToString { it.name }
        if (labels.isNotBlank()) Text("Tags: $labels", style = MaterialTheme.typography.bodyMedium)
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
        var title by rememberSaveable(record.id) { mutableStateOf(record.title) }
        var notes by rememberSaveable(record.id) { mutableStateOf(record.notes) }
        var category by rememberSaveable(record.id) { mutableStateOf(record.categoryId) }
        var merchant by rememberSaveable(record.id) { mutableStateOf(record.merchant.orEmpty()) }
        var date by rememberSaveable(record.id) { mutableStateOf(record.expenseDate) }
        val close = { if (!busy) { clearError(); editDetails = false } }
        Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
            JvyFormDialogFrame("Edit record details", close, closeEnabled = !busy, footer = {
                JvyButton({ onEditDetails(ClaimDetails(title, notes, category, merchant, date)) { editDetails = false } },
                    Modifier.fillMaxWidth(), enabled = title.isNotBlank() && !busy) { Text("Save") }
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
    if (delete) AlertDialog(onDismissRequest = { if (!busy) delete = false },
        title = { Text("Delete this record?") },
        text = { Text("This removes the record, its payment history, and any receipt attachments stored with it. Linked transactions stay in your accounts and return to the regular income and spending totals.") },
        confirmButton = { TextButton({ delete = false; onDelete() }, enabled = !busy) { Text("Delete") } },
        dismissButton = { TextButton({ delete = false }, enabled = !busy) { Text("Cancel") } })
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

private val Settlement.reimbursementPayer: String?
    get() = balances.firstOrNull()?.from.takeIf { kind == SettlementKind.REIMBURSEMENT }

internal fun Settlement.reimbursementExpenseDate(linkedExpenseDate: LocalDate?): LocalDate? =
    expenseDate?.let(LocalDate::parse) ?: linkedExpenseDate

internal fun List<Settlement>.byReimbursementExpenseDate(
    linkedExpenseDates: Map<String, LocalDate>,
    zone: ZoneId = ZoneId.systemDefault(),
): List<Settlement> = map { record ->
    val linkedExpenseDate = record.transactionId?.let(linkedExpenseDates::get)
    val date = record.reimbursementExpenseDate(linkedExpenseDate)
        ?: java.time.Instant.ofEpochMilli(record.createdAt).atZone(zone).toLocalDate()
    record to date
}.sortedWith(compareByDescending<Pair<Settlement, LocalDate>> { it.second }
    .thenByDescending { it.first.createdAt })
    .map { it.first }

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

private fun Settlement.editableSearchNames(): List<String> =
    listOfNotNull(selfName, payer) + balances.flatMap { listOfNotNull(it.from, it.to) } + splitShares.mapNotNull { it.person }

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

private fun Settlement.status() = when {
    settled -> "Settled"
    kind == SettlementKind.SHARED_BILL -> "Open"
    balances.first().outstanding == 0L -> "Reimbursed"
    submitted -> "Submitted"
    else -> "To submit"
}

private fun SettlementBalance.label() = when {
    from == null -> "You owe $to"
    to == null -> "$from owes you"
    else -> "$from pays $to"
}

private fun decimal(amount: Long, currency: String) =
    BigDecimal.valueOf(amount, settlementCurrencyScale(currency)).toPlainString()

private fun money(amount: Long, currency: String, hide: Boolean) =
    if (hide) "•••• $currency" else formatDecimalMoney(BigDecimal.valueOf(amount, settlementCurrencyScale(currency)), currency,
        maxOf(2, settlementCurrencyScale(currency)))

internal fun minor(value: String, currency: String): Long? = runCatching {
    settlementMinorUnits(value.toBigDecimal(), currency)
}.getOrNull()
