package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.nextDown

@Composable
internal fun ContextProgressIndicator(
    contextUsed: Int,
    contextLimit: Int,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
) {
    if (contextLimit <= 0) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val motion = LocalAuroraMotionPolicy.current
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val pressed = interactions.collectIsPressedAsState()
    val focused = interactions.collectIsFocusedAsState()
    val accent = AppTheme.actionColor
    // Keep the label in its own layer so revealing it never redraws the editor.
    val opacity = remember { Animatable(0f) }
    LaunchedEffect(motion.opacityDurationMillis) {
        snapshotFlow { expanded }.collectLatest { visible ->
            if (visible) opacity.animateTo(1f, tween(motion.opacityDurationMillis))
            else opacity.snapTo(0f)
        }
    }
    val used = contextUsed.coerceAtLeast(0)
    val full = used >= contextLimit
    val reportedProgress = if (full) 1f else (used.toFloat() / contextLimit).coerceAtMost(1f.nextDown())
    // Small token batches draw their true value in this frame, without scheduling
    // another animation frame. Interpolate only a larger jump between reports.
    val previous = remember { ContextReport(reportedProgress) }
    val from = remember(reportedProgress) { previous.fraction }
    SideEffect { previous.fraction = reportedProgress }
    val fill = if (motion.spatialTransitionsEnabled && reportedProgress - from >= .01f) {
        val arc = remember { Animatable(from) }
        LaunchedEffect(reportedProgress) { arc.animateTo(reportedProgress, tween(180)) }
        arc
    } else null
    fun progress() = fill?.value ?: reportedProgress
    Row(
        // Keep label and arc updates inside the slot, above the editor glass.
        modifier = modifier.fillMaxWidth().graphicsLayer(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Retain one measured label while collapsed. The button still announces every
        // report and opening the label uses the current count before the first fade frame.
        val label = remember(contextLimit, used.takeIf { expanded }) { "$used / $contextLimit" }
        BasicText(
            text = label,
            modifier = Modifier.weight(1f).graphicsLayer {
                alpha = opacity.value
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }.semantics { hideFromAccessibility() },
            style = AppTheme.typography.numeric12.copy(
                color = AppTheme.colors.onSurfaceVariant, textAlign = TextAlign.End,
            ),
            maxLines = 1,
            softWrap = false,
            autoSize = ContextCountSize,
        )
        Box(
            modifier = Modifier.size(48.dp).graphicsLayer()
                .drawBehind {
                    if (pressed.value) drawCircle(accent, radius = 20.dp.toPx(), alpha = .12f)
                    if (focused.value) drawCircle(
                        accent, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()),
                    )
                }
                .semantics {
                    contentDescription = "Context usage, $used of $contextLimit tokens" + if (full) ", full" else ""
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                    onClick(label = if (expanded) "Collapse context usage" else "Expand context usage", action = null)
                }
                .clickable(interactionSource = interactions, indication = null, role = Role.Button) {
                    expanded = !expanded
                },
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(
                // Leave a visible gap until full, even if the true gap is subpixel.
                progress = { if (full) progress() else minOf(progress(), .97f) },
                modifier = Modifier.size(24.dp).testTag("chat-context-ring").semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(progress(), 0f..1f)
                },
                color = accent,
                trackColor = AppTheme.colors.onSurfaceVariant.copy(alpha = .26f),
                strokeWidth = 2.dp,
                strokeCap = StrokeCap.Butt,
                gapSize = 0.dp,
            )
        }
    }
}

private class ContextReport(var fraction: Float)

// Try the normal size first. Most token updates need only this one layout.
private data object ContextCountSize : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        for (size in 12 downTo 9) {
            if (!performLayout(constraints, text, size.sp).hasVisualOverflow) return size.sp
        }
        return 8.sp
    }
}
