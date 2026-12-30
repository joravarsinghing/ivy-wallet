package com.ivy.releases

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.ui.testing.JvyAdaptivePreviewTest
import com.ivy.ui.testing.JvyPreviewWindow
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class ReleasesPaparazziTest(@TestParameter window: JvyPreviewWindow) : JvyAdaptivePreviewTest(window) {
    @Test
    fun releaseHistory() = render {
        ReleasesUi(
            ReleasesState.Success(
                persistentListOf(
                    ReleaseInfo(
                        "v0.9.8", "https://github.com/joravarsinghing/ivy-wallet/releases", "Dec 26, 2026",
                        persistentListOf("Widget reliability fixes, Home card polish and background transparency controls."),
                    ),
                    ReleaseInfo(
                        "v0.9.7", "https://github.com/joravarsinghing/ivy-wallet/releases", "Dec 26, 2026",
                        persistentListOf("Adaptive Home widgets and widget picker previews."),
                    ),
                ),
            ),
            onEvent = {},
            onBack = {},
        )
    }
}
