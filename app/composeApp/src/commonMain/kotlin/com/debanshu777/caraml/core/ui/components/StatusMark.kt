package com.debanshu777.caraml.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.icons.AppIcons

@Composable
fun StatusMark(
    label: String,
    contentDescription: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    containerColorOverride: Color? = null,
    contentColorOverride: Color? = null,
) {
    val ink = contentColorOverride ?: AppTheme.colors.onSurface
    val tint = containerColorOverride ?: AppTheme.colors.onSurface.copy(alpha = .07f)
    val shape = AppTheme.shapes.extraSmall
    Row(
        modifier = modifier
            .semantics(mergeDescendants = true) { stateDescription = contentDescription }
            .background(tint.compositeOver(AppTheme.colors.surface), shape)
            .border(1.dp, ink.copy(alpha = .10f), shape)
            .padding(horizontal = AppTheme.spacing.spacing8, vertical = AppTheme.spacing.spacing4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(AppTheme.dimensions.size14), tint = ink)
        Spacer(modifier = Modifier.width(AppTheme.spacing.spacing4))
        Text(label, Modifier.weight(1f, fill = false), style = AppTheme.typography.labelSmall, color = ink)
    }
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun StatusMarkPreview(){
    MaterialTheme {
        StatusMark(
            label = "Model downloaded",
            contentDescription = "Model downloaded",
            icon = AppIcons.CheckCircle,
        )
    }
}
