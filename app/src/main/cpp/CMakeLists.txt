cmake_minimum_required(VERSION 3.22.1)
project(stretchplay_vulkan LANGUAGES CXX)

add_library(stretchplay_vulkan SHARED
    vulkan_blitter.cpp
)

find_library(android-lib android)
find_library(log-lib log)
find_library(vulkan-lib vulkan)

target_compile_features(stretchplay_vulkan PRIVATE cxx_std_17)
target_link_libraries(stretchplay_vulkan PRIVATE ${android-lib} ${log-lib} ${vulkan-lib})
