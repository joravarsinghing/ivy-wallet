package com.ivy.main.settlements

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.data.db.entity.TagEntity
import com.ivy.data.settlements.Settlement
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyFormDialogFrame
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import com.ivy.ui.time.JvyDateField
import java.time.LocalDate
import java.time.format.DateTimeFormatter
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
    var frequencyName by rememberSaveable(source.id) { mutableStateOf(RepeatFrequency.DAILY.name) }
    var startText by rememberSaveable(source.id) { mutableStateOf(initialDate.toString()) }
    var endText by rememberSaveable(source.id) { mutableStateOf(initialEnd.toString()) }
    val frequency = RepeatFrequency.valueOf(frequencyName)
    val start = runCatching { LocalDate.parse(startText) }.getOrNull()
    val end = runCatching { LocalDate.parse(endText) }.getOrNull()
    val plan = remember(start, end, frequency, source, existing) {
        if (start == null || end == null) {
            RepeatPlan(emptyList(), emptyList(), "Choose a start and end date.")
        } else {
            repeatPlan(source, start, end, frequency, existing)
        }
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
                "Creates separate claims. Later edits and deletions do not affect the others.",
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Schedule", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
            ) {
                RepeatFrequency.entries.forEach { option ->
                    FilterChip(
                        selected = frequency == option,
                        onClick = { frequencyName = option.name },
                        label = { Text(option.label) },
                        modifier = Modifier.heightIn(min = JvySpacing.TouchTarget),
                    )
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
                "Monthly repeats use this day, or the month’s last day when it is shorter. Up to $MAX_REPEAT_CLAIMS claims can be added at once. Attachments are not copied.",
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
    onConfirm: (String) -> Unit,
) {
    var chosenId by rememberSaveable(add, tags.size) { mutableStateOf<String?>(null) }
    val close = { if (!busy) onDismiss() }
    val title = if (add) "Add tag" else "Remove tag"
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame(
            title,
            close,
            closeEnabled = !busy,
            footer = {
                JvyButton(
                    onClick = { chosenId?.let(onConfirm) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = chosenId != null && !busy,
                ) {
                    Text(
                        when {
                            busy -> "Saving…"
                            add -> "Add tag"
                            else -> "Remove tag"
                        },
                    )
                }
            },
        ) {
            Text(
                if (add) "Choose one tag to add to $claimCount selected claims."
                else "Choose one tag to remove from $claimCount selected claims.",
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (tags.isEmpty()) {
                Text(
                    if (add) "No tags exist yet. Create tags in Categories first."
                    else "None of the selected claims has a tag to remove.",
                    style = JvyTypography.Supporting,
                )
            }
            tags.forEach { tag ->
                val id = tag.id.toString()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = JvySpacing.TouchTarget)
                        .selectable(chosenId == id, role = Role.RadioButton, onClick = { chosenId = id }),
                    horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(chosenId == id, onClick = null)
                    ClaimTagChip(tag)
                }
            }
            error?.let { Text(it, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error) }
        }
    }
}
