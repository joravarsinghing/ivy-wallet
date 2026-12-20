package com.ivy.main

import androidx.compose.ui.unit.dp
import com.ivy.legacy.data.model.MainTab
import com.ivy.navigation.*
import org.junit.Assert.*
import org.junit.Test

class MainDestinationTest {
    @Test fun `every primary section is directly accessible and unique`() {
        assertEquals(MainTab.entries.toSet(), mainDestinations.map { it.tab }.toSet())
        assertEquals(MainTab.entries.size, mainDestinations.size)
        assertEquals(5, defaultMainTabs.size)
        assertTrue(validMainTabs(defaultMainTabs))
        assertEquals("Net worth", mainDestinations.single { it.tab == MainTab.NET_WORTH }.label)
    }
    @Test fun `planning and more retain existing destinations`() {
        assertEquals(setOf(BudgetScreen, PlannedPaymentsScreen, GoalsScreen, LoansScreen,
            SettlementsScreen(workspace = SettlementWorkspace.SPLITS),
            SettlementsScreen(workspace = SettlementWorkspace.REIMBURSEMENTS)), planningDestinations.map { it.screen }.toSet())
        assertTrue(moreDestinations.any { it.screen == NetWorthScreen })
        assertTrue(planningDestinations.map { it.screen }.intersect(moreDestinations.map { it.screen }.toSet()).isEmpty())
        assertTrue(moreDestinations.any { it.screen == SecurityScreen })
        assertTrue(moreDestinations.any { it.screen == ReportScreen })
        assertTrue(moreDestinations.any { it.screen == FinancialHealthScreen() })
        assertTrue(moreDestinations.any { it.screen == SettingsScreen })
        val financialHealth = mainDestinations.single { it.tab == MainTab.FINANCIAL_HEALTH }
        assertEquals(FinancialHealthScreen(), financialHealth.screen)
        assertEquals("Financial health", financialHealth.editorLabel)
        assertNotEquals(mainDestinations.single { it.tab == MainTab.REPORTS }.icon, financialHealth.icon)
        assertEquals(financialHealth.icon, moreDestinations.single { it.screen == FinancialHealthScreen() }.icon)
    }

    @Test fun `financial health can be pinned replaced and reordered like other optional tabs`() {
        val pinned = addMainTab(defaultMainTabs, MainTab.FINANCIAL_HEALTH, replace = MainTab.NET_WORTH)
        assertEquals(
            listOf(MainTab.HOME, MainTab.ACCOUNTS, MainTab.PLAN, MainTab.FINANCIAL_HEALTH, MainTab.MORE),
            pinned,
        )
        assertEquals(
            listOf(MainTab.HOME, MainTab.ACCOUNTS, MainTab.PLAN, MainTab.MORE, MainTab.FINANCIAL_HEALTH),
            moveMainTab(pinned, MainTab.FINANCIAL_HEALTH, 1),
        )
        assertEquals(pinned, readMainTabs(pinned.joinToString(",") { it.name }))
        assertEquals(pinned, removeMainTab(pinned, MainTab.MORE))
    }
    @Test fun `every pinnable feature stays reachable from the directory`() {
        val linkedScreens = (planningDestinations + moreDestinations).mapNotNull { it.screen }.toSet()
        assertTrue(linkedScreens.containsAll(mainDestinations.mapNotNull { it.screen }))
        assertTrue(moreDestinations.any { it.title == "Accounts" })
        assertTrue(moreDestinations.any { it.screen == NetWorthScreen })
    }

    @Test fun `saved navigation can reorder required tabs and replace net worth with budgets`() {
        val tabs = listOf(MainTab.MORE, MainTab.ACCOUNTS, MainTab.HOME, MainTab.BUDGETS)
        assertEquals(tabs, readMainTabs(tabs.joinToString(",") { it.name }))
        assertEquals(defaultMainTabs, readMainTabs("HOME,BUDGETS"))
        assertEquals(defaultMainTabs, readMainTabs("HOME,MORE,MORE"))
        assertEquals(defaultMainTabs, readMainTabs("HOME,MORE,REMOVED"))
        assertEquals(defaultMainTabs, readMainTabs("HOME,MORE,PLAN,BUDGETS,ACCOUNTS,NET_WORTH"))
    }
    @Test fun `replace net worth in place and protect a full layout and required tabs`() {
        val expected = listOf(MainTab.HOME, MainTab.ACCOUNTS, MainTab.PLAN, MainTab.BUDGETS, MainTab.MORE)
        assertEquals(expected, addMainTab(defaultMainTabs, MainTab.BUDGETS, MainTab.NET_WORTH))
        assertEquals(defaultMainTabs, addMainTab(defaultMainTabs, MainTab.BUDGETS, MainTab.HOME))
        assertEquals(defaultMainTabs, addMainTab(defaultMainTabs, MainTab.BUDGETS))
        assertEquals(defaultMainTabs, addMainTab(defaultMainTabs, MainTab.ACCOUNTS, MainTab.NET_WORTH))
    }

    @Test fun `required tabs can move but cannot be replaced or removed`() {
        val minimal = listOf(MainTab.MORE, MainTab.HOME)
        assertEquals(minimal.reversed(), moveMainTab(minimal, MainTab.HOME, -1))
        assertEquals(minimal, moveMainTab(minimal, MainTab.MORE, -1))
        assertEquals(minimal, removeMainTab(minimal, MainTab.HOME))
        assertEquals(minimal, removeMainTab(minimal, MainTab.MORE))
        assertEquals(minimal + MainTab.BUDGETS, addMainTab(minimal, MainTab.BUDGETS))
        assertEquals(minimal, readMainTabs("MORE,HOME"))
    }

    @Test fun `removed shortcuts and stale selections keep a visible navigation location`() {
        val tabs = listOf(MainTab.MORE, MainTab.HOME, MainTab.BUDGETS)
        assertEquals(MainTab.MORE, restoredMainTab(MainTab.NET_WORTH, tabs))
        assertEquals(MainTab.BUDGETS, restoredMainTab(MainTab.BUDGETS, tabs))
        assertEquals(MainTab.ACCOUNTS, restoredMainTab(MainTab.ACCOUNTS, tabs))
        assertEquals(MainTab.MORE, selectedMainTab(MainTab.ACCOUNTS, tabs))
    }

    @Test fun `rails reserve space only where the window can support them`() {
        assertEquals(0.dp, mainNavigationRailWidth(359.dp))
        assertEquals(0.dp, mainNavigationRailWidth(599.dp))
        assertEquals(96.dp, mainNavigationRailWidth(600.dp))
        assertEquals(96.dp, mainNavigationRailWidth(720.dp))
        assertEquals(96.dp, mainNavigationRailWidth(1099.dp))
        assertEquals(200.dp, mainNavigationRailWidth(1100.dp))
        assertEquals(200.dp, mainNavigationRailWidth(1280.dp))
        assertEquals(200.dp, mainNavigationRailWidth(720.dp, 2f))
        assertEquals(0.dp, mainNavigationRailWidth(360.dp, 2f))
    }
    @Test fun `dock uses an inset on regular phones and falls back for constrained layouts`() {
        assertTrue(mainUsesFloatingDock(360.dp, 1f))
        assertFalse(mainUsesFloatingDock(320.dp, 1f))
        assertFalse(mainUsesFloatingDock(360.dp, 2f))
        assertFalse(mainUsesFloatingDock(720.dp, 1f))
    }
    @Test fun `larger text reserves more room for navigation labels`() {
        assertEquals(80.dp, mainBottomNavigationHeight(1f))
        assertEquals(112.dp, mainBottomNavigationHeight(2f))
    }
}
