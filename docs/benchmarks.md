---
description: Reproducible on-device AI benchmarks for CaraML, including Pixel 9 CPU and Vulkan results, ONNX comparisons, workloads, and limitations.
---

# On-device AI benchmarks

## Navigation, scrolling and search

On 26 December 2026 we measured the separate R8 benchmark package on a Pixel 9 in portrait. Soft glass and motion were enabled. No inference or downloads ran during the gestures. The model catalog was live, so server responses, image caches and device scheduling can vary. The list started with 30 loaded models and one recent entry.

### Pixel 9 results

Both final scrolling runs had zero dropped frames and zero missed app deadlines. Opening and closing the keyboard missed one deadline across eight transitions. **The drawer still dropped frames.** The longest callbacks on the navigation paths also took longer than the baseline.

Each cell shows **before → updated → repeat**. Times are milliseconds on the UI thread. Drops and missed app deadlines are separate FrameTimeline classifications.

| Interaction | Frames | Dropped | App misses | p95 (ms) | Longest (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| Chat drawer → Models | 394 → 414 → 392 | 7 → 3 → 2 | 5 → 2 → 2 | 7.34 → 6.55 → 4.06 | 26.71 → 33.06 → 31.29 |
| Models ↔ Downloads | 439 → 440 → 444 | 0 → 0 → 0 | 3 → 1 → 1 | 3.74 → 4.51 → 3.55 | 29.74 → 44.94 → 38.28 |
| Scroll and reverse | 457 → 457 → 450 | 0 → 0 → 0 | 1 → 0 → 0 | 4.47 → 4.24 → 4.38 | 6.60 → 7.53 → 7.68 |
| Search keyboard | 163 → 164 → 164 | 0 → 0 → 0 | 4 → 1 → 0 | 8.91 → 6.49 → 5.50 | 14.30 → 10.62 → 7.62 |

The drawer’s total main-thread recomposition time fell from 295.5 ms to 117.8 and 69.8 ms. The first updated catalog visit still took 22.6 ms of layout in a 32.0 ms missed frame. On the Downloads repeat, a 32.9 ms missed frame included 21.3 ms of layout. The 44.94 ms callback in the first Downloads run had an unspecified presentation time. The longest callback and the most visible stall can differ.

Both keyboard traces contain four inset transitions. Total layout time during each eight-second recording fell from 471.8 ms to 286.8 and 238.0 ms. In the separate drawer repeat after search, the keyboard stayed closed. The settled screenshot and absence of any new inset animation confirmed the fix.

This is a small, single-device comparison. The baseline used an already running app. The first updated visit followed installation, and the drawer repeat returned to a loaded catalog after the keyboard test. All twelve recordings passed checks for trace errors, data loss, overwrites and low-memory kills. The final benchmark APK SHA-256 was `ab79a471cf41a0429a00c601a39c462ad099e73611a893c5e88e9780f71e6bf7`.

### What the traces changed

The drawer now reads its position in graphics layers. The Models and Downloads headers stay fixed while keyboard insets resize the scrolling region. Pages reuse the measured window width. The frosted layer uses a lower resolution while labels and controls stay sharp.

We tried retaining more catalog rows to help when scrolling back. With 240 dp of prefetch and 480 dp retained behind, the two runs missed 2 of 460 and 5 of 398 app deadlines. In the first trace, keeping offscreen rows took up to 6.6 ms in one call. We removed the custom cache window and simplified the common case of a single status label. The next two scrolling runs recorded zero app misses in 471 and 470 frames.

The same intermediate build exposed a navigation problem. After dismissing the keyboard, revisiting Models and closing the drawer by touch restored text focus. The keyboard covered the results again. Only a drawer opened in keyboard mode now saves focus for restoration on the same destination.

### Check after the lifecycle changes

We repeated each interaction once on the same Pixel 9 after changing
[when screen observers run](architecture.md#state-and-ownership). The R8 benchmark
APK had SHA-256 `efb81699835fa7ac878d736a8ff0edd33e624b9084f62d933a8d03bcf9b6c343`.
The first visit to Models followed installation. The catalog showed 30 loaded
models and one recent entry. The keyboard recording included four complete
inset animations. No trace reported data loss, an overwrite or a low-memory kill.

| Interaction | Frames | Dropped | App misses | p95 (ms) | Longest (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| Chat drawer → Models | 436 | 2 | 2 | 7.15 | 27.78 |
| Models ↔ Downloads | 441 | 0 | 3 | 4.11 | 40.85 |
| Scroll and reverse | 458 | 0 | 1 | 4.14 | 8.64 |
| Search keyboard | 164 | 0 | 0 | 6.21 | 8.80 |

The largest remaining cost on the late navigation frames was Compose layout.
In the drawer recording, the main thread ran for 25.16 ms of the 25.70 ms
callback on dropped frame `10361242`. Its `AndroidOwner:measureAndLayout` slice
lasted 18.20 ms. The other dropped frame had a 2.68 ms callback. On the
Downloads route, two missed frames (`10364191`, `10366002`) spent 14.88 and
14.03 ms in that layout phase. These timings come from the main thread slices
inside each matched frame callback and its overlapping `thread_state` intervals.
The trace has no per-composable names. This single pass cannot establish a
speedup or quantify heap savings. The [subscription tests](development.md#model-hub-migration-checks)
check observer lifetimes directly.

### Shared viewport and long chats

The app now shares a measured height with full-window Models and Downloads pages. Inset panes still measure their own space. The [Models and Downloads benchmark](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/README.md#models-and-downloads) repeats the round trip separately from setup. The table uses the four manual Perfetto journeys below on the same Pixel 9 with one recent model, 30 loaded results and R8 APK `2e40511f450075ffd8c9409dbd3cdf47f2a3b52738f9056bfa1ead5cebded5ef`.

| Interaction | Frames | Dropped | App misses | p95 (ms) | Longest (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| Chat drawer → Models | 424 | 2 | 3 | 6.97 | 26.19 |
| Models ↔ Downloads | 438 | 0 | 2 | 4.09 | 48.92 |
| Scroll and reverse | 458 | 0 | 0 | 4.09 | 9.34 |
| Search keyboard | 163 | 0 | 0 | 6.28 | 8.72 |

All four traces passed the trace health checks, with four complete keyboard inset animations. The first visit still dropped two frames. Two late drawer frames spent 17.24 and 20.69 ms in Compose measurement and layout. The results vary across single runs and do not establish a navigation speedup. Chat entrance tracking is covered separately by a 2,000-message JVM test.

### Chat library and device guidance

The first integration check used the R8 benchmark package on a Pixel 9 with the same four interactions, 30 loaded results and one recent model. APK SHA-256 was `7238b3f472c2d8885beef162c11055cad50218a2edcf1065a208adeeddbf9485`. We also returned from Chat after a catalog search, with the quick replies priority selected, and repeated both navigation recordings.

| Interaction | Frames | Dropped | App misses | p95 (ms) | Longest (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| Chat drawer → Models | 425 | 3 | 5 | 6.72 | 29.28 |
| Models ↔ Downloads | 440 | 0 | 3 | 3.47 | 41.26 |
| Scroll and reverse | 470 | 0 | 0 | 4.06 | 8.40 |
| Search keyboard | 164 | 0 | 0 | 5.87 | 8.06 |
| Return through drawer | 382 | 1 | 3 | 7.22 | 28.92 |
| Repeat Models ↔ Downloads | 441 | 0 | 0 | 2.93 | 28.71 |

All six recordings passed the error, data loss, buffer overwrite and low-memory kill checks. The keyboard reported four starts and four ends. Two missed first-visit frames spent 18.84 and 19.48 ms in Compose measurement and layout. On return, one late frame spent 22.16 ms there and another spent 24.91 ms in recomposition. These observations identify remaining navigation work. Individual traces cannot establish an overall improvement, especially across different catalog states.

### Final Pixel 9 check

This is the #42 integration build. The [compact drawer comparison](#compact-drawer-handoff) below measures the subsequent navigation change.

On 27 December 2026 we installed the updated R8 benchmark APK over the first integration build. The original chat and its edited branch both appeared after relaunch. Models showed the low-memory guidance with the saved priority, 30 loaded results and one recent entry. APK SHA-256 was `751d3e1598ad268b7bb21d64cc9efd51a8e7724cc1d6daa9ea266930afbf2130`.

| Interaction | Frames | Dropped | App misses | p95 (ms) | Longest (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| Chat drawer → Models | 414 | 3 | 3 | 7.67 | 27.20 |
| Models ↔ Downloads | 440 | 0 | 2 | 3.72 | 44.57 |
| Scroll and reverse | 458 | 0 | 0 | 4.33 | 10.71 |
| Search keyboard | 164 | 0 | 0 | 6.17 | 8.48 |
| Return through drawer | 399 | 1 | 1 | 5.63 | 28.89 |
| Repeat Models ↔ Downloads | 441 | 0 | 1 | 3.25 | 35.49 |

All six Perfetto recordings passed the trace health checks. The keyboard trace contained four paired start and end events. Two late frames on the first drawer visit spent 16.19 and 19.67 ms in Compose measurement and layout. The late frame on return spent 21.71 ms there. Navigation still drops frames on this device. The traces show where to investigate further, but do not establish a speedup across devices or catalog states.

### Compact drawer handoff

On 27 December 2026 we repeated scenario 1 below on the same Pixel 9. The baseline is [#42](https://github.com/Debanshu777/CaraML/pull/42) at `a250c388`. Both builds used R8, normal motion, soft effects, a local SmolLM2 135M chat and a live catalog with 30 loaded results and one recent entry. We kept app data. Each first visit followed an install and launch. For each repeat we returned from Models to Chat, reopened the drawer and recorded the same eight-second interaction.

| Install and visit | Frames | Dropped | App misses | p95 (ms) | Longest (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| APK only, #42 first | 423 | 3 | 2 | 6.79 | 26.78 |
| APK only, #42 return | 386 | 2 | 1 | 6.97 | 36.91 |
| APK only, updated first | 258 | 1 | 4 | 5.55 | 28.09 |
| APK only, updated return | 226 | 0 | 1 | 4.69 | 36.3 |
| APK only, updated second return | 224 | 1 | 2 | 4.24 | 46.58 |
| Profile, #42 first | 425 | 2 | 2 | 7.23 | 19.40 |
| Profile, #42 return | 384 | 1 | 1 | 7.03 | 21.16 |
| Profile, updated first | 260 | 0 | 1 | 3.87 | 21.41 |
| Profile, updated return | 226 | 1 | 2 | 5.07 | 18.82 |
| Profile, updated second return | 224 | 0 | 2 | 4.73 | 21.43 |

Across the four matching first visits and returns, dropped frames fell from 8 to 2. Missed app deadlines rose from 6 to 8. All four p95 times fell. The two additional returns on the updated build had one more drop and four missed deadlines between them. The six updated traces contain 1,418 matched callbacks. The drawer no longer measures the catalog while its preview is moving, but opening Models still has a visible risk of stutter. On the profiled return, a drop followed an 18.82 ms callback with 14.96 ms of Compose measurement and layout. The slowest APK-only return spent 39.83 of 46.58 ms in that work.

All ten recordings passed the trace error, loss, overwrite and low-memory kill checks. Counting all app surface records independently gave the same drop and deadline totals. The shorter close and paused backdrop produce fewer frames, so frame totals are not a throughput measure. The live catalog, caches and device scheduling can vary. This small comparison does not isolate the effect of the profile or predict results on other devices.

For the APK-only runs, install the benchmark APK with `adb install -r` and check for `verify` in the package compilation status. For the profile runs, build the benchmark variant and [install the APK with matching dex metadata](https://developer.android.com/topic/performance/baselineprofiles/manually-create-measure) from the same build. Use the variant’s output metadata to select the device’s API range. The Pixel reported `speed-profile` and `install-dm` for both profiled installs. The additional post-startup rules live in `app/androidApp/src/main/baselineProfiles/drawer-navigation.txt`, separate from the generated launcher profile.

| Artifact | SHA-256 |
| --- | --- |
| #42 original APK | `751d3e1598ad268b7bb21d64cc9efd51a8e7724cc1d6daa9ea266930afbf2130` |
| #42 rebuilt APK for profile comparison | `797cfb2ef25145f1ef3f261cdfae47775f291c2feb6fdc25095743c8b4edca1d` |
| #42 matching dex metadata | `122f7e51d4301a2cd85acece195ab7fb79753950dec7d836f50e5348fc30b815` |
| Updated APK for both installs | `706e60bfa68279ed42383408afafdeecf0e9f0c20fbca24cbed8acfa2f07ab98` |
| Updated dex metadata | `14bafa07dfb11aeea647aff6e2e25975de5d5c7bcde01181a62d306ab38936ee` |

### Reproduce the four interactions

Use the [native Perfetto recording procedure](#how-to-capture-the-interaction) below. Substitute the gestures here for the starter tap. Give each scenario a separate eight-second recording and wait about one second before the first input. Keep screen captures outside the timed interval.

1. Start with the Chat drawer open. Tap Models, wait two seconds, open the drawer again and dismiss it with Back after one second.
2. From Models, open Downloads, then go Back to Models. Do this twice, leaving about a second between actions.
3. From the top of Models, swipe up twice and down twice. On the 1080 × 2424 display each swipe covered 1,300 pixels in 490 ms, with a second between gestures.
4. Tap the search field and press Back. Repeat once, leaving about a second between each action. Verify four keyboard transitions in the trace.

For the focus check, follow scenario 4 by returning to Chat from the menu, then repeat scenario 1. Check the settled screen and inspect the inset animation events. Keep this separate from a first visit to Models because the catalog can already be available in memory.

The query counts frames with a complete positive-duration UI thread callback and a matching Android FrameTimeline record. **Dropped Frame** counts frames that Android flagged as dropped. **App Deadline Missed** counts missed app deadlines, which can also occur when the frame ultimately appears. Read the columns separately. The 95th percentile measures the UI thread callback, including waits. A buffer queue flag alone counts toward neither metric.

```sql
INCLUDE PERFETTO MODULE android.frames.timeline;
SELECT count(*) AS frames,
       sum(a.jank_type GLOB '*Dropped Frame*') AS dropped,
       sum(a.jank_type GLOB '*App Deadline Missed*') AS misses,
       round(percentile(s.dur / 1e6, 95), 2) AS p95_ms,
       round(max(s.dur) / 1e6, 2) AS longest_ms
FROM android_frames f
JOIN actual_frame_timeline_slice a ON a.id = f.actual_frame_timeline_id
JOIN thread_slice s ON s.id = f.do_frame_id
WHERE f.process_name = 'com.debanshu777.caraml.benchmark' AND s.dur > 0;
```

## Starter and keyboard traces

On 26 December 2026 we profiled the **Space noodles** starter on a physical Pixel 9 using the non-debuggable R8 benchmark app. The keyboard opened on an unsent sample prompt, stayed open, then closed with Back. The editor kept focus. We left motion and Soft glass enabled. The test covers editing only, with no inference or transfer in progress.

### What changed on the Pixel 9

The previous background animation continued to draw while the editor had focus. Pausing it at the current position cut drawing during both quiet intervals by about 98%. A separate layout issue made the portrait editor show just the end of the prompt. The app shell and the welcome screen both accounted for the keyboard height. Moving that responsibility to the page let the full draft wrap above the keyboard and kept the header visible.

| Eight-second capture | App frames | Keyboard open, at rest | After Back, at rest | App deadlines missed | Layout time |
| --- | ---: | ---: | ---: | ---: | ---: |
| Before 1 | 930 | 166 | 360 | 2 | 267.2 ms |
| Before 2 | 933 | 168 | 360 | 2 | 274.8 ms |
| Updated 1 | 224 | 2 | 6 | 3 | 182.7 ms |
| Updated 2 | 222 | 3 | 6 | 0 | 160.3 ms |

Layout time sums the main thread’s `AndroidOwner:measureAndLayout` slices over the whole recording. In the first updated run, the three missed deadlines occurred shortly after the tap and during keyboard entry and dismissal. The first included 5.16 ms of recomposition. The next included 5.07 ms of layout work. Neither updated trace showed a SurfaceFlinger shader compilation or GPU completion wait. Two runs per build are too few to establish a change in transition smoothness, power use or inference speed.

Both builds used SmolLM2 135M. The updated runs used the app’s safer loading plan with reduced batch and cache sizes. The second updated run began after **Change idea** in the same session. All four samples contain both keyboard transitions and passed the checks for data loss, trace errors, buffer overwrites and low-memory kills. We excluded a recording with overwritten chunks and another that stopped at the model configuration prompt.

### How to capture the interaction

Build `:app:androidApp:assembleBenchmark -PbenchmarkR8=true` and use the separate benchmark app with a local chat model ready. Open a new chat with an empty draft and let the initial animation settle. From the repository root, use Android’s native Perfetto service with the checked-in text configuration.

```bash
adb shell -T perfetto --txt -c - --background-wait -o /data/misc/perfetto-traces/caraml-starter.perfetto-trace < benchmarks/android/chat-interaction.pbtxt
```

Tap **Space noodles** about one second after capture begins. Close the keyboard with Back two seconds later. Leave the draft untouched for the rest of the eight-second capture. After recording ends, pull the trace to a local build folder.

```bash
adb pull /data/misc/perfetto-traces/caraml-starter.perfetto-trace build/caraml-starter.perfetto-trace
```

The configuration records scheduler, frame timeline, graphics, view and window events. Keep traces local. System metadata can identify other processes. Check for trace errors, data loss, overwritten buffer chunks and low-memory kills before interpreting the sample. Align timing to the first touch delivered to the benchmark app. A queued buffer or a prediction error alone does not establish that the app missed a deadline.

### How to read the samples

The focused window runs from 650 ms to 2,050 ms after the first touch. The dismissed window runs from 3,000 ms to 6,000 ms after that touch. Both exclude the keyboard transition. The app deadline counter covers the entire eight-second trace. The metric counts frames, so fewer frames at rest represent less drawing work. A lower count while idle does not establish smoother interaction.

```sql
INCLUDE PERFETTO MODULE android.frames.timeline;
WITH event AS (
  SELECT min(ts) AS tap FROM thread_slice
  WHERE is_main_thread AND process_name = 'com.debanshu777.caraml.benchmark'
    AND name GLOB 'deliverInputEvent src=0x1002*'
)
SELECT count(*) AS frames,
       sum(a.jank_type GLOB '*App Deadline Missed*') AS app_misses,
       count(*) FILTER (WHERE f.ts - tap >= 650000000 AND f.ts - tap < 2050000000) AS focused,
       count(*) FILTER (WHERE f.ts - tap >= 3000000000 AND f.ts - tap < 6000000000) AS dismissed
FROM android_frames f
JOIN actual_frame_timeline_slice a ON a.id = f.actual_frame_timeline_id
CROSS JOIN event
WHERE f.process_name = 'com.debanshu777.caraml.benchmark';

SELECT round(sum(dur) / 1e6, 1) AS layout_ms
FROM thread_slice
WHERE is_main_thread AND process_name = 'com.debanshu777.caraml.benchmark'
  AND name = 'AndroidOwner:measureAndLayout' AND dur > 0;
```

## App screen rendering

On 26 December 2026, we compared two local R8 builds of the separate Android benchmark app on the same Pixel 9. The first build used continuous ambient motion on all five pages. The second let the same artwork settle after a 900 ms entrance. Both used dark mode with motion and Soft glass enabled. Neither run changed the phone’s display settings.

### Frames while idle

After content and transitions settled, we reset Android’s `dumpsys gfxinfo` counters and sampled each foreground page for five seconds. These are app frames submitted during one idle sample per build. A zero count has no frame-time percentile.

| Page | Continuous motion | Settled background |
| --- | ---: | ---: |
| Settings | 608 | 0 |
| Downloads | 607 | 0 |
| Your device | 604 | 0 |
| Models | 608 | 0 |
| Model details | 607 | 0 |

An independent five-second Perfetto recording on Settings saw 593 app frames in the first build and none in the second. A separate scroll recording confirmed 227 app frames with the second build. All three traces contained the app process and reported no trace loss or low-memory kills. Chat and creation keep their ambient loop when motion is enabled and the editor is unfocused. A transfer, live response or other changing content still needs frames.

### Scrolling

Each sample used three up/down swipe pairs at the same coordinates, 520 ms per swipe with 350 ms pauses. The table shows Android’s 95th-percentile frame duration, GPU duration and janky frame counts in run order. We use the current `Janky frames` counter. Idle gaps can change the number of frames rendered.

| Sample | Frame p95 (ms) | GPU p95 (ms) | Janky frames / total |
| --- | ---: | ---: | --- |
| Settings, continuous | 17 | 8 | 1 / 698 |
| Settings, settled | 10 | 6 | 0 / 660 |
| Models, continuous, first pass | 11 | 9 | 1 / 700 |
| Models, settled, first pass | 11 | 4 | 7 / 549 |
| Models, continuous, warm repeats | 18, 10, 15 | 8, 9, 9 | 2 / 688, 1 / 690, 1 / 706 |
| Models, settled, warm repeats | 10, 10, 10 | 7, 7, 4 | 1 / 665, 0 / 663, 0 / 670 |

On the first Models comparison the second build had a Recently viewed row and more janky frames. We repeated with that row, the same visible results and one prior scroll pass in both builds. The median of the three p95 readings went from 15 to 10 ms. A live catalog, cached images, scheduling and run order can all affect this small sample. It does not establish a general speedup or measure battery life, inference throughput or startup.

The measured APK hashes start with `18e77d0e1bf4` and `bc8f5a315cbf`, respectively. These samples predate the final article badge and transfer indicator changes. The model details sample used the Variants tab. On the final build (`acd1f0526506`), Models drew two frames in an early five-second window after opening, then zero in a second window. The settled Variants tab drew zero. We did not repeat the entire scroll comparison after those changes.

## Vulkan graph replay and shader reuse

On Pixel 9, GGML kept a second recorded graph when the same prompt ran again. The Mali-G715 path now skips that capture and preserves the single-token decode graph. Android stores compiled shader variants in private, evictable storage. First use of a new variant still compiles it. A later launch can reuse the result and still has to create GPU pipelines.

On 26 December 2026 we compared the updated engines at `3b864c4a` with these changes on a Pixel 9. All four fresh-process pairs used LFM2.5 350M QAD Q4_0, a 4,096-token capacity and 17 Vulkan layers. The candidate started with 36 cached shaders. Output and token events matched on every turn.

| Median across four runs per build | Updated engines | With prompt and cache changes |
| --- | ---: | ---: |
| First prompt to first token | 3.27 s | 1.93 s |
| Engine initialization, model load and first prompt to first token | 3.50 s | 2.18 s |
| Peak process PSS during the 96-token reply | 910.2 MiB | 759.6 MiB |
| Warm decode | 73.1 tokens/s | 74.1 tokens/s |
| Complete 96-token reply | 1.55 s | 1.53 s |
| Complete 24-token follow-up | 541 ms | 500 ms |

**First use still pays for compilation.** In a separate pair with an empty shader directory, the first prompt took 3.13 s versus 3.28 s to reach the first token. With initialization and model load included, the times were 3.54 s and 3.50 s. These figures exclude UI startup. Across the four restarts, model load alone rose from 190 to 208 ms. The startup gain came from processing the first prompt. Warm reply time improved in two pairs. The short test shows similar decode speed and cannot establish a further throughput gain.

[Reproduction steps and evidence](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/cpp-study/vulkan.md) include the cache state at the start of a process and distinguish diagnostic runs from paired timings. The long prompt, recall, cancel, recovery and reload checks matched. Both [SD-Turbo image checks](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/diffusion/results/pixel9-vulkan-sd-turbo-2026-12-26.json) matched the previous PNG exactly. Thermal throttling excludes both image runs from speed comparisons.

The [score trace](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-response-divergence-2026-12-26.json) also explains the earlier engine comparison. The same 40 input tokens produced slightly different scores. Vulkan changed one word in 96 tokens, from “pollution” to “salt.” CPU changed punctuation at token 47 and the continuation changed. Both versions chose the highest adjusted score at every measured step. The trace does not identify a specific kernel or establish a quality change.

## Native engine upgrade

**26 December 2026, Pixel 9.** The move to llama.cpp b13719 and stable-diffusion.cpp master-1307 changed the 96-token replies on CPU and Vulkan. The multi-turn checks still matched through cancellation, recovery and reload. The [full study](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/cpp-study/upstream.md) keeps the mismatches visible and excludes them from speed claims.

- **CPU load** took 467 ms on the initial upgrade. A separate run with the original Q6_K precision preserved took 189 ms. The previous engine took 219–229 ms across those two tests. These times exclude engine initialization.
- **Vulkan graph replay** on the upgraded engine raised decode throughput from 60.6 to 75.3 tokens/s and peak process memory from 768 to 919 MiB. Both settings generated identical replies in two pairs. This comparison isolates replay within one version.
- **Vulkan first use** includes shader compilation. In the [final two pairs](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-inference-upstream-vk-final-2026-12-26.json), the first prompt took 3.16 s to start versus 2.39 s previously. Peak process PSS during the timed turn rose from 672 to 914 MiB. The graphics memory difference between engine versions fell below 0.1 MiB shortly after unload in one diagnostic trial.

The [SD-Turbo comparison](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/diffusion/README.md#native-engine-upgrade) used a single prompt and seed. On Pixel Vulkan the old build produced noise. Both upgraded runs produced the same recognizable teapot, with generation taking about 28 seconds versus 16 seconds previously. The earlier chat measurements below used the previous native revisions and different workloads.

## Android C++ runner comparison

**Pixel 9, Android 17, 26 December 2026.** With LFM2.5 350M QAD Q4_0, the final build used **168 MiB less peak process memory** on CPU. All six pairs saved memory and produced matching token streams. Overall reply time was effectively unchanged.

| Median of six fresh processes per path | Original C++ | Final C++ |
| --- | ---: | ---: |
| Peak process PSS during the timed reply | 640.9 MiB | 472.7 MiB |
| Process RSS high-water mark | 736.5 MiB | 568.6 MiB |
| Model and context load | 202.2 ms | 202.6 ms |
| First token | 116.1 ms | 114.1 ms |
| Decode throughput | 94.8 tok/s | 95.4 tok/s |
| Last token to completion | 2.71 ms | 0.15 ms |
| Complete 96-token reply | 1,113.6 ms | 1,114.8 ms |
| Follow-up reply | 356.3 ms | 338.4 ms |

The [paired records](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-cpp-final-2026-12-26.json) alternate the original and production paths. Both use four CPU threads, a 2,048-token context, a 256-token batch, a 64-token microbatch and greedy sampling. Each foreground process loads the model and performs a 32-token warmup before the timed prompt. The file cache may be warm. Timing excludes UI launch and download. The model survey below uses a different workload.

The Android loader releases complete file pages after copying weights, and the CPU attention cache allocates physical pages as needed. A separate [8,192-token capacity test](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-cpp-context-2026-12-26.json) isolated those two changes with a short prompt. Median peak PSS fell from 707.6 to 461.2 MiB. The saving depends on unused cache capacity. With [17 layers on Vulkan](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-cpp-vulkan-2026-12-26.json), the same changes left median PSS near 712 MiB on both paths. The [two final Vulkan pairs](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-cpp-final-vulkan-2026-12-26.json) showed 707.8 MiB for the original and 716.6 MiB for production. This small sample shows no GPU memory benefit. PSS accounts for shared pages proportionally and does not capture all GPU allocations or system-wide file cache.

The [full study and reproduction steps](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/cpp-study/README.md) include cancellation, reload, two model families, cache reuse and the rejected JNI and Q4 packing trials. These are measurements on one device. No generation speedup is established.

## Pixel 9 inference speed and Vulkan memory

The follow-up study used the previous C++ result as its starting point. The same Pixel 9 ran LFM2.5 350M QAD Q4_0 with fixed placement, greedy sampling and a fresh foreground process for each trial. The [complete protocol and records](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/cpp-study/inference.md) cover CPU scheduling, synchronization, GPU submission, shader workgroups and prompt batching.

**Result at `0c82951f`.** The Android loader can release the tied input mapping's complete file pages after uploading the output projection. On the measured Mali-G715 GPU, the backend also batches more work per submission for small graphs. [Four alternating pairs](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-inference-final-vulkan-2026-12-26.json) at 2,048 context had identical token streams and 17 offloaded layers. Median peak process PSS fell by **59.8 MiB** and short follow-ups finished sooner in all four pairs. Whole replies improved in only two.

| Vulkan metric | Before | Selected | Median paired change |
| --- | ---: | ---: | ---: |
| Peak process PSS | 702.5 MiB | 642.6 MiB | −8.5% |
| First token | 588.8 ms | 586.2 ms | −0.5% |
| Decode | 64.0 tok/s | 64.5 tok/s | +2.1% |
| 96-token reply | 2,074.5 ms | 2,063.7 ms | −1.4% |
| 24-token follow-up | 691.9 ms | 652.2 ms | −5.7% |

The absolute values are medians across runs. Percentages use the median change within each pair. This short test does not establish a general throughput improvement across devices or models.

A [second comparison at 4,096 context](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-inference-final-4k-2026-12-26.json) used the app’s performance-core mask. Both pairs improved. Median decode rose from 63.4 to 65.8 tokens/s, replies took 2,028 ms instead of 2,085 ms and peak PSS fell from 726.6 to 659.2 MiB. This tests a larger context capacity with the same short prompt. A separate [multi-batch lifecycle check](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-inference-final-lifecycle-2026-12-26.json) matched through cancellation, recovery and reload. Its long first turn took 4.92 seconds in each build.

**Why the Vulkan peak is higher.** On CPU, model loading primarily increased the native heap. With all 17 layers offloaded, Android's graphics category grew by about 242 MiB on load. The [instrumented Vulkan build](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-inference-vk-probe-2026-12-26.json) counted 236.1 MiB in explicit Vulkan buffers. Those totals overlap. Adding them would double-count memory.

- **Active generation** raised graphics memory further while the buffer count in bytes barely changed. In one [idle check](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-inference-vk-idle-2026-12-26.json), Android's graphics reading fell from 435 to 325 MiB after 1.5 seconds with the model still loaded.
- **Unload** freed all tracked Vulkan buffers in all four allocator trials. Android's reading remained elevated immediately afterward. It settled to 57 MiB after 1.5 seconds in those trials, compared with 29 MiB at startup. Transient driver usage or reporting delay can explain the difference. The counters cannot resolve the driver's private allocations.
- **CPU-side file pages** accounted for a separate 52.5 MiB even with full offload. The tied output projection already has a Vulkan copy. Releasing complete pages of the original read-only input mapping let the CPU fault in only the rows it used, about 4.9 MiB after the short conversation. This leaves the GPU allocation and model file size unchanged.

**Speed checks.** The [4,096-token CPU trials](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-inference-plan-affinity-2026-12-26.json) favored keeping the existing performance-core mask. The [Vulkan microbatch trial](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-inference-vk-micro-2026-12-26.json) failed output parity at four and eight tokens, so its shorter first-token times do not qualify as gains.

## Small chat models on Pixel 9

**Android 17 · 24–25 December 2026** · [All prompts, model hashes and measured replies](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-chat-models-2026-12-24.json)

**LFM2.5 350M QAD Q4_0 is now the default.** It matched 6/10 instructions, tying Qwen2.5 0.5B with a 209.2 MiB file versus 408.9 MiB. The previous SmolLM2 135M default matched 1/10. The default download is now 26.0 MiB smaller than the previous 235.2 MiB pack. Enabling both speech options brings it to 343.8 MiB. The Setup column includes both options.

| Chat model | File (MiB) | Setup (MiB) | Matches | First token (s) | Tokens/s |
| --- | ---: | ---: | ---: | ---: | ---: |
| SmolLM2 135M Q4_K_M | 100.6 | 235.2 | 1/10 | 0.31 | 83.3 |
| LFM2.5 350M IQ1_S | 102.0 | 236.6 | 0/10 | — | — |
| LFM2.5 350M IQ2_XS | 126.2 | 260.8 | 0/10 | 0.90 | 33.0 |
| SmolLM2 135M Q8_0 | 138.1 | 272.7 | 0/10 | 0.15 | 73.0 |
| LFM2.5 350M IQ3_XXS | 151.1 | 285.7 | 2/10 | 1.43 | 21.1 |
| LFM2.5 350M QAD Q4_0 | 209.2 | 343.8 | 6/10 | 0.21 | 51.2 |
| SmolLM2 360M Q4_0 | 219.1 | 353.7 | 1/10 | 0.27 | 52.7 |
| Gemma 3 270M IT Q4_K_M | 241.4 | 376.0 | 2/10 | 0.25 | 50.0 |
| Qwen2.5 0.5B Q4_0 | 408.9 | 543.5 | 6/10 | 0.29 | 35.5 |

A dash means the timing prompt produced no usable text. The setup estimate includes one GGUF plus 134.6 MiB of [speech downloads](models.md#android-and-ios-onboarding-models). If you already installed the pack, choosing a second model adds the entire chat file. Read-aloud also keeps about 32.4 MiB of prepared files on disk.

### What the scores mean

A match means a correct answer in the requested format. The comparison trims whitespace and ignores case except when capitals were explicitly required. The ten prompts test arithmetic, extraction, recall, translation, classification, ordering, missing information and initials. For example, only `5` passes the sum prompt. A correct explanation with extra words fails that exact instruction. This small sample does not predict general factual reliability.

| Request | SmolLM2 135M Q4_K_M | LFM2.5 350M QAD Q4_0 |
| --- | --- | --- |
| Give only the sum of two and three | Two plus three is equal to four. | 5 |
| Extract only the city from the meeting note | Açúbal, a traditional dish in Portugal. | Lisbon |
| Return the last word of “The cat sat on the mat” | The cat sat on the mat | The |
| Make a report request polite, keeping the Friday deadline | Rewrite as follows: I would like to receive the report by Friday. | Could you please send the report by Friday? |

QAD still failed the pen-count problem, returning 6 for 9 − 4 + 2. The rewrite and Moon question are unscored. Qwen2.5 called 384,400 km the Moon’s diameter. That figure is its [average distance from Earth](https://science.nasa.gov/moon/facts/). A tie on ten prompts leaves room for different mistakes.

**Trade-offs with smaller files.** LFM2.5 IQ1_S is only 1.4 MiB larger than the previous chat file, but it returned no text twice on six of the ten scored tasks. Gemma returned no text on two. IQ2_XS matched 0/10 and IQ3_XXS matched 2/10. The latter got Lisbon and UNKNOWN right, but answered 2 for two plus three. The new setup leaves both speech options unchecked.

### How the test ran

The Android debug runner stayed in the foreground and used llama.cpp with four CPU threads, a 2,048-token context and temperature zero. Each prompt ran in a new process with one warm-up. If the model returned no text twice, the task counted as a miss. The speed test asked how rain forms and allowed 96 output tokens. First-token time includes prompt processing with the model loaded. Decode speed measures subsequent tokens. Both are medians of six measured replies across two passes in opposite order. IQ2_XS stopped at 60 tokens. The other models with timings reached 96 tokens. The [full table and commands](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/README.md#small-chat-models-on-pixel-9) include separate load time, total reply time and sampled process memory.

This tests the local inference engine. Device temperature, the selected backend, context size and conversation length can change performance. Another benchmark may have overlapped early runs on this phone. All eight models with timings decoded more slowly on the second pass. For QAD, the pass medians were 65.8 and 34.0 tokens/s. Use the timings as a guide. This comparison did not measure battery drain or iPhone performance.

### Why these files

- [SmolLM2](https://huggingface.co/HuggingFaceTB/SmolLM2-135M-Instruct) tests whether keeping more precision or moving to the larger 360M checkpoint improves on the previous 135M download.
- [LiquidAI’s QAD file](https://huggingface.co/LiquidAI/LFM2.5-350M-GGUF) uses quantization-aware distillation. The [smaller community files](https://huggingface.co/mradermacher/LFM2.5-350M-i1-GGUF) use a different quantization process. Review the [LFM Open License](https://huggingface.co/LiquidAI/LFM2.5-350M/blob/b6248156b66a93e5c4581d82953a9df630c582ef/LICENSE) before distribution. Differences cannot be attributed solely to bit width.
- [Gemma 3 270M IT](https://huggingface.co/google/gemma-3-270m-it) and [Qwen2.5 0.5B Instruct](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF) provide two other small instruction models. The [measured artifact list](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-chat-models-2026-12-24.json) identifies the exact conversion used in each case.

## Pixel 9 onboarding checks on 25 December 2026

On Android 17, a fresh version 3 install offered **209.2 MiB** with both speech options unchecked. We checked all four [download totals](models.md#android-and-ios-onboarding-models) and installed chat alone. After a cold start, LFM2.5 350M QAD replied `5` to the arithmetic prompt. Neither speech control appeared.

In **Settings → Manage onboarding models**, adding read-aloud downloaded **35.8 MiB**. Playback worked while the microphone stayed hidden. The model incorrectly claimed the Moon was the only body in the solar system orbiting a star. Adding dictation separately downloaded **98.8 MiB** and enabled the microphone.

We replaced the isolated test app with a build lacking Android’s internet permission, keeping its data. The first dictation added words. Repeating the same recording with less leading silence matched the reference apart from capitalization. We sent the draft, received a local reply and observed playback start and return to idle. The [test record](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-optional-speech-2026-12-25.json) includes the transcripts, replies and build hashes. These checks cover functionality on one phone. They do not establish speech accuracy or playback quality.

On another clean install, **Maybe later** survived a restart. We reopened setup, selected both options and force-stopped CaraML during the chat download. The app showed **Paused** with both choices retained. Tapping **Resume setup** completed all three downloads. **Start chatting** opened LFM2.5 with the microphone available. We repeated the interruption on the final build with dictation alone selected. Tapping both paused rows left the selection and remaining size unchanged. After resuming, only chat and dictation verified. The reply showed no playback control. A JVM UI test covers the same selection lock.

An in-place upgrade from version 2 kept SmolLM2 selected and both speech models ready. Installing LFM2.5 required an explicit **209.2 MiB** download. Both chat models then appeared in the picker.

## Pixel 9 functional checks on 24 December 2026

A clean version 2 install on Android 17 downloaded all three models (235.2 MiB). Declining the optional notification request once was enough. After an in-place update of this isolated test app with Android's internet permission removed, a cold start opened chat with SmolLM2 selected. Dictation, generation and playback worked. The first microphone test matched the reference. The offline test picked up background speech, which was edited out before sending.

The [Android benchmark APK](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-onboarding-2026-12-24.json) was **147.4 MiB** with arm64 and x86_64 libraries. Transferring that APK and all three version 2 models totaled **382.6 MiB**. Build settings and CPU targets affect APK size. Installed app storage can differ.

The benchmark APK used the installed models to synthesize a 779-character list into 1,820,864 finite, non-silent samples at 24 kHz, about 76 seconds of audio. This was one functional check. The multi-trial timing results below come from 16 November and apply only to that Android build. Neither run measures iOS.

### Earlier three-prompt check with different files

The [recorded prompts and outputs](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-onboarding-2026-12-24.json) come from separate `OnnxGgufBenchmark` invocations with a fresh context, four CPU threads, temperature zero, a 48-token cap and one measured reply after warm-up. These three examples can expose failures but cannot establish general model quality.

| Model | File size | Asked for just the sum of two and three | One short Moon fact | Asked for the last word only |
| --- | ---: | --- | --- | --- |
| SmolLM2 135M Q4_K_M | 101 MiB | Answered four | Invented a discovery date | Repeated the sentence |
| SmolLM2 360M Q8_0 | 369 MiB | Correct sum with extra text | Misidentified the largest moon | Repeated the sentence |
| Qwen2.5 0.5B Q8_0 | 644 MiB | Returned `5` | Confused distance with diameter | Returned two words |

The [nine-file comparison](#small-chat-models-on-pixel-9) uses smaller 4-bit files for the SmolLM2 360M and Qwen2.5 0.5B alternatives. Keep these results separate.

## Android onboarding setup and offline journey

The speech fixture initializes the text ONNX Runtime before running Whisper and Kitten on verified files. The packaging check expects one shared runtime and one sherpa-onnx JNI library in each ABI. [Verification procedure](development.md#offline-speech-verification)

Run `python3 benchmarks/run.py android onboarding --serial SERIAL --trials 3 --reference "Give one short fact about the Moon"` with an unlocked USB device. Speak the reference when the runner reports that recording has started. On macOS, use `--fixture /path/to/utterance.wav` to play a local speech fixture through the host's speaker.

With verified onboarding models installed in the benchmark app and its usual `onboarding-fixture.pcm` in the app’s external files directory, run the long read-aloud regression directly. It synthesizes a 12-item Markdown list and displays the input length, output sample count and rate after checking for finite, non-silent PCM.

```bash
adb shell am start -S -W -n com.debanshu777.caraml.benchmark/.OnboardingSpeechFixtureActivity --ez longReadAloud true
```

Check that the 779-character input yields finite, non-silent audio. This fixture exercises synthesis separately from microphone and speaker controls.

The runner builds the release-derived benchmark variant with the default Android runtime, installs it beside CaraML, verifies first launch offline, reconnects for installation, then runs cold and warm prompts and speech with networking disabled. Each result records the APK hash, UI timings, reply text and sampled process memory. The runner restores the device's radio settings. It reports word error rate when a reference is supplied. [Benchmark procedure and measurement scope](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/README.md#onboarding-model-journey)

The local-fixture mode can independently verify the packaged model runtimes on a device with an unavailable download connection. It validates the exact pinned models before running the engines offline. [Local fixture setup](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/README.md#onboarding-model-journey)

### Earlier Pixel 9 measurements from 16 November 2026

With manifest version 2, the Pixel 9 finished a clean setup in 57.5 s after online relaunch. The prior preview's chat and read-aloud installations were reusable, and its upgrade downloaded only the 103.6 MB dictation bundle. The shared sherpa-onnx benchmark APK was 1.5 MB smaller than the version 1 APK. The full model download grew from 175.1 MB to 246.6 MB.

Across three cold offline version 2 trials, the median launch time to the composer was 2.70 s. Median time from Send to visible text was 504 ms for the first prompt and 426 ms for the second. These times include UI work. Median Dictate Stop to draft fell from 2.44 s to 1.28 s. Median playback to first PCM write was 2.28 s, and peak sampled memory was 815 MiB PSS. The English clip transcribed exactly from direct PCM and had one substituted word in two microphone trials. A follow-up smoke run had three word errors in the microphone recording of that phrase. A short synthetic Spanish clip had five word errors out of six. A longer Spanish clip had one error out of 23 words. A 29.5-second clip produced text from both decode windows. Cancelling preserved the draft and allowed another recording. SmolLM2 missed the arithmetic and instruction-following gate. [Pixel 9 shared speech runtime record](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-starter-sherpa-2026-11-16.json)

With the original version 1 GGML dictation bundle on the Pixel 9, one offline engine fixture measured 172 ms to the first GGUF token and 61 ms on a second empty-context pass. Whisper transcribed a two-second English clip in 1.995 s at 0% word error rate. Kitten produced 24 kHz PCM in 2.150 s. Sampled process memory peaked at approximately 341 MiB PSS. SmolLM2 returned four for two plus three in both passes; the compact onboarding chat model remains a known quality limitation. The fixture used files staged over USB. [Pixel 9 fixture record](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-starter-fixture-2026-11-16.json)

The version 1 Pixel 9 UI journey completed clean setup by queuing offline, restarting, and downloading 175.1 MB after connectivity returned. All three rows were ready 43.1 s after online relaunch. Three cold offline trials sent a typed prompt, inserted and sent a microphone transcript, and played and stopped the second reply. Median time to first visible text was 499 ms for the first prompt and 441 ms for the second. Median Dictate Stop to text in the draft was 2.44 s, playback tap to first PCM write was 2.21 s, and playback Stop to audio track release was 38 ms. The same spoken English phrase had 0% word error rate across the three trials. Sampled process memory peaked at 743 MiB PSS. The chat model missed the single-digit arithmetic check in all three trials, returning two wrong sums and a correct sum in a sentence. [Pixel 9 UI journey record](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-starter-journey-2026-11-16.json)

## Earlier engine benchmarks

Start with the [performance improvement report](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/README.md) for the steps taken, measured gains, current bottlenecks, validation status and cleanup record across startup, scrolling, GGUF and ONNX. The dated comparisons below retain their original workloads and are not interchangeable with the latest measurements.

The [October 23 ONNX/GGUF comparison](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/onnx/README.md) covers five
matching checkpoints on Pixel 9, provider placement, thread tuning, memory and
the Llama INT8 compatibility workaround. ONNX dynamic-cache exports use CPU by default; accelerator experiments and
iPhone measurements and iOS simulator regression checks are reported separately. The earlier GGUF-only baseline below used different
quantizations and a longer generation workload, so its numbers are not directly
comparable to that report.

Measured on a **Google Pixel 9 running Android 17**, on **October 15, 2026**.
All inference runs locally through llama.cpp. Native placement logs verified
Vulkan GPU offload for every model below.

| Model | Quantization | CPU (tokens/sec) | Vulkan (tokens/sec) | GPU layers |
|-------|--------------|----------------:|-------------------:|-----------:|
| SmolLM2 135M Instruct | Q4_K_M | 62.50–64.57 | **73.18–73.40** | 31 |
| Gemma 3 270M IT | Q4_K_M | 41.64–42.65 | **42.96–43.20** | 19 |
| Qwen3 0.6B | Q8_0 | 18.91–26.31 | **22.74–22.81** | 29 |
| LFM2 350M | Q4_K_M | 44.68–70.04 | **54.84–57.98** | 17 |
| Qwen2.5 0.5B Instruct | Q4_K_M | 24.57–28.59 | **35.99–36.33** | 25 |

These are sustained **decode** rates, excluding prompt processing and the first
token, shown as the range across two passing runs per backend. Each run generated
at least 512 tokens using matching prompts and settings: greedy sampling,
4,096-token context, 4 generation / 4 batch threads, batch 256, microbatch 64,
and F16 KV cache. The app ran in the foreground with no active downloads;
runs started at nominal or mild thermal status. The debug APK used release-built
native code.

All five models passed load, generation, cancellation, unload, reload, and recovery
checks on the final installed build. GPU acceleration helps some models more than
others; thermal state and OS caching affect the results. These measurements are
an earlier project baseline, rather than a maximum-throughput claim or a measure
of answer quality. They cover the PR #17 working tree with local fixes and existing
edits; they are not a clean release-build certification.

Earlier failed or inactive-GPU trials are excluded from these ranges. Remaining
observations include generic native warnings, a three-model chat picker limit,
and context-dependent answer errors on small models. Raw device captures and
benchmark logs are kept outside the repository.

---
