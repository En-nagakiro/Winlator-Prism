cmake_minimum_required(VERSION 3.22.1)

# Prevent NDK toolchain from injecting implicit standard libraries (-lm/-latomic).
set(CMAKE_C_STANDARD_LIBRARIES "")

# Build libsubreaper.so as a zero-dependency, 64KB-page-aligned static-PIE ET_DYN
# binary packaged automatically by AGP into lib/arm64-v8a/libsubreaper.so.
add_library(subreaper SHARED subreaper.c)

target_compile_options(subreaper PRIVATE
    -O2
    -ffreestanding
    -fno-stack-protector
    -fno-asynchronous-unwind-tables
    -fno-unwind-tables
    -fno-ident
    -Wall
    -Wextra
)

target_link_options(subreaper PRIVATE
    -nostdlib
    -Wl,-e,_start
    -Wl,-Bsymbolic
    -Wl,--as-needed
    -Wl,--gc-sections
    -Wl,--no-undefined
    -Wl,-z,max-page-size=65536
    -Wl,-z,noexecstack
)
