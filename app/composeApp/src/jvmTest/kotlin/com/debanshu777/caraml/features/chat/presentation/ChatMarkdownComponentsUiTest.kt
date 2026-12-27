@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@file:Suppress("DEPRECATION")

package com.debanshu777.caraml.features.chat.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.CaraMLTheme
import com.debanshu777.caraml.core.theme.ThemeMode
import com.debanshu777.caraml.core.theme.ThemePreferences
import com.debanshu777.caraml.core.ui.components.AuroraBackdrop
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.presentation.components.MessageBubble
import com.debanshu777.caraml.features.modelhub.presentation.search.saveModelHubEvidence
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChatMarkdownComponentsUiTest {
    @Test
    fun finishedMarkdownWrapsCompleteTableCellsAtNormalAndLargeText() {
        for ((width, scale) in listOf(376 to 1f, 320 to 2f)) {
            for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                runComposeUiTest {
                    setContent { Fixture(width, scale, theme, tableFixture) }
                    waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithText("Garden plan").fetchSemanticsNode() }.isSuccess }
                    onNodeWithText("Garden plan").performScrollTo().assertIsDisplayed()
                    val headingLayout = mutableListOf<TextLayoutResult>()
                    onNodeWithText("Garden plan").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(headingLayout) }
                    val paragraphLayout = mutableListOf<TextLayoutResult>()
                    onNodeWithText("Use bold labels and italic notes.").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(paragraphLayout) }
                    assertTrue(headingLayout.single().layoutInput.style.fontSize > paragraphLayout.single().layoutInput.style.fontSize)
                    saveModelHubEvidence("markdown-after-${theme.name.lowercase()}-$width-$scale-top.png")
                    onNodeWithTag("markdown-scroll-host").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 10_000f) }
                    waitForIdle()
                    for (cell in listOf("Plant", "Action", "Tomatoes", "Water when dry", "Basil", "Check each morning")) {
                        waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithText(cell, substring = true).fetchSemanticsNode() }.isSuccess }
                        // Selecting the previous column may have scrolled the narrow table.
                        val horizontal = SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)
                        if (onAllNodes(horizontal).fetchSemanticsNodes().isNotEmpty()) {
                            onNode(horizontal).performSemanticsAction(SemanticsActions.ScrollBy) { it(-10_000f, 0f) }
                            waitForIdle()
                        }
                        val node = onNodeWithText(cell, substring = true)
                        node.performScrollTo()
                        node.assertIsDisplayed()
                        val layouts = mutableListOf<TextLayoutResult>()
                        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                        assertEquals(cell, layouts.single().layoutInput.text.text.trim())
                        assertFalse(layouts.single().hasVisualOverflow, "The complete cell must wrap: $cell")
                        val bounds = node.fetchSemanticsNode().boundsInRoot
                        assertTrue(bounds.left >= 0f && bounds.right <= width + .5f, "$cell lies outside the viewport: $bounds")
                    }
                    saveModelHubEvidence("markdown-after-${theme.name.lowercase()}-$width-$scale-table.png")
                }
            }
        }
    }

    @Test
    fun fencedCodeCopiesLiteralIndentationAndExposesRealHorizontalScrolling() {
        for ((width, scale) in listOf(376 to 1f, 320 to 2f)) {
            runComposeUiTest {
                val clipboard = RecordingClipboard()
                setContent { Fixture(width, scale, ThemeMode.DARK, "```python\n$literalCode\n```", clipboard) }
                waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithTag("chat-code-text").fetchSemanticsNode() }.isSuccess }
                onNodeWithText("python").performScrollTo().assertIsDisplayed()
                val copy = onNodeWithContentDescription("Copy code")
                copy.performScrollTo().assertIsDisplayed()
                val bounds = copy.fetchSemanticsNode().boundsInRoot
                assertTrue(bounds.width >= 48f && bounds.height >= 48f, "Copy must keep a 48dp touch target: $bounds")
                saveModelHubEvidence("markdown-after-code-$width-$scale.png")
                copy.performClick()
                runOnIdle { assertEquals(literalCode, clipboard.capturedText?.text) }
                val code = onNodeWithTag("chat-code-text")
                code.performScrollTo().assertIsDisplayed()
                val range = code.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange]
                assertTrue(range.maxValue() > 0f)
                val before = range.value()
                code.performSemanticsAction(SemanticsActions.ScrollBy) { it(180f, 0f) }
                waitForIdle()
                assertTrue(code.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].value() > before)
                onNodeWithText("Scroll horizontally to see more").assertIsDisplayed()
            }
        }
    }

    @Test
    fun indentedShortCodeKeepsNestedIndentationAndNeedsNoScrollHint() = runComposeUiTest {
        val clipboard = RecordingClipboard()
        setContent { Fixture(376, 1f, ThemeMode.LIGHT, "    if ready:\n        water()", clipboard) }
        waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithTag("chat-code-text").fetchSemanticsNode() }.isSuccess }
        onNodeWithText("Code").assertIsDisplayed()
        onNodeWithContentDescription("Copy code").performClick()
        runOnIdle { assertEquals("if ready:\n    water()", clipboard.capturedText?.text) }
        onNodeWithTag("chat-code-scroll-hint").assertDoesNotExist()
    }

    @Test
    fun fencedCodeExcludesQuoteListAndOpeningIndentButKeepsBlankLines() {
        val expected = "if ready:\n    water()"
        val cases = listOf(
            "> ```python\n> if ready:\n>     water()\n> ```" to expected,
            "- Code:\n\n  ```python\n  if ready:\n      water()\n  ```" to expected,
            "  ```python\n  if ready:\n      water()\n  ```" to expected,
            "```python\n\n    x=1\n\n```" to "\n    x=1\n",
            "> ```python\n> \n> if ready:\n>     water()\n> \n> ```" to "\nif ready:\n    water()\n",
            ">   ```python\n>   if ready:\n>       water()\n>   ```" to expected,
            "        if ready:\n            water()" to "    if ready:\n        water()",
            "- Code:\n\n      if ready:\n          water()" to expected,
            "\tif ready:\n\t\twater()" to "if ready:\n\twater()",
            "```python\r\n\r\n    x=1\r\n\r\n```" to "\r\n    x=1\r\n",
        )
        for ((markdown, code) in cases) {
            runComposeUiTest {
                val clipboard = RecordingClipboard()
                setContent { Fixture(376, 1f, ThemeMode.LIGHT, markdown, clipboard) }
                waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithTag("chat-code-text").fetchSemanticsNode() }.isSuccess }
                onNodeWithContentDescription("Copy code").performScrollTo().performClick()
                runOnIdle { assertEquals(code, clipboard.capturedText?.text) }
            }
        }
    }

    @Test
    fun veryLongTableCellKeepsAllTextEvenWhenTheRowNeedsScrolling() = runComposeUiTest {
        val full = "Check each morning and water only when soil is dry"
        setContent { Fixture(320, 2f, ThemeMode.DARK, "| Plant | Action |\n| --- | --- |\n| Basil | $full |") }
        waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithText(full, substring = true).fetchSemanticsNode() }.isSuccess }
        val node = onNodeWithText(full, substring = true)
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(full, layouts.single().layoutInput.text.text.trim())
        assertFalse(layouts.single().hasVisualOverflow)
        assertTrue(layouts.single().size.width > 0 && layouts.single().size.width <= 144)
        // Scroll the real host explicitly: performScrollTo may select the table's
        // horizontal scroll ancestor instead of moving the outer vertical viewport.
        onNodeWithTag("markdown-scroll-host").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 400f) }
        onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(10_000f, 0f) }
        waitForIdle()
        val bounds = node.fetchSemanticsNode().boundsInRoot
        assertTrue(kotlin.math.abs(bounds.width - layouts.single().size.width) < 1f, "Long cell text must be fully visible after horizontal scroll: $bounds")
        assertTrue(bounds.width > 0 && bounds.left >= 0f && bounds.right <= 320f, "Long cell must stay inside horizontal bounds: $bounds")
    }

    @Composable
    private fun Fixture(width: Int, scale: Float, theme: ThemeMode, text: String, clipboard: ClipboardManager = RecordingClipboard()) {
        CompositionLocalProvider(LocalDensity provides Density(1f, scale), LocalClipboardManager provides clipboard) {
            CaraMLTheme(ThemePreferences(themeMode = theme, reduceMotion = true)) {
                Box(Modifier.requiredSize(width.dp, 740.dp).testTag("visual-root")) {
                    AuroraBackdrop {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("markdown-scroll-host")) {
                            MessageBubble(message = ChatMessage(id = "markdown-components", role = MessageRole.Assistant, text = text, delivery = MessageDelivery.Complete))
                        }
                    }
                }
            }
        }
    }

    private class RecordingClipboard : ClipboardManager {
        var capturedText: AnnotatedString? = null
        override fun setText(annotatedString: AnnotatedString) { capturedText = annotatedString }
        override fun getText(): AnnotatedString? = capturedText
    }

    private val literalCode = "    # literal heading\n    if soil_moisture < 30:\n        water(\"tomatoes\", amount_milliliters = 1200)"
    private val tableFixture = """
        ## Garden plan

        Use **bold labels** and *italic notes*.

        - Water the tomatoes
        - Check the basil

        1. Measure moisture
        2. Water only when needed

        | Plant | Action |
        | --- | --- |
        | Tomatoes | Water when dry |
        | Basil | Check each morning |
    """.trimIndent()
}
