<p align="center">
  <a href="docs/assets/readme-banner.png"><img src="docs/assets/readme-banner.webp" alt="CaraML — on-device AI with Kotlin Multiplatform. Blue-flower masthead." width="100%"></a>
</p>

<p align="center">
  <strong>Chat, dictate, listen and generate images on your own hardware.<br>
  Built with Kotlin Multiplatform for Android, iOS, and desktop.</strong>
</p>

<p align="center">
  <a href="https://kotlinlang.org/multiplatform/"><img src="https://img.shields.io/badge/Kotlin-Multiplatform-245edb?style=flat&amp;logo=kotlin&amp;logoColor=white" alt="Kotlin Multiplatform"></a>
  <a href="#platforms"><img src="https://img.shields.io/badge/platforms-Android%20%C2%B7%20iOS%20%C2%B7%20Desktop-245edb?style=flat" alt="Platforms: Android, iOS, desktop"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-PolyForm%20Noncommercial-245edb?style=flat" alt="License: PolyForm Noncommercial"></a>
</p>

<p align="center">
  <a href="https://debanshu777.github.io/CaraML/"><strong>Documentation</strong></a> &nbsp;·&nbsp;
  <a href="#download-size-and-performance"><strong>Size and speed</strong></a> &nbsp;·&nbsp;
  <a href="#get-started"><strong>Get started</strong></a> &nbsp;·&nbsp;
  <a href="https://debanshu777.github.io/CaraML/demo/"><strong>Watch the demo</strong></a> &nbsp;·&nbsp;
  <a href="CONTRIBUTING.md"><strong>Contribute</strong></a>
</p>

<br>

## What you can do offline

Expand **Recent chats** to resume a conversation in its original mode. Open **All chats** beside Settings to [search, pin or edit saved conversations](docs/demo.md#saved-and-temporary-chats) or [explore topics in the knowledge graph](docs/demo.md#knowledge-graph). Chat text is stored locally as plain text by default. Turn on **Incognito** in the app bar for a temporary conversation.

Stream chat replies and generate images on Android, iOS and desktop. On mobile, you can also dictate a message or listen to a reply. Browse Hugging Face while online, then use downloaded models without a connection.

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

## See it in action

<p align="center">
  <a href="docs/assets/product/01-local-chat.png"><img src="docs/assets/product/01-local-chat.webp" width="24%" alt="Ideas in. Answers out. Real local Qwen2.5 chat on Pixel 9."></a>
  <a href="docs/assets/product/02-model-library.png"><img src="docs/assets/product/02-model-library.webp" width="24%" alt="Your models. Your choice. GGUF and ONNX model library on Pixel 9."></a>
  <a href="docs/assets/product/03-image-generation.png"><img src="docs/assets/product/03-image-generation.webp" width="24%" alt="Picture it. Create it. Real SD-Turbo image generation on Pixel 9."></a>
  <a href="docs/assets/product/04-iphone.png"><img src="docs/assets/product/04-iphone.webp" width="24%" alt="Feels at home. On iPhone. CaraML start screen on iPhone 13."></a>
</p>

[**Watch the 32-second walkthrough →**](https://debanshu777.github.io/CaraML/demo/) &nbsp; Local chat and image generation on a Pixel 9, with captions and a transcript.

<details>
<summary>About these screenshots</summary>

Store-style layouts around actual Pixel 9 and iPhone 13 captures. Select a card for its full-size PNG. The iPhone capture shows the initial chat screen; [capture notes and original screenshots](docs/demo.md#product-screenshots) provide the details. These images show an earlier version of the interface.

The video is edited for readability; measured performance lives in the [benchmark reports](benchmarks/README.md).

</details>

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

- When a reply fills the context, CaraML [continues in the same message](docs/demo.md#composer-and-reply-controls) automatically, up to twice. Stop stays available throughout. See the [Pixel measurements](docs/benchmarks.md#automatic-reply-continuation).
- The [Mali GPU priority patch](libraries/patches/README.md#android-vulkan-queue-priority) now applies on Windows checkouts with CRLF line endings.

- Chat, Images and Videos each have one sidebar destination. Start a new conversation in the current mode or reopen a recent one. **All chats** keeps search and the [knowledge graph](docs/demo.md#knowledge-graph) together. Select a topic to read full chat titles on a scrollable branch. The [composer](docs/demo.md#composer-and-reply-controls) expands on focus and replies stream in place.

- The sidebar brings text, image and video history together. Existing chats keep their IDs, tags and pins. Find device and speech controls in Settings. Chat shares the frosted Models header, offers an Incognito switch and can try safer settings automatically.

- The compact drawer keeps the current page in view while it closes, then opens the selected screen. See the [Pixel 9 drawer traces](docs/benchmarks.md#compact-drawer-handoff).
- [Local chat history](docs/demo.md#saved-and-temporary-chats) now offers **Retry save**. [Device guidance](docs/models.md#device-guidance-and-privacy) hides suggestions after failed readings, and clearing recent model views also covers queued visits.

- Model Hub applies filters in one step and reports download errors once on the details page. Leaving the page stops its progress updates while transfers continue. See [state ownership](docs/architecture.md#state-and-ownership) and the [Pixel 9 lifecycle checks](docs/benchmarks.md#check-after-the-lifecycle-changes).
- Models can hide results that exceed the estimated memory budget. Copy a model ID from details, open Downloads from Device, or jump to a Settings section. Closing the menu by touch keeps a dismissed keyboard closed. See the [walkthrough](docs/demo.md#current-app-screens) and [Pixel 9 interaction measurements](docs/benchmarks.md#navigation-scrolling-and-search).

- [Illustrated starters](docs/demo.md#current-chat-screens) let you try a prompt, shuffle ideas and edit before sending. Background light pauses while you type and while the model prepares and writes a text reply. See the [Pixel 9 starter and keyboard traces](docs/benchmarks.md#starter-and-keyboard-traces).
- [CaraML’s design principles](DESIGN.md) now guide every workspace. Setup, Models, Downloads, Device and Settings share chat’s background, type and controls. [Review the screens](docs/demo.md#current-app-screens) and [Pixel 9 frame measurements](docs/benchmarks.md#app-screen-rendering).
- [Pixel 9 Vulkan chat](docs/benchmarks.md#vulkan-graph-replay-and-shader-reuse) used 151 MiB less peak process memory in a 96-token reply. With compiled shaders cached, median time from engine initialization to the first token fell from 3.50 to 2.18 seconds across four pairs. First use still compiles shaders.
- Updated [llama.cpp b13719](https://github.com/ggml-org/llama.cpp/tree/b13719) and [stable-diffusion.cpp master-1307](https://github.com/leejet/stable-diffusion.cpp/tree/master-1307-0a45f1e). Chat templates treat control markers in user text literally. Both engines share GGML and use [on-demand Vulkan shader compilation](docs/getting-started.md) on supported Android devices. See the [Pixel 9 tradeoffs](docs/benchmarks.md#native-engine-upgrade).
- Before the engine upgrade, on Pixel 9 with the default LFM2.5 model, [Vulkan chat](docs/benchmarks.md#pixel-9-inference-speed-and-vulkan-memory) used 60 MiB less peak process memory in a 2,048-token context. Short follow-ups were faster in four paired runs. Full reply times were mixed.
- On a Pixel 9, [Android CPU chat](docs/benchmarks.md#android-c-runner-comparison) used 168 MiB less peak process memory with the default LFM2.5 model and a 2,048-token context. Median reply time stayed near 1.11 seconds in this test.

- [Pixel 9 model comparison](docs/benchmarks.md#small-chat-models-on-pixel-9) shows download size, response time, memory and example answers for small chat models.
- [Mobile setup](docs/getting-started.md#android-and-ios-onboarding-setup) defaults to LFM2.5 350M QAD. Dictation and read-aloud are separate opt-ins. See the [Pixel 9 setup and upgrade checks](docs/benchmarks.md#pixel-9-onboarding-checks-on-25-december-2026).
- [Chat](docs/demo.md#composer-and-reply-controls) renders Markdown during generation, wraps tables and supports copying code. [Offline speech](plugin-speech/README.md) splits long recordings and replies into bounded segments.

---

<p align="center"><sub>Built by <a href="https://github.com/Debanshu777">Debanshu Datta</a> with Kotlin &amp; Compose Multiplatform.</sub></p>
