package com.ivy.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyFormDialogFrame
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.LocalJvyAccent
import com.ivy.design.system.ivyDarkColorScheme
import com.ivy.design.system.ivyLightColorScheme
import com.ivy.design.system.parseJvyAccent
import java.util.Locale

private val presets = listOf(
    R.string.accent_blue to "#487CCC",
    R.string.accent_teal to "#338E88",
    R.string.accent_violet to "#8964CE",
    R.string.accent_rose to "#C35D82",
    R.string.accent_amber to "#C58A35",
)

@Composable
internal fun AccentColorSetting(save: (String?) -> Unit) {
    val current = LocalJvyAccent.current
    var open by rememberSaveable { mutableStateOf(false) }
    JvyOutlinedButton({ open = true }, Modifier.padding(horizontal = JvySpacing.Group).fillMaxWidth()) {
        AccentSwatch(MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(JvySpacing.Related))
        Text(stringResource(R.string.accent_color))
    }
    if (open) AccentColorDialog(current, { open = false }) {
        save(it)
        open = false
    }
}

@Composable
private fun AccentColorDialog(current: Color?, close: () -> Unit, save: (String?) -> Unit) {
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        AccentColorEditor(current, close, save)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccentColorEditor(current: Color?, close: () -> Unit, save: (String?) -> Unit) {
    var draft by rememberSaveable { mutableStateOf(current?.let(::accentHex).orEmpty()) }
    val color = parseJvyAccent(draft)
    val invalid = draft.isNotBlank() && color == null
    val active = MaterialTheme.colorScheme
    val dark = active.background.luminance() < 0.5f
    val amoled = active.background == Color.Black
    val preview = remember(color, dark, amoled) {
        if (dark) ivyDarkColorScheme(amoled, color) else ivyLightColorScheme(color)
    }

    JvyFormDialogFrame(stringResource(R.string.accent_color), onClose = close, footer = {
        JvyButton(
            onClick = { save(color?.let(::accentHex)) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !invalid,
            colors = ButtonDefaults.buttonColors(containerColor = preview.primary, contentColor = preview.onPrimary),
        ) { Text(stringResource(R.string.accent_apply)) }
    }) {
        val chipColors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = preview.primaryContainer,
            selectedLabelColor = preview.onPrimaryContainer,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        ) {
            FilterChip(draft.isBlank(), { draft = "" }, { Text(stringResource(R.string.accent_default)) },
                Modifier.heightIn(min = JvySpacing.TouchTarget), colors = chipColors)
            presets.forEach { (label, hex) ->
                FilterChip(color == parseJvyAccent(hex), { draft = hex }, { Text(stringResource(label)) },
                    Modifier.heightIn(min = JvySpacing.TouchTarget),
                    leadingIcon = { AccentSwatch(checkNotNull(parseJvyAccent(hex))) }, colors = chipColors)
            }
        }
        OutlinedTextField(
            value = draft,
            onValueChange = { if (it.length <= 7) draft = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.accent_custom)) },
            placeholder = { Text("#487CCC") },
            shape = JvyShapes.Control,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrect = false),
            isError = invalid && draft.length >= 6,
            supportingText = { Text(stringResource(if (invalid && draft.length >= 6)
                R.string.accent_invalid else R.string.accent_help)) },
        )
    }
}

private fun accentHex(color: Color): String = String.format(Locale.ROOT, "#%06X", color.toArgb() and 0xFFFFFF)

@Composable
private fun AccentSwatch(color: Color) {
    Box(Modifier.size(JvySpacing.Group).background(color, CircleShape)
        .border(androidx.compose.ui.unit.Dp.Hairline, MaterialTheme.colorScheme.outline, CircleShape))
}
