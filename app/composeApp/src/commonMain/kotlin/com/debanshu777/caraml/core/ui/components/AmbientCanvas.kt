package com.debanshu777.caraml.core.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import com.debanshu777.caraml.core.drawer.LocalDrawerVisible
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Grain stays in screen coordinates so it never swims or scales with the pigment.
internal val paperGrainSource = """
    float speck(float2 cell) {
        float3 v = fract(cell.xyx * float3(0.1031, 0.1030, 0.0973));
        v += dot(v, v.yzx + 33.33);
        return fract((v.x + v.y) * v.z);
    }
    half4 main(float2 p) {
        float n = mix(speck(floor(p)), speck(floor(p * 0.47)), 0.28) - 0.5;
        half a = half(abs(n) * 0.105);
        return half4(half3(n > 0.0 ? a : 0.0), a);
    }
""".trimIndent()

// A soft, asymmetric pool with a denser rim on one side. Rasterize each pool at a
// fixed resolution. Only its layer transform changes over time, never the program.
private const val PoolPixels = 256
internal val poolSource = """
    uniform float4 pigment;
    half4 main(float2 p) {
        float2 uv = p / $PoolPixels.0 * 2.0 - 1.0;
        float2 q = uv;
        q.x += 0.21 * sin(4.1 * uv.y + 0.65) * (1.0 - uv.x * uv.x);
        q.y += 0.13 * sin(4.6 * uv.x - 0.32) * (1.0 - uv.y * uv.y);
        float d = length(q * float2(1.12, 1.0));
        float edge = smoothstep(-0.45, 0.65, uv.x - uv.y);
        float haze = 1.0 - smoothstep(0.05, 0.96, d);
        float lip = 1.0 - smoothstep(0.0, 0.21, abs(d - 0.56));
        float a = pigment.a * (0.82 * haze + 0.46 * edge * lip);
        return half4(pigment.rgb * a, a);
    }
""".trimIndent()

@Composable
internal expect fun Modifier.ambientShader(fallback: Brush, pigment: Color? = null): Modifier

@Composable
internal fun AmbientCanvas(
    modifier: Modifier = Modifier,
    reading: State<Float>? = null,
    pauseDrift: Boolean = false,
) {
    if (!AppTheme.softEffects) return
    val colors = AppTheme.colors
    val night = colors.background.luminance() < .45f
    val grain = rememberAuroraGrainBrush(AppTheme.auroraColors.grainTint)
    val motion = LocalAuroraMotionPolicy.current
    // Dense pages settle at the same frame as reduced motion. Only the creative workspace
    // keeps drifting while idle. Reading the phase in graphicsLayer skips composition.
    val phase = when {
        !motion.pulseEnabled -> null
        reading != null -> {
            // Keep the current phase across editing, text generation and drawer previews.
            val paused = pauseDrift || LocalDrawerVisible.current
            val drift = remember { Animatable(0f) }
            LaunchedEffect(drift, paused) {
                if (!paused) {
                    val cycle = (2 * PI).toFloat()
                    drift.snapTo(drift.value % cycle)
                    drift.animateTo(drift.value + cycle, infiniteRepeatable(tween(32_000, easing = LinearEasing)))
                }
            }
            drift.asState()
        }
        else -> {
            val arrival = remember { Animatable(-.22f) }
            LaunchedEffect(arrival, motion.focalEntranceMillis) {
                arrival.animateTo(0f, tween(motion.focalEntranceMillis))
            }
            arrival.asState()
        }
    }
    BoxWithConstraints(
        modifier.clipToBounds().background(colors.background),
        contentAlignment = Alignment.Center,
    ) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val side = with(LocalDensity.current) { PoolPixels.toDp() }
        // Keep the reading surface legible for very light or very dark custom seeds.
        val luminance = colors.primary.luminance()
        val strength = if (night) .52f - .21f * luminance else .38f + .21f * luminance
        val pigments = listOf(
            colors.tertiary.copy(alpha = if (night) .18f else .19f),
            colors.secondary.copy(alpha = if (night) .23f else .22f),
            colors.primary.copy(alpha = strength),
        )
        pigments.forEachIndexed { i, pigment ->
            val fallback = remember(pigment) {
                Brush.radialGradient(listOf(pigment, pigment.copy(alpha = 0f)))
            }
            Box(Modifier.requiredSize(side).graphicsLayer {
                val t = (phase?.value ?: 0f) + i * 2.1f
                val dock = reading?.value ?: .78f
                val x = when (i) { 0 -> .79f; 1 -> .08f; else -> .86f }
                val y = when (i) { 0 -> .08f; 1 -> .82f; else -> .55f + .35f * dock }
                translationX = width * (x - .5f + .14f * sin(t))
                translationY = height * (y - .5f + .085f * cos(t * 2f))
                val span = minOf(maxOf(width, height), minOf(width, height) * 2f) / PoolPixels
                scaleX = span * (.88f + .09f * sin(t))
                scaleY = span * (.75f + .1f * cos(t))
                rotationZ = i * 107f + 29f * sin(t)
                alpha = 1f - dock * (if (i == 0) .61f else .33f)
                compositingStrategy = CompositingStrategy.Offscreen
            }.ambientShader(fallback, pigment))
        }
        Box(Modifier.fillMaxSize().ambientShader(grain))
    }
}

@Composable
internal expect fun Modifier.projectionBlur(radiusPx: Float): Modifier
