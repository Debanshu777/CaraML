package com.debanshu777.caraml.features.settings.presentation

import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.BorderStroke
import com.debanshu777.caraml.core.ui.icons.AppIcons
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme

@Composable
internal fun SettingFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    selectedIndicatorTestTag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = AppTheme.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = AppTheme.typography.labelLarge) },
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp).testTag(selectedIndicatorTestTag),
                )
            }
        } else {
            null
        },
        enabled = enabled,
        modifier = modifier
            .sizeIn(minWidth = AppTheme.spacing.spacing48, minHeight = AppTheme.spacing.spacing48)
            .semantics { role = Role.RadioButton },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surface.copy(alpha = if (AppTheme.softEffects) .52f else 1f),
            selectedContainerColor = colors.primary.copy(alpha = .16f).compositeOver(colors.surface),
            selectedLabelColor = colors.onSurface,
            selectedLeadingIconColor = AppTheme.actionColor,
        ),
        shape = AppTheme.shapes.medium,
        border = BorderStroke(1.dp, if (selected && enabled) AppTheme.actionColor.copy(alpha = .52f)
            else colors.onSurface.copy(alpha = .12f)),
    )
}
