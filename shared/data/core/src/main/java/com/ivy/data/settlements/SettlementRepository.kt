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

class SettlementLinkException(message: String) : IllegalArgumentException(message)

class SettlementRepository @Inject constructor(private val db: IvyRoomDatabase, private val json: Json) {
    private val dao get() = db.settlementDao

    fun observe() = dao.observe().map { rows -> rows.map(::decode).sortedByDescending { it.createdAt } }

    suspend fun read() = dao.read().map(::decode)

    suspend fun requireUnlinkedTransaction(id: UUID) {
        if (read().any { id.toString() in it.transactionLinks }) {
            throw SettlementLinkException("This transaction is linked to a bill split or reimbursement. Manage it from that bill or claim.")
        }
    }

    suspend fun requireUnlinkedAccount(accountId: UUID) {
        val links = read().flatMap { it.transactionLinks }.map(UUID::fromString).distinct()
        if (links.chunked(900).any { ids ->
            db.transactionDao.findByIds(ids).any { it.accountId == accountId || it.toAccountId == accountId }
        }) {
            throw SettlementLinkException("This account has transactions linked to bills or claims. Manage those links before deleting the account.")
        }
    }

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
        val depositAmount = postedLinkAmount(requireNotNull(allocation.transactionId), TransactionType.INCOME, record.currency)
        if (depositAmount < allocation.amount) throw SettlementLinkException("The deposit amount changed. Check the breakdown amount.")
        create(record)
    }

    suspend fun restore(records: List<Settlement>) = db.withTransaction {
        records.forEach(Settlement::validate)
        val replaced = records.map { it.id }.toSet()
        val links = (read().filterNot { it.id in replaced } + records).flatMap { it.transactionLinks }
        if (links.size != links.toSet().size) throw SettlementLinkException("A transaction is already linked to a bill or claim.")
        dao.save(records.map { SettlementRow(it.id, json.encodeToString(it)) })
    }

    suspend fun create(record: Settlement) = db.withTransaction {
        check(dao.find(record.id) == null)
        validateNewLink(record)
        restore(listOf(record))
    }

    /** Inserts a batch atomically; any invalid or conflicting record saves nothing. */
    suspend fun createMany(records: List<Settlement>) = db.withTransaction {
        require(records.isNotEmpty()) { "Choose at least one record to add." }
        require(records.map { it.id }.toSet().size == records.size) { "A record was added twice." }
        val existingIds = read().mapTo(HashSet()) { it.id }
        require(records.none { it.id in existingIds }) { "A record with this ID already exists." }
        records.forEach { record ->
            record.validate()
            validateNewLink(record)
        }
        restore(records)
    }

    private suspend fun validateNewLink(record: Settlement) {
        record.transactionId?.let { id ->
            val original = postedLinkAmount(id, TransactionType.EXPENSE, record.currency)
            val valid = if (record.kind == SettlementKind.SHARED_BILL) original == record.total else original >= record.total
            if (!valid) throw SettlementLinkException("The expense amount changed. Select the expense again.")
        }
    }

    suspend fun update(id: String, change: (Settlement) -> Settlement) = db.withTransaction {
        val current = checkNotNull(dao.find(id))
        val updated = change(decode(current))
        check(updated.id == id)
        restore(listOf(updated))
    }

    /** Updates all [ids] in one transaction; every selected record must still exist. */
    suspend fun updateMany(ids: List<String>, change: (Settlement) -> Settlement) = db.withTransaction {
        val wanted = ids.distinct()
        require(wanted.isNotEmpty()) { "Choose at least one record." }
        val byId = read().associateBy { it.id }
        val current = wanted.map { byId[it] ?: throw SettlementLinkException("A selected record is no longer available. Try again.") }
        val updated = current.map { record ->
            change(record).also { check(it.id == record.id) { "A record's ID cannot change during a bulk update." } }
        }
        restore(updated)
    }

    /** A settlement and any newly recorded ledger movement are committed together. */
    suspend fun recordPayment(
        id: String,
        balanceIndex: Int,
        payment: SettlementPayment,
        accountId: UUID?,
        expectedBalance: SettlementBalance? = null,
    ) =
        db.withTransaction {
            val record = decode(checkNotNull(dao.find(id)))
            val balance = record.balances.getOrNull(balanceIndex)
                ?: throw SettlementLinkException("This payment is no longer available. Reopen the record.")
            if (expectedBalance != null && balance != expectedBalance) {
                throw SettlementLinkException("The payment changed. Reopen the record and try again.")
            }
            require(!payment.allocated)
            if (payment.amount !in 1..balance.outstanding) throw SettlementLinkException("The remaining balance changed. Check the amount.")
            require(accountId == null || payment.transactionId == null)
            val direction = when {
                balance.from == null -> TransactionType.EXPENSE
                balance.to == null -> TransactionType.INCOME
                else -> null
            }
            val tracked = when {
                accountId != null -> {
                    checkPaymentAccount(accountId, record.currency)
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
                    val ledgerAmount = postedLinkAmount(payment.transactionId, requireNotNull(direction), record.currency)
                    if (ledgerAmount == payment.amount) {
                        payment
                    } else {
                        if (record.kind != SettlementKind.REIMBURSEMENT || direction != TransactionType.INCOME || payment.amount >= ledgerAmount) {
                            throw SettlementLinkException("The linked amount changed. Select the payment again.")
                        }
                        payment.copy(allocated = true)
                    }
                }
                else -> payment
            }
            val balances = record.balances.toMutableList()
            balances[balanceIndex] = balance.copy(payments = balance.payments + tracked)
            restore(listOf(record.copy(balances = balances)))
        }

    private suspend fun postedLinkAmount(id: String, type: TransactionType, currency: String): Long {
        val transaction = db.transactionDao.findById(UUID.fromString(id))
        if (transaction == null || transaction.isDeleted || transaction.type != type ||
            transaction.dateTime?.isAfter(Instant.now()) != false
        ) throw SettlementLinkException("That transaction is no longer available as a posted payment.")
        checkPaymentAccount(transaction.accountId, currency)
        val amount = runCatching { settlementMinorUnits(BigDecimal.valueOf(transaction.amount), currency) }.getOrNull()
        if (amount == null || amount <= 0L) throw SettlementLinkException("That transaction no longer has a valid amount.")
        return amount
    }

    private suspend fun checkPaymentAccount(id: UUID, currency: String) {
        val account = db.accountDao.findById(id)
        if (account == null || account.isDeleted || accountCurrency(account.currency) != currency) {
            throw SettlementLinkException("That account was removed or its currency changed. Choose another account.")
        }
    }

    private suspend fun accountCurrency(currency: String?) =
        currency?.takeUnless { it.isBlank() } ?: db.settingsDao.findFirstOrNull()?.currency ?: "USD"

    suspend fun delete(id: String) = dao.delete(id)

    suspend fun deleteMany(ids: List<String>) = db.withTransaction {
        // Keep each statement below SQLite's bind-parameter limit.
        ids.distinct().chunked(900).forEach { batch -> dao.deleteMany(batch) }
    }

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
