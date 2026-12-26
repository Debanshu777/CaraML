package com.debanshu777.caraml.features.chat.presentation

import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.data.history.ChatHistoryDao
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.data.history.StoredMessage
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.uuid.Uuid

data class ActiveConversation(
    val id: String = Uuid.random().toString(),
    val temporary: Boolean = false,
    val initialDraft: String = "",
    val parentId: String? = null,
    val branchMessageId: String? = null,
)

internal data class HistoryError(val message: String, val retry: (() -> Unit)? = null)

/** Owns the text library. The ViewModel owns generation and the visible transcript. */
internal class ConversationHistory(
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher,
    private val provider: (() -> ChatHistoryDao)?,
    private val show: (PersistentList<ChatMessage>) -> Unit,
) {
    private val writes = Mutex()
    private val current = MutableStateFlow(ActiveConversation())
    private val switching = MutableStateFlow(false)
    private val problem = MutableStateFlow<HistoryError?>(null)
    private val searchText = MutableStateFlow("")
    private var storedCount = 0

    val active = current.asStateFlow()
    val busy = switching.asStateFlow()
    val error = problem.asStateFlow()
    val query = searchText.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val threads = searchText.flatMapLatest { text ->
        flow {
            if (text.isNotBlank()) delay(150)
            provider?.invoke()?.search(text.trim())?.collect { emit(it) }
        }.flowOn(worker).catch {
            problem.value = HistoryError("Couldn’t search saved chats. Try again.")
            emit(emptyList())
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), emptyList())

    fun search(value: String) { searchText.value = value }
    fun clearError() { problem.value = null }

    fun new(temporary: Boolean) = activate(ActiveConversation(temporary = temporary))

    fun open(id: String) = change(switch = true) {
        val rows = withContext(worker) {
            val dao = checkNotNull(provider).invoke()
            checkNotNull(dao.thread(id))
            dao.messages(id).map { row ->
                ChatMessage(
                    id = row.id,
                    role = MessageRole.valueOf(row.role),
                    text = row.text,
                    delivery = row.delivery?.let { MessageDelivery.valueOf(it) },
                )
            }.toPersistentList()
        }
        activate(ActiveConversation(id), rows, saved = rows.size)
    }

    fun branch(messages: PersistentList<ChatMessage>, messageId: String) {
        val index = messages.indexOfFirst { it.id == messageId && it.role == MessageRole.User }
        if (index < 0) return
        val source = current.value
        val child = ActiveConversation(
            temporary = source.temporary,
            initialDraft = messages[index].text,
            parentId = source.id,
            branchMessageId = messageId,
        )
        // Only the visible prefix is inherited. The first edited turn commits the new branch.
        change(switch = true) {
            val prefix = withContext(worker) {
                messages.take(index).map {
                    ChatMessage(role = it.role, text = it.text, delivery = it.delivery)
                }.toPersistentList()
            }
            activate(child, prefix)
        }
    }

    private fun activate(
        session: ActiveConversation,
        messages: PersistentList<ChatMessage> = persistentListOf(),
        saved: Int = 0,
    ) {
        storedCount = saved
        current.value = session
        show(messages)
    }

    fun submitted() {
        val session = current.value
        if (session.initialDraft.isNotEmpty()) current.value = session.copy(initialDraft = "")
    }

    /** Called once per terminal text turn. Retry any unsaved suffix on the next turn. */
    fun record(messages: PersistentList<ChatMessage>) {
        val session = current.value
        if (session.temporary || provider == null) return
        val time = Clock.System.now().toEpochMilliseconds()
        val previous = storedCount
        change(onFailure = {
            if (current.value.id == session.id) {
                HistoryError("Couldn’t save this chat. Check available storage and retry before switching chats.") {
                    clearError()
                    if (current.value.id == session.id) record(messages)
                }
            } else HistoryError("Couldn’t save the last reply in your previous chat. Check available storage.")
        }) {
            val start = if (current.value.id == session.id) storedCount else previous
            if (start >= messages.size) return@change
            withContext(worker) {
                val rows = (start until messages.size).map { index ->
                    val message = messages[index]
                    StoredMessage(session.id, index, message.id, message.role.name, message.text, message.delivery?.name)
                }
                val prompt = if (session.parentId != null) messages[messages.size - 2] else messages.first()
                val thread = ChatThread(
                    id = session.id,
                    title = prompt.text.lineSequence().first().take(80),
                    updatedAt = time,
                    parentId = session.parentId,
                    branchMessageId = session.branchMessageId,
                )
                provider().save(thread, rows)
            }
            if (current.value.id == session.id) storedCount = messages.size
        }
    }

    fun rename(id: String, title: String) {
        if (title.isNotBlank()) edit { rename(id, title.trim()) }
    }

    fun setPinned(id: String, pinned: Boolean) = edit { setPinned(id, pinned) }

    fun setTags(id: String, tags: String) = edit {
        val clean = tags.split(',').map(String::trim).filter(String::isNotEmpty).distinctBy(String::lowercase)
        setTags(id, clean.joinToString(", "))
    }

    fun delete(id: String) = change(switch = true) {
        withContext(worker) { checkNotNull(provider).invoke().delete(id) }
        if (current.value.id == id) new(temporary = false)
    }

    private fun edit(block: suspend ChatHistoryDao.() -> Unit) = change {
        withContext(worker) { checkNotNull(provider).invoke().block() }
    }

    // Queue saves, reads and deletions in submission order so a late write cannot resurrect a chat.
    private fun change(
        switch: Boolean = false,
        onFailure: () -> HistoryError = { HistoryError("Couldn’t update local chat history. Check available storage and try again.") },
        block: suspend () -> Unit,
    ) {
        if (switch && !switching.compareAndSet(false, true)) return
        scope.launch {
            try {
                writes.withLock { block() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                problem.value = onFailure()
            } finally {
                if (switch) switching.value = false
            }
        }
    }
}
