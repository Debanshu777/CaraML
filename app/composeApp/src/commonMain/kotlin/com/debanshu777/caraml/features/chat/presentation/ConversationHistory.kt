package com.debanshu777.caraml.features.chat.presentation

import com.debanshu777.caraml.core.media.GeneratedMediaStore
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.data.history.ChatConnections
import com.debanshu777.caraml.features.chat.data.history.ChatHistoryDao
import com.debanshu777.caraml.features.chat.data.history.ChatRecall
import com.debanshu777.caraml.features.chat.data.history.ChatReference
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.data.history.StoredMessage
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.uuid.Uuid

data class ActiveConversation(
    val id: String = Uuid.random().toString(),
    val temporary: Boolean = false,
    val initialDraft: String = "",
    val parentId: String? = null,
    val branchMessageId: String? = null,
    val mode: GenerationMode = GenerationMode.Text,
)

internal data class HistoryError(val message: String, val retry: (() -> Unit)? = null)

internal fun PersistentList<ChatMessage>.withoutSource(id: String): PersistentList<ChatMessage> {
    if (none { it.sourceChatId == id }) return this
    return map { if (it.sourceChatId == id) it.copy(sourceChatId = null) else it }.toPersistentList()
}

/** Owns saved chats and the paused sessions. The ViewModel owns generation and the visible transcript. */
internal class ConversationHistory(
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher,
    private val provider: (() -> ChatHistoryDao)?,
    private val mediaStore: GeneratedMediaStore? = null,
    private val show: (PersistentList<ChatMessage>) -> Unit,
) {
    private class Session(
        var conversation: ActiveConversation,
        var storedCount: Int = 0,
        var pausedMessages: PersistentList<ChatMessage> = persistentListOf(),
    )

    private val writes = Mutex()
    private val paused = mutableMapOf<GenerationMode, Session>()
    private var session = Session(ActiveConversation())
    private val current = MutableStateFlow(session.conversation)
    private val switching = MutableStateFlow(false)
    private val problem = MutableStateFlow<HistoryError?>(null)
    private val searchText = MutableStateFlow("")

    val active = current.asStateFlow()
    val busy = switching.asStateFlow()
    val error = problem.asStateFlow()
    val query = searchText.asStateFlow()

    private fun results(text: String) = flow {
        if (text.isNotBlank()) delay(150)
        provider?.invoke()?.search(text.trim())?.collect { emit(it) }
    }.flowOn(worker).catch {
        problem.value = HistoryError("Couldn’t search saved chats. Try again.")
        emit(emptyList())
    }

    // Bridge the gap between dismissing the drawer and composing the next page.
    // A quick reopen can use the same live rows without a second empty-list layout.
    val recent = results("").stateIn(
        scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 3_000, replayExpirationMillis = 0), emptyList(),
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val threads = searchText.flatMapLatest { text ->
        if (text.isBlank()) recent else results(text)
    }.stateIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), emptyList())

    fun search(value: String) { searchText.value = value }

    /** A lookup is optional. Wait behind prior saves, but never hold up a reply on a slow history store. */
    suspend fun recall(question: String): ChatRecall? {
        val chat = current.value
        if (chat.temporary || chat.mode != GenerationMode.Text || provider == null) return null
        return try {
            withTimeoutOrNull(1_000) {
                writes.withLock {
                    if (current.value.id != chat.id) return@withLock null
                    withContext(worker) { provider().recall(question, excludeId = chat.id) }
                }
            }?.takeIf { it.id != chat.id && current.value.id == chat.id }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    fun connections(id: String): Flow<ChatConnections> = flow {
        emitAll(checkNotNull(provider).invoke().connections(id))
    }.flowOn(worker).catch {
        problem.value = HistoryError("Couldn’t load linked chats. Try again.")
        emit(ChatConnections(emptyList(), emptyList()))
    }

    fun references(ids: List<String>): Flow<List<ChatReference>> = flow<List<ChatReference>> {
        if (ids.isEmpty()) emit(emptyList())
        else emitAll(checkNotNull(provider).invoke().references(ids))
    }.flowOn(worker).catch {
        problem.value = HistoryError("Couldn’t load chat references. Try again.")
        emit(emptyList())
    }

    fun clearError() { problem.value = null }

    /** Switching tabs pauses a chat. Replacing a chat in that tab discards its private session. */
    fun isTemporary(mode: GenerationMode): Boolean =
        if (current.value.mode == mode) current.value.temporary else paused[mode]?.conversation?.temporary == true

    fun switchMode(mode: GenerationMode, visible: PersistentList<ChatMessage>) {
        if (mode == current.value.mode) return
        session.pausedMessages = visible
        paused[current.value.mode] = session
        activate(paused.remove(mode) ?: Session(ActiveConversation(mode = mode)))
    }

    fun new(temporary: Boolean = false) =
        activate(Session(ActiveConversation(temporary = temporary, mode = current.value.mode)))

    fun open(id: String, selectMode: (GenerationMode) -> Unit = {}) {
        val source = session
        change(switch = true) {
            val (thread, rows) = withContext(worker) {
                val dao = checkNotNull(provider).invoke()
                val thread = checkNotNull(dao.thread(id))
                thread to dao.messages(id).map { it.restore(thread.mode) }.toPersistentList()
            }
            if (session !== source) return@change
            if (thread.mode != current.value.mode) selectMode(thread.mode)
            val conversation = ActiveConversation(
                id = thread.id,
                mode = thread.mode,
                parentId = thread.parentId,
                branchMessageId = thread.branchMessageId,
            )
            activate(Session(conversation, rows.size, rows))
        }
    }

    private suspend fun StoredMessage.restore(mode: GenerationMode): ChatMessage {
        val paths = mediaCount?.let { mediaStore?.savedPaths(threadId, id, it) }
        val missing = mediaCount != null && paths == null
        return ChatMessage(
            id = id,
            role = MessageRole.valueOf(role),
            text = if (missing && text.isBlank()) "This ${mode.name.lowercase()} is no longer available." else text,
            delivery = delivery?.let { MessageDelivery.valueOf(it) },
            imagePath = if (mode == GenerationMode.Image) paths?.singleOrNull() else null,
            videoFramePaths = paths?.takeIf { mode == GenerationMode.Video },
            sourceChatId = sourceChatId.takeIf { mode == GenerationMode.Text && role == MessageRole.Assistant.name },
        )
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
            mode = source.mode,
        )
        // Only the visible prefix is inherited. The first edited turn commits the new branch.
        change(switch = true) {
            val prefix = withContext(worker) {
                messages.take(index).map { message ->
                    val copy = ChatMessage(
                        role = message.role, text = message.text, delivery = message.delivery,
                        sourceChatId = message.sourceFor(source),
                    )
                    val paths = message.mediaPaths(source.mode) ?: return@map copy
                    val files = checkNotNull(mediaStore).branchPaths(copy.id, paths)
                    if (source.mode == GenerationMode.Image) copy.copy(imagePath = files.single())
                    else copy.copy(videoFramePaths = files)
                }.toPersistentList()
            }
            if (current.value.id == source.id) activate(Session(child, pausedMessages = prefix))
        }
    }

    private fun ChatMessage.mediaPaths(mode: GenerationMode): List<String>? = when (mode) {
        GenerationMode.Text -> null
        GenerationMode.Image -> imagePath?.let { listOf(it) }
        GenerationMode.Video -> videoFramePaths
    }

    private fun ChatMessage.sourceFor(chat: ActiveConversation) = sourceChatId.takeIf {
        !chat.temporary && chat.mode == GenerationMode.Text && role == MessageRole.Assistant
    }

    private fun activate(next: Session) {
        session = next
        current.value = next.conversation
        show(next.pausedMessages)
        next.pausedMessages = persistentListOf()
    }

    fun submitted() {
        if (session.conversation.initialDraft.isNotEmpty()) {
            session.conversation = session.conversation.copy(initialDraft = "")
            current.value = session.conversation
        }
    }

    /** Keep the save cursor with its owner even if another mode becomes visible during a write. */
    fun record(messages: PersistentList<ChatMessage>) {
        val owner = session
        val conversation = owner.conversation
        if (conversation.temporary || provider == null) return
        val time = Clock.System.now().toEpochMilliseconds()
        change(onFailure = {
            if (session === owner) {
                HistoryError("Couldn’t save this chat. Check available storage and retry before switching chats.") {
                    clearError()
                    if (session === owner) record(messages)
                }
            } else HistoryError("Couldn’t save the last reply in your previous chat. Check available storage.")
        }) {
            val start = owner.storedCount
            if (start >= messages.size) return@change
            withContext(worker) {
                val media = mutableMapOf<String, List<String>>()
                val rows = (start until messages.size).map { index ->
                    val message = messages[index]
                    val sources = message.mediaPaths(conversation.mode)
                    if (sources != null) media[message.id] = sources
                    StoredMessage(
                        conversation.id, index, message.id, message.role.name, message.text,
                        message.delivery?.name, mediaCount = sources?.size,
                        sourceChatId = message.sourceFor(conversation),
                    )
                }
                val prompt = if (conversation.parentId != null) messages[messages.size - 2] else messages.first()
                val thread = ChatThread(
                    id = conversation.id,
                    title = prompt.text.trimStart().lineSequence().first().take(80).trimEnd(),
                    updatedAt = time,
                    parentId = conversation.parentId,
                    branchMessageId = conversation.branchMessageId,
                    mode = conversation.mode,
                )
                val dao = provider()
                if (media.isEmpty()) dao.save(thread, rows)
                else checkNotNull(mediaStore).retain(thread.id, media) { dao.save(thread, rows) }
            }
            owner.storedCount = messages.size
        }
    }

    fun rename(id: String, title: String) {
        if (title.isNotBlank()) edit { rename(id, title.trim()) }
    }

    fun setPinned(id: String, pinned: Boolean) = edit { setPinned(id, pinned) }

    fun setSummary(id: String, summary: String) = edit { setSummary(id, summary.trim()) }

    fun setTags(id: String, tags: String) = edit {
        val clean = tags.split(',').map(String::trim).filter(String::isNotEmpty).distinctBy(String::lowercase)
        setTags(id, clean.joinToString(", "))
    }

    fun delete(id: String, onDeleted: () -> Unit = {}) = change(switch = true) {
        val mode = withContext(worker) {
            val dao = checkNotNull(provider).invoke()
            val mode = dao.thread(id)?.mode
            dao.delete(id)
            mode
        }
        paused.entries.removeAll { it.value.conversation.id == id }
        paused[GenerationMode.Text]?.let { it.pausedMessages = it.pausedMessages.withoutSource(id) }
        if (current.value.id == id) new()
        onDeleted()
        if (mode == GenerationMode.Image || mode == GenerationMode.Video) mediaStore?.deleteHistory(id)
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
