package com.ivy.data.backup

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val WALLET_BACKUP_JSON_ENTRY = "JvyWallet_Backup.json"

internal suspend fun writeWalletBackupArchive(
    output: OutputStream,
    json: String,
    attachments: List<BackupReceiptAttachment> = emptyList(),
    copyReceipt: suspend (BackupReceiptAttachment, OutputStream) -> Unit = { _, _ -> },
) {
    validateWalletBackupAttachments(attachments)
    ZipOutputStream(output.buffered()).use { archive ->
        archive.putNextEntry(ZipEntry(WALLET_BACKUP_JSON_ENTRY))
        archive.write(json.toByteArray(Charsets.UTF_16))
        archive.closeEntry()
        attachments.forEach { attachment ->
            val path = walletBackupReceiptPath(attachment.claimId, attachment.receiptId, attachment.name)
            archive.putNextEntry(ZipEntry(path))
            try {
                copyReceipt(attachment, archive)
            } finally {
                archive.closeEntry()
            }
        }
    }
}
