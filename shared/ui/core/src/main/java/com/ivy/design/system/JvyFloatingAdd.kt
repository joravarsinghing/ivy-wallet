package com.ivy.design.system

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

val JvyFloatingAddClearance = 72.dp

@Composable
fun JvyFloatingAdd(label: String, actionLabel: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        modifier = modifier.padding(end = JvySpacing.PageGutter, bottom = JvySpacing.Group)
            .semantics { contentDescription = actionLabel },
        shape = JvyShapes.Control,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        icon = { Icon(Icons.Outlined.Add, null) },
        text = { Text(label, Modifier.clearAndSetSemantics {}) },
    )
}

@Composable
fun JvyFloatingAddMenu(
    label: String,
    actionLabel: String,
    options: List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box(modifier) {
        JvyFloatingAdd(label, actionLabel, { expanded = true })
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { (name, action) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { expanded = false; action() })
            }
        }
    }
}
