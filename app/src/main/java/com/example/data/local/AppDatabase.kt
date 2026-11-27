package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

@Entity(tableName = "account_cache")
data class AccountCacheEntity(
    @PrimaryKey val uid: String,
    val payloadJson: String,
    val updatedAtMs: Long
)

@Entity(tableName = "pending_chat_queue")
data class PendingChatEntity(
    @PrimaryKey val localId: String,
    val roomId: String,
    val text: String,
    val replyToId: String,
    val replyToSnippet: String,
    val tradeCardJson: String,
    val createdAtMs: Long
)

@Dao
interface AccountCacheDao {
    @Query("SELECT * FROM account_cache WHERE uid = :uid LIMIT 1")
    suspend fun getSnapshot(uid: String): AccountCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshot(entity: AccountCacheEntity)

    @Query("DELETE FROM account_cache WHERE uid = :uid")
    suspend fun clearSnapshot(uid: String)
}

@Dao
interface PendingChatDao {
    @Query("SELECT * FROM pending_chat_queue ORDER BY createdAtMs ASC")
    suspend fun getAllPending(): List<PendingChatEntity>

    @Query("SELECT * FROM pending_chat_queue WHERE roomId = :roomId ORDER BY createdAtMs ASC")
    suspend fun getPendingForRoom(roomId: String): List<PendingChatEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(item: PendingChatEntity)

    @Query("DELETE FROM pending_chat_queue WHERE localId = :localId")
    suspend fun remove(localId: String)
}

@Database(
    entities = [AccountCacheEntity::class, PendingChatEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountCacheDao(): AccountCacheDao
    abstract fun pendingChatDao(): PendingChatDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "xakhilendra_pro_cache.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
