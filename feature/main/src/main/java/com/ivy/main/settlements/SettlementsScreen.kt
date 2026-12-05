package com.ivy.main.settlements

import com.ivy.ui.R as HelpStrings
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.ivy.navigation.navigation
import com.ivy.navigation.screenScopedViewModel
import com.ivy.ui.money.JvyDecimalField
import com.ivy.ui.money.formatDecimalMoney
import com.ivy.ui.time.JvyDateField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

@Composable
fun SettlementsScreen(route: SettlementsScreen) {
    val vm: SettlementsViewModel = screenScopedViewModel()
    val nav = navigation()
    val records by vm.records.collectAsState()
    val context = vm.context
    var create by rememberSaveable { mutableStateOf<String?>(null) }
    var editingStructure by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf(route.recordId?.toString()) }
    var tag by rememberSaveable { mutableStateOf(route.tagId?.toString()) }
    var showSettled by rememberSaveable { mutableStateOf(false) }
    var linkPurchase by rememberSaveable { mutableStateOf(route.purchaseId != null) }
    val selected = records?.firstOrNull { it.id == selectedId }
    val currentRecord = selected != null && selectedId == route.recordId?.toString()
    val back: () -> Unit = {
        vm.clearError()
        when {
            editingStructure -> editingStructure = false
            create != null -> create = null
            selectedId != null && route.recordId == null -> selectedId = null
            else -> nav.back()
        }
    }
    BackHandler(editingStructure || create != null || (selectedId != null && !currentRecord) || vm.busy && context != null) {
        if (!vm.busy) back()
    }
    LaunchedEffect(route) { vm.load(route.purchaseId) }

    val original = selected?.takeIf { editingStructure && it.canEditStructure() }
    val kind = original?.kind ?: create?.let(SettlementKind::valueOf)
    JvySubsectionScaffold(
        title = when {
            original != null -> if (kind == SettlementKind.SHARED_BILL) "Edit split" else "Edit reimbursement"
            kind != null -> if (kind == SettlementKind.SHARED_BILL) "Add shared bill" else "Add reimbursement"
            selected != null -> selected.title
            context?.deposit != null -> "Break down deposit"
            else -> "Shared costs"
        },
        subtitle = if (selected != null) selected.kind.label() else null,
        onBack = back,
        backEnabled = !vm.busy || context == null,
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
            context.deposit != null && selected == null -> {
                val deposit = context.deposit
                val existing = records.orEmpty().firstOrNull { deposit.id in it.transactionLinks }
                if (existing == null) DepositBreakdownForm(deposit, context.purchaseTags, context.hideAmounts,
                    vm.busy, vm.error) { record -> vm.saveDeposit(record) { selectedId = record.id } }
                else JvyOutlinedButton({ selectedId = existing.id }, Modifier.padding(JvySpacing.PageGutter)) {
                    Text("View existing breakdown")
                }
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
                        linkPurchase = false
                    }
                },
            )
            selected != null -> SettlementDetails(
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
            )
            else -> {
                val all = records.orEmpty()
                val existing = all.firstOrNull { it.transactionId == context.purchase?.id && it.transactionId != null }
                SettlementList(
                    records = all,
                    context = context,
                    showSettled = showSettled,
                    setShowSettled = { showSettled = it },
                    tag = tag,
                    selectTag = { tag = it },
                    existing = existing.takeIf { linkPurchase },
                    fromPurchase = linkPurchase && context.purchase != null,
                    onCreate = { create = it.name },
                    onSelect = { selectedId = it },
                    onExport = vm::exportClaims,
                    exportError = vm.error,
                )
            }
        }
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
    existing: Settlement?,
    fromPurchase: Boolean,
    onCreate: (SettlementKind) -> Unit,
    onSelect: (String) -> Unit,
    onExport: ((List<String>, ClaimExportFormat, android.net.Uri) -> Unit)? = null,
    exportError: String? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var kindFilter by rememberSaveable { mutableStateOf<SettlementKind?>(null) }
    var payerFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var groupByPayer by rememberSaveable { mutableStateOf(false) }
    val reimbursements = records.filter { it.kind == SettlementKind.REIMBURSEMENT }
    val matching = records.filter { record ->
        (tag == null || tag in record.tagIds) &&
            (kindFilter == null || kindFilter == record.kind) &&
            (payerFilter == null || record.reimbursementPayer.equals(payerFilter, ignoreCase = true)) &&
            (categoryFilter == null || record.categoryId == categoryFilter) &&
            (query.isBlank() || record.title.contains(query.trim(), ignoreCase = true) ||
                record.merchant?.contains(query.trim(), ignoreCase = true) == true ||
                record.editableSearchNames().any { it.contains(query.trim(), ignoreCase = true) })
    }
    val filtered = matching.filter { it.settled == showSettled }
    val groups = if (groupByPayer && kindFilter == SettlementKind.REIMBURSEMENT) {
        filtered.groupBy { it.reimbursementPayer?.lowercase() }.values.map { it.first().reimbursementPayer to it }
            .sortedBy { it.first?.lowercase() }
    } else listOf(null to filtered)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(JvySpacing.PageGutter),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Group),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                if (fromPurchase) Text("Track ${context.purchase?.title.orEmpty()}.", style = JvyTypography.Supporting)
                if (existing == null) {
                    JvyButton({ onCreate(SettlementKind.SHARED_BILL) }, Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Split a bill")
                    }
                    JvyOutlinedButton({ onCreate(SettlementKind.REIMBURSEMENT) }, Modifier.fillMaxWidth()) {
                        Text("Track a reimbursement")
                    }
                } else JvyButton({ onSelect(existing.id) }, Modifier.fillMaxWidth()) { Text("View linked record") }
            }
        }
        if (records.isNotEmpty()) {
            item {
                Column {
                    TabRow(selectedTabIndex = if (showSettled) 1 else 0) {
                        Tab(!showSettled, { setShowSettled(false) }, text = { Text("Open") })
                        Tab(showSettled, { setShowSettled(true) }, text = { Text("Settled") })
                    }
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = JvySpacing.Related),
                        label = { Text("Search history") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        singleLine = true, shape = JvyShapes.Control)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                        FilterChip(kindFilter == null, { kindFilter = null; payerFilter = null; categoryFilter = null }, { Text("All types") })
                        FilterChip(kindFilter == SettlementKind.SHARED_BILL, { kindFilter = SettlementKind.SHARED_BILL; payerFilter = null; categoryFilter = null }, { Text("Splits") })
                        FilterChip(kindFilter == SettlementKind.REIMBURSEMENT, { kindFilter = SettlementKind.REIMBURSEMENT }, { Text("Reimbursements") })
                    }
                    if (kindFilter == SettlementKind.REIMBURSEMENT) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                            val payers = reimbursements.mapNotNull { it.reimbursementPayer }
                                .distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
                            ClaimFilterMenu(payerFilter ?: "All payers", "All payers",
                                payers.map { it to it }, { payerFilter = it })
                            ClaimFilterMenu(categoryFilter?.let { context.categories[it] } ?: "All categories",
                                "All categories", context.categories.toList(), { categoryFilter = it })
                        }
                        ChoiceRow("Group by payer", groupByPayer) { groupByPayer = it }
                        if (onExport != null) ClaimExportActions(matching.map { it.id }, onExport)
                        exportError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                    if (context.tags.any { item -> records.any { item.id.toString() in it.tagIds } }) {
                        var open by remember { mutableStateOf(false) }
                        Box {
                            JvyOutlinedButton({ open = true }, Modifier.padding(top = JvySpacing.Related)) {
                                Text(context.tags.firstOrNull { it.id.toString() == tag }?.let { "Tag: ${it.name}" } ?: "All tags")
                            }
                            DropdownMenu(open, { open = false }) {
                                DropdownMenuItem({ Text("All tags") }, { selectTag(null); open = false })
                                context.tags.forEach { item ->
                                    DropdownMenuItem({ Text(item.name) }, { selectTag(item.id.toString()); open = false })
                                }
                            }
                        }
                    }
                }
            }
        }
        if (filtered.isEmpty()) item {
            Text(when {
                records.isEmpty() -> "Shared bills and reimbursement claims will appear here."
                query.isNotBlank() || kindFilter != null || tag != null || payerFilter != null || categoryFilter != null -> "No matching records."
                showSettled -> "No settled records to show."
                else -> "No open records to show."
            }, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        groups.forEach { (payer, entries) ->
            if (payer != null) item {
                Text(payer, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            }
            items(entries, key = { it.id }) { record ->
                OutlinedCard(onClick = { onSelect(record.id) }, modifier = Modifier.fillMaxWidth(), shape = JvyShapes.Card) {
                    Column(Modifier.padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(record.title, style = MaterialTheme.typography.titleMedium)
                        Text("${record.kind.label()} · ${record.status()} · ${record.historyDate()}", style = JvyTypography.Supporting,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (record.kind == SettlementKind.REIMBURSEMENT) {
                            val category = record.categoryId?.let(context.categories::get)
                            val summary = listOfNotNull(record.reimbursementPayer, category).joinToString(" · ")
                            if (summary.isNotBlank()) Text(summary, style = JvyTypography.Supporting)
                        }
                        val outstanding = record.balances.firstOrNull { it.outstanding > 0 && (it.from == null || it.to == null) }
                            ?: record.balances.firstOrNull { it.outstanding > 0 }
                        if (outstanding != null) Text(
                            "${outstanding.label()} · ${money(outstanding.outstanding, record.currency, context.hideAmounts)}",
                            style = JvyTypography.AmountSmall,
                        )
                    }
                }
            }
        }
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
    var company by rememberSaveable { mutableStateOf(if (claim) editing?.balances?.firstOrNull()?.from.orEmpty() else "") }
    var direct by rememberSaveable { mutableStateOf(claim && editing?.payer != null && editing.balances.size == 1) }
    var notes by rememberSaveable { mutableStateOf(editing?.notes.orEmpty()) }
    var tags by rememberSaveable { mutableStateOf(ArrayList(editing?.tagIds ?: context.purchaseTags)) }
    var pick by rememberSaveable { mutableStateOf(false) }
    var showMore by rememberSaveable { mutableStateOf(notes.isNotBlank()) }
    var validation by rememberSaveable { mutableStateOf<String?>(null) }
    val precision = runCatching { settlementCurrencyScale(currency) }.getOrNull()

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(JvySpacing.PageGutter),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Group)) {
            AccountImpactNotice(linkedId != null)
            if (linkedId == null && editing == null) {
                JvyOutlinedButton({ pick = true }) { Text("Link existing expense") }
                com.ivy.design.system.JvyHelpNote(HelpStrings.string.help_unlinked_bill)
            }
            Field(if (claim) "What’s the claim for?" else "Bill name", title, { title = it })
            if (linkedId == null) Field("Currency code", currency, { currency = it.uppercase().take(3) })
            if (claim || linkedAmount == null) {
                JvyDecimalField(if (claim) "Claim amount · $currency" else "Bill total · $currency",
                    amount, { amount = it }, precision = precision ?: 2)
            } else Text("Bill total: ${money(checkNotNull(linkedAmount), currency, context.hideAmounts)}",
                style = JvyTypography.Amount)
            if (linkedId != null) JvyTextButton({ linkedId = null; linkedAmount = null }) { Text("Unlink expense") }
            if (claim) {
                if (linkedId == null) {
                    ChoiceRow("I paid", paidByMe) { paidByMe = it }
                    if (!paidByMe) PersonField("Who paid?", payer, people) { payer = it }
                }
                PersonField("Who will pay it back?", company, savedPayers) { company = it }
                if (savedPayers.isNotEmpty()) ClaimFilterMenu("Choose a saved payer", "Enter a new payer",
                    savedPayers.map { it to it }) { company = it.orEmpty() }
                Field("Vendor (optional)", merchant, { merchant = it })
                ClaimCategoryPicker(context.categories, categoryId) { categoryId = it }
                ClaimDate(expenseDate) { expenseDate = it }
                if (!paidByMe && payer.isNotBlank() && linkedId == null) {
                    ChoiceRow("They’ll pay ${payer.trim()} directly", direct) { direct = it }
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("People in this split", Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium)
                    IconButton(enabled = participants.size < 21, onClick = {
                        participants = ArrayList(participants).apply { add("") }
                        shares = ArrayList(shares).apply { add("") }
                    }) { Icon(Icons.Outlined.Add, "Add person", tint = JvyFinanceColors.asset()) }
                }
                Text("Mark yourself as Me. Your name is optional.", style = JvyTypography.Supporting)
                participants.forEachIndexed { index, name ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                PersonField(if (index == me) "Your name" else "Person’s name", name, people) {
                                    participants = ArrayList(participants).apply { set(index, it) }
                                }
                            }
                            FilterChip(index == me, { me = index }, { Text("Me") },
                                Modifier.padding(start = 4.dp).heightIn(min = JvySpacing.TouchTarget)
                                    .semantics { contentDescription = "Mark ${name.ifBlank { "person ${index + 1}" }} as me" })
                            IconButton(
                                enabled = index != me && participants.size > 2,
                                onClick = {
                                    participants = ArrayList(participants).apply { removeAt(index) }
                                    shares = ArrayList(shares).apply { removeAt(index) }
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
                        if (exact) JvyDecimalField("Share · $currency", shares[index], { value ->
                            shares = ArrayList(shares).apply { set(index, value) }
                        }, precision = precision ?: 2)
                    }
                }
                if (linkedId == null) {
                    Text("Who paid?", style = MaterialTheme.typography.titleSmall)
                    fun payerLabel(index: Int): String = participants[index].trim().let { name ->
                        when {
                            index == me && name.isBlank() -> "Me"
                            index == me -> "$name (me)"
                            else -> name.ifBlank { "Person ${index + 1}" }
                        }
                    }
                    Box {
                        JvyOutlinedButton({ choosingPayer = true }, Modifier.fillMaxWidth()) {
                            Text(if (payerIndex in participants.indices) payerLabel(payerIndex) else "Choose who paid")
                        }
                        DropdownMenu(choosingPayer, { choosingPayer = false }) {
                            participants.indices.forEach { index ->
                                DropdownMenuItem({ Text(payerLabel(index)) }, {
                                    payerIndex = index
                                    choosingPayer = false
                                })
                            }
                        }
                    }
                }
                ChoiceRow("Enter exact shares", exact) { exact = it }
                val total = minor(amount, currency)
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
        }
        (validation ?: error)?.let {
            Text(it, Modifier.padding(horizontal = JvySpacing.PageGutter),
                style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error)
        }
        JvyPrimaryAction(if (busy) "Saving…" else "Save", onClick = {
            validation = null
            val result = runCatching {
                linkedAmount?.let { maximum ->
                    require((minor(amount, currency) ?: 0L) <= maximum) { "The claim can’t exceed the linked expense." }
                }
                val paidBy = if (claim) {
                    if (linkedId != null || paidByMe) null
                    else payer.trim().also { require(it.isNotEmpty()) { "Enter who paid." } }
                } else {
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
                    selfName = participants[me].takeUnless { claim }).let {
                        if (claim) ClaimDetails(title, notes, categoryId, merchant, expenseDate).applyTo(it) else it
                    }
            }
            result.fold(onSave) { validation = it.message ?: "Check the amounts and try again." }
        }, enabled = !busy)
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
) {
    var index by rememberSaveable { mutableStateOf<Int?>(null) }
    var delete by rememberSaveable { mutableStateOf(false) }
    var scheduleIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var editDetails by rememberSaveable { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }
    var showShares by rememberSaveable { mutableStateOf(false) }
    var removeBalance by rememberSaveable { mutableIntStateOf(-1) }
    var removePayment by rememberSaveable { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(JvySpacing.PageGutter),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Group)) {
        Surface(shape = JvyShapes.Card, color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.fillMaxWidth().padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(record.status(), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Box {
                        IconButton({ manage = true }, enabled = !busy) {
                            Icon(Icons.Outlined.MoreVert, "Manage record")
                        }
                        DropdownMenu(manage, { manage = false }) {
                            if (onEditDetails != null) DropdownMenuItem({ Text(if (record.kind == SettlementKind.REIMBURSEMENT) "Edit claim details" else "Edit name and notes") }, {
                                manage = false; clearError(); editDetails = true
                            })
                            if (onEditStructure != null && record.canEditStructure()) DropdownMenuItem(
                                { Text(if (record.kind == SettlementKind.SHARED_BILL) "Edit people and shares" else "Edit claim") },
                                { manage = false; onEditStructure() },
                            )
                            DropdownMenuItem({ Text("Delete record", color = MaterialTheme.colorScheme.error) }, {
                                manage = false; delete = true
                            })
                        }
                    }
                }
                Text(money(record.total, record.currency, context.hideAmounts), style = JvyTypography.Amount)
                Text("Paid by ${record.payer ?: record.selfName?.let { "$it (me)" } ?: "you"}")
                if (record.kind == SettlementKind.REIMBURSEMENT) {
                    record.reimbursementPayer?.let { Text("Payer · $it", style = JvyTypography.Supporting) }
                    val metadata = listOfNotNull(record.merchant, record.categoryId?.let(context.categories::get), record.expenseDate)
                    if (metadata.isNotEmpty()) Text(metadata.joinToString(" · "), style = JvyTypography.Supporting)
                }
                if (record.kind == SettlementKind.SHARED_BILL) {
                    val yourShare = record.editableSplitShares().first { it.person == null }.amount
                    val owner = record.selfName?.let { "$it (me)" } ?: "Your share"
                    Text("$owner · ${money(yourShare, record.currency, context.hideAmounts)}",
                        style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (record.kind == SettlementKind.SHARED_BILL) {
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
        AccountImpactNotice(record.transactionId != null)
        evidence?.invoke()
        record.transactionId?.let { id ->
            JvyOutlinedButton({ onOpenTransaction(id) }) { Text("View linked expense") }
        }
        if (record.kind == SettlementKind.REIMBURSEMENT && !record.submitted && !record.settled) {
            JvyButton({ onSubmit(record) }, enabled = !busy) { Text("Mark claim submitted") }
        }
        var previousPersonal: Boolean? = null
        record.balances.withIndex().sortedBy { it.value.from != null && it.value.to != null }.forEach { (i, balance) ->
            val personal = balance.from == null || balance.to == null
            if (personal != previousPersonal) {
                Text(if (personal) "Your payments" else "Payments between others", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium)
                previousPersonal = personal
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
                if (balance.outstanding > 0L) JvyOutlinedButton({ clearError(); index = i }, enabled = !busy) {
                    Text(if (balance.from == null) "Record money sent" else if (balance.to == null) "Record money received" else "Record payment")
                }
            }
        }
        val labels = context.tags.filter { it.id.toString() in record.tagIds }.joinToString { it.name }
        if (labels.isNotBlank()) Text("Tags: $labels", style = MaterialTheme.typography.bodyMedium)
        if (record.notes.isNotBlank()) Text(record.notes)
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
                Text(error ?: if (removing.transactionId != null)
                    "The amount will be owed again. The bank transaction stays in your account and is counted as regular income or spending."
                else "The amount will be owed again. Your account balances stay the same.")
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
        text = { Text("This removes the record, its payment history, and any receipt images stored with it. Linked transactions stay in your accounts and return to the regular income and spending totals.") },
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
        JvyFormDialogFrame("Record payment", onClose, closeEnabled = !busy, footer = {
            JvyButton({ amount?.let { onSave(SettlementPayment(it, linked), accountId) } }, Modifier.fillMaxWidth(),
                enabled = !busy && amount != null && amount in 1..maxPayment) {
                Text(if (busy) "Saving…" else "Save payment")
            }
        }) {
            Text(balance.label(), style = MaterialTheme.typography.titleSmall)
            Text("${money(balance.outstanding, record.currency, hide)} remaining")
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

private fun Settlement.historyDate(): String = java.time.Instant.ofEpochMilli(createdAt)
    .atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

private fun Settlement.editableSearchNames(): List<String> =
    listOfNotNull(selfName, payer) + balances.flatMap { listOfNotNull(it.from, it.to) } + splitShares.mapNotNull { it.person }

@Composable
private fun PersonField(label: String, value: String, people: List<String>, change: (String) -> Unit) {
    Field(label, value, change)
    val matches = if (value.isBlank()) emptyList() else people.filter {
        it.startsWith(value.trim(), ignoreCase = true) && !it.equals(value.trim(), ignoreCase = true)
    }.take(3)
    matches.forEach { name -> JvyOutlinedButton({ change(name) }) { Text(name) } }
}

@Composable
private fun Field(label: String, value: String, change: (String) -> Unit, singleLine: Boolean = true) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) },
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
