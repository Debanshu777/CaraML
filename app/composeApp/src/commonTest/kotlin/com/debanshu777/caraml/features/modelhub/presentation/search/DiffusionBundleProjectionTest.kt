package com.debanshu777.caraml.features.modelhub.presentation.search

import com.debanshu777.caraml.core.download.transfer.ArtifactManifest
import com.debanshu777.caraml.core.download.transfer.ArtifactManifestEntry
import com.debanshu777.caraml.core.download.transfer.DownloadArtifactIdentity
import com.debanshu777.caraml.core.download.transfer.DownloadMetadataDTO
import com.debanshu777.caraml.core.download.transfer.artifactBundleId
import com.debanshu777.caraml.core.download.transfer.immutableArtifactStorageLocation
import com.debanshu777.caraml.core.download.DownloadArtifactRequest
import com.debanshu777.caraml.core.download.DownloadArtifactSnapshot
import com.debanshu777.caraml.core.download.DownloadArtifactState
import com.debanshu777.caraml.core.download.DownloadBatchSnapshot
import com.debanshu777.caraml.core.download.DownloadBatchState
import com.debanshu777.caraml.core.download.DownloadUserIntent
import com.debanshu777.caraml.core.recommendation.storage.EncodedModelEvidence
import com.debanshu777.caraml.core.recommendation.storage.InstalledEvidenceState
import com.debanshu777.caraml.core.download.diffusion.ComponentRole
import com.debanshu777.caraml.core.download.diffusion.SdCppComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DiffusionBundleProjectionTest {
    @Test
    fun nestedCheckpointsInstallAsOneVerifiedArtifact() {
        for (path in listOf("old/sd_turbo-q8_0.gguf", "weights/checkpoint.safetensors")) {
            val checkpoint = ui(identity(path))
            val unrelated = ui(identity("unet/diffusion_pytorch_model.safetensors"))
            val selected = selectDiffusionFilesToDownload(listOf(checkpoint, unrelated), path)
            val metadata = buildDeterministicDiffusionBundleMetadata(
                selected, emptyList(), null, "stable-diffusion.cpp", "text-to-image",
            )

            assertEquals(listOf(checkpoint), selected)
            assertEquals(checkpoint.artifact, metadata.single().artifact)
            assertEquals("model", metadata.single().logicalRole)
        }
    }

    @Test
    fun diffusersComponentStillSelectsTheMatchingPrecisionBundle() {
        val paths = listOf(
            "unet/diffusion_pytorch_model.safetensors",
            "vae/diffusion_pytorch_model.safetensors",
            "text_encoder/model.safetensors",
            "text_encoder_2/model.safetensors",
        )
        val fp16 = paths.map { it.replace(".safetensors", ".fp16.safetensors") }
        val files = (paths + fp16).map { ui(identity(it)) }
        val selected = selectDiffusionFilesToDownload(files, fp16.first())

        assertEquals(fp16.toSet(), selected.map { it.path }.toSet())
        assertEquals(4, buildDeterministicDiffusionBundleMetadata(
            selected, emptyList(), null, "diffusers", "text-to-image",
        ).size)
    }

    @Test
    fun anotherVariantCanDownloadWithoutTakingOverSelectedProgress() {
        val primary = ui(identity("checkpoint.safetensors"))
        val selected = ui(identity("other.safetensors")).copy(progress = null)
        val exact = buildDeterministicDiffusionBundleMetadata(
            listOf(primary), emptyList(), null, null, null,
        )
        val result = projectDetailDownloads(
            batches = listOf(snapshot("active", exact, DownloadArtifactState.RUNNING)),
            currentRequestBundles = mapOf(requireNotNull(primary.artifact) to requests(exact)),
            files = listOf(primary, selected),
            components = emptyList(),
            selectedPath = selected.path,
        )

        assertTrue(result.isDownloading)
        assertEquals(primary.artifact, result.activeArtifact)
        assertEquals("active", result.files.first().durableControl?.batchId)
        assertEquals(0f, result.files.first().progress)
        assertTrue(result.files.last() === selected)
        assertEquals(InstallProgress(), result.progress)
        assertEquals(null, result.error)
    }

    @Test
    fun completedCancellationLetsTheSameBundleBeInstalledAgain() {
        val primary = ui(identity("checkpoint.safetensors"))
        val metadata = buildDeterministicDiffusionBundleMetadata(listOf(primary), emptyList(), null, null, null)
        val running = snapshot("cancelled", metadata, DownloadArtifactState.RUNNING)
        val cancelled = running.copy(
            state = DownloadBatchState.CANCELLED,
            userIntent = DownloadUserIntent.CANCEL,
            artifacts = running.artifacts.map {
                it.copy(state = DownloadArtifactState.CANCELLED, userIntent = DownloadUserIntent.CANCEL)
            },
        )
        fun project(cleanupPending: Boolean, file: GgufFileUiState) = projectDetailDownloads(
            batches = listOf(cancelled.copy(cancellationCleanupPending = cleanupPending)),
            currentRequestBundles = mapOf(requireNotNull(primary.artifact) to requests(metadata)),
            files = listOf(file),
            components = emptyList(),
            selectedPath = primary.path,
        ).files.single()

        val pending = project(true, primary)
        assertTrue(assertNotNull(pending.durableControl).cancellationPending)
        val cleaned = project(false, pending)
        val control = assertNotNull(cleaned.durableControl)
        assertEquals(DownloadBatchState.CANCELLED, control.batchState)
        assertFalse(control.cancellationPending)
    }

    @Test
    fun losingTheDurableObservationClearsProgressAndControls() {
        val primary = ui(identity("checkpoint.safetensors"))
        val exact = buildDeterministicDiffusionBundleMetadata(
            listOf(primary), emptyList(), null, null, null,
        )
        val running = projectDetailDownloads(
            batches = listOf(snapshot("active", exact, DownloadArtifactState.RUNNING)),
            currentRequestBundles = mapOf(requireNotNull(primary.artifact) to requests(exact)),
            files = listOf(primary),
            components = emptyList(),
            selectedPath = primary.path,
        )
        assertEquals(primary.filename, running.progress.label)
        assertNotNull(running.files.single().durableControl)

        val cleared = projectDetailDownloads(emptyList(), emptyMap(), running.files, emptyList(), primary.path)
        assertFalse(cleared.isDownloading)
        assertEquals(null, cleared.activeArtifact)
        assertEquals(null, cleared.files.single().progress)
        assertEquals(null, cleared.files.single().durableControl)
        assertEquals(InstallProgress(), cleared.progress)
    }

    @Test
    fun durableProjectionKeepsExactTaskVisibleWhenDisplayMetadataIsEnriched() {
        val primary = ui(identity("checkpoint.safetensors"))
        val exact = buildDeterministicDiffusionBundleMetadata(
            selected = listOf(primary),
            componentMetadata = emptyList(),
            author = "original-author",
            libraryName = "original-library",
            pipelineTag = "text-to-image",
        )
        val enriched = exact.map { metadata ->
            metadata.copy(
                author = "enriched-author",
                libraryName = "enriched-library",
                pipelineTag = "image-to-image",
                contextLength = 4096,
            )
        }

        assertNotNull(
            relevantDownloadTask(
                batches = listOf(snapshot("enriched", enriched, DownloadArtifactState.RUNNING)),
                expectedRequests = requests(exact),
                artifact = primary.artifact,
            ),
        )
    }

    @Test
    fun durableProjectionRejectsDuplicateCanonicalTaskIdentity() {
        val primary = ui(identity("checkpoint.safetensors"))
        val component = metadata(
            identity("vae.safetensors", repositoryId = "shared/vae"),
            role = "vae",
        )
        val exact = buildDeterministicDiffusionBundleMetadata(
            selected = listOf(primary),
            componentMetadata = listOf(component),
            author = null,
            libraryName = null,
            pipelineTag = null,
        )
        val duplicated = exact + exact.single { it.logicalRole == "vae" }

        assertEquals(
            null,
            relevantDownloadTask(
                batches = listOf(snapshot("duplicate", duplicated, DownloadArtifactState.RUNNING)),
                expectedRequests = requests(duplicated),
                artifact = primary.artifact,
            ),
        )
    }

    @Test
    fun durableProjectionRejectsBundleWhenExternalComponentRevisionChanged() {
        val primary = ui(identity("checkpoint.safetensors"))
        val oldComponent = metadata(
            identity(
                path = "vae.safetensors",
                repositoryId = "shared/vae",
                revision = "b".repeat(40),
            ),
            role = "vae",
        )
        val currentComponent = metadata(
            identity(
                path = "vae.safetensors",
                repositoryId = "shared/vae",
                revision = "c".repeat(40),
            ),
            role = "vae",
        )
        val oldMetadata = buildDeterministicDiffusionBundleMetadata(
            selected = listOf(primary),
            componentMetadata = listOf(oldComponent),
            author = null,
            libraryName = "stable-diffusion.cpp",
            pipelineTag = "text-to-image",
        )
        val currentMetadata = buildDeterministicDiffusionBundleMetadata(
            selected = listOf(primary),
            componentMetadata = listOf(currentComponent),
            author = null,
            libraryName = "stable-diffusion.cpp",
            pipelineTag = "text-to-image",
        )
        val stale = snapshot("stale", oldMetadata, DownloadArtifactState.COMPLETED)
        val expectedRequests = requests(currentMetadata)

        assertEquals(
            null,
            relevantDownloadControl(listOf(stale), expectedRequests, primary.artifact),
        )
        assertEquals(
            null,
            relevantDownloadTask(listOf(stale), expectedRequests, primary.artifact),
        )
        val current = snapshot("current", currentMetadata, DownloadArtifactState.RUNNING)
        assertEquals(
            current.artifacts.single { it.request.metadata.artifact == primary.artifact }.artifactId,
            relevantDownloadControl(
                listOf(current),
                expectedRequests,
                primary.artifact,
            )?.artifactId,
        )
    }

    @Test
    fun durableProjectionRejectsSameIdentityStoredInWrongGeneration() {
        val artifact = identity("checkpoint.safetensors")
        val expected = buildDeterministicDiffusionBundleMetadata(
            selected = listOf(ui(artifact)),
            componentMetadata = emptyList(),
            author = null,
            libraryName = null,
            pipelineTag = null,
        ).single()
        val wrongBundleId = "d".repeat(64)
        val wrongGeneration = expected.copy(
            bundleId = wrongBundleId,
            destinationRelativePath = immutableArtifactStorageLocation(
                artifact,
                wrongBundleId,
            ).localRelativePath,
        )

        assertEquals(
            null,
            relevantDownloadTask(
                batches = listOf(
                    snapshot(
                        batchId = "wrong-generation",
                        metadata = listOf(wrongGeneration),
                        state = DownloadArtifactState.COMPLETED,
                    ),
                ),
                expectedRequests = requests(listOf(expected)),
                artifact = artifact,
            ),
        )
    }

    @Test
    fun aggregateManifestMarksOnlyTheExactlyCommittedVariant() {
        val committed = identity("model.fp16.safetensors")
        val otherVariant = identity("model.safetensors")
        val bundleId = requireNotNull(artifactBundleId(listOf(committed)))
        val location = immutableArtifactStorageLocation(committed, bundleId)
        val entry = requireNotNull(
            ArtifactManifestEntry.create(
                logicalRole = "model",
                identity = committed,
                byteCount = committed.expectedBytes,
                contentSha256 = "c".repeat(64),
                bundleId = bundleId,
                localRelativePath = location.localRelativePath,
                layoutRelativePath = location.layoutRelativePath,
            ),
        )
        val manifest = requireNotNull(ArtifactManifest.create(listOf(entry)))
        val variants = listOf(ui(committed), ui(otherVariant))

        val projected = projectCommittedDiffusionVariants(variants, manifest)

        assertTrue(projected.single { it.artifact == committed }.isDownloaded)
        assertFalse(projected.single { it.artifact == otherVariant }.isDownloaded)
    }

    @Test
    fun crashBeforeAggregateDoesNotPromoteVariantsFromLegacySyntheticRoomRow() {
        val variants = listOf(ui(identity("model.fp16.safetensors")), ui(identity("model.safetensors")))

        val projected = projectCommittedDiffusionVariants(
            variants = variants,
            manifest = null,
        )

        assertTrue(projected.none(GgufFileUiState::isDownloaded))
    }

    @Test
    fun crashBeforeAggregateDoesNotInferImmutableIdentityFromRoomFilename() {
        val committedPath = "model.fp16.safetensors"
        val variants = listOf(ui(identity(committedPath)), ui(identity("model.safetensors")))

        val projected = projectCommittedDiffusionVariants(
            variants = variants,
            manifest = null,
        )

        assertTrue(projected.none(GgufFileUiState::isDownloaded))
    }

    @Test
    fun interruptedBundleRecoveryIsIndependentOfTreeAndTriggerOrder() {
        val unet = ui(identity("unet/diffusion_pytorch_model.safetensors"))
        val vae = ui(identity("vae/diffusion_pytorch_model.safetensors"))
        val clip = ui(identity("text_encoder/model.safetensors"))
        val clipG = ui(identity("text_encoder_2/model.safetensors"))
        val component = metadata(clipG.artifact!!, "clip_g")

        val forward = buildDeterministicDiffusionBundleMetadata(
            selected = listOf(unet, vae, clip, clipG),
            componentMetadata = listOf(component),
            author = "author",
            libraryName = "library",
            pipelineTag = "text-to-image",
        )
        val reversed = buildDeterministicDiffusionBundleMetadata(
            selected = listOf(clipG, clip, vae, unet),
            componentMetadata = listOf(component),
            author = "author",
            libraryName = "library",
            pipelineTag = "text-to-image",
        )

        assertEquals(forward, reversed)
        assertEquals("model", forward.single { it.artifact == unet.artifact }.logicalRole)
        assertEquals("clip_g", forward.single { it.artifact == clipG.artifact }.logicalRole)
        val generationRoot = forward.map { it.generationRootRelativePath }.toSet().single()
        assertEquals(".caraml-artifacts/${forward.first().bundleId}", generationRoot)
        assertTrue(forward.all(DownloadMetadataDTO::usesImmutableStorageLayout))
        assertEquals(
            setOf(
                "unet/diffusion_pytorch_model.safetensors",
                "vae/diffusion_pytorch_model.safetensors",
                "text_encoder/model.safetensors",
                "text_encoder_2/model.safetensors",
            ),
            forward.mapTo(mutableSetOf(), DownloadMetadataDTO::layoutRelativePath),
        )

        val committed = forward.map { expected -> manifestEntry(expected) }
        committed.indices.forEach { lastCommitted ->
            val prefix = committed.take(lastCommitted + 1).reversed()
            val recovered = recoverInterruptedDiffusionBundle(
                candidates = listOf(reversed, forward).reversed(),
                installedEntries = prefix,
            )

            assertEquals(forward, recovered?.metadata)
            assertEquals(
                prefix.map { it.identity }.toSet(),
                recovered?.installedMetadata?.map { it.artifact }?.toSet(),
            )
        }

        val aggregate = requireNotNull(ArtifactManifest.create(committed))
        assertTrue(aggregate.matchesExactBundle(forward))
    }

    @Test
    fun partialProjectionRequiresRoleBundleDestinationAndIdentity() {
        val file = ui(identity("checkpoint.safetensors"))
        val expected = buildDeterministicDiffusionBundleMetadata(
            selected = listOf(file),
            componentMetadata = emptyList(),
            author = null,
            libraryName = null,
            pipelineTag = null,
        ).single()
        val exact = manifestEntry(expected)
        val wrongRole = requireNotNull(
            ArtifactManifestEntry.create(
                logicalRole = "wrong-role",
                identity = exact.identity,
                byteCount = exact.byteCount,
                contentSha256 = exact.contentSha256,
                bundleId = exact.bundleId,
                localRelativePath = exact.localRelativePath,
                layoutRelativePath = exact.layoutRelativePath,
            ),
        )

        assertEquals(
            emptyList(),
            recoverInterruptedDiffusionBundle(listOf(listOf(expected)), listOf(wrongRole))
                ?.installedMetadata.orEmpty(),
        )
        assertEquals(
            listOf(expected),
            recoverInterruptedDiffusionBundle(listOf(listOf(expected)), listOf(exact))
                ?.installedMetadata,
        )
    }

    @Test
    fun aggregateManifestAtWrongGenerationDoesNotMatchExpectedGeneration() {
        val expected = buildDeterministicDiffusionBundleMetadata(
            selected = listOf(ui(identity("checkpoint.safetensors"))),
            componentMetadata = emptyList(),
            author = null,
            libraryName = null,
            pipelineTag = null,
        ).single()
        val wrongGeneration = manifestEntry(metadata = expected, bundleId = "d".repeat(64))
        val aggregate = requireNotNull(ArtifactManifest.create(listOf(wrongGeneration)))

        assertFalse(aggregate.matchesExactBundle(listOf(expected)))
    }

    @Test
    fun interruptedRecoveryDoesNotReuseExactIdentityFromWrongGeneration() {
        val expected = buildDeterministicDiffusionBundleMetadata(
            selected = listOf(ui(identity("checkpoint.safetensors"))),
            componentMetadata = emptyList(),
            author = null,
            libraryName = null,
            pipelineTag = null,
        ).single()
        val wrongGeneration = manifestEntry(metadata = expected, bundleId = "d".repeat(64))

        assertEquals(
            null,
            recoverInterruptedDiffusionBundle(
                candidates = listOf(listOf(expected)),
                installedEntries = listOf(wrongGeneration),
            ),
        )
    }

    @Test
    fun installedComponentLookupUsesNativeLayoutWithoutTreatingItAsStoragePath() {
        val artifact = requireNotNull(
            DownloadArtifactIdentity.create(
                repositoryId = "shared/vae",
                immutableRevision = "a".repeat(40),
                relativePath = "vae/diffusion_pytorch_model.safetensors",
                remoteObjectId = "sha256:${"b".repeat(64)}",
                expectedBytes = 1,
            ),
        )
        val bundleId = "c".repeat(64)
        val location = immutableArtifactStorageLocation(artifact, bundleId)
        val entry = requireNotNull(
            ArtifactManifestEntry.create(
                logicalRole = "vae",
                identity = artifact,
                byteCount = 1,
                contentSha256 = "b".repeat(64),
                bundleId = bundleId,
                localRelativePath = location.localRelativePath,
                layoutRelativePath = location.layoutRelativePath,
            ),
        )
        val component = SdCppComponent(
            role = ComponentRole.VAE,
            repoId = artifact.repositoryId,
            filePath = artifact.relativePath,
        )

        assertEquals(entry, findInstalledSetupComponent(listOf(entry), component))
    }

    private fun identity(
        path: String,
        repositoryId: String = "org/model",
        revision: String = "a".repeat(40),
    ) = requireNotNull(
        DownloadArtifactIdentity.create(
            repositoryId = repositoryId,
            immutableRevision = revision,
            relativePath = path,
            remoteObjectId = null,
            expectedBytes = 1,
        ),
    )

    private fun ui(identity: DownloadArtifactIdentity) = GgufFileUiState(
        path = identity.relativePath,
        filename = identity.relativePath,
        sizeBytes = identity.expectedBytes,
        isDownloaded = false,
        progress = 42f,
        artifact = identity,
    )

    private fun metadata(identity: DownloadArtifactIdentity, role: String) = DownloadMetadataDTO(
        artifact = identity,
        logicalRole = role,
        sizeBytes = identity.expectedBytes,
        author = null,
        libraryName = "stable-diffusion.cpp",
        pipelineTag = null,
    )

    private fun manifestEntry(
        metadata: DownloadMetadataDTO,
        bundleId: String = metadata.bundleId,
    ): ArtifactManifestEntry {
        val location = immutableArtifactStorageLocation(metadata.artifact, bundleId)
        return requireNotNull(ArtifactManifestEntry.create(
            logicalRole = metadata.logicalRole,
            identity = metadata.artifact,
            byteCount = metadata.artifact.expectedBytes,
            contentSha256 = "c".repeat(64),
            bundleId = bundleId,
            localRelativePath = location.localRelativePath,
            layoutRelativePath = location.layoutRelativePath,
        ))
    }

    private fun requests(metadata: List<DownloadMetadataDTO>): List<DownloadArtifactRequest> =
        metadata.map { value ->
            DownloadArtifactRequest(
                metadata = value,
                primary = value.artifact.repositoryId == "org/model",
            )
        }

    private fun snapshot(
        batchId: String,
        metadata: List<DownloadMetadataDTO>,
        state: DownloadArtifactState,
    ): DownloadBatchSnapshot = DownloadBatchSnapshot(
        batchId = batchId,
        ownerModelId = "org/model",
        modelType = "image",
        displayName = "model",
        state = when (state) {
            DownloadArtifactState.RUNNING -> DownloadBatchState.RUNNING
            DownloadArtifactState.COMPLETED -> DownloadBatchState.COMPLETED
            else -> error("Unsupported fixture state")
        },
        userIntent = DownloadUserIntent.RUN,
        artifacts = requests(metadata).mapIndexed { index, request ->
            DownloadArtifactSnapshot(
                artifactId = "$batchId-$index",
                batchId = batchId,
                request = request,
                state = state,
                userIntent = DownloadUserIntent.RUN,
                bytesReceived = if (state == DownloadArtifactState.COMPLETED) {
                    request.metadata.artifact.expectedBytes
                } else {
                    0L
                },
                expectedBytes = request.metadata.artifact.expectedBytes,
            )
        },
        evidence = EncodedModelEvidence(
            state = InstalledEvidenceState.REQUIRES_ENRICHMENT,
            schemaVersion = 1,
            payload = "{}",
            sha256 = "e".repeat(64),
        ),
    )

}
