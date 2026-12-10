package com.ivy.main

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
    val rail = mainNavigationRailWidth(maxWidth, LocalDensity.current.fontScale)
    // Reserve real space for the rail. The previous overlaid rail obscured content
    // on folding/desktop windows rather than participating in layout.
    MainContentWindow(rail) {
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
                    val bottom = if (rail == 0.dp) mainBottomNavigationHeight(LocalDensity.current.fontScale) else 0.dp
                    val insets = if (rail == 0.dp) Modifier.padding(bottom = bottom).navigationBarsPadding() else Modifier
                    BoxWithConstraints(insets.fillMaxSize()) {
                        EmbeddedDestination(destination) {
                            CompositionLocalProvider(LocalJvyRootDestination provides true) { render(destination) }
                        }
                    }
                }
            }
        }
    }


    BottomBar(
        tab = tab,
        selectTab = selectTab,
        destinations = tabs.map(mainDestinationByTab::getValue),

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

/** One production content boundary, also exercised with real feature content in shell tests. */
@Composable
internal fun MainContentWindow(railWidth: Dp, content: @Composable BoxWithConstraintsScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(start = railWidth), content = content)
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
