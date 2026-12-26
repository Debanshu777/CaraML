package com.debanshu777.caraml.features.chat.data.history

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.sdk.graph.GraphEdge
import com.debanshu777.caraml.sdk.graph.GraphNode
import com.debanshu777.caraml.sdk.graph.NodeId
import com.debanshu777.caraml.sdk.graph.RelationType
import com.debanshu777.caraml.sdk.graph.TextVectorEncoder
import com.debanshu777.caraml.sdk.graph.WordVectorEncoder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.yield

interface ChatHistoryDao {
    /** Append or finish supplied positions without replacing manual metadata, pin or mode. */
    suspend fun save(thread: ChatThread, messages: List<StoredMessage>)
    suspend fun thread(id: String): ChatThread?
    suspend fun messages(id: String): List<StoredMessage>
    suspend fun recall(query: String, excludeId: String): ChatRecall? = null
    fun references(ids: List<String>): Flow<List<ChatReference>> = flowOf(emptyList())
    fun search(query: String): Flow<List<ChatThread>>
    fun connections(id: String): Flow<ChatConnections>
    suspend fun rename(id: String, title: String)
    suspend fun setPinned(id: String, pinned: Boolean)
    suspend fun setTags(id: String, tags: String)
    suspend fun setSummary(id: String, summary: String)
    suspend fun delete(id: String)
}

private fun conversationKey(id: String) = NodeId("conversation", id)
private fun ChatThread.vectorText() = listOf(title, summary, tags).joinToString("\n")
private val tagged = RelationType("tagged")
private val branch = RelationType("branch")
private val reference = RelationType("reference")

@OptIn(ExperimentalCoroutinesApi::class)
@Dao
abstract class RoomChatHistoryDao(private val db: ChatHistoryDatabase) : ChatHistoryDao {
    private val encoder: TextVectorEncoder = WordVectorEncoder

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertThread(thread: ChatThread): Long

    @Update
    protected abstract suspend fun updateThread(thread: ChatThread)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun writeMessages(messages: List<StoredMessage>)

    @Transaction
    override suspend fun save(thread: ChatThread, messages: List<StoredMessage>) {
        require(messages.all { it.threadId == thread.id && it.position >= 0 })
        val inserted = insertThread(thread) != -1L
        val current = if (inserted) thread else checkNotNull(this.thread(thread.id))
        check(current.mode == thread.mode)
        // A source may have been deleted between generation and saving the turn.
        val requested = messages.mapNotNull { it.sourceChatId }.distinct()
        if (requested.isEmpty()) {
            writeMessages(messages)
        } else {
            val valid = if (current.mode == GenerationMode.Text) {
                requested.chunked(500).flatMap { textSources(it, current.id) }.toSet()
            } else emptySet()
            writeMessages(messages.map {
                if (it.sourceChatId == null || it.sourceChatId in valid) it else it.copy(sourceChatId = null)
            })
        }
        refresh(current.copy(updatedAt = maxOf(current.updatedAt, thread.updatedAt)))
    }

    @Query("SELECT * FROM chat_thread WHERE id = :id")
    abstract override suspend fun thread(id: String): ChatThread?

    @Query("SELECT * FROM chat_message WHERE thread_id = :id ORDER BY position")
    abstract override suspend fun messages(id: String): List<StoredMessage>

    @Query("SELECT id FROM chat_thread WHERE id IN (:ids) AND id != :excludeId AND mode = 'Text'")
    protected abstract suspend fun textSources(ids: List<String>, excludeId: String): List<String>

    @Query("SELECT DISTINCT source_chat_id FROM chat_message WHERE thread_id = :id AND source_chat_id IS NOT NULL")
    protected abstract suspend fun sourceIds(id: String): List<String>

    @Query(
        """
        SELECT source_id AS followUpId, target_id AS sourceId FROM graph_edge
        WHERE source_kind = 'conversation' AND target_kind = 'conversation' AND type = 'reference'
          AND source_id IN (:ids) AND target_id IN (:ids)
        ORDER BY source_id, target_id
        """,
    )
    protected abstract fun visibleReferences(ids: List<String>): Flow<List<ChatReference>>

    override fun references(ids: List<String>): Flow<List<ChatReference>> =
        if (ids.isEmpty()) flowOf(emptyList()) else visibleReferences(ids.take(96))

    @Query(
        """
        SELECT role, substr(text, 1, 512) AS text FROM chat_message
        WHERE thread_id = :id AND (lower(role) = 'user' OR
            (lower(role) = 'assistant' AND lower(delivery) IN ('complete', 'tokenlimit', 'contextlimit')))
        ORDER BY position DESC LIMIT 8
        """,
    )
    protected abstract suspend fun excerpts(id: String): List<ChatExcerpt>

    private suspend fun refresh(row: ChatThread) {
        val metadata = deriveMetadata(excerpts(row.id))
        publish(
            row.copy(
                summary = if (row.summaryManual) row.summary else metadata.summary,
                tags = if (row.tagsManual) row.tags else metadata.tags,
                indexed = true,
            ),
        )
    }

    // Commit the thread, its tag memberships, branch and word vector together.
    private suspend fun publish(row: ChatThread) {
        updateThread(row)
        val key = conversationKey(row.id)
        val tags = row.tags.split(',').map { it.trim().lowercase() }.filter(String::isNotBlank)
            .distinct().take(16).map { NodeId("tag", it) }
        val parent = row.parentId?.let { thread(it) }?.let { conversationKey(it.id) }
        val previous = tagIds(row.id)
        val sources = sourceIds(row.id).map(::conversationKey)
        clearMemberships(row.id)
        db.graph().write(
            nodes = (listOfNotNull(key, parent) + tags + sources).map { GraphNode(it) },
            edges = tags.map { GraphEdge(key, tagged, it) } +
                listOfNotNull(parent?.let { GraphEdge(key, branch, it) }) +
                sources.map { GraphEdge(key, reference, it) },
        )
        if (previous.isNotEmpty()) pruneTags(previous)
        val vector = encoder.encode(row.vectorText())
        if (vector == null) db.vectors().remove(key) else db.vectors().put(key, encoder.space, vector)
    }

    @Query("SELECT target_id FROM graph_edge WHERE source_kind = 'conversation' AND source_id = :id AND type = 'tagged' AND target_kind = 'tag'")
    protected abstract suspend fun tagIds(id: String): List<String>

    @Query("DELETE FROM graph_edge WHERE source_kind = 'conversation' AND source_id = :id AND type IN ('tagged', 'reference')")
    protected abstract suspend fun clearMemberships(id: String)

    @Query(
        """
        DELETE FROM graph_node WHERE kind = 'tag' AND id IN (:ids)
        AND NOT EXISTS (SELECT 1 FROM graph_edge WHERE target_kind = 'tag' AND target_id = graph_node.id)
        """,
    )
    protected abstract suspend fun pruneTags(ids: List<String>)

    @Query("SELECT * FROM chat_thread WHERE metadata_ready = 0 LIMIT 12")
    protected abstract suspend fun pending(): List<ChatThread>

    @Transaction
    protected open suspend fun backfillBatch(): Boolean {
        val rows = pending()
        rows.forEach { refresh(it) }
        return rows.size == 12
    }

    // Any lookup can be the first read after an upgrade. A cancelled read resumes
    // from the remaining rows next time, without replaying already committed batches.
    private suspend fun backfill() {
        while (backfillBatch()) yield()
    }

    // INSTR keeps %, _ and punctuation literal. Fetch full transcripts only on explicit open.
    @Query(
        """
        SELECT * FROM chat_thread t
        WHERE :query = ''
           OR instr(lower(t.title), lower(:query)) > 0
           OR instr(lower(t.summary), lower(:query)) > 0
           OR instr(lower(t.tags), lower(:query)) > 0
           OR EXISTS (
                SELECT 1 FROM chat_message m
                WHERE m.thread_id = t.id AND instr(lower(m.text), lower(:query)) > 0
           )
        ORDER BY t.pinned DESC, t.updated_at DESC, t.id DESC
        """,
    )
    protected abstract fun literal(query: String): Flow<List<ChatThread>>

    override fun search(query: String): Flow<List<ChatThread>> = literal(query).onStart { backfill() }

    @Query("SELECT * FROM chat_thread WHERE id IN (:ids)")
    protected abstract suspend fun byIds(ids: List<String>): List<ChatThread>

    override suspend fun recall(query: String, excludeId: String): ChatRecall? {
        val question = query.take(2048)
        val terms = recallTerms(question)
        if (terms.size < 2) return null
        val names = recallNames(question, terms)
        val vector = encoder.encode(terms.joinToString(" ")) ?: return null
        backfill()
        val ids = db.vectors().nearest("conversation", encoder.space, vector, limit = 12, excludeId = excludeId)
            .filter { it.similarity > 0.0 }.map { it.key.id }
        if (ids.isEmpty()) return null
        val sources = byIds(ids).filter { it.mode == GenerationMode.Text }.associateBy { it.id }
        for (id in ids) {
            val source = sources[id] ?: continue
            val match = recallFact(terms, names, source, excerpts(id)) ?: continue
            if (thread(id) != null) return match
        }
        return null
    }

    private suspend fun similar(source: ChatThread, links: List<LinkedChat>): List<ChatThread> {
        val query = encoder.encode(source.vectorText()) ?: return emptyList()
        val terms = recallTerms(source.vectorText())
        val ids = db.vectors().nearest("conversation", encoder.space, query, links.size + 12, source.id)
            .filter { it.similarity > 0.0 }
            .map { it.key.id }
            .filterNot { id -> links.any { it.id == id } }
        if (ids.isEmpty()) return emptyList()
        val rows = byIds(ids).associateBy { it.id }
        // Weak positive scores also occur from common words and signed hash collisions.
        return ids.asSequence().mapNotNull(rows::get)
            .filter { other -> recallTerms(other.vectorText()).count { it in terms } >= 2 }
            .take(5).toList()
    }

    @Query(
        """
        WITH neighbors AS (
            SELECT b.source_id AS chat, 'Shared tag · ' || a.target_id AS reason, 1 AS priority
            FROM graph_edge a JOIN graph_edge b
              ON b.target_kind = 'tag' AND b.target_id = a.target_id AND b.type = 'tagged'
             AND b.source_kind = 'conversation'
            WHERE a.source_kind = 'conversation' AND a.source_id = :id AND a.type = 'tagged'
              AND a.target_kind = 'tag' AND b.source_id != :id
            UNION ALL
            SELECT target_id, 'Original chat', 0 FROM graph_edge
            WHERE source_kind = 'conversation' AND source_id = :id AND type = 'branch' AND target_kind = 'conversation'
            UNION ALL
            SELECT source_id, 'Branch', 0 FROM graph_edge
            WHERE target_kind = 'conversation' AND target_id = :id AND type = 'branch' AND source_kind = 'conversation'
            UNION ALL
            SELECT target_id, 'Source chat', 0 FROM graph_edge
            WHERE source_kind = 'conversation' AND source_id = :id AND type = 'reference' AND target_kind = 'conversation'
            UNION ALL
            SELECT source_id, 'Follow-up', 0 FROM graph_edge
            WHERE target_kind = 'conversation' AND target_id = :id AND type = 'reference' AND source_kind = 'conversation'
        )
        SELECT t.id, t.title, COALESCE(MIN(CASE WHEN n.priority = 0 THEN n.reason END), MIN(n.reason)) AS reason
        FROM neighbors n JOIN chat_thread t ON t.id = n.chat
        GROUP BY t.id ORDER BY MIN(n.priority), t.updated_at DESC, t.id LIMIT 16
        """,
    )
    protected abstract fun linked(id: String): Flow<List<LinkedChat>>

    override fun connections(id: String): Flow<ChatConnections> = linked(id)
        .onStart { backfill() }
        .mapLatest { links ->
            ChatConnections(links, thread(id)?.let { similar(it, links) }.orEmpty())
        }

    @Transaction
    override suspend fun rename(id: String, title: String) {
        thread(id)?.let { publish(it.copy(title = title, titleSource = "manual")) }
    }

    @Query("UPDATE chat_thread SET pinned = :pinned WHERE id = :id")
    abstract override suspend fun setPinned(id: String, pinned: Boolean)

    @Transaction
    override suspend fun setTags(id: String, tags: String) {
        thread(id)?.let { publish(it.copy(tags = tags, tagsManual = true)) }
    }

    @Transaction
    override suspend fun setSummary(id: String, summary: String) {
        thread(id)?.let { publish(it.copy(summary = summary, summaryManual = true)) }
    }

    @Query("DELETE FROM chat_thread WHERE id = :id")
    protected abstract suspend fun removeThread(id: String)

    @Transaction
    override suspend fun delete(id: String) {
        val previous = tagIds(id)
        db.graph().deleteNode(conversationKey(id))
        if (previous.isNotEmpty()) pruneTags(previous)
        removeThread(id)
    }
}
