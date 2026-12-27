package com.debanshu777.caraml.core.speech

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Whisper truncates streams around 30 seconds. Balance clips so the last one is never too short. */
suspend fun transcribeRecording(samples: FloatArray, decode: (FloatArray) -> String): String {
    val sampleRateHz = 16_000
    require(samples.size.toLong() in sampleRateHz.toLong() / 5..sampleRateHz.toLong() * 120) {
        "Record between 0.2 and 120 seconds"
    }
    val maxWindow = sampleRateHz * 29
    val windowCount = (samples.size + maxWindow - 1) / maxWindow
    val windowSize = (samples.size + windowCount - 1) / windowCount
    val transcripts = mutableListOf<String>()
    for (start in samples.indices step windowSize) {
        currentCoroutineContext().ensureActive()
        val window = samples.copyOfRange(start, minOf(start + windowSize, samples.size))
        try {
            val text = decode(window).trim()
            currentCoroutineContext().ensureActive()
            if (text.isNotEmpty()) transcripts += text
        } finally {
            window.fill(0f)
        }
    }
    return transcripts.joinToString(" ")
}
