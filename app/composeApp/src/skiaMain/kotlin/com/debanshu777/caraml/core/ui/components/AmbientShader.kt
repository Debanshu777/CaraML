package com.debanshu777.caraml.core.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeShader
import com.debanshu.shaderlab.shaderx.compose.shaderEffect
import com.debanshu.shaderlab.shaderx.effect.impl.NativeBlurEffect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.impl.use

// ShaderX 0.2.0's background renderer calls an older Skiko makeShader signature.
// Compile the same source against this app's Skiko until the binaries line up.
@Composable
internal actual fun Modifier.ambientShader(fallback: Brush, pigment: Color?): Modifier {
    val shader = remember(pigment) {
        try {
            RuntimeEffect.makeForShader(if (pigment == null) paperGrainSource else poolSource).use { program ->
                RuntimeShaderBuilder(program).use { builder ->
                    if (pigment != null) {
                        builder.uniform("pigment", pigment.red, pigment.green, pigment.blue, pigment.alpha)
                    }
                    builder.makeShader()
                }
            }
        } catch (_: Exception) {
            null
        }
    }
    DisposableEffect(shader) { onDispose { shader?.close() } }
    val brush = remember(shader) { shader?.let { ShaderBrush(it.asComposeShader()) } }
    return drawBehind {
        if (brush != null) drawRect(brush)
        else drawRect(fallback, alpha = if (pigment == null) .045f else 1f)
    }
}

@Composable
internal actual fun Modifier.projectionBlur(radiusPx: Float): Modifier =
    shaderEffect(remember(radiusPx) { NativeBlurEffect(radiusPx) })
