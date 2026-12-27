package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.brandPalTint
import com.debanshu777.caraml.core.ui.components.glint

/** Miniatures share the horizon's paper, sun and four-point highlights. The row names the action. */
@Composable
internal fun IdeaStamp(subject: IdeaSubject) {
    val ink = AppTheme.brandColors.ink
    val paper = lerp(ink, androidx.compose.ui.graphics.Color.White, .94f)
    val sun = brandPalTint()
    val mist = lerp(paper, AppTheme.colors.secondary, .40f)
    val hill = lerp(ink, AppTheme.colors.secondary, .68f)
    Canvas(Modifier.size(48.dp, 36.dp).clip(AppTheme.shapes.small)) {
        scale(size.width / 48f, size.height / 36f, pivot = Offset.Zero) {
            val night = subject == IdeaSubject.Night || subject == IdeaSubject.Noodles
            drawRect(if (night) ink else mist, size = Size(48f, 36f))
            when (subject) {
                IdeaSubject.Notes -> rotate(-9f, Offset(24f, 18f)) {
                    drawRoundRect(hill, Offset(12f, 6f), Size(24f, 28f), CornerRadius(3f))
                    drawRoundRect(paper, Offset(10f, 4f), Size(24f, 27f), CornerRadius(3f))
                    for (y in listOf(12f, 17f, 22f)) {
                        drawLine(ink, Offset(15f, y), Offset(if (y < 22f) 28f else 23f, y), 1.5f, StrokeCap.Round)
                    }
                    drawCircle(sun, 5f, Offset(33f, 8f))
                }
                IdeaSubject.Letter -> rotate(9f, Offset(24f, 18f)) {
                    drawRoundRect(paper, Offset(7f, 8f), Size(34f, 22f), CornerRadius(3f))
                    drawPath(Path().apply {
                        moveTo(8f, 10f); lineTo(24f, 21f); lineTo(40f, 10f)
                    }, ink, style = Stroke(1.6f))
                    drawCircle(sun, 4.3f, Offset(24f, 20f))
                }
                IdeaSubject.Noodles -> {
                    drawCircle(mist, 3f, Offset(38f, 7f))
                    glint(Offset(8f, 11f), 3f, paper)
                    for (x in listOf(19f, 25f)) {
                        drawPath(Path().apply {
                            moveTo(x, 14f); cubicTo(x + 4f, 10f, x - 4f, 9f, x, 5f)
                        }, paper, style = Stroke(1.6f, cap = StrokeCap.Round))
                    }
                    drawLine(paper, Offset(28f, 19f), Offset(40f, 12f), 1.6f, StrokeCap.Round)
                    drawArc(sun, 0f, 180f, true, Offset(9f, 6f), Size(30f, 24f))
                    drawOval(paper, Offset(9f, 15f), Size(30f, 6f))
                    drawOval(hill, Offset(13f, 17f), Size(22f, 3f))
                    drawLine(sun, Offset(18f, 30f), Offset(30f, 30f), 2f, StrokeCap.Round)
                }
                IdeaSubject.Hills, IdeaSubject.Cloud -> {
                    drawCircle(sun, 7f, Offset(33f, 12f))
                    if (subject == IdeaSubject.Cloud) {
                        drawCircle(paper, 8f, Offset(19f, 12f))
                        drawRoundRect(paper, Offset(6f, 10f), Size(30f, 10f), CornerRadius(6f))
                    }
                    drawPath(Path().apply {
                        moveTo(0f, 22f); quadraticTo(10f, 10f, 24f, 22f)
                        quadraticTo(36f, 31f, 48f, 20f); lineTo(48f, 36f); lineTo(0f, 36f); close()
                    }, hill)
                    drawPath(Path().apply {
                        moveTo(0f, 30f); cubicTo(20f, 34f, 36f, 11f, 48f, 20f)
                        lineTo(48f, 36f); lineTo(0f, 36f); close()
                    }, ink)
                }
                IdeaSubject.Night -> {
                    drawCircle(sun, 5f, Offset(32f, 9f))
                    glint(Offset(11f, 8f), 3f, paper)
                    drawRoundRect(hill, Offset(-4f, 16f), Size(45f, 14f), CornerRadius(5f))
                    for (x in 1..31 step 10) {
                        drawRoundRect(paper, Offset(x.toFloat(), 19f), Size(6f, 5f), CornerRadius(1f))
                    }
                    drawLine(sun, Offset(0f, 28f), Offset(39f, 28f), 2f)
                    drawLine(mist, Offset(0f, 32f), Offset(48f, 32f), 1f)
                }
            }
        }
    }
}
