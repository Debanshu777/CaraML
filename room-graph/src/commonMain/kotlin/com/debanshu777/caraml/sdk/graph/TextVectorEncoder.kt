package com.debanshu777.caraml.sdk.graph

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Return null for text with no usable features. Change space whenever vector semantics change. */
interface TextVectorEncoder {
    val space: VectorSpace
    suspend fun encode(text: String): FloatArray?
}

/** Signed word counts with a fixed hash. Lexical similarity only. No models, network or learned state. */
object WordVectorEncoder : TextVectorEncoder {
    override val space = VectorSpace("word-hash", version = 1, dimensions = 384)

    override suspend fun encode(text: String): FloatArray? = withContext(Dispatchers.Default) {
        val counts = FloatArray(space.dimensions)
        var hash = 0
        var inWord = false
        fun finishWord() {
            if (!inWord) return
            counts[(hash and Int.MAX_VALUE) % counts.size] += if (hash < 0) -1f else 1f
            inWord = false
        }
        text.forEachIndexed { index, char ->
            if (index % 1024 == 0) ensureActive()
            if (char.isLetterOrDigit()) {
                if (!inWord) hash = -2128831035
                inWord = true
                hash = (hash xor char.lowercaseChar().code) * 16777619
            } else finishWord()
        }
        finishWord()
        counts.takeIf { it.any { count -> count != 0f } }
    }
}
