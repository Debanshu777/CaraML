package com.debanshu777.caraml.features.chat.presentation

import com.debanshu777.caraml.core.ui.icons.AppIcons
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextRange
import com.debanshu777.caraml.core.speech.SpeechService
import com.debanshu777.caraml.core.speech.SpeechState
import com.debanshu777.caraml.core.speech.rememberMicrophonePermissionRequester
import org.koin.compose.koinInject
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.debanshu777.caraml.core.ui.components.FrostedPageScaffold
import com.debanshu777.caraml.core.ui.components.BrandPageHeader
import com.debanshu777.caraml.core.ui.components.BrandNavigationButton
import com.debanshu777.caraml.core.ui.components.BrandPalAppearance
import com.debanshu777.caraml.core.ui.components.BrandPalState
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.drawer.DrawerController
import com.debanshu777.caraml.core.drawer.GenerationModeController
import com.debanshu777.caraml.core.drawer.LocalDrawerController
import com.debanshu777.caraml.core.drawer.LocalFocusModeController
import com.debanshu777.caraml.core.drawer.LocalGenerationModeController
import com.debanshu777.caraml.core.drawer.LocalNavigationMenuAction
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.theme.AuroraSurfaceLevel
import com.debanshu777.caraml.core.ui.components.BrandPal
import com.debanshu777.caraml.core.ui.components.CaraMLPane
import com.debanshu777.caraml.core.ui.components.CommandSurface
import com.debanshu777.caraml.core.ui.layout.AppContentKind
import com.debanshu777.caraml.core.ui.layout.ResponsiveContentPane
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.presentation.components.providers.ChatMessageListPreviewProvider
import com.debanshu777.caraml.features.chat.presentation.components.providers.LiveGenerationStatsPreviewProvider
import com.debanshu777.caraml.features.chat.presentation.components.providers.LocalModelPreviewProvider
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import com.debanshu777.caraml.features.chat.presentation.components.ChatInputBar
import com.debanshu777.caraml.core.ui.components.LocalCompactImeLayout
import com.debanshu777.caraml.features.chat.presentation.components.ContextStatsIndicator
import com.debanshu777.caraml.features.chat.presentation.components.ChatMessageList
import com.debanshu777.caraml.features.chat.presentation.components.GenerationStatsBar
import com.debanshu777.caraml.features.chat.presentation.components.ModelErrorScreen
import com.debanshu777.caraml.features.chat.presentation.components.ModelLoadingScreen
import com.debanshu777.caraml.features.modelhub.presentation.search.ModelHubBrowseMode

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

internal fun emptyStateCopy(mode: GenerationMode): ChatEmptyStateCopy = ChatEmptyStateCopy(
    title = "Got a\nweird idea?",
    supportingText = "Good. Let’s do something with it.",
)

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

    LaunchedEffect(modeController.mode) {
        viewModel.setGenerationMode(modeController.mode)
    }

    ChatScreenContent(
        uiState = uiState,
        streamingState = streamingState,
        onSelectModel = viewModel::selectModel,
        onSendMessage = viewModel::sendMessage,
        speechService = speechService,
        dictationReady = dictationReady,
        readAloudReady = readAloudReady,
        speechState = speechState,
        requestMicrophonePermission = requestMicrophonePermission,
        onCancelGeneration = viewModel::cancelGeneration,
        onConfirmLoad = viewModel::confirmPendingLoad,
        onAcceptAlternative = viewModel::acceptSaferPlan,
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
        controlledGenerationMode = modeController.mode,
    )
}

@Composable
fun ChatScreenContent(
    uiState: ChatUiState,
    streamingState: StreamingState,
    onSelectModel: (LocalModelEntity) -> Unit,
    onSendMessage: (String) -> Unit,
    onCancelGeneration: () -> Unit,
    onConfirmLoad: (PendingLoadAction.ConfirmRisk) -> Unit = {},
    onAcceptAlternative: (PendingLoadAction) -> Unit = {},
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
) {
    val listState = rememberLazyListState()
    val emptyListState = rememberLazyListState()
    val conversationViewportHeight by remember { derivedStateOf { listState.layoutInfo.viewportSize.height } }
    val motion = LocalAuroraMotionPolicy.current
    val navigationMenuAction = LocalNavigationMenuAction.current
    val focusModeController = LocalFocusModeController.current
    val safeDrawingInsets = LocalCreateSafeDrawingInsetsOverride.current ?: WindowInsets.safeDrawing
    val ready = uiState as? ChatUiState.Ready
    val generationMode = controlledGenerationMode ?: when (uiState) {
        is ChatUiState.Ready -> uiState.generationMode
        is ChatUiState.NoModelsForMode -> uiState.mode
        else -> GenerationMode.Text
    }
    val hasConversation = ready?.messages?.isNotEmpty() == true
    val messageCount = ready?.messages?.size ?: 0
    val conversationKey = ready?.messages?.firstOrNull()?.id to generationMode
    val activeConversationKey by rememberUpdatedState(conversationKey)
    val imeInsets = LocalCreateImeInsetsOverride.current ?: WindowInsets.ime
    val imeBottomPadding = imeInsets.asPaddingValues().calculateBottomPadding()
    var draft by rememberSaveable { mutableStateOf("") }
    var selectionStart by rememberSaveable { mutableIntStateOf(0) }
    var selectionEnd by rememberSaveable { mutableIntStateOf(0) }
    var pendingTranscript by rememberSaveable(conversationKey) { mutableStateOf<String?>(null) }
    var microphonePermissionDenied by remember { mutableStateOf(false) }
    var capturedDraft by remember { mutableStateOf("") }
    var capturedSelection by remember { mutableStateOf(TextRange.Zero) }
    val speechScope = rememberCoroutineScope()
    val dictateAction: (() -> Unit)? = if (dictationReady && speechService?.isAvailable == true && generationMode == GenerationMode.Text) {
        {
            speechScope.launch {
                when (speechState) {
                    SpeechState.Recording -> {
                        val owner = conversationKey
                        val transcript = speechService.stopRecording().orEmpty().trim()
                        if (transcript.isNotEmpty() && activeConversationKey == owner) {
                            if (draft == capturedDraft && selectionStart == capturedSelection.start && selectionEnd == capturedSelection.end) {
                                val start = capturedSelection.min.coerceIn(0, draft.length)
                                val end = capturedSelection.max.coerceIn(start, draft.length)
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
        speechScope.launch {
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
            draft = draft.replaceRange(start, end, transcript)
            selectionStart = start + transcript.length
            selectionEnd = selectionStart
            pendingTranscript = null
        }
    }
    val inputFocusRequester = remember { FocusRequester() }
    var inputAttached by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }
    var emptyViewportHeight by remember { mutableIntStateOf(0) }
    var focusDraftRequest by remember { mutableIntStateOf(0) }
    var handledFocusRequest by remember { mutableIntStateOf(0) }
    // A request belongs to the current enabled composer, including its model and mode.
    val composerOwner = ready?.takeUnless { it.isGenerating }?.let {
        Triple(generationMode, it.selectedModel, hasConversation)
    }
    val currentComposerOwner by rememberUpdatedState(composerOwner)
    LaunchedEffect(focusDraftRequest, composerOwner) {
        if (focusDraftRequest > handledFocusRequest) {
            handledFocusRequest = focusDraftRequest
            if (composerOwner != null) {
                if (!hasConversation) {
                    if (motion.spatialTransitionsEnabled) emptyListState.animateScrollToItem(1)
                    else emptyListState.scrollToItem(1)
                    withFrameNanos { }
                }
                if (inputAttached && currentComposerOwner == composerOwner) inputFocusRequester.requestFocus()
            }
        }
    }
    // The keyboard changes the scroll range after focus is granted. Reveal the whole
    // composer again in that settled viewport, rather than only the TextField's cursor.
    LaunchedEffect(inputFocused, emptyViewportHeight, imeBottomPadding, composerOwner) {
        if (inputFocused && !hasConversation && composerOwner != null && emptyViewportHeight > 0) {
            withFrameNanos { }
            if (inputAttached && currentComposerOwner == composerOwner) emptyListState.scrollToItem(1)
        }
    }
    SideEffect { focusModeController?.update(hasConversation) }
    DisposableEffect(focusModeController) {
        onDispose { focusModeController?.update(false) }
    }

    FrostedPageScaffold(
        kind = AppContentKind.Chat,
        modifier = modifier.fillMaxSize().testTag("create-route-canvas"),
        safeInsets = safeDrawingInsets,
        mutedBackdrop = hasConversation,
        compactWhenIme = true,
        imeInsets = imeInsets,
        header = {
            if (hasConversation) {
                ConversationHeading(
                    title = ready.messages.firstOrNull { it.role == MessageRole.User }?.text.orEmpty(),
                    onMenuClick = navigationMenuAction,
                )
            } else if (ready != null || uiState is ChatUiState.NoModels || uiState is ChatUiState.NoModelsForMode) {
                BrandPageHeader(title = generationDestinationTitle(generationMode), modifier = Modifier.testTag("generation-destination-heading"))
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12)) {
                    navigationMenuAction?.let { BrandNavigationButton(it) }
                    Text(generationDestinationTitle(generationMode), style = AppTheme.typography.headingBase)
                }
            }
        },
        bottomBar = {
            if (ready != null && hasConversation) {
                Box(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(bottom = if (LocalCompactImeLayout.current) 0.dp else 12.dp)) {
                        if (streamingState.isCompacting) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp).testTag("chat-context-maintenance"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (motion.pulseEnabled) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text("Making room for your next reply…", style = AppTheme.typography.labelBase, color = AppTheme.colors.onSurfaceVariant)
                            }
                        }
                        ChatInputBar(
                            generationMode = ready.generationMode,
                            isGenerating = ready.isGenerating,
                            selectedModel = ready.selectedModel,
                            topModels = ready.topModels,
                            onSelectModel = onSelectModel,
                            onDownloadModelClick = onNavigateToSearch,
                            onSendMessage = onSendMessage,
                            onCancelGeneration = onCancelGeneration,
                            contextIndicator = contextIndicator,
                            draftText = draft,
                            onDraftTextChange = {
                                draft = it
                                if (it.isEmpty()) {
                                    selectionStart = 0
                                    selectionEnd = 0
                                    pendingTranscript = null
                                }
                            },
                            draftSelection = TextRange(selectionStart, selectionEnd),
                            onDraftSelectionChange = { selectionStart = it.start; selectionEnd = it.end },
                            onDictate = dictateAction,
                            onCancelDictation = { speechService?.cancelRecording() },
                            dictationLabel = dictationLabel,
                            dictationStatus = dictationStatus,
                            pendingTranscript = pendingTranscript,
                            onInsertTranscript = insertPendingTranscript,
                            isConversation = true,
                            liveStats = streamingState.liveStats,
                            inputFocusRequester = inputFocusRequester,
                            onInputAttachmentChanged = { inputAttached = it },
                            onInputFocusChanged = { inputFocused = it },
                        )
                    }
                }
            }
        },
    ) { paddingValues ->
        val bottomPadding = paddingValues.calculateBottomPadding()
        LaunchedEffect(messageCount, imeBottomPadding, bottomPadding, conversationViewportHeight) {
            if (messageCount > 0) {
                if (motion.spatialTransitionsEnabled) listState.animateScrollToItem(messageCount - 1)
                else listState.scrollToItem(messageCount - 1)
                withFrameNanos { }
                val layout = listState.layoutInfo
                val lastRow = layout.visibleItemsInfo.firstOrNull { it.index == messageCount - 1 }
                if (lastRow != null) {
                    val clippedBottom = lastRow.offset + lastRow.size + layout.afterContentPadding - layout.viewportEndOffset
                    if (clippedBottom > 0) {
                        if (motion.spatialTransitionsEnabled) {
                            listState.animateScrollBy(clippedBottom.toFloat(), tween(motion.peerTransitionMillis))
                        } else {
                            listState.scrollBy(clippedBottom.toFloat())
                        }
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                if (hasConversation) {
                    val lastMessage = ready.messages.lastOrNull()
                    val recoverable = !ready.isGenerating && lastMessage?.role == MessageRole.Assistant &&
                        lastMessage.delivery != null && lastMessage.delivery != MessageDelivery.Complete
                    ChatMessageList(
                        messages = ready.messages,
                        listState = listState,
                        streamingMessageId = streamingState.streamingMessageId,
                        streamingState = streamingState,
                        loadMedia = loadMedia,
                        onReadAloud = speakReply,
                        onStopReadAloud = { speechService?.stopPlayback() },
                        onPauseReadAloud = { speechService?.pausePlayback() },
                        onResumeReadAloud = { speechService?.resumePlayback() },
                        activeReadAloudMessageId = activeReadAloudMessageId,
                        readAloudPaused = speechState is SpeechState.Paused,
                        readAloudPreparing = speechState is SpeechState.Preparing,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(top = paddingValues.calculateTopPadding() + 8.dp, bottom = paddingValues.calculateBottomPadding() + 20.dp),
                        footer = if (recoverable) ({
                            ReplyRecoveryActions(
                                stopped = lastMessage.delivery in setOf(MessageDelivery.Stopped, MessageDelivery.TokenLimit, MessageDelivery.ContextLimit) && ready.generationMode == GenerationMode.Text,
                                onContinue = { onSendMessage("Please continue your previous reply.") },
                                onRetry = {
                                    ready.messages.lastOrNull { it.role == MessageRole.User }?.text
                                        ?.takeIf(String::isNotBlank)?.let(onSendMessage)
                                },
                                onNewIdea = { draft = ""; selectionStart = 0; selectionEnd = 0; focusDraftRequest++ },
                            )
                        }) else null,
                    )
                } else if (ready != null || uiState is ChatUiState.NoModels || uiState is ChatUiState.NoModelsForMode) {
                    LazyColumn(
                        state = emptyListState,
                        modifier = Modifier.fillMaxSize().onSizeChanged { emptyViewportHeight = it.height },
                        contentPadding = PaddingValues(top = paddingValues.calculateTopPadding() + 18.dp,
                            bottom = paddingValues.calculateBottomPadding() + if (LocalCompactImeLayout.current) 4.dp else 24.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        item {
                            CreateWelcome(generationMode)
                        }
                        if (ready != null && showOnboardingSetupResume) item(key = "onboarding-setup-resume") {
                            BrandButton(
                                style = BrandButtonStyle.Secondary,
                                onClick = onNavigateToOnboardingSetup,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("chat-resume-onboarding-setup"),
                            ) { Text("Resume setup") }
                        }
                        if (ready == null && showOnboardingSetupResume) item(key = "onboarding-setup-resume") {
                            BrandButton(
                                style = BrandButtonStyle.Secondary,
                                onClick = onNavigateToOnboardingSetup,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("chat-resume-onboarding-setup"),
                            ) { Text("Resume setup") }
                        }
                        item {
                            if (ready != null) {
                                ChatInputBar(
                                    generationMode = generationMode,
                                    isGenerating = ready.isGenerating,
                                    selectedModel = ready.selectedModel,
                                    topModels = ready.topModels,
                                    onSelectModel = onSelectModel,
                                    onDownloadModelClick = onNavigateToSearch,
                                    onSendMessage = onSendMessage,
                                    onCancelGeneration = onCancelGeneration,
                                    contextIndicator = contextIndicator,
                                    draftText = draft,
                                    onDraftTextChange = {
                                        draft = it
                                        if (it.isEmpty()) {
                                            selectionStart = 0
                                            selectionEnd = 0
                                            pendingTranscript = null
                                        }
                                    },
                                    draftSelection = TextRange(selectionStart, selectionEnd),
                                    onDraftSelectionChange = { selectionStart = it.start; selectionEnd = it.end },
                                    onDictate = dictateAction,
                                    onCancelDictation = { speechService?.cancelRecording() },
                                    dictationLabel = dictationLabel,
                                    dictationStatus = dictationStatus,
                                    pendingTranscript = pendingTranscript,
                                    onInsertTranscript = insertPendingTranscript,
                                    inputFocusRequester = inputFocusRequester,
                                    onInputAttachmentChanged = { inputAttached = it },
                                    onInputFocusChanged = { inputFocused = it },
                                )
                            } else {
                                CreateModelPrompt(generationMode, onNavigateToSearch)
                            }
                        }
                        if (ready != null) item {
                            SuggestedPrompts(onChoose = {
                                draft = it
                                selectionStart = it.length
                                selectionEnd = it.length
                                focusDraftRequest++
                            })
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
                                onGoToModelHubClick = onNavigateToSearch,
                                onFixComponentsClick = { onNavigateToModelDetail(uiState.modelId, ModelHubBrowseMode.DiffusionImage) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            is ChatUiState.LoadActionRequired -> key(uiState.action) {
                                LoadActionRequiredScreen(uiState.action, onConfirmLoad, onAcceptAlternative, onRetryLoad, onCancelLoad, Modifier.fillMaxWidth())
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationHeading(title: String, onMenuClick: (() -> Unit)?) {
    val words = remember(title) { title.split(' ', '\n', '\t').filter(String::isNotBlank) }
    val conversationTitle = words.take(4).joinToString(" ").let { if (words.size > 4) "$it…" else it }
    Box(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            onMenuClick?.let {
                androidx.compose.material3.IconButton(it, Modifier.size(48.dp).testTag("focus-navigation-action")) {
                    Icon(AppIcons.Menu, contentDescription = "Open navigation menu")
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = conversationTitle.ifBlank { "A little conversation" },
                    style = AppTheme.typography.itemTitle,
                    color = AppTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

            }
        }
    }
}

@Composable
private fun CreateWelcome(mode: GenerationMode) {
    val copy = emptyStateCopy(mode)
    val appearance = when (mode) {
        GenerationMode.Text -> BrandPalAppearance.Write
        GenerationMode.Image -> BrandPalAppearance.Imagine
        GenerationMode.Video -> BrandPalAppearance.Animate
    }
    val title: @Composable () -> Unit = {
        Text(copy.title.replace('\n', ' '), style = AppTheme.typography.heroTitleCompact,
            color = AppTheme.colors.onSurface, modifier = Modifier.testTag("chat-empty-title"))
        Text(copy.supportingText, style = AppTheme.typography.bodySmall,
            color = AppTheme.colors.onSurfaceVariant)
    }
    Column(Modifier.fillMaxWidth().testTag("create-empty-state"),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) {
            BrandPal(BrandPalState.Idle, Modifier.size(56.dp).testTag("chat-empty-pal"), appearance)
            title()
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) { title() }
                BrandPal(BrandPalState.Idle, Modifier.size(64.dp).testTag("chat-empty-pal"), appearance)
            }
        }
    }
}

@Composable
private fun CreateModelPrompt(mode: GenerationMode, onBrowseModels: () -> Unit) {
    CommandSurface(focused = false, active = false, contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = when (mode) {
                    GenerationMode.Text -> "A tiny astronaut opens a noodle shop…"
                    GenerationMode.Image -> "A tiny noodle shop on the moon, in clay…"
                    GenerationMode.Video -> "A tiny astronaut flips a noodle in slow motion…"
                },
                style = AppTheme.typography.bodyLarge,
                color = AppTheme.colors.onSurfaceVariant,
            )
            Text(
                "Choose a local ${when (mode) { GenerationMode.Text -> "language"; GenerationMode.Image -> "image"; GenerationMode.Video -> "video" }} model to begin.",
                style = AppTheme.typography.bodySmall,
                color = AppTheme.colors.onSurfaceVariant,
            )
            BrandButton(onClick = onBrowseModels, modifier = Modifier.heightIn(min = 44.dp)) {
                Text("Browse models")
                Spacer(Modifier.size(8.dp))
                Icon(AppIcons.Forward, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestedPrompts(onChoose: (String) -> Unit) {
    var surpriseIndex by remember { mutableIntStateOf(0) }
    val surprises = listOf(
        "Invent a tiny holiday for people who love rainy days.",
        "Tell me about a dragon who is terrible at keeping secrets.",
        "Imagine a garden that only blooms under moonlight.",
    )
    Column(Modifier.fillMaxWidth().padding(top = 3.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Or try", style = AppTheme.typography.labelBase, color = AppTheme.colors.onSurface)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PromptChip("Space noodles") { onChoose("Write a story about a tiny astronaut who opens a noodle shop.") }
            PromptChip("Bad band names") { onChoose("Pitch three wonderfully bad names for a band.") }
            PromptChip("Surprise me") { onChoose(surprises[surpriseIndex++ % surprises.size]) }
        }
    }
}

@Composable
private fun PromptChip(label: String, onClick: () -> Unit) {
    BrandButton(
        style = BrandButtonStyle.Secondary,
        onClick = onClick,
        modifier = Modifier.heightIn(min = 44.dp),
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 9.dp),
    ) { Text(label) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplyRecoveryActions(stopped: Boolean, onContinue: () -> Unit, onRetry: () -> Unit, onNewIdea: () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (stopped) PromptChip("Continue", onContinue)
        PromptChip("Try again", onRetry)
        BrandButton(
            style = BrandButtonStyle.Secondary,
            onClick = onNewIdea,
            modifier = Modifier.heightIn(min = 44.dp).semantics { contentDescription = "New idea. Clear the draft and keep this conversation." },
        ) { Text("New idea") }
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

@Composable
private fun LoadActionRequiredScreen(
    action: PendingLoadAction,
    onConfirmLoad: (PendingLoadAction.ConfirmRisk) -> Unit,
    onAcceptAlternative: (PendingLoadAction) -> Unit,
    onRetryLoad: (PendingLoadAction.RetryQuarantined) -> Unit,
    onCancelLoad: (PendingLoadAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (title, detail) = when (action) {
        is PendingLoadAction.ConfirmRisk -> "Confirm model load" to
            "This configuration may put the device under heavy memory pressure."
        is PendingLoadAction.AcceptAlternative -> "Safer configuration available" to
            "A lower-resource configuration is available for this device."
        is PendingLoadAction.AcceptSafeAlternative -> "Safer configuration available" to
            "A lower-resource configuration is available for this device."
        is PendingLoadAction.RetryQuarantined -> "Previous load may have crashed" to
            "This exact configuration is paused. Retry it only if you accept the risk."
    }
    val compromises = when (action) {
        is PendingLoadAction.ConfirmRisk -> action.request.plan.compromises
        is PendingLoadAction.AcceptAlternative -> action.saferPlan.compromises
        is PendingLoadAction.AcceptSafeAlternative -> action.saferRequest.plan.compromises
        is PendingLoadAction.RetryQuarantined -> action.request.plan.compromises
    }
    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        CaraMLPane(
            modifier = Modifier.fillMaxWidth(),
            level = AuroraSurfaceLevel.Pane,
        ) {
            Column(modifier = Modifier.padding(AppTheme.spacing.spacing16)) {
                Text(title, style = AppTheme.typography.headingBase)
                Spacer(Modifier.height(AppTheme.spacing.spacing8))
                Text(detail, style = AppTheme.typography.bodyBase)
                if (compromises.isNotEmpty()) {
                    Spacer(Modifier.height(AppTheme.spacing.spacing12))
                    Text(
                        compromises.joinToString(separator = "\n") {
                            "• ${it.toString().lowercase().replace('_', ' ')}"
                        },
                        style = AppTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(AppTheme.spacing.spacing16))
                BrandButton(
                    onClick = {
                        when (action) {
                            is PendingLoadAction.ConfirmRisk -> onConfirmLoad(action)
                            is PendingLoadAction.AcceptAlternative -> onAcceptAlternative(action)
                            is PendingLoadAction.AcceptSafeAlternative -> onAcceptAlternative(action)
                            is PendingLoadAction.RetryQuarantined -> onRetryLoad(action)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when (action) {
                            is PendingLoadAction.ConfirmRisk -> "Continue"
                            is PendingLoadAction.AcceptAlternative -> "Use safer plan"
                            is PendingLoadAction.AcceptSafeAlternative -> "Use safer plan"
                            is PendingLoadAction.RetryQuarantined -> "Retry explicitly"
                        },
                    )
                }
                BrandButton(
                    style = BrandButtonStyle.Secondary,
                    onClick = { onCancelLoad(action) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun MissingComponentsScreen(
    missingComponentLabels: List<String>,
    modelName: String,
    onGoToModelHubClick: () -> Unit,
    onFixComponentsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
    ) {
        BrandPal(BrandPalState.Paused, Modifier.size(44.dp))
        
        Spacer(modifier = Modifier.height(AppTheme.spacing.spacing16))

        Text(
            text = "A few pieces are missing",
            style = AppTheme.typography.stateTitle,
            color = AppTheme.colors.onSurface
        )

        Spacer(modifier = Modifier.height(AppTheme.spacing.spacing8))

        Text(
            text = "$modelName requires additional components to run:",
            style = AppTheme.typography.bodyBase,
            color = AppTheme.colors.onSurface
        )

        Spacer(modifier = Modifier.height(AppTheme.spacing.spacing16))

        CaraMLPane(
            modifier = Modifier.fillMaxWidth(),
            level = AuroraSurfaceLevel.Pane,
        ) {
            Column(
                modifier = Modifier.padding(AppTheme.spacing.spacing16),
                verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8)
            ) {
                missingComponentLabels.forEach { label ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Text(
                            text = "•",
                            style = AppTheme.typography.bodyBase,
                            color = AppTheme.colors.error
                        )
                        Text(
                            text = label,
                            style = AppTheme.typography.bodyBase,
                            color = AppTheme.colors.onSurface
                        )
                    }
                }
            }
        }
        
        Spacer(modifier = Modifier.height(AppTheme.spacing.spacing24))

        BrandButton(
            onClick = onFixComponentsClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                AppIcons.Download,
                contentDescription = null,
                modifier = Modifier.size(AppTheme.dimensions.size18)
            )
            Spacer(modifier = Modifier.size(AppTheme.spacing.spacing8))
            Text("Download missing components")
        }
    }
}

@Preview(name = "NoModels")
@Composable
private fun ChatScreenContentNoModelsPreview() {
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalDrawerController provides remember { DrawerController() },
                LocalGenerationModeController provides remember { GenerationModeController() },
            ) {
                ChatScreenContent(
                    uiState = ChatUiState.NoModels,
                    streamingState = StreamingState(),
                    onSelectModel = {},
                    onSendMessage = {},
                    onCancelGeneration = {},
                    onNavigateToSearch = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Preview(name = "ModelLoading")
@Composable
private fun ChatScreenContentModelLoadingPreview() {
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalDrawerController provides remember { DrawerController() },
                LocalGenerationModeController provides remember { GenerationModeController() },
            ) {
                ChatScreenContent(
                    uiState = ChatUiState.ModelLoading,
                    streamingState = StreamingState(),
                    onSelectModel = {},
                    onSendMessage = {},
                    onCancelGeneration = {},
                    onNavigateToSearch = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Preview(name = "ModelError")
@Composable
private fun ChatScreenContentModelErrorPreview() {
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalDrawerController provides remember { DrawerController() },
                LocalGenerationModeController provides remember { GenerationModeController() },
            ) {
                ChatScreenContent(
                    uiState = ChatUiState.ModelError(message = "Failed to load model"),
                    streamingState = StreamingState(),
                    onSelectModel = {},
                    onSendMessage = {},
                    onCancelGeneration = {},
                    onNavigateToSearch = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Preview(name = "Ready", widthDp = 360, heightDp = 800)
@Composable
private fun ChatScreenContentReadyPreview() {
    val model = LocalModelPreviewProvider().values.elementAt(0)
    val messages = ChatMessageListPreviewProvider().values.elementAt(1)
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalDrawerController provides remember { DrawerController() },
                LocalGenerationModeController provides remember { GenerationModeController() },
            ) {
                ChatScreenContent(
                    uiState = ChatUiState.Ready(
                        messages = messages.toImmutableList(),
                        selectedModel = model,
                        topModels = persistentListOf(model),
                        generationMode = GenerationMode.Text,
                        isGenerating = false
                    ),
                    streamingState = StreamingState(),
                    onSelectModel = {},
                    onSendMessage = {},
                    onCancelGeneration = {},
                    onNavigateToSearch = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Preview(name = "Ready Generating", widthDp = 360, heightDp = 800)
@Composable
private fun ChatScreenContentReadyGeneratingPreview() {
    val model = LocalModelPreviewProvider().values.elementAt(0)
    val messages = ChatMessageListPreviewProvider().values.elementAt(1)
    val liveStats = LiveGenerationStatsPreviewProvider().values.elementAt(0)
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalDrawerController provides remember { DrawerController() },
                LocalGenerationModeController provides remember { GenerationModeController() },
            ) {
                ChatScreenContent(
                    uiState = ChatUiState.Ready(
                        messages = messages.toImmutableList(),
                        selectedModel = model,
                        topModels = persistentListOf(model),
                        generationMode = GenerationMode.Text,
                        isGenerating = true
                    ),
                    streamingState = StreamingState(
                        liveStats = liveStats,
                    ),
                    onSelectModel = {},
                    onSendMessage = {},
                    onCancelGeneration = {},
                    onNavigateToSearch = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
