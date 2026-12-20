package com.ivy.home

import androidx.compose.runtime.Immutable

/** Stable identifiers for the user-configurable Home cards. */
enum class HomeDashboardCardId(
    val stableId: String,
    val label: String,
) {
    SAFE_TO_SPEND(
        stableId = "safe_to_spend",
        label = "Safe to spend",
    ),
    MONEY_COMING_UP(
        stableId = "money_coming_up",
        label = "Money coming up",
    ),
    MONEY_TRENDS(
        stableId = "money_trends",
        label = "Balance trend",
    ),
    SPENDING_BREAKDOWN(
        stableId = "spending_breakdown",
        label = "Where your money went",
    ),
    SAVED_REPORTS(
        stableId = "saved_reports",
        label = "Saved reports",
    ),
    ACCOUNT_SUMMARY("account_summary", "Account summary"),
    RECENT_ACTIVITY("recent_activity", "Recent activity"),
    FINANCIAL_HEALTH("financial_health", "Financial health"),
}

@Immutable
data class HomeDashboardCardDefinition(
    val id: HomeDashboardCardId,
    val label: String = id.label,
)

/** The initial Home order is intentionally the same as the current Home composition. */
val defaultHomeDashboardCards: List<HomeDashboardCardDefinition> =
    listOf(HomeDashboardCardId.MONEY_TRENDS, HomeDashboardCardId.SPENDING_BREAKDOWN,
        HomeDashboardCardId.RECENT_ACTIVITY, HomeDashboardCardId.ACCOUNT_SUMMARY, HomeDashboardCardId.SAFE_TO_SPEND,
         HomeDashboardCardId.MONEY_COMING_UP, HomeDashboardCardId.SAVED_REPORTS,
         HomeDashboardCardId.FINANCIAL_HEALTH).map(::HomeDashboardCardDefinition)

fun normalizedHomeCardOrder(stored: List<String>): List<HomeDashboardCardId> =
    (stored.mapNotNull { value -> HomeDashboardCardId.entries.firstOrNull { it.stableId == value } } +
        defaultHomeDashboardCards.map { it.id }).distinct()

fun moveHomeCard(order: List<HomeDashboardCardId>, card: HomeDashboardCardId, offset: Int): List<HomeDashboardCardId> {
    val from = order.indexOf(card)
    if (from < 0 || from + offset !in order.indices) return order
    return order.toMutableList().apply { add(from + offset, removeAt(from)) }
}

/** Financial health is opt-in; it does not change the initial dashboard density. */
val defaultVisibleHomeDashboardCards: Set<HomeDashboardCardId> =
    defaultHomeDashboardCards.filter { it.id != HomeDashboardCardId.FINANCIAL_HEALTH }.mapTo(linkedSetOf()) { it.id }

/** Pure toggle behavior for a future Home preference holder or ViewModel. */
fun toggleHomeDashboardCard(
    visibleCards: Set<HomeDashboardCardId>,
    card: HomeDashboardCardId,
): Set<HomeDashboardCardId> = buildSet {
    addAll(visibleCards)
    if (!remove(card)) add(card)
}

