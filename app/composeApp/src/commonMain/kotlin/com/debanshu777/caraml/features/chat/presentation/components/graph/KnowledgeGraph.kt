package com.debanshu777.caraml.features.chat.presentation.components.graph

import com.debanshu777.caraml.features.chat.data.history.ChatConnections
import com.debanshu777.caraml.features.chat.data.history.ChatReference
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.domain.GenerationMode

// Bound measurement and drawing independently from the complete, searchable history.
internal const val GraphLimit = 96

internal data class Topic(
    val label: String,
    val chats: List<ChatThread>,
    val sources: Map<String, ChatThread> = emptyMap(),
)

/** Give each chat one spoke. Prefer its most shared tag, breaking ties in the author's order. */
internal fun libraryTopics(
    threads: List<ChatThread>,
    references: List<ChatReference> = emptyList(),
): List<Topic> {
    val visible = threads.take(GraphLimit)
    val tags = visible.associateWith { thread ->
        thread.tags.split(',').map { it.trim().lowercase() }.filter(String::isNotEmpty).distinct().take(16)
    }
    val frequency = tags.values.flatten().groupingBy { it }.eachCount()
    val byId = visible.associateBy { it.id }
    val sources = buildMap {
        // Project a single extra layer. Further links and cycles remain available in Connections.
        val parents = references.mapTo(mutableSetOf()) { it.sourceId }
        for (link in references) {
            if (link.followUpId in parents || link.followUpId !in byId || link.followUpId in this) continue
            put(link.followUpId, byId[link.sourceId] ?: continue)
        }
    }
    return visible.groupBy { item ->
        val chat = sources[item.id] ?: item
        tags.getValue(chat).maxByOrNull { frequency.getValue(it) } ?: when (chat.mode) {
            GenerationMode.Text -> "Chats"
            GenerationMode.Image -> "Images"
            GenerationMode.Video -> "Videos"
        }
    }.map { (tag, chats) ->
        val replies = chats.filter { it.id in sources }.groupBy { sources.getValue(it.id).id }
        val ordered = chats.filterNot { it.id in sources }.flatMap { listOf(it) + replies[it.id].orEmpty() }
        Topic(tag, ordered, chats.mapNotNull { chat -> sources[chat.id]?.let { chat.id to it } }.toMap())
    }.sortedBy { it.label.lowercase() }
}

/** Focused views use stored relationships, including tags outside the overview's primary grouping. */
internal fun connectedTopics(threads: List<ChatThread>, connections: ChatConnections): List<Topic> {
    val reasons = connections.linked.associate { link ->
        link.id to when (link.reason) {
            "Source chat" -> "Source"
            "Original chat" -> "Original"
            else -> link.reason.removePrefix("Shared tag · ")
        }
    }
    val linked = threads.filter { it.id in reasons }.groupBy { reasons.getValue(it.id) }
    return buildList {
        linked.forEach { (label, chats) -> add(Topic(label, chats)) }
        if (connections.similar.isNotEmpty()) add(Topic("Similar", connections.similar))
    }
}
