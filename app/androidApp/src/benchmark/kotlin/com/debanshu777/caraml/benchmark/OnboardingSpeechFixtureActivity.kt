package com.debanshu777.caraml.benchmark

import android.os.Bundle
import android.os.SystemClock
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.debanshu777.caraml.core.download.OnboardingInstallRepository
import com.debanshu777.caraml.core.download.OnboardingArtifact
import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingModelCatalog
import com.debanshu777.caraml.core.speech.AndroidOnboardingSpeechEngine
import com.debanshu777.caraml.core.speech.SpeechPcm
import com.debanshu777.caraml.core.speech.synthesizeKittenReply
import com.debanshu777.caraml.core.speech.transcribeRecording
import com.debanshu777.caraml.sdk.plugin.onnx.createOnnxTextRuntime
import com.debanshu777.caraml.sdk.plugin.llama.bridge.LlamaRunner
import com.debanshu777.caraml.sdk.plugin.llama.bridge.NativeRunnerConfig
import com.debanshu777.caraml.sdk.plugin.speech.KittenVoice
import com.debanshu777.caraml.sdk.plugin.speech.SherpaDictationRecognizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.koin.mp.KoinPlatform
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/** Runs the installed speech runtimes with a known audio buffer inside the benchmark APK. */
class OnboardingSpeechFixtureActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val status = TextView(this).apply { text = "Running onboarding speech fixture" }
        setContentView(status)
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) { measure() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                JSONObject().put("error", error.message ?: error.javaClass.simpleName)
            }
            status.text = result.toString()
            status.contentDescription = "onboarding-speech-fixture-result"
        }
    }

    private suspend fun measure(): JSONObject {
        val source = File(requireNotNull(getExternalFilesDir(null)), "onboarding-fixture.pcm")
        val length = source.length()
        require(length in 6400L..(16000L * 2 * 30) && length % 2L == 0L) { "Invalid onboarding fixture length" }
        val bytes = ByteArray(length.toInt())
        DataInputStream(source.inputStream()).use { it.readFully(bytes) }
        val shorts = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val samples = FloatArray(shorts.remaining()) { shorts.get() / 32768f }
        val localModels = intent.getBooleanExtra("localModels", false)
        val modelRoot = source.parentFile!!.resolve("onboarding-models-fixture")
        val modelFiles = if (localModels) verifyLocalModels(modelRoot) else null
        val engine = if (localModels) null else {
            AndroidOnboardingSpeechEngine(KoinPlatform.getKoin().get<OnboardingInstallRepository>())
                .also { check(it.isAvailable) { "Onboarding speech runtimes are unavailable" } }
        }
        val gguf = modelFiles?.get(OnboardingModelCatalog.entry(OnboardingCapability.CHAT).primaryArtifact.path)
        val chat = gguf?.let(::measureChat)
        val textRuntimeVersion = createOnnxTextRuntime().engineVersion
        val transcribeStarted = SystemClock.elapsedRealtime()
        val transcript = if (engine != null) engine.transcribe(samples, 16000) else {
            val artifacts = OnboardingModelCatalog.entry(OnboardingCapability.DICTATION).artifacts
            val files = artifacts.associate { it.role to checkNotNull(modelFiles?.get(it.path)) }
            SherpaDictationRecognizer(files.getValue("encoder"), files.getValue("decoder"), files.getValue("tokens")).use {
                transcribeRecording(samples, it::transcribe)
            }
        }
        val transcriptionMs = SystemClock.elapsedRealtime() - transcribeStarted
        check(transcript.isNotBlank()) { "The audio fixture returned an empty transcript" }
        val synthesizeStarted = SystemClock.elapsedRealtime()
        val phrase = "The Moon reflects sunlight. Its surface contains many craters."
        val text = if (intent.getBooleanExtra("longReadAloud", false)) {
            List(12) { "- $phrase" }.joinToString("\n")
        } else phrase
        val voice = if (engine != null) engine.synthesize(text) else {
            KittenVoice(modelRoot).use { voice ->
                synthesizeKittenReply(text) { passage ->
                    SpeechPcm(voice.sampleRate, voice.synthesize(passage))
                }
            }
        }
        val synthesisMs = SystemClock.elapsedRealtime() - synthesizeStarted
        check(voice.samples.isNotEmpty() && voice.samples.all(Float::isFinite) &&
            voice.samples.any { kotlin.math.abs(it) > 0.001f }) { "Kitten returned invalid or silent samples" }
        return JSONObject()
            .put("manifestVersion", OnboardingModelCatalog.VERSION)
            .put("textRuntimeVersion", textRuntimeVersion)
            .put("synthesisCharacters", text.length)
            .put("transcript", transcript)
            .put("transcriptionMs", transcriptionMs)
            .put("synthesisMs", synthesisMs)
            .put("sampleRateHz", voice.sampleRateHz)
            .put("sampleCount", voice.samples.size)
            .put("localModels", localModels)
            .put("chat", chat)
    }

    private fun verifyLocalModels(root: File): Map<String, File> =
        OnboardingModelCatalog.entries.flatMap { entry ->
            if (entry.capability == OnboardingCapability.READ_ALOUD) entry.derivedFiles else entry.artifacts
        }.associate { artifact -> artifact.path to verifyFixture(root, artifact) }

    private fun verifyFixture(root: File, artifact: OnboardingArtifact): File {
        val file = root.resolve(artifact.path)
        check(file.isFile && file.canonicalFile.parentFile == root.canonicalFile &&
            file.length() == artifact.sizeBytes) { "Invalid local fixture ${artifact.path}" }
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(128 * 1024)
            var count = input.read(buffer)
            while (count > 0) {
                digest.update(buffer, 0, count)
                count = input.read(buffer)
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        check(hash == artifact.sha256) { "Local fixture SHA-256 mismatch for ${artifact.path}" }
        return file
    }

    private fun measureChat(gguf: File): JSONObject {
        val runtime = LlamaRunner()
        val started = SystemClock.elapsedRealtimeNanos()
        try {
            runtime.initialize(applicationInfo.nativeLibraryDir)
            check(runtime.loadModel(gguf.absolutePath, NativeRunnerConfig(
                nCtx = 2048, nThreads = 4, nThreadsBatch = 4,
                nBatch = 256, nUbatch = 64, nGpuLayers = 0,
                temperature = 0f, offloadKqv = false, autoFit = false,
            ))) { "Onboarding GGUF did not load" }
            val loadMs = (SystemClock.elapsedRealtimeNanos() - started) / 1e6
            val prompt = "Reply with just the number. What is two plus three?"
            val timings = (0..1).map { pass ->
                runtime.clearContext()
                check(runtime.processSystemPrompt("You are a helpful assistant.") == 0)
                val send = SystemClock.elapsedRealtimeNanos()
                check(runtime.processUserPrompt(prompt, 32) == 0)
                var firstTokenMs: Double? = null
                val reply = StringBuilder()
                try {
                    for (index in 0 until 32) {
                        val token = runtime.nextToken() ?: break
                        if (firstTokenMs == null) firstTokenMs = (SystemClock.elapsedRealtimeNanos() - send) / 1e6
                        reply.append(token)
                    }
                } finally {
                    runtime.finalizeGeneration()
                }
                check(firstTokenMs != null && reply.isNotBlank()) { "Onboarding GGUF produced no tokens" }
                JSONObject().put("pass", pass).put("firstTokenMs", firstTokenMs)
                    .put("reply", reply.toString().trim())
            }
            return JSONObject().put("loadMs", loadMs).put("prompt", prompt)
                .put("turns", org.json.JSONArray(timings))
        } finally {
            runtime.unloadModel()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
