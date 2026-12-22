package com.ivy.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.LocalFinancialVisibility
import com.ivy.domain.usecase.financialhealth.SafetyNetSnapshot
import com.ivy.ui.money.formatDecimalMoney
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
internal fun SafetyNetHomeCard(
    snapshot: SafetyNetSnapshot?,
    hideBalance: Boolean,
    open: () -> Unit,
) {
    val hidden = hideBalance || LocalFinancialVisibility.current.hidden
    Surface(
        onClick = open,
        modifier = Modifier.fillMaxWidth().padding(
            start = JvySpacing.PageGutter, end = JvySpacing.PageGutter, top = JvySpacing.Group,
        ),
        shape = JvyShapes.Card,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            Modifier.padding(JvySpacing.Group),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        ) {
            Text(stringResource(R.string.financial_health_safety_net_title), style = JvyTypography.SectionTitle)
            when {
                hidden -> Text(
                    stringResource(R.string.financial_health_safety_net_hidden),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                snapshot == null -> Text(
                    stringResource(R.string.financial_health_safety_net_unavailable),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                !snapshot.target.hasTarget -> Text(
                    stringResource(
                        if (!snapshot.hasEssentialCategories) R.string.financial_health_safety_net_choose_categories
                        else R.string.financial_health_safety_net_need_months,
                    ),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                else -> {
                    val target = snapshot.target
                    val coverage = target.coverageMonths?.setScale(1, RoundingMode.HALF_UP)?.toPlainString() ?: "0.0"
                    Text(
                        stringResource(R.string.financial_health_safety_net_coverage, coverage, target.targetMonths),
                        style = JvyTypography.AmountSmall,
                    )
                    LinearProgressIndicator(
                        progress = target.progressFraction ?: 0f,
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surface,
                    )
                    val remaining = target.remainingAmount ?: BigDecimal.ZERO
                    Text(
                        if (remaining.signum() == 0) stringResource(R.string.financial_health_safety_net_target_met)
                        else stringResource(R.string.financial_health_safety_net_remaining, formatDecimalMoney(remaining, target.currency)),
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                stringResource(com.ivy.home.R.string.financial_health_home_review_safety_net),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
