package com.ivy.home

import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import androidx.compose.material3.MaterialTheme
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.JvyWidgetDesign
import com.ivy.widget.home.HomeWidgetCardId
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ivy.data.db.entity.SavedAnalyticsEntity

/** Home entry point; Reports remains the single owner of report behavior. */
@Composable
fun HomeSavedReportsCard(
    reports: List<SavedAnalyticsEntity>,
    onOpenReports: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = JvySpacing.PageGutter)
            .background(MaterialTheme.colorScheme.surfaceVariant, JvyShapes.Card)
            .clickable(onClick = onOpenReports)
            .padding(horizontal = JvySpacing.PageGutter, vertical = 18.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                modifier = Modifier.weight(1f),
                text = HomeWidgetCardId.SAVED_REPORTS.title,
                style = JvyWidgetDesign.Title,
            )
            Text(
                text = "Open reports",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(8.dp))
        reports.take(3).forEachIndexed { index, report ->
            if (index > 0) HomeWidgetDivider()
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = JvySpacing.Tight),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(JvyWidgetDesign.RowGap),
            ) {
                HomeWidgetBadge(
                    text = report.name,
                    color = MaterialTheme.colorScheme.secondary,
                    size = 24.dp,
                )
                Text(
                    text = report.name,
                    style = JvyWidgetDesign.Label,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
