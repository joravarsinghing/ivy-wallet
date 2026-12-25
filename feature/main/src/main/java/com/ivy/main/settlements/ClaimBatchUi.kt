package com.ivy.main.settlements

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.data.db.entity.TagEntity
import com.ivy.data.settlements.Settlement
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyFormDialogFrame
import com.ivy.design.system.JvyIcons
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvyReorderFrame
import com.ivy.design.system.JvyReorderRow
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTextButton
import com.ivy.design.system.JvyTypography
import com.ivy.ui.time.JvyDateField
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun ClaimTagChip(tag: TagEntity, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = JvyShapes.Marker,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            Modifier.padding(horizontal = JvySpacing.Related, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(8.dp).clip(CircleShape).background(Color(tag.color)),
            )
            Text(
                tag.name,
                style = JvyTypography.Label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClaimTagChips(
    tags: List<TagEntity>,
    modifier: Modifier = Modifier,
    maxVisible: Int? = null,
) {
    if (tags.isEmpty()) return
    val shown = if (maxVisible == null) tags else tags.take(maxVisible)
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight),
    ) {
        shown.forEach { tag -> ClaimTagChip(tag) }
        if (tags.size > shown.size) {
            Text(
                "+${tags.size - shown.size}",
                style = JvyTypography.Label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = JvySpacing.Tight),
            )
        }
    }
}

@Composable
private fun DayBubble(day: DayOfWeek, selected: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onToggle,
        modifier = Modifier.size(JvySpacing.TouchTarget).semantics {
            contentDescription = day.getDisplayName(TextStyle.FULL, Locale.getDefault())
        },
        shape = CircleShape,
        color = if (selected) colors.primary else colors.surface,
        contentColor = if (selected) colors.onPrimary else colors.onSurfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, colors.outline),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                day.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3),
                style = JvyTypography.Label,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RepeatClaimDialog(
    source: Settlement,
    initialDate: LocalDate,
    existing: List<SettlementEntry>,
    busy: Boolean,
    error: String?,
    hideAmounts: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (List<LocalDate>) -> Unit,
) {
    val initialEnd = initialDate.withDayOfMonth(initialDate.lengthOfMonth())
    var frequencyName by rememberSaveable(source.id) { mutableStateOf(RepeatFrequency.SELECTED_DAYS.name) }
    var startText by rememberSaveable(source.id) { mutableStateOf(initialDate.toString()) }
    var endText by rememberSaveable(source.id) { mutableStateOf(initialEnd.toString()) }
    var selectedDayNames by rememberSaveable(source.id) {
        mutableStateOf(ArrayList(DEFAULT_SELECTED_DAYS.map { it.name }))
    }
    val frequency = RepeatFrequency.valueOf(frequencyName)
    val selectedDays = selectedDayNames.mapNotNull { name ->
        runCatching { DayOfWeek.valueOf(name) }.getOrNull()
    }.toSet()
    val start = runCatching { LocalDate.parse(startText) }.getOrNull()
    val end = runCatching { LocalDate.parse(endText) }.getOrNull()
    val plan = remember(start, end, frequency, source, existing, initialDate, selectedDays) {
        if (start == null || end == null) {
            RepeatPlan(emptyList(), emptyList(), "Choose a start and end date.")
        } else {
            repeatPlan(source, start, end, frequency, existing, excludeDate = initialDate, selectedDays = selectedDays)
        }
    }
    fun setPreset(days: Set<DayOfWeek>) {
        selectedDayNames = ArrayList(days.map { it.name })
        frequencyName = RepeatFrequency.SELECTED_DAYS.name
    }
    fun toggleDay(day: DayOfWeek) {
        val next = if (day in selectedDays) selectedDays - day else selectedDays + day
        selectedDayNames = ArrayList(next.map { it.name })
        frequencyName = RepeatFrequency.SELECTED_DAYS.name
    }
    val close = { if (!busy) onDismiss() }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame(
            "Repeat claim",
            close,
            closeEnabled = !busy,
            footer = {
                JvyButton(
                    onClick = { onConfirm(plan.dates) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = plan.isValid && !busy,
                ) {
                    Text(
                        when {
                            busy -> "Adding…"
                            plan.dates.size == 1 -> "Add claim"
                            else -> "Add ${plan.dates.size} claims"
                        },
                    )
                }
            },
        ) {
            Text("Repeat “${source.title}”", style = MaterialTheme.typography.titleSmall)
            Text(
                "Creates separate claims. Later edits and deletions do not affect the others. " +
                    "The original claim’s date (${initialDate.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault()))}) is skipped so it is not duplicated.",
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Schedule", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
            ) {
                listOf(
                    RepeatFrequency.SELECTED_DAYS,
                    RepeatFrequency.WEEKLY,
                    RepeatFrequency.MONTHLY,
                ).forEach { option ->
                    FilterChip(
                        selected = frequency == option,
                        onClick = { frequencyName = option.name },
                        label = { Text(option.label) },
                        modifier = Modifier.heightIn(min = JvySpacing.TouchTarget),
                    )
                }
            }
            if (frequency == RepeatFrequency.SELECTED_DAYS) {
                Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                    Text("Days", style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                        verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                    ) {
                        DayOfWeek.entries.forEach { day ->
                            DayBubble(day = day, selected = day in selectedDays) { toggleDay(day) }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
                        JvyTextButton({ setPreset(DEFAULT_SELECTED_DAYS) }) { Text("Every day") }
                        JvyTextButton({ setPreset(WEEKDAY_PRESET) }) { Text("Weekdays") }
                        JvyTextButton({ setPreset(WEEKEND_PRESET) }) { Text("Weekends") }
                    }
                }
            }
            JvyDateField("Start date", start, { date -> date?.let { startText = it.toString() } })
            JvyDateField("End date", end, { date -> date?.let { endText = it.toString() } })
            if (end != null && start != null && end.isBefore(start)) {
                Text("End date must be on or after the start date.", color = MaterialTheme.colorScheme.error,
                    style = JvyTypography.Supporting)
            }
            if (plan.isValid) {
                val total = repeatTotalMinor(source, plan.dates.size)
                val summary = buildString {
                    append(if (plan.dates.size == 1) "1 claim" else "${plan.dates.size} claims")
                    if (total != null) append(" · ${money(total, source.currency, hideAmounts)}")
                }
                Text(summary, style = JvyTypography.AmountSmall)
                val previewFormat = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
                val shown = plan.dates.take(6).joinToString(" · ") { it.format(previewFormat) }
                Text(
                    shown + if (plan.dates.size > 6) " · +${plan.dates.size - 6} more" else "",
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (plan.duplicateDates.isNotEmpty()) {
                    val payer = source.reimbursementPayer?.takeIf { it.isNotBlank() }?.let { " for $it" }.orEmpty()
                    Text(
                        "${plan.duplicateDates.size} of these dates already have a “${source.title}” claim$payer. You can still add another.",
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                plan.error?.let {
                    Text(it, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error)
                }
            }
            Text(
                "Selected-day repeats use only the highlighted days. Monthly repeats use this day, or the month’s last day when it is shorter. Up to $MAX_REPEAT_CLAIMS claims can be added at once. Attachments are not copied.",
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            error?.let { Text(it, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
internal fun BulkTagDialog(
    add: Boolean,
    tags: List<TagEntity>,
    claimCount: Int,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
    onCreateTag: ((String, (TagEntity) -> Unit) -> Unit)? = null,
    tagUsage: Map<String, Int> = emptyMap(),
) {
    val close = { if (!busy) onDismiss() }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        BulkTagDialogContent(
            add = add,
            tags = tags,
            claimCount = claimCount,
            busy = busy,
            error = error,
            onDismiss = onDismiss,
            onConfirm = onConfirm,
            onCreateTag = onCreateTag,
            tagUsage = tagUsage,
        )
    }
}

/** The dialog body is separate so the tag picker can be rendered directly in preview tests. */
@Composable
internal fun BulkTagDialogContent(
    add: Boolean,
    tags: List<TagEntity>,
    claimCount: Int,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
    onCreateTag: ((String, (TagEntity) -> Unit) -> Unit)? = null,
    tagUsage: Map<String, Int> = emptyMap(),
    initialCreating: Boolean = false,
) {
    var query by rememberSaveable(add) { mutableStateOf("") }
    var chosen by rememberSaveable(add) { mutableStateOf(arrayListOf<String>()) }
    var creating by rememberSaveable(add) { mutableStateOf(initialCreating) }
    var newName by rememberSaveable(add) { mutableStateOf("") }
    val chosenIds = chosen.toSet()
    val close = { if (!busy) onDismiss() }
    val title = if (add) "Add tags" else "Remove tags"
    val normalizedNew = normalizeTagName(newName)
    val duplicateName = normalizedNew.isNotEmpty() && tags.any { it.name.equals(normalizedNew, ignoreCase = true) }
    val visibleTags = tags.filter { tag ->
        val usage = tagUsage[tag.id.toString()]
        val applicable = when {
            usage == null -> true
            add -> usage < claimCount
            else -> usage > 0
        }
        applicable && (query.isBlank() || tag.name.contains(query.trim(), ignoreCase = true))
    }.sortedBy { it.name.lowercase(Locale.getDefault()) }
    val createTag: () -> Unit = {
        val create = onCreateTag
        if (create != null) {
            create(newName) { created ->
                val id = created.id.toString()
                if (id !in chosen) chosen = ArrayList(chosen + id)
                creating = false
                newName = ""
                query = ""
            }
        }
    }
    val createEnabled = !busy && onCreateTag != null && normalizedNew.isNotEmpty() && !duplicateName
    JvyFormDialogFrame(
        title,
        close,
        closeEnabled = !busy,
        footer = {
            if (add && creating && onCreateTag != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    JvyTextButton(
                        onClick = { creating = false; newName = "" },
                        enabled = !busy,
                    ) { Text("Cancel") }
                    JvyButton(
                        onClick = createTag,
                        modifier = Modifier.weight(1f).testTag("bulk_tag_create"),
                        enabled = createEnabled,
                    ) {
                        Text(if (busy) "Creating…" else "Create & select")
                    }
                }
            } else {
                JvyButton(
                    onClick = { if (chosenIds.isNotEmpty()) onConfirm(chosenIds) },
                    modifier = Modifier.fillMaxWidth().testTag("bulk_tag_confirm"),
                    enabled = chosenIds.isNotEmpty() && !busy,
                ) {
                    Text(
                        when {
                            busy -> "Saving…"
                            add -> if (chosenIds.size == 1) "Add tag" else "Add ${chosenIds.size} tags"
                            else -> if (chosenIds.size == 1) "Remove tag" else "Remove ${chosenIds.size} tags"
                        },
                    )
                }
            }
        },
    ) {
        Text(
            if (add) "Choose one or more tags to add to $claimCount selected claims."
            else "Choose one or more tags to remove from $claimCount selected claims.",
            style = JvyTypography.Supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().testTag("bulk_tag_search"),
            label = { Text("Search tags") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            singleLine = true,
            shape = JvyShapes.Control,
            enabled = !busy,
        )
        if (add && onCreateTag != null) {
            if (!creating) {
                JvyOutlinedButton(
                    onClick = { creating = true },
                    modifier = Modifier.fillMaxWidth().testTag("bulk_tag_new"),
                    enabled = !busy,
                ) {
                    Icon(JvyIcons.Plus, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(JvySpacing.Tight))
                    Text("New tag")
                }
            } else {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(MAX_TAG_NAME_LENGTH) },
                    modifier = Modifier.fillMaxWidth().testTag("bulk_tag_new_name"),
                    label = { Text("Tag name") },
                    supportingText = if (duplicateName) {
                        { Text("A tag with this name already exists.") }
                    } else null,
                    singleLine = true,
                    shape = JvyShapes.Control,
                    enabled = !busy,
                )
            }
        }
        if (visibleTags.isEmpty()) {
            Text(
                when {
                    add && tags.isEmpty() -> "No tags exist yet. Create the first tag above."
                    query.isNotBlank() -> "No matching tags."
                    add -> "Every existing tag is already on all selected claims. Create a new tag above."
                    else -> "None of the selected claims has a tag to remove."
                },
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        visibleTags.forEach { tag ->
            val id = tag.id.toString()
            val selected = id in chosenIds
            val usage = tagUsage[id]
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = JvySpacing.TouchTarget)
                    .testTag("bulk_tag_option_$id")
                    .toggleable(
                        value = selected,
                        role = Role.Checkbox,
                        enabled = !busy,
                        onValueChange = { checked ->
                            chosen = ArrayList(chosen).apply {
                                remove(id)
                                if (checked) add(id)
                            }
                        },
                    ),
                horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = selected, onCheckedChange = null)
                Column(Modifier.weight(1f)) { ClaimTagChip(tag) }
                if (usage != null) {
                    Text(
                        "$usage of $claimCount",
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        error?.let { Text(it, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
internal fun ReorderSettlementDialog(
    claim: Boolean,
    entries: List<SettlementEntry>,
    context: SettlementContext,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    val initialIds = remember(entries) { entries.map { it.record.id } }
    var working by rememberSaveable(initialIds) { mutableStateOf(ArrayList(initialIds)) }
    val byId = remember(entries) { entries.associateBy { it.record.id } }
    val current = working.mapNotNull(byId::get)
    val close = { if (!busy) onDismiss() }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        ReorderSettlementContent(
            claim = claim,
            entries = current,
            context = context,
            busy = busy,
            error = error,
            onDismiss = close,
            onSave = { if (!busy) onSave(current.map { it.record.id }) },
            onMove = { index, offset ->
                val target = index + offset
                if (target in current.indices) {
                    val next = ArrayList(working)
                    val moved = next.removeAt(index)
                    next.add(target, moved)
                    working = next
                }
            },
        )
    }
}

/** The dialog body is separate so the reorder layout can be rendered directly in preview tests. */
@Composable
internal fun ReorderSettlementContent(
    claim: Boolean,
    entries: List<SettlementEntry>,
    context: SettlementContext,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    JvyReorderFrame(
        title = if (claim) "Reorder claims" else "Reorder bill splits",
        onClose = { if (!busy) onDismiss() },
        onSave = { if (!busy) onSave() },
    ) {
        Text(
            "Use the arrows to move a record. Only the records currently shown change position; others keep their place.",
            style = JvyTypography.Supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = JvySpacing.Group, vertical = JvySpacing.Related),
        )
        if (entries.size <= 1) {
            Text(
                "At least two shown records are needed to change their order.",
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = JvySpacing.Group, vertical = JvySpacing.Related),
            )
        }
        entries.forEachIndexed { index, entry ->
            key(entry.record.id) {
                val record = entry.record
                JvyReorderRow(
                    label = record.title,
                    canMoveUp = index > 0,
                    canMoveDown = index < entries.lastIndex,
                    onMove = { offset -> onMove(index, offset) },
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = JvySpacing.Tight),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            record.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val detail = listOfNotNull(
                            if (record.kind == com.ivy.data.settlements.SettlementKind.REIMBURSEMENT) {
                                record.balances.firstOrNull()?.from
                            } else record.payer,
                            money(record.total, record.currency, context.hideAmounts),
                        ).joinToString(" · ")
                        Text(
                            detail,
                            style = JvyTypography.Supporting,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        error?.let {
            Text(
                it,
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = JvySpacing.Group, vertical = JvySpacing.Related),
            )
        }
    }
}

@Composable
internal fun SaveSettlementViewDialog(
    error: String?,
    existingNames: Set<String> = emptySet(),
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    val trimmed = name.trim()
    val replacing = trimmed.isNotEmpty() && existingNames.any { it.equals(trimmed, ignoreCase = true) }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame(
            "Save current view",
            onDismiss,
            footer = {
                JvyButton({ onSave(trimmed) }, Modifier.fillMaxWidth(), enabled = trimmed.isNotEmpty()) {
                    Text(if (replacing) "Replace view" else "Save view")
                }
            },
        ) {
            Text(
                "Saves the current search, status, filters, grouping and sort.",
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_SETTLEMENT_VIEW_NAME_LENGTH) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("View name") },
                supportingText = {
                    Text(
                        if (replacing) "A saved view with this name will be replaced."
                        else "${trimmed.length} / $MAX_SETTLEMENT_VIEW_NAME_LENGTH",
                    )
                },
                singleLine = true,
                shape = JvyShapes.Control,
            )
            Text(
                "Saved views stay on this device and are not included in wallet backups.",
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            error?.let { Text(it, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error) }
        }
    }
}
