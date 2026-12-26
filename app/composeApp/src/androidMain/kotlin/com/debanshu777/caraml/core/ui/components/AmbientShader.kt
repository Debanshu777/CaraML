package com.debanshu777.caraml.core.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity

// ShaderX's Android artifact requires API 31. Keep the app usable from API 28.
@Composable
internal actual fun Modifier.ambientShader(fallback: Brush, pigment: Color?): Modifier {
    val brush = remember(pigment) {
        if (Build.VERSION.SDK_INT >= 33) runtimeBrush(pigment) else null
    }
    return drawBehind {
        if (brush != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            drawRect(brush)
        } else {
            drawRect(fallback, alpha = if (pigment == null) .045f else 1f)
        }
    }
}

@RequiresApi(33)
private fun runtimeBrush(pigment: Color?): Brush? = try {
    val shader = RuntimeShader(if (pigment == null) paperGrainSource else poolSource)
    if (pigment != null) {
        shader.setFloatUniform("pigment", pigment.red, pigment.green, pigment.blue, pigment.alpha)
    }
    ShaderBrush(shader)
} catch (_: IllegalArgumentException) {
    null
}

@Composable
internal actual fun Modifier.projectionBlur(radiusPx: Float): Modifier =
    if (Build.VERSION.SDK_INT >= 31) blur(with(LocalDensity.current) { radiusPx.toDp() }) else this
