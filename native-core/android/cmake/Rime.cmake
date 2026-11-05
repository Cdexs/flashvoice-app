# SPDX-FileCopyrightText: 2015 - 2024 Rime community
# SPDX-License-Identifier: GPL-3.0-or-later
#
# FlashVoice: adapted from Trime (app/src/main/jni/cmake/Rime.cmake)
# 只保留 librime-lua 插件（雾凇拼音的日期/计算器等 Lua 功能依赖它）。
# Windows 无开发者模式时符号链接可能失败，一律回退为 configure 期目录拷贝。

set(VENDOR_DIR "${CMAKE_CURRENT_LIST_DIR}/../../../vendor")
set(LIBRIME_DIR "${VENDOR_DIR}/librime")
set(LUA_PLUGIN_DIR "${VENDOR_DIR}/librime-lua")
set(LUA_DEPS_DIR "${VENDOR_DIR}/librime-lua-deps")

set(RIME_PLUGINS librime-lua librime-predict)

# librime 的 CMakeLists 通过 find_path(X11Keysym X11/keysym.h) 定位 keysym 头，
# 预设该变量即可短路搜索（同 Trime 顶层做法）
set(X11Keysym "${LIBRIME_DIR}/include")
include_directories("${X11Keysym}")

# 把插件放进 librime/plugins/，librime 的 CMake 会自动发现并一起构建（静态插件）
foreach(plugin ${RIME_PLUGINS})
  if(NOT EXISTS "${LIBRIME_DIR}/plugins/${plugin}/CMakeLists.txt")
    if(CMAKE_HOST_UNIX)
      file(CREATE_LINK "${VENDOR_DIR}/${plugin}"
           "${LIBRIME_DIR}/plugins/${plugin}" SYMBOLIC)
    endif()
  endif()
  if(NOT EXISTS "${LIBRIME_DIR}/plugins/${plugin}/CMakeLists.txt")
    file(COPY "${VENDOR_DIR}/${plugin}/"
         DESTINATION "${LIBRIME_DIR}/plugins/${plugin}")
  endif()
endforeach()

# librime-lua 的 thirdparty（lua 运行时，thirdparty 分支，含 lua5.4）
if(NOT EXISTS "${LIBRIME_DIR}/plugins/librime-lua/thirdparty/lua5.4")
  if(CMAKE_HOST_UNIX)
    file(CREATE_LINK "${LUA_DEPS_DIR}"
         "${LIBRIME_DIR}/plugins/librime-lua/thirdparty" SYMBOLIC)
  endif()
  if(NOT EXISTS "${LIBRIME_DIR}/plugins/librime-lua/thirdparty/lua5.4")
    file(COPY "${LUA_DEPS_DIR}/"
         DESTINATION "${LIBRIME_DIR}/plugins/librime-lua/thirdparty")
  endif()
endif()

option(BUILD_TEST "" OFF)
option(BUILD_STATIC "" ON)
add_subdirectory("${LIBRIME_DIR}" "${CMAKE_BINARY_DIR}/librime")

# librime 开了 -Werror；opencc 头文件里有 std::iterator 废弃告警，需关掉
# （同 Trime 的处理）。MSVC 不认识 GCC 风格参数，仅在 clang/gcc 下启用。
if(NOT MSVC)
  target_compile_options(
    rime-static PRIVATE
    "-ffile-prefix-map=${CMAKE_CURRENT_LIST_DIR}=."
    "-Wno-error=deprecated-declarations")
  target_compile_options(
    rime-lua-objs PRIVATE
    "-ffile-prefix-map=${CMAKE_CURRENT_LIST_DIR}=."
    "-Wno-error=deprecated-declarations")
endif()
