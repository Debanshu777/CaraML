# Vulkan memory, startup and response checks on Pixel 9

**26 December 2026 · Pixel 9 · Android 17 · Mali-G715.** The control is CaraML
`3b864c4a`, with the updated llama.cpp b13719 and stable-diffusion.cpp
master-1307. Both APKs use the same engine pins and the same LFM2.5 350M
QAD Q4_0 file. The [earlier engine comparison](upstream.md) used a different
baseline.

## Results

The [first pair](../results/pixel9-inference-vulkan-first-2026-12-26.json)
started with an empty shader directory. The first prompt reached its first
token in 3.13 s on the control and 3.28 s on the candidate. Including engine
initialization and model load gave 3.54 s and 3.50 s. One pair gives no
evidence of a first-use speedup. Peak sampled process memory during the
96-token reply fell from 909.4 to 793.2 MiB.

With the [shader directory populated](../results/pixel9-inference-vulkan-repeat-2026-12-26.json),
the new process reached the first token earlier and used less peak memory
in all four alternating pairs. The median saving during generation was
**150.6 MiB**. Median decode stayed near 74 tokens/s. All ten speed trials,
including the first pair, matched the upgraded engine's uninstrumented
reply and token events. Every trial offloaded the same 17 layers.

| Fresh processes, shader reuse available | Control median | Candidate median | Median paired change |
| --- | ---: | ---: | ---: |
| Engine initialization | 28.6 ms | 27.9 ms | +3.1% |
| Model and context load | 189.6 ms | 207.8 ms | +9.9% |
| First prompt to first token | 3,265 ms | 1,931 ms | −40.6% |
| Initialization, load and first prompt to first token | 3,501 ms | 2,178 ms | −37.8% |
| Warm prompt to first token | 248 ms | 247 ms | −0.6% |
| Decode | 73.14 tok/s | 74.13 tok/s | +5.3% |
| Complete 96-token reply | 1,546 ms | 1,531 ms | −3.9% |
| Complete 24-token follow-up | 541 ms | 500 ms | −7.3% |
| Sampled peak process PSS during 96-token reply | 910.2 MiB | 759.6 MiB | −16.6% |
| Process high-water RSS | 1,007.5 MiB | 863.8 MiB | −14.3% |

The final column takes the median of four within-pair percentages. It can
differ from the percentage change between the two medians. Individual decode
rates ranged from 65.2 to 74.3 tokens/s on the control and 66.7 to 79.9 on
the candidate. Three pairs decoded faster, but full replies were faster in
only two. The median rates differ by 1.35%. This small sample supports
retaining the existing speed, with no clear additional decode gain. Model
load alone was 18 ms slower by median. Startup improved during the first
prompt. The earlier engines used different kernels and produced different
replies, so their lower memory figure is a separate comparison.

The first candidate wrote 36 files totaling 602,232 bytes. All four repeat
processes saw 36 entries both before and after inference. The file sizes
and modification times were unchanged across those launches. Of the 36
shared libraries per APK (22 arm64 and 14 x86_64), only `libggml-vulkan.so`
differed. The candidate's 14 arm64 llama, GGML and diffusion libraries
matched the normal debug and benchmark packages byte for byte.

The [lifecycle pair](../results/pixel9-inference-vulkan-lifecycle-pair-2026-12-26.json)
matched on all five turns, including a long prompt split across batches,
recall, cancellation at token four, recovery, then clear, unload and reload.
The candidate used 36 shader files at entry and 46 after the new shapes.
The default cooldown wait expired before the candidate started. We resumed
with `--profiles candidate:pin` alone, verified the same APK, native library
and GGUF hashes, and passed both unchanged observations to the standard
parity check. Both processes started at 37.0 °C with thermal status zero
throughout the sampled boundaries. The lifecycle check reports no speed
comparison.

The [two fresh SD-Turbo processes](../../diffusion/results/pixel9-vulkan-sd-turbo-2026-12-26.json)
produced byte-identical 256 × 256 PNGs matching the earlier engine upgrade.
They used [the same one-step workload and seed](../../diffusion/README.md#native-engine-upgrade).
The cache grew from 46 to 75 files on the first generation. Its 75 files
retained the same sizes and modification times after the second process.
Android reported light throttling at the end of the first generation and
during the second. Both are functional checks only. No diffusion performance
claim follows from these runs.

## Why memory grew

The [instrumented runs](../results/pixel9-vulkan-capture-diagnostics-2026-12-26.json)
captured graph resource counts after synchronization. After the 32-token
warmup, the control retained one executable graph with three command buffers
and 211 descriptor sets. Repeating the prompt triggered another capture.
After the main turn there were two captures, seven command buffers and 685
descriptor sets. The first prompt did not need that second copy.

The targeted build retained three command buffers and 211 descriptor sets.
It records multi-token prompt work normally and replays the recurring
one-token decode work. The prompt check requires a batch of weight projections
and matching I64 KV row indices on ARM device `0xb8a20000`. A graph shape
change lets the backend reconsider capture.

| Diagnostic observation | Control | Targeted prompt policy |
| --- | ---: | ---: |
| Peak process PSS during the main turn | 910.6 MiB | 784.8 MiB |
| Android graphics PSS after the conversation | 673 MiB | 539 MiB |
| Graphics PSS after 1.5 s idle | 520 MiB | 345 MiB |
| Graphics PSS 1.5 s after unload | 57 MiB | 57 MiB |

Graphics memory contributes to process PSS. Adding the two values would count
some memory twice. These are separate instrumented processes. Android reported
thermal throttling, so their timings were excluded. A broader experiment that
also compacted submissions and forced a single graph slot was not selected.
The targeted change preserves other graphs and upstream submission boundaries.

## First use and cache reuse

The Android launcher configures a private directory under `codeCacheDir`.
GGML can reuse the optimized SPIR-V for the exact backend build and shader
recipe, including fusion and optimization settings. Android may evict these
files. A miss compiles the shader with the same options. Driver pipeline
creation, model loading and prompt processing still run. The cache is bounded
to 256 files of 128 KiB each, including headers. It stores no model data or
conversation text.

The first probe logged 36 shader compilations. Its next process reused 30
entries and compiled six again because recipes could share a slot. The
final implementation probes four slots per recipe. The host tests force
collisions and verify integrity and eviction handling. The benchmark counts
nonempty files before and after inference. A file count alone cannot identify
a valid hit.

## Why the engine upgrade changed the reply

This [separate token trace](../results/pixel9-response-divergence-2026-12-26.json)
compares `0c82951f` with `3b864c4a`. For each engine and backend, a diagnostic
runner recorded the fixed prompt's token IDs, the selected token and the two
leading scores around sampling. All 40 prompt IDs matched. The independently
reconstructed greedy choice agreed at all 608 steps across warmup, main and
follow-up turns. All four main replies reconstruct to the exact hashes in both
original uninstrumented pairs. Diagnostic timing was discarded.

| Backend | Shared prefix | First different choice | What changed |
| --- | ---: | --- | --- |
| Vulkan | 43 tokens | Token 44, “pollution” → “salt” | The original scores were 19.4371 vs 19.4231. The updated scores were 19.4290 vs 19.4518 in that same order. Neither token incurred a repetition penalty. This was the only change in the 96-token reply. |
| CPU | 46 tokens | Token 47, period → em dash | Both engines initially ranked the period first. The same 1.1 repetition penalty applied to the period. In the updated engine the em dash then led by 0.00191. The continuation changed. |

Small numerical differences were already present at the first prediction.
The prompt, sampler settings and output assembly agree. The trace identifies
where a different score ordering changed the answer. It cannot identify a
single responsible Pixel kernel or establish a change in answer quality.

## Reproduce the comparison

Use the [isolated build and stage instructions](README.md#build-and-stage).
Build the control at `3b864c4a` without any study overrides and the current
candidate with `-PcppStudyTuned=true`. In both builds use
`-I benchmarks/android/cpp-study.gradle`. Keep the same ABI list and committed
version catalog in both checkouts. Use fresh test package IDs for the first
pair. The driver verifies each installed APK and model against its local file
before and after the run.

```bash
install_study control.apk com.debanshu777.caraml.cppstudyprod
install_study candidate.apk com.debanshu777.caraml.cppstudytune
compare_vulkan() {
  python3 benchmarks/run.py android inference --serial "$serial" \
    --apk control.apk --candidate candidate.apk --model "$model" \
    --profiles pin candidate:pin --ctx 4096 --gpu 99 "$@"
}
compare_vulkan --blocks 1 --candidate-shader-cache empty --output build/vk-first.json
compare_vulkan --blocks 4 --candidate-shader-cache populated --output build/vk-repeat.json
compare_vulkan --blocks 1 --test lifecycle --candidate-shader-cache populated --output build/vk-life.json
python3 benchmarks/run.py test
```

Each trial starts a fresh foreground process. The first prompt generates
32 tokens, followed by a fresh 96-token main reply and a 24-token follow-up.
The 4,096-token limit is capacity. Prompt length is 40 tokens. The runner
uses four threads on cores 4–7, a 256-token batch, a 64-token microbatch and
17 Vulkan layers. Temperatures must be at most 37 °C at entry and Android
thermal status must stay zero. A mismatch in placement, content, reasoning,
events, stop reason or context use prevents a speed summary.

`cold_first_ms` starts at the first prompt. `init_to_first_ms` adds the
measured engine initialization and model load durations to that first prompt.
Both exclude UI launch, download and time spent collecting diagnostic data.
Warm decode excludes time to the first token. PSS is sampled every 100 ms
and at turn boundaries and can miss short peaks.
