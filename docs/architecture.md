---
description: Explore CaraML’s Kotlin Multiplatform modules, inference engines, native bridges, resource ownership, and experimental SDK limits.
---

# Architecture and SDK boundaries

Model search and Downloads use a shared `ModelRow` renderer. Downloads shows the repository owner for Hub models and the catalog name for the pinned chat model. Pure mappers convert network and storage records into `ModelRowUiState`; the renderer consumes presentation values and callbacks without depending on those data sources. Recommendation metadata enrichment remains in the existing domain flow.

## Module structure

```text
CaraML/
├── core-api/            # Experimental neutral SDK contracts
├── core/                # SDK lifecycle and resource admission
├── storage/             # Optional SDK storage implementations
├── room-graph/          # Optional Room graph and vector lookup
├── model-discovery/     # Provider-neutral discovery + built-in Hugging Face
├── plugin-llama/        # llama SDK + Kotlin/JNI/cinterop bridge
├── plugin-onnx/         # Android/JVM/iOS ONNX causal text runtime
├── plugin-diffusion/    # Diffusion SDK + Kotlin/JNI/cinterop bridge
├── native-runtime/      # Native ownership guard + JVM library resolver
├── app/                # CaraML app consumers, separate from the SDK
│   ├── composeApp/     # Shared UI, app logic and platform implementations
│   ├── androidApp/     # Android launcher and APK packaging
│   ├── desktopApp/     # Desktop launcher, hot reload and packaging
│   └── iosApp/         # Xcode host consuming the ComposeApp framework
├── nativeEngine/        # CMake build orchestration for all native libs
└── libraries/
    ├── llama.cpp/       # Git submodule: ggerganov/llama.cpp
    ├── stable-diffusion.cpp/ # Git submodule: leejet/stable-diffusion.cpp
    └── patches/         # Applied patches to vendored libraries
```

Each engine plugin owns its bridge as ordinary source packages; there are no separate
`runner` or `diffusionRunner` Gradle projects. The native CMake producer stays shared
so both engines use one GGML implementation. API contracts, core orchestration,
optional storage/discovery, and the process-wide native gate retain separate boundaries.
The former `huggingFaceManager` project is also removed: Hub APIs live in discovery,
while the existing native storage, background download and curated install integrations
live in the app. The application projects are grouped under `app/`; `composeApp`
holds shared app code and the platform hosts own their launchers and packaging.
Other providers implement `ModelProvider`
and optionally `ArtifactSource`; they do not need a separate Gradle project.

See each module's own README for details.

### Onboarding setup and speech

The version 3 onboarding catalog pins LFM2.5 350M QAD, Whisper and Kitten. Setup defaults to chat. The two speech capabilities are opt-ins. The repository writes the selected capability IDs and installation request together before scheduling missing batches. A legacy request without version 3 choices cannot start an LFM2.5 download. Storage checks cover the selected missing files, transfer scratch space, voice extraction when requested and a safety margin. Standard Android and iOS app builds package the speech runtime, and a fresh installation opens setup when the runtimes are supported. Setup combines persisted installation intent, durable download tasks, and local artifact evidence. The onboarding GGUF owns a separate catalog identity and goes through the regular llama.cpp load path. The speech resolver returns capability-specific files to the audio service.

`OnboardingInstallRepository` owns one shared setup snapshot for startup, navigation, and the setup screen. It publishes durable batch progress before checking already-completed files; those rows remain `VERIFYING` until the full SHA-256 readiness check finishes. Readiness work is single-flight per capability and completed batch identity, so byte updates from another download only refresh progress. Opening setup checks secure file presence and sizes to catch removed or truncated files without hashing every installed bundle again. This cache only avoids duplicate UI/reconciliation checks: model resolution and inference continue to call full validation, and repair/replacement invalidates the cached result.

The Android speech plugin builds sherpa-onnx JNI against the same ONNX Runtime as the text plugin. iOS uses the sherpa C API with the Apple runtime prepared by `:plugin-onnx`. The app resolves verified files and owns native sessions, permissions, capture and playback. Shared code balances Whisper clips of up to 29 seconds and splits normalized replies to fit Kitten’s token budget. Cancellation discards pending results. Desktop speech is unavailable. [Speech checks](development.md#offline-speech-verification)

iOS secure artifact publication opens the exact Foundation-resolved Documents directory once, then traverses `models`, repository, and model directories using descriptor-relative `openat` calls with `O_NOFOLLOW`. This avoids opening sandbox ancestors individually while retaining symlink rejection at every app-controlled storage boundary. Other absolute roots keep strict component-by-component validation. This covers the import step after URLSession has completed and captured a download; it does not change transfer provenance or digest checks.

The onboarding chat catalog stores an absolute local path. If iOS replaces the app data container, that path can retain the prior container UUID even though the pinned onboarding files and manifest remain in the new Documents root. `OnboardingChatCatalogPathRebinder` handles the current `caraml/starter-chat-lfm25-350m` and legacy `caraml/starter-chat` owners. It validates the complete pinned manifest and payload digests, checks the expected file through the secure current-root storage provider, and compare-and-sets the catalog path. It does not rewrite model IDs or evidence. Other models and any mismatching manifest or payload remain fail-closed.

## Package Conventions

First-party Kotlin packages use `com.debanshu777.caraml` as their common root.
Source directories mirror package declarations in every source set.

| Owner | Package below the common root |
|-------|-------------------------------|
| Shared app and launchers | `core.*`, `features.*` and app entry points |
| App transfer / diffusion installation | `core.download.transfer`, `core.download.diffusion` |
| Generated Compose resources | `generated.resources` |
| SDK contracts / lifecycle | `sdk.api`, `sdk.core` |
| SDK storage / native ownership | `sdk.storage`, `sdk.runtime` |
| Discovery / Hugging Face implementation | `sdk.discovery`, `sdk.discovery.huggingface` |
| Engine adapters / native bridges | `sdk.plugin.llama`, `sdk.plugin.diffusion`, each with a `bridge` subpackage; `sdk.plugin.onnx` owns ONNX text inference |

Android library namespaces follow their owning module's package. The native
producer uses `com.debanshu777.caraml.nativeengine`; the shared UI library uses
`com.debanshu777.caraml.shared` to keep its generated Android classes distinct
from the launcher. Application IDs, bundle IDs, engine IDs and persisted formats
are stable identifiers and do not change when source packages move. Rebuild
native binaries with their Kotlin bridges when JNI packages change.

---

## SDK Boundaries and Ownership

The SDK is an experimental Kotlin Multiplatform implementation. Extension contracts
are marked `ExperimentalCaraMLApi`; source and binary compatibility are not yet
stable. CaraML still uses its app-owned inference repositories and durable download
pipeline, so reorganizing modules has not completed its migration to the SDK facades.

| Module | Production project dependencies | Responsibility |
|--------|---------------------------------|----------------|
| `core-api` | None | Neutral engine, artifact, storage, resource and provider contracts |
| `core` | `core-api` | `InferenceClient`, assessment, admission and session lifecycle |
| `storage` | `core-api` | Optional in-memory and Okio artifact stores |
| `model-discovery` | `core-api` | Provider-neutral browsing/transfers and Hugging Face implementation |
| `native-runtime` | None | Shared ownership gate and JVM library resolution for the two native adapters |
| `plugin-llama`, `plugin-diffusion` | `core-api`, `native-runtime` | Engine adapters and their own JNI/cinterop bridges |

`plugin-onnx` owns the supported ONNX causal text runtime and its Android/JVM/iOS integration. See the [ONNX module](https://github.com/Debanshu777/CaraML/blob/main/plugin-onnx/README.md) for bundle and execution-provider constraints.

The portable API, core and runtime have no Compose, Koin, Room, DataStore or HTTP
dependency. SDK modules must not depend on `app/`. Hosts supply configuration,
artifact access and resource readings, and retain ownership of UI, preferences,
application schemas, migrations, OS scheduling, permissions and notifications.
Custom engines, providers and stores implement the neutral contracts; discovery
and default storage are optional for local-file inference. `nativeEngine` builds
the selected native code, with GGML shared by both engines. The image bridge owns the checked options, context and result. It reads borrowed image tensors before releasing the owning result. The app keys calibration by both source revisions, keeping older measurements separate after an upgrade.

### Android GGUF memory ownership

The [Android GGUF runner](benchmarks.md#android-c-runner-comparison) manages two independent lifetimes. The read-only model mapping can outlive copies made for CPU packing or Vulkan upload. After a synchronous copy, the loader may discard complete interior file pages. For LFM2 with a separate Vulkan output buffer, it also waits until all uploads finish, checks the tied input address against the original GGUF and releases complete mapped pages. Sparse row lookups can fault those pages back in. Shared edge pages remain resident under the usual OS policy. Locked, lazy and verification loads skip these hints. See the [Pixel measurements](benchmarks.md#pixel-9-inference-speed-and-vulkan-memory). The CPU attention cache uses a separate zero-initialized allocation, owned by its canonical GGML buffer. If mapping fails, the allocator clears aligned heap storage. Context reuse still depends on the matching token prefix. The runner keeps prompt tokens in place and starts decoding at the first uncached index. It preserves the end-of-generation template suffix and commits the final assistant text once. No tensor pointers cross the Kotlin interface.

### Android Vulkan resource lifetimes

Vulkan replay retains command buffers and descriptor sets for recurring graph shapes. On Mali-G715, a multi-column weight projection with a matching multi-token KV write skips capture. The single-token decode graph remains eligible. A shape change triggers a fresh decision. Other device IDs keep upstream scheduling and capture behavior.

Separately, the Android launcher sets the private shader directory before either engine starts. GGML validates the native build, shader inputs and cached bytes before using SPIR-V from an earlier process. A miss uses normal compilation. Entries can outlive a session, while driver pipelines and replay resources belong to the live backend. The [Pixel study](benchmarks.md#vulkan-graph-replay-and-shader-reuse) measures both lifetimes.

## Current SDK Limits

- **Storage and downloads:** the file store coordinates one instance, with no
  cross-process locking or orphan-stage recovery. Independently supplied task and
  artifact stores do not provide an atomic publication transaction. Durable task
  persistence, restart reconciliation and scheduling migration remain unfinished.
- **Inference and resources:** context repair, resumable turns, recovery outcome
  persistence and an iOS resource-source factory remain unfinished. The diffusion
  adapter supports one local model file and a single PNG result; bundle/video
  support and measured media budgets are not established for the SDK adapter.
- **Native integration:** the Kotlin runtime gate covers one linked runtime, not
  direct runner callers or separate classloaders. Independent engine packaging,
  coexistence with other native SDKs, optimized R8/AAB consumers and complete
  installed-device behavior/performance still require release validation.
- **Consumer migration and release:** CaraML upgrade/data-preservation checks,
  extension conformance, API evolution and the supported target matrix remain
  release work. Publication and standalone artifact consumers are deferred.

Module-specific contracts and limits live in the [core API](https://github.com/Debanshu777/CaraML/blob/main/core-api/README.md),
[core](https://github.com/Debanshu777/CaraML/blob/main/core/README.md), [storage](https://github.com/Debanshu777/CaraML/blob/main/storage/README.md),
[discovery](https://github.com/Debanshu777/CaraML/blob/main/model-discovery/README.md), [native runtime](https://github.com/Debanshu777/CaraML/blob/main/native-runtime/README.md),
[llama](https://github.com/Debanshu777/CaraML/blob/main/plugin-llama/README.md) and [diffusion](https://github.com/Debanshu777/CaraML/blob/main/plugin-diffusion/README.md) READMEs
and API KDocs. The following data flows describe the current CaraML application.

### Data Flow — LLM Inference

```
ChatViewModel
  → GenerateResponseUseCase
    → RoutingInferenceRepository
      ├── LlamaInferenceRepository → LlamaRunner (expect/actual)
      │   ├── Android/JVM: JNI → llama_runner.so
      │   └── iOS: cinterop → libllama_runner_merged.a → llama.cpp
      └── OnnxInferenceRepository → plugin-onnx → ONNX Runtime
```

`GenerateResponseUseCase` times every token and accumulates reasoning and answer deltas on `Dispatchers.IO`. The first text change and subsequent changes at least 50 ms apart cross the dispatcher boundary with their matching immutable metrics. The caller runs `onToken` and flushes any remaining text after successful collection. Cancellation and failure skip that flush. Native decode time and token totals include token events that produce no visible text.

### Data Flow — Image Generation

```
ChatViewModel
  → GenerateMediaUseCase
    → DiffusionInferenceRepository
      → DiffusionRunner (expect/actual)
        ├── Android/JVM: JNI → diffusion_runner.so
        └── iOS: cinterop → libllama_runner_merged.a
            → stable-diffusion.cpp (C++)
```

A model load can try one alternative proposed by the admission checks for the same installation. The optimizer excludes risky runners-up because only the winning plan carries a risk rating. The alternate request passes through admission again without inherited approval or another backend alternative. A reduction in resolution or frame count requires acknowledgement of that exact plan. Both loads share a cancellation boundary. Only the winning attempt can publish a success notice, and dismissal is scoped to its generation.

Settings shows **Voice & dictation** when the host provides the setup action. It does not observe download progress or depend on a particular starter chat model.

Text sessions start with `ActiveConversation.temporary = false`. The Incognito switch creates a fresh conversation ID. `ConversationHistory` skips writes for temporary sessions and propagates the temporary flag when branching. Each mode keeps its active session while another is visible. Switching privacy starts a separate conversation.

`ChatViewModel` owns turn admission, model selection and cancellation. It passes the selected model ID with each turn. `GenerateMediaUseCase` looks up defaults for that ID in the setup registry, splits the prompt at the first pipe and fills missing step counts from the diffusion policy. Both image and video paths publish through the same session’s `GeneratedMediaStore`. The ViewModel checks the message ID inside the store callback so the store can discard files from a superseded turn.

`ChatScreen` collects the stream with the lifecycle and passes a deferred read to `ChatScreenContent`. The page observes compaction. Only the reserved final assistant row reads the stream in the list, checking its message ID before accepting an update. The renderer observes the incremental Markdown parser directly. Live and completed replies use the same token and speed strip, with disclosure state keyed by message ID. One composer definition serves both the inline and docked positions.

During text generation the toolbar reserves space beside Stop for the entire turn. Only `LiveContext` reads the stream in the composer. The ring starts with the prepared runner’s context count before prompt processing. The output counter waits for a positive token count. The ring reports current usage to accessibility even while its visual label is hidden. The hidden label retains its previous layout and takes the latest value when revealed. A graphics layer separates both from the editor glass. Small changes apply directly. Only increases of at least one percentage point between reports animate for 180 ms, and reduced motion skips that fill. The ring is the only touch target for context usage.

`ChatActionSlot` keeps the picker, microphone and applicable reply controls composed during writing. While covered, their row skips child measurement and placement and clears descendant semantics. Completion exposes the actions with the finished reply text. The composer and reply each keep their own slot.

Only the reserved assistant row observes the current turn’s text. Text prefill prepares the empty Markdown document and resolves the regular reading font. The document collects cumulative snapshots directly and appends the new suffix, so parsing can start before the row recomposes to update its token count. Open Markdown lists can be reparsed on every append. Each ordinary list paragraph keeps only its own text and styled spans as inputs to a drawing layer. Links and images continue through the standard paragraph renderer. The saved reply reconciles with the same document. If the stream clears before the saved row arrives, the empty placeholder retains the last rendered text and count. A terminal message always wins. Writing and the completed actions share one footer. A live text turn uses a reversed view of the messages and a bottom-anchored lazy list. Short transcripts still start at the top. The list follows wraps in the same layout pass. Only readers who scrolled up within a growing reply need a position adjustment. Context cleanup uses the writing slot while the partial reply stays in the same Markdown document. Recovery actions appear only when a reply actually pauses. A saved transcript opens at the start of the latest reply when that reply fills the viewport.

`ManageContextUseCase` marks a reset pending before switching to `Dispatchers.IO`. Transcript construction, summary collection and restoring the native context run together there. The caller clears the flag only on success. A cancelled or failed reset still requires a retry before sending.

Before a turn, the runner checks its 85% threshold. The latest exchange keeps up to 768 characters of the request and the last 1,280 of the answer. If either is clipped, the between-turn summary includes the latest exchange too. Empty or failed summaries fall back to bounded visible text. A rejected or still crowded reset or nonempty restore retries with a shorter excerpt when available. Both GGUF and ONNX can signal that a follow-up exceeded the window before decoding. If no preparation already ran, Chat can compact the existing transcript and retry once. Recall keeps its separate plain-prompt fallback.

During a reply, `GenerateResponseUseCase` handles a context stop with visible text. The view model supplies the current request and partial answer to `ManageContextUseCase`. It uses excerpts of up to four older messages and the latest exchange, avoiding a separate summary decode. An internal continuation instruction reaches the runner only. The same job, row and Stop action cover up to two restarts. Each segment has a fresh parser and timing sample. A parser resync replaces only that segment. Live speed reflects the current segment, while final speed uses the sum of decode intervals and excludes compaction. History receives one terminal reply. A failed reset, a rejected request or a continuation with no new text leaves manual recovery available. The model may still repeat individual phrases. Unverified numeric lookups do not feed the next window.

`FrostedPageScaffold` draws one `AmbientCanvas` behind each page. Chat passes its artwork’s Haze source to the scaffold and editor. The frosted bars sample that artwork without recording the transcript on each text update. Pages without a supplied source still sample scrolling content. Other pages keep the strongest color near the lower edge. The shared `BrandHorizon` illustration accepts a state for welcome, loading or success. `readingMarkdownTypography` supplies both model cards and chat, while each feature retains its own Markdown handlers. Android 13 and newer use a hardware `RuntimeShader`. JVM and iOS use Skia to draw the same stationary grain and three translucent pools of color. Older Android devices and software canvases use tiled grain and gradient brushes. Each pool uses a 256 × 256 pixel layer. Chat moves the layers on a 32-second loop without rebuilding a shader on each frame. Editing, drawer previews and text generation pause the loop at its current phase. Chat uses the existing mode and `Ready.isGenerating` flag so the pause includes waiting and requires no token observation. The other pages animate the field into place over 900 ms and then stop requesting frames for it. The primary color settles near the editor after the first send. Reduced motion holds the artwork still. Turning off Soft glass skips the canvas and blur. The editor moves between its measured positions without creating a second interactive field during the transition.

Pages own keyboard insets. The app shell, visual audit and benchmark hosts leave the full viewport available to them. On the welcome screen, only the list resizes for the keyboard. This keeps the canvas and header stationary. A coroutine observes the list’s measured height and brings the editor into view. In a conversation, the page resizes so the docked editor stays above the keyboard. Both layouts reserve a single-line toolbar for an open keyboard with less than 240 dp of vertical space remaining.

Android 12 and newer use Compose blur on the preview. Older Android releases show the projection unfiltered. Desktop and iOS use ShaderX for this filter. For image turns, the app opts in to denoised projections from the native progress callback. Every 250 ms the repository reads the latest available frame and reported step. It joins the poller before clearing progress. The view model accepts a preview only for the active media message ID. Preview bytes live in streaming state and never enter the transcript, gallery or output sink. The normal generated-media store remains responsible for committing the final image. Video retains its own step reporting.

The Models and Downloads lists and Settings form apply keyboard padding inside their scrollable region. The search header stays in place. The two lists use standard Compose prefetch. The toolbar and summary share a lazy item, and a single status label needs a separate touch target only when it opens recommendation details. Settings measures section positions within one scrolling column and jumps to them without recreating its fields.

`ResponsiveContentPane` reuses the width measured by the app shell. Standalone previews and tests measure their own constraints. Fixed headers use Haze’s performance mode for the blur layer and draw text and controls at full resolution. The drawer reads progress in graphics layers and ignores keyboard height for its preview while closed.

### Data Flow — Model Download

```
ModelViewModel
  → DownloadManager (expect/actual, Ktor HTTP)
    → HuggingFace API
      → Flow<DownloadProgressDTO>
        → LocalModelRepository
          → Room database
```

### Source Set Organization

All shared logic in `commonMain`. Platform-specific code uses `expect`/`actual`:

```
src/
├── commonMain/   # Shared interfaces, business logic, Compose UI
├── androidMain/  # Android platform impls
├── iosMain/      # iOS cinterop impls
└── jvmMain/      # Desktop JVM impls
```

### Feature Organization (MVVM)

```
features/{feature}/
├── data/         # Models, repositories
├── domain/       # Business logic, use cases
└── presentation/ # ViewModels, Composables, components
```

Three features: **chat**, **modelhub**, **settings**.

## Model discovery pages

The suggestion uses the current visible language results and the existing recommendation sort key. A browsing priority temporarily replaces only the optimization preference. The saved risk tolerance and admission checks still apply. A fresh snapshot rebuilds both assessed and provisional fit from cached variants. Calibration changes re-evaluate cached descriptors. Neither path starts another discovery query. Settings clears model visits and their recovery value in one DataStore edit. A visit captures the current in-memory version before loading metadata. A successful clear invalidates older visits, even those queued behind another write. Performance reset uses the existing calibration transaction.

The app’s language-model browse and committed search share `getModelPage`. Its Hugging Face adapter requests `/models-json` with `withCount=true` and zero-based `p`; format filters map to `library`. A bounded projection validates page metadata and repository identities, normalizes mixed boolean/string gating and optional parameter counts, and retains author display metadata. The continuation remains query-bound even though the remote service uses integer pages.

The paging source deduplicates repositories, retries failed pages, and keeps the existing 256-repository session bound. Server totals, loaded repositories and assessed repositories are separate quantities. Refresh starts at page zero because catalog rankings can change between requests. The recommendation service retains its independent detail/tree/config acquisition, immutable revisions, concurrency bound and assessment budget. Missing search-row tags or GGUF/safetensors objects do not trigger blanket detail fetches.

## State and ownership

### Local conversation history

`ConversationHistory` serializes writes, reads and deletes in the chat ViewModel scope. A separate Room database (`chat_history.db`, schema 4) opens on first use. It has no destructive migration fallback. Android uses the no-backup directory, iOS uses a backup-excluded Application Support folder, and desktop uses local app data. The database contains plain text and media references without separate application-level encryption. The 1 → 2 migration adds a thread mode with a default of `Text` and a nullable message file count. It does not recreate tables or rewrite titles, tags, pins, branch IDs or messages.

Only terminal turns write the unsaved suffix, including visible partial replies and delivery status. Closing the app during generation or before a write finishes can lose that turn. Speech recordings, thinking, runtime metrics and system instructions stay outside this store. For a completed image or video, `GeneratedMediaStore` retains the image or numbered frames under the thread and message IDs in private app storage. Room stores a count rather than file bytes or absolute paths. Temporary session cleanup leaves saved media alone. Deleting a media chat also removes its saved files. A temporary conversation bypasses writes. Opening another conversation replaces the transcript and resets native context before the next prompt.

On all three platforms, `chat-media` lives alongside app data, separate from the temporary generation cache. The sidebar and the **All chats** page observe thread metadata. History and the knowledge graph are separate Navigation 3 destinations. When the graph covers history, the shared conversation state retains filtered results so the saved list position can be restored. Selecting a row opens its generation mode and loads that transcript. The sidebar limits the number of rendered rows and search can reach the rest. SQLite scans for literal substrings, with case folding for ASCII. Each chat has an opaque ID, a prompt-derived or user-edited title, comma-separated tags and optional parent and fork message IDs. Each branch copies the earlier visible turns with independent IDs on its first saved turn. Deleting a parent keeps those copies. The graph uses the same stable IDs. Chat titles remain prompt-derived or manually edited in regular use. Saved text conversations can supply a short relevant fact to another chat.

### Optional Room graph

The standalone `:room-graph` module provides typed nodes and directed edges, one-hop neighbourhood reads and optional versioned vectors. The host owns Room, migrations, models and database lifetime. CaraML's additive 2 → 3 migration creates graph and vector tables alongside chat history and adds a summary and indexing flags. Existing nonempty tags remain manual. An empty legacy tag field cannot distinguish an intentional clear from an untagged chat.

On the first history or connections read, existing rows are indexed in resumable batches of 12. A completed save derives an excerpt and keyword tags from up to eight recent visible message excerpts. User-edited summaries and tags take precedence, including explicitly cleared values. Updating a chat writes metadata, tag and branch links and its vector in a transaction. Deletion removes the chat node, its edges, its vector and unused tags while leaving independent branches intact.

Search remains literal across titles, summaries, tags and messages. Focused graph views request related chats. Tag and branch queries return up to 16 direct neighbours. An exact cosine scan over 384-dimensional word-hash vectors from titles, summaries and tags suggests up to five additional positive matches. A positive vector score alone can reflect a hash collision or a common word. A second pass requires at least two meaningful overlapping words. The scan pages 64 rows at a time and total work grows with the library. Data has the same privacy boundary as saved history.

The 3 → 4 migration adds a nullable source chat ID to messages. A regular text question can retrieve a single relevant fact. The history owner gives this lookup one second, excludes the current chat and limits candidates to 12 positive word-vector matches. Only text sources with enough matching terms and the relevant named subjects qualify. The matcher considers user-authored excerpts, manual titles and manual summaries. A bounded quote is treated as untrusted data. Incognito and media generation bypass retrieval.

The model receives up to 480 characters of context if the window has room. The database keeps the original question, the visible answer and the source ID. When the model cannot accept the extra context, generation can fall back to the ordinary question. The next turn restores visible history to keep the hidden quote out of the resident context. Removing a source clears its links without rewriting other answers.

Direct English number lookups with a numeric source wait for the complete response before display. A missing number or a numeric token absent from the quote triggers a labeled excerpt in place of the model’s response. Calculation prompts and ordinary answers stream normally. This narrow check cannot detect every false claim, including a wrong association between numbers already in the source.

The [overview](demo.md#knowledge-graph) groups up to 96 pinned and recent rows by a representative tag. A bounded edge query projects one extra layer for follow-ups. More complex relationships remain available in **Connections**. The overview draws a fan of paths to individually focusable topic controls, switching to a single column at narrow widths or large font sizes. The graph page retains the measured overview, zoom, pan and scroll state while a topic is open. Branches of up to eight chats use a scrollable column. Longer branches compose rows on demand. Both draw connections at each title's measured height. Choosing a title previews metadata. Only **Open chat** loads the transcript.

The All chats list removes duplicate opening prompts from the preview and hides automatic tags. The editor, search and graph use the unmodified stored metadata. The drawer tracks draft ownership by mode and conversation ID. Draft text stays in its editor. The shared recent history query stays subscribed for three seconds after the last observer leaves, covering the transition between the drawer and history. It then releases the replayed rows.

Model details computes transfer progress, variant controls and batch errors through `projectDetailDownloads`. This function receives current data and performs no I/O. The ViewModel owns the subscription and publishes the result.

Chat, Images and Videos keep separate in-memory transcripts, drafts and model choices. The app host starts the idle timer when it stops. The timer waits 60 seconds unless a resource check reports low memory. It waits for loading and generation to finish before releasing a ready runner. Returning cancels a pending timer or admits the selected model again. After a fresh text load, the next turn restores up to two recent answered exchanges. A failed restore retries once if the latest exchange can be shortened. If that fails, generation stays blocked for the turn. Model reuse keeps its live context.

`App` reads the first setup snapshot to choose the initial route. Chat, Settings and
Setup observe later changes while active. Startup reads inventory readiness directly
from `ChatViewModel`. A separate IO job checks installed files with the shared
`DownloadManager`, so checking readiness does not depend on visiting Downloads.

The navigation host creates the catalog, settings and installed-model ViewModels
on first use. Search and Details share the catalog so returning to a model can reuse
the remote response. Settings writes and confirmed removals can finish after the
page closes. Chat owns selection and records model usage once.

Model Hub applies the model type, sort, parameter range and format together.
Local ordering reuses the current query. Changing remote filters starts a new
query. Details reads download failures from one source. The install card
derives readiness from the validated bundle, variant and required components.

Each recommendation query owns its profile and calibration listeners. Details
stops observing transfers when the page stops and checks local files on return.
The queue, installed list and variant counts each share a subscription across
viewers. Five seconds after the last viewer leaves, each releases its subscription
and cached rows. The download coordinator still owns the persisted transfers.

| Workflow | States and transitions | Owner |
| --- | --- | --- |
| Navigation | Drawer mode selects Chat, Images or Videos. Model Hub pushes a Details entry and Back returns to the Hub. Opening an installed model selects its matching workspace. | Navigation back stack and `GenerationModeController` |
| Chat selection and load | Inventory initialization → selection → loading → ready, error, missing components or admission prompt. Removing the selected model triggers a fallback when another compatible model is installed. Load attempts bind to the current model and mode. | `ChatViewModel`, `LoadSessionCoordinator` |
| Chat generation | Ready → preparing or compacting context → streaming tokens or rendering media → completed, stopped or failed. A generation job and streaming state track the active turn. Media is retained only when the active assistant message accepts it. | `ChatViewModel`, inference repositories |
| Settings | Ordinary inference edits transform the persisted snapshot inside a DataStore transaction. Profile edits pass through optimistic and queued states before persistence. Onboarding and calibration have separate completion state. | `SettingsViewModel`, `DefaultSettingsRepository` |
| Calibration | Idle → eligibility check → native probe → recorded result, deferral or failure. A cancelled probe must confirm that native work stopped before its gate is released. | `QuickCalibrationRunner`, `CalibrationRepository` |
| Model Hub | Draft search → committed query → paged results, empty or error. Recommendation assessment has its own query session; late browse pages may update search rows without taking ownership away from active details. Details screen entry reuses the active remote request for the same repository and browse mode and independently refreshes local installation evidence. New detail requests and newer local reads invalidate stale installation projections. A different route or explicit retry cancels the previous load and checks cancellation before publishing. An optional child request reads a bounded README document and derives its overview excerpt at the same revision; it clears on navigation and never gates file-list loading or recommendation evidence. A failed file-list request offers a retry. Download admission is bound to the active detail artifact and recommendation session. | `ModelViewModel`, `ModelHubResultsState`, `RecommendationQuerySession` |
| Downloads | A separate Navigation3 route shows durable queue state and observed installed models. Search remains in the back stack with its saved scroll and visit state. A successful model-detail visit is recorded in DataStore by repository and browse mode. Search projects committed identities and current file shapes from local inventory, ignoring usage-only changes. Full manifest reads run on IO; display counts do not rehash payloads. | `AppScreen.Downloads`, `DownloadedModelsViewModel`, `DefaultSettingsRepository` |
| Download and install | Queued → running, paused or waiting for network → verifying → completed, cancelled or failed. User intent, worker leases and a durable cancellation-cleanup marker drive restart recovery. Startup completes interrupted pause/resume transitions and retries unfinished cancellation cleanup, including terminal worker records. Only a fresh enqueue can reactivate a cancelled batch after cleanup. Scheduling commands persist intent under lifecycle coordination, await platform restoration outside that lock, then recheck current intent before dispatch. Newer pause/cancel commands remain effective during startup. Explicit enqueue can reactivate a completed batch for reinstall; startup recovery and insert-only scheduling preserve completed work. Verification publishes the artifact manifest before the local catalog entry. Publication reconciliation repairs incomplete catalog updates. | `DownloadCoordinator`, `DownloadBatchRunner`, `ModelDownloadFinalizer` |
| App inference | Admission precedes native allocation. Ready models may be reused. The Llama repository retains ownership if unload throws, and attempts teardown again before another allocation. An interrupted load marker is checked at startup before another attempt. | Inference repositories, `NativeSessionGate` |
| SDK inference | Assessment holds an artifact lease. Loading consumes the plan and transfers ownership to a session. Generation serializes operations and releases operation admission before terminal delivery. Failed session teardown quarantines the owner, artifact lease and reservation. The diffusion SDK probe holds the shared gate for the duration of synchronous preflight. Diffusion stops progress polling before publication and keeps the native gate through failed release. | `InferenceClient`, `InferenceSession`, `NativeRuntimeGate` |

---

### NativeRunnerConfig

Adapts inference parameters (thread count, GPU layers, context size, KV cache quantization) based on `DeviceCapabilities` — each platform reports its own CPU count, RAM, GPU type.

### GgmlUnified.cmake

Single CMake script builds GGML once from `libraries/llama.cpp`, then both `llama.cpp` and `stable-diffusion.cpp` share it (guarded by `if (NOT TARGET ggml)`). Prevents duplicate symbol errors from linking two GGML builds.

### Patch System

Numbered llama.cpp patches under `libraries/patches/llama.cpp/` are applied to a Gradle-owned source copy by `:nativeEngine:preparePatchedLlamaSource`; the pinned upstream submodule remains immutable.

### iOS Static Lib Merge

iOS requires a single merged `.a` archive (Metal, Accelerate, and GGML frameworks don't support dynamic linking on iOS). The `mergeLlamaRunnerStaticIosArm64` Gradle task runs `libtool -static` to produce `libllama_runner_merged.a`.

---

`AdaptiveNavigation` owns one movable route subtree and saved-state holder above its modal/rail/sidebar branches. The subtree keeps its composition identity and nested restoration keys across window-layout changes, while its current content callback updates with the new constraints.

In the compact layout, the drawer exposes a single visibility flag that stays true through the close animation. The real back stack changes on selection. While the page is scaled, `NavigationTransitionDisplay` shows a snapshot of its entry keys and Chat pauses its ambient animation. Closing the drawer or switching to persistent navigation releases the snapshot. Dismissing without a selection needs no queued work. The drawer reads fractional progress in the graphics layer.

The compact drawer opens in 300 ms and closes in 180 ms. Reversing direction continues from the current position. The normal page transition follows dismissal. Reduced motion snaps the drawer and keeps the short page fade. The rail and persistent sidebar use the live stack throughout.

Model details uses the same frosted scaffold configuration as search, including the shared Soft effects fallback. Measured title and header positions control a compact header title without changing the header height. The details pager shares its scroll state with a sticky tab row rendered outside the scrolling haze source; its placeholder preserves content position without duplicating tab semantics. Quantization labels are display-only, used when unique among the shown files; downloads and selection retain exact artifact identities. Publisher excerpts and compact labels do not feed recommendation evidence.

Search passes a small serializable `ModelDetailsPreview` with display fields and a source-specific transition key. It contains no revision or artifact identity. Details keeps one overview composition through loading, success, and errors, and loads download metadata through the existing API path. `SharedTransitionLayout` wraps `NavDisplay`; avatar/title modifiers use its animated entry scope and are disabled by the reduced-motion policy. Recent keys include browse mode to avoid duplicate matches. The [Navigation 3 shared-element guide](https://developer.android.com/develop/ui/compose/animation/shared-elements/navigation) describes this integration.

### Model-card documents

The Hugging Face compatibility API returns `ModelCardDocument` (repository, revision, Markdown body, optional excerpt) from a bounded raw README request. `ModelViewModel` owns its independent cancellable loading/retry state. It normalizes and parses the Markdown on a background dispatcher before publishing Ready with the document and prepared renderer state. The pager consumes that state directly, so recreating its page does not repeat parsing. The navigation host retains the ViewModel across configuration changes; `ensureDetail` preserves the active remote request and loaded document while refreshing local installation evidence; `loadDetail` remains an explicit remote refresh/retry. Document content does not participate in artifact classification or fit assessment. See the [model details guide](models.md#model-details) for rendering support and limits.

### Shared implementations and discovery ownership

Android and JVM share their Java-compatible download manager and llama/diffusion bridge implementations through `src/javaMain/kotlin`. Target-specific native loading remains small and keeps the existing JNI class names and descriptors. iOS keeps its cinterop implementation.

Neutral Hugging Face search requests a bounded projection containing `sha`, `library_name`, and `pipeline_tag`; resolution and transfer retain that immutable commit. The compatibility factory owns its platform and derived clients and exposes `close()`. Direct service/wrapper construction borrows the supplied host client; closing the derived service never closes the host. The app ties factory ownership to Koin disposal.

### Recent model history

Settings persist a versioned display-only history (identity, browse kind, author, task and small metrics), capped at 20 entries. Legacy full-detail entries migrate through a narrow decoder; an atomic compare-and-rewrite preserves newer visits. JSON transforms run on a background dispatcher, and unrelated preference changes do not trigger history decoding. Invalid blobs remain untouched on reads; a new visit saves the first unreadable original separately and restores a usable history. History writes are ordered within the ViewModel scope so later visits cannot be overtaken, while file discovery remains independent.
