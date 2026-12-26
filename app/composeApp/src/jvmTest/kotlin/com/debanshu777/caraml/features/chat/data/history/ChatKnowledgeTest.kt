package com.debanshu777.caraml.features.chat.data.history

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.sdk.graph.GraphEdge
import com.debanshu777.caraml.sdk.graph.NodeId
import com.debanshu777.caraml.sdk.graph.RelationType
import com.debanshu777.caraml.sdk.graph.WordVectorEncoder
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatKnowledgeTest {
    @Test
    fun versionTwoUpgradeBuildsConnectionsBeforeSearchAndKeepsMediaAndLineageAfterReopen() = runTest {
        val directory = Files.createTempDirectory("caraml-chat-v2").toFile()
        val path = directory.resolve(CHAT_HISTORY_FILE).absolutePath
        val image = NodeId("conversation", "image")
        val branch = NodeId("conversation", "fork")
        val mint = NodeId("tag", "mint")
        val frames = StoredMessage("video", 1, "clip", "Assistant", "", "Complete", mediaCount = 16)
        try {
            // Schema and identity from the media-aware version 2 Room database.
            BundledSQLiteDriver().open(path).use { sql ->
                sql.execSQL(
                    """
                    CREATE TABLE chat_thread (
                        id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, updated_at INTEGER NOT NULL,
                        pinned INTEGER NOT NULL, tags TEXT NOT NULL, title_source TEXT NOT NULL,
                        parent_id TEXT, branch_message_id TEXT, mode TEXT NOT NULL DEFAULT 'Text'
                    )
                    """.trimIndent(),
                )
                sql.execSQL("CREATE INDEX index_chat_thread_pinned_updated_at_id ON chat_thread(pinned, updated_at, id)")
                sql.execSQL(
                    """
                    CREATE TABLE chat_message (
                        thread_id TEXT NOT NULL, position INTEGER NOT NULL, id TEXT NOT NULL, role TEXT NOT NULL,
                        text TEXT NOT NULL, delivery TEXT, media_count INTEGER, PRIMARY KEY(thread_id, position),
                        FOREIGN KEY(thread_id) REFERENCES chat_thread(id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                sql.execSQL("CREATE UNIQUE INDEX index_chat_message_thread_id_id ON chat_message(thread_id, id)")
                sql.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
                sql.execSQL("INSERT INTO room_master_table VALUES(42, '46ef3e6bcdf1d6a554eff5ac139fd1c9')")
                sql.execSQL("INSERT INTO chat_thread VALUES('image','Balcony',1,1,'MINT','manual',NULL,NULL,'Image')")
                sql.execSQL("INSERT INTO chat_message VALUES('image',0,'q','User','Grow basil indoors',NULL,NULL)")
                sql.execSQL("INSERT INTO chat_message VALUES('image',1,'still','Assistant','','Complete',1)")
                // Span more than one backfill batch, with the parent and child in different batches.
                repeat(12) {
                    sql.execSQL("INSERT INTO chat_thread VALUES('old-$it','-',0,0,'','prompt',NULL,NULL,'Text')")
                }
                sql.execSQL("INSERT INTO chat_thread VALUES('fork','Garden',2,0,'','prompt','image','q','Image')")
                sql.execSQL("INSERT INTO chat_message VALUES('fork',0,'edited','User','Mint garden plans',NULL,NULL)")
                sql.execSQL("INSERT INTO chat_thread VALUES('video','Leaves',3,0,'mint','prompt',NULL,NULL,'Video')")
                sql.execSQL("INSERT INTO chat_message VALUES('video',0,'p','User','Leaves in motion',NULL,NULL)")
                sql.execSQL("INSERT INTO chat_message VALUES('video',1,'clip','Assistant','','Complete',16)")
                sql.execSQL("INSERT INTO chat_thread VALUES('text','Grow basil indoors',4,0,'','prompt',NULL,NULL,'Text')")
                sql.execSQL("PRAGMA user_version = 2")
            }
            withDatabase(path) { db ->
                val dao = db.history()
                val connections = dao.connections("image").first()
                assertEquals(
                    listOf(LinkedChat("fork", "Garden", "Branch"), LinkedChat("video", "Leaves", "Shared tag · mint")),
                    connections.linked,
                )
                assertEquals(listOf("text"), connections.similar.map { it.id })
                val original = assertNotNull(dao.thread("image"))
                assertTrue(original.pinned && original.tagsManual && original.indexed)
                assertEquals(GenerationMode.Image, original.mode)
                assertEquals("manual", original.titleSource)
                assertEquals("MINT", original.tags)
                assertEquals("Grow basil indoors", original.summary)
                assertEquals(StoredMessage("image", 1, "still", "Assistant", "", "Complete", 1), dao.messages("image").last())
                val child = assertNotNull(dao.thread("fork"))
                assertEquals("image", child.parentId)
                assertEquals("q", child.branchMessageId)
                assertEquals("mint, garden, plans", child.tags)
                assertFalse(child.tagsManual)
                assertEquals(GenerationMode.Video, dao.thread("video")?.mode)
                assertEquals(frames, dao.messages("video").last())
                assertTrue(dao.search("").first().all { it.indexed })
            }
            withDatabase(path) { db ->
                val dao = db.history()
                val neighborhood = assertNotNull(db.graph().read(image))
                assertEquals(listOf(GraphEdge(image, RelationType("tagged"), mint)), neighborhood.outgoing)
                assertEquals(listOf(GraphEdge(branch, RelationType("branch"), image)), neighborhood.incoming)
                assertEquals("Original chat", dao.connections("fork").first().linked.first().reason)
                assertEquals(listOf("text"), dao.connections("image").first().similar.map { it.id })
                assertTrue("image" in db.matches("basil"))
                assertEquals(frames, dao.messages("video").last())
                dao.delete("image")
                assertNull(db.graph().read(image))
                assertNotNull(db.graph().read(mint))
                assertEquals("image", dao.thread("fork")?.parentId)
                assertEquals("edited", dao.messages("fork").single().id)
                assertEquals(listOf("video"), dao.connections("fork").first().linked.map { it.id })
                assertFalse("image" in db.matches("basil"))
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun summariesRefreshAfterTurnsAndManualFieldsSurviveEditsAndRetries() = runTest {
        withDatabase { db ->
            val dao = db.history()
            val thread = ChatThread("a", "Opening", 1)
            fun message(position: Int, text: String) = StoredMessage("a", position, "q$position", "User", text)
            dao.save(thread, listOf(message(0, "Hello!")))
            assertEquals("", dao.thread("a")?.summary)
            val answer = StoredMessage("a", 2, "r", "Assistant", "Use shade.", "Complete")
            dao.save(thread, listOf(message(1, "Water balcony basil"), answer))
            val first = assertNotNull(dao.thread("a"))
            assertTrue(first.summary.contains("Use shade."))
            assertTrue(first.tags.contains("basil"))
            dao.save(thread, listOf(message(3, "Plant oregano indoors")))
            assertTrue(assertNotNull(dao.thread("a")).summary.contains("oregano"))
            dao.save(thread, listOf(message(3, "Plant thyme indoors")))
            assertTrue(dao.search("oregano").first().isEmpty())
            dao.rename("a", "Manual title")
            dao.setSummary("a", "Private almanac 10%_")
            dao.setTags("a", "Spices")
            dao.save(thread, listOf(message(4, "Next question about mint")))
            for (term in listOf("MANUAL TITLE", "almanac", "Spices", "10%_", "next question")) {
                assertEquals("a", dao.search(term).first().single().id)
            }
            for (term in listOf("manual", "almanac", "spices")) {
                assertEquals(listOf("a"), db.matches(term))
            }
            dao.setTags("a", "")
            dao.setSummary("a", "")
            dao.save(thread, listOf(message(5, "Another question")))
            val edited = assertNotNull(dao.thread("a"))
            assertEquals("", edited.tags)
            assertEquals("", edited.summary)
            assertEquals("Manual title", edited.title)
            assertNull(db.graph().read(NodeId("tag", "spices")))
            assertTrue(db.matches("almanac").isEmpty())
        }
    }

    @Test
    fun sharedTagsAreReconciledWithoutOrphansOrDuplicateNeighbors() = runTest {
        withDatabase { db ->
            val dao = db.history()
            dao.save(ChatThread("a", "Kitchen", 1, tags = "Mint, tea"), emptyList())
            dao.save(ChatThread("b", "Garden", 2, tags = "mint, Tea"), emptyList())
            assertEquals("b", dao.connections("a").first().linked.single().id)
            dao.setTags("a", "coffee")
            assertTrue(dao.connections("b").first().linked.isEmpty())
            assertNotNull(db.graph().read(NodeId("tag", "mint")))
            dao.delete("b")
            assertNull(db.graph().read(NodeId("tag", "mint")))
            assertNull(db.graph().read(NodeId("tag", "tea")))
            assertNotNull(db.graph().read(NodeId("tag", "coffee")))
            dao.setTags("b", "revive")
            assertNull(db.graph().read(NodeId("conversation", "b")))
        }
    }

    @Test
    fun similarityRequiresMeaningfulOverlapEvenWhenCommonWordsHavePositiveCosine() = runTest {
        withDatabase { db ->
            val dao = db.history()
            dao.save(ChatThread("1", "Where do we meet for the Juniper field trip?", 1), emptyList())
            dao.save(ChatThread("2", "Where do we meet for the workshop?", 2), emptyList())
            dao.save(ChatThread("3", "Juniper field equipment", 3), emptyList())
            assertEquals(listOf("3"), dao.connections("1").first().similar.map { it.id })
        }
    }

    @Test
    fun searchReturnsTheWholeLibraryWhileSelectedChatResultsStayBounded() = runTest {
        withDatabase { db ->
            val dao = db.history()
            repeat(56) { dao.save(ChatThread("id-$it", "Herbs", it.toLong(), tags = "basil"), emptyList()) }
            val ids = (55 downTo 0).map { "id-$it" }
            assertEquals(ids, dao.search("").first().map { it.id })
            assertEquals(ids, dao.search("herbs").first().map { it.id })
            val connections = dao.connections("id-1").first()
            assertEquals(ids.take(16), connections.linked.map { it.id })
            assertTrue(connections.similar.size <= 5)
            assertTrue(connections.similar.none { it.id == "id-1" || it.id in ids.take(16) })
        }
    }

    private suspend fun ChatHistoryDatabase.matches(text: String): List<String> {
        val query = checkNotNull(WordVectorEncoder.encode(text))
        return vectors().nearest("conversation", WordVectorEncoder.space, query)
            .filter { it.similarity > 0.0 }.map { it.key.id }
    }

    private suspend fun withDatabase(path: String? = null, block: suspend (ChatHistoryDatabase) -> Unit) {
        val db = if (path == null) {
            Room.inMemoryDatabaseBuilder<ChatHistoryDatabase>().buildChatHistory()
        } else {
            openChatHistoryDatabase(path)
        }
        try {
            block(db)
        } finally {
            db.close()
        }
    }
}
