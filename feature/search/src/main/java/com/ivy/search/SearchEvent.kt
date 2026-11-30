package com.ivy.search

sealed interface SearchEvent {
    data class Filter(val filters: TransactionFilters) : SearchEvent
    data class Search(val query: String, val typing: Boolean = false) : SearchEvent
}
