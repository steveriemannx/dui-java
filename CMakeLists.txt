cmake_minimum_required(VERSION 3.25)

project(DuiJava LANGUAGES CXX)

# ---------------------------------------------------------------------------
# What this build produces
#
#   artifacts/native/libdui_java.{dylib,so,dll}    the C ABI shim over dui
#   artifacts/resources/                            dui's theme resources, staged
#   build/classes/                                  the Java library classes
#   build/examples/<name>/                          the runnable examples
#
# dui is consumed as an *installed* CMake package, not as a source subtree:
# dui::dui's link list names targets that only exist inside dui's own build tree,
# while the installed duiConfig.cmake reconstructs the whole closure -- Skia, the
# vendored image libraries and the platform frameworks.
#
#   cmake --install <dui>/build --prefix <this dir>/.dui-prefix
#   cmake -S . -B build
#   cmake --build build
# ---------------------------------------------------------------------------

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

if(NOT CMAKE_BUILD_TYPE AND NOT CMAKE_CONFIGURATION_TYPES)
  set(CMAKE_BUILD_TYPE Release CACHE STRING "Build type" FORCE)
endif()

if(CMAKE_CURRENT_SOURCE_DIR STREQUAL CMAKE_CURRENT_BINARY_DIR)
  message(FATAL_ERROR "Prevented in-tree build. Run: cmake -S . -B build")
endif()

# ---------------------------------------------------------------------------
# dui
# ---------------------------------------------------------------------------
if(NOT DEFINED DUI_PREFIX)
  set(DUI_PREFIX "${CMAKE_CURRENT_SOURCE_DIR}/.dui-prefix")
endif()
if(NOT EXISTS "${DUI_PREFIX}/lib/cmake/dui/duiConfig.cmake")
  message(FATAL_ERROR
    "dui is not installed at DUI_PREFIX=${DUI_PREFIX}\n"
    "Install it first:\n"
    "  cmake --install ${CMAKE_CURRENT_SOURCE_DIR}/../dui/build --prefix ${DUI_PREFIX}")
endif()

# On Unix outside Apple, dui links against pkg-config dependencies (Wayland, EGL,
# GLES, xkbcommon) whose imported targets its installed duiConfig.cmake refers to but
# does not recreate. Create them here first, or find_package(dui) fails with "the link
# interface of dui::dui contains PkgConfig::WAYLAND_CLIENT but the target was not
# found". Modules pkg-config does not know are skipped, so a dui built for another
# backend still resolves the rest.
if(UNIX AND NOT APPLE)
  find_package(PkgConfig QUIET)
  if(PkgConfig_FOUND)
    foreach(_dui_java_pc EGL GLESV2 WAYLAND_CLIENT WAYLAND_CURSOR WAYLAND_EGL XKBCOMMON)
      string(TOLOWER "${_dui_java_pc}" _dui_java_pc_module)
      string(REPLACE "_" "-" _dui_java_pc_module "${_dui_java_pc_module}")
      if(NOT TARGET PkgConfig::${_dui_java_pc})
        pkg_check_modules(${_dui_java_pc} QUIET IMPORTED_TARGET "${_dui_java_pc_module}")
      endif()
    endforeach()
  endif()
endif()

list(APPEND CMAKE_PREFIX_PATH "${DUI_PREFIX}")
find_package(dui CONFIG REQUIRED)

# ---------------------------------------------------------------------------
# Target platform
#
# One value selects which generated binding directory is compiled. The names mirror
# dui's own backends. The generated sources are checked in per platform, so a build
# selects a directory and never needs the dui source tree.
# ---------------------------------------------------------------------------
set(DUI_JAVA_PLATFORM "auto" CACHE STRING
    "Target platform: auto, macos, windows, linux-x11, linux-wayland, freebsd-x11, freebsd-wayland")

set(_dui_java_platform "${DUI_JAVA_PLATFORM}")
if(_dui_java_platform STREQUAL "auto")
  if(APPLE)
    set(_dui_java_platform "macos")
  elseif(WIN32)
    set(_dui_java_platform "windows")
  elseif(CMAKE_SYSTEM_NAME STREQUAL "FreeBSD")
    set(_dui_java_platform "freebsd-wayland")
  elseif(DEFINED ENV{WAYLAND_DISPLAY} OR "$ENV{XDG_SESSION_TYPE}" STREQUAL "wayland")
    set(_dui_java_platform "linux-wayland")
  else()
    set(_dui_java_platform "linux-x11")
  endif()
endif()

# Convenience spellings.
if(_dui_java_platform STREQUAL "win")
  set(_dui_java_platform "windows")
elseif(_dui_java_platform STREQUAL "mac" OR _dui_java_platform STREQUAL "darwin")
  set(_dui_java_platform "macos")
elseif(_dui_java_platform STREQUAL "linux" OR _dui_java_platform STREQUAL "x11")
  set(_dui_java_platform "linux-x11")
elseif(_dui_java_platform STREQUAL "wayland")
  set(_dui_java_platform "linux-wayland")
elseif(_dui_java_platform STREQUAL "freebsd")
  set(_dui_java_platform "freebsd-wayland")
endif()

set(_dui_java_platforms macos windows linux-x11 linux-wayland freebsd-x11 freebsd-wayland)
if(NOT _dui_java_platform IN_LIST _dui_java_platforms)
  message(FATAL_ERROR
    "unknown DUI_JAVA_PLATFORM=${_dui_java_platform}; choose one of: auto, ${_dui_java_platforms}")
endif()
message(STATUS "DuiJava: target platform ${_dui_java_platform}")

set(DUI_JAVA_GENERATED_NATIVE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/native/gen/${_dui_java_platform}")
set(DUI_JAVA_GENERATED_JAVA_DIR "${CMAKE_CURRENT_SOURCE_DIR}/src/main/java/duijava/generated/${_dui_java_platform}")

# ---------------------------------------------------------------------------
# Build layout
# ---------------------------------------------------------------------------
set(DUI_JAVA_ARTIFACT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/artifacts" CACHE PATH
    "Where the native shim and staged resources are written")
set(DUI_JAVA_NATIVE_DIR "${DUI_JAVA_ARTIFACT_DIR}/native")
set(DUI_JAVA_RESOURCE_DIR "${DUI_JAVA_ARTIFACT_DIR}/resources")
file(MAKE_DIRECTORY "${DUI_JAVA_NATIVE_DIR}")
file(MAKE_DIRECTORY "${DUI_JAVA_RESOURCE_DIR}")

# ---------------------------------------------------------------------------
# The native shim
# ---------------------------------------------------------------------------
option(DUI_JAVA_USE_GENERATED "Compile native/gen/<platform> together with the hand-written shim" ON)

file(GLOB DUI_JAVA_NATIVE_SOURCES CONFIGURE_DEPENDS
  "${CMAKE_CURRENT_SOURCE_DIR}/native/src/*.cpp")
if(DUI_JAVA_USE_GENERATED AND EXISTS "${DUI_JAVA_GENERATED_NATIVE_DIR}")
  file(GLOB DUI_JAVA_GENERATED_NATIVE_SOURCES CONFIGURE_DEPENDS
    "${DUI_JAVA_GENERATED_NATIVE_DIR}/*.cpp")
  list(APPEND DUI_JAVA_NATIVE_SOURCES ${DUI_JAVA_GENERATED_NATIVE_SOURCES})
endif()

add_library(dui_java SHARED ${DUI_JAVA_NATIVE_SOURCES})
target_include_directories(dui_java PRIVATE
  "${CMAKE_CURRENT_SOURCE_DIR}/native/include"
  "${CMAKE_CURRENT_SOURCE_DIR}/native/src")
if(DUI_JAVA_USE_GENERATED AND EXISTS "${DUI_JAVA_GENERATED_NATIVE_DIR}")
  target_include_directories(dui_java PRIVATE "${DUI_JAVA_GENERATED_NATIVE_DIR}")
  target_compile_definitions(dui_java PRIVATE DUI_JAVA_HAVE_GENERATED_CONTROLS)
endif()
target_compile_definitions(dui_java PRIVATE DUI_JAVA_BUILDING)
# The backend the managed side is talking to, reported through
# dui_java_platform_string(): the backends are not feature-equal, and a caller cannot
# infer this from the OS (FreeBSD and Linux have two each).
target_compile_definitions(dui_java PRIVATE
  DUI_JAVA_PLATFORM_NAME="${_dui_java_platform}")
target_link_libraries(dui_java PRIVATE dui::dui)

set_target_properties(dui_java PROPERTIES
  OUTPUT_NAME "dui_java"
  LIBRARY_OUTPUT_DIRECTORY "${DUI_JAVA_NATIVE_DIR}"
  RUNTIME_OUTPUT_DIRECTORY "${DUI_JAVA_NATIVE_DIR}"
  ARCHIVE_OUTPUT_DIRECTORY "${DUI_JAVA_NATIVE_DIR}")

if(APPLE)
  # dui is a static library; only the archives actually referenced get pulled in,
  # which keeps the unused CEF/WebView2 members off the link.
  target_link_options(dui_java PRIVATE "-Wl,-dead_strip")
elseif(WIN32)
  target_compile_definitions(dui_java PRIVATE
    NOMINMAX WIN32_LEAN_AND_MEAN _CRT_SECURE_NO_WARNINGS _CRT_NONSTDC_NO_DEPRECATE)
  if(MSVC)
    target_compile_options(dui_java PRIVATE /utf-8 /permissive- /EHsc /Zc:__cplusplus)
  endif()
endif()

# ---------------------------------------------------------------------------
# dui's resources
#
# dui resolves its default resource path from the executable's directory, which for a
# Java process is the JVM's. The Java library therefore always passes an explicit path,
# and this copy is what it passes by default.
# ---------------------------------------------------------------------------
add_custom_target(dui_java_resources ALL
  COMMAND "${CMAKE_COMMAND}" -E copy_directory
          "${DUI_PREFIX}/share/dui/resources" "${DUI_JAVA_RESOURCE_DIR}"
  COMMENT "Staging dui resources into artifacts/resources")

# ---------------------------------------------------------------------------
# Java toolchain
#
# Java 22+ is required: the Foreign Function & Memory API is final from 22, and
# that API is the whole binding mechanism (no JNI glue). The checkout carries the
# generated sources, so the build needs a JDK and nothing else -- no Maven, no
# Gradle, no network.
# ---------------------------------------------------------------------------
set(DUI_JAVA_JDK "" CACHE PATH "JDK 22+ home directory; empty means auto-detect")

function(dui_java_check_jdk candidate out_home out_version)
  set(home "")
  set(version 0)
  if(EXISTS "${candidate}/bin/javac")
    execute_process(COMMAND "${candidate}/bin/javac" -version
      OUTPUT_VARIABLE javac_version ERROR_VARIABLE javac_version OUTPUT_STRIP_TRAILING_WHITESPACE)
    if(javac_version MATCHES "javac ([0-9]+)")
      set(version "${CMAKE_MATCH_1}")
      set(home "${candidate}")
    endif()
  endif()
  set(${out_home} "${home}" PARENT_SCOPE)
  set(${out_version} "${version}" PARENT_SCOPE)
endfunction()

set(_dui_java_jdk "${DUI_JAVA_JDK}")
if(NOT _dui_java_jdk AND DEFINED ENV{JAVA_HOME})
  set(_dui_java_jdk "$ENV{JAVA_HOME}")
endif()

set(_dui_java_candidates "")
if(_dui_java_jdk)
  list(APPEND _dui_java_candidates "${_dui_java_jdk}")
endif()
file(GLOB _dui_java_brew_jdks "/opt/homebrew/opt/openjdk*/libexec/openjdk.jdk/Contents/Home")
list(SORT _dui_java_brew_jdks)
list(REVERSE _dui_java_brew_jdks)
list(APPEND _dui_java_candidates ${_dui_java_brew_jdks})
list(APPEND _dui_java_candidates "/opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home"
     "/usr/local/opt/openjdk/libexec/openjdk.jdk/Contents/Home"
     "/Library/Java/JavaVirtualMachines/openjdk.jdk/Contents/Home")
find_program(_dui_java_java NAMES java)
if(_dui_java_java)
  get_filename_component(_dui_java_java_home "${_dui_java_java}" DIRECTORY)
  get_filename_component(_dui_java_java_home "${_dui_java_java_home}" DIRECTORY)
  list(APPEND _dui_java_candidates "${_dui_java_java_home}")
endif()

set(_dui_java_jdk_home "")
set(_dui_java_jdk_version 0)
foreach(_candidate IN LISTS _dui_java_candidates)
  if(NOT "${_candidate}" STREQUAL "")
    dui_java_check_jdk("${_candidate}" _home _version)
    if(NOT "${_home}" STREQUAL "" AND _version GREATER_EQUAL 22)
      set(_dui_java_jdk_home "${_home}")
      set(_dui_java_jdk_version "${_version}")
      break()
    endif()
  endif()
endforeach()

if(NOT _dui_java_jdk_home)
  message(FATAL_ERROR
    "dui-java needs a JDK 22 or newer (the Foreign Function & Memory API is final from 22).\n"
    "Install one (e.g. brew install openjdk) and pass -DDUI_JAVA_JDK=/path/to/jdk, "
    "or set JAVA_HOME.")
endif()
message(STATUS "DuiJava: JDK ${_dui_java_jdk_version} at ${_dui_java_jdk_home}")

set(DUI_JAVA_JAVAC "${_dui_java_jdk_home}/bin/javac")
set(DUI_JAVA_JAVA "${_dui_java_jdk_home}/bin/java")
set(DUI_JAVA_JAR "${_dui_java_jdk_home}/bin/jar")
set(DUI_JAVA_RELEASE 22)
set(DUI_JAVA_CLASSES_DIR "${CMAKE_CURRENT_BINARY_DIR}/classes")

# On macOS, AppKit requires the process's real main thread. The JVM's main thread is
# not it unless -XstartOnFirstThread is passed (the same flag SWT uses), so every
# launcher in this project passes it.
set(DUI_JAVA_LAUNCH_FLAGS "--enable-native-access=ALL-UNNAMED")
if(APPLE)
  list(APPEND DUI_JAVA_LAUNCH_FLAGS "-XstartOnFirstThread")
endif()

# ---------------------------------------------------------------------------
# The Java library
# ---------------------------------------------------------------------------
file(GLOB DUI_JAVA_SOURCES CONFIGURE_DEPENDS
  "${CMAKE_CURRENT_SOURCE_DIR}/src/main/java/duijava/*.java")
if(EXISTS "${DUI_JAVA_GENERATED_JAVA_DIR}")
  file(GLOB DUI_JAVA_GENERATED_SOURCES CONFIGURE_DEPENDS
    "${DUI_JAVA_GENERATED_JAVA_DIR}/*.java")
  list(APPEND DUI_JAVA_SOURCES ${DUI_JAVA_GENERATED_SOURCES})
endif()

set(DUI_JAVA_SOURCES_STAMP "${CMAKE_CURRENT_BINARY_DIR}/dui_java_sources.stamp")
add_custom_command(
  OUTPUT "${DUI_JAVA_SOURCES_STAMP}"
  COMMAND "${CMAKE_COMMAND}" -E rm -rf "${DUI_JAVA_CLASSES_DIR}"
  COMMAND "${CMAKE_COMMAND}" -E make_directory "${DUI_JAVA_CLASSES_DIR}"
  COMMAND "${DUI_JAVA_JAVAC}" --release ${DUI_JAVA_RELEASE} -encoding UTF-8
          -d "${DUI_JAVA_CLASSES_DIR}" ${DUI_JAVA_SOURCES}
  COMMAND "${CMAKE_COMMAND}" -E touch "${DUI_JAVA_SOURCES_STAMP}"
  DEPENDS ${DUI_JAVA_SOURCES}
  COMMENT "Compiling the DuiJava library (${_dui_java_platform})"
  VERBATIM)

add_custom_target(dui_java_library ALL DEPENDS "${DUI_JAVA_SOURCES_STAMP}")
add_dependencies(dui_java_library dui_java dui_java_resources)

set(DUI_JAVA_JAR_FILE "${CMAKE_CURRENT_BINARY_DIR}/dui-java.jar")
add_custom_command(
  OUTPUT "${DUI_JAVA_JAR_FILE}"
  COMMAND "${DUI_JAVA_JAR}" --create --file "${DUI_JAVA_JAR_FILE}"
          -C "${DUI_JAVA_CLASSES_DIR}" .
  DEPENDS "${DUI_JAVA_SOURCES_STAMP}"
  COMMENT "Packaging dui-java.jar"
  VERBATIM)
add_custom_target(dui_java_jar ALL DEPENDS "${DUI_JAVA_JAR_FILE}")

# ---------------------------------------------------------------------------
# The binding generator
#
# Like DuiSharp's, it reads dui's sources and writes the per-platform bindings. It is
# only an input to the build: the generated sources are checked in, so building and
# running never needs the dui source tree. ctest re-runs it with --check so a dui that
# moved on cannot silently leave stale bindings behind.
# ---------------------------------------------------------------------------
file(GLOB_RECURSE DUI_JAVAGEN_SOURCES CONFIGURE_DEPENDS
  "${CMAKE_CURRENT_SOURCE_DIR}/tools/duijavagen/src/**/*.java")
if(DUI_JAVAGEN_SOURCES)
  set(DUI_JAVAGEN_CLASSES_DIR "${CMAKE_CURRENT_BINARY_DIR}/tools/duijavagen")
  set(DUI_JAVAGEN_STAMP "${CMAKE_CURRENT_BINARY_DIR}/duijavagen.stamp")
  add_custom_command(
    OUTPUT "${DUI_JAVAGEN_STAMP}"
    COMMAND "${CMAKE_COMMAND}" -E rm -rf "${DUI_JAVAGEN_CLASSES_DIR}"
    COMMAND "${CMAKE_COMMAND}" -E make_directory "${DUI_JAVAGEN_CLASSES_DIR}"
    COMMAND "${DUI_JAVA_JAVAC}" --release ${DUI_JAVA_RELEASE} -encoding UTF-8
            -d "${DUI_JAVAGEN_CLASSES_DIR}" ${DUI_JAVAGEN_SOURCES}
    COMMAND "${CMAKE_COMMAND}" -E touch "${DUI_JAVAGEN_STAMP}"
    DEPENDS ${DUI_JAVAGEN_SOURCES}
    COMMENT "Compiling the DuiJava binding generator"
    VERBATIM)
  add_custom_target(duijavagen ALL DEPENDS "${DUI_JAVAGEN_STAMP}")
else()
  message(STATUS "DuiJava: tools/duijavagen not present yet; skipping the generator target")
endif()

# The dui source tree is only an input to the generator: it regenerates the checked-in
# bindings and the drift test re-runs it.
if(NOT DEFINED DUI_SRC)
  set(DUI_SRC "${CMAKE_CURRENT_SOURCE_DIR}/../dui" CACHE PATH "dui source tree (input for the binding generator)")
endif()

# ---------------------------------------------------------------------------
# Examples and tests
#
# Each is an ordinary Java program compiled against build/classes. The launcher flags
# carry the macOS main-thread requirement (-XstartOnFirstThread) and the FFM native
# access grant; ctest uses exactly the same command line as a human would.
# ---------------------------------------------------------------------------
function(dui_java_add_program target main_class)
  cmake_parse_arguments(P "" "OUTPUT_DIR;WORKING_DIR" "SOURCES" ${ARGN})
  set(classes_dir "${CMAKE_CURRENT_BINARY_DIR}/${P_OUTPUT_DIR}/classes")
  set(stamp "${CMAKE_CURRENT_BINARY_DIR}/${P_OUTPUT_DIR}/.stamp")
  add_custom_command(
    OUTPUT "${stamp}"
    COMMAND "${CMAKE_COMMAND}" -E rm -rf "${classes_dir}"
    COMMAND "${CMAKE_COMMAND}" -E make_directory "${classes_dir}"
    COMMAND "${DUI_JAVA_JAVAC}" --release ${DUI_JAVA_RELEASE} -encoding UTF-8
            -cp "${DUI_JAVA_CLASSES_DIR}" -d "${classes_dir}" ${P_SOURCES}
    COMMAND "${CMAKE_COMMAND}" -E touch "${stamp}"
    DEPENDS ${P_SOURCES} "${DUI_JAVA_SOURCES_STAMP}"
    COMMENT "Compiling ${target}"
    VERBATIM)
  add_custom_target(${target} ALL DEPENDS "${stamp}")
  add_dependencies(${target} dui_java_library)
  set(${target}_CLASSES_DIR "${classes_dir}" PARENT_SCOPE)
  set(${target}_MAIN_CLASS "${main_class}" PARENT_SCOPE)
endfunction()

# Hello: the canonical example, with a --smoke run.
if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/examples/Hello/src")
  file(GLOB_RECURSE DUI_JAVA_HELLO_SOURCES CONFIGURE_DEPENDS
    "${CMAKE_CURRENT_SOURCE_DIR}/examples/Hello/src/*.java")
  dui_java_add_program(dui_java_example_hello "duijava.examples.hello.Hello"
    OUTPUT_DIR "examples/Hello" SOURCES ${DUI_JAVA_HELLO_SOURCES})
endif()

# HelloXml: XML layout mode, with a --smoke run.
if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/examples/HelloXml/src")
  file(GLOB_RECURSE DUI_JAVA_HELLOXML_SOURCES CONFIGURE_DEPENDS
    "${CMAKE_CURRENT_SOURCE_DIR}/examples/HelloXml/src/*.java")
  dui_java_add_program(dui_java_example_helloxml "duijava.examples.helloxml.HelloXml"
    OUTPUT_DIR "examples/HelloXml" SOURCES ${DUI_JAVA_HELLOXML_SOURCES})
endif()

# Controls: the port of pydui/dui's controls showcase.
if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/examples/Controls/src")
  file(GLOB_RECURSE DUI_JAVA_CONTROLS_SOURCES CONFIGURE_DEPENDS
    "${CMAKE_CURRENT_SOURCE_DIR}/examples/Controls/src/*.java")
  dui_java_add_program(dui_java_example_controls "duijava.examples.controls.Controls"
    OUTPUT_DIR "examples/Controls" SOURCES ${DUI_JAVA_CONTROLS_SOURCES})
endif()

# Unit tests: everything that does not need dui's global state.
if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/tests/UnitTests/src")
  file(GLOB_RECURSE DUI_JAVA_UNIT_SOURCES CONFIGURE_DEPENDS
    "${CMAKE_CURRENT_SOURCE_DIR}/tests/UnitTests/src/*.java")
  dui_java_add_program(dui_java_unit_tests "duijava.UnitTests"
    OUTPUT_DIR "tests/UnitTests" SOURCES ${DUI_JAVA_UNIT_SOURCES})
endif()

# GUI harness: every GUI scenario on the process main thread, one Startup/Shutdown.
if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/tests/GuiHarness/src")
  file(GLOB_RECURSE DUI_JAVA_HARNESS_SOURCES CONFIGURE_DEPENDS
    "${CMAKE_CURRENT_SOURCE_DIR}/tests/GuiHarness/src/*.java")
  dui_java_add_program(dui_java_gui_harness "duijava.GuiHarness"
    OUTPUT_DIR "tests/GuiHarness" SOURCES ${DUI_JAVA_HARNESS_SOURCES})
endif()

enable_testing()

if(TARGET duijavagen)
  add_test(NAME generated_bindings_up_to_date
    COMMAND "${DUI_JAVA_JAVA}" -cp "${DUI_JAVAGEN_CLASSES_DIR}"
            duijavagen.Main --dui-src "${DUI_SRC}" --out "${CMAKE_CURRENT_SOURCE_DIR}" --all --check
    WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}")
  set_tests_properties(generated_bindings_up_to_date PROPERTIES TIMEOUT 600)
endif()

if(TARGET dui_java_unit_tests)
  add_test(NAME java_unit_tests
    COMMAND "${DUI_JAVA_JAVA}" ${DUI_JAVA_LAUNCH_FLAGS}
            -cp "${DUI_JAVA_CLASSES_DIR}:${dui_java_unit_tests_CLASSES_DIR}"
            duijava.UnitTests)
  set_tests_properties(java_unit_tests PROPERTIES
    TIMEOUT 300
    WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}"
    ENVIRONMENT "DUIJAVA_NATIVE=${DUI_JAVA_NATIVE_DIR}/${CMAKE_SHARED_LIBRARY_PREFIX}dui_java${CMAKE_SHARED_LIBRARY_SUFFIX}")
endif()

if(TARGET dui_java_gui_harness)
  add_test(NAME gui_harness
    COMMAND "${DUI_JAVA_JAVA}" ${DUI_JAVA_LAUNCH_FLAGS}
            -cp "${DUI_JAVA_CLASSES_DIR}:${dui_java_gui_harness_CLASSES_DIR}"
            duijava.GuiHarness)
  set_tests_properties(gui_harness PROPERTIES
    TIMEOUT 300
    WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}"
    ENVIRONMENT "DUIJAVA_NATIVE=${DUI_JAVA_NATIVE_DIR}/${CMAKE_SHARED_LIBRARY_PREFIX}dui_java${CMAKE_SHARED_LIBRARY_SUFFIX}")
endif()

if(TARGET dui_java_example_hello)
  add_test(NAME example_Hello_smoke
    COMMAND "${DUI_JAVA_JAVA}" ${DUI_JAVA_LAUNCH_FLAGS}
            -cp "${DUI_JAVA_CLASSES_DIR}:${dui_java_example_hello_CLASSES_DIR}"
            duijava.examples.hello.Hello --smoke)
  set_tests_properties(example_Hello_smoke PROPERTIES
    TIMEOUT 180
    WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}"
    ENVIRONMENT "DUIJAVA_NATIVE=${DUI_JAVA_NATIVE_DIR}/${CMAKE_SHARED_LIBRARY_PREFIX}dui_java${CMAKE_SHARED_LIBRARY_SUFFIX}")
endif()

if(TARGET dui_java_example_helloxml)
  add_test(NAME example_HelloXml_smoke
    COMMAND "${DUI_JAVA_JAVA}" ${DUI_JAVA_LAUNCH_FLAGS}
            -cp "${DUI_JAVA_CLASSES_DIR}:${dui_java_example_helloxml_CLASSES_DIR}"
            duijava.examples.helloxml.HelloXml --smoke)
  set_tests_properties(example_HelloXml_smoke PROPERTIES
    TIMEOUT 180
    WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}"
    ENVIRONMENT "DUIJAVA_NATIVE=${DUI_JAVA_NATIVE_DIR}/${CMAKE_SHARED_LIBRARY_PREFIX}dui_java${CMAKE_SHARED_LIBRARY_SUFFIX};DUIJAVA_EXAMPLE_RESOURCES=${CMAKE_CURRENT_SOURCE_DIR}/examples/HelloXml/resources")
endif()

if(TARGET dui_java_example_controls)
  add_test(NAME example_Controls_smoke
    COMMAND "${DUI_JAVA_JAVA}" ${DUI_JAVA_LAUNCH_FLAGS}
            -cp "${DUI_JAVA_CLASSES_DIR}:${dui_java_example_controls_CLASSES_DIR}"
            duijava.examples.controls.Controls --smoke)
  set_tests_properties(example_Controls_smoke PROPERTIES
    TIMEOUT 240
    WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}"
    ENVIRONMENT "DUIJAVA_NATIVE=${DUI_JAVA_NATIVE_DIR}/${CMAKE_SHARED_LIBRARY_PREFIX}dui_java${CMAKE_SHARED_LIBRARY_SUFFIX}")
endif()

# Unit tests, second half: the reflection/API-surface and argument-validation checks
# ported from DuiSharp's xUnit suite.
if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/tests/UnitTests/src/duijava/UnitTestsSurface.java")
  file(GLOB_RECURSE DUI_JAVA_UNIT_SURFACE_SOURCES CONFIGURE_DEPENDS
    "${CMAKE_CURRENT_SOURCE_DIR}/tests/UnitTests/src/duijava/UnitTestsSurface.java")
  dui_java_add_program(dui_java_unit_surface "duijava.UnitTestsSurface"
    OUTPUT_DIR "tests/UnitTestsSurface" SOURCES ${DUI_JAVA_UNIT_SURFACE_SOURCES})
  add_test(NAME java_unit_surface
    COMMAND "${DUI_JAVA_JAVA}" ${DUI_JAVA_LAUNCH_FLAGS}
            -cp "${DUI_JAVA_CLASSES_DIR}:${dui_java_unit_surface_CLASSES_DIR}"
            duijava.UnitTestsSurface)
  set_tests_properties(java_unit_surface PROPERTIES
    TIMEOUT 300
    WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}"
    ENVIRONMENT "DUIJAVA_NATIVE=${DUI_JAVA_NATIVE_DIR}/${CMAKE_SHARED_LIBRARY_PREFIX}dui_java${CMAKE_SHARED_LIBRARY_SUFFIX}")
endif()
