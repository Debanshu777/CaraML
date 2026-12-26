package com.debanshu777.caraml.features.chat.presentation.components.graph

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.geometry.center
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.core.ui.components.AppBarIconSize
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import com.debanshu777.caraml.core.ui.components.BrandIconButton

internal data class GraphInk(
    val topic: Color, val text: Color, val image: Color, val video: Color, val edge: Color,
) {
    fun node(mode: GenerationMode?) = when (mode) {
        null -> topic
        GenerationMode.Text -> text
        GenerationMode.Image -> image
        GenerationMode.Video -> video
    }
}

@Composable
internal fun RadialCanvas(
    topics: List<Topic>,
    selectedId: String?,
    family: FontFamily,
    ink: GraphInk,
    onSelect: (Spoke?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = AppTheme.colors.onSurface
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val select by rememberUpdatedState(onSelect)
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    var view by remember(topics) { mutableStateOf(GraphViewport()) }
    val layout = remember(topics, bounds, density, family, measurer) {
        if (bounds.width == 0 || bounds.height == 0) null else radialLayout(topics, bounds, density, family, measurer)
    }
    Box(modifier.clipToBounds()) {
        Canvas(
            Modifier.fillMaxSize().padding(bottom = 52.dp).onSizeChanged { bounds = it }
                .testTag("knowledge-graph-canvas")
                .semantics {
                    contentDescription = "Radial graph of saved chats. Switch to List to browse by name."
                    stateDescription = "${(view.zoom * 100).toInt()}% zoom"
                }
                .pointerInput(layout) {
                    val chart = layout ?: return@pointerInput
                    detectTapGestures(
                        onDoubleTap = { tap ->
                            view = view.transform(tap - size.toSize().center, Offset.Zero, if (view.zoom > 1f) 0f else 2f, size)
                        },
                        onTap = { tap ->
                            val scale = chart.fit * view.zoom
                            val local = (tap - size.toSize().center - view.pan) / scale
                            select(chart.hit(local, 20.dp.toPx() / scale))
                        },
                    )
                }
                .pointerInput(layout) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        view = view.transform(centroid - size.toSize().center, pan, zoom, size)
                    }
                },
        ) {
            val chart = layout ?: return@Canvas
            val transform = view
            val scale = chart.fit * transform.zoom
            val origin = center + transform.pan
            val stroke = Stroke(width = (1.1.dp.toPx() / scale).coerceAtMost(2.dp.toPx()))
            withTransform({
                translate(origin.x, origin.y)
                scale(scale, scale, Offset.Zero)
            }) {
                chart.spokes.forEach { spoke ->
                    drawPath(spoke.path, ink.edge, style = stroke)
                }
                drawCircle(ink.topic.copy(alpha = .2f), 11.dp.toPx(), Offset.Zero)
                drawCircle(ink.topic, 5.dp.toPx(), Offset.Zero)
                chart.spokes.forEach { spoke ->
                    val color = ink.node(spoke.chat?.mode)
                    val chosen = selectedId != null && selectedId == spoke.chat?.id
                    if (chosen) {
                        drawCircle(color.copy(alpha = .16f), 9.dp.toPx(), spoke.point)
                        drawCircle(color, 6.dp.toPx(), spoke.point, style = stroke)
                    }
                    drawCircle(color, if (spoke.chat == null) 4.dp.toPx() else 3.4.dp.toPx(), spoke.point)
                    rotate(spoke.rotation, spoke.point) {
                        drawText(
                            spoke.label, color = if (chosen) color else label,
                            topLeft = spoke.point + Offset(spoke.labelStart, -spoke.label.size.height / 2f),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.align(Alignment.BottomCenter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BrandIconButton(
                onClick = { view = view.transform(Offset.Zero, Offset.Zero, 1f / 1.6f, bounds) },
                enabled = view.zoom > 1f,
            ) { Icon(Icons.Outlined.Remove, "Zoom out", Modifier.size(AppBarIconSize)) }
            BrandButton(
                onClick = { view = GraphViewport() }, enabled = view.zoom > 1f,
                style = BrandButtonStyle.Secondary,
            ) { Text("Fit") }
            BrandIconButton(
                onClick = { view = view.transform(Offset.Zero, Offset.Zero, 1.6f, bounds) },
                enabled = view.zoom < 8f,
            ) { Icon(Icons.Outlined.Add, "Zoom in", Modifier.size(AppBarIconSize)) }
        }
    }
}
