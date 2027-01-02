package com.purrs.app.data.local

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

/**
 * Thin local repository wrapper over [PurrsDatabase] for offline-first rooms,
 * cached messages, and transactional outbox queueing.
 */
class LocalChatStore(context: Context) {

    private val appContext = context.applicationContext
    private val db: PurrsDatabase by lazy { PurrsDatabase.getInstance(appContext) }

    fun observeVisibleRooms(): Flow<List<RoomEntity>> = db.roomDao().observeVisibleRooms()

    fun observeMessages(roomCode: String): Flow<List<MessageEntity>> =
        db.messageDao().observeMessagesForRoom(roomCode)

    fun observePendingOutboxCount(): Flow<Int> = db.outboxDao().observePendingCount()

    fun observePendingOutboxForRoom(roomCode: String): Flow<List<OutboxMessageEntity>> =
        db.outboxDao().observePendingForRoom(roomCode)

    suspend fun upsertRoom(room: RoomEntity) {
        db.roomDao().upsert(room)
    }

    suspend fun upsertRooms(rooms: List<RoomEntity>) {
        if (rooms.isEmpty()) return
        db.roomDao().upsertAll(rooms)
    }

    suspend fun upsertMessages(messages: List<MessageEntity>) {
        if (messages.isEmpty()) return
        db.messageDao().upsertAll(messages)
    }

    suspend fun getMessages(roomCode: String): List<MessageEntity> =
        db.messageDao().getMessagesForRoom(roomCode)

    suspend fun enqueueOutgoingMessage(
        message: MessageEntity,
        payloadJson: String,
    ) {
        val pendingMessage = message.copy(syncStatus = SyncStatus.PENDING)
        val outboxItem = OutboxMessageEntity(
            clientId = pendingMessage.clientId,
            roomCode = pendingMessage.roomCode,
            payloadJson = payloadJson,
            retryCount = 0,
            nextRetryAt = 0L,
            createdAt = pendingMessage.createdAt,
            lastError = null,
        )
        val preview = pendingMessage.body.ifBlank {
            when (pendingMessage.mediaType) {
                "image" -> "Photo"
                "video" -> "Video"
                "voice" -> "Voice note"
                "sticker" -> "Sticker"
                "file" -> "Document"
                else -> ""
            }
        }
        db.withTransaction {
            db.messageDao().upsert(pendingMessage)
            db.outboxDao().enqueue(outboxItem)
            if (preview.isNotEmpty()) {
                db.roomDao().updateLastMessage(
                    roomCode = pendingMessage.roomCode,
                    preview = preview.take(120),
                    updatedAt = pendingMessage.createdAt,
                )
            }
        }
    }

    suspend fun markMessageSent(clientId: String, serverId: String?) {
        db.withTransaction {
            db.messageDao().markSent(clientId = clientId, serverId = serverId, syncStatus = SyncStatus.SENT)
            db.outboxDao().deleteByClientId(clientId)
        }
    }

    suspend fun markMessageFailed(
        clientId: String,
        retryCount: Int,
        nextRetryAt: Long,
        lastError: String?,
    ) {
        db.withTransaction {
            db.messageDao().markFailed(clientId = clientId, syncStatus = SyncStatus.FAILED)
            db.outboxDao().updateRetry(
                clientId = clientId,
                retryCount = retryCount,
                nextRetryAt = nextRetryAt,
                lastError = lastError?.take(240),
            )
        }
    }

    suspend fun getDueOutboxItems(nowMs: Long = System.currentTimeMillis(), limit: Int = 25): List<OutboxMessageEntity> =
        db.outboxDao().getDueItems(nowMs = nowMs, limit = limit)

    suspend fun setRoomBlocked(roomCode: String, isBlocked: Boolean) {
        db.roomDao().setBlocked(roomCode = roomCode, isBlocked = isBlocked)
    }

    suspend fun deleteRoomLocally(roomCode: String) {
        db.withTransaction {
            db.outboxDao().deleteForRoom(roomCode)
            db.messageDao().deleteRoomMessages(roomCode)
            db.roomDao().deleteRoom(roomCode)
        }
    }
}
