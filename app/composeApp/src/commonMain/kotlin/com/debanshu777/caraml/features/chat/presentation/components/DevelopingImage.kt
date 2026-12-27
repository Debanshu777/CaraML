package com.debanshu777.caraml.features.chat.presentation.components

import com.debanshu777.caraml.core.ui.components.ProgressTicks
import com.debanshu777.caraml.core.ui.components.rememberDrift
import com.debanshu777.caraml.core.ui.components.projectionBlur
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.graphics.decodePngToImageBitmap
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Keep the last projection on screen while the committed PNG loads. History opens fully sharp. */
@Composable
internal fun DevelopingImage(
    pending: Boolean,
    previewPng: ByteArray?,
    requestedRatio: Float,
    progress: Float?,
    output: ImageBitmap?,
) {
    val motion = LocalAuroraMotionPolicy.current
    var developing by remember { mutableStateOf(pending) }
    var lastRatio by remember { mutableFloatStateOf(requestedRatio) }
    var lastFraction by remember { mutableFloatStateOf(0f) }
    if (pending) SideEffect {
        lastRatio = requestedRatio
        lastFraction = progress ?: 0f
    }
    val fraction = if (pending) progress ?: 0f else lastFraction
    val preview by produceState<ImageBitmap?>(null, previewPng, developing) {
        if (!developing) {
            value = null
        } else if (previewPng != null) {
            val frame = withContext(Dispatchers.Default) { decodePngToImageBitmap(previewPng) }
            if (frame != null) value = frame
        }
    }
    val ratio = output?.let { it.width.toFloat() / it.height }
        ?: preview?.let { it.width.toFloat() / it.height }
        ?: if (pending) requestedRatio else lastRatio
    val reveal = remember { Animatable(if (pending && motion.spatialTransitionsEnabled) 0f else 1f) }
    LaunchedEffect(output, motion.spatialTransitionsEnabled) {
        if (output != null && developing) {
            if (motion.spatialTransitionsEnabled) reveal.animateTo(1f, tween(560)) else reveal.snapTo(1f)
            developing = false
        }
    }
    if (!developing && output == null) return
    Box(
        Modifier.widthIn(max = 480.dp).heightIn(max = 360.dp)
            .aspectRatio(ratio.takeIf { it.isFinite() && it > 0f } ?: 1f)
            .clip(AppTheme.shapes.large).testTag("chat-image-stage"),
    ) {
        if (developing) {
            // A projection can be only 48px across. Keep a soft floor until the decoder
            // supplies real detail. Update the filter once per step and animate only layers.
            val radius = with(LocalDensity.current) { (4.5f + 10f * (1f - fraction)).dp.toPx() }
            val scale = animateFloatAsState(
                1.03f + .13f * (1f - fraction),
                tween(if (motion.spatialTransitionsEnabled) 420 else 0), label = "Settle image projection",
            )
            Crossfade(
                targetState = preview,
                modifier = Modifier.matchParentSize(),
                animationSpec = tween(if (motion.spatialTransitionsEnabled) 210 else 0),
                label = "Image sampling step",
            ) { frame ->
                if (frame == null) {
                    DevelopingSky(Modifier.fillMaxSize().testTag("chat-image-placeholder"))
                } else {
                    // Expose only the current frame during the brief overlap.
                    val current = frame === preview
                    Image(
                        frame, if (current) "Image preview" else null, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                            .then(if (current) Modifier.testTag("chat-image-projection") else Modifier)
                            .graphicsLayer {
                                val zoom = if (motion.spatialTransitionsEnabled) scale.value else 1f
                                scaleX = zoom
                                scaleY = zoom
                            }
                            .then(if (AppTheme.softEffects) Modifier.projectionBlur(radius.coerceAtMost(50f)) else Modifier),
                    )
                }
            }
            if (preview != null && motion.pulseEnabled && AppTheme.softEffects) {
                // A soft, diagonal light pass keeps a slow sampling step visibly active.
                // It never moves a progress marker or changes the reported step.
                val phase = rememberDrift(active = true)
                Canvas(Modifier.matchParentSize()) {
                    val x = size.width * (phase.value / (2f * kotlin.math.PI.toFloat()) * 2.6f - .85f)
                    drawRect(Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = .14f), Color.Transparent),
                        start = Offset(x - size.width * .55f, 0f),
                        end = Offset(x + size.width * .55f, size.height * .35f),
                    ))
                }
            }
        }
        if (output != null) {
            Image(
                output, "Generated image", contentScale = ContentScale.Fit,
                modifier = Modifier.matchParentSize().graphicsLayer {
                    alpha = reveal.value
                    scaleX = 1f + (1f - reveal.value) * .045f
                    scaleY = scaleX
                },
            )
        }
    }
}

/** One accessible progress value. The illuminated ticks only advance on actual sampling events. */
@Composable
internal fun SamplingCaption(label: String, phase: GenerationActivityPhase, fraction: Float?, steps: Int) {
    val ink = AppTheme.colors.onSurface
    Column(Modifier.widthIn(max = 360.dp).padding(top = 10.dp).semantics {
        stateDescription = phase.description
        progressBarRangeInfo = fraction?.let { ProgressBarRangeInfo(it, 0f..1f) } ?: ProgressBarRangeInfo.Indeterminate
    }) {
        if (fraction == null) {
            Spacer(Modifier.height(14.dp))
        } else {
            ProgressTicks(fraction, steps = steps, describedByParent = true)
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.padding(end = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReplyWave(Modifier.size(34.dp, 22.dp))
                Text(if (phase == GenerationActivityPhase.Preparing) "Getting ready" else phase.description,
                    style = AppTheme.typography.labelLarge, color = ink)
            }
            Text(label, style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
        }
    }
}
