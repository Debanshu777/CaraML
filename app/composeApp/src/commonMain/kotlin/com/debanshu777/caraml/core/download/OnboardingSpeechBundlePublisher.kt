package com.debanshu777.caraml.core.download

import com.debanshu777.caraml.core.download.transfer.DownloadManager
import com.debanshu777.caraml.core.download.transfer.DownloadMetadataDTO
import com.debanshu777.caraml.core.download.transfer.StoragePathProvider
import com.debanshu777.caraml.core.download.transfer.ArtifactManifest

data class OnboardingInstalledAssets(
    val capability: OnboardingCapability,
    val rootPath: String,
    /** Keys are pinned relative filenames; paths are absolute and ready for a local runtime adapter. */
    val files: Map<String, String>,
    val manifestVersion: Int,
    val artifactIds: List<String>,
)

fun interface OnboardingRuntimeSupport {
    fun isSupported(capability: OnboardingCapability): Boolean
}

class OnboardingSpeechBundlePublisher(
    private val downloadManager: DownloadManager,
    private val storagePaths: StoragePathProvider,
    private val archivePreparer: OnboardingArchivePreparer,
) {
    suspend fun publish(batch: DownloadBatchSnapshot) {
        val entry = entryFor(batch) ?: throw IllegalArgumentException("Unknown onboarding speech batch")
        val metadata = batch.artifacts.map { it.request.metadata }
        requireExactMetadata(entry, metadata)
        require(downloadManager.validatedBundle(entry.storageModelId)?.matches(entry, metadata) == true) {
            "Onboarding source bundle failed verification"
        }
        if (entry.capability == OnboardingCapability.READ_ALOUD) {
            val root = storagePaths.getModelsStorageDirectory(entry.storageModelId)
            val archive = metadata.single { it.logicalRole == "archive" }
            val lexicon = metadata.single { it.logicalRole == "lexicon" }
            val output = "$root/starter-content/read-aloud-${archive.bundleId}"
            val extracted = archivePreparer.prepareKitten(
                storageRoot = root,
                archivePath = absolutePath(root, archive),
                lexiconPath = absolutePath(root, lexicon),
                destinationPath = output,
                expectedFiles = entry.derivedFiles,
            )
            require(extracted) { "Pinned Kitten archive could not be safely prepared" }
        }
    }

    suspend fun resolve(
        capability: OnboardingCapability,
        batch: DownloadBatchSnapshot,
    ): OnboardingInstalledAssets? {
        val entry = OnboardingModelCatalog.entry(capability)
        if (batch.ownerModelId != entry.storageModelId || batch.modelType != modelType(capability) ||
            batch.state != DownloadBatchState.COMPLETED
        ) return null
        val metadata = batch.artifacts.map { it.request.metadata }
        if (!metadataMatches(entry, metadata)) return null
        val published = downloadManager.validatedBundle(entry.storageModelId) ?: return null
        if (!published.matches(entry, metadata)) return null
        val root = storagePaths.getModelsStorageDirectory(entry.storageModelId)
        val paths = when (capability) {
            OnboardingCapability.DICTATION -> metadata.associate { item ->
                item.artifact.relativePath.substringAfterLast('/') to absolutePath(root, item)
            }
            OnboardingCapability.READ_ALOUD -> {
                val archive = metadata.singleOrNull { it.logicalRole == "archive" } ?: return null
                archivePreparer.inspectKitten(
                    storageRoot = root,
                    destinationPath = "$root/starter-content/read-aloud-${archive.bundleId}",
                    expectedFiles = entry.derivedFiles,
                ) ?: return null
            }
            OnboardingCapability.CHAT -> return null
        }
        val expectedKeys = when (capability) {
            OnboardingCapability.DICTATION -> entry.artifacts.map { it.path.substringAfterLast('/') }.toSet()
            OnboardingCapability.READ_ALOUD -> entry.derivedFiles.map(OnboardingArtifact::path).toSet()
            OnboardingCapability.CHAT -> emptySet()
        }
        if (paths.keys != expectedKeys) return null
        return OnboardingInstalledAssets(
            capability = capability,
            rootPath = if (capability == OnboardingCapability.READ_ALOUD) {
                requireNotNull(paths.values.firstOrNull()?.substringBeforeLast('/'))
            } else {
                root
            },
            files = paths,
            manifestVersion = OnboardingModelCatalog.VERSION,
            artifactIds = batch.artifacts.map(DownloadArtifactSnapshot::artifactId),
        )
    }

    private fun entryFor(batch: DownloadBatchSnapshot): OnboardingModelEntry? =
        OnboardingModelCatalog.entryForStorage(batch.ownerModelId)?.takeIf {
            it.capability != OnboardingCapability.CHAT && modelType(it.capability) == batch.modelType
        }

    private fun requireExactMetadata(entry: OnboardingModelEntry, metadata: List<DownloadMetadataDTO>) {
        require(metadataMatches(entry, metadata)) { "Onboarding batch does not match the pinned manifest" }
    }

    private fun metadataMatches(entry: OnboardingModelEntry, metadata: List<DownloadMetadataDTO>): Boolean {
        val expected = entry.artifacts.map { entry.metadata(it).artifact }.toSet()
        val observed = metadata.map(DownloadMetadataDTO::artifact).toSet()
        return expected.size == metadata.size && expected == observed &&
            metadata.all { item ->
                val artifact = entry.artifacts.singleOrNull { it.path == item.artifact.relativePath }
                artifact != null && item.logicalRole == artifact.role && item.sizeBytes == artifact.sizeBytes
            }
    }

    private fun ArtifactManifest.matches(entry: OnboardingModelEntry, metadata: List<DownloadMetadataDTO>): Boolean {
        val expected = metadata.map { item ->
            listOf(item.logicalRole, item.artifact.repositoryId, item.artifact.immutableRevision,
                item.artifact.relativePath, item.destinationRelativePath, item.bundleId)
        }.toSet()
        val observed = entries.map { item ->
            listOf(item.logicalRole, item.identity.repositoryId, item.identity.immutableRevision,
                item.identity.relativePath, item.localRelativePath, item.bundleId)
        }.toSet()
        return entry.storageModelId == metadata.firstOrNull()?.artifact?.repositoryId &&
            expected.size == metadata.size && expected == observed &&
            entries.all { installed ->
                val artifact = entry.artifacts.singleOrNull { it.path == installed.identity.relativePath }
                artifact != null && installed.byteCount == artifact.sizeBytes && installed.contentSha256 == artifact.sha256
            }
    }

    private fun absolutePath(root: String, metadata: DownloadMetadataDTO): String =
        "${root.trimEnd('/')}/${metadata.destinationRelativePath}"
}

internal fun modelType(capability: OnboardingCapability): String = when (capability) {
    // These durable batch purposes and installed paths are persisted by previous releases.
    OnboardingCapability.CHAT -> "starter-chat"
    OnboardingCapability.DICTATION -> "starter-dictation"
    OnboardingCapability.READ_ALOUD -> "starter-read-aloud"
}
