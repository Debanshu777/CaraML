---
description: Build CaraML on Android, macOS, Linux, or iOS. Set up native engines, download a model, start local chat, and generate your first image with Stable Diffusion.
---

# Build and run CaraML

Start from source: CaraML does not currently publish ready-to-install releases or a standalone Maven SDK. Check the [license](licensing.md) before commercial use.

For the separate website, use the [Next.js and documentation setup](maintaining-docs.md#local-preview). Building the native app does not require Node.

## 1. Get the source

```bash
git clone https://github.com/Debanshu777/CaraML.git
cd CaraML
git submodule update --init
```

Initialize the two **top-level** native submodules at their pinned commits. Recursive initialization is unnecessary; optional nested upstream dependencies are outside CaraML's build graph. Do not update the engines to their latest branches to fix a build.

## 2. Install the tools

| Tool | Requirement |
| --- | --- |
| Java | Full JDK 21 with JNI headers; set `JAVA_HOME` to the JDK |
| Python | Not required for speech preparation. The existing plugin-onnx Apple runtime archive task uses Python 3 on iOS builds. |
| Android SDK | Platform **37.2** for the app and **37.0** for the other Android modules. Target SDK 36 and minimum device API 28 |
| Android NDK | **28.1.13356709** for chat and image generation, **28.2.13676358** for speech |
| Android CMake | **3.31.1** |
| Desktop native tools | CMake 3.22.1 or newer with CTest and a C/C++ compiler. macOS needs Xcode command-line tools. The standalone CPU repack regression also uses Git and Python 3. |
| iOS | macOS, full Xcode with an SDK supporting the configured iOS 17.2 deployment target, CMake and Ninja; Apple Silicon simulator or arm64 device |

The Gradle wrapper supplies Gradle. [The version catalog](https://github.com/Debanshu777/CaraML/blob/main/gradle/libs.versions.toml) and [native build configuration](https://github.com/Debanshu777/CaraML/blob/main/nativeEngine/build.gradle.kts) are authoritative when versions change.

Desktop and iOS resolve [ShaderX](https://github.com/Debanshu777/ShaderX) from Maven Central for chat preview blur. Android uses platform effects to preserve API 28 support. Desktop and iOS share the chat background shader adapter in `app/composeApp/src/skiaMain/kotlin`. Gradle includes it automatically. A local ShaderX checkout and a separate preview decoder are unnecessary. Rebuild the native diffusion library alongside the app to enable live projections.

The full Gradle build configures Android modules even when running desktop. Set `ANDROID_HOME` or create an untracked `local.properties` containing your actual `sdk.dir`. The [portable SDK test path](development.md#test-without-native-engines) avoids app/native producer configuration.

Install the Android packages with Android Studio's SDK Manager, or with `sdkmanager` on your PATH:

```bash
sdkmanager "platforms;android-37.0" "platforms;android-37.2" "platform-tools" "ndk;28.1.13356709" "ndk;28.2.13676358" "cmake;3.31.1"
sdkmanager --licenses
```

## 3. Choose a platform

### Desktop: macOS or Linux

```bash
./gradlew :app:desktopApp:run
```

Desktop distributions stage the selected native profile’s runtime libraries beside the application jars. JNI and backend discovery use the installed resources directory, so the app does not need the source checkout. Run `./gradlew :app:desktopApp:nativeRuntimeInstalledImageSmoke` after packaging changes; it exercises the relocated filesystem and inference bridges without a model.

Windows MSVC builds apply the Microsoft STL mutex-constructor compatibility definition to the entire desktop native graph, including engine dependencies, because the host JVM can load an older C++ runtime. See [Windows crash troubleshooting](troubleshooting.md#windows-native-runtime-crashes-in-msvcp140dll).

The `run` task builds the required native engines automatically. The first build downloads dependencies and compiles C++; subsequent runs reuse build outputs. macOS uses Metal; Linux's documented path uses CPU. Windows distribution tasks exist but still need release validation.

To build native code separately for diagnostics:

```bash
./gradlew :nativeEngine:compileLlamaRunnerDesktop
```

### Android

For a first build without Vulkan header setup:

```bash
./gradlew :app:androidApp:assembleDebug -PcaramlAndroidBackend=cpu
adb install -r app/androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

Use a connected Android device with USB debugging enabled, or an emulator. Physical hardware is needed for meaningful inference performance measurements.

Gradle compiles the pinned speech JNI library with Android SDK CMake and the speech NDK. The first build downloads the source and wrapper. Install Vulkan and SPIR-V headers for the default Vulkan backend.

```bash
# macOS
brew install vulkan-headers spirv-headers

# Debian/Ubuntu
sudo apt-get install libvulkan-dev spirv-headers

# Build with the default backend
./gradlew :app:androidApp:assembleDebug
```

The first Vulkan build fetches SHA-256-pinned Shaderc, glslang, SPIRV-Tools and SPIRV-Headers sources. The app compiles requested variants on the device without downloading anything. The Android launcher can reuse up to 32 MiB of compiled shaders in its private code cache across processes. The first run after eviction or a native build change may recompile shaders. To supply those sources locally, use `-PcaramlShadercSourceDir=/absolute/path/to/shaderc` with a populated Shaderc v2026.4 checkout. CPU remains a runtime option. Vulkan support and benefit depend on the model and device. See [native build details](https://github.com/Debanshu777/CaraML/blob/main/nativeEngine/README.md).

#### Android and iOS onboarding setup

A fresh Android or iOS install opens **Set up local AI**. The default is **209.2 MiB** for LFM2.5 350M QAD chat. At a steady 10 Mbit/s that transfer takes about 2 minutes 55 seconds before network overhead and verification. Choose **Dictation** (+98.8 MiB) or **Read aloud** (+35.8 MiB) independently. Both start unchecked. The button shows the selected download size. [Compare storage requirements](models.md#android-and-ios-onboarding-models) and [Pixel 9 results](benchmarks.md#small-chat-models-on-pixel-9).

Gradle builds sherpa-onnx for the selected target. Android shares the text plugin’s ONNX Runtime. iOS uses the same Apple runtime archive as text inference and requires Xcode, CMake, Ninja, curl and Python 3. Run the first Apple build online so Gradle can cache the pinned Microsoft.ML.OnnxRuntime package from NuGet. A cached CocoaPods zip alone cannot supply this build. [Speech checks](development.md#offline-speech-verification)

For iOS IDE builds, set `-PCMAKE_PATH` and `-PNINJA_PATH` to absolute executable paths if automatic discovery fails. [Speech build recovery](troubleshooting.md#speech-runtime-preparation-fails)

Choose **Install models** to download your selection or **Maybe later** to skip it. On Android, notification permission is optional and the download queue asks at most once per app process. During installation, **Continue later** leaves the queue running. If a restart pauses the download, choose **Resume setup**. The queue keeps your choices until it finishes. Open **Settings → Voice & dictation** to resume setup or manage verified models. Your existing chat model selection is kept when it remains available. Choose **Start chatting** as soon as chat is ready. Speech controls appear as each corresponding download verifies. **Dictate** records an utterance and adds the final transcript to the draft. **Cancel** discards the transcript and lets the current decode finish in the background. **Read aloud** plays a completed assistant reply with the local English voice. [Supported models and platform limits](models.md#android-and-ios-onboarding-models)

### iOS

Open `app/iosApp/iosApp.xcodeproj` in Xcode. Select the scheme for the `iosApp` target and an arm64 simulator or device. Scheme names can differ in an existing checkout; `xcodebuild -list -project app/iosApp/iosApp.xcodeproj` lists them. For a physical device, select your own signing team. The Xcode build phase invokes the root Gradle wrapper and embeds the `ComposeApp` framework.

For separate native build diagnostics:

```bash
./gradlew :nativeEngine:mergeLlamaRunnerStaticIosArm64
./gradlew :nativeEngine:mergeLlamaRunnerStaticIosSimulatorArm64
```

Intel iOS simulators are not configured. The Kotlin framework and Xcode target use iOS 17.2 as the deployment minimum. Use an Xcode SDK that can build it. Gradle checks each speech archive for arm64 with Xcode’s `lipo`.

The optional [Android C++ study](benchmarks.md#android-c-runner-comparison) requires Python 3.11+, ADB, `aapt2`, a local GGUF and a dedicated arm64 device. Its Gradle init script is specific to the isolated benchmark. The original comparison uses separate reference and production test APKs. The [inference protocol](benchmarks.md#pixel-9-inference-speed-and-vulkan-memory) also supports a separate candidate package. Only its dedicated build enables experimental native code. Build the app normally for everyday use.

## 4. Have your first conversation

1. Open **Models** from the navigation menu.
2. Find a small **instruct** model in GGUF format. A small quantized model is a useful first smoke test; consult [model selection](models.md).
3. Inspect the exact files and size, then download. Track progress in **Downloads** in the Models app bar. Open the completed model from Downloads to return to its chat or generation workspace.
4. Open **Chat**, select the downloaded model, and enter a short prompt such as `Give me three names for a robot gardener.`
5. Use **Stop** to cancel a response. After download, local inference does not need a cloud service.

Model file size is not the same as working memory. If loading is refused, start with a smaller model or context; the [troubleshooting guide](troubleshooting.md) explains common failures.

Regular chats save on this device. Choose **All chats** in the sidebar to search your history or open the [knowledge graph](demo.md#knowledge-graph). Select a topic to see full conversation titles. The bundled Room module builds the graph locally without an extra model. For a temporary conversation, enable **Incognito** before sending a message.

## 5. Generate an image

1. In **Models**, open **Filters**, select **Image**, and apply the filter.
2. Search for **SD-Turbo**. The **Green-Sky/SD-Turbo-GGUF** entry provides self-contained GGUF checkpoints for stable-diffusion.cpp.
3. Review device fit, scroll through the variants, and select the recommended assessed file. Wait for the download and verification to finish.
4. Open **Images** from the navigation menu. Once the model loads, enter a prompt such as `A tiny blue robot watering flowers in a sunny garden, clay art, soft lighting` and generate.

Image models need additional memory for sampling and image decoding. A downloaded file can still exceed the device's current memory budget; use the app's assessment and [model compatibility guide](models.md). The [demo](demo.md) shows a real Pixel capture, while the [benchmark overview](benchmarks.md) links to measured diffusion workloads.

## Avatar image dependencies

The shared app uses Coil Compose, SVG decoding and Ktor networking for Model Hub author avatars. Gradle resolves these from the version catalog; no image service token or extra platform setup is required. Android, iOS and desktop use their existing OkHttp, Darwin and CIO transport families.

## Markdown rendering dependencies

Chat and model cards share the multiplatform Markdown renderer. The model-card reader adds the matching Coil3 adapter for images; both versions are pinned in `gradle/libs.versions.toml`. Gradle resolves these dependencies normally on Android, iOS, and JVM. There is no separate WebView or document-rendering setup.

## Shared Java implementations and native test profiles

Android and JVM compile the same Java-compatible download and engine-bridge sources from `src/javaMain/kotlin`; their HTTP factories and native library loaders remain platform-specific. Kotlin supplies the standard library through its plugin. Discovery uses bounded manual JSON decoding, without a content-negotiation dependency. These are build/source simplifications and require no new setup.

App JVM tests resolve `artifact_fs` from the selected native producer profile. For a CPU desktop check, use `./gradlew :app:composeApp:jvmTest -PcaramlDesktopBackend=cpu`; a prior default/Metal build is not required.
