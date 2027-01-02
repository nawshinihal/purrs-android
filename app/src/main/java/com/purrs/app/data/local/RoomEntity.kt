package com.purrs.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "rooms")
data class RoomEntity(
    @PrimaryKey
    val roomCode: String,
    val title: String,
    val isGroup: Boolean,
    val lastMessagePreview: String = "",
    val updatedAt: Long = 0L,
    val adminIdsJson: String = "[]",
    val isBlocked: Boolean = false,
)
