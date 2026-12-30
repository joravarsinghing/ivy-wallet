package com.ivy.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvyFloatingAdd
import com.ivy.design.system.JvyIcons
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ivy.legacy.data.model.MainTab
import com.ivy.navigation.*
import kotlin.math.abs
import com.ivy.design.system.JvyLogo

internal data class MainDestination(val tab: MainTab, val label: String, val icon: ImageVector, val screen: Screen? = null)
internal val mainDestinations = listOf(
    MainDestination(MainTab.HOME, "Home", Icons.Outlined.Home),
    MainDestination(MainTab.ACCOUNTS, "Accounts", Icons.Outlined.AccountBalanceWallet),
    MainDestination(MainTab.PLAN, "Plan", Icons.Outlined.CalendarMonth),
    MainDestination(MainTab.NET_WORTH, "Net worth", Icons.Outlined.AccountBalance),
    MainDestination(MainTab.MORE, "More", Icons.Outlined.GridView),
    MainDestination(MainTab.BUDGETS, "Budgets", Icons.Outlined.Tune, BudgetScreen),
    MainDestination(MainTab.TRANSACTIONS, "Activity", Icons.Outlined.Receipt, TransactionsScreen(allTransactions = true)),
    MainDestination(MainTab.PLANNED_PAYMENTS, "Upcoming", Icons.Outlined.EventNote, PlannedPaymentsScreen),
    MainDestination(MainTab.BILL_SPLITS, "Splits", Icons.Outlined.Group, SettlementsScreen(workspace = SettlementWorkspace.SPLITS)),
    MainDestination(MainTab.REIMBURSEMENTS, "Claims", Icons.Outlined.ReceiptLong, SettlementsScreen(workspace = SettlementWorkspace.REIMBURSEMENTS)),
    MainDestination(MainTab.GOALS, "Goals", Icons.Outlined.Flag, GoalsScreen),
    MainDestination(MainTab.LOANS, "Loans", Icons.Outlined.Handshake, LoansScreen),
    MainDestination(MainTab.REPORTS, "Reports", Icons.Outlined.BarChart, ReportScreen),
    MainDestination(MainTab.CATEGORIES, "Categories", Icons.Outlined.Category, CategoriesScreen),
    MainDestination(MainTab.FINANCIAL_HEALTH, "Wealth score", JvyIcons.HealthShield, FinancialHealthScreen()),
)

internal fun mainNavigationRailWidth(width: Dp, fontScale: Float = 1f): Dp = when {
    width < 600.dp -> 0.dp
    fontScale > 1.3f -> 200.dp
    width < 1100.dp -> 96.dp
    else -> 200.dp
}
internal fun mainBottomNavigationHeight(fontScale: Float): Dp = if (fontScale > 1.3f) 112.dp else 80.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainAddAction(
    tab: MainTab,
    onAddIncome: () -> Unit, onAddExpense: () -> Unit,
    onAddTransfer: () -> Unit, onAddPlannedPayment: () -> Unit,
    showAddAccountModal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val expense by rememberUpdatedState(onAddExpense)
    val income by rememberUpdatedState(onAddIncome)
    val transfer by rememberUpdatedState(onAddTransfer)
    if (tab == MainTab.HOME || tab == MainTab.ACCOUNTS) {
        val accountAction = tab == MainTab.ACCOUNTS
        JvyFloatingAdd(
            label = if (accountAction) "Account" else "Transaction",
            actionLabel = if (accountAction) "Add account" else "Add transaction",
            onClick = { if (tab == MainTab.ACCOUNTS) showAddAccountModal() else expanded = true },
            modifier = modifier
                .testTag("fab_add")
                .pointerInput(tab) {
                    if (tab == MainTab.HOME) {
                        var offset = Offset.Zero
                        var triggered = false
                        detectDragGestures(onDragStart = { offset = Offset.Zero; triggered = false }, onDragEnd = { offset = Offset.Zero }, onDragCancel = { offset = Offset.Zero }) { change, movement ->
                            change.consume(); offset += movement
                            if (!triggered && offset.y < -60) {
                                triggered = true
                                when { abs(offset.x) < 40 -> expense(); offset.x < 0 -> income(); else -> transfer() }
                            }
                        }
                    }
                },

        )
    }
    if (expanded) ModalBottomSheet(onDismissRequest = { expanded = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = JvySpacing.PageGutter).navigationBarsPadding().padding(bottom = JvySpacing.Section), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Add to your wallet", style = MaterialTheme.typography.headlineSmall)
            Text("Choose what happened. Transfers move money between your accounts.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf(
                Triple("Expense", "Money you spent", onAddExpense),
                Triple("Income", "Money you received", onAddIncome),
                Triple("Transfer", "Move money between your accounts", onAddTransfer),
                Triple("Planned payment", "Set up a bill or a future payment", onAddPlannedPayment),
            ).forEach { (title, description, action) ->
                OutlinedCard(onClick = { expanded = false; action() }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(JvySpacing.Group)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(description, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainNavigation(
    tab: MainTab, selectTab: (MainTab) -> Unit, railWidth: Dp, modifier: Modifier = Modifier,
    destinations: List<MainDestination> = defaultMainTabs.map(mainDestinationByTab::getValue),
    floating: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val selectedBackground = scheme.primary
    val selectedForeground = scheme.onPrimary
    val largeText = LocalDensity.current.fontScale > 1.3f
    if (railWidth == 0.dp) {
        if (largeText) {
            // Shifting navigation gives the selected label real width at accessibility
            // font sizes. All five targets remain visible and have spoken labels.
            Surface(modifier.fillMaxWidth(), tonalElevation = 1.dp) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().heightIn(min = mainBottomNavigationHeight(LocalDensity.current.fontScale)), verticalAlignment = Alignment.CenterVertically) {
                    destinations.forEach { item ->
                        val active = tab == item.tab
                        Column(Modifier.then(if (active) Modifier.weight(1f) else Modifier.width(48.dp)).heightIn(min = 104.dp)
                            .selectable(selected = active, role = Role.Tab, onClick = { selectTab(item.tab) })
                            .testTag("nav_${item.tab.name.lowercase()}").padding(horizontal = JvySpacing.Tight, vertical = JvySpacing.ActionInset),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                            Icon(item.icon, if (active) null else item.label, tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            if (active) Text(item.label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        } else {
            if (floating) {
                Surface(modifier.fillMaxWidth().padding(horizontal = JvySpacing.Group, vertical = JvySpacing.Related),
                    shape = JvyShapes.Card, color = scheme.surface,
                    border = BorderStroke(1.dp, scheme.outlineVariant)) {
                    BoxWithConstraints(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.CenterStart) {
                        val slots = destinations.size.coerceAtLeast(1)
                        val slotWidth = maxWidth / slots
                        val selectedIndex = destinations.indexOfFirst { it.tab == tab }
                        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                        val targetOffset = if (rtl) {
                            maxWidth - slotWidth * (selectedIndex.coerceAtLeast(0) + 1)
                        } else {
                            slotWidth * selectedIndex.coerceAtLeast(0)
                        }
                        val indicatorOffset by animateDpAsState(
                            targetValue = if (selectedIndex >= 0) targetOffset else slotWidth * (slots - 1) / 2,
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                            label = "navIndicatorOffset",
                        )
                        val indicatorAlpha by animateFloatAsState(
                            targetValue = if (selectedIndex >= 0) 1f else 0f,
                            label = "navIndicatorAlpha",
                        )
                        Box(
                            Modifier.offset(x = indicatorOffset)
                                .graphicsLayer { alpha = indicatorAlpha }
                                .padding(horizontal = JvySpacing.Tight, vertical = JvySpacing.Related)
                                .width(slotWidth - JvySpacing.Tight * 2).height(44.dp)
                                .background(selectedBackground, JvyShapes.Control),
                        )
                        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                            destinations.forEach { item ->
                                val active = tab == item.tab
                                val contentColor by animateColorAsState(
                                    targetValue = if (active) selectedForeground else scheme.onSurfaceVariant,
                                    label = "navContentColor-${item.tab}",
                                )
                                val iconScale by animateFloatAsState(
                                    targetValue = if (active) 1f else 0.92f,
                                    label = "navIconScale-${item.tab}",
                                )
                                val interactionSource = remember(item.tab) { MutableInteractionSource() }
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    TooltipBox(
                                        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                                        tooltip = { PlainTooltip { Text(item.editorLabel) } },
                                        state = rememberTooltipState(),
                                    ) {
                                        Box(Modifier.fillMaxSize()
                                            .selectable(
                                                selected = active,
                                                interactionSource = interactionSource,
                                                indication = null,
                                                role = Role.Tab,
                                                onClick = { selectTab(item.tab) },
                                            )
                                            .semantics { contentDescription = item.editorLabel }
                                            .testTag("nav_${item.tab.name.lowercase()}"),
                                            contentAlignment = Alignment.Center) {
                                            Column(
                                                Modifier.widthIn(min = 54.dp).height(44.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                                            ) {
                                                Icon(
                                                    item.icon, null,
                                                    Modifier.size(16.dp).graphicsLayer {
                                                        scaleX = iconScale
                                                        scaleY = iconScale
                                                    },
                                                    tint = contentColor,
                                                )
                                                Text(item.label, style = MaterialTheme.typography.labelSmall,
                                                    color = contentColor, maxLines = 1, textAlign = TextAlign.Center,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else NavigationBar(modifier.fillMaxWidth().heightIn(min = mainBottomNavigationHeight(LocalDensity.current.fontScale)),
                containerColor = scheme.surface) {
                destinations.forEach { item ->
                    NavigationBarItem(selected = tab == item.tab, onClick = { selectTab(item.tab) },
                        icon = { Icon(item.icon, null) },
                        label = { Text(item.label, Modifier.wrapContentWidth(unbounded = true), textAlign = TextAlign.Center) },
                        modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}"),
                        colors = NavigationBarItemDefaults.colors(indicatorColor = selectedBackground,
                            selectedIconColor = selectedForeground, selectedTextColor = scheme.primary))
                }
            }
        }
    } else {
        Surface(modifier.width(railWidth).fillMaxHeight(), tonalElevation = 1.dp) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(JvySpacing.ActionInset),
                verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                JvyLogo(Modifier.padding(vertical = JvySpacing.ActionInset).size(44.dp))
                if (railWidth >= 200.dp) Text("Jvy Wallet", style = MaterialTheme.typography.titleMedium)
                destinations.forEach { item ->
                    Surface(onClick = { selectTab(item.tab) }, shape = MaterialTheme.shapes.large,
                        color = if (tab == item.tab) selectedBackground else scheme.surface,
                        contentColor = if (tab == item.tab) selectedForeground else scheme.onSurface,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("nav_${item.tab.name.lowercase()}").semantics { role = Role.Tab; selected = tab == item.tab }) {
                        if (railWidth >= 200.dp && !largeText) Row(Modifier.padding(JvySpacing.ActionInset), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(item.icon, null); Text(item.label, style = MaterialTheme.typography.labelLarge)
                        } else Column(Modifier.padding(vertical = JvySpacing.Related, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(item.icon, null); Text(item.label, style = if (largeText) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
