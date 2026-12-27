package com.debanshu777.caraml.features.chat.presentation.components.graph

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.AppBarIconSize
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import com.debanshu777.caraml.core.ui.components.BrandIconButton
import com.debanshu777.caraml.features.chat.domain.GenerationMode

internal data class GraphInk(
    val topic: Color, val text: Color, val image: Color, val video: Color, val edge: Color,
) {
    fun node(mode: GenerationMode) = when (mode) {
        GenerationMode.Text -> text
        GenerationMode.Image -> image
        GenerationMode.Video -> video
    }
}

internal data class GraphViewport(val zoom: Float = 1f, val pan: Offset = Offset.Zero) {
    fun transform(anchor: Offset, drag: Offset, factor: Float, size: IntSize): GraphViewport {
        val next = (zoom * factor).coerceIn(1f, 8f)
        if (next == 1f) return GraphViewport()
        val offset = anchor + (pan - anchor) * (next / zoom) + drag
        val x = size.width * (next - 1f) / 2
        val y = size.height * (next - 1f) / 2
        return GraphViewport(next, Offset(offset.x.coerceIn(-x, x), offset.y.coerceIn(-y, y)))
    }
}

/** Two fans of horizontal, individually focusable labels. Only the connecting paths are canvas ink. */
@Composable
internal fun TopicOverview(
    topics: List<Topic>,
    ink: GraphInk,
    scroll: ScrollState,
    viewport: MutableState<GraphViewport>,
    onTopic: (Topic, TransformOrigin) -> Unit,
) {
    var view by viewport
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { bounds = it }
                .testTag("knowledge-graph-canvas")
                .semantics { stateDescription = "${(view.zoom * 100).toInt()}% zoom" }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { tap ->
                        view = view.transform(tap - size.toSize().center, Offset.Zero, if (view.zoom > 1f) 0f else 2f, size)
                    })
                }
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        view = view.transform(centroid - size.toSize().center, pan, zoom, size)
                    }
                },
        ) {
            val paired = maxWidth >= 224.dp * scale && topics.size > 1
            val rows = if (paired) (topics.size + 1) / 2 else topics.size
            val pitch = (maxHeight / rows).coerceIn(72.dp * scale, 102.dp * scale)
            // Sample an ellipse at each row. Leave room for the longer horizontal labels
            // near the outer tips, and widen the fan on larger viewports.
            val radius = (maxWidth / 2 - 116.dp * scale).coerceAtLeast(24.dp)
                .coerceAtMost(maxWidth * .25f)
            val spokes = remember(rows, radius, paired) {
                List(rows) { row ->
                    val t = (2f * row + 1f - rows) / rows
                    if (paired) radius * kotlin.math.sqrt(1f - t * t) else 32.dp
                }
            }
            val rootX = if (paired) maxWidth / 2 else 10.dp
            val fullWidth = maxWidth
            val rowFraction = pitch / maxHeight.coerceAtLeast(1.dp)
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = view.zoom
                    scaleY = view.zoom
                    translationX = view.pan.x
                    translationY = view.pan.y
                }.verticalScroll(scroll, enabled = view.zoom == 1f),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.fillMaxWidth().height(pitch * rows), contentAlignment = AbsoluteAlignment.TopLeft) {
                    Canvas(Modifier.matchParentSize()) {
                        val hub = Offset(rootX.toPx(), center.y)
                        val stroke = Stroke(1.25.dp.toPx())
                        val path = Path()
                        topics.indices.forEach { i ->
                            val left = paired && i >= rows
                            val side = if (left) -1 else 1
                            val y = (i % rows + .5f) * pitch.toPx()
                            val dx = side * spokes[i % rows].toPx()
                            val x = hub.x + dx
                            path.reset()
                            path.moveTo(hub.x, hub.y)
                            path.cubicTo(hub.x + dx * .36f, hub.y + (y - hub.y) * .4f, hub.x + dx * .35f, y, x, y)
                            drawPath(path, ink.topic.copy(alpha = .54f), style = stroke)
                            drawCircle(ink.topic, 3.5.dp.toPx(), Offset(x, y))
                        }
                        drawCircle(ink.topic.copy(alpha = .18f), 11.dp.toPx(), hub)
                        drawCircle(ink.topic, 5.dp.toPx(), hub)
                    }
                    topics.forEachIndexed { i, topic ->
                        val left = paired && i >= rows
                        val row = i % rows
                        val edge = if (left) rootX - spokes[row] else rootX + spokes[row]
                        val width = if (left) edge else fullWidth - edge
                        Column(
                            Modifier.absoluteOffset(x = if (left) 0.dp else edge, y = pitch * row)
                                .width(width).height(pitch).clickable(role = Role.Button) {
                                    val height = bounds.height.coerceAtLeast(1)
                                    val dy = (row + .5f) * rowFraction - scroll.value.toFloat() / height
                                    val px = .5f + (edge / fullWidth - .5f) * view.zoom +
                                        view.pan.x / bounds.width.coerceAtLeast(1)
                                    val py = .5f + (dy - .5f) * view.zoom + view.pan.y / height
                                    onTopic(topic, TransformOrigin(px.coerceIn(0f, 1f), py.coerceIn(0f, 1f)))
                                }.padding(horizontal = 9.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = if (left) AbsoluteAlignment.Right else AbsoluteAlignment.Left,
                        ) {
                            Text(topic.label, style = AppTheme.typography.headingSmall, maxLines = 2,
                                textAlign = if (left) TextAlign.Right else TextAlign.Left, overflow = TextOverflow.Ellipsis)
                            val count = topic.chats.size
                            Text(if (count == 1) "1 chat" else "$count chats",
                                style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BrandIconButton(onClick = { view = view.transform(Offset.Zero, Offset.Zero, 1f / 1.6f, bounds) },
                enabled = view.zoom > 1f) { Icon(Icons.Outlined.Remove, "Zoom out", Modifier.size(AppBarIconSize)) }
            BrandButton(onClick = { view = GraphViewport() }, enabled = view.zoom > 1f,
                style = BrandButtonStyle.Secondary) { Text("Fit") }
            BrandIconButton(onClick = { view = view.transform(Offset.Zero, Offset.Zero, 1.6f, bounds) },
                enabled = view.zoom < 8f) { Icon(Icons.Outlined.Add, "Zoom in", Modifier.size(AppBarIconSize)) }
        }
    }
}
