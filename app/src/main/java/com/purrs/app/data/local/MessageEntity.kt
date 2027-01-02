package com.purrs.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object SyncStatus {
    const val PENDING = "PENDING"
    const val SENT = "SENT"
    const val FAILED = "FAILED"
}

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["roomCode", "createdAt"]),
        Index(value = ["serverId"]),
    ],
)
data class MessageEntity(
    @PrimaryKey
    val clientId: String,
    val serverId: String? = null,
    val roomCode: String,
    val senderId: String,
    val senderName: String,
    val body: String,
    val mediaUrl: String? = null,
    val mediaType: String? = null,
    val createdAt: Long,
    val syncStatus: String = SyncStatus.SENT,
)
