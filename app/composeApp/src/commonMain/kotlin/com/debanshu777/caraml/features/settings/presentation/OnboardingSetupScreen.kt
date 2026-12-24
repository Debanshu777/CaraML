package com.debanshu777.caraml.features.settings.presentation

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingInstallRepository
import com.debanshu777.caraml.core.download.OnboardingInstallRow
import com.debanshu777.caraml.core.download.OnboardingInstallStatus
import com.debanshu777.caraml.core.download.OnboardingSetupSnapshot
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import com.debanshu777.caraml.core.ui.components.BrandPageHeader
import com.debanshu777.caraml.core.ui.components.BrandPal
import com.debanshu777.caraml.core.ui.components.BrandPalAppearance
import com.debanshu777.caraml.core.ui.components.BrandPalState
import com.debanshu777.caraml.core.ui.components.CaraMLPane
import com.debanshu777.caraml.core.ui.components.FrostedPageScaffold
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
    val snapshot by repository.observe().collectAsState(initial = null)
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
        onInstall = {
            scope.launch {
                try {
                    installOrResumeSetup(repository, snapshot?.rows.orEmpty())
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
    if (hasUninstalled) repository.installMissing()
}

@Composable
private fun OnboardingSetupLayout(
    snapshot: OnboardingSetupSnapshot?,
    actionError: String?,
    onInstall: () -> Unit,
    onDefer: () -> Unit,
    onStartChat: () -> Unit,
    onRetry: (OnboardingCapability, OnboardingInstallStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    val phase = onboardingSetupPhase(snapshot)
    val rows = snapshot?.rows.orEmpty()
    val unsupported = rows.any { it.status == OnboardingInstallStatus.NOT_INSTALLED && it.failureMessage != null }
    val installLabel = onboardingInstallActionLabel(rows)
    val totalDownloadBytes = rows.sumOf(OnboardingInstallRow::sizeBytes)

    FrostedPageScaffold(
        kind = AppContentKind.Settings,
        modifier = modifier.testTag("onboarding-setup-screen"),
        header = {
            BrandPageHeader(
                title = "Set up local AI",
                subtitle = when (phase) {
                    OnboardingSetupPhase.Loading -> "Getting your offline kit ready"
                    OnboardingSetupPhase.Welcome -> "Three models. One device."
                    OnboardingSetupPhase.Installing -> "Your offline kit is coming together"
                    OnboardingSetupPhase.Ready -> "Your offline kit is ready"
                },
            )
        },
        bottomBar = {
            if (snapshot == null) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(
                        horizontal = AppTheme.spacing.spacing16,
                        vertical = AppTheme.spacing.spacing12,
                    ),
                    verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4),
                ) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().testTag("onboarding-setup-loading"))
                    Text(
                        "Checking installed models…",
                        style = AppTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant,
                    )
                }
            } else if (phase == OnboardingSetupPhase.Ready) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(
                        horizontal = AppTheme.spacing.spacing16,
                        vertical = AppTheme.spacing.spacing8,
                    ),
                    verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4),
                ) {
                    BrandButton(
                        style = BrandButtonStyle.Primary,
                        onClick = onStartChat,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("onboarding-ready"),
                    ) { Text("Start chatting") }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(
                        horizontal = AppTheme.spacing.spacing16,
                        vertical = AppTheme.spacing.spacing8,
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4),
                ) {
                    if (installLabel != null) {
                        BrandButton(
                            style = BrandButtonStyle.Primary,
                            enabled = snapshot.canInstall && !unsupported,
                            onClick = onInstall,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("onboarding-install"),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(installLabel)
                                if (phase == OnboardingSetupPhase.Welcome) {
                                    Text(
                                        "${formatBytes(totalDownloadBytes)} download",
                                        style = AppTheme.typography.labelSmall,
                                        modifier = Modifier.testTag("onboarding-total-size"),
                                    )
                                }
                            }
                        }
                    }
                    if (!snapshot.allReady) {
                        TextButton(onClick = onDefer, modifier = Modifier.testTag("onboarding-continue-later")) {
                            Text(if (phase == OnboardingSetupPhase.Installing) "Continue later" else "Maybe later")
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
                .padding(horizontal = AppTheme.spacing.spacing16, vertical = AppTheme.spacing.spacing16),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing16),
        ) {
            when (phase) {
                OnboardingSetupPhase.Loading -> Unit
                OnboardingSetupPhase.Welcome -> WelcomeJourney(rows)
                OnboardingSetupPhase.Installing -> InstallingJourney(rows)
                OnboardingSetupPhase.Ready -> ReadyJourney(rows)
            }
            actionError?.let { error ->
                Text(
                    error,
                    color = AppTheme.colors.error,
                    style = AppTheme.typography.bodySmall,
                    modifier = Modifier.testTag("onboarding-action-error"),
                )
            }
            if (unsupported) {
                Text(
                    "One or more onboarding runtimes are not available in this app build.",
                    color = AppTheme.colors.error,
                    style = AppTheme.typography.bodySmall,
                )
            }
            if (phase == OnboardingSetupPhase.Installing) {
                rows.forEach { row ->
                    CaraMLPane(modifier = Modifier.fillMaxWidth()) {
                        CapabilityProgressRow(row) { onRetry(row.capability, row.status) }
                    }
                }
            }
        }
    }
}

private enum class OnboardingSetupPhase { Loading, Welcome, Installing, Ready }

private fun onboardingSetupPhase(snapshot: OnboardingSetupSnapshot?): OnboardingSetupPhase = when {
    snapshot == null -> OnboardingSetupPhase.Loading
    snapshot.allReady -> OnboardingSetupPhase.Ready
    snapshot.rows.any { row ->
        row.status != OnboardingInstallStatus.NOT_INSTALLED || row.failureMessage != null
    } -> OnboardingSetupPhase.Installing
    else -> OnboardingSetupPhase.Welcome
}

internal fun onboardingInstallActionLabel(rows: List<OnboardingInstallRow>): String? = when {
    rows.any { it.status == OnboardingInstallStatus.FAILED || it.status == OnboardingInstallStatus.REPAIR_REQUIRED } -> "Retry setup"
    rows.any { it.status == OnboardingInstallStatus.CANCELLED } -> "Resume setup"
    rows.any { it.status in setOf(OnboardingInstallStatus.QUEUED, OnboardingInstallStatus.WAITING_FOR_NETWORK, OnboardingInstallStatus.DOWNLOADING, OnboardingInstallStatus.VERIFYING) } -> null
    rows.any { it.status == OnboardingInstallStatus.NOT_INSTALLED && it.failureMessage == null } -> "Install models"
    else -> null
}

@Composable
private fun WelcomeJourney(rows: List<OnboardingInstallRow>) {
    CaraMLPane(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(AppTheme.spacing.spacing16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing16),
        ) {
            BrandPal(
                state = BrandPalState.Idle,
                modifier = Modifier.size(82.dp),
                appearance = BrandPalAppearance.Imagine,
            )
            Column(verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4)) {
                Text("Meet your offline kit", style = AppTheme.typography.brandTitle)
                Text(
                    "Download once. Chat, dictate, and listen on this device.",
                    style = AppTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant,
                )
            }
        }
    }
    rows.forEach { row ->
        CapabilityWelcomeRow(row)
    }
}

@Composable
private fun CapabilityWelcomeRow(row: OnboardingInstallRow) {
    val (label, icon, tint) = capabilityPresentation(row.capability)
    CaraMLPane(modifier = Modifier.fillMaxWidth().testTag("onboarding-row-${row.capability.id}")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(AppTheme.spacing.spacing12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12),
        ) {
            CapabilityIcon(icon, tint)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing2)) {
                Text(label, style = AppTheme.typography.sectionTitle)
                Text(row.title, style = AppTheme.typography.labelBase, color = AppTheme.colors.onSurfaceVariant)
                Text(row.details, style = AppTheme.typography.labelSmall, color = AppTheme.colors.onSurfaceVariant)
            }
            Text(formatBytes(row.sizeBytes), style = AppTheme.typography.labelSmall, color = AppTheme.colors.onSurfaceVariant)
        }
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
                BrandPal(BrandPalState.Loading, Modifier.size(48.dp))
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
            LinearProgressIndicator(
                progress = { progress },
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
private fun ReadyJourney(rows: List<OnboardingInstallRow>) {
    CaraMLPane(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(AppTheme.spacing.spacing16),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8),
        ) {
            BrandPal(
                state = BrandPalState.Success,
                modifier = Modifier.size(84.dp),
                appearance = BrandPalAppearance.Animate,
            )
            Text("All set. Let’s chat.", style = AppTheme.typography.brandTitle, textAlign = TextAlign.Center)
            Text(
                "Your chat, dictation, and read-aloud models are ready offline.",
                style = AppTheme.typography.bodySmall,
                color = AppTheme.colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
    rows.forEach { row ->
        CaraMLPane(modifier = Modifier.fillMaxWidth().testTag("onboarding-row-${row.capability.id}")) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(AppTheme.spacing.spacing12),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12),
            ) {
                CapabilityIcon(capabilityPresentation(row.capability).second, capabilityPresentation(row.capability).third)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing2)) {
                    Text(capabilityPresentation(row.capability).first, style = AppTheme.typography.sectionTitle)
                    Text(row.title, style = AppTheme.typography.labelSmall, color = AppTheme.colors.onSurfaceVariant)
                }
                Text("Ready", style = AppTheme.typography.labelBase, color = AppTheme.brandColors.positiveText(AppTheme.colors.surface.luminance() < .5f))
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
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier.fillMaxWidth().testTag("onboarding-progress-$key"),
                    )
                    Text(
                        "${formatBytes(row.bytesReceived)} of ${formatBytes(row.expectedBytes)}",
                        style = AppTheme.typography.labelSmall,
                        color = AppTheme.colors.onSurfaceVariant,
                    )
                }
                row.status == OnboardingInstallStatus.QUEUED || row.status == OnboardingInstallStatus.VERIFYING -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().testTag("onboarding-progress-$key"))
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
    Surface(color = tint, shape = CircleShape, modifier = Modifier.size(40.dp)) {
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = AppTheme.brandColors.ink, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
private fun capabilityPresentation(capability: OnboardingCapability): Triple<String, ImageVector, Color> = when (capability) {
    OnboardingCapability.CHAT -> Triple("Chat", AppIcons.Chat, AppTheme.brandColors.yellow)
    OnboardingCapability.DICTATION -> Triple("Dictation", AppIcons.Create, AppTheme.brandColors.lilac)
    OnboardingCapability.READ_ALOUD -> Triple("Read aloud", AppIcons.Play, AppTheme.brandColors.mint)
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
        base.copy(allReady = true, rows = base.rows.map { it.copy(status = OnboardingInstallStatus.READY, bytesReceived = it.sizeBytes) }),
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
    allReady = false,
    canInstall = true,
    actionError = null,
    rows = listOf(
        OnboardingInstallRow(OnboardingCapability.CHAT, "SmolLM2 135M Instruct Q4_K_M", "Compact English chat model", 105_454_432L, OnboardingInstallStatus.NOT_INSTALLED, 0L, 105_454_432L),
        OnboardingInstallRow(OnboardingCapability.DICTATION, "Whisper tiny multilingual INT8 ONNX", "Multilingual speech recognition", 103_609_903L, OnboardingInstallStatus.NOT_INSTALLED, 0L, 103_609_903L),
        OnboardingInstallRow(OnboardingCapability.READ_ALOUD, "KittenTTS Nano v0.8 INT8", "English read-aloud voice", 29_800_000L, OnboardingInstallStatus.NOT_INSTALLED, 0L, 29_800_000L),
    ),
)
