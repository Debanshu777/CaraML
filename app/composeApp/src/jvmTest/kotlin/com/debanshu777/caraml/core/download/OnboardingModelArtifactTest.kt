package com.debanshu777.caraml.core.download

import kotlinx.coroutines.test.runTest
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OnboardingModelArtifactTest {
    @Test
    fun dictationOnnxPublishesThreePinnedFilesInOneGenerationAndKeepsOldTransferIdentity() {
        val dictation = OnboardingModelCatalog.entry(OnboardingCapability.DICTATION)
        val metadata = dictation.artifacts.map(dictation::metadata)
        assertEquals(setOf("encoder", "decoder", "tokens"), metadata.map { it.logicalRole }.toSet())
        assertEquals(3, metadata.map { it.destinationRelativePath }.distinct().size)
        assertEquals(1, metadata.map { it.generationRootRelativePath }.distinct().size)
        dictation.artifacts.zip(metadata).forEach { (artifact, item) ->
            assertEquals(artifact.sourceUrl, OnboardingModelCatalog.sourceUrl(item.artifact))
        }

        val legacy = identity(
            "caraml/starter-dictation",
            "c521a4b02f422512d734391fdf08bb08c0862f68",
            "ggml-tiny-q5_1.bin",
            "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7",
            32_152_673L,
        )
        assertEquals(
            "https://huggingface.co/ggerganov/whisper.cpp/resolve/c521a4b02f422512d734391fdf08bb08c0862f68/ggml-tiny-q5_1.bin?download=true",
            OnboardingModelCatalog.sourceUrl(legacy),
        )
        assertTrue(dictation.storageModelId != legacy.repositoryId)
        assertNull(OnboardingModelCatalog.sourceUrl(identity(
            dictation.storageModelId,
            legacy.immutableRevision,
            legacy.relativePath,
            requireNotNull(legacy.remoteObjectId).removePrefix("sha256:"),
            32_152_673L,
        )))
    }

    @Test
    fun v3ChatDoesNotReplaceOrAliasTheSmolLm2Transfer() {
        val current = OnboardingModelCatalog.entry(OnboardingCapability.CHAT)
        val legacy = OnboardingModelCatalog.legacyChat
        assertEquals(3, OnboardingModelCatalog.VERSION)
        assertEquals("caraml/starter-chat", legacy.storageModelId)
        assertTrue(current.storageModelId != legacy.storageModelId)
        assertEquals("LFM2.5-350M-QAD-Q4_0.gguf", current.primaryArtifact.path)
        assertEquals("LiquidAI", current.metadata(current.primaryArtifact).author)
        assertEquals("HuggingFaceTB", legacy.metadata(legacy.primaryArtifact).author)
        assertEquals(legacy.primaryArtifact.sourceUrl, OnboardingModelCatalog.sourceUrl(legacy.metadata(legacy.primaryArtifact).artifact))
        assertNull(OnboardingModelCatalog.sourceUrl(identity(
            current.storageModelId, legacy.revision, legacy.primaryArtifact.path,
            legacy.primaryArtifact.sha256, legacy.primaryArtifact.sizeBytes,
        )))
    }

    @Test
    fun kittenArchiveAndLexiconShareOnePublishedGeneration() {
        val voice = OnboardingModelCatalog.entry(OnboardingCapability.READ_ALOUD)
        val metadata = voice.artifacts.map(voice::metadata)
        val bundleId = com.debanshu777.caraml.core.download.transfer.artifactBundleId(metadata.map { it.artifact })
        assertEquals(setOf(bundleId), metadata.map { it.bundleId }.toSet())
        assertEquals(1, metadata.map { it.generationRootRelativePath }.distinct().size)
    }

    @Test
    fun sourceResolverAcceptsOnlyExactPinnedSyntheticArtifactIdentities() {
        val entry = OnboardingModelCatalog.entry(OnboardingCapability.CHAT)
        val artifact = entry.primaryArtifact
        val exactIdentity = entry.metadata(artifact).artifact

        assertEquals(artifact.sourceUrl, OnboardingModelCatalog.sourceUrl(exactIdentity))
        assertNull(OnboardingModelCatalog.sourceUrl(identity(entry.storageModelId, "f".repeat(40), artifact.path, artifact.sha256, artifact.sizeBytes)))
        assertNull(OnboardingModelCatalog.sourceUrl(identity(entry.storageModelId, entry.revision, "other.gguf", artifact.sha256, artifact.sizeBytes)))
        assertNull(OnboardingModelCatalog.sourceUrl(identity(entry.storageModelId, entry.revision, artifact.path, "0".repeat(64), artifact.sizeBytes)))
        assertNull(OnboardingModelCatalog.sourceUrl(identity(entry.storageModelId, entry.revision, artifact.path, artifact.sha256, artifact.sizeBytes + 1)))
        // The upstream identity is never silently aliased to the private onboarding owner.
        assertNull(OnboardingModelCatalog.sourceUrl(identity(entry.sourceRepository, entry.revision, artifact.path, artifact.sha256, artifact.sizeBytes)))
    }

    @Test
    fun kittenPreparerRejectsWrongDigestTraversalAndSymlinksWithoutPublishing() = runTest {
        withOnboardingFixture { fixture ->
            fixture.writeArchive(listOf(
                TarItem("kitten-nano-en-v0_8-int8/model.int8.onnx", fixture.bytes.model),
                TarItem("kitten-nano-en-v0_8-int8/voices.bin", fixture.bytes.voices),
                TarItem("kitten-nano-en-v0_8-int8/tokens.txt", fixture.bytes.tokens),
            ))
            val wrongDigest = fixture.bytes.expected.toMutableList().also { expected ->
                expected[0] = expected[0].copy(sha256 = "0".repeat(64))
            }
            assertFalse(fixture.preparer.prepareKitten(fixture.root.path, fixture.archive.path,
                fixture.lexicon.path, fixture.destination.path, wrongDigest))
            assertFalse(fixture.destination.exists())

            fixture.writeArchive(listOf(TarItem("../model.int8.onnx", fixture.bytes.model)))
            assertFalse(fixture.preparer.prepareKitten(fixture.root.path, fixture.archive.path,
                fixture.lexicon.path, fixture.destination.path, fixture.bytes.expected))
            assertFalse(fixture.destination.exists())

            fixture.writeArchive(listOf(
                TarItem("kitten-nano-en-v0_8-int8/model.int8.onnx", linkTarget = "../../outside"),
                TarItem("kitten-nano-en-v0_8-int8/voices.bin", fixture.bytes.voices),
                TarItem("kitten-nano-en-v0_8-int8/tokens.txt", fixture.bytes.tokens),
            ))
            assertFalse(fixture.preparer.prepareKitten(fixture.root.path, fixture.archive.path,
                fixture.lexicon.path, fixture.destination.path, fixture.bytes.expected))
            assertFalse(fixture.destination.exists())
        }
    }

    @Test
    fun kittenPreparerRejectsArchivesThatExceedTheEntryBound() = runTest {
        withOnboardingFixture { fixture ->
            fixture.writeArchive((0 until 513).map { index ->
                TarItem("kitten-nano-en-v0_8-int8/espeak-ng-data/unused-$index", ByteArray(0))
            })
            assertFalse(fixture.preparer.prepareKitten(fixture.root.path, fixture.archive.path,
                fixture.lexicon.path, fixture.destination.path, fixture.bytes.expected))
            assertFalse(fixture.destination.exists())
        }
    }

    @Test
    fun samePathRepairRestoresInterruptedBackupAndKeepsGoodOutputOnFailure() = runTest {
        withOnboardingFixture { fixture ->
            fixture.writeArchive(fixture.validItems())
            assertTrue(fixture.preparer.prepareKitten(fixture.root.path, fixture.archive.path,
                fixture.lexicon.path, fixture.destination.path, fixture.bytes.expected))

            val backup = File(fixture.destination.parentFile, ".${fixture.destination.name}.recovery-backup")
            assertTrue(fixture.destination.renameTo(backup))
            assertNotNull(fixture.preparer.inspectKitten(fixture.root.path, fixture.destination.path,
                fixture.bytes.expected))
            assertTrue(fixture.destination.exists())
            assertFalse(backup.exists())

            fixture.writeArchive(fixture.validItems())
            val badExpected = fixture.bytes.expected.toMutableList().also { expected ->
                expected[0] = expected[0].copy(sha256 = "f".repeat(64))
            }
            assertFalse(fixture.preparer.prepareKitten(fixture.root.path, fixture.archive.path,
                fixture.lexicon.path, fixture.destination.path, badExpected))
            assertNotNull(fixture.preparer.inspectKitten(fixture.root.path, fixture.destination.path,
                fixture.bytes.expected))
        }
    }

    /** The opt-in integration fixture uses the exact upstream archive and lexicon. */
    @Test
    fun pinnedUpstreamArchiveExtractsOnlyThePinnedInferenceFilesWhenLocalFixtureExists() = runTest {
        val fixtureDirectory = System.getenv("CARAML_ONBOARDING_KITTEN_FIXTURE_DIR")?.let(::File) ?: return@runTest
        val entry = OnboardingModelCatalog.entry(OnboardingCapability.READ_ALOUD)
        val fixtures = entry.artifacts.associate { artifact ->
            val fixture = fixtureDirectory.resolve(artifact.path)
            assertEquals(artifact.sizeBytes, fixture.length())
            assertEquals(artifact.sha256, sha256(fixture.readBytes()))
            artifact.role to fixture
        }

        val root = java.nio.file.Files.createTempDirectory("caraml-pinned-kitten-").toFile()
        try {
            val archiveCopy = fixtures.getValue("archive").copyTo(root.resolve("source.tar.bz2"))
            val lexicon = fixtures.getValue("lexicon").copyTo(root.resolve("lexicon-en-us.txt"))
            val expected = entry.derivedFiles
            val destination = File(root, "starter-content/read-aloud-pinned")
            val preparer = JavaOnboardingArchivePreparer()
            assertTrue(preparer.prepareKitten(root.path, archiveCopy.path, lexicon.path,
                destination.path, expected))
            val installed = assertNotNull(preparer.inspectKitten(root.path, destination.path, expected))
            assertEquals(expected.map(OnboardingArtifact::path).toSet(), installed.keys)
        } finally {
            root.deleteRecursively()
        }
    }
}

private data class TarItem(
    val name: String,
    val bytes: ByteArray = byteArrayOf(),
    val linkTarget: String? = null,
)

private data class FixtureBytes(
    val model: ByteArray,
    val voices: ByteArray,
    val tokens: ByteArray,
    val lexicon: ByteArray,
) {
    val expected: List<OnboardingArtifact> = listOf(
        artifact("model.int8.onnx", "model", model),
        artifact("voices.bin", "voices", voices),
        artifact("tokens.txt", "tokens", tokens),
        artifact("lexicon-en-us.txt", "lexicon", lexicon),
    )
}

private class OnboardingFixture(val root: File) {
    val bytes = FixtureBytes("model".encodeToByteArray(), "voices".encodeToByteArray(),
        "tokens".encodeToByteArray(), "lexicon".encodeToByteArray())
    val archive = File(root, "source.tar.bz2")
    val lexicon = File(root, "lexicon-en-us.txt").also { it.writeBytes(bytes.lexicon) }
    val destination = File(root, "published/read-aloud")
    val preparer = JavaOnboardingArchivePreparer()

    fun writeArchive(items: List<TarItem>) {
        FileOutputStream(archive).use { file ->
            BZip2CompressorOutputStream(BufferedOutputStream(file)).use { compressed ->
                TarArchiveOutputStream(compressed).use { tar ->
                    items.forEach { item ->
                        val entry = item.linkTarget?.let { TarArchiveEntry(item.name, TarArchiveEntry.LF_SYMLINK).also { it.linkName = item.linkTarget } }
                            ?: TarArchiveEntry(item.name).also { it.size = item.bytes.size.toLong() }
                        tar.putArchiveEntry(entry)
                        if (item.linkTarget == null) tar.write(item.bytes)
                        tar.closeArchiveEntry()
                    }
                }
            }
        }
    }

    fun validItems() = listOf(
        TarItem("kitten-nano-en-v0_8-int8/model.int8.onnx", bytes.model),
        TarItem("kitten-nano-en-v0_8-int8/voices.bin", bytes.voices),
        TarItem("kitten-nano-en-v0_8-int8/tokens.txt", bytes.tokens),
    )
}

private suspend fun withOnboardingFixture(block: suspend (OnboardingFixture) -> Unit) {
    val root = java.nio.file.Files.createTempDirectory("caraml-onboarding-test-").toFile()
    try {
        block(OnboardingFixture(root))
    } finally {
        root.deleteRecursively()
    }
}

private fun artifact(path: String, role: String, contents: ByteArray) = OnboardingArtifact(
    path = path,
    role = role,
    sizeBytes = contents.size.toLong(),
    sha256 = sha256(contents),
    sourceUrl = "https://example.invalid/$path",
)

private fun identity(repository: String, revision: String, path: String, hash: String, size: Long) =
    requireNotNull(com.debanshu777.caraml.core.download.transfer.DownloadArtifactIdentity.create(
        repository, revision, path, "sha256:$hash", size,
    ))

private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
    .digest(bytes)
    .joinToString("") { "%02x".format(it.toInt() and 0xff) }
