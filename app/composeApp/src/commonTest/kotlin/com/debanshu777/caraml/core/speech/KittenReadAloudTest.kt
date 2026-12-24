package com.debanshu777.caraml.core.speech

import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class KittenReadAloudTest {
    @Test
    fun shortReplyKeepsItsAudioAndSeparatorsAloneDoNotReachSynthesis() = runTest {
        val calls = mutableListOf<String>()
        val engine = FakeVoice { text ->
            calls += text
            SpeechPcm(24_000, floatArrayOf(0.25f))
        }
        val audio = engine.speak("Hello, world!")
        assertContentEquals(floatArrayOf(0.25f), audio.samples)
        assertFailsWith<IllegalArgumentException> { engine.speak("---\n---") }
        assertEquals(listOf("Hello, world!"), calls)
    }

    @Test
    fun longCompoundAndPunctuationHeavyReplyStaysWithinVoiceBudget() = runTest {
        // These entries in the pinned lexicon expand to 7, 12 and 16 phones.
        val text = "w-xi-WWII!".repeat(20) + " " + List(70) { "w-xi-WWII!" }.joinToString(" ")
        val calls = mutableListOf<String>()
        val buffers = mutableListOf<FloatArray>()
        val audio = FakeVoice { passage ->
            calls += passage
            val units = Regex("w|xi|WWII|.").findAll(passage)
            val bound = units.sumOf { unit ->
                val phones = when (unit.value) {
                    "w" -> 7
                    "xi" -> 12
                    "WWII" -> 16
                    else -> 1
                }
                phones + 4
            }
            assertTrue(bound <= 400, "Passage exceeded the Kitten token budget")
            val pcm = floatArrayOf(calls.size.toFloat())
            buffers += pcm
            SpeechPcm(24_000, pcm)
        }.speak(text)

        assertTrue(calls.size > 1)
        assertEquals(text.replace(" ", ""), calls.joinToString("").replace(" ", ""))
        assertEquals(24_000, audio.sampleRateHz)
        assertContentEquals(FloatArray(calls.size) { (it + 1).toFloat() }, audio.samples)
        assertTrue(buffers.all { it.all { sample -> sample == 0f } })
    }

    @Test
    fun durationLimitStopsFurtherInferenceAndClearsPartialAudio() = runTest {
        val buffers = mutableListOf<FloatArray>()
        val engine = FakeVoice {
            val pcm = FloatArray(8_000) { 1f }
            buffers += pcm
            SpeechPcm(8_000, pcm)
        }
        assertFailsWith<IllegalArgumentException> {
            engine.speak("The moon reflects sunlight. ".repeat(40), maxDurationSeconds = 1)
        }
        assertEquals(2, buffers.size)
        assertTrue(buffers.all { it.all { sample -> sample == 0f } })
    }

    @Test
    fun cancellationDuringSynthesisDiscardsAllPartialAudio() = runTest {
        val buffers = mutableListOf<FloatArray>()
        val job = launch {
            FakeVoice {
                val pcm = floatArrayOf(1f)
                buffers += pcm
                if (buffers.size == 2) currentCoroutineContext().cancel()
                SpeechPcm(24_000, pcm)
            }.speak("The moon reflects sunlight. ".repeat(40))
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(2, buffers.size)
        assertTrue(buffers.all { it.all { sample -> sample == 0f } })
    }

    private class FakeVoice(val generate: suspend (String) -> SpeechPcm) {
        suspend fun speak(text: String, maxDurationSeconds: Int? = null) =
            synthesizeKittenReply(text, maxDurationSeconds, generate)
    }
}
