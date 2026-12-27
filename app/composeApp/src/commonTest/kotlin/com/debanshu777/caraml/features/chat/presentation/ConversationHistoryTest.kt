package com.debanshu777.caraml.features.chat.presentation

import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.data.history.ChatHistoryDao
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.data.history.StoredMessage
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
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
    override suspend fun rename(id: String, title: String) = Unit
    override suspend fun setPinned(id: String, pinned: Boolean) = Unit
    override suspend fun setTags(id: String, tags: String) = Unit
    override suspend fun delete(id: String) {
        rows.remove(id)
        threads.remove(id)
    }
}
