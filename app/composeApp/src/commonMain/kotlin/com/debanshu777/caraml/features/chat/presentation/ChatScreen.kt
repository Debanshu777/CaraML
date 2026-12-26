package com.debanshu777.caraml.features.chat.presentation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.debanshu777.caraml.core.drawer.LocalFocusModeController
import com.debanshu777.caraml.core.drawer.LocalGenerationModeController
import com.debanshu777.caraml.core.speech.SpeechService
import com.debanshu777.caraml.core.speech.SpeechState
import com.debanshu777.caraml.core.speech.rememberMicrophonePermissionRequester
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.AmbientCanvas
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import com.debanshu777.caraml.core.ui.components.BrandPageHeader
import com.debanshu777.caraml.core.ui.components.FrostedPageScaffold
import com.debanshu777.caraml.core.ui.components.LocalCompactImeLayout
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.core.ui.layout.AppContentKind
import com.debanshu777.caraml.core.ui.layout.AppNavigationLayout
import com.debanshu777.caraml.core.ui.layout.LocalAppNavigationLayout
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.presentation.components.ChatInputBar
import com.debanshu777.caraml.features.chat.presentation.components.ChatMessageList
import com.debanshu777.caraml.features.chat.presentation.components.ContextStatsIndicator
import com.debanshu777.caraml.features.chat.presentation.components.CreateModelPrompt
import com.debanshu777.caraml.features.chat.presentation.components.CreateWelcome
import com.debanshu777.caraml.features.chat.presentation.components.IncognitoToggle
import com.debanshu777.caraml.features.chat.presentation.components.LoadActionRequiredScreen
import com.debanshu777.caraml.features.chat.presentation.components.MissingComponentsScreen
import com.debanshu777.caraml.features.chat.presentation.components.ModelErrorScreen
import com.debanshu777.caraml.features.chat.presentation.components.ModelLoadingScreen
import com.debanshu777.caraml.features.chat.presentation.components.ReplyWave
import com.debanshu777.caraml.features.chat.presentation.components.SuggestedPrompts
import com.debanshu777.caraml.features.chat.presentation.components.WelcomeAction
import com.debanshu777.caraml.features.modelhub.presentation.search.ModelHubBrowseMode
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

internal val LocalCreateSafeDrawingInsetsOverride =
    staticCompositionLocalOf<WindowInsets?> { null }

internal val LocalCreateImeInsetsOverride = staticCompositionLocalOf<WindowInsets?> { null }

@Immutable
data class ChatEmptyStateCopy(
    val title: String,
    val supportingText: String,
)

internal fun generationDestinationTitle(mode: GenerationMode): String = when (mode) {
    GenerationMode.Text -> "Chat"
    GenerationMode.Image -> "Images"
    GenerationMode.Video -> "Videos"
}

internal fun emptyStateCopy(mode: GenerationMode): ChatEmptyStateCopy = when (mode) {
    GenerationMode.Text -> ChatEmptyStateCopy("Got a weird idea?", "Ask anything. Replies run on your device.")
    GenerationMode.Image -> ChatEmptyStateCopy("Picture this.", "Start with a subject. Add light, color or texture.")
    GenerationMode.Video -> ChatEmptyStateCopy("What moves first?", "Describe a scene and how it changes.")
}

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onNavigateToSearch: () -> Unit,
    onNavigateToOnboardingSetup: () -> Unit = {},
    showOnboardingSetupResume: Boolean = false,
    dictationReady: Boolean = true,
    readAloudReady: Boolean = true,
    onNavigateToModelDetail: (modelId: String, mode: ModelHubBrowseMode) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val speechService: SpeechService = koinInject()
    val requestMicrophonePermission = rememberMicrophonePermissionRequester()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val streamingState by viewModel.streamingState.collectAsStateWithLifecycle()
    val speechState by speechService.state.collectAsStateWithLifecycle()
    val modeController = LocalGenerationModeController.current
    val history = viewModel.conversations
    val active by history.active.collectAsStateWithLifecycle()
    val historyBusy by history.busy.collectAsStateWithLifecycle()
    // A loading or error screen can temporarily hide a transcript that still needs
    // discard confirmation. Only the no-model screens display it in read-only mode.
    val readOnlyMessages = if (uiState !is ChatUiState.Ready) {
        viewModel.transcript.collectAsStateWithLifecycle().value
    } else persistentListOf()

    LaunchedEffect(modeController.mode) {
        viewModel.setGenerationMode(modeController.mode)
    }

    ChatScreenContent(
        uiState = uiState,
        streamingState = { streamingState },
        onSelectModel = viewModel::selectModel,
        onSendMessage = viewModel::sendMessage,
        speechService = speechService,
        dictationReady = dictationReady,
        readAloudReady = readAloudReady,
        speechState = speechState,
        requestMicrophonePermission = requestMicrophonePermission,
        onCancelGeneration = viewModel::cancelGeneration,
        onConfirmLoad = viewModel::confirmPendingLoad,
        onOptimizationDismissed = viewModel::dismissOptimizationNotice,
        onRetryLoad = viewModel::retryPendingLoad,
        onRetryCurrentModel = viewModel::retryCurrentModel,
        onCancelLoad = viewModel::cancelPendingLoad,
        loadMedia = viewModel::loadGeneratedMedia,
        onNavigateToSearch = onNavigateToSearch,
        onNavigateToOnboardingSetup = onNavigateToOnboardingSetup,
        showOnboardingSetupResume = showOnboardingSetupResume,
        onNavigateToModelDetail = onNavigateToModelDetail,
        contextIndicator = {
            ContextStatsIndicator(liveStats = streamingState.liveStats)
        },
        modifier = modifier,
        // The drawer can change before the ViewModel has switched the transcript and draft.
        controlledGenerationMode = active.mode,
        activeConversation = active,
        historyBusy = historyBusy,
        readOnlyMessages = readOnlyMessages,
        onNewChat = viewModel::newConversation,
        onBranch = viewModel::branchConversation,
        onOpenSource = { viewModel.openConversation(it, GenerationMode.Text) },
    )
}

private class ComposerDraft(
    val text: MutableState<String>,
    val starter: MutableState<String?>,
    val ideaPage: MutableState<Int>,
    val selectionStart: MutableState<Int>,
    val selectionEnd: MutableState<Int>,
    val pendingTranscript: MutableState<String?>,
)

// Each mode keeps one editor. Switching modes parks the draft, whereas opening a
// different chat in that mode disposes all its editor state, including selection.
@Composable
private fun rememberDraftSlot(selected: Boolean, conversation: ActiveConversation?): ComposerDraft {
    var savedId by rememberSaveable { mutableStateOf<String?>(null) }
    var privateId by remember { mutableStateOf<String?>(null) }
    val id = if (selected) conversation?.id else privateId ?: savedId
    val temporary = if (selected) conversation?.temporary == true else privateId != null
    if (selected) SideEffect {
        savedId = id.takeUnless { temporary }
        privateId = id.takeIf { temporary }
    }
    return key(id, temporary) {
        val initial = if (selected) conversation?.initialDraft.orEmpty() else ""
        ComposerDraft(
            text = rememberDraftValue(temporary, initial),
            starter = rememberDraftValue(temporary, null),
            ideaPage = rememberDraftValue(temporary, 0),
            selectionStart = rememberDraftValue(temporary, initial.length),
            selectionEnd = rememberDraftValue(temporary, initial.length),
            pendingTranscript = rememberDraftValue(temporary, null),
        )
    }
}

@Composable
private fun <T> rememberDraftValue(temporary: Boolean, initial: T): MutableState<T> =
    if (temporary) remember { mutableStateOf(initial) } else rememberSaveable { mutableStateOf(initial) }

@Composable
fun ChatScreenContent(
    uiState: ChatUiState,
    onSelectModel: (LocalModelEntity) -> Unit,
    onSendMessage: (String) -> Unit,
    onCancelGeneration: () -> Unit,
    streamingState: () -> StreamingState = { StreamingState() },
    onConfirmLoad: (PendingLoadAction.ConfirmRisk) -> Unit = {},
    onOptimizationDismissed: (Long) -> Unit = {},
    onRetryLoad: (PendingLoadAction.RetryQuarantined) -> Unit = {},
    onRetryCurrentModel: () -> Unit = {},
    onCancelLoad: (PendingLoadAction) -> Unit = {},
    loadMedia: suspend (String) -> ByteArray? = { null },
    onNavigateToSearch: () -> Unit,
    onNavigateToOnboardingSetup: () -> Unit = {},
    showOnboardingSetupResume: Boolean = false,
    dictationReady: Boolean = true,
    readAloudReady: Boolean = true,
    onNavigateToModelDetail: (modelId: String, mode: ModelHubBrowseMode) -> Unit = { _, _ -> },
    contextIndicator: @Composable RowScope.() -> Unit = {},
    modifier: Modifier = Modifier,
    controlledGenerationMode: GenerationMode? = null,
    speechService: SpeechService? = null,
    speechState: SpeechState = SpeechState.Idle,
    requestMicrophonePermission: suspend () -> Boolean = { false },
    activeConversation: ActiveConversation? = null,
    historyBusy: Boolean = false,
    readOnlyMessages: ImmutableList<ChatMessage> = persistentListOf(),
    onNewChat: ((Boolean) -> Unit)? = null,
    onBranch: ((String) -> Unit)? = null,
    onOpenSource: ((String) -> Unit)? = null,
) {
    val motion = LocalAuroraMotionPolicy.current
    val focusModeController = LocalFocusModeController.current
    val safeDrawingInsets = LocalCreateSafeDrawingInsetsOverride.current ?: WindowInsets.safeDrawing
    val ready = uiState as? ChatUiState.Ready
    val generationMode = controlledGenerationMode ?: when (uiState) {
        is ChatUiState.Ready -> uiState.generationMode
        is ChatUiState.NoModelsForMode -> uiState.mode
        else -> activeConversation?.mode ?: GenerationMode.Text
    }
    // Only compaction changes the page layout during a stream.
    val isCompacting by remember(streamingState) { derivedStateOf { streamingState().isCompacting } }
    val isText = generationMode == GenerationMode.Text
    val messages = when {
        ready?.generationMode == generationMode -> ready.messages
        uiState is ChatUiState.NoModels || uiState is ChatUiState.NoModelsForMode -> readOnlyMessages
        else -> persistentListOf()
    }
    val hasConversation = messages.isNotEmpty()
    val messageCount = messages.size
    val conversationKey = generationMode to activeConversation?.id
    val listState = key(conversationKey) {
        rememberLazyListState(initialFirstVisibleItemIndex = messages.lastIndex.coerceAtLeast(0))
    }
    val emptyListState = key(conversationKey) { rememberLazyListState() }
    val activeConversationKey by rememberUpdatedState(conversationKey)
    val imeInsets = LocalCreateImeInsetsOverride.current ?: WindowInsets.ime
    val density = LocalDensity.current
    val keyboardOpen by remember(imeInsets, density) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }
    val textDraft = rememberDraftSlot(isText, activeConversation)
    val imageDraft = rememberDraftSlot(generationMode == GenerationMode.Image, activeConversation)
    val videoDraft = rememberDraftSlot(generationMode == GenerationMode.Video, activeConversation)
    val editor = when (generationMode) {
        GenerationMode.Text -> textDraft
        GenerationMode.Image -> imageDraft
        GenerationMode.Video -> videoDraft
    }
    var draft by editor.text
    var starterDraft by editor.starter
    var ideaPage by editor.ideaPage
    var selectionStart by editor.selectionStart
    var selectionEnd by editor.selectionEnd
    var pendingTranscript by editor.pendingTranscript
    val focusManager = LocalFocusManager.current
    val resumeSetup = showOnboardingSetupResume && isText && !(dictationReady && readAloudReady)
    var microphonePermissionDenied by remember(conversationKey) { mutableStateOf(false) }
    var capturedDraft by remember(conversationKey) { mutableStateOf("") }
    var capturedSelection by remember(conversationKey) { mutableStateOf(TextRange.Zero) }
    val workspaceScope = key(conversationKey) { rememberCoroutineScope() }
    val dictateAction: (() -> Unit)? = if (dictationReady && speechService?.isAvailable == true && generationMode == GenerationMode.Text) {
        {
            workspaceScope.launch {
                when (speechState) {
                    SpeechState.Recording -> {
                        val owner = conversationKey
                        val transcript = speechService.stopRecording().orEmpty().trim()
                        if (transcript.isNotEmpty() && activeConversationKey == owner) {
                            if (draft == capturedDraft && selectionStart == capturedSelection.start && selectionEnd == capturedSelection.end) {
                                val start = capturedSelection.min.coerceIn(0, draft.length)
                                val end = capturedSelection.max.coerceIn(start, draft.length)
                                starterDraft = null
                                draft = draft.replaceRange(start, end, transcript)
                                selectionStart = start + transcript.length
                                selectionEnd = selectionStart
                            } else pendingTranscript = transcript
                        }
                    }
                    SpeechState.Transcribing -> speechService.cancelRecording()
                    else -> {
                        if (speechState is SpeechState.Preparing || speechState is SpeechState.Playing || speechState is SpeechState.Paused) {
                            speechService.stopPlayback()
                        }
                        capturedDraft = draft
                        capturedSelection = TextRange(selectionStart.coerceIn(0, draft.length), selectionEnd.coerceIn(0, draft.length))
                        val granted = requestMicrophonePermission() && speechService.ensureRecordingPermission()
                        microphonePermissionDenied = !granted
                        if (granted && activeConversationKey == conversationKey) speechService.startRecording()
                    }
                }
            }
        }
    } else null
    val dictationLabel = when (speechState) {
        SpeechState.Recording -> "Stop"
        SpeechState.Transcribing -> "Cancel"
        else -> "Dictate"
    }
    val dictationStatus = when (speechState) {
        SpeechState.Recording -> "Recording…"
        SpeechState.Transcribing -> "Transcribing…"
        is SpeechState.Error -> speechState.message
        else -> if (microphonePermissionDenied) "Microphone permission is needed. Enable it in Settings, then tap the microphone." else null
    }
    val activeReadAloudMessageId = when (speechState) {
        is SpeechState.Preparing -> speechState.messageId
        is SpeechState.Playing -> speechState.messageId
        is SpeechState.Paused -> speechState.messageId
        else -> null
    }
    val speakReply: ((String, String) -> Unit)? = if (readAloudReady && speechService?.isAvailable == true) ({ id, text ->
        workspaceScope.launch {
            if (speechState == SpeechState.Recording || speechState == SpeechState.Transcribing) speechService.cancelRecording()
            speechService.speak(id, text)
        }
        Unit
    }) else null
    if (speechService != null) {
        DisposableEffect(speechService, conversationKey) {
            onDispose {
                speechService.cancelRecording()
                speechService.stopPlayback()
            }
        }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
            speechService.cancelRecording()
            speechService.stopPlayback()
        }
    }
    val insertPendingTranscript: () -> Unit = {
        val transcript = pendingTranscript
        if (transcript != null) {
            val start = selectionStart.coerceIn(0, draft.length)
            val end = selectionEnd.coerceIn(start, draft.length)
            starterDraft = null
            draft = draft.replaceRange(start, end, transcript)
            selectionStart = start + transcript.length
            selectionEnd = selectionStart
            pendingTranscript = null
        }
    }
    val inputFocusRequester = remember { FocusRequester() }
    var inputAttached by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }
    var focusDraftRequest by remember { mutableIntStateOf(0) }
    var handledFocusRequest by remember { mutableIntStateOf(0) }
    // Programmatic focus requests belong to a specific idle composer.
    val composerOwner = ready?.takeUnless { it.isGenerating }?.let {
        Triple(conversationKey, it.selectedModel, hasConversation)
    }
    val currentComposerOwner by rememberUpdatedState(composerOwner)
    LaunchedEffect(focusDraftRequest, composerOwner) {
        if (focusDraftRequest > handledFocusRequest) {
            handledFocusRequest = focusDraftRequest
            if (composerOwner != null) {
                if (!hasConversation && !inputAttached) {
                    emptyListState.scrollToItem(1)
                    withFrameNanos { }
                }
                if (inputAttached && currentComposerOwner == composerOwner) inputFocusRequester.requestFocus()
            }
        }
    }
    // Observe size outside composition. A large resize can put the editor completely
    // outside the lazy viewport, so it may be missing from visibleItemsInfo.
    LaunchedEffect(inputFocused, composerOwner) {
        if (inputFocused && !hasConversation && composerOwner != null) {
            snapshotFlow { emptyListState.layoutInfo.viewportSize.height }.collect { height ->
                if (height <= 0) return@collect
                withFrameNanos { }
                val layout = emptyListState.layoutInfo
                val editor = layout.visibleItemsInfo.firstOrNull { it.key == "composer" }
                if (editor == null || editor.offset + editor.size > layout.viewportEndOffset - layout.afterContentPadding) {
                    emptyListState.scrollToItem(1)
                }
            }
        }
    }
    SideEffect { focusModeController?.update(hasConversation) }
    DisposableEffect(focusModeController) {
        onDispose { focusModeController?.update(false) }
    }

    // The two hosts use the same editor geometry but have different scroll/IME ownership.
    // Record their layout positions outside the moving layer. Only drawing follows the clock.
    val page = key(conversationKey) {
        animateFloatAsState(
            if (hasConversation) 1f else 0f, tween(if (motion.spatialTransitionsEnabled) 390 else 0),
            label = "Dock the chat editor",
        )
    }
    var landingY by remember(conversationKey) { mutableFloatStateOf(Float.NaN) }
    var dockY by remember(conversationKey) { mutableFloatStateOf(Float.NaN) }
    val dockedEditor = Modifier.onGloballyPositioned { dockY = it.positionInRoot().y }.graphicsLayer {
        if (motion.spatialTransitionsEnabled && landingY.isFinite() && dockY.isFinite()) {
            translationY = (landingY - dockY) * (1f - page.value)
        }
    }
    val inlineEditor = Modifier.onGloballyPositioned { landingY = it.positionInRoot().y }.graphicsLayer {
        if (motion.spatialTransitionsEnabled && landingY.isFinite() && dockY.isFinite()) {
            translationY = (dockY - landingY) * page.value
        }
    }
    // Only the artwork feeds the editor blur, never the scrolling text or the field itself.
    val glass = rememberHazeState()
    val composer: @Composable (Modifier) -> Unit = { placement ->
        if (ready != null) key(conversationKey) {
            ChatInputBar(
                backdrop = glass,
                generationMode = generationMode,
                isGenerating = ready.isGenerating,
                selectedModel = ready.selectedModel,
                topModels = ready.topModels,
                onSelectModel = onSelectModel,
                onDownloadModelClick = onNavigateToSearch,
                onSendMessage = onSendMessage,
                sendEnabled = !historyBusy,
                onCancelGeneration = onCancelGeneration,
                contextIndicator = contextIndicator,
                draftText = draft,
                onDraftTextChange = update@{
                    if (activeConversationKey != conversationKey) return@update
                    if (it != draft) starterDraft = null
                    draft = it
                    if (it.isEmpty()) {
                        selectionStart = 0
                        selectionEnd = 0
                        pendingTranscript = null
                    }
                },
                draftSelection = TextRange(selectionStart, selectionEnd),
                onDraftSelectionChange = {
                    // A field losing focus during disposal may collapse its selection.
                    if (activeConversationKey == conversationKey) {
                        selectionStart = it.start
                        selectionEnd = it.end
                    }
                },
                onDictate = dictateAction.takeUnless { historyBusy },
                onCancelDictation = { speechService?.cancelRecording() },
                dictationLabel = dictationLabel,
                dictationStatus = dictationStatus,
                pendingTranscript = pendingTranscript,
                onInsertTranscript = insertPendingTranscript,
                isConversation = hasConversation,
                modifier = placement,
                liveStats = { streamingState().liveStats },
                inputFocusRequester = inputFocusRequester,
                onInputAttachmentChanged = { inputAttached = it },
                onInputFocusChanged = { inputFocused = it },
            )
        }
    }
    val historyEnabled = !historyBusy && ready?.isGenerating != true &&
        speechState != SpeechState.Recording && speechState != SpeechState.Transcribing
    var showDraftNotice by remember(conversationKey) { mutableStateOf(false) }
    val openSource: ((String) -> Unit)? = if (isText && activeConversation?.temporary != true && onOpenSource != null) {
        { id ->
            // Opening another chat in the same mode replaces its editor, including pending dictation.
            if (draft.isNotEmpty() || pendingTranscript != null) {
                showDraftNotice = true
            } else {
                focusManager.clearFocus()
                onOpenSource(id)
            }
        }
    } else null
    if (showDraftNotice) {
        AlertDialog(
            onDismissRequest = { showDraftNotice = false },
            title = { Text("Finish your draft first") },
            text = {
                Text(if (pendingTranscript != null) "Insert your dictation and finish your draft before opening the source chat."
                    else "Send or clear your draft before opening the source chat.")
            },
            confirmButton = { TextButton(onClick = { showDraftNotice = false }) { Text("Back to chat") } },
        )
    }
    val showPrivacySwitch = activeConversation != null && onNewChat != null
    FrostedPageScaffold(
        kind = AppContentKind.Chat,
        backdrop = {
            AmbientCanvas(
                modifier = Modifier.matchParentSize().hazeSource(glass).testTag("chat-paper"),
                reading = page,
                editing = inputFocused,
            )
        },
        modifier = modifier.fillMaxSize().testTag("create-route-canvas"),
        safeInsets = safeDrawingInsets,
        snackbarHost = {
            ready?.takeIf { it.generationMode == generationMode }?.optimizedLoadId?.let { loadId ->
                val host = remember(loadId) { SnackbarHostState() }
                val dismiss by rememberUpdatedState(onOptimizationDismissed)
                LaunchedEffect(loadId) {
                    host.showSnackbar(
                        message = "Optimized model settings for your device",
                        withDismissAction = true,
                        duration = SnackbarDuration.Short,
                    )
                    dismiss(loadId)
                }
                SnackbarHost(host)
            }
        },
        compactWhenIme = true,
        imeInsets = imeInsets,
        contentHandlesIme = ready != null && !hasConversation,
        header = {
            val firstPrompt = if (messageCount > 2) messages.firstOrNull { it.role == MessageRole.User }?.text else null
            val title = remember(firstPrompt, generationMode, hasConversation) {
                firstPrompt?.take(96)?.lineSequence()?.firstOrNull(String::isNotBlank)
                    ?: if (hasConversation && isText) "Conversation" else generationDestinationTitle(generationMode)
            }
            val compact = LocalAppNavigationLayout.current == AppNavigationLayout.ModalSidebar
            val largeText = density.fontScale >= 1.5f
            val actions: @Composable RowScope.() -> Unit = {
                if (!hasConversation && ready != null && !ready.isGenerating) {
                    if (starterDraft != null && starterDraft == draft && pendingTranscript == null &&
                        speechState != SpeechState.Recording && speechState != SpeechState.Transcribing
                    ) {
                        WelcomeAction("Change idea", AppIcons.Refresh, "change-starter", iconOnly = showPrivacySwitch) {
                            focusManager.clearFocus()
                            draft = ""
                            starterDraft = null
                            selectionStart = 0
                            selectionEnd = 0
                            workspaceScope.launch { emptyListState.scrollToItem(0) }
                        }
                    } else if (resumeSetup && draft.isEmpty()) {
                        WelcomeAction(
                            "Resume setup", AppIcons.Download, "chat-resume-onboarding-setup",
                            iconOnly = showPrivacySwitch, onClick = onNavigateToOnboardingSetup,
                        )
                    }
                }
                if (activeConversation != null && onNewChat != null) key(conversationKey) {
                    IncognitoToggle(
                        incognito = activeConversation.temporary,
                        enabled = historyEnabled,
                        hasMessages = hasConversation || readOnlyMessages.isNotEmpty(),
                        hasDraft = draft.isNotEmpty() || pendingTranscript != null,
                        modifier = if (compact && hasConversation) Modifier.widthIn(max = 132.dp) else Modifier,
                        onNewChat = { temporary ->
                            focusManager.clearFocus()
                            onNewChat(temporary)
                        },
                    )
                }
            }
            // Give the welcome actions their own line before they squeeze out the
            // destination. A live conversation keeps a single row for reading space.
            val separateActions = compact && largeText && showPrivacySwitch && !hasConversation
            BrandPageHeader(
                title = title,
                titleMaxLines = if (hasConversation) 1 else 2,
                subtitle = if (activeConversation?.temporary == false && !largeText) "Saves locally" else null,
                modifier = Modifier.testTag("generation-destination-heading"),
            ) {
                if (!separateActions) Row(verticalAlignment = Alignment.CenterVertically, content = actions)
            }
            if (separateActions) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                    content = actions,
                )
            }
        },
        bottomBar = {
            if (ready == null && hasConversation) {
                BrandButton(
                    onClick = onNavigateToSearch,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("chat-get-model"),
                ) { Text("Choose a model to continue") }
            }
            if (ready != null && hasConversation) {
                Box(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(bottom = if (LocalCompactImeLayout.current) 0.dp else 12.dp)) {
                        if (isCompacting) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp).testTag("chat-context-maintenance"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ReplyWave(Modifier.size(38.dp, 24.dp))
                                Text("Making room for your next reply…", style = AppTheme.typography.labelBase, color = AppTheme.colors.onSurfaceVariant)
                            }
                        }
                        composer(dockedEditor)
                    }
                }
            }
        },
    ) { paddingValues ->
        val streamActive by rememberUpdatedState(ready?.isGenerating == true)
        val listGap = AppTheme.spacing.spacing8
        // A message already has 12 dp of vertical padding. On short windows the
        // list gap and that padding can scroll behind the glass before any ink does.
        val replyLeadingSpace = with(density) { (listGap + AppTheme.spacing.spacing12).roundToPx() }
        // Anchor a new turn at its first line. Follow growing output only if its previous
        // bottom was visible. A reader paging back or resizing the editor keeps their place.
        LaunchedEffect(conversationKey, messageCount, replyLeadingSpace) {
            if (messageCount == 0) return@LaunchedEffect
            val lastIndex = messageCount - 1
            if (motion.spatialTransitionsEnabled) listState.animateScrollToItem(lastIndex)
            else listState.scrollToItem(lastIndex)
            var previousHeight = 0
            snapshotFlow {
                listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == lastIndex }?.size
            }.collect { height ->
                val growth = (height ?: 0) - previousHeight
                previousHeight = height ?: 0
                if (height == null || growth <= 0 || listState.isScrollInProgress) return@collect
                val layout = listState.layoutInfo
                val last = layout.visibleItemsInfo.firstOrNull { it.index == lastIndex } ?: return@collect
                val overflow = last.offset + height + layout.afterContentPadding - layout.viewportEndOffset
                if (overflow in 1..growth) {
                    // Lazy item offsets are relative to the end of the leading content padding.
                    val spaceAbove = (last.offset + replyLeadingSpace).coerceAtLeast(0)
                    val advance = if (height == growth || !streamActive) minOf(spaceAbove, overflow) else overflow
                    if (advance > 0) listState.scrollBy(advance.toFloat())
                }
            }
        }
        Box(Modifier.fillMaxSize()) {
            val outgoingLift = with(LocalDensity.current) { 36.dp.roundToPx() }
            if (hasConversation) key(conversationKey) {
                val lastMessage = messages.lastOrNull()
                val recoverable = ready != null && !ready.isGenerating && lastMessage?.role == MessageRole.Assistant &&
                    lastMessage.delivery != null && lastMessage.delivery != MessageDelivery.Complete
                ChatMessageList(
                    messages = messages,
                    listState = listState,
                    onBranch = onBranch.takeIf { ready != null },
                    onOpenSource = openSource,
                    canSwitchChats = historyEnabled,
                    streamingState = streamingState,
                    loadMedia = loadMedia,
                    onReadAloud = speakReply,
                    onStopReadAloud = { speechService?.stopPlayback() },
                    onPauseReadAloud = { speechService?.pausePlayback() },
                    onResumeReadAloud = { speechService?.resumePlayback() },
                    activeReadAloudMessageId = activeReadAloudMessageId,
                    readAloudPaused = speechState is SpeechState.Paused,
                    readAloudPreparing = speechState is SpeechState.Preparing,
                    modifier = Modifier.fillMaxSize()
                        .graphicsLayer {
                            if (motion.spatialTransitionsEnabled) {
                                alpha = page.value
                                translationY = (1f - page.value) * 32.dp.toPx()
                            }
                        },
                    contentPadding = PaddingValues(
                        top = paddingValues.calculateTopPadding() + listGap,
                        bottom = paddingValues.calculateBottomPadding() + listGap,
                    ),
                    footer = if (recoverable) ({
                        ReplyRecoveryActions(
                            stopped = lastMessage.text.isNotBlank() && lastMessage.delivery in setOf(MessageDelivery.Stopped, MessageDelivery.TokenLimit, MessageDelivery.ContextLimit) && isText,
                            onContinue = { onSendMessage("Please continue your previous reply.") },
                            onRetry = {
                                messages.lastOrNull { it.role == MessageRole.User }?.text
                                    ?.takeIf(String::isNotBlank)?.let(onSendMessage)
                            },
                            hasDraft = draft.isNotEmpty(),
                            onEdit = {
                                if (draft.isEmpty()) {
                                    draft = messages.lastOrNull { it.role == MessageRole.User }?.text.orEmpty()
                                    selectionStart = draft.length
                                    selectionEnd = draft.length
                                }
                                focusDraftRequest++
                            },
                        )
                    }) else null,
                )
            }
            if (ready != null || uiState is ChatUiState.NoModels || uiState is ChatUiState.NoModelsForMode) key(conversationKey) {
                // Retain only the outgoing illustration. The field and its controls
                // leave immediately so there is never a second actionable editor.
                AnimatedVisibility(
                    visible = !hasConversation,
                    enter = if (motion.spatialTransitionsEnabled) fadeIn(tween(160)) else EnterTransition.None,
                    exit = if (motion.spatialTransitionsEnabled) {
                        fadeOut(tween(145)) + slideOutVertically(tween(175)) { -outgoingLift }
                    } else ExitTransition.None,
                ) {
                    LazyColumn(
                        state = emptyListState,
                        modifier = Modifier.fillMaxSize().windowInsetsPadding(imeInsets),
                        contentPadding = PaddingValues(top = paddingValues.calculateTopPadding() + 18.dp,
                            bottom = paddingValues.calculateBottomPadding() + if (LocalCompactImeLayout.current) 4.dp else 24.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        item {
                            Box(Modifier.graphicsLayer {
                                if (motion.spatialTransitionsEnabled) {
                                    alpha = 1f - page.value
                                    translationY = -page.value * 24.dp.toPx()
                                }
                            }) { CreateWelcome(generationMode, compact = keyboardOpen) }
                        }
                        if (hasConversation) return@LazyColumn
                        if (ready == null && resumeSetup) item(key = "onboarding-setup-resume") {
                            BrandButton(
                                style = BrandButtonStyle.Secondary,
                                onClick = onNavigateToOnboardingSetup,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("chat-resume-onboarding-setup"),
                            ) { Text("Resume setup") }
                        }
                        item(key = "composer") {
                            if (ready != null) {
                                composer(inlineEditor)
                            } else {
                                CreateModelPrompt(generationMode, onNavigateToSearch)
                            }
                        }
                        if (ready != null && !ready.isGenerating && draft.isEmpty()) item(key = "starter-ideas") {
                            SuggestedPrompts(generationMode, ideaPage, onPageChange = { ideaPage = it }, onChoose = {
                                starterDraft = it
                                draft = it
                                selectionStart = it.length
                                selectionEnd = it.length
                                focusDraftRequest++
                            })
                        }
                    }
                }
            } else {
                CreateStateViewport(contentPadding = paddingValues) {
                    when (uiState) {
                        ChatUiState.ModelLoading -> ModelLoadingScreen(Modifier.fillMaxWidth())
                        is ChatUiState.ModelError -> ModelErrorScreen(
                            errorMessage = uiState.message,
                            onRetryCurrentModelClick = onRetryCurrentModel.takeIf { uiState.canRetryCurrentModel },
                            onTryAnotherModelClick = onNavigateToSearch,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        is ChatUiState.MissingComponents -> MissingComponentsScreen(
                            missingComponentLabels = uiState.missingComponentLabels,
                            modelName = uiState.modelName,
                            onFixComponentsClick = { onNavigateToModelDetail(uiState.modelId, ModelHubBrowseMode.DiffusionImage) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        is ChatUiState.LoadActionRequired -> key(uiState.action) {
                            LoadActionRequiredScreen(uiState.action, onConfirmLoad, onRetryLoad, onCancelLoad, Modifier.fillMaxWidth())
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplyRecoveryActions(
    stopped: Boolean,
    onContinue: () -> Unit,
    onRetry: () -> Unit,
    hasDraft: Boolean,
    onEdit: () -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BrandButton(onClick = if (stopped) onContinue else onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(if (stopped) "Continue" else "Try again")
        }
        if (stopped) androidx.compose.material3.TextButton(onClick = onRetry) { Text("Try again", color = AppTheme.actionColor) }
        androidx.compose.material3.TextButton(onClick = onEdit) {
            Text(if (hasDraft) "Resume draft" else "Edit prompt", color = AppTheme.actionColor)
        }
    }
}

@Composable
private fun CreateStateViewport(modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(0.dp), content: @Composable () -> Unit) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = contentPadding.calculateTopPadding() + 16.dp, bottom = contentPadding.calculateBottomPadding() + 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { item { Box(Modifier.fillParentMaxWidth()) { content() } } }
}
