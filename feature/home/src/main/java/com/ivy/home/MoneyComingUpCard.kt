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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.domain.usecase.cashflow.PlannedCashflowType
import com.ivy.legacy.utils.formatDateOnly
import com.ivy.design.system.JvyFinanceColors
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import com.ivy.wallet.ui.theme.wallet.AmountCurrencyB1
import java.math.BigDecimal

@Composable
internal fun MoneyComingUpCard(
    state: MoneyComingUpState,
    currency: String,
    hideBalance: Boolean,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = JvySpacing.PageGutter)
            .background(UI.colors.medium, JvyShapes.Card)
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
                        text = "Money coming up",
                        style = JvyTypography.SectionTitle,
                    )
                    Spacer(Modifier.height(JvySpacing.Tight))
                    Text(
                        text = "Next 30 days",
                        style = UI.typo.c.style(
                            color = UI.colors.gray,
                            fontWeight = FontWeight.Medium,
                        ),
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
        when (state.status) {
            MoneyComingUpStatus.LOADING -> Message("Loading forecast…")
            MoneyComingUpStatus.ERROR -> Message("Money coming up is unavailable")
            MoneyComingUpStatus.EMPTY -> {
                SummaryRow(
                    label = "Available after money set aside",
                    amount = state.currentAvailable,
                    currency = currency,
                    hideBalance = hideBalance,
                )
                Message("Nothing is scheduled yet. Add a planned bill or income to improve this forecast.")
            }
            MoneyComingUpStatus.CONTENT -> {
                SummaryRow(
                    label = "Income",
                    amount = state.upcomingIncome,
                    currency = currency,
                    hideBalance = hideBalance,
                    amountColor = JvyFinanceColors.asset(),
                )
                SummaryRow(
                    label = "Expenses",
                    amount = state.upcomingExpenses,
                    currency = currency,
                    hideBalance = hideBalance,
                    amountColor = MaterialTheme.colorScheme.error,
                )
                SummaryRow(
                    label = "Lowest balance",
                    amount = state.lowestProjectedAvailable,
                    currency = currency,
                    hideBalance = hideBalance,
                )
                if (state.shortfall.signum() > 0) {
                    SummaryRow(
                        label = "Projected shortfall",
                        amount = state.shortfall,
                        currency = currency,
                        hideBalance = hideBalance,
                        amountColor = MaterialTheme.colorScheme.error,
                    )
                }
                if (expanded) {
                    Spacer(Modifier.height(JvySpacing.Tight))
                    Text(
                        modifier = Modifier.padding(horizontal = JvySpacing.Group),
                        text = "Events",
                        style = UI.typo.c.style(
                            color = UI.colors.gray,
                            fontWeight = FontWeight.ExtraBold,
                        ),
                    )
                    state.events.forEach { event ->
                        EventRow(
                            event = event,
                            currency = currency,
                            hideBalance = hideBalance,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(JvySpacing.Group))
    }
}

@Composable
private fun SummaryRow(
    label: String,
    amount: BigDecimal,
    currency: String,
    hideBalance: Boolean,
    amountColor: androidx.compose.ui.graphics.Color = UI.colors.pureInverse,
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
            style = UI.typo.b2.style(fontWeight = FontWeight.Medium),
        )
        HiddenAwareAmount(
            amount = amount,
            currency = currency,
            hideBalance = hideBalance,
            color = amountColor,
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
            style = UI.typo.c.style(color = UI.colors.gray),
        )
        Spacer(Modifier.width(JvySpacing.Related))
        Text(
            modifier = Modifier.weight(1f),
            text = if (event.type == PlannedCashflowType.INCOME) "Income" else "Expense",
            style = UI.typo.b2.style(fontWeight = FontWeight.Medium),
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
    if (hideBalance) {
        Text(
            text = "••••",
            style = UI.typo.b2.style(
                color = color,
                fontWeight = FontWeight.ExtraBold,
            ),
        )
    } else {
        AmountCurrencyB1(
            amount = amount.toDouble(),
            currency = currency,
            textColor = color,
            amountFontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun Message(text: String) {
    Text(
        modifier = Modifier.padding(horizontal = JvySpacing.Group),
        text = text,
        style = UI.typo.b2.style(
            color = UI.colors.gray,
            fontWeight = FontWeight.Medium,
        ),
    )
}
