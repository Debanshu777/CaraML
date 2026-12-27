# CaraML application

All CaraML application code lives here. Reusable SDK modules and the native build
producer remain at the repository root.

## Mobile setup and performance

The two app modules compile against Android SDK 37.2. Install both Android platforms listed in the [setup guide](../docs/getting-started.md) for the app and its libraries. Device support and the target SDK are unchanged.

Mobile setup starts with **LFM2.5 350M QAD Q4_0** (209.2 MiB). Dictation and read-aloud start unchecked. With both options the transfer is **343.8 MiB** and model files occupy about **376.1 MiB** after preparing the English voice. The app and temporary files require additional space.

Android Vulkan builds can use up to 32 MiB of additional private code cache for compiled shaders. Android may evict it. The next use of a missing shader recompiles it locally. Clearing this directory does not remove models or chats.

For scale, the [December 24 Android benchmark APK](../benchmarks/android/results/pixel9-onboarding-2026-12-24.json) was **147.4 MiB** with arm64 and x86_64 libraries. APK size depends on the build and CPU targets.

[Download and storage breakdown](../docs/models.md#android-and-ios-onboarding-models) · [Pixel 9 response time, memory and sample answers](../docs/benchmarks.md#small-chat-models-on-pixel-9) · [Android benchmark procedure](../benchmarks/android/README.md#small-chat-models-on-pixel-9)

## Application structure

```text
app/
├── composeApp/   Shared Compose UI, app logic and platform implementations (KMP)
├── androidApp/   Android launcher and APK packaging
├── desktopApp/   JVM launcher, hot reload and desktop distributions
└── iosApp/       Swift/Xcode host for the ComposeApp framework
```

This follows the [recommended Compose Multiplatform structure](https://kotlinlang.org/docs/multiplatform/multiplatform-project-recommended-structure.html):
platform launchers consume shared code. All targets share UI and app logic, so
`composeApp` holds both. Its `androidMain`, `iosMain` and `jvmMain` source sets
retain the platform implementations required by common `expect` declarations.
There is no additional `sharedLogic`/`sharedUI` split.

Gradle paths are `:app:composeApp`, `:app:androidApp` and `:app:desktopApp`.
`:app` is only a grouping project; it has no build script or runtime artifact.
`iosApp` remains an Xcode project. The Android launcher stays separate because
AGP 9 requires the Android application and KMP library plugins in different modules.

Run these commands from the repository root:

```bash
./gradlew :app:androidApp:assembleDebug
./gradlew :app:desktopApp:run
./gradlew :app:desktopApp:packageDistributionForCurrentOS
./gradlew :app:desktopApp:nativeRuntimeInstalledImageSmoke
./gradlew :app:composeApp:jvmTest
./gradlew verifyProject
```

For iOS, open `app/iosApp/iosApp.xcodeproj`. Its build phase runs the root Gradle
wrapper and `:app:composeApp:embedAndSignAppleFrameworkForXcode`. The framework name
remains `ComposeApp`, so Swift imports do not change.

The SVG icon generator is `app/composeApp/tools/generate_app_icons.py` and works
from any working directory. Application IDs and persisted identities are
unchanged. Package conventions are documented in [the root README](../README.md#package-conventions).

The Android launcher pairs edge-to-edge rendering with `android:windowSoftInputMode="adjustResize"`; the shared scaffold owns IME padding. Keep this explicit so native window panning cannot move chat controls behind the status bar. `MainActivity` handles orientation/screen-size configuration changes directly; Compose reflows without replacing the activity. Existing-conversation editing retains its input session; initial empty-chat rotation can still lose focus/IME when the navigation shell changes. Saved-state restoration covers ordinary draft recreation. Temporary text drafts and pending dictation stay in memory and are not restored after process death.

The shared chat toolbar keeps model selection, speech and Send together. Enlarged text and recording use a model icon with its full name in the picker and accessibility label. Actions retain 48dp targets. Source Serif 4 distinguishes replies from the DM Sans prompt. Tap a live or completed reply’s count to see tokens and measured speed across the chat column. While the model writes, the toolbar reserves the model and microphone space for context usage. When the model reports a limit, tap the ring beside Stop to see used and total tokens on the same line.

The [debug chat fixture](../docs/development.md#composer-and-reply-control-regressions) supplies sample statistics for `writing`, `completed` and two repeated `no-answer` turns. Real conversation history keeps the visible answer and outcome. Thoughts and statistics stay in the running session. The Android scroll benchmark also feeds updates through the production stream interface.

## Recent Changes

- Chat keeps the partial answer visible and automatically resumes after making room for more text. The context ring shows the current window and the token count spans the whole reply. See the [Pixel measurements](../docs/benchmarks.md#automatic-reply-continuation).

- The sidebar lists Chat, Images, Videos and Models once. **All chats** stays beside Settings even when **Recent chats** is collapsed. Search there or open the [knowledge graph](../docs/demo.md#knowledge-graph), choose a topic and scroll the connected titles. Back restores the overview. The [composer](../docs/demo.md#composer-and-reply-controls) expands for editing and keeps reply actions in the writing row.

- Sidebar history reopens saved conversations in Chat, Images or Videos. The creation action follows the current mode. Settings includes **Your device** and **Voice & dictation**. The frosted Chat bar includes Incognito and hides the setup shortcut once both speech models are ready. A model can load with safer settings automatically.

- Chat history supports keyboard editing and retrying a failed save. Context restoration retries a shorter excerpt when a model rejects the original. Queued model visits respect a successful history clear.

- Chat records model selection once. Image and video requests read defaults for the selected model when generation starts. Model Hub shares one filter action and one download error handler. See [state and ownership](../docs/architecture.md#state-and-ownership).
- The compact menu holds the page preview steady as it closes. Touch keeps a dismissed keyboard closed. Keyboard navigation restores focus on the same destination. See the [Android profile comparison](../docs/benchmarks.md#compact-drawer-handoff).

- Setup explains each download. Models can hide oversized results and copy a repository ID from details. Device links to Downloads, which now offers **Select** alongside long press. The Settings header jumps to available sections.

- Chat, Images and Videos have distinct greetings and illustrated starters. Shuffle changes the choices locally. Prompts wrap above the portrait keyboard. Change idea is available until the first edit. With a chat model ready, optional setup moves to the header.
- The [shared design guide](../DESIGN.md) covers all app destinations. Setup groups the three models, Downloads totals known file sizes for the displayed rows, and Device shows used storage. Settings previews the active theme colors. Outside the creative workspace the background animation settles after entry.
- The Android app supplies a private, evictable Vulkan shader directory to both native engines. Cache misses fall back to local compilation.
- A new native engine identity separates load and performance history for the updated chat and image engines. Installed models and conversations remain available.
- Added a [size and performance guide](#mobile-setup-and-performance) for choosing between the onboarding pack and a separate chat model.
- [First-run setup](../docs/getting-started.md#android-and-ios-onboarding-setup) offers LFM2.5 chat with independently selectable speech downloads. Android asks about notifications once per process and continues if you decline.
- Android and iOS use sherpa-onnx directly for [dictation and read-aloud](../docs/architecture.md#onboarding-setup-and-speech). iOS also verifies the pinned chat model before repairing an outdated container path.
- [Chat](../docs/demo.md#composer-and-reply-controls) renders Markdown as replies arrive and keeps the microphone, model picker and Send together. Downloads retains publisher names to distinguish similar models.

- The desktop installed-image smoke reports filesystem and engine lifecycle phases. CI prints fatal JVM reports after a failure, preserving native frames and loaded-library paths for Windows runtime diagnosis.

- Download commands persist intent before waiting for iOS restoration outside the lifecycle lock; scheduling then rechecks that intent. Reopened details refresh local installation evidence while retaining metadata, files, and the prepared README. Removed unused DAO methods and test-only Model Hub layout indirection.

- Recent model history stores compact display snapshots, migrates existing visits, and records independently of model file loading. Models reuses the root settings ViewModel. Download controls look up the exact persisted batch, and incomplete cancellation cleanup stays visible with a retry action. Unused Model Hub toolbar, summary, context, sheet, and navigation wrappers were removed; UI coverage exercises current filters, device information, rows, and navigation.

- Desktop distributions carry the selected native runtime and use installed resource paths; `nativeRuntimeInstalledImageSmoke` verifies both inference bridges and artifact storage from relocated jars/resources. Shared app fixes preserve download upgrades, remove same-repository ONNX companions safely, and avoid routine payload hashing for count badges. Model-card normalization uses common Kotlin string editing so it compiles on iOS.

- Shared model monograms and author avatars expose a `size: Dp` parameter with a 36 dp default; see [component sizing](../docs/development.md#model-hub-migration-checks).

- Model details adds a full Model card tab with images, wrapping tables, and revision-aware relative links. Three swipeable text tabs retain the complete overview and pin below the top bar while scrolling. Switching pinned tabs opens the selected section at its beginning. The header shares search’s frosting and reveals the model name when the expanded title scrolls out of view. Technical facts remain grouped. Screen recreation reuses active requests and loaded data, and tab/scroll state survives changes between compact, rail, and sidebar navigation; the ViewModel prepares Markdown once per fetched document for reuse across tab changes. README retry remains independent of downloads. See the [model details guide](../docs/models.md#model-details).

- Models opens directly to search. The separate Downloads page is available from the Models app bar and Settings, and opens installed models in their matching workspace.
- Unified Model search and Downloads rendering in `ModelRow`, with pure presentation-state mappers and shared selection, repair, recommendation and avatar behavior.

- Model row dividers start at the title column, after the avatar, and extend through the list’s trailing gutter to the content-pane edge.

- Model rows show compatibility as a tinted icon-and-text tag alongside metrics, wrapping as needed. Details share the same green/amber/red/neutral verdict styling.

- Model rows use accessible status icons and task tags; details retain matching icons with explanatory text.

- Added offline `ModelHubCard` previews for light/dark themes and narrow screens at 200% text size, including metrics, repair and selection states.

- Model search and Downloads share one compact row layout with icon metrics, secondary author/filename text and subtle dividers. Tap a supported row to open it; Downloads retains selection, readiness and “Finish setup” actions without a redundant “Use model” button.

- Language-model discovery now uses server page/count metadata and author avatars, preserving query cancellation, append retries and bounded recommendation assessment.

- Downloaded models open the matching workspace. Chat reconciles removed selections, Model Hub gives the newest detail request ownership, and settings edits merge against persisted values. Cancelled media writes free their cache space, and failed file-list or download commands can be retried.
- Fixed ONNX resident-session fixtures to use the production owner/model directory layout across desktop hosts; JVM failures now print full assertions.
- Added SD-Turbo GGUF discovery, fixed nested-checkpoint installation, and kept image/video models visible alongside frequently used chat models.
- Added [platform setup](../docs/getting-started.md), [contribution guidance](../CONTRIBUTING.md), and a [real-device demo](../docs/demo.md).
- Added Android Vulkan diffusion instrumentation and five-model measurements; see [results and limits](../benchmarks/diffusion/README.md).
- Added Android/JVM/iOS ONNX text support, resident-session reuse, and [device comparisons](../benchmarks/onnx/README.md).
- Added startup, scrolling, model-load, and reselection benchmarks; see the [Android performance report](../benchmarks/android/README.md).
