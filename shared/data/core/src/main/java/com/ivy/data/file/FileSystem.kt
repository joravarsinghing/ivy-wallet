package com.ivy.data.file

import android.content.Context
import android.net.Uri
import arrow.core.Either
import com.ivy.base.legacy.UnsafeArchiveException
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedReader
import java.io.FileNotFoundException
import java.nio.charset.Charset
import javax.inject.Inject

class FileSystem @Inject constructor(
    @ApplicationContext
    private val appContext: Context
) {
    fun writeToFile(uri: Uri, content: String): Either<Failure, Unit> = try {
        val output = appContext.contentResolver.openOutputStream(uri, "wt")
            ?: throw FileNotFoundException("Could not open the export destination.")
        output.writer(Charsets.UTF_16).use { it.write(content) }
        Either.Right(Unit)
    } catch (e: FileNotFoundException) {
        Either.Left(Failure.FileNotFound(e))
    } catch (e: Exception) {
        Either.Left(Failure.IO(e))
    }

    fun read(
        uri: Uri,
        charset: Charset = Charsets.UTF_8
    ): Either<Failure, String> {
        return try {
            readBytes(uri, MAX_TEXT_BYTES).map { bytes ->
                // Preserve the line-based CSV importer contract, including terminal newlines.
                bytes.toString(charset).reader().buffered().use(::readFileContent)
            }
        } catch (e: FileNotFoundException) {
            Either.Left(Failure.FileNotFound(e))
        } catch (e: Exception) {
            Either.Left(Failure.IO(e))
        }
    }

    /**
     * Reads text exported by another app without assuming its charset.
     *
     * Android file pickers do not guarantee a useful MIME type and many finance
     * apps export UTF-16 while others export UTF-8. Prefer a BOM when present,
     * otherwise choose the candidate with the fewest replacement/NUL characters.
     */
    fun readAuto(uri: Uri): Either<Failure, String> {
        return readAutoBounded(uri)
    }

    /** Reject oversized input before decoding or handing it to JSON/CSV parsers. */
    fun readAutoBounded(uri: Uri, maxBytes: Long = MAX_TEXT_BYTES): Either<Failure, String> =
        readBytes(uri, maxBytes).map(::decodeText)

    private fun readBytes(uri: Uri, maxBytes: Long): Either<Failure, ByteArray> {
        return try {
            require(maxBytes > 0)
            val bytes = appContext.contentResolver.openInputStream(uri)?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > maxBytes) throw UnsafeArchiveException("The file exceeds the import size limit.")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } ?: throw FileNotFoundException("Could not open the selected file.")
            Either.Right(bytes)
        } catch (e: FileNotFoundException) {
            Either.Left(Failure.FileNotFound(e))
        } catch (e: Exception) {
            Either.Left(Failure.IO(e))
        }
    }

    private fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }

        fun score(candidate: String): Long =
            candidate.sumOf { char -> when (char) { '\uFFFD' -> 1000L; '\u0000' -> 10L; else -> 0L } }

        var best = bytes.toString(Charsets.UTF_8)
        var bestScore = score(best)
        if (bestScore == 0L) return best
        for (charset in listOf(Charsets.UTF_16LE, Charsets.UTF_16BE)) {
            val candidate = bytes.toString(charset)
            val candidateScore = score(candidate)
            if (candidateScore < bestScore) {
                best = candidate
                bestScore = candidateScore
                if (bestScore == 0L) break
            }
        }
        return best.trimStart('\uFEFF')
    }

    private fun readFileContent(reader: BufferedReader): String = buildString {
        reader.forEachLine { line -> appendLine(line) }
    }

    private companion object {
        const val MAX_TEXT_BYTES = 64L * 1024 * 1024
    }

    sealed interface Failure {
        val e: Throwable

        data class FileNotFound(override val e: Throwable) : Failure
        data class IO(override val e: Throwable) : Failure
    }
}
