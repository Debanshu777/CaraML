package com.debanshu777.caraml.features.chat.domain.usecase

import com.debanshu777.caraml.core.data.inference.InferenceRepository
import com.debanshu777.caraml.core.platform.AppLogger
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.domain.ChatConfig
import kotlinx.coroutines.CancellationException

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
            "User: ${question.text.excerpt(768)}\nAssistant: ${answer.text.excerpt(1280)}"
        }
        var restored = inferenceRepository.resetContextWithSummary("", recent)
        // A smaller model may reject the previous model's context. Keep both sides of the
        // latest exchange and never silently replace a nonempty conversation with a blank one.
        if (!restored && exchanges.isNotEmpty() && config.fallbackSummaryCharLimit > 0) {
            val (answer, question) = exchanges.last()
            val limit = config.fallbackSummaryCharLimit
            val prompt = question.text.excerpt(limit)
            val reply = answer.text.excerpt(limit)
            val shorter = "User: $prompt\nAssistant: $reply"
            if (prompt.isNotBlank() && reply.isNotBlank() && shorter.length < recent.length) {
                restored = inferenceRepository.resetContextWithSummary("", shorter)
            }
        }
        resetPending = !restored
        return if (restored) ContextResetResult.Success else ContextResetResult.Failure
    }

    private fun String.excerpt(limit: Int): String = take(limit).dropLastWhile { it.isHighSurrogate() }

    suspend fun resetContext(messages: List<ChatMessage>): ContextResetResult {
        AppLogger.i(TAG) {
            "contextReset: used=${inferenceRepository.getContextUsed()}/${inferenceRepository.getContextLimit()}"
        }
        resetPending = true
        val result = try {
            val nonSystemMessages = messages.filter { it.role != MessageRole.System }
            if (nonSystemMessages.isEmpty()) {
                return if (inferenceRepository.resetContextWithSummary("", "")) {
                    resetPending = false
                    ContextResetResult.Success
                } else {
                    ContextResetResult.Failure
                }
            }

            val lastExchange = nonSystemMessages
                .takeLast(config.lastExchangeCount)
                .joinToString("\n") { "${it.role}: ${it.text}" }

            val olderMessages = nonSystemMessages.dropLast(config.lastExchangeCount)
            val summary = buildSummary(olderMessages)

            val resetOk = inferenceRepository.resetContextWithSummary(summary, lastExchange)
            when {
                resetOk -> ContextResetResult.Success
                inferenceRepository.resetContextWithSummary("", lastExchange) -> ContextResetResult.Success
                else -> ContextResetResult.Failure
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            val cleared = try {
                inferenceRepository.resetContextWithSummary("", "")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (cleared) ContextResetResult.Success else ContextResetResult.Failure
        }
        resetPending = result != ContextResetResult.Success
        return result
    }

    private suspend fun buildSummary(messages: List<ChatMessage>): String {
        if (messages.isEmpty()) return ""
        val transcript = messages.joinToString("\n") { "${it.role}: ${it.text}" }
        val sb = StringBuilder()
        try {
            inferenceRepository.summarizeConversation(transcript).collect { sb.append(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            val fallback = messages
                .takeLast(config.fallbackSummaryMessageCount)
                .joinToString("\n") { "${it.role}: ${it.text.take(config.fallbackSummaryCharLimit)}" }
            return "Previous messages:\n$fallback"
        }
        return sb.toString().trim()
    }
}
