package com.ivy.wallet.domain.deprecated.logic

import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.entity.TransactionEntity
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

const val SUGGESTIONS_LIMIT = 3

@Deprecated("Use FP style, look into `domain.fp` package")
class SmartTitleSuggestionsLogic @Inject constructor(
    private val transactionDao: TransactionDao,
) {
    suspend fun suggest(title: String?, categoryId: UUID?, accountId: UUID?): Set<String> {
        val query = title?.trim()?.takeIf(String::isNotEmpty) ?: return emptySet()
        val now = Instant.now()
        val suggestions = linkedMapOf<String, String>()
        fun addRecent(rows: List<TransactionEntity>) {
            rows.asSequence()
                .filter { it.dateTime?.isAfter(now) == false && it.dueDate == null }
                .sortedByDescending { it.dateTime }
                .mapNotNull { it.title?.trim() }
                .filter { it.isNotEmpty() && !it.equals(query, ignoreCase = true) }
                .takeWhile { suggestions.size < SUGGESTIONS_LIMIT }
                .forEach { suggestions.putIfAbsent(it.lowercase(), it) }
        }

        addRecent(transactionDao.findAllByTitleMatchingPattern("%$query%")
            .filter { it.title?.contains(query, ignoreCase = true) == true })
        if (suggestions.size < SUGGESTIONS_LIMIT && categoryId != null) {
            addRecent(transactionDao.findAllByCategory(categoryId))
        }
        if (suggestions.size < SUGGESTIONS_LIMIT && accountId != null) {
            addRecent(transactionDao.findAllByAccount(accountId))
        }
        return suggestions.values.toSet()
    }
}
