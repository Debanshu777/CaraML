# Native build tasks

Gradle builds sherpa-onnx JNI against the selected Android ONNX AAR and an iOS static archive against the runtime prepared by `:plugin-onnx`. The Apple bridge also handles microphone and playback. The separate bzip2 task supports onboarding voice archive extraction.

The first build fetches pinned inputs. For IDE builds without shell tools on PATH, set `-PCMAKE_PATH` and `-PNINJA_PATH` to absolute executable paths. Run `./gradlew :buildSrc:test` for discovery checks and follow the [platform setup](../docs/getting-started.md#android-and-ios-onboarding-setup).

## Recent Changes

- The speech task now passes its archive before `-verify_arch arm64` so Xcode 16 checks the correct file. The command test covers paths with spaces.
