@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package com.debanshu777.caraml.features.chat.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.CaraMLTheme
import com.debanshu777.caraml.core.theme.ThemeMode
import com.debanshu777.caraml.core.theme.ThemePreferences
import com.debanshu777.caraml.core.ui.components.AuroraBackdrop
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.data.*
import com.debanshu777.caraml.features.chat.presentation.components.ChatInputBar
import com.debanshu777.caraml.features.chat.presentation.components.MessageBubble
import com.debanshu777.caraml.features.modelhub.presentation.search.saveModelHubEvidence
import kotlinx.collections.immutable.persistentListOf
import kotlin.test.Test

/** Regression matrix for actual controls: no inference or microphone operations. */
class ComposerReflowUiTest {
    private val model = LocalModelEntity(id=1, modelId="caraml/starter-chat", filename="SmolLM2-135M-Instruct-Q4_K_M.gguf", localPath="/fixture/model.gguf", sizeBytes=105454432L, downloadedAt=0L, author="bartowski", libraryName=null, pipelineTag="text-generation")

    @Test
    fun composerAndReplyActionsRemainUsableAtLargeText() {
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            for (width in listOf(376,320)) {
                for (scale in listOf(1f,2f)) {
                    for (conversation in listOf(false,true)) {
                        for (state in listOf("idle","recording","transcribing")) {
                            runComposeUiTest {
                                setContent {
                                    CompositionLocalProvider(LocalDensity provides Density(1f,scale)) {
                                        CaraMLTheme(ThemePreferences(themeMode=theme,reduceMotion=true)) {
                                            Box(Modifier.requiredSize(width.dp,520.dp).testTag("visual-root")) {
                                                AuroraBackdrop {
                                                    Box(Modifier.fillMaxSize().padding(16.dp)) {
                                                        ChatInputBar(
                                                            generationMode=GenerationMode.Text,
                                                            isGenerating=false,
                                                            selectedModel=model,
                                                            topModels=persistentListOf(model),
                                                            onSelectModel={},onDownloadModelClick={},onSendMessage={},onCancelGeneration={},
                                                            draftText="Give me three short names for a robot gardener.",onDraftTextChange={},
                                                            onDictate={},onCancelDictation={},
                                                            dictationLabel=when(state){"recording"->"Stop";"transcribing"->"Cancel";else->"Dictate"},
                                                            dictationStatus=when(state){"recording"->"Recording…";"transcribing"->"Transcribing…";else->null},
                                                            isConversation=conversation,
                                                            liveStats=if(conversation) LiveGenerationStats(128,2048,42,7.5) else null,
                                                            modifier=Modifier.fillMaxWidth(),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                waitForIdle()
                                mainClock.advanceTimeBy(500)
                                waitForIdle()
                                saveModelHubEvidence("composer-${theme.name.lowercase()}-${width}-${scale}-${if(conversation) "conversation" else "initial"}-${state}.png")
                                val tags = listOf("chat-model-picker", "chat-send") +
                                    if (state == "recording") listOf("chat-dictation-stop", "chat-dictation-discard")
                                    else listOf("chat-dictate")
                                val root = onNodeWithTag("visual-root").fetchSemanticsNode().boundsInRoot
                                val bounds = tags.map { tag ->
                                    val node = onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                                    assertTrue(node.width >= 48f && node.height >= 48f, "$tag must retain a 48dp target")
                                    assertTrue(node.left >= root.left && node.right <= root.right && node.bottom <= root.bottom, "$tag must fit")
                                    node
                                }
                                bounds.forEachIndexed { index, rect -> bounds.drop(index + 1).forEach {
                                    assertFalse(rect.overlaps(it), "Composer actions must not overlap")
                                } }
                                val toolbar = onNodeWithTag("chat-composer-actions").fetchSemanticsNode().boundsInRoot
                                assertTrue(toolbar.height <= 56f, "The composer toolbar must stay on one line")
                                onNodeWithContentDescription("Select model. Current model SmolLM2 135M Instruct Q4_K_M").assertIsDisplayed()
                                onNodeWithContentDescription("Send message").assertIsDisplayed()
                                if (scale == 1f && state != "recording") {
                                    onNodeWithText("SmolLM2 135M", useUnmergedTree = true).assertIsDisplayed()
                                }
                                if (conversation && state == "idle") {
                                    val composer = onNodeWithTag("create-command").fetchSemanticsNode().boundsInRoot
                                    assertTrue(composer.height <= if (scale == 1f) 160f else 260f, "Composer must not grow to fit a second control row")
                                }
                                if (state == "idle") onNodeWithContentDescription("Dictate").assertIsDisplayed()
                                if (state == "recording") onNodeWithContentDescription("Stop recording").assertIsDisplayed()
                                saveModelHubEvidence("composer-${theme.name.lowercase()}-${width}-${scale}-${if(conversation) "conversation" else "initial"}-${state}.png")
                            }
                        }
                    }
                    for (playback in listOf("idle", "playing", "paused", "preparing")) {
                        runComposeUiTest {
                            var invoked = ""
                            setContent {
                                CompositionLocalProvider(LocalDensity provides Density(1f,scale)) {
                                    CaraMLTheme(ThemePreferences(themeMode=theme,reduceMotion=true)) {
                                        Box(Modifier.requiredSize(width.dp,740.dp).testTag("visual-root")) {
                                            AuroraBackdrop {
                                                Box(Modifier.fillMaxSize().padding(16.dp)) {
                                                    MessageBubble(
                                                        message=ChatMessage(id="gardener",role=MessageRole.Assistant,text="Three names:\n\n1. BotTend\n2. GreenBot\n3. SoilMate",inferenceMetrics=InferenceMetrics(100.0,42,4200),delivery=MessageDelivery.Complete),
                                                        onReadAloud={_,_->invoked="read"},onStopReadAloud={invoked="stop"},
                                                        onPauseReadAloud={invoked="pause"},onResumeReadAloud={invoked="resume"},
                                                        readAloudActive=playback != "idle", readAloudPaused=playback == "paused", readAloudPreparing=playback == "preparing",
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            waitForIdle()
                            mainClock.advanceTimeBy(500)
                            waitForIdle()
                            val tag = when(playback) {
                                "playing" -> "chat-read-aloud-pause"
                                "paused" -> "chat-read-aloud-resume"
                                "preparing" -> "chat-read-aloud-preparing"
                                else -> "chat-read-aloud-gardener"
                            }
                            val root=onNodeWithTag("visual-root").fetchSemanticsNode().boundsInRoot
                            val actions=listOf(tag) + if(playback != "idle") listOf("chat-read-aloud-stop") else emptyList()
                            val bounds=actions.map {
                                val rect=onNodeWithTag(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                                assertTrue(rect.width >= 48 && rect.height >= 48)
                                assertTrue(rect.left >= root.left && rect.right <= root.right && rect.bottom <= root.bottom)
                                rect
                            }
                            bounds.forEachIndexed { index, rect -> bounds.drop(index+1).forEach { assertFalse(rect.overlaps(it)) } }
                            saveModelHubEvidence("reply-${theme.name.lowercase()}-${width}-${scale}-$playback.png")
                            if(playback != "preparing") {
                                onNodeWithTag(tag).performClick()
                                assertEquals(when(playback){"playing"->"pause";"paused"->"resume";else->"read"},invoked)
                            }
                            if(playback != "idle") {
                                onNodeWithTag("chat-read-aloud-stop").performClick()
                                assertEquals("stop",invoked)
                            }
                            onNodeWithTag("chat-reply-metrics").assertIsDisplayed()
                            onNodeWithText("Reply details").assertDoesNotExist()
                            onNodeWithText("Done").assertDoesNotExist()
                            onNodeWithText("CaraML").assertDoesNotExist()
                        }
                    }
                }
            }
        }
    }
}
