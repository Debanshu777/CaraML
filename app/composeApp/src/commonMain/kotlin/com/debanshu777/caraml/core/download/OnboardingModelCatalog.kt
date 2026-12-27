package com.debanshu777.caraml.core.download

import com.debanshu777.caraml.core.download.transfer.DownloadArtifactIdentity
import com.debanshu777.caraml.core.download.transfer.DownloadMetadataDTO
import com.debanshu777.caraml.core.download.transfer.artifactBundleId

/** Stable capability ids persisted by the onboarding setup flow. */
enum class OnboardingCapability(val id: String) {
    CHAT("chat"),
    DICTATION("dictation"),
    READ_ALOUD("read-aloud"),
}

/** The complete transfer identity for one immutable file in the onboarding pack. */
data class OnboardingArtifact(
    val path: String,
    val role: String,
    val sizeBytes: Long,
    val sha256: String,
    val sourceUrl: String,
    val primary: Boolean = false,
) {
    init {
        require(path.isNotBlank() && !path.startsWith('/') && ".." !in path.split('/'))
        require(role.isNotBlank())
        require(sizeBytes > 0L)
        require(sha256.length == 64 && sha256.all { it in '0'..'9' || it in 'a'..'f' })
        require(sourceUrl.startsWith("https://") && sourceUrl.length <= 2_048)
    }
}

/** A curated, versioned record; values come from upstream immutable file metadata. */
data class OnboardingModelEntry(
    val capability: OnboardingCapability,
    val displayName: String,
    val description: String,
    val sourceRepository: String,
    /** Private storage/catalog id. Kept distinct so onboarding never replaces a Hub repo install. */
    val storageModelId: String,
    val revision: String,
    val license: String,
    val supportedLanguages: List<String>,
    val runtime: String,
    val minimumRuntimeRevision: String,
    val artifacts: List<OnboardingArtifact>,
    val requiredDirectories: List<String> = emptyList(),
    /** Files produced or validated by a capability-specific preparer after source verification. */
    val derivedFiles: List<OnboardingArtifact> = emptyList(),
) {
    val downloadBytes: Long get() = artifacts.sumOf(OnboardingArtifact::sizeBytes)
    val primaryArtifact: OnboardingArtifact get() = requireNotNull(artifacts.singleOrNull(OnboardingArtifact::primary))
    private val bundleId by lazy { requireNotNull(artifactBundleId(artifacts.map(::identity))) }

    init {
        require(revision.length == 40 && revision.all { it in '0'..'9' || it in 'a'..'f' })
        require(artifacts.isNotEmpty() && artifacts.count(OnboardingArtifact::primary) == 1)
        require(artifacts.map(OnboardingArtifact::path).distinct().size == artifacts.size)
        require(derivedFiles.map(OnboardingArtifact::path).distinct().size == derivedFiles.size)
        require(requiredDirectories.all { path ->
            path.isNotBlank() && !path.startsWith('/') && ".." !in path.split('/')
        })
    }

    private fun identity(artifact: OnboardingArtifact): DownloadArtifactIdentity = requireNotNull(
        DownloadArtifactIdentity.create(
            repositoryId = storageModelId,
            immutableRevision = revision,
            relativePath = artifact.path,
            remoteObjectId = "sha256:${artifact.sha256}",
            expectedBytes = artifact.sizeBytes,
        ),
    )

    fun metadata(artifact: OnboardingArtifact): DownloadMetadataDTO =
        DownloadMetadataDTO(
            artifact = identity(artifact),
            bundleId = bundleId,
            logicalRole = artifact.role,
            sizeBytes = artifact.sizeBytes,
            author = when (capability) {
                OnboardingCapability.CHAT -> if (storageModelId == OnboardingModelCatalog.legacyChat.storageModelId) "HuggingFaceTB" else "LiquidAI"
                OnboardingCapability.DICTATION -> "OpenAI"
                OnboardingCapability.READ_ALOUD -> "KittenML / sherpa-onnx export"
            },
            libraryName = runtime,
            pipelineTag = when (capability) {
                OnboardingCapability.CHAT -> "text-generation"
                OnboardingCapability.DICTATION -> "automatic-speech-recognition"
                OnboardingCapability.READ_ALOUD -> "text-to-speech"
            },
        )
}

/**
 * Onboarding manifest. Revision pins and SHA-256 values are checked into the app so
 * installation does not depend on a mutable Hub listing. Runtime readiness is checked separately.
 */
object OnboardingModelCatalog {
    const val VERSION = 3

    private const val WHISPER_REPOSITORY = "csukuangfj/sherpa-onnx-whisper-tiny"
    private const val WHISPER_REVISION = "65176e2deb88badc814a94058666cadccc29b61c"

    // Storage IDs retain the starter-* literals from shipped installs so existing rows remain addressable.
    val entries: List<OnboardingModelEntry> = listOf(
        OnboardingModelEntry(
            capability = OnboardingCapability.CHAT,
            displayName = "LFM2.5 350M QAD Q4_0",
            description = "Multilingual chat · Liquid AI",
            sourceRepository = "LiquidAI/LFM2.5-350M-GGUF",
            storageModelId = "caraml/starter-chat-lfm25-350m",
            revision = "657e078c94084481950a2d555a941481f715536b",
            license = "LFM Open License v1.0",
            supportedLanguages = listOf("English", "Arabic", "Chinese", "French", "German", "Japanese", "Korean", "Spanish"),
            runtime = "llama.cpp GGUF",
            minimumRuntimeRevision = "f46bc30cb6a7f68a67e34a00061e20a4ad1eff43",
            artifacts = listOf(
                OnboardingArtifact(
                    path = "LFM2.5-350M-QAD-Q4_0.gguf",
                    role = "model",
                    sizeBytes = 219_312_832L,
                    sha256 = "3d10b6ab8fc91a919534b9558e266255aca0bbc7f6d015963599aa9e74e05b1d",
                    sourceUrl = "https://huggingface.co/LiquidAI/LFM2.5-350M-GGUF/resolve/657e078c94084481950a2d555a941481f715536b/LFM2.5-350M-QAD-Q4_0.gguf?download=true",
                    primary = true,
                ),
            ),
        ),
        OnboardingModelEntry(
            capability = OnboardingCapability.DICTATION,
            displayName = "Whisper tiny multilingual INT8 ONNX",
            description = "Multilingual speech recognition",
            sourceRepository = WHISPER_REPOSITORY,
            storageModelId = "caraml/starter-dictation-onnx",
            revision = WHISPER_REVISION,
            license = "MIT",
            supportedLanguages = listOf("Multilingual; see Whisper model card"),
            runtime = "sherpa-onnx Whisper ASR",
            minimumRuntimeRevision = "af2d8d81dbfa61c4cea4c568da78f3982edca005",
            artifacts = listOf(
                whisperArtifact(
                    path = "tiny-encoder.int8.onnx",
                    role = "encoder",
                    sizeBytes = 12_937_772L,
                    sha256 = "d24fb083ae3b1041fc24e97971d60e280c9342201fbb67b0ab428a8b4a51a434",
                    primary = true,
                ),
                whisperArtifact(
                    path = "tiny-decoder.int8.onnx",
                    role = "decoder",
                    sizeBytes = 89_855_401L,
                    sha256 = "d2fece8dd42771f1df975c6c0445770d0c292bf7547c2cae04a6c0cc57540925",
                ),
                whisperArtifact(
                    path = "tiny-tokens.txt",
                    role = "tokens",
                    sizeBytes = 816_730L,
                    sha256 = "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126",
                ),
            ),
        ),
        OnboardingModelEntry(
            capability = OnboardingCapability.READ_ALOUD,
            displayName = "KittenTTS Nano v0.8 INT8",
            description = "English read-aloud voice",
            sourceRepository = "k2-fsa/sherpa-onnx",
            storageModelId = "caraml/starter-read-aloud",
            revision = "38ad05bdf8163e31275288d4e9945508d34cbf25",
            license = "Apache-2.0 model; see the pinned sherpa-onnx release archive for bundled notices",
            supportedLanguages = listOf("English"),
            runtime = "sherpa-onnx Kitten TTS",
            minimumRuntimeRevision = "af2d8d81dbfa61c4cea4c568da78f3982edca005",
            artifacts = listOf(
                OnboardingArtifact(
                    path = "kitten-nano-en-v0_8-int8.tar.bz2",
                    role = "archive",
                    sizeBytes = 31_220_690L,
                    sha256 = "6fa5be852612ce761094ba74ee6123b4fc4acfefa79bf64dc63acae4a83af2fd",
                    sourceUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kitten-nano-en-v0_8-int8.tar.bz2",
                    primary = true,
                ),
                OnboardingArtifact(
                    path = "lexicon-en-us.txt",
                    role = "lexicon",
                    sizeBytes = 6_305_773L,
                    sha256 = "8b67ae549a465eee78f92ecb74644ad90c3c58ce65f19c68baf85878a10ef73a",
                    sourceUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/lexicon-en-us.txt",
                ),
            ),
            derivedFiles = listOf(
                OnboardingArtifact(
                    path = "model.int8.onnx",
                    role = "model",
                    sizeBytes = 24_370_878L,
                    sha256 = "0ba1e21eda9c8bcc4a70ada7e0d27fefc9ba775aaa037547248ec71f9a3d9b7d",
                    sourceUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kitten-nano-en-v0_8-int8.tar.bz2",
                    primary = true,
                ),
                OnboardingArtifact(
                    path = "voices.bin",
                    role = "voices",
                    sizeBytes = 3_276_800L,
                    sha256 = "d520519c4a3519d44fcfcd943ed0b1e3c5da5cee0eea501d922fac1a93cd24dc",
                    sourceUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kitten-nano-en-v0_8-int8.tar.bz2",
                ),
                OnboardingArtifact(
                    path = "tokens.txt",
                    role = "tokens",
                    sizeBytes = 1_064L,
                    sha256 = "934a4188addc7665dd3410256bb622169242357fbb99d840d9351209b486dabb",
                    sourceUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kitten-nano-en-v0_8-int8.tar.bz2",
                ),
                OnboardingArtifact(
                    path = "lexicon-en-us.txt",
                    role = "lexicon",
                    sizeBytes = 6_305_773L,
                    sha256 = "8b67ae549a465eee78f92ecb74644ad90c3c58ce65f19c68baf85878a10ef73a",
                    sourceUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/lexicon-en-us.txt",
                ),
            ),
        ),
    )

    // Versions 1 and 2 keep their original owner, display name and transfer identity.
    internal val legacyChat = OnboardingModelEntry(
        capability = OnboardingCapability.CHAT,
        displayName = "SmolLM2 135M Instruct Q4_K_M",
        description = "Compact English chat model",
        sourceRepository = "bartowski/SmolLM2-135M-Instruct-GGUF",
        storageModelId = "caraml/starter-chat",
        revision = "09816acd5d99df7be770d85ea30822623dab342c",
        license = "Apache-2.0",
        supportedLanguages = listOf("English"),
        runtime = "llama.cpp GGUF",
        minimumRuntimeRevision = "f46bc30cb6a7f68a67e34a00061e20a4ad1eff43",
        artifacts = listOf(
            OnboardingArtifact(
                path = "SmolLM2-135M-Instruct-Q4_K_M.gguf",
                role = "model",
                sizeBytes = 105_454_432L,
                sha256 = "2e8040ceae7815abe0dcb3540b9995eaa1fa0d2ca9e797d0a635ae4433c68c2d",
                sourceUrl = "https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF/resolve/09816acd5d99df7be770d85ea30822623dab342c/SmolLM2-135M-Instruct-Q4_K_M.gguf?download=true",
                primary = true,
            ),
        ),
    )

    // Existing version 1 batches retain their exact source and private installation directory.
    private val legacyDictation = OnboardingModelEntry(
        capability = OnboardingCapability.DICTATION,
        displayName = "Whisper tiny multilingual Q5_1",
        description = "Multilingual speech recognition",
        sourceRepository = "ggerganov/whisper.cpp",
        storageModelId = "caraml/starter-dictation",
        revision = "c521a4b02f422512d734391fdf08bb08c0862f68",
        license = "MIT",
        supportedLanguages = listOf("Multilingual; see Whisper model card"),
        runtime = "whisper.cpp GGML",
        minimumRuntimeRevision = "d1be6fde11ac6e0407606b4e42fe72d34add8037",
        artifacts = listOf(
            OnboardingArtifact(
                path = "ggml-tiny-q5_1.bin",
                role = "model",
                sizeBytes = 32_152_673L,
                sha256 = "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7",
                sourceUrl = "https://huggingface.co/ggerganov/whisper.cpp/resolve/c521a4b02f422512d734391fdf08bb08c0862f68/ggml-tiny-q5_1.bin?download=true",
                primary = true,
            ),
        ),
    )

    private fun whisperArtifact(
        path: String,
        role: String,
        sizeBytes: Long,
        sha256: String,
        primary: Boolean = false,
    ): OnboardingArtifact = OnboardingArtifact(
        path = path,
        role = role,
        sizeBytes = sizeBytes,
        sha256 = sha256,
        sourceUrl = "https://huggingface.co/$WHISPER_REPOSITORY/resolve/$WHISPER_REVISION/$path?download=true",
        primary = primary,
    )

    internal fun entryForStorage(modelId: String): OnboardingModelEntry? =
        entries.find { it.storageModelId == modelId }
            ?: legacyChat.takeIf { it.storageModelId == modelId }
            ?: legacyDictation.takeIf { it.storageModelId == modelId }

    fun entry(capability: OnboardingCapability): OnboardingModelEntry =
        requireNotNull(entries.singleOrNull { it.capability == capability })

    /** The only accepted source mapping for a pinned synthetic onboarding artifact identity. */
    fun sourceUrl(identity: DownloadArtifactIdentity): String? {
        val entry = entryForStorage(identity.repositoryId) ?: return null
        if (entry.revision != identity.immutableRevision) return null
        val artifact = entry.artifacts.singleOrNull { it.path == identity.relativePath } ?: return null
        if (artifact.sizeBytes != identity.expectedBytes || identity.remoteObjectId != "sha256:${artifact.sha256}") {
            return null
        }
        return artifact.sourceUrl
    }
}
