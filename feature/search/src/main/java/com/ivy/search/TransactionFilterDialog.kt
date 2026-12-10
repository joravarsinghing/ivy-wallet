package com.ivy.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import com.ivy.design.system.JvySpacing
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.base.model.TransactionType
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyFormDialogFrame
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.JvyTextButton
import com.ivy.design.system.ProcessDraftState
import com.ivy.ui.time.JvyDateRangeFields

internal fun TransactionStatus.label() = when (this) {
    TransactionStatus.ALL -> "Any status"
    TransactionStatus.POSTED -> "Posted"
    TransactionStatus.SCHEDULED -> "Scheduled"
    TransactionStatus.FUTURE_DATED -> "Future-dated"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransactionFilterDialog(state: SearchState, close: () -> Unit, apply: (TransactionFilters) -> Unit) {
    var draft by rememberSaveable(state.filters, stateSaver = androidx.compose.runtime.saveable.Saver(
        save = { ProcessDraftState.encode(it.fields()) },
        restore = { ProcessDraftState.decode(it)?.let(TransactionFilters::restore) },
    )) { mutableStateOf(state.filters) }
    val from = draft.from
    val through = draft.through
    val valid = from == null || through == null || !through.isBefore(from)
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame("Filters", onClose = close, footer = {
            JvyButton({ apply(draft) }, Modifier.fillMaxWidth(), enabled = valid) { Text("Apply filters") }
        }) {
            Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Text("Date range", style = JvyTypography.Supporting)
                JvyDateRangeFields(from, through, { draft = draft.copy(from = it) }, { draft = draft.copy(through = it) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                FilterChoice("Account", draft.account, "Any account",
                    state.accounts.map { it.id to it.name }) { draft = draft.copy(account = it) }
                FilterChoice("Category", draft.category, "Any category",
                    state.categories.map { it.id.value to it.name.value }) { draft = draft.copy(category = it) }
                FilterChoice("Tag", draft.tag, "Any tag", state.tags.map { it.id.value to it.name.value }) {
                    draft = draft.copy(tag = it)
                }
                FilterChoice("Type", draft.type, "Any type",
                    TransactionType.entries.map { it to it.name.lowercase().replaceFirstChar(Char::titlecase) }) {
                    draft = draft.copy(type = it)
                }
                FilterChoice("Status", draft.status.takeUnless { it == TransactionStatus.ALL }, "Any status",
                    TransactionStatus.entries.filter { it != TransactionStatus.ALL }.map { it to it.label() }) {
                    draft = draft.copy(status = it ?: TransactionStatus.ALL)
                }
            }
            if (draft.count > 0) JvyTextButton({ draft = TransactionFilters() }) { Text("Clear all filters") }
        }
    }
}

@Composable
private fun <T> FilterChoice(label: String, current: T?, any: String, options: List<Pair<T, String>>, select: (T?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        val selected = options.firstOrNull { it.first == current }?.second ?: "Unavailable"
        FilterChip(
            selected = current != null,
            onClick = { expanded = true },
            modifier = Modifier.heightIn(min = JvySpacing.TouchTarget),
            label = { Text(if (current == null) label else "$label · $selected") },
            trailingIcon = { Icon(Icons.Outlined.ArrowDropDown, contentDescription = null) },
        )
        DropdownMenu(expanded, { expanded = false }) {
            DropdownMenuItem({ Text(any) }, { select(null); expanded = false })
            options.forEach { (value, text) ->
                DropdownMenuItem({ Text(text) }, { select(value); expanded = false })
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ActiveTransactionFilters(state: SearchState, apply: (TransactionFilters) -> Unit) {
    val filters = state.filters
    val chips = buildList<Pair<String, () -> Unit>> {
        filters.account?.let { id ->
            add((state.accounts.firstOrNull { it.id == id }?.name ?: "Account") to { apply(filters.copy(account = null)) })
        }
        filters.category?.let { id ->
            add((state.categories.firstOrNull { it.id.value == id }?.name?.value ?: "Category") to { apply(filters.copy(category = null)) })
        }
        filters.tag?.let { id ->
            add((state.tags.firstOrNull { it.id.value == id }?.name?.value ?: "Tag") to { apply(filters.copy(tag = null)) })
        }
        filters.type?.let { type ->
            add(type.name.lowercase().replaceFirstChar(Char::titlecase) to { apply(filters.copy(type = null)) })
        }
        if (filters.status != TransactionStatus.ALL) {
            add(filters.status.label() to { apply(filters.copy(status = TransactionStatus.ALL)) })
        }
        if (filters.from != null || filters.through != null) {
            add("Date range" to { apply(filters.copy(from = null, through = null)) })
        }
    }
    if (chips.isEmpty()) return
    val maxChipWidth = (LocalConfiguration.current.screenWidthDp.dp * 0.65f).coerceAtMost(240.dp)
    androidx.compose.foundation.lazy.LazyRow(
        modifier = Modifier.padding(top = JvySpacing.Related),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = com.ivy.design.system.JvySpacing.Group),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(com.ivy.design.system.JvySpacing.Related)
    ) {
        items(chips.size) { index ->
            val (name, clear) = chips[index]
            InputChip(
                selected = true,
                onClick = clear,
                modifier = Modifier.widthIn(max = maxChipWidth).heightIn(min = JvySpacing.TouchTarget)
                    .semantics { contentDescription = "Remove $name filter" },
                label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = { Icon(Icons.Outlined.Close, null, Modifier.size(18.dp)) },
            )
        }
    }
}
