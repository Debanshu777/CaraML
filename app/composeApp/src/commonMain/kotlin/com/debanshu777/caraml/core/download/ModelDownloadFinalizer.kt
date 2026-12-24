package com.debanshu777.caraml.core.download

import com.debanshu777.caraml.core.recommendation.ModelFileIdentity
import com.debanshu777.caraml.core.recommendation.canonicalDownloadRemoteObjectId
import com.debanshu777.caraml.core.recommendation.storage.EncodedModelEvidence
import com.debanshu777.caraml.core.recommendation.storage.PersistedModelEvidenceCodec
import com.debanshu777.caraml.core.storage.catalog.InstalledCatalogRecord
import com.debanshu777.caraml.core.storage.catalog.InstalledCatalogSnapshot
import com.debanshu777.caraml.core.storage.catalog.InstalledModelCatalogDao
import com.debanshu777.caraml.core.storage.catalog.InstalledModelPublicationCoordinator
import com.debanshu777.caraml.core.storage.catalog.artifactStorageCoordinationKey
import com.debanshu777.caraml.core.storage.component.DownloadedComponentEntity
import com.debanshu777.caraml.core.storage.evidence.toEntity
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.download.transfer.ArtifactVerificationException
import com.debanshu777.caraml.core.download.transfer.ArtifactManifest
import com.debanshu777.caraml.core.download.transfer.DownloadArtifactIdentity
import com.debanshu777.caraml.core.download.transfer.DownloadManager
import com.debanshu777.caraml.core.download.transfer.DownloadMetadataDTO
import com.debanshu777.caraml.core.download.transfer.StoragePathProvider
import com.debanshu777.caraml.core.download.transfer.deleteValidatedArtifactEntries
import com.debanshu777.caraml.core.download.transfer.persistedArtifactStorageLocation
import com.debanshu777.caraml.core.download.diffusion.DIFFUSERS_BUNDLE_DB_FILENAME
import com.debanshu777.caraml.core.platform.AppLogger
import kotlinx.coroutines.CancellationException
import kotlin.time.TimeSource
import kotlin.time.Clock

interface BundlePublisher {
    suspend fun publish(ownerModelId: String, artifacts: List<DownloadMetadataDTO>): Boolean
    suspend fun validate(ownerModelId: String, artifacts: List<DownloadMetadataDTO>): Boolean
    suspend fun pendingReplacement(ownerModelId: String, artifacts: List<DownloadMetadataDTO>): ArtifactManifest? = null
    suspend fun acknowledgeReplacement(ownerModelId: String, artifacts: List<DownloadMetadataDTO>): Boolean = true
    suspend fun current(ownerModelId: String): ArtifactManifest? = null
}

class DownloadManagerBundlePublisher(
    private val downloadManager: DownloadManager,
) : BundlePublisher {
    override suspend fun publish(ownerModelId: String, artifacts: List<DownloadMetadataDTO>): Boolean {
        val started = TimeSource.Monotonic.markNow()
        return downloadManager.publishBundle(ownerModelId, artifacts) { stage, reason ->
            AppLogger.i("Download") { "stage=bundle_publication boundary=${stage.name} reason=${reason.name} elapsedMs=${started.elapsedNow().inWholeMilliseconds}" }
        }
    }

    override suspend fun validate(ownerModelId: String, artifacts: List<DownloadMetadataDTO>): Boolean =
        downloadManager.validateBundle(ownerModelId, artifacts)

    override suspend fun pendingReplacement(ownerModelId: String, artifacts: List<DownloadMetadataDTO>) =
        downloadManager.pendingBundleReplacement(ownerModelId, artifacts)

    override suspend fun acknowledgeReplacement(ownerModelId: String, artifacts: List<DownloadMetadataDTO>) =
        downloadManager.acknowledgeBundleReplacement(ownerModelId, artifacts)

    override suspend fun current(ownerModelId: String): ArtifactManifest? =
        downloadManager.validatedBundle(ownerModelId)
}

fun interface ModelCatalogPublisher {
    suspend fun publish(batch: DownloadBatchSnapshot, evidence: EncodedModelEvidence)
    suspend fun snapshot(ownerModelId: String): InstalledCatalogSnapshot? = null
    suspend fun cleanupPrior(previous: ArtifactManifest, current: List<DownloadMetadataDTO>): Boolean = true
}

class RepositoryModelCatalogPublisher(
    private val catalog: InstalledModelCatalogDao,
    private val paths: StoragePathProvider,
    private val nowEpochMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ModelCatalogPublisher {
    override suspend fun snapshot(ownerModelId: String): InstalledCatalogSnapshot? = catalog.snapshotReady(ownerModelId)

    override suspend fun publish(batch: DownloadBatchSnapshot, evidence: EncodedModelEvidence) {
        require(evidence == batch.evidence) { "Catalog evidence does not belong to the download batch" }
        val primary = batch.artifacts.filter { it.request.primary }
        require(primary.isNotEmpty())
        val representative = primary.singleOrNull { it.request.metadata.logicalRole == "model" }
            ?: primary.singleOrNull()
            ?: primary.first()
        val metadata = representative.request.metadata
        val directoryBundle = primary.size > 1
        require(primary.map { it.request.metadata.generationRootRelativePath }.distinct().size == 1) {
            "Primary artifacts span storage generations"
        }
        val publishedAt = nowEpochMs()
        catalog.replaceReady(
            InstalledCatalogRecord(
                model = LocalModelEntity(
                    modelId = batch.ownerModelId,
                    filename = if (directoryBundle) {
                        DIFFUSERS_BUNDLE_DB_FILENAME
                    } else {
                        metadata.layoutRelativePath.substringAfterLast('/')
                    },
                    localPath = if (directoryBundle) {
                        generationRoot(metadata)
                    } else {
                        localPath(metadata)
                    },
                    sizeBytes = if (metadata.libraryName == "onnx") batch.artifacts.sumOf { it.expectedBytes }
                        else primary.sumOf { it.expectedBytes },
                    downloadedAt = publishedAt,
                    author = metadata.author,
                    libraryName = metadata.libraryName,
                    pipelineTag = metadata.pipelineTag,
                    contextLength = metadata.contextLength,
                    modelType = batch.modelType,
                    componentStatus = LocalModelEntity.STATUS_READY,
                    isMainModel = true,
                ),
                components = batch.artifacts.filterNot { it.request.primary }.map { artifact ->
                    val component = artifact.request.metadata
                    DownloadedComponentEntity(
                        repoId = component.artifact.repositoryId,
                        filePath = component.artifact.relativePath,
                        role = component.logicalRole,
                        localPath = localPath(component),
                        sizeBytes = component.sizeBytes,
                        downloadedAt = publishedAt,
                        immutableRevision = component.artifact.immutableRevision,
                        remoteObjectId = requireNotNull(component.artifact.remoteObjectId) {
                            "Catalog component lacks remote identity"
                        },
                        bundleId = component.bundleId,
                        contentSha256 = component.artifact.remoteObjectId
                            ?.removePrefix("sha256:")
                            ?.takeIf { it.length == 64 },
                    )
                },
                evidence = evidence.toEntity(batch.ownerModelId, publishedAt),
            ),
        )
    }

    override suspend fun cleanupPrior(
        previous: ArtifactManifest,
        current: List<DownloadMetadataDTO>,
    ): Boolean {
        val retained = current.mapTo(mutableSetOf()) { metadata ->
            listOf(
                metadata.logicalRole,
                metadata.artifact.repositoryId,
                metadata.artifact.immutableRevision,
                metadata.artifact.relativePath,
                metadata.destinationRelativePath,
                metadata.bundleId,
            )
        }
        val candidates = previous.entries.filterNot { entry ->
            listOf(
                entry.logicalRole,
                entry.identity.repositoryId,
                entry.identity.immutableRevision,
                entry.identity.relativePath,
                entry.localRelativePath,
                entry.bundleId,
            ) in retained
        }
        val unreferenced = candidates.filter { entry ->
            val root = paths.getModelsStorageDirectory(entry.identity.repositoryId).trimEnd('/')
            val target = "$root/${entry.localRelativePath}"
            val generation = persistedArtifactStorageLocation(
                entry.identity,
                entry.bundleId,
                entry.localRelativePath,
            )?.generationRootRelativePath?.let { "$root/$it" }
            catalog.countCatalogStorageReferences(target) == 0L &&
                (generation == null || catalog.countCatalogStorageReferences(generation) == 0L)
        }
        return unreferenced.isEmpty() || deleteValidatedArtifactEntries(paths, unreferenced)
    }

    private fun localPath(metadata: DownloadMetadataDTO): String =
        "${paths.getModelsStorageDirectory(metadata.artifact.repositoryId)}/${metadata.destinationRelativePath}"

    private fun generationRoot(metadata: DownloadMetadataDTO): String =
        metadata.generationRootRelativePath?.let { relative ->
            "${paths.getModelsStorageDirectory(metadata.artifact.repositoryId)}/$relative"
        } ?: paths.getModelsStorageDirectory(metadata.artifact.repositoryId)
}

class ModelDownloadFinalizer(
    private val store: DownloadTaskStore,
    private val bundlePublisher: BundlePublisher,
    private val catalogPublisher: ModelCatalogPublisher,
    private val publicationCoordinator: InstalledModelPublicationCoordinator,
    private val onboardingSpeechPublisher: OnboardingSpeechBundlePublisher? = null,
    private val evidenceCodec: PersistedModelEvidenceCodec = PersistedModelEvidenceCodec(),
) : BatchFinalizer {
    override suspend fun finalize(batchId: String) {
        val started = TimeSource.Monotonic.markNow()
        var stage = "BATCH_LOOKUP"
        try {
            val batch = store.getBatch(batchId) ?: throw ArtifactVerificationException()
            val evidence = validateEvidence(batch) { stage = it }
            stage = "IMMUTABLE_LAYOUT"
            val artifacts = batch.artifacts.map { it.request.metadata }
            if (artifacts.any { !it.usesImmutableStorageLayout }) throw ArtifactVerificationException()
            stage = "CURRENT_BUNDLE"
            val observedBundle = bundlePublisher.current(batch.ownerModelId)
            stage = "PENDING_BUNDLE"
            val pendingBundle = bundlePublisher.pendingReplacement(batch.ownerModelId, artifacts)
            val storageKeys = (artifacts.map { metadata ->
                artifactStorageCoordinationKey(
                    metadata.artifact.repositoryId,
                    metadata.destinationRelativePath,
                )
            } + (observedBundle?.entries.orEmpty() + pendingBundle?.entries.orEmpty()).map { entry ->
                artifactStorageCoordinationKey(entry.identity.repositoryId, entry.localRelativePath)
            }).distinct()
            stage = "PUBLICATION_LOCK"
            publicationCoordinator.withArtifactPublication(batch.ownerModelId, storageKeys) {
                stage = "CATALOG_SNAPSHOT"
                val speechBatch = batch.modelType == modelType(OnboardingCapability.DICTATION) ||
                    batch.modelType == modelType(OnboardingCapability.READ_ALOUD)
                if (!speechBatch) catalogPublisher.snapshot(batch.ownerModelId)
                stage = "BUNDLE_PUBLISH"
                if (!bundlePublisher.publish(batch.ownerModelId, artifacts)) throw ArtifactVerificationException()
                stage = "BUNDLE_VALIDATE"
                if (!bundlePublisher.validate(batch.ownerModelId, artifacts)) throw ArtifactVerificationException()
                stage = "PENDING_REPLACEMENT"
                val previous = bundlePublisher.pendingReplacement(batch.ownerModelId, artifacts)
                stage = "CATALOG_PUBLISH"
                if (speechBatch) requireNotNull(onboardingSpeechPublisher) { "Onboarding speech publication is unavailable" }.publish(batch)
                else catalogPublisher.publish(batch, evidence)
                stage = "PRIOR_CLEANUP"
                if (previous != null && !catalogPublisher.cleanupPrior(previous, artifacts)) {
                    throw ReplacementCleanupException()
                }
                stage = "REPLACEMENT_ACKNOWLEDGE"
                if (!bundlePublisher.acknowledgeReplacement(batch.ownerModelId, artifacts)) {
                    throw ReplacementCleanupException()
                }
            }
            AppLogger.i("Download") { "stage=finalization boundary=COMPLETE outcome=completed elapsedMs=${started.elapsedNow().inWholeMilliseconds}" }
        } catch (failure: Exception) {
            val reason = when (failure) {
                is CancellationException -> "CANCELLED"
                is ArtifactVerificationException -> "INTEGRITY"
                is ReplacementCleanupException -> "REPLACEMENT_PENDING"
                else -> "OTHER"
            }
            AppLogger.i("Download") { "stage=finalization boundary=$stage outcome=failed reason=$reason elapsedMs=${started.elapsedNow().inWholeMilliseconds}" }
            throw failure
        }
    }

    private fun validateEvidence(batch: DownloadBatchSnapshot, setStage: (String) -> Unit): EncodedModelEvidence {
        setStage("EVIDENCE_DECODE")
        val decoded = try {
            evidenceCodec.decode(batch.evidence)
        } catch (_: IllegalArgumentException) {
            throw ArtifactVerificationException()
        }
        setStage("PRIMARY_OWNERSHIP")
        val primary = batch.artifacts.filter { it.request.primary }
        if (primary.isEmpty() || primary.any { it.request.metadata.artifact.repositoryId != batch.ownerModelId } ||
            decoded.descriptor?.repositoryId?.let { it != batch.ownerModelId } == true
        ) {
            throw ArtifactVerificationException()
        }
        setStage("ARTIFACT_IDENTITY")
        val expected = decoded.artifactIdentities.sortedWith(modelIdentityOrder)
        val actual = batch.artifacts
            .map { it.request.metadata.artifact }
            .sortedWith(downloadIdentityOrder)
        if (expected.size != actual.size || expected.zip(actual).any { (left, right) -> !left.matches(right) }) {
            throw ArtifactVerificationException()
        }
        return batch.evidence
    }
}

class ReplacementCleanupException : Exception("Previous model revision cleanup is pending")

private val modelIdentityOrder = compareBy<ModelFileIdentity>({ it.repositoryId }, { it.revision.lowercase() }, { it.path })

private val downloadIdentityOrder = compareBy<DownloadArtifactIdentity>(
    { it.repositoryId },
    { it.immutableRevision.lowercase() },
    { it.relativePath },
)

private fun ModelFileIdentity.matches(artifact: DownloadArtifactIdentity): Boolean {
    val remoteObjectId = artifact.remoteObjectId ?: return false
    val canonicalRemoteObjectId = canonicalDownloadRemoteObjectId() ?: return false
    return repositoryId == artifact.repositoryId &&
        revision.equals(artifact.immutableRevision, ignoreCase = true) &&
        path == artifact.relativePath &&
        sizeBytes == artifact.expectedBytes &&
        canonicalRemoteObjectId.equals(remoteObjectId, ignoreCase = true)
}
