package com.ivy.planned.list

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.ivy.domain.usecase.analytics.ContextCharts
import com.ivy.design.system.chart.JvyAnalyticsCard
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ivy.base.model.TransactionType
import com.ivy.data.model.Category
import com.ivy.data.model.CategoryId
import com.ivy.data.model.IntervalType
import com.ivy.data.model.primitive.ColorInt
import com.ivy.data.model.primitive.NotBlankTrimmedString
import com.ivy.design.l0_system.Purple
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.design.system.JvySubsectionScaffold
import com.ivy.design.system.JvyPrimaryAction
import com.ivy.legacy.IvyWalletPreview
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.datamodel.PlannedPaymentRule
import com.ivy.legacy.utils.timeNowUTC
import com.ivy.navigation.EditPlannedScreen
import com.ivy.navigation.PlannedPaymentsScreen
import com.ivy.navigation.navigation
import com.ivy.navigation.screenScopedViewModel
import com.ivy.ui.R
import com.ivy.ui.rememberScrollPositionListState
import com.ivy.wallet.ui.theme.Green
import com.ivy.wallet.ui.theme.Orange
import kotlinx.collections.immutable.persistentListOf
import java.time.ZoneOffset
import java.util.UUID

@Composable
fun BoxWithConstraintsScope.PlannedPaymentsScreen(screen: PlannedPaymentsScreen) {
    val viewModel: PlannedPaymentsViewModel = screenScopedViewModel()
    val uiState = viewModel.uiState()

    UI(
        state = uiState,
        onEvent = viewModel::onEvent
    )
}

@Composable
internal fun BoxWithConstraintsScope.UI(
    state: PlannedPaymentsScreenState,
    onEvent: (PlannedPaymentsScreenEvent) -> Unit = {}
) {
    val nav = navigation()
    val add = {
        nav.navigateTo(EditPlannedScreen(type = TransactionType.EXPENSE, plannedPaymentRuleId = null))
    }
    val empty = state.oneTimePlannedPayment.isEmpty() && state.recurringPlannedPayment.isEmpty()
    val hasAdditionalPayments = state.scheduledTransfers.isNotEmpty() || state.scheduledSharedPayments.isNotEmpty()
    var showForecastDetails by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    JvySubsectionScaffold(stringResource(R.string.planned_payments_inline), { nav.back() }, actions = {
        com.ivy.design.system.JvySectionHelp("upcoming payments",
            "Upcoming payments are money you expect to send or receive.",
            "When AED 100 actually arrives, open the scheduled item and mark it received.",
            "If you confirmed it by mistake, use Undo or Return to Upcoming in its menu.")
    }, footer = {
        if (!empty || hasAdditionalPayments) JvyPrimaryAction(stringResource(R.string.add_payment), add)
    }) {
      PlannedPaymentsLazyColumn(
        Header = {
          if (state.scheduledTransfers.isNotEmpty()) {
            val timeProvider = com.ivy.design.api.LocalTimeProvider.current
            val formatter = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
            val today = timeProvider.localDateNow()
            androidx.compose.foundation.layout.Column(Modifier.padding(com.ivy.design.system.JvySpacing.PageGutter)) {
                androidx.compose.material3.Text("Scheduled transfers",
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                state.scheduledTransfers.forEach { transfer ->
                    val date = requireNotNull(transfer.dueDate).atZone(timeProvider.getZoneId()).toLocalDate()
                    val source = state.accounts.firstOrNull { it.id == transfer.accountId }?.name
                    val destination = state.accounts.firstOrNull { it.id == transfer.toAccountId }?.name
                    com.ivy.design.system.JvyOutlinedButton({
                        nav.navigateTo(com.ivy.navigation.EditTransactionScreen(transfer.id, TransactionType.TRANSFER))
                    }, Modifier.fillMaxWidth()) {
                        androidx.compose.foundation.layout.Column {
                            androidx.compose.material3.Text(transfer.title?.takeIf { it.isNotBlank() }
                                ?: listOfNotNull(source, destination).joinToString(" → ").ifBlank { "Transfer" })
                            androidx.compose.material3.Text(
                                if (date.isBefore(today)) "Overdue · ${date.format(formatter)}" else date.format(formatter)
                            )
                        }
                    }
                }
            }
          }
          if (state.scheduledSharedPayments.isNotEmpty()) {
            androidx.compose.foundation.layout.Column(
                Modifier.padding(com.ivy.design.system.JvySpacing.PageGutter),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(com.ivy.design.system.JvySpacing.Related),
            ) {
                androidx.compose.material3.Text("From splits & reimbursements",
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                state.scheduledSharedPayments.forEach { payment ->
                    com.ivy.design.system.JvyOutlinedButton({
                        nav.navigateTo(com.ivy.navigation.SettlementsScreen(recordId = UUID.fromString(payment.recordId)))
                    }, Modifier.fillMaxWidth()) {
                        androidx.compose.foundation.layout.Column {
                            androidx.compose.material3.Text("Pay ${payment.payee} · ${payment.title}")
                            val amount = if (state.hideBalances) "•••• ${payment.currency}" else
                                com.ivy.ui.money.formatDecimalMoney(payment.amount, payment.currency, maxOf(2, payment.amount.scale()))
                            val date = payment.date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM))
                            androidx.compose.material3.Text("$amount · $date", style = com.ivy.design.system.JvyTypography.AmountSmall)
                        }
                    }
                }
            }
          }
          if (!empty) {
            Spacer(Modifier.height(12.dp))
            val chart = remember(state.forecast, state.currency) { ContextCharts.bridge("planned-forecast", "How scheduled payments change your balance",
                "Uses the existing forecast: current balance plus recurring and upcoming planned net change. This is a projection, not recorded history or guaranteed money.", state.currency,
                ContextCharts.amount(state.forecast.currentBalance), ContextCharts.amount(state.forecast.nextPeriodNet), ContextCharts.amount(state.forecast.projectedBalance)) }
            JvyAnalyticsCard(chart, compact = true)
            com.ivy.design.system.JvyTextButton({ showForecastDetails = !showForecastDetails }, Modifier.padding(horizontal = 24.dp)) {
                androidx.compose.material3.Text(if (showForecastDetails) "Hide forecast details" else "Forecast details")
            }
            if (showForecastDetails) {
                CashFlowForecastCard(
                    forecast = state.forecast,
                    currency = state.currency,
                )
            }

            Spacer(Modifier.height(16.dp))
          }
        },
        currency = state.currency,
        categories = state.categories,
        accounts = state.accounts,
        oneTime = state.oneTimePlannedPayment,
        oneTimeOccurrenceIds = state.oneTimeOccurrenceIds,
        hasAdditionalPayments = hasAdditionalPayments,
        oneTimeIncome = state.oneTimeIncome,
        oneTimeExpenses = state.oneTimeExpenses,
        recurring = state.recurringPlannedPayment,
        recurringIncome = state.recurringIncome,
        recurringExpenses = state.recurringExpenses,
        oneTimeExpanded = state.isOneTimePaymentsExpanded,
        recurringExpanded = state.isRecurringPaymentsExpanded,
        setOneTimeExpanded = {
            onEvent(PlannedPaymentsScreenEvent.OnOneTimePaymentsExpanded(it))
        },
        setRecurringExpanded = {
            onEvent(PlannedPaymentsScreenEvent.OnRecurringPaymentsExpanded(it))
        },
        listState = rememberScrollPositionListState(key = "plannedPayments"),
        onAdd = add,
    )
    }
}

@Preview
@Composable
private fun Preview() {
    IvyWalletPreview {
        val account = Account(name = "Cash", Green.toArgb())
        val food = Category(
            name = NotBlankTrimmedString.unsafe("Food"),
            color = ColorInt(Purple.toArgb()),
            icon = null,
            id = CategoryId(UUID.randomUUID()),
            orderNum = 0.0,
        )
        val shisha = Category(
            name = NotBlankTrimmedString.unsafe("Shisha"),
            color = ColorInt(Orange.toArgb()),
            icon = null,
            id = CategoryId(UUID.randomUUID()),
            orderNum = 0.0,
        )

        UI(
            PlannedPaymentsScreenState(
                currency = "BGN",
                accounts = persistentListOf(account),
                categories = persistentListOf(food, shisha),
                oneTimePlannedPayment = persistentListOf(
                    PlannedPaymentRule(
                        accountId = account.id,
                        title = "Lidl pazar",
                        categoryId = food.id.value,
                        amount = 250.75,
                        startDate = timeNowUTC().plusDays(5).toInstant(ZoneOffset.UTC),
                        oneTime = true,
                        intervalType = null,
                        intervalN = null,
                        type = TransactionType.EXPENSE
                    )
                ),
                oneTimeExpenses = 250.75,
                oneTimeIncome = 0.0,
                recurringPlannedPayment = persistentListOf(
                    PlannedPaymentRule(
                        accountId = account.id,
                        title = "Tabu",
                        categoryId = shisha.id.value,
                        amount = 1025.5,
                        startDate = timeNowUTC().plusDays(5).toInstant(ZoneOffset.UTC),
                        oneTime = false,
                        intervalType = IntervalType.MONTH,
                        intervalN = 1,
                        type = TransactionType.EXPENSE
                    )
                ),
                recurringExpenses = 1025.5,
                recurringIncome = 0.0,
                isOneTimePaymentsExpanded = true,
                isRecurringPaymentsExpanded = true
            )
        )
    }
}
