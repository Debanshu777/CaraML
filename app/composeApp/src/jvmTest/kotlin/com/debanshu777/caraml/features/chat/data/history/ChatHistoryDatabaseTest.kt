package com.debanshu777.caraml.features.chat.data.history

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatHistoryDatabaseTest {
    @Test
    fun versionOneUpgradePreservesLibraryAndAllowsMediaAlongsideTextAfterReopening() = runTest {
        val directory = Files.createTempDirectory("caraml-chat-v1").toFile()
        val path = directory.resolve(CHAT_HISTORY_FILE).absolutePath
        try {
            // Recreate the original Room schema independently of the current entities.
            BundledSQLiteDriver().open(path).use { db ->
                db.execSQL(
                    """
                    CREATE TABLE chat_thread (
                        id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, updated_at INTEGER NOT NULL,
                        pinned INTEGER NOT NULL, tags TEXT NOT NULL, title_source TEXT NOT NULL,
                        parent_id TEXT, branch_message_id TEXT
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX index_chat_thread_pinned_updated_at_id ON chat_thread(pinned, updated_at, id)")
                db.execSQL(
                    """
                    CREATE TABLE chat_message (
                        thread_id TEXT NOT NULL, position INTEGER NOT NULL, id TEXT NOT NULL, role TEXT NOT NULL,
                        text TEXT NOT NULL, delivery TEXT, PRIMARY KEY(thread_id, position),
                        FOREIGN KEY(thread_id) REFERENCES chat_thread(id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE UNIQUE INDEX index_chat_message_thread_id_id ON chat_message(thread_id, id)")
                db.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
                db.execSQL("INSERT INTO room_master_table VALUES(42, '94190da0d8159690d17ee1a6c4aa8b5c')")
                db.execSQL("INSERT INTO chat_thread VALUES('a','Renamed',1,1,'trip, ideas','manual',NULL,NULL)")
                db.execSQL("INSERT INTO chat_thread VALUES('b','Fork',2,0,'','prompt','a','q')")
                db.execSQL("INSERT INTO chat_message VALUES('a',0,'q','User','A train',NULL)")
                db.execSQL("INSERT INTO chat_message VALUES('a',1,'r','Assistant','10%_ off','Stopped')")
                db.execSQL("INSERT INTO chat_message VALUES('b',0,'fork-q','User','A night train',NULL)")
                db.execSQL("PRAGMA user_version = 1")
            }
            val parent = ChatThread("a", "Renamed", 1, pinned = true, tags = "trip, ideas", titleSource = "manual")
            val branch = ChatThread("b", "Fork", 2, parentId = "a", branchMessageId = "q")
            val image = ChatThread("image", "Train station", 3, mode = GenerationMode.Image)
            val video = ChatThread("video", "Train departing", 4, mode = GenerationMode.Video)
            val frames = StoredMessage("video", 1, "frames", "Assistant", "", "Complete", mediaCount = 16)
            withHistory(path) { dao ->
                assertEquals(listOf(parent, branch), dao.search("train").first())
                assertEquals(listOf(parent), dao.search("IDEAS").first())
                assertEquals(listOf(parent), dao.search("%_").first())
                assertEquals(
                    listOf(StoredMessage("a", 0, "q", "User", "A train"),
                        StoredMessage("a", 1, "r", "Assistant", "10%_ off", "Stopped")),
                    dao.messages("a"),
                )
                dao.save(image, listOf(frames.copy(threadId = image.id, id = "still", mediaCount = 1)))
                dao.save(video, listOf(frames))
                assertFailsWith<IllegalStateException> {
                    dao.save(parent.copy(mode = GenerationMode.Image), emptyList())
                }
            }
            withHistory(path) { dao ->
                assertEquals(listOf(parent, video, image, branch), dao.search("train").first())
                assertEquals(GenerationMode.Text, dao.thread("a")?.mode)
                assertEquals(1, dao.messages("image").single().mediaCount)
                assertEquals(listOf(frames), dao.messages("video"))
                dao.delete("a")
                assertTrue(dao.messages("a").isEmpty())
                assertEquals(branch, dao.thread("b"))
                assertEquals("fork-q", dao.messages("b").single().id)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun reopeningPreservesEditedMetadataAndOnlyReplacesSuppliedPositions() = runTest {
        val thread = ChatThread("a", "Original", 10)
        val question = StoredMessage("a", 0, "q", "user", "Why?")
        val answer = StoredMessage("a", 1, "r", "assistant", "Because", "complete")
        val directory = Files.createTempDirectory("caraml-chat-history").toFile()
        val path = directory.resolve(CHAT_HISTORY_FILE).absolutePath
        try {
            withHistory(path) { dao ->
                dao.save(thread, listOf(question, answer.copy(text = "Bec", delivery = "partial")))
                dao.rename("a", "Edited")
                dao.setPinned("a", true)
                dao.setTags("a", "work")
                dao.save(thread.copy(updatedAt = 20), listOf(answer))
                dao.save(thread, emptyList())
            }
            withHistory(path) { dao ->
                assertEquals(
                    thread.copy(title = "Edited", titleSource = "manual", pinned = true, tags = "work", updatedAt = 20),
                    dao.thread("a"),
                )
                assertEquals(listOf(question, answer), dao.messages("a"))
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun searchMatchesLiteralTextTagsAndTitlesOncePerChatAndSortsDeterministically() = runTest {
        withHistory { dao ->
            dao.save(ChatThread("a", "Travel", 1, pinned = true), emptyList())
            dao.save(ChatThread("b", "Ideas", 2, tags = "travel"), emptyList())
            dao.save(
                ChatThread("c", "Notes", 2),
                listOf(
                    StoredMessage("c", 0, "q", "user", "Travel 10%_ 東京"),
                    StoredMessage("c", 1, "r", "assistant", "TRAVEL"),
                ),
            )
            suspend fun ids(query: String) = dao.search(query).first().map { it.id }
            assertEquals(listOf("a", "c", "b"), ids(""))
            assertEquals(listOf("a", "c", "b"), ids("TrAvEl"))
            assertEquals(listOf("c"), ids("%_"))
            assertEquals(listOf("c"), ids("東京"))
            assertTrue(ids("' OR 1=1 --").isEmpty())
        }
    }

    @Test
    fun deletingAParentCascadesOnlyToItsOwnMessages() = runTest {
        withHistory { dao ->
            val message = StoredMessage("parent", 0, "turn", "user", "Question")
            val branch = ChatThread("child", "Fork", 2, parentId = "parent", branchMessageId = message.id)
            dao.save(ChatThread("parent", "Original", 1), listOf(message))
            dao.save(branch, listOf(message.copy(threadId = branch.id)))
            dao.delete("parent")
            assertNull(dao.thread("parent"))
            assertTrue(dao.messages("parent").isEmpty())
            assertEquals(branch, dao.thread("child"))
            assertEquals(listOf(message.copy(threadId = "child")), dao.messages("child"))
            assertEquals(listOf(branch), dao.search("question").first())
        }
    }

    @Test
    fun rejectsMessagesFromAnotherChatWithoutSavingAnyRows() = runTest {
        withHistory { dao ->
            val message = StoredMessage("a", 0, "turn", "user", "Question")
            assertFailsWith<IllegalArgumentException> {
                dao.save(ChatThread("a", "Original", 1), listOf(message, message.copy(threadId = "b")))
            }
            assertNull(dao.thread("a"))
            assertTrue(dao.messages("a").isEmpty())
        }
    }

    private suspend fun withHistory(path: String? = null, test: suspend (ChatHistoryDao) -> Unit) {
        val database = if (path == null) {
            Room.inMemoryDatabaseBuilder<ChatHistoryDatabase>().buildChatHistory()
        } else {
            openChatHistoryDatabase(path)
        }
        try {
            test(database.history())
        } finally {
            database.close()
        }
    }
}
