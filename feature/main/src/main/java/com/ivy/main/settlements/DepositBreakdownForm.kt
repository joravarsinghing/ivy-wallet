package com.ivy.main.settlements

import com.ivy.ui.R as HelpStrings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.ivy.data.settlements.*
import com.ivy.design.system.*
import com.ivy.ui.money.JvyDecimalField
import com.ivy.ui.money.formatDecimalMoney
import java.math.BigDecimal
import java.util.UUID

@Composable
internal fun DepositBreakdownForm(
    deposit: LedgerChoice, tags: Set<String>, hideAmounts: Boolean, busy: Boolean, error: String?,
    save: (Settlement) -> Unit,
) {
    var reimbursement by rememberSaveable(deposit.id) { mutableStateOf("") }
    var employer by rememberSaveable(deposit.id) { mutableStateOf("") }
    var payer by rememberSaveable(deposit.id) { mutableStateOf("") }
    var owed by rememberSaveable(deposit.id) { mutableStateOf("") }
    val precision = settlementCurrencyScale(deposit.currency)
    val portion = minor(reimbursement, deposit.currency)
    val debt = if (payer.isBlank()) 0L else minor(owed, deposit.currency)
    val valid = portion != null && portion in 1..deposit.amount && employer.isNotBlank() &&
        (payer.isBlank() || debt != null && debt in 1..portion && !payer.trim().equals(employer.trim(), ignoreCase = true))
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(JvySpacing.PageGutter),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Group),
    ) {
        fun display(amount: Long) = if (hideAmounts) "•••• ${deposit.currency}" else
            formatDecimalMoney(BigDecimal.valueOf(amount, precision), deposit.currency, maxOf(2, precision))
        Surface(Modifier.fillMaxWidth(), shape = JvyShapes.Card, color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Text(deposit.title, style = MaterialTheme.typography.titleMedium)
                Text("Bank deposit", style = JvyTypography.Supporting)
                Text(display(deposit.amount), style = JvyTypography.Amount)
            }
        }
        com.ivy.design.system.JvyHelpNote(HelpStrings.string.help_deposit_existing)
        JvyDecimalField("Amount paid back for expenses", reimbursement, { reimbursement = it }, precision = precision)
        OutlinedTextField(employer, { employer = it }, Modifier.fillMaxWidth(), singleLine = true, shape = JvyShapes.Control,
            label = { Text("Who paid you back?") })
        OutlinedTextField(payer, { payer = it }, Modifier.fillMaxWidth(), singleLine = true, shape = JvyShapes.Control,
            label = { Text("Who do you need to pay back?") },
            supportingText = { Text("Enter the person whose card or cash you need to repay. Leave this blank if you paid the original cost.") })
        if (payer.isNotBlank()) JvyDecimalField("Amount you owe", owed, { owed = it }, precision = precision)
        if (portion != null && portion in 1..deposit.amount) {
            Surface(Modifier.fillMaxWidth(), shape = JvyShapes.Card, color = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                    Text("After this breakdown", style = MaterialTheme.typography.titleMedium)
                    Text("Remaining income · ${display(deposit.amount - portion)}", style = JvyTypography.AmountSmall)
                    Text("Reimbursement · ${display(portion)}")
                    if (payer.isNotBlank() && debt != null && debt in 1..portion) {
                        Text("You owe ${payer.trim()} · ${display(debt)}")
                    }
                }
            }
        }
        if (portion != null && portion > deposit.amount) Text("Enter a reimbursement within the deposit total.",
            color = MaterialTheme.colorScheme.error)
        if (portion != null && debt != null && debt > portion) Text("Enter an amount owed within the reimbursement.",
            color = MaterialTheme.colorScheme.error)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        JvyButton({
            save(createDepositRecord(deposit, checkNotNull(portion), employer, payer, checkNotNull(debt), tags))
        }, Modifier.fillMaxWidth(), enabled = valid && !busy) { Text(if (busy) "Saving…" else "Save breakdown") }
    }
}

internal fun createDepositRecord(
    deposit: LedgerChoice, reimbursement: Long, reimburser: String, person: String, owed: Long, tags: Set<String>,
): Settlement {
    require(reimbursement in 1..deposit.amount && owed in 0..reimbursement)
    val payer = person.trim().takeIf { owed > 0 }
    require(payer?.isNotBlank() != false)
    return Settlement(
        UUID.randomUUID().toString(), SettlementKind.REIMBURSEMENT, deposit.title, deposit.currency,
        reimbursement, payer, listOfNotNull(
            SettlementBalance(reimburser.trim(), null, reimbursement,
                listOf(SettlementPayment(reimbursement, deposit.id, allocated = true))),
            payer?.let { SettlementBalance(null, it, owed) },
        ), System.currentTimeMillis(), tagIds = tags, submitted = true,
    ).also(Settlement::validate)
}
