package com.ivy.balance

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import com.ivy.domain.usecase.analytics.ContextCharts
import com.ivy.design.system.chart.JvyAnalyticsCard

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ivy.base.legacy.Theme
import com.ivy.legacy.IvyWalletPreview
import com.ivy.legacy.data.model.Month
import com.ivy.legacy.data.model.TimePeriod
import com.ivy.legacy.utils.format
import com.ivy.navigation.BalanceScreen
import com.ivy.navigation.navigation
import com.ivy.ui.R
import com.ivy.wallet.ui.theme.Gradient
import com.ivy.wallet.ui.theme.White
import com.ivy.wallet.ui.theme.components.BalanceRow
import com.ivy.wallet.ui.theme.components.IvyCircleButton
import com.ivy.wallet.ui.theme.components.IvyDividerLine
import com.ivy.wallet.ui.theme.modal.ChoosePeriodModal
import com.ivy.wallet.ui.theme.modal.ChoosePeriodModalData
import com.ivy.wallet.ui.theme.wallet.PeriodSelector

val FAB_BUTTON_SIZE = 56.dp

@Composable
fun BoxWithConstraintsScope.BalanceScreen(screen: BalanceScreen) {
    val viewModel: BalanceViewModel = viewModel()
    val uiState = viewModel.uiState()

    UI(
        state = uiState,
        onEvent = viewModel::onEvent
    )
}

@Composable
private fun BoxWithConstraintsScope.UI(
    state: BalanceState,
    onEvent: (BalanceEvent) -> Unit = {}
) {
    var choosePeriodModal: ChoosePeriodModalData? by remember { mutableStateOf(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        val nav = navigation()
        com.ivy.design.system.JvyScreenHeader(stringResource(R.string.jvy_balance_title), { nav.back() }, actions = {
            IconButton(onClick = {
                choosePeriodModal = ChoosePeriodModalData(period = state.period)
            }) {
                Icon(
                    Icons.Outlined.CalendarMonth,
                    contentDescription = stringResource(R.string.jvy_choose_period),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        })

        Spacer(Modifier.height(JvySpacing.Group))

        CurrentBalance(
            currency = state.baseCurrencyCode,
            currentBalance = state.currentBalance
        )

        Spacer(Modifier.height(JvySpacing.Related))

        IvyDividerLine(
            modifier = Modifier
                .padding(horizontal = JvySpacing.PageGutter)
        )

        Spacer(Modifier.height(JvySpacing.Group))

        BalanceAfterPlannedPayments(
            currency = state.baseCurrencyCode,
            currentBalance = state.currentBalance,
            plannedPaymentsAmount = state.plannedPaymentsAmount,
            balanceAfterPlannedPayments = state.balanceAfterPlannedPayments
        )

        Spacer(Modifier.height(JvySpacing.Group))

        val chart = remember(state.currentBalance, state.plannedPaymentsAmount, state.balanceAfterPlannedPayments, state.baseCurrencyCode, state.period) {
            ContextCharts.bridge("balance-projection", "Projected balance",
                "The selected period's existing planned-payment calculation. A projection, not a historical balance. No new assumptions or ledger entries are added.", state.baseCurrencyCode,
                ContextCharts.amount(state.currentBalance), ContextCharts.amount(state.balanceAfterPlannedPayments - state.currentBalance),
                ContextCharts.amount(state.balanceAfterPlannedPayments))
        }
        JvyAnalyticsCard(chart)

        Spacer(Modifier.height(JvySpacing.Related))

        Text(
            stringResource(R.string.jvy_balance_projection_note),
            Modifier.padding(horizontal = JvySpacing.PageGutter),
            style = JvyTypography.Supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(JvySpacing.Group))
    }

    ChoosePeriodModal(
        modal = choosePeriodModal,
        dismiss = {
            choosePeriodModal = null
        }
    ) {
        onEvent(BalanceEvent.OnSetPeriod(it))
    }
}

@Composable
private fun ColumnScope.CurrentBalance(
    currency: String,
    currentBalance: Double
) {
    Text(
        modifier = Modifier.align(Alignment.CenterHorizontally),
        text = stringResource(R.string.current_balance),
        style = JvyTypography.Label,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(Modifier.height(JvySpacing.Tight))

    Text(
        modifier = Modifier.align(Alignment.CenterHorizontally),
        text = com.ivy.design.system.financialText("${currentBalance.format(currency)} $currency"),
        style = JvyTypography.AmountLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun ColumnScope.BalanceAfterPlannedPayments(
    currency: String,
    currentBalance: Double,
    plannedPaymentsAmount: Double,
    balanceAfterPlannedPayments: Double
) {
    val colors = MaterialTheme.colorScheme
    val warning = com.ivy.design.system.LocalJvyWarningPalette.current
    val positive = plannedPaymentsAmount >= 0
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter),
        shape = JvyShapes.Card,
        color = colors.surfaceVariant,
    ) {
        Column(
            Modifier.padding(JvySpacing.Group),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(JvySpacing.Related),
        ) {
            Text(
                text = stringResource(R.string.balance_after_payments),
                style = JvyTypography.Label,
                color = warning.warning,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = com.ivy.design.system.financialText("${balanceAfterPlannedPayments.format(currency)} $currency"),
                    style = JvyTypography.AmountLarge,
                    color = colors.onSurface,
                )
                val plusSign = if (positive) "+" else ""
                Text(
                    text = com.ivy.design.system.financialText("$plusSign${plannedPaymentsAmount.format(2)} $currency"),
                    style = JvyTypography.Label,
                    color = if (positive) colors.secondary else colors.error,
                )
            }
            Text(
                stringResource(R.string.jvy_balance_planned_caption),
                style = JvyTypography.Supporting,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Preview
@Composable
private fun Preview(theme: Theme = Theme.LIGHT) {
    IvyWalletPreview(theme) {
        UI(
            state = BalanceState(
                period = TimePeriod(month = Month.monthsList().first()),
                baseCurrencyCode = "BGN",
                currentBalance = 9326.55,
                balanceAfterPlannedPayments = 8426.0,
                plannedPaymentsAmount = -900.55,
            )
        )
    }
}

/** For screenshot testing */
@Composable
fun BalanceScreenUiTest(isDark: Boolean) {
    val theme = when (isDark) {
        true -> Theme.DARK
        false -> Theme.LIGHT
    }
    Preview(theme)
}
