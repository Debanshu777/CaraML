package com.debanshu777.caraml.features.chat.presentation.components.graph

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.debanshu777.caraml.core.performance.exposeTestTagsForUiAutomation
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import com.debanshu777.caraml.core.ui.components.BrandNavigationButton
import com.debanshu777.caraml.core.ui.components.BrandPageHeader
import com.debanshu777.caraml.core.ui.components.FrostedPageScaffold
import com.debanshu777.caraml.core.ui.layout.AppContentKind
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.features.chat.data.history.ChatConnections
import com.debanshu777.caraml.features.chat.data.history.ChatReference
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.presentation.components.ChatIconAction
import kotlinx.coroutines.flow.Flow

@Composable
internal fun KnowledgeGraphScreen(
    threads: List<ChatThread>,
    initialFocusId: String?,
    connections: (String) -> Flow<ChatConnections>,
    canSwitch: Boolean,
    onOpen: (ChatThread) -> Unit,
    onBack: () -> Unit,
    references: (List<String>) -> Flow<List<ChatReference>>,
    modifier: Modifier = Modifier,
) {
    var focusId by rememberSaveable(initialFocusId) { mutableStateOf(initialFocusId) }
    val focus = threads.firstOrNull { it.id == focusId }
    val topics = if (focus == null) {
        val ids = remember(threads) { threads.take(GraphLimit).map { it.id } }
        val links by remember(ids) { references(ids) }.collectAsStateWithLifecycle(emptyList())
        remember(threads, links) { libraryTopics(threads, links) }
    } else key(focus.id) {
        val related by remember(focus.id) { connections(focus.id) }.collectAsStateWithLifecycle(null)
        remember(threads, related) { related?.let { connectedTopics(threads, it) } }
    }
    var filter by rememberSaveable(focusId) { mutableStateOf<String?>(null) }
    val topic = topics?.firstOrNull { it.label == filter }
    val shown = if (topic == null) topics.orEmpty() else listOf(topic)
    var selectedId by rememberSaveable(focusId, filter) { mutableStateOf<String?>(null) }
    val selected = shown.firstNotNullOfOrNull { group -> group.chats.find { it.id == selectedId } }
    var list by rememberSaveable { mutableStateOf(false) }
    val dark = AppTheme.colors.surface.luminance() < .5f
    val brand = AppTheme.brandColors
    val ink = GraphInk(
        topic = AppTheme.actionColor,
        text = brand.positiveText(dark),
        image = if (dark) brand.yellow else lerp(brand.yellow, brand.ink, .26f),
        video = if (dark) brand.lilac else lerp(brand.lilac, brand.ink, .4f),
        edge = AppTheme.colors.onSurfaceVariant.copy(alpha = .5f),
    )
    val family = AppTheme.typography.bodyBase.fontFamily ?: FontFamily.SansSerif
    val count = shown.sumOf { it.chats.size }
    val countLabel = if (count == 1) "1 chat" else "$count chats"
    val links = shown.sumOf { it.sources.size }
    val linked = when (links) {
        0 -> ""
        1 -> " · 1 follow-up"
        else -> " · $links follow-ups"
    }

    val status = when {
        topics == null -> "Finding connections…"
        topic != null -> "${topic.label} · $countLabel"
        focus != null -> shown.singleOrNull()?.let { "${it.label} · $countLabel" } ?: "$count linked chats"
        threads.size > count -> "$count of ${threads.size} chats · Pinned and recent"
        shown.size == 1 -> "${shown.first().label} · $countLabel"
        count == 0 -> null
        else -> "${shown.size} topics · $countLabel$linked"
    }
    val preview = selected ?: focus
    FrostedPageScaffold(
        kind = AppContentKind.Settings,
        modifier = modifier.exposeTestTagsForUiAutomation(),
        scrollableHeader = true,
        header = {
            BrandPageHeader(
                title = "Knowledge graph",
                subtitle = status,
                navigationAction = onBack,
                navigationIcon = AppIcons.Back,
                navigationContentDescription = "Back",
            ) {
                if (count > 0) BrandNavigationButton(
                    onClick = { list = !list },
                    navigationIcon = if (list) AppIcons.Graph else AppIcons.Notes,
                    contentDescription = if (list) "Show graph" else "Show list",
                )
            }
            if (topic != null || focus != null) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BrandButton(
                        onClick = { if (topic != null) filter = null else focusId = null },
                        style = BrandButtonStyle.Secondary,
                    ) { Text(if (topic != null) "All topics" else "Overview") }
                    Text(
                        topic?.label ?: focus?.title.orEmpty(), Modifier.weight(1f),
                        style = AppTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        bottomBar = if (preview == null) null else ({
            ChatPreview(
                preview, canSwitch, onOpen = { onOpen(preview) },
                source = shown.firstNotNullOfOrNull { it.sources[preview.id] },
                onClear = if (selected != null) ({ selectedId = null }) else null,
                onFocus = if (selected != null) ({
                    focusId = selected.id
                    list = false
                }) else null,
            )
        }),
    ) { chrome ->
        Column(
            Modifier.fillMaxSize().padding(chrome),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val content = Modifier.fillMaxWidth().weight(1f)
            when {
                shown.isEmpty() -> Box(content, contentAlignment = Alignment.Center) {
                    Text(
                        when {
                            topics == null -> "Finding connections…"
                            focus != null -> "No connections yet. Add a shared tag to another chat or branch this one."
                            else -> "Your graph starts with a saved chat. Incognito chats stay out of the graph."
                        },
                        Modifier.padding(24.dp), textAlign = TextAlign.Center, style = AppTheme.typography.bodyBase,
                    )
                }
                list -> TopicList(shown, ink, onSelect = { selectedId = it.id }, modifier = content)
                else -> {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        LegendKey(if (focus == null) "Topic" else "Connection", ink.topic)
                        LegendKey("Text", ink.text)
                        LegendKey("Image", ink.image)
                        LegendKey("Video", ink.video)
                    }
                    RadialCanvas(shown, selectedId, family, ink, onSelect = { spoke ->
                        if (spoke != null && spoke.chat == null) filter = spoke.topic.label
                        selectedId = spoke?.chat?.id
                    }, modifier = content)
                }
            }
            if (preview == null && count > 0) {
                Text(
                    if (list) "Choose a chat to see its details."
                    else "Tap a name to explore. Pinch or double-tap to zoom.",
                    Modifier.padding(vertical = 14.dp), textAlign = TextAlign.Center,
                    color = AppTheme.colors.onSurfaceVariant, style = AppTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun LegendKey(name: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(name, style = AppTheme.typography.bodySmall)
    }
}

@Composable
private fun TopicList(topics: List<Topic>, ink: GraphInk, onSelect: (ChatThread) -> Unit, modifier: Modifier) {
    LazyColumn(modifier) {
        topics.forEach { group ->
            item {
                Box(Modifier.semantics { heading() }.padding(top = 16.dp, bottom = 4.dp, start = 12.dp)) {
                    LegendKey(group.label, ink.topic)
                }
            }
            items(group.chats, key = { it.id }) { chat ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { onSelect(chat) }.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(chat.title, Modifier.weight(1f), style = AppTheme.typography.bodyBase)
                    LegendKey(chat.mode.name, ink.node(chat.mode))
                }
            }
        }
    }
}

@Composable
private fun ChatPreview(
    chat: ChatThread,
    canSwitch: Boolean,
    source: ChatThread?,
    onOpen: () -> Unit,
    onClear: (() -> Unit)?,
    onFocus: (() -> Unit)?,
) {
    HorizontalDivider(color = AppTheme.auroraColors.divider)
    Column(Modifier.fillMaxWidth().heightIn(max = 196.dp)
        .verticalScroll(rememberScrollState()).padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(chat.title, Modifier.weight(1f), style = AppTheme.typography.itemTitle,
                maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (onClear != null) ChatIconAction("Clear selection", AppIcons.Close, onClear)
        }
        if (source != null) Text("Follow-up to ${source.title}", style = AppTheme.typography.bodySmall,
            color = AppTheme.actionColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (chat.summary.isNotBlank()) Text(chat.summary, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
        if (chat.tags.isNotBlank()) Text(chat.tags, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = AppTheme.typography.bodySmall, color = AppTheme.actionColor)
        if (!canSwitch) Text("Wait for the current task to finish.", style = AppTheme.typography.bodySmall)
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
        ) {
            if (onFocus != null) BrandButton(onClick = onFocus, style = BrandButtonStyle.Secondary) {
                Text("Connections")
            }
            BrandButton(onClick = onOpen, enabled = canSwitch) { Text("Open chat") }
        }
    }
}
