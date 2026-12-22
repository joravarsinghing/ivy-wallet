package com.ivy.home

import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import androidx.compose.material3.MaterialTheme
import com.ivy.design.system.JvyTypography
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
                text = "Saved reports",
                style = JvyTypography.SectionTitle,
            )
            Text(
                text = "Open reports",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(8.dp))
        reports.take(3).forEach { report ->
            Text(
                text = report.name,
                style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(3.dp))
        }
    }
}
