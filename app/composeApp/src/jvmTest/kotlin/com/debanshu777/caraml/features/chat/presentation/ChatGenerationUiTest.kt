@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.chat.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.drawer.LocalNavigationMenuAction
import com.debanshu777.caraml.core.theme.CaraMLTheme
import com.debanshu777.caraml.core.theme.ThemeMode
import com.debanshu777.caraml.core.theme.ThemePreferences
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.InferenceMetrics
import com.debanshu777.caraml.features.chat.data.LiveGenerationStats
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.presentation.components.MessageBubble
import com.debanshu777.caraml.features.chat.presentation.components.providers.LocalModelPreviewProvider
import com.debanshu777.caraml.features.modelhub.presentation.search.saveModelHubEvidence
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf

class ChatGenerationUiTest {
    @Test
    fun completedMarkdownKeepsCodeAndMetricsActionsSeparate() = runComposeUiTest {
        val model = LocalModelPreviewProvider().values.first()
        val answer = ChatMessage(
            "answer", MessageRole.Assistant,
            """
            ## A gentler sunrise

            Use **smoothstep** to fade in the light. It starts *slowly*, speeds up, then eases to a stop.

            ```glsl
            float glow = smoothstep(0., 1., t);
            color = mix(night, dawn, glow);
            ```

            Keep the grain still so the sky feels calm.
            """.trimIndent(),
            inferenceMetrics = InferenceMetrics(100.0, 87, 8600),
            delivery = MessageDelivery.Complete,
        )
        val messages = persistentListOf(
            ChatMessage("prompt", MessageRole.User, "How can I make a sunrise feel more natural in a shader?"),
            answer,
        )
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
                LocalNavigationMenuAction provides {},
            ) {
                CaraMLTheme(ThemePreferences(themeMode = ThemeMode.LIGHT)) {
                    Box(Modifier.requiredSize(390.dp, 740.dp).testTag("visual-root")) {
                        ChatScreenContent(
                            uiState = ChatUiState.Ready(messages = messages, selectedModel = model),
                            onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {},
                            onNavigateToSearch = {}, modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithTag("chat-code-text").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("A gentler sunrise").assertIsDisplayed()
        onNodeWithContentDescription("Copy code").assertIsDisplayed()
        onNodeWithContentDescription("Copy reply").assertIsDisplayed()
        onNodeWithText("87 tokens").assertIsDisplayed()
        saveModelHubEvidence("chat-markdown.png")
        onNodeWithTag("chat-reply-metrics").performClick()
        onNodeWithText("8.6 s from first to last token").assertIsDisplayed()
    }

    @Test
    fun ambientLightMovesBehindTheEditorAndObeysAppearancePreferences() = runComposeUiTest {
        mainClock.autoAdvance = false
        val model = LocalModelPreviewProvider().values.first()
        var preferences by mutableStateOf(ThemePreferences(themeMode = ThemeMode.DARK))
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
                LocalNavigationMenuAction provides {},
            ) {
                CaraMLTheme(preferences) {
                    Box(Modifier.requiredSize(376.dp, 740.dp).testTag("visual-root")) {
                        ChatScreenContent(
                            uiState = ChatUiState.Ready(selectedModel = model),
                            onSelectModel = {}, onSendMessage = {},
                            onCancelGeneration = {}, onNavigateToSearch = {}, modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        fun sampleEdges(): List<Color> {
            val pixels = onNodeWithTag("visual-root").captureToImage().toPixelMap()
            return (100 until pixels.height step 12).flatMap { y ->
                listOf(pixels[6, y], pixels[pixels.width - 6, y])
            }
        }
        val editor = onNodeWithTag("create-command")
        mainClock.advanceTimeBy(1_100)
        val bounds = editor.fetchSemanticsNode().boundsInRoot
        val start = sampleEdges()
        if (System.getenv("CARAML_CAPTURE_REVEAL") == "true") {
            repeat(100) { index ->
                saveModelHubEvidence("ambient/frame-${index.toString().padStart(3, '0')}.png")
                mainClock.advanceTimeBy(80)
            }
        } else mainClock.advanceTimeBy(8_000)
        val moved = sampleEdges()
        assertTrue(start.zip(moved).count { (a, b) -> a != b } > start.size / 4)
        assertEquals(bounds, editor.fetchSemanticsNode().boundsInRoot)
        runOnIdle { preferences = preferences.copy(reduceMotion = true) }
        mainClock.advanceTimeBy(1_000)
        val still = sampleEdges()
        mainClock.advanceTimeBy(4_000)
        assertEquals(still, sampleEdges(), "Static grain and pools must stay still with reduced motion")
        runOnIdle { preferences = preferences.copy(seedColor = Color(0xFF6750A4)) }
        mainClock.advanceTimeBy(1_000)
        assertTrue(still != sampleEdges(), "The shader colors must follow the selected theme")
        saveModelHubEvidence("chat-violet.png")
        runOnIdle { preferences = preferences.copy(softEffects = false) }
        mainClock.advanceTimeBy(1_000)
        onNodeWithTag("chat-paper").assertDoesNotExist()
        assertEquals(1, sampleEdges().distinct().size)
        assertEquals(bounds, editor.fetchSemanticsNode().boundsInRoot)
        saveModelHubEvidence("chat-plain.png")
    }

    @Test
    fun realStepOwnsOneProgressValueAndOnlyCommittedMediaIsAnOutput() = runComposeUiTest {
        val supplied = System.getenv("CARAML_PREVIEW_FRAMES")?.let(::File)
        val captureMotion = supplied != null && System.getenv("CARAML_CAPTURE_REVEAL") == "true"
        if (captureMotion) mainClock.autoAdvance = false
        val first = supplied?.resolve("projection-1.png")?.readBytes() ?: testPattern()
        val last = supplied?.resolve("projection-final.png")?.readBytes() ?: testPattern()
        val prompt = ChatMessage("p", MessageRole.User, "A red lighthouse on a cliff above a blue sea, golden hour, travel poster")
        val reply = ChatMessage("r", MessageRole.Assistant, "")
        val initial = StreamingState(streamingMessageId = "r", pendingMediaGeneration = true, imageGenRequestedSteps = 4)
        var stream by mutableStateOf(initial)
        var output by mutableStateOf<ChatMessage?>(null)
        val model = LocalModelPreviewProvider().values.first { it.id == 4L }.copy(
            modelId = "stabilityai/sd-turbo", filename = "sd-turbo.gguf",
        )
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
                LocalNavigationMenuAction provides {},
            ) {
                CaraMLTheme(ThemePreferences(themeMode = ThemeMode.DARK)) {
                    Box(Modifier.requiredSize(390.dp, 756.dp).testTag("visual-root")) {
                        ChatScreenContent(
                            uiState = ChatUiState.Ready(
                                messages = persistentListOf(prompt, output ?: reply), selectedModel = model,
                                generationMode = GenerationMode.Image, isGenerating = output == null,
                            ),
                            streamingState = { stream }, onSelectModel = {}, onSendMessage = {},
                            onCancelGeneration = {}, onNavigateToSearch = {}, modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        var frameIndex = 0
        fun recordFrames(count: Int) {
            if (!captureMotion) return
            mainClock.autoAdvance = false
            repeat(count) {
                mainClock.advanceTimeBy(80)
                saveModelHubEvidence("reveal/frame-${(frameIndex++).toString().padStart(3, '0')}.png")
            }
        }
        if (captureMotion) mainClock.advanceTimeBy(480)
        onNodeWithTag("chat-image-placeholder").assertIsDisplayed()
        val initialBounds = onNodeWithTag("chat-image-stage").fetchSemanticsNode().boundsInRoot
        recordFrames(9)
        onNodeWithContentDescription("Generated image").assertDoesNotExist()
        saveModelHubEvidence("image-preparing.png")
        runOnIdle { stream = initial.copy(imageGenStep = 1, imageGenElapsedSeconds = 1, imageGenTotalSteps = 4, imagePreviewPng = first) }
        waitUntil(timeoutMillis = 5_000) {
            if (captureMotion) mainClock.advanceTimeByFrame()
            onAllNodesWithTag("chat-image-projection").fetchSemanticsNodes().isNotEmpty()
        }
        recordFrames(10)
        mainClock.advanceTimeBy(500)
        onNode(SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(.25f, 0f..1f),
        )).assertIsDisplayed()
        onNodeWithContentDescription("Image preview").assertIsDisplayed()
        onNodeWithContentDescription("Generated image").assertDoesNotExist()
        assertEquals(initialBounds, onNodeWithTag("chat-image-stage").fetchSemanticsNode().boundsInRoot)
        onNodeWithTag("chat-image-placeholder").assertDoesNotExist()
        saveModelHubEvidence("image-step-one.png")
        if (captureMotion) {
            val second = requireNotNull(supplied).resolve("projection-2.png").takeIf(File::exists)?.readBytes() ?: first
            runOnIdle { stream = stream.copy(imageGenStep = 2, imageGenElapsedSeconds = 2, imagePreviewPng = second) }
            recordFrames(10)
        }
        val third = supplied?.resolve("projection-3.png")?.takeIf(File::exists)?.readBytes() ?: first
        runOnIdle { stream = stream.copy(imageGenStep = 3, imageGenElapsedSeconds = 3, imagePreviewPng = third) }
        recordFrames(10)
        mainClock.advanceTimeBy(600)
        onNodeWithText("Step 3 / 4 · 3s").assertIsDisplayed()
        saveModelHubEvidence("image-step-three.png")
        val fourth = supplied?.resolve("projection-4.png")?.takeIf(File::exists)?.readBytes() ?: third
        runOnIdle { stream = stream.copy(imageGenStep = 4, imageGenElapsedSeconds = 4, imagePreviewPng = fourth) }
        recordFrames(10)
        onNodeWithText("Finalizing").assertIsDisplayed()
        onNodeWithContentDescription("Generated image").assertDoesNotExist()
        runOnIdle {
            output = reply.copy(imageBytes = last, delivery = MessageDelivery.Complete)
            stream = StreamingState()
        }
        waitUntil(timeoutMillis = 5_000) {
            if (captureMotion) mainClock.advanceTimeByFrame()
            onAllNodesWithContentDescription("Generated image").fetchSemanticsNodes().isNotEmpty()
        }
        recordFrames(12)
        mainClock.autoAdvance = true
        mainClock.advanceTimeBy(650)
        onNodeWithContentDescription("Generated image").assertIsDisplayed()
        assertEquals(initialBounds, onNodeWithTag("chat-image-stage").fetchSemanticsNode().boundsInRoot,
            "A square image must stay in place from preparation through final decode")
        onNodeWithTag("chat-image-projection").assertDoesNotExist()
        onNodeWithText("Finalizing").assertDoesNotExist()
        saveModelHubEvidence("image-finished.png")
    }

    @Test
    fun theWaitingSignalYieldsToWritingThenClearsForCopy() = runComposeUiTest {
        mainClock.autoAdvance = false
        val capture = System.getenv("CARAML_CAPTURE_REVEAL") == "true"
        val model = LocalModelPreviewProvider().values.first()
        val question = ChatMessage("q", MessageRole.User, "Name a robot gardener and give it a tiny backstory.")
        var started by mutableStateOf(false)
        var thoughts by mutableStateOf("")
        var text by mutableStateOf("")
        var complete by mutableStateOf(false)
        var tokens by mutableStateOf(0)
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
                LocalNavigationMenuAction provides {},
            ) {
                CaraMLTheme(ThemePreferences(themeMode = ThemeMode.DARK)) {
                    Box(Modifier.requiredSize(376.dp, 740.dp).testTag("visual-root")) {
                        ChatScreenContent(
                            uiState = ChatUiState.Ready(
                                messages = if (!started) persistentListOf() else persistentListOf(question, ChatMessage(
                                    "a", MessageRole.Assistant, if (complete) text else "",
                                    thinking = if (complete) thoughts else null,
                                    inferenceMetrics = if (complete) InferenceMetrics(100.0, tokens, 4100) else null,
                                    delivery = if (complete) MessageDelivery.Complete else null,
                                )),
                                selectedModel = model, isGenerating = started && !complete,
                            ),
                            streamingState = {
                                if (!started || complete) StreamingState() else StreamingState(
                                    streamingMessageId = "a", streamingText = text, streamingThinkingText = thoughts,
                                    liveStats = if (tokens > 0) LiveGenerationStats(120 + tokens, 2048, tokens, 10.0) else null,
                                )
                            },
                            onSelectModel = {}, onSendMessage = {
                                assertEquals(question.text, it)
                                started = true
                            }, onCancelGeneration = {},
                            onNavigateToSearch = {}, modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        var index = 0
        fun advance(count: Int) {
            if (!capture) return mainClock.advanceTimeBy(count * 48L)
            repeat(count) {
                mainClock.advanceTimeBy(48)
                saveModelHubEvidence("chat-motion/frame-${(index++).toString().padStart(3, '0')}.png")
            }
        }
        advance(18)
        onNodeWithTag("chat-composer").performTextInput(question.text)
        advance(10)
        fun editorY() = onNodeWithTag("create-command").fetchSemanticsNode().boundsInRoot.top
        val origin = editorY()
        onNodeWithContentDescription("Send message").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.OnClick,
        )
        advance(4)
        val moving = editorY()
        advance(16)
        val dock = editorY()
        assertTrue(moving > origin && moving < dock, "Expected the editor to move from $origin through $moving to $dock")
        onNodeWithText("Getting ready").assertIsDisplayed()
        runOnIdle { thoughts = "A seed counter with a tiny garden of its own."; tokens = 12 }
        advance(22)
        onNodeWithText("Thinking").assertIsDisplayed()
        onNodeWithTag("chat-thinking-orbit", useUnmergedTree = true).assertIsDisplayed()
        saveModelHubEvidence("chat-thinking.png")
        val parts = listOf(
            "**Pip**", " was built", " to count seeds.", "\n\nOne spring,",
            " a sunflower", " grew through", " a gap in", " its left boot.",
            " Pip has", " been walking", " very carefully", " ever since.",
        )
        for ((index, part) in parts.withIndex()) {
            runOnIdle { text += part; tokens = 12 + (index + 1) * 30 / parts.size }
            advance(5)
        }
        onNodeWithText("Thoughts").assertIsDisplayed()
        onNodeWithText("Writing").assertIsDisplayed()
        onNodeWithContentDescription("Copy reply").assertDoesNotExist()
        onNodeWithTag("chat-reply-wave").assertIsDisplayed()
        onNodeWithTag("chat-live-count").assertTextEquals("42 tokens")
        onNodeWithContentDescription("Generation details").assertIsDisplayed()
        val replyBody = onNodeWithTag("chat-assistant-reply-a")
        val writingTop = replyBody.fetchSemanticsNode().boundsInRoot.top
        saveModelHubEvidence("chat-writing.png")
        runOnIdle { complete = true }
        advance(8)
        mainClock.autoAdvance = true
        onNodeWithTag("chat-reply-wave").assertDoesNotExist()
        assertEquals(writingTop, replyBody.fetchSemanticsNode().boundsInRoot.top,
            "Finishing a reply must not shift the first line")
        onNodeWithContentDescription("Copy reply").assertIsDisplayed()
        onNodeWithTag("chat-live-count").assertDoesNotExist()
        onNodeWithText("42 tokens").assertIsDisplayed()
        saveModelHubEvidence("chat-complete.png")
    }

    @Test
    fun typingDuringGenerationKeepsStopAndPreservesTheNextDraft() = runComposeUiTest {
        var stopped by mutableStateOf(false)
        var sends = 0
        setContent {
            CaraMLTheme(ThemePreferences(reduceMotion = true)) {
                ChatScreenContent(
                    uiState = ChatUiState.Ready(
                        messages = persistentListOf(
                            ChatMessage("question", MessageRole.User, "Name a robot gardener"),
                            ChatMessage("reply", MessageRole.Assistant, if (stopped) "BotTend" else ""),
                        ), isGenerating = !stopped,
                    ),
                    streamingState = {
                        if (stopped) StreamingState() else StreamingState(
                            streamingMessageId = "reply", streamingText = "BotTend",
                        )
                    },
                    onSelectModel = {}, onSendMessage = { sends++ },
                    onCancelGeneration = { stopped = true }, onNavigateToSearch = {},
                    modifier = Modifier.requiredSize(376.dp, 740.dp),
                )
            }
        }
        onNodeWithText("Writing").assertIsDisplayed()
        onNodeWithTag("chat-composer").performTextInput("Give me two more names")
        onNodeWithContentDescription("Stop generation").performClick()
        onNodeWithTag("chat-composer").assertTextContains("Give me two more names")
        onNodeWithContentDescription("Copy reply").assertIsDisplayed()
        onNodeWithContentDescription("Send message").assertIsEnabled()
        assertEquals(0, sends)
    }

    @Test
    fun reducedMotionHoldsTheWaitingFrameAndCancellationDropsIt() = runComposeUiTest {
        var pending by mutableStateOf(true)
        setContent {
            CaraMLTheme(ThemePreferences(reduceMotion = true, softEffects = false)) {
                MessageBubble(
                    message = ChatMessage("pending", MessageRole.Assistant, ""),
                    showMediaPending = pending, isStreaming = pending,
                    modifier = Modifier.requiredSize(340.dp, 540.dp),
                )
            }
        }
        val placeholder = onNodeWithTag("chat-image-placeholder")
        val before = placeholder.captureToImage().toPixelMap()
        mainClock.advanceTimeBy(920)
        val after = placeholder.captureToImage().toPixelMap()
        for (x in 0 until before.width step 8) for (y in 0 until before.height step 8) {
            assertEquals(before[x, y], after[x, y])
        }
        runOnIdle { pending = false }
        onNodeWithTag("chat-image-stage").assertDoesNotExist()
        onNodeWithContentDescription("Generated image").assertDoesNotExist()
    }

    @Test
    fun summaryExpandsAndSingleTokenNeverClaimsZeroThroughput() = runComposeUiTest {
        var metrics by mutableStateOf(InferenceMetrics(100.0, 42, 4200))
        setContent {
            CaraMLTheme(ThemePreferences(reduceMotion = true)) {
                MessageBubble(
                    message = ChatMessage("reply", MessageRole.Assistant, "Five", inferenceMetrics = metrics),
                    modifier = Modifier.requiredSize(320.dp, 320.dp),
                )
            }
        }
        onNodeWithText("42 tokens").assertIsDisplayed()
        onNodeWithText("10.0 tok/s").assertDoesNotExist()
        onNodeWithTag("chat-reply-metrics").performClick()
        onNodeWithText("10.0 tok/s").assertIsDisplayed()
        onNodeWithText("4.2 s from first to last token").assertIsDisplayed()
        onNodeWithText("Close").performClick()
        runOnIdle { metrics = InferenceMetrics(0.0, 1, 12) }
        onNodeWithText("1 token").assertIsDisplayed()
        onNodeWithTag("chat-reply-metrics").performClick()
        onNodeWithText("12 ms from first to last token").assertIsDisplayed()
        onNodeWithText("0.0 tok/s", substring = true).assertDoesNotExist()
    }

    private fun testPattern(): ByteArray {
        val image = BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB)
        for (y in 0..31) for (x in 0..31) image.setRGB(x, y, if (x > y) 0xFB7453 else 0x472288)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }
}
