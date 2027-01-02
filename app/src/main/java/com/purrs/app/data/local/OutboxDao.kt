package com.purrs.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface OutboxDao {

    @Query("SELECT COUNT(*) FROM outbox_messages")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM outbox_messages WHERE roomCode = :roomCode ORDER BY createdAt ASC")
    fun observePendingForRoom(roomCode: String): Flow<List<OutboxMessageEntity>>

    @Query("SELECT * FROM outbox_messages WHERE nextRetryAt <= :nowMs ORDER BY createdAt ASC LIMIT :limit")
    suspend fun getDueItems(nowMs: Long, limit: Int = 25): List<OutboxMessageEntity>

    @Query("SELECT * FROM outbox_messages ORDER BY createdAt ASC")
    suspend fun getAllPending(): List<OutboxMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(item: OutboxMessageEntity)

    @Query("UPDATE outbox_messages SET retryCount = :retryCount, nextRetryAt = :nextRetryAt, lastError = :lastError WHERE clientId = :clientId")
    suspend fun updateRetry(clientId: String, retryCount: Int, nextRetryAt: Long, lastError: String?)

    @Query("DELETE FROM outbox_messages WHERE clientId = :clientId")
    suspend fun deleteByClientId(clientId: String)

    @Query("DELETE FROM outbox_messages WHERE roomCode = :roomCode")
    suspend fun deleteForRoom(roomCode: String)
}
