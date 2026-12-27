package com.debanshu777.caraml.sdk.plugin.speech

import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.io.Closeable
import java.io.File

/** An owned CPU recognizer. Calls and release run serially on the speech worker. */
class SherpaDictationRecognizer(encoder: File, decoder: File, tokens: File) : Closeable {
    private var recognizer: OfflineRecognizer? = OfflineRecognizer(
        config = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                whisper = OfflineWhisperModelConfig(
                    encoder = modelPath(encoder),
                    decoder = modelPath(decoder),
                    language = "",
                ),
                tokens = modelPath(tokens),
                numThreads = 4,
            ),
        ),
    )

    fun transcribe(samplesAt16Khz: FloatArray): String {
        require(samplesAt16Khz.size in MIN_AUDIO_SAMPLES..WINDOW_SAMPLES)
        val session = checkNotNull(recognizer) { "The dictation recognizer is closed" }
        val stream = session.createStream()
        try {
            stream.acceptWaveform(samplesAt16Khz, SAMPLE_RATE_HZ)
            session.decode(stream)
            return session.getResult(stream).text
        } finally {
            stream.release()
        }
    }

    override fun close() {
        val session = recognizer ?: return
        recognizer = null
        session.release()
    }

    companion object {
        private const val SAMPLE_RATE_HZ = 16_000
        private const val MIN_AUDIO_SAMPLES = 3_200
        private const val WINDOW_SAMPLES = SAMPLE_RATE_HZ * 29

        private val available by lazy {
            try {
                Class.forName(OfflineRecognizer::class.java.name)
                true
            } catch (_: LinkageError) {
                false
            }
        }

        fun isAvailable(): Boolean = available

        private fun modelPath(file: File): String {
            require(file.isFile && file.canRead() && file.length() > 0) {
                "Missing or unreadable Whisper file ${file.name}"
            }
            return file.absolutePath
        }
    }
}
