package com.ivy.data.backup

import com.ivy.base.TestDispatchersProvider
import com.ivy.base.di.KotlinxSerializationModule
import android.net.Uri
import com.ivy.data.DataObserver
import com.ivy.data.db.dao.fake.FakeAccountDao
import com.ivy.data.db.dao.fake.FakeBudgetDao
import com.ivy.data.db.dao.fake.FakeCategoryDao
import com.ivy.data.db.dao.fake.FakeLoanDao
import com.ivy.data.db.dao.fake.FakeLoanRecordDao
import com.ivy.data.db.dao.fake.FakePlannedPaymentDao
import com.ivy.data.db.dao.fake.FakeSettingsDao
import com.ivy.data.db.dao.fake.FakeTagAssociationDao
import com.ivy.data.db.dao.fake.FakeTagDao
import com.ivy.data.db.dao.fake.FakeTransactionDao
import com.ivy.data.db.dao.read.SavedAnalyticsDao
import com.ivy.data.db.dao.write.WriteSavedAnalyticsDao
import com.ivy.data.db.dao.read.GoalDao
import com.ivy.data.db.dao.read.GoalAllocationDao
import com.ivy.data.db.dao.read.CategoryRuleDao
import com.ivy.data.db.dao.write.WriteGoalDao
import com.ivy.data.db.dao.write.WriteGoalAllocationDao
import com.ivy.data.db.dao.write.WriteCategoryRuleDao
import com.ivy.data.db.entity.AccountEntity
import com.ivy.data.db.entity.CategoryEntity
import com.ivy.data.db.entity.CategoryRuleEntity
import com.ivy.data.db.entity.GoalEntity
import com.ivy.data.db.entity.GoalAllocationEntity
import com.ivy.data.db.entity.GoalKind
import com.ivy.data.file.FileSystem
import com.ivy.data.repository.AccountRepository
import com.ivy.data.repository.CurrencyRepository
import com.ivy.data.repository.fake.fakeRepositoryMemoFactory
import com.ivy.data.repository.mapper.AccountMapper
import com.ivy.data.settlements.ClaimReceipt
import com.ivy.data.settlements.ReceiptStore
import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.SettlementBalance
import com.ivy.data.settlements.SettlementKind
import com.ivy.data.settlements.SettlementRepository
import com.ivy.data.testResource
import arrow.core.Either
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.verify
import com.ivy.base.legacy.SharedPrefs
import kotlinx.serialization.encodeToString
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupDataUseCaseTest {
    @Test fun `restore remaps references without replacing UUIDs in user text or transaction IDs`() {
        val json = KotlinxSerializationModule.provideJson()
        val backup = json.decodeFromString<IvyWalletCompleteData>(
            testResource("backups/jvy-marketing-2026-10.json").readText())
        val row = backup.transactions.first { it.categoryId != null }
        val sourceAccount = row.accountId
        val sourceCategory = requireNotNull(row.categoryId)
        val targetAccount = java.util.UUID.randomUUID()
        val targetCategory = java.util.UUID.randomUUID()
        val sourceNote = "Reference $sourceAccount and $sourceCategory"
        val definition = """{"filter":{"accountIds":["$sourceAccount"],"categoryIds":["$sourceCategory"],"includeKeywords":["$sourceAccount"]}}"""
        val saved = com.ivy.data.db.entity.SavedAnalyticsEntity(
            name = sourceAccount.toString(), kind = "FILTER", definition = definition)
        val remapped = backup.copy(
            transactions = listOf(row.copy(id = sourceAccount, description = sourceNote)),
            savedAnalytics = listOf(saved),
        ).remapReferences(BackupReferenceMap(mapOf(sourceAccount to targetAccount), mapOf(sourceCategory to targetCategory)), json)

        val remappedRow = remapped.transactions.single()
        remappedRow.id shouldBe sourceAccount
        remappedRow.description shouldBe sourceNote
        remappedRow.accountId shouldBe targetAccount
        remappedRow.categoryId shouldBe targetCategory
        remapped.savedAnalytics.single().name shouldBe saved.name
        val expected = """{"filter":{"accountIds":["$targetAccount"],"categoryIds":["$targetCategory"],"includeKeywords":["$sourceAccount"]}}"""
        json.parseToJsonElement(remapped.savedAnalytics.single().definition) shouldBe json.parseToJsonElement(expected)
        remapped.wealth?.snapshots shouldBe backup.wealth?.snapshots
    }

    @Test fun `foreign wallet currency is refused before any merge writes`() = runTest {
        val settings = FakeSettingsDao(implicitCurrencyData = true)
        settings.saveInitialCurrency(com.ivy.data.db.entity.SettingsEntity(com.ivy.base.legacy.Theme.LIGHT, "AED", 0.0, "Owner"))
        val accounts = FakeAccountDao()
        val planning = PlanningStore()
        val useCase = newBackupDataUseCase(settingsDao = settings, accountDao = accounts, planning = planning)
        val incoming = IvyWalletCompleteData(
            accounts = listOf(AccountEntity("Imported", "USD", 0)),
            settings = listOf(com.ivy.data.db.entity.SettingsEntity(com.ivy.base.legacy.Theme.DARK, "USD", 0.0, "Imported")),
            goals = listOf(GoalEntity("Imported goal", GoalKind.CUSTOM, 500.0, createdAt = fixtureTime)),
        )
        try {
            useCase.importJson(KotlinxSerializationModule.provideJson().encodeToString(incoming))
            org.junit.Assert.fail("Must not reinterpret existing implicit units")
        } catch (_: com.ivy.data.repository.WalletCurrencyChangeBlocked) { }
        accounts.findAll().size shouldBe 0
        planning.goals.size shouldBe 0
        settings.findFirst().currency shouldBe "AED"
        settings.findFirst().name shouldBe "Owner"
    }

    @Test fun `marketing backup restores and round trips all current planning records`() = runTest {
        val json = KotlinxSerializationModule.provideJson()
        val planning = PlanningStore()
        var wealth = com.ivy.data.model.wealth.WealthBackup()
        val wealthStore = mockk<com.ivy.data.repository.WealthRepository>(relaxed = true) {
            coEvery { read() } answers { wealth }
            coEvery { merge(any()) } answers { wealth = firstArg() }
        }
        val backup = newBackupDataUseCase(planning = planning, wealthStore = wealthStore)
        val payload = testResource("backups/jvy-marketing-2026-10.json").readText()
        val result = backup.importJson(payload)
        result.transactionsImported shouldBe 61
        result.accountsImported shouldBe 6
        planning.goals.size shouldBe 3
        planning.allocations.size shouldBe 4
        val restored = json.decodeFromString(IvyWalletCompleteData.serializer(), backup.generateJsonBackup())
        restored.transactions.size shouldBe 61
        restored.plannedPaymentRules.size shouldBe 4
        restored.loans.size shouldBe 2
        restored.loanRecords.size shouldBe 3
        restored.goals.size shouldBe 3
        restored.wealth!!.items.size shouldBe 12
        restored.wealth!!.valuations.size shouldBe 12
        restored.wealth!!.reviews.size shouldBe 3
        val again = newBackupDataUseCase()
        again.importJson(backup.generateJsonBackup()).transactionsImported shouldBe 61
    }

    @Test fun `AI preview is read only confirmation preserves preferences and repeats idempotently`() = runTest {
        val accountDao = FakeAccountDao()
        val transactionDao = FakeTransactionDao()
        val prefs = mockk<SharedPrefs>(relaxed = true)
        val useCase = newBackupDataUseCase(accountDao = accountDao, transactionDao = transactionDao, sharedPrefs = prefs)
        val payload = AiImportContract.guide.substringAfter("MINIMAL FICTIONAL EXAMPLE (do not reuse its IDs for real data):").substringBefore("JSON SCHEMA:").trim()
        val preview = useCase.prepareAiImport(payload)
        accountDao.findAll().size shouldBe 0
        transactionDao.findAll().size shouldBe 0
        useCase.importAiPreview(preview).transactionsImported shouldBe 1
        useCase.importAiPreview(preview).transactionsImported shouldBe 1
        transactionDao.findAll().size shouldBe 1
        verify(exactly = 0) { prefs.putBoolean(any(), any()) }
    }

    @Test fun `AI conflicting transaction ID is rejected before any write`() = runTest {
        val transactionDao = FakeTransactionDao()
        val useCase = newBackupDataUseCase(transactionDao = transactionDao)
        val payload = AiImportContract.guide.substringAfter("MINIMAL FICTIONAL EXAMPLE (do not reuse its IDs for real data):").substringBefore("JSON SCHEMA:").trim()
        val first = useCase.prepareAiImport(payload)
        useCase.importAiPreview(first)
        val conflict = useCase.prepareAiImport(payload.replace("45.50", "99.50"))
        try { useCase.importAiPreview(conflict); error("Expected conflicting ID refusal") }
        catch (_: IllegalArgumentException) { transactionDao.findAll().single().amount shouldBe 45.5 }
    }

    @Test fun `AI cannot resurrect a deleted transaction ID`() = runTest {
        val transactions = FakeTransactionDao()
        val payload = AiImportContract.guide.substringAfter("MINIMAL FICTIONAL EXAMPLE (do not reuse its IDs for real data):").substringBefore("JSON SCHEMA:").trim()
        val useCase = newBackupDataUseCase(transactionDao = transactions)
        val preview = useCase.prepareAiImport(payload)
        transactions.saveMany(preview.data.transactions.map { it.copy(isDeleted = true) })
        try { useCase.importAiPreview(preview); error("Expected deleted ID refusal") }
        catch (_: IllegalArgumentException) { transactions.findByIds(preview.data.transactions.map { it.id }).single().isDeleted shouldBe true }
    }

    // Ivy's persisted/backup timestamp contract is epoch milliseconds, not nanoseconds.
    private val fixtureTime = java.time.Instant.ofEpochMilli(1700000000123)

    private class PlanningStore {
        val goals = linkedMapOf<java.util.UUID, GoalEntity>()
        val allocations = linkedMapOf<Pair<java.util.UUID, java.util.UUID>, GoalAllocationEntity>()
        val rules = linkedMapOf<String, CategoryRuleEntity>()
        val goalsReader = mockk<GoalDao> {
            coEvery { findAll() } answers { goals.values.toList() }
        }
        val allocationsReader = mockk<GoalAllocationDao> {
            coEvery { findAll() } answers { allocations.values.toList() }
        }
        val rulesReader = mockk<CategoryRuleDao> {
            coEvery { findAll() } answers { rules.values.toList() }
        }
        val goalsWriter = mockk<WriteGoalDao> {
            coEvery { saveMany(any()) } answers { firstArg<List<GoalEntity>>().forEach { goals[it.id] = it } }
        }
        val allocationsWriter = mockk<WriteGoalAllocationDao> {
            coEvery { deleteByGoalId(any()) } answers {
                val goalId = firstArg<java.util.UUID>()
                allocations.keys.removeAll { it.first == goalId }
            }
            coEvery { saveMany(any()) } answers {
                firstArg<List<GoalAllocationEntity>>().forEach { allocations[it.goalId to it.accountId] = it }
            }
        }
        val rulesWriter = mockk<WriteCategoryRuleDao> {
            coEvery { saveMany(any()) } answers { firstArg<List<CategoryRuleEntity>>().forEach { rules[it.id] = it } }
        }
    }

    private fun newBackupDataUseCase(
        accountDao: FakeAccountDao = FakeAccountDao(),
        categoryDao: FakeCategoryDao = FakeCategoryDao(),
        transactionDao: FakeTransactionDao = FakeTransactionDao(),
        plannedPaymentDao: FakePlannedPaymentDao = FakePlannedPaymentDao(),
        budgetDao: FakeBudgetDao = FakeBudgetDao(),
        settingsDao: FakeSettingsDao = FakeSettingsDao(),
        loanDao: FakeLoanDao = FakeLoanDao(),
        loanRecordDao: FakeLoanRecordDao = FakeLoanRecordDao(),
        tagDao: FakeTagDao = FakeTagDao(),
        tagAssociationDao: FakeTagAssociationDao = FakeTagAssociationDao(),
        planning: PlanningStore = PlanningStore(),
        sharedPrefs: SharedPrefs = mockk(relaxed = true),
        wealthStore: com.ivy.data.repository.WealthRepository? = null,
        context: android.content.Context = mockk(relaxed = true),
        fileSystem: FileSystem = mockk(relaxed = true),
        settlements: SettlementRepository = mockk(relaxed = true),
        receipts: ReceiptStore = mockk(relaxed = true),
    ): BackupDataUseCase {
        val accountMapper = AccountMapper(
            CurrencyRepository(
                settingsDao = settingsDao,
                writeSettingsDao = settingsDao,
                dispatchersProvider = TestDispatchersProvider,
            )
        )
        return BackupDataUseCase(
            accountDao = accountDao,
            accountMapper = accountMapper,
            accountRepository = AccountRepository(
                accountDao = accountDao,
                writeAccountDao = accountDao,
                mapper = accountMapper,
                dispatchersProvider = TestDispatchersProvider,
                memoFactory = fakeRepositoryMemoFactory(),
            ),
            budgetDao = budgetDao,
            categoryDao = categoryDao,
            loanRecordDao = loanRecordDao,
            loanDao = loanDao,
            plannedPaymentRuleDao = plannedPaymentDao,
            transactionDao = transactionDao,
            transactionWriter = transactionDao,
            settingsDao = settingsDao,
            categoryWriter = categoryDao,
            settingsWriter = settingsDao,
            budgetWriter = budgetDao,
            loanWriter = loanDao,
            loanRecordWriter = loanRecordDao,
            plannedPaymentRuleWriter = plannedPaymentDao,

            context = context,
            sharedPrefs = sharedPrefs,
            json = KotlinxSerializationModule.provideJson(),
            dispatchersProvider = TestDispatchersProvider,
            fileSystem = fileSystem,
            dataObserver = DataObserver(),
            backupTransactionRunner = object : BackupTransactionRunner {
                override suspend fun <T> run(block: suspend () -> T): T = block()
            },
            tagsReader = tagDao,
            tagsWriter = tagDao,
            tagAssociationReader = tagAssociationDao,
            tagAssociationWriter = tagAssociationDao,
            savedAnalyticsReader = mockk<SavedAnalyticsDao>(relaxed = true),
            savedAnalyticsWriter = mockk<WriteSavedAnalyticsDao>(relaxed = true),
            settlements = settlements,
            receipts = receipts,
            wealthRepository = wealthStore ?: mockk<com.ivy.data.repository.WealthRepository>(relaxed = true).also {
                io.mockk.coEvery { it.read() } returns com.ivy.data.model.wealth.WealthBackup()
            },
            goalsReader = planning.goalsReader,
            goalAllocationsReader = planning.allocationsReader,
            categoryRulesReader = planning.rulesReader,
            goalsWriter = planning.goalsWriter,
            goalAllocationsWriter = planning.allocationsWriter,
            categoryRulesWriter = planning.rulesWriter,
        )
    }

    private suspend fun backupTestCase(backupVersion: String) {
        // given
        val originalBackupUseCase = newBackupDataUseCase()
        val backupJsonData = testResource("backups/$backupVersion.json")
            .readText(Charsets.UTF_16)

        // when
        val importedDataRes = originalBackupUseCase.importJson(backupJsonData, onProgress = {})

        // then
        importedDataRes.accountsImported shouldBeGreaterThan 0
        importedDataRes.transactionsImported shouldBeGreaterThan 0
        importedDataRes.categoriesImported shouldBeGreaterThan 0
        importedDataRes.failedRows.size shouldBe 0

        // Also - exporting and re-importing the data should work
        // given
        val exportedJson = originalBackupUseCase.generateJsonBackup()

        // when
        val freshBackupUseCase = newBackupDataUseCase()
        val reImportedDataRes = freshBackupUseCase.importJson(exportedJson, onProgress = {})
        // then
        reImportedDataRes shouldBe importedDataRes

        // Finally, exporting again should yield the same result
        freshBackupUseCase.generateJsonBackup() shouldBe exportedJson
    }

    @Test
    fun `backup compatibility with 450 (150)`() = runTest {
        backupTestCase("450-150")
    }

    @Test
    fun `planning data survives fresh restore including archived goals and inactive rules`() = runTest {
        val account = AccountEntity(name = "Savings", currency = "USD", color = 0)
        val category = CategoryEntity(name = "Groceries", color = 0)
        val goal = GoalEntity(name = "Emergency", kind = GoalKind.EMERGENCY_FUND, targetAmount = 25000.25, isActive = false, createdAt = fixtureTime)
        val allocation = GoalAllocationEntity(goal.id, account.id, 1000.75, createdAt = fixtureTime)
        val rule = CategoryRuleEntity("rule-1", category.id.toString(), "market", "DESCRIPTION", "CONTAINS", 5, false)
        val data = IvyWalletCompleteData(accounts = listOf(account), categories = listOf(category),
            goals = listOf(goal), goalAllocations = listOf(allocation), categoryRules = listOf(rule))
        val json = KotlinxSerializationModule.provideJson()
        val original = newBackupDataUseCase()
        original.importJson(json.encodeToString(data))
        val exported = original.generateJsonBackup()
        val restored = newBackupDataUseCase()
        restored.importJson(exported)
        val result = json.decodeFromString<IvyWalletCompleteData>(restored.generateJsonBackup())
        result.goals shouldBe data.goals
        result.goalAllocations shouldBe data.goalAllocations
        result.categoryRules shouldBe data.categoryRules
        restored.generateJsonBackup() shouldBe exported
    }

    @Test
    fun `existing account and category IDs are remapped inside planning references`() = runTest {
        val oldAccount = AccountEntity(name = "Savings", currency = "USD", color = 0)
        val oldCategory = CategoryEntity(name = "Groceries", color = 0)
        val currentAccount = oldAccount.copy(id = java.util.UUID.randomUUID())
        val currentCategory = oldCategory.copy(id = java.util.UUID.randomUUID())
        val accounts = FakeAccountDao().also { it.save(currentAccount) }
        val categories = FakeCategoryDao().also { it.save(currentCategory) }
        val goal = GoalEntity("House", GoalKind.PURCHASE, 100000.0, createdAt = fixtureTime)
        val planning = PlanningStore()
        val useCase = newBackupDataUseCase(accountDao = accounts, categoryDao = categories, planning = planning)
        val data = IvyWalletCompleteData(accounts = listOf(oldAccount), categories = listOf(oldCategory), goals = listOf(goal),
            goalAllocations = listOf(GoalAllocationEntity(goal.id, oldAccount.id, 250.0)),
            categoryRules = listOf(CategoryRuleEntity("r", oldCategory.id.toString(), "shop", "DESCRIPTION", "CONTAINS", 1, true)))
        useCase.importJson(KotlinxSerializationModule.provideJson().encodeToString(data))
        planning.allocations.values.single().accountId shouldBe currentAccount.id
        planning.rules.values.single().categoryId shouldBe currentCategory.id.toString()
    }

    @Test
    fun `restoring same name foreign account preserves both currencies and ledger references`() = runTest {
        val usd = AccountEntity("Cash", "USD", 0)
        val eur = AccountEntity("Cash", "EUR", 0)
        val accounts = FakeAccountDao().also { it.save(usd) }
        val oldTransaction = com.ivy.data.db.entity.TransactionEntity(usd.id, com.ivy.base.model.TransactionType.INCOME, 100.0)
        val newTransaction = oldTransaction.copy(accountId = eur.id, amount = 20.0, id = java.util.UUID.randomUUID())
        val transactions = FakeTransactionDao().also { it.save(oldTransaction) }
        val useCase = newBackupDataUseCase(accountDao = accounts, transactionDao = transactions)
        useCase.importJson(KotlinxSerializationModule.provideJson().encodeToString(IvyWalletCompleteData(accounts = listOf(eur), transactions = listOf(newTransaction))))
        accounts.findAll().associate { it.id to it.currency } shouldBe mapOf(usd.id to "USD", eur.id to "EUR")
        transactions.findAll().associate { it.id to it.accountId } shouldBe mapOf(oldTransaction.id to usd.id, newTransaction.id to eur.id)
    }

    @Test
    fun `same account ID currency conflict is rejected before transaction writes`() = runTest {
        val usd = AccountEntity("Cash", "USD", 0)
        val accounts = FakeAccountDao().also { it.save(usd) }
        val transactions = FakeTransactionDao()
        val useCase = newBackupDataUseCase(accountDao = accounts, transactionDao = transactions)
        val data = IvyWalletCompleteData(accounts = listOf(usd.copy(currency = "EUR")), transactions = listOf(
            com.ivy.data.db.entity.TransactionEntity(usd.id, com.ivy.base.model.TransactionType.INCOME, 100.0)))
        var rejected = false
        try { useCase.importJson(KotlinxSerializationModule.provideJson().encodeToString(data)) }
        catch (_: IllegalArgumentException) { rejected = true }
        rejected shouldBe true
        accounts.findAll().single().currency shouldBe "USD"
        transactions.findAll().size shouldBe 0
    }

    @Test
    fun `imported base currency cannot reinterpret existing implicit accounts`() = runTest {
        val usd = AccountEntity("Cash", null, 0)
        val eur = AccountEntity("Cash", null, 0)
        val accounts = FakeAccountDao().also { it.save(usd) }
        val settings = FakeSettingsDao().also { it.save(com.ivy.data.db.entity.SettingsEntity(com.ivy.base.legacy.Theme.LIGHT, "USD", 0.0, "")) }
        val useCase = newBackupDataUseCase(accountDao = accounts, settingsDao = settings)
        val data = IvyWalletCompleteData(accounts = listOf(eur), settings = listOf(
            com.ivy.data.db.entity.SettingsEntity(com.ivy.base.legacy.Theme.LIGHT, "EUR", 0.0, "")))
        useCase.importJson(KotlinxSerializationModule.provideJson().encodeToString(data))
        accounts.findAll().associate { it.id to it.currency } shouldBe mapOf(usd.id to "USD", eur.id to "EUR")
        settings.findFirst().currency shouldBe "EUR"
    }

    @Test
    fun `legacy backup without optional planning fields preserves existing planning data`() = runTest {
        val planning = PlanningStore()
        val goal = GoalEntity("Keep me", GoalKind.CUSTOM, 10.0, createdAt = fixtureTime)
        planning.goals[goal.id] = goal
        val useCase = newBackupDataUseCase(planning = planning)
        useCase.importJson(testResource("backups/450-150.json").readText(Charsets.UTF_16))
        planning.goals.values.toList() shouldBe listOf(goal)
    }

    @Test
    fun `goals-only backup is importable`() = runTest {
        val goal = GoalEntity("Goal", GoalKind.CUSTOM, 10.0, createdAt = fixtureTime)
        val planning = PlanningStore()
        val useCase = newBackupDataUseCase(planning = planning)
        useCase.importJson(KotlinxSerializationModule.provideJson().encodeToString(IvyWalletCompleteData(goals = listOf(goal))))
        planning.goals.values.toList() shouldBe listOf(goal)
    }

    @Test
    fun `negative reservation fails before any planning writes`() = runTest {
        val planning = PlanningStore()
        val goal = GoalEntity("Goal", GoalKind.CUSTOM, 10.0, createdAt = fixtureTime)
        val data = IvyWalletCompleteData(goals = listOf(goal), goalAllocations = listOf(
            GoalAllocationEntity(goal.id, java.util.UUID.randomUUID(), -5.0)))
        val failure = runCatching {
            newBackupDataUseCase(planning = planning).importJson(KotlinxSerializationModule.provideJson().encodeToString(data))
        }.exceptionOrNull()
        (failure is IllegalArgumentException) shouldBe true
        coVerify(exactly = 0) { planning.goalsWriter.saveMany(any()) }
        coVerify(exactly = 0) { planning.allocationsWriter.saveMany(any()) }
    }

    @Test
    fun `restore replaces imported goals reservations without affecting unrelated goals`() = runTest {
        val planning = PlanningStore()
        val goal = GoalEntity("Restored", GoalKind.CUSTOM, 10.0, createdAt = fixtureTime)
        val unrelated = GoalEntity("Unrelated", GoalKind.CUSTOM, 20.0, createdAt = fixtureTime)
        planning.goals[goal.id] = goal
        planning.goals[unrelated.id] = unrelated
        val stale = GoalAllocationEntity(goal.id, java.util.UUID.randomUUID(), 5.0)
        val keep = GoalAllocationEntity(unrelated.id, java.util.UUID.randomUUID(), 7.0)
        planning.allocations[stale.goalId to stale.accountId] = stale
        planning.allocations[keep.goalId to keep.accountId] = keep
        newBackupDataUseCase(planning = planning).importJson(KotlinxSerializationModule.provideJson()
            .encodeToString(IvyWalletCompleteData(goals = listOf(goal))))
        planning.allocations.values.toList() shouldBe listOf(keep)
    }

    @Test
    fun `historical references to deleted accounts and categories survive backup`() = runTest {
        val goal = GoalEntity("Archived", GoalKind.CUSTOM, 10.0, isActive = false, createdAt = fixtureTime)
        val allocation = GoalAllocationEntity(goal.id, java.util.UUID.randomUUID(), 5.0, createdAt = fixtureTime)
        val rule = CategoryRuleEntity("old", java.util.UUID.randomUUID().toString(), "shop", "DESCRIPTION", "CONTAINS", 0, false)
        val data = IvyWalletCompleteData(goals = listOf(goal), goalAllocations = listOf(allocation), categoryRules = listOf(rule))
        val json = KotlinxSerializationModule.provideJson()
        val source = newBackupDataUseCase()
        source.importJson(json.encodeToString(data))
        val destination = newBackupDataUseCase()
        destination.importJson(source.generateJsonBackup())
        val restored = json.decodeFromString<IvyWalletCompleteData>(destination.generateJsonBackup())
        restored.goalAllocations shouldBe listOf(allocation)
        restored.categoryRules shouldBe listOf(rule)
    }

    @Test
    fun `backup cannot export credentials or disable installation app lock`() = runTest {
        val prefs = mockk<SharedPrefs>(relaxed = true)
        val useCase = newBackupDataUseCase(sharedPrefs = prefs)
        val data = IvyWalletCompleteData(
            goals = listOf(GoalEntity("Goal", GoalKind.CUSTOM, 10.0, createdAt = fixtureTime)),
            sharedPrefs = hashMapOf(SharedPrefs.APP_LOCK_ENABLED to "false"),
        )
        val json = KotlinxSerializationModule.provideJson()
        useCase.importJson(json.encodeToString(data))
        verify(exactly = 0) { prefs.putBoolean(SharedPrefs.APP_LOCK_ENABLED, any()) }
        val exported = json.decodeFromString<IvyWalletCompleteData>(useCase.generateJsonBackup())
        exported.sharedPrefs.containsKey(SharedPrefs.APP_LOCK_ENABLED) shouldBe false
    }

    @Test
    fun `ZIP export streams receipt metadata and entries while the JSON export stays unchanged`() = runTest {
        val backup = ReceiptBackup()
        val stored = ClaimReceipt(backup.receiptId, "receipt.pdf")
        val receipts = mockk<ReceiptStore>(relaxed = true)
        coEvery { receipts.list(backup.claimId) } returns listOf(stored)
        coEvery { receipts.byteSize(backup.claimId, stored) } returns backup.bytes.size.toLong()
        coEvery { receipts.copy(backup.claimId, stored, any()) } answers {
            thirdArg<OutputStream>().write(backup.bytes)
        }
        val settlements = mockk<SettlementRepository>(relaxed = true)
        coEvery { settlements.read() } returns listOf(backup.settlement)
        val output = ByteArrayOutputStream()
        mockAndroidBuildProperties()
        try {
            val resolver = mockk<android.content.ContentResolver>(relaxed = true)
            every { resolver.openOutputStream(any(), any()) } returns output
            val context = mockk<android.content.Context>(relaxed = true)
            every { context.contentResolver } returns resolver
            val useCase = newBackupDataUseCase(context = context, settlements = settlements, receipts = receipts)

            useCase.exportToFile(mockk())

            coVerify(exactly = 1) { receipts.optimizeAll() }
            ZipInputStream(output.toByteArray().inputStream()).use { archive ->
                archive.nextEntry.name shouldBe "JvyWallet_Backup.json"
                val data = KotlinxSerializationModule.provideJson().decodeFromString<IvyWalletCompleteData>(
                    archive.readBytes().toString(Charsets.UTF_16)
                )
                data.jvyBackupVersion shouldBe JVY_BACKUP_VERSION
                data.reimbursementReceipts shouldBe listOf(backup.attachment)
                archive.nextEntry.name shouldBe walletBackupReceiptPath(backup.claimId, backup.receiptId, "receipt.pdf")
                archive.readBytes().toList() shouldBe backup.bytes.toList()
            }
            // The plain JSON export keeps the old contract: version 0 and no receipt metadata.
            val plain = KotlinxSerializationModule.provideJson().decodeFromString<IvyWalletCompleteData>(
                useCase.generateJsonBackup()
            )
            plain.jvyBackupVersion shouldBe 0
            plain.reimbursementReceipts shouldBe emptyList()
        } finally {
            unmockAndroidBuildProperties()
        }
    }

    @Test
    fun `plain JSON import refuses receipt metadata before writing`() = runTest {
        val data = IvyWalletCompleteData(
            accounts = listOf(AccountEntity("Cash", "USD", 0)),
            jvyBackupVersion = JVY_BACKUP_VERSION,
            reimbursementReceipts = listOf(BackupReceiptAttachment(
                UUID.randomUUID().toString(), UUID.randomUUID().toString(), "receipt.pdf", 3,
            )),
        )
        val accounts = FakeAccountDao()
        val failure = runCatching {
            newBackupDataUseCase(accountDao = accounts).importJson(
                KotlinxSerializationModule.provideJson().encodeToString(data)
            )
        }.exceptionOrNull()
        failure?.message shouldBe "Choose the wallet backup ZIP to restore receipt attachments."
        accounts.findAll().isEmpty() shouldBe true
    }

    @Test
    fun `old backup without receipt metadata still imports through the preview path`() = runTest {
        val account = AccountEntity("Cash", "USD", 0)
        val payload = KotlinxSerializationModule.provideJson().encodeToString(
            IvyWalletCompleteData(accounts = listOf(account))
        )
        val preview = WalletBackupPreview(
            payload = payload, format = WalletBackupFormat.JSON, transactions = 0, accounts = 1,
            categories = 0, currency = "USD", settlements = 0, plannedPayments = 0, budgets = 0,
            goals = 0, loans = 0, netWorthItems = 0, tags = 0, savedReports = 0,
        )
        val accounts = FakeAccountDao()
        val result = newBackupDataUseCase(accountDao = accounts).importBackupPreview(preview, onProgress = {})
        result.errorMessage shouldBe null
        accounts.findAll().single().id shouldBe account.id
        preview.stagingDirectory shouldBe null
    }

    @Test
    fun `ZIP preview stages receipt attachments and discard removes them`() = runTest {
        val backup = ReceiptBackup()
        withReceiptPreview(backup) { preview, cache ->
            preview.format shouldBe WalletBackupFormat.ZIP
            preview.reimbursementReceipts shouldBe 1
            preview.reimbursementReceiptBytes shouldBe backup.bytes.size.toLong()
            val staged = preview.receiptImports.single()
            staged.claimId shouldBe backup.claimId
            staged.receiptId shouldBe backup.receiptId
            staged.name shouldBe "receipt.pdf"
            staged.expectedBytes shouldBe backup.bytes.size.toLong()
            staged.source.readBytes().toList() shouldBe backup.bytes.toList()
            preview.stagingDirectory shouldBe staged.source.parentFile!!.parentFile
            // The extraction folder is gone; only the staging folder remains.
            cache.listFiles()!!.map { it.name }.single().startsWith("backup-receipts-") shouldBe true
            preview.discard()
            preview.stagingDirectory!!.exists() shouldBe false
            cache.listFiles()!!.isEmpty() shouldBe true
        }
    }

    @Test
    fun `preview import validates and restores receipts after the database import`() = runTest {
        val backup = ReceiptBackup()
        withReceiptPreview(backup) { preview, _ ->
            val receipts = mockk<ReceiptStore>(relaxed = true)
            coEvery { receipts.validateImport(any()) } returns Unit
            coEvery { receipts.`import`(any()) } returns listOf(ClaimReceipt(backup.receiptId, "receipt.pdf"))
            val accounts = FakeAccountDao()
            val result = newBackupDataUseCase(accountDao = accounts, receipts = receipts)
                .importBackupPreview(preview, onProgress = {})

            result.errorMessage shouldBe null
            accounts.findAll().single().id shouldBe backup.account.id
            coVerifyOrder {
                receipts.validateImport(any())
                receipts.`import`(any())
            }
            coVerify {
                receipts.`import`(match { imports ->
                    imports.single().let {
                        it.claimId == backup.claimId && it.receiptId == backup.receiptId &&
                            it.name == "receipt.pdf" && it.expectedBytes == backup.bytes.size.toLong()
                    }
                })
            }
            preview.stagingDirectory!!.exists() shouldBe false
        }
    }

    @Test
    fun `preview import receipt preflight failure writes nothing and cleans staging`() = runTest {
        val backup = ReceiptBackup()
        withReceiptPreview(backup) { preview, _ ->
            val receipts = mockk<ReceiptStore>(relaxed = true)
            coEvery { receipts.validateImport(any()) } throws IllegalArgumentException("The receipt is invalid.")
            val accounts = FakeAccountDao()
            val result = newBackupDataUseCase(accountDao = accounts, receipts = receipts)
                .importBackupPreview(preview, onProgress = {})

            result.errorMessage shouldBe "The receipt is invalid."
            accounts.findAll().isEmpty() shouldBe true
            coVerify(exactly = 0) { receipts.`import`(any()) }
            preview.stagingDirectory!!.exists() shouldBe false
        }
    }

    private class ReceiptBackup {
        val claimId: String = UUID.randomUUID().toString()
        val receiptId: String = UUID.randomUUID().toString()
        val bytes = byteArrayOf(1, 2, 3)
        val account = AccountEntity("Cash", "USD", 0)
        val settlement = Settlement(
            id = claimId, kind = SettlementKind.REIMBURSEMENT, title = "Claim", currency = "USD",
            total = 100L, payer = null, balances = listOf(SettlementBalance("Employer", null, 100L)), createdAt = 1L,
        )
        val attachment = BackupReceiptAttachment(claimId, receiptId, "receipt.pdf", bytes.size.toLong())
        val payload: String = KotlinxSerializationModule.provideJson().encodeToString(
            IvyWalletCompleteData(
                accounts = listOf(account),
                settlements = listOf(settlement),
                jvyBackupVersion = JVY_BACKUP_VERSION,
                reimbursementReceipts = listOf(attachment),
            )
        )
        val zip: ByteArray = ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { archive ->
                archive.putNextEntry(ZipEntry("JvyWallet_Backup.json"))
                archive.write(payload.toByteArray(Charsets.UTF_16))
                archive.closeEntry()
                archive.putNextEntry(ZipEntry(walletBackupReceiptPath(claimId, receiptId, "receipt.pdf")))
                archive.write(bytes)
                archive.closeEntry()
            }
        }.toByteArray()
    }

    private suspend fun withReceiptPreview(
        backup: ReceiptBackup,
        block: suspend (WalletBackupPreview, File) -> Unit,
    ) {
        val cache = Files.createTempDirectory("backup-test-").toFile()
        val uri = mockk<Uri>()
        mockAndroidBuildProperties()
        mockkStatic(Uri::class)
        try {
            val resolver = mockk<android.content.ContentResolver>(relaxed = true)
            every { resolver.openInputStream(uri) } returns backup.zip.inputStream()
            val context = mockk<android.content.Context>(relaxed = true)
            every { context.contentResolver } returns resolver
            every { context.cacheDir } returns cache
            val fileSystem = mockk<FileSystem>()
            every { Uri.fromFile(any()) } returns mockk()
            every { fileSystem.readAutoBounded(any(), any()) } returns Either.Right(backup.payload)
            val preview = newBackupDataUseCase(context = context, fileSystem = fileSystem)
                .prepareWalletBackup(uri)
            block(preview, cache)
        } finally {
            unmockkStatic(Uri::class)
            unmockAndroidBuildProperties()
            cache.deleteRecursively()
        }
    }

    /** MockK instantiates framework classes, whose static init reads native build properties on the JVM. */
    private fun mockAndroidBuildProperties() {
        mockkStatic(android.os.SystemProperties::class)
        every { android.os.SystemProperties.get(any<String>(), any<String>()) } returns "35"
        every { android.os.SystemProperties.get(any<String>()) } returns "35"
        every { android.os.SystemProperties.getInt(any<String>(), any<Int>()) } returns 35
        every { android.os.SystemProperties.getLong(any<String>(), any<Long>()) } returns 0L
        every { android.os.SystemProperties.getBoolean(any<String>(), any<Boolean>()) } returns false
    }

    private fun unmockAndroidBuildProperties() {
        unmockkStatic(android.os.SystemProperties::class)
    }
}
