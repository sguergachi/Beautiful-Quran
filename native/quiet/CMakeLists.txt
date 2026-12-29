# quiet: one silence engine for the app (Android NDK, via AGP) and for
# offline timing tools (desktop: libquiet for ctypes, `quiet` CLI).
cmake_minimum_required(VERSION 3.31...4.4)
project(quiet LANGUAGES C)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_C_VISIBILITY_PRESET hidden)

if(NOT CMAKE_BUILD_TYPE AND NOT CMAKE_CONFIGURATION_TYPES)
  set(CMAKE_BUILD_TYPE Release)
endif()

add_library(quiet_core STATIC src/quiet.c src/hops.c)
target_include_directories(quiet_core PUBLIC include PRIVATE third_party/minimp3)
set_target_properties(quiet_core PROPERTIES POSITION_INDEPENDENT_CODE ON)
# Release in every build type: the engine is the point, and debug builds
# of the app should cost what release does when measuring battery.
target_compile_options(quiet_core PRIVATE -O2 -fno-math-errno -Wall -Wno-unused-function)
find_library(MATH_LIB m)
if(MATH_LIB)
  target_link_libraries(quiet_core PUBLIC ${MATH_LIB})
endif()

if(ANDROID)
  add_library(quiet SHARED src/quiet_jni.c)
  target_link_libraries(quiet PRIVATE quiet_core)
  # 16 KB pages (Android 15+): NDK r28+ aligns by default; say it anyway.
  target_link_options(quiet PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,--gc-sections")
else()
  add_library(quiet SHARED src/quiet.c src/hops.c)
  target_include_directories(quiet PUBLIC include PRIVATE third_party/minimp3)
  target_compile_options(quiet PRIVATE -O2 -fno-math-errno -Wall -Wno-unused-function)
  set_target_properties(quiet PROPERTIES C_VISIBILITY_PRESET default)
  if(MATH_LIB)
    target_link_libraries(quiet PRIVATE ${MATH_LIB})
  endif()
  add_executable(quiet_cli src/quiet_cli.c)
  target_link_libraries(quiet_cli PRIVATE quiet_core)
  set_target_properties(quiet_cli PROPERTIES OUTPUT_NAME quiet)
endif()
