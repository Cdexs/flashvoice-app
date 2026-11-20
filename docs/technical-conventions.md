# FlashVoice 技术约定与实现规范 (Technical Conventions)

> **文档性质**：定义 FlashVoice 客户端原生开发、交互渲染、底层引擎与构建环境的具体技术实现约定。
> **适用范围**：Android（Kotlin/C++）、iOS（Swift/Obj-C++）及构建脚本开发。

---

## 一、配置单一事实源与跨端约束 (Single Source of Truth)

键盘核心配置全量收敛在 `shared/ime-config/`，禁止在各端私自硬编码：

1. **`theme.json`**：深浅色主题颜色单一事实源（键盘背景、键帽色、阴影色、功能键色、高亮色等）；
2. **`keyboard-layout.json`**：按键布局及宽度权重单一事实源（QWERTY 主键盘、符号键盘、九宫格等）；
3. **`settings-defaults.json`**：输入法设置默认值单一事实源。
4. **同步机制**：Android 通过 Gradle 任务 `syncImeConfig` 在编译期同步至 assets；iOS 引用共享目录，禁止在代码中硬编码私有键位或色板值。

---

## 二、键盘原生交互与渲染实现规范 (Interaction & Rendering)

所有原生键盘（Android Kotlin / iOS Swift）必须严格符合以下约定：

### 1. 顶栏同层互斥规范

- 顶栏固定为 **`46dp`** 单层容器（`FrameLayout`）；
- **互斥规则**：
  - **空闲状态（无输入、无候选）**：显示 `ToolbarView`（深灰矢量图标居中圆形按钮，按钮间距由 `5dp`/`6dp` 增至 `7.5dp`/`9dp`：左侧依序为更多选项 / 配色方案（对称双弧弯月）/ 简繁切换 / 语音输入 / 翻译 / Emoji 笑脸 / 调整尺寸，最右固定向下收起键盘箭头）；点击 Emoji 打开 `EmojiPanelView`（左上圆形返回 + 上下滑动动态补满流式加载 + 底部居左分类 Tab + 底部右侧唯一删除键）；
  - **输入状态（有拼音或有候选）**：隐藏 `ToolbarView`，在同层区域展示 `CandidateBarView`（上行左上角无背景小字拼音紧贴下行；下行放置全候选统一 `22.5sp` / `Typeface.NORMAL` 且底对齐的醒目横滑候选、组件级渐变立体分隔竖槽与垂直居中对齐的矢量向下箭头）；展开后显示 6 列自适应网格候选面板（`20.5sp` 字号、按词长占 1/2/3 列、`1dp` 行分隔线、右下悬浮退格键）；候选条使用 `viewPool` 复用，首帧同步仅取 RIME 第 0 页（0 翻页），其余候选经 `45ms` 防抖由 8MB 栈 `fv-candidates` 线程经 `nativeGetCandidates`（`candidate_list_from_index`）分段只读增量加载，`handleKey` 入口提前递增版本中断让锁；空格键始终固定显示“空格”；
  - **严禁**将工具栏与候选栏上下双层堆叠。

### 2. 键帽视觉与底层输入解耦 (防 BUG 核心约定)

- 键帽大小写模式（`LetterCaseMode`）仅控制键帽表面的视觉字符渲染；
- **中文拼音模式下，向 RIME 引擎传递的按键字符必须始终为小写英文字母（`c.lowercaseChar()`）**；
- 严禁因键帽大写而跳过 RIME 引擎直接输出英文字符。

### 3. 中英输入模式与三态 Shift 约束

- 键盘底行提供 **【中/英】** 切换按键；逗号与句号键帽显示及输入字符跟随中英状态切换（英文显示并直出 `,`/`.`，中文显示并输出 `，`/`。`）；
- **英文输入模式**：字符直出，Shift 键支持三态矢量符号与循环：
  - `OFF`（全小写）：空心箭头，键帽与直出全小写；
  - `SINGLE`（首字母大写）：实心黑色箭头，键帽大写，输入单个字母后回退至 `OFF`（空心 + 全小写）；
  - `LOCK`（锁定大写）：实心黑色箭头下方加与箭头竖干底部等宽短横线（`cx ± halfStem`，`Cap.BUTT`），键帽大写，持续输出大写。
- **中文模式动态分词键（“分”）**：
  - 无拼音输入时 Shift 键显示 `⇧`；
  - 一旦开始输入拼音（`composing == true`），Shift 键**立即动态变身为「分」字**；
  - 点击「分」键向引擎发送分词符号 `'`（`Keysym.fromAscii('\'')`，如 `xi'an` -> “西安”）；
  - 拼音上屏或清空后自动恢复为 Shift 键。

### 4. 智能回车键行为规范

- 键帽文案统一显示为回车符号 **`⏎`**；
- **有拼音或存在候选词时**：点击回车键**直接上屏第 1 个候选字词**（`RimeEngine.selectCandidate(0)`）；
- **空闲无输入时**：向宿主应用发送原生回车换行事件（`sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)`）。

### 5. 可视化尺寸与位置调整约束

- 点击工具栏 `⤢` 进入尺寸调整模式（按钮不显示蓝色高亮），在键盘主区域展示全覆盖半透明灰色面板（无蓝色虚线框）；
- 面板四条边正中各绘制两条平行线拖动把手：顶边调整键帽行高（`32–64dp`），底边保持键盘顶边位置不变而从底边缩放高度（高度减小时底部形成背景色空白 `0–140dp`），左右边调整左右缩进留白（保持键盘宽度 `>= 60%` 屏宽）；
- 面板中央自左至右放置 **「取消」**、四向箭头 **「移动」**、对勾 **「设置」**：拖动「移动」可在允许范围内上下左右平移键盘（四周间隔统一由 `root` 以 `keyboardBackground` 填充）；点击「取消」恢复入场前尺寸位置并退出，点击「设置」写入持久化存储并退出。

### 6. 键帽 3D 微立体、间距与底部留白规范

- 默认键帽行高 **`43dp`**，底层具备 **`1.2dp`** 轻量化物理阴影（`keyShadow` / `specialKeyShadow`），表层圆角 **`6dp`**；
- 按键按下处于 `isPressed` 状态时，表层矩形向下平移 **`shadowHeight * 0.75f`** 提供机械下压触感；
- 键帽外边距留白：行内左右缩进 `2dp`、单键水平外边距左右各 `2dp`（键间合计 `4dp`，Row 2 两侧各留 `0.5` 键缩进保证 26 字母白键宽度一致，逗号 `","`、句号及主/符号键盘空格键均为白色前景色），第 1 排上边距 `1dp`（拉近候选栏与首排间距）、其余垂直外边距上下 `3dp`；所有键帽字符基于视觉边界几何居中；
- 面板底部默认预留 **`16dp`** 空白留白（`DEFAULT_BOTTOM_PAD_DP`，由 `root` 底部 `bottomMargin` 与背景填充实现）。

### 7. 九宫格数字与符号键盘规范

点击底行【123】切换九宫格数字面板，严格遵循三列排布与色彩区分：

- **左侧列（宽权重 1.15，5 键均分，功能灰底）**：`%`、`+`、`-`、`*`、`符号`；
- **中间区（宽权重 3.1，4 行，12 键全白前景色）**：1-9 数字九宫格，第 4 行为「返回」（切回字母键盘）、0、句号；
- **右侧列（宽权重 1.15，3 键，功能灰底）**：退格、空格、跨两行大高度换行键（`⏎`）；
- **符号键盘（4 行）**：第 4 行仅显示左下角 `返回` 键，右侧 `123`/`，`/`空格`/`。`/`中/英`/`⏎` 均标记 `"hidden": true`（`View.INVISIBLE` 占位不显示且不响应点击）；除 `123`、`⌫` 与 `返回` 外，其余符号与标点键均为白色前景色。

### 8. 自定义 View 点击态与跨进程跳页避坑规范

- **自定义 View 按压重绘**：绑定 `OnClickListener` 的自定义 `View` 严禁在 `onTouchEvent(ACTION_UP)` 调用 `super.onTouchEvent` 之前手动将 `isPressed` 置为 `false`（会导致系统跳过 `performClick()` 吞掉点击）；统一重写 `drawableStateChanged()` 触发 `invalidate()`。
- **显式功能键底色标识**：JSON 布局或代码构建键位时，显式声明 `"special": true/false` 优先级高于 `label.length > 1` 启发式规则。
- **IME 唤起 RN 页面温启动**：从 `InputMethodService` 通过 `Intent` 跳转 `MainActivity` 子页面时，除冷启动 `getInitialLaunchScreen()` 外，必须在 `MainActivity.onNewIntent` 中更新 `intent` 并通过 `RCTDeviceEventEmitter` 推送页面切换事件。
- **快速连击防漏键与异步音振（四档）**：`KeyboardView` 由父容器统一接管触摸（`onInterceptTouchEvent = true`），对键隙 `14dp` 吸附并在多指滚动时优先结算旧指针，`ACTION_DOWN` 即投递 `HandlerThread("fv-feedback")` 异步播放 `KeySoundPlayer` 与缓存 `VibrationEffect`；震动支持 `weak`（弱）/ `normal`（一般，兼容旧 `"medium"`）/ `high`（较强）/ `strong`（最强）四档强度，并在 `onStartInputView` 每次唤起同步至 `KeyboardView`；RN 引导/设置/语音页统一经 `src/shared/BrandUi.tsx` 采用标准界面背景白 `#F8F9FA` + 亮橘 `#FA6805`/`#FF7A1A` 视觉体系。

### 9. RIME 候选只读遍历、线程栈与子模块零侵入覆写规范

- **禁止翻页枚举候选**：严禁使用 `nativeChangePage` 收集多页候选（会改写 `selected_index`、触发 `Engine::Compose`、永久附着 `"paging"` tag 且整页倍数会重复末页）；统一使用只读 `nativeGetCandidates`（`candidate_list_from_index` / `candidate_list_next` / `candidate_list_end`）按 `12` 条分段释放锁增量读取，并以 `+1` 探测 EOF。
- **后台 RIME 线程固定 `8MB` 栈**：`Menu::Prepare` 会唤醒 `librime-lua` 过滤器协程（如 `long_word_filter.lua`），任何非主线程调用 RIME 必须显式指定 `8MB` 栈（避免 Android 默认 ~1MB 栈导致静默截断）。
- **锁前中断防阻塞**：`handleKey`、选词、切换面板入口必须在抢占 `RimeEngine.lock` **之前**调用 `cancelPendingCandidateWork()` 递增代次号，确保后台增量任务在下一小块立即让锁。
- **只读 `vendor/` 子模块**：严禁直接编辑 `vendor/rime-ice` 或 `vendor/librime`；模糊音、预测及大字表覆写（`cn_dicts/41448` 必须紧随 `cn_dicts/8105` 之后以保证常用字优先）一律由 `RimeDeployer.applyUserOverrides` 写入 `filesDir/rime/user/`（统一 `\n` 换行），依靠 `librime` `DictCompiler` 校验和自动触发编译。

### 10. React Native 主 App 视觉与 RN 0.88 兼容规范

- **RN 0.88 Edge-to-Edge 状态栏**：RN 0.88 已移除 Android `<StatusBar>` 的 `backgroundColor` 属性（传参报 `TS2769`）；统一使用 `<SafeAreaView edges={['top', 'left', 'right']} style={{ flex: 1, backgroundColor }}>` 承接顶部底色，搭配 `<StatusBar barStyle="dark-content" />`。
- **标准界面白 + 亮橘视觉体系**：引导页、设置页、语音测试页统一复用 `src/shared/BrandUi.tsx`，使用标准中性界面白（`#F8F9FA` 画布、`#FFFFFF` 卡片、`#E8EBF0`/`#EFF1F5` 边框/轨道）与亮橘强调色（`#FA6805`/`#FF7A1A`），严禁使用偏暖米黄底色（如 `#F7F6F4`）。
- **品牌标识解耦与动态版本**：应用显示名 `飞音输入法` 仅改 `strings.xml` 的 `app_name`（Slogan 为 `释放双手 声音驱动世界`），严禁改动 `applicationId`（`com.flashvoice`）与 `MainActivity.getMainComponentName()`（`"FlashVoice"`）；UI 版本号须经 `KeyboardSettingsModule.getAppVersion()` 读取 `PackageInfo.versionName`。

---

## 三、构建、编译与环境技术约定 (Build & Environment)

### 1. 命令防截断约定 (Windows PowerShell)

执行 Gradle 带架构参数时，**必须使用双引号包裹**，防止 PowerShell 将逗号识别为数组切分符：

```powershell
cd android; .\gradlew assembleRelease "-PreactNativeArchitectures=arm64-v8a,armeabi-v7a"
```

### 2. 本地固定环境路径约定

开发环境严格指向本地固定安装路径：

- JDK 17：`D:\Android\jdk17`
- Android SDK：`D:\Android\Sdk`
- Git Bash：`C:\Program Files\Git\bin\bash.exe`

### 3. 小米 / HyperOS 真机安装与无线调试约束

- 开发者选项中必须开启 **「USB 安装」**（区分于「USB 调试」），避免被拦截报 `INSTALL_FAILED_USER_RESTRICTED`；
- 无线调试端口随锁屏动态变化，单次命令会话安装前须先执行 `adb start-server; Start-Sleep -Seconds 3; adb devices -l`；
- mDNS 序列号常含空格（如 `adb-xxx (2)._adb-tls-connect._tcp`），**严禁用 `-split "\s+"` 切分**，必须使用正则 `^(.*?)\s+device\s+` 提取完整序列号并加双引号传参；PowerShell 脚本中禁止给内置只读变量 `$pid` 赋值（改用 `$appPid`）。

### 4. JNI 接口重编与架构支持约定

修改 JNI C++ 接口（`native-core/android/jni/rime_jni.cc`）后，必须使用 Git Bash 执行 `scripts/build-rime-android.sh` 编译所有目标架构（当前 `arm64-v8a`、`armeabi-v7a`）的 SO 产物，避免因未重编导致运行时 `UnsatisfiedLinkError`。

### 5. LiveKit 与 WebRTC 编译冲突防护

接入 `livekit-android` 时与内置 WebRTC 产生 Duplicate Class 冲突，必须在 `android/app/build.gradle` 中通过专门的 Gradle 任务 `patchLivekitWebrtcSources` 自动剔除与 Kotlin 同名的 Java shim 类。
