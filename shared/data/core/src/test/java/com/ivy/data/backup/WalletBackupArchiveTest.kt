package com.ivy.data.backup

import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WalletBackupArchiveTest {
    @Test fun archiveContainsOnePredictablyNamedJsonDocumentInTheExistingEncoding() {
        val payload = """{"settings":[],"transactions":[],"note":"مرحبا"}"""
        val output = ByteArrayOutputStream()
        writeWalletBackupArchive(output, payload)
        ZipInputStream(output.toByteArray().inputStream()).use { archive ->
            assertEquals("JvyWallet_Backup.json", archive.nextEntry.name)
            assertEquals(payload, archive.readBytes().toString(Charsets.UTF_16))
            assertNull(archive.nextEntry)
        }
    }
}
