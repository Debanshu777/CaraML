package com.debanshu777.caraml.features.chat.data.history

import androidx.room.ColumnInfo
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.debanshu777.caraml.features.chat.domain.GenerationMode

@Entity(
    tableName = "chat_thread",
    indices = [Index(value = ["pinned", "updated_at", "id"])],
)
data class ChatThread(
    @PrimaryKey val id: String,
    val title: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    val pinned: Boolean = false,
    val tags: String = "",
    @ColumnInfo(name = "title_source") val titleSource: String = "prompt",
    // Lineage is informational. A branch owns its copied turns even after its parent is removed.
    @ColumnInfo(name = "parent_id") val parentId: String? = null,
    @ColumnInfo(name = "branch_message_id") val branchMessageId: String? = null,
    @ColumnInfo(defaultValue = "'Text'") val mode: GenerationMode = GenerationMode.Text,
)

/** Only the visible transcript belongs here. Thinking, raw media and runtime metadata stay out. */
@Entity(
    tableName = "chat_message",
    primaryKeys = ["thread_id", "position"],
    indices = [Index(value = ["thread_id", "id"], unique = true)],
    foreignKeys = [
        ForeignKey(
            entity = ChatThread::class,
            parentColumns = ["id"],
            childColumns = ["thread_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class StoredMessage(
    @ColumnInfo(name = "thread_id") val threadId: String,
    val position: Int,
    val id: String,
    val role: String,
    val text: String,
    val delivery: String? = null,
    // Files are addressed by (thread ID, message ID, frame index) within private app storage.
    // An image has one file. A null count means this turn has no saved media.
    @ColumnInfo(name = "media_count") val mediaCount: Int? = null,
)

@Database(entities = [ChatThread::class, StoredMessage::class], version = 2, exportSchema = false)
@ConstructedBy(ChatHistoryDatabaseConstructor::class)
abstract class ChatHistoryDatabase : RoomDatabase() {
    abstract fun history(): RoomChatHistoryDao
}

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object ChatHistoryDatabaseConstructor : RoomDatabaseConstructor<ChatHistoryDatabase> {
    override fun initialize(): ChatHistoryDatabase
}

internal const val CHAT_HISTORY_FILE = "chat_history.db"

private val CHAT_HISTORY_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE chat_thread ADD COLUMN mode TEXT NOT NULL DEFAULT 'Text'")
        connection.execSQL("ALTER TABLE chat_message ADD COLUMN media_count INTEGER")
    }
}

// History is user content. Never rebuild it destructively like a disposable model cache.
internal fun RoomDatabase.Builder<ChatHistoryDatabase>.buildChatHistory(): ChatHistoryDatabase =
    setDriver(BundledSQLiteDriver()).addMigrations(CHAT_HISTORY_MIGRATION_1_2).build()
