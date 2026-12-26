package com.debanshu777.caraml.features.chat.data.history

data class ChatExcerpt(val role: String, val text: String)
internal data class ChatMetadata(val summary: String, val tags: String)

internal val filler = setOf(
    "the", "for", "and", "are", "can", "could", "did", "does", "how", "what", "where", "when", "why",
    "about", "some", "more", "would", "with", "from", "which", "have", "that", "this", "into", "like",
    "make", "want", "need", "should", "please", "give", "show", "tell", "help", "your", "you", "thanks",
    "thank", "hello", "hey", "also", "explain", "just", "best", "there", "their", "any", "them", "our",
)
private val whitespace = Regex("""\s+""")

/** The query supplies at most eight short, visible excerpts in reverse chronological order. */
internal fun deriveMetadata(excerpts: List<ChatExcerpt>): ChatMetadata {
    val prompts = excerpts.filter { it.role.equals("user", ignoreCase = true) }
    val counts = mutableMapOf<String, Int>()
    for (prompt in prompts) {
        val words = prompt.text.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
        words.split(' ').filter { word ->
            word.length in 3..32 && word.any(Char::isLetter) && word !in filler
        }.distinct().forEach { counts[it] = (counts[it] ?: 0) + 1 }
    }
    if (counts.isEmpty()) return ChatMetadata("", "")
    val tags = counts.keys.sortedByDescending { counts[it] }.take(4).joinToString(", ")
    // Prefer the latest answer. Do not attach an older answer to a new, unanswered prompt.
    val answer = excerpts.takeWhile { !it.role.equals("user", true) }.firstOrNull()
    val summary = listOfNotNull(prompts.lastOrNull(), prompts.firstOrNull(), answer)
        .map { it.text.trim().replace(whitespace, " ") }
        .filter(String::isNotBlank).distinct()
        .joinToString(" · ") { text ->
            if (text.length <= 96) text else text.take(95).dropLastWhile(Char::isHighSurrogate).trimEnd() + "…"
        }
    return ChatMetadata(summary, tags)
}

data class LinkedChat(val id: String, val title: String, val reason: String)
data class ChatReference(val followUpId: String, val sourceId: String)
data class ChatConnections(val linked: List<LinkedChat>, val similar: List<ChatThread>)
