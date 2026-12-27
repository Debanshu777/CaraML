package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.shadow
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeSourceRetention
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy

/** Tracing the editor edge acknowledges submission once, independently of generation duration. */
@Composable
internal fun ChatEditorSurface(
    focused: Boolean,
    active: Boolean,
    backdrop: HazeState?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val motion = LocalAuroraMotionPolicy.current
    val effects = AppTheme.softEffects
    val accent = AppTheme.colors.primary
    val ink = AppTheme.colors.onSurface
    val night = AppTheme.colors.background.luminance() < .45f
    val surface = if (night) AppTheme.colors.surfaceContainerHigh else AppTheme.colors.surfaceContainerLowest
    val secondary = AppTheme.colors.secondary
    val tertiary = AppTheme.colors.tertiary
    val canvas = AppTheme.colors.background
    val glass = effects && backdrop != null
    val shape = RoundedCornerShape(21.dp)
    val emphasis = animateFloatAsState(
        when { focused -> 1f; active -> .42f; else -> 0f },
        tween(if (motion.spatialTransitionsEnabled) 180 else 0), label = "Editor focus",
    )
    val trace = remember { Animatable(1f) }
    LaunchedEffect(active, motion.spatialTransitionsEnabled, effects) {
        if (active && motion.spatialTransitionsEnabled && effects) {
            trace.snapTo(0f)
            trace.animateTo(1f, tween(850))
        } else trace.snapTo(1f)
    }
    Box(modifier.shadow(if (glass) 3.dp else 0.dp, shape, clip = true)) {
        if (glass && backdrop != null) {
            Spacer(Modifier.matchParentSize().hazeBlur(
                input = HazeInput.Sources(backdrop, retention = HazeSourceRetention.ClearWhenUnavailable),
                style = HazeBlurStyle {
                    backgroundColor(canvas)
                    blurRadius(18.dp)
                    noiseFactor(0f)
                    fallbackColorEffect(HazeColorEffect.tint(surface.copy(alpha = .45f)))
                },
            ))
        }
        Box(Modifier.clip(shape).drawWithCache {
            val stroke = Stroke(.85.dp.toPx().coerceAtLeast(1f), cap = StrokeCap.Round)
            val inset = stroke.width * .5f
            val radius = CornerRadius((21.dp.toPx() - inset).coerceAtLeast(0f))
            val outline = Path().apply {
                addRoundRect(RoundRect(Rect(inset, inset, size.width - inset, size.height - inset), radius))
            }
            val measure = PathMeasure().apply { setPath(outline, true) }
            val segment = Path()
            val traceBrush = Brush.horizontalGradient(listOf(secondary, accent, tertiary))
            val frost = Brush.linearGradient(listOf(
                surface.copy(alpha = if (glass) .65f else 1f),
                surface.copy(alpha = if (glass) .38f else 1f),
            ))
            val rim = if (glass) Brush.linearGradient(listOf(
                Color.White.copy(alpha = if (night) .55f else 1f),
                Color.White.copy(alpha = if (night) .16f else .62f),
                ink.copy(alpha = .15f),
            )) else SolidColor(ink.copy(alpha = .22f))
            onDrawBehind {
                drawRect(frost)
                drawPath(outline, rim, style = stroke)
                drawPath(outline, accent, alpha = emphasis.value, style = stroke)
                if (trace.value < 1f) {
                    val end = trace.value * 1.36f
                    segment.reset()
                    measure.getSegment(
                        (end - .36f).coerceAtLeast(0f) * measure.length,
                        end.coerceAtMost(1f) * measure.length, segment, true,
                    )
                    drawPath(segment, traceBrush, style = Stroke(1.9.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }, content = content)
    }
}
