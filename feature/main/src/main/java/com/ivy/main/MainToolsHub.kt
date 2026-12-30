package com.ivy.main

import com.ivy.design.system.LocalJvyBottomOverlay
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.ivy.navigation.*
import com.ivy.legacy.data.model.MainTab
import com.ivy.design.system.JvyIcons
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvyTypography

internal data class ToolDestination(val title: String, val description: String, val icon: ImageVector, val screen: Screen?)
internal val planningDestinations = listOf(
    ToolDestination("Budgets", "Give each spending category a sensible limit", Icons.Outlined.Tune, BudgetScreen),
    ToolDestination("Upcoming payments", "See bills and money coming in before they arrive", Icons.Outlined.EventNote, PlannedPaymentsScreen),
    ToolDestination("Bill splits", "Share a bill and see who owes whom", Icons.Outlined.Group,
        SettlementsScreen(workspace = SettlementWorkspace.SPLITS)),
    ToolDestination("Reimbursements", "Track claims, receipts, and money you expect back", Icons.Outlined.ReceiptLong,
        SettlementsScreen(workspace = SettlementWorkspace.REIMBURSEMENTS)),
    ToolDestination("Savings goals", "Reserve money for things that matter to you", Icons.Outlined.Flag, GoalsScreen),
    ToolDestination("Loans & money owed", "Keep track of what you owe or have lent", Icons.Outlined.Handshake, LoansScreen),
)
private val moneyDestinations = listOf(
    ToolDestination("Accounts", "See balances and manage your accounts", Icons.Outlined.AccountBalanceWallet, null),
    ToolDestination("Transactions", "Browse, search, and filter your activity", Icons.Outlined.Receipt, TransactionsScreen(allTransactions = true)),
    ToolDestination("Net worth", "Review what you own and owe", Icons.Outlined.AccountBalance, NetWorthScreen),
    ToolDestination("Wealth score", "Automatic score, safety net and optional planning tools", JvyIcons.HealthShield, FinancialHealthScreen()),
    ToolDestination("Reports & insights", "Explore your income and spending", Icons.Outlined.BarChart, ReportScreen),
    ToolDestination("Categories", "Organise the way you earn and spend", Icons.Outlined.Category, CategoriesScreen),
)
private val appDestinations = listOf(
    ToolDestination("Security & screen capture", "PIN, fingerprint, recovery and marketing captures", Icons.Outlined.Security, SecurityScreen),
    ToolDestination("Settings & backups", "Appearance, currency, exports and restoring your data", Icons.Outlined.Settings, SettingsScreen),
)
internal val moreDestinations = moneyDestinations + appDestinations

@Composable
internal fun MainToolsHub(planning: Boolean, onEditNavigation: () -> Unit = {}, onAccounts: () -> Unit = {}, tabs: List<MainTab> = defaultMainTabs) {
    val nav = navigation()
    MainToolsHubContent(planning, nav::navigateTo, onEditNavigation, onAccounts, tabs)
}

/** Sections index existing features, not new financial/storage implementations. */
@Composable
internal fun MainToolsHubContent(
    planning: Boolean, open: (Screen) -> Unit, onEditNavigation: () -> Unit = {},
    onAccounts: () -> Unit = {}, tabs: List<MainTab> = defaultMainTabs,
    listState: LazyListState = rememberLazyListState(),
) {
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
        val wide = maxWidth >= 840.dp
        val groups = if (planning) listOf("Planning" to planningDestinations) else listOf(
            "Money" to moneyDestinations,
            "Planning" to planningDestinations,
            "App settings" to appDestinations,
        )
        LazyColumn(
            Modifier.widthIn(max = 1200.dp).fillMaxSize().align(Alignment.TopCenter),
            state = listState,
            contentPadding = PaddingValues(
                start = JvySpacing.PageGutter, end = JvySpacing.PageGutter, top = JvySpacing.PageGutter,
                bottom = JvySpacing.Section + LocalJvyBottomOverlay.current,
            ),
            verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        ) {
            item(key = "heading", contentType = "heading") {
                Text(if (planning) "Make a plan" else "More", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(JvySpacing.Related))
                Text(if (planning) "Manage budgets, upcoming payments, and goals." else "Find your money tools and app settings.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!planning) item(key = "edit-navigation") {
                JvyOutlinedButton(onEditNavigation) {
                    Icon(Icons.Outlined.Tune, null)
                    Spacer(Modifier.width(JvySpacing.Related))
                    Text("Edit navigation")
                }
            }
            groups.forEach { (heading, entries) ->
                item(key = heading, contentType = "section") {
                    Text(heading, Modifier.padding(top = JvySpacing.Related), style = JvyTypography.SectionTitle)
                }
                items(entries.chunked(if (wide) 2 else 1), key = { it.first().title }, contentType = { "tool-row" }) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(JvySpacing.Group)) {
                        row.forEach { item ->
                            Card(
                                onClick = { if (item.screen == null) onAccounts() else open(item.screen) },
                                modifier = Modifier.weight(1f),
                                shape = JvyShapes.Card,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                Row(
                                    Modifier.heightIn(min = JvySpacing.TouchTarget).padding(
                                        horizontal = JvySpacing.ActionInset, vertical = JvySpacing.Related,
                                    ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(JvySpacing.ActionInset),
                                ) {
                                    Icon(item.icon, null, tint = MaterialTheme.colorScheme.primary)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
                                        Text(item.title, style = JvyTypography.StrongRow)
                                        Text(item.description, style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        val pinned = when (item.screen) {
                                            null -> MainTab.ACCOUNTS in tabs
                                            NetWorthScreen -> MainTab.NET_WORTH in tabs
                                            else -> mainDestinations.any { it.screen == item.screen && it.tab in tabs }
                                        }
                                        if (!planning && pinned) Text("On navigation bar", style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary)
                                    }
                                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(20.dp))
                                }
                            }
                        }
                        if (wide && row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
