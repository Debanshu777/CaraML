package com.debanshu777.caraml.core.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme

/** Only known fractions belong on this scale. A caption may own the accessible value. */
@Composable
internal fun ProgressTicks(
    fraction: Float,
    modifier: Modifier = Modifier,
    steps: Int = 48,
    describedByParent: Boolean = false,
) {
    val value = fraction.coerceIn(0f, 1f)
    val animation = if (AppTheme.motion.spatialTransitionsEnabled) {
        animateFloatAsState(value, tween(180), label = "Reported progress")
    } else null
    // Read at draw and semantics time. The row does not recompose on each animation frame.
    fun displayed() = animation?.value ?: value
    val accent = AppTheme.actionColor
    val track = AppTheme.colors.onSurface.copy(alpha = .23f)
    Canvas(
        modifier.fillMaxWidth().height(14.dp)
            .then(if (describedByParent) Modifier else Modifier.semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(displayed(), 0f..1f)
            }),
    ) {
        // A short sampling budget still gets a full scale, with equal ticks per step.
        val count = if (steps in 1..12) steps * (48 / steps) else steps.coerceIn(12, 48)
        val pitch = size.width / count
        val filled = displayed() * count
        val stroke = minOf(pitch * .53f, 3.dp.toPx())
        for (i in 0 until count) {
            val start = (i + .5f) * pitch
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - start else start
            val lit = (filled - i).coerceIn(0f, 1f)
            val dy = size.height * (.16f + lit * .24f)
            drawLine(
                if (lit > 0f) accent else track,
                Offset(x, center.y - dy), Offset(x, center.y + dy),
                strokeWidth = stroke, cap = StrokeCap.Round,
            )
        }
    }
}
