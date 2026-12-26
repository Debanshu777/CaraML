cmake_minimum_required(VERSION 3.22)
project(caraml_repack_regression LANGUAGES CXX)

# Standalone host test. The generator emits the pinned and patched functions together.
enable_testing()
option(CARAML_REPACK_SANITIZE "Check repacking with ASan and UBSan" OFF)
add_executable(cpu_repack_equivalence_test "${CMAKE_CURRENT_BINARY_DIR}/equivalence.cpp")
target_compile_features(cpu_repack_equivalence_test PRIVATE cxx_std_17)
target_include_directories(cpu_repack_equivalence_test SYSTEM PRIVATE
    "${GGML_SOURCE}/src/ggml-cpu" "${GGML_SOURCE}/src" "${GGML_SOURCE}/include")
# The harness invokes the repackers and compares all bytes inside assertions.
target_compile_options(cpu_repack_equivalence_test PRIVATE -O2 -Wall -Wextra -Werror -UNDEBUG)
if(CARAML_REPACK_SANITIZE)
    target_compile_options(cpu_repack_equivalence_test PRIVATE -fsanitize=address,undefined -fno-omit-frame-pointer)
    target_link_options(cpu_repack_equivalence_test PRIVATE -fsanitize=address,undefined)
endif()
add_test(NAME cpu_repack_equivalence COMMAND cpu_repack_equivalence_test)
set_tests_properties(cpu_repack_equivalence PROPERTIES PASS_REGULAR_EXPRESSION "PASS: 6532 byte-identical")
