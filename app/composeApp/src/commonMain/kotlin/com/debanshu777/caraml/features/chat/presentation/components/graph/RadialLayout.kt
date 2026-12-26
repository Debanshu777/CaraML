package com.debanshu777.caraml.features.chat.presentation.components.graph

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** All coordinates are relative to the graph's centre. The same projection drives labels and taps. */
internal data class Spoke(
    val topic: Topic,
    val chat: ChatThread?,
    val path: Path,
    val point: Offset,
    val axis: Offset,
    val rotation: Float,
    val label: TextLayoutResult,
    val labelStart: Float,
) {
    fun distanceTo(tap: Offset): Float {
        val delta = tap - point
        val along = delta.x * axis.x + delta.y * axis.y
        val across = delta.y * axis.x - delta.x * axis.y
        val nearest = along.coerceIn(minOf(0f, labelStart), maxOf(0f, labelStart + label.size.width))
        return Offset(along - nearest, across).getDistance()
    }
}

internal data class RadialLayout(val spokes: List<Spoke>, val fit: Float) {
    fun hit(tap: Offset, tolerance: Float): Spoke? =
        spokes.minByOrNull { it.distanceTo(tap) }?.takeIf { it.distanceTo(tap) <= tolerance }
}

private fun direction(angle: Float) = Offset(cos(angle), sin(angle))

/** Allocate neighbouring leaves contiguous sectors, with an extra gap between topic fans. */
internal fun radialLayout(
    topics: List<Topic>,
    size: IntSize,
    density: Density,
    family: FontFamily,
    measurer: TextMeasurer,
): RadialLayout {
    val available = min(size.width, size.height) * .48f
    val unit = density.density
    val slots = topics.sumOf { it.chats.size + 1 }
    val radius = maxOf(available, unit * 178f, slots * 4.45f * unit * density.fontScale)
    val leafRadius = radius * .60f
    val topicRadius = radius * .37f
    val fontSize = (radius / unit / 18f).coerceIn(12.5f, 18f)
    // Extend the upper and lower fans on phones without stretching the glyphs or tap targets.
    val extraHeight = (size.height.toFloat() / size.width - 1f).coerceIn(0f, .45f)
    fun stretch(angle: Float) = 1f + extraHeight * sin(angle) * sin(angle)
    val step = (2 * PI / slots).toFloat()
    val single = topics.size == 1
    val nodes = mutableListOf<Spoke>()
    fun node(topic: Topic, chat: ChatThread?, start: Offset, axis: Offset, angle: Float, extent: Float) {
        val leaf = chat != null
        val ray = direction(angle)
        val point = ray * extent
        val mid = (start.getDistance() + extent) * .5f
        val first = axis * mid
        val second = ray * mid
        val path = Path().apply {
            moveTo(start.x, start.y)
            cubicTo(first.x, first.y, second.x, second.y, point.x, point.y)
        }
        val gap = 6f * unit
        // Use the extra space on long or diagonal axes before ellipsizing a title.
        val maxWidth = if (leaf) {
            val x = size.width * .5f / abs(ray.x)
            val y = size.height * .5f / abs(ray.y)
            val margin = 8f * unit
            minOf(min(x, y) * radius / available - margin, radius * 1.45f) - extent - gap
        } else {
            val angle = min(PI.toFloat() / 2, step * (topic.chats.size + 1) / 2)
            val clearance = fontSize * unit * density.fontScale * .59f / sin(angle)
            extent - maxOf(clearance, unit * 8f) - gap
        }
        val text = measurer.measure(
            text = (chat?.title ?: topic.label).replace('\n', ' '),
            style = TextStyle(
                fontFamily = family,
                fontSize = fontSize.sp,
                fontWeight = if (leaf) FontWeight.Normal else FontWeight.Bold,
            ),
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            constraints = Constraints(maxWidth = maxWidth.toInt().coerceAtLeast(1)),
        )
        val flip = ray.x < 0f
        val left = if (flip == leaf) -gap - text.size.width else gap
        nodes += Spoke(
            topic, chat, path, point, if (flip) -ray else ray,
            angle * 180f / PI.toFloat() + if (flip) 180f else 0f, text, left,
        )
    }
    var cursor = if (topics.size <= 2) -.45f else -PI.toFloat() / 2 + step
    for (topic in topics) {
        val count = topic.chats.size
        val middle = cursor + (count - 1) * step / 2
        val axis = direction(middle)
        val inner = topicRadius * stretch(middle)
        // A lone topic is the hub. Give its leaves the entire circle, without an empty sector.
        if (!single) node(topic, null, Offset.Zero, direction(middle + .24f), middle, inner)
        val start = if (single) Offset.Zero else axis * inner
        val positions = mutableMapOf<String, Offset>()
        topic.chats.forEachIndexed { i, chat ->
            val angle = if (single) -.52f + i * (2 * PI / count).toFloat() else cursor + i * step
            val source = topic.sources[chat.id]?.id?.let { positions[it] }
            val extent = when {
                source != null -> radius * .76f
                single && count <= 3 -> radius * .34f
                count <= 2 -> radius * .54f
                else -> leafRadius + radius * .04f * cos(2.7f * angle)
            }
            val tangent = when {
                source != null -> direction(angle)
                single -> direction(angle + .32f)
                else -> axis
            }
            node(topic, chat, source ?: start, tangent, angle, extent * stretch(angle))
            positions[chat.id] = nodes.last().point
        }
        cursor += (count + 1) * step
    }
    return RadialLayout(nodes, available / radius)
}

internal data class GraphViewport(val zoom: Float = 1f, val pan: Offset = Offset.Zero) {
    fun transform(anchor: Offset, drag: Offset, factor: Float, size: IntSize): GraphViewport {
        val next = (zoom * factor).coerceIn(1f, 8f)
        if (next == 1f) return GraphViewport()
        val offset = anchor + (pan - anchor) * (next / zoom) + drag
        val limit = min(size.width, size.height) * next * .5f
        return GraphViewport(next, Offset(offset.x.coerceIn(-limit, limit), offset.y.coerceIn(-limit, limit)))
    }
}
