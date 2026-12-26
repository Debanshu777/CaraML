// Diagnostic only: run the pinned C API without the app's Vulkan CLIP/VAE overrides.
#include "stable-diffusion.h"
#include "ggml.h"
#include "ggml-backend.h"
#define STB_IMAGE_WRITE_STATIC
#define STB_IMAGE_WRITE_IMPLEMENTATION
#include "stb_image_write.h"
#include <chrono>
#include <climits>
#include <cstdio>
#include <cstdlib>
#include <map>
#include <memory>
#include <string>

static std::map<std::string, size_t> placements;
static bool observe(struct ggml_tensor* tensor, bool ask, void*) {
    if (!ask) return true;
    auto buffer = tensor->buffer;
    if (!buffer && tensor->view_src) buffer = tensor->view_src->buffer;
    auto device = buffer ? ggml_backend_buft_get_device(ggml_backend_buffer_get_type(buffer)) : nullptr;
    placements[device ? ggml_backend_dev_name(device) : "unknown"]++;
    return false; // No tensor reads or per-node GPU synchronization.
}

static bool write_png(const char* path, const sd_result_t* result) {
    if (sd_result_get_kind(result) != SD_RESULT_IMAGE || sd_result_get_image_count(result) != 1) return false;
    const auto* image = sd_result_get_image(result, 0);
    if (!image || sd_tensor_type(image) != SD_TENSOR_U8 || sd_tensor_rank(image) != 3) return false;
    const auto channels = sd_tensor_dim(image, 0);
    const auto width = sd_tensor_dim(image, 1);
    const auto height = sd_tensor_dim(image, 2);
    if (channels < 1 || channels > 4 || width < 1 || width > (INT_MAX - 1) / channels ||
        height < 1 || height > INT_MAX / (width * channels + 1) ||
        sd_tensor_byte_size(image) != static_cast<size_t>(width * height * channels)) return false;
    const void* pixels = sd_tensor_data(image);
    return pixels && stbi_write_png(path, static_cast<int>(width), static_cast<int>(height),
                                    static_cast<int>(channels), pixels, 0) != 0;
}

int main(int argc, char** argv) {
    if (argc < 7 || argc > 9) {
        std::fprintf(stderr, "Usage: gpu-probe LIB_DIR MODEL OUTPUT BACKEND STEPS SIZE [VAE_DIRECT] [ALL_FLASH]\n");
        return 2;
    }
    setvbuf(stdout, nullptr, _IOLBF, 0);
    ggml_backend_load_all_from_path(argv[1]);
    sd_set_log_callback([](sd_log_level_t, const char* text, void*) { std::fputs(text, stdout); }, nullptr, false);
    sd_set_backend_eval_callback(observe, nullptr);

    using Options = std::unique_ptr<sd_opt_t, decltype(&sd_opt_free)>;
    Options context(sd_ctx_opt_create(), sd_opt_free);
    sd_ctx_t* raw_ctx = nullptr;
    if (!context ||
        sd_opt_set_string(context.get(), "model_path", argv[2]) != SD_STATUS_OK ||
        sd_opt_set_string(context.get(), "backend", argv[4]) != SD_STATUS_OK ||
        sd_opt_set_string(context.get(), "params_backend", "cpu") != SD_STATUS_OK ||
        sd_opt_set_int(context.get(), "n_threads", 4) != SD_STATUS_OK ||
        sd_opt_set_string(context.get(), "prediction", "eps") != SD_STATUS_OK ||
        sd_opt_set_bool(context.get(), "diffusion_flash_attn", true) != SD_STATUS_OK ||
        sd_opt_set_bool(context.get(), "vae_conv_direct", argc > 7 && std::atoi(argv[7]) == 1) != SD_STATUS_OK ||
        sd_opt_set_bool(context.get(), "flash_attn", argc > 8 && std::atoi(argv[8]) == 1) != SD_STATUS_OK ||
        sd_opt_set_bool(context.get(), "enable_mmap", true) != SD_STATUS_OK ||
        sd_opt_set_bool(context.get(), "auto_fit", false) != SD_STATUS_OK ||
        sd_ctx_create(context.get(), &raw_ctx) != SD_STATUS_OK) {
        std::fprintf(stderr, "Context setup failed: %s\n", sd_get_last_error());
        return 3;
    }
    std::unique_ptr<sd_ctx_t, decltype(&sd_ctx_free)> ctx(raw_ctx, sd_ctx_free);
    // Context creation is lazy. Keep model preparation outside the generation timer.
    if (sd_ctx_preload_models(ctx.get()) != SD_STATUS_OK) {
        std::fprintf(stderr, "Model preload failed: %s\n", sd_get_last_error());
        return 3;
    }
    Options request(sd_img_gen_opt_create(), sd_opt_free);
    const char* prompt = "A red ceramic teapot on a wooden table by a window, soft morning light, detailed photograph";
    const int size = std::atoi(argv[6]);
    if (!request ||
        sd_opt_set_string(request.get(), "prompt", prompt) != SD_STATUS_OK ||
        sd_opt_set_int(request.get(), "width", size) != SD_STATUS_OK ||
        sd_opt_set_int(request.get(), "height", size) != SD_STATUS_OK ||
        sd_opt_set_int(request.get(), "seed", 42) != SD_STATUS_OK ||
        sd_opt_set_int(request.get(), "batch_count", 1) != SD_STATUS_OK ||
        sd_opt_set_int(request.get(), "sample.steps", std::atoi(argv[5])) != SD_STATUS_OK ||
        sd_opt_set_float(request.get(), "sample.guidance.txt_cfg", 1.0) != SD_STATUS_OK ||
        sd_opt_set_string(request.get(), "sample.method", "euler") != SD_STATUS_OK ||
        sd_opt_set_string(request.get(), "sample.scheduler", "simple") != SD_STATUS_OK) {
        std::fprintf(stderr, "Generation setup failed: %s\n", sd_get_last_error());
        return 4;
    }
    sd_result_t* raw_result = nullptr;
    auto start = std::chrono::steady_clock::now();
    const auto status = sd_generate_image(ctx.get(), request.get(), &raw_result);
    double seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - start).count();
    std::unique_ptr<sd_result_t, decltype(&sd_result_free)> result(raw_result, sd_result_free);
    const bool ok = status == SD_STATUS_OK && result && write_png(argv[3], result.get());
    if (status != SD_STATUS_OK) {
        std::fprintf(stderr, "Generation failed: %s\n", sd_get_last_error());
    } else if (!ok) {
        std::fprintf(stderr, "Missing image, invalid tensor or PNG write failure\n");
    }
    for (const auto& placement : placements) {
        std::printf("EVALUATED_GRAPH_NODES device=%s count=%zu\n", placement.first.c_str(), placement.second);
    }
    std::printf("PROBE_RESULT success=%d seconds=%.3f\n", ok, seconds);
    return ok ? 0 : 4;
}
