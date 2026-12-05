package com.ivy.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.design.system.JvyReorderFrame
import com.ivy.design.system.JvyReorderRow
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTextButton
import com.ivy.design.system.JvyTypography
import com.ivy.ui.R

@Composable
fun HomeDashboardEditorDialog(
    visibleCards: Set<HomeDashboardCardId>,
    cards: List<HomeDashboardCardDefinition>,
    onClose: () -> Unit,
    onSave: (List<HomeDashboardCardId>, Set<HomeDashboardCardId>) -> Unit,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        HomeDashboardEditorContent(visibleCards, cards, onClose, onSave)
    }
}

@Composable
internal fun HomeDashboardEditorContent(
    visibleCards: Set<HomeDashboardCardId>,
    cards: List<HomeDashboardCardDefinition>,
    onClose: () -> Unit,
    onSave: (List<HomeDashboardCardId>, Set<HomeDashboardCardId>) -> Unit,
) {
    var order by rememberSaveable { mutableStateOf(ArrayList(cards.map { it.id })) }
    var shown by rememberSaveable { mutableStateOf(ArrayList(visibleCards)) }
    val definitions = cards.associateBy { it.id }

    JvyReorderFrame(
        title = stringResource(R.string.jvy_edit_home),
        onClose = onClose,
        onSave = { onSave(order.toList(), shown.toSet()) },
        secondaryAction = {
            JvyTextButton(onClick = {
                order = ArrayList(defaultHomeDashboardCards.map { it.id })
                shown = ArrayList(defaultVisibleHomeDashboardCards)
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.jvy_restore_defaults)) }
        },
    ) {
        Text(stringResource(R.string.jvy_home_reorder_instructions),
            Modifier.padding(horizontal = JvySpacing.PageGutter), style = JvyTypography.Supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column {
            order.forEachIndexed { index, id ->
                key(id) {
                    val card = definitions[id] ?: HomeDashboardCardDefinition(id)
                    val checkboxLabel = stringResource(R.string.jvy_show_home_card, card.label)
                    JvyReorderRow(
                        label = card.label,
                        canMoveUp = index > 0,
                        canMoveDown = index < order.lastIndex,
                        onMove = { offset -> order = ArrayList(moveHomeCard(order, id, offset)) },
                        leading = {
                            Checkbox(
                                checked = id in shown,
                                onCheckedChange = { shown = ArrayList(toggleHomeDashboardCard(shown.toSet(), id)) },
                                modifier = Modifier.semantics { contentDescription = checkboxLabel },
                            )
                        },
                    ) {
                        Text(card.label, Modifier.padding(vertical = JvySpacing.Related),
                            style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}
