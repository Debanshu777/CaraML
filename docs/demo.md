---
title: App tour
description: Set up CaraML, follow a streaming reply, search local chats, explore the knowledge graph and check which saved conversation informed an answer.
---

# App tour

Start with a local model, send a message and find it again later. Swipe through the examples on a phone or select any screenshot to see it at full size.

## Homepage previews

Scroll down the [homepage](index.md) to follow one phone through CaraML. The opening screen matches the first frame of the Pixel recording. Scroll back during the conversation to rewind it, or use **Explore features** to jump to the gallery. Choose **Ask a question** or **Create an image** to replay a clip.

- [Pixel 9 chat](assets/previews/reply.mp4) · Start on the default Chat screen, turn on Incognito and ask SmolLM2 135M to write a haiku about the moon.
- [Downloads](assets/previews/downloads.mp4) · See the installed models, then search for SmolLM2. Compare the phone with the desktop catalog for macOS and Linux.
- [Image creation](assets/previews/lighthouse.mp4) · Follow a lighthouse prompt through four SD-Turbo steps in the Images workspace. Drag the slider to compare the square preview with the finished image. [Download the lighthouse GIF](assets/previews/lighthouse.gif) to share it.
- [Knowledge graph](assets/previews/botany.mp4) · The overview opens into Botany and then Wildflowers automatically. Choose Ocean, Botany, Space or Cinema to explore the sample chats.
- [Incognito](assets/previews/incognito.mp4) · Watch a temporary chat start. The preview switch on the website leaves your app settings alone.

The [Pixel 9 recordings](capture-archive.md#pixel-9-homepage-reply) and shared Compose previews are silent and use edited timing. For measured inference speeds, see [benchmarks](benchmarks.md). Pause animations or enable reduced motion for stills. You can still drag the image comparison and select topics.

Use Tab to focus the phone, then press the left or right arrow to change screens. You can also press Enter or Space on a preview title. The homepage picks a screenshot size for your display. Select the screenshot in the gallery to open the original PNG. After you choose a topic, its name is underlined and its chats appear below it. Moving the comparison slider stops its replay and keeps the position you choose.

## Video walkthrough

On the [homepage](index.md), the separate 19-second video loads when you choose **Watch demo**. Close it to pause playback. Open it again on the same page to resume.

<video controls playsinline preload="none" poster="../assets/tour-preview.jpg" aria-label="CaraML app tour with sample conversations">
  <source src="../assets/caraml-tour.mp4" type="video/mp4">
  <track kind="captions" src="../assets/caraml-tour.vtt" srclang="en" label="English">
  Your browser does not support inline video. Use the download link below.
</video>

The [landing page](index.md) shows this silent, edited tour of the shared Compose screens. The chat sequence uses a scripted reply. The image and history scenes use sample captures. Playback timing does not measure inference speed. The [original Pixel 9 recording](capture-archive.md#published-walkthrough) shows an earlier build.

**Transcript**

- **0–8 seconds.** A user asks for a robot gardener with a short backstory. The reply tells how a sunflower grew through a gap in Pip’s left boot.
- **8–13 seconds.** A prompt describes a red lighthouse on a cliff at golden hour. The first soft preview gives way to the finished picture above the sea.
- **13–19 seconds.** All chats opens into a knowledge graph. The Botany branch connects Wildflowers with a follow-up about pollination.

[Download the MP4](assets/caraml-tour.mp4) · [English captions](assets/caraml-tour.vtt)

## Current app screens

On Android and iOS, choose **Install models** for the default chat model. Dictation and Read aloud are optional. Choose **Start chatting** as soon as the chat model is ready.

<div class="screen-gallery cols-3" markdown="1">

<figure markdown="1">

[![Local AI setup with separate options for dictation and read-aloud](assets/screenshots/app-setup.png){ loading="lazy" }](assets/screenshots/app-setup.png)

<figcaption>Choose downloads</figcaption>
</figure>

<figure markdown="1">

[![Model search with Downloads and filter controls](assets/screenshots/app-models.png){ loading="lazy" }](assets/screenshots/app-models.png)

<figcaption>Find models</figcaption>
</figure>

<figure markdown="1">

[![Downloads with a ready model and a model that needs setup](assets/screenshots/app-downloads.png){ loading="lazy" }](assets/screenshots/app-downloads.png)

<figcaption>Manage downloads</figcaption>
</figure>

</div>

**Maybe later** skips setup. **Continue later** leaves active downloads running. To pick another model, open **Models** and check its file size and estimated device fit. **Possible fit** means compatibility is still uncertain. Open **Downloads** to resume a transfer or use an installed model.

[Choose a model](models.md#find-and-manage-models) · [Check storage and download sizes](models.md#android-and-ios-onboarding-models) · [Recover a failed download](troubleshooting.md)

## Composer and reply controls

### Current chat screens

Open **Chat** and type a question or tap an illustrated starter. **Shuffle** gives you three more ideas. Edit the prompt before you send it. Each workspace keeps its own draft when you switch modes. On narrow screens with enlarged text, the first exchange uses the shorter **Chat** heading beside the Incognito switch.

<div class="screen-gallery cols-3" markdown="1">

<figure markdown="1">

[![Dark Chat screen with a message field, Incognito switch and three starter ideas](assets/screenshots/chat-ribbon-welcome.png){ loading="lazy" }](assets/screenshots/chat-ribbon-welcome.png)

<figcaption>Start a chat</figcaption>
</figure>

<figure markdown="1">

[![Three illustrated prompt ideas in the Images workspace](assets/screenshots/starter-images.png){ loading="lazy" }](assets/screenshots/starter-images.png)

<figcaption>Images</figcaption>
</figure>

<figure markdown="1">

[![The Videos workspace with sample prompts and a separate draft](assets/screenshots/starter-videos.png){ loading="lazy" }](assets/screenshots/starter-videos.png)

<figcaption>Videos</figcaption>
</figure>

</div>

**Images** requires a compatible diffusion model. Supported models can show a progressively clearer preview while sampling. The final image appears once it is saved. **Videos** is experimental. The starter screens show the editors before generation.

### Read a response

The editor moves to the bottom after you send a message. **Getting ready** appears while the model prepares the reply. You can start typing the next question while it writes. Scroll up to pause automatic scrolling. Return to the bottom to follow new text.

<div class="screen-gallery cols-3" markdown="1">

<figure markdown="1">

[![The editor moves below the prompt as the model prepares a reply](assets/screenshots/chat-ribbon-generating.png){ loading="lazy" }](assets/screenshots/chat-ribbon-generating.png)

<figcaption>Getting ready</figcaption>
</figure>

<figure markdown="1">

[![Assistant writing a reply with a running token count and Stop button](assets/screenshots/chat-writing.png){ loading="lazy" }](assets/screenshots/chat-writing.png)

<figcaption>While writing</figcaption>
</figure>

<figure markdown="1">

[![The completed answer with Copy and a token count](assets/screenshots/chat-complete.png){ loading="lazy" }](assets/screenshots/chat-complete.png)

<figcaption>After completion</figcaption>
</figure>

</div>

Use **Copy** below a reply for the full answer or copy just one code block. [See a formatted answer with code](assets/screenshots/chat-markdown.png). With a speech model installed, the speaker starts read-aloud. Pause, resume or stop playback from the same row. **Thoughts** expands separately when the model provides reasoning. The saved transcript keeps the answer and its status. Reasoning and performance readings stay in the original session.

### Understand the two token counts

- **Below the reply**, tap the token count to see generated tokens, including reasoning, and measured tokens per second. Tap **Hide stats** to collapse the strip.
- **Beside Stop**, tap the ring for the number of tokens used and the total capacity of the current context window. The ring appears only when the model reports a limit.

<div class="screen-gallery cols-2" markdown="1">

<figure markdown="1">

[![A small context ring beside Stop during generation](assets/screenshots/context-376-collapsed.png){ loading="lazy" }](assets/screenshots/context-376-collapsed.png)

<figcaption>Context usage</figcaption>
</figure>

<figure markdown="1">

[![25 generated tokens, 1.8 tokens per second and 512 of 2,048 context tokens used](assets/screenshots/context-376-expanded.png){ loading="lazy" }](assets/screenshots/context-376-expanded.png)

<figcaption>Expanded statistics</figcaption>
</figure>

</div>

When the context fills, **Making room…** replaces **Writing**. CaraML keeps the request, the end of the answer and short excerpts from earlier turns. It resumes in the same message up to twice. The ring reflects the new window while the reply count keeps growing. Older details can fall out of context, and the model may repeat itself. The visible conversation stays intact.

Tap **Stop** to keep a partial reply. **Continue** remains available if automatic recovery stops or the model reaches its output limit. [How compaction works](models.md#chat-and-speech-controls) · [Measured pauses on Pixel 9](benchmarks.md#automatic-reply-continuation)

## Saved and temporary chats

Open the navigation menu and expand **Recent chats**. Choose a title to return to its original mode. **New chat**, **New image** or **New video** starts a fresh conversation in the current workspace. Dismiss the menu by tapping the exposed page or the CaraML wordmark, or use Back or Escape.

<div class="screen-gallery cols-2" markdown="1">

<figure markdown="1">

[![All chats with search, a pinned conversation and saved image and video entries](assets/screenshots/all-chats.png){ loading="lazy" }](assets/screenshots/all-chats.png)

<figcaption>Find a conversation</figcaption>
</figure>

<figure markdown="1">

[![Knowledge graph with four topics, chat counts and a list view button](assets/screenshots/graph-phone.png){ loading="lazy" }](assets/screenshots/graph-phone.png)

<figcaption>Explore topics</figcaption>
</figure>

</div>

Open **All chats** beside Settings to search titles, messages, summaries and tags. A row’s menu lets you pin it, edit the title, update a summary or tags, view connections or delete it.

Tap the pencil beside a prompt to **Edit in a new chat**. Finish any unsent draft or pending dictation first. The earlier turns are copied when the edited turn finishes. Deleting the original leaves the branch intact. Stopping a reply after it starts displaying an answer keeps its **Source chat** link when one was used.

**Regular chats** save locally in plain text. You can reopen text without a model loaded. Completed media stays with its chat. If a save fails, keep the conversation open and choose **Retry save**. Reopening a long chat restores its transcript, but the next prompt includes only a bounded excerpt.

**Incognito** starts a temporary conversation. Switch it on in the app bar or choose **Incognito chat** in All chats. Switching away discards that temporary conversation after confirmation if it contains a draft or messages. Earlier saved chats stay in the library. Incognito cannot read or contribute to cross-chat recall. Branches from temporary chats also stay temporary.

### Knowledge graph

Open **All chats → Knowledge graph**. Choose a topic to zoom into its branch. Long titles wrap, and you can scroll to the last conversation. Tap a title to inspect its summary and tags. **Open chat** returns to the conversation. **Connections** shows its neighbors.

<div class="screen-gallery cols-2" markdown="1">

<figure markdown="1">

[![The Botany topic with Wildflowers and its follow-up Pollination](assets/screenshots/graph-branch.png){ loading="lazy" }](assets/screenshots/graph-branch.png)

<figcaption>Follow a branch</figcaption>
</figure>

<figure markdown="1">

[![Selected Wildflowers conversation with summary, Connections and Open chat](assets/screenshots/graph-selected.png){ loading="lazy" }](assets/screenshots/graph-selected.png)

<figcaption>Open a chat</figcaption>
</figure>

</div>

Back returns to the same overview. Another Back restores your search and position in All chats. Pinch or double-tap the overview to zoom, drag to pan and choose **Fit** to reset. **Show list** gives you a text alternative.

<div class="screen-gallery wide" markdown="1">

<figure markdown="1">

[![Wide dark overview with 11 topics and 54 saved chats](assets/screenshots/graph-wide.png){ loading="lazy" }](assets/screenshots/graph-wide.png)

<figcaption>54 saved chats grouped into 11 topics</figcaption>
</figure>

</div>

The overview includes up to 96 chats, pinned first and then newest first. Each chat appears under its most widely shared tag, with ties resolved in tag order. Untagged conversations use their media type. Follow-ups appear beneath their source when both are visible. Use **View connections** from a search result to inspect an older chat outside the overview.

A focused graph shows up to 16 direct relationships and up to five **Similar** chats. Similarity uses title, summary and tags with at least two meaningful shared words. You can edit automatic summaries and tags to improve matches. [How the local graph is stored](architecture.md#local-conversation-history)

#### Try a follow-up in a different chat

1. In a regular text chat, say “Our Kestrel reading club chose The Secret Garden for April. Suggest one question for the group.” Wait for the reply to finish.
2. Start a new saved chat and ask “Which book did our Kestrel reading club choose for April?” When enough words match, CaraML supplies a short quote from the original chat to the local model.
3. Check the answer against **Source chat** beneath the reply. This link identifies the supplied context. It does not guarantee the model answered correctly. The graph also shows the follow-up beside the earlier chat.

For direct quantity or time questions, CaraML checks digits before displaying the answer. If the reply supplies an unsupported number or omits the number, the app shows a labeled quote from the saved chat instead. This check does not verify every statement or calculation.

The lookup uses previous user messages, edited titles and edited summaries. Incognito neither supplies nor receives this context. Images and videos appear on the graph but do not use cross-chat recall. Deleting a source removes its links. Text already written in other chats remains there.

## Device and privacy settings

Use **Settings → Your device → View details** for memory and storage readings. **Manage downloads** opens the local file list. Add or change speech models under **Voice & dictation → Manage**. **Privacy & inference** lets you clear recent model views and performance measurements separately.

<div class="screen-gallery cols-3" markdown="1">

<figure markdown="1">

[![Appearance and local model settings](assets/screenshots/app-settings.png){ loading="lazy" }](assets/screenshots/app-settings.png)

<figcaption>Settings</figcaption>
</figure>

<figure markdown="1">

[![Your device with memory and storage readings](assets/screenshots/app-device.png){ loading="lazy" }](assets/screenshots/app-device.png)

<figcaption>Check storage</figcaption>
</figure>

<figure markdown="1">

[![Controls for local history, model activity and performance measurements](assets/screenshots/app-privacy.png){ loading="lazy" }](assets/screenshots/app-privacy.png)

<figcaption>Privacy &amp; inference</figcaption>
</figure>

</div>

On wider screens the sidebar stays visible. On a phone, dismissing the search keyboard keeps it closed when you reopen the menu by touch. Choose **Keep things still** in Settings to reduce motion or switch off **Soft glass** for opaque backgrounds.

<div class="screen-gallery wide" markdown="1">

<figure markdown="1">

[![Dark Models page with the navigation sidebar and model catalog](assets/screenshots/app-models-wide.png){ loading="lazy" }](assets/screenshots/app-models-wide.png)

<figcaption>Models on a wide screen</figcaption>
</figure>

</div>

## Product screenshots

The [screen review guide](development.md#screen-review) explains how the JVM tests capture these production composables with fixed example data. The tour uses dark mode throughout. The [benchmarks](benchmarks.md) separately document physical-device runs.

[Earlier Pixel walkthrough and transcript](capture-archive.md#published-walkthrough) · [Original iPhone capture](capture-archive.md#iphone-capture) · [Physical-device measurements](benchmarks.md)
