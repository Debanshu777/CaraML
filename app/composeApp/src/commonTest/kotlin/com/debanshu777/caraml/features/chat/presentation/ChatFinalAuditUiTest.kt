@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.drawer.FocusModeController
import com.debanshu777.caraml.core.drawer.LocalFocusModeController
import com.debanshu777.caraml.core.drawer.LocalNavigationMenuAction
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.core.ui.layout.AppNavigationLayout
import com.debanshu777.caraml.core.ui.layout.LocalAppNavigationLayout
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import com.debanshu777.caraml.core.ui.motion.auroraMotionPolicy
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.LiveGenerationStats
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.presentation.components.ChatIconAction
import com.debanshu777.caraml.features.chat.presentation.components.ContextProgressIndicator
import com.debanshu777.caraml.features.chat.presentation.components.GenerationActivity
import com.debanshu777.caraml.features.chat.presentation.components.MessageBubble
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChatFinalAuditUiTest {

    @Test
    fun onlySendAndStopKeepTheButtonSurfaceStillWhilePressed() = runComposeUiTest {
        mainClock.autoAdvance = false
        var generating by mutableStateOf(false)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    Column(Modifier.background(AppTheme.colors.surface)) {
                        ChatIconAction(
                            if (generating) "Stop generation" else "Send message",
                            if (generating) AppIcons.Stop else AppIcons.Send,
                            onClick = { generating = !generating }, primary = true,
                        )
                        ChatIconAction("Copy reply", AppIcons.Copy, onClick = {})
                    }
                }
            }
        }
        mainClock.advanceTimeByFrame()
        for (label in listOf("Send message", "Stop generation", "Copy reply")) {
            val button = onNodeWithContentDescription(label)
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            val idle = button.captureToImage().toPixelMap()
            button.performTouchInput { down(center) }
            mainClock.advanceTimeBy(150)
            val down = button.captureToImage().toPixelMap()
            // Sample the button face between the 20 dp icon and the outer focus stroke.
            if (label == "Copy reply") {
                assertTrue(idle[10, 24] != down[10, 24], "Secondary actions retain their ripple")
            } else {
                assertEquals(idle[10, 24], down[10, 24], "Unexpected ripple on $label")
                assertTrue((14..33).any { x -> (14..33).any { y -> idle[x, y] != down[x, y] } },
                    "Press scale should still change the $label glyph")
            }
            button.performTouchInput { up() }
            mainClock.advanceTimeBy(320)
        }
        onNodeWithContentDescription("Send message").assertIsDisplayed()
    }

    @Test
    fun completionReEnablesEarlierEditsWithoutReplayingTheIconSwap() = runComposeUiTest {
        mainClock.autoAdvance = false
        var generating by mutableStateOf(false)
        val earlier = ChatMessage("earlier", MessageRole.User, "An earlier question")
        setContent {
            MaterialTheme {
                Column(Modifier.requiredSize(320.dp, 160.dp).background(AppTheme.colors.surface)) {
                    MessageBubble(earlier, onBranch = {}, canSwitchChats = !generating)
                    ChatIconAction(
                        if (generating) "Stop" else "Send",
                        if (generating) AppIcons.Stop else AppIcons.Send,
                        onClick = {}, modifier = Modifier.testTag("send-stop"),
                    )
                }
            }
        }
        fun pixels(tag: String): IntArray {
            val image = onNodeWithTag(tag).captureToImage()
            return IntArray(image.width * image.height).also { image.readPixels(it) }
        }
        mainClock.advanceTimeByFrame()
        val edit = pixels("chat-branch-earlier")
        val send = pixels("send-stop")
        runOnIdle { generating = true }
        mainClock.advanceTimeBy(300)
        assertTrue(!edit.contentEquals(pixels("chat-branch-earlier")), "Edit must show the disabled tint")
        runOnIdle { generating = false }
        mainClock.advanceTimeByFrame()
        repeat(4) {
            assertTrue(edit.contentEquals(pixels("chat-branch-earlier")), "Edit moved on frame $it")
            mainClock.advanceTimeByFrame()
        }
        assertTrue(!send.contentEquals(pixels("send-stop")), "A real glyph change should still animate")
        mainClock.advanceTimeBy(220)
        assertTrue(send.contentEquals(pixels("send-stop")))
        assertTrue(edit.contentEquals(pixels("chat-branch-earlier")))
    }

    @Test
    fun focusedConversationKeepsDrawerAndSeparateComposerControlsAvailable() = runComposeUiTest {
        val focusController = FocusModeController()
        var mode by mutableStateOf(GenerationMode.Text)
        setContent {
            CompositionLocalProvider(
                LocalFocusModeController provides focusController,
                LocalNavigationMenuAction provides {},
                LocalAppNavigationLayout provides AppNavigationLayout.ModalSidebar,
                LocalDensity provides Density(1f, fontScale = 2f),
                LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
            ) {
                MaterialTheme {
                    ChatScreenContent(
                        uiState = readyState(
                            messages = persistentListOf(
                                ChatMessage(id = "first-turn", role = MessageRole.User, text = "Hello"),
                            ),
                        ).copy(generationMode = mode),
                        onSelectModel = {},
                        onSendMessage = {},
                        onCancelGeneration = {},
                        onNavigateToSearch = {},

                        modifier = Modifier.requiredSize(width = 320.dp, height = 780.dp),
                    )
                }
            }
        }

        runOnIdle { assertTrue(focusController.isActive) }
        onNodeWithTag("chat-model-picker").assertIsDisplayed()
        onNodeWithContentDescription("Send message").assertIsDisplayed()
        onAllNodesWithText("Write").assertCountEquals(0)
        onAllNodesWithText("Imagine").assertCountEquals(0)
        onAllNodesWithText("Animate").assertCountEquals(0)
        onNodeWithContentDescription("Open navigation menu").assertIsDisplayed()
        onNode(hasSetTextAction()).assertIsDisplayed()
    }

    @Test
    fun notchedLandscapeConversationConsumesScaffoldStartAndEndInsets() = runComposeUiTest {
        setContent {
            ChatAuditHost {
                ChatScreenContent(
                    uiState = readyState(
                        messages = persistentListOf(
                            ChatMessage(
                                id = "inset-probe",
                                role = MessageRole.Assistant,
                                text = "Inset probe output",
                            ),
                        ),
                    ),
                    onSelectModel = {},
                    onSendMessage = {},
                    onCancelGeneration = {},
                    onNavigateToSearch = {},
                    modifier = Modifier.requiredSize(width = 900.dp, height = 600.dp),
                )
            }
        }

        val scrollOwners = onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes()
        assertEquals(1, scrollOwners.size)
        val bounds = scrollOwners.single().boundsInRoot
        assertTrue(
            bounds.left >= 96f,
            "Conversation must begin after the 72dp start inset and 24dp page gutter: $bounds",
        )
        assertTrue(
            bounds.right <= 820f,
            "Conversation must end before the 56dp end inset and 24dp page gutter: $bounds",
        )
        val composer = onNodeWithTag("create-command").fetchSemanticsNode().boundsInRoot
        assertTrue(
            composer.left >= 96f && composer.right <= 820f,
            "Composer must remain inside the injected horizontal cutouts: $composer",
        )
        val options = onNodeWithTag("chat-model-picker").fetchSemanticsNode().boundsInRoot
        assertTrue(options.left >= 96f && options.right <= 820f,
            "Conversation options must remain inside injected cutouts: $options")

    }

    @Test
    fun lastMessageClearsMeasuredFourLineComposerAndStatsAtTwoHundredPercent() =
        runComposeUiTest {
            val initialMessages = buildList {
                repeat(12) { index ->
                    add(
                        ChatMessage(
                            id = "message-$index",
                            role = MessageRole.Assistant,
                            text = if (index == 11) "Terminal response" else "Response $index",
                        ),
                    )
                }
            }.toPersistentList()
            var generating by mutableStateOf(false)

            setContent {
                ChatAuditHost {
                    ChatScreenContent(
                        uiState = readyState(
                            messages = initialMessages,
                            isGenerating = generating,
                        ),
                        streamingState = {
                            StreamingState(
                                liveStats = LiveGenerationStats(
                                    contextUsed = 512,
                                    contextLimit = 4_096,
                                    outputTokenCount = 24,
                                    tokensPerSecond = 12.5,
                                ),
                            )
                        },
                        onSelectModel = {},
                        onSendMessage = {},
                        onCancelGeneration = {},
                        onNavigateToSearch = {},
                        modifier = Modifier.requiredSize(width = 900.dp, height = 600.dp),
                    )
                }
            }

            onNodeWithTag("chat-assistant-reply-message-11").assertIsDisplayed()
            val completeDraft = "Line one\nLine two\nLine three\nLine four"
            onNode(hasSetTextAction()).performTextInput(completeDraft)
            runOnIdle { generating = true }
            // Capping the visible editor must preserve the complete, scrollable draft.
            onNodeWithText(completeDraft).assertExists()

            val terminal = onNodeWithText("Terminal response").assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            val composer = onNodeWithTag("create-command").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(composer.left >= 96f && composer.right <= 820f,
                "Composer must remain inside the injected cutouts: $composer")
            assertTrue(terminal.bottom <= composer.top,
                "The last message must clear the measured composer: message=$terminal composer=$composer")
            onNodeWithText("Live output").assertDoesNotExist()
            onAllNodes(hasScrollToIndexAction()).assertCountEquals(1)
        }

    @Test
    fun tokenSizedContextChangesSettleImmediatelyEvenDuringALargerFill() = runComposeUiTest {
        var used by mutableStateOf(200)
        mainClock.autoAdvance = false
        setContent {
            MaterialTheme { ContextProgressIndicator(contextUsed = used, contextLimit = 2048) }
        }
        mainClock.advanceTimeByFrame()
        runOnIdle { used = 201 }
        mainClock.advanceTimeByFrame()
        assertEquals(201f / 2048, determinateProgress())
        runOnIdle { used = 1600 }
        mainClock.advanceTimeBy(64)
        assertTrue(determinateProgress() in (201f / 2048)..< (1600f / 2048))
        for (next in listOf(1601, 1609, 1629)) {
            runOnIdle { used = next }
            mainClock.advanceTimeByFrame()
            assertEquals(next.toFloat() / 2048, determinateProgress())
            onNodeWithContentDescription("Context usage, $next of 2048 tokens").assertIsDisplayed()
        }
        mainClock.advanceTimeBy(230)
        assertEquals(1629f / 2048, determinateProgress())
    }

    @Test
    fun contextProgressInterpolatesTowardReportedValueForOneHundredEightyMillis() =
        runComposeUiTest {
            var used by mutableStateOf(0)
            mainClock.autoAdvance = false
            setContent {
                MaterialTheme {
                    ContextProgressIndicator(contextUsed = used, contextLimit = 100)
                }
            }
            mainClock.advanceTimeByFrame()

            runOnIdle { used = 100 }
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeBy(90)
            val midway = determinateProgress()
            assertTrue(midway > 0f && midway < 1f, "Progress jumped instead of interpolating: $midway")

            mainClock.advanceTimeBy(100)
            assertEquals(1f, determinateProgress(), absoluteTolerance = 0.001f)
        }

    @Test
    fun generationProgressInterpolatesForOneHundredEightyMillisWithoutASecondAnimation() =
        runComposeUiTest {
            var progress by mutableStateOf(0f)
            mainClock.autoAdvance = false
            setContent {
                MaterialTheme {
                    GenerationActivity(
                        label = "Working locally",
                        progress = progress,
                        modifier = Modifier.testTag("generation-activity"),
                    )
                }
            }
            mainClock.advanceTimeByFrame()
            val signalBefore = signalAverage()

            runOnIdle { progress = 1f }
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeBy(90)
            val midway = determinateProgress()
            val signalMidway = signalAverage()
            assertTrue(midway > 0f && midway < 1f, "Progress jumped instead of interpolating: $midway")
            assertEquals(signalBefore, signalMidway, absoluteTolerance = 0.01f)

            mainClock.advanceTimeBy(100)
            assertEquals(1f, determinateProgress(), absoluteTolerance = 0.001f)
            val settledSignal = signalAverage()
            mainClock.advanceTimeBy(800)
            assertEquals(settledSignal, signalAverage(), absoluteTolerance = 0.01f)
        }

    @Test
    fun reducedContextDisclosureFadesWithoutAnimatingBoundsAndSettlesByNinetyMillis() =
        runComposeUiTest {
            mainClock.autoAdvance = false
            setContent {
                CompositionLocalProvider(
                    LocalAuroraMotionPolicy provides auroraMotionPolicy(durationScale = 0f),
                ) {
                    MaterialTheme {
                        Box(
                            Modifier
                                .requiredSize(width = 320.dp, height = 96.dp)
                                .background(AppTheme.colors.surface)
                                .testTag("context-host"),
                        ) {
                            ContextProgressIndicator(
                                contextUsed = 0,
                                contextLimit = 100,
                                modifier = Modifier.testTag("context-disclosure"),
                            )
                        }
                    }
                }
            }
            mainClock.advanceTimeByFrame()

            onNodeWithContentDescription("Context usage, 0 of 100 tokens").performClick()
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeBy(45)
            val midBounds = onNodeWithTag("context-disclosure").fetchSemanticsNode().boundsInRoot
            val midSignal = onNodeWithText("0 / 100")
                .captureToImage().toPixelMap().averageSignal()

            mainClock.advanceTimeBy(50)
            val settledBounds = onNodeWithTag("context-disclosure").fetchSemanticsNode().boundsInRoot
            val settledSignal = onNodeWithText("0 / 100")
                .captureToImage().toPixelMap().averageSignal()
            assertEquals(midBounds.left, settledBounds.left, absoluteTolerance = 0.5f)
            assertEquals(midBounds.top, settledBounds.top, absoluteTolerance = 0.5f)
            assertEquals(midBounds.width, settledBounds.width, absoluteTolerance = 0.5f)
            assertEquals(midBounds.height, settledBounds.height, absoluteTolerance = 0.5f)
            assertTrue(
                abs(midSignal - settledSignal) > 0.001f,
                "Reduced disclosure must visibly fade; mid=$midSignal settled=$settledSignal",
            )

            mainClock.advanceTimeBy(100)
            val afterBudgetSignal = onNodeWithText("0 / 100")
                .captureToImage().toPixelMap().averageSignal()
            assertEquals(
                settledSignal,
                afterBudgetSignal,
                absoluteTolerance = 0.01f,
                message = "Reduced disclosure must settle within the 90ms opacity budget",
            )
        }

    @Test
    fun thoughtsDisclosureHasOneFortyEightDpExpandCollapseActionAtTwoHundredPercent() =
        runComposeUiTest {
            setContent {
                AtTwoHundredPercent {
                    MaterialTheme {
                        MessageBubble(message = thoughtMessage())
                    }
                }
            }

            assertSingleDisclosureAction(state = "Collapsed", actionLabel = "Expand thoughts")
            onNodeWithTag("chat-thoughts-toggle", useUnmergedTree = true).performClick()
            onNodeWithText("Private reasoning").assertIsDisplayed()
            assertSingleDisclosureAction(state = "Expanded", actionLabel = "Collapse thoughts")
        }

    @Test
    fun thoughtsDisclosureExpansionSurvivesSaveableProviderRemoval() = runComposeUiTest {
        var mounted by mutableStateOf(true)
        setContent {
            val stateHolder = rememberSaveableStateHolder()
            AtTwoHundredPercent {
                MaterialTheme {
                    if (mounted) {
                        stateHolder.SaveableStateProvider("thoughts-disclosure") {
                            MessageBubble(message = thoughtMessage())
                        }
                    }
                }
            }
        }

        onNodeWithTag("chat-thoughts-toggle", useUnmergedTree = true).performClick()
        onNodeWithText("Private reasoning").assertIsDisplayed()
        runOnIdle { mounted = false }
        runOnIdle { mounted = true }
        assertSingleDisclosureAction(state = "Expanded", actionLabel = "Collapse thoughts")
        onNodeWithText("Private reasoning").assertIsDisplayed()
    }

    @Test
    fun contextFeedbackTintsOnlyWhilePressedAndOutlinesFocusWithoutChangingBounds() = runComposeUiTest {
        mainClock.autoAdvance = false
        val source = MutableInteractionSource()
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    Box(Modifier.requiredSize(240.dp, 48.dp).background(AppTheme.colors.surface)) {
                        ContextProgressIndicator(25, 100, interactionSource = source)
                    }
                }
            }
        }
        val button = onNodeWithContentDescription("Context usage, 25 of 100 tokens")
        val bounds = button.fetchSemanticsNode().boundsInRoot
        fun pixels() = button.captureToImage().toPixelMap()
        val idle = pixels()
        val focus = FocusInteraction.Focus()
        runOnIdle { assertTrue(source.tryEmit(focus)) }
        mainClock.advanceTimeByFrame()
        val focused = pixels()
        assertTrue(focused[24, 1] != idle[24, 1], "Focus must draw a visible outer stroke")
        assertEquals(idle[24, 24], focused[24, 24])
        for (cancel in listOf(false, true)) {
            val press = PressInteraction.Press(Offset.Zero)
            runOnIdle { assertTrue(source.tryEmit(press)) }
            mainClock.advanceTimeByFrame()
            val down = pixels()
            assertTrue(down[24, 24] != idle[24, 24], "Press feedback must appear on the next frame")
            assertEquals(focused[24, 1], down[24, 1])
            assertEquals(bounds, button.fetchSemanticsNode().boundsInRoot)
            runOnIdle {
                assertTrue(source.tryEmit(if (cancel) PressInteraction.Cancel(press) else PressInteraction.Release(press)))
            }
            mainClock.advanceTimeByFrame()
            assertEquals(idle[24, 24], pixels()[24, 24], "The tint must clear without a trailing animation")
        }
        runOnIdle { assertTrue(source.tryEmit(FocusInteraction.Unfocus(focus))) }
        mainClock.advanceTimeByFrame()
        assertEquals(idle[24, 1], pixels()[24, 1])
        assertEquals(bounds, button.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun contextDisclosureHasOneFortyEightDpExpandCollapseActionAtTwoHundredPercent() =
        runComposeUiTest {
            mainClock.autoAdvance = false
            setContent {
                AtTwoHundredPercent {
                    MaterialTheme {
                        ContextProgressIndicator(contextUsed = 25, contextLimit = 100)
                    }
                }
            }
            mainClock.advanceTimeByFrame()

            assertSingleDisclosureAction(
                state = "Collapsed",
                actionLabel = "Expand context usage",
            )
            onNode(hasClickAction(), useUnmergedTree = true).performClick()
            mainClock.advanceTimeByFrame()
            onNodeWithText("25 / 100").assertIsDisplayed()
            assertSingleDisclosureAction(
                state = "Expanded",
                actionLabel = "Collapse context usage",
            )
        }

    @Test
    fun contextDisclosureExpansionSurvivesSaveableProviderRemoval() = runComposeUiTest {
        var mounted by mutableStateOf(true)
        mainClock.autoAdvance = false
        setContent {
            val stateHolder = rememberSaveableStateHolder()
            AtTwoHundredPercent {
                MaterialTheme {
                    if (mounted) {
                        stateHolder.SaveableStateProvider("context-disclosure") {
                            ContextProgressIndicator(contextUsed = 25, contextLimit = 100)
                        }
                    }
                }
            }
        }
        mainClock.advanceTimeByFrame()

        onNode(hasClickAction(), useUnmergedTree = true).performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithText("25 / 100").assertIsDisplayed()
        runOnIdle { mounted = false }
        runOnIdle { mounted = true }
        mainClock.advanceTimeByFrame()
        assertSingleDisclosureAction(
            state = "Expanded",
            actionLabel = "Collapse context usage",
        )
        onNodeWithText("25 / 100").assertIsDisplayed()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.assertSingleDisclosureAction(
        state: String,
        actionLabel: String,
    ) {
        val disclosure = if (actionLabel.endsWith("thoughts")) {
            hasClickAction() and hasTestTag("chat-thoughts-toggle")
        } else hasClickAction()
        onAllNodes(disclosure, useUnmergedTree = true).assertCountEquals(1)
        val action = onNode(disclosure, useUnmergedTree = true)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode()
        assertEquals(state, action.config[SemanticsProperties.StateDescription])
        assertEquals(actionLabel, action.config[SemanticsActions.OnClick].label)
    }

    private fun androidx.compose.ui.test.ComposeUiTest.determinateProgress(): Float {
        val ranges = onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.ProgressBarRangeInfo] }
            .filterNot { it == ProgressBarRangeInfo.Indeterminate }
        assertEquals(1, ranges.size)
        return ranges.single().current
    }

    private fun androidx.compose.ui.test.ComposeUiTest.signalAverage(): Float {
        val pixels = onNodeWithTag("generation-activity-signal", useUnmergedTree = true)
            .captureToImage()
            .toPixelMap()
        var sum = 0f
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val color = pixels[x, y]
                sum += color.red + color.green + color.blue
            }
        }
        return sum / (pixels.width * pixels.height * 3f)
    }
}

@androidx.compose.runtime.Composable
private fun ChatAuditHost(content: @androidx.compose.runtime.Composable () -> Unit) {
    CompositionLocalProvider(
        LocalDensity provides Density(1f, fontScale = 2f),
        LocalAppNavigationLayout provides AppNavigationLayout.Rail,
        LocalCreateSafeDrawingInsetsOverride provides WindowInsets(
            left = 72.dp,
            top = 18.dp,
            right = 56.dp,
            bottom = 30.dp,
        ),
    ) {
        MaterialTheme(content = content)
    }
}

@androidx.compose.runtime.Composable
private fun AtTwoHundredPercent(content: @androidx.compose.runtime.Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, fontScale = 2f),
        content = content,
    )
}

private fun readyState(
    messages: kotlinx.collections.immutable.ImmutableList<ChatMessage>,
    isGenerating: Boolean = false,
) = ChatUiState.Ready(
    messages = messages,
    generationMode = GenerationMode.Text,
    isGenerating = isGenerating,
)

private fun thoughtMessage() = ChatMessage(
    id = "thought-disclosure",
    role = MessageRole.Assistant,
    text = "Public answer",
    thinking = "Private reasoning",
)

private fun PixelMap.averageSignal(): Float {
    var sum = 0f
    for (y in 0 until height) {
        for (x in 0 until width) {
            val color = this[x, y]
            sum += color.red + color.green + color.blue
        }
    }
    return sum / (width * height * 3f)
}
