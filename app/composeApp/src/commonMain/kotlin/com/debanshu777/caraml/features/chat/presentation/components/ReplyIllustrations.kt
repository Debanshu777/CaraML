package com.debanshu777.caraml.features.chat.presentation.components

import com.debanshu777.caraml.core.ui.components.rememberDrift
import com.debanshu777.caraml.core.ui.components.brandPalTint
import com.debanshu777.caraml.core.ui.components.glint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.BrandPal
import com.debanshu777.caraml.core.ui.components.BrandPalState
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun ReplyWave(modifier: Modifier = Modifier, active: Boolean = true) {
    val phase = rememberDrift(active)
    val path = remember { Path() }
    val colors = listOf(AppTheme.colors.secondary, AppTheme.colors.primary, AppTheme.colors.tertiary)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        colors.forEachIndexed { i, color ->
            val t = phase.value + i * .86f
            val y = h * (.37f + i * .13f)
            val lift = h * (.42f + .29f * sin(t))
            path.reset()
            path.moveTo(.065f * w, y)
            path.cubicTo(.4f * w, y - lift, .56f * w, y + lift, .935f * w, y)
            drawPath(path, color, style = Stroke(h * .112f, cap = StrokeCap.Round))
        }
    }
}

/** Only a fallback illustration. No synthetic image content or invented percentage. */
@Composable
internal fun DevelopingSky(modifier: Modifier = Modifier) {
    val phase = rememberDrift(active = true)
    val colors = AppTheme.colors
    val layers = listOf(colors.primary, lerp(colors.primary, colors.secondary, .48f),
        colors.secondary, lerp(colors.secondary, Color.Black, .52f))
    val sky = Brush.verticalGradient(listOf(colors.secondary, colors.primary, colors.tertiary))
    val path = remember { Path() }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val t = phase.value
        drawRect(sky)
        drawCircle(lerp(colors.tertiary, Color.White, .76f), size.minDimension * .16f, Offset(w * .62f, h * (.42f + .024f * sin(t))))
        layers.forEachIndexed { i, color ->
            val y = h * (.53f + i * .102f)
            val lift = h * (.27f * sin(t + i * 1.9f))
            path.reset()
            path.moveTo(0f, y)
            path.cubicTo(w * .34f, y - lift, w * .75f, y + lift * 1.6f, w, y - lift * .62f)
            path.lineTo(w, h)
            path.lineTo(0f, h)
            path.close()
            drawPath(path, Brush.verticalGradient(listOf(color, lerp(color, Color.Black, .3f)), y - .15f * h, h))
        }
        glint(Offset(w * .24f, h * .32f), 9.dp.toPx(), Color.White)
        glint(Offset(w * .32f, h * .21f), 4.dp.toPx(), Color.White)
        glint(Offset(w * .79f, h * .17f), 6.dp.toPx(), Color.White)
    }
}

/** The mascot leads the ribbon during prefill, then leaves just a small wave as text arrives. */
@Composable
internal fun ReplySignal() {
    val drift = rememberDrift(active = true)
    Box(Modifier.size(90.dp, 46.dp).testTag("chat-reply-wave"), contentAlignment = Alignment.CenterStart) {
        ReplyWave(Modifier.size(64.dp, 30.dp))
        BrandPal(
            tint = brandPalTint(),
            state = BrandPalState.Thinking,
            modifier = Modifier.align(Alignment.CenterEnd).size(38.dp).graphicsLayer {
                translationY = 3.dp.toPx() * sin(drift.value)
                rotationZ = 8f * sin(drift.value)
            },
        )
    }
}

/** A small orbital animation for actual thinking events. No timer or estimated completion. */
@Composable
internal fun ThinkingOrbit() {
    val phase = rememberDrift(active = true)
    val ink = AppTheme.colors.onSurface
    val secondary = AppTheme.colors.secondary
    val primary = AppTheme.colors.primary
    val tertiary = AppTheme.colors.tertiary
    Box(Modifier.size(78.dp, 44.dp).testTag("chat-thinking-orbit"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = phase.value
            val orbitStroke = Stroke(.85.dp.toPx().coerceAtLeast(1f))
            for (i in 0..1) {
                val a = t * (if (i == 0) 1f else -1f) + i * 1.45f
                val rx = size.width * .43f
                val ry = size.height * .205f
                rotate(if (i == 0) -22f else 22f) {
                    drawOval(ink.copy(alpha = .24f),
                        topLeft = center - Offset(rx, ry),
                        size = androidx.compose.ui.geometry.Size(2f * rx, 2f * ry),
                        style = orbitStroke)
                    val p = Offset(rx * cos(a), ry * sin(a))
                    drawCircle(if (i == 0) primary else secondary, 3.25.dp.toPx(), center + p)
                    if (i == 0) glint(center - p, 5.dp.toPx(), tertiary)
                }
            }
        }
        BrandPal(
            tint = brandPalTint(),
            state = BrandPalState.Thinking,
            modifier = Modifier.size(29.dp).graphicsLayer {
                rotationZ = sin(phase.value) * 13f
                translationY = 1.8.dp.toPx() * cos(phase.value * 2f)
            },
        )
    }
}
