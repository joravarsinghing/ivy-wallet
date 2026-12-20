package com.ivy.data.backup

import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** In-process handoff of a validated preview. No credentials or wallet data are saved in navigation. */
@Singleton
class DriveWalletBackupReview @Inject constructor() {
    data class Entry(val name: String, val preview: WalletBackupPreview)

    private var pending: Pair<UUID, Entry>? = null

    @Synchronized
    fun stage(name: String, preview: WalletBackupPreview): UUID =
        UUID.randomUUID().also { id ->
            // A replacement preview supersedes the pending one; discard its staging directory.
            pending?.second?.preview?.discard()
            pending = id to Entry(name, preview)
        }

    @Synchronized
    fun take(id: UUID): Entry? {
        val entry = pending?.takeIf { it.first == id }?.second ?: return null
        pending = null
        return entry
    }
}
