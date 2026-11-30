package com.ivy.design.system

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun JvySectionHelp(
    section: String,
    explanation: String,
    example: String,
    nextAction: String,
    linkLabel: String? = null,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (linkLabel == null) {
        IconButton({ open = true }) { Icon(Icons.Outlined.HelpOutline, "Help with $section") }
    } else JvyTextButton({ open = true }) { Text(linkLabel) }
    if (open) Dialog({ open = false }, DialogProperties(usePlatformDefaultWidth = false)) {
        JvyFormDialogFrame("Help with $section", onClose = { open = false }, footer = {
            JvyButton({ open = false }, Modifier.fillMaxWidth()) { Text("Got it") }
        }) {
            Text(explanation)
            Text("Example", style = JvyTypography.SectionTitle)
            Text(example)
            Text(nextAction, style = JvyTypography.Supporting)
        }
    }
}
