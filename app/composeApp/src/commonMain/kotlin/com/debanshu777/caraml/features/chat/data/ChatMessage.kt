package com.debanshu777.caraml.features.chat.data

import kotlin.random.Random

enum class MessageRole {
    User,
    Assistant,
    System
}

/** A terminal generation outcome; null means no terminal outcome has been recorded. */
enum class MessageDelivery { Complete, Stopped, Error, TokenLimit, ContextLimit, NoAnswer }

data class ChatMessage(
    val id: String = generateId(),
    val role: MessageRole,
    val text: String,
    val thinking: String? = null,
    val inferenceMetrics: InferenceMetrics? = null,
    val imagePath: String? = null,
    val videoFramePaths: List<String>? = null,
    /** Preview/test compatibility only; generated media is persisted to [imagePath]. */
    val imageBytes: ByteArray? = null,
    /** Preview/test compatibility only; generated media is persisted to [videoFramePaths]. */
    val videoFrames: List<ByteArray>? = null,
    val metadata: Map<String, String>? = null,
    val delivery: MessageDelivery? = null,
    /** A local text chat used for this answer. The retrieved excerpt is never part of the transcript. */
    val sourceChatId: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || this::class != other::class) return false
        other as ChatMessage
        if (id != other.id) return false
        if (role != other.role) return false
        if (text != other.text) return false
        if (thinking != other.thinking) return false
        if (inferenceMetrics != other.inferenceMetrics) return false
        if (imagePath != other.imagePath) return false
        if (videoFramePaths != other.videoFramePaths) return false
        if (!bytesEqual(imageBytes, other.imageBytes)) return false
        if (videoFrames?.size != other.videoFrames?.size) return false
        if (metadata != other.metadata) return false
        if (delivery != other.delivery) return false
        if (sourceChatId != other.sourceChatId) return false
        return true
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + role.hashCode()
        result = 31 * result + text.hashCode()
        result = 31 * result + (thinking?.hashCode() ?: 0)
        result = 31 * result + (inferenceMetrics?.hashCode() ?: 0)
        result = 31 * result + (imagePath?.hashCode() ?: 0)
        result = 31 * result + (videoFramePaths?.hashCode() ?: 0)
        result = 31 * result + (imageBytes?.size ?: 0)
        result = 31 * result + (videoFrames?.size ?: 0)
        result = 31 * result + (metadata?.hashCode() ?: 0)
        result = 31 * result + (delivery?.hashCode() ?: 0)
        result = 31 * result + (sourceChatId?.hashCode() ?: 0)
        return result
    }
}

private fun bytesEqual(a: ByteArray?, b: ByteArray?): Boolean {
    if (a === b) return true
    if (a == null || b == null) return false
    if (a.size != b.size) return false
    var i = 0
    while (i < a.size) {
        if (a[i] != b[i]) return false
        i++
    }
    return true
}

private fun generateId(): String {
    val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    return (1..16)
        .map { chars[Random.nextInt(chars.length)] }
        .joinToString("")
}
