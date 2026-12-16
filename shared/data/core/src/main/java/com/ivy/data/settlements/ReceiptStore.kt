package com.ivy.data.settlements

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.DataInputStream
import java.io.File
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ClaimReceipt(val id: String, val name: String) {
    val filenameStem: String get() = name.substringBeforeLast('.')
    val extension: String get() = name.substringAfterLast('.')
    val proofId: String get() = "P-$id"
    val exportName: String get() = "$proofId-$name"
}

@Singleton
class ReceiptStore @Inject constructor(@ApplicationContext context: Context) {
    private val root = File(context.noBackupFilesDir, "reimbursement-receipts")
    private val resolver = context.contentResolver
    private val lock = Mutex()

    suspend fun add(claimId: String, uris: List<Uri>): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            val directory = directory(claimId)
            val selected = uris.distinct()
            require(selected.size + files(claimId).size <= MAX_RECEIPTS) { "A claim can hold up to $MAX_RECEIPTS attachments." }
            check(directory.isDirectory || directory.mkdirs())
            val added = mutableListOf<File>()
            try {
                selected.forEach { uri ->
                    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
                    val temporary = File.createTempFile(".incoming-", ".tmp", directory)
                    try {
                        checkNotNull(resolver.openInputStream(uri)).use { input ->
                            temporary.outputStream().use { output ->
                                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                var bytes = 0L
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    bytes += read
                                    require(bytes <= MAX_BYTES) { "Each attachment must be 15 MB or smaller." }
                                    output.write(buffer, 0, read)
                                }
                            }
                        }
                        val extension = receiptExtension(temporary)
                        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null }
                        val base = name.orEmpty().substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N} ._-]"), "_")
                            .trim(' ', '.').take(48).ifBlank { "Receipt" }
                        val destination = File(directory, "${UUID.randomUUID()}--$base.$extension")
                        check(temporary.renameTo(destination))
                        added += destination
                    } finally {
                        temporary.delete()
                    }
                }
            } catch (error: Exception) {
                added.forEach(File::delete)
                throw error
            }
        }
    }

    suspend fun list(claimId: String): List<ClaimReceipt> = withContext(Dispatchers.IO) {
        lock.withLock { files(claimId).map { ClaimReceipt(it.name.substringBefore("--"), it.name.substringAfter("--")) } }
    }

    suspend fun count(claimId: String): Int = withContext(Dispatchers.IO) {
        lock.withLock { files(claimId).size }
    }

    suspend fun copy(claimId: String, receipt: ClaimReceipt, output: OutputStream): Unit = withContext(Dispatchers.IO) {
        lock.withLock { file(claimId, receipt).inputStream().use { it.copyTo(output) } }
    }

    suspend fun rename(claimId: String, receipt: ClaimReceipt, newStem: String): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            val original = file(claimId, receipt)
            val name = renamedReceiptName(newStem, original.extension)
            val destination = File(original.parentFile, "${receipt.id}--$name")
            if (original != destination) {
                check(!destination.exists() && original.renameTo(destination))
            }
        }
    }

    suspend fun remove(claimId: String, receipt: ClaimReceipt): Unit = withContext(Dispatchers.IO) {
        lock.withLock { check(file(claimId, receipt).delete()) }
    }

    suspend fun deleteClaim(claimId: String): Unit = withContext(Dispatchers.IO) {
        lock.withLock { check(directory(claimId).deleteRecursively()) }
    }

    suspend fun clear(): Unit = withContext(Dispatchers.IO) {
        lock.withLock { check(root.deleteRecursively()) }
    }

    suspend fun retryOrphanCleanup(activeIds: suspend () -> Set<String>): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            val active = activeIds()
            root.listFiles().orEmpty().filter { it.isDirectory && it.name !in active }.forEach {
                it.deleteRecursively()
            }
        }
    }

    private fun receiptExtension(file: File): String {
        val header = ByteArray(5)
        if (file.length() >= header.size) {
            DataInputStream(file.inputStream()).use { it.readFully(header) }
            if (header.contentEquals("%PDF-".encodeToByteArray())) return "pdf"
        }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        require(options.outWidth > 0 && options.outHeight > 0) { "Choose a PDF or supported image." }
        return when (options.outMimeType) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/heif", "image/heic" -> "heic"
            "image/avif" -> "avif"
            "image/bmp" -> "bmp"
            else -> error("Choose a PDF or supported image.")
        }
    }

    private fun directory(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(root, id)
    }

    private fun files(id: String): List<File> = directory(id).listFiles().orEmpty()
        .filter { it.isFile && !it.name.startsWith('.') && "--" in it.name }
        .sortedWith(compareBy(File::lastModified, File::getName))

    private fun file(claimId: String, receipt: ClaimReceipt): File =
        checkNotNull(files(claimId).firstOrNull { it.name.substringBefore("--") == receipt.id })

    private companion object {
        const val MAX_RECEIPTS = 20
        const val MAX_BYTES = 15L * 1024 * 1024
    }
}

private val receiptStemPattern = Regex("[\\p{L}\\p{N} ._-]+")

fun validReceiptStem(value: String): Boolean {
    val stem = value.trim()
    return stem.length in 1..48 && stem.trim('.', ' ').isNotEmpty() && receiptStemPattern.matches(stem)
}

internal fun renamedReceiptName(stem: String, extension: String): String {
    require(validReceiptStem(stem))
    return "${stem.trim().trimEnd('.', ' ')}.$extension"
}
