@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.chat.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import kotlinx.collections.immutable.persistentListOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConversationScreenUiTest {
    private val prompt = ChatMessage("prompt", MessageRole.User, "A moonlit lake")

    @Test
    fun noModelStillAllowsReadingAndOpeningHistoryOnlyInTextMode() = runComposeUiTest {
        var mode by mutableStateOf(GenerationMode.Text)
        var historyOpened = false
        var modelsOpened = false
        val active = ActiveConversation("saved")
        setContent {
            Screen {
                ChatScreenContent(
                    uiState = ChatUiState.NoModels,
                    controlledGenerationMode = mode,
                    activeConversation = active,
                    readOnlyMessages = persistentListOf(prompt),
                    onShowHistory = { historyOpened = true },
                    onNavigateToSearch = { modelsOpened = true },
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {},
                )
            }
        }
        onNodeWithTag("chat-message-list").assertIsDisplayed()
        onNode(hasSetTextAction()).assertDoesNotExist()
        onNodeWithContentDescription("Chat history").performClick()
        onNodeWithText("Choose a model to continue").performClick()
        runOnIdle {
            assertTrue(historyOpened)
            assertTrue(modelsOpened)
            mode = GenerationMode.Image
        }
        onNodeWithTag("chat-message-list").assertDoesNotExist()
        onNodeWithContentDescription("Chat history").assertDoesNotExist()
        onNodeWithText(prompt.text).assertDoesNotExist()
    }

    @Test
    fun temporaryBranchStartsWithAnEditablePromptAndCannotSwitchDuringGeneration() = runComposeUiTest {
        var active by mutableStateOf(ActiveConversation("temporary", temporary = true))
        var generating by mutableStateOf(true)
        var branchId: String? = null
        setContent {
            Screen {
                ChatScreenContent(
                    uiState = ChatUiState.Ready(
                        messages = if (active.id == "temporary") persistentListOf(prompt) else persistentListOf(),
                        isGenerating = generating,
                    ),
                    activeConversation = active,
                    onShowHistory = {},
                    onBranch = {
                        branchId = it
                        active = ActiveConversation("branch", temporary = true, initialDraft = prompt.text)
                    },
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                )
            }
        }
        onNodeWithContentDescription("Chat history").assertIsNotEnabled()
        onNodeWithContentDescription("Edit in a new chat").assertIsNotEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, prompt.text))
        runOnIdle { generating = false }
        onNodeWithContentDescription("Edit in a new chat").performClick()
        runOnIdle { assertEquals(prompt.id, branchId) }
        onNodeWithText("Temporary").assertIsDisplayed()
        onNode(hasSetTextAction()).assertTextContains(prompt.text).performTextInput(" at dusk")
        onNode(hasSetTextAction()).assertTextContains("A moonlit lake at dusk")
    }

    @Test
    fun changingChatsDropsThePreviousTextDraftAndKeepsTheImageDraft() = runComposeUiTest {
        var active by mutableStateOf(ActiveConversation("first"))
        var mode by mutableStateOf(GenerationMode.Text)
        setContent {
            Screen {
                ChatScreenContent(
                    uiState = ChatUiState.Ready(generationMode = mode),
                    activeConversation = active,
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                )
            }
        }
        onNode(hasSetTextAction()).performTextInput("First draft")
        runOnIdle { mode = GenerationMode.Image }
        onNode(hasSetTextAction()).performTextInput("The mountain")
        runOnIdle { mode = GenerationMode.Text }
        onNode(hasSetTextAction()).assertTextContains("First draft")
        runOnIdle { active = ActiveConversation("second", initialDraft = "A new idea") }
        onNode(hasSetTextAction()).assertTextContains("A new idea")
        runOnIdle { mode = GenerationMode.Image }
        onNode(hasSetTextAction()).assertTextContains("The mountain")
    }

    @Composable
    private fun Screen(content: @Composable () -> Unit) {
        CompositionLocalProvider(
            LocalDensity provides Density(1f),
            LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
        ) {
            MaterialTheme {
                Box(Modifier.requiredSize(390.dp, 800.dp)) { content() }
            }
        }
    }
}
