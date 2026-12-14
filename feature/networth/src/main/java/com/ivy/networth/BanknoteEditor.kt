package com.ivy.networth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import com.ivy.data.model.wealth.*
import com.ivy.design.system.*
import com.ivy.ui.money.JvyDecimalField
import com.ivy.ui.money.formatDecimalMoney
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import com.ivy.design.system.JvyOutlinedButton as OutlinedButton

@Composable
internal fun BanknoteEditor(vm: NetWorthViewModel, item: WealthItem?, close: () -> Unit) {
    val data = vm.workspace?.data ?: return
    val original = data.valuations.filter { it.itemId == item?.id }
    val cutoff = vm.date.toString()
    val latest = original.filter { it.effectiveDate <= cutoff }
        .maxWithOrNull(compareBy<WealthValuation> { it.effectiveDate }.thenBy { Instant.parse(it.recordedAt) }.thenBy { it.id })
    var name by rememberSaveable(item?.id) { mutableStateOf(item?.name.orEmpty()) }
    var currency by rememberSaveable(item?.id) { mutableStateOf(item?.currency.orEmpty()) }
    var date by rememberSaveable(item?.id) { mutableStateOf(cutoff) }
    var rows by rememberSaveable(item?.id) {
        mutableStateOf(ArrayList(latest?.banknotes.orEmpty().map { "${it.denomination}|${it.count}" }.ifEmpty { listOf("|") }))
    }
    fun change(index: Int, face: String, count: String) {
        rows = ArrayList(rows).apply { set(index, "$face|$count") }
    }
    val notes = rows.mapNotNull { row ->
        row.substringAfter('|').toIntOrNull()?.let { BanknoteCount(row.substringBefore('|'), it) }
    }
    val total = if (notes.size == rows.size) runCatching { banknoteTotal(notes) }.getOrNull() else null
    val day = runCatching { LocalDate.parse(date) }.getOrNull()
    val valid = total != null && currency.matches(Regex("[A-Z]{3}")) &&
        day != null && day <= LocalDate.now() && (item == null || date >= item.createdDate)
    WealthDialog({ if (!vm.saving) close() }, footer = {
        JvyButton(onClick = {
            val now = Instant.now().toString()
            val id = item?.id ?: UUID.randomUUID().toString()
            val asset = item?.copy(name = name.trim().ifBlank { "$currency banknotes" }) ?: WealthItem(
                id, name.trim().ifBlank { "$currency banknotes" }, WealthKind.CASH, currency, createdDate = date,
            )
            val policy = data.policies.filter { it.itemId == id && it.effectiveDate <= date }
                .maxWithOrNull(compareBy<WealthPolicy> { it.effectiveDate }.thenBy { Instant.parse(it.recordedAt) }.thenBy { it.id })
            val corrected = original.filter { it.effectiveDate == date }
                .maxWithOrNull(compareBy<WealthValuation> { Instant.parse(it.recordedAt) }.thenBy { it.id })
            vm.save(asset, WealthPolicy(UUID.randomUUID().toString(), id, date, policy?.included ?: true,
                policy?.ownership ?: "100", policy?.archived ?: false, now),
                WealthValuation(UUID.randomUUID().toString(), id, date, checkNotNull(total).toPlainString(),
                    recordedAt = now, supersedesId = corrected?.id, banknotes = notes), close)
        }, modifier = Modifier.fillMaxWidth(), enabled = valid && !vm.saving) { Text("Save collection") }
    }) {
        Text("Banknote collection", style = JvyTypography.SectionTitle)
        Text("Each collection uses one currency. Enter face values and how many bills you have. Collector premiums aren’t included.")
        OutlinedTextField(name, { name = it.take(80) }, label = { Text("Name (optional)") },
            shape = JvyShapes.Control, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(currency, { currency = it.uppercase(java.util.Locale.ROOT).filter { c -> c in 'A'..'Z' }.take(3) },
            label = { Text("Currency code · e.g. USD") }, enabled = item == null, shape = JvyShapes.Control,
            singleLine = true, modifier = Modifier.fillMaxWidth())
        WealthDateField("Counted on", date, { date = it })
        if (item != null && date < item.createdDate) Text("Choose a date on or after ${item.createdDate}.",
            style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error)
        rows.forEachIndexed { index, row ->
            val face = row.substringBefore('|')
            val count = row.substringAfter('|')
            val faceField: @Composable (Modifier) -> Unit = { modifier ->
                JvyDecimalField("Face value", face, { change(index, it, count) }, modifier, precision = 4)
            }
            val countField: @Composable (Modifier) -> Unit = { modifier ->
                OutlinedTextField(count, { change(index, face, it.filter { c -> c in '0'..'9' }.take(6)) },
                    label = { Text("Bills") }, singleLine = true, shape = JvyShapes.Control, modifier = modifier,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            val remove: @Composable () -> Unit = {
                IconButton({ rows = ArrayList(rows).apply { removeAt(index) } },
                    Modifier.size(JvySpacing.TouchTarget), enabled = rows.size > 1) {
                    Icon(Icons.Outlined.Remove, "Remove denomination ${index + 1}")
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stack = maxWidth < 260.dp || LocalDensity.current.fontScale > 1.3f
                Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                    if (stack) faceField(Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related), verticalAlignment = Alignment.CenterVertically) {
                        if (!stack) faceField(Modifier.weight(1f))
                        countField(Modifier.weight(1f))
                        remove()
                    }
                }
            }
        }
        OutlinedButton({ rows = ArrayList(rows + "|") }, enabled = rows.size < 50) { Text("Add denomination") }
        if (total != null && currency.length == 3) {
            Text(if (vm.hidden) "••••" else formatDecimalMoney(total, currency), style = JvyTypography.Amount)
        }
        vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
