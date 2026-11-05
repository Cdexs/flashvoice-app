#!/usr/bin/env bash
# FlashVoice: 把 vendor/rime-ice 同步为 iOS 侧可打包的 ime-data 目录
# （Android 由 gradle 任务 syncRimeIceData 自动完成；iOS 在 macOS 上构建前跑本脚本）
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC="$REPO_ROOT/vendor/rime-ice"
DEST="$REPO_ROOT/ios/KeyboardExtension/Resources/ime-data"

rm -rf "$DEST"
mkdir -p "$DEST"
cd "$SRC"
cp *.yaml *.txt "$DEST/" 2>/dev/null || true
cp -R lua cn_dicts en_dicts opencc "$DEST/"
VERSION="$(git rev-parse --short HEAD)"
echo "$VERSION" > "$DEST/rime-version.txt"

echo "=== synced rime-ice@$VERSION -> $DEST ==="
du -sh "$DEST"
