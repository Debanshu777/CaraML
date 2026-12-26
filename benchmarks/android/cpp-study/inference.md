# Pixel 9 inference speed and Vulkan memory

Reproduce this historical study at CaraML `0c82951f` with its pinned submodules. Its shader counters and kernel overrides target that precompiled Vulkan backend. Current builds use upstream scheduling and compile shaders on demand. The current `cppStudyBaseline` isolates the sparse embedding change alone. The updated experiments count bytes passed to Vulkan shader-module creation. Runtime compiler memory and cached recipes are separate. Upstream can already skip FLOP splits on small graphs, so `vk0` can match the default.

**26 December 2026 • Android 17 • LFM2.5 350M QAD Q4_0**. This follow-up starts at `763580ff`, after the [original C++ memory changes](README.md). The original study's 168 MiB CPU saving is already in the baseline here.

The archive contains 118 fresh processes and 362 turns across 19 studies. Eighteen studies matched all output checks. One deliberately retained microbatch screen failed parity and has no timing summary. Run `python3 benchmarks/run.py test` to revalidate the records. An interrupted trial lost foreground focus and was discarded before collecting a replacement block.

## Production comparison

Across [four alternating Vulkan pairs](../results/pixel9-inference-final-vulkan-2026-12-26.json), **median peak PSS fell by 59.8 MiB and follow-ups finished sooner in every pair**. Main reply time improved in two pairs. The isolated scheduling screen overstated the throughput benefit. The production result supports a memory saving and faster short follow-ups on this workload. It does not establish a consistent main-reply speedup.

| 2,048 context, 17 layers offloaded | Before | Selected | Median paired change | Pairs improved |
| --- | ---: | ---: | ---: | ---: |
| Model and context load | 248.8 ms | 204.8 ms | −10.6% | 3/4 |
| First token | 588.8 ms | 586.2 ms | −0.5% | 3/4 |
| Decode | 64.0 tok/s | 64.5 tok/s | +2.1% | 3/4 |
| Complete 96-token turn | 2,074.5 ms | 2,063.7 ms | −1.4% | 2/4 |
| Follow-up | 691.9 ms | 652.2 ms | −5.7% | 4/4 |
| Peak process PSS during the main turn | 702.5 MiB | 642.6 MiB | −8.5% | 4/4 |
| Process RSS high-water mark | 833.5 MiB | 789.0 MiB | −5.4% | 4/4 |
| GGUF mapping RSS after follow-up | 52.5 MiB | 5.0 MiB | −90.5% | 4/4 |

The before and selected columns are separate medians. Paired changes come from individual blocks, so they can differ from a ratio of column medians. The selected APK matched all 13 arm64 llama and ggml library hashes in the normal debug and benchmark APKs. It contains no experimental selectors. The host compared layer count, event, content and reasoning hashes, token counts, stop reasons and context use on every turn.

The [4,096-token context check](../results/pixel9-inference-final-4k-2026-12-26.json) kept four prompt and generation threads on cores 4–7 with 256/64 batches. In two pairs, median throughput rose from 63.4 to 65.8 tokens/s, full reply latency fell from 2,085 to 2,028 ms and peak PSS fell from 726.6 to 659.2 MiB. Both pairs improved on all three measures. The prompt was still short. A 4,096-token context does not imply a 4,096-token prompt.

The [Vulkan lifecycle pair](../results/pixel9-inference-final-lifecycle-2026-12-26.json) matched through a multi-batch prompt, follow-up, cancellation at token four, recovery, clear, unload and reload. The initial long turn took 4.919 s before and 4.920 s with the selected build. This is a correctness check with a single pair.

The [CPU control](../results/pixel9-inference-final-cpu-2026-12-26.json) matched all turns with zero GPU layers. The two pairs showed 67.3 versus 85.9 tokens/s despite identical CPU kernel builds and unchanged scheduling. This sample is sensitive to scheduling, temperature and process order. Neither retained optimization targets CPU inference. Do not attribute the difference to these changes. CPU GGUF mapping RSS remained 53.1 MiB on both paths. A [second model, Qwen3 0.6B Q8_0](../results/pixel9-inference-final-qwen-2026-12-26.json), also matched on CPU for the full five-turn lifecycle.

## Where the Vulkan memory goes

The [CPU](../results/pixel9-inference-cpu-memory-2026-12-26.json) and [Vulkan](../results/pixel9-inference-vk-memory-2026-12-26.json) diagnostic runs show a change in where Android counts memory. On CPU, the median native heap grew from 10 to 242 MiB on load and graphics stayed at 29 MiB. Vulkan used a 36 MiB native heap at load and graphics grew from 29 to 271 MiB. The following [allocator probe](../results/pixel9-inference-vk-probe-2026-12-26.json) counted buffer allocations in ggml. Values in MiB are medians of two fresh processes per column at a context of 2,048.

| Phase | Baseline Android graphics | Live Vulkan buffers | Baseline GGUF PSS | With input pages released |
| --- | ---: | ---: | ---: | ---: |
| Before initialization | 29.0 | 0 | 0 | 0 |
| Model and context loaded | 270.5 | 236.1 | 52.5 | 0.01 |
| Warmup | 385.8 | 236.1 | 52.5 | 2.7 |
| After generation and follow-up | 455.1 | 236.1 | 52.5 | 4.9 |
| Immediately after unload | 455.1 | 0 | 0 | 0 |
| 1.5 seconds after shutdown | 57.0 | 0 | 0 | 0 |

Only 17,920 additional bytes of tracked Vulkan buffers appeared after load. All four processes freed all 247,582,272 tracked bytes at unload. Twenty shader modules with 443,052 bytes of SPIR-V remained through the final reading. This measures shader input size only. Compiled pipelines, driver-private storage, Android surfaces and GPU execution resources are outside the buffer counter.

A [separate idle check](../results/pixel9-inference-vk-idle-2026-12-26.json) left the model loaded for 1.5 seconds after generation. In the control, graphics fell from 435 to 325 MiB while exactly the same Vulkan buffer bytes were live. The reading remained at 325 MiB immediately after unload and fell to 46 MiB after another 1.5 seconds, before shutdown. Requesting command-pool resource release on every reset also showed a spike. The data supports transient graphics usage or delayed accounting. It cannot identify private driver allocations or establish that long sessions are leak-free.

Android's [graphics summary](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/os/Debug.java) includes driver-reported memory. It contributes to the [process memory report](https://developer.android.com/tools/dumpsys#meminfo). Never sum the graphics, file mapping, tracked buffers and total PSS columns. They overlap. Scanning `smaps` allocates Java objects, so these diagnostic totals are separate from the speed tests.

## Why the mapping can shrink

The model ties its input embedding and output projection to the same GGUF bytes. With full Vulkan offload the dense projection already has a dedicated device copy, while the CPU needs only the input rows it looks up. The measured file contains a 55,050,240-byte Q6_K embedding at byte offset 2,389,696. Its complete 4 KiB pages total 53,756 KiB, exactly the observed drop from 53,768 to 12 KiB at load. After all uploads, the Android LFM2 loader checks that the read-only input still points to the recorded file span and hints that complete pages may be discarded. Accessing a row faults it back in. Locked, lazy and verification loads skip the hint. The GGUF remains intact. This affects CPU-side residency even though the Vulkan allocation sizes stay the same.

## Speed screens

Use the paired results within each study. The starting battery temperature and process baseline differed between groups. The two-block screens are exploratory. Small shifts and cross-group differences are inconclusive.

- [Thread count, affinity and KleidiAI chunking](../results/pixel9-inference-cpu-screen-2026-12-26.json) gave no consistent reason to move away from four generation threads. The [4,096-context comparison](../results/pixel9-inference-plan-affinity-2026-12-26.json) used 256/64 batches and four workers on cores 4–7. Removing the masks increased median reply time from 1,281 to 1,365 ms. The [512/256 batch check](../results/pixel9-inference-app-affinity-2026-12-26.json) also favored keeping the masks for whole replies. The preset called `app` in that file represents the larger batch, before the installed plan overrides it.
- [CPU synchronization and short-convolution concatenation](../results/pixel9-inference-cpu-native-2026-12-26.json) did not improve sustained decode and follow-up together. The custom barrier has an additional spinning risk under contention. [Sharing the fast-core mask](../results/pixel9-inference-cpu-cluster-2026-12-26.json) across workers increased reply time in both 4,096-context pairs. The current thread policy stays in place.
- [Vulkan submission settings](../results/pixel9-inference-vk-screen-2026-12-26.json) showed 63.8 tokens/s with the existing asynchronous queues and 49.5 when forced synchronous. Changing only the node cap had little effect.
- [Microbatch 4 and 8](../results/pixel9-inference-vk-micro-2026-12-26.json) reached the first token earlier but changed the content and stream digests for the 96-token turn. The driver disqualifies the entire screen. Smaller prompt batches can select a different matrix-vector kernel.
- [Q4_0 shader rows](../results/pixel9-inference-vk-rows-2026-12-26.json) gave 59.1, 62.9 and 64.0 tokens/s for one, two and four rows per workgroup. A 1.4% shorter reply over two trials gives little evidence to change the existing two-row shader. The fourth profile in that file combines sparse embedding pages with a disabled FLOP threshold. It is separate from the selected build.

### Vulkan work submission

The [six-way screen](../results/pixel9-inference-vk-changes-2026-12-26.json) compared two runs per profile. The command-pool hint had the highest two-run median speed but saved no consistent peak memory. The divisor of eight improved reply time and peak PSS in both blocks while retaining a work limit. Removing that limit and raising the node cap increased latency.

| Experiment | Decode (tok/s) | 96-token reply (ms) | Peak PSS (MiB) |
| --- | ---: | ---: | ---: |
| Default | 61.7 | 2,128 | 712.3 |
| Divide estimated work by eight | 66.4 | 2,024 | 694.3 |
| Disable the work limit | 63.1 | 2,095 | 691.2 |
| Disable the work limit and raise the node cap | 57.5 | 2,247 | 693.0 |
| Release command-pool resources | 67.9 | 1,988 | 711.2 |
| Release mapped input pages only | 62.7 | 2,108 | 661.5 |

The study device reported Mali-G715, vendor `0x13b5`, device `0xb8a20000`, driver version `226504704` via `adb shell cmd gpu vkjson`. The isolated work-limit trials applied to all graph sizes. The production candidate uses the previous graph's work estimate and only changes the divisor for this Android GPU ID when that estimate is at most one billion floating-point operations. The node cap, completion fence, numerical kernels and layer placement are unchanged.

In a [second paired command-pool check](../results/pixel9-inference-pool-check-2026-12-26.json), the control used all 13 selected native libraries. Only the Vulkan library changed for the additional release flag. At 4,096 context, it reduced follow-up time by 2.4% but slowed main replies by 0.7% and increased peak PSS by 0.3% across two pairs. The selected build keeps the default pool reset.

## Shader reproducibility

Rebuilding the same Vulkan sources exposed an independent issue. Android NDK 28.1.13356709 on macOS sometimes emitted a different constant for an integer zero converted to FP16 in the diagonal or triangular shader. [Patch 0012 and its check](../../../libraries/patches/README.md#0012-vulkan-fp16-zeropatch) use floating-point zero. The original and selected production-comparison APKs already contained both correct shader binaries. The study builds included this fix. The new upstream source handles the conversion directly. No speed or memory benefit was attributed to it.

## Reproduce

Use the [C++ setup prerequisites and Bash install function](README.md#build-and-stage). Use an unused pair of study package IDs. Do not run the older reference installation commands for this test. From the repository root, build each variant separately and save the APK before building the next one.

```bash
build_inference_apk() {
  local dest=$1
  shift
  ./gradlew --no-parallel -I benchmarks/android/cpp-study.gradle \
    -Pandroid.injected.build.abi=arm64-v8a "$@" :app:androidApp:assembleDebug
  cp app/androidApp/build/intermediates/apk/debug/androidApp-debug.apk "$dest"
}
build_inference_apk build/baseline.apk -PcppStudyBaseline=true
build_inference_apk build/selected.apk -PcppStudyTuned=true
build_inference_apk build/experiments.apk -PcppStudyTuned=true -PcppStudyExperiments=true
```

To repeat the separate command-pool check, build the control without any `-PcppStudy` flags and the candidate with `-PcppStudyTuned=true -PcppStudyPoolCheck=true`. Use the two-pair Vulkan command at 4,096 context below, with a fresh output file. This isolates the extra resource-release flag on top of the selected scheduling and embedding changes.

The baseline reverses this study's shipping changes in the Gradle-owned source tree. The selected APK contains the ordinary native engine. The optional experiments build starts from the baseline and applies the files under `experiments/` to that same isolated tree. Normal builds have no study init script. The native override flags accept only the single task `:app:androidApp:assembleDebug` to avoid including an experiment in any other output. The first exploratory APKs predated the additional idle samples and later shader selectors. The JSON includes model, APK and native library hashes.

Set `serial`, `model` and `name` and define `install_study` as in the setup instructions. Use one candidate at a time. Both candidates share one isolated ID.

```bash
candidate=build/selected.apk
install_study build/baseline.apk com.debanshu777.caraml.cppstudyprod
install_study "$candidate" com.debanshu777.caraml.cppstudytune
measure_inference() {
  python3 benchmarks/run.py android inference --serial "$serial" --model "$model" \
    --apk build/baseline.apk --candidate "$candidate" "$@"
}
measure_inference --gpu 99 --profiles stock candidate:stock --blocks 4 --output build/vulkan.json
measure_inference --gpu 99 --ctx 4096 --profiles pin candidate:pin --blocks 2 --output build/vulkan-4k.json
measure_inference --profiles pin candidate:pin --ctx 4096 --blocks 2 --output build/cpu-4k.json
measure_inference --profiles pin stock --ctx 4096 --blocks 4 --output build/affinity.json
measure_inference --gpu 99 --test lifecycle --profiles stock candidate:stock --blocks 1 --output build/lifecycle.json
```

For the Qwen3 CPU lifecycle test, stage `Qwen3-0.6B-Q8_0.gguf` in both private model directories, change `model` to its local path, then use `--profiles stock candidate:stock --test lifecycle --blocks 1` and a new output path. Reset `model` before testing LFM2 again.

For experiments, use `candidate=build/experiments.apk` at installation. If switching, remove only a temporary study app you installed and verified. Repeat `install_study` for the candidate and its private model copy. Use a new output file each time.

```bash
measure_inference --profiles stock pin three pin3 two five chunk1 chunk8 --output build/cpu-screen.json
measure_inference --gpu 99 --profiles stock submit short sync --output build/vulkan-screen.json
measure_inference --profiles app unpin --blocks 6 --output build/batch.json
measure_inference --gpu 99 --profiles candidate:stock candidate:sparse --diagnostic --blocks 2 --output build/buffers.json
measure_inference --gpu 99 --profiles candidate:stock candidate:release --diagnostic --blocks 1 --output build/idle.json
measure_inference --gpu 99 --profiles candidate:stock candidate:micro8 candidate:micro4 candidate:micro16 --output build/micro.json
measure_inference --gpu 99 --profiles candidate:stock candidate:vk8 candidate:vk0 candidate:vkfew candidate:release candidate:sparse --output build/queues.json
measure_inference --gpu 99 --profiles candidate:stock candidate:rows1 candidate:rows4 candidate:vkcombined --output build/rows.json
measure_inference --ctx 4096 --profiles candidate:pin candidate:cluster --output build/cluster.json
measure_inference --profiles candidate:stock candidate:barrier candidate:concat candidate:both --output build/cpu.json
```

Each sample launches a fresh foreground process. The host checks the installed APKs and GGUF hashes before and after, reads only the trial PID's runner log and requires a native profile for every turn. Android thermal status must stay zero at sampled boundaries. Preflight waits for battery temperature at most 37 °C. The original C++ study used 35.5 °C. An interruption, changed context or layer count, or a change to any turn's stop reason, usage, count or stream digests prevents a timing claim.

The [original timing definitions](README.md#protocol) apply. The default is four threads, no affinity mask, context 2,048, batch 256, microbatch 64, greedy sampling and fixed placement. GPU 99 requests full offload. All LFM2 Vulkan comparisons require the same 17 layers. These are direct Kotlin-to-native tests. They exclude UI, model fitting, downloads and non-greedy sampling. The speed turn follows a warmup and includes a fresh system prompt. The follow-up keeps the active context. Process RSS high-water covers the entire process. Speed PSS is sampled during the timed reply. Each percentage is the median of per-block changes relative to the first profile.
