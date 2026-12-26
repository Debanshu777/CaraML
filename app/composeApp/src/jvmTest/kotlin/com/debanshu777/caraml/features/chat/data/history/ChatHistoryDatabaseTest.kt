package com.debanshu777.caraml.features.chat.data.history

import androidx.room.Room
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
