package com.debanshu777.caraml.features.chat.presentation.components

import com.debanshu777.caraml.core.ui.components.brandPalTint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.theme.AuroraSurfaceLevel
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import com.debanshu777.caraml.core.ui.components.BrandPal
import com.debanshu777.caraml.core.ui.components.BrandPalState
import com.debanshu777.caraml.core.ui.components.CaraMLPane
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.features.chat.presentation.PendingLoadAction

@Composable
internal fun LoadActionRequiredScreen(
    action: PendingLoadAction,
    onConfirmLoad: (PendingLoadAction.ConfirmRisk) -> Unit,
    onAcceptAlternative: (PendingLoadAction) -> Unit,
    onRetryLoad: (PendingLoadAction.RetryQuarantined) -> Unit,
    onCancelLoad: (PendingLoadAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (title, detail) = when (action) {
        is PendingLoadAction.ConfirmRisk -> "Confirm model load" to
            "This configuration may put the device under heavy memory pressure."
        is PendingLoadAction.AcceptAlternative -> "Safer configuration available" to
            "A lower-resource configuration is available for this device."
        is PendingLoadAction.AcceptSafeAlternative -> "Safer configuration available" to
            "A lower-resource configuration is available for this device."
        is PendingLoadAction.RetryQuarantined -> "Previous load may have crashed" to
            "This exact configuration is paused. Retry it only if you accept the risk."
    }
    val compromises = when (action) {
        is PendingLoadAction.ConfirmRisk -> action.request.plan.compromises
        is PendingLoadAction.AcceptAlternative -> action.saferPlan.compromises
        is PendingLoadAction.AcceptSafeAlternative -> action.saferRequest.plan.compromises
        is PendingLoadAction.RetryQuarantined -> action.request.plan.compromises
    }
    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        CaraMLPane(
            modifier = Modifier.fillMaxWidth(),
            level = AuroraSurfaceLevel.Pane,
        ) {
            Column(modifier = Modifier.padding(AppTheme.spacing.spacing16)) {
                Text(title, style = AppTheme.typography.headingBase)
                Spacer(Modifier.height(AppTheme.spacing.spacing8))
                Text(detail, style = AppTheme.typography.bodyBase)
                if (compromises.isNotEmpty()) {
                    Spacer(Modifier.height(AppTheme.spacing.spacing12))
                    Text(
                        compromises.joinToString(separator = "\n") {
                            "• ${it.toString().lowercase().replace('_', ' ')}"
                        },
                        style = AppTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(AppTheme.spacing.spacing16))
                BrandButton(
                    onClick = {
                        when (action) {
                            is PendingLoadAction.ConfirmRisk -> onConfirmLoad(action)
                            is PendingLoadAction.AcceptAlternative -> onAcceptAlternative(action)
                            is PendingLoadAction.AcceptSafeAlternative -> onAcceptAlternative(action)
                            is PendingLoadAction.RetryQuarantined -> onRetryLoad(action)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when (action) {
                            is PendingLoadAction.ConfirmRisk -> "Continue"
                            is PendingLoadAction.AcceptAlternative -> "Use safer plan"
                            is PendingLoadAction.AcceptSafeAlternative -> "Use safer plan"
                            is PendingLoadAction.RetryQuarantined -> "Retry explicitly"
                        },
                    )
                }
                BrandButton(
                    style = BrandButtonStyle.Secondary,
                    onClick = { onCancelLoad(action) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
internal fun MissingComponentsScreen(
    missingComponentLabels: List<String>,
    modelName: String,
    onFixComponentsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
    ) {
        BrandPal(BrandPalState.Paused, Modifier.size(44.dp), tint = brandPalTint())

        Spacer(modifier = Modifier.height(AppTheme.spacing.spacing16))

        Text(
            text = "A few pieces are missing",
            style = AppTheme.typography.stateTitle,
            color = AppTheme.colors.onSurface
        )

        Spacer(modifier = Modifier.height(AppTheme.spacing.spacing8))

        Text(
            text = "$modelName requires additional components to run:",
            style = AppTheme.typography.bodyBase,
            color = AppTheme.colors.onSurface
        )

        Spacer(modifier = Modifier.height(AppTheme.spacing.spacing16))

        CaraMLPane(
            modifier = Modifier.fillMaxWidth(),
            level = AuroraSurfaceLevel.Pane,
        ) {
            Column(
                modifier = Modifier.padding(AppTheme.spacing.spacing16),
                verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8)
            ) {
                missingComponentLabels.forEach { label ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Text(
                            text = "•",
                            style = AppTheme.typography.bodyBase,
                            color = AppTheme.colors.error
                        )
                        Text(
                            text = label,
                            style = AppTheme.typography.bodyBase,
                            color = AppTheme.colors.onSurface
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(AppTheme.spacing.spacing24))

        BrandButton(
            onClick = onFixComponentsClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                AppIcons.Download,
                contentDescription = null,
                modifier = Modifier.size(ChatIconSize)
            )
            Spacer(modifier = Modifier.size(AppTheme.spacing.spacing8))
            Text("Download missing components")
        }
    }
}
