package com.ivy.networth

import com.ivy.base.file.WalletExportName
import java.time.LocalDate

/** A single immutable export intent, kept in memory only while Android chooses a destination. */
internal data class WealthCsvExport(val fileName: String, val content: String) {
    companion object {
        fun create(date: LocalDate, history: Boolean, content: String): WealthCsvExport {
            require(content.isNotBlank())
            val kind = if (history) WalletExportName.NET_WORTH_HISTORY else WalletExportName.NET_WORTH
            return WealthCsvExport(kind.forDate(date), content)
        }
    }
}
