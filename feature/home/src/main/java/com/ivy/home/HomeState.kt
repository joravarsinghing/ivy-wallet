package com.ivy.home

import com.ivy.wallet.domain.deprecated.logic.PostedPaymentUndo
import androidx.compose.runtime.Immutable
import com.ivy.base.legacy.Theme
import com.ivy.base.legacy.TransactionHistoryItem
import com.ivy.data.db.entity.SavedAnalyticsEntity
import com.ivy.domain.usecase.financialhealth.SafetyNetSnapshot
import com.ivy.home.customerjourney.CustomerJourneyCardModel
import com.ivy.legacy.data.AppBaseData
import com.ivy.legacy.data.BufferInfo
import com.ivy.legacy.data.LegacyDueSection
import com.ivy.legacy.data.model.TimePeriod
import com.ivy.wallet.domain.pure.data.IncomeExpensePair
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.math.BigDecimal

@Immutable
data class HomeState(
    val theme: Theme,
    val name: String,

    val period: TimePeriod,
    val baseData: AppBaseData,

    val history: ImmutableList<TransactionHistoryItem>,
    val stats: IncomeExpensePair,

    val balance: BigDecimal,

    val buffer: BufferInfo,

    val upcoming: LegacyDueSection,
    val overdue: LegacyDueSection,

    val customerJourneyCards: ImmutableList<CustomerJourneyCardModel>,
    val hideBalance: Boolean,
    val hideIncome: Boolean,
    val expanded: Boolean,
    val shouldShowAccountSpecificColorInTransactions: Boolean,
    val moneyComingUp: MoneyComingUpState = MoneyComingUpState(),
    val trend: HomeTrendState = HomeTrendState(),
    val spendingBreakdown: HomeSpendingBreakdownState = HomeSpendingBreakdownState(),
    val visibleDashboardCards: Set<HomeDashboardCardId> = defaultVisibleHomeDashboardCards,
    val dashboardEditorVisible: Boolean = false,
    val dashboardOrder: List<HomeDashboardCardId> = defaultHomeDashboardCards.map { it.id },
    val savedAnalytics: ImmutableList<SavedAnalyticsEntity> = persistentListOf(),
    val periodSelection: HomePeriodSelection = HomePeriodSelection.CurrentCycle,
    val appliedPeriodSelection: HomePeriodSelection = HomePeriodSelection.CurrentCycle,
    val periodError: String? = null,
    val periodCapped: Boolean = false,
    val accountBalances: ImmutableList<com.ivy.wallet.domain.action.account.CalcAccBalanceAct.Output> = persistentListOf(),
    val paymentUndo: PostedPaymentUndo? = null,
    val safetyNet: SafetyNetSnapshot? = null,
)
