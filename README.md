# FlashVoice 输入法

Android + iOS 双端拼音输入法。RIME 引擎（librime 1.17 + librime-lua）+ 雾凇拼音（rime-ice），
React Native 主应用（引导/设置），键盘面板两端原生实现（Android Kotlin IME / iOS Keyboard Extension）。

> 方案与决策记录：`docs/phase1-plan.md`（第一阶段）
> 第二阶段规划：键盘内语音输入（LiveKit → 后端 ASR 网关）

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

# 2) 构建 APK（rime-ice 词库由 gradle 任务自动从 vendor 同步进 assets）
cd android && ./gradlew assembleDebug

# 3) 安装真机（USB 调试）
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

使用：系统设置 → 键盘管理 → 启用 FlashVoice → 任意输入框切换到 FlashVoice。
首次呼出键盘会部署词库（数十秒，进度显示在候选栏）。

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
