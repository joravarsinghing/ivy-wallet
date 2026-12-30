package com.ivy.design.system

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp

/** Planning pages share one back location, action shape and restrained empty-state hierarchy. */
val LocalJvyRootDestination = compositionLocalOf { false }

val LocalJvyBottomOverlay = compositionLocalOf { 0.dp }

@Composable
// Preserve the established positional subtitle/backModifier API for callers.
@Suppress("ComposeParameterOrder")
fun JvyScreenHeader(title: String, onBack: (() -> Unit)?, subtitle: String? = null, backModifier: Modifier = Modifier,
                    horizontalPadding: Dp = JvySpacing.PageGutter,
                    backEnabled: Boolean = true,
                    showBackAtRoot: Boolean = false,
                    titleStyle: androidx.compose.ui.text.TextStyle = JvyTypography.PageTitle,
                    actions: @Composable RowScope.() -> Unit = {}) {
    val back = onBack.takeUnless { LocalJvyRootDestination.current && !showBackAtRoot }
    val largeText = LocalDensity.current.fontScale > 1.3f && back != null
    // Paint the full header, including its gutters, when pinned above scrolling content.
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
        .padding(horizontal = horizontalPadding, vertical = JvySpacing.ActionInset)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (back != null) JvyBackButton(back, backModifier,
                tint = MaterialTheme.colorScheme.onBackground, enabled = backEnabled)
            if (largeText) Spacer(Modifier.weight(1f)) else {
                if (back != null) Spacer(Modifier.width(JvySpacing.Related))
                Column(Modifier.weight(1f)) {
                    Text(title, style = titleStyle, color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.semantics { heading() })
                    subtitle?.let { Text(it, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            actions()
        }
        if (largeText) {
            Spacer(Modifier.height(JvySpacing.Related))
            Text(title, style = titleStyle, color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() })
            subtitle?.let { Text(it, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
fun JvyPrimaryAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
        JvyButton(onClick, Modifier.padding(horizontal = JvySpacing.PageGutter, vertical = JvySpacing.ActionInset).fillMaxWidth(), enabled = enabled) { Text(label) }
    }
}

@Composable
fun JvyEmptyState(title: String, description: String, icon: ImageVector,
                  modifier: Modifier = Modifier,
                  actionLabel: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(JvySpacing.Section), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Group)) {
        Surface(shape = JvyShapes.Control, color = MaterialTheme.colorScheme.secondaryContainer) {
            Icon(icon, null, Modifier.padding(16.dp).size(24.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Text(title, style = JvyTypography.SectionTitle, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        Text(description, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
        actionLabel?.let { JvyButton(onAction) { Text(it) } }
    }
}
