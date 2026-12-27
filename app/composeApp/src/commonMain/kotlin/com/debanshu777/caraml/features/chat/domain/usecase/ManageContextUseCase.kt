package com.debanshu777.caraml.features.chat.domain.usecase

import com.debanshu777.caraml.core.data.inference.InferenceRepository
import com.debanshu777.caraml.core.platform.AppLogger
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.domain.ChatConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

sealed interface ContextResetResult {
    data object Success : ContextResetResult
    data object Failure : ContextResetResult
}

class ManageContextUseCase(
    private val inferenceRepository: InferenceRepository,
    private val config: ChatConfig,
) {
    companion object {
        private const val TAG = "Inference"
        private const val REQUEST_CHARS = 768
        private const val ANSWER_CHARS = 1280
    }

    // A cancelled summary leaves a temporary native context even below the threshold.
    private var resetPending = false

    fun needsReset(): Boolean = resetPending || inferenceRepository.isContextAboveThreshold()

    /** A freshly loaded runner has no conversation. Restore only completed text exchanges. */
    suspend fun restore(messages: List<ChatMessage>): ContextResetResult {
        resetPending = true
        val exchanges = messages.asReversed().asSequence().windowed(2)
            .filter { (answer, question) ->
                question.role == MessageRole.User && answer.role == MessageRole.Assistant &&
                    answer.delivery != MessageDelivery.Error && answer.text.isNotBlank() &&
                    answer.imagePath == null && answer.videoFramePaths == null
            }
            .take(config.fallbackSummaryMessageCount / 2)
            .toList().asReversed()
        val recent = exchanges.joinToString("\n") { (answer, question) ->
            "User: ${question.text.excerpt(REQUEST_CHARS)}\nAssistant: ${answer.text.excerpt(ANSWER_CHARS)}"
        }
        // A runner can accept the transcript while leaving too little space for the next turn.
        var restored = if (exchanges.isEmpty()) inferenceRepository.resetContextWithSummary("", "")
            else install("", recent)
        // A smaller model may reject the previous model's context. Keep both sides of the
        // latest exchange and never silently replace a nonempty conversation with a blank one.
        if (!restored && exchanges.isNotEmpty() && config.fallbackSummaryCharLimit > 0) {
            val (answer, question) = exchanges.last()
            val limit = config.fallbackSummaryCharLimit
            val prompt = question.text.excerpt(limit)
            val reply = answer.text.excerpt(limit)
            val shorter = "User: $prompt\nAssistant: $reply"
            if (prompt.isNotBlank() && reply.isNotBlank() && shorter.length < recent.length) {
                restored = install("", shorter)
            }
        }
        resetPending = !restored
        return if (restored) ContextResetResult.Success else ContextResetResult.Failure
    }

    private fun String.excerpt(limit: Int): String = take(limit).dropLastWhile { it.isHighSurrogate() }

    // A continuation needs the request and where the answer left off.
    private fun ChatMessage.recentText(limit: Int): String =
        if (role == MessageRole.Assistant) text.takeLast(limit).dropWhile { it.isLowSurrogate() }
        else text.excerpt(limit)

    suspend fun resetContext(messages: List<ChatMessage>, continuing: Boolean = false): ContextResetResult {
        // Keep ownership of the reset flag on the caller. Build the transcript and
        // collect the entire summary on the worker, including token-only updates.
        resetPending = true
        val result = withContext(Dispatchers.IO) {
            val rebuilt = rebuildContext(messages, continuing)
            AppLogger.i(TAG) {
                "contextReset: result=$rebuilt, used=${inferenceRepository.getContextUsed()}/${inferenceRepository.getContextLimit()}"
            }
            rebuilt
        }
        resetPending = result != ContextResetResult.Success
        return result
    }

    private suspend fun rebuildContext(messages: List<ChatMessage>, continuing: Boolean): ContextResetResult {
        AppLogger.i(TAG) {
            "contextReset: used=${inferenceRepository.getContextUsed()}/${inferenceRepository.getContextLimit()}"
        }
        return try {
            val nonSystemMessages = messages.filter { it.role != MessageRole.System }
            if (nonSystemMessages.isEmpty()) {
                return if (inferenceRepository.resetContextWithSummary("", "")) {
                    ContextResetResult.Success
                } else {
                    ContextResetResult.Failure
                }
            }

            val latest = nonSystemMessages.takeLast(config.lastExchangeCount)
            // Even the very first answer can fill the window. Summarize it too if clipped.
            var clipped = false
            val exchange = latest.joinToString("\n") {
                val text = it.recentText(if (it.role == MessageRole.User) REQUEST_CHARS else ANSWER_CHARS)
                if (text.length < it.text.length) clipped = true
                "${it.role}: $text"
            }
            val older = nonSystemMessages.dropLast(latest.size)
            // Keep a live reply moving without running another generation to summarize it.
            // The exchange already contains the request and exact end of the answer.
            val summary = if (continuing) excerptSummary(older)
                else buildSummary(if (clipped) nonSystemMessages else older)
            if (install(summary, exchange)) return ContextResetResult.Success

            // The runner measures the actual template and tokens, including the system prompt.
            val shorter = latest.joinToString("\n") { "${it.role}: ${it.recentText(config.fallbackSummaryCharLimit)}" }
            if (summary.isBlank() && shorter == exchange) return ContextResetResult.Failure
            if (install("", shorter)) ContextResetResult.Success else ContextResetResult.Failure
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ContextResetResult.Failure
        }
    }

    private suspend fun install(summary: String, exchange: String): Boolean =
        inferenceRepository.resetContextWithSummary(summary, exchange) && !inferenceRepository.isContextAboveThreshold()

    private suspend fun buildSummary(messages: List<ChatMessage>): String {
        if (messages.isEmpty()) return ""
        val transcript = messages.joinToString("\n") { "${it.role}: ${it.text}" }
        val sb = StringBuilder()
        try {
            inferenceRepository.summarizeConversation(transcript).collect { sb.append(it) }
            if (sb.isNotBlank()) return sb.toString().trim()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A failed or empty model summary can still use bounded visible text.
        }
        return excerptSummary(messages)
    }

    private fun excerptSummary(messages: List<ChatMessage>): String {
        if (messages.isEmpty()) return ""
        val fallback = messages.takeLast(config.fallbackSummaryMessageCount)
            .joinToString("\n") { "${it.role}: ${it.text.excerpt(config.fallbackSummaryCharLimit)}" }
        return "Previous messages:\n$fallback"
    }
}
