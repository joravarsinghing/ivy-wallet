package com.ivy.wallet.domain.action.budget

import com.ivy.data.model.Expense
import com.ivy.data.model.Transaction
import com.ivy.data.temp.migration.getAccountId
import com.ivy.data.temp.migration.getValue
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.datamodel.Budget
import com.ivy.wallet.domain.action.exchange.ExchangeAct
import com.ivy.wallet.domain.pure.exchange.ExchangeData
import com.ivy.wallet.domain.pure.transaction.trnCurrency
import java.math.BigDecimal
import javax.inject.Inject

class BudgetSpendingCalculator @Inject constructor(private val exchange: ExchangeAct) {
    data class Spending(val amount: BigDecimal, val complete: Boolean)

    suspend fun calculate(
        budget: Budget,
        transactions: List<Transaction>,
        accounts: List<Account>,
        currency: String,
    ): Spending {
        val accountIds = budget.parseAccountIds().toSet()
        val categoryIds = budget.parseCategoryIds().toSet()
        var spent = BigDecimal.ZERO
        var complete = true
        for (expense in transactions.filterIsInstance<Expense>()) {
            if (accountIds.isNotEmpty() && expense.getAccountId() !in accountIds) continue
            if (categoryIds.isNotEmpty() && expense.category?.value !in categoryIds) continue
            val converted = exchange(ExchangeAct.Input(
                ExchangeData(baseCurrency = currency, fromCurrency = trnCurrency(expense, accounts, currency)),
                expense.getValue(),
            )).orNull()
            if (converted == null) complete = false else spent += converted
        }
        return Spending(spent, complete)
    }
}
