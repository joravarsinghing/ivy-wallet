package com.ivy.data.backup

import com.ivy.base.di.KotlinxSerializationModule
import com.ivy.data.settlements.Settlement
import com.ivy.data.settlements.SettlementKind
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletBackupArchiveTest {
    private val claimId = UUID.randomUUID().toString()
    private val otherClaimId = UUID.randomUUID().toString()
    private val receiptId = UUID.randomUUID().toString()

    @Test fun archiveContainsOnePredictablyNamedJsonDocumentInTheExistingEncoding() = runTest {
        val payload = """{"settings":[],"transactions":[],"note":"مرحبا"}"""
        val output = ByteArrayOutputStream()
        writeWalletBackupArchive(output, payload)
        ZipInputStream(output.toByteArray().inputStream()).use { archive ->
            assertEquals("JvyWallet_Backup.json", archive.nextEntry.name)
            assertEquals(payload, archive.readBytes().toString(Charsets.UTF_16))
            assertNull(archive.nextEntry)
        }
    }

    @Test fun archiveWithAttachmentsContainsJsonThenDeterministicReceiptEntries() = runTest {
        val payload = """{"jvyBackupVersion":1}"""
        val attachments = listOf(
            BackupReceiptAttachment(claimId, receiptId, "first receipt.pdf", byteCount = 3),
            BackupReceiptAttachment(otherClaimId, UUID.randomUUID().toString(), "second.png", byteCount = 2),
        )
        val contents = mapOf(
            attachments[0] to byteArrayOf(1, 2, 3),
            attachments[1] to byteArrayOf(4, 5),
        )
        val output = ByteArrayOutputStream()
        writeWalletBackupArchive(output, payload, attachments) { attachment, stream ->
            stream.write(contents.getValue(attachment))
        }
        ZipInputStream(output.toByteArray().inputStream()).use { archive ->
            assertEquals("JvyWallet_Backup.json", archive.nextEntry.name)
            assertEquals(payload, archive.readBytes().toString(Charsets.UTF_16))
            attachments.forEach { attachment ->
                assertEquals(
                    walletBackupReceiptPath(attachment.claimId, attachment.receiptId, attachment.name),
                    archive.nextEntry.name,
                )
                assertArrayEquals(contents.getValue(attachment), archive.readBytes())
            }
            assertNull(archive.nextEntry)
        }
    }

    @Test fun archiveRejectsDuplicateReceiptEntriesBeforeWriting() = runTest {
        val attachment = attachment()
        val output = ByteArrayOutputStream()
        val failure = runCatching {
            writeWalletBackupArchive(output, "{}", listOf(attachment, attachment))
        }
        assertTrue(failure.exceptionOrNull() is IllegalArgumentException)
        assertEquals(0, output.size())
    }

    @Test fun archiveClosesTheOutputWhenCopyingAReceiptFails() = runTest {
        var closed = false
        val output = object : ByteArrayOutputStream() {
            override fun close() {
                closed = true
                super.close()
            }
        }
        val failure = runCatching {
            writeWalletBackupArchive(output, "{}", listOf(attachment())) { _, _ ->
                throw IllegalStateException("copy failed")
            }
        }
        assertTrue(failure.exceptionOrNull() is IllegalStateException)
        assertTrue(closed)
    }

    @Test fun oldBackupJsonDefaultsToVersionZeroAndNoReceipts() {
        val json = KotlinxSerializationModule.provideJson()
        val data = json.decodeFromString<IvyWalletCompleteData>("""{"accounts":[],"settings":[]}""")
        assertEquals(0, data.jvyBackupVersion)
        assertTrue(data.reimbursementReceipts.isEmpty())
        assertTrue(validateWalletBackupReceiptMetadata(data).isEmpty())
    }

    @Test fun emptyReceiptMetadataAcceptsEveryKnownVersion() {
        for (version in 0..JVY_BACKUP_VERSION) {
            assertTrue(
                validateWalletBackupReceiptMetadata(IvyWalletCompleteData(jvyBackupVersion = version))
                    .isEmpty(),
            )
        }
    }

    @Test fun unsupportedBackupVersionsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            validateWalletBackupReceiptMetadata(IvyWalletCompleteData(jvyBackupVersion = -1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            validateWalletBackupReceiptMetadata(IvyWalletCompleteData(jvyBackupVersion = JVY_BACKUP_VERSION + 1))
        }
    }

    @Test fun receiptMetadataRequiresAVersionThatSupportsReceipts() {
        val attachment = attachment()
        assertThrows(IllegalArgumentException::class.java) {
            validateWalletBackupReceiptMetadata(backup(listOf(attachment), version = 0))
        }
    }

    @Test fun receiptMetadataRejectsAnOrphanClaim() {
        val attachment = attachment()
        val data = IvyWalletCompleteData(
            jvyBackupVersion = JVY_BACKUP_VERSION,
            reimbursementReceipts = listOf(attachment),
        )
        assertThrows(IllegalArgumentException::class.java) {
            validateWalletBackupReceiptMetadata(data)
        }
    }

    @Test fun receiptMetadataRejectsDuplicateReceipts() {
        val first = attachment(name = "receipt.pdf")
        val second = attachment(name = "receipt.png")
        assertThrows(IllegalArgumentException::class.java) {
            validateWalletBackupReceiptMetadata(backup(listOf(first, second)))
        }
    }

    @Test fun receiptMetadataRejectsInvalidUuidsAndNames() {
        val invalid = listOf(
            attachment(claimId = "not-a-uuid"),
            attachment(receiptId = receiptId.uppercase()),
            attachment(name = "receipt"),
            attachment(name = "receipt.PDF"),
            attachment(name = "../receipt.pdf"),
            attachment(name = "receipt\n.pdf"),
        )
        invalid.forEach { attachment ->
            assertThrows(attachment.toString(), IllegalArgumentException::class.java) {
                validateWalletBackupReceiptMetadata(
                    backup(listOf(attachment), claims = listOf(claimId)),
                )
            }
        }
    }

    @Test fun receiptMetadataRejectsInvalidSizes() {
        val tooSmall = attachment(byteCount = 0)
        val tooLarge = attachment(byteCount = MAX_BACKUP_ATTACHMENT_BYTES_PER_RECEIPT + 1)
        listOf(tooSmall, tooLarge).forEach { attachment ->
            assertThrows(attachment.toString(), IllegalArgumentException::class.java) {
                validateWalletBackupReceiptMetadata(backup(listOf(attachment)))
            }
        }
    }

    @Test fun receiptMetadataRejectsTooManyReceiptsForOneClaim() {
        val attachments = List(MAX_BACKUP_ATTACHMENTS_PER_CLAIM + 1) {
            attachment(receiptId = UUID.randomUUID().toString(), byteCount = 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            validateWalletBackupReceiptMetadata(backup(attachments))
        }
    }

    @Test fun receiptMetadataRejectsTooManyTotalBytes() {
        val attachments = List(3) {
            val id = UUID.randomUUID().toString()
            attachment(
                claimId = id,
                receiptId = UUID.randomUUID().toString(),
                name = "receipt$it.pdf",
                byteCount = 11L * 1024 * 1024,
            )
        }
        assertTrue(attachments.sumOf { it.byteCount } > MAX_BACKUP_ATTACHMENT_BYTES)
        assertThrows(IllegalArgumentException::class.java) {
            validateWalletBackupReceiptMetadata(backup(attachments))
        }
    }

    @Test fun validReceiptMetadataSurvivesSerializationWithDeterministicPaths() {
        val attachments = listOf(
            attachment(name = "receipt.pdf", byteCount = 100),
            attachment(
                claimId = otherClaimId,
                receiptId = UUID.randomUUID().toString(),
                name = "photo.png",
                byteCount = 200,
            ),
        )
        val data = backup(attachments)
        assertEquals(attachments, validateWalletBackupReceiptMetadata(data))
        assertEquals(
            "reimbursement-receipts/$claimId/$receiptId.pdf",
            walletBackupReceiptPath(claimId, receiptId, "receipt.pdf"),
        )
        val json = KotlinxSerializationModule.provideJson()
        val decoded = json.decodeFromString<IvyWalletCompleteData>(
            json.encodeToString(IvyWalletCompleteData.serializer(), data),
        )
        assertEquals(JVY_BACKUP_VERSION, decoded.jvyBackupVersion)
        assertEquals(attachments, decoded.reimbursementReceipts)
    }

    private fun attachment(
        claimId: String = this.claimId,
        receiptId: String = this.receiptId,
        name: String = "receipt.pdf",
        byteCount: Long = 1024,
    ) = BackupReceiptAttachment(claimId, receiptId, name, byteCount)

    private fun backup(
        receipts: List<BackupReceiptAttachment>,
        version: Int = JVY_BACKUP_VERSION,
        claims: List<String> = receipts.map { it.claimId }.distinct(),
    ) = IvyWalletCompleteData(
        settlements = claims.map(::settlement),
        jvyBackupVersion = version,
        reimbursementReceipts = receipts,
    )

    private fun settlement(id: String) = Settlement(
        id = id,
        kind = SettlementKind.REIMBURSEMENT,
        title = "Claim",
        currency = "USD",
        total = 100,
        payer = null,
        balances = emptyList(),
        createdAt = 0,
    )
}
