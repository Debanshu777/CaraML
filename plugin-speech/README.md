# Android offline speech

This Android library wraps sherpa-onnx for multilingual Whisper recognition and English Kitten synthesis. The app supplies verified model paths and closes each session after use. Microphone capture, playback, permission prompts and the shared clip and passage limits live in [composeApp](../app/composeApp/README.md). iOS uses the sherpa C API directly in that module.

Gradle checks the pinned source archive and wrapper AAR, extracts only the wrapper classes and builds JNI for arm64-v8a and x86_64 against the Android ONNX Runtime AAR selected by [plugin-onnx](../plugin-onnx/README.md). Keep both plugins on the same `onnxRuntimeVersion`. Native notices ship under `assets/caraml-speech-notices`.

## Verification

Run `./gradlew :plugin-speech:assembleDebug :app:androidApp:assembleBenchmark` after installing the [Android tools](../docs/getting-started.md#android). The first build needs network access. [Speech regression tests](../docs/development.md#offline-speech-verification) cover cancellation, window sizes and long replies. Use the [Pixel journey](../benchmarks/android/README.md) to exercise real models.

## Recent Changes

- Added direct Whisper and Kitten adapters sharing the text runtime, with checked model files and deterministic session cleanup.
