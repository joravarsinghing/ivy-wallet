package com.ivy.design.system

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.ui.R

@Composable
fun JvySectionHelp(
    @StringRes title: Int,
    @StringRes explanation: Int,
    @StringRes example: Int?,
    @StringRes why: Int,
    info: Boolean = false,
) = key(title) {
    var open by rememberSaveable { mutableStateOf(false) }
    val question = stringResource(title)
    IconButton(onClick = { open = true }) {
        Icon(if (info) Icons.Outlined.Info else Icons.AutoMirrored.Outlined.HelpOutline, question)
    }
    if (open) Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame(question, onClose = { open = false }) {
            Text(stringResource(explanation), style = JvyTypography.Body)
            example?.let { JvyHelpNote(it) }
            Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                Text(stringResource(R.string.help_why_it_matters), style = MaterialTheme.typography.titleSmall)
                JvyHelpNote(why)
            }
        }
    }
}

@Composable
fun JvyHelpNote(@StringRes message: Int, modifier: Modifier = Modifier) {
    Text(stringResource(message), modifier, style = JvyTypography.Supporting,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
