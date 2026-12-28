# Project Agent Instructions

Shared guidance for AI coding agents working in this repository.

## Project Overview

**CaraML** — KMP app for on-device AI inference, targeting Android, iOS, Desktop (JVM). Integrates llama.cpp (GGUF chat), ONNX Runtime (supported text bundles), and stable-diffusion.cpp (image generation). Hugging Face Hub provides model discovery and downloads. See `docs/models.md` for supported formats and current limits.

## Build Commands

```bash
# Android
./gradlew :app:androidApp:assembleDebug
# Opt-in Android graph examples and cleanup use the debug-only GraphExamples instrumentation in docs/development.md.
# Android onboarding setup and physical-device verification
./gradlew :app:androidApp:assembleBenchmark
python3 benchmarks/run.py android onboarding --serial SERIAL
# Isolated native comparison. See benchmarks/android/cpp-study/README.md for APK and device setup.
python3 benchmarks/run.py android cpp --help
# For Vulkan startup, separate --candidate-shader-cache empty and populated trials.
# See benchmarks/android/cpp-study/vulkan.md for the two-APK procedure.
python3 benchmarks/run.py android inference --help

# Desktop (JVM) - run directly
./gradlew :app:desktopApp:run

# iOS - open app/iosApp/ in Xcode, or build via Gradle

# Native engine builds (required before first run)
./gradlew :nativeEngine:compileLlamaRunnerDesktop          # Desktop native libs
./gradlew :nativeEngine:mergeLlamaRunnerStaticIosArm64     # iOS native libs
./gradlew :app:composeApp:linkDebugTestIosSimulatorArm64   # Check app + merged archive linkage

# Tests
./gradlew :buildSrc:test                                  # iOS tool discovery
./gradlew :app:composeApp:jvmTest --tests '*core.speech.*' # Dictation and long-reply regressions
./gradlew verifyProject                                   # Preferred local/CI JVM + native gate
./gradlew :nativeEngine:testCpuRepackEquivalence           # Standalone CMake/CTest under nativeEngine/build/cpu-repack
./gradlew :app:desktopApp:nativeRuntimeInstalledImageSmoke # Relocated packaged runtime check
./gradlew :app:composeApp:allTests                             # All platform tests
./gradlew :app:composeApp:jvmTest                              # JVM tests only
```

## Module Structure

- **`website/`** - Standalone Next.js static landing page with GSAP. Build before MkDocs. `tools/docs/landing.py` copies the exported homepage and landing assets into `build/site/`. Guide overrides live in `tools/docs/overrides/`, and `docs/docs.md` is the searchable overview. Keep guide URLs stable and test under the GitHub Pages project prefix.
- **`app/`** - Application group, separate from the reusable SDK
- **`:app:composeApp`** - Shared Compose UI, app logic and platform implementations (Android, iOS arm64/simulator, JVM)
- **`:app:androidApp`** - Android launcher and APK packaging
- **`:app:desktopApp`** - Desktop launcher, hot reload and distribution packaging
- **`app/iosApp`** - Xcode host consuming the shared `ComposeApp` framework
- **`buildSrc`** - Gradle tasks for Android and iOS speech builds, iOS archive extraction and tool discovery. Keep inputs, outputs and platform dependencies declared in Gradle.
- **`:model-discovery`** - Provider-neutral discovery and Hugging Face API; legacy platform downloads live in `:app:composeApp`
- **`:plugin-llama`**, **`:plugin-onnx`**, **`:plugin-diffusion`** - Engine adapters and their platform bridges
- **`:plugin-speech`** - Android sherpa-onnx adapters for Whisper dictation and Kitten read-aloud. The iOS C bridge lives in `:app:composeApp`. Shared speech code limits each inference call and verifies model installations.
- **`:room-graph`** - Reusable Room nodes, edges and optional vectors under `sdk.graph`. The app owns the chat schema, migrations, metadata and graph UI.
- **`:core-api`**, **`:core`**, **`:storage`**, **`:native-runtime`** - SDK contracts, lifecycle, storage and native ownership
- **`:nativeEngine`** - CMake build orchestration for native C/C++ libs; produces static libs for iOS + shared libs for JVM

## Architecture

### Source Sets
The shared Skia implementation in `app/composeApp/src/skiaMain/kotlin` is compiled into JVM and iOS. JVM and iOS use ShaderX for preview blur. Android uses platform blur and RuntimeShader with API guards so older devices can use the Compose fallback. Keep the shader source in commonMain and the renderer entry points platform-specific.

Shared logic in `commonMain`. Platform-specific: `expect`/`actual` with `androidMain`, `iosMain`, `jvmMain`. Java-compatible downloads and engine bridges share `src/javaMain/kotlin`, included explicitly in Android/JVM source sets; keep platform loading and HTTP factories in their target source sets.

### Packages
Use `com.debanshu777.caraml` for all first-party Kotlin packages and mirror declarations in source directories.
App code stays under `core`/`features`; reusable libraries use `sdk.api`, `sdk.core`, `sdk.storage`, `sdk.runtime`, `sdk.discovery`, and `sdk.plugin.{llama,onnx,diffusion}`.
Provider implementations belong under `sdk.discovery.huggingface`; engine bridges use each plugin's `bridge` subpackage.
Update JNI symbols/descriptors, cinterop definitions and consumer keep rules together when moving bridge packages. Preserve persisted IDs and application/bundle IDs.

### Shared screen design

Read [DESIGN.md](DESIGN.md) for UI work. Keep shared materials and illustrations in `core/ui/components`, type and motion tokens in `core/theme` and screen-specific behavior in the owning feature. Use the [screen review checks](docs/development.md#screen-review) for visual changes.

For [reply controls](docs/development.md#composer-and-reply-control-regressions), check repeated turns with distinct message IDs, enlarged text and live updates. Disclosure state belongs to the reply. Keep measurements and presentation separate.

For [navigation, scrolling and search](docs/benchmarks.md#navigation-scrolling-and-search) or the [starter and keyboard check](docs/benchmarks.md#starter-and-keyboard-traces), use `benchmarks/android/chat-interaction.pbtxt` with Android’s built-in Perfetto recorder. Keep system trace files local. The opt-in [Models and Downloads benchmark](benchmarks/android/README.md#models-and-downloads) exercises repeated route changes separately from startup.

### Feature Organization (composeApp)
MVVM under `com.debanshu777.caraml.features.{feature}/`:
- `data/` - Data models, repositories
- `domain/` - Business logic, use cases
- `presentation/` - ViewModels, Composable screens and components

Three features: **chat** (LLM/diffusion inference UI), **modelhub** (browse/search/download HuggingFace models), **settings**.

### Core Infrastructure (composeApp)
- **DI**: Koin (`core/di/AppModule.kt` + platform-specific `AppModule.{platform}.kt`)
- **Navigation**: androidx.navigation3 with sealed `AppScreen` routes (`core/navigation/`). All chats and the knowledge graph use full-page destinations. Topic focus stays within the graph so Back restores the overview. Keep selection, draft and Incognito confirmation shared with the drawer.
- **Database**: Room with `LocalModelEntity` for downloaded model metadata (`core/storage/`). Chat, Images and Videos share a separate `ChatHistoryDatabase` under `features/chat/data/history/`. Preserve user data and stable IDs with non-destructive migrations. Saved media in `chat-media` belongs to its conversation and must survive temporary cache cleanup.
- **Preferences**: DataStore (`core/settings/`)
- **Inference**: `InferenceRepository` interface with `LlamaInferenceRepository`, `OnnxInferenceRepository`, and `DiffusionInferenceRepository` implementations (`core/data/inference/`)

### Native Integration
- **iOS**: cinterop `.def` files linking to merged static libraries; linker flags for Metal/Accelerate frameworks
- **Android**: JNI bindings loaded via `System.loadLibrary()`
- **JVM**: shared native-runtime resolver loads JNI libraries from an explicit override or packaged Compose resources, falling back to `System.loadLibrary()` only when neither directory is configured
- **Git submodules**: `libraries/llama.cpp`, `libraries/stable-diffusion.cpp`. Update the gitlinks, native pin test and calibration identity together. Vulkan builds use the pinned Shaderc sources or a local tree via `-PcaramlShadercSourceDir`.

### Key Data Flows
- **Inference**: `ChatViewModel` -> `GenerateResponseUseCase` -> `InferenceRepository` -> `LlamaRunner` (native) -> token `Flow<String>`
- **Image and video**: `ChatViewModel` -> `GenerateMediaUseCase` -> `DiffusionInferenceRepository` -> `GeneratedMediaStore`. Keep the active-message check inside the store publication callback.
- **Downloads**: `ModelViewModel` -> `DownloadCoordinator` -> durable Room tasks and platform scheduling -> `DownloadManager` transfer -> verified manifest publication and transactional installed catalog

## Key Technical Details

- **Build JDK**: 21+. Read dependency versions from `gradle/libs.versions.toml`; avoid copying version tables into this guide.
- **Android SDK and bytecode targets**: read the relevant module's `build.gradle.kts`; platform setup is documented in `docs/getting-started.md`.
- **Ktor** for HTTP (OkHttp on Android, Darwin on iOS, CIO on JVM)
- `NativeRunnerConfig` adapts inference parameters (threads, GPU layers, context size, KV cache quantization) based on `DeviceCapabilities`
- Platform entry points: `MainActivity.kt` (Android), `main.kt` (JVM), `MainViewController.kt` (iOS)
- Native builds require CMake, full JDK with JNI headers (desktop), macOS for iOS targets
- Gradle JVM args: `-Xmx6144M`, Kotlin daemon: `-Xmx2048M` (configured in `gradle.properties`)

## Documentation and README Update Policy

**Every change set that modifies code, tests, build configuration, dependencies, or developer tooling must include documentation and README updates.** Do this as part of the same task and commit/PR, without waiting for a separate user request. A code change is not complete until its documentation is reconciled with the final implementation.

Before handing off a change:

1. Review the final diff and identify its user-facing and developer-facing effects, including changed behavior, defaults, APIs, setup commands, platform support, and limitations.
2. Update the root `README.md`: revise affected explanations/examples and add or replace a concise `## Recent Changes` entry describing the completed change.
3. Update the relevant `docs/` pages using the map below. For internal refactors or test-only changes, document the developer impact and verification in `docs/development.md`; do not invent user-visible features or performance claims.
4. Update each affected module's README, including its `## Recent Changes` section. Discover these from the changed paths rather than relying on a fixed list. This includes app, SDK, engine, discovery, storage, native-runtime, native-build, and benchmark READMEs when their areas change. Leave unrelated module READMEs alone.
5. Keep commands, paths, links, examples, support matrices, and limitations consistent across those files. Replace obsolete guidance; keep Recent Changes concise instead of accumulating a session log. Link to version catalogs and benchmark evidence rather than duplicating values or claiming unmeasured improvements.
6. Update `AGENTS.md` when the change alters project structure, conventions, build/test commands, or agent workflow. `CLAUDE.md` imports this file; keep shared rules here.

| Change | Documentation to update |
| --- | --- |
| Features, platforms, or product behavior | `docs/index.md`, relevant guide, root/app README |
| Setup, dependencies, configuration, or build commands | `docs/getting-started.md`, `docs/troubleshooting.md`, affected module README |
| Models, formats, engines, or inference limits | `docs/models.md`, engine/module README |
| SDK APIs, module boundaries, or data flows | `docs/architecture.md`, affected SDK/module README |
| Tests, refactors, CI, or contributor/agent workflow | `docs/development.md`, `CONTRIBUTING.md` when contributor steps change, affected README |
| Performance or benchmark tooling | `docs/benchmarks.md`, relevant benchmark README, measured evidence when available |
| UI flows, demo, screenshots, or artwork | `docs/demo.md`, affected guides/media and capture notes; use actual app captures for app behavior |
| Documentation tooling or publishing | `docs/maintaining-docs.md` |

For website layout, motion and deployment, see [website/README.md](website/README.md). For current README and website screenshots, follow [Refresh the app tour](docs/maintaining-docs.md#refresh-the-app-tour). Use the shared dark-mode Compose captures with sample data. For short app recordings, follow [Refresh the homepage previews](docs/maintaining-docs.md#refresh-the-homepage-previews). Regenerate the starting and ending stills with the same `--phone` command as the recording. Keep dated device evidence in the [capture archive](docs/capture-archive.md).

With Node 22.13+ and the Python environment from [Local preview](docs/maintaining-docs.md#local-preview), validate the combined site from the repository root. Install Chromium and WebKit as described there for website tests.

```bash
npm ci --prefix website
npm run build --prefix website
npm run typecheck --prefix website
python -m mkdocs build --strict
python tools/docs/check_site.py
npm test --prefix website
git diff --check
```

Review the rendered pages when layout or media changes. In the final response or PR description, identify the documentation updated and the checks actually run; report any checks that could not run. Do not substitute a promise to update docs later for the required edits, or mark a code change as needing no documentation update.
