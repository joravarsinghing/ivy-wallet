package com.ivy.main.settlements

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.ivy.data.repository.CategoryRepository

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
import com.ivy.data.model.TagId
import com.ivy.data.model.primitive.NotBlankTrimmedString
import com.ivy.data.repository.TagRepository
import com.ivy.data.repository.mapper.TagMapper
import com.ivy.data.settlements.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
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
    val categoryId: String? = null,
)

internal data class PaymentAccount(val id: UUID, val name: String, val currency: String)

internal data class SettlementHistory(
    val records: List<Settlement>,
    val linkedExpenseDates: Map<String, LocalDate>,
)

internal data class SettlementContext(
    val currency: String,
    val tags: List<TagEntity>,
    val purchase: LedgerChoice?,
    val purchaseTags: Set<String>,
    val hideAmounts: Boolean,
    val accounts: List<PaymentAccount>,
    val deposit: LedgerChoice? = null,
    val categories: Map<String, String> = emptyMap(),
    val ownerName: String = "You",
)

@HiltViewModel
internal class SettlementsViewModel @Inject constructor(
    private val repository: SettlementRepository,
    private val accounts: AccountDao,
    private val settings: SettingsDao,
    private val tags: TagDao,
    private val tagRepository: TagRepository,
    private val tagMapper: TagMapper,
    private val transactions: TransactionDao,
    private val preferences: SharedPrefs,
    private val categoryRepository: CategoryRepository,
    private val receipts: ReceiptStore,
    private val json: Json,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {
    val history = repository.observe()
        .map { records -> SettlementHistory(records, linkedClaimExpenseDates(records)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    var context by mutableStateOf<SettlementContext?>(null)
        private set
    var receiptRevision by mutableStateOf(0)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    var notice by mutableStateOf<String?>(null)
        private set

    var savedViews by mutableStateOf<List<SettlementListView>>(emptyList())
        private set

    fun load(purchaseId: UUID?) = run("Couldn’t open shared bills and reimbursements.") {
        savedViews = readSavedViews()
        val settingsRow = settings.findFirstOrNull()
        val base = settingsRow?.currency ?: "USD"
        val ownerName = settingsRow?.name?.trim().orEmpty().ifBlank { "You" }
        receipts.retryOrphanCleanup { repository.read().mapTo(mutableSetOf()) { it.id } }
        val selected = purchaseId?.let { transactions.findById(it) }?.takeIf {
            !it.isDeleted && it.dateTime?.isAfter(java.time.Instant.now()) == false
        }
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
            accounts.findAll().filterNot { it.isDeleted }.map { PaymentAccount(it.id, it.name, it.currency?.ifBlank { base } ?: base) },
            deposit = deposit,
            categories = categoryRepository.findAll().associate { it.id.value.toString() to it.name.value },
            ownerName = ownerName,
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
        if (account.isDeleted) return null
        val currency = account.currency?.ifBlank { base } ?: base
        val amount = runCatching { settlementMinorUnits(BigDecimal.valueOf(transaction.amount), currency) }
            .getOrNull()?.takeIf { it > 0 } ?: return null
        return LedgerChoice(transaction.id.toString(), transaction.title.orEmpty().ifBlank {
            if (transaction.type == TransactionType.EXPENSE) "Expense" else "Deposit"
        }, currency, amount, account.name, date, transaction.type, transaction.categoryId?.toString())
    }

    fun save(record: Settlement, done: () -> Unit) = run("Couldn’t save this record. Try again.") {
        repository.create(record)
        done()
    }

    fun editStructure(original: Settlement, replacement: Settlement, done: () -> Unit) =
        run("Couldn’t update this record. Check its payments and try again.") {
            repository.update(original.id) { current ->
                check(current == original && current.canEditStructure() && replacement.transactionId == null)
                replacement.copy(
                    id = current.id,
                    createdAt = current.createdAt,
                    submitted = current.submitted,
                    orderNum = current.orderNum,
                )
            }
            done()
        }

    fun editDetails(record: Settlement, details: ClaimDetails, done: () -> Unit) =
        run("Couldn’t save these details. Try again.") {
            repository.update(record.id) { details.applyTo(it) }
            done()
        }

    suspend fun listReceipts(id: String) = receipts.list(id)

    suspend fun countReceipts(id: String) = receipts.count(id)

    suspend fun attachmentSummary(id: String) = receipts.summary(id)

    suspend fun attachmentThumbnail(claimId: String, receipt: ClaimReceipt, maxDimension: Int): android.graphics.Bitmap? =
        receipts.thumbnail(claimId, receipt, maxDimension)

    private suspend fun linkedClaimExpenseDates(records: List<Settlement>): Map<String, LocalDate> {
        val ids = records.asSequence()
            .filter { it.kind == SettlementKind.REIMBURSEMENT && it.expenseDate == null }
            .mapNotNull { it.transactionId?.let(UUID::fromString) }
            .distinct()
        val zone = ZoneId.systemDefault()
        return buildMap {
            // Keep each lookup below SQLite's bind parameter limit.
            for (batch in ids.chunked(900)) {
                for (transaction in transactions.findByIds(batch)) {
                    if (!transaction.isDeleted && transaction.type == TransactionType.EXPENSE) {
                        transaction.dateTime?.let { put(transaction.id.toString(), it.atZone(zone).toLocalDate()) }
                    }
                }
            }
        }
    }

    fun addReceipts(record: Settlement, uris: List<Uri>) = run("Couldn’t attach these files. Choose PDFs or supported images up to 15 MB each, with up to 20 files per claim.") {
        check(record.kind == SettlementKind.REIMBURSEMENT && repository.read().any { it.id == record.id })
        receipts.add(record.id, uris)
        receiptRevision++
    }

    fun renameReceipt(record: Settlement, receipt: ClaimReceipt, name: String, done: () -> Unit) =
        run("Couldn’t rename this attachment. Try again.") {
            receipts.rename(record.id, receipt, name)
            receiptRevision++
            done()
        }

    fun removeReceipt(record: Settlement, receipt: ClaimReceipt) = run("Couldn’t remove this attachment.") {
        receipts.remove(record.id, receipt)
        receiptRevision++
    }

    fun downloadReceipt(claimId: String, receiptId: String, uri: Uri) = run("Couldn’t save this attachment. Try Save copy again.") {
        writeDocument(uri) { output ->
            val receipt = receipts.list(claimId).first { it.id == receiptId }
            receipts.copy(claimId, receipt, output)
        }
        notice = "Attachment saved."
    }

    fun exportClaims(ids: List<String>, format: ClaimExportFormat, uri: Uri) = run("Couldn’t export the reimbursement ledger.") {
        val ownerName = context?.ownerName ?: "You"
        writeDocument(uri) { output ->
            val categories = categoryRepository.findAll().associate { it.id.value.toString() to it.name.value }
            val tagNames = tags.findAll().associate { it.id.toString() to it.name }
            val recordsById = repository.read().associateBy { it.id }
            val claims = ids.distinct().mapNotNull { recordsById[it]?.takeIf { row -> row.kind == SettlementKind.REIMBURSEMENT } }
                .map { record ->
                    val category = record.categoryId?.let(categories::get) ?: "Uncategorized"
                    ExportClaim(record, category, record.tagIds.mapNotNull(tagNames::get).joinToString(), receipts.list(record.id))
                }
            check(claims.size == ids.distinct().size && claims.isNotEmpty())
            val report = ReimbursementExport(claims, ownerName = ownerName)
            when (format) {
                ClaimExportFormat.EXCEL -> report.writeExcel(output)
                ClaimExportFormat.CSV -> report.writeCsv(output)
                ClaimExportFormat.BUNDLE -> report.writeBundle(output, receipts::copyForExport)
            }
        }
        notice = "Reimbursement export saved."
    }

    private suspend fun writeDocument(uri: Uri, write: suspend (java.io.OutputStream) -> Unit) = withContext(Dispatchers.IO) {
        require(uri.scheme == "content")
        val resolver = appContext.contentResolver
        try {
            checkNotNull(resolver.openOutputStream(uri, "wt")).use { write(it) }
        } catch (failure: Exception) {
            withContext(kotlinx.coroutines.NonCancellable) {
                runCatching { android.provider.DocumentsContract.deleteDocument(resolver, uri) }
            }
            throw failure
        }
    }

    fun removePayment(record: Settlement, balanceIndex: Int, paymentIndex: Int, done: () -> Unit) =
        run("Couldn’t remove this payment. Reopen the record and try again.") {
            repository.update(record.id) { current ->
                check(current == record)
                val balances = current.balances.toMutableList()
                val balance = balances[balanceIndex]
                val payments = balance.payments.toMutableList().apply { removeAt(paymentIndex) }
                balances[balanceIndex] = balance.copy(payments = payments)
                current.copy(balances = balances)
            }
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
            repository.recordPayment(record.id, index, payment, accountId, record.balances.getOrNull(index))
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

    fun duplicateClaim(
        source: Settlement,
        replacement: Settlement,
        copyAttachments: Boolean,
        done: () -> Unit,
    ) = run("Couldn’t duplicate this claim. No copy was saved.") {
        check(source.kind == SettlementKind.REIMBURSEMENT && replacement.kind == SettlementKind.REIMBURSEMENT)
        check(replacement.id != source.id) { "The duplicate needs its own claim ID." }
        repository.create(replacement)
        if (copyAttachments) {
            try {
                receipts.copyClaim(source.id, replacement.id)
            } catch (failure: Exception) {
                runCatching { repository.delete(replacement.id) }
                runCatching { receipts.deleteClaim(replacement.id) }
                throw failure
            }
        }
        receiptRevision++
        notice = "Claim duplicated. Payments, links and submission state were not copied."
        done()
    }

    fun repeatClaim(source: Settlement, dates: List<LocalDate>, done: () -> Unit) =
        run("Couldn’t add these claims. No changes were saved.") {
            val copies = buildRepeatClaims(source, dates)
            repository.createMany(copies)
            notice = "${copies.size} claims added."
            done()
        }

    fun saveView(view: SettlementListView) {
        val cleanName = view.name.trim().take(MAX_SETTLEMENT_VIEW_NAME_LENGTH)
        if (cleanName.isEmpty()) return
        val clean = view.copy(name = cleanName)
        val replacing = savedViews.firstOrNull { it.id == clean.id || (it.claim == clean.claim && it.name.equals(clean.name, ignoreCase = true)) }
        val withoutReplaced = savedViews.filterNot { it.id == clean.id || it.id == replacing?.id }
        val updated = withoutReplaced + clean
        error = null
        savedViews = updated
        preferences.putString(SETTLEMENT_VIEWS_KEY, json.encodeToString(updated))
    }

    fun deleteView(id: String) {
        val updated = savedViews.filterNot { it.id == id }
        if (updated.size == savedViews.size) return
        error = null
        savedViews = updated
        preferences.putString(SETTLEMENT_VIEWS_KEY, json.encodeToString(updated))
    }

    private fun readSavedViews(): List<SettlementListView> = runCatching {
        preferences.getString(SETTLEMENT_VIEWS_KEY, null)
            ?.let { json.decodeFromString<List<SettlementListView>>(it) }
            .orEmpty()
            .filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .distinctBy { it.id }
            .take(200)
    }.getOrDefault(emptyList())

    fun reorderSettlements(baseOrderIds: List<String>, visibleOrderIds: List<String>, done: () -> Unit) =
        run("Couldn’t save this custom order. Try again.") {
            val merged = mergeCustomOrder(baseOrderIds, visibleOrderIds)
            require(merged.isNotEmpty()) { "There are no records to reorder." }
            val positions = merged.withIndex().associate { (index, id) -> id to index.toDouble() }
            repository.updateMany(merged) { current ->
                current.copy(orderNum = positions.getValue(current.id))
            }
            notice = "Custom order saved."
            done()
        }

    fun createTag(name: String, done: (TagEntity) -> Unit) {
        if (busy) return
        val clean = normalizeTagName(name)
        if (clean.isEmpty()) {
            error = "Enter a tag name."
            return
        }
        error = null
        busy = true
        viewModelScope.launch {
            try {
                val existing = tags.findAll()
                val duplicate = existing.firstOrNull { it.name.equals(clean, ignoreCase = true) }
                if (duplicate != null) {
                    error = "A tag named “${duplicate.name}” already exists."
                    return@launch
                }
                val id = UUID.randomUUID()
                val nameValue = checkNotNull(NotBlankTrimmedString.from(clean).getOrNull())
                tagRepository.save(tagMapper.createNewTag(TagId(id), nameValue))
                val entity = checkNotNull(tags.findByIds(id)) { "The new tag could not be loaded." }
                context = context?.copy(tags = tags.findAll())
                done(entity)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                error = "Couldn’t create this tag. Try again."
            } finally {
                busy = false
            }
        }
    }

    fun updateTags(records: List<Settlement>, tagIds: Set<String>, add: Boolean, done: () -> Unit) =
        run("Couldn’t update the tags on the selected claims. Try again.") {
            require(records.isNotEmpty() && records.all { it.kind == SettlementKind.REIMBURSEMENT })
            val validIds = tags.findAll().mapTo(HashSet()) { it.id.toString() }
            require(tagIds.isNotEmpty() && tagIds.all { it in validIds }) { "Choose at least one tag." }
            repository.updateMany(records.map { it.id }) { current ->
                current.copy(tagIds = updateClaimTagIds(current.tagIds, tagIds, add))
            }
            notice = if (records.size == 1) "Tags updated on 1 claim." else "Tags updated on ${records.size} claims."
            done()
        }

    fun updateStatus(records: List<Settlement>, action: BulkClaimStatusAction, done: () -> Unit) =
        run("Couldn’t update the selected claims. Try again.") {
            require(records.isNotEmpty() && records.all { it.kind == SettlementKind.REIMBURSEMENT })
            val count = records.size
            repository.updateMany(records.map { it.id }) { current ->
                when (action) {
                    BulkClaimStatusAction.MARK_SUBMITTED -> current.withSubmittedState(true)
                    BulkClaimStatusAction.MARK_NOT_SUBMITTED -> current.withSubmittedState(false)
                    BulkClaimStatusAction.RECORD_FULL_REIMBURSEMENT -> current.withFullReimbursementRecorded()
                }
            }
            notice = when (action) {
                BulkClaimStatusAction.MARK_SUBMITTED ->
                    if (count == 1) "1 claim marked submitted." else "$count claims marked submitted."
                BulkClaimStatusAction.MARK_NOT_SUBMITTED ->
                    if (count == 1) "1 claim marked not submitted." else "$count claims marked not submitted."
                BulkClaimStatusAction.RECORD_FULL_REIMBURSEMENT ->
                    "Full reimbursement recorded outside accounts. Account balances did not change."
            }
            done()
        }

    fun deleteMany(records: List<Settlement>, done: () -> Unit) =
        run("Couldn’t delete the selected claims. Try again.") {
            require(records.isNotEmpty()) { "Choose at least one claim to delete." }
            repository.deleteMany(records.map { it.id })
            done()
            var cleanupFailed = false
            records.forEach { record ->
                try {
                    receipts.deleteClaim(record.id)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    cleanupFailed = true
                }
            }
            if (cleanupFailed) {
                notice = "Claims deleted. Jvy will retry removing their attachments next time you open this section."
            }
        }

    fun delete(record: Settlement, done: () -> Unit) = run("Couldn’t delete this record. Try again.") {
        repository.delete(record.id)
        done()
        try {
            receipts.deleteClaim(record.id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            notice = "Record deleted. Jvy will retry removing its attachments next time you open this section."
        }
    }

    fun clearError() { error = null }

    private companion object {
        const val SETTLEMENT_VIEWS_KEY = "settlement_list_views_v1"
    }

    private fun run(message: String, action: suspend () -> Unit) {
        if (busy) return
        error = null
        notice = null
        busy = true
        viewModelScope.launch {
            try {
                action()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: SettlementLinkException) {
                error = failure.message ?: message
            } catch (_: Exception) {
                error = message
            } finally {
                busy = false
            }
        }
    }
}
