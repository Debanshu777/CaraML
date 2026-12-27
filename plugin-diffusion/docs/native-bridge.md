# diffusion native bridge

Kotlin Multiplatform wrapper for **stable-diffusion.cpp** image and video generation. Provides a common `DiffusionRunner` interface backed by platform-specific JNI (Android/JVM) and cinterop (iOS) bindings.

Mirrors the `:plugin-llama` module structure. Native library is built and linked by `:nativeEngine` using the shared GGML graph (see `GgmlUnified.cmake`).

---

## Platforms

| Platform | Binding | Native Library |
|----------|---------|---------------|
| Android | JNI via `System.loadLibrary("diffusion_runner")` | `libdiffusion_runner.so` |
| JVM Desktop | JNI via shared `DesktopNativeLibraries` resolver | `libdiffusion_runner.dylib/.so` or `diffusion_runner.dll` |
| iOS arm64 | Kotlin/Native cinterop | `libllama_runner_merged.a` (includes diffusion) |
| iOS Simulator | Kotlin/Native cinterop | `libllama_runner_merged.a` (sim build) |

---

JVM loading resolves `caraml.native.lib.dir` first, then `compose.application.resources.dir`. A configured directory is authoritative; a missing library fails instead of falling back to a build-tree library. With neither directory configured, the resolver uses `System.loadLibrary`. Package the JNI runtime and its shared backends together; the CaraML desktop host uses `:nativeEngine:stageDesktopRuntime`.

## Package Structure

```
com.debanshu777.caraml.sdk.plugin.diffusion.bridge/
├── DiffusionRunner.kt               # expect class — core interface
├── DiffusionRunner.java.kt          # shared Android/JVM actual in src/javaMain
├── DiffusionNativeRuntime.android.kt # Android library loader
├── DiffusionNativeRuntime.jvm.kt    # Desktop library loader and diagnostics
├── DiffusionRunner.ios.kt           # actual: cinterop wrapper
├── DiffusionModelConfig.kt          # Model paths + device config
├── ImageGenParams.kt                # txt2img parameters
├── VideoGenParams.kt                # txt2vid parameters
├── DiffusionState.kt                # Optional host lifecycle/result state types
├── SampleMethod.kt                  # Sampling algorithm enum
├── DiffusionRunnerExt.kt            # Extension functions
└── DiffusionRunnerValidation.kt     # Config validation

src/commonCpp/
├── diffusion_runner_core.h          # C++ class header
├── diffusion_runner_core.cpp        # Core stable-diffusion.cpp wrapper
├── diffusion_runner_jni.cpp         # JNI bridge
└── DiffusionRunnerCommon.cmake      # CMake source list

src/iosMain/cpp/
├── diffusion_runner.h               # C function declarations
├── diffusion_runner.cpp             # C wrapper
└── diffusion_runner.def             # Kotlin cinterop definition
```

Both `androidMain` and `jvmMain` explicitly include `src/javaMain/kotlin`.
Source sharing preserves the runner class package, JNI method signatures and
consumer keep rules; only native-library loading remains target-specific.

---

## Usage

Prefer the owned `DiffusionEngineProvider` session API described in the
[module README](../README.md). Direct bridge callers must serialize native
ownership and run blocking calls off the UI thread:

```kotlin
withContext(Dispatchers.Default) {
    val runner = DiffusionRunner()
    try {
        runner.initialize(nativeLibraryDirectory)
        check(runner.loadModel(DiffusionModelConfig(
            modelPath = "/path/to/model.safetensors",
            vaePath = "/path/to/vae.safetensors",      // optional companion
            clipLPath = "/path/to/clip_l.safetensors", // optional companion
            nThreads = 4,
            runtimeBackend = DiffusionRuntimeBackend.CPU,
        )))
        val imageBytes = checkNotNull(runner.txt2Img(ImageGenParams(
            prompt = "a cat sitting on a mountain at sunset",
            width = 512, height = 512, steps = 20,
            sampleMethod = SampleMethod.EULER_A,
        )))
        println(imageBytes.size)
    } finally {
        runner.release()
    }
}
```

`cancelGeneration()` signals cancellation. Await the active operation before
releasing its native handle. `generateImage()` and `generateVideo()` provide
suspending wrappers; check `supportsVideoGeneration()` before using video.

`DiffusionState` defines optional host state types: `Idle`, `LoadingModel`,
`ModelReady`, `Generating`, `Complete(imageData)`, and `Error(message)`. The runner
does not emit these states automatically.

---

## DiffusionModelConfig

| Parameter | Type | Description |
|-----------|------|-------------|
| `modelPath` | String | Path to main model file (safetensors/gguf) |
| `vaePath` | String | VAE file path; empty when unused |
| `clipLPath`, `clipGPath` | String | Optional CLIP encoder paths |
| `t5xxlPath`, `llmPath` | String | Optional text encoder paths |
| `nThreads` | Int | CPU thread count; `-1` selects the native default |
| `runtimeBackend` | DiffusionRuntimeBackend | Explicit CPU, Metal, Vulkan or CUDA placement |
| `offloadToCpu`, `keepClipOnCpu`, `keepVaeOnCpu` | Boolean | Parameter residency and component placement controls |
| `flowShift` | Float | Positive infinity selects the model default. Explicit values must be finite and in `0..1000`. |
| `samplingScheduler` | Int | `-1` uses the model default. `0`, `5`, and `6` select discrete, SGM uniform and simple. |
| `freeParamsImmediately` | Boolean | Defaults to false. When enabled, request release of cached model weights and idle backend buffers after each generation. The next request reloads them. |
| `maxVram` | String | Empty for the default, `-1` to reserve 1 GiB, a decimal GiB value or backend assignments such as `vulkan0=2`. |
| `segmentedCompute`, `prefetch` | Boolean | Segmented execution requires a nonzero budget. Prefetch requires segmented execution. |
| `autoFit` | Boolean | Opt in to native device and parameter selection. The app passes explicit plans and leaves this off. |

---

## ImageGenParams

| Parameter | Type | Description |
|-----------|------|-------------|
| `prompt` | String | Positive prompt |
| `negativePrompt` | String | Negative prompt |
| `width` | Int | Output width within validated dimension/pixel limits; multiple of 8 |
| `height` | Int | Output height within validated dimension/pixel limits; multiple of 8 |
| `steps` | Int | Denoising steps within the runner's validated limit |
| `cfgScale` | Float | Classifier-free guidance scale |
| `seed` | Long | RNG seed (-1 = random) |
| `sampleMethod` | SampleMethod | Euler, Euler-A, DPM++2M, LCM, etc. |

---

## SampleMethod

```kotlin
val sampler = SampleMethod.fromName("euler_a")
val nativeValue = sampler.value
```

Sampler IDs are explicit native ABI values, not ordinal positions. The current
choices are defined by `SampleMethod.kt`; unknown names fall back to `EULER_A`.

---

## Native options and output ownership

The bridge targets [stable-diffusion.cpp master-1307-0a45f1e](https://github.com/leejet/stable-diffusion.cpp/tree/0a45f1e) and its [opaque options and tensor API](https://github.com/leejet/stable-diffusion.cpp/blob/0a45f1e/docs/guides/c_api.md). Kotlin, JNI and cinterop retain the existing entry points. Native code checks each option setter and calls `sd_ctx_preload_models` before publishing the handle. Context creation alone only copies the configuration. Preloading follows the upstream residency policy and does not guarantee every weight is already in device memory.

The new engine can batch compatible positive and negative guidance passes. It also caches up to four text-conditioning results by default. These upstream defaults can trade working memory for less repeated work. A one-step Turbo run with guidance scale 1 does not exercise paired guidance, and timings from that workload cannot establish a gain for other models.

Both preflight and load resolve backend assignments before constructing a context. A Vulkan text encoder stays on CPU. VAE placement follows the caller's plan. The previous upstream per-component planner is gone. For direct callers enabling `autoFit`, the bridge selects the upstream preferred device using physical GPU budgets, falls back to CPU without a usable GPU budget and requests CPU parameter storage when the estimated weights exceed the selected budget. This heuristic does not split models across GPUs. The context receives explicit placement with runtime auto-fit disabled. Available memory can change between a preflight and a later load.

The chat client enables image previews on the loaded handle. During an image request, the bridge asks for a denoised `proj` frame on each sampling step and restores the ordinary callback on exit. `PreviewSlot` retains only the most recent single U8 projection up to 512 × 512. Polling takes ownership atomically and encodes a PNG outside the sampling thread. Replacement, cancellation and request teardown release unread frames. Android and desktop use JNI. iOS uses the same step counter and preview slot through cinterop. Rebuild the native bridge when updating the Kotlin API.

Per-context progress callbacks publish only `sampling` events. A cancellation signal can bypass the operation gate. If it arrives during option setup, the first run event forwards it to the active context. Release removes the handle, requests cancellation and waits for the active operation before freeing the context.

Each generation result owns its tensors until PNG encoding finishes. The bridge reads U8 `[channels, width, height]` frames directly and passes malloc-owned PNGs to JNI or iOS for release. Android and desktop video requests check the model-aligned frame count against the 256-frame and 16,777,216 combined-pixel limits before sampling. Encoding individual frames avoids allocating a second packed video tensor. The iOS bridge still does not expose video generation.

## GGML Sharing with llama.cpp

Both runners use the pinned GGML source from `libraries/llama.cpp`.
`GgmlUnified.cmake` configures that source first and lets stable-diffusion.cpp
reuse its targets instead of configuring a second GGML tree. Static/shared
linkage and runtime backend libraries depend on the selected platform profile.
Upstream's shared-GGML compatibility mode disables tensorwise INT8 and ConvRot
kernels and converts FP8 weights to F16 on load. Its compatibility layer also
reports no ordered GPU submissions or device event waits, so some segmented
transfer optimizations require the diffusion repository's own GGML fork.

---

## Building Native Library

```bash
# Desktop
./gradlew :nativeEngine:compileLlamaRunnerDesktop

# iOS arm64
./gradlew :nativeEngine:mergeLlamaRunnerStaticIosArm64
```

The merged iOS `.a` includes both `llama_runner` and `diffusion_runner` objects.

---

## Verification

`./gradlew verifyProject` runs native tests for placement and budget resolution, option round trips, tensor-to-PNG ownership and sampling progress. `CARAML_NATIVE_PARITY=true ./gradlew :plugin-diffusion:jvmTest` additionally checks corrupt safetensors rejection and repeated cleanup. Successful generation requires a compatible local model and separate runtime verification.

## Recent Changes

- Migrated to checked C options, per-context sampling events and owned results at `master-1307-0a45f1e`. Kept the shared llama.cpp GGML build and Kotlin/JNI/iOS entry points.
- Added explicit flow-shift validation, model-aligned frame bounds and opt-in cache release after generation.
