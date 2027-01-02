package com.purrs.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RoomDao {

    @Query("SELECT * FROM rooms WHERE isBlocked = 0 ORDER BY updatedAt DESC")
    fun observeVisibleRooms(): Flow<List<RoomEntity>>

    @Query("SELECT * FROM rooms ORDER BY updatedAt DESC")
    fun observeAllRooms(): Flow<List<RoomEntity>>

    @Query("SELECT * FROM rooms WHERE roomCode = :roomCode LIMIT 1")
    suspend fun getRoom(roomCode: String): RoomEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(room: RoomEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rooms: List<RoomEntity>)

    @Query("UPDATE rooms SET lastMessagePreview = :preview, updatedAt = :updatedAt WHERE roomCode = :roomCode")
    suspend fun updateLastMessage(roomCode: String, preview: String, updatedAt: Long)

    @Query("UPDATE rooms SET isBlocked = :isBlocked WHERE roomCode = :roomCode")
    suspend fun setBlocked(roomCode: String, isBlocked: Boolean)

    @Query("DELETE FROM rooms WHERE roomCode = :roomCode")
    suspend fun deleteRoom(roomCode: String)
}
