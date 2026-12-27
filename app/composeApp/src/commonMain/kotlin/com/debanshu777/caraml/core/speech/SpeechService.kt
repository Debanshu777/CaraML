package com.debanshu777.caraml.core.speech

import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.job

/** Cancel microphone setup even before the platform has a recorder to stop. */
internal class RecordingStart {
    private val pending = MutableStateFlow<Job?>(null)

    suspend fun run(prepare: suspend () -> Unit, capture: suspend () -> Unit) = coroutineScope {
        val job = coroutineContext.job
        if (!pending.compareAndSet(null, job)) return@coroutineScope
        try {
            prepare()
            job.ensureActive()
            capture()
        } finally {
            pending.compareAndSet(job, null)
        }
    }

    fun cancel() {
        pending.value?.cancel()
    }
}

/** Runtime state for foreground dictation and local read-aloud. */
sealed interface SpeechState {
    data object Idle : SpeechState
    data object Recording : SpeechState
    data object Transcribing : SpeechState
    data class Preparing(val messageId: String) : SpeechState
    data class Playing(val messageId: String) : SpeechState
    data class Paused(val messageId: String) : SpeechState
    data class Error(val message: String, val recoverable: Boolean = true) : SpeechState
}

/** Platform speech adapter. Implementations must report unavailable until the required local runtime and assets exist. */
interface SpeechService {
    val state: StateFlow<SpeechState>
    val isAvailable: Boolean

    /** Returns true only after the platform grants microphone access. */
    suspend fun ensureRecordingPermission(): Boolean

    /** Starts foreground microphone capture. Permission is requested by the platform UI when needed. */
    suspend fun startRecording()

    /** Stops capture, transcribes the captured audio locally, and returns the final transcript. */
    suspend fun stopRecording(): String?

    /** Discards any recording or transcription in progress. */
    fun cancelRecording()

    /** Synthesizes and plays this reply locally, replacing any active speech operation. */
    suspend fun speak(messageId: String, text: String)

    fun pausePlayback()
    fun resumePlayback()
    fun stopPlayback()
}

/** Used on platforms where the packaged offline runtimes are not available. */
class UnavailableSpeechService(
    private val reason: String = "Offline speech is not supported on this platform",
) : SpeechService {
    private val mutableState = MutableStateFlow<SpeechState>(SpeechState.Idle)
    override val state: StateFlow<SpeechState> = mutableState
    override val isAvailable: Boolean = false

    override suspend fun startRecording() = unavailable()
    override suspend fun ensureRecordingPermission(): Boolean = false
    override suspend fun stopRecording(): String? = null
    override fun cancelRecording() = Unit
    override suspend fun speak(messageId: String, text: String) = unavailable()
    override fun pausePlayback() = Unit
    override fun resumePlayback() = Unit
    override fun stopPlayback() = Unit

    private fun unavailable(): Nothing = error(reason)
}
