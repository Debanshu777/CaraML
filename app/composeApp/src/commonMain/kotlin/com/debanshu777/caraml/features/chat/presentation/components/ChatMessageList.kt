package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import com.debanshu777.caraml.features.chat.data.ChatMessage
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
) {
    val streamingMessageId by remember(streamingState) { derivedStateOf { streamingState().streamingMessageId } }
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
        verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12)
    ) {
        itemsIndexed(
            items = messages,
            key = { _, message -> message.id },
            contentType = { _, message -> message.role },
        ) { index, message ->
            val shouldAnimateEntry = index >= settledCount.intValue
            Box(
                modifier = if (shouldAnimateEntry) {
                    Modifier.animateItem(
                        fadeInSpec = null,
                        placementSpec = if (motion.spatialTransitionsEnabled) {
                            tween(motion.peerTransitionMillis)
                        } else {
                            null
                        },
                        fadeOutSpec = null,
                    )
                } else {
                    Modifier
                },
            ) {
                val content: @Composable () -> Unit = {
                    ChatMessageListItem(
                        message = message,
                        stream = if (message.id == streamingMessageId) streamingState() else null,
                        loadMedia = loadMedia,
                        onReadAloud = onReadAloud,
                        onStopReadAloud = onStopReadAloud,
                        onPauseReadAloud = onPauseReadAloud,
                        onResumeReadAloud = onResumeReadAloud,
                        activeReadAloudMessageId = activeReadAloudMessageId,
                        readAloudPaused = readAloudPaused,
                        readAloudPreparing = readAloudPreparing,
                        onBranch = onBranch,
                        canSwitchChats = canSwitchChats,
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
            }
        }
        if (footer != null) item(key = "reply-recovery-actions") { footer() }
    }
}

@Composable
private fun ChatMessageListItem(
    message: ChatMessage,
    stream: StreamingState?,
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
    if (stream?.isCompacting == true) return
    // One composition identity from sampling through saved output, so the final
    // decode can finish without a flash of blank canvas or a second entrance.
    MessageBubble(
        message = stream?.streamingText?.takeIf(String::isNotEmpty)?.let { message.copy(text = it) } ?: message,
        showMediaPending = stream?.pendingMediaGeneration == true,
        isStreaming = stream != null,
        streamingThinking = stream?.streamingThinkingText.orEmpty(),
        liveTokenCount = stream?.liveStats?.outputTokenCount,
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
