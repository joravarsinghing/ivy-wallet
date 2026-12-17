package com.ivy.data.sync

import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URI
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal val syncJson = Json { encodeDefaults = true }
internal const val maxSyncBytes = 16 * 1024 * 1024
internal fun syncEncode(bytes: ByteArray): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
internal fun syncDecode(value: String): ByteArray = Base64.getUrlDecoder().decode(value)
internal fun syncRandom() = ByteArray(32).also(SecureRandom()::nextBytes)
internal fun syncEndpoint(value: String): String {
    val uri = URI(value.trim())
    require(uri.scheme == "https" && uri.host != null && uri.userInfo == null &&
        uri.query == null && uri.fragment == null && uri.path.trimEnd('/') == "/sync") {
        "Enter the HTTPS wallet address followed by /sync."
    }
    return uri.toString().trimEnd('/')
}

@Serializable
internal data class SyncDeviceCredential(val wallet: String, val id: String, val secret: String)
@Serializable
internal data class SyncInvitation(val code: String, val expires: Long)
@Serializable
internal data class SyncCapabilities(val uploadReceipts: Boolean = false)

@Serializable
internal data class SyncSnapshot(
    val revision: Long,
    val ciphertext: String? = null,
    val operationId: String? = null,
)
@Serializable
data class SyncDevice(val id: String, val name: String, val owner: Int)
internal class SyncRequestError(val status: Int) : Exception("Sync request failed ($status).")

internal class SyncTransport(private val endpoint: String, private val secret: String) {
    inline fun <reified T> request(method: String, path: String, body: String? = null): T =
        syncJson.decodeFromString(send(method, path, body))

    fun send(method: String, path: String, body: String?): String {
        val connection = URI(endpoint + "/v1/" + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8000
            connection.readTimeout = 12000
            connection.requestMethod = method
            connection.setRequestProperty("Authorization", "Bearer $secret")
            if (body != null) {
                val bytes = body.toByteArray()
                require(bytes.size <= maxSyncBytes) { "Wallet exceeds the sync size limit." }
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw SyncRequestError(status)
            return connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= maxSyncBytes) { "Sync response is too large." }
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }
        } finally {
            connection.disconnect()
        }
    }
}

internal fun encryptLedger(ledger: SyncLedger, key: String, wallet: String, revision: Long): String {
    val nonce = syncRandom().copyOf(12)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(syncDecode(key), "AES"), GCMParameterSpec(128, nonce))
    cipher.updateAAD("jvy-sync-v1:$wallet:$revision".toByteArray())
    return syncEncode(nonce + cipher.doFinal(syncJson.encodeToString(SyncLedger.serializer(), ledger).toByteArray()))
}

internal fun decryptLedger(snapshot: SyncSnapshot, key: String, wallet: String): SyncLedger {
    val bytes = syncDecode(requireNotNull(snapshot.ciphertext))
    require(bytes.size >= 28)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(syncDecode(key), "AES"), GCMParameterSpec(128, bytes.copyOf(12)))
    cipher.updateAAD("jvy-sync-v1:$wallet:${snapshot.revision}".toByteArray())
    return syncJson.decodeFromString<SyncLedger>(cipher.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8)).ordered()
}
