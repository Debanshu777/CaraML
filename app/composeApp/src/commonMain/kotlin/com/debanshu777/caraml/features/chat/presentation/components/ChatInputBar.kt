package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import com.debanshu777.caraml.core.ui.components.LocalCompactImeLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.ui.components.CommandSurface
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.core.ui.modelDisplayName
import com.debanshu777.caraml.core.ui.modelPickerLabel
import com.debanshu777.caraml.features.chat.data.LiveGenerationStats
import com.debanshu777.caraml.features.chat.presentation.components.providers.LiveGenerationStatsPreviewProvider
import com.debanshu777.caraml.features.chat.presentation.components.providers.LocalModelPreviewProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Preview
@Composable
private fun ChatInputBarPreview(
    @PreviewParameter(LocalModelPreviewProvider::class) selectedModel: LocalModelEntity
) {
    MaterialTheme {
        Surface {
            ChatInputBar(
                generationMode = GenerationMode.Text,
                isGenerating = false,
                selectedModel = selectedModel,
                topModels = persistentListOf(selectedModel),
                onSelectModel = {},
                onDownloadModelClick = {},
                onSendMessage = {},
                onCancelGeneration = {},
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Preview(name = "No Model")
@Composable
private fun ChatInputBarNoModelPreview() {
    MaterialTheme {
        Surface {
            ChatInputBar(
                generationMode = GenerationMode.Text,
                isGenerating = false,
                selectedModel = null,
                topModels = persistentListOf(),
                onSelectModel = {},
                onDownloadModelClick = {},
                onSendMessage = {},
                onCancelGeneration = {},
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Preview(name = "Generating")
@Composable
private fun ChatInputBarGeneratingPreview() {
    val model = LocalModelPreviewProvider().values.first()
    val stats = LiveGenerationStatsPreviewProvider().values.first()
    MaterialTheme {
        Surface {
            ChatInputBar(
                generationMode = GenerationMode.Text,
                isGenerating = true,
                selectedModel = model,
                topModels = persistentListOf(model),
                onSelectModel = {},
                onDownloadModelClick = {},
                onSendMessage = {},
                onCancelGeneration = {},
                contextIndicator = {
                    ContextProgressIndicator(
                        contextUsed = stats.contextUsed,
                        contextLimit = stats.contextLimit,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    Spacer(modifier = Modifier.width(AppTheme.spacing.spacing4))
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Preview(name = "Image mode")
@Composable
private fun ChatInputBarImagePreview() {
    val diffusionModel = LocalModelPreviewProvider().values.first { it.id == 4L }
    MaterialTheme {
        Surface {
            ChatInputBar(
                generationMode = GenerationMode.Image,
                isGenerating = false,
                selectedModel = diffusionModel,
                topModels = persistentListOf(diffusionModel),
                onSelectModel = {},
                onDownloadModelClick = {},
                onSendMessage = {},
                onCancelGeneration = {},
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Preview(name = "Video mode")
@Composable
private fun ChatInputBarVideoPreview() {
    val videoModel = LocalModelPreviewProvider().values.first { it.id == 5L }
    MaterialTheme {
        Surface {
            ChatInputBar(
                generationMode = GenerationMode.Video,
                isGenerating = false,
                selectedModel = videoModel,
                topModels = persistentListOf(videoModel),
                onSelectModel = {},
                onDownloadModelClick = {},
                onSendMessage = {},
                onCancelGeneration = {},
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatInputBar(
    generationMode: GenerationMode,
    isGenerating: Boolean,
    selectedModel: LocalModelEntity?,
    topModels: ImmutableList<LocalModelEntity>,
    onSelectModel: (LocalModelEntity) -> Unit,
    onDownloadModelClick: () -> Unit,
    onSendMessage: (String) -> Unit,
    onCancelGeneration: () -> Unit,
    contextIndicator: @Composable RowScope.() -> Unit = {},
    modifier: Modifier = Modifier,
    draftText: String? = null,
    onDraftTextChange: ((String) -> Unit)? = null,
    draftSelection: TextRange? = null,
    onDraftSelectionChange: ((TextRange) -> Unit)? = null,
    onDictate: (() -> Unit)? = null,
    onCancelDictation: (() -> Unit)? = null,
    dictationLabel: String? = null,
    dictationStatus: String? = null,
    pendingTranscript: String? = null,
    onInsertTranscript: (() -> Unit)? = null,
    isConversation: Boolean = false,
    inputFocusRequester: FocusRequester? = null,
    onInputAttachmentChanged: (Boolean) -> Unit = {},
    onInputFocusChanged: (Boolean) -> Unit = {},
    liveStats: LiveGenerationStats? = null,
) {
    val compactIme = LocalCompactImeLayout.current
    val currentOnInputAttachmentChanged by rememberUpdatedState(onInputAttachmentChanged)
    val currentOnInputFocusChanged by rememberUpdatedState(onInputFocusChanged)
    DisposableEffect(Unit) {
        onDispose {
            currentOnInputAttachmentChanged(false)
            currentOnInputFocusChanged(false)
        }
    }
    var localDraft by remember { mutableStateOf("") }
    val inputText = draftText ?: localDraft
    val updateDraft: (String) -> Unit = { value ->
        localDraft = value
        onDraftTextChange?.invoke(value)
    }
    var showModelSheet by remember { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }
    var singleLineSession by remember { mutableStateOf(compactIme) }
    // IME dismissal expands the viewport. Keep the active editor's IME options
    // stable through that reflow; changing singleLine while focused restarts
    // Android input and can reopen a deliberately dismissed keyboard.
    SideEffect {
        if (compactIme) singleLineSession = true
        else if (!isFocused) singleLineSession = false
    }
    val sheetState = rememberModalBottomSheetState()

    val placeholderText = when (generationMode) {
        GenerationMode.Text -> if (isConversation) "Message…" else "A tiny astronaut opens a noodle shop…"
        GenerationMode.Image -> "A tiny noodle shop on the moon, in clay…"
        GenerationMode.Video -> "A tiny astronaut flips a noodle in slow motion…"
    }

    Box(
        modifier = modifier
            .fillMaxWidth(),
    ) {
        CommandSurface(
            focused = isFocused,
            active = isGenerating,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("create-command"),
            contentPadding = PaddingValues(AppTheme.dimensions.size0),
        ) {
            // Keep a single field node while switching row/column measurement. Replacing
            // the field on rotation would disconnect focus and the native input session.
            Layout(content = {
                BasicTextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat-composer")
                        // Keep conversation output visible at large text sizes. TextField
                        // scrolls the complete draft within this viewport without truncating it.
                        .heightIn(
                            min = AppTheme.spacing.spacing48,
                            max = if (compactIme) 72.dp else if (isConversation) AppTheme.dimensions.size96 else Dp.Infinity,
                        )
                        .padding(horizontal = 16.dp, vertical = if (compactIme) 4.dp else 16.dp)
                        .then(inputFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                        .onFocusChanged {
                            isFocused = it.isFocused
                            currentOnInputFocusChanged(it.isFocused)
                        }
                        .onGloballyPositioned { currentOnInputAttachmentChanged(true) },
                    value = TextFieldValue(
                        text = inputText,
                        selection = draftSelection?.let {
                            TextRange(it.start.coerceIn(0, inputText.length), it.end.coerceIn(0, inputText.length))
                        } ?: TextRange(inputText.length),
                    ),
                    onValueChange = { value ->
                        updateDraft(value.text)
                        onDraftSelectionChange?.invoke(value.selection)
                    },
                    textStyle = AppTheme.typography.bodyLarge.copy(color = AppTheme.colors.onSurface),
                    decorationBox = { innerField ->
                        Box {
                            if (inputText.isEmpty()) Text(
                                if (compactIme) "Message…" else placeholderText,
                                color = AppTheme.colors.onSurfaceVariant,
                                style = AppTheme.typography.bodyLarge,
                                maxLines = if (compactIme) 1 else 4,
                            )
                            innerField()
                        }
                    },
                    singleLine = singleLineSession,
                    minLines = 1,
                    maxLines = if (singleLineSession) 1 else 4,
                    enabled = !isGenerating,
                    cursorBrush = SolidColor(AppTheme.colors.primary),
                )
                ConversationComposerControls(
                    generationMode = generationMode,
                    modelName = selectedModel?.modelDisplayName(),
                    modelLabel = selectedModel?.modelPickerLabel(),
                    isGenerating = isGenerating,
                    canSend = inputText.isNotBlank(),
                    onModelClick = { showModelSheet = true },
                    onSend = { onSendMessage(inputText); updateDraft("") },
                    onStop = onCancelGeneration,
                    onDictate = onDictate,
                    onCancelDictation = onCancelDictation,
                    dictationLabel = dictationLabel,
                    liveStats = liveStats,
                    contextIndicator = contextIndicator,
                    inline = compactIme,
                )
                Column {
                if (dictationStatus != null) {
                    Text(
                        text = dictationStatus,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = AppTheme.spacing.spacing16, vertical = AppTheme.spacing.spacing4)
                            .testTag("chat-dictation-status").semantics { liveRegion = LiveRegionMode.Polite },
                        style = AppTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant,
                    )
                }
                if (pendingTranscript != null && onInsertTranscript != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = AppTheme.spacing.spacing12),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Transcript ready", Modifier.weight(1f), style = AppTheme.typography.bodySmall)
                        TextButton(onClick = onInsertTranscript, modifier = Modifier.testTag("chat-insert-transcript")) {
                            Text("Insert transcript")
                        }
                    }
                }
                }
            }) { measurables, constraints ->
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                val controls = measurables[1].measure(loose)
                val inputWidth = if (compactIme) (constraints.maxWidth - controls.width).coerceAtLeast(0)
                    else constraints.maxWidth
                val field = measurables[0].measure(loose.copy(minWidth = inputWidth, maxWidth = inputWidth))
                val rowHeight = if (compactIme) maxOf(field.height, controls.height) else field.height + controls.height
                val status = measurables[2].measure(loose.copy(maxHeight = if (constraints.hasBoundedHeight)
                    (constraints.maxHeight - rowHeight).coerceAtLeast(0) else Constraints.Infinity))
                layout(constraints.maxWidth, constraints.constrainHeight(rowHeight + status.height)) {
                    field.placeRelative(0, if (compactIme) (rowHeight - field.height) / 2 else 0)
                    controls.placeRelative(if (compactIme) inputWidth else 0, if (compactIme) (rowHeight - controls.height) / 2 else field.height)
                    status.placeRelative(0, rowHeight)
                }
            }
        }
    }

    if (showModelSheet) {
        ChatModelPickerSheet(
            sheetState = sheetState,
            onDismiss = { showModelSheet = false },
            generationMode = generationMode,
            topModels = topModels,
            selectedModel = selectedModel,
            onSelectModel = onSelectModel,
            onDownloadModelClick = onDownloadModelClick
        )
    }
}
