package com.debanshu777.caraml.core.download

import com.debanshu777.caraml.core.download.transfer.ArtifactManifest
import com.debanshu777.caraml.core.download.transfer.ArtifactManifestEntry
import com.debanshu777.caraml.core.download.transfer.DownloadArtifactIdentity
import com.debanshu777.caraml.core.download.transfer.DownloadMetadataDTO
import com.debanshu777.caraml.core.recommendation.storage.EncodedModelEvidence
import com.debanshu777.caraml.core.recommendation.storage.InstalledEvidenceState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OnboardingReadinessKeyTest {
    @Test
    fun chatAndSpeechRequireThePinnedManifestContents() {
        for (entry in OnboardingModelCatalog.entries) {
            val metadata = entry.artifacts.map(entry::metadata)
            fun manifest(corrupt: Boolean) = requireNotNull(ArtifactManifest.create(
                metadata.mapIndexed { index, file ->
                    requireNotNull(ArtifactManifestEntry.create(
                        logicalRole = file.logicalRole,
                        identity = file.artifact,
                        byteCount = file.artifact.expectedBytes,
                        contentSha256 = if (corrupt && index == 0) "0".repeat(64) else entry.artifacts[index].sha256,
                        bundleId = file.bundleId,
                        localRelativePath = file.destinationRelativePath,
                        layoutRelativePath = file.layoutRelativePath,
                    ))
                },
            ))
            assertTrue(manifest(false).matchesOnboardingEntry(entry, metadata.reversed()))
            assertFalse(manifest(true).matchesOnboardingEntry(entry, metadata))
            assertFalse(manifest(false).matchesOnboardingEntry(entry, metadata.drop(1)))
        }
    }

    @Test
    fun progressChangesKeepTheCompletedBatchReadinessKeyStable() {
        val batch = completedBatch()
        val progressed = batch.copy(
            artifacts = batch.artifacts.map { artifact -> artifact.copy(bytesReceived = artifact.bytesReceived - 1L) },
        )

        assertEquals(batch.onboardingReadinessKey(), progressed.onboardingReadinessKey())
    }

    @Test
    fun replacementGenerationGetsASeparateKeyAndIncompleteBatchesHaveNoKey() {
        val batch = completedBatch()

        assertNotEquals(
            batch.onboardingReadinessKey(),
            batch.copy(batchId = "replacement-generation").onboardingReadinessKey(),
        )
        assertNull(batch.copy(state = DownloadBatchState.RUNNING).onboardingReadinessKey())
    }

    private fun completedBatch(): DownloadBatchSnapshot {
        val identity = requireNotNull(
            DownloadArtifactIdentity.create(
                repositoryId = "owner/model",
                immutableRevision = "a".repeat(40),
                relativePath = "model.onnx",
                remoteObjectId = "b".repeat(64),
                expectedBytes = 8L,
            ),
        )
        val metadata = DownloadMetadataDTO(
            artifact = identity,
            logicalRole = "model",
            sizeBytes = 8L,
            author = null,
            libraryName = null,
            pipelineTag = null,
        )
        val request = DownloadArtifactRequest(metadata, primary = true)
        return DownloadBatchSnapshot(
            batchId = "generation-one",
            ownerModelId = "owner/model",
            modelType = "text",
            displayName = "Example",
            state = DownloadBatchState.COMPLETED,
            userIntent = DownloadUserIntent.RUN,
            artifacts = listOf(
                DownloadArtifactSnapshot(
                    artifactId = "artifact-one",
                    batchId = "generation-one",
                    request = request,
                    state = DownloadArtifactState.COMPLETED,
                    userIntent = DownloadUserIntent.RUN,
                    bytesReceived = 8L,
                    expectedBytes = 8L,
                ),
            ),
            evidence = EncodedModelEvidence(
                state = InstalledEvidenceState.REQUIRES_ENRICHMENT,
                schemaVersion = 1,
                payload = "{}",
                sha256 = "c".repeat(64),
            ),
        )
    }
}
