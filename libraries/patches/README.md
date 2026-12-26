# Native library patches

Local fixes applied at build time to CaraML's build-owned llama.cpp source copy.
Patches stay in the main repo so the pinned upstream submodule remains immutable.

## Recent Changes

- [Patch 0010](#0010-vulkan-sparse-embeddingpatch) releases whole pages of the Android LFM2 input mapping after the tied output has been uploaded to Vulkan. The [Pixel study](../../benchmarks/android/cpp-study/inference.md) covers the Mali submission change in patch 0011. [Patch 0012](#0012-vulkan-fp16-zeropatch) makes FP16 shader zeros reproducible with the tested NDK.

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
git submodule update --remote libraries/llama.cpp
./gradlew :nativeEngine:preparePatchedLlamaSource
```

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

**What:** Makes llama.cpp memory-fit probes restore the global logger and release transient model/context handles through RAII on every return and exception path.

**Why:** CaraML invokes fit probing as part of bounded preflight, so probe failure must not leak native state or leave process-global logging redirected.

### `0004-vulkan-gate-xe-flash-attention-shaders.patch`

**What:** Builds and references the Intel Xe cooperative-matrix flash-attention decode shaders only when the selected `glslc` supports `GL_KHR_cooperative_matrix`.

**Why:** Android NDK shader toolchains can legitimately omit that extension. The pinned upstream generator detected the missing capability but still compiled the two extension-only shaders, which prevented Vulkan Android packaging instead of retaining the scalar flash-attention path.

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

### `0010-vulkan-sparse-embedding.patch`

LFM2 can use the same GGUF bytes for a sparse input lookup and a dense output projection. On Android, when the latter has its own Vulkan device buffer, the loader can discard complete pages of the original input mapping after uploading all weights. The mapping stays valid and later row lookups fault the needed pages back in. The file cache may retain pages.

This extends the whole-page calculation in patch 0008. It checks the device registry and buffer type, a duplicated tensor name, the original file address and file bounds. It skips locked, lazy and verification loads, tensor views, shared pointers and partial edge pages. A failed `madvise` leaves the normal mapping in place. This path does not change the CPU KV storage in patch 0009, the Vulkan buffer size, context settings or admission budgets.

### `0011-mali-small-graph-submission.patch`

On Android with the Pixel 9's Mali-G715 GPU ID, when the previous graph required at most one billion estimated floating-point operations, ggml uses one eighth of the previous graph's work as its initial Vulkan submission threshold. Upstream starts at one fortieth. The larger threshold reduces queue submissions on small graphs. Completion, node and fence limits remain in force. Larger estimates and other GPU IDs retain the upstream scheduling policy. This is a ggml backend change and can affect other small graphs on the same GPU. The [measurements](../../benchmarks/android/cpp-study/inference.md) cover chat inference.

### `0012-vulkan-fp16-zero.patch`

In the diagonal and triangular Vulkan shaders, write `D_TYPE(0.0)` for a masked element. The Android NDK 28.1.13356709 macOS compiler produced four different SPIR-V binaries in 24 compilations of each FP16 shader using `D_TYPE(0)`. A differing float constant fed the conversion to half precision. With a floating-point literal, each shader produced one binary across 24 compilations. Both matched the shader data in the baseline and selected Pixel APKs.

To repeat after a normal native build, set `GLSLC` to the Android NDK shader compiler and run this from the repository root. Each shader should have one digest. Use the pinned source directory in place of the patched directory to check the upstream behavior.

```bash
shader_dir=nativeEngine/build/patched-native-sources/llama.cpp/ggml/src/ggml-vulkan/vulkan-shaders
for shader in diag tri; do
  for iteration in {1..24}; do
    "$GLSLC" -fshader-stage=compute --target-env=vulkan1.2 -O \
      -DA_TYPE=float16_t -DD_TYPE=float16_t -I"$shader_dir" \
      "$shader_dir/$shader.comp" -o "build/$shader.spv" || exit 1
    shasum -a 256 "build/$shader.spv"
  done | sort | uniq -c
done
```
