package com.purrs.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {

    @Query("SELECT * FROM messages WHERE roomCode = :roomCode ORDER BY createdAt ASC")
    fun observeMessagesForRoom(roomCode: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE roomCode = :roomCode ORDER BY createdAt ASC")
    suspend fun getMessagesForRoom(roomCode: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE clientId = :clientId LIMIT 1")
    suspend fun getByClientId(clientId: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE serverId = :serverId LIMIT 1")
    suspend fun getByServerId(serverId: String): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(messages: List<MessageEntity>)

    @Query("UPDATE messages SET serverId = :serverId, syncStatus = :syncStatus WHERE clientId = :clientId")
    suspend fun markSent(clientId: String, serverId: String?, syncStatus: String = SyncStatus.SENT)

    @Query("UPDATE messages SET syncStatus = :syncStatus WHERE clientId = :clientId")
    suspend fun markFailed(clientId: String, syncStatus: String = SyncStatus.FAILED)

    @Query("DELETE FROM messages WHERE roomCode = :roomCode")
    suspend fun deleteRoomMessages(roomCode: String)
}
