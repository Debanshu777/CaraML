package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.model.rememberStreamingMarkdownState

/** Keeps the same Markdown renderer while a reply grows and when generation finishes. */
@Composable
internal fun ChatMarkdownContent(content: String, modifier: Modifier = Modifier) {
    var revision by remember { mutableIntStateOf(0) }
    key(revision) {
        val markdown = rememberStreamingMarkdownState()

        LaunchedEffect(content, markdown) {
            val parsed = markdown.content.toString()
            if (!content.startsWith(parsed)) {
                // Reset parser and renderer caches together when the document is replaced.
                revision++
            } else if (content.length > parsed.length) {
                markdown.append(content.substring(parsed.length))
            }
        }

        Markdown(
            streamingMarkdownState = markdown,
            modifier = modifier,
            typography = chatMarkdownTypography(),
            components = chatMarkdownComponents(),
        )
    }
}
