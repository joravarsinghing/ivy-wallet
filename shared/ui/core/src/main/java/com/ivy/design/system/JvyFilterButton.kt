package com.ivy.design.system

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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

val JvyFilterIcon = Icons.Outlined.Tune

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
fun JvyFilterChip(onClick: () -> Unit, expanded: Boolean, activeCount: Int) {
    val label = filterDescription(activeCount)
    FilterChip(
        selected = expanded,
        onClick = onClick,
        modifier = Modifier.heightIn(min = JvySpacing.TouchTarget).semantics { contentDescription = label },
        shape = CircleShape,
        leadingIcon = {
            Icon(JvyFilterIcon, null, Modifier.size(FilterChipDefaults.IconSize),
                tint = if (expanded) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary)
        },
        label = {
            Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.jvy_filters), Modifier.clearAndSetSemantics {})
                if (activeCount > 0) Badge(Modifier.clearAndSetSemantics {}) { Text(activeCount.toString()) }
            }
        },
    )
}

@Composable
private fun filterDescription(activeCount: Int): String =
    if (activeCount > 0) pluralStringResource(R.plurals.jvy_active_filters, activeCount, activeCount)
    else stringResource(R.string.jvy_filters)
