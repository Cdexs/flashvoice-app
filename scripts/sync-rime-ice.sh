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

# 智能联想库（native-core/data/predict.db，由 build-predict 流水线生成）
PREDICT_DB="$REPO_ROOT/native-core/data/predict.db"
if [ -f "$PREDICT_DB" ]; then
  cp "$PREDICT_DB" "$DEST/predict.db"
  echo "=== predict.db included ==="
fi

# 简繁转换数据（rime-ice traditionalization 依赖）
OPENCC_DIR="$REPO_ROOT/native-core/data/opencc"
if [ -d "$OPENCC_DIR" ]; then
  mkdir -p "$DEST/opencc"
  cp "$OPENCC_DIR"/*.json "$OPENCC_DIR"/*.ocd2 "$DEST/opencc/"
  echo "=== opencc s2t data included ==="
fi

echo "=== synced rime-ice@$VERSION -> $DEST ==="
du -sh "$DEST"
