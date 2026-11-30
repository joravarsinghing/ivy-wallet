package com.ivy.data.backup

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal fun writeWalletBackupArchive(output: OutputStream, json: String) {
    ZipOutputStream(output.buffered()).use { archive ->
        archive.putNextEntry(ZipEntry("JvyWallet_Backup.json"))
        archive.write(json.toByteArray(Charsets.UTF_16))
        archive.closeEntry()
    }
}
