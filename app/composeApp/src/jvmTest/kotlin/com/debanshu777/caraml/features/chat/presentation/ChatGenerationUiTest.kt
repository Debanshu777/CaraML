@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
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
import com.debanshu777.caraml.features.chat.presentation.components.ChatEditorSurface
import com.debanshu777.caraml.features.chat.presentation.components.ConversationComposerControls
import com.debanshu777.caraml.features.chat.presentation.components.MessageBubble
import com.debanshu777.caraml.features.chat.presentation.components.providers.LocalModelPreviewProvider
import com.debanshu777.caraml.features.modelhub.presentation.search.saveModelHubEvidence
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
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
    fun contextLimitKeepsTheFooterInPlaceAndContinueAboveTheComposer() = runComposeUiTest {
        val answer = "The night sky is clear. ".repeat(60)
        val row = ChatMessage("sky", MessageRole.Assistant, "")
        val saved = row.copy(text = answer, delivery = MessageDelivery.ContextLimit,
            inferenceMetrics = InferenceMetrics(100.0, 4092, 65000))
        var writing by mutableStateOf(true)
        var compacting by mutableStateOf(false)
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
                LocalCreateImeInsetsOverride provides WindowInsets(0),
            ) {
                CaraMLTheme(ThemePreferences(reduceMotion = true)) {
                    ChatScreenContent(
                        uiState = ChatUiState.Ready(
                            messages = persistentListOf(ChatMessage("q", MessageRole.User, "Stars"), if (writing) row else saved),
                            isGenerating = writing || compacting,
                        ),
                        streamingState = {
                            if (writing) StreamingState(streamingMessageId = row.id, streamingText = answer, isCompacting = compacting,
                                liveStats = LiveGenerationStats(4092, 4096, 4092, 63.0))
                            else StreamingState(isCompacting = compacting)
                        },
                        onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                        modifier = Modifier.requiredSize(360.dp, 740.dp),
                    )
                }
            }
        }
        val footer = onNodeWithTag("chat-reply-footer-sky")
        val before = footer.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val editor = onNodeWithTag("chat-composer")
        val editorTop = editor.fetchSemanticsNode().boundsInRoot.top
        runOnIdle { compacting = true }
        onNodeWithTag("chat-context-maintenance").assertIsDisplayed()
        onNodeWithText("Writing").assertDoesNotExist()
        onNodeWithText("Continue").assertDoesNotExist()
        onNodeWithContentDescription("Stop generation").assertIsDisplayed()
        onNodeWithText("The night sky is clear.", substring = true).assertExists()
        onNodeWithText("4092 tokens").assertIsDisplayed()
        assertEquals(before, footer.fetchSemanticsNode().boundsInRoot)
        assertEquals(editorTop, editor.fetchSemanticsNode().boundsInRoot.top)
        runOnIdle { compacting = false }
        onNodeWithTag("chat-context-maintenance").assertDoesNotExist()
        onNodeWithText("Writing").assertIsDisplayed()
        onNodeWithText("Continue").assertDoesNotExist()
        runOnIdle { writing = false }
        onNodeWithText("This reply reached the context limit").assertIsDisplayed()
        val button = onNodeWithText("Continue").assertIsDisplayed().fetchSemanticsNode()
        assertTrue(button.boundsInRoot.bottom <= editor.fetchSemanticsNode().boundsInRoot.top)
    }

    @Test
    fun composerActionsSurviveGenerationAndOnlyTheFinishedReplyCanBeRead() = runComposeUiTest {
        var writing by mutableStateOf(false)
        var complete by mutableStateOf(false)
        var output by mutableStateOf("One")
        var spoken = ""
        var modelClicks = 0
        var micClicks = 0
        setContent {
            CaraMLTheme(ThemePreferences(reduceMotion = true)) {
                androidx.compose.foundation.layout.Column(Modifier.requiredSize(376.dp, 540.dp)) {
                    ConversationComposerControls(
                        generationMode = GenerationMode.Text, modelName = "Local model",
                        isGenerating = writing, canSend = true, onSend = { writing = true },
                        onStop = {}, onModelClick = { modelClicks++ }, onDictate = { micClicks++ },
                        onCancelDictation = null, dictationLabel = null, inline = true,
                        liveStats = { LiveGenerationStats(120, 2048, 1, 10.0) },
                    )
                    if (writing || complete) MessageBubble(
                        ChatMessage("answer", MessageRole.Assistant, output),
                        isStreaming = writing, onReadAloud = { _, text -> spoken = text },
                    )
                }
            }
        }
        val picker = onNodeWithTag("chat-model-picker")
        val mic = onNodeWithTag("chat-dictate")
        val pickerId = picker.assertIsDisplayed().fetchSemanticsNode().id
        val micId = mic.assertIsDisplayed().fetchSemanticsNode().id
        onNodeWithContentDescription("Send message").performClick()
        picker.assertDoesNotExist()
        mic.assertDoesNotExist()
        onNodeWithContentDescription("Copy reply").assertDoesNotExist()
        onNodeWithContentDescription("Read aloud").assertDoesNotExist()
        onNodeWithContentDescription("Stop generation").assertIsDisplayed()
        onNodeWithText("Writing").assertIsDisplayed()
        runOnIdle { output = "One final answer."; complete = true; writing = false }
        assertEquals(pickerId, picker.assertIsDisplayed().fetchSemanticsNode().id)
        assertEquals(micId, mic.assertIsDisplayed().fetchSemanticsNode().id)
        onNodeWithText("Writing").assertDoesNotExist()
        onNodeWithContentDescription("Copy reply").assertIsDisplayed()
        onNodeWithContentDescription("Read aloud").performClick()
        picker.performClick()
        mic.performClick()
        runOnIdle {
            assertEquals("One final answer.", spoken)
            assertEquals(1, modelClicks)
            assertEquals(1, micClicks)
        }
    }

    @Test
    fun growingReplyKeepsOneFooterAboveTheDraftThroughWrapsAndCompletion() {
        for ((width, scale) in listOf(376 to 1f, 320 to 2f)) runComposeUiTest {
            val prompt = ChatMessage("prompt", MessageRole.User, "Describe the night sky.")
            val answer = ChatMessage("sky", MessageRole.Assistant, "")
            val model = LocalModelPreviewProvider().values.first()
            val speech = ChatWindowUiTest.RenderOnlySpeech()
            var text by mutableStateOf("The night sky is clear. ".repeat(50))
            var count by mutableStateOf(99)
            var cleared by mutableStateOf(false)
            var complete by mutableStateOf(false)
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f, scale),
                    LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
                    LocalCreateImeInsetsOverride provides WindowInsets(0),
                ) {
                    CaraMLTheme(ThemePreferences(reduceMotion = scale > 1f)) {
                        Box(Modifier.requiredSize(width.dp, 780.dp)) {
                            ChatScreenContent(
                                uiState = ChatUiState.Ready(
                                    messages = persistentListOf(prompt, if (!complete) answer else answer.copy(
                                        text = text, delivery = MessageDelivery.Complete,
                                        inferenceMetrics = InferenceMetrics(100.0, count, 14000),
                                    )),
                                    selectedModel = model, isGenerating = !complete,
                                ),
                                streamingState = {
                                    if (cleared) StreamingState() else StreamingState(
                                        streamingMessageId = answer.id, streamingText = text,
                                        liveStats = LiveGenerationStats(200 + count, 8192, count, 10.0),
                                    )
                                },
                                onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {},
                                onNavigateToSearch = {}, speechService = speech, modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
            val editor = onNodeWithTag("chat-composer")
            editor.performTextInput("Next question")
            val footer = onNodeWithTag("chat-reply-footer-sky")
            val metrics = onNodeWithTag("chat-reply-metrics")
            val body = onNodeWithTag("chat-assistant-reply-sky")
            val list = onNodeWithTag("chat-message-list")
            // ScrollBy uses the list's logical axis, which points up when anchored at the end.
            val axis = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            fun scrollDown(pixels: Float) = list.performSemanticsAction(SemanticsActions.ScrollBy) {
                it(0f, if (axis.reverseScrolling) -pixels else pixels)
            }
            // Return to the end after focusing the draft, as a reader would.
            scrollDown(50_000f)
            val original = footer.assertIsDisplayed().fetchSemanticsNode()
            val bounds = original.boundsInRoot
            val button = metrics.fetchSemanticsNode()
            val buttonBounds = button.boundsInRoot
            assertTrue(bounds.bottom <= editor.fetchSemanticsNode().boundsInRoot.top)
            assertTrue(bounds.height >= 48f && buttonBounds.right == bounds.right)
            val originalHeight = body.fetchSemanticsNode().size.height
            fun checkFooter() {
                val current = footer.fetchSemanticsNode()
                assertEquals(original.id, current.id)
                assertEquals(bounds, current.boundsInRoot, "Footer moved at ${width}dp, count $count")
                assertEquals(button.id, metrics.fetchSemanticsNode().id)
                assertEquals(buttonBounds, metrics.fetchSemanticsNode().boundsInRoot)
            }
            mainClock.autoAdvance = false
            for (next in listOf(100, 999, 1000)) {
                runOnIdle { count = next; text += "A bright star comes into view above the trees. " }
                repeat(5) {
                    mainClock.advanceTimeByFrame()
                    checkFooter()
                }
                onNodeWithText("$next tokens").assertIsDisplayed()
            }
            assertTrue(body.fetchSemanticsNode().size.height > originalHeight)
            mainClock.autoAdvance = true
            scrollDown(-240f)
            footer.assertIsNotDisplayed()
            val readingY = body.fetchSemanticsNode().positionInRoot.y
            val readingHeight = body.fetchSemanticsNode().size.height
            runOnIdle { text += "Look toward the east. ".repeat(10) }
            waitUntil(timeoutMillis = 5_000) { body.fetchSemanticsNode().size.height > readingHeight }
            assertEquals(readingY, body.fetchSemanticsNode().positionInRoot.y)
            scrollDown(50_000f)
            checkFooter()
            metrics.performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("10.0 tok/s").assertIsDisplayed()
            metrics.performSemanticsAction(SemanticsActions.OnClick)
            editor.assertIsFocused()
            mainClock.autoAdvance = false
            // Exercise the two lifecycle collections delivering the last frame separately.
            runOnIdle { if (scale == 1f) cleared = true else complete = true }
            mainClock.advanceTimeByFrame()
            onNodeWithText("Writing").assertDoesNotExist()
            onNodeWithText("1000 tokens").assertIsDisplayed()
            checkFooter()
            runOnIdle { complete = true; cleared = true }
            mainClock.advanceTimeByFrame()
            checkFooter()
            onNodeWithText("Writing").assertDoesNotExist()
            onNodeWithContentDescription("Copy reply").assertIsDisplayed()
            onNodeWithContentDescription("Read aloud").assertIsDisplayed()
            onNodeWithText("1000 tokens").assertIsDisplayed()
            editor.assertIsDisplayed().assertTextContains("Next question").assertIsFocused()
        }
    }

    @Test
    fun repeatedNoAnswerTurnsKeepIndependentThoughtsAndStatistics() = runComposeUiTest {
        val prompt = "explain to me what is dark matter like I am 5 years old"
        val thought = "Dark matter is a form of matter that does not interact with electromagnetic fields, " +
            "and the fundamental properties of such matter are unknown."
        val messages = persistentListOf(
            ChatMessage("p1", MessageRole.User, prompt),
            ChatMessage("a1", MessageRole.Assistant, "", thinking = "First attempt",
                inferenceMetrics = InferenceMetrics(500.0, 8, 3500), delivery = MessageDelivery.NoAnswer),
            ChatMessage("p2", MessageRole.User, prompt),
            ChatMessage("a2", MessageRole.Assistant, "", thinking = thought,
                inferenceMetrics = InferenceMetrics(560.0, 25, 13600), delivery = MessageDelivery.NoAnswer),
        )
        val model = LocalModelPreviewProvider().values.first()
        val conversation = ActiveConversation(id = "dark-matter")
        var sent: String? = null
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
                LocalNavigationMenuAction provides {},
            ) {
                CaraMLTheme(ThemePreferences(themeMode = ThemeMode.DARK, reduceMotion = true)) {
                    Box(Modifier.requiredSize(376.dp, 784.dp).testTag("visual-root")) {
                        ChatScreenContent(
                            uiState = ChatUiState.Ready(messages = messages, selectedModel = model),
                            activeConversation = conversation, onBranch = {}, onNewChat = {},
                            onSelectModel = {}, onSendMessage = { sent = it }, onCancelGeneration = {},
                            onNavigateToSearch = {}, modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        val counts = onAllNodesWithTag("chat-reply-metrics")
        val thoughts = onAllNodesWithTag("chat-thoughts-toggle")
        saveModelHubEvidence("reply-collapsed.png")
        counts[1].performClick()
        saveModelHubEvidence("reply-expanded.png")
        onNodeWithText("1.8 tok/s").assertIsDisplayed()
        onNodeWithText("13.6 s", substring = true).assertDoesNotExist()
        onNodeWithText("Hide stats").assertIsDisplayed()
        val tokens = onNodeWithText("25 tokens").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val rate = onNodeWithText("1.8 tok/s").fetchSemanticsNode().boundsInRoot
        assertTrue(tokens.right < rate.left && tokens.center.y == rate.center.y)
        onNodeWithText("2.0 tok/s").assertDoesNotExist()
        onNode(isDialog()).assertDoesNotExist()
        onNodeWithText("Close").assertDoesNotExist()
        onAllNodes(hasText(prompt) and hasAnyAncestor(hasTestTag("chat-message-list"))).assertCountEquals(2)
        onAllNodesWithText("The model finished without an answer").assertCountEquals(2)
        for (index in 0..1) {
            val count = counts[index].fetchSemanticsNode().boundsInRoot
            val toggle = thoughts[index].fetchSemanticsNode().boundsInRoot
            assertEquals(toggle.center.y, count.center.y)
            assertTrue(toggle.right <= count.left && count.height >= 48f && toggle.height >= 48f)
        }
        val second = counts[1].fetchSemanticsNode().boundsInRoot
        val ribbon = onNodeWithTag("chat-stats-ribbon").fetchSemanticsNode().boundsInRoot
        assertTrue(ribbon.top >= second.bottom && ribbon.height < 48f)
        assertEquals(thoughts[1].fetchSemanticsNode().boundsInRoot.left, ribbon.left)
        assertEquals(second.right, ribbon.right)
        thoughts[1].performClick()
        onNodeWithText(thought).assertIsDisplayed()
        onNodeWithText("1.8 tok/s").assertIsDisplayed()
        saveModelHubEvidence("reply-thoughts-and-stats.png")
        counts[1].performClick()
        onNodeWithText(thought).assertIsDisplayed()
        onNodeWithTag("chat-stats-ribbon").assertDoesNotExist()
        thoughts[1].performClick()
        counts[0].performClick()
        onNodeWithText("2.0 tok/s").assertIsDisplayed()
        onNodeWithText("1.8 tok/s").assertDoesNotExist()
        onNodeWithText("Try again").assertIsDisplayed().performClick()
        assertEquals(prompt, sent)
        onNodeWithText("Edit prompt").performClick()
        onNodeWithTag("chat-composer").assertTextContains(prompt)
    }

    @Test
    fun narrowReasoningReplyWrapsAtDoubleTextSizeAndResetsOnReplacement() = runComposeUiTest {
        var id by mutableStateOf("first")
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                CaraMLTheme(ThemePreferences(themeMode = ThemeMode.LIGHT, reduceMotion = true, softEffects = false)) {
                    Box(Modifier.requiredSize(320.dp, 600.dp).testTag("visual-root")) {
                        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                            MessageBubble(
                                message = ChatMessage(id, MessageRole.Assistant, "", thinking = "Thinking text",
                                    inferenceMetrics = InferenceMetrics(560.0, 25, 13600),
                                    delivery = MessageDelivery.NoAnswer),
                                modifier = Modifier.padding(horizontal = 18.dp),
                            )
                        }
                    }
                }
            }
        }
        val count = onNodeWithTag("chat-reply-metrics")
        val thoughts = onNodeWithTag("chat-thoughts-toggle")
        val root = onNodeWithTag("visual-root").fetchSemanticsNode().boundsInRoot
        val hit = count.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val toggle = thoughts.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(!hit.overlaps(toggle) && hit.height >= 48f && toggle.height >= 48f)
        count.performClick()
        count.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))
        val tokens = onNodeWithText("25 tokens").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val rate = onNodeWithText("1.8 tok/s").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val ribbon = onNodeWithTag("chat-stats-ribbon").fetchSemanticsNode().boundsInRoot
        assertEquals(root.left + 18f, ribbon.left)
        assertEquals(root.right - 18f, ribbon.right)
        assertTrue(tokens.right < rate.left && tokens.center.y == rate.center.y)
        for (rect in listOf(hit, toggle, rate, tokens)) {
            assertTrue(rect.left >= root.left + 18f && rect.right <= root.right - 18f)
        }
        saveModelHubEvidence("reply-320-200.png")
        runOnIdle { id = "second" }
        onNodeWithTag("chat-stats-ribbon").assertDoesNotExist()
        count.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
    }

    @Test
    fun liveReplyAndContextDisclosuresStayIndependentAtPhoneAndLargeTextSizes() {
        for ((width, scale) in listOf(376 to 1f, 320 to 2f)) runComposeUiTest {
            val model = LocalModelPreviewProvider().values.first()
            val speech = ChatWindowUiTest.RenderOnlySpeech()
            var stats by mutableStateOf<LiveGenerationStats?>(LiveGenerationStats(512, 2048, 25, 1.8))
            var keyboard by mutableStateOf(false)
            var landscape by mutableStateOf(false)
            var stopped = false
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f, scale),
                    LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
                    LocalCreateImeInsetsOverride provides WindowInsets(bottom = if (keyboard) 280.dp else 0.dp),
                    LocalNavigationMenuAction provides {},
                ) {
                    CaraMLTheme(ThemePreferences(themeMode = ThemeMode.DARK, reduceMotion = scale > 1f)) {
                        val viewport = if (landscape) Modifier.requiredSize(640.dp, 380.dp)
                            else Modifier.requiredSize(width.dp, 780.dp)
                        Box(viewport.testTag("visual-root")) {
                            ChatScreenContent(
                                uiState = ChatUiState.Ready(messages = persistentListOf(
                                    ChatMessage("prompt", MessageRole.User, "What is dark matter?"),
                                    ChatMessage("answer", MessageRole.Assistant, ""),
                                ), selectedModel = model, isGenerating = true),
                                activeConversation = ActiveConversation("dark-matter"), onNewChat = {}, onBranch = {},
                                streamingState = { StreamingState(streamingMessageId = "answer",
                                    streamingText = "We can see its pull on stars.", liveStats = stats) },
                                onSelectModel = {}, onSendMessage = {}, onCancelGeneration = { stopped = true },
                                onNavigateToSearch = {}, speechService = speech, modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
            val ring = onNodeWithTag("chat-context-ring", useUnmergedTree = true)
            val context = onNodeWithContentDescription("Context usage,", substring = true)
            val stop = onNodeWithContentDescription("Stop generation")
            val field = onNodeWithTag("chat-composer")
            val toggle = onNodeWithTag("chat-reply-metrics")
            val bar = onNodeWithTag("chat-stats-ribbon")
            fun progress() = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
                useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
            val origin = ring.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val stopBounds = stop.fetchSemanticsNode().boundsInRoot
            val fieldBounds = field.fetchSemanticsNode().boundsInRoot
            val targetBounds = context.fetchSemanticsNode().boundsInRoot
            fun assertComposerFixed() {
                assertEquals(fieldBounds, field.fetchSemanticsNode().boundsInRoot)
                assertEquals(targetBounds, context.fetchSemanticsNode().boundsInRoot)
                assertEquals(origin, ring.fetchSemanticsNode().boundsInRoot)
                assertEquals(stopBounds, stop.fetchSemanticsNode().boundsInRoot)
            }
            assertEquals(.25f, progress())
            context.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            stop.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            assertTrue(!targetBounds.overlaps(stopBounds) && !targetBounds.overlaps(fieldBounds))
            onNodeWithTag("chat-model-picker").assertDoesNotExist()
            onNodeWithTag("chat-dictate").assertDoesNotExist()
            // The retained text exists at zero alpha. Check rendered ink against
            // the dark composer instead of inferring visibility from semantics.
            fun hasCountInk(value: String): Boolean {
                val pixels = onNodeWithText(value).captureToImage().toPixelMap()
                for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                    if (pixels[x, y].green > .55f) return true
                }
                return false
            }
            val label = onNodeWithText("512 / 2048")
            val labelId = label.fetchSemanticsNode().id
            val labelBounds = label.fetchSemanticsNode().boundsInRoot
            label.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility))
                .assertHasNoClickAction()
            assertTrue(!hasCountInk("512 / 2048"))
            label.performTouchInput { click() }
            context.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
            onNodeWithTag("chat-generation-details").assertDoesNotExist()
            bar.assertDoesNotExist()
            saveModelHubEvidence("context-$width-collapsed.png")
            toggle.performClick()
            val strip = bar.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val answer = onNodeWithTag("chat-assistant-reply-answer").fetchSemanticsNode().boundsInRoot
            assertEquals(answer.left, strip.left)
            assertEquals(answer.right, strip.right)
            val count = onNodeWithText("25 tokens").fetchSemanticsNode().boundsInRoot
            val rate = onNodeWithText("1.8 tok/s").fetchSemanticsNode().boundsInRoot
            assertTrue(count.right < rate.left && count.center.y == rate.center.y)
            context.performSemanticsAction(SemanticsActions.RequestFocus)
            context.assertIsFocused()
            val id = context.fetchSemanticsNode().id
            context.performKeyInput { pressKey(Key.Enter) }
            assertEquals(id, context.assertIsFocused().fetchSemanticsNode().id)
            assertComposerFixed()
            val usage = onNodeWithText("512 / 2048", useUnmergedTree = true).assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            assertEquals(labelId, label.fetchSemanticsNode().id)
            assertEquals(labelBounds, usage)
            assertTrue(hasCountInk("512 / 2048"))
            assertTrue(usage.right <= origin.left && kotlin.math.abs(usage.center.y - origin.center.y) <= 1)
            assertTrue(!context.fetchSemanticsNode().boundsInRoot.overlaps(field.fetchSemanticsNode().boundsInRoot))
            onNode(isDialog()).assertDoesNotExist()
            saveModelHubEvidence("context-$width-expanded.png")
            runOnIdle { stats = LiveGenerationStats(2047, 2048, 26, 2.3) }
            assertComposerFixed()
            assertEquals(2047f / 2048, progress())
            val almostFull = ring.captureToImage().toPixelMap()
            onNodeWithText("26 tokens").assertIsDisplayed()
            onNodeWithText("2.3 tok/s").assertIsDisplayed()
            runOnIdle { stats = LiveGenerationStats(2048, 2048, 27, 2.3) }
            assertEquals(1f, progress())
            val full = ring.captureToImage().toPixelMap()
            assertTrue((0 until full.width).any { x -> almostFull[x, 1] != full[x, 1] },
                "The last gap must still be visible one token before the limit")
            onNodeWithText("2048 / 2048").assertIsDisplayed()
            saveModelHubEvidence("context-$width-full.png")
            runOnIdle { stats = LiveGenerationStats(2050, 2048, 28, 2.3) }
            assertEquals(1f, progress())
            onNodeWithText("2050 / 2048").assertIsDisplayed()
            context.performClick()
            assertTrue(!hasCountInk("2050 / 2048"))
            assertEquals(labelId, onNodeWithText("2050 / 2048").fetchSemanticsNode().id)
            assertComposerFixed()
            bar.assertIsDisplayed()
            runOnIdle { stats = LiveGenerationStats(15, 0, 29, 2.3) }
            ring.assertDoesNotExist()
            assertEquals(fieldBounds, field.fetchSemanticsNode().boundsInRoot)
            bar.assertIsDisplayed()
            runOnIdle { stats = LiveGenerationStats(8, 131072, 30, 2.3) }
            field.performClick().performTextInput("Next draft")
            runOnIdle { keyboard = true }
            runOnIdle { stats = LiveGenerationStats(9, 131072, 30, 2.3) }
            // Hidden ink retains its measured value. The accessible button is current.
            assertTrue(!hasCountInk("8 / 131072"))
            onNodeWithText("9 / 131072").assertDoesNotExist()
            onNodeWithContentDescription("Context usage, 9 of 131072 tokens").assertIsDisplayed()
            val dockedStop = stop.fetchSemanticsNode().boundsInRoot
            val draft = field.assertIsFocused().fetchSemanticsNode()
            val draftBounds = draft.boundsInRoot
            val dockedTarget = context.fetchSemanticsNode().boundsInRoot
            val dockedRing = ring.fetchSemanticsNode().boundsInRoot
            fun assertDraftFixed() {
                val current = field.assertIsFocused().assertTextContains("Next draft").fetchSemanticsNode()
                assertEquals(draft.id, current.id)
                assertEquals(draftBounds, current.boundsInRoot)
                assertEquals(dockedStop, stop.fetchSemanticsNode().boundsInRoot)
                assertEquals(dockedTarget, context.fetchSemanticsNode().boundsInRoot)
                assertEquals(dockedRing, ring.fetchSemanticsNode().boundsInRoot)
            }
            // An accessibility action can reveal the count while editing. Desktop
            // pointer presses, including injected touches, focus the button on down.
            context.performSemanticsAction(SemanticsActions.OnClick)
            assertTrue(hasCountInk("9 / 131072"))
            for (used in listOf(9, 10, 1000, 123456)) {
                runOnIdle { stats = LiveGenerationStats(used, 131072, 30, 2.3) }
                assertDraftFixed()
                val figures = onNodeWithText("$used / 131072").assertIsDisplayed()
                val layouts = mutableListOf<TextLayoutResult>()
                figures.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
                assertTrue(!layouts.single().hasVisualOverflow && layouts.single().lineCount == 1)
                val numbers = figures.fetchSemanticsNode().boundsInRoot
                assertTrue(numbers.right <= dockedTarget.left && !numbers.overlaps(draftBounds))
                assertTrue(kotlin.math.abs(numbers.center.y - dockedRing.center.y) <= 1)
            }
            assertTrue(!dockedTarget.overlaps(dockedStop) && !dockedTarget.overlaps(draftBounds))
            assertTrue(dockedTarget.bottom <= onNodeWithTag("visual-root").fetchSemanticsNode().boundsInRoot.bottom - 280f)
            saveModelHubEvidence("context-$width-draft.png")
            context.performSemanticsAction(SemanticsActions.OnClick)
            assertDraftFixed()
            context.performTouchInput { click() }
            context.assertIsFocused()
            assertEquals(draftBounds, field.fetchSemanticsNode().boundsInRoot)
            runOnIdle { stats = LiveGenerationStats(123457, 131072, 31, 2.3) }
            onNodeWithText("123457 / 131072").assertIsDisplayed()
            assertEquals(dockedTarget, context.assertIsFocused().fetchSemanticsNode().boundsInRoot)
            assertEquals(dockedStop, stop.fetchSemanticsNode().boundsInRoot)
            assertEquals(draftBounds, field.fetchSemanticsNode().boundsInRoot)

            // The short IME layout puts the active draft and controls in one row.
            context.performClick()
            runOnIdle { landscape = true; stats = LiveGenerationStats(9, 131072, 31, 2.3) }
            field.performClick()
            val inlineDraft = field.assertIsFocused().fetchSemanticsNode().boundsInRoot
            val inlineTarget = context.fetchSemanticsNode().boundsInRoot
            val inlineStop = stop.fetchSemanticsNode().boundsInRoot
            val menu = onNodeWithTag("chat-compact-navigation").fetchSemanticsNode().boundsInRoot
            context.performSemanticsAction(SemanticsActions.OnClick)
            for (used in listOf(9, 123456)) {
                runOnIdle { stats = LiveGenerationStats(used, 131072, 31, 2.3) }
                val figures = onNodeWithText("$used / 131072").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertTrue(inlineDraft.right <= menu.left && menu.right <= figures.left)
                assertTrue(figures.right <= inlineTarget.left && inlineTarget.right <= inlineStop.left)
                assertEquals(inlineDraft, field.assertIsFocused().assertTextContains("Next draft").fetchSemanticsNode().boundsInRoot)
                assertEquals(inlineTarget, context.fetchSemanticsNode().boundsInRoot)
                assertEquals(inlineStop, stop.fetchSemanticsNode().boundsInRoot)
            }
            saveModelHubEvidence("context-landscape-$scale.png")
            runOnIdle { stats = null }
            ring.assertDoesNotExist()
            bar.assertDoesNotExist()
            stop.performClick()
            assertTrue(stopped)
        }
    }

    @Test
    fun contextTapsAndStreamUpdatesLeaveTheEditorGlassAlone() = runComposeUiTest {
        var used by mutableStateOf(9)
        var draws = 0
        var measures = 0
        // The probe shares the editor's frosted foreground layer, outside the
        // context slot. Count recordings, not GPU presentations of that layer.
        val probe = Modifier.drawBehind { draws++ }.layout { measurable, constraints ->
            measures++
            val child = measurable.measure(constraints)
            layout(child.width, child.height) { child.placeRelative(0, 0) }
        }
        setContent {
            CaraMLTheme(ThemePreferences(themeMode = ThemeMode.DARK, softEffects = true)) {
                val glass = rememberHazeState()
                Box(Modifier.requiredSize(320.dp, 56.dp)) {
                    Box(Modifier.matchParentSize().hazeSource(glass).background(Color.DarkGray))
                    ChatEditorSurface(focused = false, active = true, backdrop = glass) {
                        Box(probe) {
                            ConversationComposerControls(
                                generationMode = GenerationMode.Text, modelName = null,
                                isGenerating = true, canSend = false, onModelClick = {}, onSend = {}, onStop = {},
                                onDictate = null, onCancelDictation = null, dictationLabel = null,
                                liveStats = { LiveGenerationStats(used, 131072, used, 2.3) },
                            )
                        }
                    }
                }
            }
        }
        val context = onNodeWithContentDescription("Context usage,", substring = true)
        context.assertIsDisplayed()
        waitForIdle()
        val before = draws to measures
        assertTrue(draws > 0 && measures > 0)
        runOnIdle { used = 100 }
        context.performTouchInput { click() }
        onNodeWithText("100 / 131072").assertIsDisplayed()
        runOnIdle { used = 123456 }
        onNodeWithContentDescription("Context usage, 123456 of 131072 tokens").assertIsDisplayed()
        context.performKeyInput { pressKey(Key.Enter) }
        context.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
        runOnIdle { assertEquals(before, draws to measures, "Editor draw and measure counts") }
    }

    @Test
    fun reducedMotionKeepsWaitingTextWithoutShimmer() = runComposeUiTest {
        setContent {
            CaraMLTheme(ThemePreferences(reduceMotion = true)) {
                MessageBubble(ChatMessage("reply", MessageRole.Assistant, ""), isStreaming = true)
            }
        }
        onNodeWithText("Getting ready").assertIsDisplayed()
        onNodeWithTag("waiting-shimmer").assertDoesNotExist()
    }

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
                CaraMLTheme(ThemePreferences(themeMode = ThemeMode.DARK)) {
                    Box(Modifier.requiredSize(390.dp, 740.dp).testTag("visual-root")) {
                        ChatScreenContent(
                            uiState = ChatUiState.Ready(messages = messages, selectedModel = model),
                            activeConversation = ActiveConversation("sunrise"), onNewChat = {}, onBranch = {},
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
        onNodeWithText("Incognito").assertIsDisplayed()
        onNodeWithContentDescription("Edit in a new chat").assertIsDisplayed()
        onNodeWithContentDescription("Copy code").assertIsDisplayed()
        onNodeWithContentDescription("Copy reply").assertIsDisplayed()
        onNodeWithText("87 tokens").assertIsDisplayed()
        saveModelHubEvidence("chat-markdown.png")
        onNodeWithTag("chat-reply-metrics").performClick()
        onNodeWithText("87 tokens").assertIsDisplayed()
        onNodeWithText("10.0 tok/s").assertIsDisplayed()
        onNodeWithText("8.6 s", substring = true).assertDoesNotExist()
        onNodeWithContentDescription("Copy reply").assertIsDisplayed()
        onNodeWithTag("chat-reply-metrics").performClick()
        onNodeWithTag("chat-stats-ribbon").assertDoesNotExist()
    }

    private fun ComposeUiTest.sampleEdges(): List<Color> {
        val pixels = onNodeWithTag("visual-root").captureToImage().toPixelMap()
        return (100 until pixels.height step 12).flatMap { y ->
            listOf(pixels[6, y], pixels[pixels.width - 6, y])
        }
    }

    @Test
    fun ambientDriftHoldsItsPhaseWhileWaitingAndWritingThenResumes() = runComposeUiTest {
        mainClock.autoAdvance = false
        val prompt = ChatMessage("q", MessageRole.User, "Name a robot gardener")
        val reply = ChatMessage("a", MessageRole.Assistant, "")
        var mode by mutableStateOf(GenerationMode.Text)
        var generating by mutableStateOf(false)
        var stream by mutableStateOf(StreamingState())
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
            ) {
                CaraMLTheme(ThemePreferences(themeMode = ThemeMode.DARK)) {
                    Box(Modifier.requiredSize(376.dp, 740.dp).testTag("visual-root")) {
                        ChatScreenContent(
                            uiState = ChatUiState.Ready(
                                messages = persistentListOf(prompt, if (generating) reply else reply.copy(text = "Pip")),
                                generationMode = mode, isGenerating = generating,
                            ),
                            streamingState = { stream }, onSelectModel = {}, onSendMessage = {},
                            onCancelGeneration = {}, onNavigateToSearch = {}, modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        mainClock.advanceTimeBy(500)
        val initial = sampleEdges()
        mainClock.advanceTimeBy(1_500)
        val moving = sampleEdges()
        runOnIdle {
            generating = true
            stream = StreamingState(streamingMessageId = "a")
        }
        mainClock.advanceTimeBy(250)
        onNodeWithTag("waiting-shimmer").assertIsDisplayed()
        val held = sampleEdges()
        // A final frame may render before Compose consumes the generation flag.
        fun changedSince(frame: List<Color>) = held.zip(frame).count { (a, b) -> a != b }
        assertTrue(changedSince(moving) < changedSince(initial), "Pausing should retain the current phase")
        mainClock.advanceTimeBy(350)
        assertEquals(held, sampleEdges(), "Waiting must keep the same pigment positions")
        runOnIdle { stream = stream.copy(streamingText = "Pip", liveStats = LiveGenerationStats(96, 512, 1, 1.8)) }
        mainClock.advanceTimeBy(500)
        onNodeWithText("Writing").assertIsDisplayed()
        onNodeWithContentDescription("Context usage, 96 of 512 tokens").assertIsDisplayed()
        assertEquals(held, sampleEdges(), "The first token must not restart drift")
        for ((index, suffix) in listOf(" counts", " the", " seeds.").withIndex()) {
            runOnIdle {
                stream = stream.copy(
                    streamingText = stream.streamingText + suffix,
                    liveStats = LiveGenerationStats(97 + index, 512, 2 + index, 1.8),
                )
            }
            mainClock.advanceTimeBy(80)
            assertEquals(held, sampleEdges(), "Streaming updates must leave the backdrop paused")
        }
        onNodeWithText("Pip counts the seeds.").assertIsDisplayed()
        runOnIdle { generating = false; stream = StreamingState() }
        mainClock.advanceTimeByFrame()
        assertEquals(held, sampleEdges(), "Resume from the held frame, without resetting the loop")
        mainClock.advanceTimeBy(1_000)
        assertTrue(held != sampleEdges(), "The background should move again after the reply")

        for (media in listOf(GenerationMode.Image, GenerationMode.Video)) {
            runOnIdle {
                mode = media
                generating = true
                stream = StreamingState(streamingMessageId = "a", pendingMediaGeneration = true)
            }
            mainClock.advanceTimeBy(500)
            val before = sampleEdges()
            mainClock.advanceTimeBy(1_000)
            assertTrue(before != sampleEdges(), "Media generation must keep its ambient motion")
        }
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
                            activeConversation = ActiveConversation("gardener"), onNewChat = {}, onBranch = {},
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
        val idleHeight = onNodeWithTag("create-command").fetchSemanticsNode().boundsInRoot.height
        onNodeWithTag("chat-composer").performClick()
        advance(6)
        onNodeWithTag("chat-composer").assertIsFocused()
        assertTrue(onNodeWithTag("create-command").fetchSemanticsNode().boundsInRoot.height > idleHeight)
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
        onNodeWithTag("waiting-mascot").assertIsDisplayed()
        onNodeWithTag("waiting-shimmer").assertIsDisplayed()
        runOnIdle { thoughts = "A seed counter with a tiny garden of its own."; tokens = 12 }
        advance(22)
        onNodeWithText("Thinking").assertIsDisplayed()
        onNodeWithTag("waiting-shimmer").assertDoesNotExist()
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
        onNodeWithTag("waiting-shimmer").assertDoesNotExist()
        onNodeWithTag("waiting-mascot").assertDoesNotExist()
        onNodeWithTag("chat-live-count").assertDoesNotExist()
        onNodeWithTag("chat-reply-metrics").assertIsDisplayed()
        onNodeWithTag("chat-context-ring", useUnmergedTree = true).assertIsDisplayed()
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
        onNodeWithText("42 tokens").assertIsDisplayed()
        onNodeWithText("4.2 s", substring = true).assertDoesNotExist()
        onNodeWithTag("chat-reply-metrics").performClick()
        runOnIdle { metrics = InferenceMetrics(0.0, 1, 12) }
        onNodeWithText("1 token").assertIsDisplayed()
        onNodeWithTag("chat-reply-metrics").performClick()
        onNodeWithText("1 token").assertIsDisplayed()
        onNodeWithText("12 ms", substring = true).assertDoesNotExist()
        onNodeWithText("0.0 tok/s", substring = true).assertDoesNotExist()
    }

    private fun testPattern(): ByteArray {
        val image = BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB)
        for (y in 0..31) for (x in 0..31) image.setRGB(x, y, if (x > y) 0xFB7453 else 0x472288)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }
}
