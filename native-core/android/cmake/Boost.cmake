# SPDX-FileCopyrightText: 2015 - 2024 Rime community
# SPDX-License-Identifier: GPL-3.0-or-later
#
# FlashVoice: adapted from Trime (app/src/main/jni/cmake/Boost.cmake)
# Deps are extracted under ${CMAKE_SOURCE_DIR}/.deps instead of the source dir.

set(BOOST_VERSION 1.92.0)
file(MAKE_DIRECTORY "${CMAKE_SOURCE_DIR}/.deps")

if(NOT EXISTS "${CMAKE_SOURCE_DIR}/.deps/boost-${BOOST_VERSION}.tar.xz")
  message(STATUS "Downloading Boost ${BOOST_VERSION} ......")
  file(
    DOWNLOAD
    "https://github.com/boostorg/boost/releases/download/boost-${BOOST_VERSION}/boost-${BOOST_VERSION}-cmake.tar.xz"
    "${CMAKE_SOURCE_DIR}/.deps/boost-${BOOST_VERSION}.tar.xz"
    EXPECTED_HASH
      SHA256=9bed76128d4e46755dbe818487788c6fceb6f72b378f4daa49b7e1e600d9088d
    SHOW_PROGRESS)
endif()

if(NOT EXISTS "${CMAKE_SOURCE_DIR}/.deps/boost")
  message(STATUS "Extracting Boost ${BOOST_VERSION} ......")
  file(ARCHIVE_EXTRACT
       INPUT "${CMAKE_SOURCE_DIR}/.deps/boost-${BOOST_VERSION}.tar.xz"
       DESTINATION "${CMAKE_SOURCE_DIR}/.deps")
  file(RENAME "${CMAKE_SOURCE_DIR}/.deps/boost-${BOOST_VERSION}"
       "${CMAKE_SOURCE_DIR}/.deps/boost")
endif()

# librime 所需的全部 boost 组件（与 Trime 保持一致）
set(BOOST_INCLUDE_LIBRARIES
    algorithm
    crc
    dll
    interprocess
    preprocessor
    range
    regex
    scope_exit
    signals2
    utility
    uuid
    vmd)

add_subdirectory("${CMAKE_SOURCE_DIR}/.deps/boost"
                 "${CMAKE_BINARY_DIR}/boost-build" EXCLUDE_FROM_ALL)
