package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy

// Action glyphs share the same 24-unit artwork grid and visible size. Disclosure
// carets are subordinate to their labels. Both live inside a 48dp touch target.
internal val ChatIconSize = 20.dp
internal val ChatCaretSize = 16.dp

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
    val swap = remember { Animatable(1f) }
    val lastAction = remember { androidx.compose.runtime.mutableStateOf(icon to enabled) }
    LaunchedEffect(icon, enabled, motion) {
        val changed = lastAction.value != (icon to enabled)
        lastAction.value = icon to enabled
        if (motion && changed && enabled) {
            swap.snapTo(0f)
            swap.animateTo(1f, tween(215))
        } else swap.snapTo(1f)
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
                val arrival = swap.value
                scaleX = pressure.value * (.62f + .38f * arrival)
                scaleY = scaleX
                rotationZ = (1f - arrival) * -24f
                alpha = .4f + .6f * arrival
            })
        }
        if (primary) {
            FilledIconButton(onClick, target, enabled, interactionSource = interactions,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = AppTheme.colors.primary, contentColor = AppTheme.colors.onPrimary,
                ), content = content)
        } else {
            IconButton(onClick, target, enabled, interactionSource = interactions,
                colors = IconButtonDefaults.iconButtonColors(contentColor = AppTheme.colors.onSurface),
                content = content)
        }
    }
}
