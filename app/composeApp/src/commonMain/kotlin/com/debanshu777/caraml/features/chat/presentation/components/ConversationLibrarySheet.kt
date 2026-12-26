package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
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
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.domain.GenerationMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConversationLibrarySheet(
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
    onDismiss: () -> Unit,
    canSwitch: Boolean = true,
) {
    var editing by remember { mutableStateOf<ChatThread?>(null) }
    var deleting by remember { mutableStateOf<ChatThread?>(null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.exposeTestTagsForUiAutomation(),
        shape = AppTheme.shapes.extraLarge,
        containerColor = AuroraSurfaceLevel.Floating.containerColor(AppTheme.colors),
    ) {
        val focus = LocalFocusManager.current
        Column(Modifier.fillMaxHeight(.94f).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Chats", Modifier.weight(1f).semantics { heading() }, style = AppTheme.typography.headingBase)
                ChatIconAction("Close chats", AppIcons.Close, onDismiss)
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f).testTag("chat-history-list"),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Keep the search field scrollable so a short keyboard viewport can still reach results.
                item(key = "history-search") {
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQuery,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("chat-history-search"),
                        shape = AppTheme.shapes.large,
                        label = { Text("Search chats") },
                        placeholder = { Text("Titles, messages or tags", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(AppIcons.Search, null, Modifier.size(ChatIconSize)) },
                        trailingIcon = {
                            if (query.isNotEmpty()) ChatIconAction("Clear chat search", AppIcons.Close, { onQuery("") })
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    )
                }
                if (query.isBlank()) {
                    item {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BrandButton(onClick = { onNew(false) }, enabled = canSwitch) { Text("New chat") }
                            BrandButton(onClick = { onNew(true) }, enabled = canSwitch, style = BrandButtonStyle.Secondary) {
                                Text("Incognito chat")
                            }
                        }
                    }
                }
                if (!canSwitch || temporary || query.isBlank()) {
                    item {
                        Text(
                            when {
                                !canSwitch -> "Wait for the current task to finish before switching chats."
                                temporary -> "Incognito is on. Replacing this conversation discards it."
                                else -> "Search chats, images and videos saved on this device."
                            },
                            style = AppTheme.typography.bodySmall,
                            color = AppTheme.colors.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }
                if (threads.isEmpty()) {
                    item {
                        Text(
                            if (query.isBlank()) "No saved chats yet." else "No chats match this search.",
                            style = AppTheme.typography.bodyBase,
                            color = AppTheme.colors.onSurfaceVariant,
                        )
                    }
                }
                items(threads, key = { it.id }) { thread ->
                    ConversationRow(
                        thread = thread,
                        active = !temporary && thread.id == activeId,
                        canSwitch = canSwitch,
                        onOpen = { onOpen(thread) },
                        onPin = { onPin(thread.id, !thread.pinned) },
                        onEdit = { editing = thread },
                        onDelete = { deleting = thread },
                    )
                }
            }
        }
    }
    editing?.let { thread ->
        EditConversationDialog(thread, onRename, onTags, onDismiss = { editing = null })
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
                BrandButton(onClick = { deleting = null; onDelete(thread.id) }, style = BrandButtonStyle.Destructive) {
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
private fun ConversationRow(
    thread: ChatThread,
    active: Boolean,
    canSwitch: Boolean,
    onOpen: () -> Unit,
    onPin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val detail = buildList {
        when (thread.mode) {
            GenerationMode.Text -> Unit
            GenerationMode.Image -> add("Images")
            GenerationMode.Video -> add("Videos")
        }
        if (active) add("Current")
        if (thread.pinned) add("Pinned")
        if (thread.parentId != null) add("Branch")
        if (thread.tags.isNotBlank()) add(thread.tags)
    }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clip(AppTheme.shapes.medium)
            .background(if (active) AppTheme.colors.primary.copy(alpha = .12f) else Color.Transparent),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f).heightIn(min = 48.dp).semantics { selected = active }
                .clickable(enabled = canSwitch, role = Role.Button, onClick = onOpen).padding(12.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(thread.title, style = AppTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) {
                Text(detail, style = AppTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (active) AppTheme.actionColor else AppTheme.colors.onSurfaceVariant)
            }
        }
        Box {
            var expanded by remember { mutableStateOf(false) }
            ChatIconAction("Manage ${thread.title}", AppIcons.More, { expanded = true })
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text(if (thread.pinned) "Unpin" else "Pin") },
                    onClick = { expanded = false; onPin() })
                DropdownMenuItem(text = { Text("Edit title and tags") }, onClick = { expanded = false; onEdit() })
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
    onDismiss: () -> Unit,
) {
    var title by remember(thread.id) { mutableStateOf(thread.title) }
    var tags by remember(thread.id) { mutableStateOf(thread.tags) }
    val tagsFocus = remember { FocusRequester() }
    val save = {
        if (title.isNotBlank()) {
            if (title.trim() != thread.title) onRename(thread.id, title.trim())
            if (tags.trim() != thread.tags) onTags(thread.id, tags.trim())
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
