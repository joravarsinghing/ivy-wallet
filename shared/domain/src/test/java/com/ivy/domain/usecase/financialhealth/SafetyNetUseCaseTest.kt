package com.ivy.domain.usecase.financialhealth

import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.ExchangeRatesDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.entity.AccountEntity
import com.ivy.data.db.entity.ExchangeRateEntity
import com.ivy.data.db.entity.GoalAllocationEntity
import com.ivy.data.db.entity.GoalEntity
import com.ivy.data.db.entity.GoalKind
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.repository.GoalRepository
import com.ivy.domain.usecase.networth.WealthWorkspaceUseCase
import com.ivy.base.model.TransactionType
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import org.junit.Test

class SafetyNetUseCaseTest {
    private val transactionDao = mockk<TransactionDao>()
    private val accountDao = mockk<AccountDao>()
    private val exchangeRatesDao = mockk<ExchangeRatesDao>()
    private val goalRepository = mockk<GoalRepository>()
    private val store = mockk<FinancialHealthStore>()
    private val wealth = mockk<WealthWorkspaceUseCase>()

    private fun useCase() = SafetyNetUseCase(
        transactionDao, accountDao, exchangeRatesDao, goalRepository, store, wealth,
    )

    private fun account(id: UUID, currency: String = "AED") = AccountEntity(
        name = "Account", currency = currency, color = 0, id = id,
    )

    private fun tx(
        accountId: UUID,
        date: String,
        type: TransactionType,
        amount: String,
        categoryId: UUID? = null,
    ) = TransactionEntity(
        accountId = accountId,
        type = type,
        amount = amount.toDouble(),
        dateTime = LocalDate.parse(date).atStartOfDay().toInstant(ZoneOffset.UTC),
        categoryId = categoryId,
    )

    @Test
    fun `derives baseline from reconciled essential months and uses emergency goal reservations`() = runTest {
        coEvery { wealth.load(any(), any(), any(), any()) } throws IllegalStateException("No wealth setup")
        val accountId = UUID.randomUUID()
        val living = UUID.randomUUID()
        val goalId = UUID.randomUUID()
        coEvery { accountDao.findAll(deleted = false) } returns listOf(account(accountId))
        coEvery { exchangeRatesDao.findAll() } returns flowOf(emptyList<ExchangeRateEntity>())
        coEvery { store.readUserData() } returns FinancialHealthUserData(
            essentialCategoryIds = listOf(living.toString()),
            emergencyMonthsTarget = 6,
        )
        coEvery { transactionDao.findAll() } returns listOf(
            tx(accountId, "2026-01-01", TransactionType.INCOME, "1000"),
            tx(accountId, "2026-01-02", TransactionType.EXPENSE, "300", living),
            tx(accountId, "2026-02-01", TransactionType.INCOME, "1000"),
            tx(accountId, "2026-02-02", TransactionType.EXPENSE, "400", living),
            tx(accountId, "2026-03-01", TransactionType.INCOME, "1000"),
            tx(accountId, "2026-03-02", TransactionType.EXPENSE, "500", living),
        )
        val goal = GoalEntity(name = "Safety net", kind = GoalKind.EMERGENCY_FUND, targetAmount = 6000.0, id = goalId)
        coEvery { goalRepository.findActiveGoals() } returns listOf(goal)
        coEvery { goalRepository.findAllocations(goalId) } returns listOf(
            GoalAllocationEntity(goalId = goalId, accountId = accountId, reservedAmount = 1200.0),
        )

        val result = useCase()(baseCurrency = "AED", asOfDate = LocalDate.of(2026, 4, 10), zoneId = ZoneOffset.UTC)

        result.hasEssentialCategories shouldBe true
        result.hasPostedHistory shouldBe true
        result.emergencyGoalIds shouldBe listOf(goalId.toString())
        result.target.monthsUsed shouldBe 3
        result.target.monthlyEssentialBaseline shouldBe BigDecimal("400.00")
        result.target.targetAmount shouldBe BigDecimal("2400.00")
        result.target.reservedAmount shouldBe BigDecimal("1200.00")
        result.target.remainingAmount shouldBe BigDecimal("1200.00")
        result.target.coverageMonths shouldBe BigDecimal("3.00")
        result.uncategorizedTransactions shouldBe 0
    }

    @Test
    fun `uncategorized spending stays optional and does not block the automatic baseline`() = runTest {
        coEvery { wealth.load(any(), any(), any(), any()) } throws IllegalStateException("No wealth setup")
        val accountId = UUID.randomUUID()
        val living = UUID.randomUUID()
        coEvery { accountDao.findAll(deleted = false) } returns listOf(account(accountId))
        coEvery { exchangeRatesDao.findAll() } returns flowOf(emptyList<ExchangeRateEntity>())
        coEvery { store.readUserData() } returns FinancialHealthUserData(
            essentialCategoryIds = listOf(living.toString()),
        )
        coEvery { transactionDao.findAll() } returns listOf(
            tx(accountId, "2026-01-01", TransactionType.INCOME, "1000"),
            tx(accountId, "2026-01-02", TransactionType.EXPENSE, "300", living),
            tx(accountId, "2026-02-01", TransactionType.INCOME, "1000"),
            tx(accountId, "2026-02-02", TransactionType.EXPENSE, "400", living),
            tx(accountId, "2026-03-01", TransactionType.INCOME, "1000"),
            tx(accountId, "2026-03-02", TransactionType.EXPENSE, "500", null),
        )
        coEvery { goalRepository.findActiveGoals() } returns emptyList()

        val result = useCase()(baseCurrency = "AED", asOfDate = LocalDate.of(2026, 4, 10), zoneId = ZoneOffset.UTC)

        result.target.hasTarget shouldBe true
        result.target.monthlyEssentialBaseline shouldBe BigDecimal("400.00")
        result.target.tentative shouldBe false
        result.target.reservedAmount.compareTo(BigDecimal.ZERO) shouldBe 0
        result.uncategorizedTransactions shouldBe 1
        result.wealthScore.score shouldBe 10
    }
}
