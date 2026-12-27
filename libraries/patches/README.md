# Native library patches

Local fixes applied at build time to CaraML's build-owned llama.cpp source copy.
Patches stay in the main repo so the pinned upstream submodule remains immutable.

## Recent Changes

- Patch 0016 requests a lower compute queue priority on Android Mali-G715 devices that report support. Its blank context line retains the required space on Windows and Unix. See the [Pixel measurements](../../docs/benchmarks.md#streaming-batches-and-context-reset).
- Android Vulkan can reuse verified shader binaries. Mali-G715 skips recording prompt graphs with multi-token KV writes and keeps decode replay.
- Patch 0013 keeps Q6_K weights in their original quantization on Android. Other supported KleidiAI formats remain enabled.
- Rebased the Android loader, CPU cache, Vulkan admission and probe patches on llama.cpp b13719. Upstream now handles Xe shader capabilities, small submissions and FP16 zero literals. See the [previous Pixel measurements](../../benchmarks/android/cpp-study/inference.md).

## Layout

The active patch directory mirrors the top-level llama.cpp submodule:

```
libraries/
  patches/
    llama.cpp/                                          → libraries/llama.cpp
      0001-metal-pin-shading-language-version.patch
    stable-diffusion.cpp/                               → historical nested-GGML references
```

CaraML compiles stable-diffusion.cpp with `SD_USE_SYSTEM_GGML=ON`, so its nested GGML patch files are retained only as historical references and are not part of the active build graph.

## How patches apply

The `:nativeEngine:preparePatchedLlamaSource` Gradle task runs automatically before native compilation. It recreates a Gradle-owned source tree, checks each numbered patch, and applies it there. The pinned submodule is never modified.

## Bumping a submodule

```sh
git -C libraries/llama.cpp fetch origin --tags
git -C libraries/llama.cpp checkout --detach b13719
./gradlew :nativeEngine:preparePatchedLlamaSource
```

On a version change, update the corresponding gitlink, pin test, and native calibration identity together. Run `./gradlew verifyProject` and the device comparisons after integrating API changes.

If `preparePatchedLlamaSource` fails after a bump, the upstream change touched the patched region. Rebase the numbered patch against the new source and rerun:

```sh
./gradlew :nativeEngine:preparePatchedLlamaSource
```

## Current patches

### `0001-metal-pin-shading-language-version.patch` (active llama.cpp patch)

**What:** Pins `MTLCompileOptions.languageVersion` to Metal 3.1 / 3.2 in `ggml-metal-device.m`.

**Why:** The bf16 kernels in `ggml-metal.metal` are gated on `__METAL_VERSION__ >= 310`. Some hosts (notably JetBrains Runtime) default `MTLCompileOptions` to a lower language version, so the kernels are stripped from the compiled library — but ggml's C-side `has_bfloat` flag remains true based on the GPU family check. Bf16 ops then dispatch to a non-existent Metal pipeline and segfault inside `ggml_metal_encoder_set_pipeline`.

**Affects:** macOS desktop (Metal), iOS (Metal). Android (Vulkan / CPU) is unaffected.

### `0002-vulkan-norm-require-f32.patch`

**What:** Requires contiguous F32 inputs and F32 outputs for Vulkan norm and timestep-embedding operations.

**Why:** Prevents unsupported tensor layouts or types from being admitted to pipelines that only implement F32, allowing a safe CPU fallback instead of a driver failure.

### `0003-fit-memory-probe-raii.patch`

**What:** Keeps the probe model and context in upstream `common_fit_loaded` until a successful transfer. Upstream `common_fit_log_scope` restores logging on exit.

**Why:** CaraML invokes fit probing as part of bounded preflight, so probe failure must not leak native state or leave process-global logging redirected.

### `0005-fit-account-cpu-repack-memory.patch`

**What:** Classifies fit-probe memory by host-buffer status or CPU device ownership, including CPU repack buffers. Counts model, context and compute memory once; unknown ownership fails the operational probe.

**Why:** CPU repack buffers use a nonstandard tensor layout and therefore do not advertise `is_host`. Ignoring their CPU ownership omitted most model weights from CPU-only admission estimates. Native classifier tests and Pixel 9 preflight cover the correction.

### `0006-vulkan-forward-host-build-tool.patch`

**What:** Passes the parent CMake build-tool path to the host Vulkan shader generator's external project.

**Why:** Android Gradle locates its bundled Ninja through an absolute path. The shader generator inherits the Ninja generator but otherwise searches `PATH` again, failing on hosts without a separate Ninja installation.

### `0007-cpu-repack-constant-interleave.patch`

**What:** Specializes Q4_K/Q6_K eight-row CPU repacking for the existing four/eight-byte interleave sizes. The quantized data layout and arithmetic are unchanged.

**Why:** Native CPU samples attributed most model-load CPU time to repacking, particularly tiny runtime-length copies. Compile-time sizes let the compiler inline those copies. This applies to CPU-repacked tensors; it does not change Vulkan kernels or disable repacking.

The standalone regression compiles the actual pinned and patched functions, compares every output byte across 6,532 deterministic random/edge cases, and checks input/sentinel preservation and invalid-row behavior:

```sh
python3 nativeEngine/src/nativeTest/scripts/cpu_repack_equivalence_test.py --sanitize
```

The unsanitized check also runs as `:nativeEngine:testCpuRepackEquivalence` through
the normal `verifyProject` gate, using host Python/Git/C++ tools without downloads.

Android armv9 compilation and assembly inspection confirm removal of the inner runtime-length copy calls. Device load and token checks are still required to establish the performance gain for a model/backend.

### Android model and KV memory

Patch 0008 drops whole pages after a synchronous weight copy on eligible Android mappings. Patch 0009 allocates fresh zero-filled CPU KV storage with an anonymous mapping and a zeroed heap fallback. It uses the upstream buffer owner, skips allocation probes, and keeps the standard path for other memory types. Explicit clears still zero the cache.

### `0010-vulkan-sparse-embedding.patch`

LFM2 can use the same GGUF bytes for a sparse input lookup and a dense output projection. On Android, when the latter has its own Vulkan device buffer, the loader can discard complete pages of the original input mapping after uploading all weights. The mapping stays valid and later row lookups fault the needed pages back in. The file cache may retain pages.

This extends the whole-page calculation in patch 0008. It checks the device registry and buffer type, a duplicated tensor name, the original file address and file bounds. It skips locked, lazy and verification loads, tensor views, shared pointers and partial edge pages. A failed `madvise` leaves the normal mapping in place. This path does not change the CPU KV storage in patch 0009, the Vulkan buffer size, context settings or admission budgets.

### `0013-android-preserve-q6-k.patch`

[Upstream KleidiAI support](https://github.com/ggml-org/llama.cpp/pull/29219) expands Q6_K tensors to floats a row at a time, then rounds each weight to Q8 and packs a new matrix. Android declines that one combination for matrix multiplication. This preserves the original quantization and allows GGML to use the existing Q6_K repacker or the native layout. The [Pixel 9 check](../../benchmarks/android/cpp-study/upstream.md) used a 65,536 × 1,024 tied embedding. Q4_0 and Q8_0 remain eligible for KleidiAI.

### Android Vulkan replay and shader cache

- `0014-mali-skip-prompt-capture.patch` checks the graph only when GGML would first capture it. ARM device `0xb8a20000` skips capture when a multi-column weight projection and an I64 KV row write have the same token count. New shapes reset the decision. One-token decoding, unrelated batched work and other GPU IDs keep upstream behavior. The patch leaves scheduling, attention and shader math unchanged.
- `0015-android-vulkan-shader-cache.patch` wraps Android's statically linked Shaderc path. CaraML sets `CARAML_VK_SPIRV_CACHE` to the private `caraml-vulkan` child of Android's code cache at application startup. Without that directory the backend compiles normally. The key includes the shared library's ELF build ID, shader recipe, optimization flag, fusion epilogue and slot count. It stores the SPIR-V payload with a digest covering the key and bytes. A missing build ID, unsuitable permissions, malformed entry, interrupted write or lock conflict results in a miss.
- Each recipe checks up to four slots among 256 files capped at 128 KiB each. File locks are nonblocking. Reads and writes use the descriptor verified under the private directory. The cache stores compiled programs only. It contains no token IDs, prompts or model weights. Android may evict files or clear the directory during an update.
- `verifyProject` exercises the actual predicate on synthetic GGML graphs and the actual file cache on macOS and Linux. See the [Pixel study](../../benchmarks/android/cpp-study/vulkan.md) for the separate device checks.

### Android Vulkan queue priority

Patch 0016 checks the Arm vendor, Mali-G715 device ID, `VK_KHR_global_priority` and the priorities advertised by the chosen compute queue family. If LOW is available it requests [that global priority](https://docs.vulkan.org/refpages/latest/refpages/source/VkDeviceQueueGlobalPriorityCreateInfo.html) when creating the queue. A transfer queue in the same family shares the setting. Other devices and separate transfer families keep the upstream default. This affects queue scheduling, with no delay in the token loop or change to GPU layers.

### Superseded Vulkan patches

- Patch 0004 gated two Xe shaders at build time. The [runtime compiler](https://github.com/ggml-org/llama.cpp/pull/33639) now compiles only requested variants and upstream gates the Xe path.
- Patch 0011 batched small Mali-G715 graphs more aggressively. Upstream now disables the FLOP-based split below one billion estimated operations. Keep its node, fence and device-specific limits. The original [Pixel comparison](../../benchmarks/android/cpp-study/inference.md) was run with the previous pin.

### `0012-vulkan-fp16-zero.patch`

The pinned diagonal and triangular shaders now both use `D_TYPE(0.0)`. The original integer literal produced inconsistent FP16 SPIR-V with the macOS Android NDK 28.1 compiler. The old reproduction commands and patch live at CaraML `0c82951f`. Current Vulkan builds use target-side Shaderc.
