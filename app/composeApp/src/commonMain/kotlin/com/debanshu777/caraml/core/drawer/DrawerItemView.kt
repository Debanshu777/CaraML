package com.debanshu777.caraml.core.drawer

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme

@Composable
fun DrawerItemView(
    item: DrawerItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    dense: Boolean = false,
) {
    val ink = AppTheme.colors.onSurface
    val backdrop = AppTheme.colors.primary.copy(alpha = .17f).compositeOver(AppTheme.colors.surface)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .heightIn(min = if (dense) 48.dp else 58.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) backdrop else Color.Transparent)
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = if (selected) "${item.title}, selected" else item.title
                this.selected = selected
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = if (showLabel) AppTheme.spacing.spacing16 else AppTheme.spacing.spacing12, vertical = if (dense) AppTheme.spacing.spacing8 else AppTheme.spacing.spacing16),
            horizontalArrangement = if (showLabel) Arrangement.spacedBy(14.dp) else Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = if (selected) AppTheme.actionColor else ink,
            )
            if (showLabel) {
                Text(
                    text = item.title,
                    style = AppTheme.typography.sidebarLabel16,
                    color = ink,
                    modifier = Modifier.weight(1f),
                )
                if (selected) Box(Modifier.size(7.dp).background(AppTheme.actionColor, CircleShape))
            }
        }
    }
}
