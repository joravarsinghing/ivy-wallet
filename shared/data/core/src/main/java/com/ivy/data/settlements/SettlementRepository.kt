package com.ivy.data.settlements

import androidx.room.withTransaction
import com.ivy.base.model.TransactionType
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.data.db.entity.TransactionEntity
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import javax.inject.Inject

class SettlementRepository @Inject constructor(private val db: IvyRoomDatabase, private val json: Json) {
    private val dao get() = db.settlementDao

    fun observe() = dao.observe().map { rows -> rows.map(::decode).sortedByDescending { it.createdAt } }

    suspend fun read() = dao.read().map(::decode)

    /** These movements affect balances. They are neither earnings nor personal spending. */
    suspend fun nonPersonalCashflowIds(): Set<UUID> = read().flatMap { record ->
        record.balances.filter { balance ->
            balance.to == null ||
                (record.kind == SettlementKind.REIMBURSEMENT && balance.from == null)
        }.flatMap { balance -> balance.payments.filterNot { it.allocated }.mapNotNull { it.transactionId }.map(UUID::fromString) }
    }.toSet()

    suspend fun depositAllocations(): Map<UUID, BigDecimal> = db.withTransaction {
        val allocations = read().flatMap { record ->
            record.balances.flatMap { balance ->
                balance.payments.filter { it.allocated }.map { payment ->
                    UUID.fromString(requireNotNull(payment.transactionId)) to
                        (record.currency to BigDecimal.valueOf(payment.amount, settlementCurrencyScale(record.currency)))
                }
            }
        }.toMap()
        if (allocations.isEmpty()) return@withTransaction emptyMap()
        val accounts = db.accountDao.findAll().associateBy { it.id }
        val baseCurrency = accountCurrency(null)
        val now = Instant.now()
        allocations.keys.chunked(900).flatMap { db.transactionDao.findByIds(it) }.mapNotNull { row ->
            val (currency, amount) = allocations.getValue(row.id)
            val account = accounts[row.accountId] ?: return@mapNotNull null
            if (account.isDeleted || row.isDeleted || row.type != TransactionType.INCOME || row.dateTime?.isAfter(now) != false ||
                (account.currency?.takeUnless { it.isBlank() } ?: baseCurrency) != currency ||
                !row.amount.isFinite() || BigDecimal.valueOf(row.amount) < amount
            ) null else row.id to amount
        }.toMap()
    }

    suspend fun createDepositBreakdown(record: Settlement) = db.withTransaction {
        require(record.kind == SettlementKind.REIMBURSEMENT && record.transactionId == null)
        val allocation = record.balances.first().payments.single()
        require(allocation.allocated && allocation.amount == record.total)
        val deposit = checkNotNull(db.transactionDao.findById(UUID.fromString(requireNotNull(allocation.transactionId))))
        val account = checkNotNull(db.accountDao.findById(deposit.accountId))
        require(!deposit.isDeleted && deposit.dateTime?.isAfter(Instant.now()) == false && deposit.type == TransactionType.INCOME)
        require(!account.isDeleted && accountCurrency(account.currency) == record.currency)
        require(settlementMinorUnits(BigDecimal.valueOf(deposit.amount), record.currency) >= allocation.amount)
        create(record)
    }

    suspend fun restore(records: List<Settlement>) = db.withTransaction {
        records.forEach(Settlement::validate)
        val replaced = records.map { it.id }.toSet()
        val links = (read().filterNot { it.id in replaced } + records).flatMap { it.transactionLinks }
        require(links.size == links.toSet().size) { "A transaction is linked to more than one bill or claim." }
        dao.save(records.map { SettlementRow(it.id, json.encodeToString(it)) })
    }

    suspend fun create(record: Settlement) = db.withTransaction {
        check(dao.find(record.id) == null)
        record.transactionId?.let { id ->
            val transaction = checkNotNull(db.transactionDao.findById(UUID.fromString(id)))
            val account = checkNotNull(db.accountDao.findById(transaction.accountId))
            require(!transaction.isDeleted && transaction.dateTime != null && transaction.type == TransactionType.EXPENSE)
            require(!account.isDeleted && accountCurrency(account.currency) == record.currency)
            val original = settlementMinorUnits(BigDecimal.valueOf(transaction.amount), record.currency)
            require(if (record.kind == SettlementKind.SHARED_BILL) original == record.total else original >= record.total)
        }
        restore(listOf(record))
    }

    suspend fun update(id: String, change: (Settlement) -> Settlement) = db.withTransaction {
        val current = checkNotNull(dao.find(id))
        val updated = change(decode(current))
        check(updated.id == id)
        restore(listOf(updated))
    }

    /** A settlement and any newly recorded ledger movement are committed together. */
    suspend fun recordPayment(id: String, balanceIndex: Int, payment: SettlementPayment, accountId: UUID?) =
        db.withTransaction {
            val record = decode(checkNotNull(dao.find(id)))
            val balance = record.balances[balanceIndex]
            require(!payment.allocated && payment.amount in 1..balance.outstanding)
            require(accountId == null || payment.transactionId == null)
            val direction = when {
                balance.from == null -> TransactionType.EXPENSE
                balance.to == null -> TransactionType.INCOME
                else -> null
            }
            val tracked = when {
                accountId != null -> {
                    val account = checkNotNull(db.accountDao.findById(accountId))
                    require(!account.isDeleted && accountCurrency(account.currency) == record.currency)
                    val transactionId = UUID.randomUUID()
                    val prefix = when {
                        record.kind == SettlementKind.REIMBURSEMENT && direction == TransactionType.INCOME -> "Reimbursement"
                        else -> "Repayment"
                    }
                    val amount = BigDecimal.valueOf(payment.amount, settlementCurrencyScale(record.currency))
                    val ledgerAmount = amount.toDouble()
                    require(BigDecimal.valueOf(ledgerAmount).compareTo(amount) == 0)
                    db.writeTransactionDao.save(TransactionEntity(
                        accountId = accountId, type = requireNotNull(direction), amount = ledgerAmount,
                        title = "$prefix · ${record.title}", dateTime = Instant.now(), id = transactionId,
                    ))
                    payment.copy(transactionId = transactionId.toString())
                }
                payment.transactionId != null -> {
                    val transaction = checkNotNull(db.transactionDao.findById(UUID.fromString(payment.transactionId)))
                    val account = checkNotNull(db.accountDao.findById(transaction.accountId))
                    require(!transaction.isDeleted && transaction.dateTime != null && transaction.type == direction)
                    require(!account.isDeleted && accountCurrency(account.currency) == record.currency)
                    val ledgerAmount = settlementMinorUnits(BigDecimal.valueOf(transaction.amount), record.currency)
                    if (ledgerAmount == payment.amount) {
                        payment
                    } else {
                        require(record.kind == SettlementKind.REIMBURSEMENT && direction == TransactionType.INCOME)
                        require(transaction.dateTime?.isAfter(Instant.now()) == false && payment.amount < ledgerAmount)
                        payment.copy(allocated = true)
                    }
                }
                else -> payment
            }
            val balances = record.balances.toMutableList()
            balances[balanceIndex] = balance.copy(payments = balance.payments + tracked)
            restore(listOf(record.copy(balances = balances)))
        }

    private suspend fun accountCurrency(currency: String?) =
        currency?.takeUnless { it.isBlank() } ?: db.settingsDao.findFirstOrNull()?.currency ?: "USD"

    suspend fun delete(id: String) = dao.delete(id)

    suspend fun clear() = dao.clear()

    suspend fun committedMinorUnits(record: Settlement, includedAccounts: Set<java.util.UUID>): Long {
        val linkedIds = record.balances.filter { it.to == null }
            .flatMap { it.payments }.mapNotNull { it.transactionId }.map(java.util.UUID::fromString)
        if (linkedIds.isEmpty() || includedAccounts.isEmpty()) return 0
        val now = Instant.now()
        val accounts = db.accountDao.findAll().associateBy { it.id }
        val baseCurrency = accountCurrency(null)
        val eligible = linkedIds.distinct().chunked(900).flatMap { db.transactionDao.findByIds(it) }.filter {
            val account = accounts[it.accountId]
            account != null && !account.isDeleted && !it.isDeleted &&
                it.dateTime?.isAfter(now) == false && it.type == TransactionType.INCOME &&
                it.accountId in includedAccounts &&
                (account.currency?.takeUnless(String::isBlank) ?: baseCurrency) == record.currency
        }.associateBy { it.id.toString() }
        return record.committedMinorUnits { payment ->
            val transaction = eligible[payment.transactionId]
            transaction != null && runCatching {
                val amount = settlementMinorUnits(BigDecimal.valueOf(transaction.amount), record.currency)
                if (payment.allocated) amount >= payment.amount else amount == payment.amount
            }.getOrDefault(false)
        }
    }

    private fun decode(row: SettlementRow): Settlement = json.decodeFromString(row.payload)
}
