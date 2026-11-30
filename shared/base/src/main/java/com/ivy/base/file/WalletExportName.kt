package com.ivy.base.file

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class WalletExportName(private val label: String, private val extension: String) {
    BACKUP("Backup", "zip"),
    TRANSACTIONS("Transactions", "csv"),
    REPORT("Report", "csv"),
    NET_WORTH("NetWorth", "csv"),
    NET_WORTH_HISTORY("NetWorthHistory", "csv");

    fun forTime(time: LocalDateTime): String = formatted(timestamp.format(time))

    /** Snapshot exports use their reporting date. */
    fun forDate(date: LocalDate): String = formatted(DateTimeFormatter.ISO_LOCAL_DATE.format(date))

    private fun formatted(stamp: String) = "JvyWallet_${label}_$stamp.$extension"

    companion object {
        private val timestamp = DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm-ss", Locale.ROOT)
    }
}
