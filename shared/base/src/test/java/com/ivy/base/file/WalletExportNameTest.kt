package com.ivy.base.file

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class WalletExportNameTest {
    @Test fun exportsUseDescriptiveNamesAndFilesystemSafeLocalTimestamps() {
        val time = LocalDateTime.of(2026, 11, 30, 9, 8, 7)
        assertEquals("JvyWallet_Backup_2026-11-30_09-08-07.zip", WalletExportName.BACKUP.forTime(time))
        assertEquals("JvyWallet_Transactions_2026-11-30_09-08-07.csv", WalletExportName.TRANSACTIONS.forTime(time))
        assertEquals("JvyWallet_Report_2026-11-30_09-08-07.csv", WalletExportName.REPORT.forTime(time))
    }
}
