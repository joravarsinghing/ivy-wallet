package com.ivy.disclaimer

import com.ivy.design.system.JvySpacing
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ivy.disclaimer.composables.AcceptTermsText
import com.ivy.disclaimer.composables.AgreeButton
import com.ivy.disclaimer.composables.AgreementCheckBox
import com.ivy.disclaimer.composables.DisclaimerTopAppBar
import com.ivy.navigation.screenScopedViewModel
import com.ivy.navigation.navigation
import com.ivy.ui.component.OpenSourceCard

@Composable
fun DisclaimerScreenImpl() {
    val viewModel: DisclaimerViewModel = screenScopedViewModel()
    val viewState = viewModel.uiState()
    val nav = navigation()
    DisclaimerScreenUi(viewState = viewState, onEvent = viewModel::onEvent,
        onBack = if (nav.backStackEmpty()) null else ({ nav.onBackPressed(); Unit }))
}

@Composable
fun DisclaimerScreenUi(
    viewState: DisclaimerViewState,
    onEvent: (DisclaimerViewEvent) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            DisclaimerTopAppBar(onBack)
        },
        content = { innerPadding ->
            Content(
                modifier = Modifier.padding(innerPadding),
                viewState = viewState,
                onEvent = onEvent,
            )
        }
    )
}

@Composable
private fun Content(
    viewState: DisclaimerViewState,
    onEvent: (DisclaimerViewEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.padding(horizontal = JvySpacing.Group)
    ) {
        item {
            OpenSourceCard()
        }
        item {
            Spacer(modifier = Modifier.height(12.dp))
            AcceptTermsText()
        }
        itemsIndexed(items = viewState.checkboxes) { index, item ->
            Spacer(modifier = Modifier.height(8.dp))
            AgreementCheckBox(
                viewState = item,
                onClick = {
                    onEvent(DisclaimerViewEvent.OnCheckboxClick(index))
                }
            )
        }
        item {
            Spacer(modifier = Modifier.height(12.dp))
            AgreeButton(
                enabled = viewState.agreeButtonEnabled,
            ) { onEvent(DisclaimerViewEvent.OnAgreeClick) }
        }
        item {
            // To ensure proper scrolling
            Spacer(modifier = Modifier.height(48.dp))
        }
    }
}
