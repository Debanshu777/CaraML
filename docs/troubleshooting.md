---
description: Fix common CaraML setup and inference problems: missing JDK or Android SDK, native libraries, Vulkan headers, model compatibility, and memory admission.
---

# Troubleshooting

## Gradle cannot find Java, the Android SDK, or a toolchain

Run `java -version` and `./gradlew --version`. Use a full JDK 21, not a JRE, and point `JAVA_HOME` to it. Gradle's daemon criteria may download its configured JetBrains JDK. Dependency and toolchain downloads need network access on the first run.

Set `ANDROID_HOME` or put `sdk.dir=/your/actual/sdk/path` in untracked `local.properties`. Install the versions in [Build and run](getting-started.md). An Android configuration error can appear during a desktop build because the full project includes Android modules.

If `checkDebugAarMetadata` reports a minimum compile SDK for Compose, install Android SDK Platform 37.2 alongside 37.0 and sync Gradle. Both app modules read the major and minor compile SDK from the catalog. This does not require a newer device.

## Android cannot find a bundled font

Keep `androidResources.enable = true` in the shared module’s Android target. Check the packaged APK for `assets/composeResources/` entries, including the Source Serif 4 and DM Sans files. Generated Kotlin accessors alone do not confirm the APK contains the font data.

## Image generation shows the illustrated sky

A projection can be absent when a model has no supported latent color mapping, a step completes between polls or the app is using an older native library. The final image can still succeed. Check the reported steps and wait for decoding. If the preview looks blocky, Soft effects can be disabled or native blur may be unavailable. The saved PNG is independent of the preview filter.

## Chat moves offscreen when the Android keyboard opens

Install a current build and check that the merged `MainActivity` manifest retains `android:windowSoftInputMode="adjustResize"`. The edge-to-edge Compose scaffold already reserves IME space; allowing native window panning can move controls above the status bar at large text sizes. Recheck at 320dp and 200% text with the keyboard fully open. See the [native keyboard capture check](development.md#native-chat-keyboard-bounds).

## Speech runtime preparation fails

If `prepareOnnxIosSimulatorArm64` or `prepareOnnxIosArm64` reports a missing package, allow HTTPS access to `api.nuget.org` and run the task once without `--offline`. For a hash mismatch, remove only the affected `.nupkg` in `build/onnx-apple-runtime` and retry. Keep certificate and checksum verification enabled. Each target produces its own headers and runtime for the speech bridge.

Speech native preparation is implemented as Gradle tasks and does not need Python. Android requires the configured NDK and CMake packages; iOS requires Xcode, CMake and Ninja. The tasks download only pinned archives, check SHA-256 before use, and can run offline after those archives and the Android ONNX Runtime AAR are cached. The separate plugin-onnx Apple runtime archive task still invokes its Python helper on iOS.

For Android, install NDK 28.2.13676358 and CMake 3.31.1 in the selected SDK. Run `./gradlew :plugin-speech:prepareAndroidSherpa` online once to populate the native source and dependency caches.

If the APK has duplicate ONNX libraries, ensure the speech and text plugins resolve the same Android runtime version. Only the JNI wrapper and a single shared ONNX Runtime are needed per ABI.

For `prepareSherpaIosSimulatorArm64` or `prepareSherpaIosArm64`, check Xcode selection and CMake/Ninja discovery. Pass `-PCMAKE_PATH=/absolute/path/to/cmake` and `-PNINJA_PATH=/absolute/path/to/ninja` for IDE environments with limited PATH. [Verification commands](development.md#offline-speech-verification)

If Xcode 16 reports `unknown architecture specification flag` followed by an archive path, put the file before the list of architectures. From the repository root, check the simulator output with `xcrun lipo app/composeApp/build/sherpa/iosSimulatorArm64/libcaraml_sherpa_apple.a -verify_arch arm64`. A nonzero exit still fails the build.

## Android exits while reading a reply aloud

If Logcat reports `/bert/Expand`, `invalid expand shape`, and `OfflineTts.generate`, update the app and retry the same reply with the installed Kitten voice. Earlier builds could send a long reply to Kitten in a single call. The current build splits it before native synthesis. [Speech model limits](models.md#android-and-ios-onboarding-models)

## Native source files are missing

From the repository root, run:

```bash
git submodule update --init
git submodule status
```

Keep the pinned upstream commits. CaraML applies patches to a build-owned copy; editing the checked-in submodules is not the normal patch workflow.

## The first Vulkan prompt is slower

Android compiles shader variants on demand. A new backend build, a different shader recipe or cache eviction can trigger compilation again. Compilation is local and does not require a model download. Compare [first use and process restarts](benchmarks.md#vulkan-graph-replay-and-shader-reuse) separately. The app keeps running if the private code cache is unavailable.

## Vulkan headers or shader compiler are missing

Install the pinned NDK and Vulkan/SPIR-V headers from the [setup guide](getting-started.md). If the native build cannot download Shaderc sources, pass `-PcaramlShadercSourceDir=/absolute/path/to/shaderc`. Use Shaderc v2026.4 with its matching third-party sources and glslang 16.6.0 or later. A host `glslc` executable cannot replace the target compiler. For a CPU build, use:

```bash
./gradlew :app:androidApp:assembleDebug -PcaramlAndroidBackend=cpu
```

The optional ONNX WebGPU build has separate requirements; leave it disabled for the standard app.

## Desktop reports an unsatisfied native link

Launch with `./gradlew :app:desktopApp:run` so native compilation and library paths are configured. If you changed JNI packages, rebuild the Kotlin bridge and native code together. For a packaged desktop app, run `./gradlew :app:desktopApp:nativeRuntimeInstalledImageSmoke` and check that its resources contain the selected runtime libraries. The optional `caraml.native.lib.dir` SDK override is authoritative; an invalid override fails instead of loading a different installed library. Report the exact missing library and platform rather than copying unrelated binaries into the app.

## Windows native runtime crashes in msvcp140.dll

An installer can build successfully while the installed-image smoke crashes during native initialization. Newer MSVC headers can construct mutexes that an older `msvcp140.dll`, already loaded by the JVM, cannot lock. Microsoft documents this [mutex compatibility issue and its compatibility definition](https://github.com/microsoft/STL/issues/4730). Desktop MSVC builds define `_DISABLE_CONSTEXPR_MUTEX_CONSTRUCTOR` before adding the native engines and their dependencies so mutex initialization uses the loaded runtime.

Rebuild with `./gradlew :app:desktopApp:nativeRuntimeInstalledImageSmoke`. Its phase messages identify the engine operation in progress. Fatal JVM reports are written under `app/desktopApp/build/verification/relocated-native-runtime/hs_err_pid*.log`; desktop CI prints them in the **Report native JVM crashes** step after a failure. Inspect the native stack and loaded DLL paths before attributing another access violation to the same cause. This workaround addresses mutex initialization; it does not establish general compatibility with arbitrary older C++ runtimes or validate real-model inference.

## A downloaded model will not load

Check the exact architecture, quantization, complete shard/component set, and [supported formats](models.md). A file extension or successful download is not proof of compatibility. ONNX bundles must contain matching graph, tokenizer, configuration, and external data.

If admission reports insufficient memory, try a smaller model or shorter context and stop other memory-intensive apps. Storage capacity and available working memory are different. Do not bypass admission checks to force a large model onto the device.

## Onboarding setup needs attention

If **Dictate** or **Read aloud** is missing, open **Settings → Voice & dictation** and select that option. Wait until its row says **Ready**. Chat works independently.

If an onboarding row is waiting for a connection, reconnect the device so the platform can schedule its transfer. Free storage before retrying a failed space check. Return to **Settings → Voice & dictation** after deleting model files or interrupting installation. Repair reinstalls the affected capability. Older installations can install the current Whisper ONNX dictation bundle from that screen. Grant microphone access in the platform's app settings if Dictate reports that permission was denied. [Android and iOS onboarding setup](getting-started.md#android-and-ios-onboarding-setup)

An older iOS build could finish downloading an onboarding file and then mark it `SECURE_PATH` while importing it. Install the current build before retrying. The importer anchors storage at the Foundation Documents directory and validates each model-storage child without following symlinks; the latest iPhone 13 check showed aggregate Ready in Settings; final per-row readiness and the Start chatting handoff remain to be verified.

## A long answer paused when the ring filled

Tap the [context ring](demo.md#understand-the-two-token-counts) beside Stop to see how much of the current window the model has used. **Making room…** means CaraML is rebuilding the window with short excerpts. The same reply resumes automatically up to twice. You can still stop it.

If **Continue** appears, use it to ask for the next part. Include any exact facts or constraints the model needs again. A smaller working window can leave out older details even though the chat still shows them. The token count below the answer covers the whole reply and can exceed the size of one window.

## A text chat is missing from history

Open the sidebar and choose **All chats** beside Settings. Clear the search field to see pinned and recent entries. Search matches a literal substring in the title, summary, tags or visible messages. For non-ASCII text, use the same capitalization.

Check the Chat header for **Incognito**. Incognito chats, drafts and unfinished turns are excluded. The update preserves existing saved text history. Older builds did not save image or video conversations, so those sessions cannot be restored from the database. A branch first appears after its edited turn ends. If a write reports a local storage problem, keep the current chat open, free space and choose **Retry save**. The next completed turn also retries pending messages. Switching away can lose the unsaved text. Clearing app data removes the local library. A branch retains its own copy of earlier turns when the parent is deleted.

## A saved conversation is missing from the graph

The [graph overview](demo.md#knowledge-graph) shows up to 96 pinned and recent conversations. Find older entries in **All chats** and choose **View connections**. Upgrading a large library can delay the first result while CaraML builds local metadata. If two chats have no obvious link, add a common tag with **Edit chat**. The graph indexes the first 16 distinct tags per chat.

## A follow-up did not use a saved fact

Ask in a regular text chat and include the same project or subject name and a few distinctive words from the original. A short paraphrase, an unanswered question without a factual statement, limited context space or a slow lookup can leave the message without a source. Try adding a precise summary to the original chat. Incognito skips the lookup. Use **Source chat** to verify any fact before relying on it.

## Browsing or downloads fail while chat still works

Local inference and Hub access are separate. Check connectivity, gated-model access, token validity, and the repository's current revision. A fully downloaded supported model can run without Hub access.

## The CPU repack verification fails

Run `./gradlew :nativeEngine:testCpuRepackEquivalence` to isolate this check. It builds a small CMake project under `nativeEngine/build/cpu-repack/release` and uses CTest to run all 6,532 comparisons. Check that the pinned submodule is present and that `cmake` and `ctest` are on PATH or set `CMAKE_PATH` and `CTEST_PATH`. If a managed device blocks an executable, follow the device’s approval process. The test requires no model download.

## Android C++ study stops before reporting timings

For `android inference`, use the offline `.cppstudyprod` APK and, for `candidate:` profiles, `.cppstudytune`. The host reads generation counters from the trial PID. A missing profile or mismatched token count invalidates a capture. The driver waits for thermal status zero and battery temperature at most 37 °C. Capture Android graphics memory with `--diagnostic` and compare the delayed samples before drawing conclusions about a leak.

Check both isolated package IDs, APK and GGUF hashes and keep the dedicated phone unlocked with the study activity in front. Confirm that the requested GPU path can actually offload. Let the device cool before retrying a thermally rejected run. Keep the incomplete file for diagnosis and use a new output path. The [benchmark protocol](benchmarks.md#android-c-runner-comparison) describes the checks.

## Report a reproducible issue

Use the [bug report form](https://github.com/Debanshu777/CaraML/issues/new?template=bug_report.yml). Include your commit, device/OS, build command, exact model/revision, expected behavior, actual behavior, and redacted logs. Never include access tokens or private prompts.

## Model Hub avatars or catalog pages fail

An author initial is the normal fallback when an avatar is missing, loading or cannot be fetched. Avatar hosts can differ from the Hugging Face API host, so successful model search does not guarantee image access. SVG support is supplied by the shared Coil dependency.

If an appended catalog page fails, retry that page. Changing search or filters, or refreshing, starts at page zero. The client rejects inconsistent page metadata and page-size changes within a continuation; a fresh query can recover after the upstream catalog changes. Server match counts can exceed the 256 repositories loaded in one query and do not indicate how many models have been assessed for your device.

## Native submodule HTTPS allowlist

If `verifyProject` reports that a submodule origin is not the allowlisted public HTTPS remote, compare `git config --get remote.origin.url` with `git remote get-url origin` inside that submodule. A personal `url.*.insteadOf` rule can rewrite a correctly stored HTTPS URL to SSH. Inspect its source with `git config --show-origin --get-regexp 'url\..*\.insteadof'`.

For this checkout, an exact repository-specific exception takes precedence over a broader GitHub rewrite without changing your global preferences:

```bash
git -C libraries/llama.cpp config --local url.https://github.com/ggerganov/llama.cpp.git.insteadOf https://github.com/ggerganov/llama.cpp.git
git -C libraries/stable-diffusion.cpp config --local url.https://github.com/leejet/stable-diffusion.cpp.git.insteadOf https://github.com/leejet/stable-diffusion.cpp.git
./gradlew verifyProject
```

These are local Git configuration changes, not tracked source changes. The pin checker still validates the original allowlisted HTTPS remotes, commits and clean submodule trees.

## A model card is missing or an image does not load

README loading is separate from model files. Open Model card and use Retry after a transient failure. Private/gated cards can require access on Hugging Face, and documents over 256 KiB are not rendered in the app. The linked model title still opens the publisher page. Images need network access and valid HTTP(S) sources; unsupported HTML widgets or embedded media may require the publisher page. Relative README links and images use the model’s pinned revision, which may differ from the repository’s current main branch.

## Legacy download queue after an upgrade

Download database versions 1 and 2 migrate without deleting task records or byte checkpoints. Mutable older tasks with unscoped destinations or missing evidence become terminal secure-path failures; start a new download to obtain current immutable metadata. Records that fail current identity validation are retained but excluded from the active queue. Completed historical rows stay stored with their original status. An unsupported database version fails to open instead of resetting the queue. Preserve the database when reporting an upgrade failure.

## JVM tests with a non-default native profile

App JVM tests obtain their native library directory from `:nativeEngine`’s `desktopArtifactFs` output. Keep `caramlNativeEngines` and `caramlDesktopBackend` on the same Gradle invocation as the test task; do not copy a default-profile library into a profile directory. The producer verifies the resolved library before tests start.

## Website shows a plain homepage or missing assets

Use the [combined build](maintaining-docs.md#validate-before-publishing). Run the Next.js build first so MkDocs can include the current export. Preview `build/site/` with `python tools/docs/preview_site.py` at the printed `/CaraML/` URL. The standalone Next output lacks the guides and the shared media. If local guide links fail in development, check that the Python environment is active and port 8766 is available.
