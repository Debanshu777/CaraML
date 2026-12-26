package com.debanshu777.caraml.sdk.plugin.diffusion.bridge

actual class DiffusionRunner {
    @Volatile
    private var handle: Long = 0L
    private val nativeAvailable: Boolean = loadDiffusionNativeRuntime()

    private fun requireNativeRuntime() {
        if (!nativeAvailable) throw NativeRuntimeUnavailableException()
    }

    actual fun initialize(nativeLibDir: String) {
        requireNativeRuntime()
        nativeInit(nativeLibDir)
    }

    actual fun loadModel(config: DiffusionModelConfig): Boolean {
        requireNativeRuntime()
        validateModelConfig(config)
        handle = nativeLoadModel(config)
        return handle != 0L
    }

    actual fun modelVersion(): String? =
        if (handle == 0L || !nativeAvailable) null else nativeModelVersion(handle)

    actual fun preflightModel(config: DiffusionModelConfig): DiffusionPreflightResult =
        runDiffusionPreflight(config) {
            requireNativeRuntime()
            nativePreflightModel(it)
        }

    actual fun backendCapabilities(): List<DiffusionBackendCapability> {
        if (!nativeAvailable) return emptyList()
        return try {
            decodeDiffusionBackendCapabilities(nativeBackendCapabilities())
        } catch (_: Throwable) {
            emptyList()
        }
    }

    actual fun probeModelFeatures(
        architecture: String,
        quantization: String?,
        mode: DiffusionGenerationMode,
    ): DiffusionModelFeatureSupport = probeDiffusionModelFeatures(
        architecture = architecture,
        quantization = quantization,
        mode = mode,
        nativeProbe = { arch, quant, nativeMode ->
            requireNativeRuntime()
            nativeProbeModelFeatures(arch, quant, nativeMode)
        },
        nativeVersion = {
            requireNativeRuntime()
            nativeEngineVersion()
        },
    )

    actual fun txt2Img(params: ImageGenParams): ByteArray? {
        if (handle == 0L) return null
        validateImageGenParams(params)
        return nativeTxt2Img(
            handle, params.prompt, params.negativePrompt,
            params.width, params.height, params.steps,
            params.cfgScale, params.seed, params.sampleMethod.value,
            params.loraPaths.toTypedArray(),
            params.loraStrengths.toFloatArray()
        )
    }

    actual fun videoGen(params: VideoGenParams): VideoGenResult? {
        if (handle == 0L) return null
        validateVideoGenParams(params)
        val effectiveFps = IntArray(1)
        val frames = nativeVideoGen(
            handle, params.prompt, params.negativePrompt,
            params.width, params.height, params.videoFrames,
            params.steps, params.cfgScale, params.seed,
            params.sampleMethod.value,
            params.loraPaths.toTypedArray(),
            params.loraStrengths.toFloatArray(), effectiveFps,
        ) ?: return null
        return VideoGenResult(frames.toList(), effectiveFps[0])
    }

    actual fun cancelGeneration(): Boolean =
        handle != 0L && nativeAvailable && nativeCancelGeneration(handle)

    actual fun supportsVideoGeneration(): Boolean = true

    actual fun release() {
        if (handle != 0L) {
            nativeRelease(handle)
            handle = 0L
        }
    }

    actual fun getStepProgress(): IntArray =
        if (nativeAvailable) nativeGetStepProgress() else intArrayOf(0, 0)

    actual fun getDiffusionModelMetadata(modelPath: String): DiffusionModelMetadata? {
        if (!nativeAvailable) return null
        return try {
            nativeGetDiffusionModelMetadata(modelPath)
        } catch (_: LinkageError) {
            null
        }
    }

    private external fun nativeInit(libDir: String)
    private external fun nativeLoadModel(config: DiffusionModelConfig): Long
    private external fun nativePreflightModel(config: DiffusionModelConfig): LongArray?
    private external fun nativeBackendCapabilities(): LongArray?
    private external fun nativeProbeModelFeatures(
        architecture: String,
        quantization: String?,
        mode: Int,
    ): LongArray?
    private external fun nativeEngineVersion(): String?
    private external fun nativeModelVersion(handle: Long): String?
    private external fun nativeTxt2Img(
        handle: Long, prompt: String, negative: String,
        width: Int, height: Int, steps: Int,
        cfg: Float, seed: Long, sampleMethod: Int,
        loraPaths: Array<String>?, loraStrengths: FloatArray?
    ): ByteArray?

    private external fun nativeVideoGen(
        handle: Long, prompt: String, negative: String,
        width: Int, height: Int, videoFrames: Int,
        steps: Int, cfg: Float, seed: Long,
        sampleMethod: Int,
        loraPaths: Array<String>?, loraStrengths: FloatArray?,
        effectiveFpsOut: IntArray,
    ): Array<ByteArray>?

    private external fun nativeRelease(handle: Long)
    private external fun nativeCancelGeneration(handle: Long): Boolean
    actual fun enableImagePreviews() {
        if (nativeAvailable && handle != 0L) try {
            nativeEnablePreviews(handle)
        } catch (_: UnsatisfiedLinkError) {
            // An older installed runtime can still generate the final image.
        }
    }

    actual fun takeImagePreview(): ByteArray? = try {
        if (nativeAvailable && handle != 0L) nativeTakePreview(handle) else null
    } catch (_: UnsatisfiedLinkError) {
        null
    }

    private external fun nativeEnablePreviews(handle: Long)
    private external fun nativeTakePreview(handle: Long): ByteArray?
    private external fun nativeGetStepProgress(): IntArray
    private external fun nativeGetDiffusionModelMetadata(modelPath: String): DiffusionModelMetadata?
}
