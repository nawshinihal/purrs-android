package com.purrs.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "outbox_messages",
    indices = [
        Index(value = ["roomCode"]),
        Index(value = ["nextRetryAt"]),
    ],
)
data class OutboxMessageEntity(
    @PrimaryKey
    val clientId: String,
    val roomCode: String,
    val payloadJson: String,
    val retryCount: Int = 0,
    val nextRetryAt: Long = 0L,
    val createdAt: Long,
    val lastError: String? = null,
)
