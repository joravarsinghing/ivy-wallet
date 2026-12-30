package com.ivy.loans.loan

import androidx.compose.foundation.layout.*
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.jvyFilterChipColors

/** Local filters sit by the content, not in a second app-like bottom navigation bar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LoanTabControls(tab: LoanTab, select: (LoanTab) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LoanTab.entries.forEach { item ->
            val label = if (item == LoanTab.PENDING) "Pending" else "Completed"
            FilterChip(tab == item, { select(item) }, label = { Text(label) },
                modifier = Modifier.heightIn(min = JvySpacing.TouchTarget).testTag(label.lowercase()),
                colors = jvyFilterChipColors())
        }
    }
}
