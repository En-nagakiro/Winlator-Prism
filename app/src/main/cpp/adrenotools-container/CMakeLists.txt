cmake_minimum_required(VERSION 3.22.1)

# Builds the container-side copies of libadrenotools.so and libhook_impl.so packaged
# inside app/src/main/assets/graphics_driver/wrapper.tzst (usr/lib/).
project(prism_container_adrenotools LANGUAGES C CXX)

# Game processes cannot load libandroid.so: its system dependencies bind to container
# libraries of the same name and fail to link on Samsung/Xiaomi devices.
# Drop unused libraries so DT_NEEDED stays within {libc.so, libdl.so, liblog.so, libm.so}.
add_link_options(-Wl,--as-needed)

include("${CMAKE_CURRENT_LIST_DIR}/../adrenotools-patched.cmake")

file(WRITE "${CMAKE_BINARY_DIR}/empty.cpp" "")
add_library(adrenotools_shared SHARED "${CMAKE_BINARY_DIR}/empty.cpp")
set_target_properties(adrenotools_shared PROPERTIES OUTPUT_NAME adrenotools)
target_link_libraries(adrenotools_shared PRIVATE
    -Wl,--whole-archive adrenotools -Wl,--no-whole-archive
    linkernsbypass log
)

# Export only the public adrenotools and hook entry points (matching wrapper.tzst).
target_link_options(adrenotools_shared PRIVATE
    -Wl,--exclude-libs,liblinkernsbypass.a
    -Wl,--exclude-libs,libc++_static.a
    -Wl,--exclude-libs,libc++abi.a
)
target_link_options(hook_impl PRIVATE -Wl,--exclude-libs,ALL)
