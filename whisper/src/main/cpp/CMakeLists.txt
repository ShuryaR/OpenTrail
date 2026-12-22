cmake_minimum_required(VERSION 3.22)
project(onebook_whisper C CXX)

set(CMAKE_CXX_STANDARD 17)

# whisper.cpp v1.9.6, pinned by commit and checksum. SOURCE_SUBDIR points nowhere on purpose: only the
# sources are wanted, not its own build.
include(FetchContent)
FetchContent_Declare(
    whisper_cpp
    URL https://github.com/ggml-org/whisper.cpp/archive/96ec4d9823e9d0211944172da35f9f29134af990.tar.gz
    URL_HASH SHA256=4d46e659151f31535b3947e322a58b0c604d3cbe93dfb284294e989a19d25ad7
    SOURCE_SUBDIR not-used
)
FetchContent_MakeAvailable(whisper_cpp)

# One self-contained library. ggml's own threads replace OpenMP, whose runtime is a second .so.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
add_subdirectory(${whisper_cpp_SOURCE_DIR}/ggml ggml)

add_library(
    whisper SHARED
    ${whisper_cpp_SOURCE_DIR}/src/whisper.cpp
    ${whisper_cpp_SOURCE_DIR}/src/aneforge/whisper-aneforge.cpp
    jni.c
)
target_compile_definitions(whisper PRIVATE WHISPER_VERSION="1.9.6")
target_include_directories(
    whisper PRIVATE
    ${whisper_cpp_SOURCE_DIR}/include
    ${whisper_cpp_SOURCE_DIR}/src
    ${whisper_cpp_SOURCE_DIR}/ggml/include
    ${whisper_cpp_SOURCE_DIR}/ggml/src
    ${whisper_cpp_SOURCE_DIR}/ggml/src/ggml-cpu
)
target_compile_options(whisper PRIVATE -O3 -fvisibility=hidden -ffunction-sections -fdata-sections)
# 16 KB pages: required by newer Android phones.
target_link_options(whisper PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
target_link_libraries(whisper PRIVATE ggml)
