package com.debanshu777.caraml.core.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import kotlin.math.PI
import kotlin.math.sin

private const val CYCLE = (2.0 * PI).toFloat()

/** The illustrated ribbon settles after entry. Only an active task loops this faster clock. */
@Composable
internal fun rememberDrift(active: Boolean, entrance: Boolean = false): State<Float> {
    val motion = LocalAuroraMotionPolicy.current
    if (active && motion.pulseEnabled) {
        return rememberInfiniteTransition(label = "Activity").animateFloat(
            initialValue = 0f, targetValue = CYCLE,
            animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing)),
            label = "Ribbon drift",
        )
    }
    val animateIn = entrance && motion.spatialTransitionsEnabled
    val drift = remember(animateIn) { Animatable(if (animateIn) -1.8f else 0f) }
    LaunchedEffect(drift) {
        if (animateIn) drift.animateTo(0f, tween(motion.focalEntranceMillis))
    }
    return drift.asState()
}

// Keep the face in dark ink even when the user picks a dark seed.
@Composable
internal fun brandPalTint(): Color {
    val primary = AppTheme.colors.primary
    return if (primary.luminance() < .32f) lerp(primary, Color.White, .46f) else primary
}

/** A continuous illustrated horizon, with the same ink contours folded down into the reply mark. */
@Composable
internal fun BrandHorizon(
    appearance: BrandPalAppearance,
    modifier: Modifier = Modifier,
    state: BrandPalState = BrandPalState.Idle,
    palModifier: Modifier = Modifier,
) {
    val loading = state == BrandPalState.Loading
    val drift = rememberDrift(active = loading, entrance = !loading)
    val colors = AppTheme.colors
    val ink = colors.onSurface
    val warm = colors.primary
    val cool = colors.secondary
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().drawWithCache {
            val w = size.width
            val h = size.height
            val ribbon = Path()
            val orbit = Path().apply {
                moveTo(w * .14f, h * .55f)
                cubicTo(w * .20f, -.03f * h, w * .76f, -.13f * h, w * .91f, h * .44f)
            }
            val stroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
            val stripes = listOf(cool.copy(alpha = .26f), cool.copy(alpha = .68f), warm, colors.tertiary)
            val inks = stripes.map { color ->
                Brush.horizontalGradient(
                    0f to color.copy(alpha = 0f), .23f to color, .61f to color,
                    .80f to color.copy(alpha = color.alpha * .82f), 1f to color.copy(alpha = 0f),
                )
            }
            val rule = Brush.horizontalGradient(listOf(Color.Transparent, ink.copy(alpha = .55f), Color.Transparent))
            onDrawBehind {
                val phase = drift.value
                drawPath(orbit, rule, style = stroke)
                drawCircle(warm, h * .062f, Offset(w * .75f, h * .135f))
                drawCircle(cool, h * .028f, Offset(w * .216f, h * .27f))
                drawCircle(ink, h * .014f, Offset(w * .35f, h * .084f))
                for (i in 0..3) {
                    val left = h * (.48f + i * .10f + .046f * sin(phase + i))
                    val right = h * (.57f + i * .075f + .042f * sin(phase - i))
                    val bend = h * .08f * sin(phase + i * .7f)
                    fun curve(drop: Float) {
                        ribbon.reset()
                        ribbon.moveTo(0f, left + drop)
                        ribbon.cubicTo(.23f * w, left - .64f * h + bend + drop,
                            .31f * w, h * 1.07f - i * h * .048f + drop, .54f * w, h * .66f + drop + bend)
                        ribbon.cubicTo(.70f * w, h * .42f + drop + i * h * .035f,
                            .82f * w, h * .14f + drop + .16f * h * i - bend, w, right + drop)
                    }
                    curve(0f)
                    drawPath(ribbon, inks[i], style = Stroke(h * (if (i == 2) .097f else .088f - .016f * i)))
                    curve(h * (.085f - i * .006f))
                    drawPath(ribbon, inks[i], style = stroke)
                }
                glint(Offset(w * .307f, h * .36f), h * .072f, ink)
                glint(Offset(w * .66f, h * .28f), h * .048f, ink)
                glint(Offset(w * .80f, h * .88f), h * .038f, cool)
                glint(Offset(w * .18f, h * .84f), h * .035f, warm)
            }
        })
        BrandPal(
            tint = brandPalTint(),
            state = state,
            appearance = appearance,
            modifier = palModifier.size(72.dp).graphicsLayer {
                translationY = size.height * (-.14f + .08f * sin(drift.value))
                rotationZ = -12f + 7f * sin(drift.value)
            },
        )
    }
}

internal fun DrawScope.glint(at: Offset, r: Float, color: Color) {
    val path = Path().apply {
        moveTo(at.x, at.y - r)
        quadraticTo(at.x, at.y, at.x + r * .77f, at.y)
        quadraticTo(at.x, at.y, at.x, at.y + r)
        quadraticTo(at.x, at.y, at.x - r * .77f, at.y)
        quadraticTo(at.x, at.y, at.x, at.y - r)
    }
    drawPath(path, color)
}
