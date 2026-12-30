package com.ivy.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.ivy.design.system.JvyButton
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvySectionHelp
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvyTextButton
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.jvyFilterChipColors
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.LocalFinancialVisibility
import com.ivy.design.system.financialText
import com.ivy.ui.R as HelpStrings
import com.ivy.ui.money.formatDecimalMoney
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

private val safetyNetChoices = listOf(3, 6, 12)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SafetyNetCard(
    state: GoalScreenState,
    onEvent: (GoalsScreenEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val snapshot = state.safetyNet ?: return
    val target = snapshot.target
    val hidden = LocalFinancialVisibility.current.hidden
    val emergencyGoal = state.goals.firstOrNull { it.type == GoalType.EMERGENCY_FUND }
    var showCategories by rememberSaveable { mutableStateOf(snapshot.essentialCategoryIds.isEmpty()) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = JvyShapes.Card,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(JvySpacing.Group),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.safety_net_title),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = JvyTypography.SectionTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                JvySectionHelp(
                    HelpStrings.string.help_safety_net_title,
                    HelpStrings.string.help_safety_net_body,
                    HelpStrings.string.help_safety_net_example,
                    HelpStrings.string.help_safety_net_why,
                    info = true,
                )
            }

            if (snapshot.hasEssentialCategories || target.hasTarget) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                    safetyNetChoices.forEach { months ->
                        FilterChip(
                            selected = target.targetMonths == months,
                            onClick = { onEvent(GoalsScreenEvent.SetSafetyNetMonths(months)) },
                            enabled = !state.saving,
                            shape = JvyShapes.Control,
                            colors = jvyFilterChipColors(),
                            label = { Text(stringResource(R.string.safety_net_months_choice, months)) },
                        )
                    }
                }
            }

            if (hidden) {
                Text(
                    stringResource(R.string.safety_net_hidden),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (!target.hasTarget) {
                Text(
                    stringResource(
                        if (!snapshot.hasPostedHistory) R.string.safety_net_no_categories
                        else R.string.safety_net_need_months,
                    ),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val expectedTarget = target.targetAmount ?: BigDecimal.ZERO
                val coverage = target.coverageMonths?.setScale(1, RoundingMode.HALF_UP)?.toPlainString() ?: "0.0"
                Text(
                    stringResource(R.string.safety_net_coverage, coverage, target.targetMonths),
                    style = JvyTypography.AmountSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                ProgressTrack(target.progressFraction ?: 0f, MaterialTheme.colorScheme.secondary)
                val remaining = target.remainingAmount ?: BigDecimal.ZERO
                Text(
                    if (remaining.signum() == 0) stringResource(R.string.safety_net_target_met)
                    else stringResource(R.string.safety_net_remaining, formatDecimalMoney(remaining, target.currency)),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val monthly = target.monthlyEssentialBaseline ?: BigDecimal.ZERO
                val basis = when {
                    target.usedConfirmedOverride -> stringResource(
                        R.string.safety_net_override_basis, formatDecimalMoney(monthly, target.currency),
                    )
                    target.includesCurrentMonth -> stringResource(
                        R.string.safety_net_current_month_basis, formatDecimalMoney(monthly, target.currency),
                    )
                    target.usedAllSpendingFallback -> stringResource(
                        R.string.safety_net_all_spending_basis,
                        formatDecimalMoney(monthly, target.currency),
                        target.monthsUsed,
                    )
                    else -> stringResource(
                        R.string.safety_net_average_basis,
                        formatDecimalMoney(monthly, target.currency),
                        target.monthsUsed,
                    )
                }
                Text(basis, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (target.tentative) Text(
                    stringResource(R.string.safety_net_tentative),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    financialText(stringResource(R.string.safety_net_target, formatDecimalMoney(expectedTarget, target.currency))),
                    style = JvyTypography.Supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when {
                    emergencyGoal == null -> JvyButton(
                        onClick = {
                            onEvent(GoalsScreenEvent.GoalCreated(
                                Goal(
                                    name = "Safety net",
                                    type = GoalType.EMERGENCY_FUND,
                                    targetAmount = expectedTarget.toDouble(),
                                    currency = state.baseCurrency,
                                ),
                            ))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.saving,
                    ) { Text(stringResource(R.string.safety_net_create_goal)) }

                    abs(emergencyGoal.targetAmount - expectedTarget.toDouble()) >= 0.01 -> JvyOutlinedButton(
                        onClick = {
                            onEvent(GoalsScreenEvent.GoalUpdated(
                                emergencyGoal.copy(targetAmount = expectedTarget.toDouble()),
                            ))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.saving,
                    ) { Text(financialText(stringResource(R.string.safety_net_update_target, formatDecimalMoney(expectedTarget, target.currency)))) }

                    else -> Text(
                        stringResource(R.string.safety_net_goal_matches),
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            if (!hidden) {
                if (state.categories.isEmpty()) {
                    if (!snapshot.hasEssentialCategories) Text(
                        stringResource(R.string.safety_net_record_categories),
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    JvyTextButton(
                        onClick = { showCategories = !showCategories },
                        enabled = !state.saving,
                    ) {
                        Text(
                            when {
                                showCategories -> stringResource(R.string.safety_net_done_categories)
                                snapshot.essentialCategoryIds.isNotEmpty() -> stringResource(
                                    R.string.safety_net_essential_count,
                                    snapshot.essentialCategoryIds.size,
                                )
                                else -> stringResource(R.string.safety_net_essential_categories)
                            },
                        )
                    }
                    if (showCategories) {
                        Text(
                            stringResource(R.string.safety_net_categories_help),
                            style = JvyTypography.Supporting,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                            state.categories.forEach { category ->
                                val selected = category.id in snapshot.essentialCategoryIds
                                FilterChip(
                                    selected = selected,
                                    onClick = { onEvent(GoalsScreenEvent.ToggleEssentialCategory(category.id)) },
                                    enabled = !state.saving,
                                    shape = JvyShapes.Control,
                                    colors = jvyFilterChipColors(),
                                    label = { Text(category.name) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
