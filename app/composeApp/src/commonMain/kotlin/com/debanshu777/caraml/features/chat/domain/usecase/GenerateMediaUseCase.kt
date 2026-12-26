package com.debanshu777.caraml.features.chat.domain.usecase

import com.debanshu777.caraml.core.data.inference.DiffusionInferenceRepository
import com.debanshu777.caraml.core.download.diffusion.SdCppRecommendedParams
import com.debanshu777.caraml.core.download.diffusion.getModelSetup
import com.debanshu777.caraml.core.media.GeneratedMediaStore
import com.debanshu777.caraml.core.rating.DiffusionStepPolicy
import com.debanshu777.caraml.core.rating.DistilledHint
import com.debanshu777.caraml.core.rating.SdArchitecture
import com.debanshu777.caraml.core.rating.SdArchitectureClassifier
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.ImageGenParams
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.SampleMethod
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.VideoGenParams
import kotlin.time.Clock

/** Publish inside the store transaction so a superseded turn can reject and discard its files. */
internal class GenerateMediaUseCase(
    private val repository: DiffusionInferenceRepository,
    private val store: GeneratedMediaStore,
) {
    suspend operator fun invoke(
        mode: GenerationMode,
        content: String,
        messageId: String,
        modelId: String?,
        publish: (imagePath: String?, videoFramePaths: List<String>?) -> Boolean,
    ) {
        val params = mediaParams(content, modelId, repository.getLastLoadedArchitecture())
        when (mode) {
            GenerationMode.Image -> {
                val bytes = repository.generateImage(params, messageId).getOrThrow()
                check(bytes.isNotEmpty()) { "Image generation returned no data" }
                store.saveImage(messageId, bytes) { path -> publish(path, null) }
            }
            GenerationMode.Video -> {
                val frames = repository.generateVideo(params.toVideoParams()).getOrThrow()
                check(frames.isNotEmpty()) { "Video generation returned no frames" }
                store.saveVideo(messageId, frames) { paths -> publish(null, paths) }
            }
            GenerationMode.Text -> error("Text generation uses GenerateResponseUseCase")
        }
    }
}

internal fun mediaParams(
    content: String,
    modelId: String?,
    loadedArchitecture: String?,
    recommendations: SdCppRecommendedParams? = modelId?.let(::getModelSetup)?.recommendedParams,
    fallbackSeed: Long = Clock.System.now().toEpochMilliseconds(),
): ImageGenParams {
    val sampler = SampleMethod.fromName(recommendations?.samplingMethod)
    return ImageGenParams(
        prompt = content.substringBefore('|').trim(),
        negativePrompt = content.substringAfter('|', "").trim(),
        width = recommendations?.width ?: 512,
        height = recommendations?.height ?: 512,
        steps = recommendations?.steps ?: defaultSteps(modelId, loadedArchitecture, sampler),
        cfgScale = recommendations?.cfgScale ?: 7f,
        seed = recommendations?.seed ?: fallbackSeed,
        sampleMethod = sampler,
    )
}

private fun defaultSteps(modelId: String?, loadedArchitecture: String?, sampler: SampleMethod): Int {
    if (modelId == null) return 20
    val architecture = loadedArchitecture?.let { SdArchitecture.fromNativeString(it) }
        ?: SdArchitectureClassifier.classify(emptyList(), modelId)
    val distilled = if (SdArchitectureClassifier.isDistilled(modelId)) DistilledHint.YES else DistilledHint.UNKNOWN
    return DiffusionStepPolicy.recommend(architecture, sampler, distilled).steps
}

internal fun ImageGenParams.toVideoParams() = VideoGenParams(
    prompt = prompt,
    negativePrompt = negativePrompt,
    width = width,
    height = height,
    videoFrames = 16,
    steps = steps,
    cfgScale = cfgScale,
    seed = seed,
    sampleMethod = sampleMethod,
    loraPaths = loraPaths,
    loraStrengths = loraStrengths,
)
