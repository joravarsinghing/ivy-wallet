package com.ivy.data.sync

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.serialization.Serializable
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject

@Serializable
internal data class SyncSettings(
    val endpoint: String,
    val device: SyncDeviceCredential,
    val key: String,
    val localWalletId: String,
    val revision: Long,
    val base: SyncLedger,
    val pending: PendingSyncUpload? = null,
)

@Serializable
internal data class PendingSyncUpload(val request: SyncSnapshot, val ledger: SyncLedger)

internal class SyncSettingsStore @Inject constructor() {
    private val alias = "jvy-wallet-sync-v1"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias, null) as? SecretKey ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            }.generateKey()
    }

    fun open(bytes: ByteArray): SyncSettings {
        require(bytes.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOf(12)))
        return syncJson.decodeFromString<SyncSettings>(cipher.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8))
    }

    fun seal(settings: SyncSettings): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return cipher.iv + cipher.doFinal(syncJson.encodeToString(SyncSettings.serializer(), settings).toByteArray())
    }
}
