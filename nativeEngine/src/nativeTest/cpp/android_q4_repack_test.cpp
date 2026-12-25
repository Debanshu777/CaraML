// Run via android_q4_repack_test.py. The reference packer is compiled separately
// from the KleidiAI source that the Android build fetched.
#include "repack.h"
#include "kai/ukernels/matmul/pack/kai_rhs_pack_nxk_qsi4c32pscalef16_qsu4c32s16s0.h"

#include <algorithm>
#include <cassert>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <random>
#include <vector>

#undef GGML_ASSERT
#define GGML_ASSERT(expression) assert(expression)
extern "C" int64_t ggml_nrows(const ggml_tensor * t) {
    return t->ne[1] * t->ne[2] * t->ne[3];
}
#include "packers.inc"

static void check_pack(size_t n, size_t k, size_t nr, size_t kr, const std::vector<block_q4_0> & input) {
    const kai_rhs_pack_qs4cxs1s0_param params{1, 8};
    const size_t bytes = kai_get_rhs_packed_size_rhs_pack_nxk_qsi4c32pscalef16_qsu4c32s16s0(n, k, nr, kr, QK4_0);
    // Use misaligned destinations and compare both boundary sentinels too.
    constexpr size_t guard = 17;
    std::vector<uint8_t> expected(bytes + 2 * guard, 0xa5), actual(expected);
    const auto * data = reinterpret_cast<const uint8_t *>(input.data());
    kai_run_rhs_pack_nxk_qsi4c32pscalef16_qsu4c32s16s0(
        1, n, k, nr, kr, 2, QK4_0, data, nullptr, expected.data() + guard, 0, &params);
    for (bool enabled : {false, true}) {
        setenv("CARAML_Q4_REPACK", enabled ? "1" : "0", 1);
        unsetenv("CARAML_Q4_REPACK_HIT");
        std::fill(actual.begin() + guard, actual.end() - guard, 0);
        rhs_pack_fn12<kai_run_rhs_pack_nxk_qsi4c32pscalef16_qsu4c32s16s0>(
            1, n, k, nr, kr, 2, QK4_0, 0, data, nullptr, nullptr, actual.data() + guard, 0, &params);
        assert(expected == actual);
        const bool eligible = nr == 4 && n % 4 == 0;
        const char * hit = std::getenv("CARAML_Q4_REPACK_HIT");
        if (enabled && eligible) {
            assert(hit && std::strcmp(hit, kr == 16 ? "KLEIDIAI_4x8" : "KLEIDIAI_4x4") == 0);
        } else {
            assert(!hit);
        }
        if (!eligible) continue;
        unsetenv("CARAML_Q4_REPACK_HIT");
        std::vector<block_q4_0x4> output(input.size() / 4);
        ggml_tensor tensor{};
        tensor.type = GGML_TYPE_Q4_0;
        tensor.ne[0] = k;
        tensor.ne[1] = n;
        tensor.ne[2] = tensor.ne[3] = 1;
        tensor.data = output.data();
        assert((kr == 16 ? repack8 : repack4)(&tensor, data, bytes) == 0);
        assert(std::memcmp(tensor.data, expected.data() + guard, bytes) == 0);
        hit = std::getenv("CARAML_Q4_REPACK_HIT");
        if (enabled) {
            assert(hit && std::strcmp(hit, kr == 16 ? "CPU_REPACK_4x8" : "CPU_REPACK_4x4") == 0);
        } else {
            assert(!hit);
        }
    }
}

int main() {
    std::mt19937_64 random(0x514a);
    size_t cases = 0;
    for (int n : {1, 3, 4, 5, 7, 8, 12, 16, 32, 49}) {
        for (int k : {32, 64, 128, 224, 352, 1024}) {
            for (int pattern = 0; pattern < 20; ++pattern) {
                std::vector<block_q4_0> input(n * k / QK4_0);
                auto * data = reinterpret_cast<uint8_t *>(input.data());
                for (size_t i = 0; i < input.size() * sizeof(block_q4_0); ++i) {
                    data[i] = pattern == 0 ? 0 : pattern == 1 ? 255 : pattern == 2 ? i % 256 : random();
                }
                const auto original = input;
                for (int nr : {4, 8}) {
                    for (int kr : {8, 16}) {
                        check_pack(n, k, nr, kr, input);
                        ++cases;
                    }
                }
                assert(std::memcmp(input.data(), original.data(), input.size() * sizeof(block_q4_0)) == 0);
            }
        }
    }
    std::printf("PASS: %zu byte-identical Android Q4_0 packing cases including fallback layouts\n", cases);
}
