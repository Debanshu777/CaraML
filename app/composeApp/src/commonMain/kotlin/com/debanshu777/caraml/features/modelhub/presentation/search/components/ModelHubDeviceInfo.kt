package com.debanshu777.caraml.features.modelhub.presentation.search.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.debanshu777.caraml.core.drawer.LocalDrawerController
import com.debanshu777.caraml.core.drawer.LocalNavigationMenuAction
import com.debanshu777.caraml.core.platform.BackendStatus
import com.debanshu777.caraml.core.platform.PowerPolicyState
import com.debanshu777.caraml.core.platform.ResourceSnapshot
import com.debanshu777.caraml.core.platform.ThermalState
import com.debanshu777.caraml.core.recommendation.RecommendationProfile
import com.debanshu777.caraml.core.rating.ui.formatStorageBytes
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.AppBarIconSize
import com.debanshu777.caraml.core.ui.components.BrandIconButton
import com.debanshu777.caraml.core.ui.components.BrandPageHeader
import com.debanshu777.caraml.core.ui.components.CaraMLPane
import com.debanshu777.caraml.core.ui.components.FrostedPageScaffold
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.core.ui.layout.AppContentKind
import com.debanshu777.caraml.core.ui.layout.LocalContentEndInset
import com.debanshu777.caraml.features.modelhub.presentation.search.StorageInfoUiState
import com.debanshu777.caraml.features.settings.presentation.label

internal fun deviceGuidance(resources: ResourceSnapshot?): String = when {
    resources?.thermalState == ThermalState.CRITICAL || resources?.thermalState == ThermalState.SERIOUS ->
        "Your device is hot. Pause generation and let it cool before you try again."
    resources?.lowMemory == true || resources?.additionalAllocatableHostBytes == 0L ->
        "Memory is low. Close other apps, then refresh to check model fit again. A smaller model may help."
    resources?.powerPolicyState == PowerPolicyState.POWER_SAVER ->
        "Power saving is on. Responses may take longer. Try a smaller model for shorter waits."
    resources?.additionalAllocatableHostBytes == null ->
        "Available memory is unknown. Start with a smaller model and check the estimate before downloading."
    else -> "Storage holds your files. Memory runs the model and its conversation. Refresh to check loaded models again."
}

/** Platform readings remain optional: an unavailable measurement is never presented as zero. */
@Composable
internal fun ModelHubDeviceInfo(
    storageInfo: StorageInfoUiState,
    profile: RecommendationProfile?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenProfile: (() -> Unit)?,
    modifier: Modifier = Modifier,
    backContentDescription: String = "Back to models",
    onOpenDownloads: (() -> Unit)? = null,
) {
    val navigationMenuAction = LocalNavigationMenuAction.current
    val drawerController = if (navigationMenuAction != null) LocalDrawerController.current else null
    if (LocalNavigationEventDispatcherOwner.current != null) {
        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = drawerController?.isOpen != true,
            onBackCompleted = onBack,
        )
    }
    FrostedPageScaffold(
        kind = AppContentKind.ModelHub,
        modifier = modifier,
        header = {
            BrandPageHeader(
                title = "Your device",
                navigationAction = onBack,
                navigationIcon = AppIcons.Back,
                navigationContentDescription = backContentDescription,
                actions = {
                    BrandIconButton(onClick = onRefresh, modifier = Modifier.size(AppTheme.spacing.spacing48)) {
                        Icon(AppIcons.Refresh, contentDescription = "Refresh device info", modifier = Modifier.size(AppBarIconSize))
                    }
                },
            )
        },
    ) { insets ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(insets).padding(end = LocalContentEndInset.current)
                .padding(vertical = AppTheme.spacing.spacing12)
                .testTag("model-device-info"),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing16),
        ) {
            val hasReadings = storageInfo.totalDeviceBytes > 0L || storageInfo.deviceHints != null ||
                storageInfo.hardwareProfile != null || storageInfo.resourceSnapshot != null
            if (!hasReadings) {
                ModelHubStateView(
                    kind = if (storageInfo.hasSampled) ModelHubStateKind.Error else ModelHubStateKind.Loading,
                    title = "Device info unavailable",
                    message = if (storageInfo.hasSampled) "We couldn't read your device details. You can still explore models; fit estimates may need more information." else "Reading your device…",
                    actionLabel = if (storageInfo.hasSampled) "Check again" else null,
                    onAction = if (storageInfo.hasSampled) onRefresh else null,
                )
            } else {
                DeviceStorageCard(storageInfo, onOpenDownloads)
                val hints = storageInfo.deviceHints
                val resources = storageInfo.resourceSnapshot
                val budget = hints?.memoryBudgetMB?.takeIf { it > 0 }?.let { formatStorageBytes(it * 1024L * 1024L) } ?: "Unavailable"
                val available = resources?.additionalAllocatableHostBytes?.takeIf { it >= 0 }?.let(::formatStorageBytes) ?: "Unavailable"
                DevicePanel {
                    DeviceSectionLabel(AppIcons.Memory, "Memory")
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (LocalDensity.current.fontScale >= 1.5f || maxWidth < 280.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing16)) {
                                DeviceMetric("Memory budget", budget)
                                DeviceMetric("Available to app", available)
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing16)) {
                                DeviceMetric("Memory budget", budget, Modifier.weight(1f))
                                DeviceMetric("Available to app", available, Modifier.weight(1f))
                            }
                        }
                    }
                }
                val hardware = storageInfo.hardwareProfile
                val cpuCores = (hardware?.logicalCoreCount ?: hints?.totalCoreCount)?.takeIf { it > 0 }
                val backends = hardware?.backends?.filter {
                    it.status == BackendStatus.AVAILABLE && (cpuCores == null || it.kind.name != "CPU")
                }?.joinToString(" · ") { it.kind.name }.orEmpty()
                DevicePanel {
                    DeviceSectionLabel(AppIcons.Compute, "Compute")
                    Text(listOfNotNull(
                        cpuCores?.let { "$it CPU cores" },
                        backends.takeIf(String::isNotEmpty),
                    ).joinToString(" · ").ifEmpty { "Unavailable" }, style = AppTheme.typography.preferenceTitle)
                }
                Text(deviceGuidance(resources),
                    style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
            }
            if (profile != null && onOpenProfile != null) {
                Surface(onClick = onOpenProfile, shape = AppTheme.shapes.large,
                    color = AppTheme.colors.surface.copy(alpha = if (AppTheme.softEffects) .65f else 1f),
                    border = BorderStroke(1.dp, AppTheme.colors.onSurface.copy(alpha = .11f)),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Change profile" },
                ) {
                    Row(Modifier.padding(AppTheme.spacing.spacing16), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12)) {
                        Icon(AppIcons.Profile, null, tint = AppTheme.actionColor)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4)) {
                            Text("Your model profile", style = AppTheme.typography.preferenceTitle)
                            Text("Risk · ${profile.riskTolerance.label()}\nPriority · ${profile.optimizationPriority.label()}",
                                style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
                        }
                        Icon(AppIcons.ChevronRight, null)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ModelHubBackHeader(onBack: () -> Unit, contentDescription: String = "Navigate back", label: String? = "Models") {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12),
    ) {
        BrandIconButton(onClick = onBack, modifier = Modifier.size(AppTheme.spacing.spacing48).semantics { this.contentDescription = contentDescription }) {
            Icon(AppIcons.Back, contentDescription = null, modifier = Modifier.size(AppBarIconSize))
        }
        label?.let { Text(it, style = AppTheme.typography.bodyBase, color = AppTheme.colors.onSurface) }
    }
}

@Composable
private fun DeviceStorageCard(info: StorageInfoUiState, onOpenDownloads: (() -> Unit)?) {
    DevicePanel() {
        DeviceSectionLabel(AppIcons.Storage, "Storage")
        if (info.totalDeviceBytes > 0L) {
            val available = info.availableDeviceBytes.coerceIn(0L, info.totalDeviceBytes)
            Text("${formatStorageBytes(available)} free", style = AppTheme.typography.heroTitle.copy(fontFeatureSettings = "tnum"))
            StorageGauge(1f - available.toFloat() / info.totalDeviceBytes)
            Text("${formatStorageBytes(info.totalDeviceBytes - available)} used of ${formatStorageBytes(info.totalDeviceBytes)}",
                style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
        } else {
            Text("Storage reading unavailable", style = AppTheme.typography.bodyBase)
        }
        Text("Your models use ${formatStorageBytes(info.usedByModelsBytes)}",
            style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
        if (onOpenDownloads != null) {
            ModelHubAction("Manage downloads", onClick = onOpenDownloads)
        }
    }
}

@Composable
private fun StorageGauge(used: Float) {
    val value = animateFloatAsState(used, AppTheme.motion.statusSpec(), label = "Storage used")
    val filled = AppTheme.colors.primary
    val track = AppTheme.colors.onSurface.copy(alpha = .16f)
    Canvas(Modifier.fillMaxWidth().height(32.dp).progressSemantics(used)) {
        val count = (size.width / 6.dp.toPx()).toInt().coerceAtLeast(1)
        val pitch = size.width / count
        val fraction = value.value.coerceIn(0f, 1f)
        for (i in 0 until count) {
            val start = pitch * (i + .5f)
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - start else start
            val half = size.height * (if (i % 5 == 0) .43f else .29f)
            drawLine(
                if ((i + .5f) / count < fraction) filled else track,
                Offset(x, center.y - half), Offset(x, center.y + half),
                strokeWidth = pitch * .53f, cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun DevicePanel(content: @Composable () -> Unit) {
    CaraMLPane(modifier = Modifier.fillMaxWidth(), shape = AppTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(AppTheme.spacing.spacing16),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12)) { content() }
    }
}

@Composable
private fun DeviceSectionLabel(icon: ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8)) {
        Icon(icon, null, Modifier.size(20.dp), tint = AppTheme.actionColor)
        Text(label, style = AppTheme.typography.preferenceTitle, modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun DeviceMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4)) {
        Text(value, style = AppTheme.typography.brandTitle.copy(fontFeatureSettings = "tnum"))
        Text(label, style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
    }
}
