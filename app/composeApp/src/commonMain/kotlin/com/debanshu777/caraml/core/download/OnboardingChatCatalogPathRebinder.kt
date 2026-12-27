package com.debanshu777.caraml.core.download

import com.debanshu777.caraml.core.download.transfer.ArtifactManifest
import com.debanshu777.caraml.core.download.transfer.StoragePathProvider
import com.debanshu777.caraml.core.download.transfer.StoredArtifactKind
import com.debanshu777.caraml.core.platform.AppLogger
import com.debanshu777.caraml.core.storage.catalog.InstalledModelCatalogDao
import com.debanshu777.caraml.core.storage.catalog.InstalledModelPublicationCoordinator
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity

/** Rebinds the onboarding chat row after an iOS app-container change, using only its pinned manifest. */
class OnboardingChatCatalogPathRebinder(
    private val catalog: InstalledModelCatalogDao,
    private val storagePaths: StoragePathProvider,
    private val verifiedManifest: suspend (String) -> ArtifactManifest?,
    private val publicationCoordinator: InstalledModelPublicationCoordinator,
    private val enabled: Boolean,
) {
    suspend fun rebindIfNeeded(modelId: String): Boolean {
        if (!enabled) return false
        val entry = OnboardingModelCatalog.entryForStorage(modelId) ?: return false
        if (entry.capability != OnboardingCapability.CHAT) return false

        return publicationCoordinator.withOwnerPublication(modelId) {
            val snapshot = catalog.snapshotReady(modelId) ?: return@withOwnerPublication false
            val model = snapshot.model
            val metadata = entry.artifacts.map(entry::metadata)
            val primary = metadata.singleOrNull { it.logicalRole == "model" }
                ?: return@withOwnerPublication false
            if (snapshot.components.isNotEmpty() ||
                model.filename != primary.layoutRelativePath.substringAfterLast('/') ||
                model.sizeBytes != primary.sizeBytes
            ) return@withOwnerPublication false

            val root = storagePaths.getModelsStorageDirectory(modelId).trimEnd('/')
            val expectedPath = "$root/${primary.destinationRelativePath}"
            if (expectedPath == model.localPath) return@withOwnerPublication true

            // This read verifies manifest identities and every payload digest before any catalog mutation.
            val manifest = verifiedManifest(modelId) ?: return@withOwnerPublication false
            if (!manifest.matchesOnboardingEntry(entry, metadata)) return@withOwnerPublication false

            val stored = storagePaths.inspectDownloadedArtifact(modelId, expectedPath)
            if (stored?.kind != StoredArtifactKind.REGULAR_FILE || stored.byteCount != primary.sizeBytes) {
                return@withOwnerPublication false
            }
            if (!catalog.rebindReadyModelPathIfMatches(snapshot, expectedPath)) {
                return@withOwnerPublication false
            }
            AppLogger.i("ModelLoad") { "stage=onboarding_path_rebind outcome=UPDATED" }
            true
        }
    }
}
