# FlashVoice 项目操作、流程与协作规范 (AGENTS.md)

> **文档定位**：FlashVoice 项目的操作、流程与协作最高准则文件。定义版本管理、任务流转、记忆系统与协作边界。所有参与本项目的 Agent 与开发人员必须无条件严格遵守。
> **技术细节约定**：涉及具体客户端交互渲染、键位配置、底层引擎与构建环境的技术实现细节，统一收敛在 [docs/technical-conventions.md](file:///D:/Workspace/CodeLab/flashvoice-android/docs/technical-conventions.md)。

---

## 一、全局指令与不可逾越红线 (Global Directives & Hard Redlines)

### 1. 语言交互指令

- 与用户的所有对话、解释、提问和交互回复，**必须一律使用中文**（代码专有名词、API 标识符、系统路径等保留原样除外）。

### 2. 版本号管理规范 (严格指令驱动)

- **基准版本**：当前项目基准版本为 **`v0.1`**。
- **禁止私自升级**：严禁擅自升级版本号（无论完成多少功能）。**只有在用户明确指令下，才可按指定版本号升级**。
- **多端强一致**：版本升级时，各端配置必须同步保持强一致：
  - `package.json` -> `"version": "<major>.<minor>.<patch>"`（当前 `"0.1.0"`）
  - `android/app/build.gradle` -> `versionName "<major>.<minor>"`（当前 `"0.1"`）
  - `ios/FlashVoice.xcodeproj/project.pbxproj` -> `MARKETING_VERSION = <major>.<minor>`（当前 `0.1`）
  - `ios/KeyboardExtension/Info.plist` -> `CFBundleShortVersionString = <major>.<minor>`（当前 `0.1`）

### 3. 代码与文档完整性约束

- 严禁随意删除或精简既有代码注释、技术原理解释及接口文档；
- 遵循最小侵入原则，非必要不得对既有成熟模块进行破坏性重构。

### 4. 规范与记忆撰写精炼原则 (Conciseness & High Signal)

- 向 `AGENTS.md` 及 `memory/` 新增或修改内容，**必须简洁明了、重点突出、杜绝冗余**，确保高信噪比。

---

## 二、双文档任务管理与流转规范 (Task & Document Directives)

严格执行 `docs/todo.md`（待办池）与 `docs/progress.md`（归档账本）解耦机制：

### 1. 任务唯一 ID 编码规范

格式：`前缀字母 + 8位年月日(YYYYMMDD) + 3位递增流水号`（如 `F20261106001`、`B20261106006`、`O20261106037`）。

- `F` = 新功能 (Feature)
- `B` = BUG 修复 (Bug)
- `O` = 优化项 (Optimization)

### 2. 待办任务池规范 (`docs/todo.md`)

- 全量待分配、待完成任务池，**绝不可出现任何版本号**（禁止划分版本章节或行内标版本）；
- **四态管理**：每项任务必须明确标注状态：
  - `待实现`：还未安排版本开发
  - `开发中`：正在代码开发中
  - `测试中`：已完成代码开发，但未完成最终测试确认
  - `已实现`：已完成开发和测试，此时应移交归档
- **移交红线**：代码开发完成后**不可立即移入 `progress.md`**，须先置为 `测试中`；**仅在用户完成端侧测试并确认功能无问题（转为 `已实现`）后**，才可从 `todo.md` 物理整行移除并移交 `progress.md`。

### 3. 版本交付归档规范 (`docs/progress.md`)

- 版本历史交付成果的永久归档账本；
- **版本号单元格填报规则**：左侧版本号列（如 `**v0.1**`）**仅在当前版本首行填写一次，后续属于该版本的行一律留空（`| |`）**；
- 归档时保留原始任务 ID、分类及提出日期。

### 4. 任务流转闭环

```
[新增: todo.md(待实现)] ──> [开发中] ──> [开发完: 标为测试中] ──> [用户端侧确认(已实现)] ──> [移除 todo 并带原ID归档 progress.md]
```

---

## 三、项目记忆系统规范 (Memory System Directives)

根目录 `memory/` 实行分层记忆管理：

### 1. 文件架构与滚动归档

- **活跃记忆 (`memory/memory.md`)**：仅保留 **7天内活跃** 及 **TOP 核心** 记忆；顶部维护归档索引；
- **历史归档 (`memory/archive-YYYYMMDD.md`)**：每隔一周将超期非 TOP 条目迁移归档；
- **溯源约束**：排查历史方案或踩坑时，必须主动检索 `memory/memory.md` 及归档文件，严禁凭空臆测。

### 2. 强制记录触发条件与时间戳溯源

遇以下情况**立即同步至 `memory/memory.md`**，行文遵循“结论先行、要点突出、杜绝流水账”：

1. **重大决策**：架构技术选型、重大方案变更、产品交互定案；

2. **核心经验**：真机验证的有效实现模式、性能调优实践；

3. **排坑要点**：编译报错踩坑、系统机制拦截、重大逻辑漏洞复盘；

4. **关键备忘**：系统限制警示、待后续填补项及用户明确要求记录的内容。
- **时间戳溯源铁律**：所有向 `memory/` 插入或更新的内容，**必须在标题或首行明确标注日期时间（如 `[YYYY-MM-DD HH:mm]` 或 `YYYY-MM-DD`）**，确保全生命周期事件与决策可精准溯源时间线。

---

## 四、技术约定与实现规范索引 (Technical Conventions Index)

客户端具体技术实现、交互渲染与构建细节详见 **[docs/technical-conventions.md](file:///D:/Workspace/CodeLab/flashvoice-android/docs/technical-conventions.md)**，核心关键约定索引如下：

1. **配置单一事实源**：主题色板、按键布局、默认设置全量收敛至 `shared/ime-config/`，禁止客户端硬编码；
2. **顶栏同层互斥**：46dp 单层 FrameLayout，空闲显示工具栏（左起更多选项/配色/简繁/语音/翻译/Emoji/尺寸、右收起），输入显示双行候选栏（上行小字无背景拼音紧贴下行统一 `22.5sp` 候选 + 立体分隔与垂直居中展开钮），严禁上下堆叠；
3. **输入逻辑解耦**：键帽大写仅控制渲染（中文默认大写、可于设置修改，且仅作用于中文键盘），拼音模式传递给 RIME 的字符必须强制小写（`c.lowercaseChar()`）；
4. **动态分词与智能回车**：有拼音时 Shift 动态变身分词键「分」；回车键有输入选首词、无输入换行；
5. **灰色尺寸与位置面板**：无蓝色高亮与虚线框，四边双线把手调节尺寸（底边把手锁顶缩放高度并留背景空白），中央「移动」拖拽位置，点击「取消/设置」退出或应用；
6. **3D 微立体与键盘配色**：默认行高 43dp、底部留白 16dp、1.2dp 底层阴影与 getTextBounds 视觉居中；字母/符号空格键、九宫格中区 12 键及符号键盘非功能键统一用白色前景色（显式 `special` 优先）；
7. **自定义 View 点击与 RN 温启跳页**：自定义按钮严禁在 `super.onTouchEvent` 前清零 `isPressed`（改用 `drawableStateChanged()`）；IME 唤起 RN 页面须兼容 `onNewIntent` 温启动；
8. **RIME 只读候选、8MB 栈与零侵入词库**：禁止用 `nativeChangePage` 枚举候选，改用 `nativeGetCandidates` 分段只读迭代；后台 RIME 线程固定 `8MB` 栈并在抢锁前中断；严禁修改 `vendor/` 子模块，词库/方案覆写走 `filesDir/rime/user/`；
9. **RN 0.88 视觉与标识解耦**：`StatusBar` 禁传 `backgroundColor`（用 `SafeAreaView` 承接）；引导/设置页用标准白底 `#F8F9FA` + 亮橘 `#FF7A1A`；改显示名（`飞音输入法`）严禁改 `applicationId`/`MainComponentName`；
10. **环境、构建防截断与无线安装**：PowerShell 含逗号参数必须双引号包裹；同会话先 `adb start-server` 再用正则提取含空格 mDNS 序列号并加引号。

---

## 五、Agent 交付前强制自检清单 (Mandatory Checklist)

报告任务完成前必须逐项自检：

- [ ] **交互语言**：全过程采用中文交流。
- [ ] **版本号合规**：版本升级严格指令驱动，无私自升级，多端版本保持强一致。
- [ ] **规范与记忆精炼**：新增/修改内容简洁明了、杜绝冗余；关键决策/经验已同步 `memory/memory.md`。
- [ ] **构建无错**：本地执行 `compileDebugKotlin` 或 `assembleRelease` 且 Exit Code 为 0。
- [ ] **任务流转合规**：
  - [ ] 代码开发完成后已将 `docs/todo.md` 对应项置为 `测试中`，未擅自移入 `docs/progress.md`；
  - [ ] 仅在用户端侧测试确认无问题（`已实现`）后，从 `docs/todo.md` 物理删除并带原 ID 移入 `docs/progress.md`；
  - [ ] `docs/progress.md` 左侧版本号仅首行填写一次，其余属于该版本的行留空。
- [ ] **技术约定核验**：
  - [ ] 符合 [docs/technical-conventions.md](file:///D:/Workspace/CodeLab/flashvoice-android/docs/technical-conventions.md) 的顶栏互斥、键帽解耦、动态分词、灰色尺寸面板确认及 RIME 只读候选等护栏要求。
