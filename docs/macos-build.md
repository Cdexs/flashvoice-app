# macOS 机器上的 iOS 构建指南

> Android 侧在 Windows 机器开发；本文给 macOS 机器用。
> 代码先 `git pull`（GitHub 仓库 `flashvoice`），所有 iOS 源码已就位。

## 0. 前置

```bash
git clone git@github.com:<you>/flashvoice.git && cd flashvoice
git submodule update --init --recursive   # vendor/librime、rime-ice 等

# 启用提交护栏（敏感信息扫描，每台机器一次）
git config core.hooksPath scripts/githooks

brew install cmake ninja
node -v && npm ci                          # RN 依赖
```

## 1. 构建 librime.xcframework（含 lua 插件）

```bash
bash scripts/build-rime-ios.sh
# 产物: ios/Frameworks/librime.xcframework（device arm64 + simulator arm64）
```

> 说明：native-core/ios/CMakeLists.txt 若尚未创建（iOS 超构建待在 mac 上调通），
> 参考 native-core/android/CMakeLists.txt 结构，把 toolchain 换成 iOS 参数即可，
> 依赖与插件发现逻辑完全一致（见 Rime.cmake 注释）。

## 2. 同步词库资源

```bash
bash scripts/sync-rime-ice.sh
# 产物: ios/KeyboardExtension/Resources/ime-data/（schema+词库+lua 脚本）
```

## 3. Xcode 工程配置（一次性）

RN 模板自带 `ios/FlashVoice.xcworkspace`，在其上添加 Keyboard Extension target：

1. File → New → Target → **Custom Keyboard Extension**
   - Product Name: `KeyboardExtension`
   - Bundle ID: `com.flashvoice.app.keyboard`（主 App 为 `com.flashvoice.app`）
   - 语言 Swift；勾选 Standalone? 否
2. 删除模板生成的 `KeyboardViewController.swift`，把 `ios/KeyboardExtension/` 下全部文件拖入 target：
   - `KeyboardViewController.swift`、`KeyboardView.swift`、`CandidateBarView.swift`、`ThemeStore.swift`
   - `RimeBridge.h`、`RimeBridge.mm`、`KeyboardExtension-Bridging-Header.h`
   - `Info.plist`、`KeyboardExtension.entitlements`（Build Settings → Code Signing Entitlements）
3. **Bridging Header**：target Build Settings → `SWIFT_OBJC_BRIDGING_HEADER` =
   `KeyboardExtension/KeyboardExtension-Bridging-Header.h`
4. **rime_api.h 头文件路径**：Build Settings → Header Search Paths 加**两条**：
   `$(SRCROOT)/../vendor/librime/src`（rime_api.h 在 src/ 下）
   `$(SRCROOT)/../vendor/librime/include`（X11/keysym.h 等依赖头）
5. **链接 librime**：General → Frameworks, Libraries → add `../ios/Frameworks/librime.xcframework`
6. **资源**：`ios/KeyboardExtension/Resources/ime-data/` 与 `shared/ime-config/`
   以 **folder reference（蓝色文件夹）** 拖入 target 的 Copy Bundle Resources，
   确保 bundle 内路径为 `ime-data/...` 与 `ime-config/...`（代码按此查找）
7. **App Groups**（主 App + 扩展两个 target 都要）：
   Signing & Capabilities → + Capability → App Groups → `group.com.flashvoice.shared`
8. **主 App 注册 RN 模块**：`ios/FlashVoice/Modules/RimeSettingsModule.{h,mm}` 拖入主 App target
   （新架构下 Pod 自动注册 RCTBridgeModule）

## 4. 运行

```bash
cd ios && pod install && cd ..
npm run ios
```

真机验收（对齐方案 §9）：
- 备忘录切到 FlashVoice 键盘，输入 `nihao` → 候选「你好」
- 深浅色跟随系统切换；Shift 三态；模糊音开关生效
- **内存监控（R2 高风险）**：Xcode Debug Navigator 观察扩展内存，目标 < 45MB；
  超限即 jetsam 静默杀键盘，优先检查 librime 是否 mmap 正常、无整表载入

## 5. 部署分工（iOS 与 Android 不同）

- iOS：**主 App 负责首次部署**（后续可在主 App 加部署界面调用 RimeBridge 的
  setup/maintenance，把编译产物写进 App Group `rime/user/`）；
  键盘扩展只读共享目录，避免在 60–70MB 内存预算内跑部署。
- P1 过渡：若主 App 部署入口未完成，可在扩展内首次 `viewWillAppear` 时执行
  maintenance（内存允许的机型可用，需真机验证）。
