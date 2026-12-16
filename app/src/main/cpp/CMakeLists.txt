cmake_minimum_required(VERSION 3.22.1)
project(vinnet LANGUAGES C CXX)

file(GLOB LOCAL_RUST_TOOLCHAINS LIST_DIRECTORIES true "${CMAKE_CURRENT_SOURCE_DIR}/../../../../.soundly-rust/rustup/toolchains/stable-*/bin")
find_program(RUSTC rustc HINTS ${LOCAL_RUST_TOOLCHAINS} "$ENV{CARGO_HOME}/bin"
    "$ENV{USERPROFILE}/.cargo/bin" "$ENV{HOME}/.cargo/bin" NO_CMAKE_FIND_ROOT_PATH)

if(NOT RUSTC)
    message(FATAL_ERROR "Rust is required for vocal separation. Run setup-vocal-rust.ps1 or install rustc and the Android targets.")
endif()
message(STATUS "Found rustc: ${RUSTC}")
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(rust_target aarch64-linux-android)
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
    set(rust_target armv7-linux-androideabi)
else()
    message(FATAL_ERROR "Unsupported vocal ABI: ${ANDROID_ABI}")
endif()

set(source "${CMAKE_CURRENT_SOURCE_DIR}/vinnet.rs")
set(archive "${CMAKE_CURRENT_BINARY_DIR}/libvinnet_core.a")
add_custom_command(OUTPUT "${archive}"
    COMMAND "${RUSTC}" --edition=2021 --crate-name vinnet_core --crate-type staticlib
        --target "${rust_target}" -C opt-level=3 -C panic=abort -C relocation-model=pic
        "${source}" -o "${archive}"
    WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}"
    DEPENDS
        "${source}"
        "${CMAKE_CURRENT_SOURCE_DIR}/mdx_engine.rs"
        "${CMAKE_CURRENT_SOURCE_DIR}/mdx_fft.rs"
        "${CMAKE_CURRENT_SOURCE_DIR}/vocal_dsp.rs"
    VERBATIM)
add_custom_target(vinnet_rust DEPENDS "${archive}")

add_library(mnn_prebuilt SHARED IMPORTED)
set_target_properties(mnn_prebuilt PROPERTIES
    IMPORTED_LOCATION "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libMNN.so")

add_library(vinnet SHARED vinnet_jni.c mnn_bridge.cpp)
add_dependencies(vinnet vinnet_rust)
set_target_properties(vinnet PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED ON)
target_include_directories(vinnet PRIVATE mnn)
target_compile_options(vinnet PRIVATE -O3 -fvisibility=hidden)
target_link_libraries(vinnet PRIVATE "${archive}" mnn_prebuilt log dl m)
target_link_options(vinnet PRIVATE "-Wl,--exclude-libs,ALL" "-Wl,-z,max-page-size=16384")

set(dsp_source "${CMAKE_CURRENT_SOURCE_DIR}/audio_dsp.rs")
set(dsp_archive "${CMAKE_CURRENT_BINARY_DIR}/libsoundly_audio_dsp_core.a")
add_custom_command(OUTPUT "${dsp_archive}"
    COMMAND "${RUSTC}" --edition=2021 --crate-name soundly_audio_dsp_core --crate-type staticlib
        --target "${rust_target}" -C opt-level=3 -C panic=abort -C relocation-model=pic
        "${dsp_source}" -o "${dsp_archive}"
    WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}"
    DEPENDS
        "${dsp_source}"
        "${CMAKE_CURRENT_SOURCE_DIR}/crossmix_filters.rs"
        "${CMAKE_CURRENT_SOURCE_DIR}/crossmix_renderer.rs"
        "${CMAKE_CURRENT_SOURCE_DIR}/crossmix_analysis.rs"
        "${CMAKE_CURRENT_SOURCE_DIR}/equalizer.rs"
    VERBATIM)
add_custom_target(soundly_audio_dsp_rust DEPENDS "${dsp_archive}")

add_library(soundly_audio_dsp SHARED equalizer_jni.c crossmix_jni.c)
add_dependencies(soundly_audio_dsp soundly_audio_dsp_rust)
target_compile_options(soundly_audio_dsp PRIVATE -O3 -fvisibility=hidden)
target_link_libraries(soundly_audio_dsp PRIVATE "${dsp_archive}" log m)
target_link_options(soundly_audio_dsp PRIVATE "-Wl,--exclude-libs,ALL" "-Wl,-z,max-page-size=16384")
