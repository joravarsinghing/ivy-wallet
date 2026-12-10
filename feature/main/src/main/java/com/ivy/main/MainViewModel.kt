package com.ivy.main

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivy.base.legacy.SharedPrefs
import com.ivy.data.repository.CurrencyRepository
import com.ivy.domain.usecase.exchange.SyncExchangeRatesUseCase
import com.ivy.frp.test.TestIdlingResource
import com.ivy.legacy.IvyWalletCtx
import com.ivy.legacy.data.model.MainTab
import com.ivy.legacy.domain.deprecated.logic.AccountCreator
import com.ivy.legacy.utils.asLiveData
import com.ivy.legacy.utils.ioThread
import com.ivy.navigation.MainScreen
import com.ivy.navigation.Navigation
import com.ivy.wallet.domain.deprecated.logic.model.CreateAccountData
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val ivyContext: IvyWalletCtx,
    private val nav: Navigation,
    private val syncExchangeRatesUseCase: SyncExchangeRatesUseCase,
    private val accountCreator: AccountCreator,
    private val sharedPrefs: SharedPrefs,
    private val currencyRepository: CurrencyRepository,
) : ViewModel() {

    private val _currency = MutableLiveData<String>()
    val currency = _currency.asLiveData()

    internal var navigationTabs by mutableStateOf(readMainTabs(sharedPrefs.getString("jvy_navigation_tabs", null)))
        private set

    internal fun saveNavigationTabs(tabs: List<MainTab>) {
        require(validMainTabs(tabs))
        navigationTabs = tabs.toList()
        sharedPrefs.putString("jvy_navigation_tabs", tabs.joinToString(",") { it.name })
        if (ivyContext.mainTab !in tabs) selectTab(MainTab.MORE)
    }

    fun start(screen: MainScreen) {
        nav.onBackPressed[screen] = {
            if (ivyContext.mainTab != MainTab.HOME) {
                ivyContext.selectMainTab(if (ivyContext.mainTab == MainTab.ACCOUNTS && MainTab.ACCOUNTS !in navigationTabs)
                    accountsReturnTab() else MainTab.HOME)
                true
            } else {
                // Exiting (the backstack will close the app)
                false
            }
        }

        viewModelScope.launch {
            TestIdlingResource.increment()

            val baseCurrency = currencyRepository.getBaseCurrency()
            _currency.value = baseCurrency.code

            ivyContext.dataBackupCompleted =
                sharedPrefs.getBoolean(SharedPrefs.DATA_BACKUP_COMPLETED, false)

            ioThread {
                // Sync exchange rates
                syncExchangeRatesUseCase.sync(baseCurrency)
            }

            TestIdlingResource.decrement()
        }
    }

    internal fun accountsReturnTab(): MainTab =
        ivyContext.accountsReturnTab?.takeIf { it != MainTab.ACCOUNTS && it in navigationTabs } ?: MainTab.MORE

    fun selectTab(tab: MainTab) {
        ivyContext.selectMainTab(tab)
    }

    val editorModals = com.ivy.legacy.ui.EditorModalHost()
    var accountModalData: com.ivy.wallet.ui.theme.modal.edit.AccountModalData?
        get() = editorModals.account
        private set(value) { editorModals.account = value }

    fun changeAccountModal(data: com.ivy.wallet.ui.theme.modal.edit.AccountModalData?, expectedId: java.util.UUID? = null) {
        if (expectedId == null || accountModalData?.id == expectedId) accountModalData = data
    }

    fun createAccount(data: CreateAccountData, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            TestIdlingResource.increment()

            try { accountCreator.createAccount(data, onResult) {} }
            finally { TestIdlingResource.decrement() }
        }
    }
}
