package com.ivy.settings

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedWalletBackupTest {
    @Test fun `successful backup status survives restart with or without provider filename`() {
        val savedAt = Instant.parse("2026-12-14T12:00:00Z")
        listOf("My saved wallet.zip", null).forEach { name ->
            val status = SavedWalletBackup(savedAt, name)
            assertEquals(status, SavedWalletBackup.decode(status.encode()))
        }
    }

    @Test fun `invalid or missing metadata cannot be shown as a successful backup`() {
        listOf(null, "", "bad-date\nMy saved wallet.zip").forEach { value ->
            assertNull(SavedWalletBackup.decode(value))
        }
    }
}
