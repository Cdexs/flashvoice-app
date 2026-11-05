# FlashVoice RIME 引擎超构建（Android NDK）
#
# 产物：libflashvoice_rime.so —— 单个 fat so，包含
#   JNI 封装 + librime(static) + librime-lua 插件 + glog/yaml-cpp/leveldb/marisa/opencc/snappy
#
# 构建方式见 scripts/build-rime-android.sh
# 布局改造自 Trime（GPL-3.0-or-later）: https://github.com/osfans/trime
cmake_minimum_required(VERSION 3.22.1)
project(flashvoice-rime VERSION 0.1.0 LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
# reproducible build
add_link_options("LINKER:--build-id=none")

set(CMAKE_MODULE_PATH "${CMAKE_CURRENT_SOURCE_DIR}/cmake"
                      "${VENDOR_DIR}/librime/cmake"
                      ${CMAKE_MODULE_PATH})
set(VENDOR_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../vendor")

option(BUILD_SHARED_LIBS "" OFF)
option(BUILD_TESTING "" OFF)

include(Boost)

# ---- glog ----
option(WITH_GFLAGS "Use gflags" OFF)
option(WITH_GTEST "Use googletest" OFF)
# NDK 自带的 libunwind 头存在但无目标库，禁用 unwind driver（同 Trime）
set(WITH_UNWIND none CACHE STRING "unwind driver" FORCE)
add_subdirectory("${VENDOR_DIR}/librime/deps/glog" "glog-build")
target_compile_options(
  glog_internal PRIVATE
  "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=.")

# ---- yaml-cpp ----
option(YAML_CPP_BUILD_TOOLS "" OFF)
option(YAML_CPP_BUILD_TESTS "" OFF)
option(YAML_CPP_BUILD_CONTRIB "" OFF)
option(YAML_CPP_INSTALL "" OFF)
add_subdirectory("${VENDOR_DIR}/librime/deps/yaml-cpp" "yaml-cpp-build")

# ---- snappy（leveldb 压缩支持） ----
option(SNAPPY_BUILD_TESTS "" OFF)
option(SNAPPY_BUILD_BENCHMARKS "" OFF)
option(SNAPPY_INSTALL "" OFF)
set(HAVE_SNAPPY TRUE)
add_subdirectory("${VENDOR_DIR}/snappy" "snappy-build")

# ---- leveldb ----
option(LEVELDB_BUILD_TESTS "" OFF)
option(LEVELDB_BUILD_BENCHMARKS "" OFF)
option(LEVELDB_INSTALL "" OFF)
add_subdirectory("${VENDOR_DIR}/librime/deps/leveldb" "leveldb-build")

# ---- marisa-trie ----
add_subdirectory("${VENDOR_DIR}/librime/deps/marisa-trie" "marisa-build")
set(LIBMARISA marisa)
option(USE_SYSTEM_MARISA "" ON)
target_compile_options(
  marisa PRIVATE
  "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=.")

# ---- OpenCC ----
add_subdirectory("${VENDOR_DIR}/librime/deps/opencc" "opencc-build")
include(OpenccWorkarounds)

# ---- X11 keysym 头（librime 自带） ----
include_directories("${VENDOR_DIR}/librime/include")

# ---- librime + librime-lua 插件 ----
include(Rime)

# ---- FlashVoice JNI 封装 ----
add_subdirectory(jni)
