package com.debanshu777.caraml.sdk.plugin.speech

import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKittenModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import java.io.Closeable
import java.io.File

/** An owned, CPU Kitten session. Calls and release run serially on the speech worker. */
class KittenVoice(directory: File) : Closeable {
    private var tts: OfflineTts? = OfflineTts(
        config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                kitten = OfflineTtsKittenModelConfig(
                    model = modelFile(directory, "model.int8.onnx"),
                    voices = modelFile(directory, "voices.bin"),
                    tokens = modelFile(directory, "tokens.txt"),
                    lexicon = modelFile(directory, "lexicon-en-us.txt"),
                ),
                numThreads = 2,
                provider = "cpu",
            ),
            maxNumSentences = 1,
        ),
    )

    val sampleRate: Int = checkNotNull(tts).sampleRate()

    fun synthesize(text: String): FloatArray {
        require(text.isNotBlank())
        val audio = checkNotNull(tts) { "The Kitten voice is closed" }.generate(text, sid = 1)
        check(audio.sampleRate == sampleRate) { "Unexpected Kitten sample rate" }
        return audio.samples
    }

    override fun close() {
        val session = tts ?: return
        tts = null
        session.release()
    }

    companion object {
        private val available by lazy {
            try {
                Class.forName(OfflineTts::class.java.name)
                true
            } catch (_: LinkageError) {
                false
            }
        }

        fun isAvailable(): Boolean = available

        private fun modelFile(directory: File, relativePath: String): String {
            val file = directory.resolve(relativePath)
            require(file.isFile && file.length() > 0) { "Missing Kitten file $relativePath" }
            return file.absolutePath
        }
    }
}
