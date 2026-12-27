package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy

// Action glyphs share the same 24-unit artwork grid and visible size. Disclosure
// carets are subordinate to their labels. Both live inside a 48dp touch target.
internal val ChatIconSize = 20.dp
internal val ChatCaretSize = 16.dp

/** Keep the action nodes mounted during generation. Only the visible child is measured,
 * placed, hit tested or exposed to accessibility. */
@Composable
internal fun ChatActionSlot(
    writing: Boolean,
    modifier: Modifier = Modifier,
    status: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        Row(
            modifier = if (writing) Modifier.clearAndSetSemantics {}.layout { _, _ -> layout(0, 0) {} }
                else Modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            content = actions,
        )
        if (writing) status()
    }
}

/** Compact artwork inside a stable 48dp target; tooltip and semantics name each action. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatIconAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val pressed by interactions.collectIsPressedAsState()
    val motion = LocalAuroraMotionPolicy.current.spatialTransitionsEnabled
    val pressure = animateFloatAsState(
        if (pressed && motion) .83f else 1f, tween(if (pressed) 75 else 160),
        label = "Chat action pressure",
    )
    // Re-enabling every earlier Edit action at completion only changes its tint.
    val swap = remember { mutableFloatStateOf(1f) }
    val lastIcon = remember { mutableStateOf(icon) }
    LaunchedEffect(icon, motion) {
        val changed = lastIcon.value != icon
        lastIcon.value = icon
        if (motion && changed && enabled) {
            swap.floatValue = 0f
            animate(0f, 1f, animationSpec = tween(215)) { value, _ -> swap.floatValue = value }
        } else swap.floatValue = 1f
    }
    val focusColor = AppTheme.actionColor
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        val target = modifier.size(48.dp).drawWithContent {
            drawContent()
            if (focused) drawCircle(focusColor, radius = size.minDimension / 2 - 1.dp.toPx(),
                style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        }
        val content: @Composable () -> Unit = {
            Icon(icon, contentDescription = label, modifier = Modifier.size(ChatIconSize).graphicsLayer {
                val arrival = swap.floatValue
                scaleX = pressure.value * (.62f + .38f * arrival)
                scaleY = scaleX
                rotationZ = (1f - arrival) * -24f
                alpha = .4f + .6f * arrival
            })
        }
        if (primary) {
            // Send becomes Stop in place. Keep pressure and focus without a trailing ripple.
            CompositionLocalProvider(LocalRippleConfiguration provides null) {
                FilledIconButton(onClick, target, enabled, interactionSource = interactions,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = AppTheme.colors.primary, contentColor = AppTheme.colors.onPrimary,
                    ), content = content)
            }
        } else {
            IconButton(onClick, target, enabled, interactionSource = interactions,
                colors = IconButtonDefaults.iconButtonColors(contentColor = AppTheme.colors.onSurface),
                content = content)
        }
    }
}
