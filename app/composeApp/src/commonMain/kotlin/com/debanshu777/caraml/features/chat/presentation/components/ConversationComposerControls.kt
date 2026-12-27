package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.drawer.LocalNavigationMenuAction
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.features.chat.data.LiveGenerationStats
import com.debanshu777.caraml.features.chat.domain.GenerationMode

/** One compact toolbar; enlarged text uses a named model icon instead of squeezing the controls. */
@Composable
internal fun ConversationComposerControls(
    generationMode: GenerationMode,
    modelName: String?,
    modelLabel: String? = modelName,
    isGenerating: Boolean,
    canSend: Boolean,
    onModelClick: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onDictate: (() -> Unit)?,
    onCancelDictation: (() -> Unit)?,
    dictationLabel: String?,
    liveStats: () -> LiveGenerationStats?,
    contextIndicator: @Composable RowScope.() -> Unit,
    inline: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val rule = AppTheme.colors.onSurface.copy(alpha = .11f)
    Row(
        Modifier.then(if (inline) Modifier else Modifier.fillMaxWidth().drawBehind {
            val inset = 16.dp.toPx()
            drawLine(rule, Offset(inset, .5f), Offset(size.width - inset, .5f))
        })
            .padding(horizontal = 8.dp, vertical = 4.dp).testTag("chat-composer-actions"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val modelDescription = modelName?.let { "Select model. Current model $it" } ?: "Select model"
        if (inline) {
            LocalNavigationMenuAction.current?.let { menu ->
                ChatIconAction("Open navigation", AppIcons.Menu, {
                    // End the editor session before the drawer changes the short
                    // viewport; a hide request alone can race the focused IME.
                    focusManager.clearFocus(force = true)
                    keyboard?.hide()
                    menu()
                },
                    Modifier.testTag("chat-compact-navigation"))
            }
        }
        if (inline || LocalDensity.current.fontScale >= 1.5f || dictationLabel == "Stop") {
            ChatIconAction(modelDescription, AppIcons.Layers, onModelClick,
                Modifier.testTag("chat-model-picker"), enabled = !isGenerating)
            if (!inline) Spacer(Modifier.weight(1f))
        } else {
            Box(Modifier.weight(1f)) {
                TextButton(
                    onClick = onModelClick,
                    enabled = !isGenerating,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("chat-model-picker")
                        .semantics { contentDescription = modelDescription },
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = AppTheme.colors.onSurface,
                        disabledContentColor = AppTheme.colors.onSurfaceVariant,
                    ),
                ) {
                    Icon(AppIcons.Layers, null, Modifier.size(ChatIconSize))
                    Spacer(Modifier.width(7.dp))
                    Text(modelLabel ?: "Model", Modifier.weight(1f, fill = false), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = AppTheme.typography.labelBase)
                    Spacer(Modifier.width(4.dp))
                    Icon(AppIcons.ChevronDown, null, Modifier.size(ChatCaretSize))
                }
            }
        }
        if (generationMode == GenerationMode.Text) {
            LiveStatsAction(liveStats, contextIndicator)
        }
        if (generationMode == GenerationMode.Text && onDictate != null) {
            when (dictationLabel) {
                "Stop" -> {
                    ChatIconAction("Stop recording", AppIcons.Stop, onDictate,
                        Modifier.testTag("chat-dictation-stop"), enabled = !isGenerating)
                    if (onCancelDictation != null) {
                        ChatIconAction("Discard recording", AppIcons.Close, onCancelDictation,
                            Modifier.testTag("chat-dictation-discard"))
                    }
                }
                "Cancel" -> ChatIconAction("Cancel transcription", AppIcons.Close, onDictate,
                    Modifier.testTag("chat-dictate"), enabled = !isGenerating)
                else -> ChatIconAction("Dictate", AppIcons.Mic, onDictate,
                    Modifier.testTag("chat-dictate"), enabled = !isGenerating)
            }
        }
        ChatIconAction(
            label = if (isGenerating) "Stop generation" else "Send message",
            icon = if (isGenerating) AppIcons.Stop else AppIcons.Send,
            onClick = if (isGenerating) onStop else onSend,
            enabled = isGenerating || canSend,
            primary = true,
            modifier = Modifier.testTag("chat-send"),
        )
    }
}

@Composable
private fun LiveStatsAction(
    stats: () -> LiveGenerationStats?,
    contextIndicator: @Composable RowScope.() -> Unit,
) {
    val available by remember(stats) { derivedStateOf { stats() != null } }
    if (!available) return
    var detailsOpen by remember { mutableStateOf(false) }
    ChatIconAction("Generation details", AppIcons.Chart, { detailsOpen = true },
        Modifier.testTag("chat-generation-details"))
    if (detailsOpen) {
        val liveStats = stats() ?: return
        GenerationDetailsDialog(onDismiss = { detailsOpen = false }) {
            GenerationStatsBar(liveStats)
            if (liveStats.contextLimit > 0) {
                Text("Context: ${liveStats.contextUsed} / ${liveStats.contextLimit} tokens",
                    style = AppTheme.typography.bodySmall)
                Row { contextIndicator() }
            }
        }
    }
}
