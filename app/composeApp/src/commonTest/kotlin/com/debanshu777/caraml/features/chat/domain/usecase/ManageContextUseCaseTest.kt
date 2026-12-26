package com.debanshu777.caraml.features.chat.domain.usecase

import com.debanshu777.caraml.core.data.inference.InferenceRepository
import com.debanshu777.caraml.core.data.inference.ModelLoadResult
import com.debanshu777.caraml.core.recommendation.LoadRequest
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.domain.ChatConfig
import com.debanshu777.caraml.sdk.plugin.llama.bridge.InferenceChunk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ManageContextUseCaseTest {
    @Test
    fun restoringSkipsErrorsAndOrphanedPromptsAndClearsEmptySessions() = runTest {
        val repository = FakeInferenceRepository(resetResults = ArrayDeque(listOf(true, true)))
        val useCase = ManageContextUseCase(repository, ChatConfig())
        useCase.restore(listOf(
            ChatMessage(role = MessageRole.User, text = "question"),
            ChatMessage(role = MessageRole.Assistant, text = "answer", thinking = "private"),
            ChatMessage(role = MessageRole.User, text = "failed"),
            ChatMessage(role = MessageRole.Assistant, text = "oops", delivery = MessageDelivery.Error),
            ChatMessage(role = MessageRole.User, text = "unanswered"),
        ))
        assertEquals("User: question\nAssistant: answer", repository.exchange)
        useCase.restore(emptyList())
        assertEquals("", repository.exchange)
        assertEquals(2, repository.resetCalls)
    }

    @Test
    fun oversizedRestoreRetriesOnlyTheLatestExchangeWithoutSplittingEmoji() = runTest {
        val repository = FakeInferenceRepository(resetResults = ArrayDeque(listOf(false, true)))
        val useCase = ManageContextUseCase(repository, ChatConfig(fallbackSummaryCharLimit = 5))
        val result = useCase.restore(listOf(
            ChatMessage(role = MessageRole.User, text = "older question"),
            ChatMessage(role = MessageRole.Assistant, text = "older answer"),
            ChatMessage(role = MessageRole.User, text = "last🌿 prompt"),
            ChatMessage(role = MessageRole.Assistant, text = "reply to prompt", thinking = "private"),
            ChatMessage(role = MessageRole.User, text = "failed"),
            ChatMessage(role = MessageRole.Assistant, text = "oops", delivery = MessageDelivery.Error),
        ))
        assertEquals(ContextResetResult.Success, result)
        assertFalse(useCase.needsReset())
        assertEquals(2, repository.resetCalls)
        assertEquals("User: last\nAssistant: reply", repository.exchange)
    }

    @Test
    fun rejectedRestoreStaysPendingAndNeverRetriesWithAnEmptyConversation() = runTest {
        val repository = FakeInferenceRepository(resetResults = ArrayDeque(listOf(false, false, true)))
        val useCase = ManageContextUseCase(repository, ChatConfig(fallbackSummaryCharLimit = 3))
        val result = useCase.restore(listOf(
            ChatMessage(role = MessageRole.User, text = "question"),
            ChatMessage(role = MessageRole.Assistant, text = "answer"),
        ))
        assertEquals(ContextResetResult.Failure, result)
        assertTrue(useCase.needsReset())
        assertEquals(2, repository.resetCalls)
        assertEquals("User: que\nAssistant: ans", repository.exchange)
    }

    @Test
    fun failedBlankResetCannotFallThroughToTheResidentConversation() = runTest {
        val repository = FakeInferenceRepository(resetResults = ArrayDeque(listOf(false, true)))
        val useCase = ManageContextUseCase(repository, ChatConfig())
        assertEquals(ContextResetResult.Failure, useCase.restore(emptyList()))
        assertTrue(useCase.needsReset())
        assertEquals("", repository.exchange)
        assertEquals(1, repository.resetCalls)
    }

    @Test
    fun returnsFailureWhenBothNativeResetAttemptsFail() = runTest {
        val repository = FakeInferenceRepository(resetResults = ArrayDeque(listOf(false, false)))
        val useCase = ManageContextUseCase(repository, ChatConfig(lastExchangeCount = 1))

        val result = useCase.resetContext(
            listOf(
                ChatMessage(role = MessageRole.User, text = "older"),
                ChatMessage(role = MessageRole.Assistant, text = "latest"),
            )
        )

        assertEquals(ContextResetResult.Failure, result)
        assertEquals(2, repository.resetCalls)
    }

    @Test
    fun cancellationDuringSummaryIsRethrownWithoutResettingContext() = runTest {
        val repository = FakeInferenceRepository(
            summary = flow { throw CancellationException("cancelled") },
        )
        val useCase = ManageContextUseCase(repository, ChatConfig(lastExchangeCount = 1))

        assertFailsWith<CancellationException> {
            useCase.resetContext(
                listOf(
                    ChatMessage(role = MessageRole.User, text = "older"),
                    ChatMessage(role = MessageRole.Assistant, text = "latest"),
                )
            )
        }
        assertEquals(0, repository.resetCalls)
        assertTrue(useCase.needsReset(), "Cancelled summary must be rebuilt before the next turn")
    }
}

private class FakeInferenceRepository(
    private val resetResults: ArrayDeque<Boolean> = ArrayDeque(listOf(true)),
    private val summary: Flow<String> = emptyFlow(),
) : InferenceRepository {
    var resetCalls: Int = 0
    var exchange: String? = null

    override suspend fun loadModel(request: LoadRequest): ModelLoadResult =
        ModelLoadResult.Success(contextSize = 0)

    override suspend fun unloadModel() = Unit
    override fun generateResponse(userPrompt: String): Flow<InferenceChunk> = emptyFlow()
    override fun cancelGeneration() = Unit
    override fun getContextUsed(): Int = 0
    override fun getContextLimit(): Int = 1
    override fun getStopReason(): Int = 0
    override fun isContextAboveThreshold(): Boolean = false
    override fun summarizeConversation(transcript: String): Flow<String> = summary

    override suspend fun resetContextWithSummary(summary: String, lastExchange: String): Boolean {
        resetCalls++
        exchange = lastExchange
        return resetResults.removeFirstOrNull() ?: false
    }

    override suspend fun resetContext() = Unit
    override fun getRuntimeConfigString(): String = ""
}
