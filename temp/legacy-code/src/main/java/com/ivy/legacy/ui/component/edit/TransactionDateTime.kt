package com.ivy.legacy.ui.component.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.ivy.design.api.LocalTimeConverter
import com.ivy.design.api.LocalTimeFormatter
import com.ivy.design.api.LocalTimeProvider
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTextButton
import com.ivy.design.system.JvyTypography
import com.ivy.legacy.IvyWalletComponentPreview
import com.ivy.ui.R
import com.ivy.ui.time.TimeFormatter
import java.time.Instant

@Suppress("MultipleEmitters")
@Deprecated("Old design system. Use `:ivy-design` and Material3")
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionDateTime(
    dateTime: Instant?,
    dueDateTime: Instant?,
    onEditDate: () -> Unit,
    onEditTime: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (dueDateTime == null || dateTime != null) {
        val localDateTime = with(LocalTimeConverter.current) {
            (dateTime ?: LocalTimeProvider.current.utcNow()).toLocalDateTime()
        }
        val timeFormatter = LocalTimeFormatter.current
        Surface(
            modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter),
            shape = JvyShapes.Control,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(Modifier.padding(horizontal = JvySpacing.ActionInset, vertical = JvySpacing.Related)) {
                Text(
                    stringResource(R.string.created_on),
                    style = JvyTypography.Label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
                    JvyTextButton(onEditDate) {
                        Text(with(timeFormatter) {
                            localDateTime.format(TimeFormatter.Style.DateOnly(includeWeekDay = false))
                        })
                    }
                    JvyTextButton(onEditTime) {
                        Text(with(timeFormatter) { localDateTime.toLocalTime().format() })
                    }
                }
            }
        }
    }
}

@Preview
@Composable
private fun Preview() {
    IvyWalletComponentPreview {
        TransactionDateTime(
            dateTime = LocalTimeProvider.current.utcNow(),
            dueDateTime = null,
            onEditDate = {
            },
            onEditTime = {
            }
        )
    }
}
