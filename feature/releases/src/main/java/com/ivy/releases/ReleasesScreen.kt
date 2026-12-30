package com.ivy.releases

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTextButton
import com.ivy.design.system.JvyTopAppBar
import com.ivy.design.system.JvyTypography
import com.ivy.navigation.navigation
import com.ivy.ui.R

@Composable
fun ReleasesScreenImpl() {
    val viewModel: ReleasesViewModel = viewModel()
    val uiState = viewModel.uiState()
    val nav = navigation()

    ReleasesUi(
        uiState = uiState,
        onEvent = {
            viewModel.onEvent(it)
        },
        onBack = { nav.back() },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReleasesUi(
    uiState: ReleasesState,
    onEvent: (ReleasesEvent) -> Unit,
    onBack: () -> Unit,
) {
    val browser = LocalUriHandler.current
    Scaffold(
        topBar = {
            JvyTopAppBar(stringResource(R.string.releases), onBack)
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Group),
            contentPadding = PaddingValues(horizontal = JvySpacing.PageGutter, vertical = JvySpacing.Group),
        ) {
            content(
                releasesState = uiState,
                onEvent = onEvent
            )
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    GitHubButton {
                        browser.openUri("https://github.com/joravarsinghing/ivy-wallet")
                    }
                }
            }
        }
    }
}

private fun LazyListScope.content(
    releasesState: ReleasesState,
    onEvent: (ReleasesEvent) -> Unit
) {
    when (releasesState) {
        is ReleasesState.Error -> {
            item {
                ReleasesErrorState(
                    message = releasesState.errorMessage,
                    onClick = {
                        onEvent(ReleasesEvent.OnTryAgainClick)
                    }
                )
            }
        }

        is ReleasesState.Loading -> {
            item {
                Text(text = releasesState.loadingMessage)
            }
        }

        is ReleasesState.Success -> {
            items(releasesState.releasesInfo) {
                ReleaseInfoCard(releaseInfo = it)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReleaseInfoCard(
    releaseInfo: ReleaseInfo,
    modifier: Modifier = Modifier
) {
    val browser = LocalUriHandler.current

    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        onClick = {
            browser.openUri(releaseInfo.releaseUrl)
        }
    ) {
        Column(modifier = Modifier.padding(JvySpacing.ActionInset)) {
            ReleaseInfoRow(releaseInfo = releaseInfo)

            if (releaseInfo.releaseCommits.isNotEmpty()) {
                Spacer(Modifier.height(JvySpacing.Related))

                for (commit in releaseInfo.releaseCommits) {
                    Text(
                        text = commit,
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReleaseInfoRow(
    releaseInfo: ReleaseInfo,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight),
    ) {
        Text(releaseInfo.releaseName, style = JvyTypography.SectionTitle)
        Text(
            releaseInfo.releaseDate,
            style = JvyTypography.Supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReleasesErrorState(
    message: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.error
        )
        ElevatedButton(
            shape = JvyShapes.Control,
            onClick = onClick
        ) {
            Text(text = stringResource(R.string.try_again))
        }
    }
}

@Composable
private fun GitHubButton(
    onClick: () -> Unit
) {
    JvyTextButton(onClick = onClick) {
        Icon(
            painter = painterResource(id = R.drawable.github_logo),
            contentDescription = null,
        )
        Spacer(Modifier.width(JvySpacing.Related))
        Text("GitHub")
    }
}
