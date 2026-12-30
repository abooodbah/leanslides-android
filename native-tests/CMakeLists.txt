# Host build of the core the app ships (app/src/main/cpp), for the checks that
# do not need a phone: the desktop's own core and model tests, the golden
# comparison and the damaged-file run. scripts/check-native.sh drives it; CI
# runs it on every pull request, once plain and once with sanitizers.
cmake_minimum_required(VERSION 3.22)
project(LeanSlidesNativeTests LANGUAGES C CXX)

option(LEANSLIDES_SANITIZE "Build with AddressSanitizer and UndefinedBehaviorSanitizer" OFF)

set(APP_CPP "${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/cpp")
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# The same options as the app's build: no fused multiply-add, so numbers come
# out as on the desktop.
add_compile_options(-O2 -ffp-contract=off)
if(LEANSLIDES_SANITIZE)
  add_compile_options(-fsanitize=address,undefined -fno-sanitize-recover=all -fno-omit-frame-pointer)
  add_link_options(-fsanitize=address,undefined)
endif()

add_library(vendor_config INTERFACE)
target_include_directories(vendor_config SYSTEM INTERFACE
  "${APP_CPP}/third_party/miniz" "${APP_CPP}/third_party/pugixml")
target_compile_definitions(vendor_config INTERFACE
  MINIZ_NO_STDIO MINIZ_NO_TIME MINIZ_NO_ARCHIVE_WRITING_APIS
  MINIZ_NO_ZLIB_COMPATIBLE_NAMES PUGIXML_NO_EXCEPTIONS PUGIXML_NO_XPATH)

file(GLOB CORE_SOURCES CONFIGURE_DEPENDS "${APP_CPP}/core/*.cpp")
if(NOT CORE_SOURCES)
  message(FATAL_ERROR "no core sources in ${APP_CPP}/core")
endif()
set(VENDOR_SOURCES "${APP_CPP}/third_party/miniz/miniz.c" "${APP_CPP}/third_party/pugixml/pugixml.cpp")
set_source_files_properties(${CORE_SOURCES} PROPERTIES COMPILE_OPTIONS "-Wall;-Wextra;-Wpedantic")
set_source_files_properties(${VENDOR_SOURCES} PROPERTIES COMPILE_OPTIONS "-w")

add_library(core STATIC ${CORE_SOURCES} ${VENDOR_SOURCES})
target_include_directories(core PUBLIC "${APP_CPP}")
target_link_libraries(core PUBLIC vendor_config)

add_executable(core_tests desktop/CoreTests.cpp desktop/TestZip.cpp)
target_link_libraries(core_tests PRIVATE core)
add_executable(model_tests desktop/ModelTests.cpp desktop/TestZip.cpp)
target_link_libraries(model_tests PRIVATE core)
add_executable(places_tests desktop/PlacesTests.cpp desktop/TestZip.cpp)
target_link_libraries(places_tests PRIVATE core)
add_executable(golden-writer GoldenWriter.cpp)
target_link_libraries(golden-writer PRIVATE core)
add_executable(damaged-files DamagedFiles.cpp desktop/TestZip.cpp)
target_link_libraries(damaged-files PRIVATE core)
target_include_directories(damaged-files PRIVATE desktop)

# The desktop's host logic checks (deck addresses, links, settings, menus);
# DeckUrl.h is the app's copy, the other headers are only needed here.
add_executable(host_logic_tests desktop/hosts/HostLogicTests.cpp)
target_include_directories(host_logic_tests PRIVATE desktop)
target_link_libraries(host_logic_tests PRIVATE core)
