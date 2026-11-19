# FlashVoice 输入法 —— 第一阶段实现方案（v1 待确认）

> 目标：Android + iOS 双端拼音输入法，RIME 引擎（librime）+ 雾凇拼音（rime-ice），
> React Native 作为应用框架；第一阶段交付拼音输入，第二阶段接入 LiveKit → 后端 ASR 语音网关。

---

## 1. 范围划分

| 阶段             | 内容                                                                                                                                              |
| -------------- | ----------------------------------------------------------------------------------------------------------------------------------------------- |
| **P1（本方案）**    | 拼音全键盘输入（雾凇拼音）、中英混合（大写直出英文）、Shift 三态（小写/单次大写/锁定大写）、白天/黑夜模式（跟随系统 + 手动覆盖）、常见模糊拼音（zh=z / ch=c / sh=s、n=l、an=ang、en=eng、in=ing 等，可配置）、候选栏、设置 App（RN） |
| **P2（预留，不实现）** | 键盘麦克风键 → LiveKit AudioTrack → 后端 ASR 网关 → 转写结果进候选栏（详见 §10）                                                                                      |

P1 明确不做：双拼/九宫格、符号面板完整版、云词库、账号系统、语音输入。

---

## 2. 总体架构 —— 关键决策 D1

**RN 无法直接承担键盘 UI 本体，键盘两端原生 + 共享 librime C++ 核心；RN 承担主应用壳（引导/设置/二阶段语音管理）。**

原因（必须先对齐）：

1. **iOS 键盘扩展内存上限约 60–70MB（无官方承诺，机型越老越紧），安全预算 30–40MB**。RN 运行时（Hermes/JSC + React 树）常驻就接近或超过该预算，且 jetsam 是静默击杀（键盘直接消失、无崩溃日志），风险不可控。**iOS 键盘必须是原生 Swift/UIKit。**
2. Android 虽无内存硬限（可以在 InputMethodService 里挂 ReactRootView），但 iOS 反正要写一套原生键盘 UI，Android 再用 RN 写键盘无法与 Swift 版复用任何代码，反而引入 RN 每次唤起键盘的冷启动延迟和 IME 生命周期适配成本。**结论：两端键盘 UI 都用原生，交互逻辑保持同一份交互规格（§4）实现。**
3. RN 的价值落在：跨平台引导页（开启输入法引导、默认键盘检测）、全部设置项 UI、词库/配置管理、P2 的语音服务配置与状态页 —— 这些正是 RN 擅长且双端可复用的部分。

```
┌─────────────────────────── RN 主应用（TypeScript）───────────────────────────┐
│  Onboarding（开启键盘引导/默认键盘检测）  Settings（模糊音/主题/大小写/触感）     │
│  P2: 语音服务配置页（ASR 网关地址/鉴权）                                        │
│         │ Native Modules (TurboModule)                                       │
│  ┌────────▼─────────┐                              ┌───────────▼───────────┐ │
│  │ Android:         │                              │ iOS:                  │ │
│  │  IME Service     │   共享配置（主题/设置/配置版本） │  Keyboard Extension   │ │
│  │  (Kotlin, 输入法) │◄──────────────────────────►│  (Swift, App Group)   │ │
│  │  KeyboardView    │  Android: SharedPreferences  │  KeyboardViewController│ │
│  │  CandidateBar    │  iOS: group.* UserDefaults   │  KeyboardView         │ │
│  └───────┬──────────┘                              └───────────┬───────────┘ │
│          │              RimeBridge（C API 封装，两端同协议）          │             │
│  ┌───────▼──────────────────────────────────────────────────▼───────────┐ │
│  │                    librime (C++)  +  rime-ice 数据                     │ │
│  │   Android: lib JNI (CMake)        iOS: Obj-C++ wrapper → Swift        │ │
│  └──────────────────────────────────────────────────────────────────────┘ │
└──────────────────────────────────────────────────────────────────────────────┘
```

**D2：键盘↔RIME 交互为同步调用**（librime 单次 query 为毫秒级），按键 → `process_key` → 取 context → 渲染候选，不引入异步队列，保证按键延迟 < 30ms。

**D3：RIME 数据可写目录与配置目录分离**：出厂资产（rime-ice schema/词库）打包进 app assets，首次启动复制到可写目录（Android `filesDir/rime`；iOS App Group 容器 `rime`），用户配置以 patch 文件叠加，便于升级覆盖。

**D4：配置版本同步机制**：RN 设置页每次修改写入共享存储并 `configVersion++`；键盘每次 `onStartInputView` / `viewWillAppear` 时比对版本，不一致则生成 patch 并触发 RIME 重新部署（模糊音变更才需要 recompile，纯主题变更不触发）。

---

## 3. 工程结构（Monorepo）

> 当前目录名 `flashvoice-android`，建议仓库名改为 `flashvoice`（双端）；目录可暂不改名。

```
flashvoice/
├── app/                              # RN 0.8x + TypeScript (Fabric 新架构)
│   ├── src/
│   │   ├── features/onboarding/      # 引导开启键盘、默认键盘检测
│   │   ├── features/settings/        # 模糊拼音、外观、大小写、触感、（P2 语音）
│   │   ├── features/debug/           # 应用内 RIME 试打面板（可选，加速联调）
│   │   └── shared/                   # 主题 token、键盘布局定义、类型（单一事实源）
│   ├── android/                      # RN 宿主 + IME 模块
│   │   └── app/src/main/
│   │       ├── java/com/flashvoice/ime/
│   │       │   ├── FlashVoiceImeService.kt   # InputMethodService
│   │       │   ├── KeyboardView.kt           # QWERTY 键盘视图 + 三态 Shift
│   │       │   ├── CandidateBarView.kt       # 候选栏（横向滚动/分页）
│   │       │   ├── ThemeProvider.kt          # 日夜主题（跟随系统 + 手动覆盖）
│   │       │   └── SettingsStore.kt          # SharedPreferences 读写
│   │       ├── cpp/                          # CMake + JNI 封装 librime
│   │       │   ├── rime_jni.cpp
│   │       │   └── CMakeLists.txt
│   │       └── jniLibs/{arm64-v8a,armeabi-v7a,x86_64}/librime.so (+ 依赖)
│   └── ios/
│       ├── FlashVoice/               # RN 宿主 App
│       │   └── Modules/              # RimeSettingsModule 等 TurboModule
│       ├── KeyboardExtension/        # Keyboard Extension target (Swift)
│       │   ├── KeyboardViewController.swift
│       │   ├── KeyboardView.swift    # QWERTY + 候选栏
│       │   ├── RimeBridge.mm/.h      # Obj-C++ 封装 rime_api → Swift
│       │   └── ThemeStore.swift
│       └── Frameworks/librime.xcframework   # device arm64 + simulator
├── scripts/
│   ├── build-rime-android.sh         # NDK 构建 librime（参考 Trime 同文输入法脚本）
│   ├── build-rime-ios.sh             # 构建 librime.xcframework（参考 Hamster 仓输入法）
│   └── sync-rime-ice.sh              # 拉取 rime-ice 固定版本 → assets/ime-data/
├── assets/ime-data/                  # rime-ice 快照 + 可选离线预编译产物（table.bin/prism）
├── docs/
│   └── phase1-plan.md                # 本文档
└── package.json
```

**技术选型**：RN 0.8x（新架构默认）、TypeScript strict、zustand、react-navigation；Android minSdk 24；iOS 最低 15.0（键盘扩展同版本）。

**参考实现（都是开源且已验证该架构可行）**：

- 同文输入法 [Trime](https://github.com/osfans/trime)：Android + librime（NDK 构建脚本可复用）
- 仓输入法 [Hamster](https://github.com/imfuxiao/Hamster)：iOS 键盘扩展 + librime（证明扩展内可跑 RIME，构建/内存控制可参考）

---

## 4. 键盘交互规格（两端同一份）

### 4.1 布局与视觉结构

- **顶部工具栏（ToolbarView）**：高度 34dp，右侧集成控制按钮，字号 19–20sp，无裁切挤压：
  - `[🎤]` 语音输入（P2 接入，聆听中高亮）
  - `[☀️/🌙]` 显式切换白天/黑夜主题（即时覆盖系统）
  - `[⚙️]` 打开主 App 设置页
  - `[繁/简]` 简繁体切换（动态切换 RIME `traditionalization` 选项）
  - `[⤢]` 键盘大小调整（进入/退出可视化拖拽模式）
- **候选栏（CandidateBarView）**：高度 56dp，上下双层布局：
  - 顶部左侧：小字号（11sp）单独一行显示拼音回显（preedit），彻底消除打字时候选词横向拉伸抖动。
  - 下方区域：左侧横向滚动展示候选词，右侧为下箭头展开按钮（`⌄`，展开后变 `⌃`）。
- **全量候选网格面板（CandidatePanelView）**：
  - 点击候选栏右侧 `⌄` 展开，覆盖下方键盘区域；
  - 两列网格、纵向平滑滚动展示全部候选与智能联想词；
  - 适配深浅主题、奇数项自动补齐对齐、支持 TalkBack 读屏辅助；点击任意一项立即上屏并自动收起面板。
- **主键区与底部留白**：
  - QWERTY 26 键 + 底行：`[符号] [，] [🎤] [空格] [。] [回车]`，侧列 `[Shift] [⌫]`；
  - 面板底部增加 8–10dp 空白留白（与键盘背景色一致），不再紧贴屏幕底边；宽度 < 100% 时左右两侧保持透明居中。
- **可视化尺寸拖拽调节（ResizeOverlayView）**：
  - 点击工具栏 `[⤢]` 进入调整态：键盘外框绘制 2dp 高亮虚线框 + 顶边/右边/右上角把手；
  - 拖动顶边调节行高（36–64dp），拖动右边调节占屏宽度比例（60–100%），支持实时预览；
  - 再次点击 `[⤢]` 或切换输入框时退出，并将尺寸自动持久化至本地存储，重新呼出不跳变。

### 4.2 Shift 三态与字母键帽显示

| 状态      | 表现          | 行为                                   |
| ------- | ----------- | ------------------------------------ |
| off（默认） | 键帽 `⇧` 空心   | 小写字母进 RIME 组词                        |
| single  | `⇧` 实心      | 下一字母为大写，直接提交英文大写字母（不进 RIME），随后回落 off |
| lock    | `⇧` 带下划线/填充 | 全部字母直出大写英文，再按一次回落 off                |

> 大写字母不进 RIME 组词，与主流输入法一致（rime-ice 中大写触发临时英文路径），避免"NIHAO"产出怪候选。

- **字母键帽显示模式（letterCase）**：
  - `auto`（默认）：键帽字母跟随 Shift 三态显示（小写/大写）。
  - `upper`：键帽字母始终显示大写。
  - `lower`：键帽字母始终显示小写。
  - *注：该设置仅改变键帽显示字符，不改变输入行为。*

### 4.3 按键行为表

| 键     | 无组合时                 | 组合中（有拼音串）                                |
| ----- | -------------------- | ---------------------------------------- |
| 字母    | 送 RIME `process_key` | 追加并刷新候选                                  |
| 空格    | 提交首候选                | 提交首候选                                    |
| 回车    | 直接上屏字母               | 上屏原始拼音串                                  |
| ⌫     | 删除已上屏字符（模拟 delete）   | 回退一个拼音字母；拼音空时落回删除                        |
| 候选词点击 | —                    | `select_candidate` 上屏；长按可看更多（P1 简化：翻页按钮） |
| 候选翻页  | —                    | `/-=` 或两侧箭头，调 RIME paging                |

### 4.4 主题（白天/黑夜）

- 主题 token（背景/键帽/文字/高亮/候选栏/按压态）定义为 **TS 侧 `shared/theme.ts` 单一事实源 → 构建/同步脚本导出 JSON → 原生读取**，避免两端配色漂移。
- 模式解析优先级：用户手动覆盖 > 系统外观（Android `onConfigurationChanged.uiMode`；iOS `traitCollection.userInterfaceStyle`），键盘运行中跟随系统即时切换。
- 含按压/弹出行高亮、深浅两套全量色板，满足 WCAG AA 对比度。

### 4.5 模糊拼音（rime-ice patch）

- 设置页可勾选：`zh↔z、ch↔c、sh↔s、n↔l、l↔n、an↔ang、en↔eng、in↔ing`（成对开关）。
- 实现：写入 `rime_ice.custom.yaml` patch 到用户目录（`patch/speller/algebra` 增加 `derive` 规则），`configVersion++`；键盘检测到版本变化 → 复制 patch → `Rime.start_maintenance(true)` 重部署（仅 algebra 变更时重编译，秒级）。
- 默认全关（与雾凇默认一致）。

---

## 5. RIME 集成设计

### 5.1 RimeBridge 统一协议（两端 Native 暴露同语义 API）

```
init(dataDir, sharedDir, logDir) -> Bool
createSession() -> session_id
processKey(keysym: Int, mask: Int) -> Bool        // X11 keysym（XK_a…XK_z、XK_space…）
getInput() -> String                              // 当前拼音串
getCandidates() -> { list: [String], page: Int, isLast: Bool, highlighted: Int }
selectCandidate(index: Int)
confirmCurrentText()                              // commit composition
clearComposition()
getCommit() -> String?                            // 取走 commit buffer
setOption(name: String, value: Bool)              // 如 ascii_mode
getStatus() -> { schemaId, isAsciiMode, isComposing }
```

- Android：`rime_api.h` 直接经 CMake 编 JNI（`rime_jni.cpp`）→ Kotlin `RimeSession`。
- iOS：`RimeBridge.mm`（Obj-C++，因 Swift 不能直接调 C++）→ Swift `RimeController`。
- 协议即接口契约：`docs/rime-bridge-protocol.md` 单独维护，两端对照实现 + 同一组单测用例（"nihao"→你好 / "ni hao" 分隔符 / 模糊音开/关 / 大写直出 / 空选回退）。

### 5.2 数据部署流程

1. App 首启（RN 宿主，非键盘扩展）：后台把 `assets/ime-data` 复制到可写目录（Android `filesDir/rime`；iOS App Group 容器），校验 manifest 哈希与版本号。
2. **预编译加速**：离线用桌面端 librime 把 rime-ice 编出 `*.table.bin`/`*.prism.bin`（格式跨平台无关），随包分发；设备端首启仅做一致性校验，避免现场编译 10–60s 的卡顿。校验失败则回退设备端 `rime_deployer`。
3. 键盘扩展**不做**文件复制（iOS 扩展体积/内存受限），只消费已部署目录；若目录缺失则键盘内提示"请先打开主应用完成初始化"。
4. 升级：manifest 版本不一致 → 主应用后台静默重部署。

### 5.3 构建产物矩阵

| 平台      | 产物                                                                       | 来源                             |
| ------- | ------------------------------------------------------------------------ | ------------------------------ |
| Android | `librime.so`（arm64-v8a / armeabi-v7a / x86_64）+ 依赖静态链接                   | NDK + librime 源码，脚本参考 Trime CI |
| iOS     | `librime.xcframework`（device arm64 + simulator arm64/x86_64），boost 等静态链接 | 参考 Hamster 构建脚本                |
| 数据      | rime-ice 固定 tag 快照 + 离线预编译 bin                                           | `sync-rime-ice.sh`（锁版本，随版本号升级） |

---

## 6. RN 主应用（P1 页面与 Native Modules）

| 页面         | 功能                                                                                                                                        |
| ---------- | ----------------------------------------------------------------------------------------------------------------------------------------- |
| Onboarding | 权限/启用引导：Android 直跳 `ACTION_INPUT_METHOD_SETTINGS` + 检测 `Settings.Secure.DEFAULT_INPUT_METHOD` 是否为本输入法；iOS 跳系统设置教程页（iOS 无法编程检测默认键盘，展示图文引导） |
| 设置-外观      | 跟随系统 / 浅色 / 深色                                                                                                                            |
| 设置-模糊拼音    | §4.5 开关组，写共享存储 + 触发重部署                                                                                                                    |
| 设置-键盘行为    | 触感反馈开关、按键音开关、大写默认态                                                                                                                        |
| 设置-关于/诊断   | RIME 数据版本、部署状态、日志导出（排查用）                                                                                                                  |

**Native Modules**：`KeyboardSettings`（读写共享存储 + configVersion）、`ImeStatus`（Android 默认键盘检测、iOS Full Access 状态）、`RimeData`（初始化复制/重部署触发）。

---

## 7. 存储与同步

| 项         | Android                                  | iOS                                                     |
| --------- | ---------------------------------------- | ------------------------------------------------------- |
| 设置共享      | SharedPreferences（IME 与主 App 同 APK，直接读写） | App Group `group.com.flashvoice.shared` UserDefaults    |
| RIME 可写数据 | `filesDir/rime`                          | App Group 容器（扩展与宿主共享）                                   |
| 配置同步      | `configVersion` 比对（§2 D4）                | 同左                                                      |
| App ID    | applicationId `com.flashvoice.ime`       | `com.flashvoice.app` + 扩展 `com.flashvoice.app.keyboard` |

---

## 8. 里程碑（P1，估算 6–7 人周；两人按端并行可压到 4–5 周）

| 里程碑                         | 内容                                             | 产出/验收                                |
| --------------------------- | ---------------------------------------------- | ------------------------------------ |
| **M0** 脚手架（0.5w）            | RN 双端跑通、repo 结构、CI 骨架、scripts 占位               | 模拟器双端启动 RN App                       |
| **M1** RIME 核心（1–1.5w）      | librime 双端构建脚本、RimeBridge、rime-ice 部署、离线预编译    | **应用内试打面板：输 nihao → 候选"你好"**；桥协议单测通过 |
| **M2** Android IME（1.5w）    | InputMethodService + 键盘视图 + 候选栏 + 上屏到任意 App    | 在微信/备忘录实打中文；Shift 三态正确               |
| **M3** iOS 扩展（1.5w，与 M2 并行） | Keyboard Extension 对齐 M2 能力                    | 备忘录实打中文；内存监控 < 45MB                  |
| **M4** 设置与主题（1w）            | RN 设置页、模糊音 patch 链路、日夜主题全量、引导页                 | 模糊音开关即时生效（重开键盘面板）；手动/跟随系统切主题         |
| **M5** 加固收尾（0.5–1w）         | 性能（按键→候选 <30ms 端内）、异常回退（部署失败/无词提示）、真机兼容回归、验收清单 | §9 验收项全绿                             |

---

## 9. 测试与验收标准（P1 DoD）

1. 双端系统键盘列表出现并启用后，在备忘录/微信/浏览器地址栏可输入中文。
2. "nihao"→你好；"zhvm"（模糊开，zh→z、v 未定义按原样）；模糊音对逐项验证开/关生效。
3. Shift 三态：小写组词 / 单次大写直出 / 锁定全大写直出。
4. 日夜：跟随系统切换即时变色；手动覆盖生效；两套主题下按键对比度达标。
5. 冷启动键盘面板 < 400ms（Android 冷进程 / iOS 扩展唤起）；连打按键→候选刷新 < 30ms（中端真机）。
6. iOS 扩展内存稳定 < 45MB（真机，含连续输入 200 键）。
7. 首次部署：预编译路径下键盘可用前等待 < 2s；预编译失败回退现场部署有进度提示。
8. 空候选/全拼无结果/仅符号输入均不崩溃，有合理回退（直出原文）。

---

## 10. 风险与对策

| #   | 风险                                                                | 等级  | 对策                                                                           |
| --- | ----------------------------------------------------------------- | --- | ---------------------------------------------------------------------------- |
| R1  | **rime-ice 为 GPL-3.0**，闭源产品打包分发需作者授权（已有闭源输入法申请授权先例 rime-ice#1555） | 高   | 三选一：①联系 iDvel 获得预置授权；②应用开源/词库部分按 GPL 单独分发并保留许可与来源；③自建/换用许可宽松词库。**需在 M1 前定案** |
| R2  | iOS 扩展内存击杀（jetsam 静默）                                             | 高   | 原生 UI、不引 RN；librime 依赖 mmap（table.bin 按需映射）；启动即测内存；CI 加内存断言                  |
| R3  | 首次部署耗时长                                                           | 中   | 离线预编译 bin 随包（§5.2），现场部署仅兜底                                                   |
| R4  | 双端键盘行为漂移                                                          | 中   | §4 交互规格为单一事实源 + 桥协议统一单测用例对照                                                  |
| R5  | librime Android 构建环境（NDK/boost）折腾                                 | 中   | 直接改造 Trime 成熟脚本，产物缓存进 CI artifact                                            |
| R6  | ROM 兼容（华为/小米 IME 的 commitText/finishComposingText 差异）             | 中   | M5 真机矩阵回归；上屏统一走 `commitContent` 保守路径                                         |
| R7  | iOS 无法编程检测默认键盘                                                    | 低   | 图文引导 + 手动"我已设置"按钮                                                            |

---

## 11. 第二阶段预留（本期不实现，仅架构留位）

- 键盘底行预留麦克风键位（P1 隐藏）；候选栏预留"听写中…"过渡态样式。
- LiveKit 客户端只进 **RN 主应用 + Android IME 进程**；iOS 扩展需 Full Access 才能联网——P2 设计时决定"扩展内直连 ASR"（需引导用户开 Full Access）或"扩展唤起主 App 共享容器回填"方案。
- 音频：LiveKit `AudioTrack`（16k Opus）→ 后端 ASR 网关（如 LiveKit Agent + Paraformer/Whisper）→ 中间结果回填 composing 栏 → 尾点确认上屏。
- 设置页预留：网关地址、鉴权 Token、语言、中间结果显示开关。

---

## 12. 待确认问题

（已全部确认，见 §13）

## 13. 决策确认记录（2026-11-06）

1. **D1 架构确认**：键盘两端原生 + RN 应用壳，按 §2 执行。
2. **许可证**：本产品为开源产品，rime-ice（GPL-3.0）合规无障碍；librime（BSD）无问题。
3. **开发分工**：当前 Windows 机器开发 Android 侧并做构建测试；iOS 构建测试后续在 macOS 机器进行；**iOS 代码（Swift 扩展/RimeBridge/构建脚本）与 Android 同步生成，跨平台结构优先**。两台机器通过 GitHub 仓库 `flashvoice` 同步。
4. **librime 硬性条件**（补充到 §5.3）：librime **≥ 1.8.5**；构建必须**启用 librime-lua 插件**（rime-ice 的日期/计算器等依赖 Lua 脚本）。rime-ice 按"数据文件"方式集成：`.yaml` 配置 + `cn_dicts/` + `en_dicts/` 打包进 app 资源 → 首启复制到 RIME 用户目录（Android 应用私有目录 / iOS App Group 容器）→ 调部署接口加载；词库更新 = 替换资源包版本 + 重新部署。
5. 仓库命名 `flashvoice`（GitHub 仓名）；本地目录暂保持 `flashvoice-android` 不影响 git/GitHub。
