package com.ivy.domain.usecase.financialhealth

import com.ivy.base.model.TransactionType
import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.ExchangeRatesDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.entity.GoalKind
import com.ivy.data.repository.GoalRepository
import com.ivy.domain.usecase.networth.WealthWorkspaceUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Snapshot of the live safety-net insight shown in Goals and Home. */
data class SafetyNetSnapshot(
    val asOfDate: LocalDate,
    val currency: String,
    val target: SafetyNetTarget,
    val hasEssentialCategories: Boolean,
    val essentialCategoryIds: Set<String>,
    val uncategorizedTransactions: Int,
    val hasPostedHistory: Boolean,
    val emergencyGoalIds: List<String>,
    val wealthScore: WealthScore = WealthScore(),
)

/**
 * Loads posted wallet activity for the existing emergency-baseline rules. It deliberately does
 * not read balances: the target is based on essential spending, and progress comes from explicit
 * emergency-fund reservations, so money cannot be counted twice.
 */
class SafetyNetUseCase @Inject constructor(
    private val transactionDao: TransactionDao,
    private val accountDao: AccountDao,
    private val exchangeRatesDao: ExchangeRatesDao,
    private val goalRepository: GoalRepository,
    private val store: FinancialHealthStore,
    private val wealth: WealthWorkspaceUseCase,
) {
    suspend operator fun invoke(
        baseCurrency: String,
        asOfDate: LocalDate,
        zoneId: ZoneId,
    ): SafetyNetSnapshot {
        val currency = baseCurrency.uppercase()
        val userData = store.readUserData()
        val accounts = accountDao.findAll(deleted = false).filter { !it.isDeleted && it.includeInBalance }
            .associateBy { it.id }
        val includedIds = accounts.keys
        val rates = exchangeRatesDao.findAll().first()
            .filter { it.baseCurrency.equals(currency, ignoreCase = true) }
            .associate { it.currency.uppercase() to BigDecimal.valueOf(it.rate) }
            .filterValues { it.signum() > 0 }
        val accountCurrencies = accounts.mapValues { (_, account) ->
            account.currency?.uppercase() ?: currency
        }
        val transactions = transactionDao.findAll().mapNotNull { row ->
            if (row.isDeleted || row.accountId !in includedIds) return@mapNotNull null
            val posted = row.dateTime?.atZone(zoneId)?.toLocalDate() ?: return@mapNotNull null
            WalletHealthTransaction(
                date = posted,
                kind = when (row.type) {
                    TransactionType.INCOME -> WalletFlowKind.INCOME
                    TransactionType.EXPENSE -> WalletFlowKind.EXPENSE
                    else -> WalletFlowKind.TRANSFER
                },
                amount = BigDecimal.valueOf(row.amount),
                currency = accountCurrencies.getValue(row.accountId),
                categoryId = row.categoryId?.toString(),
                recurring = row.recurringRuleId != null,
                linkedToLoan = row.loanId != null || row.loanRecordId != null,
            )
        }
        val mapped = mapWalletToFinancialHealth(
            WalletHealthData(
                asOfDate = asOfDate,
                currency = currency,
                transactions = transactions,
                rates = rates,
                userData = userData,
            ),
        )
        val emergencyGoals = goalRepository.findActiveGoals().filter { it.kind == GoalKind.EMERGENCY_FUND }
        val reserved = emergencyGoals.flatMap { goalRepository.findAllocations(it.id) }
            .fold(BigDecimal.ZERO) { total, allocation ->
                total.add(BigDecimal.valueOf(allocation.reservedAmount))
            }
        val targetMonths = userData.toPreferences().emergencyMonthsTarget
        val baseline = calculateEmergencyBaseline(mapped)
        val workspace = try {
            wealth.load(asOfDate, currency, months = 1, allowLegacyMigration = false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val netWorth = workspace?.current
            ?.takeIf { result -> result.lines.any { it.included && it.reportingAmount != null } }
            ?.let { it.assets.subtract(it.liabilities) }
        return SafetyNetSnapshot(
            asOfDate = asOfDate,
            currency = currency,
            target = calculateSafetyNetTarget(
                baseline = baseline,
                currency = currency,
                targetMonths = targetMonths,
                reservedAmount = reserved,
            ),
            hasEssentialCategories = userData.essentialCategoryIds.isNotEmpty(),
            essentialCategoryIds = userData.essentialCategoryIds.toSet(),
            uncategorizedTransactions = mapped.dataQuality.uncategorizedTransactions,
            hasPostedHistory = transactions.any { it.kind != WalletFlowKind.TRANSFER },
            emergencyGoalIds = emergencyGoals.map { it.id.toString() },
            wealthScore = calculateWealthScore(mapped, netWorth),
        )
    }
}
