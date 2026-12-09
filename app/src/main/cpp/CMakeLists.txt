cmake_minimum_required(VERSION 3.22.1)

project(byedpi_native)

set(BYE_DPI_SRC
    byedpi/conev.c
    byedpi/desync.c
    byedpi/extend.c
    byedpi/main.c
    byedpi/mpool.c
    byedpi/packets.c
    byedpi/proxy.c
)

add_library(byedpi SHARED ${BYE_DPI_SRC} byedpi-jni.c hev-jni.c)
target_include_directories(byedpi PRIVATE byedpi)

target_compile_options(byedpi PRIVATE -std=c99 -O2 -Wall -Wno-unused -Wextra -Wno-unused-parameter -pedantic)
target_compile_definitions(byedpi PRIVATE ANDROID_APP)

target_link_libraries(byedpi PRIVATE android log dl)
target_link_options(byedpi PRIVATE "-Wl,--wrap=daemon")
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384")
