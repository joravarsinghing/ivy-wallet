package com.ivy.search

import com.ivy.base.legacy.TransactionHistoryItem
import com.ivy.data.model.Category
import com.ivy.legacy.datamodel.Account
import kotlinx.collections.immutable.ImmutableList

data class SearchState(
    val searchQuery: String,
    val transactions: ImmutableList<TransactionHistoryItem>,
    val baseCurrency: String,
    val accounts: ImmutableList<Account>,
    val categories: ImmutableList<Category>,
    val shouldShowAccountSpecificColorInTransactions: Boolean,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val resultsMatchQuery: Boolean = true,
    val filters: TransactionFilters = TransactionFilters(),
    val tags: List<com.ivy.data.model.Tag> = emptyList(),
)
