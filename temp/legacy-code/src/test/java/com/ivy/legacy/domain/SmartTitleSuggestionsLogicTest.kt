package com.ivy.legacy.domain

import com.ivy.base.model.TransactionType
import com.ivy.data.db.dao.fake.FakeTransactionDao
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.wallet.domain.deprecated.logic.SmartTitleSuggestionsLogic
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.util.UUID

class SmartTitleSuggestionsLogicTest {
    @Test
    fun suggestionsUseThreeRecentUniqueTitlesAndSkipBlankQueries() = runBlocking {
        val dao = FakeTransactionDao()
        val accountId = UUID.randomUUID()
        val date = Instant.parse("2025-12-01T00:00:00Z")
        listOf("Coffee", "Lunch", "Dinner", "coffee", "Transit").forEachIndexed { index, title ->
            dao.save(TransactionEntity(accountId = accountId, type = TransactionType.EXPENSE,
                amount = 10.0, title = title, dateTime = date.plusSeconds(index.toLong())))
        }
        dao.save(TransactionEntity(accountId = accountId, type = TransactionType.EXPENSE,
            amount = 10.0, title = "Future bill", dueDate = date.plusSeconds(20), dateTime = null))

        dao.save(TransactionEntity(accountId = accountId, type = TransactionType.EXPENSE,
            amount = 10.0, title = "Future transaction", dateTime = Instant.now().plusSeconds(3600)))

        val logic = SmartTitleSuggestionsLogic(dao)
        assertEquals(emptySet<String>(), logic.suggest(" ", null, accountId))
        assertEquals(listOf("Transit", "coffee", "Dinner"), logic.suggest("food", null, accountId).toList())
    }
}
