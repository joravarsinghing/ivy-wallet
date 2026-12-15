package com.ivy.settings

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import org.json.JSONObject

internal const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"

internal class DriveBackupException(val httpStatus: Int? = null) : Exception()
internal class DriveBackupNotFound : Exception()
internal class DriveBackupInvalidSize : Exception()

internal data class DriveBackupFile(val id: String, val name: String, val size: Long, val checksum: String)

private const val MAX_DOWNLOAD_BYTES = 64L * 1024 * 1024
private const val BACKUP_MIME = "application/zip"
private const val BACKUP_PREFIX = "JvyWallet_Backup_"

internal fun isAndroidDriveBackup(name: String, mimeType: String): Boolean =
    mimeType == BACKUP_MIME && name.startsWith(BACKUP_PREFIX) && name.endsWith(".zip")

private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
private fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

/** Blocking HTTPS calls. The caller supplies a short-lived token and runs on Dispatchers.IO. */
internal class DriveBackupClient(private val token: String) {
    fun verifyAccount(expectedEmail: String) {
        val result = request(URL("https://www.googleapis.com/drive/v3/about?fields=user(emailAddress)")) { connection ->
            connection.requireSuccess()
            connection.readJson()
        }
        if (!result.getJSONObject("user").getString("emailAddress").equals(expectedEmail, ignoreCase = true)) {
            throw DriveBackupException()
        }
    }

    fun latestAndroidBackup(): DriveBackupFile {
        val query = "trashed = false and mimeType = '$BACKUP_MIME' and name contains '$BACKUP_PREFIX'" +
            " and appProperties has { key='jvyWalletBackup' and value='1' }"
        var nextPage: String? = null
        val tokens = mutableSetOf<String>()
        do {
            val fields = "nextPageToken,files(id,name,mimeType,size,md5Checksum),incompleteSearch"
            val page = request(URL("https://www.googleapis.com/drive/v3/files" +
                "?q=${encode(query)}&orderBy=createdTime%20desc&fields=${encode(fields)}&pageSize=25" +
                (nextPage?.let { "&pageToken=${encode(it)}" } ?: ""))) { connection ->
                connection.requireSuccess()
                connection.readJson()
            }
            if (page.optBoolean("incompleteSearch")) throw DriveBackupException()
            val files = page.optJSONArray("files")
            for (index in 0 until (files?.length() ?: 0)) {
                val file = files?.optJSONObject(index) ?: continue
                val name = file.optString("name")
                if (!isAndroidDriveBackup(name, file.optString("mimeType"))) continue
                val id = file.optString("id").takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,256}")) }
                    ?: throw DriveBackupException()
                val size = file.optString("size").toLongOrNull()?.takeIf { it in 1..MAX_DOWNLOAD_BYTES }
                    ?: throw DriveBackupInvalidSize()
                val checksum = file.optString("md5Checksum").takeIf { it.matches(Regex("[a-fA-F0-9]{32}")) }
                    ?: throw DriveBackupException()
                return DriveBackupFile(id, name, size, checksum)
            }
            nextPage = page.optString("nextPageToken").takeIf { it.isNotBlank() }
            if (nextPage != null && (!tokens.add(nextPage) || tokens.size > 20)) throw DriveBackupException()
        } while (nextPage != null)
        throw DriveBackupNotFound()
    }

    fun download(backup: DriveBackupFile, target: File) {
        if (backup.size !in 1..MAX_DOWNLOAD_BYTES) throw DriveBackupInvalidSize()
        request(URL("https://www.googleapis.com/drive/v3/files/${encode(backup.id)}?alt=media")) { connection ->
            connection.requireSuccess()
            connection.inputStream.buffered().use { input ->
                target.outputStream().buffered().use { output ->
                    copyVerifiedDriveBackup(backup, input, output)
                }
            }
        }
    }

    fun upload(file: File, name: String): String {
        val size = file.length()
        check(size > 0)
        val checksum = file.inputStream().buffered().use { input ->
            val md5 = MessageDigest.getInstance("MD5")
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                md5.update(buffer, 0, count)
            }
            md5.digest().hex()
        }
        val metadata = JSONObject().put("name", name).put("mimeType", "application/zip")
            .put("appProperties", JSONObject().put("jvyWalletBackup", "1")).toString().encodeToByteArray()
        val endpoint = URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id,name,size,md5Checksum")
        val upload = request(endpoint) { connection ->
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.setRequestProperty("X-Upload-Content-Type", "application/zip")
            connection.setRequestProperty("X-Upload-Content-Length", size.toString())
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(metadata.size)
            connection.outputStream.use { it.write(metadata) }
            connection.requireSuccess()
            URL(requireNotNull(connection.getHeaderField("Location")))
        }
        // The session URL must stay on the same Drive upload endpoint.
        if (!isDriveUploadSession(upload)) throw DriveBackupException()

        val uploaded = try {
            uploadBytes(upload, file, size)
        } catch (error: Exception) {
            if (error is DriveBackupException && error.httpStatus in listOf(401, 403)) throw error
            // A lost response can leave a complete file. Query the same session without
            // adding another file or starting another transfer automatically.
            request(upload) { connection ->
                connection.requestMethod = "PUT"
                connection.setRequestProperty("Content-Range", "bytes */$size")
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(0)
                connection.outputStream.close()
                connection.requireSuccess()
                connection.readJson()
            }
        }
        if (!matchesDriveBackup(
                id = uploaded.optString("id"),
                name = uploaded.optString("name"),
                size = uploaded.optString("size").toLongOrNull(),
                checksum = uploaded.optString("md5Checksum"),
                expectedName = name,
                expectedSize = size,
                expectedChecksum = checksum,
            )) throw DriveBackupException()
        return uploaded.getString("id")
    }

    private fun uploadBytes(url: URL, file: File, size: Long): JSONObject = request(url) { connection ->
        connection.requestMethod = "PUT"
        connection.setRequestProperty("Content-Type", "application/zip")
        connection.setRequestProperty("Content-Range", "bytes 0-${size - 1}/$size")
        connection.doOutput = true
        connection.setFixedLengthStreamingMode(size)
        connection.outputStream.use { output -> file.inputStream().use { it.copyTo(output) } }
        connection.requireSuccess()
        connection.readJson()
    }

    private fun HttpURLConnection.requireSuccess() {
        val status = responseCode
        if (status !in 200..299) throw DriveBackupException(status)
    }

    private fun HttpURLConnection.readJson(): JSONObject = inputStream.bufferedReader().use {
        JSONObject(it.readText())
    }

    private fun <T> request(url: URL, block: (HttpURLConnection) -> T): T {
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.setRequestProperty("Authorization", "Bearer $token")
            return block(connection)
        } finally {
            connection.disconnect()
        }
    }
}


internal fun isDriveUploadSession(url: URL): Boolean =
    url.protocol == "https" && url.host == "www.googleapis.com" &&
        url.userInfo == null && url.port in listOf(-1, 443) &&
        url.path == "/upload/drive/v3/files"

internal fun matchesDriveBackup(
    id: String, name: String, size: Long?, checksum: String,
    expectedName: String, expectedSize: Long, expectedChecksum: String,
): Boolean = id.isNotBlank() && name == expectedName && size == expectedSize &&
    checksum.equals(expectedChecksum, ignoreCase = true)

internal fun copyVerifiedDriveBackup(backup: DriveBackupFile, input: InputStream, output: OutputStream) {
    if (backup.size !in 1..MAX_DOWNLOAD_BYTES) throw DriveBackupInvalidSize()
    val md5 = MessageDigest.getInstance("MD5")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var received = 0L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        received += count
        if (received > backup.size) throw DriveBackupException()
        md5.update(buffer, 0, count)
        output.write(buffer, 0, count)
    }
    if (received != backup.size || !md5.digest().hex().equals(backup.checksum, ignoreCase = true)) {
        throw DriveBackupException()
    }
}
