package com.ivy.main.settlements

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.model.TransactionType
import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.data.db.dao.read.TagDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.entity.TagEntity
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.settlements.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

internal data class LedgerChoice(
    val id: String,
    val title: String,
    val currency: String,
    val amount: Long,
    val account: String,
    val date: java.time.Instant,
    val type: TransactionType,
)

internal data class PaymentAccount(val id: UUID, val name: String, val currency: String)

internal data class SettlementContext(
    val currency: String,
    val tags: List<TagEntity>,
    val purchase: LedgerChoice?,
    val purchaseTags: Set<String>,
    val hideAmounts: Boolean,
    val accounts: List<PaymentAccount>,
    val deposit: LedgerChoice? = null,
)

@HiltViewModel
internal class SettlementsViewModel @Inject constructor(
    private val repository: SettlementRepository,
    private val accounts: AccountDao,
    private val settings: SettingsDao,
    private val tags: TagDao,
    private val transactions: TransactionDao,
    private val preferences: SharedPrefs,
) : ViewModel() {
    val records = repository.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    var context by mutableStateOf<SettlementContext?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun load(purchaseId: UUID?) = run("Couldn’t open shared bills and reimbursements.") {
        val base = settings.findFirstOrNull()?.currency ?: "USD"
        val selected = purchaseId?.let { transactions.findById(it) }?.takeUnless { it.isDeleted }
        val purchase = selected?.takeIf { it.type == TransactionType.EXPENSE }?.let { choice(it, base) }
        val deposit = selected?.takeIf { it.type == TransactionType.INCOME &&
            it.dateTime?.isAfter(java.time.Instant.now()) == false }?.let { choice(it, base) }
        context = SettlementContext(
            base,
            tags.findAll(),
            purchase,
            if ((purchase == null && deposit == null) || purchaseId == null) emptySet()
            else tags.findTagsByAssociatedId(purchaseId).map { it.id.toString() }.toSet(),
            preferences.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false),
            accounts.findAll().map { PaymentAccount(it.id, it.name, it.currency?.ifBlank { base } ?: base) },
            deposit = deposit,
        )
    }

    suspend fun search(query: String, type: TransactionType): List<LedgerChoice> {
        val base = checkNotNull(context).currency
        val linked = repository.read().flatMap { it.transactionLinks }.toSet()
        val now = java.time.Instant.now()
        return transactions.findForSettlement(type, query.trim())
            .filter { it.id.toString() !in linked && it.dateTime?.isAfter(now) == false }
            .mapNotNull { choice(it, base) }
    }

    private suspend fun choice(transaction: TransactionEntity, base: String): LedgerChoice? {
        val date = transaction.dateTime ?: return null
        val account = accounts.findById(transaction.accountId) ?: return null
        val currency = account.currency ?: base
        val amount = runCatching { settlementMinorUnits(BigDecimal.valueOf(transaction.amount), currency) }
            .getOrNull()?.takeIf { it > 0 } ?: return null
        return LedgerChoice(transaction.id.toString(), transaction.title.orEmpty().ifBlank {
            if (transaction.type == TransactionType.EXPENSE) "Expense" else "Deposit"
        }, currency, amount, account.name, date, transaction.type)
    }

    fun save(record: Settlement, done: () -> Unit) = run("Couldn’t save this record. Try again.") {
        repository.create(record)
        done()
    }

    fun saveDeposit(record: Settlement, done: () -> Unit) = run("Couldn’t save the breakdown. Check that this deposit is still available.") {
        repository.createDepositBreakdown(record)
        done()
    }

    fun submit(record: Settlement) = run("Couldn’t update this claim. Try again.") {
        repository.update(record.id) { it.copy(submitted = true) }
    }

    fun pay(record: Settlement, index: Int, payment: SettlementPayment, accountId: UUID?, done: () -> Unit) =
        run("Couldn’t record this payment. Check the account and remaining balance, then try again.") {
            repository.recordPayment(record.id, index, payment, accountId)
            done()
        }

    fun schedule(record: Settlement, index: Int, date: java.time.LocalDate?) =
        run("Couldn’t save the payment date. Try again.") {
            repository.update(record.id) { current ->
                current.copy(balances = current.balances.mapIndexed { i, balance ->
                    if (i == index) balance.copy(dueOn = date?.toString()) else balance
                })
            }
        }

    fun delete(record: Settlement, done: () -> Unit) = run("Couldn’t delete this record. Try again.") {
        repository.delete(record.id)
        done()
    }

    fun clearError() { error = null }

    private fun run(message: String, action: suspend () -> Unit) {
        if (busy) return
        error = null
        busy = true
        viewModelScope.launch {
            try {
                action()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                error = message
            } finally {
                busy = false
            }
        }
    }
}
