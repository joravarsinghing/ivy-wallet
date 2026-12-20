package com.ivy.data.backup

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ivy.base.TestDispatchersProvider
import com.ivy.base.di.KotlinxSerializationModule
import com.ivy.base.legacy.SharedPrefs
import com.ivy.data.DataObserver
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.base.model.TransactionType
import com.ivy.data.db.entity.AccountEntity
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.SettlementBalance
import com.ivy.data.settlements.SettlementKind
import com.ivy.data.settlements.SettlementPayment
import com.ivy.data.settlements.SettlementRepository
import com.ivy.data.sync.SyncCheckpointChunk
import com.ivy.data.file.FileSystem
import com.ivy.data.repository.AccountRepository
import com.ivy.data.repository.CurrencyRepository
import com.ivy.data.repository.fake.fakeRepositoryMemoFactory
import com.ivy.data.repository.mapper.AccountMapper
import com.ivy.data.model.wealth.*
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.ints.shouldBeGreaterThan
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BackupDataUseCaseAndroidTest {

    private lateinit var db: IvyRoomDatabase
    private lateinit var useCase: BackupDataUseCase

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, IvyRoomDatabase::class.java).build()
        val appContext = InstrumentationRegistry.getInstrumentation().context
        val accountMapper = AccountMapper(
            currencyRepository = CurrencyRepository(
                settingsDao = db.settingsDao,
                writeSettingsDao = db.writeSettingsDao,
                dispatchersProvider = TestDispatchersProvider,
            )
        )
        useCase = BackupDataUseCase(
            accountDao = db.accountDao,
            budgetDao = db.budgetDao,
            categoryDao = db.categoryDao,
            loanRecordDao = db.loanRecordDao,
            loanDao = db.loanDao,
            plannedPaymentRuleDao = db.plannedPaymentRuleDao,
            settingsDao = db.settingsDao,
            transactionDao = db.transactionDao,
            transactionWriter = db.writeTransactionDao,
            sharedPrefs = SharedPrefs(appContext),
            accountRepository = AccountRepository(
                accountDao = db.accountDao,
                writeAccountDao = db.writeAccountDao,
                mapper = accountMapper,
                dispatchersProvider = TestDispatchersProvider,
                memoFactory = fakeRepositoryMemoFactory(),
            ),
            accountMapper = accountMapper,
            categoryWriter = db.writeCategoryDao,
            settingsWriter = db.writeSettingsDao,
            budgetWriter = db.writeBudgetDao,
            loanWriter = db.writeLoanDao,
            loanRecordWriter = db.writeLoanRecordDao,
            plannedPaymentRuleWriter = db.writePlannedPaymentRuleDao,
            context = appContext,
            json = KotlinxSerializationModule.provideJson(),
            dispatchersProvider = TestDispatchersProvider,
            fileSystem = FileSystem(appContext),
            dataObserver = DataObserver(),
            backupTransactionRunner = RoomBackupTransactionRunner(db),
            tagsReader = db.tagDao,
            tagAssociationReader = db.tagAssociationDao,
            tagsWriter = db.writeTagDao,
            tagAssociationWriter = db.writeTagAssociationDao,
            savedAnalyticsReader = db.savedAnalyticsDao,
            savedAnalyticsWriter = db.writeSavedAnalyticsDao,
            settlements = com.ivy.data.settlements.SettlementRepository(db, KotlinxSerializationModule.provideJson()),
            receipts = com.ivy.data.settlements.ReceiptStore(appContext),
            wealthRepository = com.ivy.data.repository.WealthRepository(db),
            goalsReader = db.goalDao,
            goalAllocationsReader = db.goalAllocationDao,
            categoryRulesReader = db.categoryRuleDao,
            goalsWriter = db.writeGoalDao,
            goalAllocationsWriter = db.writeGoalAllocationDao,
            categoryRulesWriter = db.writeCategoryRuleDao,
        )
    }

    @After
    fun closeDb() {
        db.close()
    }

    @Test
    fun cancellationRollsBackThePulledExpenseAndCheckpointTogether() = runBlocking {
        val walletAccount = AccountEntity(name = "Test account", currency = "AED", color = 0)
        db.writeAccountDao.save(walletAccount)
        db.syncCheckpointDao.insert(listOf(SyncCheckpointChunk(0, byteArrayOf(1))))
        val expense = TransactionEntity(accountId = walletAccount.id, type = TransactionType.EXPENSE,
            amount = 12.0, dateTime = Instant.EPOCH)
        val failure = runCatching {
            db.withTransaction {
                db.writeTransactionDao.save(expense)
                db.syncCheckpointDao.clear()
                db.syncCheckpointDao.insert(listOf(SyncCheckpointChunk(0, byteArrayOf(2))))
                throw kotlinx.coroutines.CancellationException("Simulate an interrupted sync transaction")
            }
        }.exceptionOrNull()
        check(failure is kotlinx.coroutines.CancellationException)
        check(db.transactionDao.findById(expense.id) == null)
        check(db.syncCheckpointDao.read().single().contentEquals(byteArrayOf(1)))
    }

    @Test
    fun backupWithNoSettingsCannotWriteIntoALinkedWallet() = runBlocking {
        val account = AccountEntity(name = "Import only", currency = "AED", color = 0)
        val json = KotlinxSerializationModule.provideJson()
        val backup = json.encodeToString(IvyWalletCompleteData.serializer(), IvyWalletCompleteData(accounts = listOf(account)))
        db.syncCheckpointDao.insert(listOf(SyncCheckpointChunk(0, byteArrayOf(1))))
        val failure = runCatching { useCase.importJson(backup) }.exceptionOrNull()
        check(failure is IllegalStateException && failure.message.orEmpty().contains("linked"))
        check(db.accountDao.findById(account.id) == null)
        check(db.syncCheckpointDao.exists())
        db.syncCheckpointDao.clear()
        useCase.importJson(backup)
        check(db.accountDao.findById(account.id) != null)
    }

    @Test
    fun backup450_150() = runBlocking {
        backupTestCase("450-150")
    }

    @Test
    fun planningMetadataSurvivesFreshDatabaseRestore() = runBlocking {
        val fixtureTime = java.time.Instant.ofEpochMilli(1700000000123)
        val account = AccountEntity("Savings", "USD", 0)
        val category = com.ivy.data.db.entity.CategoryEntity("Groceries", 0)
        val goal = com.ivy.data.db.entity.GoalEntity("Emergency", com.ivy.data.db.entity.GoalKind.EMERGENCY_FUND, 25000.25, isActive = false, createdAt = fixtureTime)
        val allocation = com.ivy.data.db.entity.GoalAllocationEntity(goal.id, account.id, 1000.75, createdAt = fixtureTime)
        val rule = com.ivy.data.db.entity.CategoryRuleEntity("rule", category.id.toString(), "market", "DESCRIPTION", "CONTAINS", 5, false)
        db.writeAccountDao.save(account)
        db.writeCategoryDao.save(category)
        db.writeGoalDao.save(goal)
        db.writeGoalAllocationDao.save(allocation)
        db.writeCategoryRuleDao.save(rule)
        val exported = useCase.generateJsonBackup()
        closeDb()
        createDb()
        useCase.importJson(exported)
        org.junit.Assert.assertEquals(listOf(goal), db.goalDao.findAll())
        org.junit.Assert.assertEquals(listOf(allocation), db.goalAllocationDao.findAll())
        org.junit.Assert.assertEquals(listOf(rule), db.categoryRuleDao.findAll())
    }

    @Test
    fun previewReadsWithoutWritingAndRestoresTheReviewedPayload() = runBlocking {
        val account = AccountEntity("Savings", "USD", 0)
        db.writeAccountDao.save(account)
        val payment = com.ivy.data.db.entity.PlannedPaymentRuleEntity(
            startDate = Instant.parse("2026-11-30T00:00:00Z"), intervalN = null, intervalType = null, oneTime = true,
            type = TransactionType.EXPENSE, accountId = account.id, amount = 25.0,
        )
        db.writePlannedPaymentRuleDao.save(payment)
        val file = tempAndroidFile("review-backup", ".json").apply { writeText(useCase.generateJsonBackup()) }
        closeDb()
        createDb()
        try {
            val preview = useCase.prepareWalletBackup(file.toUri())
            org.junit.Assert.assertEquals(1, preview.accounts)
            org.junit.Assert.assertEquals(1, preview.plannedPayments)
            org.junit.Assert.assertEquals(0, preview.settlements)
            org.junit.Assert.assertEquals(0, preview.netWorthItems)
            org.junit.Assert.assertTrue(db.accountDao.findAll().isEmpty())
            file.writeText("The original file changed after review.")
            val result = useCase.importBackupPreview(preview, onProgress = {})
            org.junit.Assert.assertNull(result.errorMessage)
            org.junit.Assert.assertEquals(listOf(account), db.accountDao.findAll())
            org.junit.Assert.assertEquals(listOf(payment), db.plannedPaymentRuleDao.findAllByOneTime(true))
        } finally {
            file.delete()
        }
    }

    @Test
    fun futureTransactionsCannotFundAnExpenseLinkOrExactPayment() = runBlocking {
        val repository = SettlementRepository(db, KotlinxSerializationModule.provideJson())
        val account = AccountEntity("Bank", "AED", 0)
        db.writeAccountDao.save(account)
        val deposit = TransactionEntity(accountId = account.id, type = TransactionType.INCOME,
            amount = 100.0, dateTime = Instant.now().plusSeconds(86_400))
        val expense = deposit.copy(id = UUID.randomUUID(), type = TransactionType.EXPENSE)
        db.writeTransactionDao.save(deposit)
        db.writeTransactionDao.save(expense)
        val claim = Settlement(UUID.randomUUID().toString(), SettlementKind.REIMBURSEMENT,
            "Fuel", "AED", 10_000L, null, listOf(SettlementBalance("Employer", null, 10_000L)), 1L)
        val rejectedExpense = runCatching { repository.create(claim.copy(transactionId = expense.id.toString())) }
        org.junit.Assert.assertTrue(rejectedExpense.exceptionOrNull() is com.ivy.data.settlements.SettlementLinkException)
        repository.create(claim)
        val rejectedPayment = runCatching {
            repository.recordPayment(claim.id, 0, SettlementPayment(10_000L, deposit.id.toString()), null)
        }
        org.junit.Assert.assertTrue(rejectedPayment.exceptionOrNull() is com.ivy.data.settlements.SettlementLinkException)
        org.junit.Assert.assertEquals(listOf(claim), repository.read())
        org.junit.Assert.assertTrue(repository.depositAllocations().isEmpty())
    }

    @Test
    fun partialPaymentKeepsScheduledRemainderAndUndoPreservesLedger() = runBlocking {
        val repository = SettlementRepository(db, KotlinxSerializationModule.provideJson())
        val account = AccountEntity("Bank", "AED", 0)
        val wrongCurrency = AccountEntity("Other bank", "USD", 0)
        db.writeAccountDao.save(account)
        db.writeAccountDao.save(wrongCurrency)
        val balance = SettlementBalance(null, "Dad", 10_000L, dueOn = "2030-01-01")
        val record = Settlement(UUID.randomUUID().toString(), SettlementKind.SHARED_BILL,
            "Dinner", "AED", 20_000L, "Dad", listOf(balance), 1L)
        repository.create(record)
        val mismatch = runCatching { repository.recordPayment(record.id, 0, SettlementPayment(3_000L), wrongCurrency.id) }
        org.junit.Assert.assertTrue(mismatch.exceptionOrNull() is com.ivy.data.settlements.SettlementLinkException)
        repository.recordPayment(record.id, 0, SettlementPayment(3_000L), account.id, balance)

        val paid = repository.read().single().balances.single()
        org.junit.Assert.assertEquals(7_000L, paid.outstanding)
        org.junit.Assert.assertEquals(balance.dueOn, paid.dueOn)
        org.junit.Assert.assertEquals(30.0, db.transactionDao.findAll().single().amount, 0.0)
        val stale = runCatching { repository.recordPayment(record.id, 0, SettlementPayment(3_000L), account.id, balance) }
        org.junit.Assert.assertTrue(stale.exceptionOrNull() is com.ivy.data.settlements.SettlementLinkException)

        repository.update(record.id) { it.copy(balances = listOf(paid.copy(payments = emptyList()))) }
        org.junit.Assert.assertEquals(10_000L, repository.read().single().balances.single().outstanding)
        org.junit.Assert.assertEquals(1, db.transactionDao.findAll().size)
    }

    @Test
    fun partOfAnExistingDepositSettlesAClaimAndRoundTripsInBackup() = runBlocking {
        val json = KotlinxSerializationModule.provideJson()
        val repository = SettlementRepository(db, json)
        val account = AccountEntity("Bank", "AED", 0)
        db.writeAccountDao.save(account)
        val deposit = TransactionEntity(accountId = account.id, type = TransactionType.INCOME,
            amount = 1100.0, dateTime = Instant.parse("2026-11-30T00:00:00Z"))
        db.writeTransactionDao.save(deposit)
        val claim = Settlement(UUID.randomUUID().toString(), SettlementKind.REIMBURSEMENT,
            "Fuel", "AED", 10_000L, null, listOf(SettlementBalance("Employer", null, 10_000L)), 1L)
        repository.create(claim)
        repository.recordPayment(claim.id, 0, SettlementPayment(10_000L, deposit.id.toString()), null)

        val expected = repository.read().single()
        org.junit.Assert.assertTrue(expected.settled)
        org.junit.Assert.assertTrue(expected.balances.single().payments.single().allocated)
        org.junit.Assert.assertEquals(mapOf(deposit.id to BigDecimal("100.00")), repository.depositAllocations())
        org.junit.Assert.assertTrue(repository.nonPersonalCashflowIds().isEmpty())
        org.junit.Assert.assertEquals(listOf(deposit), db.transactionDao.findAll())

        val backup = useCase.generateJsonBackup()
        closeDb()
        createDb()
        useCase.importJson(backup)
        val restored = SettlementRepository(db, json)
        org.junit.Assert.assertEquals(listOf(expected), restored.read())
        org.junit.Assert.assertEquals(mapOf(deposit.id to BigDecimal("100.00")), restored.depositAllocations())
    }

    @Test
    fun standaloneReimbursementRoundTripsWithoutLedgerRows() = runBlocking {
        val record = com.ivy.data.settlements.Settlement(
            java.util.UUID.randomUUID().toString(), com.ivy.data.settlements.SettlementKind.REIMBURSEMENT,
            "Work supplies", "AED", 60_000L, "Dad", listOf(
                com.ivy.data.settlements.SettlementBalance("Company", "Dad", 60_000L,
                    listOf(com.ivy.data.settlements.SettlementPayment(30_000L))),
            ), 1L, submitted = true,
        )
        val json = KotlinxSerializationModule.provideJson()
        com.ivy.data.settlements.SettlementRepository(db, json).create(record)
        val backup = useCase.generateJsonBackup()
        closeDb()
        createDb()
        useCase.importJson(backup)
        org.junit.Assert.assertEquals(listOf(record), com.ivy.data.settlements.SettlementRepository(db, json).read())
        org.junit.Assert.assertTrue(db.transactionDao.findAll().isEmpty())
    }

    @Test
    fun unsafeArchiveDoesNotTouchLedgerOrSiblingFiles() = runBlocking {
        val account = AccountEntity("Savings", "USD", 0)
        db.writeAccountDao.save(account)
        val archive = tempAndroidFile("unsafe-backup", ".zip")
        val sentinel = File.createTempFile("sentinel", ".txt",
            InstrumentationRegistry.getInstrumentation().context.cacheDir).apply { writeText("unchanged") }
        try {
            java.util.zip.ZipOutputStream(archive.outputStream()).use { output ->
                output.putNextEntry(java.util.zip.ZipEntry("../${sentinel.name}"))
                output.write("overwritten".toByteArray())
                output.closeEntry()
            }
            val result = useCase.importBackupFile(archive.toUri(), onProgress = {})
            org.junit.Assert.assertNotNull(result.errorMessage)
            org.junit.Assert.assertEquals(0, result.accountsImported)
            org.junit.Assert.assertEquals(listOf(account), db.accountDao.findAll())
            org.junit.Assert.assertEquals("unchanged", sentinel.readText())
        } finally {
            archive.delete()
            sentinel.delete()
        }
    }

    @Test
    fun boundedFileReaderRejectsOversizedInputWithSafetyError() {
        val input = tempAndroidFile("bounded-backup", ".json").apply { writeText("x".repeat(64)) }
        try {
            val context = InstrumentationRegistry.getInstrumentation().context
            val failure = FileSystem(context).readAutoBounded(input.toUri(), maxBytes = 32)
                .fold({ it.e }, { null })
            org.junit.Assert.assertTrue(failure is com.ivy.base.legacy.UnsafeArchiveException)
        } finally {
            input.delete()
        }
    }

    @Test
    fun datedFinancialEditPersistsAndSurvivesFreshDatabaseRestore() = runBlocking {
        val repository = com.ivy.data.repository.WealthRepository(db)
        val item = WealthItem("item", "Estimate", WealthKind.OTHER_ASSET, "USD", createdDate = "2026-01-01")
        val policy = WealthPolicy("p1", item.id, "2026-01-01", recordedAt = "2026-10-24T12:00:00Z")
        val value = WealthValuation("v1", item.id, "2026-01-01", "500", recordedAt = policy.recordedAt)
        repository.save(item, policy, value)
        repository.save(item.copy(kind = WealthKind.OTHER_DEBT),
            policy.copy(id = "p2", effectiveDate = "2026-10-01"),
            value.copy(id = "v2", effectiveDate = "2026-10-01"))
        val edited = repository.read()
        org.junit.Assert.assertEquals(item, edited.items.single { it.id == item.id })
        org.junit.Assert.assertFalse(edited.policyOn(item.id, "2026-01-31")!!.archived)
        org.junit.Assert.assertTrue(edited.policyOn(item.id, "2026-10-24")!!.archived)
        org.junit.Assert.assertEquals(BalanceConvention.POSITIVE_OWED, edited.items.single { it.id != item.id }.convention)
        val exported = useCase.generateJsonBackup()
        closeDb()
        createDb()
        useCase.importJson(exported)
        val restored = com.ivy.data.repository.WealthRepository(db).read()
        org.junit.Assert.assertEquals(edited.items.toSet(), restored.items.toSet())
        org.junit.Assert.assertEquals(edited.policies.toSet(), restored.policies.toSet())
        org.junit.Assert.assertEquals(edited.valuations.toSet(), restored.valuations.toSet())
    }

    private suspend fun backupTestCase(version: String) {
        importBackupZipTestCase(version)
        closeDb()
        createDb()
        importBackupJsonTestCase(version)

        // close and re-open the db to ensure fresh data
        closeDb()
        createDb()
        exportsAndImportsTestCase(version)
    }

    private suspend fun importBackupZipTestCase(version: String) {
        // given
        val backupUri = copyTestResourceToInternalStorage("backups/$version.zip")

        // when
        val res = useCase.importBackupFile(backupUri, onProgress = {})

        // then
        res.shouldBeSuccessful()
    }

    private suspend fun importBackupJsonTestCase(version: String) {
        // given
        val backupUri = copyTestResourceToInternalStorage("backups/$version.json")

        // when
        val res = useCase.importBackupFile(backupUri, onProgress = {})

        // then
        res.shouldBeSuccessful()
    }

    private suspend fun exportsAndImportsTestCase(version: String) {
        // given
        val backupUri = copyTestResourceToInternalStorage("backups/$version.zip")
        // preload data
        useCase.importBackupFile(backupUri, onProgress = {}).shouldBeSuccessful()
        val exportedFileUri = tempAndroidFile("exported", ".zip").toUri()

        useCase.exportToFile(exportedFileUri)
        closeDb()
        createDb()

        useCase.importBackupFile(exportedFileUri, onProgress = {}).shouldBeSuccessful()
    }

    private fun copyTestResourceToInternalStorage(resPath: String): Uri {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val assetManager = context.assets
        val inputStream = assetManager.open(resPath)
        val outputFile = tempAndroidFile("temp-backup", resPath.split(".").last())
        outputFile.outputStream().use { fileOut ->
            fileOut.write(inputStream.readBytes())
        }
        return Uri.fromFile(outputFile)
    }

    private fun tempAndroidFile(prefix: String, suffix: String): File {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return File.createTempFile(prefix, suffix, context.filesDir)
    }

    private fun ImportResult.shouldBeSuccessful() {
        failedRows.shouldBeEmpty()
        categoriesImported shouldBeGreaterThan 0
        accountsImported shouldBeGreaterThan 0
        transactionsImported shouldBeGreaterThan 0
    }
}
