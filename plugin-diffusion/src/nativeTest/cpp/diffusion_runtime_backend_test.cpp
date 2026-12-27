#include "diffusion_runner_preflight_internal.h"

#include "api/options.h"
#include "diffusion_preview.h"

#include <cstdlib>
#include <cstring>
#include <memory>
#include <stdexcept>
#include <string>
#include <unordered_map>
#include <utility>
#include <vector>

namespace {

void expect(bool condition, const char *message) {
    if (!condition) throw std::runtime_error(message);
}

void check_generation_options() {
    DiffusionModelConfig model;
    model.model_path = "/models/model.gguf";
    model.sampling_scheduler = 5;
    model.vae_tiling = true;
    model.flow_shift = 3.0f;
    model.flow_shift_is_set = true;
    ImageGenConfig request;
    request.sample_method = 1;
    request.steps = 4;
    request.cfg_scale = 1.5f;
    request.seed = 5'000'000'001;
    const char *paths[] = {"/models/adapter.safetensors"};
    float strengths[] = {0.75f};
    request.lora_paths = paths;
    request.lora_strengths = strengths;
    request.lora_count = 1;

    for (bool video : {false, true}) {
        std::unique_ptr<sd_opt_t, decltype(&sd_opt_free)> options(
            video ? sd_vid_gen_opt_create() : sd_img_gen_opt_create(), sd_opt_free);
        expect(diffusion_runner_core_set_generation_options_for_test(options.get(), model, request),
               "generation options rejected");
        sd::OptConfig resolved;
        expect(sd::api::resolve(options.get(), video ? sd::api::Video : sd::api::Image, resolved) == SD_STATUS_OK,
               "generation options failed to resolve");
        const auto &sample = video ? resolved.video.sample_params : resolved.image.sample_params;
        expect(sample.sample_method == EULER_A_SAMPLE_METHOD && sample.scheduler == SGM_UNIFORM_SCHEDULER &&
               sample.flow_shift == 3.0f && sample.sample_steps == 4 && sample.guidance.txt_cfg == 1.5f,
               "sampler or inherited flow shift changed");
        const auto check = [&](const auto &output) {
            expect(output.seed == request.seed && output.vae_tiling_params.enabled,
                   "seed or VAE tiling changed");
            expect(output.lora_count == 1 && output.loras[0].multiplier == strengths[0] &&
                   std::strcmp(output.loras[0].path, paths[0]) == 0,
                   "LoRA options were not preserved");
        };
        if (video) check(resolved.video);
        else check(resolved.image);
        request.sample_method = -1;
        expect(!diffusion_runner_core_set_generation_options_for_test(options.get(), model, request),
               "negative sampler index must fail before the upstream name lookup");
        request.sample_method = 1;
    }
}

void check_borrowed_image() {
    const int64_t shape[] = {3, 2, 1};
    const uint8_t pixels[] = {255, 0, 0, 0, 0, 255};
    auto *image = sd_tensor_create(SD_TENSOR_U8, 3, shape, pixels, sizeof(pixels));
    expect(image != nullptr, "image tensor creation failed");
    caraml::diffusion::PreviewSlot slot;
    const sd_tensor_t *frames[] = {image};
    sd_sampling_progress_t sample{1, 0.1f, {1, frames}, {}};
    sd_generation_progress_t event{"loading", "", "", 1, 4, &sample};
    slot.observe(&event);
    expect(!slot.take(), "non-sampling event must not publish a preview");
    event.stage = "sampling";
    slot.observe(&event);
    slot.clear();
    expect(!slot.take(), "request cleanup must drop any unread frame");
    slot.observe(&event);
    slot.observe(&event);
    sd_tensor_free(image);
    auto frame = slot.take();
    expect(frame && !slot.take(), "one retained preview must survive callback return and be consumed once");
    const auto png = diffusion_runner_core_encode_png_for_test(frame.get());
    frame.reset();
    std::unique_ptr<uint8_t, decltype(&std::free)> owner(png.data, std::free);
    const uint8_t signature[] = {137, 80, 78, 71, 13, 10, 26, 10};
    expect(owner && png.size >= 24 && std::memcmp(png.data, signature, sizeof(signature)) == 0 &&
           png.data[19] == 2 && png.data[23] == 1, "PNG must outlive the U8 [C,W,H] source tensor");

    const int64_t bad_shape[] = {6, 1, 1};
    auto *bad = sd_tensor_create(SD_TENSOR_U8, 3, bad_shape, pixels, sizeof(pixels));
    expect(bad && !diffusion_runner_core_encode_png_for_test(bad).data, "unsupported channel count accepted");
    sd_tensor_free(bad);
}

} // namespace

int main() {
    using namespace caraml::diffusion;

    check_generation_options();
    check_borrowed_image();

    static_assert(DIFFUSION_RUNTIME_BACKEND_CPU == 0);
    static_assert(DIFFUSION_RUNTIME_BACKEND_METAL == 1);
    static_assert(DIFFUSION_RUNTIME_BACKEND_VULKAN == 2);
    static_assert(DIFFUSION_RUNTIME_BACKEND_CUDA == 3);

    const std::vector<std::pair<int, std::string>> expected_assignments = {
        {DIFFUSION_RUNTIME_BACKEND_CPU, "cpu"},
        {DIFFUSION_RUNTIME_BACKEND_METAL, "metal"},
        {DIFFUSION_RUNTIME_BACKEND_VULKAN, "vulkan,te=cpu"},
        {DIFFUSION_RUNTIME_BACKEND_CUDA, "cuda"},
    };
    for (const auto &[backend, expected] : expected_assignments) {
        DiffusionModelConfig config;
        config.model_path = "/models/model.gguf";
        config.runtime_backend = backend;
        DiffusionContextParamsForTest captured;
        expect(diffusion_runner_core_capture_context_params_for_test(config, captured),
               "production context-backend resolution failed");
        expect(captured.backend == expected,
               "resolved context backend did not match the requested runtime");
    }

    std::string spec;
    expect(explicit_runtime_backend_spec(DIFFUSION_RUNTIME_BACKEND_CPU, spec) && spec == "cpu",
           "CPU plan must produce an explicit CPU runtime assignment");
    expect(explicit_runtime_backend_spec(DIFFUSION_RUNTIME_BACKEND_METAL, spec) && spec == "metal",
           "Metal plan must produce an explicit Metal runtime assignment");
    expect(explicit_runtime_backend_spec(DIFFUSION_RUNTIME_BACKEND_VULKAN, spec) && spec == "vulkan",
           "Vulkan plan must produce an explicit Vulkan runtime assignment");
    expect(explicit_runtime_backend_spec(DIFFUSION_RUNTIME_BACKEND_CUDA, spec) && spec == "cuda",
           "CUDA plan must produce an explicit CUDA runtime assignment");
    expect(!explicit_runtime_backend_spec(-1, spec),
           "unknown runtime backends must fail closed");

    const std::unordered_map<std::string, int> available_backends = {
        {"cpu", DIFFUSION_BACKEND_CPU},
        {"cuda0", DIFFUSION_BACKEND_CUDA},
        {"metal0", DIFFUSION_BACKEND_METAL},
        {"vulkan0", DIFFUSION_BACKEND_VULKAN},
    };
    const auto kind_for_assignment = [&](const std::string &assignment) {
        const auto found = available_backends.find(assignment);
        return found == available_backends.end() ? DIFFUSION_BACKEND_OTHER : found->second;
    };
    DiffusionModelConfig auto_fit_config;
    auto_fit_config.auto_fit = true;
    const std::string derived_non_vulkan = "diffusion=cuda0,te=metal0,vae=cuda0";
    expect(!component_requires_vulkan_cpu_safety(
               auto_fit_config,
               derived_non_vulkan,
               "te",
               kind_for_assignment),
           "ambient Vulkan must not CPU-pin an auto-fit Metal text encoder");
    expect(!component_requires_vulkan_cpu_safety(
               auto_fit_config,
               derived_non_vulkan,
               "vae",
               kind_for_assignment),
           "ambient Vulkan must not CPU-pin an auto-fit CUDA VAE");
    expect(component_requires_vulkan_cpu_safety(
               auto_fit_config,
               "diffusion=cuda0,te=vulkan0,vae=metal0",
               "te",
               kind_for_assignment),
           "an auto-fit component actually assigned to Vulkan must retain CPU safety");

    DiffusionModelConfig explicit_vulkan_config;
    explicit_vulkan_config.runtime_backend = DIFFUSION_RUNTIME_BACKEND_VULKAN;
    expect(component_requires_vulkan_cpu_safety(
               explicit_vulkan_config,
               "vulkan",
               "te",
               kind_for_assignment),
           "an explicit Vulkan plan must keep unsafe components on CPU");

    expect(!component_requires_vulkan_cpu_safety(
               explicit_vulkan_config, "vulkan", "vae", kind_for_assignment),
           "image VAE must honor the requested GPU placement");
    explicit_vulkan_config.model_path = "/models/model.gguf";
    explicit_vulkan_config.keep_vae_on_cpu = true;
    DiffusionContextParamsForTest pinned;
    expect(diffusion_runner_core_capture_context_params_for_test(explicit_vulkan_config, pinned) &&
               pinned.backend == "vulkan,te=cpu,vae=cpu",
           "an explicit CPU VAE request must still be honored");

    const std::vector<PreflightTensorEvidence> bundled = {
        {"model.diffusion_model.input.weight", 1'000},
        {"text_encoders.clip_l.transformer.weight", 2'000},
        {"first_stage_model.decoder.weight", 3'000},
        {"model_ema.decay", 400},
    };
    expect(explicit_runtime_backend_spec(DIFFUSION_RUNTIME_BACKEND_CPU, spec),
           "CPU runtime assignment could not be built");
    const auto components = classify_bundled_components(
        bundled,
        DIFFUSION_COMPONENT_MODEL_BUNDLE,
        0,
        spec,
        "cpu",
        [](const std::string &) { return int64_t{0}; });
    expect(components.size() == 4, "CPU bundle classification lost component evidence");
    for (const auto &component : components) {
        expect(component.runtime_placement == DIFFUSION_RUNTIME_CPU,
               "CPU plan retained a default or GPU-first runtime component");
        expect(component.runtime_backend_mask == 0,
               "CPU runtime component unexpectedly references a GPU backend");
    }
    return 0;
}
