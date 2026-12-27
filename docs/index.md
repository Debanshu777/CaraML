---
title: Local AI for Android, iOS, and desktop
description: CaraML brings GGUF chat, ONNX text inference, and Stable Diffusion image generation to Android, iOS, and desktop with Kotlin and Compose Multiplatform.
hide:
  - toc
---

<img class="project-masthead" src="assets/readme-banner.webp" alt="CaraML — on-device AI with Kotlin Multiplatform" width="1600" height="560">

# CaraML

CaraML runs language models and image generation on Android, iOS, and desktop. It is built with Kotlin and Compose Multiplatform, with model discovery and downloads through Hugging Face.

[**Build and run →**](getting-started.md) · [Supported models](models.md) · [Demo](demo.md) · [Source](https://github.com/Debanshu777/CaraML)

Mobile setup downloads **209.2 MiB** for LFM2.5 chat by default, or **343.8 MiB** with both optional speech models. [Compare chat models on Pixel 9](benchmarks.md#small-chat-models-on-pixel-9) or [check storage requirements](models.md#android-and-ios-onboarding-models).

**Engines:** llama.cpp for GGUF chat, ONNX Runtime for supported text bundles, stable-diffusion.cpp for image generation, and sherpa-onnx for Android/iOS dictation and read-aloud. CaraML owns verified speech model installation and audio controls. Read-aloud prepares longer replies in passages that fit the local voice model.

<div class="showcase product-shots">
  <a href="assets/product/01-local-chat.png"><img src="assets/product/01-local-chat.webp" alt="Ideas in. Answers out. Real local chat on Pixel 9." width="540" height="960"></a>
  <a href="assets/product/02-model-library.png"><img src="assets/product/02-model-library.webp" alt="Your models. Your choice. GGUF and ONNX model library on Pixel 9." width="540" height="960" loading="lazy"></a>
  <a href="assets/product/03-image-generation.png"><img src="assets/product/03-image-generation.webp" alt="Picture it. Create it. Real SD-Turbo image generation on Pixel 9." width="540" height="960" loading="lazy"></a>
  <a href="assets/product/04-iphone.png"><img src="assets/product/04-iphone.webp" alt="Feels at home. On iPhone. CaraML start screen on iPhone 13." width="540" height="960" loading="lazy"></a>
</div>

Real Pixel 9 and iPhone 13 captures in store-style layouts. Select a card for the full-size image. [Capture details and original screenshots](demo.md#product-screenshots).

## Local inference, shared Kotlin

CaraML is a **Kotlin Multiplatform and Compose Multiplatform AI application** targeting Android, iOS, and JVM desktop. It combines llama.cpp for GGUF language models, ONNX Runtime for supported text bundles, and stable-diffusion.cpp for image generation. Model discovery and downloads use Hugging Face Hub.

Inference runs locally after model download. Browsing and downloading require a network connection; gated models may require a Hugging Face token and acceptance of the model's terms. No cloud inference API key is required.

| You want to… | Start here |
| --- | --- |
| Run the app on your own device | [Build and run](getting-started.md) |
| Find a model that fits or troubleshoot a download | [Formats, hardware, and compatibility](models.md) and [download recovery](models.md#download-cancellation) |
| Learn from the KMP implementation | [Architecture and module map](architecture.md) |
| Explore the experimental SDK | [SDK boundaries and limits](architecture.md#sdk-boundaries-and-ownership) |
| Fix a bug or improve the docs | [Contribution guide](development.md) |
| Check Vulkan memory and startup | [Graph replay and shader reuse](benchmarks.md#vulkan-graph-replay-and-shader-reuse) |
| Compare the updated native engines | [Pixel 9 upgrade check](benchmarks.md#native-engine-upgrade) |
| Evaluate performance claims | [Reproducible benchmarks](benchmarks.md) |

## What works today

[Device guidance](models.md#device-guidance-and-privacy) explains why a language model may fit and where an estimate lacks compatibility evidence. **Settings → Privacy & inference** lets you reset recent model views and performance measurements separately.

[Saved and temporary chats](demo.md#saved-and-temporary-chats) include local text, image and video conversations. Expand **Recent chats** or open **All chats** beside Settings to search titles, messages, tags and summaries. The [knowledge graph](demo.md#knowledge-graph) in **All chats** shows topic counts and connected conversations. Back from a topic restores the overview. When a reply uses an earlier saved fact, **Source chat** opens the original. New chats save locally by default. Turn on **Incognito** for a temporary conversation. If saving fails in a regular chat, keep it open and choose **Retry save**.

- Chat, Images and Videos each keep their own draft and conversation while the app is running.

- **Finding a model** starts in [Models](models.md#find-and-manage-models). On compact screens, open the Chat menu and select **Models**. The catalog opens as the menu finishes closing. Hide oversized results, copy the exact repository ID from details, and manage saved files from **Settings → Your device**. In Settings, **Sections** jumps to a group of controls.

- **Streaming chat** follows new lines until you scroll up. When a reply fills the context, CaraML makes room and resumes in the same message automatically. Copy and available speech controls replace Writing beside the token count. Tap the count for measured speed or the ring beside Stop for context usage. Markdown replies use Source Serif 4, wrap table cells and keep code in monospace with its own Copy action. [See the chat screens](demo.md#current-chat-screens).
- **Model management** includes paged Hugging Face search, match counts, author avatars, recent visits, and installed-variant counts. The Downloads page combines the durable transfer queue and searchable local models. Supported queue upgrades preserve records and checkpoints; unsafe legacy work stays quarantined. Installed models open their matching workspace, and ONNX removal respects shared companion files.
- **Download recovery:** interrupted cancellation cleanup is retried, active work remains visible alongside failure history, and incomplete installations can be removed with shared-file protection. [Removal limits](models.md#removing-incomplete-installations).
- **Image generation:** model-specific diffusion plans, configurable sampling and [live image previews](models.md#diffusion-models) where available. [Measured Android results](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/diffusion/README.md) describe tested models and limits.
- **Native acceleration:** Vulkan for supported Android GGUF workloads and Metal on Apple platforms. Supported ONNX dynamic-cache exports currently use CPU in the app.
- **Start with an idea.** Choose an illustration in Chat, Images or Videos to try an editable prompt. Shuffle shows a different set. Only Send starts generation. [See the starter screens](demo.md#current-chat-screens).
- **Adaptive UI** carries the [same visual style](demo.md#current-app-screens) across setup, creation, model management and settings. Choose light or dark appearance, reduce motion or turn off Soft glass in Settings. The composer fits the draft and controls on one row in short keyboard viewports. Speaker playback controls retain 48 dp targets. Replies offer Copy and an expandable summary when metrics are available. [Current controls and captures](demo.md#composer-and-reply-controls)
- **Android and iOS onboarding setup:** standard app builds include sherpa-onnx for multilingual dictation and English reply playback, and a fresh install opens local AI setup. Pixel 9 checks cover setup and speech. The 350M chat model can still give incorrect answers. Speech quality on a physical iPhone remains unverified for this build. [Setup and model details](models.md#android-and-ios-onboarding-models)

## Project status

CaraML is under active development and currently distributed as source. There are no published binary releases or Maven Central SDK coordinates. Build from this repository; the SDK contracts are experimental and do not yet promise source or binary compatibility.

Android and Apple device measurements are documented. Linux has a CPU desktop path; Windows packaging is configured but is not presented as a verified release. Video generation is not advertised as a validated feature.

## Source available, with clear commercial terms

CaraML uses **PolyForm Noncommercial 1.0.0**. Noncommercial use is permitted under that license; commercial use requires separate written permission. Dependencies and model weights retain their own licenses. [Read the license and request commercial permission](licensing.md).
