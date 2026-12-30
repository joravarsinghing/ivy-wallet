package com.ivy.features

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvySwitch
import com.ivy.design.system.JvyTopAppBar
import com.ivy.design.system.JvyTypography
import com.ivy.navigation.navigation
import com.ivy.navigation.screenScopedViewModel
import kotlinx.collections.immutable.ImmutableList

@Composable
fun FeaturesScreenImpl(
    viewModel: FeaturesViewModel = screenScopedViewModel()
) {
    val nav = navigation()
    FeaturesUi(
        uiState = viewModel.uiState(),
        onEvent = viewModel::onEvent,
        onBack = { nav.back() },
    )
}

@Composable
internal fun FeaturesUi(
    uiState: FeaturesUiState,
    onEvent: (FeaturesUiEvent) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            JvyTopAppBar("Features", onBack)
        },
        content = { innerPadding ->
            Content(
                modifier = Modifier.padding(innerPadding),
                items = uiState.featureItemViewStates,
                onToggleFeature = {
                    onEvent(FeaturesUiEvent.ToggleFeature(it))
                }
            )
        }
    )
}

@Composable
private fun Content(
    items: ImmutableList<FeatureItemViewState>,
    onToggleFeature: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            horizontal = JvySpacing.PageGutter,
            vertical = JvySpacing.Related,
        ),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)
    ) {
        items(items) { item ->
            when (item) {
                is FeatureItemViewState.FeatureHeaderViewState -> {
                    FeatureSectionDivider(text = item.name)
                }

                is FeatureItemViewState.FeatureToggleViewState -> {
                    FeatureRow(
                        feature = item,
                        onToggleClick = { onToggleFeature(item.key) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FeatureRow(
    feature: FeatureItemViewState.FeatureToggleViewState,
    onToggleClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(JvyShapes.Control)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .toggleable(value = feature.enabled, role = Role.Switch, onValueChange = { onToggleClick() })
            .padding(horizontal = JvySpacing.ActionInset, vertical = JvySpacing.Tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
            Text(feature.name, style = JvyTypography.Label)
            if (feature.description != null) {
                Text(
                    text = feature.description,
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(JvySpacing.Related))
        JvySwitch(checked = feature.enabled, onCheckedChange = null)
    }
}

@Composable
private fun FeatureSectionDivider(
    text: String,
) {
    Column {
        Spacer(Modifier.height(JvySpacing.Related))

        Text(
            text = text,
            style = JvyTypography.Label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
