package com.ivy.data.backup

import com.ivy.data.settlements.canonicalUuid
import com.ivy.data.settlements.validReceiptName

/** Version of the Jvy backup contract written by this build. Older backups default to 0. */
internal const val JVY_BACKUP_VERSION = 1

/** Maximum combined size of all receipt attachments in one backup. */
internal const val MAX_BACKUP_ATTACHMENT_BYTES = 32L * 1024 * 1024

/** Maximum size of a single receipt attachment, matching [com.ivy.data.settlements.ReceiptStore]. */
internal const val MAX_BACKUP_ATTACHMENT_BYTES_PER_RECEIPT = 15L * 1024 * 1024

/** Maximum number of receipt attachments a single claim may have in a backup. */
internal const val MAX_BACKUP_ATTACHMENTS_PER_CLAIM = 20

/** Thrown before opening the export destination when optimized attachments exceed the backup budget. */
class WalletBackupAttachmentsTooLargeException :
    IllegalArgumentException("The receipt attachments exceed 32 MB.")

private const val RECEIPTS_DIRECTORY = "reimbursement-receipts"

/**
 * Deterministic archive path of a receipt attachment:
 * `reimbursement-receipts/<claimId>/<receiptId>.<lowercase extension>`.
 */
internal fun walletBackupReceiptPath(claimId: String, receiptId: String, name: String): String {
    require(canonicalUuid(claimId)) { "Invalid claim ID." }
    require(canonicalUuid(receiptId)) { "Invalid receipt ID." }
    require(validReceiptName(name)) { "Invalid receipt name: $name" }
    val extension = name.substringAfterLast('.').lowercase()
    return "$RECEIPTS_DIRECTORY/$claimId/$receiptId.$extension"
}

/**
 * Validates receipt attachment metadata without a full backup: unique claim/receipt pairs,
 * canonical UUIDs, safe names, per-receipt and combined size limits, and per-claim counts.
 */
internal fun validateWalletBackupAttachments(attachments: List<BackupReceiptAttachment>) {
    require(attachments.map { it.claimId to it.receiptId }.toSet().size == attachments.size) {
        "The same receipt appears twice in the backup."
    }
    attachments.forEach { attachment ->
        walletBackupReceiptPath(attachment.claimId, attachment.receiptId, attachment.name)
        require(attachment.byteCount in 1..MAX_BACKUP_ATTACHMENT_BYTES_PER_RECEIPT) {
            "Each receipt attachment must be 15 MB or smaller."
        }
    }
    require(attachments.map { walletBackupReceiptPath(it.claimId, it.receiptId, it.name) }.toSet().size == attachments.size) {
        "The same receipt file appears twice in the backup."
    }
    require(attachments.groupingBy { it.claimId }.eachCount().values.all { it <= MAX_BACKUP_ATTACHMENTS_PER_CLAIM }) {
        "A claim can hold up to $MAX_BACKUP_ATTACHMENTS_PER_CLAIM receipt attachments."
    }
    if (attachments.sumOf { it.byteCount } > MAX_BACKUP_ATTACHMENT_BYTES) {
        throw WalletBackupAttachmentsTooLargeException()
    }
}

/**
 * Validates the receipt metadata of a full backup and returns it.
 *
 * Empty metadata stays compatible with older backups: any version from 0 to [JVY_BACKUP_VERSION]
 * is accepted. Metadata requires version 1 or newer and every referenced claim to exist.
 */
internal fun validateWalletBackupReceiptMetadata(data: IvyWalletCompleteData): List<BackupReceiptAttachment> {
    require(data.jvyBackupVersion in 0..JVY_BACKUP_VERSION) {
        "Unsupported backup version: ${data.jvyBackupVersion}."
    }
    val attachments = data.reimbursementReceipts
    if (attachments.isEmpty()) return attachments
    require(data.jvyBackupVersion >= 1) { "Receipt attachments require backup version 1 or newer." }
    validateWalletBackupAttachments(attachments)
    val claimIds = data.settlements.mapTo(HashSet()) { it.id }
    attachments.forEach { attachment ->
        require(attachment.claimId in claimIds) { "Receipt references a missing claim: ${attachment.claimId}" }
    }
    return attachments
}
