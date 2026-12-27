# nativeEngine

Central native build orchestration module for CaraML. One CMake graph per platform builds **GGML** (from `libraries/llama.cpp`), **llama.cpp**, and **stable-diffusion.cpp**, producing shared or static libraries consumed by `:plugin-llama` and `:plugin-diffusion`.

---

## What This Module Does

1. **Prepares a patched copy** of llama.cpp without mutating the pinned submodule (`preparePatchedLlamaSource`)
2. **Invokes CMake** per platform with the right toolchain and flags
3. **Merges static libs** for iOS (single `libllama_runner_merged.a` per arch)
4. **Exports layout constants** (`CaramlNativeLayout`) so `:app:composeApp` and `:plugin-llama` know where to find the built libraries

This module has **no Kotlin source code**. All functionality is in `build.gradle.kts` and CMake files.

---

## Output Layout

```
nativeEngine/build/
├── llama-runner-ios/
│   ├── iosArm64/Release/           libllama_runner_merged.a
│   └── iosSimulatorArm64/Release/  libllama_runner_merged.a
└── llama-runner-desktop/
    ├── <platform>/                   Default combined profile shared libraries
    └── <platform>/profiles/
        └── <engines>-<backend>/      Opt-in non-default profile shared libraries

# Android: output via AGP externalNativeBuild → :app:androidApp APK
nativeEngine/build/intermediates/merged_native_libs/
    llama_runner.so
    diffusion_runner.so
```

If you change these paths, update `:app:composeApp` iOS linker flags and `:app:desktopApp` native resource/launcher configuration accordingly.

The default combined desktop profile keeps its historical output directory. Opt-in engine/backend
profiles use their own directory so a later compose/package step cannot pick up a runner left by a
previous profile. CMake also records the selected system, ABI/architecture, engine set and backend
in its cache and fails if a build directory is reconfigured with a different profile; use a separate
directory or explicitly remove that build directory's CMake cache to switch it. Target inventory and
standalone configuration prove graph selection, but package exclusion has not yet been verified in
an external selected-engine consumer.

---

## CMake Structure

```
src/
├── commonCpp/
│   └── GgmlUnified.cmake           # Master script: builds GGML once, shared by both runners
├── androidMain/cpp/
│   └── CMakeLists.txt              # Android: ARM64 + Vulkan, creates .so files
├── iosMain/cpp/
│   └── CMakeLists.txt              # iOS: Metal, creates .a files
└── jvmMain/cpp/
    └── CMakeLists.txt              # Desktop: macOS (Metal), Linux/Windows (CPU), creates .dylib/.so/.dll
```

### GgmlUnified.cmake

Builds GGML **once** from `libraries/llama.cpp`, then both `llama.cpp` and `stable-diffusion.cpp` reuse it:

```cmake
if (NOT TARGET ggml)
    add_subdirectory(${LLAMA_CPP_DIR} ...)
endif()
# Both runners link: ggml ggml-cpu [ggml-metal|ggml-vulkan]
```

This prevents duplicate symbol errors from linking two independent GGML builds.

### Android CMakeLists.txt

- Detects `ANDROID_ABI` (arm64-v8a, x86_64)
- Configures `GGML_SYSTEM_ARCH`, KleidiAI, OpenMP
- Uses an explicit CPU or Vulkan backend profile. The arm64 Vulkan build needs host Vulkan and SPIR-V headers.
- JNI headers from `JAVA_HOME`
- Output: `llama_runner.so`, `diffusion_runner.so`
- Llama builds default to Vulkan on arm64. Use `-PcaramlAndroidBackend=cpu` for an explicit CPU build; diffusion-only builds default to CPU.
- The Vulkan profile packages arm64 GPU support alongside an x86_64 CPU fallback. Shaderc compiles the requested variants on the target. The Android launcher supplies a private shader cache. First use still incurs compilation. Later processes can reuse optimized SPIR-V for the same native build and recipe. GPU pipeline creation still runs.
- The first Vulkan build downloads [four SHA-256-pinned source archives](https://github.com/ggml-org/llama.cpp/blob/525dba5653262812d0a607e9ef1d81a9c74a2fee/ggml/src/ggml-vulkan/cmake/shaderc/sources.json). To reuse a local Shaderc v2026.4 source tree with matching glslang, SPIRV-Tools and SPIRV-Headers under `third_party`, pass `-PcaramlShadercSourceDir=/absolute/path/to/shaderc`. The former host compiler override is obsolete.

### iOS CMakeLists.txt

- Enables `SD_METAL` for Metal GPU
- Disables Vulkan
- Includes `LlamaRunnerCommon.cmake` + `DiffusionRunnerCommon.cmake` from respective modules
- Output: `libllama_runner.a`, `libdiffusion_runner.a` (merged by Gradle)

### Desktop CMakeLists.txt

- Detects `APPLE` for Metal config
- JNI headers from `JAVA_HOME`
- Output: `libllama_runner.dylib` (macOS), `libllama_runner.so` (Linux), `llama_runner.dll` (Windows), same for diffusion

MSVC desktop builds define `_DISABLE_CONSTEXPR_MUTEX_CONSTRUCTOR` for the runners
and their native dependencies before creating any targets. A host JVM can preload
an older `msvcp140.dll`; Microsoft's compatibility mode initializes `std::mutex`
through that runtime instead of using the newer header-only constructor layout.
See the [upstream mutex compatibility issue](https://github.com/microsoft/STL/issues/4730).
Validate this boundary with
`./gradlew :app:desktopApp:nativeRuntimeInstalledImageSmoke` on Windows; a successful
macOS or Linux run does not verify the MSVC compatibility path.

---

## Gradle Tasks

| Task | Description |
|------|-------------|
| `preparePatchedLlamaSource` | Recreate a build-owned llama.cpp source tree and apply numbered patches |
| `testCpuRepackEquivalence` | Compare 6,532 Q4_K/Q6_K repack cases with the pinned implementation; included in `verifyProject` |
| `compileLlamaRunnerDesktop` | Build desktop shared libs via CMake |
| `stageDesktopRuntime` | Install the selected profile’s JNI libraries and shared backends for desktop packaging |
| `testLlamaRunnerNativeDesktop` | Run llama hardening, history, streaming and memory checks plus the POSIX cache allocator fixture on macOS and Linux via `verifyProject` |
| `verifyNativePreflightFixtures` | Strictly acquire/generate digest-addressed native fixtures under fixed HTTPS hosts and decoded-size caps |
| `mergeLlamaRunnerStaticIosArm64` | Merge iOS arm64 `.a` files via `libtool -static` |
| `mergeLlamaRunnerStaticIosSimulatorArm64` | Merge iOS simulator arm64 `.a` files |

Android native build is triggered automatically by AGP `externalNativeBuild` during `:app:androidApp:assemble*`.

The standalone `testCpuRepackEquivalence` task needs Python 3, Git, CMake with CTest and a GCC/Clang-compatible C++ compiler. Gradle honors `CXX_PATH` or an absolute `CXX`, `PYTHON3_PATH` and `GIT_PATH`. The checked-in generator honors `CMAKE_PATH` and `CTEST_PATH`. Its patch copy, generated translation unit and test executable live in `nativeEngine/build/cpu-repack/release` or `sanitize`. Both configurations keep assertions enabled and require the complete comparison count. The test never edits the pinned source or downloads models.
For sanitizer coverage, run
`python3 nativeEngine/src/nativeTest/scripts/cpu_repack_equivalence_test.py --sanitize`.

---

## Patch System

Active llama.cpp patches live under `libraries/patches/llama.cpp/` as numbered `.patch` files:

```
libraries/patches/
└── llama.cpp/
    ├── 0001-metal-pin-shading-language-version.patch
    ├── 0002-vulkan-norm-require-f32.patch
    ├── 0003-fit-memory-probe-raii.patch
    ├── 0005-fit-account-cpu-repack-memory.patch
    ├── 0006-vulkan-forward-host-build-tool.patch
    ├── 0007-cpu-repack-constant-interleave.patch
    ├── 0008-android-release-copied-weight-pages.patch
    ├── 0009-android-demand-zero-cpu-kv.patch
    ├── 0010-vulkan-sparse-embedding.patch
    ├── 0013-android-preserve-q6-k.patch
    ├── 0014-mali-skip-prompt-capture.patch
    └── 0015-android-vulkan-shader-cache.patch
```

`preparePatchedLlamaSource` recreates `nativeEngine/build/patched-native-sources/llama.cpp` from the pinned upstream tree, then applies each patch with `git apply`. Submodule worktrees stay immutable. The [patch guide](../libraries/patches/README.md#bumping-a-submodule) covers pin checks and verification after an update.

---

## Adding a New GGML-Based Runner

1. Add upstream sources as a git submodule under `libraries/`
2. Extend `GgmlUnified.cmake` to `add_subdirectory()` the new project after GGML is built
3. Add `add_library(new_runner …)` in each platform `CMakeLists.txt`
4. On iOS, append new static libs to the `libtool -static` merge task
5. Create a new KMP module (e.g. `:newRunner`) with Kotlin + JNI/cinterop glue referencing source files in this module via absolute paths

## Non-GGML Native Code

Create a **separate** Gradle module + CMake project. Do not add here unless it must link against GGML objects.

---

## Recent Changes

- The CPU repack harness requires assertions and exactly 6,532 comparisons. CTest checks the exit status, including fatal sanitizer failures. Normal and sanitizer builds use separate directories under `build/cpu-repack`.
- [Patch 0016](../libraries/patches/README.md#android-vulkan-queue-priority) lets display work take precedence over Vulkan inference on the measured Android Mali-G715 when the compute queue supports LOW priority. Source preparation accepts the same patch with LF or CRLF checkouts. The [Pixel study](../docs/benchmarks.md#automatic-reply-continuation) reports streaming and reset timing.
- [Patches 0014 and 0015](../libraries/patches/README.md#android-vulkan-replay-and-shader-cache) keep Mali-G715 decode replay while skipping prompt capture and allow Android to reuse compiled SPIR-V. Desktop tests cover the graph predicate and POSIX cache.
- Android keeps Q6_K tensors in a lossless layout instead of expanding and rounding them to Q8 on load. See the [engine comparison](../benchmarks/android/cpp-study/upstream.md).
- Updated llama.cpp to `b13719` and stable-diffusion.cpp to `master-1307-0a45f1e`. Both use the same GGML implementation. Retained the [Android memory patches](../libraries/patches/README.md#android-model-and-kv-memory) and switched to upstream small-graph scheduling and target-side Shaderc.

- Android releases whole mapped file pages after synchronous tensor copies and uses demand-zero CPU KV storage. The standard desktop native gate tests both on macOS and Linux. See the [Pixel protocol](../benchmarks/android/cpp-study/README.md) and [native tests](../docs/development.md#verify-the-application).

- Chat and image builds use Android compile SDK 37. Speech is built separately by [plugin-speech](../plugin-speech/README.md) and the iOS app bridge.

- MSVC desktop native targets use Microsoft's mutex-constructor compatibility mode, including engine dependencies, to support host JVMs that preload an older C++ runtime. The relocated native-runtime smoke remains the Windows behavioral check.

- Exposes the selected desktop profile’s `artifact_fs` library through the `desktopArtifactFs` Gradle configuration. App JVM tests resolve that producer output directly, including CPU/engine-specific profiles, instead of loading a possibly stale default build.

- `stageDesktopRuntime` installs the selected desktop profile’s JNI libraries and shared backends with relative runtime search paths. Desktop packaging consumes that runtime; relocated smoke tests exercise artifact storage and selected inference engines. `verifyProject` now includes all four llama native regressions.

- Added native sampling-progress and GPU VAE placement regressions. Android diffusion uses the packaged shared Vulkan registry; the standalone SD_VULKAN build flag does not determine runtime placement. See the [image benchmark suite](../benchmarks/diffusion/README.md).

- Android llama links native ATrace spans for model load, context, prompt prefill and first-token waits; the disabled tracing path adds no synchronization. Native captures preserve matching unstripped libraries for symbol attribution.
- Build-owned patch `0007` specializes Q4_K/Q6_K CPU repack copies; all 6,532 equivalence cases pass, including standalone sanitizers. A fixed-plan pilot with three runs per build reduces full-app CPU median load from 3,337 to 2,536 ms (24.0%); settings and build inputs match, but order/caches remain uncontrolled. Earlier exploratory runs and exclusions remain in the [native results and limits](../benchmarks/android/README.md#native-follow-up--october-24-2026).

- Apple validation links the merged native archive into simulator tests and a physical iPhone harness. The llama bridge recognizes `MTL` as Metal and releases model/context allocations before backend shutdown; all five iPhone Metal cases pass.

- Android arm64 app builds package a shared Vulkan backend for llama and diffusion image graphs. CPU remains available, including x86_64 and diffusion-only build profiles.

- Fixed Android Vulkan host shader generation to reuse the configured Ninja executable; universal Vulkan APKs now retain an x86_64 CPU fallback instead of failing configuration. See the root README for current Pixel 9 benchmarks.

- Corrected the Android backend flag and linked the current verification summary after retiring old report references.

- Aligned the native Android namespace and both POSIX/Windows artifact filesystem JNI entry points with the common `com.debanshu777.caraml` package root.

- App consumers now use nested Gradle paths under `:app`; iOS framework linking stays in `composeApp`, and desktop native staging/packaging belongs to `desktopApp`.

- Artifact filesystem JNI callers and recovery tests now live in `composeApp`; native entry-point names remain unchanged after removing the legacy Hugging Face Gradle project.

- CMake reads bridge sources from the engine plugins. Android packages artifact filesystem and dynamically loaded GGML CPU backends; Unicode regression checks execute in Release builds.

- Native CMake configuration now resolves host tools only when native tasks run, selects llama/diffusion targets explicitly, and accepts reproducible CPU, Vulkan, or Metal profiles instead of inferring accelerators from installed host tools. Diffusion-only desktop builds use the pinned GGML tree without adding llama inference targets.
- Opt-in desktop engine/backend profiles now have isolated output directories; CMake rejects profile changes that would reuse a cache containing stale runner outputs. Selected package contents remain an external-consumer gate.

- Native hardening tests cover bounded private logging, exact dense-penalty parity and upstream fallback. See the current [verification summary](../README.md#verification-status) for CTest/platform checks and runtime validation limits.

- Native chat regressions cover pinned Qwen3, MiniCPM5 and GPT-OSS reasoning/content parsing, forced delimiter emission, zero budgets, per-turn reset, and context/output-limit classification.

<!-- Updated at end of each Claude Code session -->

- Build-owned fit accounting includes CPU-repacked weights; native regression gates cover parameter validation, memory pool attribution, prompt reconciliation, and finalization
- Native runner regression coverage now accepts upstream full-offload fitting, rejects invalid negative layer counts and empty context, and checks resolved full/partial/CPU-only layer counts
- Android CI installs pinned CMake 3.31.1 before native configuration; Windows artifact opens retain metadata-read access, and publication uses `NtSetInformationFile` with the pinned target-directory handle for root-contained atomic rename
- Desktop static dependencies now build as position-independent code for Linux shared-library linking, the Android-root fixture uses the host temporary directory, and Windows directory creation uses best-effort metadata flushing when supported while preserving pinned no-reparse checks
- Secure artifact storage now supports root-pinned append-only reopening for resumable transfers, with native regression coverage for concatenation and symlink/root replacement rejection
- Android `artifact_fs` now opens the trusted app-owned models root directly instead of traversing `/`; a host regression covers search-only ancestors and final-root symlink rejection
- Added a strict versioned native-fixture manifest, fixed-host HTTPS acquisition with redirect/size/digest enforcement, generated corrupt fixtures, and isolated opt-in runner parity CI; normal JVM verification performs no fixture download
- Desktop native hardening now verifies bounded typed calibration inputs, token-owned lock-free cancellation, and timed operation admission; iOS builds export the same calibrated backend bridge
- `verifyProject` now builds and executes all six stable-diffusion native regressions through CTest, including checked production backend options, source-bound bundle subdivisions, external TAESD placement, and component-selected Vulkan safety
- Stable-diffusion native builds now expose bounded metadata-only preflight and use the same pinned backend-fit resolver for preflight and actual context creation
- Desktop native tests cover bundled-role placement, pinned max-VRAM assignment, effective streaming constraints, and failure-atomic context publication
- Desktop native verification now covers stream-scoped unload exclusion, cross-thread token calls, lock-free cancellation, exact quantization labels, and transient-handle cleanup
- Desktop builds now find CMake through validated explicit/PATH executables and place and assert `artifact_fs` at one configuration-independent path before packaging and installed-image smoke tests
- The bounded `artifact_fs` JNI target supplies strict UTF-8 POSIX `openat` and Windows no-reparse operations, creates fixed roots durably from a pinned platform parent, and is packaged into Desktop application images and Android APKs
- Native bridge verification now covers Android arm64/x86_64 and iOS simulator builds; app-owned JNI/iOS exports contain C++ exceptions before they cross language boundaries
- Stable-diffusion native config now carries stable CPU/Metal/Vulkan/CUDA integers across desktop JNI and iOS FFI; production resolution sets each component’s backend through the checked context options
- Fix: ggml-vulkan `supports_op` for `GROUP_NORM`/`NORM` now requires F32 type, preventing `GGML_ABORT` crash when SD2 models load with F16 weights on Vulkan
- `GgmlUnified.cmake` now builds both llama.cpp and stable-diffusion.cpp from single GGML
- GPU acceleration enabled: Vulkan (Android), Metal (iOS/macOS)
- Numbered llama.cpp patches are applied only to a shared build-owned source copy used by Desktop, Android, and iOS builds
- `GGML_MAX_NAME` compatibility fix patch for stable-diffusion.cpp
