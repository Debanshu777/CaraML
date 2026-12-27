package com.debanshu777.caraml.sdk.plugin.diffusion.bridge

enum class DiffusionRuntimeBackend(val nativeValue: Int) {
    CPU(0),
    METAL(1),
    VULKAN(2),
    CUDA(3),
}

data class DiffusionModelConfig(
    val modelPath: String,
    val vaePath: String = "",
    val llmPath: String = "",
    val clipLPath: String = "",
    val clipGPath: String = "",
    val t5xxlPath: String = "",
    /** Runtime graph placement. Parameter residency is controlled separately by [offloadToCpu]. */
    val runtimeBackend: DiffusionRuntimeBackend = DiffusionRuntimeBackend.CPU,
    val offloadToCpu: Boolean = false,
    val keepClipOnCpu: Boolean = false,
    val keepVaeOnCpu: Boolean = false,
    val diffusionFlashAttn: Boolean = false,
    val enableMmap: Boolean = false,
    val diffusionConvDirect: Boolean = false,
    /** Release weights from RAM/VRAM after each generation; weights reload on next gen. */
    val freeParamsImmediately: Boolean = false,
    val wtype: Int = -1,
    /** Automatic when positive infinity, otherwise a non-negative shift up to 1000. */
    val flowShift: Float = Float.POSITIVE_INFINITY,
    val nThreads: Int = -1,
    /** Prediction type: -1=auto-detect, 0=EPS, 1=V_PRED, 2=EDM_V_PRED, 3=FLOW, 4=FLUX_FLOW, 5=SEFI_FLOW */
    val prediction: Int = -1,
    /** -1=model default, 0=discrete, 5=SGM uniform, 6=simple (Turbo trailing timesteps). */
    val samplingScheduler: Int = -1,
    /** Optional path to a TAESD safetensors file; replaces the full VAE decoder for fast preview. Empty = disabled. */
    val taesdPath: String = "",
    /** Enable VAE tiling for large images (>512×512) to avoid OOM during decode. */
    val vaeTiling: Boolean = false,
    /**
     * stable-diffusion.cpp graph-cut budget: `-1`, decimal GiB, or comma-separated
     * backend assignments such as `cuda0=6,vulkan0=2`.
     */
    val maxVram: String = "",
    /** Request segmented execution within [maxVram] when supported. */
    val segmentedCompute: Boolean = false,
    /** Prefetch the next segment while the current segment executes. */
    val prefetch: Boolean = false,
    /** Choose a device from the upstream memory budgets and use CPU weights when needed. */
    val autoFit: Boolean = false,
)
