package com.ivy.main

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onSizeChanged
import com.ivy.design.system.LocalJvyBottomOverlay
import com.ivy.design.system.JvyBackButton
import com.ivy.design.system.LocalJvyRootDestination
import com.ivy.navigation.EmbeddedDestination
import com.ivy.navigation.Screen
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ivy.accounts.AccountsTab
import com.ivy.base.model.TransactionType
import com.ivy.home.HomeTab
import com.ivy.legacy.IvyWalletPreview
import com.ivy.legacy.data.model.MainTab
import com.ivy.legacy.ivyWalletCtx
import com.ivy.legacy.utils.onScreenStart
import com.ivy.navigation.EditPlannedScreen
import com.ivy.navigation.EditTransactionScreen
import com.ivy.navigation.MainScreen
import com.ivy.navigation.navigation
import com.ivy.wallet.domain.deprecated.logic.model.CreateAccountData
import com.ivy.wallet.ui.theme.modal.edit.AccountModal
import com.ivy.wallet.ui.theme.modal.edit.AccountModalData

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun BoxWithConstraintsScope.MainScreen(screen: MainScreen, render: @Composable BoxWithConstraintsScope.(Screen) -> Unit) {
    val viewModel: MainViewModel = viewModel()

    val currency by viewModel.currency.observeAsState("")

    onScreenStart {
        viewModel.start(screen)
    }

    val ivyContext = ivyWalletCtx()
    val modalsResolved = com.ivy.legacy.ui.rememberEditorModalRestoration(viewModel.editorModals, currency.isNotBlank(), currency, emptyList(), emptyList())
    if (!modalsResolved) return
    UI(
        screen = screen,
        tab = restoredMainTab(ivyContext.mainTab, viewModel.navigationTabs),
        baseCurrency = currency,
        tabs = viewModel.navigationTabs,
        saveTabs = viewModel::saveNavigationTabs,
        accountsReturnTab = viewModel.accountsReturnTab(),
        render = render,
        selectTab = viewModel::selectTab,
        onCreateAccount = viewModel::createAccount,
        accountModalData = viewModel.accountModalData,
        onAccountModalChange = viewModel::changeAccountModal
    )
}

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
private fun BoxWithConstraintsScope.UI(
    screen: MainScreen,
    tab: MainTab,

    baseCurrency: String,

    selectTab: (MainTab) -> Unit,
    tabs: List<MainTab> = defaultMainTabs,
    saveTabs: (List<MainTab>) -> Unit = {},
    accountsReturnTab: MainTab = MainTab.MORE,
    render: @Composable BoxWithConstraintsScope.(Screen) -> Unit = {},
    onCreateAccount: (CreateAccountData, (Result<Unit>) -> Unit) -> Unit,
    accountModalData: AccountModalData? = null,
    onAccountModalChange: (AccountModalData?, java.util.UUID?) -> Unit = { _, _ -> },
) {
    val savedTabs = rememberSaveableStateHolder()
    var editNavigation by rememberSaveable { mutableStateOf(false) }
    val nav = navigation()
    MainShellLayout(tab, selectTab, tabs.map(mainDestinationByTab::getValue), action = {
        MainAddAction(
            tab = tab,

            onAddIncome = {
                nav.navigateTo(
                    EditTransactionScreen(
                        initialTransactionId = null,
                        type = TransactionType.INCOME
                    )
                )
            },
            onAddExpense = {
                nav.navigateTo(
                    EditTransactionScreen(
                        initialTransactionId = null,
                        type = TransactionType.EXPENSE
                    )
                )
            },
            onAddTransfer = {
                nav.navigateTo(
                    EditTransactionScreen(
                        initialTransactionId = null,
                        type = TransactionType.TRANSFER
                    )
                )
            },
            onAddPlannedPayment = {
                nav.navigateTo(
                    EditPlannedScreen(
                        type = TransactionType.EXPENSE,
                        plannedPaymentRuleId = null
                    )
                )
            },

            showAddAccountModal = {
                onAccountModalChange(AccountModalData(
                    account = null,
                    balance = 0.0,
                    baseCurrency = baseCurrency
                ), null)
            }
        )
    }) {
        savedTabs.SaveableStateProvider(tab.name) {
            when (tab) {
                MainTab.HOME -> HomeTab()
                MainTab.ACCOUNTS -> if (MainTab.ACCOUNTS in tabs) AccountsTab() else {
                    Column(Modifier.fillMaxSize().statusBarsPadding()) {
                        JvyBackButton({ selectTab(accountsReturnTab) })
                        BoxWithConstraints(Modifier.weight(1f)) { AccountsTab() }
                    }
                }
                MainTab.PLAN -> MainToolsHub(planning = true)
                MainTab.NET_WORTH -> com.ivy.networth.NetWorthTab()
                MainTab.MORE -> MainToolsHub(planning = false, onEditNavigation = { editNavigation = true },
                    onAccounts = { selectTab(MainTab.ACCOUNTS) }, tabs = tabs)
                else -> {
                    val destination = checkNotNull(mainDestinationByTab.getValue(tab).screen)
                    EmbeddedDestination(destination) {
                        CompositionLocalProvider(LocalJvyRootDestination provides true) { render(destination) }
                    }
                }
            }
        }
    }

    if (editNavigation) EditMainNavigation(tabs, { editNavigation = false }, saveTabs)

    AccountModal(
        modal = accountModalData,
        onCreateAccount = onCreateAccount,
        onEditAccount = { _, _, complete -> complete(Result.failure(IllegalStateException("Editing is unavailable in this create-only context."))) },
        dismiss = {
            onAccountModalChange(null, accountModalData?.id)
        }
    )
}

internal fun mainUsesFloatingDock(width: Dp, fontScale: Float): Boolean =
    width >= 360.dp && mainNavigationRailWidth(width, fontScale) == 0.dp && fontScale <= 1.3f

@Composable
internal fun BoxWithConstraintsScope.MainShellLayout(
    tab: MainTab,
    selectTab: (MainTab) -> Unit,
    destinations: List<MainDestination>,
    action: @Composable () -> Unit = {},
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    val rail = mainNavigationRailWidth(maxWidth, fontScale)
    val selected = selectedMainTab(tab, destinations.map { it.tab })
    val floating = mainUsesFloatingDock(maxWidth, fontScale)
    if (floating) {
        var overlayHeight by remember { mutableStateOf(0) }
        val clearance = with(LocalDensity.current) { overlayHeight.toDp() }
        Box(Modifier.fillMaxSize().navigationBarsPadding()) {
            val usesListPadding = mainDestinationByTab.getValue(tab).screen == null ||
                tab == MainTab.REIMBURSEMENTS || tab == MainTab.BILL_SPLITS
            val insets = if (usesListPadding) Modifier else Modifier.padding(bottom = clearance)
            BoxWithConstraints(Modifier.fillMaxSize().then(insets)) {
                CompositionLocalProvider(LocalJvyBottomOverlay provides if (usesListPadding) clearance else 0.dp) {
                    content()
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { overlayHeight = it.height }) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { action() }
                MainNavigation(selected, selectTab, rail, destinations = destinations, floating = true)
            }
        }
        return
    }
    Row(Modifier.fillMaxSize().navigationBarsPadding()) {
        if (rail != 0.dp) MainNavigation(selected, selectTab, rail, destinations = destinations)
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), content = content)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { action() }
            if (rail == 0.dp) MainNavigation(selected, selectTab, rail, destinations = destinations, floating = floating)
        }
    }
}

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Preview
@Composable
private fun PreviewMainScreen() {
    IvyWalletPreview {
        UI(
            screen = MainScreen,
            tab = MainTab.HOME,
            baseCurrency = "BGN",
            selectTab = {},
            onCreateAccount = { _, _ -> }
        )
    }
}
