#!/usr/bin/env bash
# FlashVoice: 构建 iOS 端 librime（含 librime-lua）-> librime.xcframework
# 在 macOS 上运行（Windows 上不可用）。产物输出到 ios/Frameworks/librime.xcframework
#
# 依赖: Xcode + cmake (brew install cmake) + ninja (brew install ninja)
# 参考: Hamster 仓输入法的 librime iOS 构建（https://github.com/imfuxiao/Hamster）
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VENDOR="$REPO_ROOT/vendor"
BUILD_ROOT="$REPO_ROOT/native-core/ios/build"
OUT_DIR="$REPO_ROOT/ios/Frameworks"
PLATFORMS=("iphonesimulator" "iphoneos")
# P1 只出 arm64（Apple Silicon 模拟器 + 真机）；Intel 模拟器如需再加 x86_64

for PLATFORM in "${PLATFORMS[@]}"; do
  DEST="$BUILD_ROOT/$PLATFORM"
  cmake -S "$REPO_ROOT/native-core/ios" -B "$DEST" \
    -G Ninja -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_SYSTEM_NAME=iOS \
    "-DCMAKE_OSX_SYSROOT=$PLATFORM" \
    -DCMAKE_OSX_ARCHITECTURES=arm64 \
    -DCMAKE_INSTALL_PREFIX="$DEST/install"
  cmake --build "$DEST" -j "$(sysctl -n hw.ncpu)"
  cmake --install "$DEST"
done

# 合并为 xcframework（结构: librime + 头文件，具体由 ios CMake 的 install 规则生成静态库）
mkdir -p "$OUT_DIR"
rm -rf "$OUT_DIR/librime.xcframework"
xcodebuild -create-xcframework \
  -library "$BUILD_ROOT/iphonesimulator/install/lib/librime.a" \
  -library "$BUILD_ROOT/iphoneos/install/lib/librime.a" \
  -output "$OUT_DIR/librime.xcframework"

echo "=== DONE: $OUT_DIR/librime.xcframework ==="
