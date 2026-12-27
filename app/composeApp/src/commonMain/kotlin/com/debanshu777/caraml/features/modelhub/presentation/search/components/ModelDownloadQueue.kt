package com.debanshu777.caraml.features.modelhub.presentation.search.components

import com.debanshu777.caraml.core.rating.ui.formatStorageBytes
import com.debanshu777.caraml.core.ui.components.ProgressTicks
import com.debanshu777.caraml.core.ui.icons.AppIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import com.debanshu777.caraml.core.download.DownloadArtifactSnapshot
import com.debanshu777.caraml.core.download.DownloadArtifactState
import com.debanshu777.caraml.core.download.DownloadBatchSnapshot
import com.debanshu777.caraml.core.download.DownloadBatchState
import com.debanshu777.caraml.core.download.DownloadUserIntent

private fun DownloadBatchSnapshot.isPending(artifact: DownloadArtifactSnapshot): Boolean =
    cancellationCleanupPending ||
        (artifact.state != DownloadArtifactState.COMPLETED && artifact.state != DownloadArtifactState.CANCELLED)

internal val DownloadBatchSnapshot.pendingArtifacts: List<DownloadArtifactSnapshot>
    get() = artifacts.filter { isPending(it) }

internal fun List<DownloadBatchSnapshot>.pendingDownloadCount(): Int =
    sumOf { batch -> batch.artifacts.count { batch.isPending(it) } }

@Composable
internal fun ModelDownloadBatch(
    batch: DownloadBatchSnapshot,
    pending: List<DownloadArtifactSnapshot>,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = AppTheme.spacing.spacing12),
        shape = AppTheme.shapes.medium,
        border = BorderStroke(1.dp, AppTheme.colors.onSurface.copy(alpha = .12f)),
        color = AppTheme.colors.surface.copy(alpha = if (AppTheme.softEffects) .68f else 1f),
    ) {
        Column(
            modifier = Modifier.padding(AppTheme.spacing.spacing12),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8),
        ) {
            pending.forEach { ModelDownloadQueueRow(batch, it) }
            ModelDownloadBatchControls(batch, onPause, onResume, onRetry, onCancel)
        }
    }
}

@Composable
fun ModelDownloadQueueEntry(
    batches: List<DownloadBatchSnapshot>,
    onClick: () -> Unit,
    onPause: ((String, String) -> Unit)? = null,
    onResume: ((String, String) -> Unit)? = null,
    onRetry: ((String, String) -> Unit)? = null,
    onCancel: ((String, String) -> Unit)? = null,
) {
    val batch = batches.firstOrNull { batch -> batch.artifacts.any { batch.isPending(it) } } ?: return
    val artifact = batch.artifacts.first { batch.isPending(it) }
    val count = batches.pendingDownloadCount()
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = AppTheme.spacing.spacing8)
            .testTag("model-download-queue-entry"),
        shape = AppTheme.shapes.medium,
        border = BorderStroke(1.dp, AppTheme.colors.onSurface.copy(alpha = .12f)),
        color = AppTheme.colors.surface.copy(alpha = if (AppTheme.softEffects) .68f else 1f),
    ) {
        Column(
            modifier = Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8),
        ) {
            ModelDownloadQueueRow(batch = batch, artifact = artifact)
            if (onPause != null && onResume != null && onRetry != null && onCancel != null) {
                ModelDownloadBatchControls(
                    batch = batch,
                    onPause = { onPause(batch.batchId, artifact.artifactId) },
                    onResume = { onResume(batch.batchId, artifact.artifactId) },
                    onRetry = { onRetry(batch.batchId, artifact.artifactId) },
                    onCancel = { onCancel(batch.batchId, artifact.artifactId) },
                )
            }
            BrandButton(style = BrandButtonStyle.Secondary, onClick = onClick, modifier = Modifier.heightIn(min = AppTheme.spacing.spacing48)) {
                Text(if (count > 1) "All downloads ($count)" else "Download details")
                Icon(AppIcons.ChevronRight, contentDescription = "Open downloads")
            }
        }
    }
}

@Composable
internal fun ModelDownloadQueueRow(
    batch: DownloadBatchSnapshot,
    artifact: DownloadArtifactSnapshot,
) {
    val status = when {
        batch.cancellationCleanupPending -> "Cancellation cleanup pending"
        batch.userIntent == DownloadUserIntent.CANCEL && artifact.state in setOf(
            DownloadArtifactState.QUEUED, DownloadArtifactState.RUNNING, DownloadArtifactState.PAUSED,
            DownloadArtifactState.WAITING_FOR_NETWORK, DownloadArtifactState.VERIFYING,
            DownloadArtifactState.FAILED_RETRYABLE,
        ) -> "Cancellation pending"
        else -> when (artifact.state) {
            DownloadArtifactState.QUEUED -> "Queued"
            DownloadArtifactState.RUNNING -> "Downloading"
            DownloadArtifactState.PAUSED -> "Paused"
            DownloadArtifactState.WAITING_FOR_NETWORK -> "Waiting for network"
            DownloadArtifactState.VERIFYING -> if (batch.userIntent == DownloadUserIntent.PAUSE) "Verification paused" else "Verifying"
            DownloadArtifactState.FAILED_RETRYABLE -> "Download failed · retry available"
            DownloadArtifactState.FAILED_TERMINAL -> "Download failed"
            DownloadArtifactState.CANCELLED -> "Cancelled"
            DownloadArtifactState.COMPLETED -> "Completed"
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth().testTag("download-${artifact.artifactId}"),
        verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4),
    ) {
        Text(batch.displayName, style = AppTheme.typography.bodyBase)
        Text(
            artifact.request.metadata.artifact.relativePath,
            style = AppTheme.typography.bodySmall,
            color = AppTheme.colors.onSurfaceVariant,
            maxLines = 2,
        )
        Text(status, style = AppTheme.typography.labelSmall, color = AppTheme.colors.onSurfaceVariant)
        if (artifact.state != DownloadArtifactState.CANCELLED) {
            val expected = artifact.expectedBytes
            if (expected > 0L) {
                ProgressTicks(fraction = artifact.bytesReceived.toFloat() / expected)
                Text("${formatStorageBytes(artifact.bytesReceived)} of ${formatStorageBytes(expected)} · ${(artifact.bytesReceived.toDouble() * 100 / expected).toInt().coerceIn(0, 100)}%", style = AppTheme.typography.labelSmall, color = AppTheme.colors.onSurfaceVariant)
            } else {
                if (LocalAuroraMotionPolicy.current.pulseEnabled && artifact.state in listOf(DownloadArtifactState.RUNNING, DownloadArtifactState.VERIFYING)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Text("Progress unavailable", style = AppTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModelDownloadBatchControls(
    batch: DownloadBatchSnapshot,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing8)) {
            if (batch.cancellationCleanupPending) {
                ModelHubAction(label = "Retry cancellation", onClick = onCancel)
                return@FlowRow
            }
            if (batch.userIntent == DownloadUserIntent.CANCEL) {
                if (batch.state != DownloadBatchState.COMPLETED &&
                    batch.state != DownloadBatchState.CANCELLED &&
                    batch.state != DownloadBatchState.FAILED_TERMINAL
                ) {
                    ModelHubAction(label = "Cancel download", onClick = onCancel)
                }
                return@FlowRow
            }
            when (batch.state) {
                DownloadBatchState.RUNNING, DownloadBatchState.QUEUED,
                DownloadBatchState.WAITING_FOR_NETWORK -> ModelHubAction(label = "Pause download", onClick = onPause)
                DownloadBatchState.PAUSED -> ModelHubAction(label = "Resume download", onClick = onResume)
                DownloadBatchState.VERIFYING -> if (batch.userIntent == DownloadUserIntent.PAUSE) {
                    ModelHubAction(label = "Resume download", onClick = onResume)
                }
                DownloadBatchState.FAILED_RETRYABLE -> ModelHubAction(label = "Retry download", onClick = onRetry)
                else -> Unit
            }
            if (batch.state in listOf(
                    DownloadBatchState.RUNNING, DownloadBatchState.QUEUED,
                    DownloadBatchState.WAITING_FOR_NETWORK, DownloadBatchState.PAUSED,
                    DownloadBatchState.FAILED_RETRYABLE,
                )
            ) {
                ModelHubAction(label = "Cancel download", onClick = onCancel)
            }
        }
}
