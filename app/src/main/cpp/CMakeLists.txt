cmake_minimum_required(VERSION 3.22.1)

project(byedpi_native)

# Keep the upstream checkout intact while building the SOCKS5 backport.
find_package(Git REQUIRED)
set(BYE_DPI_PATCH "${CMAKE_CURRENT_SOURCE_DIR}/patches/socks5-connect.patch")
set(BYE_DPI_DIR "${CMAKE_CURRENT_BINARY_DIR}/patched-byedpi")
file(GLOB BYE_DPI_INPUT CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/byedpi/*.c" "${CMAKE_CURRENT_SOURCE_DIR}/byedpi/*.h")
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS ${BYE_DPI_PATCH} ${BYE_DPI_INPUT})
file(MAKE_DIRECTORY "${BYE_DPI_DIR}")
foreach(source IN LISTS BYE_DPI_INPUT)
    get_filename_component(name "${source}" NAME)
    file(READ "${source}" contents)
    string(REPLACE "\r\n" "\n" contents "${contents}")
    file(WRITE "${BYE_DPI_DIR}/${name}" "${contents}")
endforeach()
execute_process(
    COMMAND "${CMAKE_COMMAND}" -E env "GIT_CEILING_DIRECTORIES=${CMAKE_CURRENT_BINARY_DIR}"
        "${GIT_EXECUTABLE}" apply --ignore-space-change --whitespace=nowarn "${BYE_DPI_PATCH}"
    WORKING_DIRECTORY "${BYE_DPI_DIR}"
    COMMAND_ERROR_IS_FATAL ANY
)
file(GLOB BYE_DPI_SRC "${BYE_DPI_DIR}/*.c")
list(REMOVE_ITEM BYE_DPI_SRC "${BYE_DPI_DIR}/win_service.c")

add_library(byedpi SHARED ${BYE_DPI_SRC} byedpi-jni.c hev-jni.c)
target_include_directories(byedpi PRIVATE "${BYE_DPI_DIR}")

target_compile_options(byedpi PRIVATE -std=c99 -O2 -Wall -Wno-unused -Wextra -Wno-unused-parameter -pedantic)
target_compile_definitions(byedpi PRIVATE ANDROID_APP)

target_link_libraries(byedpi PRIVATE android log dl)
target_link_options(byedpi PRIVATE "-Wl,--wrap=daemon")
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384")
