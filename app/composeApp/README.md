# composeApp

Shared Compose Multiplatform app code targeting **Android**, **iOS (arm64 + simulator)**, and **Desktop (JVM)**. Contains UI, ViewModels, repositories, DI and platform implementations. The sibling platform hosts own launchers and final packaging; see [app structure and commands](../README.md).

---

## Platforms

The shared Android target and the Android launcher use the same major and minor compile SDK from the [version catalog](../../gradle/libs.versions.toml). See [setup](../../docs/getting-started.md) for both required SDK platforms. Keep `androidResources.enable` on so shared Compose assets, including the bundled fonts, reach the APK.

On Android and iOS, setup starts at 209.2 MiB for chat. The [onboarding repository](../../docs/architecture.md#onboarding-setup-and-speech) persists the chosen capabilities, schedules their missing files and enables chat as soon as LFM2.5 verifies. Desktop continues to use Models.

| Target | Entry Point |
|--------|-------------|
| Android | `../androidApp/src/main/…/MainActivity.kt` + `CaraMLApplication.kt`; shared actuals in `src/androidMain` |
| iOS | `src/iosMain/…/MainViewController.kt`, used from the sibling `../iosApp/` Xcode project |
| JVM Desktop | `../desktopApp/src/main/…/main.kt`; shared actuals in `src/jvmMain` |

---

## Package Structure

```
com.debanshu777.caraml/
├── App.kt                        # Root Composable (NavHost entrypoint)
├── core/
│   ├── benchmark/                # BenchmarkTestSuite, BenchmarkUtils
│   ├── data/
│   │   ├── Inference/            # InferenceRepository interface + impls
│   │   │   ├── InferenceRepository.kt
│   │   │   ├── LlamaInferenceRepository.kt
│   │   │   └── DiffusionInferenceRepository.kt
│   │   ├── settings/             # SettingsRepository, DefaultSettingsRepository
│   │   └── theme/                # ThemeRepository, DefaultThemeRepository
│   ├── di/                       # Koin: AppModule.kt, KoinInit.kt
│   ├── domain/                   # ModelReadinessReconciler
│   ├── drawer/                   # Animated navigation drawer components
│   ├── navigation/               # AppScreen (sealed routes), AppNavigation
│   ├── platform/                 # expect interfaces: DeviceCapabilities, PlatformLog, PlatformPaths
│   ├── settings/                 # DataStore interface, AppSettings
│   ├── storage/
│   │   ├── localmodel/           # LocalModelEntity, LocalModelDao, LocalModelRepository, GgufHeaderReader
│   │   ├── component/            # DownloadedComponentEntity, ComponentRepository (multi-file diffusion)
│   │   └── AppDatabase.kt        # Room database definition
│   ├── theme/                    # CaraMLTheme, ThemeViewModel, tokens (Typography, Shapes, Spacing, Motion)
│   └── ui/graphics/              # DecodeImageBitmap (expect/actual)
└── features/
    ├── chat/                     # LLM + diffusion inference UI
    ├── modelhub/                 # HuggingFace model browse/download UI
    └── settings/                 # App settings UI
```

---

## Features

### chat

[Chat controls](../../docs/demo.md#composer-and-reply-controls) · [Saved and temporary chats](../../docs/demo.md#saved-and-temporary-chats) · [Knowledge graph](../../docs/demo.md#knowledge-graph)

LLM and diffusion inference chat interface. `ChatInputBar` keeps one editor and measures its toolbar beside the empty field or below a focused draft. Model selection uses a named icon when compact, recording or using enlarged text. The expanded toolbar shows the model name when space permits. Send, dictation, recording Stop/Discard and transcription Cancel use 48dp icon targets with tooltips and keyboard focus rings. Replies support Copy and optional speaker/Pause/Resume/Stop controls. Live and completed replies use the same count and speed strip. A separate context ring reveals used and total tokens beside Stop while the next draft stays editable. Errors and live waiting/generation phases remain explicit.

The first turn uses a short on-device heading. Later turns use the start of the prompt as a title. Source Serif 4 supplies assistant prose and headings, with bundled regular, italic, bold and bold italic faces. DM Sans keeps prompts, labels and tables compact. Code uses platform monospace. `ChatMarkdownContent` appends unseen content to the incremental renderer and resets it on replacement. `ChatMarkdownComponents` wraps table cells and preserves indentation, Copy and horizontal scrolling for code.

`AmbientCanvas` in `core/ui/components` draws stationary grain and three drifting pools of the active theme’s primary, secondary and tertiary colors. The editor samples only this artwork through Haze. The 32-second loop pauses in place during editing, drawer previews and text generation, including the wait for the first token. Image and video generation keep their usual motion. Other screens settle after 900 ms. Reduced motion skips both. Android 13 and newer use a native `RuntimeShader` on hardware canvases. Android 12 and newer support preview blur. Earlier releases retain the preview and progress indicator with no blur. JVM and iOS compile the same source through Skia from `src/skiaMain/kotlin`, shared by those targets because ShaderX 0.2.0 calls an older Skiko background API. Unsupported renderers use radial gradients and a tiled grain brush. The editor and reply bounds are independent of frame-by-frame motion. Setup, transfers, install bundles and generation use the same `ProgressTicks` scale for known progress. The animation is read during drawing and accessibility updates. Reduced motion shows the reported value immediately.

`ChatMarkdownContent` appends incoming text directly to the same renderer through completion. Unchanged text in ordinary Markdown list items reuses its spans and drawing. A live turn stays at the bottom until the reader scrolls up. The reply footer also holds the context maintenance status. Restored history lands at the start of the latest reply when it fills the viewport.

`BrandHorizon` draws the mode-specific welcome, onboarding illustration and search loading state. `ReplyWave` reads animation state during drawing. `DevelopingImage` displays the latest projection or an illustrated placeholder until the saved PNG decodes. Desktop and iOS use ShaderX for preview blur. It is resolved from Maven Central through the [catalog](../../gradle/libs.versions.toml). No sibling checkout is needed. Reduced motion disables looping and zoom. Disabling Soft effects bypasses the preview filter.

Filters use spacing between individual choices, with a quiet rail/footer boundary. Model and artifact rows keep lighter separators between entries and omit the trailing separator. The model picker and technical metric group omit redundant internal rules. Run the `ComposerReflowUiTest` component and `ChatWindowUiTest` full-screen screenshot matrices described in [development](../../docs/development.md#composer-and-reply-control-regressions).

**Key files:**
- `ChatViewModel.kt` — inference orchestration, model lifecycle, state management
- `ChatUiState.kt` — UI state sealed class
- `GenerateResponseUseCase.kt` — text generation and incremental reply measurements
- `GenerateMediaUseCase.kt` — shared image and video settings, inference and transactional storage
- `LocalModelGenerationClassifier.kt` — classifies model type from metadata
- `ReasoningModelClassifier.kt` — detects thinking/reasoning model variants
- `ManageContextUseCase.kt` — context restoration, between-turn summaries and bounded mid-reply excerpts
- `ConversationHistory.kt` — saved turns, recall and branch ownership
- `ConversationLibraryScreen.kt` — search, metadata editing and links to the graph
- `KnowledgeGraphScreen.kt`, `TopicOverview.kt` and `TopicBranch.kt` — topic navigation, chat selection and accessible list view
- `ChatScreen.kt` — route, editor placement and conversation state. Preview fixtures live in `ChatScreenPreviews.kt`.
- `ChatWelcome.kt`, `StarterIdeas.kt` and `IdeaStamp.kt` — mode-specific prompts, local suggestions and Canvas illustrations
- `ChatModelLoadActions.kt` — model recovery controls
- `MessageBubble.kt` — markdown-rendered message display
- `ChatMarkdownContent.kt` — incremental live/completed reply rendering and corrected-output reset
- `ChatMarkdownComponents.kt` — wrapping tables and accessible code blocks
- `core/theme/ReadingMarkdownTypography.kt` — app typography mapped to Markdown roles
- `GenerationStatsBar.kt` — live and final token counts with measured speed
- `ChatContextIndicator.kt` — a 48dp context button and a retained text layer in the space reserved by `ConversationComposerControls`

**Inference flow:**
```
ChatViewModel.sendMessage()
  → Text → GenerateResponseUseCase → RoutingInferenceRepository → llama.cpp or ONNX
  → Image or video → GenerateMediaUseCase → DiffusionInferenceRepository → GeneratedMediaStore
```

**Reasoning / thinking blocks:**
Responses from reasoning models are parsed into `<thinking>…</thinking>` + answer segments and rendered separately in the bubble.

---

### modelhub

HuggingFace Hub integration for model discovery and download.

**Key files:**
- `ModelViewModel.kt` — catalog, recommendations, local variant counts, model details and transfer controls
- `DownloadedModelsViewModel.kt` — installed model list and removal
- `SearchScreen.kt` — search, filters, recently viewed models, and downloaded-variant counts
- `DownloadsScreen.kt` — transfer queue and searchable local models
- `DetailsScreen.kt` — frosted navigation with a scroll-aware model title, a persistent overview, Variants/Model card/Technical details tabs, grouped metadata, a revision-pinned README reader, and GGUF files / complete ONNX bundle variants
- `InstallBundleCard.kt` — smart install for diffusion model component bundles
- `GgufFileListItem.kt` — per-file download with live progress
- `ModelHubBrowseMode.kt` — LLM vs diffusion browse mode

**Download flow:**
```
ModelViewModel.downloadModel()
  → DownloadManager.download() (platform-specific Ktor)
    → Flow<DownloadProgressDTO> → UI progress
      → LocalModelRepository.insert()
        → Room DB
```

Multi-component diffusion models use `ComponentRepository` to track individual file downloads (VAE, CLIP, UNet, etc.) linked to a parent model entry.

Recent visits persist at most 20 compact display snapshots and show the newest four. The versioned history format retains stable mode identities and migrates the previous full-detail format without overwriting a concurrent visit. History JSON processing runs on `Dispatchers.Default`; unrelated preference updates do not reparse it. Readable history remains available if its optional rewrite fails. An explicit visit repairs unreadable history while retaining its first original value under a recovery preference. History recording belongs to the ViewModel scope and does not delay file discovery.

Download controls use exact persisted batch lookup independently of the bounded queue display. A cancelled batch with unfinished checkpoint cleanup remains visible and offers **Retry cancellation**; it cannot resume or retry its transfer until cleanup completes.

---

### settings

App preferences: theme mode (light/dark/system), color palette style, other inference defaults.

**Key files:**
- `SettingsViewModel.kt` — reads/writes via `SettingsRepository` + `ThemeRepository`
- `AppearanceSection.kt` — theme picker UI

---

## Core Infrastructure

### Dependency Injection (Koin)

- `AppModule.kt` — common module: repositories, use cases, ViewModels
- `AppModule.android.kt / ios.kt / jvm.kt` — platform-specific bindings (DataStore, DB driver, DeviceCapabilities)
- `KoinInit.kt` — `startKoin` wrapper called from each platform entry point

### Navigation (Navigation3)

The sealed `AppScreen` interface defines routes. `AppNavigation.kt` builds the `NavDisplay`. `AppDrawerShell` uses a drawer below 600dp, a rail from 600–839dp and a persistent sidebar from 840dp. **All chats** and **Knowledge graph** are full pages. Back leaves the selected branch before returning to the search results.

### Database (Room)

`ChatHistoryDatabase` stores conversations, messages and [Room graph](../../room-graph/README.md) records separately from installed models. Completed media files live under `chat-media`. Incognito bypasses history and recall. See [storage, migrations and retrieval limits](../../docs/architecture.md#local-conversation-history).

`AppDatabase` holds:
- `LocalModelDao` / `LocalModelEntity` — downloaded model records (path, size, type, GGUF metadata)
- `DownloadedComponentDao` / `DownloadedComponentEntity` — individual diffusion component files
- `ModelComponentLinkEntity` — many-to-many link between model + components

`GgufHeaderReader` parses GGUF file headers to extract metadata (quantization, layer count, context length) without loading the model.

### Theming

Full Material You implementation via materialKolor:
- `CaraMLTheme` — wraps `MaterialTheme` with dynamic color derived from seed color
- `ThemeViewModel` — persists theme prefs via `ThemeRepository` (DataStore)
- `ThemeMode` — LIGHT / DARK / SYSTEM
- `ThemePaletteStyle` — seed color style variants
- Design tokens: `AppTypography`, `AppShapes`, `AppSpacing`, `AppMotionScheme`

### Platform Abstractions (expect/actual)

| Interface | Purpose |
|-----------|---------|
| `DeviceCapabilities` | CPU count, RAM, GPU type → `NativeRunnerConfig` |
| `PlatformLog` | Logging to platform console |
| `PlatformPaths` | App data directory for model file storage |
| `DataStore` | DataStore instance creation |
| `DecodeImageBitmap` | Decode PNG/JPEG bytes to `ImageBitmap` |
| `TokenTimer` | High-precision token timing |

---

## Tests

Run `./gradlew :app:composeApp:jvmTest :room-graph:jvmTest` from the repository root. Use `./gradlew verifyProject` for the broader JVM and native checks.

- [Chat checks](../../docs/development.md#composer-and-reply-control-regressions) cover context recovery, per-reply totals, Markdown and editing during generation.
- [Graph checks](../../docs/development.md#knowledge-graph-checks) cover storage, recall, branch focus, scrolling and back navigation.
- [Screen review](../../docs/development.md#screen-review) covers theme, text scaling and downloads. [Capture instructions](../../docs/maintaining-docs.md#refresh-the-app-tour) map the dark-mode fixtures to public screenshots.

## Device-Aware Recommendation Rollout

The Models suggestion is advisory. A temporary priority changes language browsing only. It keeps the saved risk tolerance and leaves detail checks, downloads, load admission and the rollout mode intact. Refreshing Device recomputes the assessed and provisional variants from cached descriptors. Settings can clear recent visits and their recovery copy, or reset stored performance observations. Neither action deletes models or the separate text history database.

The release build remains in `LEGACY` mode. V2 assessment is available for shadow verification, but it is not yet the sole displayed category source because the required measured Android/iOS/Desktop device matrix and pinned benchmark-runner result have not been recorded. Do not remove the legacy calculator or rollout bridge until those gates are reviewed.

Profiles change plan selection without changing objective compatibility evidence. Risk tolerance reserves 25% (`CONSERVATIVE`), 15% (`BALANCED`, the default), or 5% (`EXPERIMENTAL`) of reliable memory. Optimization priority favors speed/efficiency, a balanced mix, or quality/context. Categories mean: `RECOMMENDED` has comfortable supported headroom; `USABLE` is expected to fit with less margin or a compromise; `RISKY` needs explicit acknowledgement; `NOT_SUITABLE` has no acceptable resource plan; `INCOMPATIBLE` is a hard engine/format mismatch; and `NEEDS_INFORMATION` means bounded trustworthy evidence is missing.

All repository IDs, revisions, relative paths, component counts, byte sizes, model shapes, workload dimensions, evidence, and native records are bounded before use. Unknown, inconsistent, duplicate, overflowing, or stale metadata fails closed instead of being guessed. Selection carries the exact assessed descriptor, recommendation, run plan, and verified local bytes into just-in-time native preflight; it never reconstructs identity from a database filename.

Calibration is local-only and numeric. It is stored in the disposable sibling `recommendation_cache.db`, never uploads prompts, paths, repository IDs, or user content, and cannot delete or migrate `caraml.db`. A schema mismatch or corrupt recommendation cache may reset that cache and rebuild conservative estimates; model/download records remain intact. Profile-only reranking stays cached and performs no metadata, filesystem, calibration, or native work on the Compose main thread.

Verification commands:

```bash
./gradlew :app:composeApp:jvmTest --tests '*Recommendation*' --tests '*ModelFitFixture*'
./gradlew :app:composeApp:jvmTest --tests '*RecommendationPerformanceTest*'
CARAML_NATIVE_PARITY=true ./gradlew :plugin-llama:jvmTest :plugin-diffusion:jvmTest
```

The performance budgets are enforced only when both `CARAML_ENFORCE_RECOMMENDATION_PERF=true` and the documented bounded `CARAML_BENCHMARK_RUNNER_ID` are supplied on the pinned runner. Ordinary JVM runs report timing but are not release evidence.

---

## Model Hub avatars

Search cards load author avatars through Coil Compose with SVG decoding and Ktor networking. Android uses OkHttp, iOS Darwin and desktop CIO; dependency versions live in `gradle/libs.versions.toml`. Avatars share the model monogram’s square frame, rounded corners and theme-derived task colors. `ModelMonogramFrame`, `ModelMonogram` and `ModelAuthorAvatar` accept `size: Dp = 36.dp`; pass, for example, `size = 48.dp` to choose the frame dimensions. Artwork fills the frame; initial typography and the 12 dp corner radius retain their existing sizes. The monogram remains visible while loading or after failure. Recommendation metadata acquisition runs independently of image loading.

## Recent Changes

- The opt-in [graph recording test](../../docs/maintaining-docs.md#refresh-the-homepage-previews) follows four topics into their first chat preview. It records frames only when an evidence directory is set.

- The download fixture waits for the client to stop at 4,096 and 6,144 bytes. It still checks the range, validator, checksum and final publication.
- Chat tracks pending microphone requests and draft ownership across conversation changes. A stopped reply saves its source only if it has visible text. Restoring context checks for room before accepting a nonempty exchange.
- Media plans that reduce output size require confirmation. Browse priority changes tolerate a failed device refresh, and bundle controls follow the durable cleanup flag.
- On iOS, speech requests microphone access through `AVAudioApplication` and releases the audio session after use. Each target consumes the matching runtime and headers from `:plugin-onnx`. See [build recovery](../../docs/troubleshooting.md#speech-runtime-preparation-fails).
- The [app tour](../../docs/demo.md) shows the Incognito switch and prompt edit controls in dark mode. A shorter heading leaves room for the switch at 200% text size on compact screens.
- Restored transcripts keep the latest reply visible while earlier Markdown rows grow. The 200% text regression checks the initial layout and a four-line draft. The low-memory test waits for the cancelled worker to release its model.
- One generation job owns context recovery, retains the reply ID and saves one answer across up to two automatic restarts. Between turns, the model can summarize the context.
- The [graph](../../docs/demo.md#knowledge-graph) groups saved conversations by topic. Selecting a branch shows full titles and links to follow-ups. Incognito stays outside the saved library.
