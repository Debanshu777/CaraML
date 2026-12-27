---
description: Choose GGUF language models, supported ONNX bundles, or diffusion models for CaraML. Understand memory requirements, gated Hugging Face models, and acceleration limits.
---

# Choose a model

CaraML discovers models through Hugging Face Hub. Being visible in search does not guarantee that a model's architecture, files, memory needs, or license are suitable for your device.

| Workload | Engine | Start with |
| --- | --- | --- |
| Text chat | llama.cpp | A small instruct model in GGUF format |
| ONNX text chat | ONNX Runtime | A complete supported decoder bundle, not an isolated `.onnx` file |
| Text to image | stable-diffusion.cpp | A model and component set listed in the diffusion report |

## Android and iOS onboarding models

On Android and iOS, **Install models** starts with [LiquidAI LFM2.5 350M QAD Q4_0](https://huggingface.co/LiquidAI/LFM2.5-350M-GGUF/blob/657e078c94084481950a2d555a941481f715536b/LFM2.5-350M-QAD-Q4_0.gguf) under the [LFM Open License v1.0](https://huggingface.co/LiquidAI/LFM2.5-350M-GGUF/blob/657e078c94084481950a2d555a941481f715536b/LICENSE). Both speech options are off by default. Choose **Maybe later** to skip the downloads or use **Models** for another GGUF. [Compare sample answers and speed](benchmarks.md#small-chat-models-on-pixel-9).

| Setup choice | Download | Model files on disk |
| --- | ---: | ---: |
| **Chat only (default)** | **209.2 MiB** | **209.2 MiB** |
| Chat and multilingual dictation | 308.0 MiB | 308.0 MiB |
| Chat and English read-aloud | 244.9 MiB | 277.3 MiB |
| All three | 343.8 MiB | 376.1 MiB |

The version 3 [catalog](https://github.com/Debanshu777/CaraML/blob/main/app/composeApp/src/commonMain/kotlin/com/debanshu777/caraml/core/download/OnboardingModelCatalog.kt) pins 219,312,832 bytes for chat. Whisper tiny INT8 adds 103,609,903 bytes. KittenTTS Nano v0.8 INT8 adds 37,526,463 bytes, plus 33,954,515 bytes of prepared voice files on disk. Totals use exact bytes before rounding. Allow extra space for the app, temporary files, metadata and other models.

**Start chatting** is available once chat verifies. To add speech later, open **Settings → Voice & dictation**, choose the missing option and press **Install models**. Verified files are reused. Existing SmolLM2 installations keep their original names and storage. You can download LFM2.5 from **Settings → Voice & dictation** and choose it in the chat picker. The old file remains available until you remove it from **Downloads**.

Whisper and Kitten run through sherpa-onnx. The [Whisper bundle](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-tiny/tree/65176e2deb88badc814a94058666cadccc29b61c) includes the encoder, decoder and token table. **Dictate** asks for microphone access. Recordings are limited to 120 seconds on Android and 60 seconds on iOS. CaraML splits them into balanced clips of at most 29 seconds without overlap or voice activity detection. Words near the cuts can be missed. Setup checks each capability separately and offers repair if files go missing. [Original model research](research/onboarding-models.md#model-selection)

The original preview’s GGML dictation file has its own storage identity. Select **Dictation** in setup to install the current ONNX bundle.

Read-aloud handles up to 2,000 input characters on Android and 4,000 on iOS. Within those limits, CaraML splits English text into passages that fit Kitten’s 400-token input and joins their audio for playback. Both platforms limit generated audio to three minutes.

## Chat and speech controls

Leaving the app cancels a pending microphone request or recording. Return to Chat and tap **Dictate** again to start. If you edit the draft during transcription, **Insert transcript** replaces your current selection.

Model selection, speech and Send or Stop share a compact toolbar. A named icon represents the model when space is tight. The microphone starts dictation. Recording exposes Stop recording and Discard, while transcription offers Cancel. A speaker reads the reply, changing to Pause or Resume with a separate Stop playback action.

See [both token indicators in the app tour](demo.md#understand-the-two-token-counts). Tap the token count during or after a reply to show the count and measured speed (`tok/s`) underneath. The count includes reasoning. During generation the ring beside Stop tracks context usage when a positive limit is available. Tap it to see used / total tokens. The ring fills at the limit. A missing speed or limit stays unavailable until the model reports it.

The context window holds the model’s instructions, conversation and generated tokens. Before a new turn, CaraML checks whether the window is at least 85% full. If needed, it summarizes earlier text with the local model and keeps recent excerpts. When a window fills mid-answer, CaraML uses short excerpts of earlier turns, the request and the end of the reply to resume quickly. This can omit older details. The visible transcript stays intact. Automatic continuation stops after two restarts to bound battery use if the model keeps writing.

## Find and manage models

The Models page opens to a full-width search field with Filters at the trailing edge. The app bar opens Downloads. Open **Settings → Your device → View details** for device information. The navigation and search actions retain 48 dp touch targets. Downloads shows the combined recorded size of the visible models when all sizes are available. This value changes with your search. Device shows total disk use separately from model storage. Filters uses a small active-filter dot. Long-press Downloads or Filters (or hover with a pointer) to read its label and count; screen readers also announce the count. Pull down on the results while they are at the top to focus search. The current query stays in the field. **Your device** shows storage and device capabilities, with recommendation profiles available on supported configurations.

Use **Filters** to select the model type, text format, sort order, and eligible GGUF parameter range. The badge counts applied groups. The default Text, GGUF, and up-to-6B range shows 3. Text with ONNX shows 2, and Image or Video shows 1. Use **View models** to apply changes. **Reset** restores the defaults in the panel.

The initial search page shows up to four recently viewed models. A single recent model uses the full row, as do entries at large text sizes. History retains up to 20 summaries. Typing a query or applying filters hides the recent section for the rest of the visit. **Search results** indicates an active query. A complete sharded model or ONNX bundle counts as one downloaded variant. Counts use committed artifact identities and current file sizes. Full integrity checks run separately.

**Hide oversized** removes loaded entries with an explicit **Too large** memory estimate. Models marked **Tight fit** or lacking a reading stay visible. **Show all** restores the list. If every loaded result is hidden, you can reveal it or request the next page when one is available. This filter runs locally and does not authorize loading.

Use **Copy model ID** in details to copy the full `owner/model` identifier. In **Device**, choose **Manage downloads** to inspect the files behind your storage total. Choose **Select** or long-press a file to enter selection mode. Search keeps selected files visible. Back cancels selection before leaving Downloads. Removing an ONNX installation also removes unreferenced companion files. Files shared with other installations remain.

Open **Downloads** to manage the active queue or find local models by repository, filename, or author. Long-press a local model to select downloads for removal. Going back restores the previous search.

### Catalog results

Language-model search and browse use Hugging Face’s `/models-json` catalog with format, app, parameter-range and sort filters. Results include the server match count and author avatars when available. Avatars can fall back to initials if unavailable. The server currently returns 30 entries per page; CaraML loads at most 256 repositories per query and assesses a bounded subset. A match count describes catalog results, not verified device compatibility. Changing search or filters starts a new query.

Model rows display `owner/model` in a single title: the owner and first `/` use smaller, regular-weight text in secondary text color, while the model name remains semibold in primary text color. Names without a separator use primary text color throughout. Details uses the same inline styling, falling back to the model author when the ID has no owner.

Search rows supply optional parameter counts; zero counts are treated as unknown. Recommendation assessment separately reads model details, files and configuration at an immutable revision. Catalog tags, filters and parameter counts do not establish executable compatibility.

### Model details

Details uses an inline `owner/model` title with a smaller, regular-weight owner and a semibold model name. The full name always wraps, with no expansion control. Only the model-name portion is a link: its dotted underline opens the publisher’s Hugging Face model card. Parameter/download/like metrics, task, license, and the compact fit badge remain in the overview. The app bar initially shows the back control, then reveals the model name when the expanded title scrolls behind it. It uses the same blur, tint, and fade as search; disabling Soft effects uses the shared opaque fallback. The author avatar and title retain their search-to-details transitions and reduced-motion behavior.

The publisher excerpt loads independently of the file list and is fully expanded at every text size. It remains above all three tabs, including Model card, so switching pages preserves the overview and tab position. The Model card page also retains the complete publisher article. It has no Read more/Less control or separate model-card button. This overview is bounded publisher prose; the complete document appears in the Model card tab. Missing or unreadable cards do not block downloads; curated diffusion descriptions remain a fallback.

**Variants**, **Model card**, and **Technical details** use flat text tabs with a short ink indicator and horizontal swipe navigation at phone and desktop widths. Variants opens first. Once the tab row reaches the top bar, it pins directly below it with the same frosted background. Tap a pinned tab or swipe the pager to begin the selected section below the tabs; selecting the current tab keeps its reading position. Scrolling back toward the overview returns the row to its original place. One vertical scroll area keeps long descriptions and all three tabs reachable at large text sizes; the tab labels wrap and technical values stack below their labels when text is enlarged. The divider above the tabs spans the content pane edge to edge; file dividers start at the filename column and extend to the trailing edge, while text and download controls retain their gutters. Distinct variants lead with quantization labels and show the exact filename. Artifact identity, grouped downloads, progress, pause/resume/cancel/retry, and diffusion installation are unchanged. Compact diffusion layouts keep the install action below the Variants page; wide layouts put it inside that page.

The active model’s metadata, files, and README survive configuration changes while the ViewModel is retained. The selected tab and scroll offset restore with the screen, including when rotation changes between compact and persistent navigation layouts. Returning to the same model reuses its remote request and loaded document while refreshing local installation evidence. Removing a model through Downloads therefore restores its download action when details reopens, including when an earlier completed transfer remains in the queue history. Opening another model or browse mode starts a new request. Explicit retries still fetch again. Markdown is prepared once per fetched document and reused when switching tabs. This is an in-memory lifecycle policy, not a persistent offline cache: process restart loads data again.

**Model card** renders the repository’s full `README.md` at the same immutable revision as its files, within the 256 KiB document limit. It supports headings, lists, code, images, and horizontally scrollable tables with wrapping cells. Relative document links open the pinned repository location; relative images load from that revision’s file endpoint. Fragment links open the matching section on Hugging Face. YAML front matter is hidden, and common HTML image/layout wrappers are adapted for native rendering. Complex HTML widgets, embedded video, and mathematical typesetting are not supported. Images need network access and show loading/failure feedback; failed images have an Open image action. Missing cards, oversized cards, and load failures stay inside this tab; retrying does not reload downloads. Oversized or restricted cards offer a direct Open on Hugging Face action.

Technical details groups available facts into **Model specifications**, **Usage**, **Repository**, **Tags**, and **Device fit**, with clear headings and separate surfaces. Parameter count and context are prominent metrics; architecture/library, task/languages/base model, and license/dates sit in their corresponding groups. Tags wrap individually. Empty metadata sections are omitted. **Advertised context** is the model’s reported limit; CaraML’s device context may be lower. Repository-wide storage is not presented as a selected download’s size.

The overview no longer repeats a suggested filename and its size. **Memory estimate · compatibility unverified** is CaraML’s provisional browse-fit explanation, in the Device fit section of Technical details. It uses model/file metadata, workload estimates, and a device resource snapshot; it is not publisher copy or proof that the model can run. The estimate remains provisional when runtime compatibility is unknown, and stale readings are identified. The displayed provisional candidate is chosen by the existing recommendation logic, which sorts by download size and favors a single-file candidate; this can produce an auxiliary-looking filename such as `steer.gguf`. Removing the overview summary does not change artifact classification, fit policy, or native-load admission.

| Information | Source | Current presentation |
| --- | --- | --- |
| Parameters, downloads, likes, task, license | `/api/models/{id}` and `cardData` | Compact header; absent values are omitted |
| Advertised context, architecture, languages, base model, dates | `gguf`, `config`, and `cardData` | Technical details tab |
| Publisher description | Revision-pinned `README.md` | Full Markdown in Model card; bounded overview excerpt; linked model name |
| Variant size and complete bundle members | Revision-pinned file tree and existing artifact assessment | File list and install plan |
| Datasets, evaluations, newer model versions, custom license links | Optional model-card metadata | Possible future additions; not displayed in this pass |

Hugging Face separates [model-card metadata from its prose](https://huggingface.co/docs/hub/model-cards). These fields vary by repository. Publisher benchmarks, task tags, and advertised limits do not replace CaraML’s device-fit assessment.

## Device guidance and privacy

When the selected model needs safer settings, CaraML can try one alternative for that same installation. A brief **Optimized model settings for your device** notice confirms success. No other model is downloaded. A lower resolution, fewer video frames, a risky load or a retry after a suspected crash requires your confirmation. If memory is insufficient, free memory or choose a smaller model.

The Models suggestion compares language models in the loaded results. Choose **Quick replies**, **Balanced** or **More context** to change how assessed results rank while browsing. **Use saved** restores your profile. The choice leaves your safety margin and saved settings alone.

A recommendation needs a compatible plan with room for memory and storage. **Why this model?** explains the assessment. If compatibility is unknown, **Possible fit** identifies a specific variant whose memory and storage estimates look promising. It favors the smaller download in this case. When no reliable pick is available, CaraML can suggest how to address tight memory, oversized models or a storage shortfall. **View model** opens details. You still choose the file and confirm the download, and CaraML checks device resources again before loading.

**Your device** explains low memory, heat, power saving or unavailable readings. Refresh to resample resources and check cached candidates again. If the reading fails, suggestions stay hidden until another check succeeds. These estimates depend on current device conditions.

In **Settings → Privacy & inference**, **Clear views** removes recent model visits and the recovery copy. **Reset data** removes local performance observations. New runs can add measurements again. Both actions ask first and leave safety blocks, preferences, installed files and [text chats](demo.md#saved-and-temporary-chats) intact. Model browsing and downloads contact Hugging Face. Inference runs on this device.

## GGUF language models

The chat bridge distinguishes user text from model control tokens in structured chat templates. The engine update does not expand the app’s validated model or quantization lists.

For an initial smoke test, the project has exercised small models from the SmolLM2, Qwen2.5, Qwen3, Gemma 3, and LFM2 families. Exact checkpoints, quantizations, and results are in the [benchmark reports](benchmarks.md). A different export of the same family can behave differently.

Choose an **instruct/chat** variant and check its model card. Projector, adapter, and auxiliary GGUF files are not standalone chat models. Download all shards when the selected model is split.

Smaller quantizations usually reduce weight storage, but quality and runtime memory vary. Context length, KV cache, batch size, and native working buffers also consume memory. CaraML's admission checks can reject a model that fits on disk but does not fit the current memory budget.

On Android, LFM2 models with tied embeddings can share file data between CPU input lookups and a separate Vulkan output projection. After upload, the loader lets Android reclaim complete pages of the input mapping. Savings depend on which rows the conversation uses. The [Pixel 9 study](benchmarks.md#pixel-9-inference-speed-and-vulkan-memory) measures this separately from GPU buffers.

## ONNX bundles

Supported bundles include graph, configuration, tokenizer, and any external tensor data at a single Hub revision. The current implementation targets a specific set of causal text decoder layouts, float32 logits and KV caches, and supported byte-level BPE tokenizers. Empty or undersized logits are rejected before sampling on Apple and Java runtimes. Java cache dimensions are checked during load, and temporary input tensors are released when preparation fails.

FP16 caches/logits, SentencePiece tokenizers, arbitrary chat templates, vision, audio, and ONNX diffusion graphs are outside this implementation. Read [the ONNX compatibility contract](https://github.com/Debanshu777/CaraML/blob/main/plugin-onnx/README.md) before selecting an export.

The app uses CPU for the validated dynamic-cache exports. Provider availability alone does not establish GPU or NPU execution. WebGPU and other provider experiments are documented separately and are not default app features.

## Diffusion models

Some models need additional text encoders or a VAE. Use the app's model-specific install plan; downloading a single weight file may be insufficient. Start from the [five-model Android diffusion report](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/diffusion/README.md), which records image size, steps, backend, outputs, and limitations.

During generation, compatible image models can show a rough color projection. Its colors and shapes can differ substantially from the final decoded image. Short jobs can finish between polls, and some architectures have no projection. An illustrated sky fills the waiting area in those cases. A preview needs no extra decoder download. The step counter tracks sampling only, so the image can still be decoding after the last step.

Image generation can take considerably longer and use more memory than a short chat response. SDK diffusion support is narrower than the app's install pipeline: see [SDK limits](architecture.md#current-sdk-limits). The presence of a Videos navigation destination does not establish a validated video-generation workflow.

## Removing incomplete installations

Downloads can remove selected partial or damaged installations even when payloads are missing or fail checksum validation. Shared files and other installed variants remain protected. File cleanup uses contained, non-symlink paths; it never recursively removes a repository root. If a legacy directory or damaged metadata cannot establish which bytes belong to the selected record, the catalog entry is removed with a cleanup warning and those bytes are retained.

## Download cancellation

Once cancellation cleanup finishes, you can install the bundle again from Details.

If a download fails on the details page, check the message before retrying.
For a storage warning, compare the required and available space. If storage is
inaccessible, check access to the model directory. You can return to Downloads
to see the current transfer state.

The download queue shows cancellation as pending until the platform has stopped and staged checkpoints are cleaned. **Cancellation cleanup pending** remains visible if cleanup is interrupted or fails; choose **Retry cancellation** to retry. Startup also retries persisted cleanup. Published completed files are retained. Terminal failure history does not displace active or paused downloads from the queue, and Details controls resolve the exact persisted task.

## Network access and model licenses

Public model browsing and downloads use the network. Gated repositories may require a Hugging Face token and prior acceptance of their access terms. Never paste tokens into bug reports or recordings.

Model weights retain their own licenses and usage restrictions. CaraML's license does not grant rights to third-party models, and a model's license does not grant commercial rights to CaraML. Review both before use.

In short landscape windows with the keyboard open, Chat places the draft beside its model, microphone, Send and navigation icons. The editor scrolls horizontally on one line so the controls retain 48dp touch targets. Closing the keyboard restores the normal composer layout and conversation header. If editing began in the short layout, that focused editing session stays single-line until focus leaves the field; the next normal session supports multiline editing. Opening navigation from that compact row ends editing focus and dismisses the keyboard before revealing the panel; the draft is retained. Existing-conversation rotation retains the draft and active editing session; an open modal panel stays open. Initial empty-chat rotation currently preserves the draft but can lose editor focus and IME when navigation becomes persistent. An enlarged drawer can also retain a scroll offset that partly clips its header after return to portrait; Close remains usable.

Models filters keep their Apply action visible in short landscape sheets. The Type/Sort/Size section list and filter choices scroll within the remaining space; drafts remain staged until **View models** is selected.
