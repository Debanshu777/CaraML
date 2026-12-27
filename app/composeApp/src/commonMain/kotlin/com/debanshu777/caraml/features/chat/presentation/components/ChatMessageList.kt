package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.presentation.StreamingState
import com.debanshu777.caraml.features.chat.presentation.components.providers.ChatMessageListPreviewProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.first

@Preview
@Composable
private fun ChatMessageListPreview(
    @PreviewParameter(ChatMessageListPreviewProvider::class) messages: ImmutableList<ChatMessage>
) {
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            ChatMessageList(
                messages = messages,
                listState = rememberLazyListState(),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ChatMessageList(
    messages: ImmutableList<ChatMessage>,
    listState: LazyListState,
    streamingState: () -> StreamingState = { StreamingState() },
    loadMedia: suspend (String) -> ByteArray? = { null },
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    footer: (@Composable () -> Unit)? = null,
    onReadAloud: ((String, String) -> Unit)? = null,
    onStopReadAloud: (() -> Unit)? = null,
    onPauseReadAloud: (() -> Unit)? = null,
    onResumeReadAloud: (() -> Unit)? = null,
    activeReadAloudMessageId: String? = null,
    readAloudPaused: Boolean = false,
    readAloudPreparing: Boolean = false,
    onBranch: ((String) -> Unit)? = null,
    canSwitchChats: Boolean = true,
    onOpenSource: ((String) -> Unit)? = null,
    anchorToEnd: Boolean = false,
) {
    // A turn reserves the final assistant row. Older rows need no stream subscription,
    // including when that reservation becomes a completed message.
    val lastIndex = messages.lastIndex
    // Turns append to the transcript. Older rows are already settled, even if
    // lazy disposal removes and recreates their compositions while scrolling.
    val settledCount = remember { mutableIntStateOf(messages.size) }
    val motion = LocalAuroraMotionPolicy.current
    val insertionOffset = with(LocalDensity.current) { AppTheme.spacing.spacing8.roundToPx() }

    LaunchedEffect(messages.size) {
        if (messages.size < settledCount.intValue) settledCount.intValue = messages.size
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth().testTag("chat-message-list"),
        state = listState,
        contentPadding = contentPadding,
        reverseLayout = anchorToEnd,
        verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8, Alignment.Top),
    ) {
        itemsIndexed(
            items = if (anchorToEnd) messages.asReversed() else messages,
            key = { _, message -> message.id },
            contentType = { _, message -> message.role },
        ) { position, message ->
            val index = if (anchorToEnd) lastIndex - position else position
            // Keep the prompt in its original composition when the entrance settles.
            // After lazy disposal, the settled count prevents a second entrance.
            val shouldAnimateEntry = message.role == MessageRole.User && remember(message.id) {
                index >= settledCount.intValue
            }
            // Animate the entrance once. Placement animation would restart on every reply wrap.
            val startsTurn = index > 0 && message.role == MessageRole.User
            Column(if (startsTurn) Modifier.padding(top = AppTheme.spacing.spacing8) else Modifier) {
                val content: @Composable () -> Unit = {
                    ChatMessageListItem(
                        message = message,
                        readStream = if (index == lastIndex && message.role == MessageRole.Assistant &&
                            (message.delivery == null || message.delivery == MessageDelivery.ContextLimit)
                        ) {
                            { streamingState().takeIf { it.isCompacting || (it.streamingMessageId == message.id && message.delivery == null) } }
                        } else null,
                        loadMedia = loadMedia,
                        onReadAloud = onReadAloud,
                        onStopReadAloud = onStopReadAloud,
                        onPauseReadAloud = onPauseReadAloud,
                        onResumeReadAloud = onResumeReadAloud,
                        activeReadAloudMessageId = activeReadAloudMessageId,
                        readAloudPaused = readAloudPaused,
                        readAloudPreparing = readAloudPreparing,
                        onBranch = onBranch,
                        canSwitchChats = if (message.role == MessageRole.User || message.sourceChatId != null)
                            canSwitchChats else true,
                        onOpenSource = onOpenSource,
                    )
                }
                if (shouldAnimateEntry) {
                    val visibility = remember(message.id) {
                        MutableTransitionState(false).apply { targetState = true }
                    }
                    LaunchedEffect(message.id, index) {
                        snapshotFlow { visibility.isIdle && visibility.currentState }
                            .first { it }
                        settledCount.intValue = maxOf(settledCount.intValue, index + 1)
                    }
                    AnimatedVisibility(
                        visibleState = visibility,
                        enter = if (motion.spatialTransitionsEnabled) {
                            fadeIn(tween(motion.opacityDurationMillis)) +
                                slideInVertically(
                                    animationSpec = tween(motion.peerTransitionMillis),
                                    initialOffsetY = { insertionOffset },
                                )
                        } else {
                            fadeIn(tween(motion.opacityDurationMillis))
                        },
                        exit = ExitTransition.None,
                    ) {
                        content()
                    }
                } else {
                    content()
                }
                if (index == lastIndex && footer != null) {
                    Column(Modifier.padding(top = AppTheme.spacing.spacing8)) { footer() }
                }
            }
        }
    }
}

@Composable
private fun ChatMessageListItem(
    message: ChatMessage,
    readStream: (() -> StreamingState?)?,
    loadMedia: suspend (String) -> ByteArray?,
    onReadAloud: ((String, String) -> Unit)?,
    onStopReadAloud: (() -> Unit)?,
    onPauseReadAloud: (() -> Unit)?,
    onResumeReadAloud: (() -> Unit)?,
    activeReadAloudMessageId: String?,
    readAloudPaused: Boolean,
    readAloudPreparing: Boolean,
    onBranch: ((String) -> Unit)?,
    canSwitchChats: Boolean,
    onOpenSource: ((String) -> Unit)?,
) {
    val current = readStream?.invoke()
    val compacting = current?.isCompacting == true
    val stream = current?.takeIf { it.streamingMessageId == message.id }
    // The stream can clear one composition before the terminal transcript arrives.
    // Bridge only that empty text placeholder, then release the previous frame.
    val frame = if (message.role == MessageRole.Assistant && message.delivery == null &&
        message.text.isEmpty() && stream?.pendingMediaGeneration != true
    ) {
        val previous = remember(message.id) { mutableStateOf<StreamingState?>(null) }
        if (stream != null) SideEffect { previous.value = stream }
        stream ?: previous.value
    } else stream
    MessageBubble(
        message = message,
        liveText = when {
            stream != null -> { { readStream()?.takeIf { it.streamingMessageId == message.id }?.streamingText } }
            frame != null -> { { frame.streamingText } }
            else -> null
        },
        showMediaPending = stream?.pendingMediaGeneration == true,
        compacting = compacting,
        isStreaming = stream != null,
        liveStats = frame?.liveStats,
        streamingThinking = frame?.streamingThinkingText.orEmpty(),
        imageGenStep = stream?.imageGenStep ?: 0,
        imageGenTotalSteps = stream?.imageGenTotalSteps ?: 0,
        imageGenRequestedSteps = stream?.imageGenRequestedSteps ?: 0,
        imageGenElapsedSeconds = stream?.imageGenElapsedSeconds ?: 0,
        imagePreviewPng = stream?.imagePreviewPng,
        mediaAspectRatio = stream?.mediaAspectRatio ?: 1f,
        loadMedia = loadMedia,
        onReadAloud = onReadAloud,
        onStopReadAloud = onStopReadAloud,
        onPauseReadAloud = onPauseReadAloud,
        onResumeReadAloud = onResumeReadAloud,
        readAloudActive = activeReadAloudMessageId == message.id,
        readAloudPaused = readAloudPaused && activeReadAloudMessageId == message.id,
        readAloudPreparing = readAloudPreparing && activeReadAloudMessageId == message.id,
        onBranch = onBranch,
        canSwitchChats = canSwitchChats,
        onOpenSource = onOpenSource,
    )
}
