package com.ivy.data.settlements

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.DataInputStream
import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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
    val isImage: Boolean get() = extension.lowercase() in receiptNameExtensions - "pdf"
    val isPdf: Boolean get() = extension.equals("pdf", ignoreCase = true)
}

/** Lightweight list-row data; [preview] is the first image attachment when one exists. */
data class ClaimAttachmentSummary(
    val count: Int,
    val preview: ClaimReceipt?,
    val hasPdf: Boolean,
)

/**
 * A receipt file from a backup that should be stored for [claimId] under [receiptId].
 * [name] is the stored name (`base.ext`) and [source] the file to read; [expectedBytes]
 * is checked when it is not negative.
 */
data class ReceiptImport(
    val claimId: String,
    val receiptId: String,
    val name: String,
    val source: File,
    val expectedBytes: Long = -1L,
)

@Singleton
class ReceiptStore @Inject constructor(@ApplicationContext context: Context) {
    private val root = File(context.noBackupFilesDir, "reimbursement-receipts")
    private val resolver = context.contentResolver
    private val lock = Mutex()
    private val thumbnailCache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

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
                    var optimized: File? = null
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
                        val originalExtension = receiptExtension(temporary)
                        optimized = if (originalExtension in IMAGE_EXTENSIONS) optimizeImage(temporary) else null
                        val stored = optimized ?: temporary
                        val extension = if (optimized == null) originalExtension else OPTIMIZED_EXTENSION
                        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null }
                        val base = name.orEmpty().substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N} ._-]"), "_")
                            .trim(' ', '.').take(48).ifBlank { "Receipt" }
                        val destination = File(directory, "${UUID.randomUUID()}--$base.$extension")
                        check(stored.renameTo(destination))
                        added += destination
                    } finally {
                        temporary.delete()
                        optimized?.delete()
                    }
                }
            } catch (error: Exception) {
                added.forEach(File::delete)
                throw error
            }
        }
    }

    /**
     * Best-effort pass over stored receipts that replaces each optimizable image with a
     * smaller WebP version. PDFs, corrupt files and files that would not shrink are left
     * untouched; a single bad file never aborts the pass.
     */
    suspend fun optimizeAll(): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            root.listFiles().orEmpty().filter(File::isDirectory).forEach { directory ->
                filesIn(directory).forEach { stored -> optimizeStored(stored) }
            }
        }
    }

    suspend fun list(claimId: String): List<ClaimReceipt> = withContext(Dispatchers.IO) {
        lock.withLock { files(claimId).map { ClaimReceipt(it.name.substringBefore("--"), it.name.substringAfter("--")) } }
    }

    suspend fun summary(claimId: String): ClaimAttachmentSummary = withContext(Dispatchers.IO) {
        val receipts = lock.withLock {
            files(claimId).map { ClaimReceipt(it.name.substringBefore("--"), it.name.substringAfter("--")) }
        }
        ClaimAttachmentSummary(
            count = receipts.size,
            preview = receipts.firstOrNull { it.isImage },
            hasPdf = receipts.any { it.isPdf },
        )
    }

    suspend fun count(claimId: String): Int = withContext(Dispatchers.IO) {
        lock.withLock { files(claimId).size }
    }

    /**
     * Decodes a sampled preview of an image receipt. Results are cached in memory only;
     * derived thumbnails never enter the wallet backup or export format.
     */
    suspend fun thumbnail(claimId: String, receipt: ClaimReceipt, maxDimension: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            require(maxDimension in 32..4096) { "Choose a supported preview size." }
            if (!receipt.isImage) return@withContext null
            val key = "$claimId:${receipt.id}:${receipt.name}:$maxDimension"
            thumbnailCache.get(key)?.let { cached ->
                if (!cached.isRecycled) return@withContext cached
                thumbnailCache.remove(key)
            }
            val source = lock.withLock {
                runCatching { file(claimId, receipt) }.getOrNull()
            } ?: return@withContext null
            val decoded = runCatching { previewBitmap(source, maxDimension) }.getOrNull() ?: return@withContext null
            thumbnailCache.put(key, decoded)
            decoded
        }

    private fun previewBitmap(source: File, maxDimension: Int): Bitmap? {
        if (source.length() <= 0L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = receiptSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        }
        val decoded = BitmapFactory.decodeFile(source.path, options) ?: return null
        val orientation = exifOrientation(source)
        if (orientation == ExifInterface.ORIENTATION_NORMAL) return decoded
        val matrix = orientationMatrix(orientation)
        val rotated = orientation in ROTATED_ORIENTATIONS
        val visualWidth = if (rotated) decoded.height else decoded.width
        val visualHeight = if (rotated) decoded.width else decoded.height
        val scale = receiptScale(visualWidth, visualHeight, maxDimension)
        if (scale < 1f) matrix.postScale(scale, scale)
        return try {
            val oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (oriented !== decoded) decoded.recycle()
            oriented
        } catch (error: OutOfMemoryError) {
            decoded.recycle()
            null
        }
    }

    /**
     * Copies every attachment from one claim to a new claim ID with fresh receipt IDs.
     * On failure the target directory is removed and the exception is rethrown.
     */
    suspend fun copyClaim(sourceClaimId: String, targetClaimId: String): Int = withContext(Dispatchers.IO) {
        lock.withLock {
            val source = files(sourceClaimId)
            if (source.isEmpty()) return@withLock 0
            require(source.size <= MAX_RECEIPTS) { "A claim can hold up to $MAX_RECEIPTS attachments." }
            val targetDirectory = directory(targetClaimId)
            check(!targetDirectory.exists() || filesIn(targetDirectory).isEmpty()) {
                "The new claim already has attachments."
            }
            check(targetDirectory.isDirectory || targetDirectory.mkdirs()) {
                "Could not create the attachment folder."
            }
            val copied = mutableListOf<File>()
            try {
                val baseTime = source.maxOf { it.lastModified() }
                source.forEachIndexed { index, original ->
                    val receiptId = UUID.randomUUID().toString()
                    val storedName = original.name.substringAfter("--")
                    val destination = File(targetDirectory, "$receiptId--$storedName")
                    original.inputStream().use { input ->
                        destination.outputStream().use { output -> input.copyTo(output) }
                    }
                    destination.setLastModified(baseTime + index)
                    copied += destination
                }
                copied.size
            } catch (error: Exception) {
                targetDirectory.deleteRecursively()
                throw error
            }
        }
    }

    suspend fun byteSize(claimId: String, receipt: ClaimReceipt): Long = withContext(Dispatchers.IO) {
        lock.withLock { file(claimId, receipt).length() }
    }

    suspend fun copy(claimId: String, receipt: ClaimReceipt, output: OutputStream): Unit = withContext(Dispatchers.IO) {
        lock.withLock { file(claimId, receipt).inputStream().use { it.copyTo(output) } }
    }

    /**
     * Copies one attachment for a claim package: PDFs keep their exact bytes, while stored
     * receipt images are re-encoded as JPEG so the report opens with common desktop tools.
     */
    suspend fun copyForExport(claimId: String, receipt: ClaimReceipt, output: OutputStream): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            val source = file(claimId, receipt)
            if (!receipt.isImage) {
                source.inputStream().use { it.copyTo(output) }
                return@withLock
            }
            val bitmap = previewBitmap(source, MAX_EXPORT_DIMENSION)
                ?: error("Could not read receipt image ${receipt.name}.")
            try {
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, EXPORT_JPEG_QUALITY, output)) {
                    "Could not encode receipt image ${receipt.name}."
                }
            } finally {
                bitmap.recycle()
            }
        }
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

    /**
     * Checks a batch of [ReceiptImport]s without changing anything on disk: canonical
     * UUIDs, supported names, unique receipts and sources, existing source files of an
     * allowed size whose content matches their extension, and a final attachment count
     * per claim of at most [MAX_RECEIPTS].
     */
    suspend fun validateImport(imports: List<ReceiptImport>): Unit = withContext(Dispatchers.IO) {
        lock.withLock { validateImports(imports) }
    }

    /**
     * Stores a batch of [ReceiptImport]s after validating it. Each source is copied to a
     * temporary `.import-` file in its claim directory, checked again, then moved into
     * place as `<receiptId>--<name>`; an existing receipt with the same ID is replaced.
     * Temporary files are removed if anything fails.
     */
    @Suppress("FunctionName")
    suspend fun `import`(imports: List<ReceiptImport>): List<ClaimReceipt> = withContext(Dispatchers.IO) {
        lock.withLock {
            validateImports(imports)
            val staged = mutableListOf<Triple<ReceiptImport, File, String>>()
            val createdDirectories = mutableListOf<File>()
            try {
                imports.forEach { item ->
                    val directory = directory(item.claimId)
                    if (!directory.isDirectory) {
                        check(directory.mkdirs()) { "Could not create the receipt directory." }
                        createdDirectories += directory
                    }
                    val temporary = File.createTempFile(".import-", ".tmp", directory)
                    var optimized: File? = null
                    try {
                        copyImport(item, temporary)
                        validateImportContent(temporary, item.name)
                        val extension = item.name.substringAfterLast('.').lowercase()
                        optimized = if (extension in IMAGE_EXTENSIONS) optimizeImage(temporary) else null
                        if (optimized != null) {
                            val optimizedName = item.name.substringBeforeLast('.') + ".$OPTIMIZED_EXTENSION"
                            validateImportContent(optimized, optimizedName)
                            if (!temporary.delete()) {
                                optimized.delete()
                                optimized = null
                                error("Could not replace the imported attachment with its optimized copy.")
                            }
                            staged += Triple(item, optimized, optimizedName)
                        } else {
                            staged += Triple(item, temporary, item.name)
                        }
                    } catch (error: Exception) {
                        temporary.delete()
                        optimized?.delete()
                        throw error
                    }
                }
                staged.map { (item, temporary, name) ->
                    val directory = checkNotNull(temporary.parentFile)
                    val destination = File(directory, "${item.receiptId}--$name")
                    val previous = filesIn(directory)
                        .filter { it != destination && it.name.substringBefore("--") == item.receiptId }
                    check(moveIntoPlace(temporary, destination)) { "Could not store $name." }
                    previous.forEach { check(it.delete()) { "Could not remove the previous ${it.name}." } }
                    ClaimReceipt(item.receiptId, name)
                }
            } catch (error: Exception) {
                staged.forEach { (_, temporary, _) -> temporary.delete() }
                createdDirectories.forEach(File::delete)
                throw error
            }
        }
    }

    private fun optimizeStored(original: File) {
        val extension = original.extension.lowercase()
        if (extension !in IMAGE_EXTENSIONS) return
        if (extension == OPTIMIZED_EXTENSION && isWithinTargetDimension(original)) return
        val optimized = optimizeImage(original) ?: return
        try {
            val id = original.name.substringBefore("--")
            val storedName = original.name.substringAfter("--")
            val base = storedName.removeSuffix(".${original.extension}").ifBlank { "Receipt" }
            val destination = File(original.parentFile, "$id--$base.$OPTIMIZED_EXTENSION")
            if (destination.exists() && destination != original) return
            if (!replaceAtomically(optimized, destination)) return
            if (destination != original && !original.delete()) {
                // Keep exactly one copy; restore the original if the old file cannot be removed.
                destination.delete()
            }
        } finally {
            optimized.delete()
        }
    }

    private fun replaceAtomically(source: File, destination: File): Boolean {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
            return true
        } catch (error: Exception) {
            // Fall through to rename, which replaces the destination on Android's file systems.
        }
        return try {
            source.renameTo(destination)
        } catch (error: Exception) {
            false
        }
    }

    private fun isWithinTargetDimension(file: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        return bounds.outWidth in 1..MAX_IMAGE_DIMENSION && bounds.outHeight in 1..MAX_IMAGE_DIMENSION
    }

    /**
     * Re-encodes [source] as WebP when that yields a smaller, valid file, keeping the
     * original pixels' orientation. Returns null when optimization does not help or fails.
     */
    private fun optimizeImage(source: File): File? {
        if (source.length() <= 0L) return null
        val target = try {
            File.createTempFile(".optimized-", ".tmp", source.parentFile)
        } catch (error: Exception) {
            return null
        }
        var decoded: Bitmap? = null
        var transformed: Bitmap? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(source.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val options = BitmapFactory.Options().apply {
                inSampleSize = receiptSampleSize(bounds.outWidth, bounds.outHeight, MAX_IMAGE_DIMENSION)
            }
            val original = BitmapFactory.decodeFile(source.path, options) ?: return null
            decoded = original
            val orientation = exifOrientation(source)
            val matrix = orientationMatrix(orientation)
            val rotated = orientation in ROTATED_ORIENTATIONS
            val visualWidth = if (rotated) original.height else original.width
            val visualHeight = if (rotated) original.width else original.height
            val scale = receiptScale(visualWidth, visualHeight, MAX_IMAGE_DIMENSION)
            if (scale < 1f) matrix.postScale(scale, scale)
            val result = Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
            transformed = result
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            target.outputStream().use { output ->
                check(result.compress(format, OPTIMIZED_QUALITY, output))
            }
            if (target.length() <= 0L || target.length() >= source.length()) {
                target.delete()
                return null
            }
            return target
        } catch (error: Exception) {
            target.delete()
            return null
        } catch (error: OutOfMemoryError) {
            target.delete()
            return null
        } finally {
            if (transformed != null && transformed !== decoded) transformed.recycle()
            decoded?.recycle()
        }
    }

    private fun exifOrientation(file: File): Int = try {
        ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (error: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun orientationMatrix(orientation: Int): Matrix {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
        }
        return matrix
    }

    private fun receiptExtension(file: File): String {
        if (isPdf(file)) return "pdf"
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

    private fun isPdf(file: File): Boolean {
        if (file.length() < PDF_HEADER.size) return false
        val header = ByteArray(PDF_HEADER.size)
        DataInputStream(file.inputStream()).use { it.readFully(header) }
        return header.contentEquals(PDF_HEADER)
    }

    private fun directory(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(root, id)
    }

    private fun files(id: String): List<File> = filesIn(directory(id))

    private fun filesIn(directory: File): List<File> = directory.listFiles().orEmpty()
        .filter { it.isFile && !it.name.startsWith('.') && "--" in it.name }
        .sortedWith(compareBy(File::lastModified, File::getName))

    private fun file(claimId: String, receipt: ClaimReceipt): File =
        checkNotNull(files(claimId).firstOrNull { it.name.substringBefore("--") == receipt.id })

    private fun validateImports(imports: List<ReceiptImport>) {
        imports.forEach { item ->
            require(canonicalUuid(item.claimId)) { "Invalid claim ID." }
            require(canonicalUuid(item.receiptId)) { "Invalid receipt ID." }
            require(validReceiptName(item.name)) { "Invalid receipt name: ${item.name}" }
            require(item.source.isFile) { "Missing receipt file: ${item.source.name}" }
            val size = item.source.length()
            require(size in 1..MAX_BYTES) { "Each attachment must be 15 MB or smaller." }
            if (item.expectedBytes >= 0) {
                require(size == item.expectedBytes) { "The receipt size does not match the expected size." }
            }
            validateImportContent(item.source, item.name)
        }
        require(imports.map { it.claimId to it.receiptId }.toSet().size == imports.size) {
            "The same receipt was imported twice."
        }
        require(imports.map { importPath(it.source) }.toSet().size == imports.size) {
            "The same receipt file was imported twice."
        }
        imports.groupBy { it.claimId }.forEach { (claimId, items) ->
            val replaced = items.map { it.receiptId }.toSet()
            val kept = filesIn(File(root, claimId)).count { it.name.substringBefore("--") !in replaced }
            require(kept + items.size <= MAX_RECEIPTS) { "A claim can hold up to $MAX_RECEIPTS attachments." }
        }
    }

    private fun importPath(file: File): String = try {
        file.canonicalPath
    } catch (error: Exception) {
        file.absolutePath
    }

    private fun validateImportContent(file: File, name: String) {
        val extension = name.substringAfterLast('.').lowercase()
        if (extension == "pdf") {
            require(isPdf(file)) { "The file is not a valid PDF receipt." }
            return
        }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        require(options.outWidth > 0 && options.outHeight > 0) { "Choose a PDF or supported image." }
        val mimeType = options.outMimeType
        require(mimeType != null && mimeType in receiptExtensionMimeTypes(extension)) {
            "The image content does not match its .$extension extension."
        }
    }

    private fun copyImport(item: ReceiptImport, destination: File) {
        item.source.inputStream().use { input ->
            destination.outputStream().use { output -> input.copyTo(output) }
        }
        val size = destination.length()
        require(size == item.source.length()) { "The receipt changed while it was being imported." }
        require(size in 1..MAX_BYTES) { "Each attachment must be 15 MB or smaller." }
        if (item.expectedBytes >= 0) {
            require(size == item.expectedBytes) { "The receipt size does not match the expected size." }
        }
    }

    private fun moveIntoPlace(source: File, destination: File): Boolean {
        try {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            return true
        } catch (error: Exception) {
            // Retry with a plain replacing move on file systems without atomic moves.
        }
        try {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            return true
        } catch (error: Exception) {
            // Fall back to rename below.
        }
        return try {
            if (destination.exists() && !destination.delete()) return false
            source.renameTo(destination)
        } catch (error: Exception) {
            false
        }
    }

    private companion object {
        const val MAX_RECEIPTS = 20
        const val MAX_BYTES = 15L * 1024 * 1024
        const val MAX_IMAGE_DIMENSION = 2560
        const val MAX_EXPORT_DIMENSION = 4096
        const val EXPORT_JPEG_QUALITY = 90
        const val OPTIMIZED_QUALITY = 82
        const val OPTIMIZED_EXTENSION = "webp"
        val PDF_HEADER = "%PDF-".encodeToByteArray()
        val IMAGE_EXTENSIONS = setOf("jpg", "png", "webp", "gif", "heic", "avif", "bmp")
        val ROTATED_ORIENTATIONS = setOf(
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_ROTATE_270,
            ExifInterface.ORIENTATION_TRANSPOSE,
            ExifInterface.ORIENTATION_TRANSVERSE,
        )
    }
}

private val receiptStemPattern = Regex("[\\p{L}\\p{N} ._-]+")

private val receiptNameExtensions = setOf("pdf", "jpg", "jpeg", "png", "webp", "gif", "heic", "avif", "bmp")

private val receiptMimeTypes = mapOf(
    "pdf" to setOf("application/pdf"),
    "jpg" to setOf("image/jpeg"),
    "jpeg" to setOf("image/jpeg"),
    "png" to setOf("image/png"),
    "webp" to setOf("image/webp"),
    "gif" to setOf("image/gif"),
    "heic" to setOf("image/heif", "image/heic"),
    "avif" to setOf("image/avif"),
    "bmp" to setOf("image/bmp"),
)

fun validReceiptStem(value: String): Boolean {
    val stem = value.trim()
    return stem.length in 1..48 && stem.trim('.', ' ').isNotEmpty() && receiptStemPattern.matches(stem)
}

/**
 * Whether [name] is a stored receipt name (`base.ext`) as produced by [ReceiptStore]:
 * a valid stem, a supported lowercase extension and no path or control characters.
 */
fun validReceiptName(name: String): Boolean {
    if (name.isBlank() || name != name.trim()) return false
    if (name.any { Character.isISOControl(it) }) return false
    if ('/' in name || '\\' in name) return false
    val separator = name.lastIndexOf('.')
    if (separator <= 0 || separator == name.lastIndex) return false
    val extension = name.substring(separator + 1)
    if (extension != extension.lowercase() || extension !in receiptNameExtensions) return false
    return validReceiptStem(name.substring(0, separator))
}

internal fun canonicalUuid(value: String): Boolean = try {
    UUID.fromString(value).toString() == value
} catch (error: IllegalArgumentException) {
    false
}

/** MIME types a receipt with [extension] may decode to; empty when unsupported. */
internal fun receiptExtensionMimeTypes(extension: String): Set<String> =
    receiptMimeTypes[extension.lowercase()].orEmpty()

internal fun renamedReceiptName(stem: String, extension: String): String {
    require(validReceiptStem(stem))
    return "${stem.trim().trimEnd('.', ' ')}.$extension"
}
