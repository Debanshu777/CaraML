package com.debanshu777.caraml.features.settings.presentation

import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingInstallRepository
import com.debanshu777.caraml.core.download.OnboardingInstallRow
import com.debanshu777.caraml.core.download.OnboardingInstallStatus
import com.debanshu777.caraml.core.download.OnboardingModelCatalog
import com.debanshu777.caraml.core.download.OnboardingSetupSnapshot
import com.debanshu777.caraml.core.download.selectedCapabilities
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import com.debanshu777.caraml.core.ui.components.BrandHorizon
import com.debanshu777.caraml.core.ui.components.BrandPageHeader
import com.debanshu777.caraml.core.ui.components.BrandPal
import com.debanshu777.caraml.core.ui.components.BrandPalAppearance
import com.debanshu777.caraml.core.ui.components.BrandPalState
import com.debanshu777.caraml.core.ui.components.CaraMLPane
import com.debanshu777.caraml.core.ui.components.FrostedPageScaffold
import com.debanshu777.caraml.core.ui.components.ProgressTicks
import com.debanshu777.caraml.core.ui.components.brandPalTint
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.core.ui.layout.AppContentKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun OnboardingSetupScreen(
    repository: OnboardingInstallRepository,
    onStartChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snapshot by repository.snapshot.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var localActionError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(repository) {
        try {
            repository.refreshReadiness()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            localActionError = error.message ?: "Could not check the installed models."
        }
    }

    OnboardingSetupLayout(
        snapshot = snapshot,
        actionError = localActionError ?: snapshot?.actionError,
        onInstall = { rows ->
            scope.launch {
                try {
                    installOrResumeSetup(repository, rows)
                    localActionError = null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    localActionError = error.message ?: "Could not update the onboarding models."
                }
            }
        },
        onDefer = {
            scope.launch {
                try {
                    repository.defer()
                    onStartChat()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    localActionError = error.message ?: "Could not save setup state."
                }
            }
        },
        onStartChat = onStartChat,
        onRetry = { capability, status ->
            scope.launch {
                try {
                    when (status) {
                        OnboardingInstallStatus.FAILED -> repository.retry(capability)
                        OnboardingInstallStatus.CANCELLED -> repository.resume(capability)
                        OnboardingInstallStatus.REPAIR_REQUIRED -> repository.repair(capability)
                        else -> Unit
                    }
                    localActionError = null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    localActionError = error.message ?: "Could not update this model."
                }
            }
        },
        modifier = modifier,
    )
}

private suspend fun installOrResumeSetup(
    repository: OnboardingInstallRepository,
    rows: List<OnboardingInstallRow>,
) {
    var hasUninstalled = false
    rows.forEach { row ->
        when (row.status) {
            OnboardingInstallStatus.NOT_INSTALLED -> hasUninstalled = true
            OnboardingInstallStatus.FAILED -> repository.retry(row.capability)
            OnboardingInstallStatus.CANCELLED -> repository.resume(row.capability)
            OnboardingInstallStatus.REPAIR_REQUIRED -> repository.repair(row.capability)
            else -> Unit
        }
    }
    if (hasUninstalled) repository.installMissing(rows.map { it.capability }.toSet())
}

@Composable
internal fun OnboardingSetupLayout(
    snapshot: OnboardingSetupSnapshot?,
    actionError: String?,
    onInstall: (List<OnboardingInstallRow>) -> Unit,
    onDefer: () -> Unit,
    onStartChat: () -> Unit,
    onRetry: (OnboardingCapability, OnboardingInstallStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = snapshot?.rows.orEmpty()
    var choices by rememberSaveable { mutableStateOf<List<String>?>(null) }
    val requested = snapshot?.requested.orEmpty()
    // A paused transfer still owns the remaining queue. Resume must show its saved choices.
    val selected = if (requested.isNotEmpty()) requested + OnboardingCapability.CHAT
        else selectedCapabilities(choices.orEmpty().toSet())
    val selectedRows = rows.filter { it.capability in selected || it.status.isActive }
    val phase = when {
        snapshot == null -> OnboardingSetupPhase.Loading
        selectedRows.any { it.status.isActive } -> OnboardingSetupPhase.Installing
        snapshot.chatReady -> OnboardingSetupPhase.Ready
        else -> OnboardingSetupPhase.Welcome
    }
    val installLabel = onboardingInstallActionLabel(selectedRows)
    val totalDownloadBytes = selectedRows.remainingDownloadBytes()

    FrostedPageScaffold(
        kind = AppContentKind.Settings,
        modifier = modifier.testTag("onboarding-setup-screen"),
        header = {
            BrandPageHeader(
                title = "Set up local AI",
            )
        },
        bottomBar = {
            if (snapshot == null) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(
                        horizontal = 0.dp,
                        vertical = AppTheme.spacing.spacing12,
                    ),
                    verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4),
                ) {
                    if (LocalAuroraMotionPolicy.current.pulseEnabled) {
                        LinearProgressIndicator(Modifier.fillMaxWidth().testTag("onboarding-setup-loading"))
                    }
                    Text(
                        "Checking installed models…",
                        style = AppTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant,
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(
                        horizontal = 0.dp,
                        vertical = AppTheme.spacing.spacing8,
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4),
                ) {
                    if (installLabel != null) {
                        BrandButton(
                            style = BrandButtonStyle.Primary,
                            enabled = snapshot.canInstall,
                            onClick = { onInstall(selectedRows) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("onboarding-install"),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(installLabel)
                                if (totalDownloadBytes > 0L) {
                                    Text(
                                        "${formatBytes(totalDownloadBytes)} download",
                                        style = AppTheme.typography.labelSmall,
                                        modifier = Modifier.testTag("onboarding-total-size").semantics {
                                            liveRegion = LiveRegionMode.Polite
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (snapshot.chatReady) {
                        BrandButton(
                            style = if (installLabel == null) BrandButtonStyle.Primary else BrandButtonStyle.Secondary,
                            onClick = onStartChat,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("onboarding-ready"),
                        ) { Text("Start chatting") }
                    } else {
                        TextButton(onClick = onDefer, modifier = Modifier.testTag("onboarding-continue-later")) {
                            Text(if (phase == OnboardingSetupPhase.Installing) "Continue later" else "Maybe later",
                                color = AppTheme.actionColor)
                        }
                    }
                }
            }
        },
    ) { insets ->
        Column(
            modifier = Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(insets)
                .padding(vertical = AppTheme.spacing.spacing12),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing16),
        ) {
            when (phase) {
                OnboardingSetupPhase.Loading -> Unit
                OnboardingSetupPhase.Welcome -> SetupIntroduction(ready = false)
                OnboardingSetupPhase.Installing -> InstallingJourney(
                    selectedRows.filter { it.capability in requested || it.status.isActive },
                )
                OnboardingSetupPhase.Ready -> SetupIntroduction(ready = true)
            }
            actionError?.let { error ->
                Text(
                    error,
                    color = AppTheme.colors.error,
                    style = AppTheme.typography.bodySmall,
                    modifier = Modifier.testTag("onboarding-action-error"),
                )
            }
            if (rows.isNotEmpty()) CaraMLPane(modifier = Modifier.fillMaxWidth()) {
                rows.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider(
                        modifier = Modifier.padding(start = 64.dp),
                        color = AppTheme.colors.onSurface.copy(alpha = .1f),
                    )
                    if (row.status == OnboardingInstallStatus.NOT_INSTALLED && row.failureMessage == null) {
                        CapabilityWelcomeRow(
                            row = row,
                            selected = row.capability in selected,
                            enabled = requested.isEmpty() && phase != OnboardingSetupPhase.Installing,
                            onToggle = { checked ->
                                val updated = if (checked) selected + row.capability else selected - row.capability
                                choices = updated.map { it.id }
                            },
                        )
                    } else {
                        CapabilityProgressRow(row) { onRetry(row.capability, row.status) }
                    }
                }
            }
        }
    }
}

private enum class OnboardingSetupPhase { Loading, Welcome, Installing, Ready }

private val OnboardingInstallStatus.isActive: Boolean
    get() = this == OnboardingInstallStatus.QUEUED || this == OnboardingInstallStatus.WAITING_FOR_NETWORK ||
        this == OnboardingInstallStatus.DOWNLOADING || this == OnboardingInstallStatus.VERIFYING

internal fun List<OnboardingInstallRow>.remainingDownloadBytes(): Long =
    sumOf { row ->
        when (row.status) {
            OnboardingInstallStatus.READY -> 0L
            OnboardingInstallStatus.REPAIR_REQUIRED -> row.sizeBytes
            else -> (row.sizeBytes - row.bytesReceived).coerceAtLeast(0L)
        }
    }

internal fun onboardingInstallActionLabel(rows: List<OnboardingInstallRow>): String? = when {
    rows.any { it.status == OnboardingInstallStatus.FAILED || it.status == OnboardingInstallStatus.REPAIR_REQUIRED } -> "Retry setup"
    rows.any { it.status == OnboardingInstallStatus.CANCELLED } -> "Resume setup"
    rows.any { it.status.isActive } -> null
    rows.any { it.status == OnboardingInstallStatus.NOT_INSTALLED && it.failureMessage == null } -> "Install models"
    else -> null
}

@Composable
private fun SetupIntroduction(ready: Boolean) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8),
    ) {
        BrandHorizon(
            appearance = if (ready) BrandPalAppearance.Animate else BrandPalAppearance.Imagine,
            state = if (ready) BrandPalState.Success else BrandPalState.Idle,
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().height(92.dp),
        )
        Text(
            if (ready) "All set. Let’s chat." else "Chat on this device",
            style = AppTheme.typography.heroTitleCompact,
            textAlign = TextAlign.Center,
        )
        Text(
            if (ready) "Chat works offline. You can add voice features now or later in Settings."
            else "Download once to chat offline. Voice features are optional and available later in Settings.",
            style = AppTheme.typography.bodyBase,
            modifier = Modifier.widthIn(max = 420.dp),
            color = AppTheme.colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CapabilityWelcomeRow(
    row: OnboardingInstallRow,
    selected: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val (label, icon, tint) = capabilityPresentation(row.capability)
    val optional = row.capability != OnboardingCapability.CHAT
    val selection = if (optional) {
        Modifier.toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = onToggle)
    } else Modifier.semantics(mergeDescendants = true) {}
    Row(
        modifier = Modifier.fillMaxWidth().testTag("onboarding-row-${row.capability.id}")
            .then(if (optional && selected) Modifier.background(AppTheme.colors.primary.copy(alpha = .08f)) else Modifier)
            .then(selection).padding(horizontal = AppTheme.spacing.spacing12, vertical = AppTheme.spacing.spacing8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12),
    ) {
        CapabilityIcon(icon, tint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing2)) {
            Text(label, style = AppTheme.typography.sectionTitle)
            Text(
                when (row.capability) {
                    OnboardingCapability.CHAT -> "Ask questions and write offline."
                    OnboardingCapability.DICTATION -> "Speak to draft a message."
                    OnboardingCapability.READ_ALOUD -> "Listen to replies."
                },
                style = AppTheme.typography.bodySmall,
                color = AppTheme.colors.onSurface,
            )
            Text(
                "${row.title} · ${formatBytes(row.sizeBytes).replace(' ', '\u00a0')}",
                style = AppTheme.typography.labelSmall,
                color = AppTheme.colors.onSurfaceVariant,
            )
        }
        if (optional) Checkbox(checked = selected, enabled = enabled, onCheckedChange = null)
    }
}

@Composable
private fun InstallingJourney(rows: List<OnboardingInstallRow>) {
    val totalBytes = rows.sumOf { it.expectedBytes.coerceAtLeast(it.sizeBytes) }
    val receivedBytes = rows.sumOf { row ->
        when (row.status) {
            OnboardingInstallStatus.READY -> row.expectedBytes.coerceAtLeast(row.sizeBytes)
            else -> row.bytesReceived
        }
    }.coerceAtMost(totalBytes)
    val readyCount = rows.count { it.status == OnboardingInstallStatus.READY }
    val checking = rows.any { it.status == OnboardingInstallStatus.VERIFYING }
    val progress = if (totalBytes > 0L) (receivedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f

    CaraMLPane(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(AppTheme.spacing.spacing16),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12)) {
                BrandPal(BrandPalState.Loading, Modifier.size(48.dp), tint = brandPalTint())
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4)) {
                    Text("Your models are getting ready", style = AppTheme.typography.sectionTitle)
                    Text(
                        "$readyCount of ${rows.size} ready · ${formatBytes(receivedBytes)} of ${formatBytes(totalBytes)} downloaded",
                        style = AppTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant,
                        modifier = Modifier.testTag("onboarding-overall-progress-label"),
                    )
                }
            }
            ProgressTicks(
                fraction = progress,
                modifier = Modifier.fillMaxWidth().testTag("onboarding-overall-progress"),
            )
            if (checking) {
                Text(
                    "Checking downloaded files…",
                    style = AppTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun CapabilityProgressRow(row: OnboardingInstallRow, onAction: () -> Unit) {
    val (label, icon, tint) = capabilityPresentation(row.capability)
    val key = row.capability.id
    val status = statusText(row)
    val downloadProgress = row.expectedBytes > 0L && (
        row.status == OnboardingInstallStatus.DOWNLOADING ||
            (row.status in setOf(OnboardingInstallStatus.WAITING_FOR_NETWORK, OnboardingInstallStatus.QUEUED) && row.bytesReceived > 0L)
        )
    Column(
        modifier = Modifier.fillMaxWidth()
            .testTag("onboarding-row-$key")
            .animateContentSize(AppTheme.motion.statusSpec())
            .semantics(mergeDescendants = true) {
                contentDescription = "${row.title}: ${accessibleStatusText(row)}"
                if (row.status != OnboardingInstallStatus.READY && row.status != OnboardingInstallStatus.NOT_INSTALLED) {
                    liveRegion = LiveRegionMode.Polite
                }
            },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(AppTheme.spacing.spacing12),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12)) {
                CapabilityIcon(icon, tint)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4)) {
                    Text(label, style = AppTheme.typography.labelBase)
                    Text(row.title, style = AppTheme.typography.labelSmall, color = AppTheme.colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    status,
                    style = AppTheme.typography.labelSmall,
                    color = statusColor(row.status),
                    modifier = Modifier.testTag("onboarding-row-state-$key"),
                )
            }
            when {
                downloadProgress -> {
                    val ratio = (row.bytesReceived.toFloat() / row.expectedBytes).coerceIn(0f, 1f)
                    ProgressTicks(
                        fraction = ratio,
                        modifier = Modifier.fillMaxWidth().testTag("onboarding-progress-$key"),
                    )
                    Text(
                        "${formatBytes(row.bytesReceived)} of ${formatBytes(row.expectedBytes)}",
                        style = AppTheme.typography.labelSmall,
                        color = AppTheme.colors.onSurfaceVariant,
                    )
                }
                row.status == OnboardingInstallStatus.QUEUED || row.status == OnboardingInstallStatus.VERIFYING -> {
                    if (LocalAuroraMotionPolicy.current.pulseEnabled) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().testTag("onboarding-progress-$key"))
                    }
                    Text(
                        if (row.status == OnboardingInstallStatus.QUEUED) "Next in the install queue." else "Checking downloaded files…",
                        style = AppTheme.typography.labelSmall,
                        color = AppTheme.colors.onSurfaceVariant,
                    )
                }
                row.status == OnboardingInstallStatus.NOT_INSTALLED -> Text(
                    "Ready to add · ${formatBytes(row.sizeBytes)} download",
                    style = AppTheme.typography.labelSmall,
                    color = AppTheme.colors.onSurfaceVariant,
                )
            }
            if (row.status == OnboardingInstallStatus.WAITING_FOR_NETWORK) {
                Text(
                    "Download resumes when you’re online.",
                    style = AppTheme.typography.labelSmall,
                    color = AppTheme.colors.onSurfaceVariant,
                )
            }
            row.failureMessage?.let { message ->
                Text(message, color = AppTheme.colors.error, style = AppTheme.typography.labelSmall)
            }
            if (row.status == OnboardingInstallStatus.FAILED || row.status == OnboardingInstallStatus.CANCELLED || row.status == OnboardingInstallStatus.REPAIR_REQUIRED) {
                BrandButton(
                    style = BrandButtonStyle.Secondary,
                    onClick = onAction,
                    modifier = Modifier.testTag("onboarding-row-action-$key"),
                ) {
                    Text(
                        when (row.status) {
                            OnboardingInstallStatus.CANCELLED -> "Resume ${label.lowercase()}"
                            OnboardingInstallStatus.REPAIR_REQUIRED -> "Reinstall ${label.lowercase()}"
                            else -> "Retry ${label.lowercase()}"
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CapabilityIcon(icon: ImageVector, tint: Color) {
    Surface(color = tint.copy(alpha = .15f), shape = CircleShape, modifier = Modifier.size(40.dp)) {
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = AppTheme.colors.onSurface, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun capabilityPresentation(capability: OnboardingCapability): Triple<String, ImageVector, Color> = when (capability) {
    OnboardingCapability.CHAT -> Triple("Chat", AppIcons.Chat, AppTheme.colors.primary)
    OnboardingCapability.DICTATION -> Triple("Dictation", AppIcons.Mic, AppTheme.colors.secondary)
    OnboardingCapability.READ_ALOUD -> Triple("Read aloud", AppIcons.Speaker, AppTheme.colors.tertiary)
}

@Composable
private fun statusColor(status: OnboardingInstallStatus): Color = when (status) {
    OnboardingInstallStatus.READY -> AppTheme.brandColors.positiveText(AppTheme.colors.surface.luminance() < .5f)
    OnboardingInstallStatus.FAILED, OnboardingInstallStatus.REPAIR_REQUIRED -> AppTheme.colors.error
    else -> AppTheme.colors.onSurfaceVariant
}

private fun statusText(row: OnboardingInstallRow): String = when (row.status) {
    OnboardingInstallStatus.NOT_INSTALLED -> "Not installed"
    OnboardingInstallStatus.QUEUED -> "Queued"
    OnboardingInstallStatus.WAITING_FOR_NETWORK -> "Waiting for connection"
    OnboardingInstallStatus.DOWNLOADING -> "Downloading"
    OnboardingInstallStatus.VERIFYING -> "Verifying"
    OnboardingInstallStatus.READY -> "Ready"
    OnboardingInstallStatus.REPAIR_REQUIRED -> "Repair required"
    OnboardingInstallStatus.FAILED -> "Failed"
    OnboardingInstallStatus.CANCELLED -> "Paused"
}

private fun accessibleStatusText(row: OnboardingInstallRow): String =
    if (row.status == OnboardingInstallStatus.WAITING_FOR_NETWORK) "waiting for network"
    else statusText(row).lowercase()

private fun formatBytes(bytes: Long): String {
    val tenths = (bytes * 10L + 512L * 1024L) / (1024L * 1024L)
    val whole = tenths / 10L
    val decimal = tenths % 10L
    return if (decimal == 0L) "$whole MiB" else "$whole.$decimal MiB"
}

@Preview(name = "Onboarding setup · welcome", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun OnboardingSetupWelcomePreview() {
    OnboardingSetupPreview(onboardingPreviewSnapshot())
}

@Preview(name = "Onboarding setup · progress", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun OnboardingSetupProgressPreview() {
    val base = onboardingPreviewSnapshot()
    OnboardingSetupPreview(
        base.copy(
            rows = base.rows.mapIndexed { index, row ->
                when (index) {
                    0 -> row.copy(status = OnboardingInstallStatus.READY, bytesReceived = row.sizeBytes)
                    1 -> row.copy(status = OnboardingInstallStatus.DOWNLOADING, bytesReceived = row.sizeBytes / 2)
                    else -> row.copy(status = OnboardingInstallStatus.WAITING_FOR_NETWORK, bytesReceived = row.sizeBytes / 5)
                }
            },
        ),
    )
}

@Preview(name = "Onboarding setup · ready", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun OnboardingSetupReadyPreview() {
    val base = onboardingPreviewSnapshot()
    OnboardingSetupPreview(
        base.copy(rows = base.rows.map { it.copy(status = OnboardingInstallStatus.READY, bytesReceived = it.sizeBytes) }),
    )
}

@Composable
private fun OnboardingSetupPreview(snapshot: OnboardingSetupSnapshot) {
    androidx.compose.material3.MaterialTheme {
        OnboardingSetupLayout(
            snapshot = snapshot,
            actionError = null,
            onInstall = {},
            onDefer = {},
            onStartChat = {},
            onRetry = { _, _ -> },
        )
    }
}

private fun onboardingPreviewSnapshot() = OnboardingSetupSnapshot(
    shouldShowWelcome = true,
    setupDeferred = false,
    requested = emptySet(),
    canInstall = true,
    actionError = null,
    rows = OnboardingModelCatalog.entries.map { entry ->
        OnboardingInstallRow(
            entry.capability, entry.displayName, entry.description, entry.downloadBytes,
            OnboardingInstallStatus.NOT_INSTALLED, 0L, entry.downloadBytes,
        )
    },
)
