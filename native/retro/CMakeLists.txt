cmake_minimum_required(VERSION 3.22)
project(dgretro LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 20)
# Plays games of old consoles with engines in the libretro form. From DirectGames (native/retro).
add_library(dgretro SHARED host.cpp jni.cpp)
target_include_directories(dgretro PRIVATE include)
target_compile_options(dgretro PRIVATE -fvisibility=hidden -O2)
target_link_libraries(dgretro PRIVATE EGL GLESv3 android log aaudio mediandk dl z)
target_link_options(dgretro PRIVATE -Wl,-z,max-page-size=16384 -Wl,--gc-sections)
