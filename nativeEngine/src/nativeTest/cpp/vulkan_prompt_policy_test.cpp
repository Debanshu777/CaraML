// Exercise the Android Vulkan capture policy using GGML graph metadata only.
#include "ggml-backend-impl.h"
#include "ggml-vulkan/caraml-vk-prompt.h"

#include <cstdio>

int main() {
    ggml_context * ctx = ggml_init({ 1024 * 1024, nullptr, true });
    if (!ctx) return 1;

    ggml_backend_buffer weights{};
    weights.usage = GGML_BACKEND_BUFFER_USAGE_WEIGHTS;
    ggml_tensor * weight = ggml_new_tensor_2d(ctx, GGML_TYPE_F32, 32, 16);
    weight->buffer = &weights;
    auto project = [&](int columns) {
        return ggml_mul_mat(ctx, weight, ggml_new_tensor_2d(ctx, GGML_TYPE_F32, 32, columns));
    };
    auto write_rows = [&](int columns, ggml_type index_type) {
        ggml_tensor * kv = ggml_new_tensor_2d(ctx, GGML_TYPE_F16, 16, 256);
        ggml_tensor * input = ggml_new_tensor_2d(ctx, GGML_TYPE_F32, 16, columns);
        return ggml_set_rows(ctx, kv, input, ggml_new_tensor_1d(ctx, index_type, columns));
    };
    auto graph = [&](ggml_tensor * first, ggml_tensor * second = nullptr) {
        ggml_cgraph * result = ggml_new_graph_custom(ctx, 32, false);
        ggml_build_forward_expand(result, first);
        if (second) ggml_build_forward_expand(result, second);
        return result;
    };

    constexpr uint32_t arm = 0x13b5;
    constexpr uint32_t g715 = 0xb8a20000;
    auto skip = [&](ggml_cgraph * g) { return caraml_vk_skip_prompt_capture(arm, g715, g); };
    ggml_tensor * projection = project(8);
    ggml_tensor * update = write_rows(8, GGML_TYPE_I64);
    ggml_cgraph * prompt = graph(projection, update);
    int failures = 0;
    auto check = [&](bool ok, const char * name) {
        if (!ok) {
            std::fprintf(stderr, "Vulkan capture policy failed for %s\n", name);
            ++failures;
        }
    };
    check(skip(prompt), "multi-token prompt");
    check(skip(graph(update, projection)), "permuted graph");
    check(!caraml_vk_skip_prompt_capture(0, g715, prompt), "other vendor");
    check(!caraml_vk_skip_prompt_capture(arm, 0, prompt), "other device");
    check(!skip(graph(project(1), write_rows(1, GGML_TYPE_I64))), "decode");
    check(!skip(graph(projection)), "batched projection without KV writes");
    check(!skip(graph(update)), "KV writes without projection");
    check(!skip(graph(projection, write_rows(8, GGML_TYPE_I32))), "non-KV indices");
    check(!skip(graph(projection, write_rows(4, GGML_TYPE_I64))), "different row count");
    weights.usage = GGML_BACKEND_BUFFER_USAGE_COMPUTE;
    check(!skip(prompt), "attention products over runtime buffers");
    weight->buffer = nullptr;
    check(!skip(prompt), "unknown weight buffer");
    ggml_free(ctx);
    return failures != 0;
}
