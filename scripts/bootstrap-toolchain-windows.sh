#!/usr/bin/env bash
# FlashVoice 本机工具链引导脚本（Windows + Git Bash）
# 用途：安装 Android 构建所需的 JDK 17 + Android SDK/NDK/CMake，全部装在 D:\Android 下（不动 C 盘、不污染系统）
# 可重复执行：每一步都幂等（已存在则跳过）
set -euo pipefail

DROOT=/d/Android
SDK="$DROOT/Sdk"
TAR="/c/Windows/System32/tar.exe"   # Windows 自带 bsdtar，支持 zip；Git Bash 的 GNU tar 不支持
[ -f "$TAR" ] || TAR=tar
SDKM="$SDK/cmdline-tools/latest/bin/sdkmanager.bat"

mkdir -p "$DROOT/tmp"

echo "[1/4] JDK 17 (Temurin)"
if [ ! -x "$DROOT/jdk17/bin/java.exe" ]; then
  [ -f "$DROOT/tmp/jdk17.zip" ] || curl -sL -o "$DROOT/tmp/jdk17.zip" \
    "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse"
  "$TAR" -xf "$DROOT/tmp/jdk17.zip" -C "$DROOT"
  rm -rf "$DROOT/jdk17"
  mv "$DROOT"/jdk-17* "$DROOT/jdk17"
fi
"$DROOT/jdk17/bin/java.exe" -version

echo "[2/4] Android cmdline-tools"
if [ ! -f "$SDKM" ]; then
  [ -f "$DROOT/tmp/cmdtools.zip" ] || curl -sL -o "$DROOT/tmp/cmdtools.zip" \
    "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip"
  mkdir -p "$SDK/cmdline-tools"
  "$TAR" -xf "$DROOT/tmp/cmdtools.zip" -C "$SDK/cmdline-tools"
  [ -d "$SDK/cmdline-tools/latest" ] || mv "$SDK/cmdline-tools/cmdline-tools" "$SDK/cmdline-tools/latest"
fi

echo "[3/4] SDK 组件（licenses + platform-tools/android-36/build-tools/NDK/CMake）"
export JAVA_HOME='D:\Android\jdk17'
export PATH="/d/Android/jdk17/bin:$PATH"
yes | "$SDKM" --sdk_root='D:\Android\Sdk' --licenses || true
"$SDKM" --sdk_root='D:\Android\Sdk' \
  "platform-tools" "platforms;android-36" "build-tools;36.0.0" \
  "ndk;27.1.12297006" "cmake;3.22.1"

echo "[4/4] 环境变量提示（建议写入 Windows 用户环境变量）："
echo '  ANDROID_HOME=D:\Android\Sdk'
echo '  JAVA_HOME=D:\Android\jdk17'
echo "=== TOOLCHAIN READY ==="
ls "$SDK"
