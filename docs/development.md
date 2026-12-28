---
description: Contribute to CaraML with portable SDK tests, JVM verification, Android and iOS checks, package conventions, and focused pull requests.
---

# Contributing and testing

Documentation, reproducible bug reports, accessibility improvements, and focused fixes are welcome. Read [CONTRIBUTING.md](https://github.com/Debanshu777/CaraML/blob/main/CONTRIBUTING.md) and the [license](licensing.md) before contributing.

## Test without native engines

For portable SDK changes, start with a clone without native submodules:

```bash
./gradlew -PsdkOnly=true verifySdk
```

This configures `core-api`, `core`, `storage`, `model-discovery`, and `native-runtime`; it runs their JVM tests, common metadata compilation, and dependency boundary checks. JDK 21 and dependency downloads are still needed. It does not test inference plugins or the app.

## Verify the application

Run `./gradlew :app:composeApp:jvmTest --tests '*core.download.transfer.*'` for the transfer checks used by desktop packaging. In `DownloadManagerJvmTest`, the HTTP server waits for observed progress or cancellation before closing a partial response. The timeout bounds a failed test. It does not determine the checkpoint. The resumed request must keep its original validator even when the server omits it from a partial response.

The JVM, desktop packaging and native preflight jobs allow 75 minutes for cold native builds. CI sets `CMAKE_BUILD_PARALLEL_LEVEL` to three for JVM and Linux parity and two for the desktop matrix and Apple preflight. All existing target, fixture and packaging checks still run. A cancelled job can mean the runner never started or that it exceeded the time limit. Check its annotations before retrying.

When editing files in `libraries/patches/llama.cpp`, preserve the leading space on empty context lines. Git can tolerate a missing marker in an LF checkout and reject the same patch as corrupt with CRLF. Run `./gradlew :nativeEngine:preparePatchedLlamaSource` to apply the series to a fresh copy when a patch changes. For patch 0016 we checked forward and reverse application on LF and CRLF copies of the pinned Vulkan source and compared the results ignoring line endings.

The CPU repack check runs as a standalone CTest project in `nativeEngine/build/cpu-repack`. Assertions must be enabled, all 6,532 comparisons must run and the executable must exit successfully. Use `python3 nativeEngine/src/nativeTest/scripts/cpu_repack_equivalence_test.py --sanitize` for the optional ASan and UBSan build. Undefined behavior stops the test. Generated files stay in the separate `sanitize` directory.

For the stacked chat and device changes, run `./gradlew verifyProject :app:androidApp:assembleDebug :app:composeApp:compileKotlinIosSimulatorArm64`. Build the isolated R8 app and navigation test controller with `./gradlew :app:androidApp:assembleBenchmark :benchmarks:android:assembleBenchmark -PbenchmarkR8=true`. Use the [Pixel interaction checks](benchmarks.md#chat-library-and-device-guidance) separately from the host-side suite.

The Pixel smoke test used a public “Name three planets” prompt on SmolLM2 135M. A search for “Venus” from a temporary chat matched text in the saved reply. Reopening it, editing the original prompt and sending the one-line variant left the original and the branch in history. Both remained visible after the final benchmark APK update. The test also opened the priority picker, refreshed Device and checked the Privacy section without clearing user data. This exercises storage and interaction behavior. It does not evaluate the factual accuracy of generated answers.

The editor regression selects text in an image prompt, switches modes, sends a text prompt and checks the original selection on return. The departing field can report a collapsed cursor when it loses focus. Only the active editor can update a draft or its selection.

Exercise `ChatHistoryDatabaseTest` when changing storage. Its version-one fixture verifies that an upgrade retains saved text, tags and pins. `ConversationHistoryTest` and `GeneratedMediaStoreTest` cover saved media, missing files and session cleanup. Exercise drawer navigation and `ConversationLibraryScreenTest` with mixed results so selecting a media row returns to the correct mode. Confirm that **Settings → Your device** opens the information page and Back returns to Settings.

The shared `FrostedPageScaffold` draws the app bar over scrollable content. Keep the top inset inside each scroller so the first item clears the controls at rest and can move behind them. `FrostedPageScaffoldUiTest` checks that both Chat bars follow the artwork when transcript colors change, that other pages still sample the scroller and that obscured rows cannot receive taps. `ConversationScreenUiTest` checks that messages can scroll behind the fixed header and that changing Incognito mode never copies a draft. `ConversationHistoryTest` covers which turns reach local history. `ChatBrandInteractionUiTest` and `SettingsWorkbenchUiTest` cover speech setup access after both downloads verify.

`ChatViewModelQuarantineRetryTest`, `ChatViewModelRetryTest` and `CreateWorkbenchUiTest` exercise the single automatic fallback, explicit retries and the success notice. A second alternative must stop the load instead of starting a retry loop.

The chat lifecycle tests cover a short background visit, release after the grace period, an install that finishes while parked, pressure during generation, pending admission and switching between creation modes. Verify that returning to Chat restores the previous text exchange without inserting a media prompt.

`RecordingStartTest` and `ConversationScreenUiTest` exercise duplicate taps, backgrounding during permission checks, reversed text selections and editing a prompt with a draft. Check real capture and playback separately on mobile. `ChatWindowUiTest` checks the first exchange’s heading at 200% text size on 320 and 376 dp screens. `AdaptiveNavigationUiTest` changes the window width while the compact drawer closes. `ChatViewModelRetryTest` stops and reopens a recalled answer. The ONNX fixture suites verify that only a full prompt triggers the context recovery path.

After changing native pins, build `:app:composeApp:linkDebugTestIosSimulatorArm64` on a Mac and run the [Apple engine suites](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/onnx/README.md) with the local fixtures. Check the engine label in the new test report. The app and both plugins declare the merged archive as a link input so a native-only change invalidates their test executables.

On macOS and Linux the native verification suite checks Vulkan prompt detection with real GGML tensors and tests the private shader cache against corrupt and truncated files, collisions, stale builds, permissions and concurrent access. These host checks need no GPU. The [Pixel study](benchmarks.md#vulkan-graph-replay-and-shader-reuse) checks actual Vulkan behavior. Use `--candidate-shader-cache empty` on first use and `--candidate-shader-cache populated` for process restarts. The driver still rejects thermal changes and unequal output.

For speech changes, run the [offline speech checks](#offline-speech-verification).

The standard Android build includes the onboarding speech runtime; the UI Automator journey runs in the release-derived benchmark APK. Use the device journey to exercise actual download publication and a process-cold offline session. Keep artifact changes versioned and verify the exact checksum and runtime when updating the pack. The version 3 setup tests cover the four chat and speech combinations, partial readiness, remaining download sizes, separate LFM2.5 and SmolLM2 identities, and picker labels. The Compose UI regression also checks that a paused queue shows the saved speech choices and prevents edits until the queue finishes. The full Android journey explicitly selects both speech options and waits for all three verified rows before testing playback. The manifest regression covers distinct version 1 and 2 dictation identities and checks that the version 2 encoder, decoder, and tokens publish as one generation. The device runner checks that both APK ABIs contain exactly one sherpa-onnx JNI library and one shared ONNX Runtime. [Run and interpret the onboarding benchmark](benchmarks.md#android-onboarding-setup-and-offline-journey)

Onboarding progress comes from one shared repository snapshot. Persisted byte counts are published before completed bundles are hashed; a completed row stays `VERIFYING` until full SHA-256 readiness validation finishes. Progress-only updates do not restart that validation. The process-local result is keyed to the completed batch identity, and setup entry checks secure file presence and sizes to catch removed or truncated payloads without rehashing each bundle. Batch replacement clears cached state. This is a display/reconciliation optimization only: inference still resolves the bundle through full validation. There is no periodic digest scan. `OnboardingReadinessKeyTest` checks that byte progress does not change a verification key and that a replacement generation does; `ModelDisplayNameTest` covers the curated catalog label, preserved onboarding storage ID, and the normal owner/repository fallback.

To run the real Kitten extraction fixture, place the pinned release archive and English lexicon in one local directory and set `CARAML_ONBOARDING_KITTEN_FIXTURE_DIR` to its absolute path before running `./gradlew :app:composeApp:jvmTest --tests '*OnboardingModelArtifactTest'`. The malformed-archive regressions run without these files.

After the [full setup](getting-started.md):

```bash
./gradlew verifyProject
```

This is the preferred local and CI JVM gate. If personal Git URL rewrites cause the native HTTPS origin check to fail, apply the [checkout-local remote fix](troubleshooting.md#native-submodule-https-allowlist). It includes portable SDK verification, plugin/app JVM tests, desktop launcher compilation, native pin checks, and selected native tests, including llama hardening, history, stream finalization and memory checks. On macOS and Linux, the native gate also injects allocation failures into the Android CPU cache allocator and checks zeroed padding, views, fallback and cleanup. The [Pixel study](benchmarks.md#android-c-runner-comparison) compares the standard engine against a separate reference APK. Keep experiment switches out of regular builds. It is not a substitute for Android assembly, iOS compilation, packaged-app checks, or real-model runs.

| Change | Additional relevant check |
| --- | --- |
| Android UI or packaging | `./gradlew :app:androidApp:assembleDebug` and a device/emulator journey |
| iOS bridge or shared Kotlin | `./gradlew :app:composeApp:compileKotlinIosArm64 :app:composeApp:compileKotlinIosSimulatorArm64` on macOS |
| Desktop packaging | `./gradlew :app:desktopApp:nativeRuntimeInstalledImageSmoke` |
| Android GGUF load, cache or streaming | [Pixel C++ study](benchmarks.md#android-c-runner-comparison) and `python3 benchmarks/run.py test` |
| Android inference speed or GPU memory | Run `python3 benchmarks/run.py test` and the [inference comparison](benchmarks.md#pixel-9-inference-speed-and-vulkan-memory) on a physical device. For an engine upgrade, pin the exact control and candidate labels with `--expected-engines` and check first use separately from warm generation. |
| Native engine fixtures | `CARAML_NATIVE_PARITY=true ./gradlew :plugin-llama:jvmTest :plugin-diffusion:jvmTest` |
| Landing page, docs or public assets | [Build the static homepage and guides](maintaining-docs.md#validate-before-publishing), check metadata and links, then run `npm test --prefix website` |

Use the narrowest meaningful checks while iterating, then the relevant project gate before a code PR. Native parity checks may download model fixtures. Avoid starting with `allTests`: it includes platform tasks with additional host requirements.

The app JVM suite covers persisted settings edits made before UI collection, deletion
of an off-picker chat selection, a superseded detail lookup, and failed download
cancellation followed by a retry. It also covers interrupted pause and resume,
file-list retry, unpublished media rollback, and Llama ownership after a failed
unload. The diffusion JVM suite covers preflight gate ownership, progress ending
before publication, and direct session close retry after a failed native release.

## Model Hub migration checks

Run `./gradlew :app:composeApp:jvmTest --tests '*Suggest*' --tests '*DeviceGuidance*' --tests '*ModelRecommendationServiceTest*' --tests '*Settings*'` for ranked and provisional picks, resource refresh, pressure guidance, privacy confirmations and overlapping history migration. Use fixture data when verifying deletion and reset.

Exercise filter changes through `ModelViewModel.applyDiscoverFilters`, the same
entry point used by the sheet. `ModelViewModelRecommendationTest` covers local
sorting, remote sorting and a change of format while a page is loading.
`ModelDownloadQueueUiTest` checks recovery messages and byte formatting.
`GenerateMediaUseCaseTest` checks that switching models resets generation defaults.

`ModelViewModelRecommendationTest` uses virtual time and subscription counts to
check that two viewers share a queue, the last viewer releases it after five
seconds, and returning reads the persisted batch again. It also checks that a
departing detail entry cannot disconnect the current model, that resuming checks
local files without repeating remote requests, and that calibration observation
starts with a query. The first assessment uses the saved profile. Unrelated
settings edits leave the ranking alone. On a device, open Models, visit Downloads, return, then
open the same model twice and check that its variants are still available.

`ModelMonogramFrame`, `ModelMonogram` and `ModelAuthorAvatar` accept a square `size: Dp` with a 36 dp default. Callers can pass `size = 48.dp`, including a value derived from Compose state; ordinary parent layout constraints still apply. Avatar artwork fills the frame, while initial typography and the 12 dp corner radius keep their existing sizes. For this component, run `./gradlew :app:composeApp:jvmTest --tests '*ModelAuthorAvatarUiTest*'` to check default-frame parity, SVG decoding, and loading/error fallbacks.

The discovery tests exercise `/models-json` request mapping, bounded envelopes, mixed gating, unknown parameter counts, avatar URLs and query-bound continuation. App tests cover paging retries, deduplication, query changes, server totals and recommendation enrichment from sparse search rows. Use `:model-discovery:jvmTest` and focused `:app:composeApp:jvmTest` filters while iterating, then `verifyProject`. Avatar rendering also needs Android, iOS and desktop checks, including SVG and network failure fallback; JVM assertions alone do not establish device rendering.

The Model Hub checks exercise Downloads back-stack and selection behavior, applied
filter counts, recent history, and local variant aggregation. For Android gesture
changes, verify on a touch device that a downward pull at the top focuses the
field and opens the keyboard, then open Downloads and return to the same search.

## Find the right code

- Shared app features: `app/composeApp/src/commonMain/kotlin/com/debanshu777/caraml/features/`.
- App DI, navigation, settings, and downloads: the sibling `core/` package.
- Portable contracts and orchestration: root `core-api/` and `core/` modules.
- Model discovery: `model-discovery/`; provider-specific Hub code lives under `sdk.discovery.huggingface`.
- Inference: `plugin-llama/`, `plugin-onnx/`, and `plugin-diffusion/`.
- Native builds and pinned upstream source preparation: `nativeEngine/`.

See the [architecture](architecture.md) for dependency boundaries. Preserve persisted identifiers and keep JNI symbols, cinterop definitions, and consumer keep rules synchronized when bridge packages move.

## Keep changes reviewable

Describe the user-visible problem, final behavior, and checks actually run. Add screenshots or a short recording for UI changes. Report device, OS, model revision/quantization, backend, and workload when making performance claims.

Do not commit downloaded models, tokens, local SDK paths, APKs, native build outputs, or benchmark traces.

## Keep documentation current

Next.js exports the product [homepage](index.md). The MkDocs build adds it to the [searchable guides](docs.md). The browser suite checks the combined artifact at the Pages path, including responsive image reuse, desktop screenshot sizing, keyboard order, topic selection, dialog focus after both keyboard and pointer input, reduced motion, no-script navigation and automated accessibility checks. Check navigation in both directions, follow the build links, and verify the [website interactions](maintaining-docs.md#validate-before-publishing) and [manual accessibility checks](maintaining-docs.md#homepage-accessibility-review) after template, script or media changes. Check that Escape returns focus to the menu button and removes the closed links from the accessibility tree during the fade. Check the phone handoff with motion enabled and disabled. The tests follow the sticky phone through all five chapters and check its fit in a short landscape window. They also check that every phone poster declares its dimensions and the Images comparison stays square. When H.264 is supported, they also check forward and reverse seeking, Downloads replay, slider interruption in the Images workspace, the automatic Botany example, topic changes and Incognito state on return. The [opt-in graph capture](maintaining-docs.md#refresh-the-homepage-previews) visits each branch and its first chat in the shared Compose UI. Keep sample topic titles in sync with `KnowledgeGraphUiTest.sample` and model download sizes in sync with the [catalog](models.md#android-and-ios-onboarding-models).

The animated tour tests wait for the motion module and fonts. After the phone enters, the keyboard test follows **Explore features** to `#features` and checks the gallery position after paint. Keep the introduction stationary during its fade so scroll anchoring cannot pull WebKit back into the transition. For direct scrolling, target the start of that section because the sticky gallery moves with the viewport. The phone test measures the midpoint against both rendered device frames and checks the return trip at mobile width.

Every change to code, tests, build configuration, dependencies, or developer tooling must include documentation updates in the same change set. Update the relevant pages in `docs/`, the root README and its `Recent Changes`, and the affected module READMEs. Revise explanations, examples, commands, defaults, support claims, and limitations to match the final implementation; a changelog bullet alone does not replace an outdated guide.

For internal refactors and test-only changes, describe the developer impact and verification here and in the affected module README. Keep unrelated module READMEs unchanged and replace stale `Recent Changes` entries with concise current ones. Record measured evidence for performance claims; use the version catalog as the dependency source of truth.

Coding agents follow the same requirement through [AGENTS.md](https://github.com/Debanshu777/CaraML/blob/main/AGENTS.md#documentation-and-readme-update-policy); `CLAUDE.md` imports that shared policy. Agents must review the final diff for documentation impact, make the edits before handing off, and report which docs and checks they updated. Documentation cannot be deferred to a later session or waived for a code change. The PR template records the same expectations for contributors.

Run the [strict docs build and generated-site checks](maintaining-docs.md#validate-before-publishing) after documentation edits, and review rendered pages after layout or media changes. These checks verify links and site metadata; matching the prose to code still requires reviewing the implementation.

Model search and Downloads both render `ModelRow` from a presentation-only `ModelRowUiState`. Pure `discoveryModelRow` and `downloadedModelRow` mappers translate catalog and local model data into metrics, status tones, avatar and interaction capabilities; callbacks stay at the call site. Keep rendering, accessibility, selection, repair and recommendation interactions in the shared renderer, with layout handled by `ModelHubCard` and `ModelMetric`. `ModelRowMappersTest` covers sparse metadata, zero counts, unsupported files and repair suppression during selection; `LocalModelListItemPrismUiTest` exercises open, long-press, selection and repair callbacks against this renderer. The existing `ModelHubProductionBranchUiTest`, `ModelHubVisualEvidenceTest` and `ModelAuthorAvatarUiTest` cover production branches, normal/large-text layouts and avatars.

Open `ModelHubCard.kt` in the IDE preview panel to inspect light, dark and 320 dp / 200% text layouts. The previews use local fixtures for catalog metrics, Downloads repair and selected rows, so they require no network or model downloads.

Model Hub scroll content releases the responsive pane’s trailing gutter through `LocalContentEndInset`. Row content and list controls retain that inset; shared row separators use the full pane width. Safe-area insets and the desktop maximum content width still apply.

### Model search hierarchy verification

`BrandIconButton` reserves a 48 dp target around the rounded face. Check the 22 dp menu, Downloads, Filters and Clear icons, visible keyboard focus and press feedback with reduced motion. The filter dot includes its group count in semantics and the tooltip. Verify that the model title, avatar and metrics stay together when a row gains a repair action.

### Dark surface hierarchy

`withBrandSurfaces` defines the dark elevation scale. Model initials and the active destination blend a theme color over an opaque surface. Check the storage gauge against its text, including the unavailable state, and verify that the device page keeps both horizontal gutters.

## Screen review

Run `ChatAuroraUiTest` for the 2,000-message viewport case and `ModelHubStickyChromeTest` for compact headers and scrolling. `DiffusionBundleProjectionTest` covers the pure transfer projection. Android navigation timing has its own opt-in instrumentation in the benchmark module.

Exercise **Hide oversized** with an unknown estimate, a tight fit and an empty filtered page. Check **Copy model ID**, then use **Settings → Your device → View details → Manage downloads → Select**. Back should cancel selection without removing a file. Use **Sections** in Settings to jump to Runtime and return to General. The relevant JVM fixtures are `ModelDetailsWorkbenchUiTest`, `ModelDetailsRouteUiTest`, `ModelHubProductionBranchUiTest`, `ModelHubVisualEvidenceTest`, `BrandSidebarVisualEvidenceTest` and `SettingsGalleryTest`. Compare [separate device traces](benchmarks.md#navigation-scrolling-and-search) for each interaction.

The low-memory regression waits for the runner to enter context preparation and acknowledge the deferred unload after cancellation. The 200% text check verifies that the latest reply is visible when opening a transcript and stays above a four-line composer.

Run `AdaptiveNavigationUiTest` to check that a compact selection updates the stack during dismissal and that Models first composes after the preview closes. At 200% text size, the sidebar test scrolls through the same Chat, Images, Videos and Models destinations that the app uses and checks that the last row clears the bottom inset. The rail test checks movement with the navigation strip fixed. `AuroraMotionPolicyTest` checks the shorter close and reduced motion. `AuroraBackdropUiTest` compares Chat pixels with the drawer open and closed. For physical frame timing, compare [the compact drawer captures](benchmarks.md#compact-drawer-handoff).

After dismissing the Models keyboard, open and close the drawer by touch. The query should stay visible and the keyboard should stay closed. Repeat with a hardware keyboard. Dismissing the drawer without switching destinations should return keyboard focus to the original control. `SidebarNavigationUiTest` checks both input modes. Use `ShellGutterContractUiTest` to check widths when the app hosts the pane and `ResponsiveContentPaneUiTest` for a standalone pane.

Use the root `DESIGN.md` for visual decisions. For the exact screenshot names used in the README and on the site, see [refreshing the app tour](maintaining-docs.md#refresh-the-app-tour). The following broader check also covers the sidebar and model details.

```bash
./gradlew :app:composeApp:jvmTest -PcaramlVisualEvidenceDir=build/screen-review \
  --tests '*SettingsGalleryTest' --tests '*ChatWindowUiTest' \
  --tests '*BrandSidebarVisualEvidenceTest' --tests '*ModelHubProductionBranchUiTest' \
  --tests '*ModelHubVisualEvidenceTest' --tests '*ModelDetailsRouteUiTest'
```

Use `models-390.png` and `models-1100.png` for current search navigation. The older Discover and Library fixture exercises isolated rows. The gallery tests use local sample data and do not install models. Check the selected tab, last scrollable action, 200% text, and dark and light surfaces. Review motion and keyboard behavior separately on a device.

The shared background should stop updating after its entrance on Models, Downloads, Your device and Settings. The creative workspace pauses its loop while the editor has focus, even if the keyboard closes. Check the [Pixel measurements](benchmarks.md#app-screen-rendering) separately from the deterministic UI tests.

Run `ChatBrandInteractionUiTest` to exercise setup, both starter sets, replacement before editing, preservation on mode changes and explicit send. On a phone in portrait, choose **Space noodles** and check that the entire prompt wraps above the keyboard. Close the keyboard with Back and verify that the text is still readable. The first edit should remove **Change idea**. Use `ChatLandscapeImeUiTest` to check the short-window toolbar and the [starter interaction trace](benchmarks.md#starter-and-keyboard-traces) to inspect frame timing.

When changing Downloads, verify that search narrows visible totals without losing selected files. A null selection means browsing. An empty set means selection mode is still open. Check that failed removals remain selected. Collect transfer progress in the queue and observe the pending count for the header. Changing progress alone should leave filtering and pagination untouched. The file and bundle checks in `ModelDetailsAuroraUiTest` cover animated values, immediate reduced-motion updates and indeterminate progress.

## Compact details verification

The details UI retains exact-artifact downloads, shard/bundle dispatch, durable transfer controls, and phone/desktop/200% text layouts. Variants, Model card, and Technical details use one horizontal pager inside a single vertical scroller. At large text sizes, tab labels wrap onto additional lines and metadata values stack below their labels. Tests cover back navigation and the scroll-aware model title, three-tab selection, swiping, grouped technical data, fully expanded excerpts across every tab, the model-name-only URL span, edge-to-edge section dividers, filename-aligned file dividers, and fit explanations. `ModelDetailsTransitionUiTest` checks shared identity during loading/navigation and reduced motion. Diffusion keeps a pinned install action on compact Variants pages and an inline action at wide widths.

`ResponsiveContentPane` exposes start/end content insets for the Details body so section dividers reach both pane edges while the header, text tab row, and content labels retain adaptive gutters. Variant row content keeps its trailing inset independently of its divider. Details uses the default `FrostedPageScaffold` glass and Aurora wash, matching search. Details uses the shared header fade without an override and keeps a 12dp content gap. `ModelOverviewSection` reports its measured title bottom; `DetailsScreen` compares it with the fixed chrome edge to reveal `ModelDetailsHeader`. The compact name reserves one line even while hidden, preventing layout jumps at large font sizes. Hidden header text has no accessibility semantics; the visible heading exposes the full repository identity. Scrolling content passes behind the fixed header. Soft effects still controls the shared opaque fallback. `ModelTechnicalDetails` groups supplied metadata and scales metrics/rows to available width and font size; its section headings expose heading semantics. Links use Compose `LinkAnnotation.Url`; the dotted underline follows only the visible model-name span, including wrapping. Destinations come from validated repository IDs. `ModelCardTest` and `ModelViewModelRecommendationTest` continue to cover publisher-prose extraction and stale/delayed responses independently of file loading. UI tests explicitly target the vertical scroll ancestor when bringing content inside the horizontal pager into view.

Model row and overview titles use one annotated `Text` for `owner/model`: `onSurfaceVariant` colors the owner prefix, which uses the `bodyLarge` font size and normal weight; the model name keeps `itemTitle` semibold styling and `onSurface` color. UI assertions should match the complete title; the navigation transition check uses `sample/Compact-Chat`.

Run `./gradlew :model-discovery:jvmTest`, focused `:app:composeApp:jvmTest --tests '*ModelDetails*' --tests '*ModelCard*' --tests '*ModelViewModelRecommendationTest*'`, and `./gradlew verifyProject`. For visual changes, also build `:app:androidApp:assembleDebug` and inspect the [actual device captures](capture-archive.md#model-details-captures). The full reader uses the catalog-managed Markdown renderer and Coil3 adapter described below; no manual platform setup is required.

### Full model-card rendering

`getModelCard` returns a `ModelCardDocument` with repository ID, immutable revision, full Markdown body (YAML removed), and a separate bounded excerpt. The 256 KiB response bound and strict UTF-8/redirect/revision checks are unchanged. The ViewModel exposes Loading, Ready, Missing, and Failed states, cancels README work and clears its state when opening a different model/browse mode or explicitly refreshing, and supports a separate retry. File discovery does not wait for the README.

The Markdown renderer and Coil3 adapter share the version pinned in `gradle/libs.versions.toml`. `ModelViewModel` runs HTML normalization and `parseMarkdown` on a background dispatcher once per fetched document, then retains the prepared renderer state with the document in `ModelCardUiState.Ready`. `ModelCardSection` consumes this state directly with AppTheme typography, native links, and tables whose cells wrap rather than truncate. Pager-page disposal does not discard the parsed document. `ModelCardLinks` resolves relative files/images to the document revision and limits destinations to HTTP(S). HTML image/layout normalization touches parser-identified HTML spans, preserving fenced/inline code. The full reader is composed when its pager page is shown; it shares the details vertical scroller. The overview excerpt remains present on every tab; selecting Model card never collapses it or shifts the tabs. Reading text is capped at 720dp. Images have compact loading/failure feedback and a source action; placeholder sizing uses available width and intrinsic aspect ratio, including initially empty image-only paragraphs. The normalizer also handles bracketed absolute destinations that GFM parses as autolinks. Arbitrary HTML widgets and math remain outside the native renderer.

`ModelCardDocumentTest` covers URL resolution and HTML/code preservation; discovery `ModelCardTest` checks full document retention and request bounds. `ModelDetailsModelCardUiTest` checks full article/table rendering, link dispatch, and tab-local retry/absence. `ModelDetailsImageUiTest` uses a local HTTP server for deterministic successful and failed image requests. UI checks include keyboard tab activation, table links, and all three tabs visible at 200% text. Existing route tests cover stale responses and downloads. Markdown dependency changes also affect chat, so include chat rendering tests when validating updates.

The 15 November 2026 reader verification passed 58 discovery tests and 120 focused app tests (details, model-card handling, recommendation state, shared components, and chat rendering), plus Android debug assembly. Pixel 9 checks used live model data; JVM fixtures covered light/dark, 320dp at 200% text, desktop width, tables, image success/failure, and keyboard interaction. The narrow tab check inspects glyph bounds and ellipsis because Compose can reuse a paragraph with a wider cached layout constraint after a width change.

The overview/header follow-up passed 61 focused details, search-layout, and shared-scaffold tests plus Android debug assembly. `ModelDetailsRouteUiTest` also checks that switching to Model card preserves the overview/tab bounds, scrolling reveals the header name, scrolling back hides it, and the header height stays fixed at normal and 200% text sizes.

### Sticky model-detail tabs

`ModelDetailTabsState` shares the pager and vertical scroll position between the inline row and the scaffold’s sticky-header slot. The measured overview height determines where the row pins. While pinned, its original location contains an equal-height spacer, so only one tab group is exposed. `FrostedPageScaffold` draws the sticky slot outside the scrolling haze source without changing content insets; the shared chrome fade moves below the combined navigation/tab region. Short sections reserve enough viewport height to keep their first content below the row. Tab changes from a pinned position reset to the beginning of the selected section. Horizontal swipes reset only after a different page settles, so a reversed/cancelled drag preserves the reading position. The same movable row retains its state across locations; an explicit focused-tab snapshot restores keyboard focus after reattachment, without substituting the selected tab or stealing focus during touch scrolling. Automatic bring-into-view is suppressed during that restoration frame, so it does not undo the user’s vertical scroll.

The sticky-tab follow-up passed the 61 focused details, search-layout, and shared-scaffold tests plus Android debug assembly. The production-route regression checks pinning immediately below the header, fixed bounds during deep README scrolling, single-instance tab semantics, switching to short sections, returning to the overview, cancelled drags, current-tab position preservation, keyboard focus through pin/unpin, and Enter activation at normal and 200% text sizes.

### Details request and README retention

`DetailsScreen` calls `ensureDetail` on entry. The ViewModel keys its active request by repository and browse mode and reuses pending, successful, and failed state for matching entries. `loadDetail` remains the explicit retry/refresh path; README retry only replaces the card request. No global or persistent cache is introduced. Returning from search resumes detail recommendations independently of metadata/files/README reuse. Re-entry also refreshes local installation evidence without repeating those remote requests; a completed historical transfer alone does not prove the files are still installed. Clearing a browse session clears its ownership flag; a late browse response may update cached search rows but cannot replace or append to a newer details assessment. The pager and vertical scroll use saveable state, while prepared Markdown belongs to the retained ViewModel rather than the pager composition. `AdaptiveNavigation` moves one remembered content subtree between its mutually exclusive layouts, with a stable saved-state provider above the branch and an updated content callback. Keeping only the provider key is insufficient: nested saveable registrations also need a stable composition identity.

Regression tests count metadata, tree, and README requests through in-flight re-entry, loaded re-entry, and explicit refresh; verify a different browse mode starts a new request; and check that failures wait for retry. The production-route test wraps details in `AppDrawerShell` and the actual navigation display/decorator. It disposes and recreates the composition with saved registry values at different widths, crosses compact/sidebar/rail breakpoints during live resizing, checks tab/scroll restoration, then switches across all pages while asserting the same parsed document and unchanged request count. Skiko’s `StateRestorationTester` serialization hook is unimplemented, so this test exercises new saveable registries directly; Android rotation is a separate device check.

The final retention verification passed 132 focused JVM tests (details, model-card normalization, ViewModel/recommendation state, search layout, shared scaffold, and adaptive navigation) and Android debug assembly. The pending-browse regression covers both failure and late success after details regains ownership. A physical Pixel 9 check on 15 November 2026 verified that Model card remains selected through portrait/landscape changes and that an idle portrait round trip restores identical README and pinned-tab bounds. Variants, Technical details, and Model card remained usable afterward. The shell-wired regression reproduces the original compact-to-sidebar state loss before the fix and verifies both recreation and live resizing afterward; request counts and parsed-document reuse are asserted in the automated tests.

## Review fix regressions

The download storage boundary runs validated manifest and bundle reads on IO, including recovery. The production `DownloadManagerJvmTest` checks that filesystem reads leave the calling thread. ViewModel tests await the published detail-completion state before flushing virtual-time work, so real IO does not race their assertions; pending README and cancellation gates remain independent. Display-only reads use publication-time checksums plus current contained path/size checks; same-size content changes still require full validation to detect. Pending transaction recovery can still verify payloads before returning committed metadata. Count badges avoid routine rehashing, ignore usage-count changes and row reordering, and read a repository once per catalog snapshot. `DownloadedVariantCountsTest` checks usage, installation, and removal transitions. These are bounded-work changes, not measured latency claims.

`DownloadDatabaseMigrationTest` opens actual version 1 and 2 SQLite schemas through the production Room builder, checks preserved task IDs, evidence and byte checkpoints across repeated opens, and verifies unknown versions fail without deleting the queue. Historical task-ID fixtures also check that a fresh immutable download can start without changing quarantined records or checkpoints. Mutable legacy tasks with unsafe paths or missing evidence are retained as terminal secure-path failures; they are not silently resumed or rewritten. Records that fail current identity validation are excluded from the active queue. Completed historical rows remain stored without being promoted to valid current downloads. Installed-catalog tests cover same-repository ONNX companions, shared references, and rejection of an unbound companion.

Model Hub has one detail-tab label source and one `results` state for list/search data, loading and errors. Unused suitability widgets and the old component checker were removed. Historical status helpers and the workload factory remain test fixtures rather than shipped UI; the obsolete filter fixtures were retired with their old contracts. The fully wrapped linked model title is tested directly instead of expecting a removed expansion control. Model-card normalization applies descending edits with common Kotlin `StringBuilder.setRange`; iOS compilation catches use of JVM-only string-builder APIs, while existing document tests preserve link/image conversion and untouched code spans.

Run `./gradlew verifyProject` for the combined JVM/native gate, then `./gradlew :app:desktopApp:nativeRuntimeInstalledImageSmoke` for packaging changes. The packaging smoke copies the distributable jars/resources to a separate directory, clears native library search paths, checks secure artifact IO, and initializes/tears down the selected llama/diffusion bridges. It does not load a model or establish Windows/Linux release compatibility.

The desktop CI matrix runs this behavioral regression under the configured JVM on macOS, Linux, and Windows. In particular, Windows must exercise native initialization with the host JVM's loaded C++ runtime; successful MSI creation alone cannot catch mutex initialization crashes. Desktop MSVC builds apply `_DISABLE_CONSTEXPR_MUTEX_CONSTRUCTOR` to runners and upstream dependencies. Smoke phase messages identify the active filesystem/engine operation, and the failure-only **Report native JVM crashes** step preserves fatal JVM reports in the job log. See [Windows runtime diagnosis](troubleshooting.md#windows-native-runtime-crashes-in-msvcp140dll).

### Second review regressions and cleanup

The ONNX fixtures include a decoder with an empty logits row. JVM and Apple simulator tests require a clean failure and successful reload of a valid model. Java tensor-ownership tests also check cleanup after input preparation fails and preservation of borrowed cache tensors. Native bridge deduplication keeps JNI class names and methods unchanged; only Android/JVM loading differs. Run JVM tests, Android assembly and the installed-image native smoke after changing shared bridge sources.

Discovery tests model the Hub response contract: immutable revision metadata is present only when requested. Client-lifetime tests cover owned facade shutdown, failed construction and borrowed-host survival. The compatibility API uses bounded manual JSON decoding; unused content negotiation and explicit standard-library declarations were removed.

History tests cover compact legacy migration, concurrent visits during migration, preservation of unrelated preferences, off-caller JSON work, recovery of unreadable history and file loading while history persistence is blocked. Removed toolbar/context/summary/navigation helpers had no production callers; remaining UI tests exercise the current filter panel, device display, queue rows and production screens. Keep the shared storage formatter used by Device and Downloads.

App JVM tests resolve the selected `artifact_fs` output via the producer’s `desktopArtifactFs` configuration. Validate non-default profiles with `./gradlew :app:composeApp:jvmTest -PcaramlDesktopBackend=cpu`; this check must not rely on a default-profile build. The installed `AppDatabase` development reset policy is intentionally unchanged; this work does not establish catalog upgrade compatibility for published releases.

Download regressions cover the additive version 3→4 cleanup-marker migration, process restart after worker cancellation, cleanup failure/retry, completed-publication retention, and more than 64 terminal failures alongside active work. Command dispatch loads exact persisted identity rather than relying on the visible queue. Cancellation and re-enqueueing share lifecycle coordination so an old recovery pass cannot stop or delete a newer attempt. Publication hashing runs outside that command lock; publication locks protect the files and a full persisted observation/version check rejects stale completion after a command. Removal tests use real Room and filesystem state for partial/legacy rows, damaged selected files, shared references and contained file-only cleanup.

Download commands persist intent under the lifecycle mutex, then await platform readiness outside it and recheck current intent under the lock before scheduling. The startup regressions deliberately run commands before restoration, then reverse that order, and check cancellation while waiting; accepted commands remain durable, and newer same-batch pause/cancel intent prevents stale dispatch after startup. The iOS scheduler keeps its readiness guard for direct callers. These tests model the restoration barrier and do not claim a physical-device reproduction.

The iOS secure-root implementation opens the canonical Foundation Documents directory as a trusted boundary, then traverses its `models` child and artifact-controlled owner/model descendants with descriptor-relative no-follow operations. Generic roots retain the strict absolute component walk. Darwin regression tests reject symlinks at the models boundary, within the owner/model path, and after root replacement. Physical-device reports of `SECURE_PATH` after complete byte transfer motivated the sandbox-boundary adjustment. A signed iPhone 13 update completed all three onboarding capabilities through the Start chatting handoff with existing app data preserved. Both arm64 targets compile and the unfiltered simulator test executable links with the current dependencies. Linking alone does not run the Darwin filesystem tests.

An iOS reinstall/container replacement can leave the onboarding chat Room row pointing at the old container UUID while its current-container payload and pinned manifest remain valid. `OnboardingChatCatalogPathRebinder` is limited to the pinned SmolLM2 and LFM2.5 chat IDs. It validates the exact catalog manifest and payload, checks the expected current-root file, then compare-and-sets only `local_path`. `AppDatabaseCurrentSchemaTest.verifiedCatalogPathRebindIsCompareAndSetAndPreservesOtherRows` covers the DAO transaction, unchanged evidence/components, and stale-snapshot rejection. This change does not introduce a general path migration for user-installed models.

Retained-detail regressions remove installation evidence between visits, including during initial hydration, and assert that download actions recover without another metadata, file-tree, or README request. Delayed local reads cannot overwrite a newer detail route or local projection, and re-entry preserves the selected diffusion variant. Reinstalling the same immutable batch refreshes completion evidence again. Explicit enqueue reactivates completed work and reuses published files when still valid; startup recovery and insert-only calls do not reactivate it. Model-card service tests cover `---` and `...` front-matter terminators, absent front matter, BOM/CRLF variants, and unterminated metadata.

Cleanup consolidates identical persisted-snapshot validators, removes unused `LocalModelDao` operations, and tests removal through `removeSelectedIfMatches` instead of the obsolete Ready-only helper. Legacy Model Hub fixtures pass layout content explicitly; production no longer carries composition locals solely for those fixtures. These internal cleanups do not change the database schema or screen design.

Verification on 16 November 2026 after the startup, retained-details, and front-matter fixes passed `verifyProject` with 1,679 JVM tests (1,494 in the app), including 13 added regression tests and expanded existing coverage. Android debug assembly, shared iOS arm64/simulator compilation, and the macOS installed-image smoke for `artifact_fs`, llama, and diffusion passed. Strict MkDocs, generated-site checks, and `git diff --check` passed. Gradle reused unchanged outputs where applicable. These checks do not establish physical-device inference performance or Windows/Linux packaging compatibility.

Earlier verification also passed the ONNX Apple simulator suite and a separate `DownloadManagerJvmTest` run with `-PcaramlDesktopBackend=cpu -PcaramlNativeEngines=llama --info`, confirming `macos/profiles/llama-cpu` in the test JVM. Those two checks were not repeated for the startup/details/front-matter follow-up.

## Knowledge graph checks

Check the full path through **All chats**. Compare the overview with the view after Back, including the scroll position, fan, topic labels and counts. Use a long follow-up title and scroll the 40-chat fixture to its last entry. The title must wrap without cutting the connection to its source. Test the graph and list alternatives and confirm that selecting a title opens a preview before loading a transcript. Keep captures from personal devices local.

Run the Room library, migration and graph UI regressions with the following command.

```bash
./gradlew :room-graph:jvmTest verifySdkBoundaries :app:composeApp:jvmTest --tests '*ChatViewModelRetryTest*' --tests '*KnowledgeGraph*' --tests '*ChatKnowledgeTest*' --tests '*ChatHistory*Test*' --tests '*Conversation*Test*' --tests '*SidebarHistoryUiTest*' --tests '*AppNavigationBackStackTest*' --tests '*NavigationTransitionPolicyTest*' --tests '*AdaptiveNavigationUiTest*' -PcaramlVisualEvidenceDir=build/graph-review
```

The optional directory property resolves from the root project and forces a fresh app test capture. Inspect the wide and portrait dark-mode Compose renders in `build/graph-review`. The fixtures contain synthetic chats. Open the graph from a filtered, scrolled history page. Verify that both system Back and the header arrow restore the same query and first visible row. Check tap selection, the accessible list, fit after zooming, navigation back to a saved media conversation and the Incognito discard prompt. Migration tests keep existing text, media references, pins and lineage through schema 4. Recall tests cover named projects, unrelated prompts, injected instructions, source deletion, Incognito isolation, context limits, numeric conflicts and weak similarity matches. The standalone module is also included in `-PsdkOnly=true verifySdk`.

### Generate real graph examples on Android

The debug-only `GraphExamples` instrumentation adds up to 50 real local conversations to the regular debug app. It restarts that app, so finish or save your work first. Use a development device. The ten topics each include three text prompts, a separate fact-checked follow-up and an image. No answers or images are prewritten. The fixture uses fixed prompts and titles, the production native runners, the local recall query and the app’s Room and media stores. It does not install models in the product catalog.

Build and install the debug app, then stage compatible local Qwen2.5 0.5B Instruct Q8 and SD-Turbo GGUF files under the following private cache names. Use a single connected device and substitute your own model paths.

```bash
adb shell -T run-as com.debanshu777.caraml dd of=cache/graph-review-qwen.gguf bs=1048576 < /path/to/qwen2.5-0.5b-instruct-q8_0.gguf
adb shell -T run-as com.debanshu777.caraml dd of=cache/graph-review-sd-turbo.gguf bs=1048576 < /path/to/sd-turbo.gguf
adb shell am instrument -w -e action text com.debanshu777.caraml/.benchmark.GraphExamples
adb shell am instrument -w -e action images com.debanshu777.caraml/.benchmark.GraphExamples
adb shell am instrument -w -e action verify com.debanshu777.caraml/.benchmark.GraphExamples
```

For a Vulkan-capable phone, replace `-e action images` with `-e action images-vulkan` to run the diffusion model and decoder on the GPU. Both paths perform a native preflight. They generate 384 × 384 images with two Euler steps, a simple schedule and seed 42.

Each saved prompt has a stable ID. Rerunning generation skips existing rows and retries missing ones. Verification checks stored answers, image files, source IDs and graph edges. The expected facts are used for validation only. Results depend on model behavior. The separate **Source chat** UI and prompt fallback tests exercise the normal interactive path. After generation, the two staged cache weights can be removed independently of the examples. To remove unmodified examples, use `adb shell am instrument -w -e action remove com.debanshu777.caraml/.benchmark.GraphExamples`. This leaves unrelated chats and samples that were pinned, renamed, retagged, edited or continued in place.

## Composer and reply control regressions

Run `./gradlew :app:composeApp:jvmTest --tests '*Conversation*' --tests '*ChatHistory*' --tests '*ChatViewModelRetryTest*'` for the library, Room, draft isolation and resident context tests. Verify that a stopped reply retains its delivery status, switching and deleting respect pending saves, and temporary prompts never appear after reopening the library.

Run `./gradlew :app:composeApp:jvmTest --tests '*ComposerReflowUiTest' --tests '*ChatWindowUiTest' --tests '*ChatLandscapeImeUiTest' --tests '*Chat*UiTest' --tests '*CreateWorkbenchUiTest' --tests '*BrandChatVisualEvidenceTest'` after changing chat controls. The component matrix renders production `ChatInputBar` and `MessageBubble` under `CaraMLTheme`, in light/dark, at 320/376dp and 100/200% text. It covers initial/conversation, idle/recording/transcribing, and read-aloud idle/playing/paused/preparing states. It checks 48dp targets, non-overlap, a single toolbar line, full model accessibility identity, Send naming, playback callbacks and the compact metrics disclosure. `ChatWindowUiTest` renders the complete current `ChatScreenContent`, including header, messages, recovery, speech controls and composer. It covers empty/answer/generating/error screens, enlarged Pal/title non-overlap, and a short 400dp viewport. All speech callbacks are fixtures: no microphone or inference operation occurs.

Pass `-PcaramlVisualEvidenceDir=build/screen-review` to the app tests to save PNGs. Inspect both full screens and the 320dp/200% recording/playback components; passing semantic assertions alone does not establish visual quality. Full Android capture additionally requires `:app:androidApp:assembleDebug`, a data-preserving installation, and a device with a 320dp viewport and 200% text. Record and restore the device's density and font settings. The short JVM viewport is a constrained-layout check, not an Android keyboard simulation. Keep native keyboard, TalkBack, VoiceOver and speech-runtime validation distinct from component evidence; see [capture notes](demo.md#composer-and-reply-controls).

The route restoration case waits for the model card data and the selectable tab to be present together before performing the first click.

Run `./gradlew :app:composeApp:jvmTest --tests '*NavigationTransitionPolicyTest' --tests '*AdaptiveNavigationUiTest' --tests '*ModelDetailsTransitionUiTest' --tests '*ModelDetailsRouteUiTest'` to check the primary and detail transitions. Primary pages enter over 260 ms and exit over 160 ms with up to 32dp of travel. Back reverses the motion. Reduced motion uses a 90 ms fade.

`ChatReplyRegressionUiTest` checks live updates at 200% text. Run `./gradlew :app:composeApp:jvmTest --tests '*ChatGenerationUiTest' --tests '*ChatReplyRegressionUiTest' --tests '*ChatFinalAuditUiTest' -PcaramlVisualEvidenceDir=build/reply-review/current-ui` for the reply and context fixtures. Compare `reply-collapsed.png` with `reply-expanded.png` and `reply-320-200.png`. The repeated prompt must retain two independent Thoughts controls and a strip with the selected reply’s token count and speed aligned to opposite gutters. Check Copy code, Copy reply, Try again and Edit prompt separately.

Compare `context-376-collapsed.png`, `context-376-expanded.png` and the 320dp variants. The context ring retains its 48dp target and focus beside Stop. Check a full and unknown limit. The `context-*-draft.png` and `context-landscape-*.png` cases use a simulated keyboard. As usage grows from one to six digits, the figures must fit one line and the field, ring and Stop must keep their bounds. Desktop pointer presses focus the ring. The accessibility action can also reveal the counts while the draft keeps focus.

The hidden label retains its last layout at zero opacity. Change usage while collapsed and check that the ring announces the new value immediately. Expand it and check the latest figures, the label pixels and the unchanged draft bounds. `ChatFinalAuditUiTest` checks that small usage updates settle in one frame, including during a larger animated fill. It also checks that the tint appears on press and clears immediately on release or cancellation while the keyboard focus outline stays visible. `ChatGenerationUiTest.contextTapsAndStreamUpdatesLeaveTheEditorGlassAlone` counts draw and measure passes in the editor’s frosted foreground outside the usage control. This JVM check covers a static backdrop with changing counts. Device frame deadlines and GPU work require a separate trace.

`GenerateResponseUseCaseTest` checks that a burst of 257 token events with only two text changes yields two callbacks on the caller. It verifies the first context sample happens off the caller thread, both counts match the text and every token contributes to native decode time. `InferenceTextAccumulatorTest` covers the 50 ms boundary and final flush. `ChatViewModelRetryTest` covers cancellation and partial output.

`ChatGenerationUiTest.composerActionsSurviveGenerationAndOnlyTheFinishedReplyCanBeRead` checks that the model picker and microphone retain their identities across a turn. Inactive controls must disappear from accessibility during writing. On completion, verify both composer callbacks and the text received by Read aloud.

`ChatGenerationUiTest.growingReplyKeepsOneFooterAboveTheDraftThroughWrapsAndCompletion` checks the footer and count target on successive frames at 376dp and at 320dp with 200% text. It covers digit changes, scrolling away and returning, both orders of final message delivery and stream reset, and the focused draft. `ConversationScreenUiTest` checks delayed history loading and switching between same-length chats. `ChatMarkdownStreamingUiTest` checks that a styled paragraph retains its node and links through completion.

`ChatGenerationUiTest.contextLimitKeepsTheFooterInPlaceAndContinueAboveTheComposer` checks that the partial reply, token count and Stop action survive compaction, Writing returns and Continue appears only for a terminal pause. `ChatViewModelRetryTest` covers parser resync across windows, cancellation while rebuilding, a repeated context limit and a rejected continuation. `ManageContextUseCaseTest` checks that live compaction preserves the answer tail without starting a summary decode. On the Pixel, [time the transition to the first resumed token](benchmarks.md#automatic-reply-continuation).

`ManageContextUseCaseTest` covers a single oversized exchange, a reply ending near an emoji, empty summaries and retries when the installed prompt is still above threshold. `ChatViewModelRetryTest` checks the initial ring sample and verifies that a rejected follow-up gets one prefill retry without duplicating the transcript. `ChatMarkdownStreamingUiTest` starts with an empty live document and checks that neither a zero count nor a copy action appears before the first text. In an Incognito Pixel run, compare the pre-reset and post-reset token counts in `Inference` logs, then send a follow-up. A context-limit stop alone says nothing about whether the rebuild succeeded.

`ChatFinalAuditUiTest.onlySendAndStopKeepTheButtonSurfaceStillWhilePressed` checks the pressed glyph and surrounding button face separately, with Copy as a secondary control. `ChatAuroraUiTest` checks that the prompt retains its node when the entrance ends and does not replay the animation after lazy disposal. Verify Android RenderThread activity separately on a follow-up turn with the composer already docked.

`ChatFinalAuditUiTest.completionReEnablesEarlierEditsWithoutReplayingTheIconSwap` compares the rendered Edit button with its resting pixels on successive frames after a reply. A Stop-to-Send change exercises the actual glyph animation in the same test. Also check that the last reply clears a four-line draft at 200% text.

`ChatGenerationUiTest.ambientDriftHoldsItsPhaseWhileWaitingAndWritingThenResumes` samples the conversation edges with the Compose clock. The background should hold a moving frame through waiting and writing, then continue from that position. Image and video generation should still drift. Check the ring, waiting shimmer and [streaming Markdown](demo.md#current-chat-screens) independently of the background.

For the media paths run `./gradlew :app:composeApp:jvmTest --tests '*GenerateMediaUseCaseTest' --tests '*GeneratedMediaStoreTest'` to cover parameter selection, video conversion and transactional file handling.

`ChatGenerationUiTest` checks expansion on focus, editor travel on first send, the end of shimmer at first output, stable reply position, next-draft editing and Stop. It samples the edges of the rendered screen to check that the background moves without moving the editor, stays still with reduced motion, changes with the accent and becomes plain with Soft effects disabled. It also checks the placeholder, preview and final image with a generated test pattern. For an optional native check, set `CARAML_NATIVE_PARITY=true`, `CARAML_PREVIEW_MODEL` to a local SD-Turbo GGUF and `CARAML_VISUAL_EVIDENCE_DIR` to a fresh absolute directory. Run `./gradlew :nativeEngine:testDiffusionRunnerNativeDesktop :plugin-diffusion:jvmTest --tests '*DiffusionPreviewParityTest'`. The test emits one PNG per observed projection plus the final output. Set `CARAML_PREVIEW_FRAMES` to that directory when rerunning the app test with `--rerun` to render those frames in the Compose fixture. For a timed capture, also set `CARAML_CAPTURE_REVEAL=true` to save the idle welcome under `ambient/`, the image sequence under `reveal/` and a sample text conversation under `chat-motion/`. Text, step labels and timing in these replays are fixtures. The production app keeps previews in memory.

For a repeatable device check with a debug APK, open the shell-only chat fixture. In `writing`, tap the count next to Writing and the ring beside Stop. Change `writing` to `completed` to test a finished answer or to `no-answer` for two reasoning-only turns. These states use sample measurements without loading a model. Reopening saved history cannot reproduce session-only reasoning or metrics. The benchmark scroll activity supplies its simulated chunks through the same deferred stream read.

```bash
adb shell am start -n com.debanshu777.caraml/.audit.BrandUiAuditActivity --es state writing --es theme dark --ez reducedMotion false
```

### Native chat keyboard bounds

The Android launcher explicitly declares `adjustResize`, paired with `FrostedPageScaffold` IME padding, following [Android's edge-to-edge setup](https://developer.android.com/develop/ui/compose/system/setup-e2e). Leaving the adjustment unspecified allowed native window panning at 320dp/200% text while Compose also reserved keyboard space. The resulting controls appeared behind the status bar. JVM fixture renders cannot exercise this native window policy.

After the keyboard settles, save an Android CLI JSON layout capture and check it alongside the screenshot:

```bash
python3 tools/ui/check_chat_keyboard.py /absolute/path/to/keyboard-layout.json
python3 -m unittest discover -s tools/ui -p 'test_*.py'
```

The checker requires an active app and native input-method window, strictly verifies the composer/model/Send and available microphone bounds between status bar and keyboard. The scroll-container bounds may extend behind the fixed header, as designed, but must stay inside the native app window above the keyboard. It rejected the captured 320dp/200% failure and accepted the normal-size native capture; its seven tests cover valid, panned, occluded and missing-keyboard layouts, deliberate header overlap, offscreen scroll containers and microphone bounds. A pass does not verify glyph clipping, colors, speech or screen-reader behavior. The rebuilt APK was recaptured on a physical Pixel 9 at 320dp/200% with the native keyboard open and while editing a draft; keyboard-open, draft-editing and repeated settled-reopen captures pass the checker. The restored normal-size reply was also visually inspected. Continue checking physical captures at both text scales; do not substitute these parser tests or a shortened JVM viewport for that capture.

### Short landscape viewports and rotation

`ChatLandscapeImeUiTest` feeds the production screen real inset values in a JVM layout fixture: an 844×376dp landscape window, 276dp IME, 24dp status bar and a 52dp camera inset alternately on each side, at 100/200% text. It checks draft/focus preservation through portrait→left→right→portrait remeasurement, side-by-side field/actions, visible navigation/model/microphone/Send controls and 48dp targets within the 100dp viewport above the simulated IME. These are inset and node-continuity tests; native acceptance is recorded separately below.

Chat opts into `FrostedPageScaffold` short-IME reflow below 240dp of remaining height. The separate header collapses to its system top inset, navigation moves into the composer, and the same `BasicTextField` node measures beside the icon toolbar. Single-line horizontal editing replaces multiline vertical growth in this short mode; font size and icon touch targets are retained. The bottom bar's maximum height explicitly reserves the system top inset. Other routes keep their existing scaffold policy.

The Android manifest handles `orientation|screenSize|smallestScreenSize|screenLayout` without activity replacement, following [Android configuration-change guidance for Compose](https://developer.android.com/guide/topics/resources/runtime-changes). Compose observes configuration changes; other configuration changes and process death still use normal saved-state restoration. This retains the activity during ordinary rotation; navigation-shell changes can still affect editor focus, as observed in initial empty chat.

`SidebarNavigationUiTest` checks asymmetric left/right cutouts, the selected row and the wordmark’s dismiss target before the preview boundary, a pinned header while routes scroll, footer reachability and an open drawer across portrait/landscape remeasurement at both text scales. Panel widths and the preview boundary share one safe-area coordinate system. Short drawers reduce spacing, retain at least 48dp row targets and pin the header above the scrolling route list. Opening the drawer hides the software keyboard, including size changes while it stays open. The compact composer navigation callback explicitly clears editor focus before requesting IME dismissal and opening the panel: a hide request by itself could race the still-focused editor at 200% text. The landscape regression checks that this callback preserves the draft, clears field focus, requests a keyboard hide and opens navigation. Once short-mode editing has begun, the field retains its single-line IME configuration until editing focus ends. Dismissing IME expands the composer layout without changing that active input configuration; changing it while still focused could restart Android input and reopen the keyboard. The regression reads the real text-layout wrapping mode across simulated Back dismissal and rotation, then checks that multiline configuration returns after blur. The final physical conversation captures confirmed Back dismissal and compact-navigation IME dismissal at both text sizes; see the qualified acceptance below.

The Models filter panel also reserves its non-scrolling header and Apply footer before sizing the choices area. The earlier fixed 240dp minimum pushed Apply below a normal-font landscape window. `ModelHubControlsUiTest.shortLandscapeFilterPanelKeepsApplyVisibleAndSectionsReachable` checks a 700×280dp panel at 100/200% text, traverses Type/Sort/Size and verifies Apply stays visible at fixed bounds. Both section names and choices can scroll independently in a short sheet.

### Final native acceptance and remaining findings

The final `141a20…` APK passed existing-conversation landscape editing, native Back dismissal and compact-navigation IME dismissal at 100/200% text on the physical Pixel 9. JSON layouts independently show the input-method window present for editing and absent after Back/menu actions. Both keyboard-open layouts pass the native bounds checker. Enlarged navigation was checked on both cutout edges, including scroll access to Device and an open panel after return to portrait.

Two findings remain: initial empty-chat rotation switches navigation shells and loses editor focus/IME while preserving the draft; an enlarged drawer's retained scroll offset can partly clip its header/Close after return to portrait, though Close remains operable and destinations are reachable. JVM fixture passes do not override these native observations. Implementation and APK remain frozen for this audit; capture provenance and the [visual report](research/unslop-design-audit.md#rotation-both-cutout-edges-and-navigation-state) distinguish the accepted conversation behavior from these limitations. No TalkBack, VoiceOver or speech-runtime acceptance is implied.

## Chat Markdown regressions

`ChatMarkdownStreamingUiTest` exercises the production message bubble with a growing heading, strong emphasis and an incomplete code fence, then completion. A motion-enabled case splits a bold delimiter across updates and checks the rendered bold, italic, monospace and URL spans during streaming and after completion. It also replaces cumulative content to check that the old document is discarded, and verifies that a heading marker inside a code fence remains literal code. The incremental state receives only the newly appended suffix; a non-prefix replacement creates a fresh document. Live and finished output share the Markdown rendering path.

`liveRowResyncsAndHandsOffToTheSavedTextOnly` drives the production list through a corrected prefix, a later append, a stream assigned to another turn and the final saved reply. `growingListKeepsFormattedItemsAndInteractiveLinksThroughCompletion` checks a numbered list with bold text, inline code, a split delimiter, a link and a replacement. `ManageContextUseCaseTest` checks that the summary collector runs off the caller’s dispatcher, preserves the latest exchange and propagates cancellation. `ChatViewModelRetryTest` waits for the repository to start a reset before cancelling it.

`ChatMarkdownComponentsUiTest` checks wrapped table cells through text-layout overflow results, exact code copying including indentation, horizontal reachability of long code lines, and 48dp Copy targets at normal/enlarged text. Copy cases include nested list/quote fences, structural versus intentional indentation, tabs and LF/CRLF blank lines. A cumulative replacement resets the complete parser and renderer subtree together to discard cached AST offsets. Use known-valid fixtures to distinguish renderer defects from a model placing its entire answer inside a code fence.

```bash
./gradlew :app:composeApp:jvmTest --tests '*ChatMarkdownStreamingUiTest' --tests '*ChatMarkdownComponentsUiTest'
```

After component checks, capture the Android app with an actual formatted reply; fixture screenshots are controlled Compose output, not model-generation evidence. Readable code stays horizontally scrollable rather than silently rewriting its line breaks. No new syntax-highlighting dependency is introduced by this change.

For Android download permissions, run `./gradlew :app:composeApp:testAndroidHostTest --tests '*AndroidDownloadOwnershipTest'`. A detached activity must not consume the prompt. Multiple onboarding batches share one prompt per process, including after activity recreation.

## Offline speech verification

Run `./gradlew :buildSrc:test :app:composeApp:jvmTest --tests '*core.speech.*'` for tool discovery, Xcode archive argument order, balanced Whisper windows, cancellation, cleanup, playback duration and ordered PCM. The app suite also runs under `verifyProject`. Recheck the 400-token Kitten graph limit and the current lexicon bounds of 34 phones per entry and at most 12 more phones than spelling characters whenever the model bundle changes.

Use `./gradlew :app:androidApp:assembleDebug :app:androidApp:assembleBenchmark` and run the [Android journey and long-reply fixture](benchmarks.md#android-onboarding-setup-and-offline-journey). The fixture loads the host ONNX text environment before opening the speech sessions. On a Mac run `./gradlew :app:composeApp:linkDebugFrameworkIosSimulatorArm64`. Compilation does not exercise a physical microphone or speaker.
