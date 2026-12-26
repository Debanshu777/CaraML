---
description: Reproducible on-device AI benchmarks for CaraML, including Pixel 9 CPU and Vulkan results, ONNX comparisons, workloads, and limitations.
---

# On-device AI benchmarks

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
