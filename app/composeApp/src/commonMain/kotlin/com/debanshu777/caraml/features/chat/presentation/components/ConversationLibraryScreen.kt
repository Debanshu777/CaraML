package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.performance.exposeTestTagsForUiAutomation
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.theme.AuroraSurfaceLevel
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import com.debanshu777.caraml.core.ui.components.BrandPageHeader
import com.debanshu777.caraml.core.ui.components.CommandSurface
import com.debanshu777.caraml.core.ui.components.FrostedPageScaffold
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.core.ui.layout.AppContentKind
import com.debanshu777.caraml.core.ui.layout.PageViewport
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.presentation.newConversationLabel

@Composable
internal fun ConversationLibraryScreen(
    threads: List<ChatThread>,
    activeId: String?,
    temporary: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onNew: (Boolean) -> Unit,
    onOpen: (ChatThread) -> Unit,
    onRename: (String, String) -> Unit,
    onTags: (String, String) -> Unit,
    onPin: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
    canSwitch: Boolean = true,
    onSummary: (String, String) -> Unit = { _, _ -> },
    onGraph: ((String?) -> Unit)? = null,
    mode: GenerationMode = GenerationMode.Text,
) {
    var editing by remember { mutableStateOf<ChatThread?>(null) }
    var deleting by remember { mutableStateOf<ChatThread?>(null) }
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()
    val spacing = AppTheme.spacing
    val pageHeading: @Composable () -> Unit = {
        BrandPageHeader(
            title = "All chats",
            navigationAction = { focus.clearFocus(); onBack() },
            navigationIcon = AppIcons.Back,
            navigationContentDescription = "Back",
            modifier = Modifier.padding(bottom = spacing.spacing8),
        )
    }
    PageViewport(Modifier.fillMaxSize().exposeTestTagsForUiAutomation().testTag("chat-history-screen")) { height ->
        // Match Models: keep search mounted across keyboard changes, scroll the title on short screens.
        val scrollHeading = height < 480.dp
        FrostedPageScaffold(
            kind = AppContentKind.Settings,
            contentHandlesIme = true,
            header = {
                if (!scrollHeading) pageHeading()
                HistorySearch(query) { value ->
                    if (value != query) listState.requestScrollToItem(0)
                    onQuery(value)
                }
            },
        ) { insets ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().imePadding().testTag("chat-history-list"),
                // An empty first emission after returning from the graph must not clamp restored scroll.
                state = if (threads.isEmpty()) rememberLazyListState() else listState,
                contentPadding = PaddingValues(
                    top = insets.calculateTopPadding() + spacing.spacing16,
                    bottom = insets.calculateBottomPadding() + spacing.spacing24,
                ),
            ) {
                if (scrollHeading) item(key = "history-heading") { pageHeading() }
                if (query.isBlank()) item(key = "history-actions") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(spacing.spacing8),
                        verticalArrangement = Arrangement.spacedBy(spacing.spacing8),
                    ) {
                        val colors = ButtonDefaults.textButtonColors(contentColor = AppTheme.actionColor)
                        TextButton(
                            onClick = { focus.clearFocus(); onNew(false) },
                            enabled = canSwitch, colors = colors,
                        ) {
                            Icon(AppIcons.Create, null, Modifier.size(18.dp))
                            Spacer(Modifier.size(spacing.spacing8))
                            Text(mode.newConversationLabel, style = AppTheme.typography.labelLarge)
                        }
                        TextButton(
                            onClick = { focus.clearFocus(); onNew(true) },
                            enabled = canSwitch, colors = colors,
                        ) { Text("Incognito chat", style = AppTheme.typography.labelLarge) }
                    }
                }
                if (!canSwitch || temporary) item(key = "history-status") {
                    Text(
                        if (!canSwitch) "Wait for the current task to finish before switching chats."
                        else "Incognito is on. Replacing this conversation discards it.",
                        style = AppTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant,
                        modifier = Modifier.padding(top = spacing.spacing8),
                    )
                }
                item(key = "history-section") {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(top = if (query.isBlank()) spacing.spacing16 else 0.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (query.isBlank()) "Saved chats" else "Search results",
                            style = AppTheme.typography.labelLarge,
                            color = AppTheme.colors.onSurfaceVariant,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (onGraph != null) TextButton(
                            onClick = { focus.clearFocus(); onGraph(null) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("chat-history-graph")
                                .semantics { contentDescription = "Knowledge graph" },
                        ) {
                            Icon(AppIcons.Graph, null, Modifier.size(ChatIconSize), tint = AppTheme.actionColor)
                            Spacer(Modifier.size(spacing.spacing8))
                            Text("Knowledge graph", style = AppTheme.typography.labelLarge, color = AppTheme.actionColor)
                        }
                    }
                }
                if (threads.isEmpty()) item(key = "history-empty") {
                    Text(
                        if (query.isBlank()) "No saved chats yet." else "No chats match this search.",
                        style = AppTheme.typography.bodyBase,
                        color = AppTheme.colors.onSurfaceVariant,
                        modifier = Modifier.padding(top = spacing.spacing12),
                    )
                }
                itemsIndexed(threads, key = { _, thread -> thread.id }) { index, thread ->
                    ConversationRow(
                        thread = thread,
                        active = !temporary && thread.id == activeId,
                        canSwitch = canSwitch,
                        onOpen = { focus.clearFocus(); onOpen(thread) },
                        onPin = { onPin(thread.id, !thread.pinned) },
                        onEdit = { focus.clearFocus(); editing = thread },
                        onGraph = onGraph?.let { show -> { focus.clearFocus(); show(thread.id) } },
                        onDelete = { focus.clearFocus(); deleting = thread },
                    )
                    if (index != threads.lastIndex) HorizontalDivider(
                        modifier = Modifier.padding(start = 40.dp),
                        color = AppTheme.colors.onSurface.copy(alpha = .1f),
                    )
                }
            }
        }
    }
    editing?.let { thread ->
        EditConversationDialog(thread, onRename, onTags, onSummary, onDismiss = { editing = null })
    }
    deleting?.let { thread ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            shape = AppTheme.shapes.extraLarge,
            containerColor = AuroraSurfaceLevel.Floating.containerColor(AppTheme.colors),
            title = { Text("Delete chat?") },
            text = {
                Text("“${thread.title}” and its messages will be deleted from this device. Separate branch copies will remain.",
                    modifier = Modifier.verticalScroll(rememberScrollState()))
            },
            confirmButton = {
                BrandButton(onClick = { deleting = null; onDelete(thread.id) }, enabled = canSwitch, style = BrandButtonStyle.Destructive) {
                    Text("Delete")
                }
            },
            dismissButton = {
                BrandButton(onClick = { deleting = null }, style = BrandButtonStyle.Secondary) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun HistorySearch(query: String, onQuery: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val spacing = AppTheme.spacing
    CommandSurface(
        focused = focused,
        active = query.isNotBlank(),
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = spacing.spacing12, end = spacing.spacing4),
        idleContainerColor = AppTheme.colors.surface.copy(
            alpha = if (AppTheme.softEffects) AppTheme.effects.workspaceGlyphSurface else 1f,
        ),
        idleBorderColor = AppTheme.colors.onSurface.copy(alpha = .14f),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = spacing.spacing48),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.spacing8),
        ) {
            Icon(AppIcons.Search, null, Modifier.size(ChatIconSize), tint = AppTheme.colors.onSurfaceVariant)
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                modifier = Modifier.weight(1f).heightIn(min = spacing.spacing48)
                    .onFocusChanged { focused = it.isFocused }
                    .testTag("chat-history-search").semantics { contentDescription = "Search chats" },
                singleLine = true,
                textStyle = AppTheme.typography.bodyBase.copy(color = AppTheme.colors.onSurface),
                cursorBrush = SolidColor(AppTheme.colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text(
                            "Search chats, messages and tags",
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = AppTheme.typography.bodyBase, color = AppTheme.colors.onSurfaceVariant,
                        )
                        field()
                    }
                },
            )
            if (query.isNotEmpty()) ChatIconAction("Clear chat search", AppIcons.Close, { onQuery("") })
        }
    }
}

/** Only strip complete prompt segments. A title such as "Willow" can also start a real answer. */
internal fun ChatThread.libraryPreview(): String {
    val text = summary.trim()
    val heading = title.trim()
    if (heading.isEmpty()) return text
    var remainder = text
    while (remainder.startsWith(heading, ignoreCase = true)) {
        val tail = remainder.drop(heading.length).trimStart()
        if (tail.isEmpty()) return ""
        if (!tail.startsWith('·')) break
        remainder = tail.drop(1).trimStart()
    }
    return remainder
}

@Composable
private fun ConversationRow(
    thread: ChatThread,
    active: Boolean,
    canSwitch: Boolean,
    onOpen: () -> Unit,
    onPin: () -> Unit,
    onEdit: () -> Unit,
    onGraph: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    val preview = remember(thread.title, thread.summary) { thread.libraryPreview() }
    val detail = buildList {
        when (thread.mode) {
            GenerationMode.Text -> Unit
            GenerationMode.Image -> add("Images")
            GenerationMode.Video -> add("Videos")
        }
        if (active) add("Current")
        if (thread.pinned) add("Pinned")
        if (thread.parentId != null) add("Branch")
        if (thread.tagsManual && thread.tags.isNotBlank()) add(thread.tags)
    }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clip(AppTheme.shapes.medium)
            .background(if (active) AppTheme.colors.primary.copy(alpha = .12f) else Color.Transparent),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = 56.dp).semantics { selected = active }
                .clickable(enabled = canSwitch, role = Role.Button, onClick = onOpen)
                .padding(start = 8.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                when (thread.mode) {
                    GenerationMode.Text -> AppIcons.Chat
                    GenerationMode.Image -> AppIcons.Image
                    GenerationMode.Video -> AppIcons.Video
                },
                contentDescription = null, modifier = Modifier.size(ChatIconSize),
                tint = if (active) AppTheme.actionColor else AppTheme.colors.onSurfaceVariant,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4)) {
                Text(thread.title, style = AppTheme.typography.sidebarLabel16, color = AppTheme.colors.onSurface,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (preview.isNotEmpty()) {
                    Text(preview, style = AppTheme.typography.bodyBase, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = AppTheme.colors.onSurfaceVariant)
                }
                if (detail.isNotEmpty()) {
                    Text(detail, style = AppTheme.typography.labelBase, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (active) AppTheme.actionColor else AppTheme.colors.onSurfaceVariant)
                }
            }
        }
        Box {
            var expanded by remember { mutableStateOf(false) }
            ChatIconAction("Manage ${thread.title}", AppIcons.More, { expanded = true })
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text(if (thread.pinned) "Unpin" else "Pin") },
                    onClick = { expanded = false; onPin() })
                if (onGraph != null) {
                    DropdownMenuItem(text = { Text("View connections") }, onClick = { expanded = false; onGraph() })
                }
                DropdownMenuItem(text = { Text("Edit chat") }, onClick = { expanded = false; onEdit() })
                DropdownMenuItem(enabled = canSwitch, text = { Text("Delete chat", color = AppTheme.colors.error) },
                    onClick = { expanded = false; onDelete() })
            }
        }
    }
}

@Composable
private fun EditConversationDialog(
    thread: ChatThread,
    onRename: (String, String) -> Unit,
    onTags: (String, String) -> Unit,
    onSummary: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember(thread.id) { mutableStateOf(thread.title) }
    var tags by remember(thread.id) { mutableStateOf(thread.tags) }
    var summary by remember(thread.id) { mutableStateOf(thread.summary) }
    val tagsFocus = remember { FocusRequester() }
    val save = {
        if (title.isNotBlank()) {
            if (title.trim() != thread.title) onRename(thread.id, title.trim())
            if (tags.trim() != thread.tags) onTags(thread.id, tags.trim())
            if (summary.trim() != thread.summary) onSummary(thread.id, summary.trim())
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = AppTheme.shapes.extraLarge,
        containerColor = AuroraSurfaceLevel.Floating.containerColor(AppTheme.colors),
        title = { Text("Edit chat") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    title, { title = it }, label = { Text("Title") }, singleLine = true,
                    isError = title.isBlank(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { tagsFocus.requestFocus() }),
                    modifier = Modifier.fillMaxWidth().testTag("chat-history-title"),
                )
                OutlinedTextField(
                    tags, { tags = it }, label = { Text("Tags") }, singleLine = true,
                    supportingText = { Text("Separate tags with commas.") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(tagsFocus).testTag("chat-history-tags"),
                )
                OutlinedTextField(
                    summary, { summary = it }, label = { Text("Summary") }, minLines = 2, maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("chat-history-summary"),
                )
            }
        },
        confirmButton = {
            BrandButton(enabled = title.isNotBlank(), onClick = save) { Text("Save") }
        },
        dismissButton = {
            BrandButton(onClick = onDismiss, style = BrandButtonStyle.Secondary) { Text("Cancel") }
        },
    )
}
