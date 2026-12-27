package com.debanshu777.caraml.core.speech

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val KITTEN_TOKEN_LIMIT = 400
private val speechUnits = Regex("[A-Za-z0-9']+|[^\\s]")
private val whitespace = Regex("\\s+")

/** The pinned Kitten Nano graph consumes one token sequence per generate call. */
private fun kittenPassages(text: String): List<String> {
    val normalized = text.replace(whitespace, " ").trim()
    val passages = mutableListOf<String>()
    var start = 0
    var budgetUsed = 0
    fun splitBefore(index: Int) {
        val passage = normalized.substring(start, index).trim()
        if (passage.any(Char::isLetterOrDigit)) passages += passage
        start = index
        budgetUsed = 0
    }
    fun reserve(index: Int, tokens: Int) {
        if (budgetUsed + tokens > KITTEN_TOKEN_LIMIT) splitBefore(index)
        budgetUsed += tokens
    }
    for (word in Regex("\\S+").findAll(normalized)) {
        val units = speechUnits.findAll(word.value)
        val wordCost = units.sumOf { kittenTokenBound(it.value) }
        if (wordCost <= KITTEN_TOKEN_LIMIT) {
            reserve(word.range.first, wordCost)
        } else {
            // A single hyphenated compound or punctuation run can span many tokens.
            for (unit in units) reserve(word.range.first + unit.range.first, kittenTokenBound(unit.value))
        }
    }
    splitBefore(normalized.length)
    return passages
}

// Every entry in the verified English lexicon has <= 34 phones and <= spelling
// length + 12 phones. Allow one space and four sentence/punctuation markers per unit.
private fun kittenTokenBound(unit: String): Int = minOf(34, unit.length + 12) + 5

/** Synthesize the full reply within the installed Kitten voice's per-call limit. */
suspend fun synthesizeKittenReply(
    text: String,
    maxDurationSeconds: Int? = null,
    synthesize: suspend (String) -> SpeechPcm,
): SpeechPcm {
    require(maxDurationSeconds == null || maxDurationSeconds > 0) { "Playback duration must be positive" }
    val passages = kittenPassages(text)
    require(passages.isNotEmpty()) { "There is no text to read aloud" }

    val parts = mutableListOf<SpeechPcm>()
    var sampleCount = 0L
    try {
        for (passage in passages) {
            currentCoroutineContext().ensureActive()
            val audio = synthesize(passage)
            parts += audio
            require(audio.sampleRateHz == parts.first().sampleRateHz) { "The voice changed sample rate during playback" }
            sampleCount += audio.samples.size
            require(sampleCount <= Int.MAX_VALUE &&
                (maxDurationSeconds == null || sampleCount <= audio.sampleRateHz.toLong() * maxDurationSeconds)
            ) { "The synthesized reply exceeds the playback limit" }
        }
        currentCoroutineContext().ensureActive()
        if (parts.size == 1) return parts.removeAt(0)
        val samples = FloatArray(sampleCount.toInt())
        var offset = 0
        for (part in parts) {
            part.samples.copyInto(samples, destinationOffset = offset)
            offset += part.samples.size
        }
        return SpeechPcm(parts.first().sampleRateHz, samples)
    } finally {
        for (part in parts) part.samples.fill(0f)
    }
}

internal fun normalizeForSpeech(markdown: String): String = markdown
    .replace(Regex("(?s)```.*?```"), " Code block omitted. ")
    .replace(Regex("!\\[([^]]*)]\\([^)]*\\)"), "$1")
    .replace(Regex("\\[([^]]+)]\\(([^)]*)\\)"), "$1")
    .replace(Regex("https?://\\S+"), "link")
    .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s*"), "")
    .replace(Regex("(?m)^\\s*(?:[-*+]\\s+|>\\s*|\\d+[.)]\\s+)"), "")
    .replace(Regex("[`*_~]"), "")
    .replace(Regex("<[^>]+>"), "")
    .replace(Regex("\\s+"), " ")
    .trim()
