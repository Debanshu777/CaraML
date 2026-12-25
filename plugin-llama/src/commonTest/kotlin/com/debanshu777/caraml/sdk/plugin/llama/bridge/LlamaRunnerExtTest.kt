package com.debanshu777.caraml.sdk.plugin.llama.bridge

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LlamaRunnerExtTest {
    @Test
    fun fusedFlowReusesStorageWithoutReplayingInactiveChannels() = runTest {
        var index = 0
        var firstBuffer: Array<String?>? = null
        val chunks = fusedChunkFlow { deltas ->
            if (index == 0) firstBuffer = deltas
            check(deltas === firstBuffer && deltas.all { it == null })
            when (index++) {
                0 -> { deltas[0] = "draft"; 42L }
                1 -> 0L // The token is still an event while its UTF-8 bytes are incomplete.
                2 -> { deltas[1] = "content"; 31L }
                3 -> { deltas[0] = "\u0001"; deltas[1] = "\u0001final"; -1L }
                else -> error("read past terminal event")
            }
        }.toList()
        assertEquals(
            listOf(
                InferenceChunk("draft", "", nativeDecodeNanoseconds = 42L),
                InferenceChunk("", ""),
                InferenceChunk("", "content", nativeDecodeNanoseconds = 31L),
                InferenceChunk("", "final", reasoningResync = true, contentResync = true, isTokenEvent = false),
            ),
            chunks,
        )
    }

    @Test
    fun fusedFlowDistinguishesEmptyEndFromNativeFailure() = runTest {
        assertEquals(emptyList(), fusedChunkFlow { -1L }.toList())
        assertFailsWith<IllegalStateException> { fusedChunkFlow { -2L }.toList() }
    }

    @Test
    fun deltaFlow_emitsOnlyNewTextForEachNativeToken() = runTest {
        val tokens = ArrayDeque(listOf("a", "b", "c"))
        val reasoningDeltas = ArrayDeque(listOf("Th", "ink", ""))
        val contentDeltas = ArrayDeque(listOf("", "", "Hi"))
        val chunks = structuredChunkFlow(
            nextToken = { tokens.removeFirstOrNull() },
            reasoningDelta = { reasoningDeltas.removeFirstOrNull() ?: "" },
            contentDelta = { contentDeltas.removeFirstOrNull() ?: "" },
        ).toList()
        assertEquals(listOf("Th", "ink", ""), chunks.map { it.reasoningDelta })
        assertEquals(listOf("", "", "Hi"), chunks.map { it.contentDelta })
        assertEquals(listOf(false, false, false), chunks.map { it.reasoningResync })
        assertEquals(listOf(true, true, true), chunks.map { it.isTokenEvent })
    }

    @Test
    fun deltaFlow_marksResyncWithoutPassingSentinelToConsumers() = runTest {
        val tokens = ArrayDeque(listOf("a", "b"))
        // second reasoning delta starts with resync sentinel + new full text
        val reasoningDeltas = ArrayDeque(listOf("Thinking", "Think"))
        val contentDeltas = ArrayDeque(listOf("", "ing done"))
        val chunks = structuredChunkFlow(
            nextToken = { tokens.removeFirstOrNull() },
            reasoningDelta = { reasoningDeltas.removeFirstOrNull() ?: "" },
            contentDelta = { contentDeltas.removeFirstOrNull() ?: "" },
        ).toList()
        assertEquals("Think", chunks.last().reasoningDelta)
        assertEquals("ing done", chunks.last().contentDelta)
        assertEquals(true, chunks.last().reasoningResync)
        assertEquals(false, chunks.last().contentResync)
    }

    @Test
    fun deltaFlow_emitsFinalParserResyncAfterEndOfGeneration() = runTest {
        val tokens = ArrayDeque<String?>(listOf("a", null))
        val reasoningDeltas = ArrayDeque(listOf("draft", "\u0001final"))
        val contentDeltas = ArrayDeque(listOf("", "answer"))

        val chunks = structuredChunkFlow(
            nextToken = { tokens.removeFirstOrNull() },
            reasoningDelta = { reasoningDeltas.removeFirstOrNull() ?: "" },
            contentDelta = { contentDeltas.removeFirstOrNull() ?: "" },
        ).toList()

        assertEquals(2, chunks.size)
        assertEquals("final", chunks.last().reasoningDelta)
        assertEquals("answer", chunks.last().contentDelta)
        assertEquals(true, chunks.last().reasoningResync)
        assertEquals(false, chunks.last().isTokenEvent)
    }
}
