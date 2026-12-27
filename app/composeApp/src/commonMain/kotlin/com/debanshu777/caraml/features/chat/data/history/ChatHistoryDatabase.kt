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
import com.debanshu777.caraml.sdk.graph.GraphDao
import com.debanshu777.caraml.sdk.graph.GraphEdge
import com.debanshu777.caraml.sdk.graph.GraphNode
import com.debanshu777.caraml.sdk.graph.GraphVector
import com.debanshu777.caraml.sdk.graph.VectorDao
import com.debanshu777.caraml.sdk.graph.createGraphTablesV1
import com.debanshu777.caraml.sdk.graph.createVectorTableV1

@Entity(
    tableName = "chat_thread",
    indices = [Index(value = ["pinned", "updated_at", "id"]), Index(value = ["metadata_ready"])],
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
    @ColumnInfo(defaultValue = "''") val summary: String = "",
    @ColumnInfo(name = "tags_manual", defaultValue = "0") val tagsManual: Boolean = tags.isNotBlank(),
    @ColumnInfo(name = "summary_manual", defaultValue = "0") val summaryManual: Boolean = summary.isNotBlank(),
    @ColumnInfo(name = "metadata_ready", defaultValue = "0") val indexed: Boolean = false,
)

/** Only the visible transcript belongs here. Thinking, raw media and runtime metadata stay out. */
@Entity(
    tableName = "chat_message",
    primaryKeys = ["thread_id", "position"],
    indices = [Index(value = ["thread_id", "id"], unique = true), Index(value = ["source_chat_id"])],
    foreignKeys = [
        ForeignKey(
            entity = ChatThread::class,
            parentColumns = ["id"],
            childColumns = ["thread_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ChatThread::class,
            parentColumns = ["id"],
            childColumns = ["source_chat_id"],
            onDelete = ForeignKey.SET_NULL,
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
    @ColumnInfo(name = "source_chat_id") val sourceChatId: String? = null,
)

@Database(
    entities = [ChatThread::class, StoredMessage::class, GraphNode::class, GraphEdge::class, GraphVector::class],
    version = 4,
    exportSchema = false,
)
@ConstructedBy(ChatHistoryDatabaseConstructor::class)
abstract class ChatHistoryDatabase : RoomDatabase() {
    abstract fun history(): RoomChatHistoryDao
    abstract fun graph(): GraphDao
    abstract fun vectors(): VectorDao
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

private val CHAT_HISTORY_MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE chat_thread ADD COLUMN summary TEXT NOT NULL DEFAULT ''")
        connection.execSQL("ALTER TABLE chat_thread ADD COLUMN tags_manual INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE chat_thread ADD COLUMN summary_manual INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE chat_thread ADD COLUMN metadata_ready INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("CREATE INDEX index_chat_thread_metadata_ready ON chat_thread(metadata_ready)")
        // Earlier versions only stored user-entered tags, with no record of an explicit clear.
        connection.execSQL("UPDATE chat_thread SET tags_manual = 1 WHERE trim(tags) != ''")
        createGraphTablesV1(connection)
        createVectorTableV1(connection)
    }
}

private val CHAT_HISTORY_MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "ALTER TABLE chat_message ADD COLUMN source_chat_id TEXT REFERENCES chat_thread(id) ON DELETE SET NULL",
        )
        connection.execSQL("CREATE INDEX index_chat_message_source_chat_id ON chat_message(source_chat_id)")
    }
}

// History is user content. Never rebuild it destructively like a disposable model cache.
internal fun RoomDatabase.Builder<ChatHistoryDatabase>.buildChatHistory(): ChatHistoryDatabase =
    setDriver(BundledSQLiteDriver())
        .addMigrations(CHAT_HISTORY_MIGRATION_1_2, CHAT_HISTORY_MIGRATION_2_3, CHAT_HISTORY_MIGRATION_3_4)
        .build()
