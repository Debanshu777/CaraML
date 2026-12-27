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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.debanshu777.caraml.core.drawer.LocalNavigationMenuAction
import com.debanshu777.caraml.core.speech.SpeechService
import com.debanshu777.caraml.core.speech.SpeechState
import com.debanshu777.caraml.core.speech.UnavailableSpeechService
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConversationScreenUiTest {
    private val prompt = ChatMessage("prompt", MessageRole.User, "A moonlit lake")

    @Test
    fun backgroundingWhilePermissionIsPendingPreventsALateRecording() = runComposeUiTest {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        val permission = CompletableDeferred<Boolean>()
        var requests = 0
        var captures = 0
        val service = object : SpeechService by UnavailableSpeechService() {
            override val isAvailable = true
            override suspend fun ensureRecordingPermission() = true
            override suspend fun startRecording() { captures++ }
        }
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                Screen {
                    ChatScreenContent(
                        uiState = ChatUiState.Ready(),
                        speechService = service,
                        requestMicrophonePermission = { requests++; permission.await() },
                        onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                    )
                }
            }
        }
        onNodeWithTag("chat-dictate").performClick().performClick()
        runOnIdle {
            assertEquals(1, requests)
            owner.lifecycle.currentState = Lifecycle.State.CREATED
            permission.complete(true)
        }
        runOnIdle {
            assertEquals(0, captures)
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        onNodeWithTag("chat-dictate").performClick()
        runOnIdle { assertEquals(1, captures) }
    }

    @Test
    fun pendingDictationUsesBothEndsOfABackwardsSelection() = runComposeUiTest {
        var speech by mutableStateOf<SpeechState>(SpeechState.Idle)
        val service = object : SpeechService by UnavailableSpeechService() {
            override val isAvailable = true
            override suspend fun ensureRecordingPermission() = true
            override suspend fun startRecording() { speech = SpeechState.Recording }
            override suspend fun stopRecording(): String {
                speech = SpeechState.Idle
                return "sunlit"
            }
        }
        setContent {
            Screen {
                ChatScreenContent(
                    uiState = ChatUiState.Ready(),
                    speechService = service, speechState = speech, requestMicrophonePermission = { true },
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                )
            }
        }
        val editor = onNode(hasSetTextAction())
        editor.performTextInput("A moonlit lake")
        onNodeWithTag("chat-dictate").performClick()
        editor.performClick().performSemanticsAction(SemanticsActions.SetSelection) { it(9, 2, false) }
        editor.assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(9, 2)))
        onNodeWithTag("chat-dictation-stop").performClick()
        editor.assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(9, 2)))
        onNodeWithTag("chat-insert-transcript").performClick()
        editor.assertTextContains("A sunlit lake")
    }

    @Test
    fun sourceChatOpensOnlyTheCitedReplyAndProtectsTheDraft() = runComposeUiTest {
        val opened = mutableListOf<String>()
        val messages = persistentListOf(
            prompt,
            ChatMessage("uncited", MessageRole.Assistant, "What time of day?"),
            ChatMessage("follow-up", MessageRole.User, "What did we choose last time?"),
            ChatMessage("cited", MessageRole.Assistant, "Dusk.", sourceChatId = "earlier"),
        )
        var generating by mutableStateOf(true)
        var busy by mutableStateOf(false)
        var active by mutableStateOf(ActiveConversation("current"))
        setContent {
            Screen {
                ChatScreenContent(
                    uiState = ChatUiState.Ready(messages = messages, isGenerating = generating),
                    activeConversation = active,
                    historyBusy = busy,
                    onOpenSource = { opened += it },
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                )
            }
        }
        onAllNodesWithText("Source chat").assertCountEquals(1)
        val source = onNodeWithText("Source chat")
        source.assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertIsNotEnabled()
        runOnIdle { generating = false; busy = true }
        source.assertIsNotEnabled()
        runOnIdle { busy = false }
        onNode(hasSetTextAction()).performTextInput("My unsent question")
        source.performClick()
        onNodeWithText("Back to chat").performClick()
        onNode(hasSetTextAction()).assertTextContains("My unsent question").performTextReplacement("")
        runOnIdle { assertTrue(opened.isEmpty()) }
        source.assertIsEnabled().performClick()
        runOnIdle {
            assertEquals(listOf("earlier"), opened)
            active = ActiveConversation("private", temporary = true)
        }
        source.assertDoesNotExist()
    }

    @Test
    fun incognitoIsOptInAndLeavingItNeverCopiesPrivateText() = runComposeUiTest {
        var active by mutableStateOf(ActiveConversation())
        var generating by mutableStateOf(false)
        val switches = mutableListOf<Boolean>()
        setContent {
            Screen {
                ChatScreenContent(
                    uiState = ChatUiState.Ready(isGenerating = generating),
                    activeConversation = active,
                    onNewChat = {
                        switches += it
                        active = ActiveConversation(temporary = it)
                    },
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                )
            }
        }
        val toggle = onNodeWithText("Incognito")
        toggle.assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        onNodeWithContentDescription("Chat history").assertDoesNotExist()
        onNodeWithText("Saves locally").assertIsDisplayed()
        toggle.assertIsOff().performClick()
        toggle.assertIsOn()
        onAllNodesWithText("Incognito", useUnmergedTree = true).assertCountEquals(1)
        onNodeWithText("Saves locally").assertDoesNotExist()
        onNode(hasSetTextAction()).performTextInput("Only in this chat")
        toggle.performClick()
        onNodeWithText("Cancel").performClick()
        toggle.assertIsOn()
        onNode(hasSetTextAction()).assertTextContains("Only in this chat")
        toggle.performClick()
        onNodeWithText("Discard and leave").performClick()
        toggle.assertIsOff()
        onNodeWithText("Saves locally").assertIsDisplayed()
        onNodeWithText("Only in this chat").assertDoesNotExist()
        runOnIdle {
            assertEquals(listOf(true, false), switches)
            generating = true
        }
        toggle.assertIsNotEnabled()
    }

    @Test
    fun compactLargeTextKeepsTheLabelReadableAlongsideSetupAndNavigation() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f, 2f),
                LocalCreateSafeDrawingInsetsOverride provides WindowInsets(0),
                LocalNavigationMenuAction provides {},
            ) {
                MaterialTheme {
                    ChatScreenContent(
                        uiState = ChatUiState.Ready(),
                        activeConversation = ActiveConversation("saved"),
                        onNewChat = {},
                        showOnboardingSetupResume = true,
                        dictationReady = false,
                        onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                        modifier = Modifier.requiredSize(320.dp, 740.dp),
                    )
                }
            }
        }
        val header = onNodeWithTag("page-sticky-chrome").fetchSemanticsNode().boundsInRoot
        val toggle = onNodeWithText("Incognito").assertIsOff().assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode().boundsInRoot
        val menu = onNodeWithContentDescription("Open navigation menu").fetchSemanticsNode().boundsInRoot
        val setup = onNodeWithContentDescription("Resume setup").fetchSemanticsNode().boundsInRoot
        assertTrue(toggle.top >= header.top && toggle.bottom <= header.bottom && toggle.right <= header.right)
        assertTrue(!toggle.overlaps(menu) && !toggle.overlaps(setup))
        for (text in listOf("Chat", "Incognito")) {
            val results = mutableListOf<TextLayoutResult>()
            onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val layout = results.single()
            // Compose rounds the box to whole pixels. Check the glyphs and ellipsis directly,
            // with the same one-pixel rounding allowance as CreateWorkbenchUiTest.
            assertTrue(
                layout.lineCount == 1 && !layout.isLineEllipsized(0) && !layout.didOverflowHeight &&
                    layout.getLineEnd(0) == text.length && layout.getLineLeft(0) >= 0f &&
                    layout.getLineRight(0) <= layout.size.width + 1f,
                "$text should fit on one line at 200% (size=${layout.size}, lines=${layout.lineCount}, " +
                    "right=${layout.getLineRight(0)}, heightOverflow=${layout.didOverflowHeight}, " +
                    "header=$header, menu=$menu, setup=$setup, switch=$toggle)")
        }
    }

    @Test
    fun switchingWithAnUnsentDraftWaitsForSpeechAndHistoryAndRequiresConfirmation() = runComposeUiTest {
        var busy by mutableStateOf(true)
        var speech by mutableStateOf<SpeechState>(SpeechState.Idle)
        var active by mutableStateOf(ActiveConversation("saved"))
        setContent {
            Screen {
                ChatScreenContent(
                    uiState = ChatUiState.Ready(),
                    activeConversation = active,
                    historyBusy = busy,
                    speechState = speech,
                    onNewChat = { active = ActiveConversation("fresh", temporary = it) },
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                )
            }
        }
        val toggle = onNodeWithText("Incognito")
        toggle.assertIsOff().assertIsNotEnabled()
        runOnIdle { busy = false; speech = SpeechState.Recording }
        toggle.assertIsNotEnabled()
        runOnIdle { speech = SpeechState.Transcribing }
        toggle.assertIsNotEnabled()
        runOnIdle { speech = SpeechState.Idle }
        onNode(hasSetTextAction()).performTextInput("Keep until confirmed")
        toggle.assertIsEnabled().performClick()
        onNodeWithText("Start an incognito chat?").assertIsDisplayed()
        runOnIdle { assertEquals("saved", active.id) }
        onNodeWithText("Start incognito chat").performClick()
        toggle.assertIsOn()
        onNodeWithText("Keep until confirmed").assertDoesNotExist()
    }

    @Test
    fun leavingAnIncognitoTranscriptRequiresAnExplicitDiscard() = runComposeUiTest {
        var switched = false
        var loading by mutableStateOf(false)
        val active = ActiveConversation(temporary = true)
        setContent {
            Screen {
                ChatScreenContent(
                    uiState = if (loading) ChatUiState.ModelLoading else ChatUiState.Ready(messages = persistentListOf(prompt)),
                    readOnlyMessages = if (loading) persistentListOf(prompt) else persistentListOf(),
                    activeConversation = active,
                    onNewChat = { switched = !it },
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                )
            }
        }
        onNodeWithText("Incognito").assertIsOn().performClick()
        onNodeWithText("Leave Incognito?").assertIsDisplayed()
        runOnIdle { assertEquals(false, switched) }
        onNodeWithText("Cancel").performClick()
        runOnIdle { loading = true }
        onNodeWithText(prompt.text).assertDoesNotExist()
        onNodeWithText("Incognito").assertIsOn().performClick()
        onNodeWithText("Discard and leave").performClick()
        runOnIdle { assertTrue(switched) }
    }

    @Test
    fun transcriptScrollsUnderTheFixedAppBarAndClearsItAtRest() = runComposeUiTest {
        val messages = List(24) { ChatMessage("id-$it", MessageRole.User, "Prompt $it") }.toPersistentList()
        setContent {
            Screen {
                ChatScreenContent(
                    uiState = ChatUiState.Ready(messages = messages),
                    activeConversation = ActiveConversation("saved"),
                    onNewChat = {},
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                )
            }
        }

        val list = onNodeWithTag("chat-message-list")
        val chrome = onNodeWithTag("page-sticky-chrome")
        val header = chrome.fetchSemanticsNode().boundsInRoot
        val toggle = onNodeWithText("Incognito").assertIsOff()
        val button = toggle.fetchSemanticsNode().boundsInRoot
        assertTrue(button.top >= header.top && button.bottom <= header.bottom)
        list.performScrollToIndex(0)
        val row = onNodeWithText("Prompt 1")
        val top = row.fetchSemanticsNode().boundsInRoot.top
        assertTrue(top >= header.bottom)
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, top - header.bottom + 12f) }
        val scrolled = row.fetchSemanticsNode().boundsInRoot
        assertTrue(scrolled.top < header.bottom && scrolled.bottom > header.top)
        assertEquals(header, chrome.fetchSemanticsNode().boundsInRoot)
        assertEquals(button, toggle.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun delayedHistoryOpensAtTheFirstLineOfTheLatestLongReply() = runComposeUiTest {
        var loaded by mutableStateOf(false)
        val messages = (List(20) { ChatMessage("q-$it", MessageRole.User, "Early prompt $it") } +
            ChatMessage("latest", MessageRole.Assistant, "## Latest answer\n\n" + "Long response. ".repeat(250)))
            .toPersistentList()
        setContent {
            Screen {
                ChatScreenContent(
                    uiState = ChatUiState.Ready(messages = if (loaded) messages else persistentListOf()),
                    activeConversation = ActiveConversation("delayed"),
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                )
            }
        }
        runOnIdle { loaded = true }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Latest answer").fetchSemanticsNodes().isNotEmpty() }
        val firstLine = onNodeWithText("Latest answer").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val header = onNodeWithTag("page-sticky-chrome").fetchSemanticsNode().boundsInRoot
        assertTrue(firstLine.top >= header.bottom && firstLine.top <= header.bottom + 48f, "$header, $firstLine")
        // Prompt 0 is also the fixed conversation title.
        onNodeWithText("Early prompt 1").assertDoesNotExist()
    }

    @Test
    fun openingAnotherMediaChatWithTheSameLengthStartsAtItsLatestMessage() = runComposeUiTest {
        var id by mutableStateOf("lake")
        setContent {
            Screen {
                val messages = List(24) { ChatMessage("$id-$it", MessageRole.User, "$id scene $it") }.toPersistentList()
                ChatScreenContent(
                    uiState = ChatUiState.NoModelsForMode(GenerationMode.Image),
                    activeConversation = ActiveConversation(id, mode = GenerationMode.Image),
                    readOnlyMessages = messages,
                    onNewChat = {},
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                )
            }
        }
        onNodeWithTag("chat-message-list").performScrollToIndex(0)
        onNodeWithText("lake scene 1").assertIsDisplayed()
        runOnIdle { id = "forest" }
        onNodeWithText("forest scene 23").assertIsDisplayed()
        onNodeWithText("forest scene 1").assertDoesNotExist()
    }

    @Test
    fun restoredChatsRemainReadableWithoutAnInstalledModelInEveryMode() = runComposeUiTest {
        var mode by mutableStateOf(GenerationMode.Text)
        var modelsOpened = 0
        val loaded = mutableSetOf<String>()
        setContent {
            Screen {
                val messages = when (mode) {
                    GenerationMode.Text -> persistentListOf(prompt)
                    GenerationMode.Image -> persistentListOf(
                        prompt.copy(text = "Draw the lake"),
                        ChatMessage("image", MessageRole.Assistant, "", imagePath = "lake.png"),
                    )
                    GenerationMode.Video -> persistentListOf(
                        prompt.copy(text = "Animate the lake"),
                        ChatMessage("video", MessageRole.Assistant, "", videoFramePaths = listOf("frame.png")),
                    )
                }
                ChatScreenContent(
                    uiState = if (mode == GenerationMode.Image) ChatUiState.NoModelsForMode(mode) else ChatUiState.NoModels,
                    activeConversation = ActiveConversation("saved-$mode", mode = mode),
                    readOnlyMessages = messages,
                    loadMedia = { loaded += it; null },
                    onNewChat = {},
                    onNavigateToSearch = { modelsOpened++ },
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {},
                )
            }
        }
        for ((destination, text) in listOf(
            GenerationMode.Text to prompt.text,
            GenerationMode.Image to "Draw the lake",
            GenerationMode.Video to "Animate the lake",
        )) {
            runOnIdle { mode = destination }
            onNodeWithTag("chat-message-list").assertIsDisplayed()
            onNodeWithText(text).assertIsDisplayed()
            onNode(hasSetTextAction()).assertDoesNotExist()
            onNodeWithContentDescription("Chat history").assertDoesNotExist()
            onNodeWithText("Incognito").assertIsOff()
            onNodeWithText("Choose a model to continue").performClick()
        }
        runOnIdle {
            assertEquals(3, modelsOpened)
            assertEquals(setOf("lake.png", "frame.png"), loaded)
        }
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
                    onNewChat = {},
                    onBranch = {
                        branchId = it
                        active = ActiveConversation("branch", temporary = true, initialDraft = prompt.text)
                    },
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                )
            }
        }
        onNodeWithText("Incognito").assertIsOn().assertIsNotEnabled()
        onNodeWithContentDescription("Edit in a new chat").assertIsNotEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, prompt.text))
        runOnIdle { generating = false }
        onNode(hasSetTextAction()).performTextInput("My private draft")
        onNodeWithContentDescription("Edit in a new chat").performClick()
        onNodeWithText("Finish your draft first").assertIsDisplayed()
        onNodeWithText("Back to chat").performClick()
        runOnIdle { assertEquals(null, branchId) }
        onNode(hasSetTextAction()).assertTextContains("My private draft").performTextReplacement("")
        onNodeWithContentDescription("Edit in a new chat").performClick()
        runOnIdle { assertEquals(prompt.id, branchId) }
        onNodeWithText("Incognito").assertIsDisplayed()
        onNode(hasSetTextAction()).assertTextContains(prompt.text).performTextInput(" at dusk")
        onNode(hasSetTextAction()).assertTextContains("A moonlit lake at dusk")
    }

    @Test
    fun eachModeKeepsOnlyItsCurrentConversationDraft() = runComposeUiTest {
        val text = ActiveConversation("first")
        val image = ActiveConversation("image", temporary = true, mode = GenerationMode.Image)
        val video = ActiveConversation("video", mode = GenerationMode.Video)
        var active by mutableStateOf(text)
        setContent {
            Screen {
                ChatScreenContent(
                    uiState = ChatUiState.Ready(generationMode = active.mode),
                    activeConversation = active,
                    onNewChat = { active = ActiveConversation("replacement", temporary = it, mode = active.mode) },
                    onSelectModel = {}, onSendMessage = {}, onCancelGeneration = {}, onNavigateToSearch = {},
                )
            }
        }
        onNode(hasSetTextAction()).performTextInput("First draft")
        runOnIdle { active = image }
        onNode(hasSetTextAction()).performTextInput("The mountain")
        runOnIdle { active = video }
        onNode(hasSetTextAction()).performTextInput("A moving cloud")
        runOnIdle { active = text }
        onNode(hasSetTextAction()).assertTextContains("First draft")
        runOnIdle { active = ActiveConversation("second", initialDraft = "A new idea") }
        onNode(hasSetTextAction()).assertTextContains("A new idea")
        runOnIdle { active = image }
        onNode(hasSetTextAction()).assertTextContains("The mountain")
        onNodeWithText("Incognito").assertIsOn().performClick()
        onNodeWithText("Discard and leave").performClick()
        onNodeWithText("Incognito").assertIsOff()
        assertEquals("", onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        runOnIdle { active = video }
        onNode(hasSetTextAction()).assertTextContains("A moving cloud")
        runOnIdle { active = video.copy(id = "next-video", initialDraft = "New scene") }
        onNode(hasSetTextAction()).assertTextContains("New scene")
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
