cmake_minimum_required(VERSION 3.31.6)

project("visage_llm" VERSION 1.0.0 LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(DEFINED ANDROID_ABI)
    message(STATUS "Visage native ABI: ${ANDROID_ABI}")
    if(ANDROID_ABI STREQUAL "arm64-v8a")
        set(GGML_SYSTEM_ARCH "ARM")
        set(GGML_CPU_KLEIDIAI ON)
        set(GGML_OPENMP ON)
    elseif(ANDROID_ABI STREQUAL "x86_64")
        set(GGML_SYSTEM_ARCH "x86")
        set(GGML_CPU_KLEIDIAI OFF)
        set(GGML_OPENMP OFF)
    else()
        message(FATAL_ERROR "Unsupported ABI: ${ANDROID_ABI}")
    endif()
endif()

set(LLAMA_SRC ${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/llama.cpp)
if(NOT EXISTS ${LLAMA_SRC}/CMakeLists.txt)
    message(FATAL_ERROR "llama.cpp is missing. Run scripts/setup_llama.sh first.")
endif()

# Build only what Visage needs: llama + common + mtmd, statically linked into one library.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_MTMD ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON ON CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(MTMD_VIDEO OFF CACHE BOOL "" FORCE)
set(LLAMA_SUBPROCESS OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP ${GGML_OPENMP} CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI ${GGML_CPU_KLEIDIAI} CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)

if(ANDROID)
    set(GGML_SYSTEM_ARCH ${GGML_SYSTEM_ARCH} CACHE STRING "" FORCE)
    set(GGML_CPU_ALL_VARIANTS OFF CACHE BOOL "" FORCE)
endif()

add_subdirectory(${LLAMA_SRC} build-llama EXCLUDE_FROM_ALL)

set(VISAGE_INCLUDE_DIRS
    ${LLAMA_SRC}
    ${LLAMA_SRC}/common
    ${LLAMA_SRC}/include
    ${LLAMA_SRC}/ggml/include
    ${LLAMA_SRC}/ggml/src
    ${LLAMA_SRC}/tools/mtmd
    ${LLAMA_SRC}/tools/mtmd/models)

if(ANDROID)
    # codec.cpp has its own incompatible ggml and llama.cpp versions. Build it in
    # an external CMake tree; never add its CMake project beside Visage's llama.cpp.
    include(ExternalProject)
    set(CODEC_SRC ${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/codec.cpp)
    if(NOT EXISTS ${CODEC_SRC}/common/tts_runner.h)
        message(FATAL_ERROR "codec.cpp is missing. Run scripts/setup_codec.sh first.")
    endif()

    set(CODEC_BUILD_DIR ${CMAKE_CURRENT_BINARY_DIR}/codec-android)
    set(CODEC_LIB_DIR ${CODEC_BUILD_DIR}/lib)
    set(CODEC_BACKBONE_LIB ${CODEC_BUILD_DIR}/ttsbackbone/libttsbackbone.so)
    set(CODEC_TTS_RUNNER_A ${CODEC_LIB_DIR}/libcodec_tts_runner.a)
    set(CODEC_COMMON_A ${CODEC_LIB_DIR}/libcodec_common.a)
    set(CODEC_A ${CODEC_LIB_DIR}/libcodec.a)
    set(CODEC_UTILS_A ${CODEC_LIB_DIR}/libcodec_utils.a)
    set(CODEC_GGML_BASE_SO ${CODEC_LIB_DIR}/libggml-base.so)
    set(CODEC_GGML_CPU_SO ${CODEC_LIB_DIR}/libggml-cpu.so)
    set(CODEC_GGML_SO ${CODEC_LIB_DIR}/libggml.so)

    ExternalProject_Add(codec_tts_android
        SOURCE_DIR ${CODEC_SRC}
        BINARY_DIR ${CODEC_BUILD_DIR}
        UPDATE_COMMAND ""
        INSTALL_COMMAND ""
        CMAKE_ARGS
            -DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE}
            -DCMAKE_MAKE_PROGRAM=${CMAKE_MAKE_PROGRAM}
            -DANDROID_ABI=${ANDROID_ABI}
            -DANDROID_PLATFORM=${ANDROID_PLATFORM}
            -DANDROID_NDK=${ANDROID_NDK}
            -DANDROID_STL=${ANDROID_STL}
            -DCMAKE_BUILD_TYPE=Release
            -DCMAKE_POSITION_INDEPENDENT_CODE=ON
            -DCMAKE_ARCHIVE_OUTPUT_DIRECTORY=${CODEC_LIB_DIR}
            -DCMAKE_LIBRARY_OUTPUT_DIRECTORY=${CODEC_LIB_DIR}
            -DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384
            -DBUILD_SHARED_LIBS=ON
            -DCODEC_BUILD_TTS_CLI=ON
            -DCODEC_TTS_BACKBONE=ON
            -DCODEC_TTS_SERVER=OFF
            -DCODEC_TTS_ESPEAK=OFF
            -DGGML_BACKEND_DL=OFF
            -DGGML_NATIVE=OFF
            -DGGML_CPU_ALL_VARIANTS=OFF
            -DGGML_CPU_ARM_ARCH=armv8-a
            -DGGML_OPENMP=OFF
            -DGGML_CPU_KLEIDIAI=OFF
            -DGGML_CUDA=OFF
            -DGGML_HIP=OFF
            -DGGML_VULKAN=OFF
            -DGGML_OPENCL=OFF
            -DGGML_BLAS=OFF
            -DGGML_SYCL=OFF
            -DGGML_METAL=OFF
            -DGGML_RPC=OFF
        BUILD_COMMAND ${CMAKE_COMMAND} --build <BINARY_DIR> --target codec_tts_runner --config Release --parallel 2
        BUILD_BYPRODUCTS
            ${CODEC_TTS_RUNNER_A}
            ${CODEC_COMMON_A}
            ${CODEC_A}
            ${CODEC_UTILS_A}
            ${CODEC_GGML_BASE_SO}
            ${CODEC_GGML_CPU_SO}
            ${CODEC_GGML_SO}
            ${CODEC_BACKBONE_LIB})

    add_library(codec_tts_runner STATIC IMPORTED GLOBAL)
    set_target_properties(codec_tts_runner PROPERTIES IMPORTED_LOCATION ${CODEC_TTS_RUNNER_A})
    add_library(codec_common STATIC IMPORTED GLOBAL)
    set_target_properties(codec_common PROPERTIES IMPORTED_LOCATION ${CODEC_COMMON_A})
    add_library(codec_core STATIC IMPORTED GLOBAL)
    set_target_properties(codec_core PROPERTIES IMPORTED_LOCATION ${CODEC_A})
    add_library(codec_utils STATIC IMPORTED GLOBAL)
    set_target_properties(codec_utils PROPERTIES IMPORTED_LOCATION ${CODEC_UTILS_A})
    add_library(codec_ggml SHARED IMPORTED GLOBAL)
    set_target_properties(codec_ggml PROPERTIES IMPORTED_LOCATION ${CODEC_GGML_SO})
    add_library(codec_ggml_base SHARED IMPORTED GLOBAL)
    set_target_properties(codec_ggml_base PROPERTIES IMPORTED_LOCATION ${CODEC_GGML_BASE_SO})
    add_library(codec_ggml_cpu SHARED IMPORTED GLOBAL)
    set_target_properties(codec_ggml_cpu PROPERTIES IMPORTED_LOCATION ${CODEC_GGML_CPU_SO})
    add_library(codec_tts_backbone SHARED IMPORTED GLOBAL)
    set_target_properties(codec_tts_backbone PROPERTIES IMPORTED_LOCATION ${CODEC_BACKBONE_LIB})

    add_library(visage_chatterbox SHARED chatterbox_bridge.cpp)
    add_dependencies(visage_chatterbox codec_tts_android)
    target_include_directories(visage_chatterbox PRIVATE
        ${CODEC_SRC}/common
        ${CODEC_SRC}/include
        ${CODEC_SRC}/ggml/include)
    target_link_libraries(visage_chatterbox PRIVATE
        codec_tts_runner
        codec_common
        codec_core
        codec_utils
        codec_ggml
        codec_ggml_base
        codec_ggml_cpu
        codec_tts_backbone
        log
        android)
    target_compile_options(visage_chatterbox PRIVATE -O3 -fvisibility=hidden -ffunction-sections -fdata-sections)
    target_link_options(visage_chatterbox PRIVATE
        "-Wl,-z,max-page-size=16384"
        "-Wl,--gc-sections"
        "-Wl,--exclude-libs,ALL")

    add_library(visage_llm SHARED
        engine_core.cpp
        jni_bridge.cpp)
    target_include_directories(visage_llm PRIVATE ${VISAGE_INCLUDE_DIRS})
    target_link_libraries(visage_llm PRIVATE
        llama
        mtmd
        llama-common
        android
        log)
    target_compile_options(visage_llm PRIVATE -O3 -fvisibility=hidden -ffunction-sections -fdata-sections)
    target_link_options(visage_llm PRIVATE
        "-Wl,-z,max-page-size=16384"
        "-Wl,--gc-sections"
        "-Wl,--exclude-libs,ALL")
else()
    # Host validation harness: `engine_test text|vision ...`
    add_executable(engine_test
        engine_core.cpp
        ${CMAKE_CURRENT_LIST_DIR}/../../../../tools/engine_test.cpp)
    target_include_directories(engine_test PRIVATE ${VISAGE_INCLUDE_DIRS})
    target_link_libraries(engine_test PRIVATE llama mtmd llama-common pthread dl)
endif()
