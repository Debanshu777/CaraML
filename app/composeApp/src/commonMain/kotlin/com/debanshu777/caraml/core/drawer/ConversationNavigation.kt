package com.debanshu777.caraml.core.drawer

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.debanshu777.caraml.core.navigation.AppScreen
import com.debanshu777.caraml.core.navigation.openConversationPage
import com.debanshu777.caraml.core.navigation.popNavigationEntry
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.presentation.ChatUiState
import com.debanshu777.caraml.features.chat.presentation.ChatViewModel
import com.debanshu777.caraml.features.chat.presentation.components.ConversationLibraryScreen
import com.debanshu777.caraml.features.chat.presentation.components.graph.KnowledgeGraphScreen
import com.debanshu777.caraml.features.chat.presentation.generationDestinationTitle

/** The drawer, history and graph share one selection path. Only a selected row loads messages. */
internal class ConversationNavigation(
    private val chat: ChatViewModel,
    private val drawer: DrawerController,
    private val modes: GenerationModeController,
    private val backStack: NavBackStack<NavKey>,
) {
    private val history = chat.conversations
    private var pending by mutableStateOf<Destination?>(null)
    // Only remember ownership. The editor keeps all text, including private drafts.
    private val drafts = mutableMapOf<GenerationMode, String>()

    fun noteDraft(mode: GenerationMode, id: String?, present: Boolean) {
        val active = history.active.value
        if (id != active.id || mode != active.mode) return
        if (present) drafts[mode] = active.id else drafts.remove(mode)
    }

    private data class Destination(
        val mode: GenerationMode,
        val id: String? = null,
        val temporary: Boolean = false,
    )

    fun showLibrary() {
        drawer.close()
        openConversationPage(backStack, AppScreen.ChatHistory)
    }

    private fun showGraph(id: String?) {
        drawer.close()
        openConversationPage(backStack, AppScreen.KnowledgeGraph(id))
    }

    private fun open(thread: ChatThread) = select(Destination(thread.mode, thread.id))

    private fun select(destination: Destination) {
        drawer.close()
        val draft = drafts[destination.mode]
        if (history.isTemporary(destination.mode) || (draft != null && draft != destination.id)) {
            pending = destination
        } else {
            navigate(destination)
        }
    }

    private fun navigate(destination: Destination) {
        pending = null
        if (history.busy.value || (chat.uiState.value as? ChatUiState.Ready)?.isGenerating == true) return
        drafts.remove(destination.mode)
        history.search("")
        if (destination.id == null) {
            chat.setGenerationMode(destination.mode)
            chat.newConversation(destination.temporary)
        } else {
            chat.openConversation(destination.id, destination.mode)
        }
        modes.setState(destination.mode)
        if (backStack.lastOrNull() != AppScreen.Home) {
            backStack.clear()
            backStack.add(AppScreen.Home)
        }
    }

    @Composable
    fun Recents(selectedChat: String?, expanded: Boolean, onExpandedChange: (Boolean) -> Unit) {
        val busy by history.busy.collectAsStateWithLifecycle()
        val state by chat.uiState.collectAsStateWithLifecycle()
        val threads by history.recent.collectAsStateWithLifecycle()
        SidebarHistory(
            threads = threads,
            activeId = selectedChat,
            enabled = !busy && (state as? ChatUiState.Ready)?.isGenerating != true,
            onOpen = ::open,
            onNewChat = { select(Destination(modes.mode)) },
            mode = modes.mode,
            expanded = expanded,
            onExpandedChange = onExpandedChange,
        )
    }

    @Composable
    fun HistoryPage() {
        val active by history.active.collectAsStateWithLifecycle()
        val threads by history.threads.collectAsStateWithLifecycle()
        val query by history.query.collectAsStateWithLifecycle()
        val busy by history.busy.collectAsStateWithLifecycle()
        val state by chat.uiState.collectAsStateWithLifecycle()
        ConversationLibraryScreen(
            threads = threads,
            activeId = active.id,
            temporary = active.temporary,
            query = query,
            onQuery = history::search,
            mode = modes.mode,
            onNew = { select(Destination(modes.mode, temporary = it)) },
            onOpen = ::open,
            onRename = history::rename,
            onTags = history::setTags,
            onSummary = history::setSummary,
            onGraph = ::showGraph,
            onPin = history::setPinned,
            onDelete = chat::deleteConversation,
            onBack = { popNavigationEntry(backStack) },
            canSwitch = !busy && (state as? ChatUiState.Ready)?.isGenerating != true,
        )
    }

    @Composable
    fun GraphPage(focusId: String?) {
        val threads by history.recent.collectAsStateWithLifecycle()
        val busy by history.busy.collectAsStateWithLifecycle()
        val state by chat.uiState.collectAsStateWithLifecycle()
        KnowledgeGraphScreen(
            threads = threads,
            initialFocusId = focusId,
            connections = history::connections,
            references = history::references,
            canSwitch = !busy && (state as? ChatUiState.Ready)?.isGenerating != true,
            onOpen = ::open,
            onBack = { popNavigationEntry(backStack) },
        )
    }

    @Composable
    fun Dialogs() {
        // Keep filtered results available when returning to history from the graph.
        val inHistory = AppScreen.ChatHistory in backStack
        val covered = inHistory && backStack.lastOrNull() != AppScreen.ChatHistory
        LaunchedEffect(inHistory, covered) {
            if (!inHistory) history.search("")
            else if (covered) history.threads.collect {}
        }
        val historyError by history.error.collectAsStateWithLifecycle()
        historyError?.let { failure ->
            AlertDialog(
                onDismissRequest = history::clearError,
                title = { Text("Chat history") },
                text = { Text(failure.message) },
                confirmButton = {
                    TextButton(onClick = failure.retry ?: history::clearError) {
                        Text(if (failure.retry != null) "Retry save" else "Dismiss")
                    }
                },
                dismissButton = {
                    if (failure.retry != null) TextButton(onClick = history::clearError) { Text("Dismiss") }
                },
            )
        }
        pending?.let { destination ->
            val privateChat = history.isTemporary(destination.mode)
            AlertDialog(
                onDismissRequest = { pending = null },
                title = { Text(if (privateChat) "Leave Incognito?" else "Discard draft?") },
                text = {
                    val section = generationDestinationTitle(destination.mode)
                    Text(if (privateChat) "This will discard the Incognito conversation and its draft in $section."
                        else "This will discard your unsent draft in $section.")
                },
                confirmButton = {
                    TextButton(onClick = { navigate(destination) }) { Text("Discard and switch") }
                },
                dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } },
            )
        }
    }
}
