# CaraML application

All CaraML application code lives here. Reusable SDK modules and the native build
producer remain at the repository root.

## Explore the app

[Set up local inference](../docs/getting-started.md#android-and-ios-onboarding-setup) · [Tour the current screens](../docs/demo.md) · [Recreate the screenshots](../docs/maintaining-docs.md#refresh-the-app-tour)

Choose Chat, Images or Videos from the sidebar. **Recent chats** reopens saved conversations in their original mode. **All chats** beside Settings opens search, editing, deletion and the [knowledge graph](../docs/demo.md#knowledge-graph). Regular conversations save locally. An Incognito chat stays out of history and cross-chat recall.

Open **Settings → Your device** to check storage, **Voice & dictation** for speech models and **Privacy & inference** for recent model views and performance data.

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

- JVM transfer tests synchronize the local server with download progress to exercise interruption and resume on slow runners.
- Chat protects drafts when branching and keeps source links on partial answers. Backgrounding cancels pending dictation. After the idle grace period, newly installed models wait for the app to return.
- Model suggestions explain assessed memory and storage limits. A cancelled bundle can be installed again after cleanup.
- The [app tour](../docs/demo.md#homepage-previews) pairs a Pixel 9 chat with image generation and graph previews from the shared Compose UI. The graph capture uses sample conversations.
- The latest restored reply remains visible while preceding Markdown rows finish loading, including at 200% text size.
- Chat automatically resumes a partial answer after making room for more text, up to twice. The context ring shows the current window and the token count spans the reply. See the [Pixel measurements](../docs/benchmarks.md#automatic-reply-continuation).
- The Room migration preserves earlier text chats. The [Room graph module](../room-graph/README.md) stores relationships alongside saved history.
