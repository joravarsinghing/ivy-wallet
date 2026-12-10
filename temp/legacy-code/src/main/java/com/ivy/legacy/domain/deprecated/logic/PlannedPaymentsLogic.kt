package com.ivy.wallet.domain.deprecated.logic

import com.ivy.base.legacy.Transaction
import com.ivy.base.model.TransactionType
import com.ivy.base.time.TimeProvider
import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.PlannedPaymentRuleDao
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.dao.write.WritePlannedPaymentRuleDao
import com.ivy.data.model.IntervalType
import com.ivy.data.db.dao.write.WriteTransactionDao
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.repository.mapper.TransactionMapper
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.datamodel.PlannedPaymentRule
import com.ivy.legacy.datamodel.temp.toLegacyDomain
import com.ivy.wallet.domain.deprecated.logic.currency.ExchangeRatesLogic
import com.ivy.wallet.domain.deprecated.logic.currency.sumByDoublePlannedInBaseCurrency
import javax.inject.Inject

@Deprecated("Migrate to FP Style")
class PlannedPaymentsLogic @Inject constructor(
    private val plannedPaymentRuleDao: PlannedPaymentRuleDao,
    private val transactionDao: TransactionDao,
    private val settingsDao: SettingsDao,
    private val exchangeRatesLogic: ExchangeRatesLogic,
    private val accountDao: AccountDao,
    private val transactionMapper: TransactionMapper,
    private val plannedPaymentRuleWriter: WritePlannedPaymentRuleDao,
    private val transactionWriter: WriteTransactionDao,
    private val timeProvider: TimeProvider,
    private val atomicWrites: com.ivy.data.repository.AtomicWriteRepository,
    private val settlements: com.ivy.data.settlements.SettlementRepository,
) {
    companion object {
        private const val AVG_DAYS_IN_MONTH = 30.436875
    }

    suspend fun plannedPaymentsAmountFor(range: com.ivy.legacy.data.model.FromToTimeRange): Double {
        val baseCurrency = settingsDao.findFirst().currency
        val accounts = accountDao.findAll()

        return transactionDao.findAllDueToBetween(
            startDate = range.from(),
            endDate = range.to()
        ).sumOf {
            val amount = exchangeRatesLogic.amountBaseCurrency(
                transaction = it.toLegacyDomain(),
                baseCurrency = baseCurrency,
                accounts = accounts.map { it.toLegacyDomain() }
            )

            when (it.type) {
                TransactionType.INCOME -> amount
                TransactionType.EXPENSE -> -amount
                TransactionType.TRANSFER -> 0.0
            }
        }
    }

    suspend fun oneTimeOccurrenceIds(): Map<java.util.UUID, java.util.UUID> {
        val oneTimeIds = plannedPaymentRuleDao.findAllByOneTime(true).map { it.id }.toSet()
        return (transactionDao.findScheduledByType(TransactionType.EXPENSE) +
            transactionDao.findScheduledByType(TransactionType.INCOME)).mapNotNull { transaction ->
            transaction.recurringRuleId?.takeIf { it in oneTimeIds }?.let { it to transaction.id }
        }.toMap()
    }

    suspend fun scheduledTransfers(): List<Transaction> =
        transactionDao.findScheduledByType(TransactionType.TRANSFER).map { it.toLegacyDomain() }

    suspend fun oneTime(): List<PlannedPaymentRule> {
        return plannedPaymentRuleDao.findAllByOneTime(oneTime = true).map { it.toLegacyDomain() }
    }

    suspend fun oneTimeIncome(): Double {
        return oneTime()
            .filter { it.type == TransactionType.INCOME }
            .sumByDoublePlannedInBaseCurrency(
                exchangeRatesLogic = exchangeRatesLogic,
                settingsDao = settingsDao,
                accountDao = accountDao
            )
    }

    suspend fun oneTimeExpenses(): Double {
        return oneTime()
            .filter { it.type == TransactionType.EXPENSE }
            .sumByDoublePlannedInBaseCurrency(
                exchangeRatesLogic = exchangeRatesLogic,
                settingsDao = settingsDao,
                accountDao = accountDao
            )
    }

    suspend fun recurring(): List<PlannedPaymentRule> =
        plannedPaymentRuleDao.findAllByOneTime(oneTime = false).map { it.toLegacyDomain() }

    suspend fun recurringIncome(): Double {
        return recurring()
            .filter { it.type == TransactionType.INCOME }
            .sumByDoubleRecurringForMonthInBaseCurrency()
    }

    suspend fun recurringExpenses(): Double {
        return recurring()
            .filter { it.type == TransactionType.EXPENSE }
            .sumByDoubleRecurringForMonthInBaseCurrency()
    }

    private suspend fun Iterable<PlannedPaymentRule>.sumByDoubleRecurringForMonthInBaseCurrency(): Double {
        val accounts = accountDao.findAll()
        val baseCurrency = settingsDao.findFirst().currency

        return sumOf {
            amountForMonthInBaseCurrency(
                plannedPayment = it,
                baseCurrency = baseCurrency,
                accounts = accounts.map { it.toLegacyDomain() }
            )
        }
    }

    private suspend fun amountForMonthInBaseCurrency(
        plannedPayment: PlannedPaymentRule,
        baseCurrency: String,
        accounts: List<Account>
    ): Double {
        val amountBaseCurrency = exchangeRatesLogic.amountBaseCurrency(
            plannedPayment = plannedPayment,
            baseCurrency = baseCurrency,
            accounts = accounts,
        )

        if (plannedPayment.oneTime) {
            return amountBaseCurrency
        }

        val intervalN = plannedPayment.intervalN ?: return amountBaseCurrency
        if (intervalN <= 0) {
            return amountBaseCurrency
        }

        return when (plannedPayment.intervalType) {
            IntervalType.DAY -> {
                val monthDiff = 1 / AVG_DAYS_IN_MONTH // 0.03%

                (amountBaseCurrency / monthDiff) / intervalN
            }

            IntervalType.WEEK -> {
                val monthDiff = 7 / AVG_DAYS_IN_MONTH // 0.22%

                (amountBaseCurrency / monthDiff) / intervalN
            }

            IntervalType.MONTH -> {
                amountBaseCurrency / intervalN
            }

            IntervalType.YEAR -> {
                amountBaseCurrency / (12 * intervalN)
            }

            null -> amountBaseCurrency
        }
    }

    suspend fun undoPostedPayment(payment: PostedPaymentUndo): Boolean =
        returnToUpcoming(payment.id, payment.postedAt) != null

    /** Reverse a completed occurrence in place, retaining its transaction ID and tag associations. */
    suspend fun returnToUpcoming(id: java.util.UUID, expectedPostedAt: java.time.Instant? = null): Transaction? = atomicWrites.run {
        val stored = transactionDao.findById(id)?.takeUnless { it.isDeleted } ?: return@run null
        if (expectedPostedAt != null && (stored.paidForDateTime == null ||
                stored.dateTime?.toEpochMilli() != expectedPostedAt.toEpochMilli())) return@run null
        val restored = stored.toLegacyDomain().returnToScheduled(timeProvider.utcNow()) ?: return@run null
        if (settlements.read().any { id.toString() in it.transactionLinks }) return@run null
        val scheduled = ensureSchedule(restored)
        transactionWriter.save(stored.copy(dateTime = null, dueDate = scheduled.dueDate,
            paidForDateTime = null, recurringRuleId = scheduled.recurringRuleId, isSynced = false))
        scheduled
    }

    /** The caller saves the returned occurrence in the same database transaction. */
    suspend fun ensureSchedule(transaction: Transaction): Transaction {
        val due = transaction.dueDate ?: return transaction
        if (transaction.dateTime != null || transaction.loanId != null) return transaction
        val existing = transaction.recurringRuleId?.let { plannedPaymentRuleDao.findById(it) }
        if (transaction.type == TransactionType.TRANSFER) {
            if (existing?.oneTime == true) plannedPaymentRuleWriter.deleteById(existing.id)
            return if (existing?.oneTime != false) transaction.copy(recurringRuleId = null) else transaction
        }
        val ruleId = transaction.recurringRuleId ?: java.util.UUID.randomUUID()
        if (existing == null || existing.oneTime) {
            plannedPaymentRuleWriter.save(com.ivy.data.db.entity.PlannedPaymentRuleEntity(
                startDate = due, intervalN = null, intervalType = null, oneTime = true,
                type = transaction.type, accountId = transaction.accountId, amount = transaction.amount.toDouble(),
                categoryId = transaction.categoryId, title = transaction.title, description = transaction.description,
                id = ruleId,
            ))
        }
        return transaction.copy(recurringRuleId = ruleId)
    }

    private suspend fun settle(ids: List<java.util.UUID>, skip: Boolean): List<TransactionEntity> = atomicWrites.run {
        ids.distinct().mapNotNull { id ->
            val pending = transactionDao.findById(id)?.takeUnless { it.isDeleted || it.dateTime != null }
                ?: return@mapNotNull null
            val due = pending.dueDate ?: return@mapNotNull null
            val posted = pending.copy(dateTime = timeProvider.utcNow(), dueDate = null,
                paidForDateTime = due, isSynced = false)
            if (skip) transactionWriter.deleteById(id) else transactionWriter.save(posted)
            val rule = pending.recurringRuleId?.let { plannedPaymentRuleDao.findById(it) }
            if (rule?.oneTime == true) plannedPaymentRuleWriter.deleteById(rule.id)
            posted
        }
    }

    @Deprecated("Uses legacy Transaction")
    suspend fun payOrGetLegacy(
        transaction: Transaction,
        syncTransaction: Boolean = true,
        skipTransaction: Boolean = false,
        onUpdateUI: suspend (paidTransaction: Transaction) -> Unit
    ) {
        settle(listOf(transaction.id), skipTransaction).singleOrNull()?.let { onUpdateUI(it.toLegacyDomain()) }
    }

    suspend fun payOrGet(
        transaction: com.ivy.data.model.Transaction,
        syncTransaction: Boolean = true,
        skipTransaction: Boolean = false,
        onUpdateUI: suspend (paidTransaction: com.ivy.data.model.Transaction) -> Unit
    ) {
        val result = settle(listOf(transaction.id.value), skipTransaction).singleOrNull() ?: return
        with(transactionMapper) { result.toDomain(transaction.tags).getOrNull() }?.let { onUpdateUI(it) }
    }

    suspend fun payOrGet(
        transactions: List<com.ivy.data.model.Transaction>,
        syncTransaction: Boolean = true,
        skipTransaction: Boolean = false,
        onUpdateUI: suspend (paidTransactions: List<com.ivy.data.model.Transaction>) -> Unit
    ) {
        val tags = transactions.associate { it.id.value to it.tags }
        val results = settle(transactions.map { it.id.value }, skipTransaction).mapNotNull {
            with(transactionMapper) { it.toDomain(tags[it.id].orEmpty()).getOrNull() }
        }
        if (results.isNotEmpty()) onUpdateUI(results)
    }

    @Deprecated("Uses legacy Transaction")
    suspend fun payOrGetLegacy(
        transactions: List<Transaction>,
        syncTransaction: Boolean = true,
        skipTransaction: Boolean = false,
        onUpdateUI: suspend (paidTransactions: List<Transaction>) -> Unit
    ) {
        val results = settle(transactions.map { it.id }, skipTransaction).map { it.toLegacyDomain() }
        if (results.isNotEmpty()) onUpdateUI(results)
    }
}

/** The original due date takes precedence over a posted date changed as a workaround. */
internal fun Transaction.returnToScheduled(now: java.time.Instant): Transaction? {
    val posted = dateTime ?: return null
    if (loanId != null) return null
    val due = paidFor ?: posted.takeIf { it.isAfter(now) } ?: return null
    return copy(dateTime = null, dueDate = due, paidFor = null, isSynced = false)
}


data class PostedPaymentUndo(val id: java.util.UUID, val postedAt: java.time.Instant)
