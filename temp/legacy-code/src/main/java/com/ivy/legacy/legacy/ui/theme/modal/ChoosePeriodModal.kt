package com.ivy.wallet.ui.theme.modal

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.data.model.IntervalType
import com.ivy.design.api.LocalTimeConverter
import com.ivy.design.api.LocalTimeProvider
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyFormDialogFrame
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.legacy.data.model.FromToTimeRange
import com.ivy.legacy.data.model.LastNTimeRange
import com.ivy.legacy.data.model.Month
import com.ivy.legacy.data.model.TimePeriod
import com.ivy.legacy.ivyWalletCtx
import com.ivy.ui.R
import com.ivy.ui.time.JvyDateRangeFields
import com.ivy.legacy.forDisplay
import com.ivy.wallet.ui.theme.components.intervalCountValue
import java.util.UUID

data class ChoosePeriodModalData(val id: UUID = UUID.randomUUID(), val period: TimePeriod)

/** A real window keeps confirmation above root navigation/FABs and nested calendars above this chooser. */
@Composable
fun BoxWithConstraintsScope.ChoosePeriodModal(
    modal: ChoosePeriodModalData?,
    dismiss: () -> Unit,
    modifier: Modifier = Modifier,
    updateGlobalPeriod: Boolean = true,
    validatePeriod: (TimePeriod) -> String? = { null },
    onPeriodSelected: (TimePeriod) -> Unit,
) {
    if (modal == null) return
    val context = ivyWalletCtx()
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        key(modal.id) {
            PeriodChooserContent(modal.period, dismiss, onApply = { period ->
                if (updateGlobalPeriod) context.updateSelectedPeriodInMemory(period)
                onPeriodSelected(period)
                dismiss()
            }, modifier = modifier, validatePeriod = validatePeriod)
        }
    }
}

/** The actual dialog content is also used by adaptive interaction/render checks. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeriodChooserContent(initialPeriod: TimePeriod, onClose: () -> Unit, onApply: (TimePeriod) -> Unit,
                         modifier: Modifier = Modifier, validatePeriod: (TimePeriod) -> String? = { null }) {
    var period by rememberSaveable(stateSaver = PeriodDraftSaver) { mutableStateOf<TimePeriod?>(initialPeriod) }
    val provider = LocalTimeProvider.current
    val converter = LocalTimeConverter.current
    val today = provider.localDateNow()
    val months = Month.monthsList()
    val years = (listOf(today.year - 1, today.year, today.year + 1) + listOfNotNull(initialPeriod.year)).distinct().sorted()
    val choices = years.flatMap { year -> months.map { MonthYear(it, year) } }
    val initialMonth = initialPeriod.month?.monthValue ?: today.monthValue
    val initialYear = initialPeriod.year ?: today.year
    val initialIndex = choices.indexOfFirst { it.month.monthValue == initialMonth && it.year == initialYear }.coerceAtLeast(0)
    val monthScroll = rememberLazyListState(initialFirstVisibleItemIndex = (initialIndex - 1).coerceAtLeast(0))
    val range = period?.fromToRange
    val from = with(converter) { range?.from?.toLocalDate() }
    val to = with(converter) { range?.to?.toLocalDate() }
    val allTime = range != null && range.from == null && range.to == null
    val validationError = period?.takeIf(::canApplyPeriod)?.let(validatePeriod)

    JvyFormDialogFrame(stringResource(R.string.jvy_period_title), onClose, footer = {
        Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            if (validationError != null) Text(validationError, color = MaterialTheme.colorScheme.error,
                style = JvyTypography.Supporting)
            JvyButton(onClick = {
                period?.takeIf { canApplyPeriod(it) && validationError == null }?.let { selected ->
                    // Saved primitives intentionally omit translated month names.
                    onApply(selected.copy(month = selected.month?.let { months.first { month -> month.monthValue == it.monthValue } }))
                }
            }, modifier = Modifier.fillMaxWidth().testTag("period_apply"), enabled = canApplyPeriod(period) && validationError == null) {
                Text(stringResource(R.string.apply_filter))
            }
        }
    }, modifier = modifier, bodyPadding = PaddingValues(vertical = JvySpacing.Related)) {
        LazyRow(state = monthScroll, contentPadding = PaddingValues(horizontal = JvySpacing.PageGutter),
            horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
            items(choices, key = { "${it.year}-${it.month.monthValue}" }) { choice ->
                FilterChip(selected = period?.month?.monthValue == choice.month.monthValue &&
                    (period?.year ?: today.year) == choice.year,
                    onClick = { period = TimePeriod(month = choice.month, year = choice.year) },
                    modifier = Modifier.heightIn(min = JvySpacing.TouchTarget).testTag("period_month_${choice.year}_${choice.month.monthValue}"),
                    label = { Text(choice.forDisplay(today.year)) })
            }
        }
        Column(
            Modifier.padding(horizontal = JvySpacing.PageGutter),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        ) {
            Text(stringResource(R.string.jvy_period_custom), style = JvyTypography.Supporting)
            JvyDateRangeFields(
                start = from,
                end = to,
                onStartChange = { value ->
                    period = TimePeriod(fromToRange = rangeWithCalendarDate(range, value, true, converter))
                },
                onEndChange = { value ->
                    period = TimePeriod(fromToRange = rangeWithCalendarDate(range, value, false, converter))
                },
                today = today,
            )
            val relative = period?.lastNRange
            FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                FilterChip(
                    selected = relative != null,
                    onClick = { if (relative == null) period = TimePeriod(lastNRange = LastNTimeRange(1, IntervalType.WEEK)) },
                    modifier = Modifier.heightIn(min = JvySpacing.TouchTarget).testTag("period_relative_choice"),
                    label = { Text(stringResource(R.string.jvy_period_recent)) },
                )
                FilterChip(
                    selected = allTime,
                    onClick = { period = TimePeriod(fromToRange = FromToTimeRange(null, null)) },
                    modifier = Modifier.heightIn(min = JvySpacing.TouchTarget).testTag("period_all_time"),
                    label = { Text(stringResource(R.string.jvy_home_all_time)) },
                )
            }
            if (relative != null) RelativePeriodFields(relative) {
                period = TimePeriod(lastNRange = it)
            }
        }
    }
}

@Composable
private fun RelativePeriodFields(value: LastNTimeRange, onChange: (LastNTimeRange) -> Unit) {
    var number by rememberSaveable { mutableStateOf(value.periodN.takeIf { it > 0 }?.toString().orEmpty()) }
    var expanded by remember { mutableStateOf(false) }
    val countLabel = stringResource(R.string.jvy_period_count)
    Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = number,
            onValueChange = { entered ->
                val digits = entered.filter(Char::isDigit).take(5)
                number = digits
                onChange(LastNTimeRange(intervalCountValue(digits), value.periodType))
            },
            modifier = Modifier.weight(1f).semantics { contentDescription = countLabel },
            shape = JvyShapes.Control,
            singleLine = true,
            isError = value.periodN <= 0,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        )
        Box(Modifier.weight(2f)) {
            JvyOutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
                Text(value.periodType.forDisplay(value.periodN), Modifier.weight(1f, fill = false))
                Icon(Icons.Outlined.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded, { expanded = false }) {
                IntervalType.entries.forEach { type ->
                    DropdownMenuItem(
                        text = { Text(type.forDisplay(value.periodN)) },
                        onClick = {
                            expanded = false
                            onChange(LastNTimeRange(value.periodN, type))
                        },
                    )
                }
            }
        }
    }
    if (value.periodN <= 0) Text(stringResource(R.string.jvy_interval_count_error),
        style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error)
}

data class MonthYear(val month: Month, val year: Int) {
    fun forDisplay(currentYear: Int): String = if (year == currentYear) month.name else "${month.name}, $year"
}
