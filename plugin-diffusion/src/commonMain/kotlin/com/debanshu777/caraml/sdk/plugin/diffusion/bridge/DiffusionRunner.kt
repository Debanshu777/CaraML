package com.debanshu777.caraml.sdk.plugin.diffusion.bridge

expect class DiffusionRunner() {
    fun initialize(nativeLibDir: String)
    fun loadModel(config: DiffusionModelConfig): Boolean
    fun modelVersion(): String?
    fun preflightModel(config: DiffusionModelConfig): DiffusionPreflightResult
    fun backendCapabilities(): List<DiffusionBackendCapability>
    fun probeModelFeatures(
        architecture: String,
        quantization: String?,
        mode: DiffusionGenerationMode,
    ): DiffusionModelFeatureSupport
    fun txt2Img(params: ImageGenParams): ByteArray?
    fun videoGen(params: VideoGenParams): VideoGenResult?
    fun cancelGeneration(): Boolean
    fun supportsVideoGeneration(): Boolean
    fun release()
    /** Returns [currentStep, totalSteps] for the active generation. Both 0 when idle. */
    fun getStepProgress(): IntArray
    /** Opt in for this loaded model. Only image sampling requests projections. */
    fun enableImagePreviews()
    /** Consume the newest available low-resolution PNG once. Never a final output. */
    fun takeImagePreview(): ByteArray?
    /**
     * Queries metadata for a model file without loading weights into memory.
     * Uses stable-diffusion.cpp's ModelLoader to read GGUF headers.
     *
     * @param modelPath Absolute path to the main model file (.gguf or .safetensors).
     * @return [DiffusionModelMetadata] on success, null if file cannot be read or format is unrecognized.
     */
    fun getDiffusionModelMetadata(modelPath: String): DiffusionModelMetadata?
}
