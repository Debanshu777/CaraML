---
description: Reproducible on-device AI benchmarks for CaraML, including Pixel 9 CPU and Vulkan results, ONNX comparisons, workloads, and limitations.
---

# On-device AI benchmarks

The speech fixture initializes the text ONNX Runtime before running Whisper and Kitten on verified files. The packaging check expects one shared runtime and one sherpa-onnx JNI library in each ABI. [Verification procedure](development.md#offline-speech-verification)

## Pixel 9 functional checks on 24 December 2026

A clean Android 17 install downloaded all three models (235.2 MiB). Declining the optional notification request once was enough. After an in-place update of this isolated test app with Android's internet permission removed, a cold start opened chat with SmolLM2 selected. Dictation, generation and playback worked. The first microphone test matched the reference. The offline test picked up background speech, which was edited out before sending.

The benchmark APK used the installed models to synthesize a 779-character list into 1,820,864 finite, non-silent samples at 24 kHz, about 76 seconds of audio. This was one functional check. The multi-trial timing results below come from 16 November and apply only to that Android build. Neither run measures iOS.

### Chat model spot check

The [recorded prompts and outputs](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-onboarding-2026-12-24.json) come from separate `OnnxGgufBenchmark` invocations with a fresh context, four CPU threads, temperature zero, a 48-token cap and one measured reply after warm-up. These three examples can expose failures but cannot establish general model quality.

| Model | File size | Asked for just the sum of two and three | One short Moon fact | Asked for the last word only |
| --- | ---: | --- | --- | --- |
| SmolLM2 135M Q4_K_M | 101 MiB | Answered four | Invented a discovery date | Repeated the sentence |
| SmolLM2 360M Q8_0 | 369 MiB | Correct sum with extra text | Misidentified the largest moon | Repeated the sentence |
| Qwen2.5 0.5B Q8_0 | 644 MiB | Returned `5` | Confused distance with diameter | Returned two words |

Keep the existing 135M download for setup checks. Evaluate a broader set of prompts before changing the pinned model or increasing the first-run download.

## Android onboarding setup and offline journey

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

Across three cold offline version 2 trials, median Dictate Stop to draft fell from 2.44 s to 1.28 s. Median playback to first PCM write was 2.28 s, and peak sampled memory was 815 MiB PSS. The English clip transcribed exactly from direct PCM and had one substituted word in two microphone trials. A follow-up smoke run had three word errors in the microphone recording of that phrase. A short synthetic Spanish clip had five word errors out of six. A longer Spanish clip had one error out of 23 words. A 29.5-second clip produced text from both decode windows. Cancelling preserved the draft and allowed another recording. SmolLM2 missed the arithmetic and instruction-following gate. [Pixel 9 shared speech runtime record](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-starter-sherpa-2026-11-16.json)

With the original version 1 GGML dictation bundle on the Pixel 9, one offline engine fixture measured 172 ms to the first GGUF token and 61 ms on a second empty-context pass. Whisper transcribed a two-second English clip in 1.995 s at 0% word error rate. Kitten produced 24 kHz PCM in 2.150 s. Sampled process memory peaked at approximately 341 MiB PSS. SmolLM2 returned four for two plus three in both passes; the compact onboarding chat model remains a known quality limitation. The fixture used files staged over USB. [Pixel 9 fixture record](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-starter-fixture-2026-11-16.json)

The version 1 Pixel 9 UI journey completed clean setup by queuing offline, restarting, and downloading 175.1 MB after connectivity returned. All three rows were ready 43.1 s after online relaunch. Three cold offline trials sent a typed prompt, inserted and sent a microphone transcript, and played and stopped the second reply. Median time to first visible text was 499 ms for the first prompt and 441 ms for the second. Median Dictate Stop to text in the draft was 2.44 s, playback tap to first PCM write was 2.21 s, and playback Stop to audio track release was 38 ms. The same spoken English phrase had 0% word error rate across the three trials. Sampled process memory peaked at 743 MiB PSS. The chat model missed the single-digit arithmetic check in all three trials, returning two wrong sums and a correct sum in a sentence. [Pixel 9 UI journey record](https://github.com/Debanshu777/CaraML/blob/main/benchmarks/android/results/pixel9-starter-journey-2026-11-16.json)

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
