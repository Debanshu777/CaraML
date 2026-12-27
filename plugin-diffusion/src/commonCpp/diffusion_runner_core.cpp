#include "diffusion_runner_core.h"
#include "stable-diffusion.h"
#include "core/ggml_extend_backend.h"
#include "model.h"
#include "model_loader.h"
#include "core/option_types.h"
#include "weights/memory_budget.h"
#ifdef CARAML_DIFFUSION_NATIVE_TESTING
#include "api/options.h"
#endif
#include "diffusion_runner_preflight_internal.h"
#include "diffusion_sampling_progress.h"
#include "diffusion_preview.h"
#include "scoped_context_publication.h"
#include "ggml.h"
#include "ggml-backend.h"
#ifdef SD_USE_VULKAN
#include "ggml-vulkan.h"
#endif
#include <memory>
#include <algorithm>
#include <array>
#include <cmath>
#include <limits>
#include <map>
#include <sstream>
#include <stdexcept>
#include <string>
#include <unordered_map>
#include <mutex>
#include <atomic>
#include <cstdlib>
#include <cstring>
#include <cstdio>
#include <cstdarg>

static_assert(DISCRETE_SCHEDULER == 0 && SGM_UNIFORM_SCHEDULER == 5 && SIMPLE_SCHEDULER == 6,
              "Update the Kotlin scheduler contract when upstream enum values change");

// Define STB_IMAGE_WRITE_IMPLEMENTATION for PNG encoding
#define STB_IMAGE_WRITE_STATIC
#define STB_IMAGE_WRITE_IMPLEMENTATION

#include <stb_image_write.h>

struct SdHandle {
    sd_ctx_t *ctx = nullptr;
    std::atomic<bool> previews_enabled{false};
    caraml::diffusion::PreviewSlot preview;
    std::mutex operation_mutex;
    std::mutex cancellation_mutex;
    bool closing = false;
    std::atomic<bool> cancel_requested{false};
    bool free_params_immediately = false;
    float flow_shift = 0.0f;
    bool flow_shift_is_set = false;
    bool vae_tiling = false;
    int sampling_scheduler = -1;
    std::string model_version;
};

// Global state
static std::unordered_map<int64_t, std::shared_ptr<SdHandle>> g_handles;
static std::mutex g_handles_mutex;
// All stable-diffusion.cpp operations that can touch global callbacks, backend
// registries, model loaders, or contexts share one process-wide gate. Cancellation
// intentionally bypasses this gate and signals the upstream atomic cancel mode.
static std::mutex g_operation_mutex;
static int64_t g_next_handle = 1;
static DiffusionLogFn g_log_fn = nullptr;
static bool g_backend_initialized = false;
static std::string g_backend_path;

// Step-progress tracking (updated by the C callback on the generation thread;
// read from the Kotlin polling coroutine on a different thread — atomics are sufficient).
static caraml::diffusion::SamplingProgress g_sampling_progress;

static std::shared_ptr<SdHandle> lookup_handle(int64_t handle_id) {
    std::lock_guard<std::mutex> lock(g_handles_mutex);
    auto it = g_handles.find(handle_id);
    return it == g_handles.end() ? nullptr : it->second;
}

static bool signal_cancellation(const std::shared_ptr<SdHandle> &handle) {
    if (!handle) return false;
    std::lock_guard<std::mutex> lock(handle->cancellation_mutex);
    if (!handle->ctx || handle->closing) return false;
    handle->cancel_requested.store(true);
    sd_cancel_generation(handle->ctx, SD_CANCEL_ALL);
    return true;
}

using SdOptions = std::unique_ptr<sd_opt_t, decltype(&sd_opt_free)>;
using SdResult = std::unique_ptr<sd_result_t, decltype(&sd_result_free)>;

static void step_progress_callback(const sd_generation_progress_t *event, void *userdata) {
    // sd_cancel_generation ignores requests while the context is idle. Replay
    // cancellation that arrived between option setup and the first run event.
    auto *handle = static_cast<SdHandle *>(userdata);
    if (handle->cancel_requested.load()) {
        sd_cancel_generation(handle->ctx, SD_CANCEL_ALL);
        return;
    }
    g_sampling_progress.observe_event(event);
    if (handle->previews_enabled.load()) handle->preview.observe(event);
}

static sd_ctx_t *begin_generation(SdHandle &handle) {
    std::lock_guard<std::mutex> lock(handle.cancellation_mutex);
    if (handle.closing || !handle.ctx) return nullptr;
    handle.cancel_requested.store(false);
    return handle.ctx;
}

void diffusion_runner_get_step_progress(int* step, int* total) {
    const auto progress = g_sampling_progress.read();
    *step = progress.first;
    *total = progress.second;
}

static void dr_logf(DiffusionLogLevel level, const char *fmt, ...);

class ScopedSamplingProgress {
public:
    explicit ScopedSamplingProgress(int steps, bool exact_step_budget = true) {
        g_sampling_progress.begin(steps, exact_step_budget);
        sd_set_backend_eval_callback(observe_backend, this);
    }
    ~ScopedSamplingProgress() {
        sd_set_backend_eval_callback(nullptr, nullptr);
        g_sampling_progress.end();
        // Counts describe scheduled graph nodes, not GPU utilization or kernel time.
        // Emit only backend categories; never log tensor contents, names or prompts.
        dr_logf(DIFFUSION_LOG_INFO,
                "generation_graph_nodes cpu=%llu vulkan=%llu metal=%llu cuda=%llu other=%llu",
                count(0), count(1), count(2), count(3), count(4));
    }
private:
    std::array<std::atomic<uint64_t>, 5> nodes_{};

    unsigned long long count(size_t index) const {
        return static_cast<unsigned long long>(nodes_[index].load(std::memory_order_relaxed));
    }

    static bool observe_backend(ggml_tensor *tensor, bool ask, void *data) {
        if (!ask) return true;
        auto buffer = tensor->buffer;
        if (!buffer && tensor->view_src) buffer = tensor->view_src->buffer;
        auto device = buffer ? ggml_backend_buft_get_device(ggml_backend_buffer_get_type(buffer)) : nullptr;
        size_t index = 4;
        if (device) {
            const char *name = ggml_backend_dev_name(device);
            if (ggml_backend_dev_type(device) == GGML_BACKEND_DEVICE_TYPE_CPU) index = 0;
            else if (name && std::strncmp(name, "Vulkan", 6) == 0) index = 1;
            else if (name && std::strncmp(name, "Metal", 5) == 0) index = 2;
            else if (name && std::strncmp(name, "CUDA", 4) == 0) index = 3;
        }
        static_cast<ScopedSamplingProgress *>(data)->nodes_[index].fetch_add(1, std::memory_order_relaxed);
        return false; // Do not request tensor copies or synchronize individual GPU nodes.
    }
};

// A result owns immutable U8 [C,W,H] images, including individual video frames.
// Encode directly from the borrowed view. The default STB allocator returns a
// malloc-owned PNG, which matches the existing JNI and iOS release contract.
static PngResult encode_png(const sd_tensor_t *image) {
    if (!image || sd_tensor_type(image) != SD_TENSOR_U8 || sd_tensor_rank(image) != 3) return {};
    const int64_t channels = sd_tensor_dim(image, 0);
    const int64_t width = sd_tensor_dim(image, 1);
    const int64_t height = sd_tensor_dim(image, 2);
    if (channels <= 0 || channels > 4 || width <= 0 || width > 4096 || height <= 0 || height > 4096 ||
        sd_tensor_byte_size(image) != static_cast<size_t>(width * height * channels)) return {};
    const auto *pixels = static_cast<const uint8_t *>(sd_tensor_data(image));
    if (!pixels) return {};
    PngResult result;
    result.data = stbi_write_png_to_mem(pixels, static_cast<int>(width * channels),
        static_cast<int>(width), static_cast<int>(height), static_cast<int>(channels), &result.size, nullptr);
    return result;
}

void diffusion_runner_enable_previews(int64_t id) {
    if (auto handle = lookup_handle(id)) handle->previews_enabled.store(true);
}

PngResult diffusion_runner_take_preview(int64_t id) {
    auto handle = lookup_handle(id);
    if (!handle || handle->cancel_requested.load()) return {};
    auto frame = handle->preview.take();
    return frame ? encode_png(frame.get()) : PngResult{};
}

// Limit projection to opted-in image requests. Video and non-UI callers keep
// the original progress callback. Unsupported models simply emit no frames.
class ScopedImagePreview {
public:
    explicit ScopedImagePreview(SdHandle &handle) : handle_(handle) {
        if (!handle.previews_enabled.load()) return;
        const sd_progress_options_t options{false, {"proj", 1, true, false}};
        installed_ = sd_ctx_set_progress_callback(handle.ctx, step_progress_callback,
                                                   &handle, &options) == SD_STATUS_OK;
    }
    ~ScopedImagePreview() {
        if (installed_) sd_ctx_set_progress_callback(handle_.ctx, step_progress_callback, &handle_, nullptr);
        handle_.preview.clear();
    }
private:
    SdHandle &handle_;
    bool installed_ = false;
};

// Stable diffusion log callback
static void sd_log_callback(sd_log_level_t level, const char * /*text*/, void * /*data*/) {
    if (!g_log_fn || level < SD_LOG_WARN) return;

    DiffusionLogLevel log_level;
    switch (level) {
        case SD_LOG_DEBUG:
            log_level = DIFFUSION_LOG_DEBUG;
            break;
        case SD_LOG_INFO:
            log_level = DIFFUSION_LOG_INFO;
            break;
        case SD_LOG_WARN:
            log_level = DIFFUSION_LOG_WARN;
            break;
        case SD_LOG_ERROR:
            log_level = DIFFUSION_LOG_ERROR;
            break;
        default:
            log_level = DIFFUSION_LOG_INFO;
            break;
    }

    g_log_fn(log_level, "native engine diagnostic suppressed");
}

// ggml-level log callback. Vulkan backend errors (GGML_ABORT messages, "fatal error",
// pipeline lookup failures) come through here, NOT through sd.cpp's logger. Without this
// hook those messages disappear into stderr and we only see SIGABRT in logcat.
static void dr_ggml_log_callback(ggml_log_level level, const char * /*text*/, void * /*user_data*/) {
    if (!g_log_fn || level < GGML_LOG_LEVEL_WARN) return;
    DiffusionLogLevel log_level;
    switch (level) {
        case GGML_LOG_LEVEL_DEBUG: log_level = DIFFUSION_LOG_DEBUG; break;
        case GGML_LOG_LEVEL_INFO:  log_level = DIFFUSION_LOG_INFO;  break;
        case GGML_LOG_LEVEL_WARN:  log_level = DIFFUSION_LOG_WARN;  break;
        case GGML_LOG_LEVEL_ERROR: log_level = DIFFUSION_LOG_ERROR; break;
        case GGML_LOG_LEVEL_CONT:  log_level = DIFFUSION_LOG_DEBUG; break;
        default:                   log_level = DIFFUSION_LOG_INFO;  break;
    }
    g_log_fn(log_level, "native backend diagnostic suppressed");
}

static void discard_sd_log(sd_log_level_t, const char *, void *) {}
static void discard_ggml_log(ggml_log_level, const char *, void *) {}

class ScopedNativeLogSuppression {
public:
    ScopedNativeLogSuppression() {
        sd_set_log_callback(discard_sd_log, nullptr, false);
        ggml_log_set(discard_ggml_log, nullptr);
    }

    ~ScopedNativeLogSuppression() {
        sd_set_log_callback(sd_log_callback, nullptr, false);
        ggml_log_set(dr_ggml_log_callback, nullptr);
    }

    ScopedNativeLogSuppression(const ScopedNativeLogSuppression &) = delete;
    ScopedNativeLogSuppression &operator=(const ScopedNativeLogSuppression &) = delete;
};

// Small helper for one-shot formatted log lines from this file.
static void dr_logf(DiffusionLogLevel level, const char *fmt, ...) {
    if (!g_log_fn) return;
    char buf[2048];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    g_log_fn(level, buf);
}

void diffusion_runner_core_set_logger(DiffusionLogFn fn) {
    std::lock_guard<std::mutex> operation_lock(g_operation_mutex);
    g_log_fn = fn;
    sd_set_log_callback(sd_log_callback, nullptr, false);
    ggml_log_set(dr_ggml_log_callback, nullptr);
}

void diffusion_runner_core_init(const char *backend_path) {
    std::lock_guard<std::mutex> operation_lock(g_operation_mutex);
    if (!backend_path || strnlen(backend_path, 4097) > 4096) {
        dr_logf(DIFFUSION_LOG_ERROR, "init: invalid backend directory");
        return;
    }
    const std::string requested_path(backend_path);
    if (g_backend_initialized) {
        if (requested_path != g_backend_path) {
            dr_logf(DIFFUSION_LOG_WARN, "init: backend directory change rejected");
        }
        return;
    }
    if (!requested_path.empty()) {
        ggml_backend_load_all_from_path(requested_path.c_str());
    }
    sd_set_log_callback(sd_log_callback, nullptr, false);
    ggml_log_set(dr_ggml_log_callback, nullptr);
    g_backend_path = requested_path;
    g_backend_initialized = true;
    dr_logf(DIFFUSION_LOG_INFO, "init: backend registry initialized");
}

static bool bounded_string(const char *value, size_t max_bytes, bool allow_empty) {
    if (!value) return false;
    const size_t length = strnlen(value, max_bytes + 1);
    return length <= max_bytes && (allow_empty || length > 0);
}

static bool safe_feature_label(const char *value, size_t max_bytes) {
    if (!bounded_string(value, max_bytes, false)) return false;
    for (size_t index = 0; value[index] != '\0'; ++index) {
        const unsigned char byte = static_cast<unsigned char>(value[index]);
        if (byte < 0x20 || byte > 0x7e) return false;
    }
    return true;
}

static bool valid_sd_weight_type(int value) {
    switch (value) {
        case -1:
        case SD_TYPE_F32:
        case SD_TYPE_F16:
        case SD_TYPE_Q4_0:
        case SD_TYPE_Q4_1:
        case SD_TYPE_Q5_0:
        case SD_TYPE_Q5_1:
        case SD_TYPE_Q8_0:
        case SD_TYPE_Q8_1:
        case SD_TYPE_Q2_K:
        case SD_TYPE_Q3_K:
        case SD_TYPE_Q4_K:
        case SD_TYPE_Q5_K:
        case SD_TYPE_Q6_K:
        case SD_TYPE_Q8_K:
        case SD_TYPE_IQ2_XXS:
        case SD_TYPE_IQ2_XS:
        case SD_TYPE_IQ3_XXS:
        case SD_TYPE_IQ1_S:
        case SD_TYPE_IQ4_NL:
        case SD_TYPE_IQ3_S:
        case SD_TYPE_IQ2_S:
        case SD_TYPE_IQ4_XS:
        case SD_TYPE_I8:
        case SD_TYPE_I16:
        case SD_TYPE_I32:
        case SD_TYPE_I64:
        case SD_TYPE_F64:
        case SD_TYPE_IQ1_M:
        case SD_TYPE_BF16:
        case SD_TYPE_TQ1_0:
        case SD_TYPE_TQ2_0:
        case SD_TYPE_MXFP4:
        case SD_TYPE_NVFP4:
        case SD_TYPE_Q1_0:
            return true;
        default:
            return false;
    }
}

static bool valid_model_config_native(const DiffusionModelConfig &config) {
    const std::array<const char *, 7> paths = {
        config.model_path, config.vae_path, config.llm_path, config.clip_l_path,
        config.clip_g_path, config.t5xxl_path, config.taesd_path,
    };
    if (!bounded_string(paths[0], 4096, false)) return false;
    for (size_t index = 1; index < paths.size(); ++index) {
        if (!bounded_string(paths[index], 4096, true)) return false;
    }
    return bounded_string(config.max_vram, 256, true) &&
        config.runtime_backend >= DIFFUSION_RUNTIME_BACKEND_CPU &&
        config.runtime_backend <= DIFFUSION_RUNTIME_BACKEND_CUDA &&
        (config.n_threads == -1 || (config.n_threads >= 1 && config.n_threads <= 1024)) &&
        valid_sd_weight_type(config.wtype) &&
        config.prediction >= -1 && config.prediction < PREDICTION_COUNT &&
        (config.sampling_scheduler == -1 || config.sampling_scheduler == DISCRETE_SCHEDULER ||
            config.sampling_scheduler == SGM_UNIFORM_SCHEDULER || config.sampling_scheduler == SIMPLE_SCHEDULER) &&
        (!config.prefetch || config.segmented_compute) &&
        (!config.flow_shift_is_set || (std::isfinite(config.flow_shift) &&
            config.flow_shift >= 0.0f && config.flow_shift <= 1000.0f));
}

static std::string lower_ascii(const char *value) {
    std::string result = value ? value : "";
    std::transform(result.begin(), result.end(), result.begin(), [](unsigned char byte) {
        return byte >= 'A' && byte <= 'Z'
            ? static_cast<char>(byte - 'A' + 'a')
            : static_cast<char>(byte);
    });
    return result;
}

static int diffusion_backend_kind(ggml_backend_dev_t device) {
    const ggml_backend_reg_t registry = device ? ggml_backend_dev_backend_reg(device) : nullptr;
    const std::string name = lower_ascii(registry ? ggml_backend_reg_name(registry) : nullptr);
    if (name == "cpu") return DIFFUSION_BACKEND_CPU;
    if (name == "cuda" || name == "rocm" || name == "hip") return DIFFUSION_BACKEND_CUDA;
    if (name == "metal") return DIFFUSION_BACKEND_METAL;
    if (name == "vulkan") return DIFFUSION_BACKEND_VULKAN;
    if (name == "opencl") return DIFFUSION_BACKEND_OPENCL;
    if (name == "sycl") return DIFFUSION_BACKEND_SYCL;
    return DIFFUSION_BACKEND_OTHER;
}

static int diffusion_backend_device_type(ggml_backend_dev_t device) {
    if (!device) return DIFFUSION_BACKEND_DEVICE_META;
    switch (ggml_backend_dev_type(device)) {
        case GGML_BACKEND_DEVICE_TYPE_CPU: return DIFFUSION_BACKEND_DEVICE_CPU;
        case GGML_BACKEND_DEVICE_TYPE_GPU: return DIFFUSION_BACKEND_DEVICE_DISCRETE_GPU;
        case GGML_BACKEND_DEVICE_TYPE_IGPU: return DIFFUSION_BACKEND_DEVICE_INTEGRATED_GPU;
        case GGML_BACKEND_DEVICE_TYPE_ACCEL: return DIFFUSION_BACKEND_DEVICE_ACCELERATOR;
        case GGML_BACKEND_DEVICE_TYPE_META: return DIFFUSION_BACKEND_DEVICE_META;
    }
    return DIFFUSION_BACKEND_DEVICE_META;
}

static bool encode_device_identity(
        ggml_backend_dev_t device,
        int &length,
        int64_t (&words)[8]) {
    const char *raw = device ? ggml_backend_dev_name(device) : nullptr;
    if (!raw) return false;
    const size_t raw_length = ::strnlen(raw, 65);
    if (raw_length == 0 || raw_length > 64) return false;
    size_t first = 0;
    size_t last = raw_length;
    while (first < last && std::isspace(static_cast<unsigned char>(raw[first]))) ++first;
    while (last > first && std::isspace(static_cast<unsigned char>(raw[last - 1]))) --last;
    const size_t canonical_length = last - first;
    if (canonical_length == 0 || canonical_length > 64) return false;
    std::fill(std::begin(words), std::end(words), int64_t{0});
    for (size_t index = 0; index < canonical_length; ++index) {
        const unsigned char byte = static_cast<unsigned char>(raw[first + index]);
        if (byte < 0x20 || byte > 0x7e) return false;
        const unsigned char canonical = byte >= 'A' && byte <= 'Z'
            ? static_cast<unsigned char>(byte - 'A' + 'a') : byte;
        const uint64_t shifted = static_cast<uint64_t>(canonical) << ((index % 8) * 8);
        words[index / 8] = static_cast<int64_t>(
            static_cast<uint64_t>(words[index / 8]) | shifted);
    }
    length = static_cast<int>(canonical_length);
    return true;
}

static bool checked_size_to_i64(size_t value, int64_t &destination) {
    if (value > static_cast<size_t>(std::numeric_limits<int64_t>::max())) return false;
    destination = static_cast<int64_t>(value);
    return true;
}

static int architecture_code(SDVersion version) {
    if (sd_version_is_sd1(version)) return DIFFUSION_ARCH_SD1;
    if (sd_version_is_sd2(version)) return DIFFUSION_ARCH_SD2;
    if (sd_version_is_sdxl(version)) return DIFFUSION_ARCH_SDXL;
    if (sd_version_is_sd3(version)) return DIFFUSION_ARCH_SD3;
    if (sd_version_is_flux(version) || sd_version_is_flux2(version)) return DIFFUSION_ARCH_FLUX;
    if (sd_version_is_wan(version)) return DIFFUSION_ARCH_WAN;
    switch (version) {
        case VERSION_SVD:
        case VERSION_LINGBOT_VIDEO:
        case VERSION_HUNYUAN_VIDEO:
        case VERSION_LTXAV:
            return DIFFUSION_ARCH_OTHER_VIDEO;
        case VERSION_COUNT:
            return DIFFUSION_ARCH_UNKNOWN;
        default:
            return DIFFUSION_ARCH_OTHER_IMAGE;
    }
}

static int quantization_code(ggml_type type) {
    switch (type) {
        case GGML_TYPE_F32: return DIFFUSION_QUANT_F32;
        case GGML_TYPE_F16: return DIFFUSION_QUANT_F16;
        case GGML_TYPE_BF16: return DIFFUSION_QUANT_BF16;
        case GGML_TYPE_Q4_0: return DIFFUSION_QUANT_Q4_0;
        case GGML_TYPE_Q4_1: return DIFFUSION_QUANT_Q4_1;
        case GGML_TYPE_Q5_0: return DIFFUSION_QUANT_Q5_0;
        case GGML_TYPE_Q5_1: return DIFFUSION_QUANT_Q5_1;
        case GGML_TYPE_Q8_0: return DIFFUSION_QUANT_Q8_0;
        case GGML_TYPE_Q2_K: return DIFFUSION_QUANT_Q2_K;
        case GGML_TYPE_Q3_K: return DIFFUSION_QUANT_Q3_K;
        case GGML_TYPE_Q4_K: return DIFFUSION_QUANT_Q4_K;
        case GGML_TYPE_Q5_K: return DIFFUSION_QUANT_Q5_K;
        case GGML_TYPE_Q6_K: return DIFFUSION_QUANT_Q6_K;
        case GGML_TYPE_COUNT: return DIFFUSION_QUANT_UNKNOWN;
        default: return DIFFUSION_QUANT_OTHER;
    }
}

static int dominant_quantization_code(ModelLoader &loader) {
    const auto stats = loader.get_wtype_stat();
    if (stats.empty()) return DIFFUSION_QUANT_UNKNOWN;
    uint32_t largest = 0;
    ggml_type dominant = GGML_TYPE_COUNT;
    bool tie = false;
    for (const auto &[type, count] : stats) {
        if (count > largest) {
            largest = count;
            dominant = type;
            tie = false;
        } else if (count == largest && type != dominant) {
            tie = true;
        }
    }
    return tie ? DIFFUSION_QUANT_MIXED : quantization_code(dominant);
}

struct DeclaredComponent {
    int role;
    const char *path;
    const char *prefix;
    const char *module;
};

static bool has_split_components(const DiffusionModelConfig &config) {
    return config.vae_path[0] != '\0' || config.llm_path[0] != '\0' ||
        config.clip_l_path[0] != '\0' || config.clip_g_path[0] != '\0' ||
        config.t5xxl_path[0] != '\0';
}

static std::vector<DeclaredComponent> declared_components(const DiffusionModelConfig &config) {
    std::vector<DeclaredComponent> components;
    const bool split = has_split_components(config);
    components.push_back({
        split ? DIFFUSION_COMPONENT_DIFFUSION_MODEL : DIFFUSION_COMPONENT_MODEL_BUNDLE,
        config.model_path,
        split ? "model.diffusion_model." : "",
        split ? "diffusion" : "",
    });
    if (config.vae_path[0] != '\0') components.push_back({DIFFUSION_COMPONENT_VAE, config.vae_path, "vae.", "vae"});
    if (config.llm_path[0] != '\0') components.push_back({DIFFUSION_COMPONENT_LLM, config.llm_path, "text_encoders.llm.", "te"});
    if (config.clip_l_path[0] != '\0') components.push_back({DIFFUSION_COMPONENT_CLIP_L, config.clip_l_path, "clip_l.", "te"});
    if (config.clip_g_path[0] != '\0') components.push_back({DIFFUSION_COMPONENT_CLIP_G, config.clip_g_path, "clip_g.", "te"});
    if (config.t5xxl_path[0] != '\0') components.push_back({DIFFUSION_COMPONENT_T5XXL, config.t5xxl_path, "text_encoders.t5xxl.transformer.", "te"});
    if (config.taesd_path[0] != '\0') components.push_back({DIFFUSION_COMPONENT_TAESD, config.taesd_path, "tae.", "vae"});
    return components;
}

static bool initialize_combined_loader(
        const std::vector<DeclaredComponent> &components,
        ModelLoader &loader) {
    for (const DeclaredComponent &component : components) {
        if (!loader.init_from_file(component.path, component.prefix)) return false;
    }
    loader.convert_tensors_name();
    return true;
}

static bool collect_preflight_tensor_evidence(
        ModelLoader &loader,
        ggml_type override_type,
        std::vector<caraml::diffusion::PreflightTensorEvidence> &tensors) {
    tensors.clear();
    tensors.reserve(loader.get_tensor_storage_map().size());
    for (const auto &[name, source_storage] : loader.get_tensor_storage_map()) {
        TensorStorage storage = source_storage;
        if (override_type != GGML_TYPE_COUNT &&
            loader.tensor_should_be_converted(storage, override_type)) {
            storage.type = override_type;
        } else if (storage.expected_type != GGML_TYPE_COUNT &&
            storage.expected_type != storage.type) {
            storage.type = storage.expected_type;
        }
        const uint64_t tensor_bytes = storage.nbytes();
        if (tensor_bytes > static_cast<uint64_t>(std::numeric_limits<int64_t>::max() - 64)) {
            return false;
        }
        tensors.push_back({name, static_cast<int64_t>(tensor_bytes) + 64});
    }
    return !tensors.empty();
}

static std::string assignment_value(const std::string &spec, const std::string &module) {
    std::string default_value;
    std::string exact_value;
    size_t start = 0;
    while (start <= spec.size()) {
        const size_t end = spec.find(',', start);
        const std::string token = spec.substr(start, end == std::string::npos ? std::string::npos : end - start);
        const size_t equals = token.find('=');
        if (equals == std::string::npos) {
            if (!token.empty()) default_value = token;
        } else {
            const std::string key = lower_ascii(token.substr(0, equals).c_str());
            const std::string value = token.substr(equals + 1);
            if (key == "*" || key == "all" || key == "default") default_value = value;
            if (key == module) exact_value = value;
        }
        if (end == std::string::npos) break;
        start = end + 1;
    }
    return exact_value.empty() ? default_value : exact_value;
}

static void append_assignment(std::string &spec, const char *module, const char *value) {
    if (!spec.empty()) spec += ',';
    spec += module;
    spec += '=';
    spec += value;
}

struct ResolvedModelPlan {
    std::string runtime_spec;
    std::string params_spec;
    sd::MaxVramAssignment budgets;
    bool valid = false;
};

static int backend_kind_for_assignment(const std::string &assignment) {
    const std::string resolved = caraml::diffusion::canonical_backend_name(
        sd_backend_resolve_name(assignment));
    if (resolved.empty()) return DIFFUSION_BACKEND_OTHER;
    const size_t count = ggml_backend_dev_count();
    for (size_t index = 0; index < count; ++index) {
        ggml_backend_dev_t device = ggml_backend_dev_get(index);
        if (device && resolved == caraml::diffusion::canonical_backend_name(
                ggml_backend_dev_name(device))) {
            return diffusion_backend_kind(device);
        }
    }
    return DIFFUSION_BACKEND_OTHER;
}

static ResolvedModelPlan resolve_model_plan(
        const DiffusionModelConfig &config,
        ModelLoader *initialized_loader) {
    ResolvedModelPlan plan;
    plan.budgets.reset(0.0f);
    std::string ignored_error;
    if (!plan.budgets.parse(config.max_vram, &ignored_error) ||
        !plan.budgets.canonicalize_backend_keys(&ignored_error)) {
        return plan;
    }

    if (config.auto_fit) {
        if (!initialized_loader) return plan;
        const ggml_type override_type = config.wtype >= 0
            ? static_cast<ggml_type>(config.wtype)
            : GGML_TYPE_COUNT;
        // Upstream now fits graphs lazily during generation. Resolve a concrete
        // device and weight placement here so preflight and load both expose
        // explicit assignments and never re-plan an admitted request.
        const int64_t weights = initialized_loader->get_params_mem_size(nullptr, override_type);
        if (weights < 0) return plan;
        plan.runtime_spec = sd::weights::select_default_backend(plan.budgets);
        const auto devices = sd::weights::gpu_device_budgets(plan.budgets);
        const auto selected = std::find_if(devices.begin(), devices.end(), [&](const auto &device) {
            return device.name == plan.runtime_spec;
        });
        if (selected == devices.end() || selected->bytes == 0) {
            plan.runtime_spec = "cpu";
        } else if (static_cast<uint64_t>(weights) > selected->bytes) {
            plan.params_spec = "cpu";
        }
    } else if (!caraml::diffusion::explicit_runtime_backend_spec(
            config.runtime_backend,
            plan.runtime_spec)) {
        return plan;
    }

    const auto resolved_backend_kind = [](const std::string &assignment) {
        return backend_kind_for_assignment(assignment);
    };
    const bool force_clip_cpu = config.keep_clip_on_cpu ||
        caraml::diffusion::component_requires_vulkan_cpu_safety(
            config,
            plan.runtime_spec,
            "te",
            resolved_backend_kind);
    const bool force_vae_cpu = config.keep_vae_on_cpu ||
        caraml::diffusion::component_requires_vulkan_cpu_safety(
            config,
            plan.runtime_spec,
            "vae",
            resolved_backend_kind);
    if (force_clip_cpu) append_assignment(plan.runtime_spec, "te", "cpu");
    if (force_vae_cpu) append_assignment(plan.runtime_spec, "vae", "cpu");
    if (config.offload_to_cpu) {
        plan.params_spec = "*=cpu,diffusion=cpu,te=cpu,vae=cpu";
    }
    plan.valid = true;
    return plan;
}

static bool set_context_options(
        sd_ctx_opt_t *params,
        const DiffusionModelConfig &config,
        const ResolvedModelPlan &plan) {
    if (!params || !plan.valid) return false;
    const auto optional_string = [params](const char *key, const char *value) {
        return !value[0] || sd_opt_set_string(params, key, value) == SD_STATUS_OK;
    };
    // Keep the admitted backend assignments fixed. Upstream defaults auto_fit
    // to true and could otherwise change placement while executing a graph.
    return sd_opt_set_bool(params, "auto_fit", false) == SD_STATUS_OK &&
        sd_opt_set_string(params, "backend", plan.runtime_spec.c_str()) == SD_STATUS_OK &&
        optional_string("params_backend", plan.params_spec.c_str()) &&
        optional_string("max_vram", config.max_vram) &&
        sd_opt_set_string(params, "segmented_compute", config.segmented_compute ? "on" : "off") == SD_STATUS_OK &&
        sd_opt_set_bool(params, "disable_prefetch", !config.prefetch) == SD_STATUS_OK &&
        sd_opt_set_string(params, has_split_components(config) ? "diffusion_model_path" : "model_path",
                          config.model_path) == SD_STATUS_OK &&
        optional_string("vae_path", config.vae_path) && optional_string("llm_path", config.llm_path) &&
        optional_string("clip_l_path", config.clip_l_path) && optional_string("clip_g_path", config.clip_g_path) &&
        optional_string("t5xxl_path", config.t5xxl_path) && optional_string("taesd_path", config.taesd_path) &&
        sd_opt_set_bool(params, "diffusion_flash_attn", config.diffusion_flash_attn) == SD_STATUS_OK &&
        sd_opt_set_bool(params, "enable_mmap", config.enable_mmap) == SD_STATUS_OK &&
        sd_opt_set_bool(params, "diffusion_conv_direct", config.diffusion_conv_direct) == SD_STATUS_OK &&
        (config.wtype < 0 || sd_opt_set_string(params, "wtype",
            sd_type_name(static_cast<sd_type_t>(config.wtype))) == SD_STATUS_OK) &&
        (config.prediction < 0 || sd_opt_set_string(params, "prediction",
            sd_prediction_name(static_cast<prediction_t>(config.prediction))) == SD_STATUS_OK) &&
        (config.n_threads < 0 || sd_opt_set_int(params, "n_threads", config.n_threads) == SD_STATUS_OK);
}

#ifdef CARAML_DIFFUSION_NATIVE_TESTING
bool diffusion_runner_core_capture_context_params_for_test(
        const DiffusionModelConfig &config,
        DiffusionContextParamsForTest &captured) {
    if (config.auto_fit || !valid_model_config_native(config)) return false;
    SdOptions options(sd_ctx_opt_create(), sd_opt_free);
    sd::OptConfig resolved;
    if (!set_context_options(options.get(), config, resolve_model_plan(config, nullptr)) ||
        sd::api::resolve(options.get(), sd::api::Context, resolved) != SD_STATUS_OK) return false;
    const auto &params = resolved.context;
    captured.backend = params.backend ? params.backend : "";
    captured.params_backend = params.params_backend ? params.params_backend : "";
    captured.max_vram = params.max_vram ? params.max_vram : "";
    captured.segmented_compute = params.segmented_compute == SD_SEGMENTED_COMPUTE_ON;
    captured.prefetch = !params.disable_prefetch;
    captured.auto_fit = params.auto_fit;
    return !captured.backend.empty();
}
#endif

static int64_t backend_mask_for_assignment(
        const std::string &value,
        const std::vector<caraml::diffusion::PreflightBackendCandidate> &candidates,
        const caraml::diffusion::PreflightBackendBudgetCollection &selected_backends) {
    if (value.empty() || lower_ascii(value.c_str()) == "cpu") return 0;
    int64_t mask = 0;
    size_t start = 0;
    while (start <= value.size()) {
        const size_t end = value.find('&', start);
        const std::string requested = lower_ascii(value.substr(start, end == std::string::npos ? std::string::npos : end - start).c_str());
        const std::string resolved = caraml::diffusion::canonical_backend_name(
            sd_backend_resolve_name(requested));
        bool matched = false;
        for (size_t report_index = 0; report_index < selected_backends.backends.size(); ++report_index) {
            const size_t candidate_index = selected_backends.backends[report_index].candidate_index;
            if (candidate_index < candidates.size() &&
                resolved == candidates[candidate_index].canonical_name) {
                mask |= int64_t{1} << report_index;
                matched = true;
                break;
            }
        }
        if (!matched) return 0;
        if (end == std::string::npos) break;
        start = end + 1;
    }
    return mask;
}

static int runtime_placement_for(const std::string &value, int64_t backend_mask) {
    if (value.empty()) return DIFFUSION_RUNTIME_DEFAULT;
    if (lower_ascii(value.c_str()) == "cpu") return DIFFUSION_RUNTIME_CPU;
    return (backend_mask & (backend_mask - 1)) == 0
        ? DIFFUSION_RUNTIME_GPU
        : DIFFUSION_RUNTIME_SPLIT_GPU;
}

static int parameter_placement_for(const std::string &value) {
    const std::string normalized = lower_ascii(value.c_str());
    if (normalized == "cpu") return DIFFUSION_PARAMS_CPU;
    if (normalized == "disk") return DIFFUSION_PARAMS_DISK;
    return DIFFUSION_PARAMS_DEFAULT;
}

int64_t diffusion_runner_core_load_model(const DiffusionModelConfig &config) {
    std::lock_guard<std::mutex> operation_lock(g_operation_mutex);
    if (!g_backend_initialized || !valid_model_config_native(config)) {
        dr_logf(DIFFUSION_LOG_ERROR, "load_model: invalid state or configuration");
        return 0;
    }
    dr_logf(DIFFUSION_LOG_INFO,
            "load_model: ENTER model=%d vae=%d clip_l=%d clip_g=%d t5xxl=%d llm=%d "
            "taesd=%d offload=%d keep_clip_cpu=%d keep_vae_cpu=%d flash_attn=%d mmap=%d "
            "conv_direct=%d free_immediate=%d wtype=%d prediction=%d flow_shift=%.4f set=%d "
            "vae_tiling=%d n_threads=%d",
            config.model_path && config.model_path[0] != '\0',
            config.vae_path && config.vae_path[0] != '\0',
            config.clip_l_path && config.clip_l_path[0] != '\0',
            config.clip_g_path && config.clip_g_path[0] != '\0',
            config.t5xxl_path && config.t5xxl_path[0] != '\0',
            config.llm_path && config.llm_path[0] != '\0',
            config.taesd_path && config.taesd_path[0] != '\0',
            (int)config.offload_to_cpu, (int)config.keep_clip_on_cpu, (int)config.keep_vae_on_cpu,
            (int)config.diffusion_flash_attn, (int)config.enable_mmap,
            (int)config.diffusion_conv_direct, (int)config.free_params_immediately,
            config.wtype, config.prediction, config.flow_shift, (int)config.flow_shift_is_set,
            (int)config.vae_tiling, config.n_threads);

    ScopedNativeLogSuppression suppress_upstream_diagnostics;
    ModelLoader fit_loader;
    if (config.auto_fit) {
        const auto components = declared_components(config);
        if (!initialize_combined_loader(components, fit_loader) ||
            fit_loader.get_sd_version() == VERSION_COUNT) {
            dr_logf(DIFFUSION_LOG_ERROR, "load_model: auto-fit metadata unavailable");
            return 0;
        }
    }
    const auto resolved_plan = resolve_model_plan(config, config.auto_fit ? &fit_loader : nullptr);
    SdOptions params(sd_ctx_opt_create(), sd_opt_free);
    if (!set_context_options(params.get(), config, resolved_plan)) {
        dr_logf(DIFFUSION_LOG_ERROR, "load_model: context options rejected");
        return 0;
    }

#ifdef SD_USE_VULKAN
    {
        int vk_count = ggml_backend_vk_get_device_count();
        dr_logf(DIFFUSION_LOG_INFO, "load_model: SD_USE_VULKAN defined; vulkan_device_count=%d", vk_count);
        for (int i = 0; i < vk_count; i++) {
            char desc[256] = {0};
            ggml_backend_vk_get_device_description(i, desc, sizeof(desc));
            size_t free_mem = 0, total_mem = 0;
            ggml_backend_vk_get_device_memory(i, &free_mem, &total_mem);
            dr_logf(DIFFUSION_LOG_INFO,
                    "load_model: vulkan device[%d]='%s' free=%.1fMB total=%.1fMB",
                    i, desc,
                    free_mem  / (1024.0 * 1024.0),
                    total_mem / (1024.0 * 1024.0));
        }
    }
#endif

    // Creating a context now copies options only. Do not publish a handle
    // before the upstream loader has actually validated the model components.
    auto pending = std::make_shared<SdHandle>();
    sd_ctx_t *raw_context = nullptr;
    const auto status = sd_ctx_create(params.get(), &raw_context);
    std::unique_ptr<sd_ctx_t, decltype(&sd_ctx_free)> owner(raw_context, sd_ctx_free);
    pending->ctx = owner.get();
    if (status != SD_STATUS_OK || !owner ||
        sd_ctx_set_progress_callback(owner.get(), step_progress_callback, pending.get(), nullptr) != SD_STATUS_OK ||
        sd_ctx_preload_models(owner.get()) != SD_STATUS_OK) {
        dr_logf(DIFFUSION_LOG_ERROR, "load_model: context creation or model preload failed");
        return 0;
    }
    const int64_t handle_id = caraml::publish_owned_context(
        owner.release(), sd_ctx_free,
        [&config, &pending](sd_ctx_t *context) {
            auto &handle = pending;
            handle->free_params_immediately = config.free_params_immediately;
            handle->flow_shift = config.flow_shift;
            handle->flow_shift_is_set = config.flow_shift_is_set;
            handle->vae_tiling = config.vae_tiling;
            handle->sampling_scheduler = config.sampling_scheduler;
            const char *model_version = sd_get_model_version_name(context);
            if (safe_feature_label(model_version, 72)) {
                handle->model_version = model_version;
            }
            return handle;
        },
        [](const std::shared_ptr<SdHandle> &handle) {
            std::lock_guard<std::mutex> lock(g_handles_mutex);
            if (g_next_handle <= 0 || g_next_handle == std::numeric_limits<int64_t>::max()) {
                throw std::overflow_error("native handle space exhausted");
            }
            const int64_t id = g_next_handle;
            if (!g_handles.emplace(id, handle).second) {
                throw std::runtime_error("native handle publication failed");
            }
            ++g_next_handle;
            return id;
        });

    dr_logf(DIFFUSION_LOG_INFO, "load_model: handle_id=%lld", (long long)handle_id);
    return handle_id;
}

static void release_idle_weights(const SdHandle &handle) {
    // Results own the tensors independently of the model cache. The context
    // keeps its options and reloads components on the next request.
    if (handle.free_params_immediately &&
        sd_dgl_ctx_unload_models(sd_ctx_get_dgl_ctx(handle.ctx)) != SD_STATUS_OK) {
        dr_logf(DIFFUSION_LOG_WARN, "could not release idle diffusion model weights");
    }
}

template <typename Config>
static bool set_generation_options(sd_opt_t *params, const SdHandle &handle, const Config &config) {
    if (!params || config.sample_method < 0 || config.sample_method >= SAMPLE_METHOD_COUNT ||
        sd_opt_set_string(params, "prompt", config.prompt) != SD_STATUS_OK ||
        sd_opt_set_string(params, "negative_prompt", config.negative_prompt) != SD_STATUS_OK ||
        sd_opt_set_int(params, "width", config.width) != SD_STATUS_OK ||
        sd_opt_set_int(params, "height", config.height) != SD_STATUS_OK ||
        sd_opt_set_int(params, "seed", config.seed) != SD_STATUS_OK ||
        sd_opt_set_int(params, "sample.steps", config.steps) != SD_STATUS_OK ||
        sd_opt_set_float(params, "sample.guidance.txt_cfg", config.cfg_scale) != SD_STATUS_OK ||
        sd_opt_set_string(params, "sample.method",
            sd_sample_method_name(static_cast<sample_method_t>(config.sample_method))) != SD_STATUS_OK ||
        sd_opt_set_bool(params, "vae_tiling.enabled", config.vae_tiling || handle.vae_tiling) != SD_STATUS_OK) {
        return false;
    }
    if (handle.sampling_scheduler >= 0 && sd_opt_set_string(params, "sample.scheduler",
            sd_scheduler_name(static_cast<scheduler_t>(handle.sampling_scheduler))) != SD_STATUS_OK) return false;
    if ((config.flow_shift_is_set || handle.flow_shift_is_set) && sd_opt_set_float(params, "sample.flow_shift",
            config.flow_shift_is_set ? config.flow_shift : handle.flow_shift) != SD_STATUS_OK) return false;
    if (config.lora_count == 0) return true;
    if (config.lora_count < 0 || config.lora_count > 32 || !config.lora_paths || !config.lora_strengths) return false;
    std::vector<sd_lora_t> loras;
    loras.reserve(config.lora_count);
    for (int i = 0; i < config.lora_count; ++i) {
        loras.push_back({false, config.lora_strengths[i], config.lora_paths[i]});
    }
    return sd_opt_set_loras(params, "loras", loras.data(), loras.size()) == SD_STATUS_OK;
}

#ifdef CARAML_DIFFUSION_NATIVE_TESTING
bool diffusion_runner_core_set_generation_options_for_test(
        sd_opt_t *params, const DiffusionModelConfig &model, const ImageGenConfig &image) {
    if (!valid_model_config_native(model)) return false;
    SdHandle handle;
    handle.flow_shift = model.flow_shift;
    handle.flow_shift_is_set = model.flow_shift_is_set;
    handle.vae_tiling = model.vae_tiling;
    handle.sampling_scheduler = model.sampling_scheduler;
    return set_generation_options(params, handle, image);
}

PngResult diffusion_runner_core_encode_png_for_test(const sd_tensor_t *image) {
    return encode_png(image);
}
#endif

PngResult diffusion_runner_core_txt2img(int64_t handle_id, const ImageGenConfig &config) {
    PngResult result = {nullptr, 0};

    dr_logf(DIFFUSION_LOG_INFO,
            "txt2img: ENTER handle=%lld dims=%dx%d steps=%d cfg=%.2f seed=%lld sampler=%d "
            "vae_tile=%d lora_n=%d prompt_len=%zu neg_len=%zu",
            (long long)handle_id, config.width, config.height, config.steps, config.cfg_scale,
            (long long)config.seed, config.sample_method, (int)config.vae_tiling,
            config.lora_count,
            config.prompt ? strlen(config.prompt) : 0,
            config.negative_prompt ? strlen(config.negative_prompt) : 0);

    auto handle = lookup_handle(handle_id);
    if (!handle) {
        dr_logf(DIFFUSION_LOG_ERROR, "txt2img: invalid handle %lld", (long long)handle_id);
        return result;
    }

    std::lock_guard<std::mutex> global_operation_lock(g_operation_mutex);
    std::lock_guard<std::mutex> operation_lock(handle->operation_mutex);
    sd_ctx_t *ctx = begin_generation(*handle);
    if (!ctx) return result;

    SdOptions options(sd_img_gen_opt_create(), sd_opt_free);
    if (!set_generation_options(options.get(), *handle, config)) return result;
    ScopedSamplingProgress sampling_progress(config.steps);
    ScopedImagePreview preview(*handle);
    sd_result_t *raw = nullptr;
    const auto status = sd_generate_image(ctx, options.get(), &raw);
    SdResult images(raw, sd_result_free);
    release_idle_weights(*handle);
    if (status != SD_STATUS_OK || !images || sd_result_get_kind(images.get()) != SD_RESULT_IMAGE ||
        sd_result_get_image_count(images.get()) != 1) {
        dr_logf(DIFFUSION_LOG_ERROR, "txt2img: generation failed (status=%d)", static_cast<int>(status));
        return result;
    }
    return encode_png(sd_result_get_image(images.get(), 0));
}

VideoGenResultNative diffusion_runner_core_video_gen(int64_t handle_id, const VideoGenConfig &config) {
    VideoGenResultNative output;

    auto handle = lookup_handle(handle_id);
    if (!handle) {
        return output;
    }

    std::lock_guard<std::mutex> global_operation_lock(g_operation_mutex);
    std::lock_guard<std::mutex> operation_lock(handle->operation_mutex);
    sd_ctx_t *ctx = begin_generation(*handle);
    if (!ctx) return output;

    // A model may align the requested frame count upward. Apply the same
    // combined pixel budget as Kotlin to that actual count before sampling.
    const int aligned_frames = sd_ctx_get_video_frame_count(ctx, nullptr, config.video_frames);
    if (aligned_frames <= 0 || aligned_frames > 256 || config.width <= 0 || config.width > 4096 ||
        config.height <= 0 || config.height > 4096 ||
        int64_t{config.width} * config.height * aligned_frames > 16'777'216) return output;
    SdOptions options(sd_vid_gen_opt_create(), sd_opt_free);
    if (!set_generation_options(options.get(), *handle, config) ||
        sd_opt_set_int(options.get(), "video_frames", config.video_frames) != SD_STATUS_OK) return output;

    // Video can split its budget between high- and low-noise sampling stages.
    ScopedSamplingProgress sampling_progress(config.steps, false);
    sd_result_t *raw = nullptr;
    const auto status = sd_generate_video(ctx, options.get(), &raw);
    SdResult frames(raw, sd_result_free);
    release_idle_weights(*handle);
    if (status != SD_STATUS_OK || !frames || sd_result_get_kind(frames.get()) != SD_RESULT_VIDEO) return output;
    // Avoid sd_result_get_video(), which collects all frames into another full-sized tensor.
    const size_t count = sd_result_get_image_count(frames.get());
    if (count == 0 || count > static_cast<size_t>(aligned_frames)) return output;
    output.frames.reserve(count);
    for (size_t i = 0; i < count; ++i) {
        auto png = encode_png(sd_result_get_image(frames.get(), i));
        if (!png.data) {
            for (const auto &frame : output.frames) std::free(frame.data);
            return {};
        }
        output.frames.push_back(png);
    }
    const int fps = sd_result_get_fps(frames.get());
    if (!output.frames.empty() && fps > 0) output.effective_fps = fps;
    return output;
}

bool diffusion_runner_core_cancel_generation(int64_t handle_id) {
    return signal_cancellation(lookup_handle(handle_id));
}

void diffusion_runner_core_release(int64_t handle_id) {
    std::shared_ptr<SdHandle> handle;
    {
        std::lock_guard<std::mutex> lock(g_handles_mutex);
        auto it = g_handles.find(handle_id);
        if (it == g_handles.end()) return;
        handle = it->second;
        g_handles.erase(it);
    }

    // Wake a potentially long operation, then wait until it no longer uses the context.
    {
        std::lock_guard<std::mutex> cancel_lock(handle->cancellation_mutex);
        handle->closing = true;
        handle->cancel_requested.store(true);
        if (handle->ctx) sd_cancel_generation(handle->ctx, SD_CANCEL_ALL);
    }
    std::lock_guard<std::mutex> global_operation_lock(g_operation_mutex);
    std::lock_guard<std::mutex> operation_lock(handle->operation_mutex);
    sd_ctx_t *ctx = nullptr;
    {
        std::lock_guard<std::mutex> cancel_lock(handle->cancellation_mutex);
        ctx = handle->ctx;
        handle->ctx = nullptr;
    }
    if (ctx) sd_ctx_free(ctx);
}

DiffusionBackendCapabilitiesNative diffusion_runner_core_backend_capabilities() {
    DiffusionBackendCapabilitiesNative result;
    std::lock_guard<std::mutex> operation_lock(g_operation_mutex);
    if (!g_backend_initialized) return result;
    ScopedNativeLogSuppression suppress_upstream_diagnostics;
    try {
        const size_t count = ggml_backend_dev_count();
        if (count == 0 || count > static_cast<size_t>(DIFFUSION_BACKEND_MAX_DEVICES)) {
            return result;
        }
        for (size_t index = 0; index < count; ++index) {
            ggml_backend_dev_t device = ggml_backend_dev_get(index);
            if (!device) return DiffusionBackendCapabilitiesNative{};
            ggml_backend_dev_props properties{};
            ggml_backend_dev_get_props(device, &properties);
            DiffusionBackendCapabilityNative &destination = result.devices[index];
            destination.kind = diffusion_backend_kind(device);
            destination.device_type = diffusion_backend_device_type(device);
            if (!encode_device_identity(
                    device,
                    destination.device_identity_length,
                    destination.device_identity_words)) {
                return DiffusionBackendCapabilitiesNative{};
            }
            if (properties.memory_total > 0) {
                if (!checked_size_to_i64(properties.memory_free, destination.free_bytes) ||
                    !checked_size_to_i64(properties.memory_total, destination.total_bytes) ||
                    destination.free_bytes > destination.total_bytes) {
                    return DiffusionBackendCapabilitiesNative{};
                }
            }
        }
        result.count = static_cast<int>(count);
    } catch (...) {
        result.count = -1;
    }
    return result;
}

DiffusionPreflightResultNative diffusion_runner_core_preflight(const DiffusionModelConfig &config) {
    DiffusionPreflightResultNative result;
    std::lock_guard<std::mutex> operation_lock(g_operation_mutex);
    if (!g_backend_initialized || !valid_model_config_native(config)) {
        result.status = DIFFUSION_PREFLIGHT_INVALID;
        return result;
    }
    ScopedNativeLogSuppression suppress_upstream_diagnostics;
    try {
        const std::vector<DeclaredComponent> components = declared_components(config);
        if (components.empty() || components.size() > DIFFUSION_PREFLIGHT_MAX_COMPONENTS) {
            result.status = DIFFUSION_PREFLIGHT_INVALID;
            return result;
        }

        ModelLoader combined_loader;
        if (!initialize_combined_loader(components, combined_loader)) {
            result.status = DIFFUSION_PREFLIGHT_INVALID;
            return result;
        }
        const SDVersion version = combined_loader.get_sd_version();
        if (version == VERSION_COUNT) {
            result.status = DIFFUSION_PREFLIGHT_INVALID;
            return result;
        }

        ResolvedModelPlan resolved_plan = resolve_model_plan(config, &combined_loader);
        if (!resolved_plan.valid) {
            result.status = DIFFUSION_PREFLIGHT_INVALID;
            return result;
        }

        const size_t registry_backend_count = ggml_backend_dev_count();
        if (registry_backend_count == 0 || registry_backend_count > DIFFUSION_PREFLIGHT_MAX_BACKENDS) {
            result.status = DIFFUSION_PREFLIGHT_UNAVAILABLE;
            return result;
        }
        std::vector<caraml::diffusion::PreflightBackendCandidate> backend_candidates;
        backend_candidates.reserve(registry_backend_count);
        for (size_t index = 0; index < registry_backend_count; ++index) {
            ggml_backend_dev_t device = ggml_backend_dev_get(index);
            if (!device) {
                result.status = DIFFUSION_PREFLIGHT_UNAVAILABLE;
                return result;
            }
            backend_candidates.push_back({
                caraml::diffusion::canonical_backend_name(ggml_backend_dev_name(device)),
                index,
            });
        }
        const auto selected_backends = caraml::diffusion::collect_selected_backend_budgets(
            resolved_plan.runtime_spec,
            resolved_plan.params_spec,
            backend_candidates,
            [](const std::string &requested) { return sd_backend_resolve_name(requested); },
            [&resolved_plan](
                    const caraml::diffusion::PreflightBackendCandidate &candidate,
                    int64_t &budget_bytes) {
                ggml_backend_dev_t device = ggml_backend_dev_get(candidate.registry_ordinal);
                return caraml::diffusion::max_vram_bytes_for_device(
                    resolved_plan.budgets,
                    device,
                    budget_bytes);
            });
        if (selected_backends.status !=
            caraml::diffusion::PreflightBackendBudgetStatus::SUCCESS) {
            result.status = DIFFUSION_PREFLIGHT_UNAVAILABLE;
            return result;
        }
        for (size_t index = 0; index < selected_backends.backends.size(); ++index) {
            const auto &selected = selected_backends.backends[index];
            const auto &candidate = backend_candidates[selected.candidate_index];
            ggml_backend_dev_t device = ggml_backend_dev_get(candidate.registry_ordinal);
            ggml_backend_dev_props properties{};
            ggml_backend_dev_get_props(device, &properties);
            DiffusionPreflightBackendNative &destination = result.backends[index];
            destination.kind = diffusion_backend_kind(device);
            destination.device_type = diffusion_backend_device_type(device);
            destination.ordinal = static_cast<int>(index);
            destination.budget_bytes = selected.budget_bytes;
            if (properties.memory_total > 0) {
                if (!checked_size_to_i64(properties.memory_free, destination.free_bytes) ||
                    !checked_size_to_i64(properties.memory_total, destination.total_bytes) ||
                    destination.free_bytes > destination.total_bytes) {
                    result.status = DIFFUSION_PREFLIGHT_INVALID;
                    return result;
                }
            }
        }

        const auto selected_backend_mask = [&](const std::string &assignment) {
            return backend_mask_for_assignment(assignment, backend_candidates, selected_backends);
        };

        const ggml_type override_type = config.wtype >= 0
            ? static_cast<ggml_type>(config.wtype)
            : GGML_TYPE_COUNT;
        int64_t declared_source_mask = 0;
        for (const DeclaredComponent &source : components) {
            const int64_t source_bit = int64_t{1} << source.role;
            if ((declared_source_mask & source_bit) != 0) {
                result.status = DIFFUSION_PREFLIGHT_INVALID;
                return result;
            }
            declared_source_mask |= source_bit;
        }
        int result_component_count = 0;
        if (!has_split_components(config)) {
            const DeclaredComponent &bundle_source = components.front();
            ModelLoader bundle_loader;
            if (!bundle_loader.init_from_file(bundle_source.path, bundle_source.prefix)) {
                result.status = DIFFUSION_PREFLIGHT_INVALID;
                return result;
            }
            bundle_loader.convert_tensors_name();
            std::vector<caraml::diffusion::PreflightTensorEvidence> tensors;
            if (!collect_preflight_tensor_evidence(bundle_loader, override_type, tensors)) {
                result.status = DIFFUSION_PREFLIGHT_INVALID;
                return result;
            }
            const auto classified = caraml::diffusion::classify_bundled_components(
                tensors,
                bundle_source.role,
                0,
                resolved_plan.runtime_spec,
                resolved_plan.params_spec,
                selected_backend_mask);
            if (classified.empty() ||
                classified.size() + components.size() - 1 > DIFFUSION_PREFLIGHT_MAX_COMPONENTS) {
                result.status = DIFFUSION_PREFLIGHT_INVALID;
                return result;
            }
            for (const auto &subdivision : classified) {
                DiffusionPreflightComponentNative &destination =
                    result.components[result_component_count];
                destination.source_role = subdivision.source_role;
                destination.source_ordinal = subdivision.source_ordinal;
                destination.subdivision_role = subdivision.subdivision_role;
                destination.ordinal = result_component_count;
                destination.parameter_bytes = subdivision.parameter_bytes;
                destination.runtime_placement = subdivision.runtime_placement;
                destination.runtime_backend_mask = subdivision.runtime_backend_mask;
                destination.parameter_placement = subdivision.parameter_placement;
                ++result_component_count;
            }

            for (size_t source_index = 1; source_index < components.size(); ++source_index) {
                const DeclaredComponent &source = components[source_index];
                ModelLoader component_loader;
                if (!component_loader.init_from_file(source.path, source.prefix)) {
                    result.status = DIFFUSION_PREFLIGHT_INVALID;
                    return result;
                }
                component_loader.convert_tensors_name();
                const int64_t parameter_bytes =
                    component_loader.get_params_mem_size(nullptr, override_type);
                if (parameter_bytes < 0) {
                    result.status = DIFFUSION_PREFLIGHT_INVALID;
                    return result;
                }

                DiffusionPreflightComponentNative &destination =
                    result.components[result_component_count];
                destination.source_role = source.role;
                destination.source_ordinal = static_cast<int>(source_index);
                destination.subdivision_role =
                    caraml::diffusion::declared_source_subdivision_role(source.role);
                destination.ordinal = result_component_count;
                destination.parameter_bytes = parameter_bytes;
                const std::string runtime_value = assignment_value(
                    resolved_plan.runtime_spec,
                    source.module);
                destination.runtime_backend_mask = selected_backend_mask(runtime_value);
                destination.runtime_placement = runtime_placement_for(
                    runtime_value,
                    destination.runtime_backend_mask);
                destination.parameter_placement = parameter_placement_for(
                    assignment_value(resolved_plan.params_spec, source.module));
                ++result_component_count;
            }
        } else for (size_t index = 0; index < components.size(); ++index) {
            const DeclaredComponent &source = components[index];
            ModelLoader component_loader;
            if (!component_loader.init_from_file(source.path, source.prefix)) {
                result.status = DIFFUSION_PREFLIGHT_INVALID;
                return result;
            }
            component_loader.convert_tensors_name();
            const int64_t parameter_bytes = component_loader.get_params_mem_size(nullptr, override_type);
            if (parameter_bytes < 0) {
                result.status = DIFFUSION_PREFLIGHT_INVALID;
                return result;
            }

            DiffusionPreflightComponentNative &destination =
                result.components[result_component_count];
            destination.source_role = source.role;
            destination.source_ordinal = static_cast<int>(index);
            destination.subdivision_role =
                caraml::diffusion::declared_source_subdivision_role(source.role);
            destination.ordinal = result_component_count;
            destination.parameter_bytes = parameter_bytes;

            if (source.module[0] != '\0') {
                const std::string runtime_value = assignment_value(
                    resolved_plan.runtime_spec,
                    source.module);
                destination.runtime_backend_mask = selected_backend_mask(runtime_value);
                destination.runtime_placement = runtime_placement_for(
                    runtime_value,
                    destination.runtime_backend_mask);
                destination.parameter_placement = parameter_placement_for(
                    assignment_value(resolved_plan.params_spec, source.module));
            }
            ++result_component_count;
        }

        result.status = DIFFUSION_PREFLIGHT_FIT;
        result.architecture = architecture_code(version);
        result.quantization = dominant_quantization_code(combined_loader);
        result.memory_confidence = 1;
        result.segmented_compute = config.segmented_compute;
        result.prefetch = config.prefetch;
        result.auto_fit = false;
        result.declared_source_mask = declared_source_mask;
        result.source_count = static_cast<int>(components.size());
        result.component_count = result_component_count;
        result.backend_count = static_cast<int>(selected_backends.backends.size());
    } catch (const std::bad_alloc &) {
        DiffusionPreflightResultNative failure;
        failure.status = DIFFUSION_PREFLIGHT_UNAVAILABLE;
        return failure;
    } catch (...) {
        DiffusionPreflightResultNative failure;
        failure.status = DIFFUSION_PREFLIGHT_INVALID;
        return failure;
    }
    return result;
}

static bool supported_quantization_label(const std::string &label) {
    static constexpr std::array<const char *, 34> labels = {
        "F32", "F16", "BF16", "Q4_0", "Q4_1", "Q5_0", "Q5_1", "Q8_0",
        "Q8_1", "Q2_K", "Q3_K", "Q4_K", "Q5_K", "Q6_K", "Q8_K",
        "IQ2_XXS", "IQ2_XS", "IQ3_XXS", "IQ1_S", "IQ4_NL", "IQ3_S",
        "IQ2_S", "IQ4_XS", "IQ1_M", "TQ1_0", "TQ2_0", "MXFP4", "NVFP4",
        "I8", "I16", "I32", "I64", "F64", "Q1_0",
    };
    return std::find_if(labels.begin(), labels.end(), [&](const char *candidate) {
        return label == candidate;
    }) != labels.end();
}

DiffusionModelFeatureSupportNative diffusion_runner_core_probe_model_features(
        const char *architecture,
        const char *quantization,
        int mode) {
    DiffusionModelFeatureSupportNative result;
    std::lock_guard<std::mutex> operation_lock(g_operation_mutex);
    if (!g_backend_initialized || !safe_feature_label(architecture, 64) ||
        (quantization && !safe_feature_label(quantization, 32)) ||
        (mode != 0 && mode != 1)) {
        return result;
    }

    const std::string arch(architecture);
    const bool image_arch = arch == "SD1" || arch == "SDXL" || arch == "SD3" || arch == "FLUX";
    const bool video_arch = arch == "WAN_SMALL" || arch == "WAN_LARGE";
    result.architecture = (image_arch || video_arch)
        ? DIFFUSION_FEATURE_SUPPORTED
        : DIFFUSION_FEATURE_UNSUPPORTED;
    if (image_arch || video_arch) {
        result.mode = ((mode == 0 && image_arch) || (mode == 1 && video_arch))
            ? DIFFUSION_FEATURE_SUPPORTED
            : DIFFUSION_FEATURE_UNSUPPORTED;
    }
    if (quantization) {
        result.quantization = supported_quantization_label(quantization)
            ? DIFFUSION_FEATURE_SUPPORTED
            : DIFFUSION_FEATURE_UNKNOWN;
    }
    return result;
}

std::string diffusion_runner_core_engine_version() {
    std::lock_guard<std::mutex> operation_lock(g_operation_mutex);
    if (!g_backend_initialized) return {};
    const char *version = sd_version();
    if (!version || !safe_feature_label(version, 72)) return {};
    return std::string("stable-diffusion.cpp-") + version;
}

std::string diffusion_runner_core_model_version(int64_t handle_id) {
    auto handle = lookup_handle(handle_id);
    if (!handle) return {};
    std::lock_guard<std::mutex> operation_lock(handle->operation_mutex);
    return handle->model_version;
}

/** Maps SDVersion enum to a compact family string for the Kotlin layer. */
static const char* sd_arch_family(SDVersion v) {
    switch (v) {
        case VERSION_FLUX:
        case VERSION_FLUX_FILL:
        case VERSION_FLUX_CONTROLS:
        case VERSION_FLEX_2:
        case VERSION_FLUX2:
        case VERSION_FLUX2_KLEIN: return "FLUX";

        case VERSION_SD3: return "SD3";

        case VERSION_WAN2_2_I2V:
        case VERSION_WAN2_2_TI2V: return "WAN2_LARGE";
        case VERSION_WAN2: return "WAN2_SMALL";

        case VERSION_SDXL:
        case VERSION_SDXL_INPAINT:
        case VERSION_SDXL_PIX2PIX:
        case VERSION_SDXL_VEGA:
        case VERSION_SDXL_SSD1B:
        case VERSION_SDXS_09: return "SDXL";

        case VERSION_SD1:
        case VERSION_SD1_INPAINT:
        case VERSION_SD1_PIX2PIX:
        case VERSION_SD1_TINY_UNET:
        case VERSION_SD2:
        case VERSION_SD2_INPAINT:
        case VERSION_SD2_TINY_UNET:
        case VERSION_SDXS_512_DS: return "SD1";

        default: return "UNKNOWN";
    }
}

DiffusionMetadataResult diffusion_runner_core_get_metadata(const char* model_path) {
    DiffusionMetadataResult result = {};
    result.success = false;
    result.estimated_ram = 0;
    result.architecture[0] = '\0';
    result.dominant_quant[0] = '\0';

    std::lock_guard<std::mutex> operation_lock(g_operation_mutex);
    if (!g_backend_initialized || !bounded_string(model_path, 4096, false)) return result;

    ScopedNativeLogSuppression suppress_upstream_diagnostics;
    try {
        ModelLoader loader;
        if (!loader.init_from_file(std::string(model_path))) {
            return result;
        }
        loader.convert_tensors_name();

        // Architecture
        SDVersion version = loader.get_sd_version();
        const char* arch_name = sd_arch_family(version);
        strncpy(result.architecture, arch_name, sizeof(result.architecture) - 1);
        result.architecture[sizeof(result.architecture) - 1] = '\0';

        // Dominant quantization (most frequent non-F32 weight tensor type)
        auto wtype_stat = loader.get_wtype_stat();
        ggml_type dominant_type = GGML_TYPE_COUNT;
        uint32_t max_count = 0;
        for (const auto& kv : wtype_stat) {
            if (kv.first != GGML_TYPE_F32 && kv.second > max_count) {
                max_count = kv.second;
                dominant_type = kv.first;
            }
        }
        if (dominant_type != GGML_TYPE_COUNT) {
            const char* quant_name = ggml_type_name(dominant_type);
            if (quant_name) {
                strncpy(result.dominant_quant, quant_name, sizeof(result.dominant_quant) - 1);
                result.dominant_quant[sizeof(result.dominant_quant) - 1] = '\0';
            }
        }

        // RAM estimate
        result.estimated_ram = loader.get_params_mem_size(nullptr, GGML_TYPE_COUNT);
        result.success = true;
    } catch (...) {
        // Leave success = false; caller checks result.success
    }

    return result;
}
