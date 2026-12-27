package com.debanshu777.caraml.core.speech

import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingInstallRepository
import com.debanshu777.caraml.core.download.OnboardingModelCatalog
import com.debanshu777.caraml.sdk.plugin.speech.KittenVoice
import com.debanshu777.caraml.sdk.plugin.speech.SherpaDictationRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/** Resolves verified onboarding bundles and opens local speech sessions on demand. */
class AndroidOnboardingSpeechEngine(
    private val installations: OnboardingInstallRepository,
) : OfflineSpeechEngine {
    override val isAvailable: Boolean
        get() = SherpaDictationRecognizer.isAvailable() || KittenVoice.isAvailable()

    override suspend fun ensureDictationAvailable() {
        check(dictationFiles() != null) { "Install the local dictation model first" }
    }

    override suspend fun ensureReadAloudAvailable() {
        val root = readAloudRoot()
        check(root != null && hasKittenFiles(root)) { "Install the local read-aloud voice first" }
    }

    override suspend fun transcribe(samples: FloatArray, sampleRateHz: Int): String = withContext(Dispatchers.IO) {
        require(sampleRateHz == AndroidOfflineSpeechService.SAMPLE_RATE_HZ) {
            "Dictation requires 16 kHz mono audio"
        }
        val files = requireNotNull(dictationFiles()) { "Install the local dictation model first" }
        val context = currentCoroutineContext()
        context.ensureActive()
        SherpaDictationRecognizer(files.getValue("encoder"), files.getValue("decoder"), files.getValue("tokens")).use { session ->
            transcribeRecording(samples, session::transcribe)
        }
    }

    override suspend fun synthesize(text: String, maxDurationSeconds: Int?): SpeechPcm = withContext(Dispatchers.IO) {
        val root = requireNotNull(readAloudRoot()) { "Install the local read-aloud voice first" }
        require(hasKittenFiles(root)) { "The installed read-aloud bundle is incomplete" }
        KittenVoice(root).use { voice ->
            synthesizeKittenReply(normalizeForSpeech(text), maxDurationSeconds) { passage ->
                SpeechPcm(voice.sampleRate, voice.synthesize(passage))
            }
        }
    }

    private suspend fun dictationFiles(): Map<String, File>? {
        val installed = installations.installedAssets(OnboardingCapability.DICTATION) ?: return null
        return OnboardingModelCatalog.entry(OnboardingCapability.DICTATION).artifacts.associate { artifact ->
            val file = installed.files[artifact.path]?.let(::File) ?: return null
            if (!file.isFile || !file.canRead() || file.length() != artifact.sizeBytes) return null
            artifact.role to file
        }
    }

    private suspend fun readAloudRoot(): File? = installations
        .installedAssets(OnboardingCapability.READ_ALOUD)
        ?.rootPath
        ?.let(::File)

    private fun hasKittenFiles(root: File): Boolean = root.resolve("model.int8.onnx").let {
        it.isFile && it.length() > 0
    } && root.resolve("voices.bin").let { it.isFile && it.length() > 0 } &&
        root.resolve("tokens.txt").let { it.isFile && it.length() > 0 } &&
        root.resolve("lexicon-en-us.txt").let { it.isFile && it.length() > 0 }
}
