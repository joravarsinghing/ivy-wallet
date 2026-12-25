package com.ivy.domain.usecase.financialhealth

import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate
import java.time.YearMonth

/**
 * Plain wallet rows used to derive a financial-health input. Nothing here is persisted or edited.
 * Amounts are in the account's own currency and converted to the reporting currency here.
 */
enum class WalletFlowKind { INCOME, EXPENSE, TRANSFER }

data class WalletHealthAccount(
    val id: String,
    val name: String,
    val currency: String,
    val balance: BigDecimal,
    val includeInBalance: Boolean,
)

data class WalletHealthTransaction(
    val date: LocalDate,
    val kind: WalletFlowKind,
    val amount: BigDecimal,
    val currency: String,
    val categoryId: String?,
    val recurring: Boolean,
    val linkedToLoan: Boolean,
)

data class WalletHealthGoal(
    val id: String,
    val name: String,
    val targetAmount: BigDecimal,
    val reservedAmount: BigDecimal,
    val deadline: LocalDate?,
    val isEmergencyFund: Boolean,
    val active: Boolean,
    val currency: String = "USD",
)

data class WalletHealthData(
    val asOfDate: LocalDate,
    val currency: String,
    val accounts: List<WalletHealthAccount> = emptyList(),
    val transactions: List<WalletHealthTransaction> = emptyList(),
    val goals: List<WalletHealthGoal> = emptyList(),
    val debts: List<DebtSnapshot> = emptyList(),
    /** Foreign units per one unit of [currency], matching the wallet exchange-rate table. */
    val rates: Map<String, BigDecimal> = emptyMap(),
    /** Currencies the wallet adapter could not convert before calling the mapper. */
    val missingFxCurrencies: Set<String> = emptySet(),
    val userData: FinancialHealthUserData = FinancialHealthUserData(),
    val debtRecordsConfirmed: Boolean = false,
    val historyMonths: Int = 12,
)

/**
 * Derives a [FinancialHealthInput] from local wallet records.
 *
 * Classification rules:
 * - Income is posted income not linked to a loan; loan proceeds and repayments are excluded.
 * - Transfers and balance adjustments are excluded, so moving money is not income or spending.
 * - Expenses without a category are counted as optional spending and flagged for classification.
 * - Essential spending requires the category to be marked essential by the user. Recurring
 *   essential expenses are reported as fixed obligations instead of essential spending.
 * - A month is complete only when wallet history covers the whole month and the month has posted
 *   activity, and reconciled only when every expense is categorized, rates are available and
 *   essential categories are chosen (or the month has no spending). Missing data is never treated
 *   as zero confidence.
 */
fun mapWalletToFinancialHealth(data: WalletHealthData): FinancialHealthInput {
    val base = data.currency.uppercase()
    val missingFx = data.missingFxCurrencies.map { it.uppercase() }.toMutableSet()
    val rates = data.rates.mapKeys { it.key.uppercase() }

    fun convert(amount: BigDecimal, currency: String): BigDecimal? {
        val code = currency.uppercase()
        if (code == base || amount.signum() == 0) return amount
        val rate = rates[code]?.takeIf { it.signum() > 0 }
        if (rate == null) {
            missingFx.add(code)
            return null
        }
        return amount.divide(rate, MathContext.DECIMAL128).stripTrailingZeros()
    }

    val accounts = data.accounts.filter { it.includeInBalance }.map { account ->
        val converted = convert(account.balance, account.currency)
        if (converted != null) {
            FinancialAccountSnapshot(
                id = account.id, name = account.name, currency = base, balance = converted,
                liquidity = LiquidityClass.CASH, includedInBalance = true, accessible = true,
                emergencyEligible = true, investable = false, reconciledAt = null, linked = true,
            )
        } else {
            FinancialAccountSnapshot(
                id = account.id, name = account.name, currency = account.currency.uppercase(),
                balance = BigDecimal.ZERO, liquidity = LiquidityClass.CASH, includedInBalance = true,
                accessible = true, emergencyEligible = true, investable = false, reconciledAt = null, linked = true,
            )
        }
    }

    val essential = data.userData.essentialCategoryIds.toSet()
    val currentMonth = YearMonth.from(data.asOfDate)
    val windowStart = currentMonth.minusMonths(data.historyMonths.toLong())
    val lastCompleteMonth = currentMonth.minusMonths(1)
    val posted = data.transactions.filter { it.date <= data.asOfDate }
    val earliest = posted.minOfOrNull { it.date }
    val firstRelevantMonth = maxOf(YearMonth.from(earliest ?: data.asOfDate), windowStart)

    val rows = posted.filter { YearMonth.from(it.date) in firstRelevantMonth..lastCompleteMonth }

    data class Accumulator(
        var income: BigDecimal = BigDecimal.ZERO,
        var essential: BigDecimal = BigDecimal.ZERO,
        var discretionary: BigDecimal = BigDecimal.ZERO,
        var recurringEssential: BigDecimal = BigDecimal.ZERO,
        var uncategorizedCount: Int = 0,
        var expenseCount: Int = 0,
        var postedCount: Int = 0,
        var fxMissing: Boolean = false,
    )

    fun accumulate(source: List<WalletHealthTransaction>): Accumulator {
        val acc = Accumulator()
        source.sortedBy { it.date }.forEach { row ->
            if (row.linkedToLoan) return@forEach
            acc.postedCount++
            when (row.kind) {
                WalletFlowKind.TRANSFER -> Unit
                WalletFlowKind.INCOME -> convert(row.amount, row.currency)?.let { acc.income = acc.income.add(it) }
                    ?: run { acc.fxMissing = true }
                WalletFlowKind.EXPENSE -> {
                    acc.expenseCount++
                    if (row.categoryId == null) acc.uncategorizedCount++
                    val converted = convert(row.amount, row.currency)
                    if (converted == null) {
                        acc.fxMissing = true
                        return@forEach
                    }
                    when {
                        row.categoryId != null && row.categoryId in essential ->
                            if (row.recurring) acc.recurringEssential = acc.recurringEssential.add(converted)
                            else acc.essential = acc.essential.add(converted)
                        else -> acc.discretionary = acc.discretionary.add(converted)
                    }
                }
            }
        }
        return acc
    }

    val byMonth = rows.groupBy { YearMonth.from(it.date) }
        .mapValues { (_, monthRows) -> accumulate(monthRows) }
    val currentAccumulator = posted.filter { YearMonth.from(it.date) == currentMonth }
        .takeIf { monthRows -> monthRows.any { !it.linkedToLoan } }
        ?.let(::accumulate)
    val currentSnapshot = currentAccumulator?.let { acc ->
        MonthlyFinancialSnapshot(
            month = currentMonth,
            income = acc.income,
            essentialExpenses = acc.essential,
            discretionaryExpenses = acc.discretionary,
            fixedObligations = acc.recurringEssential,
            debtPayments = BigDecimal.ZERO,
            complete = false,
            reconciled = false,
        )
    }

    val hasEssentialClassification = essential.isNotEmpty()
    val monthKeys = buildList {
        var cursor = firstRelevantMonth
        while (cursor <= lastCompleteMonth) {
            add(cursor)
            cursor = cursor.plusMonths(1)
        }
    }
    val months = monthKeys.map { month ->
        val acc = byMonth[month] ?: Accumulator()
        // A calendar month with no posted records is a recording gap, not a verified zero-spend month.
        val complete = earliest != null && !earliest.isAfter(month.atDay(1)) && acc.postedCount > 0
        val classified = acc.uncategorizedCount == 0 && !acc.fxMissing &&
            (hasEssentialClassification || acc.expenseCount == 0)
        MonthlyFinancialSnapshot(
            month = month,
            income = acc.income,
            essentialExpenses = acc.essential,
            discretionaryExpenses = acc.discretionary,
            fixedObligations = acc.recurringEssential,
            debtPayments = BigDecimal.ZERO,
            complete = complete,
            reconciled = complete && classified,
        )
    }

    val goals = data.goals.mapNotNull { goal ->
        val target = convert(goal.targetAmount, goal.currency) ?: return@mapNotNull null
        val reserved = goal.reservedAmount.takeIf { it.signum() > 0 }
            ?.let { convert(it, goal.currency) } ?: BigDecimal.ZERO
        GoalSnapshot(
            id = goal.id, name = goal.name, targetAmount = target, reservedAmount = reserved,
            deadline = goal.deadline, isEmergencyFund = goal.isEmergencyFund, active = goal.active,
        )
    }

    // Debt snapshots are supplied in reporting currency by the wallet adapter; keep them exact.
    val debts = data.debts

    return FinancialHealthInput(
        asOfDate = data.asOfDate,
        currency = base,
        accounts = accounts,
        debts = debts,
        goals = goals,
        months = months,
        currentMonth = currentSnapshot,
        dataQuality = FinancialDataQuality(
            missingFxCurrencies = missingFx,
            uncategorizedTransactions = byMonth.values.sumOf { it.uncategorizedCount },
            missingLiabilityRecords = !data.debtRecordsConfirmed,
            incompleteDebtContracts = debts.count { !it.contractualDataComplete },
            now = data.asOfDate,
        ),
        preferences = data.userData.toPreferences(),
        protectionRecords = data.userData.toProtectionRecords(),
        creditProfile = data.userData.toCreditProfile(),
        wellBeingCheckIns = data.userData.toCheckIns(),
        debtRecordsConfirmed = data.debtRecordsConfirmed,
        goalRecordsConfirmed = true,
    )
}
