# Measuring the Android C++ runner

## Recent Changes

- The [shader reuse comparison](vulkan.md) checks the candidate shader directory at process start. Timings now include the first prompt as well as the warm turn.
- Use `--expected-engines CONTROL CANDIDATE` for version upgrades with matching presets. The two labels are mandatory in the recorded order when this option is used. Default comparisons still require one engine version.
- The [follow-up inference study](inference.md) measures CPU scheduling, Vulkan kernels, prompt batching and memory after unload. It uses the `android inference` command. The original `android cpp` protocol follows.

Use a dedicated, unlocked arm64 device with USB debugging, Python 3.11+, ADB, the Android build tools and a local GGUF. Run from the repository root. This debug instrumentation uses the app's release-compiled native engine and the Kotlin runner directly. Each isolated package has private storage, no Internet permission and no setup journey. The init script is only for this experiment. Never install an ordinary debug APK for this comparison.

The [engine upgrade check](upstream.md) compares the previous optimized C++ runner with the new pins. Results below describe the earlier revisions.

## Pixel 9 results on 26 December 2026

The Pixel ran Android 17 with 4 KiB pages. All timed comparisons used the same LFM2.5 350M QAD Q4_0 GGUF. A shorter reply cannot win a block because the host checks every token count and stream digest before summarizing. The absolute values below are medians. Within-block changes are reported separately.

### Final production comparison

**The final CPU build saved 168.2 MiB of sampled peak PSS (26.2%) across six alternating pairs.** Every pair used less process memory, and the RSS high-water mark fell by 167.9 MiB. Per-turn token counts, stop reasons, context usage, stream events, content and reasoning digests matched. Finalization took 2.71 ms in the original path and 0.15 ms in production. Total reply latency improved in only three of six pairs. Treat the small throughput and first-token differences as inconclusive.

The production APK uses the standard native build. All ten recorded arm64 library hashes matched both ordinary debug and benchmark APKs. The reference app runs the original path with all experimental changes disabled and a cache diagnostic enabled. The production app has no diagnostic or runtime selector. The isolated packages have different process baselines, so the absolute PSS values can differ slightly from the single-APK screen.

| Study | Path | Runs | Load (ms) | First token (ms) | Decode (tok/s) | Reply (ms) | Finalize (ms) | Follow-up (ms) | Peak PSS (MiB) | High-water RSS (MiB) |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [final](../results/pixel9-cpp-final-2026-12-26.json) | `base` | 6 | 202.2 | 116.1 | 94.8 | 1113.6 | 2.71 | 356.3 | 640.9 | 736.5 |
| [final](../results/pixel9-cpp-final-2026-12-26.json) | `production` | 6 | 202.6 | 114.1 | 95.4 | 1114.8 | 0.15 | 338.4 | 472.7 | 568.6 |

### Final Vulkan and lifecycle checks

The final APK also passed the five-turn sequences on [LFM2.5](../results/pixel9-cpp-final-lifecycle-2026-12-26.json) and [Qwen3](../results/pixel9-cpp-final-qwen-2026-12-26.json). Two additional pairs verified full Vulkan offload and stream parity on the final build. Median peak PSS was 8.7 MiB higher and replies took 9.9 ms longer. Two pairs are insufficient to establish a GPU regression or speed difference.

| Study | Path | Runs | Load (ms) | First token (ms) | Decode (tok/s) | Reply (ms) | Finalize (ms) | Follow-up (ms) | Peak PSS (MiB) | High-water RSS (MiB) |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [final-vulkan](../results/pixel9-cpp-final-vulkan-2026-12-26.json) | `base` | 2 | 233.0 | 588.5 | 64.6 | 2064.6 | 5.48 | 689.2 | 707.8 | 829.7 |
| [final-vulkan](../results/pixel9-cpp-final-vulkan-2026-12-26.json) | `production` | 2 | 214.4 | 589.6 | 64.0 | 2074.4 | 0.23 | 678.9 | 716.6 | 841.0 |

Across the ten reports, all 92 processes and 292 turns passed output validation with Android thermal status zero at the sampled boundaries. Run `python3 benchmarks/run.py test` to recompute each report from the stored samples.

### What changed

- Copied weights accounted for most of the saving. In the [36-process CPU screen](../results/pixel9-cpp-screen-2026-12-26.json), releasing complete pages after copying reduced median GGUF mapping RSS from 204.6 to 53.1 MiB. The read-only mapping remains valid, and the OS may keep cached file data. This does not shrink the model download.
- Demand-zero CPU attention storage lowered peak PSS in all six blocks. The OS maps zeroed pages when first used. The benefit depends on the unused portion of the context. The cache limit, precision and memory admission budget are unchanged.
- Reusing runner storage and skipping a discarded assistant-template render reduced the median time from last token to completion from 2.63 to 0.15 ms. All six blocks improved at this step. The runner still decodes template suffixes after an end-of-generation token. This result is specific to finalization.
- Fusing JNI reads improved the median paired reply time by only 1.0% and increased follow-up latency by 3.2%. The screen showed no memory benefit. The branch keeps the existing public bridge and JNI implementation.
- In the [16-process packing study](../results/pixel9-cpp-packing-2026-12-26.json), the Pixel selected KleidiAI 4×8. Specialized Q4_0 packing reduced load time in two of four blocks and increased full reply time in all four. Adding it to the memory changes increased paired median load time by 1.5%. The branch keeps upstream Q4_0 packing.

### Isolated CPU trials

| Study | Path | Runs | Load (ms) | First token (ms) | Decode (tok/s) | Reply (ms) | Finalize (ms) | Follow-up (ms) | Peak PSS (MiB) | High-water RSS (MiB) |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [screen](../results/pixel9-cpp-screen-2026-12-26.json) | `base` | 6 | 224.4 | 121.9 | 95.4 | 1134.5 | 2.63 | 354.5 | 639.8 | 737.0 |
| [screen](../results/pixel9-cpp-screen-2026-12-26.json) | `weights` | 6 | 225.3 | 134.4 | 95.3 | 1132.0 | 2.66 | 358.9 | 489.0 | 586.7 |
| [screen](../results/pixel9-cpp-screen-2026-12-26.json) | `kv` | 6 | 211.3 | 120.5 | 95.8 | 1115.7 | 2.62 | 346.9 | 620.7 | 718.2 |
| [screen](../results/pixel9-cpp-screen-2026-12-26.json) | `buffers` | 6 | 223.0 | 115.6 | 97.0 | 1098.4 | 0.15 | 364.4 | 643.2 | 740.0 |
| [screen](../results/pixel9-cpp-screen-2026-12-26.json) | `jni` | 6 | 212.2 | 125.7 | 97.3 | 1109.5 | 2.61 | 369.9 | 643.1 | 740.9 |
| [screen](../results/pixel9-cpp-screen-2026-12-26.json) | `all` | 6 | 221.0 | 122.2 | 97.1 | 1113.9 | 0.16 | 356.1 | 465.6 | 562.8 |
| [packing](../results/pixel9-cpp-packing-2026-12-26.json) | `base` | 4 | 222.9 | 120.3 | 96.6 | 1097.1 | 2.57 | 354.3 | 638.8 | 735.5 |
| [packing](../results/pixel9-cpp-packing-2026-12-26.json) | `memory` | 4 | 208.1 | 98.7 | 93.8 | 1133.0 | 2.74 | 330.2 | 464.5 | 560.9 |
| [packing](../results/pixel9-cpp-packing-2026-12-26.json) | `repack` | 4 | 214.3 | 115.1 | 91.0 | 1169.4 | 2.96 | 344.8 | 638.4 | 735.3 |
| [packing](../results/pixel9-cpp-packing-2026-12-26.json) | `optimized` | 4 | 215.1 | 125.9 | 95.9 | 1113.7 | 2.60 | 328.9 | 463.9 | 561.1 |

### Context size and Vulkan

These two comparisons isolate the memory changes. The 8,192-token context still uses the short rain prompt. All four 8K pairs saved memory and reduced model load time. The paired median change was −34.8% for peak PSS and −17.3% for load time. The cache will consume more physical memory as it fills.

For the 2,048-token Vulkan comparison, all 17 layers reported by the runner were offloaded. Both paths already had only 52.5 MiB of GGUF mapping RSS after generation. GPU KV allocation is unchanged. Median peak PSS was essentially identical, and median paired reply time increased by 1.0%. Total GPU allocations are outside the scope of these process measurements.

| Study | Path | Runs | Load (ms) | First token (ms) | Decode (tok/s) | Reply (ms) | Finalize (ms) | Follow-up (ms) | Peak PSS (MiB) | High-water RSS (MiB) |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [context](../results/pixel9-cpp-context-2026-12-26.json) | `base` | 4 | 243.6 | 138.5 | 93.0 | 1168.2 | 2.76 | 356.5 | 707.6 | 803.5 |
| [context](../results/pixel9-cpp-context-2026-12-26.json) | `memory` | 4 | 202.6 | 134.2 | 94.0 | 1136.5 | 2.78 | 340.7 | 461.2 | 556.7 |
| [vulkan](../results/pixel9-cpp-vulkan-2026-12-26.json) | `base` | 4 | 195.4 | 592.3 | 64.0 | 2084.0 | 5.81 | 675.6 | 712.5 | 836.4 |
| [vulkan](../results/pixel9-cpp-vulkan-2026-12-26.json) | `memory` | 4 | 194.6 | 590.4 | 63.3 | 2092.2 | 4.41 | 690.7 | 712.5 | 837.9 |

### Output and cache checks

The [LFM2.5 lifecycle](../results/pixel9-cpp-lifecycle-2026-12-26.json) and [Qwen3 0.6B Q8_0 lifecycle](../results/pixel9-cpp-qwen-lifecycle-2026-12-26.json) each passed a 470-token uncached prompt prefix split across batches, follow-up, cancellation at four tokens, recovery, context reset and reload. LFM reused 486 of 486 cached tokens on the first follow-up. Qwen3 reused 481 of 497. Its template changes the previous suffix. The existing reconciliation already finds the valid prefix, so the production change avoids moving the token array while preserving that logic.

## Build and stage

Build the instrumented reference at commit `68a2afe86dd7ac18e3b85d38763117477deebb58` in a separate clean checkout with the pinned submodules. The reference includes the original implementation from `83e7747d` and the experimental paths. The current checkout compiles the production implementation without selectors. In **each checkout**, build the isolated APK and save it under a distinct name outside the Gradle output tree before any regular Android build.

```bash
./gradlew --no-parallel -I benchmarks/android/cpp-study.gradle \
  -Pandroid.injected.build.abi=arm64-v8a :app:androidApp:assembleDebug
# Use reference.apk at the checkpoint and production.apk at the current revision.
cp app/androidApp/build/intermediates/apk/debug/androidApp-debug.apk /path/to/production.apk
```

Run the remaining commands in Bash at the current revision. The install refuses to replace any package. If either ID is already in use, identify the installed build before proceeding.

```bash
set -e
serial=SERIAL
ref=/path/to/reference.apk
prod=/path/to/production.apk
model=/path/to/LFM2.5-350M-QAD-Q4_0.gguf
name=$(basename "$model")
[[ "$name" =~ ^[a-zA-Z0-9._-]+\.gguf$ ]]
install_study() {
  local apk=$1 pkg=$2 badging
  badging=$(aapt2 dump badging "$apk")
  grep -F "package: name='$pkg'" <<< "$badging"
  if grep -q android.permission.INTERNET <<< "$badging"; then exit 1; fi
  adb -s "$serial" install -R -t --user 0 "$apk"
  adb -s "$serial" shell run-as "$pkg" mkdir -p files/benchmarks
  adb -s "$serial" shell -T run-as "$pkg" sh -c "'cat > files/benchmarks/$name'" < "$model"
}
install_study "$ref" com.debanshu777.caraml.cppstudy
install_study "$prod" com.debanshu777.caraml.cppstudyprod
```

## Run

The driver checks the remote APKs and GGUFs against local SHA-256 hashes before and after each study. Use a new output path per run.

```bash
study() {
  python3 benchmarks/run.py android cpp --serial "$serial" --model "$model" --apk "$ref" "$@"
}
# Direct comparison of the original path and the retained code.
study --production-apk "$prod" --blocks 6 --output build/cpp-final.json
study --production-apk "$prod" --test lifecycle --blocks 1 --output build/cpp-final-lifecycle.json
study --production-apk "$prod" --gpu 99 --blocks 2 --output build/cpp-final-vulkan.json

# Individual experiments use the reference APK alone.
study --output build/cpp-screen.json
study --variants base memory repack optimized --blocks 4 --output build/cpp-load.json
study --variants base memory --gpu 99 --blocks 4 --output build/cpp-vulkan.json
study --variants base memory --ctx 8192 --blocks 4 --output build/cpp-context.json
study --variants base memory --test lifecycle --blocks 1 --output build/cpp-lifecycle.json
```

To repeat the Qwen3 lifecycle checks, copy `Qwen3-0.6B-Q8_0.gguf` to the same private directory in each installed package using the staging command above. Point `model` at the second local file and use new output paths. The JSON records identify the exact model hashes.

Only remove the isolated installations that you created. Their private model copies will be deleted.

```bash
adb -s "$serial" uninstall --user 0 com.debanshu777.caraml.cppstudy
adb -s "$serial" uninstall --user 0 com.debanshu777.caraml.cppstudyprod
```

## Protocol

- Each sample starts a fresh process. Android may cache the model file between loads. Load time starts after runner initialization and ends after model and context creation. It excludes app launch, file transfer and downloads.
- The default CPU screen compares the original path (`base`), releasing complete file pages after copying weights (`weights`), demand-zero CPU KV storage (`kv`), reducing runner allocations and final formatting (`buffers`), batched JNI deltas (`jni`) and those four together (`all`). The second study compares both memory changes (`memory`), specialized Q4_0 packing (`repack`) and the three together (`optimized`). These two studies use per-process selectors in the reference APK. The first screen preceded the Q4_0 trial and a descriptor-allocation failure fix. The checkpoint includes both additions. Only the explicit repack variants enable the new kernel.
- Use an even number of variants, starting with `base`. A complete Williams square uses as many blocks as variants. It balances position and which variant immediately precedes another within each block. Before each launch the driver waits for Android thermal status zero and a `dumpsys battery` reading at most 35.5 °C. The recorded in-process battery broadcasts can lag or change after launch. A change in thermal status or output parity disqualifies the summary.
- Fixed settings are four threads for prompt and generation, batch 256, microbatch 64, greedy sampling, automatic fitting disabled, 2,048 context unless overridden. CPU requests zero GPU layers. Vulkan requests 99 and must actually offload. Compare only within the same model, context and placement.
- A 32-token warmup precedes a clear, the same system and rain prompts with a 96-token limit, then a live follow-up capped at 24 tokens. First token includes clear, prompt setup and prefill. Decode rate counts events after the first through the last token. Reply time includes the terminal drain and finalization. A lifecycle run separately covers a multi-batch prompt, follow-up, cancellation after four tokens, recovery, clear, unload, reload and another reply.
- The instrumentation compares streamed and final content and reasoning, including resync flags, token counts, context usage and stop reasons. The host checks hashes across all samples and checks cache reuse in the experimental APK. The production library has no history probe. It stores no reply text. Memory is whole-process proportional set size (PSS), sampled at the turn boundaries and every 100 ms. The Linux RSS high-water mark covers the entire process. Model mapping RSS comes from `smaps` after generation. Neither metric measures total system memory freed or all GPU memory.
- Tables use medians of absolute measurements. The JSON also reports the median within-block percentage change and the number of blocks where each value was lower. A lower decode rate is worse. Small shifts in short tests are descriptive. Preserve failed runs separately and rerun into a fresh file after resolving a failure.
