package com.ivy.widget.home

import java.math.BigDecimal
import java.time.LocalDate

data class WidgetTrendPoint(
    val date: LocalDate,
    val income: BigDecimal,
    val expenses: BigDecimal,
    val balance: BigDecimal,
    val observed: Boolean,
)

data class WidgetAccountRow(
    val name: String,
    val balance: BigDecimal,
    val currency: String,
    val color: Int,
    val iconName: String? = null,
    val baseBalance: BigDecimal? = null,
)

data class WidgetSpendingRow(
    val label: String,
    val amount: BigDecimal,
    val percentage: Float,
    val color: Int,
)

data class WidgetActivityRow(
    val title: String,
    val subtitle: String,
    val amount: BigDecimal,
    val income: Boolean,
    val date: LocalDate,
    val color: Int = 0xFF777777.toInt(),
)

data class WidgetEventRow(
    val date: LocalDate,
    val title: String,
    val amount: BigDecimal,
    val income: Boolean,
)

sealed interface HomeWidgetData {
    data object Loading : HomeWidgetData
    data object Unavailable : HomeWidgetData
    data object HiddenBySecurity : HomeWidgetData
    data class HiddenOnHome(val card: HomeWidgetCardId) : HomeWidgetData
    data class Ready(
        val card: HomeWidgetCardId,
        val currency: String,
        val totalBalance: BigDecimal = BigDecimal.ZERO,
        val income: BigDecimal = BigDecimal.ZERO,
        val expenses: BigDecimal = BigDecimal.ZERO,
        val accounts: List<WidgetAccountRow> = emptyList(),
        val trendPoints: List<WidgetTrendPoint> = emptyList(),
        val trendMetrics: Set<String> = HomeWidgetSharedPreferences.defaultTrendMetrics,
        val spendingRows: List<WidgetSpendingRow> = emptyList(),
        val spendingTotal: BigDecimal = BigDecimal.ZERO,
        val recentActivity: List<WidgetActivityRow> = emptyList(),
        val events: List<WidgetEventRow> = emptyList(),
        val safeToSpend: BigDecimal = BigDecimal.ZERO,
        val availableNow: BigDecimal = BigDecimal.ZERO,
        val upcomingIncome: BigDecimal = BigDecimal.ZERO,
        val upcomingExpenses: BigDecimal = BigDecimal.ZERO,
        val lowestProjected: BigDecimal = BigDecimal.ZERO,
        val shortfall: BigDecimal = BigDecimal.ZERO,
        val firstShortfallDate: LocalDate? = null,
        val savedReports: List<String> = emptyList(),
        val wealthScore: com.ivy.domain.usecase.financialhealth.WealthScore? = null,
        val safetyNetTarget: com.ivy.domain.usecase.financialhealth.SafetyNetTarget? = null,
        val safetyNetEmergencyGoal: Boolean = false,
        val isTentative: Boolean = false,
    ) : HomeWidgetData
}
