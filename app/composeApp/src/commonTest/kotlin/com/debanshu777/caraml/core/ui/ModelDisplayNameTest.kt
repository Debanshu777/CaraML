package com.debanshu777.caraml.core.ui

import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import kotlin.test.Test
import kotlin.test.assertEquals

class ModelDisplayNameTest {
    @Test
    fun onboardingUsesCatalogNameWithoutChangingItsPersistedId() {
        val model = localModel("caraml/starter-chat")

        assertEquals("SmolLM2 135M Instruct Q4_K_M", model.modelDisplayName())
        assertEquals("SmolLM2 135M", model.modelPickerLabel())
        assertEquals("SmolLM2 135M Instruct Q4_K_M", model.modelDisplayName(includeOwner = true))
        assertEquals("caraml/starter-chat", model.modelId)
    }

    @Test
    fun newChatHasItsOwnCatalogIdentityAndPickerLabel() {
        val model = localModel("caraml/starter-chat-lfm25-350m")
        assertEquals("LFM2.5 350M QAD Q4_0", model.modelDisplayName())
        assertEquals("LFM2.5 350M", model.modelPickerLabel())
    }

    @Test
    fun nonOnboardingUsesLastRepositorySegment() {
        val model = localModel("Qwen/Qwen2.5-3B")
        assertEquals("Qwen2.5-3B", model.modelDisplayName())
        assertEquals("Qwen2.5-3B", model.modelPickerLabel())
        assertEquals("Qwen/Qwen2.5-3B", model.modelDisplayName(includeOwner = true))
    }

    private fun localModel(modelId: String) = LocalModelEntity(
        modelId = modelId,
        filename = "model.gguf",
        localPath = "/models/model.gguf",
        sizeBytes = 1L,
        downloadedAt = 0L,
        author = null,
        libraryName = null,
        pipelineTag = "text-generation",
    )
}
