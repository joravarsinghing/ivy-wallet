package com.ivy.design.system

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ivy.ui.R

val JvyFilterIcon = Icons.Outlined.FilterAlt

@Composable
fun JvyFilterButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeCount: Int = 0,
    outlined: Boolean = false,
) {
    val label = filterDescription(activeCount)
    val target = modifier.size(JvySpacing.TouchTarget).semantics { contentDescription = label }
    val content: @Composable () -> Unit = {
        Box(Modifier.size(JvySpacing.TouchTarget), contentAlignment = Alignment.Center) {
            Icon(JvyFilterIcon, null, tint = if (activeCount > 0) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant)
            if (activeCount > 0) Badge(Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 3.dp).clearAndSetSemantics {}) {
                Text(activeCount.toString())
            }
        }
    }
    if (outlined) OutlinedIconButton(onClick, target, shape = JvyShapes.Control, content = content)
    else IconButton(onClick, target, content = content)
}

@Composable
private fun filterDescription(activeCount: Int): String =
    if (activeCount > 0) pluralStringResource(R.plurals.jvy_active_filters, activeCount, activeCount)
    else stringResource(R.string.jvy_filters)
