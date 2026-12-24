package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.core.drawer.LocalNavigationMenuAction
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
    liveStats: LiveGenerationStats?,
    contextIndicator: @Composable RowScope.() -> Unit,
    inline: Boolean = false,
) {
    var detailsOpen by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    Row(
        Modifier.then(if (inline) Modifier else Modifier.fillMaxWidth())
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
            ChatIconAction(modelDescription, AppIcons.Models, onModelClick,
                Modifier.testTag("chat-model-picker"), enabled = !isGenerating)
            if (!inline) Spacer(Modifier.weight(1f))
        } else {
            TextButton(
                onClick = onModelClick,
                enabled = !isGenerating,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("chat-model-picker")
                    .semantics { contentDescription = modelDescription },
                contentPadding = PaddingValues(horizontal = 8.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = AppTheme.colors.onSurface),
            ) {
                Text(modelLabel ?: "Model", Modifier.weight(1f, fill = false), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = AppTheme.typography.labelBase)
                Spacer(Modifier.width(4.dp))
                Icon(AppIcons.ChevronDown, null, Modifier.size(16.dp))
            }
        }
        if (generationMode == GenerationMode.Text && liveStats != null) {
            ChatIconAction("Generation details", AppIcons.Info, { detailsOpen = true },
                Modifier.testTag("chat-generation-details"))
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
    if (detailsOpen) {
        AlertDialog(
            onDismissRequest = { detailsOpen = false },
            title = { Text("Generation details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12)) {
                    liveStats?.let { stats ->
                        GenerationStatsBar(stats)
                        Text("Context: ${stats.contextUsed} / ${stats.contextLimit} tokens", style = AppTheme.typography.bodySmall)
                        Text("Generated tokens include reasoning and the answer.", style = AppTheme.typography.bodySmall)
                    }
                    Row { contextIndicator() }
                }
            },
            confirmButton = { TextButton(onClick = { detailsOpen = false }) { Text("Close") } },
        )
    }
}
