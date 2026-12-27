@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.chat.presentation

import com.debanshu777.caraml.features.chat.domain.GenerationMode
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.drawer.FocusModeController
import com.debanshu777.caraml.core.drawer.LocalFocusModeController
import com.debanshu777.caraml.core.drawer.LocalNavigationMenuAction
import com.debanshu777.caraml.core.speech.SpeechService
import com.debanshu777.caraml.core.speech.SpeechState
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.theme.CaraMLTheme
import com.debanshu777.caraml.core.theme.ThemeMode
import com.debanshu777.caraml.core.theme.ThemePreferences
import com.debanshu777.caraml.features.chat.data.*
import com.debanshu777.caraml.features.modelhub.presentation.search.saveModelHubEvidence
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Full production screen composition. Speech is available for rendering only; no microphone use. */
class ChatWindowUiTest {
    @Test
    fun fullChatWindowsKeepCompactControlsAndExplicitRecovery() {
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            for (scale in listOf(1f, 2f)) {
                for (width in listOf(320, 376)) {
                    for (state in listOf("empty", "answer", "generating", "error")) {
                        renderWindow(theme, scale, width, 740, state)
                    }
                }
                renderWindow(theme, scale, 320, 400, "answer")
            }
        }
    }

    @Test
    fun mediaModesKeepTheirOwnPromptsAndControls() {
        renderWindow(ThemeMode.DARK, 1f, 376, 740, "empty", GenerationMode.Image)
        renderWindow(ThemeMode.DARK, 1f, 376, 740, "empty", GenerationMode.Video)
    }

    private fun renderWindow(
        theme: ThemeMode, scale: Float, width: Int, height: Int, state: String,
        mode: GenerationMode = GenerationMode.Text,
    ) = runComposeUiTest {
        val model = LocalModelEntity(id = 1, modelId = "caraml/starter-chat",
            filename = "SmolLM2-135M-Instruct-Q4_K_M.gguf", localPath = "/fixture/model.gguf",
            sizeBytes = 105454432, downloadedAt = 0, author = "bartowski", libraryName = null,
            pipelineTag = "text-generation")
        val speech = RenderOnlySpeech()
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f, scale),
                LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
                LocalNavigationMenuAction provides {},
                LocalFocusModeController provides FocusModeController(),
            ) {
                CaraMLTheme(ThemePreferences(themeMode = theme, reduceMotion = true)) {
                    Box(Modifier.requiredSize(width.dp, height.dp).testTag("visual-root")) {
                        ChatScreenContent(
                            uiState = ChatUiState.Ready(
                                messages = if (state == "empty") persistentListOf() else persistentListOf(
                                    ChatMessage(id = "prompt", role = MessageRole.User, text = "Name a robot gardener"),
                                    ChatMessage(id = "answer", role = MessageRole.Assistant,
                                        text = if (state == "generating") "" else "BotTend, GreenBot, and SoilMate.",
                                        delivery = when (state) {
                                            "generating" -> null
                                            "error" -> MessageDelivery.Error
                                            else -> MessageDelivery.Complete
                                        },
                                        inferenceMetrics = if (state == "answer") InferenceMetrics(100.0, 42, 4200) else null),
                                ),
                                isGenerating = state == "generating", generationMode = mode,
                                selectedModel = model.takeIf { mode == GenerationMode.Text },
                                topModels = if (mode == GenerationMode.Text) persistentListOf(model) else persistentListOf(),
                            ),
                            streamingState = { if (state == "generating") StreamingState(streamingMessageId = "answer") else StreamingState() },
                            onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                            activeConversation = ActiveConversation("window-$mode", mode = mode),
                            onNewChat = {}, onBranch = {},
                            speechService = speech,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        waitForIdle()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        onNodeWithText("Private · on your device").assertDoesNotExist()
        onNodeWithText("Done").assertDoesNotExist()
        onNodeWithText("You", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("CaraML", useUnmergedTree = true).assertDoesNotExist()
        val toggle = onNodeWithText("Incognito").assertIsDisplayed().assertIsOff()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        if (state == "generating") toggle.assertIsNotEnabled() else toggle.assertIsEnabled()
        val menu = onNodeWithContentDescription("Open navigation menu").fetchSemanticsNode().boundsInRoot
        assertFalse(menu.overlaps(toggle.fetchSemanticsNode().boundsInRoot))
        if (state == "empty") {
            val title = onNodeWithTag("chat-empty-title").fetchSemanticsNode().boundsInRoot
            val pal = onNodeWithTag("chat-empty-pal").fetchSemanticsNode().boundsInRoot
            assertFalse(title.overlaps(pal), "The empty-state illustration must not overlap the title")
            onNodeWithText("psst. tap me.").assertDoesNotExist()
        } else {
            if (scale == 2f) {
                val results = mutableListOf<TextLayoutResult>()
                onNodeWithText("Chat").assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                assertFalse(results.single().isLineEllipsized(0), "Chat heading truncated at ${width}dp")
            }
            onNodeWithTag("chat-send").assertIsDisplayed()
            val toolbar = onNodeWithTag("chat-composer-actions").fetchSemanticsNode().boundsInRoot
            assertTrue(toolbar.height <= 56f)
            if (state == "answer" && height == 400) {
                val body = onNodeWithTag("chat-assistant-reply-answer").fetchSemanticsNode().boundsInRoot
                val composer = onNodeWithTag("create-command").fetchSemanticsNode().boundsInRoot
                val viewport = onNodeWithTag("chat-message-list").fetchSemanticsNode().boundsInRoot
                val chrome = onNodeWithTag("page-sticky-chrome").fetchSemanticsNode().boundsInRoot
                assertTrue(body.top >= maxOf(viewport.top, chrome.bottom) && body.bottom <= composer.top && body.height > 0f,
                    "At ${scale}× the short reply $body must fit between $chrome and $composer")
            }
            if (state == "answer" && height == 740) {
                onNodeWithTag("chat-reply-metrics").assertIsDisplayed()
                onNodeWithContentDescription("Read aloud").assertIsDisplayed()
            }
            if (state == "error") onNodeWithText("Couldn’t finish this reply").assertExists()
        }
        if (mode != GenerationMode.Text) {
            onNodeWithText(if (mode == GenerationMode.Image) "Describe an image…" else "Describe a scene in motion…").assertExists()
            saveModelHubEvidence("create-$mode.png")
        } else saveModelHubEvidence("window-${theme.name.lowercase()}-$width-$height-$scale-$state.png")
    }

    internal class RenderOnlySpeech : SpeechService {
        override val state = MutableStateFlow<SpeechState>(SpeechState.Idle)
        override val isAvailable = true
        override suspend fun ensureRecordingPermission() = false
        override suspend fun startRecording() = error("Microphone must never be used in visual tests")
        override suspend fun stopRecording(): String? = null
        override fun cancelRecording() = Unit
        override suspend fun speak(messageId: String, text: String) = Unit
        override fun pausePlayback() = Unit
        override fun resumePlayback() = Unit
        override fun stopPlayback() = Unit
    }
}
