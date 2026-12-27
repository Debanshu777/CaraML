# Third-party licenses and notices

CaraML's root license covers its first-party code. It does not relicense dependencies, vendored source, fonts, icons, model weights, or third-party contributions for which the maintainer lacks those rights.

This is a navigation guide to notable notices, not a complete binary-distribution license inventory. Preserve applicable notices and review the dependencies actually packaged before distributing a build.

| Component | Notice or source |
| --- | --- |
| llama.cpp | [Pinned submodule license](libraries/llama.cpp/LICENSE) |
| stable-diffusion.cpp | [Pinned submodule license](libraries/stable-diffusion.cpp/LICENSE) |
| Vulkan runtime compiler | [Shaderc](https://github.com/google/shaderc/blob/b64fd42c4a2a9d501c47aca5d3571f7673a5e9cc/LICENSE), [glslang](https://github.com/KhronosGroup/glslang/blob/e1b562a8bed273a02f30b59b66a5d499793cede5/LICENSE.txt), [SPIRV-Tools](https://github.com/KhronosGroup/SPIRV-Tools/blob/ef96ed763b43b59b33b31b362f09a02b729fa1c9/LICENSE) and [SPIRV-Headers](https://github.com/KhronosGroup/SPIRV-Headers/blob/04fd3caa1e8267e4d95c806cad901181728e1006/LICENSE) |
| Diffusion text processing | [Oniguruma](libraries/stable-diffusion.cpp/thirdparty/oniguruma/COPYING) and [utf8proc](libraries/stable-diffusion.cpp/thirdparty/utf8proc/LICENSE.md) |
| ONNX Runtime | [Upstream license](https://github.com/microsoft/onnxruntime/blob/main/LICENSE); runtime versions are documented in [plugin-onnx](plugin-onnx/README.md) |
| sherpa-onnx | [Apache 2.0 license](https://github.com/k2-fsa/sherpa-onnx/blob/v2.0.1/LICENSE). Android packages dependency notices in `assets/caraml-speech-notices`. Preserve upstream notices for iOS distribution as well. |
| LFM2.5 350M QAD Q4_0 (mobile onboarding) | [Pinned LiquidAI GGUF](https://huggingface.co/LiquidAI/LFM2.5-350M-GGUF/blob/657e078c94084481950a2d555a941481f715536b/LFM2.5-350M-QAD-Q4_0.gguf) · [LFM Open License v1.0](https://huggingface.co/LiquidAI/LFM2.5-350M-GGUF/blob/657e078c94084481950a2d555a941481f715536b/LICENSE) |
| Whisper tiny ONNX weights (mobile onboarding) | [Pinned sherpa-onnx export](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-tiny/tree/65176e2deb88badc814a94058666cadccc29b61c) and [upstream Whisper MIT license](https://github.com/openai/whisper/blob/main/LICENSE) |
| Onboarding models and English pronunciation data | [Current models and upstream sources](docs/models.md#android-and-ios-onboarding-models) |
| ShaderX | [Apache 2.0 license](https://github.com/Debanshu777/ShaderX/blob/main/LICENSE) |
| Lucide icons | [Bundled license](app/composeApp/src/commonMain/composeResources/files/licenses/lucide-license.txt) |
| Bricolage Grotesque | [Bundled OFL](app/composeApp/src/commonMain/composeResources/files/fonts/bricolage_grotesque_OFL.txt) |
| [Source Serif 4](https://github.com/adobe-fonts/source-serif/tree/release/TTF) | [Bundled OFL](app/composeApp/src/commonMain/composeResources/files/fonts/source_serif_4_OFL.txt) |
| DM Sans | [Bundled OFL](app/composeApp/src/commonMain/composeResources/files/fonts/dm_sans_OFL.txt) |
| Website framework and motion | [Next.js](https://github.com/vercel/next.js/blob/canary/license.md) and [React](https://github.com/facebook/react/blob/main/LICENSE) build the static page. GSAP core retains its [GreenSock license notice](https://gsap.com/standard-license/) in the motion bundle. |
| Website platform icons | Font Awesome Free 7.1.0, © 2025 Fonticons, Inc. The Android, Apple and GitHub SVG paths are adapted for JSX from the Material for MkDocs bundle under [CC BY 4.0](https://fontawesome.com/license/free). |
| Paper Shaders 0.0.82 (artwork tooling only) | [Apache-2.0 license](https://github.com/paper-design/shaders/blob/main/LICENSE) and [notice](https://github.com/paper-design/shaders/blob/main/NOTICE); pinned in [artwork tooling](tools/docs/artwork/package-lock.json) |
| Other Kotlin/JVM/native dependencies | [Version catalog](gradle/libs.versions.toml), module build files, and each dependency's notices |
| Downloaded model weights | The selected model repository's license and model card; not covered by CaraML's root license |

The documentation uses MkDocs and Material for MkDocs under their own licenses. Paper Shaders renders the original blue-flower cover during artwork creation; published docs include the static result, not its runtime code. The cover lettering uses the bundled fonts under the OFLs linked above. The demo's captured app UI uses CaraML's bundled resources. No third-party music or stock footage is included.
