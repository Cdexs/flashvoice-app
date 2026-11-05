#!/usr/bin/env bash
# FlashVoice 敏感信息过滤护栏（双机通用：Git Bash / macOS）
#
# 用法:
#   bash scripts/check-secrets.sh              # 扫描 git 暂存区（pre-commit 调用）
#   bash scripts/check-secrets.sh <path>...    # 扫描指定文件或目录
#   bash scripts/check-secrets.sh --all        # 扫描全部 git 跟踪文件
#
# 规则：发现疑似敏感信息输出 文件:行号 + 规则名（值打码），退出码 1 阻断提交。
# 误报处理：在 ALLOWLIST 里放行（按行内容匹配），不要绕过钩子。
set -uo pipefail

MODE="staged"
TARGETS=()
for arg in "$@"; do
  case "$arg" in
    --all) MODE="all" ;;
    *) TARGETS+=("$arg"); MODE="paths" ;;
  esac
done

# 跳过的文件模式（构建产物 / 二进制 / 依赖清单）
SKIP_RE='(^|/)(\.git/|node_modules/|build/|\.gradle/|\.deps/|build-android/|build-host/|package-lock\.json$|.*\.(png|jpg|jpeg|gif|webp|so|jar|keystore|bin|ocd2| prism\.bin)$)'

# 规则（名称~正则）。注意保持 GNU grep -E 与 BSD grep -E 兼容。
RULES=(
  "私钥文件~-----BEGIN [A-Z ]*PRIVATE KEY-----"
  "AWS访问密钥~AKIA[0-9A-Z]{16}"
  "GitHub令牌~gh[pousr]_[A-Za-z0-9]{20,}"
  "GitHub细粒度令牌~github_pat_[A-Za-z0-9_]{20,}"
  "OpenAI风格密钥~sk-[A-Za-z0-9_-]{20,}"
  "Google API密钥~AIza[0-9A-Za-z_-]{30,}"
  "Slack令牌~xox[baprs]-[A-Za-z0-9-]{10,}"
  "JWT令牌(LiveKit等)~eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{5,}"
  "URL内嵌凭据~[a-z][a-z0-9+.-]*://[^/@\s:'\"]+:[^@\s:'\"]{4,}@"
  "硬编码密钥赋值~(api[_-]?key|apikey|secret|access[_-]?token|auth[_-]?token|app[_-]?secret|client[_-]?secret)[\"']?\s*[:=]\s*[\"']?[A-Za-z0-9+/_-]{16,}"
  "硬编码密码赋值~(passwd|password|pwd)\s*[:=]\s*[\"']?[A-Za-z0-9+/_-]{8,}"
  "内网服务地址~(192\.168|10\.\d{1,3}\.\d{1,3}|172\.(1[6-9]|2\d|3[01]))\.\d{1,3}\.\d{1,3}(:\d+)?"
)

# 允许清单：整行匹配任一模式则放行（文档示例 / 占位符 / 环境变量注入等）
ALLOW_RE='(YOUR_|<your|your[-_]|示例|占位|changeme|CHANGEME|xxx{2,}|\$\{|\{%|process\.env|BuildConfig|System\.getenv|placeholder|dummy|sample|TODO|FIXME|127\.0\.0\.1|localhost|0\.0\.0\.0|schemas\.android|w3\.org|xmlns|android\.com|gradle\.org|reactnative\.dev|github\.com/|userContent|192\.168\.1\.0|10\.0\.2\.2)'

collect_files() {
  if [ "$MODE" = "paths" ]; then
    printf '%s\n' "${TARGETS[@]}"
  elif [ "$MODE" = "all" ]; then
    git ls-files
  else
    # 暂存区中新增或修改的文件
    git diff --cached --name-only --diff-filter=ACMR
  fi
}

FOUND=0
checked=0
while IFS= read -r f; do
  [ -z "$f" ] && continue
  case "$f" in
    scripts/check-secrets.sh|scripts/githooks/pre-commit) continue ;; # 规则文件自身含样例正则
  esac
  if echo "$f" | grep -qE "$SKIP_RE"; then continue; fi
  [ -f "$f" ] || continue
  checked=$((checked + 1))
  for rule in "${RULES[@]}"; do
    name="${rule%%~*}"
    regex="${rule#*~}"
    hits=$(grep -anE -i "$regex" "$f" 2>/dev/null || true)
    if [ -n "$hits" ]; then
      while IFS= read -r hit; do
        [ -z "$hit" ] && continue
        line_content="${hit#*:}"
        if echo "$line_content" | grep -qE "$ALLOW_RE"; then continue; fi
        if [ "$FOUND" -eq 0 ]; then
          echo "❌ 检测到疑似敏感信息："
        fi
        masked=$(echo "$line_content" | sed -E "s/(['\":= ])[A-Za-z0-9+/_-]{8,}/\1****/g" | cut -c1-100)
        echo "  [$name] $f:${hit%%:*} -> $masked"
        FOUND=$((FOUND + 1))
      done <<< "$hits"
    fi
  done
done < <(collect_files | sort -u)

echo ""
echo "已扫描 $checked 个文件。"
if [ "$FOUND" -gt 0 ]; then
  echo "共 $FOUND 处疑似敏感信息。请清理后重试；确认误报请在 scripts/check-secrets.sh 的 ALLOW_RE 放行。"
  exit 1
fi
echo "✅ 未发现敏感信息。"
exit 0
