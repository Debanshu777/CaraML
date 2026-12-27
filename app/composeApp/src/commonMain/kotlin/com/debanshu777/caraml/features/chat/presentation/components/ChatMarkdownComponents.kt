package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.mikepenz.markdown.annotator.annotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.components.MarkdownComponents
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownCodeBlock
import com.mikepenz.markdown.compose.elements.MarkdownParagraph
import com.mikepenz.markdown.compose.elements.MarkdownCodeFence
import com.mikepenz.markdown.compose.elements.MarkdownTable
import com.mikepenz.markdown.compose.elements.MarkdownTableHeader
import com.mikepenz.markdown.compose.elements.MarkdownTableRow
import com.mikepenz.markdown.compose.elements.material.MarkdownBasicText
import com.mikepenz.markdown.m3.elements.MarkdownCheckBox
import kotlinx.coroutines.delay
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode

/** Shared by live and completed replies; preserve Markdown semantics while making content usable. */
@Composable
internal fun chatMarkdownComponents(): MarkdownComponents = markdownComponents(
    paragraph = { ChatParagraph(it) },
    checkbox = { model -> MarkdownCheckBox(model.content, model.node, model.typography.text) },
    table = { model ->
        MarkdownTable(
            model.content, model.node, model.typography.table,
            headerBlock = { content, header, width, style ->
                MarkdownTableHeader(content, header, width, style, maxLines = Int.MAX_VALUE)
            },
            rowBlock = { content, row, width, style ->
                MarkdownTableRow(content, row, width, style, maxLines = Int.MAX_VALUE)
            },
        )
    },
    codeFence = { model ->
        MarkdownCodeFence(model.content, model.node, model.typography.code) { code, language, _ ->
            ChatCodeBlock(fencedCodeText(model.content, model.node) ?: code, language)
        }
    },
    codeBlock = { model ->
        MarkdownCodeBlock(model.content, model.node, model.typography.code) { code, language, _ ->
            ChatCodeBlock(indentedCodeText(model.content, model.node) ?: code, language)
        }
    },
)

@Composable
private fun ChatParagraph(model: MarkdownComponentModel) {
    val node = model.node
    val style = model.typography.paragraph
    // The streaming parser replaces a whole open list at each append. Retain only
    // this item's text and spans, never a previous tree or full response.
    if (node.parent?.type == MarkdownElementTypes.LIST_ITEM) {
        val source = model.content.substring(node.startOffset, node.endOffset)
        // References and inline images can depend on later parts of the document.
        if ('[' !in source) {
            val settings = annotatorSettings()
            val spans = remember(source, model.typography, LocalMarkdownColors.current) {
                model.content.buildMarkdownAnnotatedString(node, style, settings)
            }
            if (spans.getLinkAnnotations(0, spans.length).isEmpty()) {
                MarkdownBasicText(text = spans, style = style, modifier = Modifier.graphicsLayer())
                return
            }
        }
    }
    MarkdownParagraph(model.content, node, style = style)
}

/** Keep code tokens and newlines while excluding Markdown container prefixes and delimiters. */
private fun fencedCodeText(content: String, node: ASTNode): String? {
    val firstNewline = node.children.indexOfFirst { it.type == MarkdownTokenTypes.EOL }
    if (firstNewline < 0) return null
    val opening = node.children.firstOrNull { it.type == MarkdownTokenTypes.CODE_FENCE_START }
        ?.let { content.substring(it.startOffset, it.endOffset) }.orEmpty()
    val fenceIndent = opening.takeWhile { it == ' ' }.length
    val closed = node.children.any { it.type == MarkdownTokenTypes.CODE_FENCE_END }
    val code = buildString {
        for (child in node.children.drop(firstNewline + 1)) {
            when (child.type) {
                MarkdownTokenTypes.CODE_FENCE_END -> break
                MarkdownTokenTypes.CODE_FENCE_CONTENT -> {
                    val line = content.substring(child.startOffset, child.endOffset)
                    append(removeStructuralIndent(line, fenceIndent))
                }
                MarkdownTokenTypes.EOL -> append(content.substring(child.startOffset, child.endOffset))
                // Separate WHITE_SPACE and BLOCK_QUOTE tokens belong to the surrounding list/quote.
                else -> Unit
            }
        }
    }
    return if (closed) removeFinalLineEnding(code) else code
}

/** An indented Markdown block consumes four columns, not every shared code indentation. */
private fun indentedCodeText(content: String, node: ASTNode): String? {
    if (node.children.none { it.type == MarkdownTokenTypes.CODE_LINE }) return null
    return buildString {
        for (child in node.children) {
            when (child.type) {
                MarkdownTokenTypes.CODE_LINE -> append(removeStructuralIndent(content.substring(child.startOffset, child.endOffset), 4))
                MarkdownTokenTypes.EOL -> append(content.substring(child.startOffset, child.endOffset))
                else -> Unit
            }
        }
    }.let(::removeFinalLineEnding)
}

private fun removeFinalLineEnding(text: String): String = when {
    text.endsWith("\r\n") -> text.dropLast(2)
    text.endsWith("\n") -> text.dropLast(1)
    else -> text
}

private fun removeStructuralIndent(line: String, columns: Int): String {
    var index = 0
    var column = 0
    while (index < line.length && column < columns) {
        val next = when (line[index]) {
            ' ' -> column + 1
            '\t' -> (column / 4 + 1) * 4
            else -> break
        }
        index++
        if (next > columns) return " ".repeat(next - columns) + line.substring(index)
        column = next
    }
    return line.substring(index)
}

/** Code remains literal and horizontally scrollable; copy uses exactly the displayed code content. */
@Suppress("DEPRECATION") // ClipboardManager's plain-text API is available in every supported KMP target.
@Composable
private fun ChatCodeBlock(code: String, language: String?) {
    val clipboard = LocalClipboardManager.current
    val scroll = rememberScrollState()
    var copied by remember(code) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp)
            .clip(AppTheme.shapes.medium)
            .background(AppTheme.colors.surfaceContainerHigh)
            .testTag("chat-code-block"),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                language?.takeIf(String::isNotBlank) ?: "Code",
                Modifier.weight(1f),
                style = AppTheme.typography.labelBase,
                color = AppTheme.colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (copied) {
                Text(
                    "Copied", style = AppTheme.typography.labelSmall,
                    color = AppTheme.colors.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            ChatIconAction(
                label = "Copy code",
                icon = if (copied) AppIcons.Check else AppIcons.Copy,
                onClick = { clipboard.setText(AnnotatedString(code)); copied = true },
                modifier = Modifier.testTag("chat-copy-code"),
            )
        }
        HorizontalDivider(color = AppTheme.colors.outlineVariant)
        Text(
            code,
            modifier = Modifier.fillMaxWidth().horizontalScroll(scroll)
                .padding(horizontal = 12.dp, vertical = 8.dp).testTag("chat-code-text"),
            style = AppTheme.typography.bodyLargeCode.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = AppTheme.colors.onSurface,
            softWrap = false,
        )
        if (scroll.maxValue > 0) {
            Text(
                "Scroll horizontally to see more",
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                    .testTag("chat-code-scroll-hint"),
                style = AppTheme.typography.bodySmall,
                color = AppTheme.colors.onSurfaceVariant,
            )
        }
    }
}
