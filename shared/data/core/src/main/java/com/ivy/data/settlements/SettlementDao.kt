package com.ivy.data.settlements

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "settlements")
data class SettlementRow(@PrimaryKey val id: String, val payload: String)

@Dao
interface SettlementDao {
    @Query("SELECT * FROM settlements")
    fun observe(): Flow<List<SettlementRow>>

    @Query("SELECT * FROM settlements")
    suspend fun read(): List<SettlementRow>

    @Query("SELECT * FROM settlements WHERE id = :id")
    suspend fun find(id: String): SettlementRow?

    @Upsert
    suspend fun save(rows: List<SettlementRow>)

    @Query("DELETE FROM settlements WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM settlements WHERE id IN (:ids)")
    suspend fun deleteMany(ids: List<String>)

    @Query("DELETE FROM settlements")
    suspend fun clear()
}
