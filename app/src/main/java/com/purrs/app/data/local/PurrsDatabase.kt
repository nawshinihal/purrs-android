package com.purrs.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        RoomEntity::class,
        MessageEntity::class,
        OutboxMessageEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class PurrsDatabase : RoomDatabase() {

    abstract fun roomDao(): RoomDao
    abstract fun messageDao(): MessageDao
    abstract fun outboxDao(): OutboxDao

    companion object {
        private const val DB_NAME = "purrs_offline.db"

        @Volatile
        private var instance: PurrsDatabase? = null

        fun getInstance(context: Context): PurrsDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PurrsDatabase::class.java,
                    DB_NAME,
                )
                    // Explicit migrations only — never wipe local chat history destructively
                    .build()
                    .also { instance = it }
            }
        }
    }
}
