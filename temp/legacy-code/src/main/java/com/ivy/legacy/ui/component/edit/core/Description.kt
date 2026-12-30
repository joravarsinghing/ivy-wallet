package com.ivy.legacy.ui.component.edit.core

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import com.ivy.legacy.IvyWalletComponentPreview
import com.ivy.ui.R

@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Composable
fun Description(
    description: String?,
    onAddDescription: () -> Unit,
    onEditDescription: (String) -> Unit
) {
    val note = description?.takeIf { it.isNotBlank() }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter),
        shape = JvyShapes.Control,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            Modifier.clickable(role = Role.Button) {
                if (note == null) onAddDescription() else onEditDescription(note)
            }.heightIn(min = JvySpacing.TouchTarget).padding(JvySpacing.ActionInset),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight),
        ) {
            Text(stringResource(R.string.description), style = JvyTypography.Label,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(note ?: stringResource(R.string.add_description), Modifier.testTag("trn_description"),
                style = JvyTypography.Body)
        }
    }
}

@Preview
@Composable
private fun PreviewDescription_Empty() {
    IvyWalletComponentPreview {
        Description(
            description = null,
            onAddDescription = {}
        ) {
        }
    }
}

@Preview
@Composable
private fun PreviewDescription_withText() {
    IvyWalletComponentPreview {
        Description(
            description = "This is my sample description.",
            onAddDescription = {}
        ) {
        }
    }
}
