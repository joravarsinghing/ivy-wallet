package com.ivy.ui.time

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvySpacing
import com.ivy.ui.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** An inclusive range with independently optional start and end dates. */
@Composable
fun JvyDateRangeFields(
    start: LocalDate?,
    end: LocalDate?,
    onStartChange: (LocalDate?) -> Unit,
    onEndChange: (LocalDate?) -> Unit,
    modifier: Modifier = Modifier,
    today: LocalDate = LocalDate.now(),
) {
    var editingStart by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val startLabel = stringResource(R.string.jvy_range_start)
    val endLabel = stringResource(R.string.jvy_range_end)
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val startField: @Composable (Modifier) -> Unit = {
        RangeBoundButton(startLabel, start?.format(formatter), it.testTag("range_start")) { editingStart = true }
    }
    val endField: @Composable (Modifier) -> Unit = {
        RangeBoundButton(endLabel, end?.format(formatter), it.testTag("range_end")) { editingStart = false }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth < 240.dp || LocalDensity.current.fontScale > 1.5f) {
            Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                startField(Modifier.fillMaxWidth())
                endField(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                verticalAlignment = Alignment.CenterVertically) {
                startField(Modifier.weight(1f))
                Text("–", Modifier.clearAndSetSemantics {})
                endField(Modifier.weight(1f))
            }
        }
    }
    editingStart?.let { isStart ->
        val value = if (isStart) start else end
        val change = if (isStart) onStartChange else onEndChange
        JvyDatePickerDialog(
            initialDate = value,
            onDismiss = { editingStart = null },
            onDatePicked = { change(it); editingStart = null },
            label = if (isStart) startLabel else endLabel,
            bounds = if (isStart) CalendarDateBounds(latest = end) else CalendarDateBounds(earliest = start),
            today = today,
            onClear = if (value == null) null else { { change(null); editingStart = null } },
        )
    }
}

@Composable
private fun RangeBoundButton(label: String, date: String?, modifier: Modifier, onClick: () -> Unit) {
    val description = if (date == null) label else stringResource(R.string.jvy_range_bound_description, label, date)
    JvyOutlinedButton(
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = description },
        contentPadding = PaddingValues(horizontal = JvySpacing.Related),
    ) {
        Text(date ?: label, Modifier.clearAndSetSemantics {}, textAlign = TextAlign.Center)
    }
}
