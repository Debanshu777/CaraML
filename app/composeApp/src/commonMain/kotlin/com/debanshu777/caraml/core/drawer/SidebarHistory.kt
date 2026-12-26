package com.debanshu777.caraml.core.drawer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.domain.GenerationMode

private const val RecentChatLimit = 8

/** The history query supplies pinned chats first, then newest first. The panel owns scrolling. */
@Composable
internal fun SidebarHistory(
    threads: List<ChatThread>,
    activeId: String?,
    enabled: Boolean,
    onOpen: (ChatThread) -> Unit,
    onNewChat: () -> Unit,
    onShowAll: () -> Unit,
    modifier: Modifier = Modifier,
    onGraph: (() -> Unit)? = null,
) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = AppTheme.buttons.minimumTarget)
                    .clip(AppTheme.shapes.small)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = if (expanded) "Collapse chats" else "Expand chats",
                        onClick = { expanded = !expanded },
                    )
                    .semantics {
                        heading()
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    }
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    if (expanded) AppIcons.ChevronDown else AppIcons.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = AppTheme.colors.onSurfaceVariant,
                )
                Text("Chats", style = AppTheme.typography.labelLarge, color = AppTheme.colors.onSurfaceVariant)
            }
            if (onGraph != null) SidebarIconAction("Knowledge graph", AppIcons.Graph, onGraph)
            SidebarIconAction("New chat", AppIcons.Create, onNewChat, enabled = enabled)
        }
        if (!expanded) return@Column
        if (threads.isEmpty()) {
            Text(
                "No saved chats yet.",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = AppTheme.typography.bodySmall,
                color = AppTheme.colors.onSurfaceVariant,
            )
            return@Column
        }

        // Bound composition even for a large library. Keep an older chat opened from search visible.
        val preview = remember(threads, activeId) {
            val recent = threads.take(RecentChatLimit)
            if (activeId != null && threads.size > recent.size && recent.none { it.id == activeId }) {
                threads.firstOrNull { it.id == activeId }?.let { recent + it } ?: recent
            } else recent
        }
        preview.forEach { thread ->
            key(thread.id) {
                SidebarChatRow(
                    thread = thread,
                    active = thread.id == activeId,
                    enabled = enabled,
                    onClick = { onOpen(thread) },
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AppTheme.buttons.minimumTarget)
                .clip(AppTheme.shapes.small)
                .clickable(role = Role.Button, onClick = onShowAll)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(AppIcons.Forward, contentDescription = null, modifier = Modifier.size(18.dp), tint = AppTheme.actionColor)
            Text("All chats", style = AppTheme.typography.labelLarge, color = AppTheme.actionColor)
        }
    }
}

@Composable
private fun SidebarChatRow(
    thread: ChatThread,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val title = thread.title.ifBlank { "Untitled chat" }
    val icon = when (thread.mode) {
        GenerationMode.Text -> AppIcons.Chat
        GenerationMode.Image -> AppIcons.Image
        GenerationMode.Video -> AppIcons.Video
    }
    val colors = AppTheme.colors
    val background = if (active) colors.primary.copy(alpha = .12f).compositeOver(colors.surface) else Color.Transparent
    val markColor = if (active) AppTheme.actionColor else colors.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AppTheme.buttons.minimumTarget)
            .clip(AppTheme.shapes.small)
            .background(background)
            .selectable(selected = active, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = buildString {
                    append(title)
                    append(", ${thread.mode.name} chat")
                    if (thread.pinned) append(", pinned")
                }
            }
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Match the route label inset while keeping the mode mark subordinate to the title.
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp).padding(1.dp), tint = markColor)
        Text(
            title,
            modifier = Modifier.weight(1f),
            style = AppTheme.typography.bodyBase,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (enabled) colors.onSurface else colors.onSurfaceVariant,
            maxLines = if (LocalDensity.current.fontScale >= 1.5f) 3 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (thread.pinned) {
            Icon(Icons.Outlined.PushPin, contentDescription = null, modifier = Modifier.size(14.dp), tint = markColor)
        }
    }
}
