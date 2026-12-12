cmake_minimum_required(VERSION 3.22.1)
project("lumix_raw_decoder")

add_library(lumix_raw_decoder SHARED libraw_jni_bridge.cpp)

# 若第三方目录存在预编译 LibRaw (third_party/libraw)，自动链接启用 14-bit RW2 硬件解码
set(LIBRAW_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/libraw")
if(EXISTS "${LIBRAW_DIR}/lib/${ANDROID_ABI}/libraw.a")
    target_include_directories(lumix_raw_decoder PRIVATE "${LIBRAW_DIR}/include")
    target_link_libraries(lumix_raw_decoder "${LIBRAW_DIR}/lib/${ANDROID_ABI}/libraw.a")
    target_compile_definitions(lumix_raw_decoder PRIVATE HAS_LIBRAW=1)
endif()

find_library(log-lib log)
target_link_libraries(lumix_raw_decoder ${log-lib})
