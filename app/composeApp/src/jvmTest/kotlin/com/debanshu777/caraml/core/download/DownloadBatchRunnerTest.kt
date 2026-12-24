package com.debanshu777.caraml.core.download

import com.debanshu777.caraml.core.storage.catalog.InstalledModelPublicationCoordinator
import com.debanshu777.caraml.core.download.transfer.DownloadArtifactIdentity
import com.debanshu777.caraml.core.download.transfer.DownloadManager
import com.debanshu777.caraml.core.download.transfer.DownloadMetadataDTO
import com.debanshu777.caraml.core.download.transfer.DownloadProgressDTO
import com.debanshu777.caraml.core.download.transfer.DownloadResumeMetadata
import com.debanshu777.caraml.core.download.transfer.StoragePathProvider
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadBatchRunnerTest {
    @Test
    fun onboardingConnectionFailureStaysWaitingForWorkManagerNetworkRetry() = runTest {
        val store = RunnerStore(initialEntityTag = null, modelType = modelType(OnboardingCapability.CHAT))
        val transfer = object : ArtifactTransfer {
            override fun download(
                metadata: DownloadMetadataDTO,
                resumeMetadata: DownloadResumeMetadata?,
            ): Flow<DownloadProgressDTO> = flow {
                throw java.net.ConnectException("network unavailable")
            }
        }
        val runner = DownloadBatchRunner(store, transfer, BatchFinalizer {}, { 10L }, { "onboarding-offline" })

        assertEquals(DownloadRunResult.Retry(DownloadFailureCode.NETWORK), runner.run("batch") {})
        assertEquals(
            listOf(DownloadArtifactState.RUNNING, DownloadArtifactState.WAITING_FOR_NETWORK),
            store.transitions,
        )
        assertEquals(DownloadBatchState.WAITING_FOR_NETWORK, store.batchState())
    }

    @Test
    fun ordinaryModelConnectionFailureKeepsExistingRetryableState() = runTest {
        val store = RunnerStore(initialEntityTag = null)
        val transfer = object : ArtifactTransfer {
            override fun download(
                metadata: DownloadMetadataDTO,
                resumeMetadata: DownloadResumeMetadata?,
            ): Flow<DownloadProgressDTO> = flow {
                throw java.net.ConnectException("network unavailable")
            }
        }
        val runner = DownloadBatchRunner(store, transfer, BatchFinalizer {}, { 10L }, { "ordinary-offline" })

        assertEquals(DownloadRunResult.Retry(DownloadFailureCode.NETWORK), runner.run("batch") {})
        assertEquals(DownloadArtifactState.FAILED_RETRYABLE, store.transitions.last())
        assertEquals(DownloadBatchState.FAILED_RETRYABLE, store.batchState())
    }

    @Test
    fun replacementCleanupFailureRemainsRetryable() = runTest {
        val store = RunnerStore(initialArtifactState = DownloadArtifactState.VERIFYING)
        val runner = DownloadBatchRunner(
            store = store,
            transfer = RecordingTransfer(published = true),
            finalizer = BatchFinalizer { throw ReplacementCleanupException() },
            clock = { 10L },
            leaseOwner = { "cleanup-owner" },
        )

        assertEquals(
            DownloadRunResult.Retry(DownloadFailureCode.PLATFORM),
            runner.run("batch") {},
        )
        assertEquals(DownloadArtifactState.FAILED_RETRYABLE, store.transitions.last())
    }

    @Test
    fun corruptBatchFilteredByTheStoreNeverClaimsTransfersOrFinalizes() = runTest {
        val store = RunnerStore(batchAvailable = false)
        val transfer = RecordingTransfer(published = true)
        var finalizerCalls = 0
        val runner = DownloadBatchRunner(
            store = store,
            transfer = transfer,
            finalizer = BatchFinalizer { finalizerCalls += 1 },
            clock = { 10L },
            leaseOwner = { "unsafe-owner" },
        )

        val result = runner.run("batch") {}

        assertEquals(DownloadRunResult.Failed(DownloadFailureCode.PLATFORM), result)
        assertEquals(0, transfer.publishedChecks)
        assertEquals(0, transfer.downloadCalls)
        assertEquals(0, store.claimCalls)
        assertEquals(emptyList(), store.transitions)
        assertEquals(0, finalizerCalls)
    }

    @Test
    fun persistedCheckpointIsForwardedAndArtifactIsVerifiedBeforeCompletion() = runTest {
        val store = RunnerStore()
        val transfer = RecordingTransfer()
        var finalized = false
        val runner = DownloadBatchRunner(
            store = store,
            transfer = transfer,
            finalizer = BatchFinalizer { finalized = true },
            clock = { 10L },
            leaseOwner = { "test-owner" },
        )

        val result = runner.run("batch") {}

        assertEquals(DownloadResumeMetadata(4L, "etag-1", null), transfer.resume)
        assertEquals(
            listOf(
                DownloadArtifactState.RUNNING,
                DownloadArtifactState.VERIFYING,
                DownloadArtifactState.COMPLETED,
            ),
            store.transitions,
        )
        assertTrue(finalized)
        assertEquals(DownloadRunResult.Completed, result)
        assertTrue(store.released)
    }

    @Test
    fun legacyCheckpointWithoutValidatorsRestartsThroughTheNormalTransfer() = runTest {
        val store = RunnerStore(initialEntityTag = null)
        val transfer = RecordingTransfer()
        val runner = DownloadBatchRunner(store, transfer, BatchFinalizer {}, { 10L })
        assertEquals(DownloadRunResult.Completed, runner.run("batch") {})
        assertEquals(1, transfer.downloadCalls)
        assertEquals(null, transfer.resume)
    }

    @Test
    fun activeProgressRenewsTheLeaseAcrossMoreThanFifteenMinutes() = runTest {
        var now = 0L
        val store = RunnerStore()
        val transfer = object : ArtifactTransfer {
            override fun download(metadata: DownloadMetadataDTO, resumeMetadata: DownloadResumeMetadata?): Flow<DownloadProgressDTO> = flow {
                for (bytes in listOf(6L, 8L, 10L)) {
                    now += 10 * 60_000L
                    emit(DownloadProgressDTO(bytes, 10L, bytes * 10f,
                        localPath = "/synthetic/published".takeIf { bytes == 10L },
                        contentSha256 = "c".repeat(64).takeIf { bytes == 10L }, entityTag = "etag-1"))
                }
            }
        }
        val runner = DownloadBatchRunner(store, transfer, BatchFinalizer {}, { now }, { "steady-owner" })
        assertEquals(DownloadRunResult.Completed, runner.run("batch") {})
        assertEquals(3, store.leaseRenewals)
        assertTrue(now > 15 * 60_000L)
    }

    @Test
    fun alreadyPublishedArtifactIsFinalizedWithoutAnotherNetworkTransfer() = runTest {
        val store = RunnerStore()
        val transfer = RecordingTransfer(published = true)
        var finalized = false
        val runner = DownloadBatchRunner(
            store = store,
            transfer = transfer,
            finalizer = BatchFinalizer { finalized = true },
            clock = { 10L },
            leaseOwner = { "recovery-owner" },
        )

        assertEquals(DownloadRunResult.Completed, runner.run("batch") {})

        assertEquals(0, transfer.downloadCalls)
        assertTrue(finalized)
        assertEquals(
            listOf(
                DownloadArtifactState.RUNNING,
                DownloadArtifactState.VERIFYING,
                DownloadArtifactState.COMPLETED,
            ),
            store.transitions,
        )
    }

    @Test
    fun completedArtifactMissingFromImmutablePublicationIsDownloadedAgain() = runTest {
        val store = RunnerStore(initialArtifactState = DownloadArtifactState.COMPLETED)
        val transfer = RecordingTransfer(published = false)
        var finalized = false
        val runner = DownloadBatchRunner(
            store = store,
            transfer = transfer,
            finalizer = BatchFinalizer { finalized = true },
            clock = { 10L },
            leaseOwner = { "reinstall-owner" },
        )

        assertEquals(DownloadRunResult.Completed, runner.run("batch") {})

        assertEquals(1, store.requeueCalls)
        assertEquals(1, transfer.downloadCalls)
        assertEquals(null, transfer.resume)
        assertTrue(finalized)
        assertEquals(
            listOf(
                DownloadArtifactState.RUNNING,
                DownloadArtifactState.VERIFYING,
                DownloadArtifactState.COMPLETED,
            ),
            store.transitions,
        )
    }

    @Test
    fun completedArtifactPublicationCheckFailureDoesNotDiscardDurableCompletion() = runTest {
        val store = RunnerStore(initialArtifactState = DownloadArtifactState.COMPLETED)
        var finalizerCalls = 0
        val transfer = object : ArtifactTransfer {
            override suspend fun isPublished(metadata: DownloadMetadataDTO): Boolean =
                error("publication unavailable")

            override fun download(
                metadata: DownloadMetadataDTO,
                resumeMetadata: DownloadResumeMetadata?,
            ): Flow<DownloadProgressDTO> = error("must not download")
        }
        val runner = DownloadBatchRunner(
            store = store,
            transfer = transfer,
            finalizer = BatchFinalizer { finalizerCalls += 1 },
            clock = { 10L },
            leaseOwner = { "verification-error-owner" },
        )

        assertEquals(
            DownloadRunResult.Retry(DownloadFailureCode.PLATFORM),
            runner.run("batch") {},
        )
        assertEquals(0, store.requeueCalls)
        assertEquals(0, store.claimCalls)
        assertEquals(0, finalizerCalls)
    }

    @Test
    fun requeuedMissingArtifactWaitsWhenAnotherRunnerOwnsItsClaim() = runTest {
        val store = RunnerStore(
            initialArtifactState = DownloadArtifactState.COMPLETED,
            claimResult = false,
        )
        var finalizerCalls = 0
        val runner = DownloadBatchRunner(
            store = store,
            transfer = RecordingTransfer(published = false),
            finalizer = BatchFinalizer { finalizerCalls += 1 },
            clock = { 10L },
            leaseOwner = { "losing-owner" },
        )

        assertEquals(
            DownloadRunResult.Retry(DownloadFailureCode.PLATFORM),
            runner.run("batch") {},
        )
        assertEquals(1, store.requeueCalls)
        assertEquals(1, store.claimCalls)
        assertEquals(0, finalizerCalls)
    }

    @Test
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun cancellationWhileFinalizerWaitsForOwnerLockNeverMarksArtifactFailed() = runTest {
        val store = RunnerStore(initialArtifactState = DownloadArtifactState.VERIFYING)
        val coordinator = InstalledModelPublicationCoordinator()
        val lockEntered = CompletableDeferred<Unit>()
        val releaseLock = CompletableDeferred<Unit>()
        var finalizerEntered = false
        val lockHolder = async(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withOwnerPublication("owner/model") {
                lockEntered.complete(Unit)
                releaseLock.await()
            }
        }
        lockEntered.await()
        val runner = DownloadBatchRunner(
            store = store,
            transfer = RecordingTransfer(),
            finalizer = BatchFinalizer {
                coordinator.withOwnerPublication("owner/model") {
                    finalizerEntered = true
                }
            },
            clock = { 10L },
            leaseOwner = { "cancelled-owner" },
        )

        val runnerJob = async(start = CoroutineStart.UNDISPATCHED) { runner.run("batch") {} }
        runCurrent()
        runnerJob.cancelAndJoin()
        releaseLock.complete(Unit)
        lockHolder.await()

        assertFalse(finalizerEntered)
        assertEquals(emptyList(), store.transitions)
    }

    @Test
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun cancellationWhilePublishedCheckWaitsForRootLockNeverMutatesQueuedArtifact() = runTest {
        val root = Files.createTempDirectory("caraml-runner-published-check-").toRealPath().toFile()
        val storage = RunnerStoragePathProvider(root)
        val store = RunnerStore()
        val server = BlockingRunnerDownloadServer(ByteArray(10) { it.toByte() })
        val manager = DownloadManager(storage, server.baseUrl)
        val transfer = CountingManifestTransfer(DownloadManagerArtifactTransfer(manager))
        var finalizerCalls = 0
        val lockHolder = async {
            manager.download(
                modelId = store.metadata.artifact.repositoryId,
                path = store.metadata.artifact.relativePath,
                metadata = store.metadata,
            ).collect {}
        }
        try {
            server.requestStarted.await()
            val runner = DownloadBatchRunner(
                store = store,
                transfer = transfer,
                finalizer = BatchFinalizer { finalizerCalls += 1 },
                clock = { 10L },
                leaseOwner = { "cancelled-published-check" },
            )
            val runnerJob = async(start = CoroutineStart.UNDISPATCHED) { runner.run("batch") {} }
            runCurrent()

            runnerJob.cancel(CancellationException("cancelled while reading manifest"))
            assertFailsWith<CancellationException> { runnerJob.await() }

            assertEquals(0, store.claimCalls)
            assertEquals(0, transfer.downloadCalls)
            assertEquals(0, store.progressUpdateCalls)
            assertEquals(emptyList(), store.transitions)
            assertEquals(0, store.releaseCalls)
            assertEquals(0, finalizerCalls)
        } finally {
            server.releaseResponse()
            lockHolder.await()
            server.close()
            root.deleteRecursively()
        }
    }

    @Test
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun cancellationDuringClaimedTransferCheckpointsStateAndReleasesLease() = runTest {
        val store = RunnerStore()
        val transfer = object : ArtifactTransfer {
            override fun download(
                metadata: DownloadMetadataDTO,
                resumeMetadata: DownloadResumeMetadata?,
            ): Flow<DownloadProgressDTO> = flow { awaitCancellation() }
        }
        val runner = DownloadBatchRunner(
            store = store,
            transfer = transfer,
            finalizer = BatchFinalizer { error("must not finalize") },
            clock = { 10L },
            leaseOwner = { "cancelled-transfer" },
        )

        val runnerJob = async(start = CoroutineStart.UNDISPATCHED) { runner.run("batch") {} }
        runCurrent()
        runnerJob.cancel(CancellationException("system stopped owner"))
        assertFailsWith<CancellationException> { runnerJob.await() }

        assertEquals(
            listOf(DownloadArtifactState.RUNNING, DownloadArtifactState.FAILED_RETRYABLE),
            store.transitions,
        )
        assertTrue(store.released)
        assertTrue(store.releaseCalls >= 1)
    }

    @Test
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun cancellationPreservesOriginalFailureAndAttemptsReleaseWhenCheckpointFails() = runTest {
        val store = RunnerStore(failCancellationCheckpoint = true)
        val transfer = object : ArtifactTransfer {
            override fun download(
                metadata: DownloadMetadataDTO,
                resumeMetadata: DownloadResumeMetadata?,
            ): Flow<DownloadProgressDTO> = flow { awaitCancellation() }
        }
        val runner = DownloadBatchRunner(
            store = store,
            transfer = transfer,
            finalizer = BatchFinalizer { error("must not finalize") },
            clock = { 10L },
            leaseOwner = { "cancelled-transfer" },
        )

        val runnerJob = async(start = CoroutineStart.UNDISPATCHED) { runner.run("batch") {} }
        runCurrent()
        val original = CancellationException("original cancellation")
        runnerJob.cancel(original)
        val thrown = assertFailsWith<CancellationException> { runnerJob.await() }

        assertEquals("original cancellation", thrown.message)
        assertTrue(store.releaseCalls >= 1)
    }
}

private class RecordingTransfer(
    private val published: Boolean = false,
) : ArtifactTransfer {
    var resume: DownloadResumeMetadata? = null
    var downloadCalls: Int = 0
    var publishedChecks: Int = 0

    override suspend fun isPublished(metadata: DownloadMetadataDTO): Boolean {
        publishedChecks += 1
        return published
    }

    override fun download(
        metadata: DownloadMetadataDTO,
        resumeMetadata: DownloadResumeMetadata?,
    ): Flow<DownloadProgressDTO> {
        downloadCalls += 1
        resume = resumeMetadata
        return flowOf(
            DownloadProgressDTO(
                bytesReceived = 10L,
                contentLength = 10L,
                percentage = 1f,
                localPath = "/opaque/completed",
                contentSha256 = "c".repeat(64),
                entityTag = "etag-1",
            ),
        )
    }
}

private class CountingManifestTransfer(
    private val delegate: ArtifactTransfer,
) : ArtifactTransfer {
    var downloadCalls: Int = 0

    override suspend fun isPublished(metadata: DownloadMetadataDTO): Boolean =
        delegate.isPublished(metadata)

    override fun download(
        metadata: DownloadMetadataDTO,
        resumeMetadata: DownloadResumeMetadata?,
    ): Flow<DownloadProgressDTO> {
        downloadCalls += 1
        return delegate.download(metadata, resumeMetadata)
    }
}

private class RunnerStore(
    private val initialEntityTag: String? = "etag-1",
    initialArtifactState: DownloadArtifactState = DownloadArtifactState.QUEUED,
    private val batchAvailable: Boolean = true,
    private val failCancellationCheckpoint: Boolean = false,
    private val claimResult: Boolean = true,
    modelType: String = "text",
) : DownloadTaskStore {
    private val identity = requireNotNull(
        DownloadArtifactIdentity.create("owner/model", "a".repeat(40), "model.gguf", "b".repeat(64), 10L),
    )
    private val scopedMetadata = DownloadMetadataDTO(identity, "model", 10L, null, null, null)
    val metadata = scopedMetadata
    private val request = DownloadArtifactRequest(
        metadata,
        primary = true,
    )
    private var batch = DownloadBatchSnapshot(
        batchId = "batch",
        ownerModelId = "owner/model",
        modelType = modelType,
        displayName = "Model",
        state = when (initialArtifactState) {
            DownloadArtifactState.VERIFYING -> DownloadBatchState.VERIFYING
            DownloadArtifactState.COMPLETED -> DownloadBatchState.COMPLETED
            else -> DownloadBatchState.QUEUED
        },
        userIntent = DownloadUserIntent.RUN,
        artifacts = listOf(
            DownloadArtifactSnapshot(
                artifactId = "artifact",
                batchId = "batch",
                request = request,
                state = initialArtifactState,
                userIntent = DownloadUserIntent.RUN,
                bytesReceived = 4L,
                expectedBytes = 10L,
                entityTag = initialEntityTag,
            ),
        ),
        evidence = pendingEvidence(identity),
    )
    val transitions = mutableListOf<DownloadArtifactState>()
    var released = false
    private var claimedOwner: String? = null
    private var leaseExpires = 0L
    var leaseRenewals = 0
    var claimCalls = 0
    var progressUpdateCalls = 0
    var releaseCalls = 0
    var requeueCalls = 0

    fun batchState() = batch.state

    override suspend fun create(request: DownloadBatchRequest, nowEpochMs: Long) = "batch"
    override fun observeForModel(modelId: String) = flowOf(listOf(batch))
    override suspend fun getBatch(batchId: String) = batch.takeIf { batchAvailable }
    override suspend fun recoverableBatches() = listOfNotNull(batch.takeIf { batchAvailable })
    override suspend fun claim(artifactId: String, owner: String, nowEpochMs: Long, expiresAtEpochMs: Long): Boolean {
        claimCalls += 1
        claimedOwner = owner
        leaseExpires = expiresAtEpochMs
        if (!claimResult) return false
        transitions += DownloadArtifactState.RUNNING
        batch = batch.withArtifactState(DownloadArtifactState.RUNNING)
        return true
    }
    override suspend fun restartTransferCheckpoint(artifactId: String, owner: String, previousBytes: Long, nowEpochMs: Long): Boolean {
        val artifact = batch.artifacts.single()
        if (artifact.state != DownloadArtifactState.RUNNING || artifact.bytesReceived != previousBytes) return false
        batch = batch.copy(artifacts = listOf(artifact.copy(bytesReceived = 0L, entityTag = null, lastModified = null)))
        return true
    }
    override suspend fun updateTransferProgress(artifactId: String, owner: String, bytesReceived: Long,
        entityTag: String?, lastModified: String?, nowEpochMs: Long, expiresAtEpochMs: Long): Boolean {
        if (claimedOwner != owner || nowEpochMs >= leaseExpires || batch.artifacts.single().state != DownloadArtifactState.RUNNING) return false
        leaseExpires = maxOf(leaseExpires, expiresAtEpochMs)
        leaseRenewals += 1
        return updateProgress(artifactId, bytesReceived, entityTag, lastModified, nowEpochMs)
    }
    override suspend fun updateProgress(artifactId: String, bytesReceived: Long, entityTag: String?, lastModified: String?, nowEpochMs: Long): Boolean {
        progressUpdateCalls += 1
        return true
    }
    override suspend fun transitionArtifact(artifactId: String, state: DownloadArtifactState, failureCode: DownloadFailureCode?, nowEpochMs: Long): Boolean {
        transitions += state
        batch = batch.withArtifactState(state)
        return true
    }
    override suspend fun requeueMissingCompletedArtifact(artifactId: String, nowEpochMs: Long): Boolean {
        requeueCalls += 1
        if (batch.artifacts.single().state != DownloadArtifactState.COMPLETED) return false
        batch = batch.copy(
            state = DownloadBatchState.QUEUED,
            artifacts = batch.artifacts.map {
                it.copy(
                    state = DownloadArtifactState.QUEUED,
                    bytesReceived = 0L,
                    entityTag = null,
                    lastModified = null,
                )
            },
        )
        return true
    }
    override suspend fun setUserIntent(batchId: String, intent: DownloadUserIntent, nowEpochMs: Long) = true
    override suspend fun setPlatformTaskId(artifactId: String, platformTaskId: String?, nowEpochMs: Long) = true
    override suspend fun checkpointCancellation(
        batchId: String,
        artifactId: String,
        owner: String,
        nowEpochMs: Long,
    ): Boolean {
        if (failCancellationCheckpoint) error("checkpoint unavailable")
        val next = when (batch.userIntent) {
            DownloadUserIntent.PAUSE -> DownloadArtifactState.PAUSED
            DownloadUserIntent.CANCEL -> DownloadArtifactState.CANCELLED
            DownloadUserIntent.RUN -> DownloadArtifactState.FAILED_RETRYABLE
        }
        return transitionArtifact(
            artifactId,
            next,
            DownloadFailureCode.NETWORK.takeIf { batch.userIntent == DownloadUserIntent.RUN },
            nowEpochMs,
        )
    }
    override suspend fun releaseLease(artifactId: String, owner: String, nowEpochMs: Long): Boolean {
        releaseCalls += 1
        released = true
        return true
    }
    override suspend fun clearAll() = Unit

    private fun DownloadBatchSnapshot.withArtifactState(state: DownloadArtifactState) = copy(
        state = when (state) {
            DownloadArtifactState.RUNNING -> DownloadBatchState.RUNNING
            DownloadArtifactState.VERIFYING -> DownloadBatchState.VERIFYING
            DownloadArtifactState.WAITING_FOR_NETWORK -> DownloadBatchState.WAITING_FOR_NETWORK
            DownloadArtifactState.FAILED_RETRYABLE -> DownloadBatchState.FAILED_RETRYABLE
            DownloadArtifactState.COMPLETED -> DownloadBatchState.COMPLETED
            else -> this.state
        },
        artifacts = artifacts.map { it.copy(state = state) },
    )
}

private class RunnerStoragePathProvider(
    private val root: File,
) : StoragePathProvider {
    override fun getModelsStorageDirectory(modelId: String): String =
        File(File(root, "models").apply { mkdirs() }, modelId).absolutePath

    override fun getDatabasePath(): String = File(root, "caraml.db").absolutePath
    override fun fileExists(path: String): Boolean = File(path).exists()
    override fun getAvailableStorageBytes(): Long = Long.MAX_VALUE
    override fun getTotalStorageBytes(): Long = Long.MAX_VALUE
    override fun isModelFileReadable(path: String): Boolean = File(path).isFile
    override fun isDirectoryReadable(path: String): Boolean = File(path).isDirectory
    override fun getFileSize(path: String): Long = File(path).takeIf { it.exists() }?.length() ?: 0L

    override fun deleteDownloadedModelContent(modelId: String, localPath: String): Boolean = false
}

private class BlockingRunnerDownloadServer(
    private val body: ByteArray,
) : AutoCloseable {
    val requestStarted = CompletableDeferred<Unit>()
    private val responseGate = CountDownLatch(1)
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            requestStarted.complete(Unit)
            responseGate.await()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
            exchange.close()
        }
        start()
    }

    val baseUrl: String = "http://127.0.0.1:${server.address.port}"

    fun releaseResponse() {
        responseGate.countDown()
    }

    override fun close() {
        releaseResponse()
        server.stop(0)
    }
}
