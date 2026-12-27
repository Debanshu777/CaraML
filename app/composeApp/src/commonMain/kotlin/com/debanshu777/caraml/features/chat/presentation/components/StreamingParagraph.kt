package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.mikepenz.markdown.annotator.annotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.elements.MarkdownText

private class InkRun {
    var text = ""
    var from = 0
}

/**
 * Paint only the new glyphs with a brief lift and ink wash. The Markdown renderer owns
 * shaping, wrapping, links and semantics, and always receives the whole paragraph immediately.
 */
@Composable
internal fun StreamingParagraph(model: MarkdownComponentModel) {
    val style = model.typography.paragraph
    val settings = annotatorSettings()
    val styled = buildAnnotatedString {
        pushStyle(style.toSpanStyle())
        buildMarkdownAnnotatedString(content = model.content, node = model.node, annotatorSettings = settings)
        pop()
    }
    val run = remember { InkRun() }
    val ink = remember { Animatable(1f) }
    val paint = remember { Paint() }
    val accent = AppTheme.actionColor
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    LaunchedEffect(styled.text) {
        val old = run.text
        run.text = styled.text
        // Reinterpreting Markdown delimiters or restoring a long block must not replay it.
        if (!run.text.startsWith(old) || run.text.length - old.length !in 1..80) {
            ink.snapTo(1f)
        } else {
            run.from = old.length
            ink.snapTo(0f)
            ink.animateTo(1f, tween(210, easing = LinearOutSlowInEasing))
        }
    }
    MarkdownText(
        content = styled, node = model.node, style = style, sourceContent = model.content,
        onTextLayout = { measured, _ -> layout = measured },
        modifier = Modifier.drawWithContent {
            val measured = layout
            val progress = ink.value
            if (progress >= 1f || measured == null || measured.layoutInput.text.text != run.text ||
                run.from !in run.text.indices
            ) {
                drawContent()
                return@drawWithContent
            }
            val area = measured.getPathForRange(run.from, run.text.length)
            clipPath(area, ClipOp.Difference) { this@drawWithContent.drawContent() }
            paint.alpha = .72f + .28f * progress
            paint.colorFilter = ColorFilter.tint(accent.copy(alpha = .68f * (1f - progress)), BlendMode.SrcAtop)
            clipPath(area) {
                drawContext.canvas.withSaveLayer(area.getBounds(), paint) {
                    translate(top = 2.dp.toPx() * (1f - progress)) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
        },
    )
}
