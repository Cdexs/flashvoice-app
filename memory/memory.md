# FlashVoice 活跃记忆系统 (memory.md)

> **文档定位**：存储 7 天内活跃及 TOP 级别的核心决策、经验、避坑教训与备忘。
> **时间溯源铁律**：所有新增与更新条目必须显式标注日期时间（`[YYYY-MM-DD HH:mm]` 或 `YYYY-MM-DD`）。
> **生命周期**：每隔一周将超期非 TOP 条目迁移至 `memory/archive-YYYYMMDD.md`。

---

## 历史记忆归档索引 (Archive Index)

| 归档日期   | 归档文件名                | 包含周期 | 核心要点概述 |
|:------:| -------------------- |:----:| ------ |
| *暂无归档* | *（首期归档将于项目达 7 天后生成）* | -    | -      |

---

## 一、TOP 级别核心重要记忆 (Top Critical Permanent Memories)

### [TOP-01] 版本号严格指令驱动管理铁律 `[2026-11-06 建立 / 2026-11-07 17:55 修订]`

- **当前基准版本**：**`v0.1`**。
- **核心约束**：版本升级严格受用户指令驱动。未经用户明确指令，严禁私自升级版本号；升级时各端配置（`package.json`、Android `versionName`、iOS `MARKETING_VERSION`、`Info.plist`）必须同步保持强一致。

### [TOP-02] 双端原生自绘软键盘架构决策 `[2026-11-06]`

- **选型方案**：放弃 React Native 跨平台软键盘，采用 Android 原生 Kotlin `KeyboardView` + iOS 原生 Swift `KeyboardView`，底层共享 C++ `librime 1.17 + lua + predict`。
- **决策原因**：输入法要求毫秒级触控响应（<30ms）与 60fps 帧率；iOS 键盘扩展内存限额 50MB（RN 运行时易触发系统静默 kill）。

### [TOP-03] 键盘配置全量收敛至单一事实源 (shared/ime-config/) `[2026-11-06]`

- **原则**：皮肤（`theme.json`）、布局（`keyboard-layout.json`）、默认设置（`settings-defaults.json`）统一收敛在 `shared/ime-config/`。
- **机制**：Android 通过 Gradle 任务 `syncImeConfig` 自动同步至 assets，严禁客户端代码硬编码。

### [TOP-04] 双文档任务生命周期闭环机制 `[2026-11-06 建立 / 2026-11-17 22:26 修订]`

- **`docs/todo.md`**：全量待办任务池，**绝不包含版本号**，维护四态：`待实现` → `开发中` → `测试中` → `已实现`。**开发完成不可直接归档**，须置为 `测试中` 等用户端侧确认无误（`已实现`）后再物理移除并移交。
- **`docs/progress.md`**：交付成果账本，**左侧版本号仅首行填写一次，后续行留空**。
- **唯一任务 ID**：`F/B/O + YYYYMMDD + 3位流水号`，全生命周期绑定。

---

## 二、重大决策备忘 (Decisions - Last 7 Days)

### [DEC-01] 顶栏同层互斥机制 `[2026-11-06 建立 / 2026-11-18 00:15 修订]`

- 顶栏采用 48dp 单层 FrameLayout（取代原先 90dp 堆叠）。空闲显示圆形矢量工具栏（`ToolbarView`）；有输入或候选时隐藏工具栏，同层展示双行候选栏（上行左上无背景小字拼音 + 下行横滑候选 + 右侧深灰矢量向下箭头）。

### [DEC-02] 键帽大小写视觉与 RIME 输入逻辑彻底解耦 `[2026-11-06]`

- 键帽大小写设置仅影响表面文本渲染。中文拼音模式下，向 RIME 传输必须始终强制小写英文字母（`c.lowercaseChar()`），彻底根治大写键帽无法输入中文 BUG（`B20261106007`）。

### [DEC-03] 拼音输入状态下 Shift 键动态变身分词键（“分”） `[2026-11-06]`

- 中文模式未输入时显示 `⇧`；输入拼音（`composing == true`）时立即动态变为「分」字，点击发送 `'` 分词符号（如 `xi'an` -> 西安），组词完成或清空后自动复原。

### [DEC-04] 回车键智能双态（选首词 vs 换行） `[2026-11-06]`

- 回车键统一显示 `⏎`。有输入内容或候选词时，点击直接选择第 1 候选字词上屏；无输入时在当前输入框中执行普通换行。

### [DEC-05] 尺寸拖拽交互定案 `[2026-11-06 / 2026-11-18 13:41 修订]`

- 全覆盖半透明灰色调整面板：顶边/左右边调对应边界尺寸，底边把手**保持顶边不动从底边缩放高度**（底部空出区以 `keyboardBackground` 填充），中央「取消 / 移动 / 设置」分别对应撤销、自由平移与持久化确认。

### [DEC-06] 文档体系解耦：协作规范与技术约定分离 `[2026-11-07 18:11]`

- `AGENTS.md` 专管操作、流程、版本与协作规范；具体技术实现、渲染参数、按键细节与环境要求收敛至 `docs/technical-conventions.md`，并在 `AGENTS.md` 中维护索引。

### [DEC-07] 工具栏矢量居中、窄字母键、更多选项面板与底部留白定案 `[2026-11-18 00:15]`

- **工具栏**：统一改用 `ImeIcons` 深灰居中矢量图标；最左新增四圆角方块「更多选项」（打开全键盘覆盖面板，内含左上圆形返回 + 居中白底黑字大卡片：主题切换/键盘尺寸/更多选项），最右固定向下收起键盘动画按钮。
- **键帽与排版**：Row 2 加 0.5 键缩进、水平间隔 6dp、垂直 8dp 保证 26 字母窄宽统一；逗号 `","` 纳入白色字符键；`getTextBounds` 视觉居中（消除 CJK `，`/`。` 左下偏置）；`BOTTOM_PAD_DP=22` 高于手势条。

### [DEC-08] 键帽比例、流式候选栏、6 列展开面板与符号/数字配色定案 `[2026-11-18 11:57]`

- **键帽与配色**：默认行高收窄至 `43dp`、键间 `4dp/6dp`、阴影减淡至 `1.2dp`；`LOCK` 态横线与箭头竖干底部等宽（`cx ± halfStem`、`Cap.BUTT`）；数字键盘中区 12 键与 4 行符号键盘非功能键统一为白色前景色。
- **候选与工具栏**：顶栏候选字号 `19sp/18sp` 并支持左滑触底流式加载后续候选词；展开面板改 6 列跨度自适应网格 + `1dp` 行分割线 + 右下悬浮退格；工具栏新增「翻译（文/A）」占位按钮。

### [DEC-09] 工具栏重排、Emoji 面板、灰色尺寸移动与按键反馈升级 `[2026-11-18 13:07 / 14:03 修订]`

- **工具栏与 Emoji**：恢复「更多选项」四圆角方块至第 1 位，左侧依序为「更多选项/配色（双弧弯月）/简繁/语音/翻译/Emoji/尺寸」；`EmojiPanelView` 仅底部保留唯一删除键（`KEYCODE_DEL`），布局完成后自动补足超出一屏的可滚高度以保障上下滑动流式加载。
- **候选栏、空格与底边缩放**：顶栏调整为 `50dp`，`CandidateBarView` 字号增大至 `24sp/22.5sp`（展开面板同步调至 `20.5sp`）且收紧拼音上行与候选下行间距；主/符号键盘空格键改用白色前景色；底边拖动锁顶边缩放高度；设置页与三档震动/按键音保持 `onStartInputView` 实时同步。

### [DEC-10] 候选间距收紧、符号底行精简、引导页重构与中文键帽默认大写 `[2026-11-18 14:39]`

- **候选栏与键盘间距**：顶栏高度收紧为 `46dp`，首排键帽 `topMargin` 降至 `1dp`，拉近候选词与键帽距离。
- **符号键盘底行精简**：符号布局第 4 行右侧 6 键增加 `"hidden": true`（`View.INVISIBLE` 占位且禁点击），仅保留左下「返回」键；主键盘与数字键盘不受影响。
- **引导页与中文默认大写**：`OnboardingScreen` 去除顶部副标题、更新第 2 步指引、底部改用「输入法选项 / 配置输入法样式和功能 ›」卡片并统一样式美化；`SettingsStore` 迁至 `chineseLetterCase` 键且默认 `"upper"`。

### [DEC-11] 候选字统一对齐、全端一致震动、空格键文案及 RN 美学定案 `[2026-11-18 16:31]`

- **候选栏与空格键**：`CandidateBarView` 全候选统一 `22.5sp` 与 `Typeface.NORMAL`（仅首词高亮色区分）确保底部基线齐平；中文输入时空格键固定保持“空格”。
- **统一震动与 RN 现代靛蓝 UI**：抽出 `HapticFeedbackHelper`，让主键盘、Emoji 面板及 RN 设置滑动条（切换档位即时震动预览）共享三档 `VibrationEffect`；引导页与设置页去除纯黑按钮/黑框，统一改用柔和靛蓝（`#4F6EF7` / `#EEF2FF`）。

### [DEC-12] 按键零阻滞全链路重构、四档震动与亮橘 UI 主题 `[2026-11-19 17:42]`

- **零死区多指输入与异步候选管线**：`KeyboardView` 父容器接管多指触摸、`14dp` 键隙吸附与多指滚动先结算，`ACTION_DOWN` 即投递 `HandlerThread("fv-feedback")` 异步播放音振；`FlashVoiceImeService` 去冗余 `snapshot()` 并首帧仅同步取 RIME 第 0 页（0 翻页），其余页经 `45ms` 防抖由后台可中断 `RimeEngine.collectCandidates` 预取；`CandidateBarView` 改用 `viewPool` 复用，消除逐键重构卡顿。
- **四档震动与亮橘 UI**：震动扩为 `weak`/`normal`/`high`/`strong` 四档（`6ms/50`、`12ms/138`、`14ms/163`、`20ms/225`，兼容迁移 `"medium"`->`"normal"`）；`OnboardingScreen`/`SettingsScreen` 强调色全面改版为 `#FF7A1A` 亮橘体系。

### [DEC-13] 品牌图标统一、震动四档 +15%、高端 RN UI 重塑与工具栏间距 +50% `[2026-11-19 18:09]`

- **品牌图标同步 `voice-ime`**：引入 `voice-ime` 的 `icon-source.png` 生成 Android Adaptive Icon（`#FA6805` 背景 + `65%` 安全区前景）及全密度圆角/圆形图标，并置入 `src/assets/app-icon.png`。
- **震动重命名与全档 +15%**：第二档由“普通”改为“一般”；四档实参提升为 弱(`7ms/58`)、一般(`14ms/159`)、较强(`16ms/187`)、最强(`23ms/255`)。
- **RN 统一高级设计系统 (`BrandUi.tsx`) & 间距**：以 `#F7F6F4` 暖白 + `#FA6805/#FF7A1A` 亮橘重构引导页（新图标 + `飞音输入法Android版` + `PackageInfo.versionName` + 「释放双手 声音驱动世界」）与设置/语音页，搭配 `StatusBar dark-content` 与 `SafeAreaView`；`ToolbarView` 按钮间距增至 `7.5dp`/`9dp`。

### [DEC-14] 接入 41448 大字表用户覆盖与标准界面白底色调整 `[2026-11-19 22:41]`

- **大字表接入**：`RimeDeployer.applyUserOverrides` 在 `filesDir/rime/user/rime_ice.dict.yaml` 紧随 `cn_dicts/8105` 之后启用 `cn_dicts/41448`（不污染 `vendor/rime-ice`），保障常用字权重在前、生僻字与异体字殿后。
- **标准白界面底色**：`BrandUi.tsx` 等将画布底色及中性边框/轨道从偏暖 `#F7F6F4`/`#EAE6DF` 改为标准界面白 `#F8F9FA`/`#E8EBF0`，保留 `#FF7A1A` 亮橘强调色。

---

## 三、核心经验与最佳实践 (Experiences & Best Practices)

### [EXP-01] 键盘键帽 3D 微立体与机械触感实现 `[2026-11-06 / 2026-11-18 11:57 修订]`

- **阴影与圆角**：默认行高 `43dp`，底层 `1.2dp` 轻量化阴影（`keyShadow`/`specialKeyShadow`），表层圆角 `6dp`。
- **按压反馈**：按下时表层平移 `shadowHeight * 0.75f`，呈现真实机械下压手感。
- **边距留白**：按键水平间距 `4dp`（行左右内边距 `2dp` + 单键外边距 `2dp`），垂直行距 `6dp`（上下各 `3dp`）。

### [EXP-02] 九宫格数字键盘标准 3 列布局 `[2026-11-06 / 2026-11-18 11:57 修订]`

- **左列（宽 1.15，5 键均分，灰底）**：`%`、`+`、`-`、`*`、`符号`。
- **中列（宽 3.1，4 行，白底前景色）**：1-9 数字九宫格，第 4 行为「返回」（切回字母）、0、句号。
- **右列（宽 1.15，3 键，灰底）**：退格、空格、跨两行大换行键（`⏎`）。

### [EXP-03] Android Release 安装包独立运行保证 `[2026-11-06]`

- React Native 内嵌 Hermes JS Bundle 脱离 Metro 依赖；`rime-ice` 词库打包进 APK assets，首启异步解压部署到私有目录。

---

## 四、失败教训与避坑总结 (Lessons Learned & Pitfalls)

### [PIT-01] Windows PowerShell 命令行逗号解析陷阱 `[2026-11-06]`

- **现象**：PowerShell 将未带引号的 `,` 解析为数组切分符，导致 Gradle 参数离散报错。
- **解法**：含逗号参数必须双引号包裹：`"-PreactNativeArchitectures=arm64-v8a,armeabi-v7a"`。

### [PIT-02] 小米 / 红米 HyperOS 无线调试安装被拒 `[2026-11-06]`

- **现象**：`adb install` 报 `INSTALL_FAILED_USER_RESTRICTED`。
- **解法**：开发者选项中必须专门开启 **「USB 安装」**（需要小米账号与安全验证）。

### [PIT-03] JNI 桥接口新增函数未重编 SO 导致应用崩溃 `[2026-11-06]`

- **现象**：添加 native 方法后运行时报 `UnsatisfiedLinkError`。
- **解法**：改动 C++ JNI 后，必须在 Git Bash 执行 `scripts/build-rime-android.sh` 编译所有目标架构 SO 并打包。

### [PIT-04] LiveKit 与 WebRTC Java 垫片类重复定义冲突 `[2026-11-06]`

- **现象**：接入 `livekit-android` 时与内置 WebRTC 产生 Duplicate Class 冲突。
- **解法**：在 `build.gradle` 编写 `patchLivekitWebrtcSources` 任务自动剔除同名 Java shim。

### [PIT-05] hermesc.exe 触发 0xC0000142 导致 Release 打包失败 `[2026-11-17 22:47]`

- **现象**：`:app:createBundleReleaseJsAndAssets` 执行 `hermesc.exe` 退出码 `-1073741502 (0xC0000142)`。
- **原因**：`D:\Workspace\CodeLab` 继承了 NTFS `Mandatory Label\Low Mandatory Level`（外部沙箱工具留存），导致 `hermesc.exe` 加载 `USER32.dll`/`SHELL32.dll` 初始化失败。
- **解法**：将工作区目录完整性级别恢复为 Medium，或在无 Low Integrity 限制的目录执行 Release 打包。

### [PIT-06] Android 自定义 View 在 super.onTouchEvent 前清零 isPressed 会吞掉点击 `[2026-11-18 01:00]`

- **现象**：工具栏右侧与弹出面板自定义 `View` 按钮点击完全无反应。
- **原因**：在 `onTouchEvent` 的 `ACTION_UP` 分支先设置 `isPressed = false` 再调 `super.onTouchEvent(event)`，导致 `View` 检测到 `PFLAG_PRESSED == 0` 跳过 `performClick()`。
- **解法**：删除手动 `onTouchEvent` 按压赋值，改为覆盖 `drawableStateChanged()` 触发 `invalidate()`，交由系统 `View` 原生管理点击与按压态。

### [PIT-07] playSoundEffect 静音与 onStartInputView 漏同步反馈开关 `[2026-11-18 13:07]`

- **现象**：输入法设置页打开「按键音」后输入仍无声音，且调整开关返回后不能立即生效。
- **原因**：系统「触摸提示音」关闭时 `View.playSoundEffect(CLICK)` 静默；且 `FlashVoiceImeService.onStartInputView` 未同步 `haptics/hapticStrength/sound` 到已有 `KeyboardView` 实例。
- **解法**：改用 `KeySoundPlayer` 合成短脉冲 WAV 经 `SoundPool(USAGE_MEDIA)` 预加载播放，并在 `onStartInputView` 每次唤起同步反馈属性。

### [PIT-08] 同步 RIME 全量翻页、键隙死区与主线程震动引发快速输入吞字 `[2026-11-19 17:42]`

- **原因**：`4–6dp` 键隙死区、单指子 `View` 触摸未滚动先结算、`CandidateBarView` 逐键销毁重建 24 个 `TextView`、主线程直调 `Vibrator` IPC 及每次击键同步 `allCandidates(24)`（触发 5 次 `nativeGetContext` + 8 次 `nativeChangePage` 共 19 次 JNI）叠加阻塞 UI 线程。
- **解法**：父容器 `14dp` 吸附 + `activePointers` 先落先上屏、反馈线程缓存 `VibrationEffect`、候选首帧 0 翻页异步可中断预取及 `TextView` 池化复用。

### [PIT-09] 后台小栈线程 `change_page` 收集候选导致候选变少与中断失效 `[2026-11-19 22:04]`

- **原因**：在 1MB 默认栈后台线程用 `nativeChangePage` 收集候选会改写 `seg.menu`、`selected_index` 与 `paging` 标记并驱动 Lua 过滤器协程，小栈/状态副作用截断共享菜单且整页倍数易重复；`candidateGen` 未在 `handleKey` 首行自增导致锁前无法中断。
- **解法**：新增 `nativeGetCandidates`（`candidate_list_from_index`）只读按 12 条分段释放锁增量迭代（+1 探测 EOF），后台线程扩至 8MB 栈，并在 `handleKey` 入口提前递增 `candidateGen`。

---

## 五、存档备忘与待办关注要点 (Memos & Critical Watchpoints)

1. **iOS 键盘扩展麦克风限制** `[2026-11-06]`：扩展进程受 iOS 沙盒限制无法调用录音，语音输入收敛于主 App 内处理。
2. **多架构 SO 适配** `[2026-11-06]`：目前默认编译 `arm64-v8a` 与 `armeabi-v7a`，后续模拟器完整运行需补充 `x86_64`。
3. **敏感信息提交护栏** `[2026-11-06]`：语音网关 Token 接入 Keystore AES-256-GCM 加密存储（`SecretStore`），严禁明文入库。
4. **规范与记忆精炼原则** `[2026-11-07 18:05]`：向 `AGENTS.md` 和 `memory/` 添加任何内容必须保持高度简洁明了、杜绝冗余。
5. **记忆插入时间戳溯源规范** `[2026-11-07 18:15]`：向 `memory/` 插入或更新条目必须显式标注日期时间（如 `[YYYY-MM-DD HH:mm]`），以便后续时间线追溯。
