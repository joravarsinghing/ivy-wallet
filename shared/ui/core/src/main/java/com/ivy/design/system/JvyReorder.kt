package com.ivy.design.system

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.ivy.ui.R

@Composable
fun JvyReorderButton(onClick: () -> Unit, enabled: Boolean = true) {
    IconButton(onClick, Modifier.testTag("reorder_button"), enabled = enabled) {
        Icon(Icons.Outlined.SwapVert, stringResource(R.string.reorder))
    }
}

@Composable
fun JvyReorderFrame(
    title: String,
    onClose: () -> Unit,
    onSave: () -> Unit,
    scrollBody: Boolean = true,
    secondaryAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    JvyFormDialogFrame(
        title, onClose,
        bodyPadding = PaddingValues(vertical = JvySpacing.Related),
        scrollBody = scrollBody,
        footer = {
            Column(Modifier.fillMaxWidth()) {
                secondaryAction?.invoke()
                JvyButton(onSave, Modifier.fillMaxWidth().testTag("reorder_done")) {
                    Text(stringResource(R.string.save))
                }
            }
        },
        content = content,
    )
}

@Composable
fun JvyReorderRow(
    label: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Int) -> Unit,
    leading: (@Composable () -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = JvySpacing.TouchTarget)
            .padding(horizontal = JvySpacing.Group),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, content = content)
        IconButton(onClick = { onMove(-1) }, enabled = canMoveUp) {
            Icon(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.jvy_move_item_up, label))
        }
        IconButton(onClick = { onMove(1) }, enabled = canMoveDown) {
            Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.jvy_move_item_down, label))
        }
    }
}
