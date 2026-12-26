package com.ivy.home

import androidx.compose.runtime.Immutable
import com.ivy.widget.home.HomeWidgetCardId
import com.ivy.widget.home.HomeWidgetCatalog

/** Jvy Home cards and Android widgets share one card identity and label catalog. */
typealias HomeDashboardCardId = HomeWidgetCardId

@Immutable
data class HomeDashboardCardDefinition(
    val id: HomeDashboardCardId,
    val label: String = id.label,
)

/** The initial Home order is shared with Android widgets through HomeWidgetCatalog. */
val defaultHomeDashboardCards: List<HomeDashboardCardDefinition> =
    HomeWidgetCatalog.defaultOrder.map(::HomeDashboardCardDefinition)

fun normalizedHomeCardOrder(stored: List<String>): List<HomeDashboardCardId> =
    (stored.mapNotNull { value -> HomeDashboardCardId.entries.firstOrNull { it.stableId == value } } +
        defaultHomeDashboardCards.map { it.id }).distinct()

fun moveHomeCard(order: List<HomeDashboardCardId>, card: HomeDashboardCardId, offset: Int): List<HomeDashboardCardId> {
    val from = order.indexOf(card)
    if (from < 0 || from + offset !in order.indices) return order
    return order.toMutableList().apply { add(from + offset, removeAt(from)) }
}

/** The automatic Wealth score and Safety net card is visible by default and can be hidden in Home customization. */
val defaultVisibleHomeDashboardCards: Set<HomeDashboardCardId> = HomeWidgetCatalog.defaultVisible

/** Pure toggle behavior for a future Home preference holder or ViewModel. */
fun toggleHomeDashboardCard(
    visibleCards: Set<HomeDashboardCardId>,
    card: HomeDashboardCardId,
): Set<HomeDashboardCardId> = buildSet {
    addAll(visibleCards)
    if (!remove(card)) add(card)
}

