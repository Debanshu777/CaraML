@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.debanshu777.caraml.core.speech

import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingInstallRepository
import com.debanshu777.caraml.core.download.OnboardingModelCatalog
import com.debanshu777.caraml.core.speech.bridge.caraml_audio_capture_create
import com.debanshu777.caraml.core.speech.bridge.caraml_audio_capture_start
import com.debanshu777.caraml.core.speech.bridge.caraml_audio_capture_stop
import com.debanshu777.caraml.core.speech.bridge.caraml_audio_free_samples
import com.debanshu777.caraml.core.speech.bridge.caraml_audio_player_create
import com.debanshu777.caraml.core.speech.bridge.caraml_audio_player_destroy
import com.debanshu777.caraml.core.speech.bridge.caraml_audio_player_is_playing
import com.debanshu777.caraml.core.speech.bridge.caraml_audio_player_pause
import com.debanshu777.caraml.core.speech.bridge.caraml_audio_player_resume
import com.debanshu777.caraml.core.speech.bridge.caraml_audio_player_stop
import com.debanshu777.caraml.core.speech.bridge.caraml_audio_request_microphone_permission
import com.debanshu777.caraml.core.speech.bridge.caraml_sherpa_create_kitten
import com.debanshu777.caraml.core.speech.bridge.caraml_sherpa_create_whisper
import com.debanshu777.caraml.core.speech.bridge.caraml_sherpa_destroy_kitten
import com.debanshu777.caraml.core.speech.bridge.caraml_sherpa_destroy_whisper
import com.debanshu777.caraml.core.speech.bridge.caraml_sherpa_free_samples
import com.debanshu777.caraml.core.speech.bridge.caraml_sherpa_free_string
import com.debanshu777.caraml.core.speech.bridge.caraml_sherpa_synthesize
import com.debanshu777.caraml.core.speech.bridge.caraml_sherpa_transcribe
import com.debanshu777.caraml.core.speech.bridge.caraml_sherpa_tts_sample_rate
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.cstr
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import platform.Foundation.NSFileManager
import kotlin.coroutines.resume

/** iOS local Whisper and Kitten engine backed by the pinned sherpa-onnx C API. */
class IosOfflineSpeechService(
    private val installations: OnboardingInstallRepository,
) : SpeechService {
    private val mutableState = MutableStateFlow<SpeechState>(SpeechState.Idle)
    override val state: StateFlow<SpeechState> = mutableState.asStateFlow()
    private val capture: COpaquePointer? = caraml_audio_capture_create()
    private val recordingStart = RecordingStart()
    override val isAvailable: Boolean get() = capture != null
    private val operationMutex = Mutex()
    private var player: COpaquePointer? = null
    private var currentMessageId: String? = null
    private var playbackGeneration = 0L
    private var cancelled = false

    override suspend fun ensureRecordingPermission(): Boolean = suspendCancellableCoroutine { continuation ->
        val reference = StableRef.create(continuation)
        caraml_audio_request_microphone_permission(
            staticCFunction { granted: Int, context: COpaquePointer? ->
                val callback = context!!.asStableRef<CancellableContinuation<Boolean>>()
                val result = callback.get()
                callback.dispose()
                if (result.isActive) result.resume(granted != 0)
            },
            reference.asCPointer(),
        )
    }

    override suspend fun startRecording() {
        if (mutableState.value == SpeechState.Recording || mutableState.value == SpeechState.Transcribing) return
        try {
            recordingStart.run(prepare = {
                check(isAvailable) { "Offline speech is unavailable" }
                ensureDictationAvailable()
                check(ensureRecordingPermission()) { "Microphone permission is required" }
            }) {
                stopPlayback()
                check(capture != null && caraml_audio_capture_start(capture) == 1) {
                    "Microphone capture could not be started"
                }
                cancelled = false
                mutableState.value = SpeechState.Recording
            }
        } catch (cancelled: CancellationException) {
            if (mutableState.value == SpeechState.Recording) cancelRecording()
            throw cancelled
        } catch (error: Exception) {
            mutableState.value = SpeechState.Error(error.message ?: "Dictation is unavailable")
        }
    }

    override suspend fun stopRecording(): String? {
        if (mutableState.value != SpeechState.Recording) return null
        mutableState.value = SpeechState.Transcribing
        return try {
            val samples = memScoped {
                val count = alloc<IntVar>()
                val data = caraml_audio_capture_stop(capture, count.ptr) ?: return@memScoped FloatArray(0)
                try {
                    FloatArray(count.value) { data[it] }
                } finally {
                    caraml_audio_free_samples(data)
                }
            }
            if (samples.size < MIN_SAMPLES) error("No speech was recorded")
            val text = try {
                withContext(Dispatchers.Default) { transcribe(samples) }.trim()
            } finally {
                samples.fill(0f)
            }
            if (cancelled) null else text.ifBlank { null }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            mutableState.value = SpeechState.Error(error.message ?: "Could not transcribe the recording")
            null
        } finally {
            if (mutableState.value == SpeechState.Transcribing) mutableState.value = SpeechState.Idle
        }
    }

    override fun cancelRecording() {
        recordingStart.cancel()
        cancelled = true
        if (mutableState.value == SpeechState.Recording) {
            memScoped {
                val count = alloc<IntVar>()
                val captured = caraml_audio_capture_stop(capture, count.ptr)
                if (captured != null) caraml_audio_free_samples(captured)
            }
        }
        if (mutableState.value == SpeechState.Recording || mutableState.value == SpeechState.Transcribing) {
            mutableState.value = SpeechState.Idle
        }
    }

    override suspend fun speak(messageId: String, text: String) {
        cancelRecording()
        stopPlayback()
        val generation = playbackGeneration
        operationMutex.withLock {
            if (generation != playbackGeneration) return
            mutableState.value = SpeechState.Preparing(messageId)
            try {
                val cleanText = normalizeForSpeech(text).take(MAX_SYNTHESIS_CHARACTERS)
                require(cleanText.isNotBlank()) { "There is no text to read aloud" }
                val root = requireNotNull(readAloudRoot()) { "Install the local read-aloud voice first" }
                if (generation != playbackGeneration) return
                val pcm = withContext(Dispatchers.Default) { synthesize(root, cleanText) }
                val created = try {
                    if (generation != playbackGeneration) return
                    pcm.samples.usePinned { pinned ->
                        caraml_audio_player_create(pinned.addressOf(0), pcm.samples.size, pcm.sampleRateHz)
                    }
                } finally {
                    pcm.samples.fill(0f)
                }
                check(created != null) { "Audio playback could not be started" }
                player = created
                currentMessageId = messageId
                mutableState.value = SpeechState.Playing(messageId)
                while (currentMessageId == messageId &&
                    (caraml_audio_player_is_playing(created) != 0 || mutableState.value is SpeechState.Paused)
                ) {
                    delay(150)
                }
                if (currentMessageId == messageId) mutableState.value = SpeechState.Idle
            } catch (cancelled: CancellationException) {
                stopPlayback()
                throw cancelled
            } catch (error: Exception) {
                if (generation == playbackGeneration) {
                    mutableState.value = SpeechState.Error(error.message ?: "Could not play the local voice")
                }
            } finally {
                if (player != null && currentMessageId == messageId) releasePlayer()
            }
        }
    }

    override fun pausePlayback() {
        val id = currentMessageId ?: return
        player?.let { caraml_audio_player_pause(it) }
        mutableState.value = SpeechState.Paused(id)
    }

    override fun resumePlayback() {
        val id = currentMessageId ?: return
        player?.let { caraml_audio_player_resume(it) }
        mutableState.value = SpeechState.Playing(id)
    }

    override fun stopPlayback() {
        playbackGeneration++
        player?.let { activePlayer ->
            caraml_audio_player_stop(activePlayer)
            caraml_audio_player_destroy(activePlayer)
        }
        player = null
        currentMessageId = null
        if (mutableState.value is SpeechState.Playing || mutableState.value is SpeechState.Paused ||
            mutableState.value is SpeechState.Preparing
        ) mutableState.value = SpeechState.Idle
    }

    private suspend fun ensureDictationAvailable() {
        check(dictationFiles() != null) { "Install the local dictation model first" }
    }

    private suspend fun dictationFiles(): Map<String, String>? {
        val installed = installations.installedAssets(OnboardingCapability.DICTATION) ?: return null
        val files = OnboardingModelCatalog.entry(OnboardingCapability.DICTATION).artifacts.associate { artifact ->
            val path = installed.files[artifact.path] ?: return null
            if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return null
            artifact.role to path
        }
        return files.takeIf { listOf("encoder", "decoder", "tokens").all(it::containsKey) }
    }

    private suspend fun readAloudRoot(): String? {
        val root = installations.installedAssets(OnboardingCapability.READ_ALOUD)?.rootPath ?: return null
        val entry = OnboardingModelCatalog.entry(OnboardingCapability.READ_ALOUD)
        if (entry.derivedFiles.any { artifact ->
                !NSFileManager.defaultManager.fileExistsAtPath("$root/${artifact.path}")
            }
        ) return null
        return root
    }

    private suspend fun transcribe(samples: FloatArray): String {
        val files = requireNotNull(dictationFiles()) { "Install the local dictation model first" }
        return memScoped {
            val recognizer = caraml_sherpa_create_whisper(
                files.getValue("encoder").cstr.ptr,
                files.getValue("decoder").cstr.ptr,
                files.getValue("tokens").cstr.ptr,
            ) ?: error("Whisper could not load the installed local model")
            try {
                transcribeRecording(samples) { window ->
                    val output = window.usePinned { pinned ->
                        caraml_sherpa_transcribe(recognizer, pinned.addressOf(0), window.size, SAMPLE_RATE_HZ)
                    } ?: error("Whisper could not transcribe the recording")
                    try {
                        output.toKString()
                    } finally {
                        caraml_sherpa_free_string(output)
                    }
                }
            } finally {
                caraml_sherpa_destroy_whisper(recognizer)
            }
        }
    }

    private suspend fun synthesize(root: String, text: String): SpeechPcm = memScoped {
        val model = "$root/model.int8.onnx"
        val voice = "$root/voices.bin"
        val tokens = "$root/tokens.txt"
        val lexicon = "$root/lexicon-en-us.txt"
        val tts = caraml_sherpa_create_kitten(model.cstr.ptr, voice.cstr.ptr, tokens.cstr.ptr, lexicon.cstr.ptr)
            ?: error("Kitten could not load the installed local voice")
        try {
            val sampleRate = caraml_sherpa_tts_sample_rate(tts)
            synthesizeKittenReply(text, maxDurationSeconds = 180) { passage ->
                memScoped {
                    val samplePointer = alloc<CPointerVar<FloatVar>>()
                    val sampleCount = alloc<IntVar>()
                    check(caraml_sherpa_synthesize(tts, passage.cstr.ptr, samplePointer.ptr, sampleCount.ptr) == 1) {
                        "Kitten could not synthesize this reply"
                    }
                    val data: CPointer<FloatVar> = samplePointer.value ?: error("Kitten returned no audio")
                    try {
                        SpeechPcm(sampleRate, FloatArray(sampleCount.value) { data[it] })
                    } finally {
                        caraml_sherpa_free_samples(data)
                    }
                }
            }
        } finally {
            caraml_sherpa_destroy_kitten(tts)
        }
    }

    private fun releasePlayer() {
        player?.let { caraml_audio_player_destroy(it) }
        player = null
        currentMessageId = null
    }

    private companion object {
        const val SAMPLE_RATE_HZ = 16_000
        const val MIN_SAMPLES = SAMPLE_RATE_HZ / 3
        const val MAX_SYNTHESIS_CHARACTERS = 4_000
    }
}
