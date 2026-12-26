# CaraML llama plugin

`plugin-llama` implements the text-generation capability using its own Kotlin/JNI/cinterop bridge. A host registers `LlamaPlugin(nativeLibraryDirectory)` with `InferenceClient`, supplies a local-file `ArtifactAccess`, and creates typed `LlamaRequest` values with `LlamaSessionOptions`. The runner is created lazily, so registering a plugin does not load a native library.

The adapter lives in `com.debanshu777.caraml.sdk.plugin.llama`; its native bridge
and tests live in the `.bridge` subpackage. Kotlin declarations, JNI symbols,
iOS cinterop and consumer keep rules use the same package hierarchy. See [native bridge details](docs/native-bridge.md).

Android and JVM compile one JNI bridge from `src/javaMain/kotlin`; their small
platform loader functions retain Android library lookup and desktop resource-path
resolution. The build scripts include this directory explicitly in both targets.

## Recent Changes

- Gradle tracks the merged iOS archive as a link input for both frameworks and test executables. Updating a native pin now invalidates the simulator test binary.
- The runner now uses [llama.cpp b13719](https://github.com/ggml-org/llama.cpp/releases/tag/b13719). Templated chat preserves literal control-marker text in messages and uses sampled token IDs to parse replies. The new batch and memory-probe APIs are internal to C++. Kotlin, JNI and iOS signatures are unchanged. See [native bridge details](docs/native-bridge.md#structured-streaming).

## Native behavior and verification

- The [mapped-weight tests](src/nativeTest/cpp/llama_weight_pages_test.h) check address, file and whole-page boundaries for the Android LFM2 Vulkan loader. The Kotlin and native APIs are unchanged.

- The C++ runner reuses one context-bound batch, decodes directly from the uncached prompt suffix and skips a redundant template render during finalization. See [Pixel measurements and parity checks](../benchmarks/android/cpp-study/README.md).

- Consolidated Android/JVM runner implementation while preserving JNI descriptors, validation, cancellation and teardown behavior. Platform library loading and existing diagnostics remain separate; Kotlin now supplies the plugin's standard library dependency.
- JVM JNI loading uses the shared desktop resolver, supporting packaged resources and explicit SDK directory overrides without a build-checkout path. Desktop installed-image smoke initializes the selected runtime from relocated resources; native hardening/history/stream/memory tests are included in `verifyProject`.

- Added opt-in Android native trace boundaries for backend/model/context initialization, prompt tokenization and prefill, and first-token wait/sampling/decode. Labels contain no prompt or model text; no extra warmup or synchronization is introduced. See [capture and symbolization guidance](../benchmarks/android/native-profiling.md).
- The [October 2026 Pixel 9 study](../benchmarks/android/README.md#native-follow-up--october-24-2026) describes CPU weight repacking and Vulkan profiling on the earlier engine. See each benchmark record for the model, engine and backend tested.

- Shutdown now releases a resident model/context before the backend; physical iPhone tests caught and verified the resulting Metal exit fix across five checkpoints.

- Recognize ggml's current `MTL` registry as Metal so Apple GPU capabilities and placement retain the correct backend identity.

- Added CPU/Metal generation and cancellation/reload checks in the iOS simulator and an opt-in physical iPhone harness; test binaries link the actual native archive, and cinterop rebuilds when that archive changes. See the [combined ONNX/GGUF report](../benchmarks/onnx/README.md).

- Native load diagnostics report actual weight-buffer backend, device type, byte count and host accessibility, making GPU allocation distinguishable from requested offload settings.

- Ignore upstream continuation/progress log fragments in the bounded native warning/error sink; regression coverage verifies they neither become false errors nor consume the diagnostic budget.

- Settle pending caller cancellation as `CANCELLED` during finalization when collection stops before the next native token call, preserving terminal reasons and partial replies.

- Standardized adapter and bridge packages under `com.debanshu777.caraml.sdk.plugin.llama`; updated JNI symbols, field descriptors, cinterop and shrinker rules together.

- Documented adapter ownership and context/recovery limits in KDoc; [verification status](../README.md#verification-status) records the scope of platform and JNI checks.

- Absorbed the former `runner` Gradle module; app consumers and native parity tasks now depend on `plugin-llama`.
- Preserve JNI enum descriptors through R8 and propagate unresolved partial-load ownership to core, retaining artifact leases and resource reservations.

- Added typed GGUF preflight/load/session mapping with content and reasoning deltas, parser resynchronization events, operation-scoped cancellation, and a shared native-runtime lease.
- Added fake-bridge lifecycle tests without requiring native binaries.

## Current limits

- Requires a local GGUF file and the host-packaged llama native artifact. Discovery and storage are separate optional modules.
- The shared gate coordinates modules using this SDK runtime. Legacy direct calls to `LlamaRunner`, duplicate classloaders, and unrelated native copies remain outside its ownership.
- Native model history remains owned by llama.cpp. Context repair, summarization, resumable turns, and comprehensive measured device/native parity are not implemented or claimed by this adapter.
