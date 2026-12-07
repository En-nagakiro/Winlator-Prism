cmake_minimum_required(VERSION 3.22.1)

# Standalone Windows PE build for the in-Wine Steam launcher (steam.exe / steam32.exe).
# Not included in the Android NDK CMakeLists.txt; cross-compiled with MinGW-w64
# (see build.sh) or built directly on Windows.
project(ludashi_steam_launcher LANGUAGES CXX)

set(LUDASHI_STEAM_LAUNCHER_SOURCES
    src/main.cpp
    src/launcher_common.cpp
    src/steam_staging.cpp
    src/steam_auth_ownership.cpp
    src/game_process_monitor.cpp
    src/redist_installer.cpp
    src/steam_session.cpp
    src/launch_orchestrator.cpp
    clean_shutdown.cpp
)

add_executable(steam WIN32 ${LUDASHI_STEAM_LAUNCHER_SOURCES})

set_target_properties(steam PROPERTIES
    CXX_STANDARD 17
    CXX_STANDARD_REQUIRED ON
    CXX_EXTENSIONS OFF
)

target_include_directories(steam PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/src
)

if(MINGW)
    target_compile_options(steam PRIVATE -Wall -Wextra -Wno-unused-parameter)
    target_link_options(steam PRIVATE
        -static -static-libgcc -static-libstdc++
        -Wl,--subsystem,windows -Wl,--no-insert-timestamp
    )
endif()

target_link_libraries(steam PRIVATE advapi32 kernel32 user32 ws2_32)
