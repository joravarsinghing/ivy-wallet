package com.ivy.widget.home

import com.ivy.base.legacy.Theme
import com.ivy.base.legacy.Transaction
import com.ivy.base.model.TransactionType
import com.ivy.base.time.TimeProvider
import com.ivy.base.time.impl.TestTimeConverter
import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.CategoryDao
import com.ivy.data.db.dao.read.ExchangeRatesDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.entity.ExchangeRateEntity
import com.ivy.data.model.Account as DomainAccount
import com.ivy.data.model.AccountId
import com.ivy.data.model.primitive.AssetCode
import com.ivy.data.model.primitive.ColorInt
import com.ivy.data.model.primitive.NotBlankTrimmedString
import com.ivy.data.repository.AccountRepository
import com.ivy.data.repository.GoalRepository
import com.ivy.data.repository.SavedAnalyticsRepository
import com.ivy.data.settlements.SettlementRepository
import com.ivy.domain.usecase.financialhealth.SafetyNetUseCase
import com.ivy.legacy.datamodel.Settings
import com.ivy.security.AuthSessionController
import com.ivy.security.SecuritySettings
import com.ivy.security.UnlockMode
import com.ivy.wallet.domain.action.account.CalcAccBalanceAct
import com.ivy.wallet.domain.action.exchange.ExchangeAct
import com.ivy.wallet.domain.action.settings.SettingsAct
import com.ivy.wallet.domain.action.transaction.HistoryWithDateDivsAct
import com.ivy.wallet.domain.action.wallet.CalcWalletBalanceAct
import com.ivy.wallet.io.persistence.datastore.IvyDataStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Multi-currency widget fixtures compared against the same actions that power Accounts.
 * Base currency is AED; USD and EUR balances are converted, never added raw.
 */
class HomeWidgetMultiCurrencyTest {
    private val today = LocalDate.of(2026, 12, 30)
    private val rates = mutableMapOf("USD" to 3.67, "EUR" to 3.95)

    private data class Fixture(val id: UUID, val name: String, val currency: String, val balance: BigDecimal, val color: Int)

    private fun fixtures(): List<Fixture> = listOf(
        Fixture(UUID.fromString("00000000-0000-0000-0000-000000000001"), "Everyday AED", "AED", BigDecimal("200.00"), 0xff168059.toInt()),
        Fixture(UUID.fromString("00000000-0000-0000-0000-000000000002"), "Travel USD", "USD", BigDecimal("100.00"), 0xff487ccc.toInt()),
        Fixture(UUID.fromString("00000000-0000-0000-0000-000000000003"), "Holiday EUR", "EUR", BigDecimal("50.00"), 0xff8964ce.toInt()),
    )

    private fun domainAccount(f: Fixture, order: Int) = DomainAccount(
        AccountId(f.id), NotBlankTrimmedString.unsafe(f.name), AssetCode.unsafe(f.currency),
        ColorInt(f.color), null, includeInBalance = true, orderNum = order.toDouble(),
    )

    private fun legacyAccount(f: Fixture, order: Int) = com.ivy.legacy.datamodel.Account(
        name = f.name, color = f.color, currency = f.currency, orderNum = order.toDouble(),
        includeInBalance = true, id = f.id,
    )

    private class Harness(
        val repository: HomeWidgetRepository,
        val walletBalance: CalcWalletBalanceAct,
        val history: HistoryWithDateDivsAct,
    )

    private fun harness(
        data: List<Fixture> = fixtures(),
        historyTransactions: List<Transaction> = emptyList(),
    ): Harness = runBlocking {
        val rateDao = mockk<ExchangeRatesDao>()
        coEvery { rateDao.findByBaseCurrencyAndCurrency(any(), any()) } answers {
            val base = firstArg<String>()
            val code = secondArg<String>()
            rates[code]?.let { ExchangeRateEntity(base, code, it) }
        }
        val accountsAct = mockk<com.ivy.wallet.domain.action.account.AccountsAct>()
        coEvery { accountsAct(Unit) } returns data.mapIndexed { index, f -> legacyAccount(f, index) }.toImmutableList()
        val balances = data.associate { it.id to it.balance }
        val calcAcc = mockk<CalcAccBalanceAct>()
        coEvery { calcAcc(any()) } answers {
            val input = firstArg<CalcAccBalanceAct.Input>()
            CalcAccBalanceAct.Output(input.account, balances.getValue(input.account.id.value))
        }
        val exchangeAct = ExchangeAct(rateDao)
        val walletAct = CalcWalletBalanceAct(accountsAct, calcAcc, exchangeAct)

        val accountRepository = mockk<AccountRepository>()
        coEvery { accountRepository.findAll() } returns data.mapIndexed { index, f -> domainAccount(f, index) }

        val settingsAct = mockk<SettingsAct>()
        coEvery { settingsAct(Unit) } returns Settings(Theme.LIGHT, "AED", BigDecimal.ZERO, "Test")

        val history = mockk<HistoryWithDateDivsAct>()
        coEvery { history(any()) } returns historyTransactions.toImmutableList()

        val settlements = mockk<SettlementRepository>(relaxed = true)
        coEvery { settlements.nonPersonalCashflowIds() } returns emptySet()

        val sharedPrefs = mockk<com.ivy.base.legacy.SharedPrefs>(relaxed = true)
        every { sharedPrefs.getBoolean(any(), any()) } returns false
        val auth = mockk<AuthSessionController>(relaxed = true)
        every { auth.locked } returns MutableStateFlow(false)
        every { auth.settings } returns MutableStateFlow(SecuritySettings(UnlockMode.OFF, false, false))
        every { auth.storageError } returns MutableStateFlow(null)

        val timeProvider = mockk<TimeProvider>()
        every { timeProvider.localDateNow() } returns today
        every { timeProvider.getZoneId() } returns ZoneId.of("UTC")
        val dataStore = mockk<IvyDataStore>(relaxed = true)

        val repository = HomeWidgetRepository(
            settingsAct = settingsAct,
            accountRepository = accountRepository,
            calcAccBalanceAct = calcAcc,
            calcWalletBalanceAct = walletAct,
            history = history,
            categoryDao = mockk<CategoryDao>(relaxed = true),
            transactionDao = mockk<TransactionDao>(relaxed = true),
            accountDao = mockk<AccountDao>(relaxed = true),
            exchangeRatesDao = rateDao,
            goalRepository = mockk<GoalRepository>(relaxed = true),
            settlements = settlements,
            savedAnalytics = mockk<SavedAnalyticsRepository>(relaxed = true),
            safetyNetUseCase = mockk<SafetyNetUseCase>(relaxed = true),
            sharedPrefs = sharedPrefs,
            authSession = auth,
            timeProvider = timeProvider,
            timeConverter = TestTimeConverter(),
            dataStore = dataStore,
        )
        Harness(repository, walletAct, history)
    }

    @Test
    fun accountSummaryMatchesAccountsConversionForAedUsdEur() = runBlocking {
        val h = harness()
        val expectedTotal = h.walletBalance(CalcWalletBalanceAct.Input(baseCurrency = "AED"))
        val widget = h.repository.load(
            HomeWidgetSettings(cardId = HomeWidgetCardId.ACCOUNT_SUMMARY),
            HomeWidgetCardId.ACCOUNT_SUMMARY,
        ) as HomeWidgetData.Ready

        assertEquals("AED", widget.currency)
        assertEquals(expectedTotal.setScale(2, RoundingMode.HALF_UP), widget.totalBalance)
        assertEquals(BigDecimal("239.91"), widget.totalBalance)
        assertEquals(listOf("AED", "USD", "EUR"), widget.accounts.map { it.currency })
        assertNull(widget.accounts.first { it.currency == "AED" }.baseBalance)
        assertEquals(BigDecimal("27.25"), widget.accounts.first { it.currency == "USD" }.baseBalance)
        assertEquals(BigDecimal("12.66"), widget.accounts.first { it.currency == "EUR" }.baseBalance)
        assertEquals(
            widget.totalBalance,
            widget.accounts.mapNotNull { it.baseBalance }.fold(widget.accounts.first { it.currency == "AED" }.balance) { sum, value -> sum + value },
        )
    }

    @Test
    fun missingRateIsDroppedNotCombinedRaw() = runBlocking {
        rates.remove("EUR")
        val spendingTransaction = Transaction(
            accountId = fixtures()[2].id, type = TransactionType.EXPENSE, amount = BigDecimal("10.00"),
            title = "Unconverted EUR", dateTime = Instant.parse("2026-12-28T12:00:00Z"),
        )
        val h = harness(historyTransactions = listOf(spendingTransaction))
        val accounts = h.repository.load(
            HomeWidgetSettings(cardId = HomeWidgetCardId.ACCOUNT_SUMMARY),
            HomeWidgetCardId.ACCOUNT_SUMMARY,
        ) as HomeWidgetData.Ready
        val expectedAccountsTotal = h.walletBalance(CalcWalletBalanceAct.Input(baseCurrency = "AED"))
        assertEquals(BigDecimal("227.25"), expectedAccountsTotal.setScale(2, RoundingMode.HALF_UP))
        assertEquals(expectedAccountsTotal.setScale(2, RoundingMode.HALF_UP), accounts.totalBalance)
        assertNull(accounts.accounts.first { it.currency == "EUR" }.baseBalance)

        val spending = h.repository.load(
            HomeWidgetSettings(cardId = HomeWidgetCardId.SPENDING_BREAKDOWN),
            HomeWidgetCardId.SPENDING_BREAKDOWN,
        ) as HomeWidgetData.Ready
        assertEquals(BigDecimal("0.00"), spending.spendingTotal)

        val recent = h.repository.load(
            HomeWidgetSettings(cardId = HomeWidgetCardId.RECENT_ACTIVITY),
            HomeWidgetCardId.RECENT_ACTIVITY,
        ) as HomeWidgetData.Ready
        assertTrue(recent.recentActivity.isEmpty())
    }

    @Test
    fun convertedForeignTransactionsUseBaseAmounts() = runBlocking {
        val ids = fixtures()
        val historyTransactions = listOf(
            Transaction(ids[0].id, TransactionType.EXPENSE, BigDecimal("10.00"), title = "AED lunch",
                dateTime = Instant.parse("2026-12-29T12:00:00Z")),
            Transaction(ids[1].id, TransactionType.EXPENSE, BigDecimal("10.00"), title = "USD coffee",
                dateTime = Instant.parse("2026-12-28T12:00:00Z")),
            Transaction(ids[2].id, TransactionType.EXPENSE, BigDecimal("10.00"), title = "EUR museum",
                dateTime = Instant.parse("2026-12-27T12:00:00Z")),
        )
        val h = harness(historyTransactions = historyTransactions)
        val spending = h.repository.load(
            HomeWidgetSettings(cardId = HomeWidgetCardId.SPENDING_BREAKDOWN),
            HomeWidgetCardId.SPENDING_BREAKDOWN,
        ) as HomeWidgetData.Ready
        val expected = BigDecimal("10.00")
            .add(BigDecimal("10.00").divide(BigDecimal("3.67"), 4, RoundingMode.HALF_UP))
            .add(BigDecimal("10.00").divide(BigDecimal("3.95"), 4, RoundingMode.HALF_UP))
            .setScale(2, RoundingMode.HALF_UP)
        assertEquals(BigDecimal("15.26"), expected)
        assertEquals(expected, spending.spendingTotal)

        val recent = h.repository.load(
            HomeWidgetSettings(cardId = HomeWidgetCardId.RECENT_ACTIVITY),
            HomeWidgetCardId.RECENT_ACTIVITY,
        ) as HomeWidgetData.Ready
        assertEquals(
            mapOf("AED lunch" to BigDecimal("10.00"), "USD coffee" to BigDecimal("2.72"), "EUR museum" to BigDecimal("2.53")),
            recent.recentActivity.associate { it.title to it.amount },
        )
    }
}
