package com.debanshu777.caraml.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.theme.AuroraSurfaceLevel

/** A translucent group with a single hairline. Navigation panels can opt out of the rim. */
@Composable
fun CaraMLPane(
    modifier: Modifier = Modifier,
    level: AuroraSurfaceLevel = AuroraSurfaceLevel.Pane,
    shape: Shape = AppTheme.shapes.medium,
    showBorder: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = level.containerColor(AppTheme.colors)
            .copy(alpha = if (AppTheme.softEffects) level.containerAlpha else 1f),
        contentColor = AppTheme.colors.onSurface,
        border = if (showBorder) BorderStroke(
            AppTheme.dimensions.size1,
            AppTheme.colors.onSurface.copy(alpha = .11f)
        ) else null,
        shadowElevation = if (AppTheme.softEffects && level == AuroraSurfaceLevel.Floating)
            AppTheme.dimensions.size3
        else
            AppTheme.dimensions.size0,
    ) {
        Column(content = content)
    }
}
