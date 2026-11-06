# FlashVoice 已完成清单（按版本）

> **维护规则**
> - 本文件记录**已完成**的任务，按版本归档；待办项统一放在 `docs/todo.md`。
> - 完成待办时：从 `todo.md` 删除该项，在本文对应版本小节下新增一条，注明日期与 commit。
> - 版本号为逻辑里程碑；仓库发布时打 `vX.Y.Z` tag。v0.1.0–v0.4.0 为按提交历史回溯整理，
>   尚未打 tag。
> - 同一项若跨多个版本迭代，只在"最终交付该能力"的版本下记录，后续修复记在修复所在版本。

最后更新：2026-11-06

## 版本总览

| 版本 | 日期 | 主题 | 状态 |
|---|---|---|---|
| v0.1.0 | 2026-11-06 | 工程底座 + 第一阶段（Android IME / RIME / iOS 代码 / RN 壳） | 已完成 |
| v0.2.0 | 2026-11-06 | P1 输入体验：智能联想、键盘尺寸、顶部工具栏 | 已完成 |
| v0.3.0 | 2026-11-06 | P2 语音输入：Android LiveKit + mock 网关 | 已完成（iOS 语音方案定案） |
| v0.4.0 | 2026-11-06 | Android 发布可用性 + 安全加固 + 评审修复 | 已完成 |
| v0.5.0 | — | Android 键盘交互优化（底部留白 / 拖拽尺寸 / 候选展开等） | 进行中（见 todo.md） |
| v0.6.0 | — | iOS 端补齐（Xcode target / 部署 / 设置桥） | 未开始 |
| v1.0.0 | — | 发布准备（R8 / 测试 / 签名 / 许可证 / CI） | 未开始 |

---

## v0.1.0 — 工程底座与第一阶段（2026-11-06）

### 仓库与依赖

- 初始化 Monorepo 与目录结构（RN 主应用 / `android/` / `ios/` / `native-core/` / `shared/` / `scripts/` / `docs/`）。
- 引入并锁定子模块：`vendor/librime@1.17.0`（含 Boost / leveldb / opencc / marisa / snappy / yaml-cpp）、
  `vendor/librime-lua`（含 thirdparty）、`vendor/snappy`、`vendor/rime-ice`。
- 建立共享配置单一事实源：`shared/ime-config/theme.json`、`keyboard-layout.json`、`settings-defaults.json`。

### Android

- `InputMethodService` 接入：`FlashVoiceImeService` + 自绘 `KeyboardView`（QWERTY、Shift 三态）+
  `CandidateBarView` + `ToolbarView` 骨架。
- `RimeEngine` / `RimeNative` / JNI 封装（`native-core/android/jni/rime_jni.cc`），
  CMake 超构建 + `scripts/build-rime-android.sh`（arm64-v8a / armeabi-v7a / x86_64）。
- `RimeDeployer`：assets 内 `rime-ice` 数据首次复制到私有目录、版本幂等同步、模糊音 patch 写入、
  维护线程部署；`configVersion` 变更触发重部署。
- 输入行为：小写进 RIME 组词、大写直出英文、空格上屏首选、回车/回退语义、标点走 punctuator。
- 模糊拼音设置链路（设置页勾选 → patch → 重部署）。

### iOS

- `KeyboardExtension` Swift 源码：`KeyboardViewController` / `KeyboardView` / 主题与候选栏骨架。
- `RimeBridge.mm/.h`（Obj-C++ 封装 rime_api，与 Android 同语义）。
- `scripts/build-rime-ios.sh` 与 `docs/macos-build.md`（构建步骤、App Group、内存注意事项）。
- 说明：Xcode 工程接入 target 留待 v0.6.0。

### RN 主应用与工程保障

- Onboarding（启用键盘 / 切换默认输入法）与 Settings（主题、模糊音、键盘尺寸、语音）页面。
- `KeyboardSettingsModule`（Android）读写共享 SharedPreferences；`getLaunchTarget` 支持工具栏跳设置页。
- 敏感信息提交护栏：`scripts/check-secrets.sh` + `scripts/githooks/pre-commit`，
  两台机器通过 `core.hooksPath` 启用。
- 桥协议文档 `native-core/protocol/rime-bridge-protocol.md`。

---

## v0.2.0 — P1 输入体验（2026-11-06）

- **智能联想**：接入 `librime-predict`，生成 `predict.db` 随包；上屏后给出接续候选，
  空格选首选、回退取消联想；设置页可开关（`predictEnabled`，变更触发重部署）。
- **键盘尺寸可调**：`keyboardHeightDp`（36–64）与 `keyboardWidthPct`（80–100）入 SharedPreferences，
  RN 设置页步进调整，键盘按占屏比居中显示；纯 UI 变更不触发 RIME 重部署。
- **顶部工具栏**：日夜切换（写显式 light/dark）、打开设置页、简繁切换（RIME
  `traditionalization` 运行时选项）、键盘大小入口。
- 键盘重建指纹（`uiSignature`）：主题/尺寸/触感/按键音变化时 `onStartInputView` 自动重建视图。

---

## v0.3.0 — P2 语音输入（2026-11-06）

- **Android 键盘内语音**：接入 `io.livekit:livekit-android` 与 `@livekit/react-native-webrtc`；
  `VoiceInputController` 管理连接、麦克风发布、DataChannel 消息（`asr.partial` / `asr.final` /
  `asr.error`）、断线清理。
- **键盘交互**：🎤 键按需连接、聆听中高亮、partial 提示、final 直接上屏并继续聆听；
  切换输入法/收起键盘强制断开。
- **权限**：`RECORD_AUDIO` 经透明 `VoicePermissionActivity` 申请（授权后再点一次开始）。
- **设置项**：`voiceGatewayUrl` / `voiceToken`，RN 设置页保存；Token 不回传明文。
- **联调工具**：`scripts/mock-asr-agent/`（mock 网关 + Token 生成器）与
  `src/features/voice/VoiceTestScreen.tsx` 主应用测试页。
- **iOS 方案定案（P2-M3）**：键盘扩展无法访问麦克风，语音能力放在 RN 主应用；
  键盘侧不提供录音入口。

---

## v0.4.0 — Android 发布可用性与安全加固（2026-11-06）

### 构建与发布

- **release APK 可独立安装运行**：内嵌 Hermes bundle（不再依赖 Metro），
  README 区分 debug（需 Metro）与 release（独立运行）并给出安装命令。
- **LiveKit 重复类修复**：`android/build.gradle` 新增 `patchLivekitWebrtcSources`，
  构建期生成打过补丁的 webrtc 源码副本（剔除 `Camera1Helper`/`Camera2Helper` shim，
  改调 Kotlin Companion），模块改 `compileOnly`，解决 `mergeDexRelease` 冲突。
- **lint 隐式依赖修复**：lint 变体补齐 `syncRimeIceData` / `syncImeConfig` 依赖。
- **明文流量开关**：新增 `-PallowCleartext=true`，release 联调局域网 `ws://` 网关时使用。
- **签名入口**：支持 `android/keystore.properties` 正式签名，缺省回退 debug（仅自测）。
- **ABI 清理**：`reactNativeArchitectures` 去掉无 librime 产物的 x86；release 产物验证
  含双 ABI `.so`、`index.android.bundle`、`assets/ime-data`、`ime-config`，`usesCleartextTraffic=true`。
- **依赖固定**：`@livekit/react-native` 3.1.0、`@livekit/react-native-webrtc` 150.1.1。
- **.gitignore**：忽略构建日志、`keystore.properties`、`*.jks`。

### 交互与可访问性修复

- 候选栏改为真正的水平布局（拼音回显 / 上一页 / 候选滚动区 / 下一页），补 `‹` `›` 翻页键；
  修复 `applyTheme` 之前 `clear()`/`showHint()` 触发的 `lateinit` 崩溃。
- Shift 三态：Android / iOS 仅 `SINGLE` 输入后回落，`LOCK` 保持锁定。
- 自绘按键补 `contentDescription` 与 `importantForAccessibility`，触摸与 TalkBack 统一走 `performClick()`。
- iOS 特殊键（`⇧` / `⌫` / 符号等）补 `setTitle`，修复空白键帽。

### 稳定性与安全

- **引擎锁模型**：`ready` 改为 `@Volatile`；部署/配置变更期间 `ready=false`，输入路径快速失败
  降级直出字母，按键不再排队等锁导致 IME 无响应；锁内二次检查消除竞态。
- **语音 Token 加密**：新增 `SecretStore`（Android Keystore AES-256/GCM，`enc:v1:` 格式），
  兼容旧明文，Keystore 异常回退明文，解密失败返回空串；`SettingsStore` 读写走加密路径。
- **日志脱敏**：网关消息解析失败不再打印原文，仅记录长度。
- **JNI 优化**：缓存 `RimeContextData` / `RimeStatusData` / `String` 的 `GlobalRef` 与 `methodID`，
  避免每次按键重复 `FindClass`/`GetMethodID`；修复 `nativePeekCommit` 未调用 `free_commit` 的泄漏。
- **仓库卫生**：联想语料中间产物 `essay.t2s.txt` 从 `vendor/rime-essay` 子模块移到
  `native-core/data/` 并忽略，子模块不再长期 dirty。

### 交付

- 生成并验证 release APK（arm64-v8a + armeabi-v7a，约 81.3MB，debug 签名，可自测安装）。
- 创建 GitHub 仓库并推送：`Cdexs/flashvoice-app`（private，`main` 分支）。

---

## v0.5.0 — Android 键盘交互优化

（进行中，完成项将在此追加）

---

## v0.6.0 — iOS 端补齐

（未开始）

---

## v1.0.0 — 发布准备

（未开始）
