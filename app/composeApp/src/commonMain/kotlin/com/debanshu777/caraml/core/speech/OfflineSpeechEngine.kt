package com.debanshu777.caraml.core.speech

/** Audio returned by a local synthesizer. Samples are mono, signed float PCM in [-1, 1]. */
data class SpeechPcm(val sampleRateHz: Int, val samples: FloatArray) {
    init {
        require(sampleRateHz in 8_000..96_000)
    }
}

/** Native model adapters are injected so model ownership stays in the speech engine layer. */
interface OfflineSpeechEngine {
    val isAvailable: Boolean
    suspend fun ensureDictationAvailable()
    suspend fun ensureReadAloudAvailable()
    suspend fun transcribe(samples: FloatArray, sampleRateHz: Int): String
    suspend fun synthesize(text: String, maxDurationSeconds: Int? = null): SpeechPcm
}
