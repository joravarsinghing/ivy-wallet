package com.ivy.home

import com.ivy.design.system.JvySpacing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.ivy.design.system.FinancialVisibility
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.JvyWidgetDesign
import com.ivy.widget.home.HomeWidgetCardId
import com.ivy.design.system.LocalFinancialVisibility
import com.ivy.ui.money.formatDecimalMoney
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.ivy.design.api.LocalTimeConverter
import com.ivy.ui.R
import com.ivy.base.model.TransactionType
import com.ivy.navigation.PieChartStatisticScreen
import com.ivy.navigation.navigation
import com.ivy.wallet.ui.theme.toComposeColor
import java.math.BigDecimal

data class HomeSpendingBreakdownRow(
    val categoryId: String?,
    val label: String,
    val color: Int,
    val amount: BigDecimal,
    val percentage: BigDecimal,
)

data class HomeSpendingBreakdownState(
    val total: BigDecimal = BigDecimal.ZERO,
    val rows: List<HomeSpendingBreakdownRow> = emptyList(),
) {
    val hasSpending: Boolean get() = total.signum() > 0 && rows.isNotEmpty()
}

fun buildHomeSpendingBreakdown(
    rows: List<HomeSpendingBreakdownRow>,
    maxCategories: Int = 4,
): HomeSpendingBreakdownState {
    val positive = rows.filter { it.amount.signum() > 0 }.sortedByDescending { it.amount }
    val total = positive.fold(BigDecimal.ZERO) { sum, row -> sum + row.amount }
    if (total.signum() == 0) return HomeSpendingBreakdownState()

    val visible = positive.take(maxCategories).map { it.copy(percentage = percentOf(it.amount, total)) }
    val otherAmount = positive.drop(maxCategories).fold(BigDecimal.ZERO) { sum, row -> sum + row.amount }
    val finalRows = if (otherAmount.signum() > 0) {
        visible + HomeSpendingBreakdownRow(
            categoryId = null,
            label = "Other",
            color = 0xFF777777.toInt(),
            amount = otherAmount,
            percentage = percentOf(otherAmount, total),
        )
    } else visible
    return HomeSpendingBreakdownState(total = total, rows = finalRows)
}

private fun percentOf(amount: BigDecimal, total: BigDecimal): BigDecimal =
    amount.multiply(BigDecimal(100)).divide(total, 4, java.math.RoundingMode.HALF_UP)

@Composable
fun HomeSpendingBreakdownCard(
    state: HomeSpendingBreakdownState,
    currency: String,
    hideBalance: Boolean,
    modifier: Modifier = Modifier,
    dateWindow: HomeDateWindow? = null,
) {
    val nav = navigation()
    val converter = LocalTimeConverter.current
    val hidden = hideBalance || LocalFinancialVisibility.current.hidden
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = JvySpacing.PageGutter)
            .clip(com.ivy.design.system.JvyShapes.Card)
            .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = dateWindow != null, onClick = {
                dateWindow?.let { nav.navigateTo(PieChartStatisticScreen(type = TransactionType.EXPENSE,
                    filterExcluded = true, dateRange = it.navigationRange(converter), cashFlowOnly = true)) }
            })
            .semantics {
                role = Role.Button
                contentDescription = "View full expense breakdown chart"
            }
            .padding(JvySpacing.Group),
    ) {
        HomeCardHeading(heading = {
            Text(HomeWidgetCardId.SPENDING_BREAKDOWN.title, style = JvyWidgetDesign.Title)
        }, action = {
            if (dateWindow != null) Icon(Icons.Outlined.BarChart, null, tint = MaterialTheme.colorScheme.primary)
        })
        if (state.hasSpending) {
            Text(
                if (hidden) FinancialVisibility.REDACTED else formatDecimalMoney(state.total, currency),
                style = JvyWidgetDesign.Hero,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(JvyWidgetDesign.HeroGap))
        }
        Text(
            text = dateWindow?.let { stringResource(R.string.home_chart_range_caption, it.displayLabel()) }
                ?: stringResource(R.string.home_chart_range_loading),
            style = JvyWidgetDesign.Label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(JvySpacing.Group))

        if (!state.hasSpending) {
            Text(stringResource(R.string.home_spending_range_empty), style = JvyWidgetDesign.Label,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            if (!hidden) {
                val colors = state.rows.map { it.color.toComposeColor() }
                val other = state.rows.drop(4).firstOrNull()
                val remainder = other?.let { "Other: " + formatDecimalMoney(it.amount, currency) }
                Canvas(Modifier.fillMaxWidth().height(10.dp).clip(JvyShapes.Control).semantics {
                    if (remainder != null) contentDescription = remainder
                }) {
                    var offset = 0f
                    state.rows.forEachIndexed { index, row ->
                        val end = if (index == state.rows.lastIndex) size.width else
                            (offset + size.width * spendingBarFraction(row.percentage))
                                .coerceAtMost(size.width)
                        drawRect(colors[index], Offset(offset, 0f), Size(end - offset, size.height))
                        offset = end
                    }
                }
                Spacer(Modifier.height(JvySpacing.Related))
            }
            Column(verticalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                state.rows.take(4).chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                        pair.forEach { row ->
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                                Box(Modifier.padding(top = 6.dp).size(8.dp).background(row.color.toComposeColor(), CircleShape))
                                Column(Modifier.weight(1f)) {
                                    Text(row.label, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurface)
                                    if (!hidden) Text(formatDecimalMoney(row.amount, currency), style = JvyTypography.AmountSmall,
                                        color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

internal fun spendingBarFraction(percentage: BigDecimal): Float =
    percentage.divide(BigDecimal("100")).toFloat().coerceIn(0f, 1f)
