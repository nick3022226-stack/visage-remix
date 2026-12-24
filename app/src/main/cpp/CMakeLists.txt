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
