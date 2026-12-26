package com.debanshu777.caraml.features.modelhub.presentation.search

import com.debanshu777.caraml.core.download.DownloadArtifactRequest
import com.debanshu777.caraml.core.download.DownloadArtifactSnapshot
import com.debanshu777.caraml.core.download.DownloadArtifactState
import com.debanshu777.caraml.core.download.DownloadBatchSnapshot
import com.debanshu777.caraml.core.download.DownloadBatchState
import com.debanshu777.caraml.core.download.DownloadUserIntent
import com.debanshu777.caraml.core.download.downloadArtifactTaskId
import com.debanshu777.caraml.core.download.transfer.DownloadArtifactIdentity

internal data class RelevantDownloadTask(
    val batch: DownloadBatchSnapshot,
    val task: DownloadArtifactSnapshot,
)

data class DurableDownloadControlUiState(
    val batchId: String,
    val artifactId: String,
    val batchState: DownloadBatchState,
    val artifactState: DownloadArtifactState,
    val cancellationPending: Boolean = false,
)

private fun RelevantDownloadTask.toControlUiState(): DurableDownloadControlUiState =
    DurableDownloadControlUiState(
        batchId = batch.batchId,
        artifactId = task.artifactId,
        batchState = batch.state,
        artifactState = task.state,
        cancellationPending = batch.userIntent == DownloadUserIntent.CANCEL,
    )

internal fun relevantDownloadControl(
    batches: List<DownloadBatchSnapshot>,
    expectedRequests: List<DownloadArtifactRequest>,
    artifact: DownloadArtifactIdentity?,
): DurableDownloadControlUiState? =
    relevantDownloadTask(batches, expectedRequests, artifact)?.toControlUiState()

internal fun relevantDownloadTask(
    batches: List<DownloadBatchSnapshot>,
    expectedRequests: List<DownloadArtifactRequest>,
    artifact: DownloadArtifactIdentity?,
): RelevantDownloadTask? {
    if (artifact == null || expectedRequests.isEmpty() || batches.isEmpty()) return null
    val expectedTaskId = expectedRequests.singleOrNull { request ->
        request.metadata.artifact == artifact
    }?.let(::downloadArtifactTaskId) ?: return null
    return relevantDownloadTask(
        batches = batches.filter { batch -> batch.matchesExactRequests(expectedRequests) },
    ) { task ->
        downloadArtifactTaskId(task.request) == expectedTaskId
    }
}

internal fun DownloadBatchSnapshot.matchesExactRequests(
    expectedRequests: List<DownloadArtifactRequest>,
): Boolean {
    if (artifacts.size != expectedRequests.size) return false
    val expectedTaskIds = expectedRequests.map(::downloadArtifactTaskId)
    val actualTaskIds = artifacts.map { artifact -> downloadArtifactTaskId(artifact.request) }
    if (expectedTaskIds.distinct().size != expectedTaskIds.size ||
        actualTaskIds.distinct().size != actualTaskIds.size
    ) {
        return false
    }
    return expectedTaskIds.sorted() == actualTaskIds.sorted()
}

private fun relevantDownloadTask(
    batches: List<DownloadBatchSnapshot>,
    matches: (DownloadArtifactSnapshot) -> Boolean,
): RelevantDownloadTask? = batches.asSequence()
    .flatMap { batch ->
        batch.artifacts.asSequence().map { task -> RelevantDownloadTask(batch, task) }
    }
    .filter { selection -> matches(selection.task) }
    .minWithOrNull(
        compareBy<RelevantDownloadTask>(
            { downloadArtifactProjectionPriority(it.task.state) },
            { it.batch.batchId },
            { it.task.artifactId },
        ),
    )

private fun relevantDownloadBatch(
    batches: List<DownloadBatchSnapshot>,
): DownloadBatchSnapshot? = batches.minWithOrNull(
    compareBy<DownloadBatchSnapshot>(
        { downloadBatchProjectionPriority(it.state) },
        DownloadBatchSnapshot::batchId,
    ),
)

private fun downloadArtifactProjectionPriority(state: DownloadArtifactState): Int = when (state) {
    DownloadArtifactState.RUNNING -> 0
    DownloadArtifactState.VERIFYING -> 1
    DownloadArtifactState.QUEUED -> 2
    DownloadArtifactState.WAITING_FOR_NETWORK -> 3
    DownloadArtifactState.PAUSED -> 4
    DownloadArtifactState.FAILED_RETRYABLE -> 5
    DownloadArtifactState.COMPLETED -> 6
    DownloadArtifactState.FAILED_TERMINAL -> 7
    DownloadArtifactState.CANCELLED -> 8
}

private fun downloadBatchProjectionPriority(state: DownloadBatchState): Int = when (state) {
    DownloadBatchState.RUNNING -> 0
    DownloadBatchState.VERIFYING -> 1
    DownloadBatchState.QUEUED -> 2
    DownloadBatchState.WAITING_FOR_NETWORK -> 3
    DownloadBatchState.PAUSED -> 4
    DownloadBatchState.FAILED_RETRYABLE -> 5
    DownloadBatchState.COMPLETED -> 6
    DownloadBatchState.FAILED_TERMINAL -> 7
    DownloadBatchState.CANCELLED -> 8
}

/** Internal snapshot of ongoing install progress, updated on every progress tick. */
internal data class InstallProgress(
    val fraction: Float? = null,
    val bytesReceived: Long = 0L,
    val bytesTotal: Long = 0L,
    val label: String? = null,
)

internal data class DurableDownloadProjection(
    val isDownloading: Boolean,
    val activeArtifact: DownloadArtifactIdentity?,
    val files: List<GgufFileUiState>,
    val components: List<SetupComponentUiState>,
    val progress: InstallProgress,
    val error: String?,
)

private val activeBatchStates = setOf(
    DownloadBatchState.QUEUED,
    DownloadBatchState.RUNNING,
    DownloadBatchState.WAITING_FOR_NETWORK,
    DownloadBatchState.VERIFYING,
)

private fun DownloadArtifactSnapshot.progressPercent(): Float? =
    if (state == DownloadArtifactState.RUNNING && expectedBytes > 0L) {
        bytesReceived.toFloat() * 100f / expectedBytes.toFloat()
    } else null

/** Pure projection of a single durable observation. No transfer or UI lifetime belongs here. */
internal fun projectDetailDownloads(
    batches: List<DownloadBatchSnapshot>,
    currentRequestBundles: Map<DownloadArtifactIdentity, List<DownloadArtifactRequest>>,
    files: List<GgufFileUiState>,
    components: List<SetupComponentUiState>,
    selectedPath: String?,
): DurableDownloadProjection {
    val selectionsByArtifact = buildMap<DownloadArtifactIdentity, RelevantDownloadTask> {
        for ((artifact, requests) in currentRequestBundles) {
            // Skip canonical request hashing for variants absent from this observation.
            if (batches.none { batch -> batch.artifacts.any { it.request.metadata.artifact == artifact } }) continue
            relevantDownloadTask(batches, requests, artifact)?.let { put(artifact, it) }
        }
    }
    val relevantBatches = selectionsByArtifact.values.map { it.batch }.distinctBy { it.batchId }
    val selectedArtifact = files.singleOrNull { it.path == selectedPath }?.artifact
    val selectedRequests = selectedArtifact?.let(currentRequestBundles::get)
    val selectedTask = selectedArtifact?.let(selectionsByArtifact::get)
    val runningTask = selectedTask?.batch?.runningTask()
        ?: relevantBatches.asSequence().filter { batch ->
            batch.artifacts.any { it.state == DownloadArtifactState.RUNNING }
        }.minByOrNull { it.batchId }?.runningTask()

    val variants = files.map { file ->
        val selection = file.artifact?.let(selectionsByArtifact::get)
        val control = selection?.toControlUiState()
            ?.takeUnless { it.artifactState == DownloadArtifactState.COMPLETED && !file.isDownloaded }
        val progress = selection?.task?.progressPercent()
        if (progress == file.progress && control == file.durableControl) file
        else file.copy(progress = progress, durableControl = control)
    }
    val setup = components.map { component ->
        val expected = selectedRequests?.singleOrNull { request ->
            val identity = request.metadata.artifact
            identity.repositoryId == component.repoId && identity.relativePath == component.filePath
        }
        val progress = expected?.let { request ->
            relevantDownloadTask(batches, selectedRequests, request.metadata.artifact)?.task?.progressPercent()
        }
        if (progress == component.progress) component else component.copy(progress = progress)
    }

    val projectionBatch = if (selectedArtifact != null) selectedTask?.batch else relevantDownloadBatch(relevantBatches)
    val progress = projectionBatch?.let { batch ->
        InstallProgress(
            fraction = batch.expectedBytes.takeIf { it > 0L }?.let { batch.bytesReceived.toFloat() / it.toFloat() },
            bytesReceived = batch.bytesReceived,
            bytesTotal = batch.expectedBytes,
            label = batch.artifacts.firstOrNull { it.state == DownloadArtifactState.RUNNING }
                ?.request?.metadata?.artifact?.relativePath?.substringAfterLast('/'),
        )
    } ?: InstallProgress()
    val error = when (projectionBatch?.state) {
        DownloadBatchState.FAILED_RETRYABLE -> "Download paused after a problem. Retry when ready."
        DownloadBatchState.FAILED_TERMINAL -> "Download could not be verified. Please start it again."
        else -> null
    }
    return DurableDownloadProjection(
        isDownloading = relevantBatches.any { it.state in activeBatchStates },
        activeArtifact = runningTask?.request?.metadata?.artifact,
        files = variants,
        components = setup,
        progress = progress,
        error = error,
    )
}

private fun DownloadBatchSnapshot.runningTask(): DownloadArtifactSnapshot? =
    artifacts.asSequence().filter { it.state == DownloadArtifactState.RUNNING }.minByOrNull { it.artifactId }
