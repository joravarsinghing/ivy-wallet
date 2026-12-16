package com.ivy.data.sync

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(tableName = "sync_checkpoint")
data class SyncCheckpointChunk(@PrimaryKey val position: Int, val encrypted: ByteArray)

@Dao
interface SyncCheckpointDao {
    @Query("SELECT encrypted FROM sync_checkpoint ORDER BY position")
    suspend fun read(): List<ByteArray>

    @Query("SELECT EXISTS(SELECT 1 FROM sync_checkpoint)")
    suspend fun exists(): Boolean

    @Query("DELETE FROM sync_checkpoint")
    suspend fun clear()

    @Insert
    suspend fun insert(chunks: List<SyncCheckpointChunk>)
}
