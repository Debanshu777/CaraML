#pragma once

#include "llama-weight-pages.h"

#include <initializer_list>
#include <limits>
#include <stdexcept>

// Exercise the same range calculation used before Android's MADV_DONTNEED.
// The CTest target is compiled in Release, so do not rely on assert().
inline void check_copied_weight_pages() {
    constexpr size_t threshold = 256 * 1024;
    constexpr size_t limit = std::numeric_limits<size_t>::max();
    for (const size_t page : {4096u, 16384u, 65536u}) {
        const auto whole = llama_copied_weight_pages(threshold, 0, threshold, page);
        if (whole.begin != 0 || whole.length != threshold) {
            throw std::runtime_error("complete pages at the size threshold must be eligible");
        }
        // Sweep every possible alignment of the first byte, varying the final
        // page too. The largest interior span must leave both neighbors intact.
        for (size_t offset = 0; offset < page; ++offset) {
            const size_t bytes = threshold + offset;
            const auto span = llama_copied_weight_pages(offset + bytes, offset, bytes, page);
            if (span.begin % page || span.length % page ||
                span.begin < offset || span.begin - offset >= page ||
                span.length > bytes || span.begin + span.length > offset + bytes ||
                offset + bytes - (span.begin + span.length) >= page) {
                throw std::runtime_error("page range overlaps an adjacent tensor or misses a whole page");
            }
        }
        // The Vulkan output may use the same GGUF name but must not be
        // mistaken for the directly mapped input. Reject copied, misaligned,
        // out-of-file or overflowing addresses before forming any pointer.
        const uintptr_t base = page * 2;
        const size_t offset = page + 3;
        const size_t file_size = offset + threshold;
        const auto direct = llama_direct_weight_pages(file_size, offset, threshold, page, base, base + offset);
        if (direct.begin != 2 * page || direct.length != threshold - page ||
            llama_direct_weight_pages(file_size, offset, threshold, page, base, base + offset + 1).length ||
            llama_direct_weight_pages(file_size, offset, threshold, page, base, base - 1).length ||
            llama_direct_weight_pages(file_size, offset, threshold, page, base + 1, base + offset + 1).length ||
            llama_direct_weight_pages(file_size - 1, offset, threshold, page, base, base + offset).length ||
            llama_direct_weight_pages(file_size, offset, threshold, 0, base, base + offset).length ||
            llama_direct_weight_pages(file_size, offset, threshold, page, 0, offset).length ||
            llama_direct_weight_pages(limit, 0, threshold, page, UINTPTR_MAX - page + 1, UINTPTR_MAX - page + 1).length) {
            throw std::runtime_error("invalid directly mapped embedding page range");
        }
        const auto last = llama_copied_weight_pages(limit, limit - threshold, threshold, page);
        if (last.begin != limit - threshold + 1 || last.length != threshold - page ||
            llama_copied_weight_pages(limit, limit - threshold + 1, threshold, page).length ||
            llama_copied_weight_pages(threshold, 1, threshold, page).length ||
            llama_copied_weight_pages(threshold, threshold + 1, threshold, page).length ||
            llama_copied_weight_pages(threshold, 0, threshold - 1, page).length ||
            llama_copied_weight_pages(threshold, 0, threshold, 0).length) {
            throw std::runtime_error("invalid or overflowing page range");
        }
    }
}
