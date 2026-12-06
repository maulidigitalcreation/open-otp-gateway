package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "verification_logs",
    indices = [Index(value = ["timestamp"]), Index(value = ["success", "timestamp"])]
)
data class VerificationLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val senderNumber: String,
    val verificationCode: String,
    val messageText: String,
    val source: String,
    val httpStatus: Int,
    val success: Boolean,
    val responseSummary: String,
    val timestamp: Long = System.currentTimeMillis()
)
