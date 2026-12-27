package com.debanshu777.caraml.core.rating.ui

import kotlin.math.round

private val units = listOf("B", "KB", "MB", "GB", "TB")

/** Compact labels omit the fractional digit for values of 100 units or more. */
fun formatBytesHuman(bytes: Long, compact: Boolean = true): String {
    if (bytes <= 0L) return "0 B"
    var value = bytes.toDouble()
    var unitIndex = 0
    while (value >= 1024.0 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex++
    }
    val display = if (unitIndex == 0 || (compact && value >= 100)) {
        value.toInt().toString()
    } else {
        val rounded = round(value * 10.0) / 10.0
        if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
    }
    return "$display ${units[unitIndex]}"
}

/** Capacity and progress labels keep tenths so small changes remain visible. */
internal fun formatStorageBytes(bytes: Long): String = formatBytesHuman(bytes, compact = false)
