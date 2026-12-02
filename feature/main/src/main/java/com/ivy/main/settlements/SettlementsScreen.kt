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
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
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
    var selectedId by rememberSaveable { mutableStateOf(route.recordId?.toString()) }
    var tag by rememberSaveable { mutableStateOf(route.tagId?.toString()) }
    var showSettled by rememberSaveable { mutableStateOf(false) }
    var linkPurchase by rememberSaveable { mutableStateOf(route.purchaseId != null) }
    val selected = records?.firstOrNull { it.id == selectedId }
    val currentRecord = selected != null && selectedId == route.recordId?.toString()
    val back: () -> Unit = {
        vm.clearError()
        when {
            create != null -> create = null
            selectedId != null && route.recordId == null -> selectedId = null
            else -> nav.back()
        }
    }
    BackHandler(create != null || (selectedId != null && !currentRecord) || vm.busy && context != null) {
        if (!vm.busy) back()
    }
    LaunchedEffect(route) { vm.load(route.purchaseId) }

    val kind = create?.let(SettlementKind::valueOf)
    JvySubsectionScaffold(
        title = when {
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
                context = context.copy(purchase = context.purchase.takeIf { linkPurchase },
                    purchaseTags = (if (linkPurchase) context.purchaseTags else emptySet()) + listOfNotNull(tag)),
                people = records.orEmpty().flatMap { record ->
                    listOfNotNull(record.payer) + record.balances.flatMap { listOfNotNull(it.from, it.to) }
                }.distinctBy { it.lowercase() }.take(12),
                busy = vm.busy,
                error = vm.error,
                search = vm::search,
                onSave = { record ->
                    vm.save(record) {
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
                )
            }
        }
    }
}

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
) {
    val filtered = records.filter { (tag == null || tag in it.tagIds) && (showSettled == it.settled) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(JvySpacing.PageGutter),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Group),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Text(if (fromPurchase) "Track ${context.purchase?.title.orEmpty()}."
                    else "See what you owe and what you’re waiting to get back.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (existing == null) {
                    com.ivy.design.system.JvyHelpNote(HelpStrings.string.help_choose_split)
                    JvyButton({ onCreate(SettlementKind.SHARED_BILL) }, Modifier.fillMaxWidth()) { Text("Split a bill") }
                    com.ivy.design.system.JvyHelpNote(HelpStrings.string.help_choose_claim)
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
                showSettled -> "No settled records to show."
                else -> "No open records to show."
            }, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(filtered, key = { it.id }) { record ->
            Column(Modifier.fillMaxWidth().clickable { onSelect(record.id) }
                .heightIn(min = JvySpacing.TouchTarget).padding(vertical = JvySpacing.Related),
                verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Text(record.title, style = MaterialTheme.typography.titleMedium)
                Text("${record.kind.label()} · ${record.status()}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                val outstanding = record.balances.firstOrNull { it.outstanding > 0 }
                if (outstanding != null) Text(
                    "${outstanding.label()} · ${money(outstanding.outstanding, record.currency, context.hideAmounts)}",
                    style = JvyTypography.AmountSmall,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
    onSave: (Settlement) -> Unit,
) {
    val purchase = context.purchase
    var linkedId by rememberSaveable { mutableStateOf(purchase?.id) }
    var linkedAmount by rememberSaveable { mutableStateOf(purchase?.amount) }
    var title by rememberSaveable { mutableStateOf(purchase?.title.orEmpty()) }
    var currency by rememberSaveable { mutableStateOf(purchase?.currency ?: context.currency) }
    var amount by rememberSaveable { mutableStateOf(purchase?.let { decimal(it.amount, it.currency) }.orEmpty()) }
    var payer by rememberSaveable { mutableStateOf("") }
    var participants by rememberSaveable { mutableStateOf(arrayListOf("")) }
    var exact by rememberSaveable { mutableStateOf(false) }
    var shares by rememberSaveable { mutableStateOf(arrayListOf("", "")) }
    var company by rememberSaveable { mutableStateOf("") }
    var direct by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable { mutableStateOf(ArrayList(context.purchaseTags)) }
    var pick by rememberSaveable { mutableStateOf(false) }
    var showMore by rememberSaveable { mutableStateOf(false) }
    var validation by rememberSaveable { mutableStateOf<String?>(null) }
    val claim = kind == SettlementKind.REIMBURSEMENT
    val precision = runCatching { settlementCurrencyScale(currency) }.getOrNull()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(JvySpacing.PageGutter),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Group)) {
        if (linkedId == null) {
            JvyOutlinedButton({ pick = true }) { Text("Link existing expense") }
            com.ivy.design.system.JvyHelpNote(HelpStrings.string.help_unlinked_bill)
        } else Text("Linked to an expense in your accounts", style = MaterialTheme.typography.labelLarge)
        Field(if (claim) "What’s the claim for?" else "Bill name", title, { title = it })
        if (linkedId == null) Field("Currency code", currency, { currency = it.uppercase().take(3) })
        if (claim || linkedAmount == null) {
            JvyDecimalField(if (claim) "Claim amount · $currency" else "Bill total · $currency",
                amount, { amount = it }, precision = precision ?: 2)
        } else Text("Bill total: ${money(checkNotNull(linkedAmount), currency, context.hideAmounts)}",
            style = JvyTypography.Amount)
        if (linkedId != null) JvyTextButton({ linkedId = null; linkedAmount = null }) { Text("Unlink expense") }
        if (linkedId == null) Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            PersonField("Who paid?", payer, people) { payer = it }
            Text("Use the name of the person whose card or cash was used. Leave blank if it was yours.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (claim) {
            PersonField("Who will reimburse this?", company, people) { company = it }
            if (payer.isNotBlank() && linkedId == null) ChoiceRow("They’ll pay ${payer.trim()} directly", direct) { direct = it }
        } else {
            Text("Split with", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            participants.forEachIndexed { index, person ->
                PersonField("Person ${index + 1}", person, people) { value ->
                    participants = ArrayList(participants).apply { set(index, value) }
                }
                if (index > 0) JvyTextButton({
                    participants = ArrayList(participants).apply { removeAt(index) }
                    shares = ArrayList(shares).apply { removeAt(index + 1) }
                }) { Text("Remove person ${index + 1}") }
            }
            if (participants.size < 20) JvyTextButton({
                participants = ArrayList(participants).apply { add("") }
                shares = ArrayList(shares).apply { add("") }
            }) { Text("Add another person") }
            ChoiceRow("Enter exact shares", exact) { exact = it }
            if (exact) shares.forEachIndexed { index, value ->
                JvyDecimalField(
                    if (index == 0) "Your share" else "${participants[index - 1].ifBlank { "Person $index" }}’s share",
                    value, { new -> shares = ArrayList(shares).apply { set(index, new) } },
                    precision = precision ?: 2,
                )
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
        if (linkedId == null) com.ivy.design.system.JvyHelpNote(HelpStrings.string.help_save_settlement)
        (validation ?: error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        JvyButton({
            validation = null
            val result = runCatching {
                linkedAmount?.let { maximum ->
                    require((minor(amount, currency) ?: 0L) <= maximum) { "The claim can’t exceed the linked expense." }
                }
                createSettlement(kind, title, currency, amount, payer.takeIf { linkedId == null }, participants,
                    shares.takeIf { exact }, company, direct, notes, tags.toSet(), linkedId)
            }
            result.fold(onSave) { validation = it.message ?: "Check the amounts and try again." }
        }, Modifier.fillMaxWidth(), enabled = !busy) { Text(if (busy) "Saving…" else "Save") }
    }
    if (pick) LedgerPicker(TransactionType.EXPENSE, context.hideAmounts, { pick = false }, search) { choice ->
        linkedId = choice.id
        linkedAmount = choice.amount
        title = choice.title
        currency = choice.currency
        amount = decimal(choice.amount, choice.currency)
        payer = ""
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
) {
    var index by rememberSaveable { mutableStateOf<Int?>(null) }
    var delete by rememberSaveable { mutableStateOf(false) }
    var scheduleIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(JvySpacing.PageGutter),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Group)) {
        Text(money(record.total, record.currency, context.hideAmounts), style = JvyTypography.Amount)
        Text("Paid by ${record.payer ?: "you"} · ${record.status()}",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (record.kind == SettlementKind.SHARED_BILL) {
            val yourShare = if (record.payer == null) record.total - record.balances.sumOf { it.amount }
                else record.balances.firstOrNull { it.from == null }?.amount ?: 0L
            Text("Your share: ${money(yourShare, record.currency, context.hideAmounts)}",
                style = MaterialTheme.typography.bodyMedium)
        }
        record.transactionId?.let { id ->
            JvyOutlinedButton({ onOpenTransaction(id) }) { Text("View linked expense") }
        }
        if (record.kind == SettlementKind.REIMBURSEMENT && !record.submitted && !record.settled) {
            JvyButton({ onSubmit(record) }, enabled = !busy) { Text("Mark claim submitted") }
        }
        Text("Payments", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        record.balances.forEachIndexed { i, balance ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Text(balance.label(), style = MaterialTheme.typography.titleSmall)
                Text(if (balance.outstanding == 0L) "Settled"
                    else "${money(balance.outstanding, record.currency, context.hideAmounts)} remaining",
                    style = JvyTypography.AmountSmall)
                balance.payments.forEach { payment ->
                    Text("Paid ${money(payment.amount, record.currency, context.hideAmounts)}" +
                        if (payment.transactionId == null) "" else " · Linked to an account transaction",
                        style = MaterialTheme.typography.bodySmall)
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
        JvyTextButton({ delete = true }, enabled = !busy) { Text("Delete record") }
    }
    index?.let { i ->
        record.balances.getOrNull(i)?.let { balance ->
            PaymentDialog(record, balance, context.hideAmounts, context.accounts, busy, error, search,
                onClose = { if (!busy) { clearError(); index = null } },
                onSave = { payment, account -> onPay(i, payment, account) { index = null } },
            )
        }
    }
    if (delete) AlertDialog(onDismissRequest = { if (!busy) delete = false },
        title = { Text("Delete this record?") },
        text = { Text("This removes the record and its payment history. Linked transactions stay in your accounts and return to the regular income and spending totals.") },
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
        JvyFormDialogFrame("Link a transaction", close, footer = {}) {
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
