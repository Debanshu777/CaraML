package com.debanshu777.caraml.features.chat.presentation.components

import com.debanshu777.caraml.core.ui.icons.AppIcons
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.BrandPalState
import com.debanshu777.caraml.core.ui.graphics.decodePngToImageBitmap
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.LiveGenerationStats
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.presentation.components.providers.ChatMessagePreviewProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Preview
@Composable
private fun MessageBubblePreview(
    @PreviewParameter(ChatMessagePreviewProvider::class) message: ChatMessage
) {
    MaterialTheme {
        Surface {
            MessageBubble(message = message, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun MessageBubble(
    message: ChatMessage,
    showMediaPending: Boolean = false,
    isStreaming: Boolean = false,
    streamingThinking: String = "",
    imageGenStep: Int = 0,
    imageGenTotalSteps: Int = 0,
    imageGenRequestedSteps: Int = 0,
    imageGenElapsedSeconds: Int = 0,
    imagePreviewPng: ByteArray? = null,
    mediaAspectRatio: Float = 1f,
    loadMedia: suspend (String) -> ByteArray? = { null },
    onReadAloud: ((String, String) -> Unit)? = null,
    onStopReadAloud: (() -> Unit)? = null,
    onPauseReadAloud: (() -> Unit)? = null,
    onResumeReadAloud: (() -> Unit)? = null,
    readAloudActive: Boolean = false,
    readAloudPaused: Boolean = false,
    readAloudPreparing: Boolean = false,
    modifier: Modifier = Modifier,
    onBranch: ((String) -> Unit)? = null,
    canSwitchChats: Boolean = true,
    onOpenSource: ((String) -> Unit)? = null,
    liveStats: LiveGenerationStats? = null,
    liveText: (() -> String?)? = null,
    compacting: Boolean = false,
) {
    val isUser = message.role == MessageRole.User
    val alignment = if (isUser) Alignment.End else Alignment.Start
    val textColor = AppTheme.colors.onSurface

    // Only the reserved assistant row has a live source.
    val thinkingText = remember(message.id, streamingThinking, message.thinking) {
        when {
            streamingThinking.isNotBlank() -> streamingThinking
            !message.thinking.isNullOrBlank() -> message.thinking
            else -> ""
        }
    }
    val output = liveText?.invoke()?.takeIf { it.isNotEmpty() } ?: message.text
    val mediaPhase = reportedMediaPhase(imageGenStep, imageGenTotalSteps)
    val metrics = message.inferenceMetrics?.takeIf { !isStreaming && !isUser }
    val live = liveStats?.takeIf { metrics == null && !showMediaPending }
    val tokenCount = live?.outputTokenCount?.takeIf { it > 0 } ?: metrics?.tokenCount
    var statsExpanded by rememberSaveable(message.id, tokenCount != null) { mutableStateOf(false) }
    val countAction: (@Composable () -> Unit)? = tokenCount?.let {
        { ReplyMetrics(it, statsExpanded) { statsExpanded = !statsExpanded } }
    }
    val thoughtsOnly = thinkingText.isNotEmpty() && output.isBlank() && !showMediaPending
    val liveReply = isStreaming && message.role == MessageRole.Assistant && !showMediaPending

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        if (!isUser && thinkingText.isNotEmpty()) {
            ThoughtsDisclosure(
                thinking = thinkingText,
                active = isStreaming && output.isBlank() && !showMediaPending,
                trailing = if (thoughtsOnly) countAction else null,
            )
        }

        if (isUser) {
            if (message.text.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onBranch != null) {
                        ChatIconAction(
                            label = "Edit in a new chat",
                            icon = AppIcons.Create,
                            enabled = canSwitchChats,
                            onClick = { onBranch(message.id) },
                            modifier = Modifier.testTag("chat-branch-${message.id}").semantics {
                                stateDescription = message.text.take(80)
                            },
                        )
                    }
                    PromptNote(message.text, textColor, Modifier.padding(start = if (onBranch == null) 32.dp else 4.dp))
                }
            }
        } else if (liveReply || (message.role == MessageRole.Assistant && output.isNotBlank())) {
            // Create the empty document during prefill so the first token only appends text.
            val outputModifier = Modifier.fillMaxWidth().testTag("chat-assistant-reply-${message.id}")
            ChatMarkdownContent(content = output, modifier = outputModifier, liveText = liveText)
        } else if (message.role == MessageRole.System && !showMediaPending) {
            Text("Notice", style = AppTheme.typography.labelBase, color = AppTheme.colors.onSurfaceVariant)
        }

        val hasImage = message.imagePath != null || message.imageBytes?.isNotEmpty() == true
        val fraction = if (imageGenStep > 0 && imageGenTotalSteps > 0) {
            (imageGenStep.toFloat() / imageGenTotalSteps).coerceIn(0f, 1f)
        } else null
        if (!isUser && (showMediaPending || hasImage)) {
            var unavailable by remember(message.id, message.imagePath, message.imageBytes) { mutableStateOf(false) }
            val bitmap = rememberDecodedMediaBitmap(message.id, message.imagePath, message.imageBytes, loadMedia) {
                unavailable = true
            }
            if (unavailable && hasImage) {
                Text("Couldn’t open this image.", style = AppTheme.typography.bodyBase,
                    color = AppTheme.colors.onSurfaceVariant)
            } else {
                DevelopingImage(showMediaPending, imagePreviewPng, mediaAspectRatio, fraction, bitmap)
            }
        }
        if (!isUser && showMediaPending) {
            // The phase is already visible beside the ribbon. Keep the numeric label
            // short and distinguish a requested budget from steps reported by the sampler.
            val elapsed = "${imageGenElapsedSeconds}s"
            val statusText = when {
                imageGenStep > 0 && imageGenTotalSteps > 0 -> "Step $imageGenStep / $imageGenTotalSteps · $elapsed"
                imageGenStep > 0 -> "Step $imageGenStep · $elapsed"
                imageGenRequestedSteps == 1 -> "1 planned step · $elapsed"
                imageGenRequestedSteps > 1 -> "$imageGenRequestedSteps planned steps · $elapsed"
                else -> elapsed
            }
            SamplingCaption(statusText, mediaPhase, fraction, imageGenTotalSteps)
        }

        val frameSources = remember(message.videoFramePaths, message.videoFrames) {
            when {
                !message.videoFramePaths.isNullOrEmpty() ->
                    message.videoFramePaths.map { path -> path to null }
                !message.videoFrames.isNullOrEmpty() ->
                    message.videoFrames.map { bytes -> null to bytes }
                else -> emptyList()
            }
        }
        if (!isUser && frameSources.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppTheme.spacing.spacing8),
                horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8)
            ) {
                itemsIndexed(frameSources, key = { index, _ -> "${message.id}_$index" }) {
                        index, (framePath, frameBytes) ->
                    val frameBitmap = rememberDecodedMediaBitmap(
                        key = "${message.id}_$index",
                        path = framePath,
                        inlineBytes = frameBytes,
                        loadMedia = loadMedia,
                    )
                    if (frameBitmap != null) {
                        Image(
                            bitmap = frameBitmap,
                            contentDescription = "Generated video frame ${index + 1}",
                            modifier = Modifier
                                .size(AppTheme.dimensions.size120)
                                .clip(AppTheme.shapes.small),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
            }
        }

        val sourceId = message.sourceChatId
        if (message.role == MessageRole.Assistant && !sourceId.isNullOrBlank() && onOpenSource != null) {
            TextButton(
                onClick = { onOpenSource(sourceId) },
                enabled = canSwitchChats && !isStreaming,
                modifier = Modifier.heightIn(min = 48.dp).testTag("chat-source-${message.id}"),
            ) {
                Icon(AppIcons.Chat, contentDescription = null, modifier = Modifier.size(ChatIconSize))
                Text("Source chat", modifier = Modifier.padding(start = 6.dp), style = AppTheme.typography.labelBase)
            }
        }
        val hasAnswer = message.role == MessageRole.Assistant && output.isNotBlank()
        val canReadAloud = hasAnswer &&
            (message.delivery == null || message.delivery == MessageDelivery.Complete) && onReadAloud != null
        if (compacting || !thoughtsOnly && (liveReply || (hasAnswer && !isStreaming) || metrics != null)) {
            // Prepare the controls once, without passing partial text into their callbacks.
            val actionText = if (liveReply) "" else output
            val replyId = message.id
            ReplyActionRow(
                countAction.takeUnless { thoughtsOnly }, Modifier.testTag("chat-reply-footer-$replyId").graphicsLayer(),
                status = when {
                    compacting -> ({
                        Text(
                            if (hasAnswer) "Making room…" else "Making room for your next reply…",
                            style = AppTheme.typography.labelLarge,
                            color = AppTheme.colors.onSurfaceVariant,
                            modifier = Modifier.testTag("chat-context-maintenance").semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    })
                    liveReply -> ({ ReplyStatus(waiting = !hasAnswer) })
                    else -> null
                },
            ) {
                if (hasAnswer) CopyReply(actionText)
                if (canReadAloud) {
                    ChatIconAction(
                        label = when {
                            readAloudPreparing -> "Preparing read aloud"
                            !readAloudActive -> "Read aloud"
                            readAloudPaused -> "Resume playback"
                            else -> "Pause playback"
                        },
                        icon = when {
                            readAloudPreparing -> AppIcons.Clock
                            !readAloudActive -> AppIcons.Speaker
                            readAloudPaused -> AppIcons.Play
                            else -> AppIcons.Pause
                        },
                        onClick = when {
                            !readAloudActive -> ({ onReadAloud(replyId, actionText) })
                            readAloudPaused -> onResumeReadAloud ?: {}
                            else -> onPauseReadAloud ?: {}
                        },
                        enabled = !liveReply && !readAloudPreparing,
                        modifier = Modifier.testTag(when {
                            readAloudPreparing -> "chat-read-aloud-preparing"
                            !readAloudActive -> "chat-read-aloud-$replyId"
                            readAloudPaused -> "chat-read-aloud-resume"
                            else -> "chat-read-aloud-pause"
                        }).semantics {
                            stateDescription = when {
                                readAloudPreparing -> "Preparing"
                                readAloudPaused -> "Paused"
                                readAloudActive -> "Playing"
                                else -> "Ready"
                            }
                        },
                    )
                    if (readAloudActive) {
                        ChatIconAction("Stop playback", AppIcons.Stop, onStopReadAloud ?: {},
                            Modifier.testTag("chat-read-aloud-stop"))
                    }
                }
            }
        }
        if (statsExpanded && tokenCount != null) {
            GenerationStatsBar(tokenCount, live?.tokensPerSecond ?: metrics?.tokensPerSecond ?: 0.0)
        }
        if (message.role == MessageRole.Assistant && !showMediaPending && !compacting &&
            message.delivery != null && message.delivery != MessageDelivery.Complete
        ) {
            ReplyNotice(message)
        }
    }
}

/** Keep the count on the trailing edge even if large text moves it to a second line. */
@Composable
private fun ReplyActionRow(
    count: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    status: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit,
) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        // Keep the same wrap point for Writing and the two 48 dp actions, even without speech.
        ChatActionSlot(
            writing = status != null,
            modifier = Modifier.weight(1f).widthIn(min = 100.dp).heightIn(min = 48.dp),
            status = { status?.invoke() },
            actions = actions,
        )
        count?.invoke()
    }
}

/** Match the editor rim without creating another live blur for every message in history. */
@Composable
private fun PromptNote(text: String, ink: Color, modifier: Modifier) {
    val colors = AppTheme.colors
    val glass = AppTheme.softEffects
    val shape = RoundedCornerShape(topStart = 21.dp, topEnd = 21.dp, bottomStart = 21.dp, bottomEnd = 7.dp)
    val fill = lerp(colors.surface, colors.secondary, .12f)
    val rim = if (colors.background.luminance() < .45f) Color.White.copy(alpha = .24f)
        else Color.White.copy(alpha = .92f)
    Text(
        text, style = AppTheme.typography.conversationBody, color = ink,
        modifier = modifier
            .background(Brush.linearGradient(listOf(
                fill.copy(alpha = if (glass) .91f else 1f),
                fill.copy(alpha = if (glass) .66f else 1f),
            )), shape)
            .border(1.dp, Brush.linearGradient(listOf(rim, ink.copy(alpha = .09f))), shape)
            .padding(horizontal = 17.dp, vertical = 14.dp),
    )
}

@Suppress("DEPRECATION")
@Composable
private fun CopyReply(text: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(text) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }
    ChatIconAction(
        label = if (copied) "Copied" else "Copy reply",
        icon = if (copied) AppIcons.Check else AppIcons.Copy,
        onClick = { clipboard.setText(AnnotatedString(text)); copied = true },
        enabled = text.isNotEmpty(),
        modifier = Modifier.testTag("chat-copy-reply").semantics { liveRegion = LiveRegionMode.Polite },
    )
}

internal fun reportedMediaPhase(step: Int, totalSteps: Int): GenerationActivityPhase = when {
    totalSteps > 0 && step >= totalSteps -> GenerationActivityPhase.Finalizing
    step > 0 -> GenerationActivityPhase.Generating
    else -> GenerationActivityPhase.Preparing
}

internal fun messageCharacterState(
    message: ChatMessage,
    isStreaming: Boolean,
    thinking: String,
    mediaPending: Boolean,
    mediaPhase: GenerationActivityPhase = GenerationActivityPhase.Preparing,
): BrandPalState = when {
    isStreaming && mediaPending -> when (mediaPhase) {
        GenerationActivityPhase.Generating -> BrandPalState.Replying
        GenerationActivityPhase.Finalizing -> BrandPalState.Thinking
        else -> BrandPalState.Loading
    }
    isStreaming && message.text.isNotEmpty() -> BrandPalState.Replying
    isStreaming && thinking.isNotEmpty() -> BrandPalState.Thinking
    isStreaming -> BrandPalState.Loading
    message.delivery == MessageDelivery.Error -> BrandPalState.Error
    message.delivery in setOf(MessageDelivery.Stopped, MessageDelivery.TokenLimit, MessageDelivery.ContextLimit) -> BrandPalState.Paused
    message.delivery == MessageDelivery.NoAnswer -> BrandPalState.Error
    message.delivery == MessageDelivery.Complete -> BrandPalState.Success
    else -> BrandPalState.Idle
}

@Composable
private fun ReplyNotice(message: ChatMessage) {
    val hasAnswer = message.text.isNotBlank()
    val title = when (message.delivery) {
        MessageDelivery.TokenLimit -> if (hasAnswer) "Reply paused at the length limit" else "Length limit reached before an answer"
        MessageDelivery.ContextLimit -> if (hasAnswer) "This reply reached the context limit" else "Context filled before an answer"
        MessageDelivery.NoAnswer -> "The model finished without an answer"
        MessageDelivery.Stopped -> "Reply stopped"
        else -> "Couldn’t finish this reply"
    }
    val note = when (message.delivery) {
        MessageDelivery.TokenLimit -> if (hasAnswer) "Continue the reply, or try a shorter request." else "Try a shorter request or raise the output limit."
        MessageDelivery.ContextLimit -> if (hasAnswer) "Continue to pick up where the reply stopped." else "Try a shorter request."
        MessageDelivery.NoAnswer -> "Try again or choose another model."
        MessageDelivery.Stopped -> "Continue whenever you’re ready."
        else -> "Your message is still here. Try again."
    }
    Column(
        Modifier.fillMaxWidth().padding(top = AppTheme.spacing.spacing4)
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            },
        verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4),
    ) {
        Text(title, style = AppTheme.typography.labelLarge, color = AppTheme.colors.onSurface)
        Text(note, style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
    }
}

@Composable
private fun ReplyStatus(waiting: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (waiting) ReplySignal()
        Text(if (waiting) "Getting ready" else "Writing",
            style = AppTheme.typography.labelLarge, color = AppTheme.colors.onSurfaceVariant,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                .then(if (waiting) waitingShimmer() else Modifier))
    }
}

@Composable
private fun rememberDecodedMediaBitmap(
    key: String,
    path: String?,
    inlineBytes: ByteArray?,
    loadMedia: suspend (String) -> ByteArray?,
    onUnavailable: () -> Unit = {},
): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = key,
        key2 = path,
        key3 = inlineBytes,
    ) {
        val encoded = when {
            path != null -> loadMedia(path)
            inlineBytes?.isNotEmpty() == true -> inlineBytes
            else -> null
        }
        value = encoded?.let { bytes ->
            withContext(Dispatchers.Default) { decodePngToImageBitmap(bytes) }
        }
        if (value == null && (path != null || inlineBytes != null)) onUnavailable()
    }
    return bitmap
}

/**
 * Collapsible "Thoughts" panel that surfaces a model's `<think>...</think>` block.
 *
 * Starts collapsed so live reasoning cannot overwhelm the reply activity. The user's
 * explicit expansion choice is retained for the lifetime of this message.
 */
@Composable
private fun ThoughtsDisclosure(
    thinking: String,
    active: Boolean,
    trailing: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val motion = LocalAuroraMotionPolicy.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        ReplyActionRow(trailing) {
            ThoughtsToggle(active, expanded) { expanded = !expanded }
        }

        AnimatedVisibility(
            visible = expanded && thinking.isNotEmpty(),
            enter = if (motion.spatialTransitionsEnabled) {
                expandVertically(animationSpec = tween(motion.peerTransitionMillis)) +
                    fadeIn(animationSpec = tween(motion.opacityDurationMillis))
            } else {
                fadeIn(animationSpec = tween(motion.opacityDurationMillis))
            },
            exit = if (motion.spatialTransitionsEnabled) {
                shrinkVertically(animationSpec = tween(motion.exitMillis)) +
                    fadeOut(animationSpec = tween(motion.exitMillis))
            } else {
                fadeOut(animationSpec = tween(motion.opacityDurationMillis))
            },
        ) {
            Text(
                text = thinking,
                style = AppTheme.typography.bodySmall,
                color = AppTheme.colors.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = AppTheme.spacing.spacing4)
                    .clip(AppTheme.shapes.medium)
                    .background(AppTheme.colors.surfaceContainerLow)
                    .padding(AppTheme.spacing.spacing12),
            )
        }
    }
}

@Composable
private fun ThoughtsToggle(active: Boolean, expanded: Boolean, onToggle: () -> Unit) {
    val motion = LocalAuroraMotionPolicy.current
    val turn = animateFloatAsState(if (expanded) 180f else 0f,
        tween(if (motion.spatialTransitionsEnabled) 200 else 0), label = "Thoughts disclosure")
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = AppTheme.spacing.spacing48)
            .clip(AppTheme.shapes.small)
            .testTag("chat-thoughts-toggle")
            .clickable(
                onClickLabel = if (expanded) "Collapse thoughts" else "Expand thoughts",
                role = Role.Button,
                onClick = onToggle,
            )
            .semantics {
                if (active) liveRegion = LiveRegionMode.Polite
                stateDescription = if (expanded) "Expanded" else "Collapsed"
            }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (active) ThinkingOrbit()
        else Icon(AppIcons.Compute, null, Modifier.size(ChatIconSize), tint = AppTheme.colors.onSurfaceVariant)
        Text(
            text = if (active) "Thinking" else "Thoughts",
            style = if (active) AppTheme.typography.labelLarge else AppTheme.typography.labelBase,
            color = if (active) AppTheme.colors.onSurface else AppTheme.colors.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(
            imageVector = AppIcons.ChevronDown,
            contentDescription = null,
            modifier = Modifier.size(ChatCaretSize).graphicsLayer { rotationZ = turn.value },
            tint = AppTheme.colors.onSurfaceVariant,
        )
    }
}
