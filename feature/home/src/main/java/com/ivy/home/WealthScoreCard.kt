package com.ivy.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import com.ivy.domain.usecase.financialhealth.WealthScore
import com.ivy.domain.usecase.financialhealth.WealthScoreBand
import com.ivy.ui.money.formatDecimalMoney
import java.math.BigDecimal

@Composable
internal fun wealthScoreColor(band: WealthScoreBand): Color = when (band) {
    WealthScoreBand.NEEDS_ATTENTION -> MaterialTheme.colorScheme.error
    WealthScoreBand.BALANCED -> MaterialTheme.colorScheme.onSurface
    WealthScoreBand.GOOD -> MaterialTheme.colorScheme.secondary
}

@Composable
internal fun wealthScoreBandLabel(band: WealthScoreBand): String = stringResource(
    when (band) {
        WealthScoreBand.NEEDS_ATTENTION -> R.string.financial_health_wealth_needs_attention
        WealthScoreBand.BALANCED -> R.string.financial_health_wealth_balanced
        WealthScoreBand.GOOD -> R.string.financial_health_wealth_good
    },
)

@Composable
internal fun WealthScoreScale(score: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val band = WealthScore(score = score.coerceIn(1, 10)).band
    val description = stringResource(
        R.string.financial_health_wealth_scale_description,
        score.coerceIn(1, 10),
        wealthScoreBandLabel(band),
    )
    Row(
        modifier.fillMaxWidth().semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(JvySpacing.Tight),
    ) {
        (1..10).forEach { value ->
            val zone = when {
                value <= 4 -> colors.error
                value == 5 -> colors.onSurface
                else -> colors.secondary
            }
            Box(
                Modifier.weight(1f).height(8.dp).clip(JvyShapes.Marker).background(
                    if (value <= score) zone else colors.outlineVariant,
                ),
            )
        }
    }
}

/**
 * One automatic 1-10 summary used in Financial health and on the optional Home card.
 * Income/spending records are the base input; net worth adjusts the baseline by one point.
 */
@Composable
internal fun WealthScoreSummary(
    score: WealthScore,
    currency: String,
    hidden: Boolean,
    modifier: Modifier = Modifier,
    showAmounts: Boolean = true,
    showTitle: Boolean = true,
) {
    val accent = wealthScoreColor(score.band)
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
    ) {
        if (showTitle) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                stringResource(R.string.financial_health_wealth_title),
                modifier = Modifier.weight(1f),
                style = JvyTypography.SectionTitle,
            )
            Text(
                wealthScoreBandLabel(score.band),
                style = JvyTypography.Label,
                color = accent,
            )
        }
        if (hidden) {
            Text(
                stringResource(R.string.financial_health_wealth_hidden),
                style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        Row(verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
            Text(
                stringResource(R.string.financial_health_wealth_score, score.score),
                style = JvyTypography.Amount,
                color = accent,
            )
            if (!showTitle) {
                Text(
                    wealthScoreBandLabel(score.band),
                    modifier = Modifier.weight(1f),
                    style = JvyTypography.Label,
                    color = accent,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                )
            } else if (score.tentative) {
                Text(
                    stringResource(R.string.financial_health_wealth_tentative),
                    modifier = Modifier.weight(1f),
                    style = JvyTypography.Label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                )
            }
        }
        WealthScoreScale(score.score)
        Text(
            score.basis,
            style = JvyTypography.Supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (showAmounts) {
            val rows = mutableListOf<Pair<String, String>>()
            if (score.hasIncomeData) {
                rows += stringResource(R.string.financial_health_wealth_income) to
                    formatDecimalMoney(score.monthlyIncome, currency)
            }
            if (score.hasExpenseData) {
                rows += stringResource(R.string.financial_health_wealth_spending) to
                    formatDecimalMoney(score.monthlyExpenses, currency)
            }
            score.netWorth?.let { netWorth ->
                rows += stringResource(R.string.financial_health_wealth_net_worth) to
                    formatDecimalMoney(netWorth, currency)
            }
            rows.forEach { (label, value) ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        label,
                        modifier = Modifier.weight(1f),
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        value,
                        style = JvyTypography.AmountSmall,
                    )
                }
            }
        }
    }
}
