package com.example.data.vault

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "saved_chat_sessions")
data class SavedChatSessionEntity(
    @PrimaryKey val roomId: String,
    val returnCode: String,
    val region: String,
    val language: String,
    val topic: String,
    val startedAtMillis: Long,
    val updatedAtMillis: Long,
    val durationSeconds: Long,
    val messageCount: Int,
    val encryptedPreview: String,
    val previewIv: String,
)

@Entity(
    tableName = "saved_chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = SavedChatSessionEntity::class,
            parentColumns = ["roomId"],
            childColumns = ["roomId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["roomId"])]
)
data class SavedChatMessageEntity(
    @PrimaryKey val messageId: String,
    val roomId: String,
    val senderId: String,
    val isMine: Boolean,
    val kind: String,
    val encryptedBody: String,
    val bodyIv: String,
    val createdAtMillis: Long,
)

@Dao
interface ChatVaultDao {
    @Query("SELECT * FROM saved_chat_sessions ORDER BY updatedAtMillis DESC")
    fun observeAllSessions(): Flow<List<SavedChatSessionEntity>>

    @Query("SELECT * FROM saved_chat_messages WHERE roomId = :roomId ORDER BY createdAtMillis ASC")
    fun observeMessagesForSession(roomId: String): Flow<List<SavedChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: SavedChatSessionEntity)

    @Query(
        """
        UPDATE saved_chat_sessions
        SET updatedAtMillis = :updatedAtMillis,
            durationSeconds = :durationSeconds,
            messageCount = :messageCount,
            encryptedPreview = :encryptedPreview,
            previewIv = :previewIv
        WHERE roomId = :roomId
        """
    )
    suspend fun updateSessionSummary(
        roomId: String,
        updatedAtMillis: Long,
        durationSeconds: Long,
        messageCount: Int,
        encryptedPreview: String,
        previewIv: String,
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: SavedChatMessageEntity)

    @Query("DELETE FROM saved_chat_sessions WHERE roomId = :roomId")
    suspend fun deleteSessionById(roomId: String)

    @Query("DELETE FROM saved_chat_sessions")
    suspend fun deleteAllSessions()
}

@Database(
    entities = [SavedChatSessionEntity::class, SavedChatMessageEntity::class],
    version = 1,
    exportSchema = false
)
abstract class TalkStrangesDatabase : RoomDatabase() {
    abstract fun chatVaultDao(): ChatVaultDao

    companion object {
        @Volatile
        private var INSTANCE: TalkStrangesDatabase? = null

        fun getInstance(context: Context): TalkStrangesDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TalkStrangesDatabase::class.java,
                    "talk_stranges_secure_vault.db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
