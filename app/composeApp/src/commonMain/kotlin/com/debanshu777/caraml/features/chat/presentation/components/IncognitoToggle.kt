package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme

/** A privacy change starts a new conversation. Never reclassify an existing transcript. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IncognitoToggle(
    incognito: Boolean,
    enabled: Boolean,
    hasMessages: Boolean,
    hasDraft: Boolean,
    onNewChat: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirm by remember(incognito) { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = AppTheme.colors
    val shape = AppTheme.shapes.small
    // When text is enlarged, the track can sit below the complete label. The
    // two still share one focus ring, one touch target and one switch action.
    FlowRow(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .then(if (focused) Modifier.border(2.dp, AppTheme.actionColor, shape) else Modifier)
            .toggleable(
                value = incognito,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactions,
                indication = LocalIndication.current,
                onValueChange = { checked ->
                    if (hasDraft || hasMessages) confirm = true else onNewChat(checked)
                },
            )
            .alpha(if (enabled) 1f else .38f)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(
            "Incognito",
            style = AppTheme.typography.labelSmall,
            color = if (incognito) AppTheme.actionColor else colors.onSurfaceVariant,
        )
        Box(
            modifier = Modifier
                .size(32.dp, 20.dp)
                .background(if (incognito) colors.primary else colors.surfaceContainerHighest, CircleShape)
                .border(1.dp, if (incognito) colors.primary else colors.outline, CircleShape)
                .padding(3.dp),
            contentAlignment = if (incognito) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.size(14.dp).background(if (incognito) colors.onPrimary else colors.onSurfaceVariant, CircleShape))
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(if (incognito) "Leave Incognito?" else "Start an incognito chat?") },
            text = {
                Text(when {
                    incognito -> "This chat and its draft will be discarded. Your new chat will save on this device."
                    hasDraft -> "Your unsent draft will be discarded. The new chat won’t appear in history."
                    else -> "Saved messages stay in history. The new chat won’t be saved."
                })
            },
            confirmButton = {
                TextButton(enabled = enabled, onClick = {
                    confirm = false
                    onNewChat(!incognito)
                }) {
                    Text(if (incognito) "Discard and leave" else "Start incognito chat")
                }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}
