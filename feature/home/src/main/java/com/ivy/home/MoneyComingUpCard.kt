package com.ivy.home

import com.ivy.ui.R as HelpStrings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.ivy.domain.usecase.cashflow.PlannedCashflowType
import com.ivy.legacy.utils.formatDateOnly
import com.ivy.design.system.FinancialVisibility
import com.ivy.design.system.JvyFinanceColors
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyWidgetDesign
import com.ivy.widget.home.HomeWidgetCardId
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.LocalFinancialVisibility
import com.ivy.design.system.financialText
import com.ivy.ui.money.formatDecimalMoney
import java.math.BigDecimal

@Composable
internal fun MoneyComingUpCard(
    state: MoneyComingUpState,
    currency: String,
    hideBalance: Boolean,
    modifier: Modifier = Modifier,
    hideIncome: Boolean = false,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val concealed = hideBalance || LocalFinancialVisibility.current.hidden

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = JvySpacing.PageGutter)
            .background(MaterialTheme.colorScheme.surfaceVariant, JvyShapes.Card)
            .testTag("money_coming_up_card"),
    ) {
        Row(Modifier.padding(horizontal = JvySpacing.Group), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (state.status == MoneyComingUpStatus.CONTENT) {
                            Modifier.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                                .clickable(role = Role.Button) { expanded = !expanded }
                        } else Modifier
                    )
                    .padding(vertical = JvySpacing.Group),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = HomeWidgetCardId.MONEY_COMING_UP.title,
                        style = JvyWidgetDesign.Title,
                    )
                    Spacer(Modifier.height(JvySpacing.Tight))
                    Text(
                        text = "Next 30 days",
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.status == MoneyComingUpStatus.CONTENT) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                    )
                }
            }

            com.ivy.design.system.JvySectionHelp(
                HelpStrings.string.help_forecast_title,
                HelpStrings.string.help_forecast_body,
                HelpStrings.string.help_forecast_example,
                HelpStrings.string.help_forecast_why,
                info = true,
            )
        }
        if (!concealed && state.status in listOf(MoneyComingUpStatus.EMPTY, MoneyComingUpStatus.CONTENT)) {
            if (!state.canEstimateSpendability) Message(stringResource(HelpStrings.string.jvy_forecast_partial))
            state.disclosures.forEach { Message(it) }
        }
        when (state.status) {
            MoneyComingUpStatus.LOADING -> Message("Loading forecast…")
            MoneyComingUpStatus.ERROR -> Message("Money coming up is unavailable")
            MoneyComingUpStatus.EMPTY -> {
                SummaryRow(
                    label = stringResource(HelpStrings.string.jvy_forecast_available_now),
                    amount = state.currentAvailable,
                    currency = currency,
                    hideBalance = concealed,
                )
                Message("Nothing is scheduled yet. Add a planned bill or income to improve this forecast.")
            }
            MoneyComingUpStatus.CONTENT -> {
                val stackedMetrics = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
                if (stackedMetrics) {
                    SummaryRow(
                        label = stringResource(HelpStrings.string.jvy_forecast_available_now),
                        amount = state.currentAvailable,
                        currency = currency,
                        hideBalance = concealed,
                    )
                    SummaryRow(
                        label = "Income",
                        amount = state.upcomingIncome,
                        currency = currency,
                        hideBalance = concealed || hideIncome,
                        amountColor = JvyFinanceColors.asset(),
                    )
                    SummaryRow(
                        label = "Expenses",
                        amount = state.upcomingExpenses,
                        currency = currency,
                        hideBalance = concealed,
                        amountColor = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = JvySpacing.Group, vertical = JvySpacing.Tight),
                        horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                    ) {
                        HomeWidgetMetric(
                            label = stringResource(HelpStrings.string.jvy_forecast_available_now),
                            value = hiddenValue(state.currentAvailable, currency, concealed),
                            valueColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        HomeWidgetMetric(
                            label = "Income",
                            value = hiddenValue(state.upcomingIncome, currency, concealed || hideIncome),
                            valueColor = JvyFinanceColors.asset(),
                            modifier = Modifier.weight(1f),
                        )
                        HomeWidgetMetric(
                            label = "Expenses",
                            value = hiddenValue(state.upcomingExpenses, currency, concealed),
                            valueColor = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                SummaryRow(
                    label = "Lowest balance",
                    amount = state.lowestProjectedAvailable,
                    currency = currency,
                    hideBalance = concealed,
                )
                if (expanded) {
                    Spacer(Modifier.height(JvySpacing.Tight))
                    Text(
                        modifier = Modifier.padding(horizontal = JvySpacing.Group),
                        text = "Events",
                        style = JvyTypography.Supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.events.forEach { event ->
                        EventRow(
                            event = event,
                            currency = currency,
                            hideBalance = concealed || (hideIncome && event.type == PlannedCashflowType.INCOME),
                        )
                    }
                }
            }
        }
        val shortfallDate = state.firstShortfallDate
        if (!concealed && shortfallDate != null) {
            val dateLabel = shortfallDate.formatDateOnly()
            Message(
                state.shortfallAccount?.let {
                    stringResource(HelpStrings.string.jvy_forecast_account_shortfall_date, dateLabel, it)
                } ?: stringResource(HelpStrings.string.jvy_forecast_shortfall_date, dateLabel),
            )
            SummaryRow("Projected shortfall", state.shortfall, currency, hideBalance = false,
                amountColor = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(JvySpacing.Group))
    }
}

@Composable
private fun hiddenValue(amount: BigDecimal, currency: String, hidden: Boolean): String =
    if (hidden) FinancialVisibility.REDACTED else financialText(formatDecimalMoney(amount, currency))

@Composable
private fun SummaryRow(
    label: String,
    amount: BigDecimal,
    currency: String,
    hideBalance: Boolean,
    amountColor: androidx.compose.ui.graphics.Color? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = JvySpacing.Group, vertical = JvySpacing.Tight),
        horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            modifier = Modifier.weight(1f),
            text = label,
            style = JvyTypography.Supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HiddenAwareAmount(
            amount = amount,
            currency = currency,
            hideBalance = hideBalance,
            color = amountColor ?: MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun EventRow(
    event: MoneyComingUpEvent,
    currency: String,
    hideBalance: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = JvySpacing.Group, vertical = JvySpacing.Tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = event.date.formatDateOnly(),
            style = JvyTypography.Supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(JvySpacing.Related))
        Text(
            modifier = Modifier.weight(1f),
            text = if (event.type == PlannedCashflowType.INCOME) "Income" else "Expense",
            style = JvyTypography.Body,
            color = MaterialTheme.colorScheme.onSurface,
        )
        HiddenAwareAmount(
            amount = event.amount,
            currency = currency,
            hideBalance = hideBalance,
            color = if (event.type == PlannedCashflowType.INCOME) JvyFinanceColors.asset() else MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun HiddenAwareAmount(
    amount: BigDecimal,
    currency: String,
    hideBalance: Boolean,
    color: androidx.compose.ui.graphics.Color,
) {
    Text(
        text = if (hideBalance) FinancialVisibility.REDACTED else financialText(formatDecimalMoney(amount, currency)),
        style = JvyTypography.AmountSmall,
        color = color,
    )
}

@Composable
private fun Message(text: String) {
    Text(
        modifier = Modifier.padding(horizontal = JvySpacing.Group),
        text = text,
        style = JvyTypography.Supporting,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
