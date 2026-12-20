package com.ivy.data.backup

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.legacy.unzip
import com.ivy.base.threading.DispatchersProvider
import com.ivy.data.DataObserver
import com.ivy.data.DataWriteEvent
import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.BudgetDao
import com.ivy.data.db.dao.read.CategoryDao
import com.ivy.data.db.dao.read.LoanDao
import com.ivy.data.db.dao.read.LoanRecordDao
import com.ivy.data.db.dao.read.PlannedPaymentRuleDao
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.data.db.dao.read.TagAssociationDao
import com.ivy.data.db.dao.read.TagDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.dao.read.SavedAnalyticsDao
import com.ivy.data.db.dao.write.WriteBudgetDao
import com.ivy.data.db.dao.write.WriteCategoryDao
import com.ivy.data.db.dao.write.WriteLoanDao
import com.ivy.data.db.dao.write.WriteLoanRecordDao
import com.ivy.data.db.dao.write.WritePlannedPaymentRuleDao
import com.ivy.data.db.dao.write.WriteSettingsDao
import com.ivy.data.db.dao.write.WriteTagAssociationDao
import com.ivy.data.db.dao.write.WriteTagDao
import com.ivy.data.db.dao.write.WriteTransactionDao
import com.ivy.data.db.dao.write.WriteSavedAnalyticsDao
import com.ivy.data.file.FileSystem
import com.ivy.data.repository.AccountRepository
import com.ivy.data.repository.mapper.AccountMapper
import com.ivy.data.settlements.ClaimReceipt
import com.ivy.data.settlements.ReceiptImport
import com.ivy.data.settlements.ReceiptStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import javax.inject.Inject

// TODO: Legacy code, needs improvements
class BackupDataUseCase @Inject constructor(
    private val accountDao: AccountDao,
    private val budgetDao: BudgetDao,
    private val categoryDao: CategoryDao,
    private val loanRecordDao: LoanRecordDao,
    private val loanDao: LoanDao,
    private val plannedPaymentRuleDao: PlannedPaymentRuleDao,
    private val settingsDao: SettingsDao,
    private val transactionDao: TransactionDao,
    private val transactionWriter: WriteTransactionDao,
    private val sharedPrefs: SharedPrefs,
    private val accountRepository: AccountRepository,
    private val accountMapper: AccountMapper,
    private val categoryWriter: WriteCategoryDao,
    private val settingsWriter: WriteSettingsDao,
    private val budgetWriter: WriteBudgetDao,
    private val loanWriter: WriteLoanDao,
    private val loanRecordWriter: WriteLoanRecordDao,
    private val plannedPaymentRuleWriter: WritePlannedPaymentRuleDao,
    @ApplicationContext
    private val context: Context,
    private val json: Json,
    private val dispatchersProvider: DispatchersProvider,
    private val fileSystem: FileSystem,
    private val dataObserver: DataObserver,
    private val backupTransactionRunner: BackupTransactionRunner,
    private val tagsReader: TagDao,
    private val tagAssociationReader: TagAssociationDao,
    private val tagsWriter: WriteTagDao,
    private val tagAssociationWriter: WriteTagAssociationDao,
    private val savedAnalyticsReader: SavedAnalyticsDao,
    private val savedAnalyticsWriter: WriteSavedAnalyticsDao,
    private val wealthRepository: com.ivy.data.repository.WealthRepository,
    private val goalsReader: com.ivy.data.db.dao.read.GoalDao,
    private val goalAllocationsReader: com.ivy.data.db.dao.read.GoalAllocationDao,
    private val categoryRulesReader: com.ivy.data.db.dao.read.CategoryRuleDao,
    private val goalsWriter: com.ivy.data.db.dao.write.WriteGoalDao,
    private val goalAllocationsWriter: com.ivy.data.db.dao.write.WriteGoalAllocationDao,
    private val settlements: com.ivy.data.settlements.SettlementRepository,
    private val receipts: ReceiptStore,
    private val categoryRulesWriter: com.ivy.data.db.dao.write.WriteCategoryRuleDao,
) {
    suspend fun exportToFile(
        zipFileUri: Uri
    ) {
        // Shrink images first so the archive stays within the attachment size limits.
        receipts.optimizeAll()
        val (jsonString, attachments) = backupTransactionRunner.run {
            val completeData = readCompleteData()
            val attachments = completeData.settlements.flatMap { settlement ->
                receipts.list(settlement.id).map { receipt ->
                    BackupReceiptAttachment(
                        claimId = settlement.id,
                        receiptId = receipt.id,
                        name = receipt.name,
                        byteCount = receipts.byteSize(settlement.id, receipt),
                    )
                }
            }
            val exportData = completeData.copy(
                jvyBackupVersion = JVY_BACKUP_VERSION,
                reimbursementReceipts = attachments,
            )
            // Fail before the destination is opened (and truncated) when the metadata is invalid.
            validateWalletBackupReceiptMetadata(exportData)
            json.encodeToString(exportData) to attachments
        }
        val output = checkNotNull(context.contentResolver.openOutputStream(zipFileUri, "wt"))
        // Stream each receipt straight into the archive; never load all attachments into memory.
        writeWalletBackupArchive(output, jsonString, attachments) { attachment, stream ->
            receipts.copy(
                claimId = attachment.claimId,
                receipt = ClaimReceipt(attachment.receiptId, attachment.name),
                output = stream,
            )
        }
    }

    suspend fun generateJsonBackup(): String {
        // JSON-only export: receipt attachments are part of the ZIP archive, not this payload.
        // Read linked collections from one consistent Room snapshot.
        return backupTransactionRunner.run { json.encodeToString(readCompleteData()) }
    }

    private suspend fun readCompleteData(): IvyWalletCompleteData {
        return withContext(dispatchersProvider.io) {
            val accounts = async { accountDao.findAll() }
            val budgets = async { budgetDao.findAll() }
            val categories = async { categoryDao.findAll() }
            val loanRecords = async { loanRecordDao.findAll() }
            val loans = async { loanDao.findAll() }
            val plannedPaymentRules =
                async { plannedPaymentRuleDao.findAll() }
            val settings = async { settingsDao.findAll() }
            val transactions = async { transactionDao.findAll() }
            val sharedPrefsData = async { getSharedPrefsData() }
            val tags = async { tagsReader.findAll() }
            val tagAssociations = async { tagAssociationReader.findAll() }
            val savedAnalytics = async { savedAnalyticsReader.findAll() }
            val netWorthAssetAccountIds = async { sharedPrefs.getStringList(SharedPrefs.NET_WORTH_ASSET_ACCOUNT_IDS) }
            val netWorthLiabilityAccountIds = async { sharedPrefs.getStringList(SharedPrefs.NET_WORTH_LIABILITY_ACCOUNT_IDS) }
            val netWorthHistory = async { sharedPrefs.getNetWorthHistory() }

            val completeData = IvyWalletCompleteData(
                accounts = accounts.await(),
                budgets = budgets.await(),
                categories = categories.await(),
                loanRecords = loanRecords.await(),
                loans = loans.await(),
                plannedPaymentRules = plannedPaymentRules.await(),
                settings = settings.await(),
                transactions = transactions.await(),
                sharedPrefs = sharedPrefsData.await(),
                tags = tags.await(),
                tagAssociations = tagAssociations.await(),
                savedAnalytics = savedAnalytics.await(),
                netWorthAssetAccountIds = netWorthAssetAccountIds.await(),
                netWorthLiabilityAccountIds = netWorthLiabilityAccountIds.await(),
                netWorthHistory = netWorthHistory.await(),
                netWorthSettingsVersion = 1,
                wealth = wealthRepository.read(),
                settlements = settlements.read(),
                goals = goalsReader.findAll(),
                goalAllocations = goalAllocationsReader.findAll(),
                categoryRules = categoryRulesReader.findAll(),
            )

            completeData
        }
    }

    private fun getSharedPrefsData(): HashMap<String, String> {
        val hashmap = HashMap<String, String>()
        hashmap[SharedPrefs.SHOW_NOTIFICATIONS] =
            sharedPrefs.getBoolean(SharedPrefs.SHOW_NOTIFICATIONS, true).toString()

        hashmap[SharedPrefs.HIDE_CURRENT_BALANCE] =
            sharedPrefs.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false).toString()

        hashmap[SharedPrefs.HIDE_INCOME] =
            sharedPrefs.getBoolean(SharedPrefs.HIDE_INCOME, false).toString()

        hashmap[SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE] =
            sharedPrefs.getBoolean(SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE, false).toString()

        return hashmap
    }

    /** Read and validate a backup without changing the wallet. The confirmation imports these same bytes. */
    suspend fun prepareWalletBackup(uri: Uri): WalletBackupPreview = withContext(dispatchersProvider.io) {
        val backup = readBackupPayload(uri) {}
            ?: error("The selected file is not a readable wallet backup.")
        try {
            val data = json.decodeFromString<IvyWalletCompleteData>(backup.payload)
            require(data.hasImportableData()) { "The backup contains no accounts, transactions, or settings to import." }
            data.wealth?.let(wealthRepository::validate)
            validatePlanningData(data)
            val currencies = data.settings.map { it.currency.uppercase(java.util.Locale.ROOT) }.distinct()
            require(currencies.size <= 1) { "The backup has conflicting wallet currencies." }
            // ZIP metadata was validated while staging; plain JSON with metadata was refused.
            if (data.reimbursementReceipts.isNotEmpty()) validateWalletBackupReceiptMetadata(data)
            WalletBackupPreview(
                payload = backup.payload, format = backup.format, transactions = data.transactions.size,
                accounts = data.accounts.size, categories = data.categories.size, currency = currencies.singleOrNull(),
                settlements = data.settlements.size, plannedPayments = data.plannedPaymentRules.size, budgets = data.budgets.size,
                goals = data.goals.size, loans = data.loans.size, netWorthItems = data.wealth?.items.orEmpty().size,
                tags = data.tags.size, savedReports = data.savedAnalytics.size,
                reimbursementReceipts = backup.receiptImports.size,
                reimbursementReceiptBytes = backup.receiptImports.sumOf { it.expectedBytes },
                receiptImports = backup.receiptImports,
                stagingDirectory = backup.stagingDirectory,
            )
        } catch (error: Exception) {
            backup.stagingDirectory?.deleteRecursively()
            throw error
        }
    }

    suspend fun importBackupFile(
        backupFileUri: Uri,
        onProgress: suspend (progressPercent: Double) -> Unit
    ): ImportResult {
        var loaded: LoadedBackup? = null
        try {
            return importBackup(onProgress) { progress ->
                readBackupPayload(backupFileUri, progress)?.also {
                    // Preflight before the Room restore; nothing is written when a receipt is invalid.
                    if (it.receiptImports.isNotEmpty()) receipts.validateImport(it.receiptImports)
                    loaded = it
                } ?: error("The selected file is not a readable wallet backup.")
            }
        } finally {
            loaded?.stagingDirectory?.deleteRecursively()
        }
    }

    suspend fun importBackupPreview(
        preview: WalletBackupPreview,
        onProgress: suspend (Double) -> Unit,
    ): ImportResult = try {
        importBackup(onProgress) { _ ->
            // Preflight before the Room restore; nothing is written when a receipt is invalid.
            if (preview.receiptImports.isNotEmpty()) receipts.validateImport(preview.receiptImports)
            LoadedBackup(
                payload = preview.payload,
                format = preview.format,
                receiptImports = preview.receiptImports,
                stagingDirectory = preview.stagingDirectory,
            )
        }
    } finally {
        preview.discard()
    }

    private suspend fun importBackup(
        onProgress: suspend (Double) -> Unit,
        load: suspend (suspend (Double) -> Unit) -> LoadedBackup,
    ): ImportResult = withContext(dispatchersProvider.io) {
        var imported = false
        return@withContext try {
            val backup = load(onProgress)
            importBackupPayload(backup.payload, backup.receiptImports, onProgress).also {
                imported = it.errorMessage == null
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e("Backup import failed; details are available in the in-app result.")
            ImportResult(
                rowsFound = 0,
                transactionsImported = 0,
                accountsImported = 0,
                categoriesImported = 0,
                failedRows = persistentListOf(),
                errorMessage = e.userFacingImportMessage()
            )
        } finally {
            if (imported) {
                dataObserver.post(DataWriteEvent.AllDataChange)
            }
        }
    }

    private suspend fun readBackupPayload(
        backupFileUri: Uri,
        onProgress: suspend (progressPercent: Double) -> Unit,
    ): LoadedBackup? {
        val zipped = try {
            extractAndReadBackupZip(backupFileUri, onProgress)
        } catch (error: com.ivy.base.legacy.UnsafeArchiveException) {
            throw error // Never retry an unsafe archive as plain text.
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: IllegalArgumentException) {
            throw error // Receipt metadata problems are reported, never retried as plain text.
        } catch (_: Exception) { null }
        if (zipped != null) return zipped

        return fileSystem.readAutoBounded(backupFileUri).fold({ throw it.e }, { payload ->
            payload.takeIf(String::isNotBlank)?.let {
                val data = json.decodeFromString<IvyWalletCompleteData>(it)
                require(data.reimbursementReceipts.isEmpty()) {
                    "Choose the wallet backup ZIP to restore receipt attachments."
                }
                LoadedBackup(payload = it, format = WalletBackupFormat.JSON)
            }
        })
    }

    private suspend fun extractAndReadBackupZip(
        backupFileUri: Uri,
        onProgress: suspend (progressPercent: Double) -> Unit
    ): LoadedBackup? {
        val cacheFolderPath = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "backup-").toFile()
        var stagingDirectory: File? = null

        return try {
            val input = context.contentResolver.openInputStream(backupFileUri)
                ?: throw java.io.FileNotFoundException("Could not open the selected file.")
            input.use { unzip(it, cacheFolderPath) }

            onProgress(0.05)

            val filesList = cacheFolderPath.walkTopDown()
                .filter { it.isFile && hasJsonExtension(it) }
                .toList()

            onProgress(0.1)

            val jsonFile = filesList.singleOrNull()
                ?: error("The backup archive must contain exactly one JSON data file.")

            val payload = fileSystem.readAutoBounded(jsonFile.toUri()).fold({ throw it.e }, { it })
            val data = json.decodeFromString<IvyWalletCompleteData>(payload)
            val attachments = validateWalletBackupReceiptMetadata(data)
            val staged = if (attachments.isEmpty()) null else stageReceipts(cacheFolderPath, attachments)
            stagingDirectory = staged?.second
            LoadedBackup(
                payload = payload,
                format = WalletBackupFormat.ZIP,
                receiptImports = staged?.first.orEmpty(),
                stagingDirectory = stagingDirectory,
            )
        } catch (error: Exception) {
            stagingDirectory?.deleteRecursively()
            throw error
        } finally {
            cacheFolderPath.deleteRecursively()
        }
    }

    /**
     * Copies the archive receipts into a fresh staging directory so the preview and the
     * confirmation read the same bytes even after the extraction folder is deleted.
     */
    private fun stageReceipts(
        extractedRoot: File,
        attachments: List<BackupReceiptAttachment>,
    ): Pair<List<ReceiptImport>, File> {
        val paths = attachments.map { walletBackupReceiptPath(it.claimId, it.receiptId, it.name) }
        val receiptsPrefix = paths.first().substringBefore('/') + "/"
        val extractedReceipts = extractedRoot.walkTopDown()
            .filter(File::isFile)
            .map { it to it.relativeTo(extractedRoot).invariantSeparatorsPath }
            .filter { (_, path) -> path.startsWith(receiptsPrefix) }
            .toList()
        require(extractedReceipts.all { (_, path) -> path in paths }) {
            "The backup contains an unexpected receipt file."
        }
        val staging = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "backup-receipts-").toFile()
        try {
            val imports = attachments.map { attachment ->
                val path = walletBackupReceiptPath(attachment.claimId, attachment.receiptId, attachment.name)
                val source = extractedReceipts.singleOrNull { (_, candidate) -> candidate == path }?.first
                require(source != null && source.isFile) { "The backup is missing a receipt attachment." }
                require(source.length() == attachment.byteCount) {
                    "A receipt attachment is damaged or incomplete."
                }
                val directory = File(staging, attachment.claimId)
                check(directory.isDirectory || directory.mkdirs()) { "Could not stage the receipt attachments." }
                val destination = File(directory, "${attachment.receiptId}.${attachment.name.substringAfterLast('.')}")
                source.copyTo(destination, overwrite = true)
                require(destination.length() == attachment.byteCount) {
                    "A receipt attachment could not be staged."
                }
                ReceiptImport(
                    claimId = attachment.claimId,
                    receiptId = attachment.receiptId,
                    name = attachment.name,
                    source = destination,
                    expectedBytes = attachment.byteCount,
                )
            }
            return imports to staging
        } catch (error: Exception) {
            staging.deleteRecursively()
            throw error
        }
    }

    private data class LoadedBackup(
        val payload: String,
        val format: WalletBackupFormat,
        val receiptImports: List<ReceiptImport> = emptyList(),
        val stagingDirectory: File? = null,
    )

    suspend fun importJson(
        jsonString: String,
        onProgress: suspend (Double) -> Unit = {},
        clearCacheDir: Boolean = false,
        aiProfile: Boolean = false,
    ): ImportResult {
        require(jsonString.isNotBlank()) { "The backup file is empty." }
        if (aiProfile) AiImportContract.prepare(jsonString).data.wealth?.let {
            wealthRepository.validate(it)
            wealthRepository.validateReferences(it)
        }
        // Validate original snapshot checksums before adapting source IDs to existing accounts.
        val originalData = json.decodeFromString<IvyWalletCompleteData>(jsonString)
        // This entry point has no archive entries to restore the referenced attachments from.
        require(originalData.reimbursementReceipts.isEmpty()) {
            "Choose the wallet backup ZIP to restore receipt attachments."
        }
        return importDecodedData(originalData, receiptImports = emptyList(), onProgress, aiProfile)
    }

    /** ZIP/archive import: metadata is accepted only when it matches the staged files exactly. */
    private suspend fun importBackupPayload(
        jsonString: String,
        receiptImports: List<ReceiptImport>,
        onProgress: suspend (Double) -> Unit,
    ): ImportResult {
        require(jsonString.isNotBlank()) { "The backup file is empty." }
        val originalData = json.decodeFromString<IvyWalletCompleteData>(jsonString)
        val attachments = if (originalData.reimbursementReceipts.isNotEmpty() || receiptImports.isNotEmpty()) {
            validateWalletBackupReceiptMetadata(originalData)
        } else {
            emptyList()
        }
        require(attachments.size == receiptImports.size) {
            "The backup receipt attachments do not match the archive."
        }
        attachments.zip(receiptImports).forEach { (attachment, receiptImport) ->
            require(
                attachment.claimId == receiptImport.claimId &&
                    attachment.receiptId == receiptImport.receiptId &&
                    attachment.name == receiptImport.name &&
                    attachment.byteCount == receiptImport.expectedBytes
            ) { "The backup receipt attachments do not match the archive." }
        }
        return importDecodedData(originalData, receiptImports, onProgress, aiProfile = false)
    }

    private suspend fun importDecodedData(
        originalData: IvyWalletCompleteData,
        receiptImports: List<ReceiptImport>,
        onProgress: suspend (Double) -> Unit,
        aiProfile: Boolean,
    ): ImportResult {
        originalData.wealth?.let(wealthRepository::validate)
        require(originalData.hasImportableData()) {
            "The backup contains no accounts, transactions, or settings to import."
        }
        onProgress(0.4)
        val ivyWalletCompleteData = backupTransactionRunner.restore {
            val ivyWalletCompleteData = accommodateExistingAccountsAndCategories(originalData)
            ivyWalletCompleteData.wealth?.let(wealthRepository::validate)
            validatePlanningData(ivyWalletCompleteData)
            if (aiProfile) rejectAiConflicts(ivyWalletCompleteData)
            // Check before inserting rows or deleting old settings. Failure rolls back
            // the complete merge, including imports with archived implicit-unit records.
            require(ivyWalletCompleteData.settings.map { it.currency.uppercase(java.util.Locale.ROOT) }.distinct().size <= 1) {
                "The backup has conflicting wallet currencies. Nothing was imported."
            }
            ivyWalletCompleteData.settings.firstOrNull()?.let { settingsWriter.validateCurrencyChange(it.currency) }
            // An imported base currency must not reinterpret old implicit-currency accounts.
            val implicitAccounts = accountDao.findAll().filter { it.currency.isNullOrBlank() && !it.isDeleted }
            accountRepository.saveMany(with(accountMapper) {
                // Resolve through the same mapper as the ledger, including the locale fallback
                // on old installations which have accounts but no saved settings row.
                implicitAccounts.mapNotNull { it.toDomain().getOrNull() }
            })
            insertDataToDb(completeData = ivyWalletCompleteData, onProgress = onProgress)
            ivyWalletCompleteData.wealth?.let { wealthRepository.merge(it) }
            ivyWalletCompleteData
        }
        if (!aiProfile) {
            applySharedPrefs(ivyWalletCompleteData.sharedPrefs)
            applyNetWorthSettings(ivyWalletCompleteData)
        }
        // Restore the attachment files only after the database transaction succeeded.
        if (receiptImports.isNotEmpty()) receipts.`import`(receiptImports)
        onProgress(1.0)

        return ImportResult(
            rowsFound = ivyWalletCompleteData.transactions.size,
            transactionsImported = ivyWalletCompleteData.transactions.size,
            accountsImported = ivyWalletCompleteData.accounts.size,
            categoriesImported = ivyWalletCompleteData.categories.size,
            failedRows = persistentListOf()
        )
    }

    /** Preview is read-only. Retain the exact validated payload, not a URI that can change later. */
    suspend fun prepareAiImport(payload: String): AiImportPreview = withContext(dispatchersProvider.io) {
        AiImportContract.prepare(payload).also { preview -> preview.data.wealth?.let {
            try {
                wealthRepository.validate(it)
                wealthRepository.validateReferences(it)
            } catch (_: Exception) {
                throw IllegalArgumentException("Net-worth records failed validation. Check dates, values, ownership and source links against the guide.")
            }
        } }
    }

    suspend fun importAiPreview(preview: AiImportPreview): ImportResult = withContext(dispatchersProvider.io) {
        val result = importJson(preview.payload, aiProfile = true)
        dataObserver.post(DataWriteEvent.AllDataChange)
        result
    }

    private suspend fun rejectAiConflicts(data: IvyWalletCompleteData) {
        fun <T, K> check(existing: List<T>, incoming: List<T>, id: (T) -> K) {
            val byId = existing.associateBy(id)
            require(incoming.all { row -> byId[id(row)]?.let { it == row } ?: true }) {
                "An imported ID already belongs to a different record. Nothing was imported. Ask your AI to preserve source IDs or use distinct IDs for a different source."
            }
        }
        // Include tombstones so an AI file cannot silently resurrect a deleted transaction.
        // Chunk IDs to stay below SQLite's bind-parameter limit on older supported phones.
        val existingTransactions = data.transactions.chunked(900).flatMap { rows ->
            transactionDao.findByIds(rows.map { it.id })
        }
        check(existingTransactions, data.transactions) { it.id }
        // The account mapper normalizes this obsolete sync flag on every save.
        check(accountDao.findAll().map { it.copy(isSynced = false) }, data.accounts) { it.id }
        check(categoryDao.findAll(), data.categories) { it.id }
        check(budgetDao.findAll(), data.budgets) { it.id }
        check(plannedPaymentRuleDao.findAll(), data.plannedPaymentRules) { it.id }
        check(loanDao.findAll(), data.loans) { it.id }
        check(loanRecordDao.findAll(), data.loanRecords) { it.id }
        check(goalsReader.findAll(), data.goals) { it.id }
        check(goalAllocationsReader.findAll(), data.goalAllocations) { it.goalId to it.accountId }
        check(tagsReader.findAll(), data.tags) { it.id }
        check(tagAssociationReader.findAll(), data.tagAssociations) { it.tagId to it.associatedId }
    }

    private fun IvyWalletCompleteData.hasImportableData(): Boolean =
        accounts.isNotEmpty() ||
            transactions.isNotEmpty() ||
            categories.isNotEmpty() ||
            settings.isNotEmpty() ||
            budgets.isNotEmpty() ||
            loans.isNotEmpty() ||
            plannedPaymentRules.isNotEmpty()
            || savedAnalytics.isNotEmpty() || settlements.isNotEmpty()
            || goals.isNotEmpty() || goalAllocations.isNotEmpty() || categoryRules.isNotEmpty()
            || wealth?.items?.isNotEmpty() == true

    private fun validatePlanningData(data: IvyWalletCompleteData) {
        require(data.settlements.distinctBy { it.id }.size == data.settlements.size)
        data.settlements.forEach { it.validate() }
        val settlementLinks = data.settlements.flatMap { it.transactionLinks }
        require(settlementLinks.size == settlementLinks.toSet().size) {
            "A transaction is linked to more than one bill or claim."
        }
        // Keep historical/orphaned metadata too: older builds allowed deleting referenced
        // accounts/categories without cleaning these tables. Do not make their backups
        // impossible to restore, or invent replacement ledger records for missing parents.
        require(data.goals.all { it.targetAmount.isFinite() && it.targetAmount > 0 }) {
            "A backup goal has an invalid target amount."
        }
        require(data.goalAllocations.all {
            it.reservedAmount.isFinite() && it.reservedAmount >= 0
        }) { "A backup reservation has an invalid amount." }
    }

    private suspend fun accommodateExistingAccountsAndCategories(data: IvyWalletCompleteData): IvyWalletCompleteData {
        val incomingBase = data.settings.firstOrNull()?.currency ?: settingsDao.findFirstOrNull()?.currency
        val normalized = data.copy(accounts = data.accounts.map { account ->
            account.copy(currency = restoreCurrency(account.currency, incomingBase))
        })
        return normalized.remapReferences(getReplacementIds(normalized), json)
    }

    private suspend fun insertDataToDb(
        completeData: IvyWalletCompleteData,
        onProgress: suspend (progressPercent: Double) -> Unit = {}
    ) {
        withContext(dispatchersProvider.io) {
            transactionWriter.saveMany(completeData.transactions)
            onProgress(0.6)

            val accounts = async {
                val domainAccounts = with(accountMapper) {
                    completeData.accounts.mapNotNull { entity ->
                        entity.toDomain().getOrNull()
                    }
                }
                accountRepository.saveMany(domainAccounts)
            }
            val budgets = async { budgetWriter.saveMany(completeData.budgets) }
            val categories =
                async { categoryWriter.saveMany(completeData.categories) }
            accounts.await()
            budgets.await()
            categories.await()

            // Restore metadata only after its account/category parents exist. Empty fields
            // in older backups must not erase planning data already on this installation.
            goalsWriter.saveMany(completeData.goals)
            // Incoming goals carry their complete allocation set. Without clearing only
            // those goals, removed reservations would survive an otherwise successful restore.
            completeData.goals.forEach { goalAllocationsWriter.deleteByGoalId(it.id) }
            goalAllocationsWriter.saveMany(completeData.goalAllocations)
            categoryRulesWriter.saveMany(completeData.categoryRules)

            onProgress(0.7)

            val loans = async { loanWriter.saveMany(completeData.loans) }
            val loanRecords =
                async { loanRecordWriter.saveMany(completeData.loanRecords) }

            loans.await()
            loanRecords.await()

            onProgress(0.8)

            val tags = async { tagsWriter.save(completeData.tags) }
            val tagAssociations = async { tagAssociationWriter.save(completeData.tagAssociations) }
            val savedAnalytics = async {
                savedAnalyticsWriter.saveMany(completeData.savedAnalytics)
            }

            val plannedPayments =
                async { plannedPaymentRuleWriter.saveMany(completeData.plannedPaymentRules) }
            val settings = async {
                if (completeData.settings.isNotEmpty()) {
                    settingsWriter.deleteAll()
                    settingsWriter.saveMany(completeData.settings)
                }
            }

            plannedPayments.await()
            settings.await()
            tags.await()
            tagAssociations.await()
            savedAnalytics.await()

            if (completeData.settlements.isNotEmpty()) settlements.restore(completeData.settlements)
            onProgress(0.9)
        }
    }

    private fun applySharedPrefs(values: HashMap<String, String>) {
        sharedPrefs.putBoolean(
            SharedPrefs.SHOW_NOTIFICATIONS,
            (values[SharedPrefs.SHOW_NOTIFICATIONS] ?: "true").toBoolean()
        )
        // Authentication belongs to this installation. Imported preferences cannot disable it.
        sharedPrefs.putBoolean(
            SharedPrefs.HIDE_CURRENT_BALANCE,
            (values[SharedPrefs.HIDE_CURRENT_BALANCE] ?: "false").toBoolean()
        )
        sharedPrefs.putBoolean(
            SharedPrefs.HIDE_INCOME,
            (values[SharedPrefs.HIDE_INCOME] ?: "false").toBoolean()
        )
        sharedPrefs.putBoolean(
            SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE,
            (values[SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE] ?: "false").toBoolean()
        )
    }

    private fun applyNetWorthSettings(data: IvyWalletCompleteData) {
        // New fields are optional so backups made by older Ivy Wallet versions remain valid.
        if (data.netWorthSettingsVersion >= 1) {
            sharedPrefs.putString(
                SharedPrefs.NET_WORTH_ASSET_ACCOUNT_IDS,
                data.netWorthAssetAccountIds.joinToString(",")
            )
            sharedPrefs.putString(
                SharedPrefs.NET_WORTH_LIABILITY_ACCOUNT_IDS,
                data.netWorthLiabilityAccountIds.joinToString(",")
            )
            sharedPrefs.putString(
                SharedPrefs.NET_WORTH_HISTORY,
                data.netWorthHistory.joinToString(";") { snapshot ->
                    "${snapshot.period}|${snapshot.assets}|${snapshot.liabilities}"
                }
            )
        }
    }

    private fun SharedPrefs.getStringList(key: String): List<String> =
        getString(key, null)
            ?.split(",")
            ?.map(String::trim)
            ?.filter(String::isNotBlank)
            ?: emptyList()

    private fun SharedPrefs.getNetWorthHistory(): List<NetWorthBackupSnapshot> =
        getString(SharedPrefs.NET_WORTH_HISTORY, null)
            ?.split(";")
            ?.mapNotNull { value ->
                val parts = value.split("|")
                if (parts.size != 3) return@mapNotNull null
                NetWorthBackupSnapshot(
                    period = parts[0],
                    assets = parts[1].toDoubleOrNull() ?: return@mapNotNull null,
                    liabilities = parts[2].toDoubleOrNull() ?: return@mapNotNull null,
                )
            }
            ?: emptyList()

    private suspend fun getReplacementIds(completeData: IvyWalletCompleteData): BackupReferenceMap {
        val existingAccounts = accountDao.findAll()
        val existingCategories = categoryDao.findAll()
        val incomingCategories = completeData.categories
        val accountsReplace = accountRestoreReplacements(existingAccounts, completeData.accounts,
            settingsDao.findFirstOrNull()?.currency, completeData.settings.firstOrNull()?.currency)
        val existingByName = existingCategories.groupBy { it.name }
        val incomingByName = incomingCategories.groupBy { it.name }
        val existingIds = existingCategories.map { it.id }.toSet()
        val incomingIds = incomingCategories.map { it.id }.toSet()
        val categoriesReplace = incomingCategories.filter { it.id !in existingIds }.mapNotNull { category ->
            existingByName[category.name]?.singleOrNull()?.takeIf {
                it.id !in incomingIds && incomingByName[category.name]?.size == 1
            }?.let { category.id to it.id }
        }
        return BackupReferenceMap(accountsReplace.toMap(), categoriesReplace.toMap())
    }

    private fun hasJsonExtension(file: File): Boolean {
        val name = file.name
        val lastIndexOf = name.lastIndexOf(".")
        if (lastIndexOf == -1) {
            return false
        }

        return (name.substring(lastIndexOf).equals(".json", true))
    }


    private fun Throwable.userFacingImportMessage(): String = when (this) {
        is kotlinx.serialization.SerializationException ->
            "This file is not a supported wallet backup, or it is damaged."

        else -> message?.takeIf { it.isNotBlank() }
            ?: "The import could not be completed. Check the result before retrying."
    }
}
