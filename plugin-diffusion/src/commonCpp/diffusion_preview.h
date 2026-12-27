#pragma once

#include "stable-diffusion.h"
#include <atomic>
#include <cstring>
#include <memory>

namespace caraml::diffusion {

// The callback borrows its tensors. Exchange ownership of at most one low-resolution
// projection per handle. The polling thread, never the sampler, pays for PNG encoding.
class PreviewSlot {
public:
    using Frame = std::unique_ptr<sd_tensor_t, decltype(&sd_tensor_free)>;

    ~PreviewSlot() { clear(); }

    void observe(const sd_generation_progress_t *event) noexcept {
        if (!event || !event->stage || std::strcmp(event->stage, "sampling") != 0 ||
            !event->stage_data || event->completed <= 0) return;
        const auto &frames = static_cast<const sd_sampling_progress_t *>(event->stage_data)->denoised;
        if (frames.frame_count != 1 || !frames.frames || !frames.frames[0]) return;
        const auto *image = frames.frames[0];
        if (sd_tensor_rank(image) != 3 || sd_tensor_type(image) != SD_TENSOR_U8 ||
            sd_tensor_dim(image, 1) > 512 || sd_tensor_dim(image, 2) > 512) return;
        sd_tensor_free(latest_.exchange(sd_tensor_retain(image)));
    }

    Frame take() noexcept { return Frame(latest_.exchange(nullptr), sd_tensor_free); }
    void clear() noexcept { sd_tensor_free(latest_.exchange(nullptr)); }

private:
    std::atomic<sd_tensor_t *> latest_{nullptr};
};

} // namespace caraml::diffusion
