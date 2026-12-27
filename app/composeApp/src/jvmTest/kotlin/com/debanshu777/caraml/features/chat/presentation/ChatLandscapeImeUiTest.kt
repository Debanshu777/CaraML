@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.chat.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.drawer.LocalNavigationMenuAction
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.theme.*
import com.debanshu777.caraml.features.chat.data.*
import com.debanshu777.caraml.features.modelhub.presentation.search.saveModelHubEvidence
import kotlinx.collections.immutable.persistentListOf
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertFalse

/** Real inset layout and node continuity; Android activity/IME behavior still needs native capture. */
class ChatLandscapeImeUiTest {
    @Test
    fun shortImeReflowKeepsDraftFocusAndControlsAcrossBothCutoutEdges() {
        for (scale in listOf(1f, 2f)) runComposeUiTest {
            var landscape by mutableStateOf(false)
            var cutoutLeft by mutableStateOf(true)
            var keyboardVisible by mutableStateOf(true)
            var navigationRequests = 0
            var keyboardHideRequests = 0
            val keyboard = object : SoftwareKeyboardController {
                override fun show() = Unit
                override fun hide() { keyboardHideRequests++ }
            }
            val model = LocalModelEntity(id = 1, modelId = "fixture/chat", filename = "model.gguf",
                localPath = "/fixture/model.gguf", sizeBytes = 1, downloadedAt = 0,
                author = "fixture", libraryName = null, pipelineTag = "text-generation")
            setContent {
                val safe = if (landscape) WindowInsets(
                    left = if (cutoutLeft) 52.dp else 0.dp,
                    right = if (cutoutLeft) 0.dp else 52.dp, top = 24.dp,
                ) else WindowInsets(top = 52.dp)
                CompositionLocalProvider(
                    LocalDensity provides Density(1f, scale),
                    LocalCreateSafeDrawingInsetsOverride provides safe,
                    LocalCreateImeInsetsOverride provides WindowInsets(bottom = if (!keyboardVisible) 0.dp else if (landscape) 276.dp else 350.dp),
                    LocalNavigationMenuAction provides { navigationRequests++ },
                    LocalSoftwareKeyboardController provides keyboard,
                ) {
                    CaraMLTheme(ThemePreferences(themeMode = ThemeMode.DARK, reduceMotion = true)) {
                        Box(Modifier.requiredSize(if (landscape) 844.dp else 376.dp,
                            if (landscape) 376.dp else 844.dp).testTag("visual-root")) {
                            ChatScreenContent(
                                uiState = ChatUiState.Ready(messages = persistentListOf(
                                    ChatMessage(id = "user", role = MessageRole.User, text = "A rotation test"),
                                    ChatMessage(id = "answer", role = MessageRole.Assistant,
                                        text = "The draft stays ready.", delivery = MessageDelivery.Complete),
                                ), selectedModel = model, topModels = persistentListOf(model)),
                                onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {},
                                onNavigateToSearch = {},
                                activeConversation = ActiveConversation("rotation"),
                                onNewChat = {},
                                speechService = remember { ChatWindowUiTest.RenderOnlySpeech() },
                            )
                        }
                    }
                }
            }
            fun editorWraps(): Boolean {
                val layouts = mutableListOf<TextLayoutResult>()
                onNodeWithTag("chat-composer").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                return layouts.single().layoutInput.softWrap
            }
            onNodeWithText("Incognito").assertIsOff().assertIsDisplayed()
            onNodeWithTag("chat-composer").performClick().performTextInput("Rotation test draft")
            for (left in listOf(true, false)) {
                runOnIdle { landscape = true; cutoutLeft = left }
                waitForIdle()
                onNodeWithText("Incognito").assertDoesNotExist()
                onNodeWithTag("chat-composer").assertIsFocused().assertTextContains("Rotation test draft")
                val field = onNodeWithTag("chat-composer").fetchSemanticsNode().boundsInRoot
                val actions = onNodeWithTag("chat-composer-actions").fetchSemanticsNode().boundsInRoot
                assertTrue(field.top >= 24f && field.bottom <= 100f, "Field must clear status bar and IME: $field")
                assertTrue(actions.top >= 24f && actions.bottom <= 100f, "Actions must clear status bar and IME: $actions")
                assertTrue(!field.overlaps(actions), "Draft and actions must be side by side")
                for (tag in listOf("chat-model-picker", "chat-send", "chat-dictate", "chat-compact-navigation")) {
                    onNodeWithTag(tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
                }
                saveModelHubEvidence("landscape-ime-${if (left) "left" else "right"}-$scale.png")
            }
            assertFalse(editorWraps())
            runOnIdle { keyboardVisible = false }
            onNodeWithText("Incognito").assertIsOff().assertIsDisplayed()
            onNodeWithTag("chat-composer").assertIsFocused().assertTextContains("Rotation test draft")
            assertFalse(editorWraps(), "Back dismissal must not reconfigure the focused editor and restart input")
            runOnIdle { landscape = false }
            onNodeWithTag("chat-composer").assertIsFocused().assertTextContains("Rotation test draft")
            assertFalse(editorWraps(), "Rotation with a dismissed IME must preserve editor options")
            runOnIdle { landscape = true; keyboardVisible = true }
            onNodeWithTag("chat-compact-navigation").performClick()
            onNodeWithTag("chat-composer").assertIsNotFocused().assertTextContains("Rotation test draft")
            runOnIdle {
                assertTrue(navigationRequests == 1)
                assertTrue(keyboardHideRequests > 0, "Compact navigation must dismiss the editor's keyboard")
            }
            runOnIdle { keyboardVisible = false }
            assertTrue(editorWraps(), "Multiline configuration returns after editing focus ends")
        }
    }
}
