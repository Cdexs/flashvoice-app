# FlashVoice 待办清单

> **维护规则**
> 1. 本文件只放**未完成**的待办项；完成一项后，从本文件删除，并追加到 `docs/progress.md`
>    对应版本的小节下（注明完成日期与 commit）。
> 2. 版本号为逻辑里程碑，发布时在仓库打 `vX.Y.Z` tag；未发布的版本按"计划版本"归类。
> 3. 新增任务时写清验收标准（怎样算完成），避免"做了但没法验收"。
> 4. 优先级：`P0` 阻断发布 / `P1` 影响核心体验 / `P2` 优化项。

最后更新：2026-11-06

---

## v0.5.0 — Android 键盘交互优化（进行中）

目标：对齐主流输入法的键盘布局与候选交互；全部改动需在真机回归，并出 release 包验证。

### 布局与视觉

- [ ] **P1 键盘底部留白**：键盘面板底部增加 8–10dp 空白（面板背景色与键盘一致），
      不再紧贴屏幕底边；宽度 < 100% 时左右两侧仍保持透明留白。
- [ ] **P1 工具栏图标放大**：顶部工具栏图标字号从 18sp 提升到 20–21sp（简/繁文字按钮
      同步微调），保证 34dp 高度内不裁切、不挤压。
- [ ] **P2 字母大小写显示设置**：
      - 新增设置项 `letterCase`：`auto`（跟随 Shift）/ `upper`（始终显示大写）/ `lower`（始终显示小写）。
      - 仅影响**键帽显示**，不改变输入行为：`auto` 之外仍按 Shift 三态决定上屏大小写，拼音仍走小写组词。
      - 贯通点：SharedPreferences / `SettingsStore` / `KeyboardSettingsModule` / RN 设置页 / 键盘重建指纹。

### 键盘尺寸调整

- [ ] **P1 尺寸调整进入可视模式**：点击工具栏「键盘大小」后进入调整态：
      - 在键盘外框绘制 2dp 高亮边框 + 顶部 / 右侧拖拽把手（含角落把手）。
      - 再点一次「键盘大小」或点击「完成」退出并持久化。
      - 调整态下键盘仍可正常打字（把手区域除外）。
- [ ] **P1 拖拽调高度**：拖动顶边实时改变行高（36–64dp），松手生效。
- [ ] **P1 拖拽调宽度**：拖动右边实时改变面板宽度占比（建议放宽到 60–100%），
      同步调整候选栏与展开面板宽度。
- [ ] **P1 持久化与恢复**：退出调整态时写入 `keyboardHeightDp` / `keyboardWidthPct`，
      重建输入视图后尺寸不跳变；RN 设置页的数值与拖拽结果保持一致。
- [ ] **P2 移除旧弹窗**：删除原来的「－/＋」尺寸 PopupWindow（避免与拖拽模式重复）。

### 候选区

- [ ] **P1 拼音回显移位**：拼音串不再显示在候选词左侧同一行；改为候选栏左上角小字号
      （10–11sp）单独一行，候选词在下一行从左侧开始。候选栏固定高度，避免打字时整体跳动。
- [ ] **P1 下箭头展开候选面板**：
      - 候选栏右侧箭头改为 `⌄`；展开后变 `⌃`，再点收起。
      - 展开面板覆盖键盘区域（候选栏保持可见），纵向滚动展示**全部**候选与联想词。
      - 点击任一项上屏并收起；面板打开时禁止误触键盘。
- [ ] **P1 全量候选数据链路**：新增"取全部候选"能力（跨页收集后恢复原页），
      并新增按全局序号选词的 JNI 接口（`select_candidate`），避免只能选当前页。
- [ ] **P2 展开面板细节**：两列网格、分隔线、候选为空时按钮隐藏、无障碍描述
      （"展开候选"/"收起候选"）、深色主题配色正确。

### 语音入口

- [ ] **P1 麦克风进入顶部工具栏**：工具栏新增 🎤 按钮，与键盘底行麦克风共用同一逻辑；
      聆听中高亮；未配置网关 / 无权限时的提示与现有一致。

### 验收与文档

- [ ] **P0** `assembleRelease` 通过，APK 可在真机独立启动；上述交互逐项截图/录屏确认。
- [ ] **P1** 更新 `docs/phase1-plan.md` §4 交互规格（拼音回显位置、候选展开、尺寸拖拽、
      大小写显示、麦克风入口）。
- [ ] **P2** README 补充"键盘大小调整"操作说明（拖拽把手 + 完成方式）。

---

## v0.6.0 — iOS 端补齐（需 macOS 机器）

> 现状：Swift 扩展与 `RimeBridge.mm` 代码已完成，但 Xcode 工程尚未接入扩展 target；
> Windows 上无法编译验证。

- [ ] **P0 Xcode 工程接入**：`FlashVoice.xcodeproj` 增加 `KeyboardExtension` target，
      引用 `KeyboardExtension/*.swift`、`RimeBridge.mm/.h`、`librime.xcframework`、
      `assets/ime-data`（Copy Bundle Resources），配置 App Group
      `group.com.flashvoice.shared` 与 `RequestsOpenAccess`。
- [ ] **P0 扩展可独立运行**：主 App 完成首次部署（写入 App Group `rime/user/`），
      扩展读到已部署数据即可输入；缺失时给出明确提示而不是空白候选。
- [ ] **P0 设置桥补齐**：`RimeSettingsModule.mm` 增加 `setKeyboardHeight` / `setKeyboardWidth` /
      `setPredict` / `setVoiceGateway` / `setVoiceToken` / `setLetterCase`，与 Android 键名一致。
- [ ] **P1 布局权重**：`KeyboardView` 支持 `w` 权重（当前 `fillEqually`，与共享布局不一致）。
- [ ] **P1 键盘 UI 对齐 v0.5.0**：底部留白、拼音左上小字、候选下箭头展开面板、
      工具栏图标尺寸；尺寸拖拽按 iOS 交互习惯实现。麦克风受系统限制，改为「提示去主 App」。
- [ ] **P1 真机验收**：备忘录输入 `nihao`→「你好」；Shift 三态；深浅色切换；模糊音开关。
- [ ] **P1 性能验收**：扩展冷启动 < 400ms、连续输入 200 键内存 < 45MB（jetsam 监控）。
- [ ] **P2 iOS 主 App 语音联调**：`pod install` + `@livekit/react-native` 在 mac 上跑通
      `src/features/voice/VoiceTestScreen.tsx`，确认与 mock 网关契约一致。

---

## v1.0.0 — 发布准备

### 质量与性能

- [ ] **P0 R8 混淆压缩**：开启 `minifyEnabled`，补 keep 规则（RN / LiveKit / JNI / RIME 回调），
      release 包回归；记录包体与启动耗时变化。
- [ ] **P1 单元测试**：Keysym 映射、模糊音 patch 生成、`SettingsStore` 读写、
      桥协议参数（Android JNI vs iOS RimeBridge）一致性用例。
- [ ] **P1 引擎启动优化**：首次之后的进程启动不再无条件 `start_maintenance(true)`，
      改为按 `rime-version` / 配置版本判断是否需要 full check；记录冷启动指标。
- [ ] **P1 性能基线**：按键→候选 < 30ms、键盘冷启动 < 400ms（中端真机），输出实测数据。
- [ ] **P2 ROM 兼容回归**：华为 / 小米 / OPPO / vivo / Pixel，Android 8 / 12 / 15，
      重点验证 `commitText` / `deleteSurroundingText` / 键盘高度 inset 差异。

### 发布物料

- [ ] **P0 正式签名**：生成 upload keystore 与 `android/keystore.properties`，
      CI/本机注入，release 不再使用 debug 签名。
- [ ] **P0 许可证定稿**：补充项目 LICENSE、`THIRD_PARTY_NOTICES`，随包保留 rime-ice
      GPL-3.0 LICENSE 与来源说明（librime/librime-lua 为 BSD）。
- [ ] **P1 上架材料**：应用图标 / 启动图 / 隐私政策 / 权限说明（录音）、版本号策略。
- [ ] **P1 CI**：GitHub Actions 跑 Android lint + 单测 + `assembleRelease`；
      iOS 用 mac runner（或本地脚本）跑 xcodebuild。
- [ ] **P1 README 收尾**：仓库地址、截图/GIF、常见问题（部署慢、明文流量开关、签名）。

### 功能收尾

- [ ] **P2 `voiceLang` 预留项**：ASR 语言选择（默认 zh-CN），贯通设置页与网关参数。
- [ ] **P2 权限二次请求**：当前授权后需用户再点一次麦克风（P2.1 简化），
      改为授权返回后自动开始录音。
- [ ] **P2 候选长按/更多**：长按候选查看释义或更多候选（视产品需要）。

---

## Backlog（未排期）

> 第一阶段明确不做或暂不决策的内容，记录备查。

- [ ] 符号面板完整版（当前仅数字/常用符号两页）
- [ ] 双拼、九宫格布局
- [ ] 云词库、账号系统、用户词库同步
- [ ] 主题自定义 / 更多配色
- [ ] 按键触感强度分级
- [ ] x86_64 引擎产物与模拟器回归（当前 release 仅 arm64-v8a / armeabi-v7a）
- [ ] 联想词库增量重建脚本（`essay.t2s.txt` → `predict.db`）纳入 CI
