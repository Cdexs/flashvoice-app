# FlashVoice 输入法

Android + iOS 双端拼音输入法。RIME 引擎（librime 1.17 + librime-lua）+ 雾凇拼音（rime-ice），
React Native 主应用（引导/设置），键盘面板两端原生实现（Android Kotlin IME / iOS Keyboard Extension）。

> 当前项目版本：**v0.1**（未经用户明确指令，严禁升级版本号）
> 方案与决策记录：`docs/phase1-plan.md`（第一阶段）
> 第二阶段规划：键盘内语音输入（LiveKit → 后端 ASR 网关）
> 待办与已完成进度：`docs/todo.md` / `docs/progress.md`（统一归属 v0.1）

## 仓库结构

```
├── app -> 根目录即 RN 工程（RN 0.88 + TypeScript）
│   ├── android/           # RN 宿主 + Android 输入法（com.flashvoice.ime.*）+ JNI
│   ├── ios/               # RN 宿主 + KeyboardExtension（Swift）+ RimeBridge.mm
│   └── src/               # RN 页面（Onboarding / Settings）
├── shared/ime-config/     # 主题/布局/模糊音定义 —— 双端单一事实源（JSON）
├── native-core/           # librime 超构建（Android CMake / iOS 待 mac 调通）+ 桥协议文档
├── vendor/                # git submodules：librime@1.17.0(+deps) librime-lua(+thirdparty) snappy rime-ice
├── scripts/               # 构建/同步脚本（Windows / macOS）
└── docs/                  # 方案、macOS 构建指南
```

## 双机协作（GitHub 同步）

- **Windows 机**：Android 开发 + 构建测试（本机）
- **macOS 机**：iOS 构建测试（指南 `docs/macos-build.md`）

```bash
git clone git@github.com:<you>/flashvoice.git
cd flashvoice
git submodule update --init --recursive

# 启用提交护栏（敏感信息扫描，每台机器一次）
git config core.hooksPath scripts/githooks
```

## Android 构建步骤（Windows，已验证环境）

```bash
# 0) 一次性环境（JDK17 + SDK/NDK 装到 D:\Android）
bash scripts/bootstrap-toolchain-windows.sh
# 用户环境变量：ANDROID_HOME=D:\Android\Sdk  JAVA_HOME=D:\Android\jdk17

# 1) 构建引擎 libflashvoice_rime.so（librime+lua，首次含 Boost 下载，约 15-30 分钟）
bash scripts/build-rime-android.sh

# 2a) 调试包（内嵌 JS 需连 Metro，不能单独安装运行）
cd android && ./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
npx react-native start   # 另开终端，否则启动报 Unable to load script

# 2b) 自测包（内嵌 Hermes bundle，可直接安装运行，无需 Metro）
cd android && ./gradlew assembleRelease -PreactNativeArchitectures=arm64-v8a,armeabi-v7a
adb install -r app/build/outputs/apk/release/app-release.apk

# 需要连局域网 LiveKit（ws://）时追加 -PallowCleartext=true，release 默认禁止明文流量
```

> release 目前仍使用 `android/app/debug.keystore` 签名，只能自测，不能上架。
> 把 `android/keystore.properties`（`storeFile` / `storePassword` / `keyAlias` / `keyPassword`）
> 放好即自动切换为正式签名，该文件已被 `.gitignore` 忽略。

### 构建注意事项

- `@livekit/react-native-webrtc` 自带 `Camera1Helper` / `Camera2Helper` 的 Java shim，与
  `io.livekit:livekit-android` 里的同名 Kotlin 类在 release 合并 dex 时冲突。`android/build.gradle`
  的 `patchLivekitWebrtcSources` 会在构建期生成一份打过补丁的源码副本（剔除 shim、改调 Kotlin
  Companion），**不要删除该任务**。
- `package.json` 已把 LiveKit 两个 npm 包固定到具体版本；升级后必须重新核对上面的补丁，
  并跑一次 `assembleRelease`。
- `android/app/src/main/jniLibs` 被 git 忽略；新机器首次构建前必须先跑
  `bash scripts/build-rime-android.sh`，否则运行时会 `UnsatisfiedLinkError`。

使用：系统设置 → 键盘管理 → 启用 FlashVoice → 任意输入框切换到 FlashVoice。
首次呼出键盘会部署词库（数十秒，进度显示在候选栏）。

### 特色交互指南

- **键盘尺寸可视化调整**：
  - 点击顶部工具栏右侧的 `⤢` 图标，键盘外围出现高亮虚线框与拖拽把手；
  - **上下调节高度**：按住顶边把手上下拖动，实时调节键区行高（36–64dp）；
  - **左右调节宽度**：按住右边把手左右拖动，实时调节键盘占屏比例（60–100%）；
  - **完成与保存**：再次点击 `⤢` 图标退出调整模式，尺寸将自动保存，重新呼出键盘不跳变。
- **拼音回显与全量候选展开**：
  - 打字时拼音在候选栏左上角以小字独立展示，下方为候选词横向滚动区；
  - 点击候选栏右侧的 `⌄` 箭头，可展开覆盖键盘的两列网格候选面板，纵向滑动查看全部候选/联想词，点击任一项立即上屏并收起。
- **顶部快捷工具栏**：
  - `🎤`：语音输入按需连接，聆听中高亮显示
  - `☀️/🌙`：白天/黑夜主题一键显式切换
  - `⚙️`：一键跳转主 App 设置页
  - `繁/简`：简体与繁体中文输出即时切换
  - `⤢`：进入/退出键盘尺寸拖拽调整模式

## iOS 构建步骤（macOS）

见 `docs/macos-build.md`（librime.xcframework + Xcode 手动配置扩展 target + App Group）。

## 关键设计速查

| 主题 | 位置 |
|---|---|
| 架构决策 D1-D4 | `docs/phase1-plan.md` §2 |
| 键盘交互规格（Shift 三态/主题/模糊音） | `docs/phase1-plan.md` §4 |
| RimeBridge 双端契约 | `native-core/protocol/rime-bridge-protocol.md` |
| 模糊音实现 | 部署器写 user 目录 `rime_ice.schema.yaml` 覆盖（不 vendor 打补丁） |
| 设置同步 | configVersion 自增，键盘 `onStartInputView` 检测并重部署 |

## 许可

- librime / librime-lua：BSD
- rime-ice（词库数据）：GPL-3.0（本产品开源，随包分发保留其 LICENSE 与来源）
- Trime 构建脚本改编部分：GPL-3.0-or-later（文件头已标注 SPDX）
- 本项目代码：开源（License 文件待定稿）
