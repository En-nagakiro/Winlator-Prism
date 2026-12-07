cmake_minimum_required(VERSION 3.22.1)

project(Winlator)

set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -O2 -Wno-unused-function -Wimplicit-function-declaration")

include(adrenotools-patched.cmake)
add_subdirectory(subreaper)

add_library(gpuusage SHARED gpuusage/kgsl_busy.c)

# Shaders for Winlator Labs' offscreen rotating 3D cube benchmark.
# Generated only at build time; no impact on normal VulkanRendererContext.
add_custom_command(
    OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/labs_cube_vert.h
    COMMAND glslangValidator -V --vn labs_cube_vert_code -x
            -o ${CMAKE_CURRENT_BINARY_DIR}/labs_cube_vert.h
            ${CMAKE_CURRENT_SOURCE_DIR}/winlator/labs_cube.vert
    DEPENDS ${CMAKE_CURRENT_SOURCE_DIR}/winlator/labs_cube.vert
)
add_custom_command(
    OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/labs_cube_frag.h
    COMMAND glslangValidator -V --vn labs_cube_frag_code -x
            -o ${CMAKE_CURRENT_BINARY_DIR}/labs_cube_frag.h
            ${CMAKE_CURRENT_SOURCE_DIR}/winlator/labs_cube.frag
    DEPENDS ${CMAKE_CURRENT_SOURCE_DIR}/winlator/labs_cube.frag
)
add_custom_target(labs_cube_shaders DEPENDS
    ${CMAKE_CURRENT_BINARY_DIR}/labs_cube_vert.h
    ${CMAKE_CURRENT_BINARY_DIR}/labs_cube_frag.h
)

# Add Winlator shared library
add_library(winlator SHARED
        winlator/drawable.c
        winlator/gpu_image.c
        winlator/process_helper.c
        winlator/sysvshared_memory.c
        winlator/xinput_stream.c
        winlator/xoutput_stream.c
        winlator/xconnector_epoll.c
        winlator/vulkan.c
        winlator/renderer/egl.cpp
        winlator/renderer/renderer_jni.cpp
        winlator/renderer/shader.cpp
        winlator/renderer/window.cpp
        winlator/renderer/cursor.cpp
        winlator/renderer/xform.cpp
        winlator/renderer/view_transformation.cpp
        winlator/renderer/displayx.cpp
        winlator/renderer/effectcomposer/effect_composer.cpp
)

add_dependencies(winlator labs_cube_shaders)
target_include_directories(winlator PRIVATE ${CMAKE_CURRENT_BINARY_DIR})
target_compile_options(winlator PRIVATE -Wall -Wextra)
target_compile_features(winlator PRIVATE cxx_std_17)
target_include_directories(winlator PRIVATE winlator/renderer winlator/renderer/effectcomposer winlator/include)

target_link_libraries(winlator
        log
        m
        android
        jnigraphics
        EGL
        GLESv2
        GLESv3
        adrenotools
        vulkan
)

# Add Fake Input library for controller emulation (loaded via LD_PRELOAD)
add_library(fakeinput SHARED
        winlator/fakeinput.cpp
)

target_compile_options(fakeinput PRIVATE -Wall -Wextra -fvisibility=hidden)

target_link_libraries(fakeinput
        log
        dl
)

# Add FUSE directory-entry cache library (loaded via LD_PRELOAD)
add_library(fusedircache SHARED
        winlator/fusedircache.c
)

target_compile_features(fusedircache PRIVATE c_std_11)
target_compile_options(fusedircache PRIVATE -Wall -Wextra -fvisibility=hidden)

target_link_libraries(fusedircache
        log
        dl
)

# Keep the Pypetto DisplayX/EGL target above untouched.  The optional Vulkan
# renderer is a separate JNI library so selecting it cannot change the native
# presentation path used by DisplayX or EGL.
set(VULKAN_RENDERER_DIR ${CMAKE_CURRENT_SOURCE_DIR}/winlator/renderer/vulkan)

add_custom_command(
    OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/window_vert.h
    COMMAND glslangValidator -V --vn window_vert_code
            -x -o ${CMAKE_CURRENT_BINARY_DIR}/window_vert.h
            ${VULKAN_RENDERER_DIR}/window.vert
    DEPENDS ${VULKAN_RENDERER_DIR}/window.vert
    COMMENT "Compiling window.vert -> window_vert.h"
)

add_custom_command(
    OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/window_frag.h
    COMMAND glslangValidator -V --vn window_frag_code
            -x -o ${CMAKE_CURRENT_BINARY_DIR}/window_frag.h
            ${VULKAN_RENDERER_DIR}/window.frag
    DEPENDS ${VULKAN_RENDERER_DIR}/window.frag
    COMMENT "Compiling window.frag -> window_frag.h"
)

add_custom_command(
    OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/window_sgsr_frag.h
    COMMAND glslangValidator -V --vn window_sgsr_frag_code
            -x -o ${CMAKE_CURRENT_BINARY_DIR}/window_sgsr_frag.h
            ${VULKAN_RENDERER_DIR}/window_sgsr.frag
    DEPENDS ${VULKAN_RENDERER_DIR}/window_sgsr.frag
    COMMENT "Compiling window_sgsr.frag -> window_sgsr_frag.h"
)

add_custom_command(
    OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/window_fsr1_frag.h
    COMMAND glslangValidator -V --vn window_fsr1_frag_code
            -x -o ${CMAKE_CURRENT_BINARY_DIR}/window_fsr1_frag.h
            ${VULKAN_RENDERER_DIR}/window_fsr1.frag
    DEPENDS ${VULKAN_RENDERER_DIR}/window_fsr1.frag
    COMMENT "Compiling single-pass FSR -> window_fsr1_frag.h"
)

add_custom_command(
    OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/window_lanczos_frag.h
    COMMAND glslangValidator -V --vn window_lanczos_frag_code
            -x -o ${CMAKE_CURRENT_BINARY_DIR}/window_lanczos_frag.h
            ${VULKAN_RENDERER_DIR}/window_lanczos.frag
    DEPENDS ${VULKAN_RENDERER_DIR}/window_lanczos.frag
    COMMENT "Compiling Lanczos 2 -> window_lanczos_frag.h"
)

add_custom_command(
    OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/window_stretch_frag.h
    COMMAND glslangValidator -V --vn window_stretch_frag_code
            -x -o ${CMAKE_CURRENT_BINARY_DIR}/window_stretch_frag.h
            ${VULKAN_RENDERER_DIR}/window_stretch.frag
    DEPENDS ${VULKAN_RENDERER_DIR}/window_stretch.frag
    COMMENT "Compiling window_stretch.frag -> window_stretch_frag.h"
)

add_custom_command(
    OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/window_postfx_frag.h
    COMMAND glslangValidator -V --vn window_postfx_frag_code
            -x -o ${CMAKE_CURRENT_BINARY_DIR}/window_postfx_frag.h
            ${VULKAN_RENDERER_DIR}/window_postfx.frag
    DEPENDS ${VULKAN_RENDERER_DIR}/window_postfx.frag
    COMMENT "Compiling window_postfx.frag -> window_postfx_frag.h"
)

include_directories(
        ${CMAKE_CURRENT_BINARY_DIR}
        ${VULKAN_RENDERER_DIR}
)

add_subdirectory(wfg)
add_subdirectory(lsfg-import)

add_library(vulkan_renderer SHARED
        winlator/renderer/vulkan/vulkan_jni.cpp
        winlator/renderer/vulkan/VulkanRendererContext.cpp
        winlator/renderer/vulkan/VulkanDeviceSwapchain.cpp
        winlator/renderer/vulkan/VulkanPipelines.cpp
        winlator/renderer/vulkan/VulkanResources.cpp
        winlator/renderer/vulkan/VulkanFrameGen.cpp
        winlator/renderer/vulkan/VulkanRendererFilters.cpp
        winlator/renderer/vulkan/VulkanRendererWfg.cpp
        winlator/renderer/vulkan/VulkanRendererPipelineOpt.cpp
        winlator/renderer/vulkan/vk_dispatch.c

        winlator/renderer/vulkan/lsfg/lsfg_dll.c
        winlator/renderer/vulkan/lsfg/lsfg_common.cpp
        winlator/renderer/vulkan/lsfg/lsfg_shaders.cpp
        winlator/renderer/vulkan/lsfg/lsfg_mipmaps.cpp
        winlator/renderer/vulkan/lsfg/lsfg_generate.cpp
        winlator/renderer/vulkan/lsfg/lsfg_alpha.cpp
        winlator/renderer/vulkan/lsfg/lsfg_beta.cpp
        winlator/renderer/vulkan/lsfg/lsfg_gamma.cpp
        winlator/renderer/vulkan/lsfg/lsfg_delta.cpp
        winlator/renderer/vulkan/lsfg/lsfg_chain.cpp
        winlator/renderer/vulkan/lsfg/lsfg_pacer.cpp
        winlator/renderer/vulkan/lsfg/vkr_lsfg.cpp
        winlator/renderer/vulkan/lsfg/lsfg_jni.c

        winlator/renderer/vulkan/view_transformation.cpp
        winlator/renderer/vulkan/xform.cpp

        ${CMAKE_CURRENT_BINARY_DIR}/window_vert.h
        ${CMAKE_CURRENT_BINARY_DIR}/window_frag.h
        ${CMAKE_CURRENT_BINARY_DIR}/window_sgsr_frag.h
        ${CMAKE_CURRENT_BINARY_DIR}/window_fsr1_frag.h
        ${CMAKE_CURRENT_BINARY_DIR}/window_lanczos_frag.h
        ${CMAKE_CURRENT_BINARY_DIR}/window_stretch_frag.h
        ${CMAKE_CURRENT_BINARY_DIR}/window_postfx_frag.h
)

set_target_properties(vulkan_renderer PROPERTIES
        CXX_STANDARD 17
        CXX_STANDARD_REQUIRED ON
        CXX_EXTENSIONS OFF
)

target_compile_options(vulkan_renderer PRIVATE
        -Wall -Wextra -fvisibility=hidden
)

target_compile_definitions(vulkan_renderer PRIVATE LSFG_DXBC_TRANSLATION=1)

target_link_libraries(vulkan_renderer
        lsfg_dxbc
        wfg
        log
        android
        vulkan
        adrenotools
        dl
        atomic
)



# A separate native X11 session. Its core and renderer have no per-frame Java callbacks.
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/ludashix11
                 ${CMAKE_CURRENT_BINARY_DIR}/ludashix11)

add_subdirectory(ludashi-steam-client)
add_dependencies(winlator ludashisteam_rust_build)
# Package the optional backend through a separate native target. The emulator core
# must not load Steam as a DT_NEEDED dependency when the feature is disabled.
add_library(steam_optional SHARED steam_optional.c)
target_link_options(steam_optional PRIVATE "-Wl,--no-as-needed")
target_link_libraries(steam_optional ludashisteam)
add_dependencies(steam_optional ludashisteam_rust_build)
