package com.debanshu777.caraml.core.download

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.debanshu777.caraml.core.storage.catalog.InstalledModelCatalogDao
import com.debanshu777.caraml.core.download.transfer.DownloadManager
import com.debanshu777.caraml.core.download.transfer.DownloadMetadataDTO
import com.debanshu777.caraml.core.download.transfer.ArtifactManifest
import com.debanshu777.caraml.core.download.transfer.StoragePathProvider
import com.debanshu777.caraml.core.download.transfer.StoredArtifactKind
import com.debanshu777.caraml.core.recommendation.ModelFileIdentity
import com.debanshu777.caraml.core.recommendation.LlmModelDescriptor
import com.debanshu777.caraml.core.recommendation.QuantizationEvidence
import com.debanshu777.caraml.core.recommendation.TransformerShape
import com.debanshu777.caraml.core.recommendation.Evidence
import com.debanshu777.caraml.core.recommendation.Confidence
import com.debanshu777.caraml.core.recommendation.AssessmentReason
import com.debanshu777.caraml.core.recommendation.storage.PersistedModelEvidenceCodec
import com.debanshu777.caraml.core.download.transfer.InsufficientStorageException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

enum class OnboardingInstallStatus {
    NOT_INSTALLED,
    QUEUED,
    WAITING_FOR_NETWORK,
    DOWNLOADING,
    VERIFYING,
    READY,
    REPAIR_REQUIRED,
    FAILED,
    CANCELLED,
}

data class OnboardingInstallRow(
    val capability: OnboardingCapability,
    val title: String,
    val details: String,
    val sizeBytes: Long,
    val status: OnboardingInstallStatus,
    val bytesReceived: Long,
    val expectedBytes: Long,
    val batchId: String? = null,
    val failureMessage: String? = null,
)

data class OnboardingSetupSnapshot(
    val shouldShowWelcome: Boolean,
    val setupDeferred: Boolean,
    val requested: Set<OnboardingCapability>,
    val canInstall: Boolean,
    val actionError: String?,
    val rows: List<OnboardingInstallRow>,
) {
    fun isReady(capability: OnboardingCapability) =
        rows.any { it.capability == capability && it.status == OnboardingInstallStatus.READY }

    val chatReady: Boolean get() = isReady(OnboardingCapability.CHAT)
    val shouldResumeSetup: Boolean get() = !chatReady || requested.any { !isReady(it) }
}

internal fun selectedCapabilities(ids: Set<String>): Set<OnboardingCapability> =
    OnboardingCapability.entries.filterTo(mutableSetOf()) { it == OnboardingCapability.CHAT || it.id in ids }

/** Coordinates independent durable model batches and keeps setup intent separate from readiness. */
class OnboardingInstallRepository(
    private val preferences: DataStore<Preferences>,
    private val downloadCoordinator: DownloadCoordinator,
    private val downloadManager: DownloadManager,
    private val catalog: InstalledModelCatalogDao,
    private val speechPublisher: OnboardingSpeechBundlePublisher,
    private val storagePaths: StoragePathProvider,
    private val runtimeSupport: OnboardingRuntimeSupport,
    private val scope: CoroutineScope,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val onboardingChatPathRebinder: OnboardingChatCatalogPathRebinder? = null,
) {
    private val workflowMutex = Mutex()
    private val stateMutex = Mutex()
    private val validationMutexes = OnboardingCapability.entries.associateWith { Mutex() }
    private val preferenceFlow = preferences.data
    private val batchesFlow = combine(
        downloadCoordinator.observeForModel(OnboardingModelCatalog.entry(OnboardingCapability.CHAT).storageModelId),
        downloadCoordinator.observeForModel(OnboardingModelCatalog.entry(OnboardingCapability.DICTATION).storageModelId),
        downloadCoordinator.observeForModel(OnboardingModelCatalog.entry(OnboardingCapability.READ_ALOUD).storageModelId),
    ) { chat, dictation, readAloud -> chat + dictation + readAloud }
    private val snapshotState = MutableStateFlow<OnboardingSetupSnapshot?>(null)
    private val readiness = mutableMapOf<OnboardingCapability, ReadinessEntry>()
    private val validationJobs = mutableMapOf<OnboardingCapability, Job>()
    private var latestInput: SnapshotInput? = null

    init {
        // Persisted intent reconciles one model at a time after process restart.
        scope.launch {
            combine(preferenceFlow, batchesFlow) { prefs, batches -> prefs to batches }
                .collect { (prefs, batches) -> acceptInput(SnapshotInput(prefs, batches)) }
        }
    }

    /** All observers share one snapshot and one readiness validation per completed batch generation. */
    fun observe(): Flow<OnboardingSetupSnapshot> = snapshotState.filterNotNull()

    /** Recheck published files at an explicit filesystem freshness boundary such as opening setup. */
    suspend fun refreshReadiness() {
        val (verify, inspect) = stateMutex.withLock {
            val input = latestInput ?: return
            val recheck = mutableListOf<ValidationRequest>()
            val presenceChecks = mutableListOf<ValidationRequest>()
            OnboardingCapability.entries.forEach { capability ->
                val batch = input.batches.latestFor(capability) ?: return@forEach
                val key = batch.onboardingReadinessKey() ?: return@forEach
                val current = readiness[capability]
                if (current?.key != key || current.result == null) {
                    if (validationJobs[capability]?.isActive != true) {
                        readiness[capability] = ReadinessEntry(key, result = null)
                        recheck += ValidationRequest(capability, batch, key)
                    }
                } else {
                    presenceChecks += ValidationRequest(capability, batch, key)
                }
            }
            publishSnapshot(input)
            recheck to presenceChecks
        }
        for (request in verify) startValidation(request)
        for (request in inspect) startPresenceRefresh(request)
    }

    suspend fun installMissing(selection: Set<OnboardingCapability>) {
        val selected = selection + OnboardingCapability.CHAT
        if (!selected.all(runtimeSupport::isSupported)) {
            preferences.edit { prefs ->
                prefs[OFFERED] = true
                prefs[DEFERRED] = false
                prefs[INSTALL_REQUESTED] = false
                prefs[ACTION_ERROR] = "Onboarding model installation is not supported on this device."
            }
            return
        }
        val missing = try {
            checkStorageForMissingRows(selected)
        } catch (error: InsufficientStorageException) {
            preferences.edit { prefs ->
                prefs[OFFERED] = true
                prefs[DEFERRED] = false
                prefs[INSTALL_REQUESTED] = false
                prefs[ACTION_ERROR] = "Not enough storage. Required ${error.requiredBytes} bytes; available ${error.availableBytes} bytes."
            }
            return
        }
        preferences.edit { prefs ->
            prefs[OFFERED] = true
            prefs[DEFERRED] = false
            prefs[REQUESTED_CAPABILITIES] = missing.map { it.id }.toSet()
            prefs[INSTALL_REQUESTED] = true
            prefs.remove(ACTION_ERROR)
        }
    }

    suspend fun defer() {
        preferences.edit { prefs ->
            prefs[OFFERED] = true
            // Leaving the progress screen must not discard already requested speech downloads.
            prefs[DEFERRED] = prefs[INSTALL_REQUESTED] != true
            prefs.remove(ACTION_ERROR)
        }
    }

    suspend fun retry(capability: OnboardingCapability) {
        val batch = latestBatch(capability) ?: return repair(capability)
        when (batch.state) {
            DownloadBatchState.FAILED_RETRYABLE -> downloadCoordinator.retry(batch.batchId)
            DownloadBatchState.PAUSED -> downloadCoordinator.resume(batch.batchId)
            DownloadBatchState.FAILED_TERMINAL,
            DownloadBatchState.CANCELLED,
            DownloadBatchState.COMPLETED,
            -> repair(capability)
            else -> Unit
        }
    }

    suspend fun resume(capability: OnboardingCapability) {
        val batch = latestBatch(capability)
        when (batch?.state) {
            DownloadBatchState.PAUSED -> downloadCoordinator.resume(batch.batchId)
            DownloadBatchState.CANCELLED,
            DownloadBatchState.FAILED_TERMINAL,
            DownloadBatchState.COMPLETED,
            null -> repair(capability)
            else -> preferences.edit { prefs ->
                prefs[OFFERED] = true
                prefs[DEFERRED] = false
                prefs[REQUESTED_CAPABILITIES] = if (prefs[INSTALL_REQUESTED] == true) {
                    prefs[REQUESTED_CAPABILITIES].orEmpty() + capability.id
                } else setOf(capability.id)
                prefs[INSTALL_REQUESTED] = true
            }
        }
    }

    suspend fun repair(capability: OnboardingCapability) {
        val entry = OnboardingModelCatalog.entry(capability)
        try {
            checkStorageForEntries(listOf(entry))
            preferences.edit { prefs ->
                prefs[OFFERED] = true
                prefs[DEFERRED] = false
                prefs.remove(ACTION_ERROR)
            }
            enqueue(capability)
            invalidateReadiness(capability)
        } catch (error: InsufficientStorageException) {
            preferences.edit { prefs ->
                prefs[OFFERED] = true
                prefs[DEFERRED] = false
                prefs[ACTION_ERROR] = "Not enough storage. Required ${error.requiredBytes} bytes; available ${error.availableBytes} bytes."
            }
        }
    }

    suspend fun installedAssets(capability: OnboardingCapability): OnboardingInstalledAssets? {
        if (!runtimeSupport.isSupported(capability)) return null
        val batch = latestBatch(capability) ?: return null
        if (capability == OnboardingCapability.CHAT) {
            val entry = OnboardingModelCatalog.entry(capability)
            onboardingChatPathRebinder?.rebindIfNeeded(entry.storageModelId)
            val manifest = downloadManager.validatedBundle(entry.storageModelId) ?: return null
            val metadata = batch.artifacts.map { it.request.metadata }
            if (batch.state != DownloadBatchState.COMPLETED || !manifest.matchesOnboardingEntry(entry, metadata)) return null
            val record = catalog.snapshotReady(entry.storageModelId) ?: return null
            val primary = metadata.singleOrNull { it.logicalRole == "model" } ?: return null
            val root = storagePaths.getModelsStorageDirectory(entry.storageModelId).trimEnd('/')
            if (record.model.localPath != "$root/${primary.destinationRelativePath}") {
                return null
            }
            val path = record.model.localPath
            return OnboardingInstalledAssets(
                capability = capability,
                rootPath = path.substringBeforeLast('/'),
                files = mapOf(primary.artifact.relativePath.substringAfterLast('/') to path),
                manifestVersion = OnboardingModelCatalog.VERSION,
                artifactIds = batch.artifacts.map(DownloadArtifactSnapshot::artifactId),
            )
        }
        return speechPublisher.resolve(capability, batch)
    }

    private suspend fun acceptInput(input: SnapshotInput) {
        val requests = stateMutex.withLock {
            latestInput = input
            val recheck = mutableListOf<ValidationRequest>()
            OnboardingCapability.entries.forEach { capability ->
                val batch = input.batches.latestFor(capability)
                val key = batch?.onboardingReadinessKey()
                val current = readiness[capability]
                if (key == null) {
                    validationJobs.remove(capability)?.cancel()
                    readiness.remove(capability)
                } else if (current?.key != key) {
                    validationJobs.remove(capability)?.cancel()
                    readiness[capability] = ReadinessEntry(key, result = null)
                    recheck += ValidationRequest(capability, batch, key)
                }
            }
            publishSnapshot(input)
            recheck
        }
        for (request in requests) startValidation(request)
        scheduleNextMissing(input.prefs, input.batches)
    }

    private fun publishSnapshot(input: SnapshotInput) {
        snapshotState.value = makeSnapshot(input.prefs, input.batches)
    }

    private fun makeSnapshot(
        prefs: Preferences,
        batches: List<DownloadBatchSnapshot>,
    ): OnboardingSetupSnapshot {
        val rows = OnboardingCapability.entries.map { capability -> makeRow(capability, batches) }
        val chatSupported = runtimeSupport.isSupported(OnboardingCapability.CHAT)
        val chatReady = rows.any { it.capability == OnboardingCapability.CHAT && it.status == OnboardingInstallStatus.READY }
        val validationPending = OnboardingCapability.entries.any { capability ->
            val batch = batches.latestFor(capability) ?: return@any false
            batch.state == DownloadBatchState.COMPLETED && readiness[capability]?.let {
                it.key == batch.onboardingReadinessKey() && it.result == null
            } == true
        }
        return OnboardingSetupSnapshot(
            // A persisted completed batch is provisionally VERIFYING until its files have been checked.
            // Do not route an existing installation into first-run onboarding during that check.
            shouldShowWelcome = chatSupported && prefs[OFFERED] != true && !chatReady && !validationPending,
            setupDeferred = prefs[DEFERRED] == true,
            requested = if (prefs[INSTALL_REQUESTED] == true) {
                OnboardingCapability.entries.filterTo(mutableSetOf()) { it.id in prefs[REQUESTED_CAPABILITIES].orEmpty() }
            } else emptySet(),
            canInstall = chatSupported,
            actionError = prefs[ACTION_ERROR],
            rows = rows,
        )
    }

    private fun makeRow(
        capability: OnboardingCapability,
        batches: List<DownloadBatchSnapshot>,
    ): OnboardingInstallRow {
        val entry = OnboardingModelCatalog.entry(capability)
        val batch = batches.latestFor(capability)
        if (!runtimeSupport.isSupported(capability)) {
            return OnboardingInstallRow(
                capability, entry.displayName, entry.description, entry.downloadBytes,
                OnboardingInstallStatus.NOT_INSTALLED, 0L, entry.downloadBytes, batch?.batchId,
                "This local runtime is not available on this platform.",
            )
        }
        val readinessEntry = readiness[capability]
        if (batch?.state == DownloadBatchState.COMPLETED &&
            readinessEntry != null && readinessEntry.key == batch.onboardingReadinessKey()
        ) {
            when (readinessEntry.result) {
                true -> return OnboardingInstallRow(
                    capability, entry.displayName, entry.description, entry.downloadBytes,
                    OnboardingInstallStatus.READY, entry.downloadBytes, entry.downloadBytes, batch.batchId,
                )
                null -> return OnboardingInstallRow(
                    capability, entry.displayName, entry.description, entry.downloadBytes,
                    OnboardingInstallStatus.VERIFYING, batch.bytesReceived, batch.expectedBytes, batch.batchId,
                )
                false -> Unit
            }
        }
        val status = when (batch?.state) {
            DownloadBatchState.QUEUED -> OnboardingInstallStatus.QUEUED
            DownloadBatchState.RUNNING -> OnboardingInstallStatus.DOWNLOADING
            DownloadBatchState.WAITING_FOR_NETWORK -> OnboardingInstallStatus.WAITING_FOR_NETWORK
            DownloadBatchState.VERIFYING -> OnboardingInstallStatus.VERIFYING
            DownloadBatchState.PAUSED -> OnboardingInstallStatus.CANCELLED
            DownloadBatchState.FAILED_RETRYABLE,
            DownloadBatchState.FAILED_TERMINAL,
            -> OnboardingInstallStatus.FAILED
            DownloadBatchState.CANCELLED -> OnboardingInstallStatus.CANCELLED
            DownloadBatchState.COMPLETED -> OnboardingInstallStatus.REPAIR_REQUIRED
            null -> OnboardingInstallStatus.NOT_INSTALLED
        }
        return OnboardingInstallRow(
            capability = capability,
            title = entry.displayName,
            details = entry.description,
            sizeBytes = entry.downloadBytes,
            status = status,
            bytesReceived = batch?.bytesReceived ?: 0L,
            expectedBytes = batch?.expectedBytes ?: entry.downloadBytes,
            batchId = batch?.batchId,
            failureMessage = when {
                batch?.state == DownloadBatchState.COMPLETED -> "An installed file is missing or failed verification. Reinstall this model."
                batch?.state == DownloadBatchState.FAILED_RETRYABLE || batch?.state == DownloadBatchState.FAILED_TERMINAL ->
                    if (batch.failureCode == DownloadFailureCode.STORAGE) "Not enough storage space. Free space and retry."
                    else "The installation stopped. Retry this model when ready."
                else -> null
            },
        )
    }

    private suspend fun isReady(capability: OnboardingCapability, batch: DownloadBatchSnapshot): Boolean {
        if (batch.state != DownloadBatchState.COMPLETED) return false
        if (capability == OnboardingCapability.CHAT) return installedAssets(capability) != null
        return speechPublisher.resolve(capability, batch) != null
    }

    /** Lightweight navigation refresh: checks secure paths, file kinds, and sizes, never content identity. */
    private suspend fun hasExpectedFiles(capability: OnboardingCapability, batch: DownloadBatchSnapshot): Boolean {
        if (batch.state != DownloadBatchState.COMPLETED) return false
        val entry = OnboardingModelCatalog.entry(capability)
        val metadata = batch.artifacts.map { it.request.metadata }
        if (!matchesOnboardingMetadata(entry, metadata)) return false
        val manifest = downloadManager.installedBundleForLoad(entry.storageModelId) ?: return false
        if (!manifest.matchesOnboardingEntry(entry, metadata)) return false
        if (capability == OnboardingCapability.CHAT) {
            val primary = metadata.singleOrNull { it.logicalRole == "model" } ?: return false
            val record = catalog.snapshotReady(entry.storageModelId) ?: return false
            val root = storagePaths.getModelsStorageDirectory(entry.storageModelId).trimEnd('/')
            val expectedPath = "$root/${primary.destinationRelativePath}"
            if (record.model.localPath != expectedPath) return false
            return storagePaths.inspectDownloadedArtifact(entry.storageModelId, expectedPath)?.let {
                it.kind == StoredArtifactKind.REGULAR_FILE && it.byteCount == entry.primaryArtifact.sizeBytes
            } == true
        }
        val root = storagePaths.getModelsStorageDirectory(entry.storageModelId).trimEnd('/')
        val paths = when (capability) {
            OnboardingCapability.DICTATION -> metadata.map { item ->
                "${root}/${item.destinationRelativePath}" to item.sizeBytes
            }
            OnboardingCapability.READ_ALOUD -> {
                val archive = metadata.singleOrNull { it.logicalRole == "archive" } ?: return false
                val destination = "$root/starter-content/read-aloud-${archive.bundleId}"
                entry.derivedFiles.map { artifact -> "$destination/${artifact.path}" to artifact.sizeBytes }
            }
            OnboardingCapability.CHAT -> return false
        }
        return paths.isNotEmpty() && paths.all { (path, expectedBytes) ->
            val actual = storagePaths.inspectDownloadedArtifact(entry.storageModelId, path)
            actual?.kind == StoredArtifactKind.REGULAR_FILE && actual.byteCount == expectedBytes
        }
    }

    private suspend fun scheduleNextMissing(prefs: Preferences, batches: List<DownloadBatchSnapshot>) =
        workflowMutex.withLock {
            val currentInput = stateMutex.withLock { latestInput } ?: SnapshotInput(prefs, batches)
            val currentPrefs = currentInput.prefs
            val currentBatches = currentInput.batches
            if (currentPrefs[INSTALL_REQUESTED] != true || currentPrefs[DEFERRED] == true) return@withLock
            // Older requests predate the LFM file. Never turn them into consent for another download.
            val requested = currentPrefs[REQUESTED_CAPABILITIES] ?: return@withLock
            for (capability in OnboardingCapability.entries) {
                if (capability.id !in requested || !runtimeSupport.isSupported(capability)) continue
                val batch = currentBatches.latestFor(capability)
                if (batch?.state == DownloadBatchState.COMPLETED) {
                    val entry = stateMutex.withLock { readiness[capability] }
                    if (entry == null || entry.key != batch.onboardingReadinessKey() || entry.result == null) return@withLock
                    if (entry.result == true) continue
                }
                when (batch?.state) {
                    DownloadBatchState.CANCELLED,
                    DownloadBatchState.FAILED_TERMINAL,
                    -> continue
                    DownloadBatchState.PAUSED,
                    DownloadBatchState.QUEUED,
                    DownloadBatchState.RUNNING,
                    DownloadBatchState.WAITING_FOR_NETWORK,
                    DownloadBatchState.VERIFYING,
                    DownloadBatchState.FAILED_RETRYABLE,
                    DownloadBatchState.COMPLETED,
                    -> return@withLock
                    null -> Unit
                }
                try {
                    enqueue(capability)
                    preferences.edit { it.remove(ACTION_ERROR) }
                } catch (error: InsufficientStorageException) {
                    preferences.edit { prefs ->
                        prefs[INSTALL_REQUESTED] = false
                        prefs[ACTION_ERROR] = "Not enough storage. Required ${error.requiredBytes} bytes; available ${error.availableBytes} bytes."
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    preferences.edit { prefs ->
                        prefs[INSTALL_REQUESTED] = false
                        prefs[ACTION_ERROR] = error.message ?: "The model could not be queued. Please retry."
                    }
                }
                return@withLock
            }
            preferences.edit { it[INSTALL_REQUESTED] = false }
        }

    private suspend fun checkStorageForMissingRows(selected: Set<OnboardingCapability>): Set<OnboardingCapability> {
        val batches = batchesFlow.first()
        acceptInput(SnapshotInput(preferences.data.first(), batches))
        refreshReadiness()
        for (capability in selected) {
            val batch = batches.latestFor(capability) ?: continue
            if (batch.state == DownloadBatchState.COMPLETED) {
                val validation = stateMutex.withLock { validationJobs[capability] }
                validation?.join()
            }
        }
        val current = stateMutex.withLock {
            val input = latestInput ?: SnapshotInput(preferences.data.first(), batches)
            makeSnapshot(input.prefs, input.batches)
        }
        val entries = current.rows.filter {
            it.capability in selected && it.status != OnboardingInstallStatus.READY
        }.map { OnboardingModelCatalog.entry(it.capability) }
        checkStorageForEntries(entries)
        return entries.map { it.capability }.toSet()
    }

    private suspend fun checkStorageForEntries(entries: List<OnboardingModelEntry>) {
        val transferBytes = entries.sumOf(OnboardingModelEntry::downloadBytes)
        val maximumTransferScratch = entries.flatMap(OnboardingModelEntry::artifacts)
            .maxOfOrNull(OnboardingArtifact::sizeBytes) ?: 0L
        val extractionBytes = entries.sumOf { entry -> entry.derivedFiles.sumOf(OnboardingArtifact::sizeBytes) }
        val required = transferBytes + maximumTransferScratch + extractionBytes + STORAGE_MARGIN_BYTES
        val available = storagePaths.getAvailableStorageBytes()
        if (available < required) throw InsufficientStorageException(required, available)
    }

    private suspend fun enqueue(capability: OnboardingCapability): String {
        val entry = OnboardingModelCatalog.entry(capability)
        val artifacts = entry.artifacts.map { artifact ->
            DownloadArtifactRequest(entry.metadata(artifact), primary = artifact.primary)
        }
        val identities = artifacts.map { request ->
            val artifact = request.metadata.artifact
            ModelFileIdentity(
                repositoryId = artifact.repositoryId,
                revision = artifact.immutableRevision,
                path = artifact.relativePath,
                sizeBytes = artifact.expectedBytes,
                gitOid = null,
                lfsOid = artifact.remoteObjectId,
                xetHash = null,
                evidence = emptyList(),
            )
        }
        val descriptor = if (capability == OnboardingCapability.CHAT) {
            val entryArtifact = entry.primaryArtifact
            LlmModelDescriptor(
                repositoryId = entry.storageModelId,
                revision = entry.revision,
                file = identities.single { it.path == entryArtifact.path },
                architecture = "lfm2",
                quantization = QuantizationEvidence.Known("Q4_0"),
                parameterCount = 354_483_968L,
                contextLimit = 128_000,
                transformerShape = TransformerShape(
                    // Conservative KV estimate for the hybrid stack (six attention blocks).
                    layerCount = 16,
                    kvHeadCount = 8,
                    attentionHeadCount = 16,
                    hiddenSize = 1_024,
                    headDim = 64,
                ),
                ggufVersion = 3,
                requiredEngineFeatures = emptyList(),
                evidence = listOf(
                    Evidence(
                        reason = AssessmentReason.METADATA_VALIDATED,
                        confidence = Confidence.HIGH,
                        detail = "Pinned onboarding descriptor; GGUF metadata verified against the pinned artifact.",
                    ),
                ),
            )
        } else null
        val evidence = PersistedModelEvidenceCodec().encode(
            identities,
            descriptor = descriptor,
        )
        return downloadCoordinator.enqueue(
            DownloadBatchRequest(
                ownerModelId = entry.storageModelId,
                modelType = modelType(capability),
                artifacts = artifacts,
                evidence = evidence,
                downloadForLaterConfirmed = false,
                displayName = entry.displayName,
            ),
        )
    }

    private suspend fun latestBatch(capability: OnboardingCapability): DownloadBatchSnapshot? =
        batchesFlow.first().latestFor(capability)

    private suspend fun invalidateReadiness(capability: OnboardingCapability) {
        val request = stateMutex.withLock {
            val input = latestInput ?: return
            val batch = input.batches.latestFor(capability) ?: return
            val key = batch.onboardingReadinessKey() ?: return
            validationJobs.remove(capability)?.cancel()
            readiness[capability] = ReadinessEntry(key, result = null)
            publishSnapshot(input)
            ValidationRequest(capability, batch, key)
        }
        startValidation(request)
    }

    private suspend fun startValidation(request: ValidationRequest) {
        val job: Job = stateMutex.withLock {
            val current = readiness[request.capability]
            if (current?.key != request.key || current.result != null) return
            validationJobs[request.capability]?.takeIf { !it.isCompleted && !it.isCancelled }?.let { return }
            lateinit var validationJob: Job
            validationJob = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    validationMutexes.getValue(request.capability).withLock {
                        val stillCurrent = stateMutex.withLock {
                            readiness[request.capability]?.let { it.key == request.key && it.result == null } == true
                        }
                        if (!stillCurrent) return@withLock
                        val result = try {
                            isReady(request.capability, request.batch)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            false
                        }
                        val nextInput = stateMutex.withLock {
                            if (readiness[request.capability]?.let { it.key == request.key && it.result == null } != true) {
                                return@withLock null
                            }
                            readiness[request.capability] = ReadinessEntry(request.key, result)
                            latestInput?.also(::publishSnapshot)
                        }
                        if (nextInput != null) scheduleNextMissing(nextInput.prefs, nextInput.batches)
                    }
                } finally {
                    stateMutex.withLock {
                        if (validationJobs[request.capability] === validationJob) {
                            validationJobs.remove(request.capability)
                        }
                    }
                }
            }
            validationJobs[request.capability] = validationJob
            validationJob
        }
        job.start()
    }

    private suspend fun startPresenceRefresh(request: ValidationRequest) {
        val job: Job = stateMutex.withLock {
            val current = readiness[request.capability]
            if (current?.key != request.key || current.result == null) return
            validationJobs[request.capability]?.takeIf { !it.isCompleted && !it.isCancelled }?.let { return }
            lateinit var refreshJob: Job
            refreshJob = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    validationMutexes.getValue(request.capability).withLock {
                        val present = try {
                            hasExpectedFiles(request.capability, request.batch)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            false
                        }
                        val shouldVerifyContent = stateMutex.withLock {
                            val currentEntry = readiness[request.capability]
                            if (currentEntry?.key != request.key || currentEntry.result == null) return@withLock false
                            if (!present) readiness[request.capability] = ReadinessEntry(request.key, false)
                            else if (currentEntry.result == false) readiness[request.capability] = ReadinessEntry(request.key, null)
                            latestInput?.also(::publishSnapshot)
                            present && currentEntry.result == false
                        }
                        if (shouldVerifyContent) {
                            val result = try {
                                isReady(request.capability, request.batch)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                false
                            }
                            stateMutex.withLock {
                                if (readiness[request.capability]?.key == request.key) {
                                    readiness[request.capability] = ReadinessEntry(request.key, result)
                                    latestInput?.also(::publishSnapshot)
                                }
                            }
                        }
                        val nextInput = stateMutex.withLock { latestInput }
                        if (nextInput != null) scheduleNextMissing(nextInput.prefs, nextInput.batches)
                    }
                } finally {
                    stateMutex.withLock {
                        if (validationJobs[request.capability] === refreshJob) {
                            validationJobs.remove(request.capability)
                        }
                    }
                }
            }
            validationJobs[request.capability] = refreshJob
            refreshJob
        }
        job.start()
    }

    private data class SnapshotInput(val prefs: Preferences, val batches: List<DownloadBatchSnapshot>)
    private data class ValidationRequest(
        val capability: OnboardingCapability,
        val batch: DownloadBatchSnapshot,
        val key: OnboardingReadinessKey,
    )
    private data class ReadinessEntry(val key: OnboardingReadinessKey, val result: Boolean?)

    private fun List<DownloadBatchSnapshot>.latestFor(capability: OnboardingCapability): DownloadBatchSnapshot? =
        filter { batch ->
            batch.ownerModelId == OnboardingModelCatalog.entry(capability).storageModelId &&
                batch.modelType == modelType(capability)
        }.maxByOrNull(DownloadBatchSnapshot::batchId)

    private companion object {
        // These preference names are persisted by earlier releases and must remain stable.
        val OFFERED = booleanPreferencesKey("starter_setup_offered")
        val DEFERRED = booleanPreferencesKey("starter_setup_deferred")
        val INSTALL_REQUESTED = booleanPreferencesKey("starter_install_requested")
        val REQUESTED_CAPABILITIES = stringSetPreferencesKey("starter_install_capabilities_v3")
        val ACTION_ERROR = stringPreferencesKey("starter_action_error")
        const val STORAGE_MARGIN_BYTES = 64L * 1024L * 1024L
    }
}

internal data class OnboardingReadinessKey(
    val batchId: String,
    val ownerModelId: String,
    val modelType: String,
    val artifacts: List<OnboardingArtifactReadinessIdentity>,
)

internal data class OnboardingArtifactReadinessIdentity(
    val artifactId: String,
    val repositoryId: String,
    val revision: String,
    val path: String,
    val logicalRole: String,
    val destination: String,
    val bundleId: String,
    val expectedBytes: Long,
    val primary: Boolean,
)

internal fun DownloadBatchSnapshot.onboardingReadinessKey(): OnboardingReadinessKey? {
    if (state != DownloadBatchState.COMPLETED) return null
    return OnboardingReadinessKey(
        batchId = batchId,
        ownerModelId = ownerModelId,
        modelType = modelType,
        artifacts = artifacts.map { artifact ->
            val metadata = artifact.request.metadata
            OnboardingArtifactReadinessIdentity(
                artifactId = artifact.artifactId,
                repositoryId = metadata.artifact.repositoryId,
                revision = metadata.artifact.immutableRevision,
                path = metadata.artifact.relativePath,
                logicalRole = metadata.logicalRole,
                destination = metadata.destinationRelativePath,
                bundleId = metadata.bundleId,
                expectedBytes = artifact.expectedBytes,
                primary = artifact.request.primary,
            )
        }.sortedBy(OnboardingArtifactReadinessIdentity::artifactId),
    )
}

internal fun ArtifactManifest.matchesOnboardingEntry(entry: OnboardingModelEntry, metadata: List<DownloadMetadataDTO>): Boolean {
    if (metadata.isEmpty()) return false
    val expected = metadata.map { item ->
        listOf(item.logicalRole, item.artifact.repositoryId, item.artifact.immutableRevision,
            item.artifact.relativePath, item.destinationRelativePath, item.bundleId)
    }.toSet()
    val observed = entries.map { item ->
        listOf(item.logicalRole, item.identity.repositoryId, item.identity.immutableRevision,
            item.identity.relativePath, item.localRelativePath, item.bundleId)
    }.toSet()
    return entry.storageModelId == metadata.first().artifact.repositoryId && expected.size == metadata.size &&
        expected == observed && entries.all { installed ->
            val artifact = entry.artifacts.singleOrNull { it.path == installed.identity.relativePath }
            artifact != null && installed.byteCount == artifact.sizeBytes && installed.contentSha256 == artifact.sha256
        }
}

private fun matchesOnboardingMetadata(entry: OnboardingModelEntry, metadata: List<DownloadMetadataDTO>): Boolean {
    val expected = entry.artifacts.map(entry::metadata)
    return expected.size == metadata.size && expected.toSet() == metadata.toSet()
}
