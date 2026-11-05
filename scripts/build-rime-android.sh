#!/usr/bin/env bash
# FlashVoice: 构建 Android 端 RIME 引擎（libflashvoice_rime.so）
# 内容 = JNI 封装 + librime(static) + librime-lua 插件 + 全部依赖
# 产物输出到 android/app/src/main/jniLibs/<abi>/
#
# 用法:
#   bash scripts/build-rime-android.sh                 # 全部 ABI
#   ABIS="arm64-v8a" bash scripts/build-rime-android.sh # 指定 ABI
# 依赖: ANDROID_NDK_HOME（默认 D:\Android\Sdk\ndk\27.1.12297006）+ SDK cmake/ninja
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NDK="${ANDROID_NDK_HOME:-/d/Android/Sdk/ndk/27.1.12297006}"
SDK_CMAKE="$(dirname "$(ls /d/Android/Sdk/cmake/*/bin/cmake.exe 2>/dev/null | head -1)")"
export PATH="${SDK_CMAKE}:${PATH}"
CMAKE_BIN="${CMAKE:-cmake}"
ABIS="${ABIS:-arm64-v8a armeabi-v7a x86_64}"
BUILD_ROOT="$REPO_ROOT/native-core/android/build-android"
OUT_ROOT="$REPO_ROOT/android/app/src/main/jniLibs"
API="${ANDROID_API:-24}"

if [ ! -d "$NDK" ]; then
  echo "错误: NDK 不存在: $NDK（可用 ANDROID_NDK_HOME 指定）" >&2
  exit 1
fi

JOBS="$(nproc 2>/dev/null || echo 8)"

# ---- 宿主机 opencc_dict（opencc 数据构建步骤要在宿主机跑这个工具）----
# 交叉编译出的 opencc_dict 无法在 Windows 上运行，先用 VS 工具链编一个 host 版
HOST_BUILD="$REPO_ROOT/native-core/android/build-host"
HOST_TOOL="$HOST_BUILD/opencc/src/tools/Release"
if [ ! -f "$HOST_TOOL/opencc_dict.exe" ]; then
  echo "=== [host] building opencc_dict.exe (host toolchain) ==="
  "$CMAKE_BIN" -S "$REPO_ROOT/vendor/librime/deps/opencc" -B "$HOST_BUILD/opencc" \
    -G "Visual Studio 17 2022" -A x64 \
    -DCMAKE_BUILD_TYPE=Release \
    -DBUILD_SHARED_LIBS=OFF \
    -DENABLE_GTEST=OFF -DENABLE_BENCHMARK=OFF -DBUILD_PYTHON=OFF
  "$CMAKE_BIN" --build "$HOST_BUILD/opencc" --target opencc_dict --config Release -j "$JOBS"
fi
export PATH="$HOST_TOOL:$PATH"

for ABI in $ABIS; do
  # 清掉上次失败可能留下的残缺插件拷贝，并恢复 librime 自带的 plugins/CMakeLists.txt
  rm -rf "$REPO_ROOT/vendor/librime/plugins/librime-lua"
  git -C "$REPO_ROOT/vendor/librime" checkout -q -- plugins
  echo "=== [$ABI] configure ==="
  "$CMAKE_BIN" -S "$REPO_ROOT/native-core/android" -B "$BUILD_ROOT/$ABI" \
    -G Ninja \
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$ABI" \
    -DANDROID_PLATFORM="android-$API" \
    -DANDROID_STL=c++_static \
    -DBUILD_TOOLS=OFF
  echo "=== [$ABI] build (-j$JOBS) ==="
  "$CMAKE_BIN" --build "$BUILD_ROOT/$ABI" -j "$JOBS"
  mkdir -p "$OUT_ROOT/$ABI"
  cp "$BUILD_ROOT/$ABI/jni/libflashvoice_rime.so" "$OUT_ROOT/$ABI/"
  echo "=== [$ABI] done -> $OUT_ROOT/$ABI/libflashvoice_rime.so ==="
done

echo "=== ALL DONE ==="
ls -la "$OUT_ROOT"/*/libflashvoice_rime.so
