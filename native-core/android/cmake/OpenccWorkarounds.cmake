# SPDX-FileCopyrightText: 2015 - 2024 Rime community
# SPDX-License-Identifier: GPL-3.0-or-later
#
# FlashVoice: adapted from Trime (app/src/main/jni/cmake/OpenccWorkarounds.cmake)
# OpenCC 以 add_subdirectory 方式构建时不会把头文件放进 binary dir，手动补齐。

file(GLOB LIBOPENCC_HEADERS
     "${VENDOR_DIR}/librime/deps/opencc/src/*.hpp")
file(COPY ${LIBOPENCC_HEADERS}
     DESTINATION "${CMAKE_BINARY_DIR}/include/opencc")

# opencc_config.h 是 configure 期生成的头，librime-lua 编译 opencc 桥时也要用
file(GLOB LIBOPENCC_GENERATED "${CMAKE_BINARY_DIR}/opencc-build/src/*.h")
file(COPY ${LIBOPENCC_GENERATED}
     DESTINATION "${CMAKE_BINARY_DIR}/include/opencc")
