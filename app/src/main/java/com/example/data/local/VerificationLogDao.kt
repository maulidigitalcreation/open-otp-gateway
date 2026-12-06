package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VerificationLogDao {
    @Query("SELECT * FROM verification_logs ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecentLogs(limit: Int = 200): Flow<List<VerificationLogEntity>>

    @Query("SELECT COUNT(*) FROM verification_logs WHERE success = 1 AND timestamp >= :sinceTimestamp")
    fun observeSuccessCountSince(sinceTimestamp: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM verification_logs WHERE success = 0 AND timestamp >= :sinceTimestamp")
    fun observeFailureCountSince(sinceTimestamp: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM verification_logs")
    fun observeTotalCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: VerificationLogEntity): Long

    @Query("DELETE FROM verification_logs WHERE id = :id")
    suspend fun deleteLog(id: Long)

    @Query("DELETE FROM verification_logs")
    suspend fun clearLogs()
}
