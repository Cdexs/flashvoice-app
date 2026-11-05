# RimeBridge 桥协议（双端契约）

Android 实现：`native-core/android/jni/rime_jni.cc`（JNI → Kotlin `RimeNative`）
iOS 实现：`ios/KeyboardExtension/RimeBridge.{h,mm}`（Obj-C++ → Swift）

两端必须保持**同语义**；任何变更先改本文件，再同步两端实现。

## 初始化

| 调用 | 语义 |
|---|---|
| `setup(sharedDataDir, userDataDir, logDir, prebuiltDir)` | RimeSetup + RimeInitialize；幂等 |
| `startMaintenance(fullCheck)` | 触发部署/重编译 |
| `joinMaintenanceThread()` | 阻塞等待部署完成（之后才能建会话） |

## 会话

| 调用 | 语义 |
|---|---|
| `createSession()` → id | 建会话 |
| `destroySession(id)` | 销毁 |
| `clearComposition(id)` | 清空组词（输入框切换时） |

## 输入（同步调用，D2：< 30ms/次）

| 调用 | 语义 |
|---|---|
| `processKey(id, keysym, mask)` → bool | 是否被引擎消费（X11 keysym） |
| `selectCandidate(id, index)` → bool | 选当前页第 index 个候选 |
| `changePage(id, backward)` → bool | 翻页 |
| `peekCommit(id)` → string? | 取走 commit buffer（有则清空） |
| `getContext(id)` → {input, candidates[], highlighted, pageNo, isLastPage, composing} | 组句上下文快照 |
| `setOption(id, name, value)` / `getOption` | 如 ascii_mode |

## 一致性测试用例（两端共用）

1. `nihao` → 候选含「你好」
2. 空格 → commit「你好」
3. `abc` 无词 → 空选不崩溃
4. 模糊音开（zh=z）：`zhvm` → 候选含「怎么」类结果（zong? 验证以部署后实测为准）
5. 大写字母 `N` → 不进组词（直出英文路径由键盘层处理，引擎不收）
6. emoji 候选（rime-ice）→ UTF-8/UTF-16 转换不乱码（Android JNI 4 字节序列）
