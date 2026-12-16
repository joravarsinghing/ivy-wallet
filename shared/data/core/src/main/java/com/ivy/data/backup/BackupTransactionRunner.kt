package com.ivy.data.backup

import androidx.room.withTransaction
import com.ivy.data.db.IvyRoomDatabase
import javax.inject.Inject

interface BackupTransactionRunner {
    suspend fun <T> run(block: suspend () -> T): T

    suspend fun <T> restore(block: suspend () -> T): T = run(block)
}

class RoomBackupTransactionRunner @Inject constructor(
    private val database: IvyRoomDatabase,
) : BackupTransactionRunner {
    override suspend fun <T> run(block: suspend () -> T): T =
        database.withTransaction(block)

    override suspend fun <T> restore(block: suspend () -> T): T = database.withTransaction {
        check(!database.syncCheckpointDao.exists()) {
            "This wallet is linked to other devices. Open the backup in a separate wallet to keep its records private."
        }
        block()
    }
}
