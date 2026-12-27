package com.debanshu777.caraml.features.chat.presentation.components

import com.debanshu777.caraml.core.theme.readingMarkdownTypography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFontFamilyResolver
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.model.StreamingMarkdownState
import com.mikepenz.markdown.model.rememberStreamingMarkdownState
import com.mikepenz.markdown.model.markdownAnimations
import kotlinx.coroutines.flow.filterNotNull

/** Keeps the same Markdown renderer while a reply grows and when generation finishes. */
@Composable
internal fun ChatMarkdownContent(content: String, modifier: Modifier = Modifier, liveText: (() -> String?)? = null) {
    var revision by remember { mutableIntStateOf(0) }
    key(revision) {
        val markdown = rememberStreamingMarkdownState()

        // Read batches directly so parsing can start before the row recomposes.
        // When the stream closes, apply the saved text to the same document once.
        LaunchedEffect(markdown, liveText, content.takeIf { liveText == null }) {
            suspend fun update(text: String) {
                val parsed = markdown.content
                if (!text.startsWith(parsed)) {
                    revision++
                } else if (text.length > parsed.length) {
                    markdown.append(text.substring(parsed.length))
                }
            }
            if (liveText == null) update(content)
            else snapshotFlow(liveText).filterNotNull().collect { update(it) }
        }

        ReplyDocument(markdown, modifier, preparing = liveText != null && content.isEmpty())
    }
}

// The renderer observes its own parser snapshot. An incoming chunk should not also
// rebuild typography and components against the previous snapshot.
@Composable
private fun ReplyDocument(markdown: StreamingMarkdownState, modifier: Modifier, preparing: Boolean) {
    val typography = readingMarkdownTypography()
    if (preparing) {
        // Resolve the regular reading face before the first paragraph needs measuring.
        val resolver = LocalFontFamilyResolver.current
        val family = typography.paragraph.fontFamily
        LaunchedEffect(resolver, family) { resolver.resolve(family) }
    }
    Markdown(
        streamingMarkdownState = markdown,
        modifier = modifier,
        typography = typography,
        animations = markdownAnimations { this },
        components = chatMarkdownComponents(),
    )
}
