package com.ivy.budgets

import com.ivy.data.db.dao.read.ExchangeRatesDao
import com.ivy.data.db.entity.ExchangeRateEntity
import com.ivy.data.model.AccountId
import com.ivy.data.model.CategoryId
import com.ivy.data.model.Expense
import com.ivy.data.model.Income
import com.ivy.data.model.PositiveValue
import com.ivy.data.model.TransactionId
import com.ivy.data.model.TransactionMetadata
import com.ivy.data.model.primitive.AssetCode
import com.ivy.data.model.primitive.PositiveDouble
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.datamodel.Budget
import com.ivy.wallet.domain.action.budget.BudgetSpendingCalculator
import com.ivy.wallet.domain.action.exchange.ExchangeAct
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetSpendingCalculatorTest {
    private val wallet = Account("Bank", 0, "AED")
    private val travel = Account("Travel", 0, "EUR")
    private val category = CategoryId(UUID.randomUUID())
    private val otherCategory = CategoryId(UUID.randomUUID())
    private val calculator = BudgetSpendingCalculator(ExchangeAct(object : ExchangeRatesDao {
        override fun findAll() = flowOf(emptyList<ExchangeRateEntity>())
        override suspend fun findAllManuallyOverridden() = emptyList<ExchangeRateEntity>()
        override suspend fun findByBaseCurrencyAndCurrency(baseCurrency: String, currency: String): ExchangeRateEntity? = null
    }))
    private val budget = Budget("Food", 500.0, category.value.toString(), wallet.id.toString(), orderId = 0.0)

    @Test fun countsOnlyExpensesForTheBudgetCategoryAndAccounts() = runBlocking {
        val expense = expense(wallet, category, 120.0)
        val income = Income(expense.id, null, null, category, Instant.EPOCH, true,
            expense.metadata, emptyList(), expense.value, expense.account)
        val spending = calculator.calculate(
            budget, listOf(expense, income, expense(wallet, otherCategory, 300.0), expense(travel, category, 50.0)),
            listOf(wallet, travel), "AED",
        )
        assertEquals(0, BigDecimal("120").compareTo(spending.amount))
        assertTrue(spending.complete)
    }

    @Test fun missingExchangeRateMakesRemainingSpendingUncertain() = runBlocking {
        val spending = calculator.calculate(budget.copy(accountIdsSerialized = null),
            listOf(expense(wallet, category, 120.0), expense(travel, category, 50.0)),
            listOf(wallet, travel), "AED",
        )
        assertEquals(0, BigDecimal("120").compareTo(spending.amount))
        assertFalse(spending.complete)
    }

    private fun expense(account: Account, category: CategoryId, amount: Double) = Expense(
        id = TransactionId(UUID.randomUUID()),
        title = null,
        description = null,
        category = category,
        time = Instant.EPOCH,
        settled = true,
        metadata = TransactionMetadata(null, null, loanRecordId = null),
        tags = emptyList(),
        value = PositiveValue(PositiveDouble.unsafe(amount), AssetCode.unsafe(checkNotNull(account.currency))),
        account = AccountId(account.id),
    )
}
