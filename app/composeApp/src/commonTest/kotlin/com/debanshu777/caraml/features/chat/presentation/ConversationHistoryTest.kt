package com.debanshu777.caraml.features.chat.presentation

import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.data.history.ChatConnections
import com.debanshu777.caraml.features.chat.data.history.ChatHistoryDao
import com.debanshu777.caraml.features.chat.data.history.ChatRecall
import com.debanshu777.caraml.features.chat.data.history.ChatReference
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.data.history.LinkedChat
import com.debanshu777.caraml.features.chat.data.history.StoredMessage
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationHistoryTest {
    private fun turn(text: String) = persistentListOf(
        ChatMessage(role = MessageRole.User, text = text),
        ChatMessage(role = MessageRole.Assistant, text = "Answer", thinking = "private", delivery = MessageDelivery.Complete),
    )

    @Test
    fun lookupExcludesThisChatAndBypassesPrivateOrMediaSessions() = runTest {
        val source = ChatRecall("source", "Rover project", "Our rover project codename is Juniper.")
        val excluded = mutableListOf<String>()
        val dao = object : ChatHistoryDao by RecordingHistory() {
            override suspend fun recall(query: String, excludeId: String): ChatRecall? {
                excluded += excludeId
                return if (query == "self") source.copy(id = excludeId) else source
            }
        }
        var accesses = 0
        val history = ConversationHistory(backgroundScope, StandardTestDispatcher(testScheduler), { accesses++; dao }) {}
        val chatId = history.active.value.id
        assertEquals(source, history.recall("Our rover project"))
        assertNull(history.recall("self"))
        history.new(temporary = true)
        assertNull(history.recall("Our rover project"))
        history.switchMode(GenerationMode.Image, persistentListOf())
        assertNull(history.recall("Our rover project"))
        history.switchMode(GenerationMode.Video, persistentListOf())
        assertNull(history.recall("Our rover project"))
        assertEquals(listOf(chatId, chatId), excluded)
        assertEquals(2, accesses)
    }

    @Test
    fun successfulReplySourcesSurviveSaveRetryReopeningAndBranching() = runTest {
        val dao = RecordingHistory()
        val answer = turn("Rover").last().copy(sourceChatId = "source")
        var visible = turn("Rover").set(1, answer).addAll(turn("Edit"))
        val history = ConversationHistory(backgroundScope, StandardTestDispatcher(testScheduler), { dao }) { visible = it }
        val original = history.active.value.id
        dao.fail = true
        history.record(visible)
        runCurrent()
        dao.fail = false
        assertNotNull(history.error.value?.retry).invoke()
        runCurrent()
        assertEquals("source", dao.messages(original)[1].sourceChatId)
        history.new()
        history.open(original)
        runCurrent()
        assertEquals("source", visible[1].sourceChatId)
        history.branch(visible, visible[2].id)
        runCurrent()
        assertEquals("source", visible.last().sourceChatId)
        history.record(visible.addAll(turn("Changed")))
        runCurrent()
        assertEquals("source", dao.messages(history.active.value.id)[1].sourceChatId)
        history.switchMode(GenerationMode.Image, visible)
        history.delete("source")
        runCurrent()
        history.switchMode(GenerationMode.Text, visible)
        assertNull(visible[1].sourceChatId)
    }

    @Test
    fun graphReferencesAreReadOnlyWhenCollectedAndSkipEmptyIds() = runTest {
        val expected = listOf(ChatReference("follow-up", "source"))
        var reads = 0
        val dao = object : ChatHistoryDao by RecordingHistory() {
            override fun references(ids: List<String>) = flowOf(expected).also {
                assertEquals(listOf("follow-up", "source"), ids)
            }
        }
        val history = ConversationHistory(backgroundScope, StandardTestDispatcher(testScheduler), { reads++; dao }) {}
        val graph = history.references(listOf("follow-up", "source"))
        assertTrue(history.references(emptyList()).first().isEmpty())
        assertEquals(0, reads)
        assertEquals(expected, graph.first())
        assertEquals(1, reads)
    }

    @Test
    fun sidebarResultsStayIndependentOfLibrarySearch() = runTest {
        val image = ChatThread("image", "Artwork", 2, mode = GenerationMode.Image)
        val text = ChatThread("text", "Notes", 1)
        val dao = object : ChatHistoryDao by RecordingHistory() {
            override fun search(query: String) = flowOf(listOf(image, text).filter { query in it.title })
        }
        val history = ConversationHistory(backgroundScope, StandardTestDispatcher(testScheduler), { dao }) {}
        history.search("Notes")
        assertEquals(listOf(text), history.threads.first { it.isNotEmpty() })
        assertEquals(listOf(image, text), history.recent.first { it.isNotEmpty() })
        assertEquals("Notes", history.query.value)
    }

    @Test
    fun summaryEditsFollowQueuedSavesAndConnectionsUseTheSelectedChat() = runTest {
        val related = ChatThread("video", "Waves", 3, mode = GenerationMode.Video)
        val expected = ChatConnections(listOf(LinkedChat("parent", "Lake", "Original chat")), listOf(related))
        val dao = object : ChatHistoryDao by RecordingHistory() {
            var selected: String? = null
            override fun connections(id: String) = flowOf(expected).also { selected = id }
        }
        val history = ConversationHistory(backgroundScope, StandardTestDispatcher(testScheduler), { dao }) {}
        val id = history.active.value.id
        history.record(turn("Lake"))
        history.setSummary(id, "  A still morning  ")
        history.new()
        runCurrent()
        assertEquals("A still morning", dao.thread(id)?.summary)
        assertEquals(expected, history.connections(id).first())
        assertEquals(id, dao.selected)
        assertNull(history.error.value)
    }

    @Test
    fun pendingWritesKeepTheirModeAndDeletingAPausedSessionCannotResurrectItsMessages() = runTest {
        val dao = RecordingHistory()
        var visible = turn("text")
        val history = ConversationHistory(backgroundScope, StandardTestDispatcher(testScheduler), { dao }) { visible = it }
        val text = history.active.value
        dao.gate = CompletableDeferred()
        history.record(visible)
        runCurrent()
        history.switchMode(GenerationMode.Video, visible)
        assertTrue(visible.isEmpty())
        val video = history.active.value
        visible = turn("video")
        history.record(visible)
        history.switchMode(GenerationMode.Text, visible)
        assertEquals(text, history.active.value)
        visible = visible.addAll(turn("continue"))
        history.record(visible)
        dao.gate?.complete(Unit)
        runCurrent()
        assertEquals(listOf(2, 2, 2), dao.batchSizes)
        assertEquals(listOf("text", "Answer", "continue", "Answer"), dao.messages(text.id).map { it.text })
        assertEquals(GenerationMode.Video, dao.thread(video.id)?.mode)
        history.delete(video.id)
        runCurrent()
        assertEquals(text, history.active.value)
        history.switchMode(GenerationMode.Video, visible)
        assertNotEquals(video.id, history.active.value.id)
        assertTrue(visible.isEmpty())
        assertNull(dao.thread(video.id))
    }

    @Test
    fun incognitoInMediaModesNeverResolvesStorageOrMovesIntoTheNextSession() = runTest {
        var visible = persistentListOf<ChatMessage>()
        val history = ConversationHistory(backgroundScope, StandardTestDispatcher(testScheduler), { error("Room accessed") }) {
            visible = it
        }
        for (mode in listOf(GenerationMode.Image, GenerationMode.Video)) {
            history.switchMode(mode, visible)
            history.new(temporary = true)
            val incognito = history.active.value
            assertEquals(mode, incognito.mode)
            visible = turn("private")
            history.record(visible)
            history.switchMode(GenerationMode.Text, visible)
            assertTrue(visible.isEmpty())
            assertTrue(history.isTemporary(mode))
            assertFalse(history.isTemporary(GenerationMode.Text))
            history.switchMode(mode, visible)
            assertEquals(incognito, history.active.value)
            assertEquals("private", visible.first().text)
            history.new()
            assertFalse(history.isTemporary(mode))
            assertNotEquals(incognito.id, history.active.value.id)
            assertEquals(mode, history.active.value.mode)
            assertTrue(visible.isEmpty())
        }
        runCurrent()
        assertNull(history.error.value)
    }

    @Test
    fun editCopiesOnlyThePrecedingVisibleTurnsAndGivesTheBranchItsOwnIdentity() = runTest {
        val dao = RecordingHistory()
        var visible = turn("first").addAll(turn("edit me"))
        val original = visible
        val library = ConversationHistory(backgroundScope, StandardTestDispatcher(testScheduler), { dao }) { visible = it }
        val parent = library.active.value.id
        library.record(visible)
        library.branch(visible, visible[2].id)
        runCurrent()
        val child = library.active.value
        assertNotEquals(parent, child.id)
        assertEquals("edit me", child.initialDraft)
        assertEquals(2, visible.size)
        assertNull(visible.last().thinking)
        assertNotEquals(original.first().id, visible.first().id)
        assertNull(dao.thread(child.id))
        library.submitted()
        library.record(visible.addAll(turn("edited")))
        library.open(parent)
        runCurrent()
        assertEquals(original.map { it.id }, visible.map { it.id })
        assertNull(visible.last().thinking)
        assertEquals("edit me", visible[2].text)
        assertEquals(parent, dao.thread(child.id)?.parentId)
        assertEquals(original[2].id, dao.thread(child.id)?.branchMessageId)
        assertEquals("edited", dao.thread(child.id)?.title)
        assertEquals("edited", dao.messages(child.id)[2].text)
        assertEquals(4, dao.messages(parent).size)
    }

    @Test
    fun freshChatsSaveByDefaultAndIncognitoIsNeverBackfilled() = runTest {
        val dao = RecordingHistory()
        val library = ConversationHistory(backgroundScope, StandardTestDispatcher(testScheduler), { dao }) {}
        val first = library.active.value
        assertEquals(false, first.temporary)
        library.record(turn("First"))
        runCurrent()
        library.new(temporary = true)
        val privateId = library.active.value.id
        library.record(turn("Do not save"))
        library.new()
        val next = library.active.value
        assertEquals(false, next.temporary)
        library.record(turn("Next"))
        runCurrent()
        assertEquals("First", dao.thread(first.id)?.title)
        assertNull(dao.thread(privateId))
        assertTrue(dao.messages(privateId).isEmpty())
        assertEquals("Next", dao.thread(next.id)?.title)
    }

    @Test
    fun temporaryChatAndItsBranchNeverResolveStorage() = runTest {
        val library = ConversationHistory(backgroundScope, StandardTestDispatcher(testScheduler), { error("Room accessed") }) {}
        library.new(true)
        val first = library.active.value.id
        val messages = turn("temporary")
        library.record(messages)
        library.branch(messages, messages.first().id)
        runCurrent()
        assertTrue(library.active.value.temporary)
        assertNotEquals(first, library.active.value.id)
        library.record(turn("edited"))
        runCurrent()
        assertNull(library.error.value)
    }

    @Test
    fun retryWritesTheFailedTurnOnlyOnce() = runTest {
        val dao = RecordingHistory()
        val library = ConversationHistory(backgroundScope, StandardTestDispatcher(testScheduler), { dao }) {}
        dao.fail = true
        library.record(turn("keep me"))
        runCurrent()
        val retry = assertNotNull(library.error.value?.retry)
        dao.fail = false
        retry()
        retry()
        runCurrent()
        assertNull(library.error.value)
        assertEquals(listOf(2), dao.batchSizes)
        assertEquals("keep me", dao.messages(library.active.value.id).first().text)
    }

    @Test
    fun failedWriteRetriesMissingRowsAndDeleteWaitsForPendingSave() = runTest {
        val dao = RecordingHistory()
        val library = ConversationHistory(backgroundScope, StandardTestDispatcher(testScheduler), { dao }) {}
        val id = library.active.value.id
        dao.fail = true
        library.record(turn("first"))
        runCurrent()
        assertNotNull(library.error.value)
        dao.fail = false
        library.clearError()
        val two = turn("first").addAll(turn("second"))
        library.record(two)
        runCurrent()
        assertEquals(4, dao.messages(id).size)
        dao.gate = CompletableDeferred()
        library.record(two.addAll(turn("third")))
        library.delete(id)
        runCurrent()
        assertTrue(library.busy.value)
        assertNotNull(dao.thread(id))
        dao.gate?.complete(Unit)
        runCurrent()
        assertEquals(listOf(4, 2), dao.batchSizes)
        assertNull(dao.thread(id))
        assertNotEquals(id, library.active.value.id)
        assertNull(library.error.value)
    }
}

internal class RecordingHistory : ChatHistoryDao {
    private val threads = mutableMapOf<String, ChatThread>()
    private val rows = mutableMapOf<String, List<StoredMessage>>()
    var fail = false
    var gate: CompletableDeferred<Unit>? = null
    val batchSizes = mutableListOf<Int>()

    override suspend fun save(thread: ChatThread, messages: List<StoredMessage>) {
        check(!fail)
        gate?.await()
        batchSizes += messages.size
        threads[thread.id] = thread
        rows[thread.id] = rows[thread.id].orEmpty() + messages
    }

    override suspend fun thread(id: String) = threads[id]
    override suspend fun messages(id: String) = rows[id].orEmpty()
    override fun search(query: String) = flowOf(threads.values.toList())
    override fun connections(id: String) = flowOf(ChatConnections(emptyList(), emptyList()))
    override suspend fun setSummary(id: String, summary: String) {
        threads[id]?.let { threads[id] = it.copy(summary = summary, summaryManual = true) }
    }
    override suspend fun rename(id: String, title: String) = Unit
    override suspend fun setPinned(id: String, pinned: Boolean) = Unit
    override suspend fun setTags(id: String, tags: String) = Unit
    override suspend fun delete(id: String) {
        rows.remove(id)
        threads.remove(id)
    }
}
