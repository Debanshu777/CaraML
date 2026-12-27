package com.debanshu777.caraml.features.chat.domain.usecase

import com.debanshu777.caraml.core.data.inference.InferenceRepository
import com.debanshu777.caraml.core.recommendation.LoadRequest
import com.debanshu777.caraml.sdk.plugin.llama.bridge.InferenceChunk
import com.debanshu777.caraml.sdk.plugin.llama.bridge.StopReason
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class GenerateResponseUseCaseTest {
    @Test
    fun samplesUsageDuringDecodeAndDeliversOnlyVisibleSnapshotsOnTheCaller() = runTest {
        val caller = Thread.currentThread()
        val repository = BurstRepository()
        val updates = mutableListOf<Triple<String, String, Int>>()

        val result = GenerateResponseUseCase(repository)("question") { reasoning, text, stats ->
            assertSame(caller, Thread.currentThread())
            assertEquals(20 + stats.outputTokenCount, stats.contextUsed)
            assertEquals(4096, stats.contextLimit)
            updates += Triple(reasoning, text, stats.outputTokenCount)
        }

        assertNotSame(caller, repository.firstSample)
        assertEquals(listOf(Triple("thinking", "", 1), Triple("thinking", "answer", 257)), updates)
        assertEquals(257, result.metrics?.tokenCount)
        assertEquals(257 * 3L, result.nativeDecodeNanoseconds)
        assertEquals(StopReason.EOG, result.stopReason)
    }

    private class BurstRepository : InferenceRepository {
        lateinit var firstSample: Thread
        private var used = 20

        override fun generateResponse(userPrompt: String) = flow {
            used++
            emit(InferenceChunk("thinking", "", nativeDecodeNanoseconds = 3))
            // Native tokens can advance context without producing visible parser text.
            repeat(256) {
                used++
                emit(InferenceChunk("", "", nativeDecodeNanoseconds = 3))
            }
            emit(InferenceChunk("", "answer", isTokenEvent = false))
        }

        override fun getContextUsed(): Int {
            if (!::firstSample.isInitialized) firstSample = Thread.currentThread()
            return used
        }

        override fun getContextLimit() = 4096
        override fun getStopReason() = StopReason.EOG
        override fun getRuntimeConfigString() = ""
        override suspend fun loadModel(request: LoadRequest) = error("No model required")
        override suspend fun unloadModel() = Unit
        override fun cancelGeneration() = Unit
        override fun isContextAboveThreshold() = false
        override fun summarizeConversation(transcript: String) = emptyFlow<String>()
        override suspend fun resetContextWithSummary(summary: String, lastExchange: String) = false
        override suspend fun resetContext() = Unit
    }
}
