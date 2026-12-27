package com.debanshu777.caraml.features.chat.presentation.components.graph

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.features.chat.data.history.ChatThread

/** The source precedes its children in libraryTopics. Draw each segment in its own measured
 * row, so edges meet even while a long title wraps or the parent scrolls off screen. */
@Composable
internal fun TopicBranch(topic: Topic, ink: GraphInk, selectedId: String?, onSelect: (ChatThread) -> Unit) {
    val lastRoot = topic.chats.indexOfLast { it.id !in topic.sources }
    val branch = Modifier.fillMaxSize().testTag("topic-branch")
    // A short branch fits around one screen. Measure it in one pass, avoiding
    // subcomposition for every visible title during the first frame of focus.
    if (topic.chats.size <= 8) {
        Column(branch.verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            BranchHeading(topic, ink)
            topic.chats.forEachIndexed { index, chat ->
                key(chat.id) { BranchRow(topic, ink, index, lastRoot, selectedId, onSelect) }
            }
        }
    } else {
        LazyColumn(branch, contentPadding = PaddingValues(bottom = 20.dp)) {
            item { BranchHeading(topic, ink) }
            itemsIndexed(topic.chats, key = { _, chat -> chat.id }) { index, _ ->
                BranchRow(topic, ink, index, lastRoot, selectedId, onSelect)
            }
        }
    }
}

@Composable
private fun BranchHeading(topic: Topic, ink: GraphInk) {
    Text(
        topic.label, style = AppTheme.typography.brandTitle, color = ink.topic,
        modifier = Modifier.fillMaxWidth().semantics { heading() }.drawWithCache {
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - 12.dp.toPx() else 12.dp.toPx()
            onDrawBehind {
                drawLine(ink.edge, Offset(x, center.y), Offset(x, size.height), 1.dp.toPx())
                drawCircle(ink.topic.copy(alpha = .18f), 11.dp.toPx(), Offset(x, center.y))
                drawCircle(ink.topic, 5.dp.toPx(), Offset(x, center.y))
            }
        }.padding(start = 36.dp, top = 12.dp, bottom = 12.dp),
    )
}

@Composable
private fun BranchRow(
    topic: Topic,
    ink: GraphInk,
    index: Int,
    lastRoot: Int,
    selectedId: String?,
    onSelect: (ChatThread) -> Unit,
) {
    val chat = topic.chats[index]
    val parent = topic.sources[chat.id]
    val nextParent = topic.chats.getOrNull(index + 1)?.let { topic.sources[it.id] }
    val color = ink.node(chat.mode)
    val selected = selectedId == chat.id
    Box(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clickable(role = Role.Button) { onSelect(chat) }
            .semantics {
                stateDescription = chat.mode.name + (parent?.let { ", follow-up to ${it.title}" } ?: "")
            }
            .drawWithCache {
                val unit = 24.dp.toPx()
                val root = 12.dp.toPx()
                val start = if (parent == null) root else root + unit
                val node = Offset(start + unit, size.height / 2)
                val bend = Path().apply {
                    moveTo(start, 0f)
                    cubicTo(start, node.y, start, node.y, node.x, node.y)
                }
                val stroke = Stroke(1.2.dp.toPx())
                onDrawBehind {
                    drawContext.canvas.save()
                    if (layoutDirection == LayoutDirection.Rtl) {
                        drawContext.canvas.translate(size.width, 0f)
                        drawContext.canvas.scale(-1f, 1f)
                    }
                    if (index < lastRoot) drawLine(ink.edge, Offset(root, 0f), Offset(root, size.height), stroke.width)
                    drawPath(bend, ink.edge, style = stroke)
                    if (nextParent != null) {
                        val x = root + unit
                        drawLine(ink.edge, Offset(x, if (parent == null) node.y else 0f),
                            Offset(x, size.height), stroke.width)
                    }
                    if (selected) drawCircle(color.copy(alpha = .22f), 10.dp.toPx(), node)
                    drawCircle(color, 4.dp.toPx(), node)
                    drawContext.canvas.restore()
                }
            }.padding(start = if (parent == null) 52.dp else 76.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        contentAlignment = androidx.compose.ui.Alignment.CenterStart,
    ) {
        Text(chat.title.ifBlank { "Untitled chat" }, style = AppTheme.typography.bodyLarge,
            color = if (selected) AppTheme.actionColor else AppTheme.colors.onSurface)
    }
}
