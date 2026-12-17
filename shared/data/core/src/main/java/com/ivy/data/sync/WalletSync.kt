package com.ivy.data.sync

import androidx.room.withTransaction
import com.ivy.data.DataObserver
import com.ivy.data.DataWriteEvent
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.data.db.entity.AccountEntity
import com.ivy.data.db.entity.CategoryEntity
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.base.model.TransactionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.util.Currency
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class WalletSyncStatus(
    val enabled: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val conflicts: List<SyncConflict> = emptyList(),
    val lastSyncedAt: Long? = null,
)

@Singleton
class WalletSync @Inject internal constructor(
    private val database: IvyRoomDatabase,
    private val store: SyncSettingsStore,
    private val dataObserver: DataObserver,
    private val settlements: com.ivy.data.settlements.SettlementRepository,
) {
    private val mutex = Mutex()
    private val state = MutableStateFlow(WalletSyncStatus())
    val status = state.asStateFlow()
    private var conflictVersion: Pair<SyncLedger, SyncSnapshot>? = null

    private suspend fun current(): SyncSettings? {
        val chunks = database.syncCheckpointDao.read()
        val settings = if (chunks.isEmpty()) null else {
            val bytes = java.io.ByteArrayOutputStream()
            chunks.forEach { bytes.write(it) }
            store.open(bytes.toByteArray())
        }
        state.value = state.value.copy(enabled = settings != null)
        return settings
    }

    // This runs in the ledger transaction. Keep chunks below Android's CursorWindow limit.
    private suspend fun checkpoint(settings: SyncSettings) {
        val encrypted = store.seal(settings)
        val chunks = (encrypted.indices step 131_072).mapIndexed { index, offset ->
            SyncCheckpointChunk(index, encrypted.copyOfRange(offset, minOf(offset + 131_072, encrypted.size)))
        }
        database.syncCheckpointDao.clear()
        database.syncCheckpointDao.insert(chunks)
    }

    /** Serialize reset with uploads, including retries of the durable pending snapshot. */
    suspend fun <T> resetLocalWallet(block: suspend () -> T): T = mutex.withLock {
        block().also { state.value = WalletSyncStatus(); conflictVersion = null }
    }

    suspend fun register(endpoint: String, registrationKey: String) = action {
        check(current() == null)
        val url = syncEndpoint(endpoint)
        require(registrationKey.matches(Regex("[A-Za-z0-9_-]{43}"))) { "Enter the wallet setup key." }
        val (walletId, local) = database.withTransaction {
            localWalletId() to readLedger()
        }
        val device = SyncTransport(url, registrationKey).request<SyncDeviceCredential>("POST", "wallet",
            buildJsonObject { put("name", "Android phone") }.toString())
        val config = SyncSettings(url, device, syncEncode(syncRandom()), walletId, 0, local)
        database.withTransaction {
            check(!database.syncCheckpointDao.exists() && localWalletId() == walletId && readLedger() == local) {
                "The wallet changed during setup. Review it before enabling sync again."
            }
            checkpoint(config)
        }
        synchronizeLocked()
    }

    suspend fun invite(): String = action {
        synchronizeLocked()
        check(state.value.conflicts.isEmpty()) { "Resolve the sync conflicts before linking a device." }
        val config = requireNotNull(current())
        val invite = transport(config).request<SyncInvitation>("POST", "invite")
        syncEncode(buildJsonObject {
            put("endpoint", config.endpoint)
            put("wallet", config.device.wallet)
            put("code", invite.code)
            put("key", config.key)
        }.toString().toByteArray())
    }

    suspend fun devices(): List<SyncDevice> = action {
        transport(requireNotNull(current())).request<List<SyncDevice>>("GET", "devices")
    }

    suspend fun revoke(id: String) = action {
        require(id.matches(Regex("[A-Za-z0-9_-]{43}")))
        transport(requireNotNull(current())).send("DELETE", "devices/$id", null)
        Unit
    }

    suspend fun sync() {
        try {
            action { synchronizeLocked() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The Settings pane shows the latest error and the local ledger is still usable.
        }
    }

    suspend fun resolve(decisions: Map<String, Boolean>) = action {
        synchronizeLocked(decisions)
    }

    private suspend fun <T> action(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            state.value = state.value.copy(busy = true, message = null)
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                state.value = state.value.copy(message = when (error) {
                    is SyncRequestError -> when (error.status) {
                        401 -> "This device’s sync session is unavailable."
                        403 -> "The relay refused authorization. Check the setup key and endpoint."
                        409 -> "The linked wallet changed. Try syncing again."
                        else -> "The sync service is unavailable. Your local wallet is still available."
                    }
                    is IllegalArgumentException, is IllegalStateException -> error.message?.takeIf {
                        it.startsWith("The relay needs") || it.startsWith("Wallet exceeds") || it.startsWith("Enter ") || it.startsWith("The wallet currency") ||
                            it.startsWith("This sync change") || it.startsWith("Resolve the")
                    } ?: "Couldn’t safely open the synced wallet."
                    else -> "Couldn’t connect to the sync service. Your local wallet is still available."
                })
                throw error
            } finally {
                state.value = state.value.copy(busy = false)
            }
        }
    }

    private fun transport(settings: SyncSettings) = SyncTransport(settings.endpoint, settings.device.secret)

    private suspend fun synchronizeLocked(decisions: Map<String, Boolean> = emptyMap()) {
        var config = current() ?: return
        require(localWalletId() == config.localWalletId) { "The wallet currency or local wallet changed. Sync is paused." }
        val client = transport(config)
        config = finishPending(client, config)
        val snapshot = client.request<SyncSnapshot>("GET", "snapshot")
        require(snapshot.revision >= config.revision)
        val remote = when {
            snapshot.revision == 0L -> {
                check(snapshot.ciphertext == null)
                null
            }
            snapshot.revision == config.revision -> config.base
            else -> canonicalLedger(decryptLedger(snapshot, config.key, config.device.wallet))
        }
        var changed = false
        val (merged, next) = database.withTransaction {
            require(localWalletId() == config.localWalletId)
            val local = readLedger()
            val matchingDecisions = if (conflictVersion == (local to snapshot)) decisions else emptyMap()
            val result = if (remote == null) LedgerMerge(local, emptyList())
                else mergeLedger(config.base, local, remote, matchingDecisions)
            if (result.conflicts.isNotEmpty()) {
                conflictVersion = local to snapshot
                return@withTransaction result to config
            }
            if (result.ledger != local) {
                applyLedger(local, result.ledger)
                changed = true
            }
            val acknowledged = config.copy(revision = snapshot.revision, base = remote ?: config.base)
            val updated = if (result.ledger == remote) acknowledged else {
                val operation = syncEncode(syncRandom())
                val ciphertext = encryptLedger(result.ledger, config.key, config.device.wallet, snapshot.revision + 1)
                require(ciphertext.length < maxSyncBytes - 256) { "Wallet exceeds the sync size limit." }
                acknowledged.copy(pending = PendingSyncUpload(SyncSnapshot(snapshot.revision, ciphertext, operation), result.ledger))
            }
            if (updated != config) checkpoint(updated)
            result to updated
        }
        state.value = state.value.copy(conflicts = merged.conflicts)
        if (merged.conflicts.isNotEmpty()) return
        conflictVersion = null
        if (changed) dataObserver.post(DataWriteEvent.AllDataChange)
        val finished = finishPending(client, next)
        state.value = if (next.pending != null && finished.revision == next.revision) {
            state.value.copy(message = "The linked wallet changed. Sync will retry.")
        } else state.value.copy(lastSyncedAt = System.currentTimeMillis())
    }

    private suspend fun finishPending(client: SyncTransport, config: SyncSettings): SyncSettings {
        val pending = config.pending ?: return config
        val updated = try {
            check(client.request<SyncCapabilities>("GET", "capabilities").uploadReceipts) {
                "The relay needs an update before this wallet can sync."
            }
            val saved = client.request<SyncSnapshot>("PUT", "snapshot",
                syncJson.encodeToString(SyncSnapshot.serializer(), pending.request))
            check(saved.revision == pending.request.revision + 1)
            config.copy(revision = saved.revision, base = pending.ledger, pending = null)
        } catch (error: SyncRequestError) {
            if (error.status != 409) throw error
            // The relay checks the operation receipt before the revision. A 409 with a fresh
            // operation ID means this upload did not commit. Keep the previous common base.
            config.copy(pending = null)
        }
        database.withTransaction {
            check(database.syncCheckpointDao.exists() && localWalletId() == config.localWalletId)
            checkpoint(updated)
        }
        return updated
    }

    private suspend fun localWalletId(): String = checkNotNull(database.settingsDao.findFirstOrNull()?.id).toString()

    private suspend fun readLedger(): SyncLedger {
        val currency = checkNotNull(database.settingsDao.findFirstOrNull()?.currency) { "Enter a wallet currency before enabling sync." }
        val protectedIds = localSettlementLinks()
        return SyncLedger(currency,
            database.accountDao.findAll().map(::encodeRow),
            database.categoryDao.findAll().map(::encodeRow),
            database.transactionDao.findAll().map(::encodeRow),
            protectedTransactionIds = protectedIds.sorted(),
            supportedCurrencies = Currency.getAvailableCurrencies().filter { it.defaultFractionDigits in 0..3 }
                .map { it.currencyCode }.sorted(),
            cashFlowExclusions = settlements.nonPersonalCashflowIds().map(UUID::toString).sorted(),
            depositAllocations = settlements.depositAllocations().mapKeys { it.key.toString() }
                .mapValues { it.value.toPlainString() }).ordered()
    }

    private suspend fun localSettlementLinks(): Set<String> =
        database.settlementDao.read().flatMap { row ->
            syncJson.decodeFromString<com.ivy.data.settlements.Settlement>(row.payload).transactionLinks
        }.toSet()

    private fun canonicalLedger(ledger: SyncLedger) = ledger.copy(
        accounts = ledger.accounts.map { encodeRow(syncJson.decodeFromJsonElement(AccountEntity.serializer(), it)) },
        categories = ledger.categories.map { encodeRow(syncJson.decodeFromJsonElement(CategoryEntity.serializer(), it)) },
        transactions = ledger.transactions.map { encodeRow(syncJson.decodeFromJsonElement(TransactionEntity.serializer(), it)) },
    ).ordered()

    @Suppress("DEPRECATION")
    private suspend fun applyLedger(before: SyncLedger, after: SyncLedger) {
        fun additions(old: List<JsonObject>, new: List<JsonObject>): List<JsonObject> {
            val rows = old.associateBy(::syncId)
            // Native deletions stay under Android's control.
            require(new.mapTo(mutableSetOf(), ::syncId).containsAll(rows.keys)) { "This sync change would remove a record from Android." }
            return new.filter { rows[syncId(it)] != it }
        }
        val accounts = additions(before.accounts, after.accounts).map { syncJson.decodeFromJsonElement(AccountEntity.serializer(), it) }
        val categories = additions(before.categories, after.categories).map { syncJson.decodeFromJsonElement(CategoryEntity.serializer(), it) }
        val transactions = additions(before.transactions, after.transactions).map { syncJson.decodeFromJsonElement(TransactionEntity.serializer(), it) }
        val oldAccounts = before.accounts.associateBy(::syncId)
        val oldCategories = before.categories.associateBy(::syncId)
        val oldTransactions = before.transactions.associateBy(::syncId)
        require(accounts.all { a ->
            val code = a.currency
            val old = oldAccounts[a.id.toString()]?.let { syncJson.decodeFromJsonElement(AccountEntity.serializer(), it) }
            val compatible = if (old == null) database.accountDao.findById(a.id) == null && code != null &&
                runCatching { Currency.getInstance(code).defaultFractionDigits in 0..3 }.getOrDefault(false)
            else old.copy(name = a.name, includeInBalance = a.includeInBalance) == a
            compatible && !a.isDeleted && a.name.isNotBlank() && a.orderNum.isFinite()
        } && categories.all { c ->
            !c.isDeleted && c.name.isNotBlank() && c.orderNum.isFinite() &&
                c.id.toString() !in oldCategories && database.categoryDao.findById(c.id) == null
        }) { "This sync change would overwrite Android account or category details." }
        val accountIds = after.accounts.map(::syncId).toSet()
        val categoryIds = after.categories.map(::syncId).toSet()
        require(transactions.all { t ->
            val transfer = t.type == TransactionType.TRANSFER
            val old = oldTransactions[t.id.toString()]?.let { syncJson.decodeFromJsonElement(TransactionEntity.serializer(), it) }
            val compatible = old == null || old.copy(title = t.title, description = t.description, amount = t.amount,
                toAmount = t.toAmount, dateTime = t.dateTime, categoryId = t.categoryId) == t
            val stored = database.transactionDao.findById(t.id)
            compatible && (old != null || stored == null) && !t.isDeleted && !t.isSynced && t.amount.isFinite() && t.amount > 0 &&
                t.dateTime != null && t.dueDate == null && t.recurringRuleId == null && t.paidForDateTime == null &&
                t.loanId == null && t.loanRecordId == null && t.attachmentUrl == null &&
                t.accountId.toString() in accountIds && (t.categoryId == null || t.categoryId.toString() in categoryIds) &&
                if (transfer) t.toAccountId != t.accountId && t.toAccountId.toString() in accountIds &&
                    t.toAmount?.let { it.isFinite() && it > 0 } == true
                else t.toAccountId == null && t.toAmount == null
        }) { "This sync change includes a transaction Android cannot apply safely." }
        if (transactions.isNotEmpty()) {
            val ids = transactions.map { it.id.toString() }.toSet()
            require(database.settlementDao.read().none { row ->
                // Settlement references are stored as JSON. Conservatively reject edits to these transactions.
                ids.any { id -> row.payload.contains(id) }
            }) { "This sync change touches a transaction linked to a split or claim." }
        }
        database.writeAccountDao.saveMany(accounts)
        database.writeCategoryDao.saveMany(categories)
        database.writeTransactionDao.saveMany(transactions)
    }

    private inline fun <reified T> encodeRow(value: T): JsonObject =
        syncJson.encodeToJsonElement(kotlinx.serialization.serializer<T>(), value).jsonObject
}
