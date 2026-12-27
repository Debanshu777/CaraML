package com.debanshu777.caraml.core.speech

import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WhisperDictationTest {
    @Test
    fun balancedWindowsPreserveEverySampleAndDiscardTemporaryBuffers() = runTest {
        for (count in listOf(3_200, 464_000, 464_001, 960_000, 1_920_000)) {
            val input = FloatArray(count) { it.toFloat() }
            var offset = 0
            val windows = mutableListOf<FloatArray>()
            val text = transcribeRecording(input) { clip ->
                assertTrue(clip.size in 3_200..464_000)
                assertEquals(offset.toFloat(), clip.first())
                offset += clip.size
                windows += clip
                " part${windows.size} "
            }
            assertEquals(count, offset)
            assertEquals((count + 463_999) / 464_000, windows.size)
            assertEquals((1..windows.size).joinToString(" ") { "part$it" }, text)
            assertTrue(windows.all { clip -> clip.all { it == 0f } })
            assertEquals((count - 1).toFloat(), input.last())
        }
    }

    @Test
    fun invalidDurationNeverStartsInference() = runTest {
        for (count in listOf(0, 3_199, 1_920_001)) {
            assertFailsWith<IllegalArgumentException> {
                transcribeRecording(FloatArray(count)) { error("Unexpected decode") }
            }
        }
    }

    @Test
    fun cancellationStopsAfterOneWindowAndErasesAudio() = runTest {
        val clips = mutableListOf<FloatArray>()
        val job = launch {
            transcribeRecording(FloatArray(960_000) { 1f }) {
                clips += it
                cancel()
                "discard"
            }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertTrue(clips.single().all { it == 0f })
    }

    @Test
    fun failureErasesAudio() = runTest {
        lateinit var clip: FloatArray
        assertFailsWith<IllegalStateException> {
            transcribeRecording(FloatArray(16_000) { 1f }) {
                clip = it
                error("decode failed")
            }
        }
        assertTrue(clip.all { it == 0f })
    }
}
