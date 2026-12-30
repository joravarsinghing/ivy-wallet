package com.ivy.features

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.ui.testing.JvyAdaptivePreviewTest
import com.ivy.ui.testing.JvyPreviewWindow
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class FeaturesPaparazziTest(@TestParameter window: JvyPreviewWindow) : JvyAdaptivePreviewTest(window) {
    @Test
    fun featureGroups() = render {
        FeaturesUi(
            FeaturesUiState(
                persistentListOf(
                    FeatureItemViewState.FeatureHeaderViewState("Account"),
                    FeatureItemViewState.FeatureToggleViewState(
                        "compact-accounts", "Compact account cards", false, "Show smaller cards on Accounts",
                    ),
                    FeatureItemViewState.FeatureToggleViewState(
                        "hide-account-total", "Hide account total balance", false, "Hide the total balance on Accounts",
                    ),
                    FeatureItemViewState.FeatureHeaderViewState("Category"),
                    FeatureItemViewState.FeatureToggleViewState(
                        "search-categories", "Search within categories", true, "Display a search bar on Categories",
                    ),
                ),
            ),
            onEvent = {},
            onBack = {},
        )
    }
}
