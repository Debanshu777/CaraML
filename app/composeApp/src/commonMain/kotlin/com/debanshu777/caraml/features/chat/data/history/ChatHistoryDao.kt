package com.debanshu777.caraml.features.chat.data.history

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import kotlinx.coroutines.flow.Flow

interface ChatHistoryDao {
    /** Append or finish the supplied positions without overwriting a user's title, tags or pin. */
    suspend fun save(thread: ChatThread, messages: List<StoredMessage>)
    suspend fun thread(id: String): ChatThread?
    suspend fun messages(id: String): List<StoredMessage>
    fun search(query: String): Flow<List<ChatThread>>
    suspend fun rename(id: String, title: String)
    suspend fun setPinned(id: String, pinned: Boolean)
    suspend fun setTags(id: String, tags: String)
    suspend fun delete(id: String)
}

@Dao
abstract class RoomChatHistoryDao : ChatHistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertThread(thread: ChatThread): Long

    @Query("UPDATE chat_thread SET updated_at = MAX(updated_at, :updatedAt) WHERE id = :id AND mode = :mode")
    protected abstract suspend fun touch(id: String, updatedAt: Long, mode: GenerationMode): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun writeMessages(messages: List<StoredMessage>)

    @Transaction
    override suspend fun save(thread: ChatThread, messages: List<StoredMessage>) {
        require(messages.all { it.threadId == thread.id && it.position >= 0 })
        if (insertThread(thread) == -1L) check(touch(thread.id, thread.updatedAt, thread.mode) == 1)
        writeMessages(messages)
    }

    @Query("SELECT * FROM chat_thread WHERE id = :id")
    abstract override suspend fun thread(id: String): ChatThread?

    @Query("SELECT * FROM chat_message WHERE thread_id = :id ORDER BY position")
    abstract override suspend fun messages(id: String): List<StoredMessage>

    // INSTR treats search text literally, including percent and underscore. Only load matching
    // thread metadata here. Fetch the transcript when the user opens a result.
    @Query(
        """
        SELECT * FROM chat_thread t
        WHERE :query = ''
           OR instr(lower(t.title), lower(:query)) > 0
           OR instr(lower(t.tags), lower(:query)) > 0
           OR EXISTS (
                SELECT 1 FROM chat_message m
                WHERE m.thread_id = t.id AND instr(lower(m.text), lower(:query)) > 0
           )
        ORDER BY t.pinned DESC, t.updated_at DESC, t.id DESC
        """,
    )
    abstract override fun search(query: String): Flow<List<ChatThread>>

    @Query("UPDATE chat_thread SET title = :title, title_source = 'manual' WHERE id = :id")
    abstract override suspend fun rename(id: String, title: String)

    @Query("UPDATE chat_thread SET pinned = :pinned WHERE id = :id")
    abstract override suspend fun setPinned(id: String, pinned: Boolean)

    @Query("UPDATE chat_thread SET tags = :tags WHERE id = :id")
    abstract override suspend fun setTags(id: String, tags: String)

    @Query("DELETE FROM chat_thread WHERE id = :id")
    abstract override suspend fun delete(id: String)
}
