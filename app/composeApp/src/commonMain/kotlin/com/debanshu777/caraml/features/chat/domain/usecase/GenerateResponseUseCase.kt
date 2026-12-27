package com.debanshu777.caraml.features.chat.domain.usecase

import com.debanshu777.caraml.core.data.inference.InferenceRepository
import com.debanshu777.caraml.core.data.inference.PromptContextFullException
import com.debanshu777.caraml.core.benchmark.BenchmarkUtils
import com.debanshu777.caraml.core.platform.AppLogger
import com.debanshu777.caraml.core.recommendation.InferenceObservationRecorder
import com.debanshu777.caraml.core.recommendation.MeasuredResult
import com.debanshu777.caraml.core.recommendation.ObservationOutcome
import com.debanshu777.caraml.features.chat.data.InferenceMetrics
import com.debanshu777.caraml.features.chat.data.LiveGenerationStats
import com.debanshu777.caraml.features.chat.data.TokenTimer
import com.debanshu777.caraml.sdk.plugin.llama.bridge.StopReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlin.time.TimeSource

data class GenerationResult(
    val metrics: InferenceMetrics?,
    val stopReason: Int,
    val nativeDecodeNanoseconds: Long = 0L,
)

class GenerateResponseUseCase(
    private val inferenceRepository: InferenceRepository,
    private val observationRecorder: InferenceObservationRecorder? = null,
) {
    companion object {
        private const val TAG = "Inference"
        private const val UI_UPDATE_INTERVAL_MS = 50L
        private const val MAX_CONTINUATIONS = 2
        private const val CONTINUE_PROMPT =
            "Continue the unfinished answer from the exact point it stopped. Write only the next part, without repeating or introducing it."
    }

    private fun stopReasonLabel(code: Int): String = when (code) {
        StopReason.EOG -> "EOG"
        StopReason.MAX_TOKENS -> "MAX_TOKENS"
        StopReason.CONTEXT_FULL -> "CONTEXT_FULL"
        StopReason.CANCELLED -> "CANCELLED"
        StopReason.ERROR -> "ERROR"
        else -> "NONE"
    }

    suspend operator fun invoke(
        userPrompt: String,
        compact: (suspend (answer: String) -> Boolean)? = null,
        onToken: (thinking: String, output: String, liveStats: LiveGenerationStats) -> Unit,
    ): GenerationResult {
        var answer = ""
        var thoughts = ""
        var result = segment(userPrompt) { reasoning, text, stats ->
            thoughts = reasoning
            answer = text
            onToken(reasoning, text, stats)
        }
        if (compact == null) return result

        // Each decode has its own parser and timing. Only the visible reply spans windows.
        var intervals = ((result.metrics?.tokenCount ?: 0) - 1).coerceAtLeast(0)
        repeat(MAX_CONTINUATIONS) {
            if (result.stopReason != StopReason.CONTEXT_FULL || answer.isBlank()) return result
            currentCoroutineContext().ensureActive()
            if (!compact(answer)) return result
            currentCoroutineContext().ensureActive()
            val prefix = answer
            val priorThoughts = thoughts
            val prior = result.metrics
            val next = try {
                segment(CONTINUE_PROMPT) { reasoning, text, stats ->
                    answer = prefix.joinContinuation(text)
                    thoughts = priorThoughts.joinContinuation(reasoning)
                    onToken(thoughts, answer, stats.copy(outputTokenCount = (prior?.tokenCount ?: 0) + stats.outputTokenCount))
                }
            } catch (_: PromptContextFullException) {
                // The original prompt has already produced text. Never retry it as a rejected prefill.
                return result
            }
            val metrics = next.metrics?.let { part ->
                intervals += part.tokenCount - 1
                val elapsed = (prior?.generationTimeMs ?: 0L) + part.generationTimeMs
                InferenceMetrics(
                    tpotMs = if (intervals > 0) elapsed.toDouble() / intervals else 0.0,
                    tokenCount = (prior?.tokenCount ?: 0) + part.tokenCount,
                    generationTimeMs = elapsed,
                )
            } ?: prior
            result = next.copy(
                metrics = metrics,
                nativeDecodeNanoseconds = result.nativeDecodeNanoseconds + next.nativeDecodeNanoseconds,
            )
            if (answer == prefix && next.stopReason != StopReason.ERROR && next.stopReason != StopReason.CANCELLED) {
                return result.copy(stopReason = StopReason.CONTEXT_FULL)
            }
        }
        return result
    }

    private fun String.joinContinuation(part: String): String = when {
        part.isBlank() -> this
        part.startsWith(this) -> part
        isEmpty() || last().isWhitespace() || part.first().isWhitespace() || part.first() in ".,;:!?)]}" -> this + part
        else -> "$this $part"
    }

    private suspend fun segment(
        userPrompt: String,
        onToken: (thinking: String, output: String, liveStats: LiveGenerationStats) -> Unit,
    ): GenerationResult {
        val observation = inferenceRepository.currentGenerationObservation()
        val recorder = observationRecorder
        if (observation == null || recorder == null) return generate(userPrompt, onToken)
        return recorder.measureGeneration(observation.key, observation.prediction) {
            val result = generate(userPrompt, onToken)
            val completedUnits = result.metrics?.tokenCount
                ?.takeIf { result.stopReason != StopReason.CANCELLED && result.stopReason != StopReason.ERROR }
                ?: 0
            MeasuredResult(
                value = result,
                completedUnits = completedUnits,
                outcome = ObservationOutcome.SUCCESS,
                performanceElapsedNanoseconds = result.nativeDecodeNanoseconds,
            )
        }
    }

    private suspend fun generate(
        userPrompt: String,
        onToken: (thinking: String, output: String, liveStats: LiveGenerationStats) -> Unit,
    ): GenerationResult {
        val contextLimit = inferenceRepository.getContextLimit()
        val timer = TokenTimer()
        val benchMode = BenchmarkUtils.benchmarkMode
        val detailedTimer = if (benchMode) BenchmarkUtils.DetailedTokenTimer() else null
        val accumulator = InferenceTextAccumulator(UI_UPDATE_INTERVAL_MS)
        val generationStart = TimeSource.Monotonic.markNow()
        var firstToken = true
        var nativeDecodeNanoseconds = 0L

        detailedTimer?.startPrefill()

        fun liveStats(): LiveGenerationStats {
            val (tokenCount, tokensPerSecond) = timer.buildLiveMetrics()
            return LiveGenerationStats(
                contextUsed = inferenceRepository.getContextUsed(),
                contextLimit = contextLimit,
                outputTokenCount = tokenCount,
                tokensPerSecond = tokensPerSecond,
            )
        }

        // Count every token on IO. Only a due snapshot and its matching metrics
        // cross the dispatcher boundary, even if the caller is busy rendering.
        inferenceRepository.generateResponse(userPrompt)
            .mapNotNull { chunk ->
                if (chunk.isTokenEvent) {
                    nativeDecodeNanoseconds = if (
                        chunk.nativeDecodeNanoseconds > Long.MAX_VALUE - nativeDecodeNanoseconds
                    ) Long.MAX_VALUE else nativeDecodeNanoseconds + chunk.nativeDecodeNanoseconds
                    timer.onToken()
                    if (detailedTimer != null) {
                        if (firstToken) {
                            detailedTimer.onFirstToken()
                            firstToken = false
                        } else {
                            detailedTimer.onToken()
                        }
                    }
                }
                accumulator.apply(chunk)
                accumulator.snapshotIfDue(generationStart.elapsedNow().inWholeMilliseconds)
                    ?.let { it to liveStats() }
            }
            .flowOn(Dispatchers.IO)
            .collect { (snapshot, stats) ->
                onToken(snapshot.reasoning, snapshot.content, stats)
            }

        accumulator.finalSnapshot()?.let { onToken(it.reasoning, it.content, liveStats()) }

        val metrics = timer.buildMetrics()
        val stopReason = inferenceRepository.getStopReason()
        val tps = metrics?.tokensPerSecond ?: 0.0
        val tpsRounded = kotlin.math.round(tps * 10.0) / 10.0
        val contextUsage = "${inferenceRepository.getContextUsed()}/${inferenceRepository.getContextLimit()}"
        AppLogger.i(TAG) {
            "complete: tokens=${metrics?.tokenCount ?: 0}, " +
            "tps=$tpsRounded, context=$contextUsage, " +
            "elapsed=${metrics?.generationTimeMs ?: 0}ms, stop=${stopReasonLabel(stopReason)}"
        }

        if (benchMode) {
            val detail = detailedTimer?.buildDetailedMetrics()
            BenchmarkUtils.logBenchmarkResult(
                metrics = metrics,
                contextUsage = contextUsage,
                runtimeConfig = inferenceRepository.getRuntimeConfigString(),
                notes = detail?.summary() ?: "",
            )
        }

        return GenerationResult(
            metrics = metrics,
            stopReason = stopReason,
            nativeDecodeNanoseconds = nativeDecodeNanoseconds,
        )
    }
}
