package com.example.data

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.VerificationLogEntity
import com.example.data.prefs.GatewayPreferences
import com.example.data.prefs.GatewaySettings
import java.util.Calendar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

class GatewayRepository(
    private val database: AppDatabase,
    val preferences: GatewayPreferences
) {
    private val logDao = database.verificationLogDao()

    val settingsFlow: StateFlow<GatewaySettings> = preferences.settings
    val verificationLogsFlow: Flow<List<VerificationLogEntity>> = logDao.observeRecentLogs(limit = 200)
    val totalLogsCountFlow: Flow<Int> = logDao.observeTotalCount()

    private fun startOfTodayMillis(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun observeVerifiedTodayCount(): Flow<Int> = logDao.observeSuccessCountSince(startOfTodayMillis())

    fun observeFailedTodayCount(): Flow<Int> = logDao.observeFailureCountSince(startOfTodayMillis())

    suspend fun insertLog(log: VerificationLogEntity): Long = logDao.insertLog(log)

    suspend fun deleteLog(id: Long) = logDao.deleteLog(id)

    suspend fun clearLogs() = logDao.clearLogs()

    companion object {
        @Volatile
        private var INSTANCE: GatewayRepository? = null

        fun getInstance(context: Context): GatewayRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: GatewayRepository(
                    database = AppDatabase.getInstance(context),
                    preferences = GatewayPreferences(context)
                ).also { INSTANCE = it }
            }
        }
    }
}
