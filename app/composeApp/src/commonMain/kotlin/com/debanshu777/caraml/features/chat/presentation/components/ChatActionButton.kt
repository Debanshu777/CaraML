package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme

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
            Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp))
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
