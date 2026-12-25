// Run with :nativeEngine:testLlamaRunnerNativeDesktop on macOS or Linux.
// Only this translation unit intercepts the patched backend's allocation and
// release. The double-failure case intentionally logs an allocation error.
#include <algorithm>
#include <cassert>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <new>
#include <sys/mman.h>
#include <unordered_map>
#include <vector>

#include "ggml-backend-impl.h"
#include "ggml-impl.h"

#ifdef NDEBUG
#error This test must be built with assertions enabled.
#endif

namespace {
enum class Fault { none, mapping, both, metadata, heap_metadata };
Fault fault;
void * owned;
size_t owned_size;
int attempts, maps, unmaps, allocations, frees;
bool throw_next_new;

void * test_map(void * addr, size_t size, int prot, int flags, int fd, off_t offset) {
    ++attempts;
    assert(addr == nullptr && size > 0 && fd == -1 && offset == 0);
    assert(prot == (PROT_READ | PROT_WRITE) && flags == (MAP_PRIVATE | MAP_ANONYMOUS));
    if (fault == Fault::mapping || fault == Fault::both || fault == Fault::heap_metadata) return MAP_FAILED;
    assert(!owned);
    owned = mmap(addr, size, prot, flags, fd, offset);
    assert(owned != MAP_FAILED);
    ++maps;
    owned_size = size;
    throw_next_new = fault == Fault::metadata;
    return owned;
}

int test_unmap(void * addr, size_t size) {
    assert(addr && addr == owned && size == owned_size);
    const int result = munmap(addr, size);
    assert(result == 0);
    ++unmaps;
    owned = nullptr;
    return result;
}

void * test_alloc(size_t size) {
    if (fault == Fault::both) return nullptr;
    assert(!owned);
    ++allocations;
    owned = ggml_aligned_malloc(size);
    assert(owned);
    owned_size = size;
    throw_next_new = fault == Fault::heap_metadata;
    // A fresh heap allocation might already read as zero. Poison it to make
    // the explicit fallback clear observable, including every padding byte.
    return std::memset(owned, 0xa5, size);
}

void test_free(void * addr, size_t size) {
    assert(addr && addr == owned && size == owned_size);
    ++frees;
    owned = nullptr;
    ggml_aligned_free(addr, size);
}
} // namespace

// Trigger only the descriptor allocation immediately after a successful mapping or fallback.
void * operator new(std::size_t size) {
    if (throw_next_new) {
        throw_next_new = false;
        throw std::bad_alloc();
    }
    if (void * ptr = std::malloc(size ? size : 1)) return ptr;
    throw std::bad_alloc();
}
void operator delete(void * ptr) noexcept { std::free(ptr); }
void operator delete(void * ptr, std::size_t) noexcept { std::free(ptr); }

#ifndef __ANDROID__
// Exercise the Android-only path on POSIX hosts using native mmap/munmap.
#define __ANDROID__ 1
#define CARAML_HOST_PROBE
#endif
#define mmap test_map
#define munmap test_unmap
#define ggml_aligned_malloc test_alloc
#define ggml_aligned_free test_free
#include "ggml-backend.cpp"
#undef ggml_aligned_free
#undef ggml_aligned_malloc
#undef munmap
#undef mmap
#ifdef CARAML_HOST_PROBE
#undef __ANDROID__
#endif

static void check_allocation(Fault mode) {
    fault = mode;
    attempts = maps = unmaps = allocations = frees = 0;
    ggml_context * ctx = ggml_init({8 * ggml_tensor_overhead(), nullptr, true});
    assert(ctx);
    auto cpu = ggml_backend_cpu_buffer_type();
    auto allocator = cpu->iface.alloc_buffer;
    // Empty contexts must not create a dummy buffer with a stack-local type.
    assert(!ggml_backend_alloc_zeroed_cpu_tensors(ctx) && attempts == 0);
    auto k = ggml_new_tensor_1d(ctx, GGML_TYPE_F16, 8193);
    auto v = ggml_new_tensor_1d(ctx, GGML_TYPE_F16, 4111);
    auto view = ggml_view_1d(ctx, k, 16, 32);
    const size_t size = ggml_backend_alloc_ctx_tensors_from_buft_size(ctx, cpu);
    assert(size > ggml_nbytes(k) + ggml_nbytes(v));
    ggml_backend_buffer_t buffer = nullptr;
    try {
        buffer = ggml_backend_alloc_zeroed_cpu_tensors(ctx);
        assert(mode != Fault::metadata && mode != Fault::heap_metadata);
    } catch (const std::bad_alloc &) {
        assert((mode == Fault::metadata && maps == 1 && unmaps == 1) ||
               (mode == Fault::heap_metadata && allocations == 1 && frees == 1));
    }
    assert(attempts == 1 && cpu->iface.alloc_buffer == allocator);
    if (mode == Fault::both || mode == Fault::metadata || mode == Fault::heap_metadata) {
        assert(!buffer && !k->data && !v->data && !owned);
    } else {
        assert(buffer && ggml_backend_buffer_get_type(buffer) == cpu);
        assert(ggml_backend_buffer_is_host(buffer) && ggml_backend_buffer_get_size(buffer) == size);
        auto base = static_cast<uint8_t *>(ggml_backend_buffer_get_base(buffer));
        assert(base == owned && size == owned_size);
        assert(k->buffer == buffer && v->buffer == buffer && view->buffer == buffer);
        assert(reinterpret_cast<uintptr_t>(base) % ggml_backend_buft_get_alignment(cpu) == 0);
        assert(std::all_of(base, base + size, [](uint8_t byte) { return byte == 0; }));
        uint32_t value = 0x12345678, actual = 0;
        ggml_backend_tensor_set(view, &value, 0, sizeof(value));
        ggml_backend_tensor_get(k, &actual, 32, sizeof(actual));
        assert(actual == value);
        ggml_backend_buffer_clear(buffer, 0);
        assert(std::all_of(base, base + size, [](uint8_t byte) { return byte == 0; }));
        ggml_backend_buffer_free(buffer);
        assert(!owned && maps == unmaps && allocations == frees);
        assert(mode == Fault::none ? (maps == 1 && frees == 0) : (maps == 0 && frees == 1));
    }
    ggml_free(ctx);
}

int main() {
    for (auto mode : {Fault::none, Fault::mapping, Fault::both, Fault::metadata, Fault::heap_metadata}) check_allocation(mode);
    std::puts("PASS: CPU KV zeroing, padding, views, type identity, fallback and ownership");
}
