cmake_minimum_required(VERSION 3.22.1)
project(cam60vulkan LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(
    cam60vulkan
    SHARED
    vulkan_engine.cpp
)

target_compile_options(cam60vulkan PRIVATE -O3 -ffast-math -fvisibility=hidden)

target_link_libraries(
    cam60vulkan
    vulkan
    android
    log
    jnigraphics
)
