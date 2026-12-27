---
description: Reproducible on-device AI benchmarks for CaraML, including Pixel 9 CPU and Vulkan results, ONNX comparisons, workloads, and limitations.
---

# On-device AI benchmarks

## Navigation, scrolling and search

### Pixel 9 development app, 27 December 2026

We used the regular debug package on Android 17, updated in place with its existing catalog and saved conversations. We followed the [four interactions](#reproduce-the-four-interactions) below with the same eight-second Perfetto configuration. For the query, substitute `com.debanshu777.caraml` for the benchmark package. FrameTimeline and the system view and window events cover this package. The configuration targets the separate benchmark app for custom tracing, so these recordings cannot isolate individual Compose functions.

The comparison below covers the running app before the change, the first visit on the updated app and a warm repeat. The first update already included the revised preview text and topic fan. The numbers count matched positive-duration UI callbacks. Reading across each cell shows **before → first visit → warm repeat**.

| Interaction | Frames | Dropped | App misses | p95 (ms) | Longest (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| Chat drawer → Models | 220 → 172 → 193 | 1 → 3 → 2 | 4 → 15 → 4 | 7.34 → 15.84 → 8.94 | 91.94 → 71.79 → 68.60 |
| Models ↔ Downloads | 431 → 421 → 432 | 0 → 0 → 0 | 11 → 14 → 10 | 6.28 → 6.06 → 6.36 | 59.70 → 95.57 → 81.99 |
| Scroll and reverse | 446 → 435 → 433 | 0 → 0 → 0 | 5 → 8 → 8 | 5.95 → 7.30 → 6.52 | 20.66 → 37.59 → 28.48 |
| Search keyboard | 163 → 161 → 162 | 0 → 0 → 0 | 1 → 3 → 2 | 9.31 → 10.65 → 9.46 | 18.41 → 16.00 → 15.42 |

The warm repeat still had more misses on scrolling and search than the running baseline. The drawer's longest callback shortened but lost frames remained. The first catalog visit and later visits have different cache and compilation states. These are single-device observations with a live catalog. Compare them separately from the optimized builds below.

After retaining the measured overview and keeping the history subscription alive across brief page changes, another run recorded the following results. Android reported thermal status 1 before the four catalog scenarios, up from 0 at the end of the earlier series. The trace configuration does not record CPU frequency. The results do not establish how much of the difference came from the code, device load or heat.

| Interaction | Frames | Dropped | App misses | p95 (ms) | Longest (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| Chat drawer → Models | 181 | 5 | 21 | 17.36 | 97.75 |
| Models ↔ Downloads | 415 | 0 | 13 | 6.68 | 170.07 |
| Scroll and reverse | 422 | 0 | 13 | 7.41 | 34.01 |
| Search keyboard | 152 | 0 | 8 | 11.64 | 20.28 |
| Chat keyboard | 275 | 0 | 18 | 13.85 | 39.82 |
| All chats ↔ graph | 390 | 3 | 15 | 8.13 | 127.64 |
| Topic focus and Back | 126 | 5 | 7 | 12.26 | 68.01 |
| Topic focus and Back, repeat | 128 | 4 | 5 | 9.31 | 68.30 |

The last three paths and the Chat keyboard have no pre-change recording. Each graph recording included two round trips. The topic test used system Back once and the header arrow once. On the preceding build, the same topic test recorded 2 and 3 drops across 122 and 124 frames, with 4 and 1 app misses. A library recording had 6 drops and 9 misses in 425 frames. The composer had no drops and 10 misses in 300 frames. Keeping the overview did not eliminate the stalls. On the next pass we removed per-row subcomposition when opening a short branch.

#### Installed build

The debug APK's SHA-256 is `6003c814ee80e9e18ebe41f533de505bf2e1eac0a27fc6c8b8d274cf37d211c2`. The library contained 54 saved chats in 12 topics with 11 follow-ups. The selected branch contained six chats and two follow-ups. Each short branch now measures its rows together. Longer branches still load rows on demand. Android reported thermal status 1 before and after the catalog series.

| Interaction | Frames | Dropped | App misses | p95 (ms) | Longest (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| Chat drawer → Models | 206 | 5 | 14 | 15.67 | 110.42 |
| Chat drawer → loaded Models | 191 | 6 | 5 | 9.43 | 95.04 |
| Models ↔ Downloads | 416 | 0 | 13 | 6.73 | 162.16 |
| Models scroll and reverse | 433 | 0 | 13 | 8.23 | 34.68 |
| Models search keyboard | 152 | 0 | 8 | 13.52 | 22.56 |
| Chat keyboard | 274 | 0 | 23 | 13.11 | 54.01 |
| All chats scroll and reverse | 438 | 0 | 3 | 6.14 | 15.90 |
| All chats search keyboard | 156 | 0 | 5 | 12.26 | 15.92 |
| All chats ↔ graph | 414 | 4 | 15 | 7.46 | 80.19 |
| Topic focus and Back | 129 | 2 | 1 | 6.09 | 40.97 |
| Topic focus and Back, repeat | 128 | 1 | 0 | 6.42 | 34.86 |

The short branch improved in both recordings. The capture of the overview after Back matched the original overview byte for byte. The catalog paths still missed more deadlines than the running baseline. Page transitions had long outliers, including a 162 ms UI callback on the Downloads route. A zero in the dropped column does not imply smooth animation.

The 11 recordings on the installed build covered 2,937 matched frames. Each keyboard recording showed four inset animation starts and four ends. All chats used the same swipe distances and keyboard gestures as Models. It had no pre-change measurement. Across 35 local traces in the comparison, the trace processor reported no buffer loss, overwrites, errors or low-memory kills. Screen captures were taken outside the timed intervals. The dense 40-chat branch used a Compose test fixture. No inference, speech or media generation was timed.

#### Reply statistics and context usage

On 27 December 2026 the Pixel 9 ran the same eight-second FrameTimeline configuration with two open/close cycles per recording. The original dialog used an existing in-memory reply in the regular development app. After installation the saved thread still had both prompts and failure notices. Reasoning and metrics are [session-only](architecture.md#local-conversation-history), so the new strip and ring checks used the [debug fixtures](development.md#composer-and-reply-control-regressions) with motion enabled. The writing fixture held the output and measurements constant.

| Interaction | Frames | Dropped | App misses | p95 (ms) | Longest (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| Original popup, Back to dismiss | 920 | 1 | 4 | 7.07 | 53.70 |
| No-answer strip | 907 | 11 | 2 | 7.14 | 34.89 |
| No-answer strip, repeat | 913 | 4 | 4 | 7.08 | 28.98 |
| Writing, no interaction | 927 | 0 | 0 | 7.54 | 17.01 |
| Context ring with width animation | 904 | 15 | 5 | 7.90 | 38.60 |
| Width animation, repeat | 916 | 21 | 5 | 6.98 | 35.27 |
| Context ring with fade | 913 | 20 | 4 | 3.90 | 36.03 |

The strip and width-animation captures used debug APK `a9c51d7f0c406d51f075c422723aabd7a8bb0a4e13684b63a6212954ae316ac0` at Android thermal status 2. Times are UI callback durations across each recording, including idle frames. The app and fixture have different surrounding controls. The measurements do not establish an improvement over the original popup or measure inference.

The fade build (`739decb2c9facf22de29efefd8e6e1db565b98e0f7f06c08bf43c0fb7a5f2dfc`) gave the numbers their final width once and faded them in. The recheck at thermal status 3 recorded a lower p95 but still dropped 20 frames. The different thermal states and small samples preclude attributing the difference to the fade. All seven traces had zero reported errors, buffer loss, overwrites and low-memory kills. Screenshots were taken outside timed intervals. These seven traces did not include the native keyboard or token generation.

#### Context ring during on-device generation

Use the [eight-second Perfetto configuration](#how-to-capture-the-interaction) with the regular debug package `com.debanshu777.caraml`. Check Android thermal status and the **current** skin reading in `adb shell dumpsys thermalservice` before and after each recording. Keep motion and glass enabled. For the fixed writing fixture, start with the numbers hidden and tap the ring four times about a second apart, starting a second into the trace. Capture screenshots outside the recording.

Use the [writing fixture](development.md#composer-and-reply-control-regressions) to isolate the toggle with fixed text. For live measurements use a new incognito chat in the regular app and select the installed SmolLM2 135M Instruct Q4_K_M. Send “list 80 trees with one fact each.” Wait for **Writing** and a visible ring before starting a steady stream measurement. Check the output token count before and after to confirm that the model was decoding throughout. A recording that includes startup or crosses the end of generation is a separate case.

During real generation, target the control by its accessible name. The microphone can return to the same coordinates as soon as the reply finishes. The Android CLI tap command can time out waiting for an idle screen while text changes. In that case, use the live layout immediately before each interaction. Check that the description still says **Context usage** and the center matches the ring. Stop if the selector disappears. Keep any screenshots outside the timed interval.

```bash
android layout --flat --no-idle
```

The [frame query](#reproduce-the-four-interactions) counts positive-duration UI callbacks with matching FrameTimeline records. To separate activity near a tap from background work, group those same rows by the following expression. It checks the 300 ms following each input delivery in a recording with only ring taps. A frame in that window can also include text layout, scrolling and system work.

```sql
EXISTS (
  SELECT 1 FROM slice i
  WHERE i.name = 'deliverInputEvent'
    AND a.ts BETWEEN i.ts AND i.ts + 300000000
)
```

On the same Pixel 9 at thermal status 1 (light), the original fade build missed a deadline on each tap. Reserving the toolbar space stabilized the editor but left four misses. Keeping the label measured and changing its opacity isolated the ring from its surroundings. The moving background still produced frames between taps.

| Writing fixture, eight seconds | Frames | Dropped | App misses | Drops near taps | Misses near taps | Longest UI callback (ms) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Original fade | 915 | 9 | 4 | 6 | 4 | 37.33 |
| Fixed space | 931 | 23 | 4 | 14 | 4 | 20.58 |
| Fixed space, repeat | 926 | 11 | 4 | 8 | 4 | 22.12 |
| Retained label | 928 | 18 | 2 | 7 | 0 | 11.54 |
| Retained label, repeat | 936 | 10 | 3 | 3 | 1 | 22.91 |
| Background held during generation | 88 | 1 | 4 | 0 | 4 | 7.91 |
| Background held, repeat | 85 | 4 | 1 | 3 | 1 | 6.92 |
| Immediate press feedback, run 1 | 42 | 0 | 0 | 0 | 0 | 9.28 |
| Immediate press feedback, run 2 | 42 | 0 | 0 | 0 | 0 | 2.85 |
| Immediate press feedback, run 3 | 42 | 0 | 0 | 0 | 0 | 3.08 |

Each row covers the same duration. Pausing the decorative drift during text generation removed continuous background work, so the number of matched callbacks fell. These counts describe the same four taps. Dividing the drop count by the smaller number of callbacks would compare different workloads. The two background-hold traces still had 406 and 408 total app surface records, including frames without a matching UI callback.

The installed APK matched SHA-256 `89f90200f684ebc6c7889cd8b5ed16acb597205d2032d3274a493d4dea47321e`. It replaced the context button ripple with immediate press feedback and a keyboard focus outline. The number fade remained enabled. The three final fixture traces each contained four presses and releases, 42 app surface records and 42 matched callbacks. There were two late presentations across those runs, neither flagged as an app deadline miss. The original and final recordings were both at thermal status 1, with current skin readings around 41.1 °C and 39.5 °C respectively.

**Live SmolLM2 results** used the same APK and real local inference. The tree reply finished during the first recording. The next prompt in that incognito conversation was “write 2000 words about a trip to mars.” The model continued writing throughout the next three recordings. The output counts below come from screenshots bracketing each trace, so they include time just outside the eight-second window.

| Live interval | Output tokens | Matched frames | Dropped | App misses | UI p95 (ms) | Thermal status |
| --- | --- | ---: | ---: | ---: | ---: | --- |
| Trees, includes completion and other input | 189 → 686 | 756 | 38 | 112 | 14.23 | 1 |
| Mars, collapse and reopen | 128 → 756 | 770 | 0 | 181 | 13.53 | 1 |
| Mars, no input, numbers visible | 1,499 → 1,996 | 755 | 1 | 154 | 15.12 | 1 |
| Mars, collapse and reopen near capacity | 2,744 → 3,284 | 711 | 0 | 164 | 14.09 | 1 → 2 |

The two steady interaction recordings showed live context moving from 866 to 1,494 and from 3,482 to 4,023 of 4,096 tokens. No drops appeared in either the matched callbacks or the full surface timelines. Of 345 matched app deadline misses, 12 fell within the tap windows and 333 outside them. The no-input recording also missed deadlines. The tree recording included additional input events and a transition to the completed reply, so the 38 drops cannot be attributed to a single control. Different reply lengths and ongoing inference make these intervals unsuitable for estimating a causal change in streaming performance. All seven final traces had zero reported errors, data loss, overwrites and low-memory kills.

#### Streaming and finishing a text reply

Use the same Pixel, model and [Perfetto configuration](#how-to-capture-the-interaction) as the live context check. Start a new incognito conversation and dismiss the keyboard after typing each prompt. Start recording about a second before tapping Send. Leave the conversation untouched until the recording ends. Test “name five planets.” and then “describe each planet in a sentence.” in that conversation. For more line wraps, follow with “write 2000 words about a trip to mars.” For this longer reply, start recording during **Writing** to capture the end. Repeat the planet follow-up, then send “list 80 trees with one fact each.” Actual reply lengths vary. Keep screenshots outside the traces.

Read the model's completion event and verify the token count, elapsed time and stop reason. Match the process and the prompt order. A previous result can still be the last log line while the next reply is in progress.

```bash
adb shell logcat -d -b main -v epoch -s Inference:I | grep -F 'complete: tokens=' | tail -2
```

Align the event with Perfetto using a `REALTIME` row from `clock_snapshot`. The completion time in trace nanoseconds is `ts + epoch_seconds * 1e9 - clock_value`. In the [frame query](#reproduce-the-four-interactions), use the start of the UI callback to assign each frame to a window.

- **Streaming** covers the logged generation duration preceding completion. This approximates first to last token. Send, prompt processing and model startup are separate.
- **Completion** covers the first 500 ms from the log event, including the return of reply actions. Include only recordings that cover the full interval.
- Count dropped presentations and app deadline misses separately. Also check the app surface in `actual_frame_timeline_slice` for drops without a matching UI callback. The timestamp is a proxy for the UI handoff. It cannot measure the exact time a label was visible.

**Pixel 9 results, 27 December 2026.** The original context-ring build above dropped four frames during the 29-token planet follow-up and one in the completion window. Keeping the Markdown renderer and [Writing row](demo.md#composer-and-reply-controls) mounted prevented the footer from moving as the reply settled. The context ring now applies increments below one percentage point directly. Earlier Edit buttons no longer replay their entrance at completion.

The intermediate build still dropped five frames in the first 550 ms of the planet follow-up. In that window Perfetto showed 53 `dispatchFrameCallbacks` events on the app's RenderThread and 54 surface frames, of which 24 matched UI callbacks. With the Send ripple removed and the entering prompt kept mounted, the equivalent window showed zero such events, 21 surface frames and 21 matched callbacks. The repeat showed zero events and 30 frames, all matched. Send and Stop still respond to pressure and keyboard focus.

The installed regular debug APK matched SHA-256 `f97f7b85b2ed53ba4b85b69a9d9f1bbcf2e0241346dece4c48a56d278c56b69e`. SmolLM2 135M Instruct Q4_K_M reached end of generation on all five prompts. Android thermal status stayed at 1 (light) with current skin readings of 40.4–40.8 °C. The table counts matching UI callbacks in each window. The Mars recording covers the last 2.9 seconds of a 5.9-second generation.

| Final build | Tokens | Streaming misses / frames | UI p95 (ms) | Completion misses / frames | Completion max (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| First reply | 43 | 9 / 19 | 24.89 | 1 / 52 | 55.18 |
| Planet follow-up | 31 | 7 / 18 | 24.01 | 1 / 4 | 39.90 |
| Mars, final portion | 430 | 19 / 121 | 11.72 | 1 / 4 | 37.86 |
| Planet follow-up, repeat | 31 | 6 / 27 | 13.24 | 1 / 4 | 30.29 |
| Tree list | 354 | 58 / 217 | 11.59 | 1 / 3 | 33.49 |

Across the five full recordings, Android flagged **zero drops in 1,204 app surface frames**. There were 125 app deadline misses on that surface. Of the 1,195 matched callbacks, 99 missed deadlines while streaming, five at completion and 20 before streaming. One additional surface miss had no matching callback. The first Send reached 211.9 ms before decoding started. Late frames can still cause a visible pause. These debug measurements cover a single phone and model, with different generated text on each run. All five traces had zero reported errors, data loss, buffer overwrites or low-memory kills.

#### Token delivery and reply controls

The follow-up uses the first two planet prompts and then the tree list in a fresh incognito conversation. The model is SmolLM2 135M Instruct Q4_K_M with Vulkan and a 4,096-token context. For these three short captures, use the eight-second configuration above with `atrace_apps` set to `com.debanshu777.caraml` for the regular package. Use only test prompts. The checked-in configuration restricts app markers to the isolated benchmark package by default.

Token counting and text accumulation run upstream of the dispatcher change. Only due snapshots and their matching live statistics cross to the caller, followed by any final text. Copy, Read aloud and composer controls stay composed during generation. Hidden actions take no layout space and are excluded from hit testing and accessibility. The Markdown document updates from its parser state.

Compare matched callbacks within each build type. A release APK signed locally with the development key uses the same package and model files, with debugging and minification off. The debug and release measurements have different runtime overhead. Reply lengths, first-use compilation and GPU load also vary across runs.

**Pixel 9, 27 December 2026.** Each cell counts app deadline misses over matched frames. Completion covers 500 ms from the logged stop. The three prompts in each row are in send order.

| Regular package (SHA-256 prefix) | Tokens per reply | First reply, streaming | Follow-up, streaming | Trees, streaming | Completion across replies |
| --- | --- | ---: | ---: | ---: | ---: |
| Debug before, `f97f7b85` | 50, 50, 157 | 20 / 33 | 10 / 32 | 30 / 96 | 2 / 63 |
| Debug after batching, `41e940ac` | 24, 38, 97 | 7 / 13 | 7 / 24 | 19 / 61 | 2 / 63 |
| Release after batching, `13db63ed` | 28, 180, 722 | 3 / 13 | 0 / 116 | 17 / 251¹ | 0 / 60¹ |

¹ The 722-token reply ran for 10.1 s. Its recording covers the first 5.7 s of streaming and excludes completion. The other eight recordings include the complete streaming and completion windows. The nine recordings had zero dropped presentations, trace errors, data loss, buffer overwrites or low-memory kills. The debug completion result was unchanged. Neither different reply lengths nor comparisons across build types establish the impact of batching in isolation.

On the release build, all 20 streaming misses had over 5 ms between the end of the matched RenderThread draw and the end of the actual app frame. Add `LEFT JOIN slice r ON r.id = f.draw_frame_id` to the frame query and calculate this interval as `(a.ts + a.dur - r.ts - r.dur) / 1e6`. Time after submission can include GPU and scheduling delays. The trace does not isolate a particular GPU operation. A separate CPU-only diagnostic on an intermediate build had zero streaming misses in 100 frames at about 45 tokens/s. The app retains Vulkan acceleration, which produced 71–75 tokens/s across these three release replies.

**Final release check.** The installed APK has SHA-256 `6b9c677dad45f3fd3e3005f60c12c8d0b1ce1e0963cfb59d0e67dfce5c1cc6da`. The “Making room” wave stays still during context cleanup. The status and Stop action remain visible. For this repeat, extend the tree recording to 16 seconds to include completion.

| Prompt | Tokens | Tokens/s | Streaming misses / frames | UI p95 (ms) | Completion misses / frames | Completion max (ms) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| First reply | 59 | 78.0 | 9 / 27 | 9.48 | 1 / 58 | 22.21 |
| Planet follow-up | 161 | 74.4 | 14 / 98 | 8.38 | 1 / 3 | 17.17 |
| Tree list | 682 | 71.1 | 25 / 416 | 9.92 | 1 / 3 | 20.31 |

All three replies stopped normally. Of 48 streaming misses across 541 matched frames, 45 had a post-draw interval over 5 ms. All three completion misses were on the first callback after the log event. Recomposition took 12.75–14.96 ms in those callbacks. The difference from the preceding release run shows that a clean completion in one sample is not a guarantee.

**Context limit.** After the tree list, send the Mars prompt. To cover generation and cleanup, use an 85-second recording with a 192 MiB buffer, the same process and frame sources and the same graphics, view and window markers. Omit the scheduler events. The model produced 3,103 tokens in 52.6 s, stopping at 4,092 of 4,096 context tokens. Streaming recorded 258 misses in 2,330 matched frames (UI p95 8.43 ms). Completion recorded zero misses in three frames. From 0.5 to 10 seconds after the stop, context cleanup produced 19 callbacks and zero misses. One more deadline was missed later in the recording. An earlier capture of the moving wave reported packet loss and overlapping events, so it is excluded from the totals.

**Warm repeat.** Start another incognito conversation without restarting the app. The three ordinary prompts produced 47, 39 and 156 tokens. There were 6/34, 6/30 and 11/91 misses during streaming, and zero misses across 66 completion frames.

Across all seven final recordings, Android reported **zero dropped presentations in 5,229 app surface frames**. Of the matched frames, 329/3,026 missed deadlines while streaming and 3/133 missed during completion. The other phases, including Send and prompt processing, are outside those two windows. A post-draw interval above 5 ms occurred on 325 of the 329 streaming misses. All seven traces passed the error, loss, overwrite and low-memory checks. Android thermal status was 1 (light) at the start and end of each recording.

#### Chat rendering with Android baseline profiles

On 27 December 2026 we compared two non-debuggable releases on the same Pixel 9. Use the normal application ID and install the APK together with its matching dex metadata. The APK and metadata must share a filename stem. Select the correct API range from `app/androidApp/build/outputs/apk/release/output-metadata.json`. The Pixel uses the API 31+ file. For a development-signed local release named `caraml.apk`, copy its own metadata beside it as `caraml.dm`, then run:

```bash
adb install-multiple --no-incremental -r caraml.apk caraml.dm
adb shell dumpsys package dexopt | grep -A4 'com.debanshu777.caraml]'
```

Check for `speed-profile` and `install-dm`. An APK-only install can initially run without profile compilation. The earlier APK-only result and these profiled installs differ in compilation state and thermal conditions. Compare the two profiled releases directly. The rules in `app/androidApp/src/main/baselineProfiles/chat-reply.txt` cover the list, Markdown, reply and composer controls. The updated Chat screen gives both bars and the editor one Haze source containing the artwork. It excludes changing text from the input to those blurs.

Use the three prompts and then the Mars prompt from the preceding check, with recordings of 8, 8, 16 and 85 seconds respectively. Record the first send after launching each install. Check `ctx=4096`, GPU offload and the process ID in the inference logs. Leave the model, sampling settings and UI update interval unchanged. No other input occurs during recording.

In addition to the frame query, inspect Android's GPU completion thread. Bind the streaming window to the logged duration and completion time as above. Count slices whose start falls inside the window and report their 95th percentile duration. These are fence waits observed by the app, which include queue delays. They do not measure kernel execution time or attribute the entire wait to inference.

```sql
INCLUDE PERFETTO MODULE slices.with_context;
SELECT count(*) AS waits, round(percentile(dur / 1e6, 95), 2) AS p95_ms
FROM thread_slice
WHERE process_name = 'com.debanshu777.caraml'
  AND name GLOB '*waiting for GPU completion*'
  AND ts BETWEEN $first_streaming_callback AND $last_streaming_callback_end;
```

Both installs used SmolLM2 135M Instruct Q4_K_M with Vulkan. The original APK has SHA-256 prefix `6b9c677d`. The updated APK has prefix `9947f32f`. Android reported thermal status 0 at the start and end of the eight recordings. The four rows compare the same prompts in the same order. Each pair shows original → updated.

| Prompt | Tokens generated | Tokens/s | Paired window (ms) | GPU wait p95 (ms) | Streaming misses / matched frames |
| --- | ---: | ---: | ---: | ---: | ---: |
| First reply | 31 → 28 | 76.3 → 79.2 | 341 | 38.39 → 21.24 | 2/12 → 3/12 |
| Planet follow-up | 44 → 51 | 69.1 → 76.0 | 622 | 18.67 → 11.09 | 4/29 → 1/28 |
| Tree list | 72 → 664 | 76.3 → 74.9 | 931 | 24.21 → 13.94 | 6/46 → 4/42 |
| Mars | 3,858 → 415 | 61.7 → 70.7 | 5,854 | 21.64 → 2.13 | 28/270 → 2/268 |

The model produced different text on each run. Tokens/s is the whole-reply figure. For the last two columns, start at each reply’s estimated first token and use the shorter of the two generation durations. Substitute the first UI callback start and last UI callback end in that window for the two SQL parameters, in trace nanoseconds. This compares equal amounts of streaming time. It does not control for differences in context length, line wraps or GPU scheduling.

The paired windows had 40 misses in 357 frames before and 10 in 350 after. The first reply had one additional streaming miss. Across full replies the counts were 441/2,914 and 13/724 respectively. The original Mars reply reached the context limit and accounts for most of the original frames. Both profiled installs finished all four replies with zero app misses in the 500 ms completion windows (68 and 70 frames). The original profile alone was sufficient for this run. The result does not isolate the contribution of the new rules.

**Sustained load and cold repeat.** Relaunch the app, start an incognito chat with the Mars prompt, then ask “continue the story for 2500 words with one paragraph for every day on mars from day 1 through day 100.” Use a 75-second capture with a 256 MiB buffer and the same event sources as the 85-second recording. The initial 318-token reply's separate trace overwrote its early events during idle time and is excluded. For a clean first-reply repeat, relaunch and capture the five-planet prompt for eight seconds.

| Context-limit run | Tokens | Tokens/s | GPU wait p95 (ms) | Streaming misses / frames | Completion misses / frames |
| --- | ---: | ---: | ---: | ---: | ---: |
| Original Mars reply | 3,858 | 61.7 | 18.94 | 429 / 2,825 | 0 / 2 |
| Updated continuation | 3,701 | 61.7 | 1.89 | 37 / 2,716 | 1 / 3 |

Both long generations stopped at 4,092 of 4,096 tokens. These are different prompts and similar sustained loads. Throughput matched to one decimal place. Thermal status changed from 0 to 1 on the continuation. Its first completion callback began 8.0 ms after the expected start and took 9.71 ms. A later cold launch at thermal status 1 generated 29 tokens at 76.7 tokens/s with zero misses during streaming (14 frames) or completion (60 frames).

The six usable updated recordings had **zero dropped presentations across 5,444 app surface frames**. Of matched frames, 50/3,454 missed deadlines during streaming and 1/133 at completion. All five ordinary completions met their deadlines. Send and prefill are separate from these windows. All included traces passed the loss, overwrite, error and low-memory checks. The measurements cover one Pixel, model and acceleration configuration.

#### Streaming batches and context reset

The previous profiled build (`9947f32f`) missed 37 app deadlines in 60.0 seconds of sustained decoding. On 36 of those frames, layout ran less than 13 ms after the preceding UI callback started. All 37 misses had more than 5 ms between the end of the RenderThread draw and the end of the app frame. The first callback at the context limit began 8.0 ms late and spent 9.71 ms on the UI thread.

The next build feeds text batches straight into the live Markdown document and anchors new replies at the end of the list. Prompt entry runs once. New lines do not restart a placement animation. The context reset collects its summary on a worker and uses the existing reply footer for status. Decoding, GPU offload, the 50 ms publication interval and the last text flush are unchanged.

Repeat the [profiled release setup](#chat-rendering-with-android-baseline-profiles) on the same Pixel with the same SmolLM2 model and settings. Use the app’s completion log to separate prompt processing, streaming and the first 500 ms after the last token. For a context-limit recording, confirm `stop=CONTEXT_FULL` and check the rest of the recording for work after that half-second window. Compare misses per second alongside raw counts because the number of UI callbacks depends on how often the list needs layout.

**Pixel 9 results, 27 December 2026.** The installed APK (`e690dceb`) matched the signed release and used `speed-profile` with its own dex metadata. SmolLM2 135M Instruct Q4_K_M used Vulkan with 31 GPU layers and a 4,096-token context. The test conversation was incognito. Thermal status was 1 during these four prompts. The earlier four recordings started at status 0.

| Prompt | Tokens, previous → current | Tokens/s, previous → current | Matched time | Streaming misses / frames, previous → current | Current completion misses / frames |
| --- | ---: | ---: | ---: | ---: | ---: |
| First reply | 28 → 40 | 79.2 → 77.5 | 341 ms | 3/12 → 1/12 | 0/59 |
| Planet follow-up | 51 → 28 | 76.0 → 80.8 | 334 ms | 1/14 → 0/10 | 0/3 |
| Tree list | 664 → 59 | 74.9 → 83.0 | 699 ms | 4/31 → 0/22 | 0/3 |
| Mars | 415 → 387 | 70.7 → 76.8 | 5,023 ms | 1/234 → 0/104 | 0/3 |

These equal-duration windows start at the estimated first token of each reply. They include 9 missed deadlines in 291 matched callbacks previously and 1 in 148 now. Across all four full replies, streaming misses fell from 13/724 to 1/152. Completion had no misses in either build (70 and 68 frames). The one late streaming callback took 0.85 ms on the UI thread with another 23.8 ms after the RenderThread draw. The short answers vary in length and speed. A single pair cannot establish equivalent throughput.

An intermediate build (`61d50997`) produced a 62-item ordered list with the Mars prompt. Its final ten seconds averaged 9.70 ms in recomposition and 5.19 ms in drawing per callback. It missed 47 of 1,119 streaming deadlines and the second callback after the context filled. The installed version reuses the styled text and drawing of unchanged list paragraphs. The standard renderer still handles links and inline images.

**Continuing the same conversation.** Send the Mars continuation from the previous check. Then ask “list 250 different stars with an interesting scientific fact about each one. number them from 1 to 250. do not stop early.” Follow with “continue the numbered list with 100 more stars and give three scientific facts for every star.”

| Turn | Context used | Tokens | Tokens/s | Elapsed (ms) | Streaming misses / frames | Completion misses / frames |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Mars continuation | 1,197 | 554 | 70.2 | 7,881 | 0/153 | 0/3 |
| Numbered list | 2,880 | 1,640 | 64.2 | 25,543 | 2/692 | 0/3 |
| Continue list | 4,092 | 1,183 | 55.9 | 21,143 | 1/597 | 0/3 |

The last three replies together decoded at 61.8 tokens/s. Sum the token intervals (tokens minus one per response) and divide by the sum of the three logged durations. This excludes prefill and the pauses between prompts. The previous sustained reply ran at 61.7 tokens/s in a single turn. These workloads span similar context sizes but differ in prompt count, output and thermal history.

Across seven captures, 4/1,594 streaming frames and 0/77 completion frames missed deadlines. Three misses had 16.3–29.1 ms after drawing. The fourth began 35.27 ms behind schedule at the first streaming callback of the last turn. At `CONTEXT_FULL`, the first callback took 9.53 ms and the next took 2.87 ms. None of the 45 subsequent callbacks missed during the remaining 22 seconds. Continue was fully visible above the editor. Across the entire recordings, Android reported zero dropped presentations in 3,188 app surface frames. Another 45 app deadlines were missed before streaming, including Send and prompt processing. All seven traces passed the error, loss, overwrite and low-memory checks.

**Fresh sustained run.** Relaunch the app, start Incognito and send the Mars prompt first. Capture 105 seconds with a 320 MiB buffer, the same frame and process sources and no scheduler events. This time a single reply reached `CONTEXT_FULL` at 4,092/4,096. Thermal status was 1 at both ends. The 105-second trace passed all four health checks.

| Sustained run | Decoded tokens | Seconds | Tokens/s | Streaming misses / frames | Misses/s | Context handoff misses / frames |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Previous continuation | 3,701 | 60.009 | 61.7 | 37/2,716 | 0.617 | 1/3 |
| Fresh Mars reply | 4,059 | 62.502 | 64.9 | 5/1,109 | 0.080 | 0/57 |

The number of UI callbacks per second fell from 45.3 to 17.7. Matched UI callback time fell from 182 to 149 ms per second of decoding, and RenderThread draw time fell from 98 to 45 ms per second. Individual UI callbacks were heavier at the 95th percentile (8.87 → 11.21 ms). GPU completion waits at the 95th percentile were 1.89 → 1.79 ms. All five remaining misses had 17.49–33.64 ms after drawing. That interval can include GPU queueing and scheduling. The trace cannot isolate the specific workload responsible. There was no observed sustained throughput loss on this phone. The replies differed in text and starting context.

Across all eight recordings on the installed build, Android reported zero dropped presentations in 9,203 app surface frames. There were 9/2,703 missed app deadlines during streaming and 0/134 during the 500 ms handoffs. Both context-limit events met all 60 handoff deadlines. Separately, 54 app deadlines were missed before streaming and three were missed 18–29 seconds after the last reply. The results apply to the tested Pixel, model and acceleration settings.

#### Full-window generation and recovery

The previous 4,059-token reply stopped at 4,092/4,096. Both reset attempts tokenized the same oversized exchange and neither reached `CaraML.native.systemPrefill`. In the multi-turn capture, a summary did run. When reading these traces, check the reset result and remaining usage as well as the stop reason. A stop records why decoding ended, before any compaction runs.

On the Pixel 9, eight of the nine prior streaming misses had long waits after drawing. The new Android build requests LOW global priority for the Mali-G715 compute queue when the driver advertises it. The application still runs the same SmolLM2 135M Q4_K_M workload with 31 GPU layers, a 4,096-token window and the same text update interval. No pauses were added to decoding.

An intermediate build (`8b2b173c`) produced 4,059 tokens in 62.011 seconds (65.4 tokens/s). The maximum GPU completion wait during streaming fell from 34.46 to 3.38 ms. Its only streaming miss in 1,104 frames came on the first token. That UI callback took 13.62 ms and RenderThread took 5.82 ms. The subsequent reset took 9.78 seconds and left 414 tokens in use. The next build prepares the ring before the first token, leaving the output counter hidden until a token arrives.

With the ring ready (`99394112`), the same 4,059-token test ran at 64.6 tokens/s. The maximum GPU wait was 2.80 ms. Both misses in 1,119 streaming callbacks fell in the first 30 ms, including an 11.30 ms recomposition. The reset left 381 tokens in use after 10.13 seconds. Asked which planet the trip was to without repeating its name, the model mentioned Mars but ignored the one-word instruction. A separate two-turn chat went from 4,092 to 576 tokens and also retained Mars. Exclude that two-turn recording from the frame comparison because Perfetto reported four overlapping slices. Another capture ran past a short reply and overwrote the start of the trace.

Preparing the empty Markdown document during prompt processing (`6030a192`) produced 4,059 tokens at 65.1 tokens/s and one missed deadline in 1,116 streaming callbacks. The first callback began 7.68 ms late and spent 8.39 ms in text measurement. There were no further misses through the reset to 554 tokens and no dropped presentations. The next build resolves the regular reading font during prefill. Its baseline profile includes the ring, counter, streaming document and paragraph rendering.

**Final Pixel 9 verification.** Installed the development-signed, non-debuggable release (APK SHA-256 prefix `dbcc0ab5`) with its matching profile. Both sessions used Incognito, SmolLM2 135M Instruct Q4_K_M, GPU offload and thermal status 1. First ask for the 2,000-word Mars trip in a fresh chat, then ask “which planet was the trip to. answer in one word.” Relaunch for the shorter prompts above, moving from the Mars story directly to the numbered star list and its continuation. The earlier run used a separate Mars continuation. The sampled replies and individual turn lengths vary.

| Turn | Tokens | Elapsed (ms) | Tokens/s | Streaming misses / frames | First 500 ms misses / frames |
| --- | ---: | ---: | ---: | ---: | ---: |
| Fresh Mars story | 4,059 | 61,816 | 65.6 | 0/1,101 | 0/1 |
| Question after reset | 10 | 124 | 72.6 | 0/1 | 0/3 |
| Name planets | 70 | 854 | 80.8 | 0/22 | 0/60 |
| Describe planets | 62 | 790 | 77.2 | 0/22 | 0/3 |
| Trees | 378 | 4,929 | 76.5 | 0/146 | 0/3 |
| Mars in the same chat | 775 | 10,988 | 70.4 | 0/216 | 0/3 |
| Numbered stars | 1,455 | 23,031 | 63.1 | 0/629 | 0/2 |
| Continue list | 1,191 | 21,100 | 56.4 | 0/608 | 0/3 |

All eight final traces passed the error, loss, overwrite and low-memory checks. Perfetto reported 0/2,745 missed app deadlines during streaming and 0/78 during handoff, compared with 9/2,703 and 0/134 previously. The 6,471 app surface frames across the complete recordings included no dropped presentations or app deadline misses. Android marked 16 presentations late outside streaming, including one during handoff. These are separate FrameTimeline signals. The longest GPU completion wait in the fresh story was 3.14 ms. Across both sessions, 8,000 tokens took 123.632 seconds of decoding, or 64.6 tokens/s using token intervals, versus 64.2 previously. This is a single-device comparison, with no fixed seed.

Both context stops occurred at 4,092/4,096. The single long answer compacted to 340 tokens in 8.15 seconds and the multi-turn list to 597 in 13.31 seconds. The traces include both summary and replacement prompt prefill. The follow-up named Mars but answered in a sentence. Compaction time is additional waiting time after the last token and is excluded from decode speed. On that build the transcript retained the original reply and **Continue** started a new request.

#### Automatic reply continuation

On 27 December 2026 the Pixel 9 ran the development-signed release (`2b02a3a4`, matching speed profile) in Incognito with SmolLM2 135M Instruct Q4_K_M and a 4,096-token window. A mid-reply reset uses short excerpts and the exact end of the answer. It skips the extra generation for a summary. Between-turn summaries are unchanged.

Measure reset time from the two `contextReset` log entries. Measure the pause from the segment's `CONTEXT_FULL` completion to the next `first_token` event, including the internal continuation request. Check these against `CaraML.native.systemPrefill`, `userPrefill` and `firstToken` in Perfetto using its realtime clock snapshot. The first resumed token can precede the next screen update. There is no tap between segments.

| Reply and boundary | Output tokens before reset (cumulative) | Window before → after | Reset (ms) | Pause to first token (ms) |
| --- | ---: | ---: | ---: | ---: |
| Mars diary | 3,518 | 4,092 → 364 | 943 | 1,243 |
| New worlds, first | 2,513 | 4,092 → 462 | 1,305 | 1,422 |
| New worlds, second | 6,111 | 4,092 → 464 | 1,285 | 1,392 |
| Fresh Mars story | 4,059 | 4,092 → 291 | 1,272 | 1,560 |

In a fresh chat ask for a 2,000-word Mars trip, followed by a 2,500-word diary from day 1 to day 100. The diary continued for 496 tokens and ended naturally, with 4,014 tokens on one reply. Its trace had two overlapping slice import errors, so use its log timings only. Ask for a numbered star list, a continuation with three facts per star, then a 5,000-word story about an astronaut exploring new worlds. The story ran through two resets. Stop after the second restart preserved the partial answer and left it paused. The small model repeated prose even before the first reset. Continuation cannot guarantee new content.

The new-worlds trace had no import errors, data loss, buffer overwrites or low-memory kills. Thermal status rose from 0 to 1. All 10 app frames between the two context stops and their respective resumed tokens met their deadlines. FrameTimeline showed 5 missed app deadlines in 2,253 surface frames and no dropped presentations. One miss occurred at the original first token and four during drawing after the second restart. The first two segments decoded at 58.3 and 65.1 tokens/s. Cancellation ended the third segment without a complete decode measurement.

For the closest comparison, start another fresh chat and repeat “write 2000 words about a trip to mars.” The first window produced 4,059 tokens at 65.6 tokens/s, matching the earlier workload and rate. Reset took 1.27 seconds, down from 8.15 seconds. The model resumed after 1.56 seconds and generated 17 more tokens before finishing. The single answer showed 4,076 tokens. The model repeated the last sentence. On the follow-up “which planet was the trip to. answer in one word.” it correctly named Mars in a sentence.

The fresh story trace passed the same health checks at thermal status 1. One of 2,791 app surface frames missed its deadline, 8 ms after the original first token. No deadlines were missed during reset (2 frames), resumed output (4) or the first 500 ms after completion (58). There were 11 late presentations overall, including one during completion, and no dropped frames. The follow-up had no misses or drops in 55 frames. These are single-device observations with variable sampling. The earlier 8.15–13.31 seconds measured reset alone, before any manual wait or continuation request.

### Earlier optimized build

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

The upgrade test opens **Settings → Voice & dictation → Manage** when Chat hides its setup shortcut. At handoff and offline startup, `optimizationNoticeVisible` records whether accessibility observed the brief load notice. It replaces `usedSaferPlan`. A missed notice leaves the actual plan unknown.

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
