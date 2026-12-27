---
description: Watch CaraML run local Qwen2.5 chat and SD-Turbo image generation on a real Pixel 9. Includes product screenshots, captions, and reproducible rendering tools.
---

# CaraML demo

## Published walkthrough

<video controls playsinline preload="none" poster="../assets/demo-poster.jpg" aria-label="CaraML local AI product walkthrough; text transcript follows">
  <source src="../assets/caraml-demo.mp4" type="video/mp4">
  <track kind="captions" src="../assets/caraml-demo.vtt" srclang="en" label="English" default>
  Your browser does not support inline video. Use the download link below.
</video>

[Download the MP4](assets/caraml-demo.mp4) · [Poster](assets/demo-poster.jpg)

The recording shows the earlier app layout. In current CaraML builds, search opens
directly from **Models**, and transfers and installed models live on **Downloads**.
See [Find and manage models](models.md#find-and-manage-models) for the current flow.

Mobile setup starts with **LFM2.5 350M QAD Q4_0**. Tap **Dictation** or **Read aloud** to include either optional model. Both start unchecked. Check the total under **Install models** before downloading. Each row shows its own transfer, verification and recovery status.

**Start chatting** appears when chat is ready, even if speech is still downloading. Each speech control appears after its model verifies. **Maybe later** skips setup and **Continue later** leaves requested downloads running. Open **Settings → Voice & dictation → Manage** to check installed speech models or add one later. Once both speech models are ready, the setup shortcut disappears from the empty Chat screen. The expanded composer shows **LFM2.5 350M** when space permits. The picker and accessibility label retain the full name. The published video predates this setup flow.

## Transcript

| Time | Visual and message |
| --- | --- |
| 0–4 s | “Your models. Your device.” CaraML's real Android start screen introduces local AI with Kotlin Multiplatform. |
| 4–14 s | “An idea in. An answer out.” A real Pixel 9 recording shows Qwen2.5 3B responding to “Give me three short names for a robot gardener.” |
| 14–19 s | “Choose your engine.” The installed model library introduces llama.cpp and ONNX Runtime for local text generation. |
| 19–21 s | “Picture it. Create it.” A real CaraML generation-in-progress recording introduces stable-diffusion.cpp. |
| 21–27 s | The completed SD-Turbo image is shown inside CaraML on the Pixel 9. |
| 27–32 s | “Make it local.” The completed conversation and repository URL invite developers to build CaraML. Commercial use requires permission. |

The generated answer was **BotTend**, **GreenBot**, and **SoilMate**. No voiceover or music is included; all explanatory copy is on screen and in this transcript.

## Capture details

The published demo was captured before the default Android and iOS onboarding setup. To exercise the current Android first-run setup, dictation, and reply playback, build the Android app and use the [physical-device journey](benchmarks.md#android-onboarding-setup-and-offline-journey). No iOS device journey has been recorded yet.

- Captured **7 November 2026** from the installed CaraML Android app on a physical **Google Pixel 9, Android 17**.
- Chat model: **Qwen/Qwen2.5-3B-Instruct-GGUF**, `qwen2.5-3b-instruct-q4_k_m.gguf`, already downloaded.
- Image model: **Green-Sky/SD-Turbo-GGUF**, `sd_turbo-f16.gguf`, revision `19a31586d02d64a73b4419bc193b3ecfaf38e1f0`. The app downloads and verifies the weights before loading them.
- Image prompt: `A tiny blue robot watering flowers in a sunny garden, clay art, soft lighting`. Runtime logs record **512 × 512, 2 steps, CFG 1, Euler**, Vulkan diffusion with CPU text encoding, and the full untiled VAE.
- The conversation, model library, and image-generation screens are real app captures using public sample prompts.
- This is an **edited product walkthrough, not a benchmark**. Chat and image-generation footage is trimmed, and the completed image uses a held screenshot. Explanatory titles sit outside the captures. The eight-second image segment does not represent generation speed. The original chat capture did not independently record its runtime backend or exact APK commit.
- Use the [benchmark reports](benchmarks.md) for measured performance and complete workload conditions.

<details markdown>
<summary>Image-capture build provenance</summary>

The image-generation capture uses the Android Debug app built from [commit f0b1f2d](https://github.com/Debanshu777/CaraML/commit/f0b1f2d3055d97e54e4860bc2471801e6a8ca2ce). APK SHA-256: `b255501702014f9ba6d0f4efd4c4a70cc4e529a75cefd2f5da4e34aad4a33211`. Model SHA-256: `748f890c075c5d36df93a5ca47e382c7242cd10c2d1084861727f64fb4336540`.

</details>

## Current app screens

In Models, expand the priority beside the device suggestion. Capture the model name, variant and evidence together. An unverified **Possible fit** must keep its qualification visible. In **Settings → Privacy & inference**, check both confirmation dialogs and cancel when capturing a device with real data.

To verify workspace isolation, edit a starter in Chat, switch to Images and write a different prompt. Returning to Chat should restore the first draft and cursor.

These shared Compose renders use sample models and device readings. Setup explains what each voice option does. Models shows **Hide oversized** when it has a memory verdict to filter. On a phone, choose **Models** in the Chat drawer. The Chat preview slides back into place before the catalog appears. After you dismiss the search keyboard, opening and closing the drawer by touch keeps it closed. From the sidebar, open **Settings → Your device → View details**. Choose **Manage downloads** to review files behind the storage reading. In Settings, use **Sections** to jump directly to Generation or Runtime.

![Local AI setup and optional speech downloads](assets/screenshots/app-setup.png){ width="240" }
![Model search with the Downloads action and filter control](assets/screenshots/app-models.png){ width="240" }
![Device storage scale and available memory readings](assets/screenshots/app-device.png){ width="240" }
![Settings with appearance, motion and local model controls](assets/screenshots/app-settings.png){ width="240" }

![Wide dark Models page with a persistent navigation sidebar](assets/screenshots/app-models-wide.png){ width="840" }

[Reproduce these screens](development.md#screen-review) or [review the chat and image controls](#current-chat-screens). The [Pixel 9 measurements](benchmarks.md#navigation-scrolling-and-search) cover navigation, scrolling and opening and closing the search keyboard. The historical phone captures below show earlier versions.

## Product screenshots

In the current app, opening an installed model from Model Hub takes you to the matching workspace. Chat waits for loading to finish before accepting a new prompt. The captures below illustrate the original navigation and screens.

If you stop image or video generation before its result reaches the conversation, CaraML discards any files written for that turn. If Model Hub cannot fetch a model’s file list, the details screen offers a retry.

Model search and Downloads share compact rows. Search shows author avatars, server match counts, and model metadata. Downloads shows local file sizes, readiness, and selection controls. Open a search result to inspect model details or choose an installed model from Downloads to return to its workspace.

![CaraML Models on Pixel 9 showing Downloads in the app bar, Filters in search, and four recent models](assets/screenshots/model-search-pixel.webp){ width="320" }

![CaraML Models in dark mode with contrasting raised-button rims](assets/screenshots/model-search-pixel-dark.webp){ width="320" }

Captured in light and dark mode on a physical Pixel 9 running Android 17 on 14 November 2026. The four Recently viewed cards come from opening the corresponding Hugging Face models in the app. The refined hierarchy uses subdued history cards, a stronger Explore models heading, a shorter gap below search, lightly raised icon controls with 48dp touch targets, consistent dark shadows and subtle dark-mode rims, and a small active-filter dot in place of a numeric badge. The dark capture also shows the app-wide elevation palette: brighter raised containers over a quieter background. These historical captures show the earlier raised controls; the current composer and divider treatment is documented below.

![Dark Chat raised composer](assets/screenshots/dark-chat.webp){ width="240" }
![Dark Settings controls](assets/screenshots/dark-settings.webp){ width="240" }
![Dark filter sheet](assets/screenshots/dark-filters.webp){ width="240" }
![Dark Device cards](assets/screenshots/dark-device.webp){ width="240" }

The promotional captures below use the earlier layout.

Four coordinated product cards use Flow, the midnight-blue flower theme, and real app captures. Download the **1080 × 1920 PNGs** for presentations and future listing artwork; the README and docs load smaller WebP previews.

| Product card | Full-size artwork | Original capture |
| --- | --- | --- |
| Ideas in. Answers out. | [Local chat PNG](assets/product/01-local-chat.png) | [Pixel 9 chat](assets/screenshots/chat.png) |
| Your models. Your choice. | [Model library PNG](assets/product/02-model-library.png) | [Pixel 9 models](assets/screenshots/models.png) |
| Picture it. Create it. | [Image generation PNG](assets/product/03-image-generation.png) | [Pixel 9 SD-Turbo result](assets/screenshots/diffusion.png) |
| Feels at home. On iPhone. | [iPhone PNG](assets/product/04-iphone.png) | [iPhone 13 start screen](assets/screenshots/ios.png) |

The layouts add headlines, backgrounds, and generic device frames. App content and colors remain as captured; Flow and the blue palette apply to the surrounding documentation artwork. These are promotional assets for this source-distributed project, not links to an App Store or Play Store release.

## iPhone capture

![CaraML on a physical iPhone 13](assets/screenshots/ios.webp){ width="320" }

Captured on 7 November 2026 after a successful Xcode Debug build and installation on a physical iPhone 13. This is the initial chat screen, not an iOS inference run; earlier measured iPhone workloads are in the [ONNX/GGUF report](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/onnx/README.md).

## Recreate the video

The short story structure is inspired by [Brag](https://github.com/latent-spaces/brag). This native-app demo is composed locally with FFmpeg using actual device footage; it does not require Brag, Hyperframes, a hosted video service, or an API key.

```bash
python -m pip install -r tools/docs/media-requirements.txt
python tools/docs/render_demo.py --chat-video build/caraml-android-raw.mp4 --image-video build/caraml-diffusion-raw.mp4
```

Run after [setting up the docs environment and cover artwork](maintaining-docs.md). Supply your own raw Android chat recording, with the sample prompt sent around five seconds into the clip. Update the PNG screenshots in `docs/assets/screenshots/`, including `diffusion-progress.png` during real generation and `diffusion.png` after completion, then review the video before publishing. The renderer uses the app's bundled fonts and blue-flower background, and writes the MP4 and poster to `docs/assets/`. The cover renderer produces the social image separately. The video renderer also creates lossless WebP copies of the screenshots for faster page loading. Raw footage and intermediate clips stay in ignored `build/`.

The optional image recording should show generation underway at eight seconds. Omit `--image-video` to use the real progress screenshot instead; update the transcript to identify that segment as a still.

For a fresh capture, open CaraML, enter a public sample prompt, and record with Android's screen recorder or `adb shell screenrecord`. Keep only app content; do not include notifications, access tokens, or personal conversations. Recheck model labels and the transcript after changing footage.

Model rows show status through distinct icons and theme-aware colors, with full screen-reader descriptions. Details use the same recommendation presentation with visible text. Pipeline tasks appear as compact, noninteractive tags.

Model row compatibility appears as a tinted icon-and-text tag alongside the metrics, wrapping on narrow screens: green for likely fit/usable, amber for tight/risky, red for too large/incompatible, and neutral for checking or unknown evidence. Icon shapes and accessibility descriptions distinguish states without relying on color. Details keep the same verdict icon and color alongside explanatory text. Task names appear in rounded tags.

Shared model-row dividers align with the title column after the avatar and extend through the list’s trailing gutter to the content-pane edge.

Model-row avatars and selection icons are vertically centered beside the complete row content.

Model rows and details display `owner/model` as one title, with a smaller, regular-weight owner and slash in secondary text color and a semibold model name in primary text color. Existing device captures predate this typography treatment; when refreshing them, check size, weight, and color in light/dark mode, natural wrapping at large text sizes, and a model name without `/`.

Model search and Downloads now use the same `ModelRow` renderer and presentation-state contract. Existing row captures and interaction checks cover the shared layout; Downloads selection and setup repair, and search recommendation details remain distinct actions supplied by their callers.

## Model details captures

The current details screen uses the same frosted header configuration as search and shows the publisher excerpt fully expanded on every tab. The header reveals a compact model name once the main title scrolls out of view. The model-name portion of the inline title opens the publisher page and has a dotted underline. Variants, Model card, and Technical details use a flat text tab row with a short ink indicator and horizontal swipe navigation, including on desktop. The tab row pins directly below the top bar while scrolling, and selecting a pinned tab brings the start of that section into view. The full model name wraps without an expansion control. At enlarged text sizes the tab labels wrap, keeping every destination visible. Model card shows the complete README with images, tables, and relative links; the complete overview remains above this tab. Technical details separates prominent model specs, usage, repository dates/license, tags, and device fit into headed groups. The section divider spans both content edges; each file divider starts at the filename and reaches the trailing edge. The overview keeps the fit badge, while provisional fit explanations and their source are in Technical details. Avatar/title transitions, exact download actions, and reduced motion remain supported.

The reader and layout were checked again on **15 November 2026** in the debug app on the same physical Pixel 9. Live `Zyphra/ZONOS3-Mini` verified its README banner and article, and `HauhauCS/Qwen3.5-4B-Uncensored-HauhauCS-Aggressive` verified a complete long title, grouped technical facts, formatted context count, and final-section clearance above system navigation. Separate JVM fixtures verified light/dark rendering, all three tabs at 320dp/200% text, wrapping tables, keyboard activation, relative links, and deterministic image success/failure. A follow-up check on the live `HauhauCS/Qwen3.8-27B-Uncensored-HauhauCS-Aggressive-MTP-GGUF` page verified that Model card retains the overview, the header uses search’s shared frost settings, and scrolling past the main title reveals the compact header name. The sticky-tab update was also checked while reading further down that live README and switching directly to Variants and Technical details; their first content remained below the pinned row. The final lifecycle check rotated the Pixel between portrait and landscape on this page: Model card remained selected, and an idle round trip restored the same visible README and tab coordinates. Switching through all three pinned tabs also passed after rotation. The original portrait rotation-lock setting was restored. These checks did not include iOS or a full screen-reader audit.

The device captures below predate the frosted back-only header, three text tabs, grouped technical details, expanded excerpt, inline link, and divider changes. They document the earlier screen. Current JVM renders use fixture data and must not be presented as live Hub captures.

![Light model details with compact publisher information and variant choices](assets/screenshots/model-details-pixel-light.webp){ width="320" }
![Dark model details with a selected variant and contrasting radio control](assets/screenshots/model-details-pixel-dark.webp){ width="320" }

Captured from the debug app on a physical Pixel 9 running Android 17 on **14 November 2026**, using live data for `unsloth/Qwen3-4B-Instruct-2507-GGUF`. Both themes show the same manually selected IQ4_NL variant, including the restrained row tint, flat action icon, and equal side gutters. The small green number is the phone's refresh-rate overlay. These captures are resized for documentation; no model download was started. The review also checked selected-and-expanded filenames in both themes, light/dark rendered contrast, a wide layout, and 200% text fixtures. Fixtures verify layout and are not presented as live Hub data.

Capture the actual app after opening a model from search. Check that the title starts clear of the frosted back-only header, then scroll content behind it and verify that the model name appears in the header. Scroll back and verify that the header name disappears without a layout shift. Check that the expanded description stays visible when switching tabs, tap only the model-name link, scroll well into a README and switch the pinned tabs by tap and swipe, verify that short sections start below the row, scroll back to unpin it, and inspect README images, wrapping tables and relative links, the technical groups, edge-aligned dividers, long filenames, dark mode, and a narrow layout at 200% text size. Rotate while reading a model card and confirm the selected tab and reading offset restore without a loading reset, then switch through all three tabs. Repeat with Soft effects disabled to check the opaque fallback. The model-card request must not delay file selection or replace an older/newer route’s text. Do not represent Compose fixtures as live Hub data.

### Review cleanup verification

Obsolete Model Hub toolbar/context/summary components were removed from production sources, and their tests now target current controls. This cleanup does not introduce a new screen design; the captures above remain historical evidence, not captures of this change. Recently viewed still shows the same compact cards while storing only display fields, and history persistence no longer delays the file list. Cancellation may show **Cancellation cleanup pending** until staged files are removed; verify retry and restart recovery in the download regressions. No new device screenshots or performance measurements are claimed for this maintenance change.

Retained-details regression checks simulate removal between visits to the same model: installation actions refresh while the retained README and remote request counts stay unchanged. Legacy layout fixtures now pass header/context/snackbar content explicitly. These are automated maintenance checks; no new device captures are included.

## Saved and temporary chats

Expand **Recent chats** to see pinned and recent conversations. Select a title to reopen it in Chat, Images or Videos. Switching modes parks the current draft. **New chat**, **New image** or **New video** starts a fresh draft in the current mode. The action stays available with the list collapsed. Tap the CaraML wordmark or the exposed page to dismiss the drawer. Back and Escape also work.

Open **All chats** next to Settings to search titles, messages, summaries and tags. A preview skips a repeated opening question and shows the answer when available. Rows show tags you set yourself. Automatic tags and the complete summary remain searchable and available in **Edit chat**. Clear the field to see all saved conversations. Creation here uses the last active workspace, including when you arrive from Models or Settings.

New text chats save locally when a reply finishes or stops. You can reopen saved text without an installed model. Completed image and video conversations retain their local media files. Earlier versions only recorded text history, so the update cannot reconstruct past media sessions that were never saved.

Turn on **Incognito** in the app bar or choose **Incognito chat** in All chats to start a temporary conversation in the current mode. Incognito turns stay out of the library. Switching the toggle starts a blank conversation and leaves previously saved messages in history. If you have a draft or messages, the toggle asks before switching. Leaving Incognito discards that temporary conversation.

Use a chat’s menu to pin it, edit its title, tags and summary, or delete it. In the editor, the keyboard’s **Next** moves to tags and **Done** saves. On short screens, scroll the results while the search field stays in place. Use the branch action beside a prompt to edit it in a new chat. Earlier turns are copied when the edited turn finishes. Each branch keeps its own copy even if you remove the original. Branches from temporary chats remain temporary. Reopening a chat restores its visible text. Only a bounded recent exchange is supplied to the model on your next turn.

### Knowledge graph

Open **All chats → Knowledge graph**. The overview shows topic names and counts for up to 96 saved chats, pinned first and then newest first. Each source chat appears under its most widely shared tag. Tag order breaks ties. Chats without tags use their media type. Follow-ups appear beneath their source when both are in the overview. Mint marks text chats, amber marks images and lilac marks videos.

- Tap a topic to focus its branch. Full titles wrap and longer branches scroll vertically. Use the back arrow or system Back to restore the overview. Back from the overview restores your search and place in All chats. Pinch or double-tap the overview background to zoom, drag to pan and use **Fit** to reset. **Show list** provides the same chats with accessible controls.
- Tap a title to see its summary and tags. **Open chat** returns to the original mode. **Connections** focuses on that chat. You can also choose **View connections** from any search result, even an older chat outside the overview.
- A focused graph shows up to 16 direct relationships through branches and shared tags and up to five more chats under **Similar**. Suggestions require at least two meaningful words in common across titles, summaries and tags. A match can be approximate. Follow-ups that used saved information connect to their source chats on an outer branch.

#### Try a follow-up in a different chat

1. In a regular text chat, say “Our Kestrel reading club chose The Secret Garden for April. Suggest one question for the group.” Wait for the reply to finish.
2. Start a new saved chat and ask “Which book did our Kestrel reading club choose for April?” When enough words match, CaraML supplies a short quote from the original chat to the local model.
3. Check the answer against **Source chat** beneath the reply. This link identifies the supplied context. It does not guarantee the model answered correctly. The graph also shows the follow-up beside the earlier chat.

For direct quantity or time questions, CaraML checks digits before displaying the answer. If the reply supplies an unsupported number or omits the number, the app shows a labeled quote from the saved chat instead. This check does not verify every statement or calculation.

The lookup uses previous user messages, edited titles and edited summaries. Incognito neither supplies nor receives this context. Images and videos appear on the graph but do not use cross-chat recall. Deleting a source removes its links. Text already written in other chats remains there.

CaraML creates short local excerpts and keyword tags as chats progress. Choose **Edit chat** to change them. Edits survive later turns. The graph stays on the device and excludes Incognito chats.

These [Compose captures](development.md#knowledge-graph-checks) use sample conversations. The wide overview groups 54 chats by topic. The phone views follow the path from a topic to a connected branch and a selected chat.

![Light overview with 11 topics and their chat counts](assets/screenshots/graph-wide.png){ width="820" }

![Dark phone overview with four topics](assets/screenshots/graph-phone.png){ width="220" }
![Botany branch with a follow-up beneath its source](assets/screenshots/graph-branch.png){ width="220" }
![Selected Wildflowers chat showing its summary, topic and actions](assets/screenshots/graph-selected.png){ width="220" }

For captures use public sample prompts and a dedicated test profile. Older screenshots below predate the history control.

## Composer and reply controls

At normal text size the empty, unfocused composer places the field, model picker, microphone and Send on one line. Focus the field to get more writing room and the model name. Send and Stop share one target. Pressing it briefly shrinks the icon without leaving a ripple. Keyboard focus retains its outline. Large type, dictation and short landscape windows use adapted layouts with named actions and 48dp targets. Recording keeps Stop and Discard. Transcription keeps Cancel. Speaker playback changes to Pause/Resume with a separate Stop action. Copy reply copies the full answer. You can draft the next message while Stop is visible. Sending waits for generation to finish.

Tap the small token count during or after a reply. A strip spans the chat column, with the count including reasoning on the left and measured tokens per second on the right when available. Tap **Hide stats** to close it. If reasoning ends without an answer, **Thoughts** and the count share a row where space permits. Each opens independently. [Saved history](architecture.md#local-conversation-history) retains answers and delivery status. Thoughts and runtime readings are available only in the original session.

While the model writes, the model picker and microphone give their space to context usage. Both controls return when the reply ends. Tap the ring beside Stop to reveal the latest used / total tokens on the same line. Tap the ring again to hide them. The button tints while pressed and shows an outer outline for keyboard focus. Screen readers get both values from the ring in either state. The draft stays the same width as the count grows. A full ring means the reported limit has been reached. The ring stays hidden when the limit is unknown.

Each workspace has six starter ideas. **Shuffle** switches between two sets of three. Tap a row to fill an empty draft. **Change idea** takes you back to the same set until you edit the text. Only **Send** starts generation. If chat is ready and setup is unfinished, **Resume setup** stays in the header while the draft is empty. On first send, the editor moves to the bottom. **Getting ready** shimmers until thinking or answer text arrives. **Keep things still** disables the shimmer. Tap **Thinking** to expand or collapse it.

New text appears directly in the formatted reply. Scroll up to read at your own pace and return to the bottom to follow new lines. Copy and available read-aloud controls replace **Writing** beside the same count. Edit buttons on earlier prompts regain their usual color without moving. Recovery actions let you return to an unsent draft or edit the previous prompt. A saved conversation opens at the start of its latest reply when that reply fills the screen.

When the context fills, **Making room…** replaces **Writing** beside the token count. The existing answer stays visible and writing resumes in the same message. Tap **Stop** at any time to keep the partial answer. The ring tracks the current window while the count spans the whole reply. If the model fills two more windows, cannot make room or returns no more text, **Continue** remains available for a partial answer. A separate output limit can also pause a reply.

For a new image, the moving sky is a placeholder. When the model reports a denoised projection, the preview sharpens with the reported steps. Only a saved image appears as the final result. Turn off Soft glass to skip preview blur. On Android, blur requires Android 12 or newer. Reduced motion keeps the illustration still and removes the animated reveal. Neither setting disables progress labels.

The app bar stays in place as messages scroll. Its frosted color comes from the background artwork, so new lines of text don’t change the blur. The Chat header shows whether Incognito is on. Message placement distinguishes user and assistant content without repeated You/CaraML/Done rows. Errors, incomplete replies and real waiting/generation phases remain explicit. The background uses three colors from your theme. The strongest color moves down with the editor on first send, leaving space to read the reply. Fine grain stays still as the colors drift behind the frosted editor. The drift pauses while you edit and while the model prepares and writes a text reply. It resumes from the same position once the reply ends, the editor loses focus and the drawer is closed. The ribbon shrinks while the keyboard is open. Turn off **Soft glass** for a plain background, opaque app bars and an opaque editor. **Keep things still** holds the texture and colors steady and removes editor travel and orbital movement. Primary pages use a short vertical transition and Back reverses it. Model details move horizontally.

### Current chat screens

These captures use the shared Compose screen with sample chat state. Compare the writing and completed states below. The text stays in place as the actions appear. [Reproduce the captures](development.md#composer-and-reply-control-regressions).

![Reply streaming above the compact composer and Stop control](assets/screenshots/chat-writing.png){ width="220" }
![Completed dark conversation with the token count next to the chart](assets/screenshots/chat-complete.png){ width="220" }
![Light conversation showing Source Serif 4, a code block, separate Copy controls and a token count](assets/screenshots/chat-markdown.png){ width="220" }

The same live reply with both controls closed and then open. The strip shows output count and speed. The inner ring beside Stop tracks context usage. The outer outline in the second capture shows keyboard focus.

![Writing with a token count and a context ring beside Stop](assets/screenshots/context-376-collapsed.png){ width="220" }
![The same reply with a full-width token strip and context numbers beside the ring](assets/screenshots/context-376-expanded.png){ width="220" }

The empty editor uses one line at normal text size. The waiting label is visible until the model produces output.

![Light chat welcome with a frosted editor, the CaraML mascot and three starters](assets/screenshots/chat-ribbon-welcome.png){ width="240" }
![Dark conversation with the Getting ready label and Stop control](assets/screenshots/chat-ribbon-generating.png){ width="240" }

![Images workspace with a paper landscape, neon rain and a lunar noodle shop](assets/screenshots/starter-images.png){ width="240" }
![Videos workspace with a cloud study, a night train and a lunar noodle shop](assets/screenshots/starter-videos.png){ width="240" }

The image and video screens show sample editors. Actual generation depends on a compatible local model and runtime. For the keyboard and focus check, see [the Pixel 9 trace](benchmarks.md#starter-and-keyboard-traces).

The earlier image pair below shows the first preview and final image from a four-step desktop SD-Turbo run at 384 × 384. The screens replay those frames with sample timings and predate the compact idle editor.

![First SD-Turbo sampling step with a blurred preview of the lighthouse](assets/screenshots/chat-image-projection.png){ width="240" }
![Completed lighthouse poster in the same conversation](assets/screenshots/chat-image-result.png){ width="240" }

### Earlier chat captures

The historical images below predate the ribbon and expandable statistics. They use production Compose components and the complete `ChatScreenContent` under `CaraMLTheme`, with fixture data and inert speech callbacks. They were rendered on **22 November 2026**; widths/text scales are in the captions. They do not represent a microphone session or validate speech inference.

![Complete light conversation at 376dp and 100% text with compact composer and default-visible metrics](assets/screenshots/chat-window-376-100.png){ width="280" }
![Complete dark conversation at 320dp and 200% text with named model icon, speaker playback and wrapping metrics](assets/screenshots/chat-window-320-200.png){ width="280" }
![Empty chat at 320dp and 200% text with the Pal above a non-overlapping headline](assets/screenshots/chat-empty-320-200.png){ width="280" }
![Dark one-row composer controls at 320dp and 200% text](assets/screenshots/composer-idle-320-200.png){ width="240" }
![Light recording controls at 320dp and 200% text with separate Stop, Discard and Send icons](assets/screenshots/composer-recording-320-200.png){ width="240" }
![Speaker icon beside visible reply metrics at 320dp and 100% text](assets/screenshots/reply-actions-320-100.png){ width="240" }
![Pause and Stop playback icons beside wrapping metrics at 320dp and 200% text](assets/screenshots/reply-playback-320-200.png){ width="240" }

The component matrix covers 320/376dp, both themes, 100/200% text, initial/conversation composers, and idle/playing/paused/preparing playback. The full-screen matrix includes empty/answer/generating/error states and a short viewport. [Reproduce the renders](development.md#composer-and-reply-control-regressions). The Android activity now explicitly uses `adjustResize` with Compose IME padding after a physical 320dp/200% capture exposed native window panning. See the [native capture regression check](development.md#native-chat-keyboard-bounds). A short JVM viewport does not establish Android keyboard behavior, and these renders do not constitute TalkBack or VoiceOver validation.

This pass applies [Unslop by Damir Sokolovsky](https://github.com/heydamir/unslop/blob/main/skills/unslop/SKILL.md), CC BY 4.0, to chat spacing, copy, hierarchy and controls. The compact model/action placement follows the documented interaction pattern in [Claude's model menu](https://support.claude.com/en/articles/8664678-change-the-model-effort-and-thinking-settings) and [ChatGPT's mobile message actions](https://help.openai.com/en/articles/20001723-using-the-new-experience-in-the-chatgpt-mobile-app), adapted to CaraML's local model identity and runtime states.

The keyboard fix was recaptured on a physical Pixel 9 with APK SHA-256 `bda52eba1cc1a8b27a8eab820f6ead330934dc5ae94a33b415bb967b7d921d0d` on 22 November 2026. At 320dp/200% text, opening the native keyboard and editing a draft kept the field and model/microphone/Send controls within the usable window. Keyboard-open, editing and repeated settled-reopen native JSON captures pass the bounds checker; the scrolling message viewport deliberately continues behind the fixed header. The settled reopen and restored normal-size reply were also inspected. The primary capture operator restored the original density, text scale and theme, and cleared the sample draft. The system refresh-rate overlay is visible in this debug capture and is not a performance measurement.

![Physical Pixel 9, dark chat at 320dp and 200% text while editing with the native keyboard open](assets/screenshots/chat-keyboard-320-200.png){ width="280" }

## Screen-by-screen visual audit

The [22 November visual audit](research/unslop-design-audit.md) includes physical Pixel screenshots across the original and revised builds, controlled onboarding/speech previews, exact redundancy/divider decisions, and bundled-font specimens. It distinguishes real Hub/model data from fixtures and historical output. The compact-chat direction and native enlarged-keyboard correction were independently reviewed by both councils; remaining recommendations cover Settings, onboarding, model metadata and presentation. [Capture hashes and provenance](assets/review/unslop-20261122/provenance.json) identify every included image and build.

The subsequent [rotation checks](research/unslop-design-audit.md#rotation-both-cutout-edges-and-navigation-state) cover both camera-cutout edges and sidebar states. They found additional landscape keyboard and panel-geometry issues; the earlier portrait pass does not establish rotation acceptance.

The landscape update adds a short-IME draft/control row, cutout-aware modal navigation and a height-bounded Models filter panel. Its final conversation checks used APK SHA-256 `141a20fa50e528f1021e6fafc2a6778182b32591a6fb2bf10e32a8e7377e180c` on the physical Pixel 9. At 100% and 200% text, landscape editing retained the draft and complete controls above the keyboard; native Back kept the IME dismissed, and compact navigation hid it before revealing destinations. Enlarged navigation was checked on both cutout edges, including scrolling to Device. The header collapses in short IME windows, navigation moves into the composer, and focused editor options remain single-line until editing focus ends. Closing the IME restores the normal surrounding layout without restarting input.

Acceptance is qualified. In **initial empty chat**, rotation into persistent navigation retains the draft but drops editor focus and the keyboard. When an **enlarged, scrolled drawer returns to portrait**, it stays open and routes remain reachable, but its retained offset can partly clip the header/Close at the top; Close remains operable. Source and APK remain frozen for this audit. The [audit's rotation evidence](research/unslop-design-audit.md#rotation-both-cutout-edges-and-navigation-state) distinguishes these findings from the passing conversation/IME states. Earlier portrait captures above document `bda52eba…`, rather than the final rotation build.

## Chat Markdown rendering

Chat renders Markdown while tokens arrive and after generation. Replies use bundled Source Serif 4 for prose and headings. Prompts and tables use DM Sans. Code uses monospace. Headings, emphasis, lists, quotes and links retain their semantic styles. Table headers and cells wrap instead of truncating their contents. Code blocks retain literal code and indentation, with a language label (or Code), a 48dp Copy action and a horizontal-scroll cue only when lines overflow. The cue makes long code discoverable; it does not imply syntax highlighting or executing generated code.

A model can put an entire answer inside a Python fence. In that case, `# Garden plan` is a code comment, and the renderer must not reinterpret it as a Markdown heading. The earlier device example did this, so it was not an adequate demonstration of headings/lists. A separate valid fixture reproduced real one-line table truncation, which the current chat components correct. See the [Markdown regression checks](development.md#chat-markdown-regressions).

### Observed before and after

These are actual production Compose renders with known-valid sample Markdown, rather than model output. At 376dp/100% text, the old table cut off “Check each morning”; the updated cell wraps and retains the complete action. At 320dp/200% text, the same content remains available in both themes. Table content can still require horizontal scrolling on narrow screens.

| Before, 376dp/100% | After, 376dp/100% |
| --- | --- |
| ![Controlled Compose before: table action truncated](assets/review/markdown-20261122/table-before-376.webp){ width="240" } | ![Controlled Compose after: complete table action wraps](assets/review/markdown-20261122/table-after-376.webp){ width="240" } |

[Enlarged light table](assets/review/markdown-20261122/table-after-320-200.webp), [enlarged dark table](assets/review/markdown-20261122/table-after-dark-320-200.webp), and [enlarged code block](assets/review/markdown-20261122/code-after-320-200.webp) document the additional controlled states.

The following captures are from the updated debug app on the physical Pixel 9, using the installed SmolLM2 135M model. The orange Stop control in the first capture establishes active generation while the Python block is already formatted. The second capture shows the completed block, Copy icon and overflow hint. A subsequent [horizontal pan](assets/review/markdown-20261122/pixel-code-panned.webp) moved the code while the header stayed fixed. The system refresh-rate overlay is external to CaraML and is not a performance result.

| During generation, physical Pixel | Completed output, physical Pixel |
| --- | --- |
| ![Physical Pixel: formatted Python block while generation is active](assets/review/markdown-20261122/pixel-code-streaming.webp){ width="240" } | ![Physical Pixel: completed code block with Copy and horizontal-scroll cue](assets/review/markdown-20261122/pixel-code-completed.webp){ width="240" } |

The live table request produced prose without Markdown table syntax, so it is not used as evidence of native table rendering. No generated code was executed. Exact Copy content was checked with an injected clipboard; the device clipboard was not changed.

This follow-up built and installed APK SHA-256 `15ca0e678a5e7a8c66f452d941e104717373e639763b63b9cb7fc3d12ec05fbb`. The combined Markdown, chat, composer and window regression run passed **47 tests**, and Android debug assembly passed. The [separate capture manifest](assets/review/markdown-20261122/provenance.json) records image/source hashes, dimensions, component checks and build identity. These captures extend the earlier audit; they do not replace its rotation findings or imply an iOS/desktop application run.
