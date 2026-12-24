package com.debanshu777.caraml.core.speech

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/** Foreground Android capture and playback adapter. Speech inference is delegated to local runtimes. */
class AndroidOfflineSpeechService(
    context: Context,
    private val engine: OfflineSpeechEngine,
    private val maxRecordingSeconds: Int = MAX_RECORDING_SECONDS,
    private val onTrace: (String) -> Unit = {},
) : SpeechService {
    private val appContext = context.applicationContext
    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val speechMutex = Mutex()
    private val mutableState = MutableStateFlow<SpeechState>(SpeechState.Idle)
    override val state: StateFlow<SpeechState> = mutableState.asStateFlow()
    override val isAvailable: Boolean get() = engine.isAvailable

    private var recorder: AudioRecord? = null
    private var captureJob: Job? = null
    private var transcriptionJob: Job? = null
    private var captured = FloatArray(0)
    private var recordedSampleCount = 0
    private var captureFailure: String? = null
    private val captureActive = AtomicBoolean(false)
    private val playbackGeneration = AtomicLong(0)
    private var player: AudioTrack? = null
    private var playbackJob: Job? = null
    private var recordingOwnsMutex = false

    init {
        require(maxRecordingSeconds in 1..MAX_RECORDING_SECONDS)
    }

    override suspend fun ensureRecordingPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    override suspend fun startRecording() {
        try {
            check(isAvailable) { "Offline speech models are not ready" }
            engine.ensureDictationAvailable()
            check(ensureRecordingPermission()) { "Microphone permission is required" }
            check(mutableState.value !is SpeechState.Recording) { "Microphone capture is already active" }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            mutableState.value = SpeechState.Error(error.message ?: "Dictation is unavailable")
            return
        }
        stopPlayback()
        speechMutex.lock()
        if (mutableState.value is SpeechState.Recording || mutableState.value is SpeechState.Transcribing) {
            speechMutex.unlock()
            mutableState.value = SpeechState.Error("Another speech operation is still active")
            return
        }
        withContext(Dispatchers.IO) {
            var createdRecorder: AudioRecord? = null
            try {
                synchronized(lock) {
                    val minBufferBytes = AudioRecord.getMinBufferSize(
                        SAMPLE_RATE_HZ,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                    )
                    check(minBufferBytes > 0) { "This device cannot record 16 kHz mono audio" }
                    val audioRecord = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        SAMPLE_RATE_HZ,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        max(minBufferBytes, SAMPLE_RATE_HZ * 2 / 2),
                    )
                    createdRecorder = audioRecord
                    check(audioRecord.state == AudioRecord.STATE_INITIALIZED) {
                        "Microphone could not be initialized"
                    }
                    check(audioRecord.sampleRate == SAMPLE_RATE_HZ) {
                        "This device cannot record at 16 kHz"
                    }
                    captured.fill(0f)
                    captured = FloatArray(SAMPLE_RATE_HZ * maxRecordingSeconds)
                    recordedSampleCount = 0
                    captureFailure = null
                    recorder = audioRecord
                    recordingOwnsMutex = true
                    captureActive.set(true)
                    audioRecord.startRecording()
                    mutableState.value = SpeechState.Recording
                    captureJob = scope.launch { readAudio(audioRecord) }
                }
            } catch (error: Exception) {
                try {
                    createdRecorder?.stop()
                } catch (_: IllegalStateException) {
                    // Recorder was not started or has already stopped.
                } finally {
                    createdRecorder?.release()
                }
                synchronized(lock) {
                    if (recorder === createdRecorder) recorder = null
                    captureJob = null
                    captureActive.set(false)
                    captured.fill(0f)
                    captured = FloatArray(0)
                    recordedSampleCount = 0
                    recordingOwnsMutex = false
                }
                speechMutex.unlock()
                mutableState.value = SpeechState.Error(error.message ?: "Microphone could not be started")
            }
        }
    }

    override suspend fun stopRecording(): String? = coroutineScope {
        val job = currentCoroutineContext().job
        val activeRecorder: AudioRecord?
        val activeJob: Job?
        synchronized(lock) {
            activeRecorder = recorder
            activeJob = captureJob
            if (activeRecorder == null) return@coroutineScope null
            transcriptionJob = job
            mutableState.value = SpeechState.Transcribing
            captureActive.set(false)
            recorder = null
            captureJob = null
        }
        val recorderForStop = checkNotNull(activeRecorder)
        var audio = FloatArray(0)
        try {
            withContext(Dispatchers.IO + NonCancellable) {
                try {
                    recorderForStop.stop()
                } catch (_: IllegalStateException) {
                    // A concurrent device failure may have already stopped the recorder.
                } finally {
                    recorderForStop.release()
                }
                activeJob?.join()
            }
            job.ensureActive()
            onTrace("recording_stopped")
            captureFailure?.let { throw IllegalStateException(it) }
            audio = synchronized(lock) {
                captured.copyOf(recordedSampleCount).also {
                    captured.fill(0f)
                    captured = FloatArray(0)
                    recordedSampleCount = 0
                }
            }
            if (audio.size < MIN_AUDIO_SAMPLES) {
                audio.fill(0f)
                throw IllegalStateException("No speech was recorded")
            }
            val transcript = withContext(Dispatchers.IO) { engine.transcribe(audio, SAMPLE_RATE_HZ).trim() }
            mutableState.value = SpeechState.Idle
            onTrace("transcription_completed:${transcript.length}")
            transcript.ifBlank { null }.also { audio.fill(0f) }
        } catch (cancelled: CancellationException) {
            mutableState.value = SpeechState.Idle
            throw cancelled
        } catch (error: Exception) {
            mutableState.value = SpeechState.Error(error.message ?: "Could not transcribe the recording")
            null
        } finally {
            audio.fill(0f)
            synchronized(lock) {
                transcriptionJob = null
                captured.fill(0f)
                captured = FloatArray(0)
                recordedSampleCount = 0
                if (recordingOwnsMutex) {
                    recordingOwnsMutex = false
                    speechMutex.unlock()
                }
            }
            if (job.isCancelled) onTrace("transcription_cancelled")
        }
    }

    override fun cancelRecording() {
        val activeRecorder: AudioRecord?
        val activeJob: Job?
        synchronized(lock) {
            transcriptionJob?.cancel()
            activeRecorder = recorder
            activeJob = captureJob
            recorder = null
            captureJob = null
            captureActive.set(false)
            captured.fill(0f)
            captured = FloatArray(0)
            recordedSampleCount = 0
            captureFailure = null
            mutableState.value = SpeechState.Idle
        }
        if (activeRecorder == null && activeJob == null) return
        scope.launch {
            try {
                activeRecorder?.stop()
            } catch (_: IllegalStateException) {
                // The recorder is already stopped.
            } finally {
                activeRecorder?.release()
                activeJob?.cancelAndJoin()
                synchronized(lock) {
                    if (activeRecorder != null && recordingOwnsMutex) {
                        recordingOwnsMutex = false
                        speechMutex.unlock()
                    }
                }
            }
        }
    }

    override suspend fun speak(messageId: String, text: String) {
        check(isAvailable) { "Offline speech models are not ready" }
        val cleanText = text.trim().take(MAX_SYNTHESIS_CHARACTERS)
        require(cleanText.isNotEmpty()) { "There is no text to read aloud" }
        stopPlayback()
        val generation = playbackGeneration.get()
        speechMutex.lock()
        val ownerJob = currentCoroutineContext()[Job]
        synchronized(lock) { playbackJob = ownerJob }
        mutableState.value = SpeechState.Preparing(messageId)
        var pcm: SpeechPcm? = null
        var openedTrack: AudioTrack? = null
        try {
            withContext(Dispatchers.IO) {
                engine.ensureReadAloudAvailable()
                pcm = engine.synthesize(cleanText, MAX_READ_ALOUD_SECONDS)
                currentCoroutineContext().ensureActive()
                check(playbackGeneration.get() == generation) { "Playback was stopped" }
                val audio = checkNotNull(pcm)
                val minBuffer = AudioTrack.getMinBufferSize(
                    audio.sampleRateHz,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                )
                check(minBuffer > 0) { "This device cannot play the generated audio" }
                val audioTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(audio.sampleRateHz)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build(),
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(max(minBuffer, audio.sampleRateHz * 2 / 10))
                    .build()
                openedTrack = audioTrack
                synchronized(lock) { player = audioTrack }
                check(audioTrack.state == AudioTrack.STATE_INITIALIZED) { "Audio output could not be initialized" }
                synchronized(lock) {
                    check(playbackGeneration.get() == generation) { "Playback was stopped" }
                    audioTrack.play()
                    mutableState.value = SpeechState.Playing(messageId)
                }
                val buffer = ShortArray(1_600)
                var offset = 0
                while (offset < audio.samples.size) {
                    currentCoroutineContext().ensureActive()
                    check(playbackGeneration.get() == generation) { "Playback was stopped" }
                    awaitPlaybackResume(generation)
                    val count = minOf(buffer.size, audio.samples.size - offset)
                    for (index in 0 until count) {
                        buffer[index] = (audio.samples[offset + index].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                    }
                    var written = 0
                    while (written < count) {
                        currentCoroutineContext().ensureActive()
                        check(playbackGeneration.get() == generation) { "Playback was stopped" }
                        awaitPlaybackResume(generation)
                        val result = audioTrack.write(buffer, written, count - written, AudioTrack.WRITE_BLOCKING)
                        check(result > 0) { "Audio playback stopped unexpectedly" }
                        if (offset == 0 && written == 0) onTrace("first_audio_written")
                        written += result
                    }
                    offset += count
                }
                while (audioTrack.playbackHeadPosition < audio.samples.size) {
                    currentCoroutineContext().ensureActive()
                    check(playbackGeneration.get() == generation) { "Playback was stopped" }
                    awaitPlaybackResume(generation)
                    check(audioTrack.playState != AudioTrack.PLAYSTATE_STOPPED) { "Audio output was interrupted" }
                    kotlinx.coroutines.delay(20)
                }
            }
            onTrace("playback_finished")
            if (playbackGeneration.get() == generation) mutableState.value = SpeechState.Idle
        } catch (cancelled: CancellationException) {
            if (playbackGeneration.get() == generation) mutableState.value = SpeechState.Idle
            throw cancelled
        } catch (error: Exception) {
            if (playbackGeneration.get() == generation) {
                mutableState.value = SpeechState.Error(error.message ?: "Could not play this reply")
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                openedTrack?.let { track ->
                    releaseOwnedPlayer(track)
                    if (playbackGeneration.get() != generation) onTrace("playback_stopped")
                }
                pcm?.samples?.fill(0f)
            }
            synchronized(lock) {
                if (playbackJob === ownerJob) playbackJob = null
            }
            speechMutex.unlock()
        }
    }

    override fun pausePlayback() {
        synchronized(lock) {
            val activePlayer = player ?: return
            if (activePlayer.playState == AudioTrack.PLAYSTATE_PLAYING) {
                activePlayer.pause()
                val messageId = (mutableState.value as? SpeechState.Playing)?.messageId ?: return
                mutableState.value = SpeechState.Paused(messageId)
            }
        }
    }

    override fun resumePlayback() {
        synchronized(lock) {
            val activePlayer = player ?: return
            if (activePlayer.playState == AudioTrack.PLAYSTATE_PAUSED) {
                activePlayer.play()
                val messageId = (mutableState.value as? SpeechState.Paused)?.messageId ?: return
                mutableState.value = SpeechState.Playing(messageId)
            }
        }
    }

    override fun stopPlayback() {
        val oldJob = synchronized(lock) {
            playbackGeneration.incrementAndGet()
            // Pause a blocking write and discard its buffered audio. The worker owns release.
            player?.let { track ->
                try {
                    track.pause()
                    track.flush()
                } catch (_: IllegalStateException) {
                    // Playback may not have started yet.
                }
            }
            playbackJob
        }
        oldJob?.cancel()
        if (mutableState.value is SpeechState.Playing || mutableState.value is SpeechState.Paused ||
            mutableState.value is SpeechState.Preparing
        ) mutableState.value = SpeechState.Idle
    }

    private suspend fun awaitPlaybackResume(generation: Long) {
        while (mutableState.value is SpeechState.Paused) {
            currentCoroutineContext().ensureActive()
            check(playbackGeneration.get() == generation) { "Playback was stopped" }
            kotlinx.coroutines.delay(20)
        }
    }

    private fun releaseOwnedPlayer(audioTrack: AudioTrack) {
        val shouldRelease = synchronized(lock) {
            if (player === audioTrack) {
                player = null
                true
            } else false
        }
        if (shouldRelease) {
            try {
                audioTrack.stop()
            } catch (_: IllegalStateException) {
                // Stopped by an interruption.
            } finally {
                audioTrack.release()
            }
        }
    }

    private fun readAudio(audioRecord: AudioRecord) {
        val maxSamples = SAMPLE_RATE_HZ * maxRecordingSeconds
        val shortBuffer = ShortArray(READ_BUFFER_SAMPLES)
        try {
            while (captureActive.get()) {
                val read = audioRecord.read(shortBuffer, 0, shortBuffer.size, AudioRecord.READ_BLOCKING)
                if (read < 0) {
                    if (captureActive.get()) captureFailure = "Microphone input stopped unexpectedly"
                    break
                }
                if (read == 0) continue
                synchronized(lock) {
                    val remaining = maxSamples - recordedSampleCount
                    val append = minOf(read, remaining)
                    if (append > 0) {
                        for (index in 0 until append) captured[recordedSampleCount + index] = shortBuffer[index] / 32768f
                        recordedSampleCount += append
                    }
                    if (append < read || recordedSampleCount >= maxSamples) captureActive.set(false)
                }
            }
        } catch (error: RuntimeException) {
            if (captureActive.get()) captureFailure = error.message ?: "Microphone input failed"
        } finally {
            shortBuffer.fill(0)
        }
    }

    companion object {
        const val SAMPLE_RATE_HZ = 16_000
        const val MAX_RECORDING_SECONDS = 120
        private const val MAX_READ_ALOUD_SECONDS = 180
        const val MAX_SYNTHESIS_CHARACTERS = 2_000
        private const val READ_BUFFER_SAMPLES = 1_600
        private const val MIN_AUDIO_SAMPLES = SAMPLE_RATE_HZ / 5
    }
}
