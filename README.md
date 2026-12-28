<p align="center">
  <a href="docs/assets/readme-banner.png"><img src="docs/assets/readme-banner.webp" alt="CaraML — on-device AI with Kotlin Multiplatform. Blue-flower masthead." width="100%"></a>
</p>

<p align="center">
  <strong>Chat, search your saved conversations and create images on your own device.<br>
  Built with Kotlin Multiplatform for Android, iOS, and desktop.</strong>
</p>

<p align="center">
  <a href="https://kotlinlang.org/multiplatform/"><img src="https://img.shields.io/badge/Kotlin-Multiplatform-245edb?style=flat&amp;logo=kotlin&amp;logoColor=white" alt="Kotlin Multiplatform"></a>
  <a href="#platforms"><img src="https://img.shields.io/badge/platforms-Android%20%C2%B7%20iOS%20%C2%B7%20Desktop-245edb?style=flat" alt="Platforms: Android, iOS, desktop"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-PolyForm%20Noncommercial-245edb?style=flat" alt="License: PolyForm Noncommercial"></a>
</p>

<p align="center">
  <a href="https://debanshu777.github.io/CaraML/"><strong>Website</strong></a> &nbsp;·&nbsp;
  <a href="https://debanshu777.github.io/CaraML/docs/"><strong>Documentation</strong></a> &nbsp;·&nbsp;
  <a href="#download-size-and-performance"><strong>Size and speed</strong></a> &nbsp;·&nbsp;
  <a href="#get-started"><strong>Get started</strong></a> &nbsp;·&nbsp;
  <a href="#see-it-in-action"><strong>App tour</strong></a> &nbsp;·&nbsp;
  <a href="CONTRIBUTING.md"><strong>Contribute</strong></a>
</p>

## See it in action

[Watch the 19-second tour](docs/assets/caraml-tour.mp4) · [Transcript and capture notes](docs/demo.md#video-walkthrough) · [Compare mobile download sizes](https://debanshu777.github.io/CaraML/#voice)

<p align="center">
  <a href="docs/assets/screenshots/chat-ribbon-welcome.png"><img src="docs/assets/screenshots/chat-ribbon-welcome.png" width="24%" alt="Dark Chat screen with a message field, Incognito switch and three starter ideas"></a>
  <a href="docs/assets/screenshots/chat-markdown.png"><img src="docs/assets/screenshots/chat-markdown.png" width="24%" alt="A formatted answer with a heading, GLSL code and copy controls"></a>
  <a href="docs/assets/screenshots/all-chats.png"><img src="docs/assets/screenshots/all-chats.png" width="24%" alt="All chats with search, a pinned conversation and saved image and video entries"></a>
  <a href="docs/assets/screenshots/graph-phone.png"><img src="docs/assets/screenshots/graph-phone.png" width="24%" alt="Knowledge graph with four topics, chat counts and a list view button"></a>
</p>

**Start a chat → Read a reply → Find it in All chats → Explore related topics**

These are the shared Compose screens with sample conversations. Select any image to see it at full size. [Tour the current interface](docs/demo.md) · [Try a follow-up across two chats](docs/demo.md#try-a-follow-up-in-a-different-chat) · [See the graph on a wide screen](docs/assets/screenshots/graph-wide.png)

## What you can do offline

Expand **Recent chats** to resume a conversation in its original mode. Open **All chats** beside Settings to [search, pin or edit saved conversations](docs/demo.md#saved-and-temporary-chats) or [explore topics in the knowledge graph](docs/demo.md#knowledge-graph). When an answer draws on a saved conversation, **Source chat** opens the original. Chat text is stored locally as plain text by default. Turn on **Incognito** in the app bar for a temporary conversation.

Stream chat replies and generate images on Android, iOS and desktop. On mobile, you can also dictate a message or listen to a reply. Leaving the app cancels microphone setup and recording. Browse Hugging Face while online, then use downloaded models without a connection.

Tap a reply’s token count for speed, or the ring beside **Stop** for the current context usage. When a long answer fills the window, CaraML makes room and continues in the same message up to twice. [How continuation works](docs/models.md#chat-and-speech-controls) · [Pixel 9 results](docs/benchmarks.md#automatic-reply-continuation)

## Download size and performance

**209.2 MiB for chat · 343.8 MiB with both speech options · Works offline after setup**

On Android and iOS, **Install models** downloads [LiquidAI LFM2.5 350M QAD Q4_0](https://huggingface.co/LiquidAI/LFM2.5-350M-GGUF/blob/657e078c94084481950a2d555a941481f715536b/LFM2.5-350M-QAD-Q4_0.gguf). Dictation and read-aloud start unchecked. Choose either, both or neither. Add them later in **Settings → Voice & dictation**. Choose **Maybe later** to skip setup entirely.

| Feature | Model | Download | Pixel 9 result |
| --- | --- | ---: | --- |
| Chat · default | LFM2.5 350M QAD | 209.2 MiB | 0.21 s to first token with the model loaded |
| Dictation · optional | Whisper tiny, multilingual | +98.8 MiB | 1.28 s from Stop to an editable draft |
| Read aloud · optional | KittenTTS Nano, English | +35.8 MiB | 2.28 s to the first audio samples queued |
| Images · separate | SD-Turbo | 1.88 GiB | 58 s for one 512 × 512 image with two Vulkan steps |

With both speech options, model files occupy about **376.1 MiB** after voice preparation. Allow extra space for the [app](app/README.md#mobile-setup-and-performance), caches and temporary files. [Compare all four setup choices](docs/models.md#android-and-ios-onboarding-models).

The [chat test](docs/benchmarks.md#small-chat-models-on-pixel-9) used the CPU in December 2026. [Speech timings](benchmarks/android/results/pixel9-starter-sherpa-2026-11-16.json) are medians from three offline app trials in November. [Image generation](benchmarks/diffusion/README.md) was a single October test. All ran on a Pixel 9 with Android 17.

## Why LFM2.5 for chat?

LFM2.5 matched six of ten short instructions, tying Qwen2.5 at about half the file size. It got two plus three right but missed a simple counting question. Check important answers. The default download is **26.0 MiB smaller** than the previous three-model pack. With both speech models selected, it is **108.6 MiB larger**.

| Chat model | Chat file | Exact replies | First token | Peak app RAM |
| --- | ---: | ---: | ---: | ---: |
| **LFM2.5 350M QAD Q4_0** | **209.2 MiB** | **6/10** | **0.21 s** | **636 MiB** |
| SmolLM2 135M Q4_K_M (previous) | 100.6 MiB | 1/10 | 0.31 s | 383 MiB |
| LFM2.5 350M IQ3_XXS | 151.1 MiB | 2/10 | 1.43 s | 417 MiB |
| Qwen2.5 0.5B Q4_0 | 408.9 MiB | 6/10 | 0.29 s | 830 MiB |

Exact replies require the requested format. Generating 96 tokens took a median **2.28 s** with QAD and **1.58 s** with SmolLM2 135M. Timings exclude model loading and UI work. Speed varied between passes. RAM is the highest sampled app memory during those replies. Existing users keep their downloaded models and selection.

[Supported formats and limits](docs/models.md) · [Pixel 9 benchmark details](benchmarks/android/README.md#small-chat-models-on-pixel-9) · [Performance overview](benchmarks/README.md)

## Get started

CaraML is currently distributed as source. Set up **JDK 21**, Android SDK platforms **37.0 and 37.2**, CMake, and a C/C++ compiler using the [platform setup guide](docs/getting-started.md), then:

```bash
git clone https://github.com/Debanshu777/CaraML.git
cd CaraML
git submodule update --init

# Run on macOS or Linux; native engines build automatically
./gradlew :app:desktopApp:run
```

For an Android CPU build, follow the [mobile prerequisites](docs/getting-started.md#android-and-ios-onboarding-setup) and run the following command.

```bash
./gradlew :app:androidApp:assembleDebug -PcaramlAndroidBackend=cpu
```

Open **Models**, download a supported instruct model, and select it in **Chat**. The [build guide](docs/getting-started.md) covers Android Vulkan, iOS signing, and the first conversation.

## Platforms

| Platform | Available today |
| --- | --- |
| **Android 9+** | arm64 and x86_64 · Vulkan / CPU GGUF |
| **iOS 17.2+** | arm64 devices and Apple Silicon simulators · Metal GGUF |
| **Desktop JVM** | macOS Metal · Linux CPU · Windows packaging awaits release validation |

Supported ONNX text bundles currently use CPU in the app. See [model compatibility](docs/models.md) for export requirements and [device benchmarks](docs/benchmarks.md) for measured workloads.

## For developers

The standalone `:nativeEngine:testCpuRepackEquivalence` check builds and runs under [nativeEngine/build/cpu-repack](nativeEngine/README.md#gradle-tasks) with CMake and CTest.

Start with the [architecture guide](docs/architecture.md), [contributing guide](CONTRIBUTING.md), or [troubleshooting](docs/troubleshooting.md). The SDK is experimental; standalone Maven artifacts and binary app releases are not published yet.

```bash
./gradlew verifyProject                  # Full local/CI JVM gate
./gradlew -PsdkOnly=true verifySdk       # Portable SDK checks
```

<details>
<summary>Explore the modules and SDK boundaries</summary>

### Architecture

| Area | Modules |
| --- | --- |
| App and shared UI | [App](app/README.md) · [Compose app](app/composeApp/README.md) |
| On-device knowledge graph | [Room graph](room-graph/README.md) · [Local history and recall](docs/architecture.md#local-conversation-history) |
| SDK contracts and lifecycle | [core-api](core-api/README.md) · [core](core/README.md) · [storage](storage/README.md) |
| Models and native engines | [discovery](model-discovery/README.md) · [llama](plugin-llama/README.md) · [ONNX](plugin-onnx/README.md) · [diffusion](plugin-diffusion/README.md) · [speech](plugin-speech/README.md) · [native builds](nativeEngine/README.md) |

### Package Conventions

First-party packages use `com.debanshu777.caraml`; reusable libraries live under `sdk.*`. [Full conventions](docs/architecture.md#package-conventions).

### SDK Boundaries and Ownership

Hosts own UI, persistence, permissions, and scheduling. The SDK separates contracts, admission, storage, discovery, and engine adapters. [Ownership guide](docs/architecture.md#sdk-boundaries-and-ownership).

### Current SDK Limits

The SDK does not promise stable APIs. Durable recovery, full app migration, standalone packaging, and release conformance remain in progress. [Detailed limits](docs/architecture.md#current-sdk-limits).

### Verification Status

The JVM gate does not replace Android, iOS, packaging, or real-device checks. See [CI](https://github.com/Debanshu777/CaraML/actions) and the [testing guide](docs/development.md) for scope.

### Inference engines

| Workload | Runtime |
| --- | --- |
| GGUF chat | [llama.cpp](plugin-llama/README.md) |
| Supported ONNX text bundles | [ONNX Runtime](plugin-onnx/README.md) |
| Dictation and read-aloud | [sherpa-onnx](plugin-speech/README.md) with the shared ONNX Runtime |
| Image generation | [stable-diffusion.cpp](plugin-diffusion/README.md) |

</details>

## License

Source-available under [**PolyForm Noncommercial 1.0.0**](LICENSE). Noncommercial use is permitted under its terms; commercial use requires separate written permission. [License details and permission requests](docs/licensing.md).

Dependencies and model weights keep their own licenses. See [third-party notices](THIRD_PARTY_NOTICES.md).

## Recent Changes

- Follow one phone through [the website tour](https://debanshu777.github.io/CaraML/#features) from Chat to Downloads, image creation, the knowledge graph and Incognito. The Images preview keeps the artwork square as you compare the first pass with the result. You can also [watch the individual clips](docs/demo.md#homepage-previews).
- Download tests now wait for the client to record partial transfers before the test server continues.
- The iOS speech build verifies the arm64 archive with the argument order required by Xcode 16.
- **Edit in a new chat** protects unsent drafts. Stopped replies keep their source links, and reduced image dimensions or video frame counts require confirmation.
- The [dark-mode app tour](docs/demo.md) follows the current screens from setup to search, cross-chat recall and topic branches. Historical recordings have a [separate archive](docs/capture-archive.md).
- When a reply fills the context, CaraML [continues in the same message](docs/demo.md#composer-and-reply-controls) automatically, up to twice. Stop stays available throughout. See the [Pixel measurements](docs/benchmarks.md#automatic-reply-continuation).
- The [Mali GPU priority patch](libraries/patches/README.md#android-vulkan-queue-priority) now applies on Windows checkouts with CRLF line endings.
- **All chats** brings search, saved media and the [knowledge graph](docs/demo.md#knowledge-graph) together. The [Room graph module](room-graph/README.md) stores links and optional vectors in the host database.
- On restored chats, the latest reply stays in view as Markdown finishes loading. [Chat checks](docs/development.md#screen-review) cover four-line drafts at 200% text size.

---

<p align="center"><sub>Built by <a href="https://github.com/Debanshu777">Debanshu Datta</a> with Kotlin &amp; Compose Multiplatform.</sub></p>
