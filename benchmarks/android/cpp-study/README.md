# Measuring the Android C++ runner

Use a dedicated, unlocked arm64 device with USB debugging, Python 3.11+, ADB, the Android build tools and a local GGUF. Run from the repository root. This debug instrumentation uses the app's release-compiled native engine and the Kotlin runner directly. The isolated package has its own storage, no Internet permission and no setup journey. The init script is only for this experiment. Never install an ordinary debug APK for this comparison.

## Build and stage

```bash
set -e
serial=SERIAL
pkg=com.debanshu777.caraml.cppstudy
model=/path/to/LFM2.5-350M-QAD-Q4_0.gguf
name=$(basename "$model")
[[ "$name" =~ ^[a-zA-Z0-9._-]+\.gguf$ ]]
./gradlew --no-parallel -I benchmarks/android/cpp-study.gradle \
  -Pandroid.injected.build.abi=arm64-v8a :app:androidApp:assembleDebug
apk=app/androidApp/build/intermediates/apk/debug/androidApp-debug.apk
badging=$(aapt2 dump badging "$apk")
grep -F "package: name='$pkg'" <<< "$badging"
if grep -q android.permission.INTERNET <<< "$badging"; then exit 1; fi
adb -s "$serial" install -R -t --user 0 "$apk"
adb -s "$serial" shell run-as "$pkg" mkdir -p files/benchmarks
adb -s "$serial" shell -T run-as "$pkg" sh -c "'cat > files/benchmarks/$name'" < "$model"
```

The install refuses to replace any package. If the ID is already in use, stop and identify the installed build. The host verifies the remote APK and model against local SHA-256 hashes before and after the study. Each output path must be new.

## Run

```bash
study() {
  python3 benchmarks/run.py android cpp --serial "$serial" --model "$model" --apk "$apk" "$@"
}
study --output build/cpp-screen.json
study --variants base memory repack optimized --blocks 4 --output build/cpp-load.json
study --variants base memory --gpu 99 --blocks 4 --output build/cpp-vulkan.json
study --variants base optimized --ctx 8192 --blocks 4 --output build/cpp-context.json
study --variants base optimized --test lifecycle --blocks 1 --output build/cpp-lifecycle.json
```

Only remove the isolated test installation that you created. Its private model copies will be deleted.

```bash
adb -s "$serial" uninstall --user 0 com.debanshu777.caraml.cppstudy
```

## Protocol

- Each sample starts a fresh process. Android may cache the model file between loads. Load time starts after runner initialization and ends after model and context creation. It excludes app launch, file transfer and downloads.
- The default CPU screen compares the original path (`base`), releasing complete file pages after copying weights (`weights`), demand-zero CPU KV storage (`kv`), reducing runner allocations and final formatting (`buffers`), batched JNI deltas (`jni`) and those four together (`all`). The second study compares both memory changes (`memory`), specialized Q4_0 packing (`repack`) and the three together (`optimized`). Each comparison uses one binary, changed only by per-process selectors.
- Use an even number of variants, starting with `base`. A complete Williams square uses as many blocks as variants. It balances position and which variant immediately precedes another within each block. The driver waits for Android thermal status zero and battery temperature at most 35.5 °C. A change in thermal status or output parity disqualifies the summary.
- Fixed settings are four threads for prompt and generation, batch 256, microbatch 64, greedy sampling, automatic fitting disabled, 2,048 context unless overridden. CPU requests zero GPU layers. Vulkan requests 99 and must actually offload. Compare only within the same model, context and placement.
- A 32-token warmup precedes a clear, the same system and rain prompts with a 96-token limit, then a live follow-up capped at 24 tokens. First token includes clear, prompt setup and prefill. Decode rate counts events after the first through the last token. Reply time includes the terminal drain and finalization. A lifecycle run separately covers a multi-batch prompt, follow-up, cancellation after four tokens, recovery, clear, unload, reload and another reply.
- The instrumentation compares streamed and final content and reasoning, including resync flags, token counts, context usage and stop reasons. The host checks hashes across all samples and records cache reuse. It stores no reply text. Memory is whole-process proportional set size (PSS), sampled at the turn boundaries and every 100 ms. The Linux RSS high-water mark covers the entire process. Model mapping RSS comes from `smaps` after generation. Neither metric measures total system memory freed or all GPU memory.
- Tables use medians of absolute measurements. The JSON also reports the median within-block percentage change and the number of blocks where each value was lower. A lower decode rate is worse. Small shifts in short tests are descriptive. Preserve failed runs separately and rerun into a fresh file after resolving a failure.
