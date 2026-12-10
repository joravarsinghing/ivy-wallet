package com.ivy.wallet.domain.deprecated.logic

import com.ivy.base.model.TransactionType
import com.ivy.base.time.TimeProvider
import com.ivy.data.db.dao.fake.FakePlannedPaymentDao
import com.ivy.data.db.dao.fake.FakeTransactionDao
import com.ivy.data.db.dao.write.WriteTransactionDao
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.model.IntervalType
import com.ivy.data.repository.AtomicWriteRepository
import com.ivy.legacy.datamodel.temp.toLegacyDomain
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.util.UUID

class PaymentReversalTest {
    private val transactions = FakeTransactionDao()
    private val rules = FakePlannedPaymentDao()
    private val now = Instant.parse("2026-11-29T12:00:00Z")
    private val clock = mockk<TimeProvider> { every { utcNow() } returns now }
    private val atomic = mockk<AtomicWriteRepository> {
        coEvery { run<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
    }
    private val settlements = mockk<com.ivy.data.settlements.SettlementRepository> {
        coEvery { read() } returns emptyList()
    }
    private fun logic(writer: WriteTransactionDao = transactions) = PlannedPaymentsLogic(
        rules, transactions, mockk(), mockk(), mockk(), mockk(), rules, writer, clock, atomic, settlements,
    )

    private val occurrence = TransactionEntity(
        accountId = UUID.randomUUID(), type = TransactionType.INCOME, amount = 723.0,
        title = "Workshop", description = "Keep the original notes", categoryId = UUID.randomUUID(),
        dueDate = now.minusSeconds(86_400), attachmentUrl = "fixture", recurringRuleId = UUID.randomUUID(),
    )

    @Test fun acceptedOneTimeIncomeMovedIntoFutureReturnsToOriginalDueDate() = runTest {
        val logic = logic()
        logic.ensureSchedule(occurrence.toLegacyDomain())
        transactions.save(occurrence)
        logic.payOrGetLegacy(occurrence.toLegacyDomain()) {}
        val posted = requireNotNull(transactions.findById(occurrence.id))
        assertEquals(now, posted.dateTime)
        assertEquals(occurrence.dueDate, posted.paidForDateTime)
        assertTrue(rules.findAll().isEmpty())
        transactions.save(posted.copy(dateTime = now.plusSeconds(86_400)))

        assertNotNull(logic.returnToUpcoming(occurrence.id))
        assertNull(logic.returnToUpcoming(occurrence.id))
        val restored = transactions.findAll().single()
        assertEquals(occurrence, restored)
        assertEquals(occurrence.dueDate, rules.findAll().single().startDate)
        assertEquals(occurrence.recurringRuleId, rules.findAll().single().id)
        assertEquals(mapOf(occurrence.recurringRuleId to occurrence.id), logic.oneTimeOccurrenceIds())
        assertTrue(transactions.findAll().none { it.dateTime != null })
    }

    @Test fun acceptingAndRestoringRecurringPaymentLeavesOtherOccurrencesAndRuleIntact() = runTest {
        val logic = logic()
        logic.ensureSchedule(occurrence.toLegacyDomain())
        val recurring = rules.findAll().single().copy(oneTime = false, intervalType = IntervalType.MONTH, intervalN = 1)
        rules.deleteAll()
        rules.save(recurring)
        val next = occurrence.copy(id = UUID.randomUUID(), dueDate = now.plusSeconds(86_400))
        transactions.save(occurrence)
        transactions.save(next)
        logic.payOrGetLegacy(listOf(occurrence.toLegacyDomain(), occurrence.toLegacyDomain())) {
            assertEquals(1, it.size)
        }
        logic.returnToUpcoming(occurrence.id)
        assertEquals(listOf(recurring), rules.findAll())
        assertEquals(setOf(occurrence, next), transactions.findAll().toSet())
    }

    @Test fun futureTransferReturnsToUpcomingWithBothAccountsAndNoCashflowRule() = runTest {
        val transfer = occurrence.copy(type = TransactionType.TRANSFER, dueDate = null,
            dateTime = now.plusSeconds(3600), recurringRuleId = null, toAccountId = UUID.randomUUID(), toAmount = 185.25)
        transactions.save(transfer)
        logic().returnToUpcoming(transfer.id)
        val scheduled = transactions.findScheduledByType(TransactionType.TRANSFER).single()
        assertEquals(transfer.copy(dateTime = null, dueDate = transfer.dateTime), scheduled)
        assertTrue(rules.findAll().isEmpty())
    }

    @Test fun changingOneTimeIncomeToTransferRemovesTheOldCashflowRule() = runTest {
        val logic = logic()
        logic.ensureSchedule(occurrence.toLegacyDomain())
        val transfer = occurrence.copy(type = TransactionType.TRANSFER, toAccountId = UUID.randomUUID())
        val updated = logic.ensureSchedule(transfer.toLegacyDomain())
        assertEquals(occurrence.id, updated.id)
        assertEquals(occurrence.dueDate, updated.dueDate)
        assertEquals(transfer.toAccountId, updated.toAccountId)
        assertNull(updated.recurringRuleId)
        assertTrue(rules.findAll().isEmpty())
    }

    @Test fun undoOnlyReversesTheMatchingPostingAndCanBeUsedOnce() = runTest {
        val logic = logic()
        logic.ensureSchedule(occurrence.toLegacyDomain())
        transactions.save(occurrence)
        logic.payOrGetLegacy(occurrence.toLegacyDomain()) {}
        assertFalse(logic.undoPostedPayment(PostedPaymentUndo(occurrence.id, now.minusSeconds(1))))
        assertEquals(now, transactions.findById(occurrence.id)?.dateTime)
        val undo = PostedPaymentUndo(occurrence.id, now)
        assertTrue(logic.undoPostedPayment(undo))
        assertFalse(logic.undoPostedPayment(undo))
        assertEquals(occurrence, transactions.findAll().single())
    }

    @Test fun undoLeavesPaymentsLinkedToASettlementPosted() = runTest {
        val logic = logic()
        transactions.save(occurrence)
        logic.payOrGetLegacy(occurrence.toLegacyDomain()) {}
        val linked = mockk<com.ivy.data.settlements.Settlement> {
            every { transactionLinks } returns listOf(occurrence.id.toString())
        }
        coEvery { settlements.read() } returns listOf(linked)
        assertFalse(logic.undoPostedPayment(PostedPaymentUndo(occurrence.id, now)))
        assertEquals(now, transactions.findById(occurrence.id)?.dateTime)
    }

    @Test fun normalPostedIncomeCannotBeReversedIntoASchedule() = runTest {
        val historical = occurrence.copy(dueDate = null, dateTime = now.minusSeconds(3600), recurringRuleId = null)
        transactions.save(historical)
        assertNull(logic().returnToUpcoming(historical.id))
        assertEquals(historical, transactions.findAll().single())
    }
}
