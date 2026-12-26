# Pixel 9 native engine upgrade

The [follow-up study](vulkan.md) isolates the extra replay resources and traces the first different tokens. The upgrade measurements below refer to the earlier builds.

On 26 December 2026 we compared the optimized C++ runner at `0c82951f` with
[llama.cpp b13719](https://github.com/ggml-org/llama.cpp/releases/tag/b13719)
and [stable-diffusion.cpp master-1307](https://github.com/leejet/stable-diffusion.cpp/releases/tag/master-1307-0a45f1e).
Both use the GGML from the corresponding llama.cpp checkout. The previous pins
were `f46bc30c` and `c92d73c4`. The new pins are `525dba56` and `0a45f1ec`.

**The upgrade changes output and has a Vulkan memory cost.** Treat it as a
compatibility update. The old and new engines produced different text for the
96-token prompt on both backends. Matching lengths and stop reasons do not
establish that either reply is better. The driver retains the raw observations
but excludes those runs from the performance summary.

## Chat checks

We used a Pixel 9 with Android 17 and LFM2.5 350M QAD Q4_0, four threads on
cores 4–7, a 4,096-token capacity, 256/64 batches and greedy sampling. Each
pair alternated order in the next block. Each trial used a fresh foreground
process, battery temperature at most 37 °C at entry and thermal status zero.
The OS file cache may be warm. Vulkan offloaded all 17 layers. APK, native
library and model hashes are in each record. The 12 records cover 40 fresh
processes and 140 turns, including rejected comparisons.

- The [two CPU lifecycle pairs](../results/pixel9-inference-upstream-life-cpu-final-2026-12-26.json)
  and [one Vulkan lifecycle pair](../results/pixel9-inference-upstream-life-vk-final-2026-12-26.json)
  matched through a multi-batch prompt, recall, cancellation at token four,
  recovery, clear, unload and reload. These checks generate short answers.
- [Initial CPU trials](../results/pixel9-inference-upstream-cpu-2026-12-26.json)
  showed a median 467.1 ms model and context load versus 219.0 ms on the
  control. Although the file is labeled Q4_0, it includes a 65,536 × 1,024
  Q6_K matrix. [Upstream KleidiAI](https://github.com/ggml-org/llama.cpp/pull/29219)
  rounds those weights again to pack Q8. [Patch 0013](../../../libraries/patches/llama.cpp/0013-android-preserve-q6-k.patch)
  keeps Android Q6_K on GGML's lossless path. Other types remain eligible.
- In a [separate CPU rerun](../results/pixel9-inference-upstream-cpu-q6-2026-12-26.json)
  median load fell to 189.2 ms on the updated engine versus 228.7 ms on the
  control. The 32-token warmup matched again, but the main and follow-up
  replies differed. Load excludes engine initialization and prompt processing.
  Each CPU screen had two pairs. The two updated APKs were measured at
  different times, so this is evidence for avoiding the conversion, without
  establishing the exact size of a speedup.

## Vulkan memory and first use

The updated backend includes [on-demand compilation](https://github.com/ggml-org/llama.cpp/pull/33639)
and [Mali kernel changes](https://github.com/ggml-org/llama.cpp/pull/33704).
Vulkan compiles needed shader variants on the device. A fresh process can pay
that cost on its first prompt even when the weights load quickly.

The [final two Vulkan pairs](../results/pixel9-inference-upstream-vk-final-2026-12-26.json)
repeated the [initial result](../results/pixel9-inference-upstream-vulkan-2026-12-26.json).
The 32-token warmup and 24-token follow-up matched. The main reply changed
consistently across versions. These raw medians help diagnose the tradeoff.
The timings for different replies cannot establish a speed gain.

| Pixel 9 Vulkan, 4,096 context | Previous | Updated |
| --- | ---: | ---: |
| Model and context load | 212 ms | 175 ms |
| First token of the first prompt, excluding load | 2.39 s | 3.16 s |
| First token of the warm prompt | 587 ms | 249 ms |
| Decode, different replies | 65.2 tok/s | 73.7 tok/s |
| Complete 96-token reply | 2,043 ms | 1,540 ms |
| Peak process PSS during the timed reply | 671.9 MiB | 913.5 MiB |

The final study APK matched all 14 arm64 llama, GGML and diffusion native
library hashes in the normal debug and benchmark APKs. Both also packaged
x86_64. The [earlier CPU](../results/pixel9-inference-upstream-cpu-life-2026-12-26.json)
and [Vulkan](../results/pixel9-inference-upstream-vulkan-life-2026-12-26.json)
lifecycle checks before the Q6_K guard matched as well.

One [diagnostic pair](../results/pixel9-inference-upstream-vulkan-diag-2026-12-26.json)
showed 208.3 MiB more Android graphics memory after generation and about
37 MiB more native heap. The GGUF mapping used 5,064 KiB of PSS on both.
After 1.5 seconds idle with the model loaded, the graphics difference was
174.6 MiB. It fell below 0.1 MiB 1.5 seconds after unload. The graphics
increase appears tied to the active session. This short check cannot exclude
a leak over many sessions. These categories overlap process PSS.

[Graph replay on and off](../results/pixel9-inference-upstream-graph-2026-12-26.json)
used the same upgraded APK before the CPU Q6_K guard. Each setting ran twice.
All content, reasoning and token event hashes matched.

| Median, same engine | Replay enabled | Replay disabled |
| --- | ---: | ---: |
| Decode | 75.3 tok/s | 60.6 tok/s |
| Complete 96-token reply | 1,512 ms | 1,825 ms |
| Peak sampled process PSS during that reply | 919.4 MiB | 767.8 MiB |

Replay reuses recorded GPU work. It accounted for about **152 MiB** of extra
peak PSS in this test and increased decode throughput by about **24%**.
This isolates one contributor. The separate diagnostic and timing runs
cannot be added together. The upgrade used upstream defaults. The follow-up narrows capture on Mali-G715.

[Disabling SPIR-V optimization](../results/pixel9-inference-upstream-vk-opt-2026-12-26.json)
on the final APK shortened the median time to the first token of the first
prompt from 3.13 to 2.20 seconds. Warm decode fell from 72.9 to 66.5 tokens/s
and the timed reply took 1,684 ms instead of 1,550 ms. Both pairs matched
output. This setting remains an experiment because of the warm regression.

The [four-setting screen](../results/pixel9-inference-upstream-vk-switches-2026-12-26.json)
also disabled descriptor reuse and forced matrix-vector kernels in separate
processes. Forced MMVQ changed the output. The whole screen was excluded from
timing. All four overrides are available only in the benchmark instrumentation.

## Reproduce

Use the [build and stage instructions](README.md#build-and-stage) with separate
checkouts and their pinned submodules. Build `control.apk` at `0c82951f`
without study overrides. Build `candidate.apk` here with the same init script
and `-PcppStudyTuned=true`. Use the branch's committed version catalog. Set
`serial`, `model`, `name` and define `install_study` as in those instructions.
Use the following package IDs in place of the older study's two install calls.

```bash
install_study control.apk com.debanshu777.caraml.cppstudyprod
install_study candidate.apk com.debanshu777.caraml.cppstudytune
compare() {
  python3 benchmarks/run.py android inference --serial "$serial" --apk control.apk \
    --candidate candidate.apk --model "$model" --ctx 4096 "$@"
}
engines() {
  compare --profiles pin candidate:pin \
    --expected-engines llama.cpp-0.4.1-dev llama.cpp-1.2.0-dev "$@"
}
engines --blocks 2 --test lifecycle --output build/life-cpu.json
engines --gpu 99 --blocks 1 --test lifecycle --output build/life-vk.json
compare --profiles candidate:pin candidate:noReplay --gpu 99 --blocks 2 --output build/replay.json
compare --profiles candidate:pin candidate:noOpt --gpu 99 --blocks 2 --output build/opt.json
# Run separately. Each command exits nonzero when generated content differs.
engines --blocks 2 --output build/cpu-upgrade.json
engines --gpu 99 --blocks 2 --output build/vk-upgrade.json
engines --gpu 99 --diagnostic --blocks 1 --output build/vk-memory.json
```

The optional `--expected-engines` requires exactly two distinct labels and
matching presets in both packages. Without it, both sides must report the
same engine. Use a fresh output filename each time. Run
`python3 benchmarks/run.py test` to recompute the archived decisions offline.
See the [image generation checks](../../diffusion/README.md#native-engine-upgrade)
for the separate SD-Turbo workload.
