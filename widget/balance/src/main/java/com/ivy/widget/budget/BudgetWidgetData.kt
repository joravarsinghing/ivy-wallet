package com.ivy.widget.budget

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.time.TimeConverter
import com.ivy.base.time.TimeProvider
import com.ivy.security.AuthSessionController
import kotlinx.coroutines.flow.first
import com.ivy.legacy.data.model.TimePeriod
import com.ivy.legacy.data.model.toCloseTimeRange
import com.ivy.wallet.domain.action.account.AccountsAct
import com.ivy.wallet.domain.action.budget.BudgetSpendingCalculator
import com.ivy.wallet.domain.action.budget.BudgetsAct
import com.ivy.wallet.domain.action.settings.BaseCurrencyAct
import com.ivy.wallet.domain.action.transaction.HistoryTrnsAct
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class BudgetWidgetTheme { SYSTEM, LIGHT, DARK, AMOLED }

internal data class BudgetWidgetSettings(
    val budgetId: String?,
    val theme: BudgetWidgetTheme = BudgetWidgetTheme.SYSTEM,
    val transparency: Int = 0,
) {
    companion object {
        const val MAX_TRANSPARENCY = 100
        val budgetKey = stringPreferencesKey("budget_id")
        val themeKey = stringPreferencesKey("budget_theme")
        val transparencyKey = intPreferencesKey("budget_transparency")
        val refreshKey = longPreferencesKey("budget_refresh")
        fun from(prefs: Preferences) = BudgetWidgetSettings(
            prefs[budgetKey],
            BudgetWidgetTheme.entries.firstOrNull { it.name == prefs[themeKey] } ?: BudgetWidgetTheme.SYSTEM,
            prefs[transparencyKey]?.coerceIn(0, MAX_TRANSPARENCY) ?: 0,
        )
    }
}

internal sealed interface BudgetWidgetData {
    data object Loading : BudgetWidgetData
    data object Hidden : BudgetWidgetData
    data object NoBudget : BudgetWidgetData
    data object Unavailable : BudgetWidgetData
    data class Summary(
        val name: String,
        val currency: String,
        val remaining: BigDecimal,
        val budgetAmount: BigDecimal = BigDecimal.ZERO,
        val spent: BigDecimal = BigDecimal.ZERO,
    ) : BudgetWidgetData
}

internal class BudgetWidgetRepository @Inject constructor(
    private val budgets: BudgetsAct,
    private val accounts: AccountsAct,
    private val history: HistoryTrnsAct,
    private val currency: BaseCurrencyAct,
    private val calculator: BudgetSpendingCalculator,
    private val sharedPrefs: SharedPrefs,
    private val authSession: AuthSessionController,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
) {
    fun isHidden(): Boolean = authSession.locked.value != false || authSession.settings.value.enabled ||
        authSession.storageError.value != null || sharedPrefs.getBoolean(SharedPrefs.APP_LOCK_ENABLED, false) ||
        sharedPrefs.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false)

    suspend fun choices(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        authSession.locked.first { it != null }
        if (isHidden()) emptyList() else budgets(Unit).map { it.id.toString() to it.name }
    }

    suspend fun read(budgetId: String?): BudgetWidgetData = withContext(Dispatchers.IO) {
        authSession.locked.first { it != null }
        if (isHidden()) return@withContext BudgetWidgetData.Hidden
        val budget = budgets(Unit).firstOrNull { it.id.toString() == budgetId }
            ?: return@withContext BudgetWidgetData.NoBudget
        val code = currency(Unit)
        val startDay = sharedPrefs.getInt(SharedPrefs.START_DATE_OF_MONTH, 1)
        val range = TimePeriod.currentMonth(startDay, timeProvider.localDateNow()).toRange(startDay, timeConverter, timeProvider)
        val spending = calculator.calculate(budget, history(range.toCloseTimeRange()), accounts(Unit), code)
        if (isHidden()) return@withContext BudgetWidgetData.Hidden
        if (!spending.complete) return@withContext BudgetWidgetData.Unavailable
        val budgetAmount = BigDecimal.valueOf(budget.amount).setScale(2, RoundingMode.HALF_EVEN)
        val remaining = budgetAmount - spending.amount.setScale(2, RoundingMode.HALF_EVEN)
        BudgetWidgetData.Summary(
            name = budget.name,
            currency = code,
            remaining = remaining,
            budgetAmount = budgetAmount,
            spent = spending.amount.setScale(2, RoundingMode.HALF_EVEN),
        )
    }
}
