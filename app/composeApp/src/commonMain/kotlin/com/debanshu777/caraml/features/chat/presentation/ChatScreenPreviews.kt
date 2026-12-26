package com.debanshu777.caraml.features.chat.presentation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.debanshu777.caraml.core.drawer.DrawerController
import com.debanshu777.caraml.core.drawer.GenerationModeController
import com.debanshu777.caraml.core.drawer.LocalDrawerController
import com.debanshu777.caraml.core.drawer.LocalGenerationModeController
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.presentation.components.providers.ChatMessageListPreviewProvider
import com.debanshu777.caraml.features.chat.presentation.components.providers.LiveGenerationStatsPreviewProvider
import com.debanshu777.caraml.features.chat.presentation.components.providers.LocalModelPreviewProvider
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

@Preview(name = "NoModels")
@Composable
private fun ChatScreenContentNoModelsPreview() = PreviewChat(ChatUiState.NoModels)

@Preview(name = "ModelLoading")
@Composable
private fun ChatScreenContentModelLoadingPreview() = PreviewChat(ChatUiState.ModelLoading)

@Preview(name = "ModelError")
@Composable
private fun ChatScreenContentModelErrorPreview() = PreviewChat(ChatUiState.ModelError("Failed to load model"))

@Preview(name = "Ready", widthDp = 360, heightDp = 800)
@Composable
private fun ChatScreenContentReadyPreview() = PreviewConversation(generating = false)

@Preview(name = "Ready Generating", widthDp = 360, heightDp = 800)
@Composable
private fun ChatScreenContentReadyGeneratingPreview() = PreviewConversation(generating = true)

@Composable
private fun PreviewConversation(generating: Boolean) {
    val model = LocalModelPreviewProvider().values.first()
    val messages = ChatMessageListPreviewProvider().values.elementAt(1)
    PreviewChat(
        ChatUiState.Ready(
            messages = messages.toImmutableList(),
            selectedModel = model,
            topModels = persistentListOf(model),
            generationMode = GenerationMode.Text,
            isGenerating = generating,
        ),
        if (generating) StreamingState(liveStats = LiveGenerationStatsPreviewProvider().values.first())
        else StreamingState(),
    )
}

@Composable
private fun PreviewChat(state: ChatUiState, stream: StreamingState = StreamingState()) {
    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalDrawerController provides remember { DrawerController() },
                LocalGenerationModeController provides remember { GenerationModeController() },
            ) {
                ChatScreenContent(
                    uiState = state,
                    streamingState = { stream },
                    onSelectModel = {},
                    onSendMessage = {},
                    onCancelGeneration = {},
                    onNavigateToSearch = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
