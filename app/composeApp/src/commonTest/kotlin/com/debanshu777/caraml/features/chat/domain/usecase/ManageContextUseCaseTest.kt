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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ManageContextUseCaseTest {
    @Test
    fun inFlightCompactionKeepsTheTailAndOlderExcerptsWithoutRunningAnotherDecode() = runTest {
        val repository = FakeInferenceRepository()
        val result = ManageContextUseCase(repository, ChatConfig()).resetContext(listOf(
            ChatMessage(role = MessageRole.System, text = "private system"),
            ChatMessage(role = MessageRole.User, text = "Visit Mars"),
            ChatMessage(role = MessageRole.Assistant, text = "OK", thinking = "private reasoning"),
            ChatMessage(role = MessageRole.User, text = "Write a story"),
            ChatMessage(role = MessageRole.Assistant, text = "x".repeat(15000) + "the red planet"),
        ), continuing = true)
        assertEquals(ContextResetResult.Success, result)
        assertEquals(null, repository.transcript)
        assertEquals("Previous messages:\nUser: Visit Mars\nAssistant: OK", repository.restoredSummary)
        assertEquals("User: Write a story\nAssistant: " + "x".repeat(1266) + "the red planet", repository.exchange)
    }

    @Test
    fun oneWindowLongReplyIsSummarizedAndKeepsItsEndingForContinue() = runTest {
        val answer = "Opening " + "x".repeat(14000) + "🌿" + "y".repeat(1274) + " Mars"
        val repository = FakeInferenceRepository(summary = flow { emit("They landed on Mars.") })
        val useCase = ManageContextUseCase(repository, ChatConfig())
        val messages = listOf(
            ChatMessage(role = MessageRole.User, text = "Tell a story"),
            ChatMessage(role = MessageRole.Assistant, text = answer, thinking = "private", delivery = MessageDelivery.ContextLimit),
        )
        assertEquals(ContextResetResult.Success, useCase.resetContext(messages))
        assertEquals("User: Tell a story\nAssistant: $answer", repository.transcript)
        assertEquals("They landed on Mars.", repository.restoredSummary)
        assertEquals("User: Tell a story\nAssistant: " + "y".repeat(1274) + " Mars", repository.exchange)
        assertFalse(useCase.needsReset())
    }

    @Test
    fun successfulButStillFullResetRetriesWithTheRequestAndAnswerTail() = runTest {
        val repository = FakeInferenceRepository(resetResults = ArrayDeque(listOf(true, true)), fullResets = 1)
        val useCase = ManageContextUseCase(repository, ChatConfig(fallbackSummaryCharLimit = 4))
        val result = useCase.resetContext(listOf(
            ChatMessage(role = MessageRole.User, text = "Tell a story"),
            ChatMessage(role = MessageRole.Assistant, text = "Here is a story about Mars"),
        ))
        assertEquals(ContextResetResult.Success, result)
        assertEquals(2, repository.resetCalls)
        assertEquals("User: Tell\nAssistant: Mars", repository.exchange)
        assertFalse(useCase.needsReset())
    }

    @Test
    fun emptySummaryUsesVisibleExcerptsAndFailedResetsStayPending() = runTest {
        val repository = FakeInferenceRepository(resetResults = ArrayDeque(listOf(true, false, false)))
        val useCase = ManageContextUseCase(repository, ChatConfig())
        val messages = listOf(
            ChatMessage(role = MessageRole.User, text = "Remember Juniper"),
            ChatMessage(role = MessageRole.Assistant, text = "OK", thinking = "private"),
            ChatMessage(role = MessageRole.User, text = "Which rover?"),
            ChatMessage(role = MessageRole.Assistant, text = "Juniper"),
        )
        assertEquals(ContextResetResult.Success, useCase.resetContext(messages))
        assertEquals("Previous messages:\nUser: Remember Juniper\nAssistant: OK", repository.restoredSummary)
        assertEquals(ContextResetResult.Failure, useCase.resetContext(messages))
        assertTrue(useCase.needsReset())
        assertEquals("User: Which rover?\nAssistant: Juniper", repository.exchange)
    }

    @Test
    fun rebuildCollectsSummaryOnWorkerAndReturnsCompleteExchange() = runTest {
        val caller = currentCoroutineContext()[ContinuationInterceptor]
        val repository = FakeInferenceRepository(summary = flow {
            assertTrue(currentCoroutineContext()[ContinuationInterceptor] !== caller)
            emit("First ")
            emit("topic")
        })
        val useCase = ManageContextUseCase(repository, ChatConfig(lastExchangeCount = 1))
        val result = useCase.resetContext(listOf(
            ChatMessage(role = MessageRole.User, text = "older"),
            ChatMessage(role = MessageRole.Assistant, text = "latest"),
        ))
        assertEquals(ContextResetResult.Success, result)
        assertEquals("First topic", repository.restoredSummary)
        assertEquals("Assistant: latest", repository.exchange)
        assertFalse(useCase.needsReset())
    }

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
    fun acceptedRestoreStillNeedsSpaceForTheNextTurn() = runTest {
        val messages = listOf(
            ChatMessage(role = MessageRole.User, text = "question"),
            ChatMessage(role = MessageRole.Assistant, text = "answer"),
        )
        val config = ChatConfig(fallbackSummaryCharLimit = 3)
        val repository = FakeInferenceRepository(resetResults = ArrayDeque(listOf(true, true)), fullResets = 1)
        val useCase = ManageContextUseCase(repository, config)
        assertEquals(ContextResetResult.Success, useCase.restore(messages))
        assertEquals(2, repository.resetCalls)
        assertEquals("User: que\nAssistant: ans", repository.exchange)
        assertFalse(useCase.needsReset())

        val full = FakeInferenceRepository(resetResults = ArrayDeque(listOf(true, true)), fullResets = 2)
        val blocked = ManageContextUseCase(full, config)
        assertEquals(ContextResetResult.Failure, blocked.restore(messages))
        assertEquals(2, full.resetCalls)
        assertTrue(blocked.needsReset())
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
    private val fullResets: Int = 0,
) : InferenceRepository {
    var resetCalls: Int = 0
    var transcript: String? = null
    var restoredSummary: String? = null
    var exchange: String? = null

    override suspend fun loadModel(request: LoadRequest): ModelLoadResult =
        ModelLoadResult.Success(contextSize = 0)

    override suspend fun unloadModel() = Unit
    override fun generateResponse(userPrompt: String): Flow<InferenceChunk> = emptyFlow()
    override fun cancelGeneration() = Unit
    override fun getContextUsed(): Int = 0
    override fun getContextLimit(): Int = 1
    override fun getStopReason(): Int = 0
    override fun isContextAboveThreshold(): Boolean = resetCalls in 1..fullResets
    override fun summarizeConversation(transcript: String): Flow<String> {
        this.transcript = transcript
        return summary
    }

    override suspend fun resetContextWithSummary(summary: String, lastExchange: String): Boolean {
        resetCalls++
        restoredSummary = summary
        exchange = lastExchange
        return resetResults.removeFirstOrNull() ?: false
    }

    override suspend fun resetContext() = Unit
    override fun getRuntimeConfigString(): String = ""
}
