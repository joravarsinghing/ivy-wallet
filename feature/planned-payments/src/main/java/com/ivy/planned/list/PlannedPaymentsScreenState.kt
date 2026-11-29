package com.ivy.planned.list

import com.ivy.data.model.Category
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.datamodel.PlannedPaymentRule
import kotlinx.collections.immutable.ImmutableList
import javax.annotation.concurrent.Immutable

@Immutable
data class PlannedPaymentsScreenState(
    val currency: String,
    val categories: ImmutableList<Category>,
    val accounts: ImmutableList<Account>,
    val oneTimePlannedPayment: ImmutableList<PlannedPaymentRule>,
    val oneTimeIncome: Double,
    val oneTimeExpenses: Double,
    val recurringPlannedPayment: ImmutableList<PlannedPaymentRule>,
    val recurringIncome: Double,
    val recurringExpenses: Double,
    val isOneTimePaymentsExpanded: Boolean,
    val isRecurringPaymentsExpanded: Boolean,
    val forecast: CashFlowForecast = CashFlowForecast(),
    val scheduledSharedPayments: List<com.ivy.data.settlements.ScheduledSettlement> = emptyList(),
    val oneTimeOccurrenceIds: Map<java.util.UUID, java.util.UUID> = emptyMap(),
    val scheduledTransfers: List<com.ivy.base.legacy.Transaction> = emptyList(),
    val hideBalances: Boolean = false,
)
