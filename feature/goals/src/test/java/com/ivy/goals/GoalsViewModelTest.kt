package com.ivy.goals

import com.ivy.base.time.TimeProvider
import com.ivy.data.db.entity.GoalEntity
import com.ivy.data.repository.CategoryRepository
import com.ivy.data.repository.CurrencyRepository
import com.ivy.data.repository.GoalRepository
import com.ivy.domain.usecase.financialhealth.FinancialHealthStore
import com.ivy.domain.usecase.financialhealth.FinancialHealthUserData
import com.ivy.domain.usecase.financialhealth.SafetyNetSnapshot
import com.ivy.domain.usecase.financialhealth.SafetyNetUseCase
import com.ivy.domain.usecase.financialhealth.calculateSafetyNetTarget
import com.ivy.domain.usecase.financialhealth.EmergencyBaselineResult
import com.ivy.wallet.domain.action.account.AccountsAct
import com.ivy.wallet.domain.action.account.CalcAccBalanceAct
import com.ivy.wallet.domain.action.settings.BaseCurrencyAct
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlinx.collections.immutable.persistentListOf
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class GoalsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<GoalRepository>()
    private val accounts = mockk<AccountsAct>()
    private val currency = mockk<BaseCurrencyAct>()
    private val clock = mockk<TimeProvider>()
    private val safetyNet = mockk<SafetyNetUseCase>()
    private val healthStore = mockk<FinancialHealthStore>()
    private val categories = mockk<CategoryRepository>()
    private var stored: GoalEntity? = null
    private var healthData = FinancialHealthUserData(emergencyMonthsTarget = 6)

    private fun sampleSafetyNet(months: Int = 6) = SafetyNetSnapshot(
        asOfDate = LocalDate.of(2026, 10, 26),
        currency = "USD",
        target = calculateSafetyNetTarget(
            baseline = EmergencyBaselineResult(
                monthlyBaseline = java.math.BigDecimal("1000"),
                monthsUsed = 3,
                usedConfirmedOverride = false,
                explanation = "sample",
            ),
            currency = "USD",
            targetMonths = months,
            reservedAmount = java.math.BigDecimal("1000"),
        ),
        hasEssentialCategories = true,
        essentialCategoryIds = setOf("living"),
        uncategorizedTransactions = 0,
        hasPostedHistory = true,
        emergencyGoalIds = emptyList(),
    )

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { currency(Unit) } returns "USD"
        coEvery { accounts(Unit) } returns persistentListOf()
        every { clock.localDateNow() } returns LocalDate.of(2026, 10, 26)
        every { clock.utcNow() } returns LocalDate.of(2026, 10, 26).atStartOfDay().toInstant(ZoneOffset.UTC)
        every { clock.getZoneId() } returns ZoneOffset.UTC
        coEvery { repository.findActiveGoals() } answers { listOfNotNull(stored) }
        coEvery { repository.findAllocations(any()) } returns emptyList()
        coEvery { repository.findGoal(any()) } answers { stored }
        coEvery { repository.saveGoalWithAllocations(any(), any()) } coAnswers { stored = firstArg() }
        coEvery { safetyNet(any(), any(), any()) } answers { sampleSafetyNet(healthData.emergencyMonthsTarget) }
        coEvery { healthStore.readUserData() } answers { healthData }
        coEvery { healthStore.saveUserData(any()) } coAnswers { healthData = firstArg() }
        coEvery { categories.findAll() } returns emptyList()
    }
    @After fun tearDown() { Dispatchers.resetMain() }
    private fun viewModel() = GoalsViewModel(
        repository, accounts, mockk<CalcAccBalanceAct>(), mockk<CurrencyRepository>(), currency, clock,
        categories, safetyNet, healthStore,
    )
    private fun assertLoaded(vm: GoalsViewModel) {
        assertFalse(vm.uiState.value.loading)
        assertNull(vm.uiState.value.error)
        assertEquals("USD", vm.uiState.value.baseCurrency)
    }
    private fun goal() = Goal(name = "Laptop", type = GoalType.PURCHASE, targetAmount = 9500.0,
        currency = "USD", deadline = LocalDate.of(2027, 4, 23))

    @Test fun `save keeps the actual date and publishes authoritative persisted data`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertLoaded(vm)
        vm.onEvent(GoalsScreenEvent.GoalCreated(goal()))
        assertTrue(vm.uiState.value.saving)
        assertTrue(vm.uiState.value.goals.isEmpty())
        advanceUntilIdle()
        assertEquals(LocalDate.of(2027, 4, 23).atStartOfDay().toInstant(ZoneOffset.UTC), stored!!.deadline)
        assertEquals(LocalDate.of(2027, 4, 23), vm.uiState.value.goals.single().deadline)
        assertEquals(1L, vm.uiState.value.saveRevision)
        assertFalse(vm.uiState.value.saving)
        assertNull(vm.uiState.value.error)
    }
    @Test fun `malformed legacy deadline is rejected without a storage write`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertLoaded(vm)
        vm.onEvent(GoalsScreenEvent.GoalCreated(goal().copy(deadline = null, deadlineLabel = "Apirhfifkf1f 27289")))
        advanceUntilIdle()
        coVerify(exactly = 0) { repository.saveGoalWithAllocations(any(), any()) }
        assertNotNull(vm.uiState.value.error)
        assertFalse(vm.uiState.value.saving)
        assertTrue(vm.uiState.value.goals.isEmpty())
        assertEquals(0L, vm.uiState.value.saveRevision)
    }
    @Test fun `failed save remains retryable without a phantom goal`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertLoaded(vm)
        coEvery { repository.saveGoalWithAllocations(any(), any()) } throws IllegalStateException("Storage unavailable")
        vm.onEvent(GoalsScreenEvent.GoalCreated(goal()))
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.error)
        assertTrue(vm.uiState.value.goals.isEmpty())
        assertFalse(vm.uiState.value.saving)
        assertEquals(0L, vm.uiState.value.saveRevision)
        coEvery { repository.saveGoalWithAllocations(any(), any()) } coAnswers { stored = firstArg() }
        vm.onEvent(GoalsScreenEvent.GoalCreated(goal()))
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.goals.size)
        assertEquals(1L, vm.uiState.value.saveRevision)
        assertNull(vm.uiState.value.error)
    }
    @Test fun `nonfinite reservations cannot enter the database`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertLoaded(vm)
        vm.onEvent(GoalsScreenEvent.GoalUpdated(goal().copy(allocations = listOf(GoalAllocation("bank", Double.POSITIVE_INFINITY)))))
        advanceUntilIdle()
        coVerify(exactly = 0) { repository.saveGoalWithAllocations(any(), any()) }
        assertNotNull(vm.uiState.value.error)
    }
    @Test fun `saved goal is not submitted again when refresh fails`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertLoaded(vm)
        coEvery { repository.findActiveGoals() } throws IllegalStateException("Refresh unavailable")
        vm.onEvent(GoalsScreenEvent.GoalCreated(goal()))
        advanceUntilIdle()
        assertNotNull(stored)
        assertEquals(1L, vm.uiState.value.saveRevision)
        assertFalse(vm.uiState.value.saving)
        assertTrue(vm.uiState.value.error!!.contains("was saved"))
        coEvery { repository.findActiveGoals() } answers { listOfNotNull(stored) }
        vm.onEvent(GoalsScreenEvent.Retry)
        advanceUntilIdle()
        assertLoaded(vm)
        assertEquals(1, vm.uiState.value.goals.size)
        coVerify(exactly = 1) { repository.saveGoalWithAllocations(any(), any()) }
    }
    @Test fun `saving before initial load cannot use the placeholder currency`() = runTest(dispatcher) {
        val vm = viewModel()
        assertTrue(vm.uiState.value.loading)
        vm.onEvent(GoalsScreenEvent.GoalCreated(goal().copy(currency = "AED")))
        advanceUntilIdle()
        assertLoaded(vm)
        coVerify(exactly = 0) { repository.saveGoalWithAllocations(any(), any()) }
    }

    @Test fun `safety net months persist and reload the derived target`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertLoaded(vm)
        assertEquals(6, vm.uiState.value.safetyNet?.target?.targetMonths)
        vm.onEvent(GoalsScreenEvent.SetSafetyNetMonths(12))
        advanceUntilIdle()
        assertEquals(12, healthData.emergencyMonthsTarget)
        assertEquals(12, vm.uiState.value.safetyNet?.target?.targetMonths)
        assertNull(vm.uiState.value.error)
        assertFalse(vm.uiState.value.saving)
    }

    @Test fun `essential categories are saved from Goals without leaving the planning flow`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertLoaded(vm)
        vm.onEvent(GoalsScreenEvent.ToggleEssentialCategory("housing"))
        advanceUntilIdle()
        assertEquals(listOf("housing"), healthData.essentialCategoryIds)
        vm.onEvent(GoalsScreenEvent.ToggleEssentialCategory("housing"))
        advanceUntilIdle()
        assertTrue(healthData.essentialCategoryIds.isEmpty())
        assertNull(vm.uiState.value.error)
        assertFalse(vm.uiState.value.saving)
    }

    @Test fun `safety net target can become an emergency fund goal`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val snapshot = requireNotNull(vm.uiState.value.safetyNet)
        val target = requireNotNull(snapshot.target.targetAmount)
        vm.onEvent(GoalsScreenEvent.GoalCreated(
            Goal(
                name = "Safety net",
                type = GoalType.EMERGENCY_FUND,
                targetAmount = target.toDouble(),
                currency = snapshot.currency,
            ),
        ))
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.safetyNet)
        assertEquals(com.ivy.data.db.entity.GoalKind.EMERGENCY_FUND, stored?.kind)
        assertEquals(6000.0, stored?.targetAmount ?: 0.0, 0.01)
        assertEquals(1L, vm.uiState.value.saveRevision)
    }

    @Test fun `safety net failure cannot block the goals list`() = runTest(dispatcher) {
        stored = GoalEntity(name = "Laptop", kind = com.ivy.data.db.entity.GoalKind.PURCHASE, targetAmount = 9500.0)
        coEvery { safetyNet(any(), any(), any()) } throws IllegalStateException("Optional insight unavailable")
        val vm = viewModel()
        advanceUntilIdle()
        assertLoaded(vm)
        assertNull(vm.uiState.value.safetyNet)
        assertEquals(1, vm.uiState.value.goals.size)
    }
}
