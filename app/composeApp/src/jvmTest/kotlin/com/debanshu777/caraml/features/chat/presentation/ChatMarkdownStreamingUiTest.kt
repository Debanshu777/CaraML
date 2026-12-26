@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.chat.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.debanshu777.caraml.core.theme.CaraMLTheme
import com.debanshu777.caraml.core.theme.ThemePreferences
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.presentation.components.MessageBubble
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChatMarkdownStreamingUiTest {
    @Test
    fun animatedTailKeepsInlineStylesAndLinkTargetsWhenItBecomesHistory() = runComposeUiTest {
        var output by mutableStateOf("Use **fresh")
        var streaming by mutableStateOf(true)
        setContent {
            CaraMLTheme(ThemePreferences(reduceMotion = false)) {
                MessageBubble(ChatMessage("styles", MessageRole.Assistant, output),
                    isStreaming = streaming, modifier = Modifier.requiredSize(376.dp, 740.dp))
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("fresh", substring = true).fetchSemanticsNodes().isNotEmpty() }
        runOnIdle { output += " soil**, *water*, `light` and [notes](https://example.com/notes)." }
        fun assertFormatted() {
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("water", substring = true).fetchSemanticsNodes().isNotEmpty() }
            val results = mutableListOf<TextLayoutResult>()
            onNodeWithText("water", substring = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val input = results.single().layoutInput
            val rendered = input.text.text
            // The renderer pads inline code with a space on each side.
            assertEquals("Use fresh soil, water, light and notes.", rendered.replace(Regex(" +"), " "))
            assertEquals(17.sp, input.style.fontSize)
            fun stylesOf(word: String) = input.text.spanStyles.filter {
                it.start <= rendered.indexOf(word) && it.end >= rendered.indexOf(word) + word.length
            }.map { it.item }
            assertTrue(stylesOf("fresh soil").any { it.fontWeight == FontWeight.Bold })
            assertTrue(stylesOf("water").any { it.fontStyle == FontStyle.Italic })
            assertTrue(stylesOf("light").any { it.fontFamily == FontFamily.Monospace })
            val link = input.text.getLinkAnnotations(0, rendered.length).single()
            assertEquals("notes", rendered.substring(link.start, link.end))
            assertEquals("https://example.com/notes", (link.item as LinkAnnotation.Url).url)
        }
        assertFormatted()
        runOnIdle { streaming = false }
        onNodeWithContentDescription("Copy reply").assertIsDisplayed()
        assertFormatted()
    }

    @Test
    fun formatsGrowingReplyAndKeepsCodeWhenGenerationFinishes() = runComposeUiTest {
        var output by mutableStateOf("## Growing reply\n\nUse **bold labels**.")
        var streaming by mutableStateOf(true)
        setContent {
            CaraMLTheme(ThemePreferences(reduceMotion = true)) {
                Box(Modifier.requiredSize(376.dp, 740.dp)) {
                    MessageBubble(ChatMessage(id = "growing", role = MessageRole.Assistant, text = output),
                        isStreaming = streaming)
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Growing reply").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Growing reply").assertIsDisplayed()
        onNodeWithText("## Growing reply").assertDoesNotExist()
        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText("Use bold labels.").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue(layouts.single().layoutInput.text.spanStyles.any { it.item.fontWeight == FontWeight.Bold },
            "Live strong emphasis must be rendered, not shown as raw asterisks")

        runOnIdle { output += "\n\n```python\nprint(\"hello\")" }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("print(\"hello\")").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("print(\"hello\")").assertIsDisplayed()

        runOnIdle { output += "\n```\n\nFinished note."; streaming = false }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Finished note.").fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithText("print(\"hello\")").assertCountEquals(1)
        onNodeWithText("Finished note.").assertIsDisplayed()
    }

    @Test
    fun replacingCumulativeOutputDoesNotKeepOrDuplicateTheOldDocument() = runComposeUiTest {
        var output by mutableStateOf("## Original reply\n\nOriginal body.")
        setContent {
            CaraMLTheme(ThemePreferences(reduceMotion = true)) {
                MessageBubble(ChatMessage(id = "replacement", role = MessageRole.Assistant, text = output),
                    isStreaming = true)
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Original reply").fetchSemanticsNodes().isNotEmpty() }
        runOnIdle { output = "## Corrected reply\n\nReplacement body." }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Replacement body.").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Original reply").assertDoesNotExist()
        onNodeWithText("Original body.").assertDoesNotExist()
        onAllNodesWithText("Corrected reply").assertCountEquals(1)
    }

    @Test
    fun headingMarkerInsideFenceRemainsLiteralCode() = runComposeUiTest {
        val code = "# Garden plan\nprint(\"hello\")"
        setContent {
            CaraMLTheme(ThemePreferences(reduceMotion = true)) {
                MessageBubble(ChatMessage(id = "literal", role = MessageRole.Assistant,
                    text = "```python\n$code\n```"))
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(code).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(code).assertIsDisplayed()
        onNodeWithText("Garden plan", substring = false).assertDoesNotExist()
    }
}
