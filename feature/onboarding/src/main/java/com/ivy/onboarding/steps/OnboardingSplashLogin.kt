package com.ivy.onboarding.steps

import com.ivy.design.system.JvySpacing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyIcons
import com.ivy.design.system.JvyLogo
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvyTypography
import com.ivy.onboarding.OnboardingState
import com.ivy.ui.R

/** First run welcome: starts a fresh wallet or restores a backup. */
@Composable
fun BoxWithConstraintsScope.OnboardingSplashLogin(
    onboardingState: OnboardingState,
    onSkip: () -> Unit,
    onRestore: () -> Unit = {},
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            Modifier.fillMaxSize().systemBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = JvySpacing.PageGutter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(JvySpacing.Section))
                    Box(
                        Modifier.size(88.dp).clip(JvyShapes.Card)
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, JvyShapes.Card),
                        contentAlignment = Alignment.Center,
                    ) {
                        JvyLogo(Modifier.size(56.dp))
                    }
                    Spacer(Modifier.height(JvySpacing.Group))
                    Text(
                        stringResource(R.string.jvy_onboarding_welcome_title),
                        style = JvyTypography.PageTitle,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(Modifier.height(JvySpacing.Related))
                    Text(
                        stringResource(R.string.jvy_onboarding_welcome_subtitle),
                        style = JvyTypography.Body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(JvySpacing.Group))
                    WelcomeIllustration()
                    Spacer(Modifier.height(JvySpacing.Group))
                    WelcomeFeature(
                        Icons.Outlined.AccountBalanceWallet,
                        stringResource(R.string.jvy_onboarding_record_title),
                        stringResource(R.string.jvy_onboarding_record_body),
                    )
                    WelcomeFeature(
                        Icons.Outlined.EventNote,
                        stringResource(R.string.jvy_onboarding_plan_title),
                        stringResource(R.string.jvy_onboarding_plan_body),
                    )
                    WelcomeFeature(
                        JvyIcons.HealthShield,
                        stringResource(R.string.jvy_onboarding_private_title),
                        stringResource(R.string.jvy_onboarding_private_body),
                    )
                    Spacer(Modifier.height(JvySpacing.Related))
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter),
                    verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                ) {
                    JvyButton(onSkip, Modifier.fillMaxWidth(), enabled = onboardingState != OnboardingState.SPLASH) {
                        Text(stringResource(R.string.jvy_onboarding_get_started))
                    }
                    JvyOutlinedButton(onRestore, Modifier.fillMaxWidth(),
                        enabled = onboardingState != OnboardingState.SPLASH) {
                        Text(stringResource(R.string.jvy_onboarding_restore_backup))
                    }
                    Text(
                        stringResource(R.string.jvy_onboarding_welcome_legal),
                        Modifier.fillMaxWidth().padding(bottom = JvySpacing.ActionInset),
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeIllustration() {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.width(228.dp).height(124.dp).clip(JvyShapes.Card)
                .background(colors.primaryContainer),
        )
        Box(
            Modifier.padding(start = 36.dp, top = 26.dp).width(220.dp).height(118.dp)
                .clip(JvyShapes.Card).background(colors.secondaryContainer),
        )
        Column(
            Modifier.width(200.dp).height(112.dp).clip(JvyShapes.Card)
                .background(colors.surface)
                .border(1.dp, colors.outlineVariant, JvyShapes.Card)
                .padding(JvySpacing.Group),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Group)) {
                Icon(Icons.Outlined.AccountBalanceWallet, null, tint = colors.primary, modifier = Modifier.size(24.dp))
                Icon(Icons.Outlined.EventNote, null, tint = colors.primary, modifier = Modifier.size(24.dp))
                Icon(JvyIcons.HealthShield, null, tint = colors.primary, modifier = Modifier.size(24.dp))
            }
            Text(
                stringResource(R.string.jvy_onboarding_track_plan_protect),
                style = JvyTypography.Supporting,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WelcomeFeature(icon: ImageVector, title: String, body: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = JvySpacing.Related),
        horizontalArrangement = Arrangement.spacedBy(JvySpacing.Group),
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
            Text(title, style = JvyTypography.StrongRow, color = MaterialTheme.colorScheme.onBackground)
            Text(body, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
