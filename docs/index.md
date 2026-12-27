---
title: Local AI for Android, iOS, and desktop
description: Run models on your own device, search saved chats, follow related topics and generate images with CaraML for Android, iOS and desktop.
hide:
  - toc
---

<img class="project-masthead" src="assets/readme-banner.webp" alt="CaraML — on-device AI with Kotlin Multiplatform" width="1600" height="560">

# Chat and create offline

Download a model once, then ask questions, generate images and search past conversations on your Android device, iPhone or desktop.

[Build and run](getting-started.md){ .md-button .md-button--primary }
[Tour the app](demo.md){ .md-button }

<div class="screen-gallery cols-3" markdown="1">

<figure markdown="1">

[![Dark Chat screen with a message field, Incognito switch and three starter ideas](assets/screenshots/chat-ribbon-welcome.png){ loading="lazy" }](assets/screenshots/chat-ribbon-welcome.png)

<figcaption>Start a chat</figcaption>
</figure>

<figure markdown="1">

[![All chats with search, a pinned conversation and saved image and video entries](assets/screenshots/all-chats.png){ loading="lazy" }](assets/screenshots/all-chats.png)

<figcaption>Find a conversation</figcaption>
</figure>

<figure markdown="1">

[![Knowledge graph with four topics, chat counts and a list view button](assets/screenshots/graph-phone.png){ loading="lazy" }](assets/screenshots/graph-phone.png)

<figcaption>Explore topics</figcaption>
</figure>

</div>

Select a screenshot to see it at full size. The examples use sample conversations.

## Before your first chat

Mobile setup includes **LFM2.5 350M** by default. It downloads **209.2 MiB** for chat or **343.8 MiB** with both optional speech models. Add dictation or English read-aloud later in **Settings → Voice & dictation**. Desktop users can start in **Models**.

Browse and download from Hugging Face while online. Some models require a token or acceptance of their terms. [Compare models and storage](models.md#android-and-ios-onboarding-models) or [check a device recommendation](models.md#device-guidance-and-privacy).

## What works today

- **Write and listen.** Replies stream as formatted text. Tap the token count for speed or the ring for context usage. Long replies can [resume in place](demo.md#composer-and-reply-controls) after the window fills.
- **Find an earlier conversation.** Open **All chats** to search titles, messages, summaries and tags. The [knowledge graph](demo.md#knowledge-graph) groups conversations by topic. When a saved note informs a reply, **Source chat** opens the original, even if you stopped the reply partway through.
- **Choose what stays on the device.** Regular chats save locally in plain text. [Incognito](demo.md#saved-and-temporary-chats) keeps the current conversation out of history and cross-chat recall. **Settings → Privacy & inference** controls recent model views and performance measurements separately.
- **Create an image.** Pick a compatible [diffusion model](models.md#diffusion-models) and start with a suggested prompt or write your own. Chat, Images and Videos keep separate drafts. Video generation remains experimental.

## Local inference, shared Kotlin

The app uses Kotlin Multiplatform and Compose Multiplatform. GGUF chat runs through llama.cpp, supported ONNX text bundles use ONNX Runtime, and image generation uses stable-diffusion.cpp. Mobile speech uses sherpa-onnx. The [Room graph module](https://github.com/Debanshu777/CaraML/blob/main/room-graph/README.md) adds links and local vector search to a host Room database.

| I want to… | Where to start |
| --- | --- |
| Build CaraML or find its source | [Platform setup](getting-started.md) · [Source](https://github.com/Debanshu777/CaraML) |
| Choose a model or resume a transfer | [Model guide](models.md) · [Download recovery](models.md#download-cancellation) |
| Understand local history and inference | [Architecture](architecture.md) · [SDK boundaries](architecture.md#sdk-boundaries-and-ownership) |
| Check performance on real hardware | [Pixel 9 chat](benchmarks.md#automatic-reply-continuation) · [All benchmarks](benchmarks.md) |
| Run tests or report an issue | [Development guide](development.md) · [Troubleshooting](troubleshooting.md) |

## Project status

CaraML is under active development and currently distributed as source. There are no published binary releases or Maven Central SDK coordinates. Build from this repository; the SDK contracts are experimental and do not yet promise source or binary compatibility.

Android and Apple device measurements are documented. Linux has a CPU desktop path; Windows packaging is configured but is not presented as a verified release.

## Source available, with clear commercial terms

CaraML uses **PolyForm Noncommercial 1.0.0**. Noncommercial use is permitted under that license. Commercial use requires separate written permission. Dependencies and model weights retain their own licenses. [Read the license and request commercial permission](licensing.md).
