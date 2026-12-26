package com.debanshu777.caraml.features.settings.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.data.settings.RECENTLY_VIEWED_MODELS_LIMIT
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.theme.AuroraSurfaceLevel
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle

@Composable
internal fun PrivacySettingsSection(
    change: PrivacyChange?,
    canResetCalibration: Boolean,
    onConfirm: (PrivacyAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmation by remember { mutableStateOf<PrivacyAction?>(null) }
    val busy = change?.status == PrivacyStatus.Working
    val spacing = AppTheme.spacing
    Column(modifier.fillMaxWidth().testTag("settings-section-privacy")) {
        SettingsSectionHeader(
            title = "Privacy & inference",
            supportingText = "Models run on this device. When you browse or download models, CaraML sends " +
                "catalog requests, search terms and model IDs to Hugging Face.",
        )
        Text(
            "Chat history",
            style = AppTheme.typography.preferenceTitle,
            color = AppTheme.colors.onSurface,
            modifier = Modifier.padding(top = spacing.spacing16, bottom = spacing.spacing4),
        )
        Text(
            "CaraML saves chat text and generated media on this device without extra encryption. Incognito chats stay out of history. " +
                "To remove a chat, open Search chats in the sidebar, then choose Delete chat from its menu. " +
                "Branches keep their own copies.",
            style = AppTheme.typography.bodySmall,
            color = AppTheme.colors.onSurfaceVariant,
            modifier = Modifier.padding(bottom = spacing.spacing12),
        )
        SettingsRowDivider("settings-divider-chat-history")
        SettingsPreferenceRow(
            title = "Recent model views",
            description = "CaraML remembers the last $RECENTLY_VIEWED_MODELS_LIMIT model pages you opened on this device.",
        ) {
            BrandButton(
                onClick = { confirmation = PrivacyAction.RecentViews },
                style = BrandButtonStyle.Secondary,
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Clear recent model views" },
            ) { Text("Clear views") }
        }
        if (change?.action == PrivacyAction.RecentViews) PrivacyFeedback(change)
        SettingsRowDivider("settings-divider-recent-views")
        SettingsPreferenceRow(
            title = "Performance estimates",
            description = "CaraML stores calibration and model performance measurements locally to improve recommendations.",
        ) {
            BrandButton(
                onClick = { confirmation = PrivacyAction.Performance },
                style = BrandButtonStyle.Secondary,
                enabled = !busy && canResetCalibration,
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Reset performance data" },
            ) { Text("Reset data") }
        }
        if (change?.action == PrivacyAction.Performance) PrivacyFeedback(change)
    }
    confirmation?.let { action ->
        val clearViews = action == PrivacyAction.RecentViews
        AlertDialog(
            onDismissRequest = { confirmation = null },
            shape = AppTheme.shapes.extraLarge,
            containerColor = AuroraSurfaceLevel.Floating.containerColor(AppTheme.colors),
            title = { Text(if (clearViews) "Clear recent model views?" else "Reset performance data?") },
            text = {
                Text(
                    if (clearViews) {
                        "This removes the local list and its recovery copy. Chats, downloads and performance data stay on this device."
                    } else {
                        "This clears saved measurements. Future model runs can add new ones. " +
                            "Safety blocks, your preferences and recent model views stay in place."
                    },
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                BrandButton(
                    onClick = {
                        confirmation = null
                        onConfirm(action)
                    },
                    enabled = !busy && (clearViews || canResetCalibration),
                    style = BrandButtonStyle.Destructive,
                ) { Text(if (clearViews) "Clear" else "Reset") }
            },
            dismissButton = {
                BrandButton(onClick = { confirmation = null }, style = BrandButtonStyle.Secondary) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun PrivacyFeedback(change: PrivacyChange) {
    val clearViews = change.action == PrivacyAction.RecentViews
    val message = when (change.status) {
        PrivacyStatus.Working -> if (clearViews) "Clearing recent views…" else "Resetting performance data…"
        PrivacyStatus.Complete -> if (clearViews) "Recent views cleared." else "Performance data reset."
        PrivacyStatus.Failed -> if (clearViews) "Couldn’t clear recent views. Try again."
            else "Couldn’t reset performance data. Try again."
    }
    Text(
        message,
        style = AppTheme.typography.bodySmall,
        color = if (change.status == PrivacyStatus.Failed) AppTheme.colors.error else AppTheme.colors.onSurface,
        modifier = Modifier.padding(bottom = AppTheme.spacing.spacing12).semantics { liveRegion = LiveRegionMode.Polite },
    )
}
