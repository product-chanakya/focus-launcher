cmake_minimum_required(VERSION 3.22.1)
project(focusasr C)

# libtinyasr.a and tinyasr.h are built from github.com/dkaraush/tinyasr by the GitHub build
# (.github/scripts/build-tinyasr.sh) and are not kept in the repo.
set(TINYASR_DIR ${CMAKE_SOURCE_DIR}/tinyasr)

add_library(tinyasr STATIC IMPORTED)
set_target_properties(tinyasr PROPERTIES IMPORTED_LOCATION ${TINYASR_DIR}/lib/${ANDROID_ABI}/libtinyasr.a)

add_library(focusasr SHARED focusasr.c)
target_include_directories(focusasr PRIVATE ${TINYASR_DIR}/include)
target_link_libraries(focusasr tinyasr log m dl)
target_link_options(focusasr PRIVATE "-Wl,--gc-sections" "-Wl,-z,max-page-size=16384")
