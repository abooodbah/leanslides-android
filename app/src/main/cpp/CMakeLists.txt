# libleanslides.so: the desktop core (core/, copied unchanged by
# scripts/update-core.sh), miniz, pugixml and the JNI layer (jni/).
cmake_minimum_required(VERSION 3.22.1)
project(leanslides LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

file(GLOB CORE_SOURCES CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/core/*.cpp")
set(VENDOR_SOURCES third_party/miniz/miniz.c third_party/pugixml/pugixml.cpp)

add_library(leanslides SHARED ${CORE_SOURCES} ${VENDOR_SOURCES} jni/LeanSlidesJni.cpp)
target_include_directories(leanslides PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}")
target_include_directories(leanslides SYSTEM PRIVATE third_party/miniz third_party/pugixml)
target_compile_definitions(leanslides PRIVATE
  MINIZ_NO_STDIO MINIZ_NO_TIME MINIZ_NO_ARCHIVE_WRITING_APIS
  MINIZ_NO_ZLIB_COMPATIBLE_NAMES PUGIXML_NO_EXCEPTIONS PUGIXML_NO_XPATH)
# -ffp-contract=off: no fused multiply-add, so arm64 rounds like the desktop
# and every number in a slide model comes out the same.
# -O2 rather than -Os: the slide builder is the hot path; the size cost is
# measured in the pull request.
target_compile_options(leanslides PRIVATE -O2 -ffp-contract=off -fvisibility=hidden
  -ffunction-sections -fdata-sections)
set_source_files_properties(${VENDOR_SOURCES} PROPERTIES COMPILE_OPTIONS "-w")
# The desktop's own warning set for its sources (they are not edited here);
# the JNI layer is held to it as errors.
set_source_files_properties(${CORE_SOURCES} PROPERTIES COMPILE_OPTIONS "-Wall;-Wextra;-Wpedantic")
set_source_files_properties(jni/LeanSlidesJni.cpp PROPERTIES COMPILE_OPTIONS "-Wall;-Wextra;-Wpedantic;-Werror")
target_link_options(leanslides PRIVATE
  -Wl,--gc-sections -Wl,--exclude-libs,ALL
  "-Wl,--version-script=${CMAKE_CURRENT_SOURCE_DIR}/jni/exports.map"
  -Wl,-z,max-page-size=16384)
set_property(TARGET leanslides APPEND PROPERTY LINK_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/jni/exports.map")
