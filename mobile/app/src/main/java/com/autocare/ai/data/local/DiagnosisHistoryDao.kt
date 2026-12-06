package com.autocare.ai.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DiagnosisHistoryDao {
    @Query("SELECT * FROM diagnosis_history ORDER BY createdAtMillis DESC, id DESC")
    fun observeAll(): Flow<List<DiagnosisHistoryEntity>>

    @Query("SELECT * FROM diagnosis_history WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DiagnosisHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DiagnosisHistoryEntity): Long

    @Query("DELETE FROM diagnosis_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM diagnosis_history")
    suspend fun deleteAll()
}
