cmake_minimum_required(VERSION 3.22.1)
project(llama_runner_desktop VERSION 1.0.0 LANGUAGES C CXX)

if(MSVC)
    # Host JVMs may preload an older MSVC runtime; use its mutex initialization path.
    # Apply before subdirectories so engine dependencies use the same compatibility mode.
    # https://github.com/microsoft/STL/issues/4730
    add_compile_definitions($<$<COMPILE_LANGUAGE:CXX>:_DISABLE_CONSTEXPR_MUTEX_CONSTRUCTOR>)
endif()

set(CMAKE_POSITION_INDEPENDENT_CODE ON)

include(CTest)

add_subdirectory("${CMAKE_CURRENT_LIST_DIR}/../../artifactFs/cpp" artifact-fs-build)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

option(CARAML_ENABLE_LLAMA "Build the llama inference engine" ON)
option(CARAML_ENABLE_DIFFUSION "Build the diffusion inference engine" ON)

set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

set(CARAML_NATIVE_BACKEND "cpu" CACHE STRING "Desktop backend profile: cpu, metal, or vulkan")
set_property(CACHE CARAML_NATIVE_BACKEND PROPERTY STRINGS cpu metal vulkan)
set(GGML_METAL OFF CACHE BOOL "" FORCE)
set(GGML_VULKAN OFF CACHE BOOL "" FORCE)
set(SD_METAL OFF CACHE BOOL "" FORCE)
set(SD_VULKAN OFF CACHE BOOL "" FORCE)
if(CARAML_NATIVE_BACKEND STREQUAL "metal")
    if(NOT APPLE)
        message(FATAL_ERROR "The metal profile is supported only on Apple desktop")
    endif()
    set(GGML_METAL ON CACHE BOOL "" FORCE)
    set(SD_METAL ON CACHE BOOL "" FORCE)
elseif(CARAML_NATIVE_BACKEND STREQUAL "vulkan")
    if(APPLE)
        message(FATAL_ERROR "Choose cpu or metal for Apple desktop")
    endif()
    if(NOT DEFINED ENV{VULKAN_SDK} AND NOT DEFINED ENV{VK_SDK_PATH} AND
       NOT EXISTS "/usr/include/vulkan/vulkan.hpp" AND NOT EXISTS "/usr/local/include/vulkan/vulkan.hpp")
        message(FATAL_ERROR "The selected Vulkan profile requires an installed Vulkan SDK")
    endif()
    set(GGML_VULKAN ON CACHE BOOL "" FORCE)
    set(SD_VULKAN ON CACHE BOOL "" FORCE)
elseif(NOT CARAML_NATIVE_BACKEND STREQUAL "cpu")
    message(FATAL_ERROR "Desktop CARAML_NATIVE_BACKEND must be cpu, metal, or vulkan")
endif()

include("${CMAKE_CURRENT_LIST_DIR}/../../commonCpp/GgmlUnified.cmake")
caraml_lock_native_profile()
include("${CMAKE_CURRENT_LIST_DIR}/../../../../plugin-llama/src/commonCpp/LlamaRunnerCommon.cmake")

function(caraml_assert_patched_source_contains source_path expected failure_message)
    file(READ "${source_path}" _caraml_source)
    string(FIND "${_caraml_source}" "${expected}" _caraml_match)
    if(_caraml_match EQUAL -1)
        message(FATAL_ERROR "${failure_message}")
    endif()
endfunction()

caraml_assert_patched_source_contains(
    "${LLAMA_SRC}/ggml/src/ggml-metal/ggml-metal-device.m"
    "ggml_metal_compile_options_set_lang(options, props->has_tensor, props->has_bfloat)"
    "CaraML Metal language safety patch is missing"
)
caraml_assert_patched_source_contains(
    "${LLAMA_SRC}/ggml/src/ggml-vulkan/ggml-vulkan.cpp"
    "op->src[0]->type == GGML_TYPE_F32 && op->type == GGML_TYPE_F32"
    "CaraML Vulkan F32 admission patch is missing"
)
caraml_assert_patched_source_contains(
    "${LLAMA_SRC}/common/fit.cpp"
    "common_fit_log_scope log_scope(log_level);"
    "Upstream fit-probe logging guard is missing"
)
caraml_assert_patched_source_contains(
    "${LLAMA_SRC}/common/fit.cpp"
    "common_fit_loaded resources;"
    "CaraML fit-probe cleanup patch is missing"
)

set(JNI_INCLUDE_DIRS "")
if(DEFINED ENV{JAVA_HOME})
    set(JAVA_HOME "$ENV{JAVA_HOME}")
    set(_jni_include "${JAVA_HOME}/include")
    if(EXISTS "${_jni_include}/jni.h")
        list(APPEND JNI_INCLUDE_DIRS "${_jni_include}")
        if(APPLE AND EXISTS "${_jni_include}/darwin/jni_md.h")
            list(APPEND JNI_INCLUDE_DIRS "${_jni_include}/darwin")
        elseif(UNIX AND NOT APPLE AND EXISTS "${_jni_include}/linux/jni_md.h")
            list(APPEND JNI_INCLUDE_DIRS "${_jni_include}/linux")
        elseif(WIN32 AND EXISTS "${_jni_include}/win32/jni_md.h")
            list(APPEND JNI_INCLUDE_DIRS "${_jni_include}/win32")
        endif()
        message(STATUS "JNI includes from JAVA_HOME: ${JNI_INCLUDE_DIRS}")
    endif()
endif()
if(JNI_INCLUDE_DIRS STREQUAL "")
    message(FATAL_ERROR
        "JNI headers not found. Set JAVA_HOME to your JDK root.\n"
        "Ensure it points to a JDK (not JRE) with include/jni.h"
    )
endif()

find_package(Threads REQUIRED)

if(CARAML_ENABLE_LLAMA)
add_library(
    llama_runner
    SHARED
    ${LLAMA_RUNNER_CORE_SOURCES}
    ${LLAMA_RUNNER_JNI_SOURCE}
)

target_include_directories(llama_runner PRIVATE
    ${LLAMA_RUNNER_INCLUDE_DIRS}
    ${JNI_INCLUDE_DIRS}
    "${CMAKE_CURRENT_LIST_DIR}/../../commonCpp"
)

target_link_libraries(llama_runner
    PRIVATE
    llama
    llama-common
)

set_target_properties(llama_runner PROPERTIES OUTPUT_NAME "llama_runner")

if(CMAKE_BUILD_TYPE MATCHES Release)
    target_compile_options(llama_runner PRIVATE -O3)
endif()

add_executable(
    llama_runner_hardening_test
    ${LLAMA_RUNNER_CORE_SOURCES}
    "${CMAKE_CURRENT_LIST_DIR}/../../../../plugin-llama/src/nativeTest/cpp/llama_runner_hardening_test.cpp"
)
target_include_directories(llama_runner_hardening_test PRIVATE ${LLAMA_RUNNER_INCLUDE_DIRS})
target_link_libraries(llama_runner_hardening_test PRIVATE llama llama-common Threads::Threads)

add_executable(llama_chat_history_test
    "${CMAKE_CURRENT_LIST_DIR}/../../../../plugin-llama/src/nativeTest/cpp/llama_chat_history_test.cpp")
target_include_directories(llama_chat_history_test PRIVATE ${LLAMA_RUNNER_INCLUDE_DIRS})
add_executable(llama_stream_finalization_test
    "${CMAKE_CURRENT_LIST_DIR}/../../../../plugin-llama/src/nativeTest/cpp/llama_stream_finalization_test.cpp")
target_include_directories(llama_stream_finalization_test PRIVATE ${LLAMA_RUNNER_INCLUDE_DIRS})
target_compile_definitions(llama_stream_finalization_test PRIVATE
    CARAML_TEST_TEMPLATE_DIR="${CMAKE_CURRENT_LIST_DIR}/../../../../libraries/llama.cpp/models/templates")
target_link_libraries(llama_stream_finalization_test PRIVATE llama llama-common Threads::Threads)
add_executable(llama_fit_memory_test
    "${CMAKE_CURRENT_LIST_DIR}/../../../../plugin-llama/src/nativeTest/cpp/llama_fit_memory_test.cpp")
target_include_directories(llama_fit_memory_test PRIVATE ${LLAMA_RUNNER_INCLUDE_DIRS})
target_link_libraries(llama_fit_memory_test PRIVATE ggml-base)
enable_testing()
add_test(NAME llama_runner_hardening_test COMMAND llama_runner_hardening_test)
add_test(NAME llama_chat_history_test COMMAND llama_chat_history_test)
add_test(NAME llama_stream_finalization_test COMMAND llama_stream_finalization_test)
add_test(NAME llama_fit_memory_test COMMAND llama_fit_memory_test)

add_executable(llama_vulkan_prompt_policy_test
    "${CMAKE_CURRENT_LIST_DIR}/../../nativeTest/cpp/vulkan_prompt_policy_test.cpp")
target_link_libraries(llama_vulkan_prompt_policy_test PRIVATE ggml-base)
target_include_directories(llama_vulkan_prompt_policy_test PRIVATE $<TARGET_PROPERTY:ggml-base,INCLUDE_DIRECTORIES>)
target_compile_definitions(llama_vulkan_prompt_policy_test PRIVATE $<TARGET_PROPERTY:ggml-base,COMPILE_DEFINITIONS>)
add_test(NAME llama_vulkan_prompt_policy_test COMMAND llama_vulkan_prompt_policy_test)

if(CMAKE_SYSTEM_NAME MATCHES "^(Darwin|Linux)$")
    # Test the same POSIX file cache Android uses without loading a Vulkan driver.
    add_executable(llama_vulkan_shader_cache_test
        "${CMAKE_CURRENT_LIST_DIR}/../../nativeTest/cpp/vulkan_shader_cache_test.cpp"
        "${LLAMA_SRC}/vendor/hash/sha256/sha256.c")
    target_include_directories(llama_vulkan_shader_cache_test PRIVATE
        "${LLAMA_SRC}/ggml/src/ggml-vulkan" "${LLAMA_SRC}/vendor/hash")
    target_compile_options(llama_vulkan_shader_cache_test PRIVATE -UNDEBUG)
    add_test(NAME llama_vulkan_shader_cache_test COMMAND llama_vulkan_shader_cache_test)

    # The fixture instruments the patched backend in its own translation unit.
    # Use the same include paths and ABI definitions as the static GGML archive.
    add_executable(llama_demand_zero_kv_test
        "${CMAKE_CURRENT_LIST_DIR}/../../nativeTest/cpp/demand_zero_kv_test.cpp")
    target_link_libraries(llama_demand_zero_kv_test PRIVATE ggml-base)
    target_include_directories(llama_demand_zero_kv_test PRIVATE $<TARGET_PROPERTY:ggml-base,INCLUDE_DIRECTORIES>)
    target_compile_definitions(llama_demand_zero_kv_test PRIVATE $<TARGET_PROPERTY:ggml-base,COMPILE_DEFINITIONS>)
    target_compile_options(llama_demand_zero_kv_test PRIVATE -UNDEBUG)
    add_test(NAME llama_demand_zero_kv_test COMMAND llama_demand_zero_kv_test)
endif()

add_executable(jni_utf8_test
    "${CMAKE_CURRENT_LIST_DIR}/../../nativeTest/cpp/jni_utf8_test.cpp")
target_include_directories(jni_utf8_test PRIVATE
    "${CMAKE_CURRENT_LIST_DIR}/../../commonCpp"
    ${JNI_INCLUDE_DIRS}
)
add_test(NAME jni_utf8_test COMMAND jni_utf8_test)
endif()

# --- diffusion_runner (stable-diffusion.cpp wrapper) ---
include("${CMAKE_CURRENT_LIST_DIR}/../../../../plugin-diffusion/src/commonCpp/DiffusionRunnerCommon.cmake")

if(CARAML_ENABLE_DIFFUSION)
add_library(
    diffusion_runner
    SHARED
    ${DIFFUSION_RUNNER_CORE_SOURCES}
    ${DIFFUSION_RUNNER_JNI_SOURCE}
)

target_include_directories(diffusion_runner PRIVATE
    ${DIFFUSION_RUNNER_INCLUDE_DIRS}
    ${JNI_INCLUDE_DIRS}
    "${CMAKE_CURRENT_LIST_DIR}/../../commonCpp"
)

target_link_libraries(diffusion_runner PRIVATE stable-diffusion)

# ggml-vulkan.h needed for ggml_backend_vk_get_device_count() in diffusion_runner_core.cpp
if(SD_VULKAN)
    target_include_directories(diffusion_runner PRIVATE "${LLAMA_SRC}/ggml/include")
endif()
# Link ggml-vulkan into diffusion_runner when Vulkan is enabled.
if(SD_VULKAN AND TARGET ggml-vulkan)
    target_link_libraries(diffusion_runner PRIVATE ggml-vulkan)
    target_compile_definitions(diffusion_runner PRIVATE SD_USE_VULKAN)
    add_dependencies(diffusion_runner ggml-vulkan)
    message(STATUS "diffusion_runner: linked ggml-vulkan for GPU-accelerated image generation")
endif()
set_target_properties(diffusion_runner PROPERTIES OUTPUT_NAME "diffusion_runner")

if(CMAKE_BUILD_TYPE MATCHES Release)
    target_compile_options(diffusion_runner PRIVATE -O3)
endif()

foreach(_diffusion_test IN ITEMS
        diffusion_bundled_components_test
        diffusion_runtime_backend_test
        diffusion_segmented_compute_test
        diffusion_sampling_progress_test
        diffusion_context_publication_test)
    add_executable(
        ${_diffusion_test}
        "${CMAKE_CURRENT_LIST_DIR}/../../../../plugin-diffusion/src/nativeTest/cpp/${_diffusion_test}.cpp"
    )
    target_include_directories(${_diffusion_test} PRIVATE
        ${DIFFUSION_RUNNER_INCLUDE_DIRS}
        "${SD_SRC}/src"
        "${LLAMA_SRC}/ggml/include"
    )
    add_test(NAME ${_diffusion_test} COMMAND ${_diffusion_test})
endforeach()

target_sources(diffusion_runtime_backend_test PRIVATE ${DIFFUSION_RUNNER_CORE_SOURCES})
target_compile_definitions(diffusion_runtime_backend_test PRIVATE CARAML_DIFFUSION_NATIVE_TESTING)
target_link_libraries(diffusion_runtime_backend_test PRIVATE stable-diffusion Threads::Threads)

target_sources(diffusion_segmented_compute_test PRIVATE ${DIFFUSION_RUNNER_CORE_SOURCES})
target_compile_definitions(diffusion_segmented_compute_test PRIVATE CARAML_DIFFUSION_NATIVE_TESTING)
target_link_libraries(diffusion_segmented_compute_test PRIVATE stable-diffusion Threads::Threads)

add_executable(
    diffusion_max_vram_test
    "${CMAKE_CURRENT_LIST_DIR}/../../../../plugin-diffusion/src/nativeTest/cpp/diffusion_max_vram_test.cpp"
)
target_include_directories(diffusion_max_vram_test PRIVATE
    ${DIFFUSION_RUNNER_INCLUDE_DIRS}
    "${SD_SRC}/src"
    "${LLAMA_SRC}/ggml/include"
)
target_link_libraries(diffusion_max_vram_test PRIVATE stable-diffusion Threads::Threads)
add_test(NAME diffusion_max_vram_test COMMAND diffusion_max_vram_test)
endif()

# Export only runtime libraries from the selected profile, including dlopen-only
# GGML backends. CMake resolves multi-config output locations (e.g. Release/*.dll)
# and rewrites install RPATHs, so packaged apps never depend on the build tree.
function(caraml_install_desktop_runtimes directory)
    get_property(_targets DIRECTORY "${directory}" PROPERTY BUILDSYSTEM_TARGETS)
    foreach(_target IN LISTS _targets)
        get_target_property(_type "${_target}" TYPE)
        if(_type STREQUAL "SHARED_LIBRARY" OR _type STREQUAL "MODULE_LIBRARY")
            if(APPLE)
                set_target_properties("${_target}" PROPERTIES INSTALL_RPATH "@loader_path")
            elseif(UNIX)
                set_target_properties("${_target}" PROPERTIES INSTALL_RPATH "$ORIGIN")
            endif()
            install(TARGETS "${_target}"
                LIBRARY DESTINATION . COMPONENT caraml-runtime
                RUNTIME DESTINATION . COMPONENT caraml-runtime)
        endif()
    endforeach()
    get_property(_directories DIRECTORY "${directory}" PROPERTY SUBDIRECTORIES)
    foreach(_directory IN LISTS _directories)
        caraml_install_desktop_runtimes("${_directory}")
    endforeach()
endfunction()
caraml_install_desktop_runtimes("${CMAKE_CURRENT_SOURCE_DIR}")
