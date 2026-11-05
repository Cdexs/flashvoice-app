# FlashVoice 第二阶段 —— LiveKit 语音输入（v1 待实现记录）

> 目标：键盘内语音输入。LiveKit（livekit-android v2.30.0）连接后端 ASR 语音服务网关，
> 识别结果实时回填到输入面板。Android 全量实现；iOS 受平台限制分期（见 §4）。

---

## 1. 架构

```
键盘(IME 进程)                      后端
┌─────────────────────┐    LiveKit SFU    ┌────────────────────┐
│ 🎤 Key → VoiceInput │ ──MicTrack(Opus)─▶│ ASR Agent（网关侧） │
│ Controller          │ ◀─DataChannel────│  VAD/ASR/分句       │
│ partial→候选栏      │   JSON 消息       │  partial/final      │
│ final→上屏          │                   └────────────────────┘
└─────────────────────┘
```

- **连接**：按需连接（按下麦克风才 connect），结束即断开。URL + Token 来自设置页（用户粘贴，
  P2.2 换后端签发接口）。
- **上行**：`localParticipant.setMicrophoneEnabled(true)`（WebRTC 默认采集，Opus 编码；
  采样率由网关侧转码）。
- **下行**：LiveKit DataChannel 可靠消息，UTF-8 JSON。

## 2. 网关数据契约（网关侧 Agent → 键盘）

| 消息 | 说明 |
|---|---|
| `{"type":"asr.partial","text":"…"}` | 中间结果（频繁），键盘仅展示不占屏 |
| `{"type":"asr.final","text":"…"}` | 一句最终结果，键盘**立即上屏**并继续聆听 |
| `{"type":"asr.error","message":"…"}` | 网关侧错误，键盘提示后自动停止 |

客户端只发布音频轨、不订阅任何轨（`RoomOptions(autoSubscribe=false)`）。

## 3. 键盘交互（Android）

| 动作 | 行为 |
|---|---|
| 点 🎤（空闲） | 无权限→透明权限页；未配置网关→候选栏提示；否则 Connecting → Listening（候选栏"聆听中…"） |
| 点 🎤（聆听中） | 停止并断开 |
| partial | 候选栏实时显示（🎤 前缀） |
| final | 文本立即上屏，继续聆听（连续说话连续上屏） |
| 切换输入框/收起键盘 | 强制停止断开 |

权限：`RECORD_AUDIO`，经透明 `VoicePermissionActivity` 请求（IME 无 Activity 上下文），
授权后用户再点一次麦克风开始（P2.1 简化）。

## 4. 平台限制与分期（重要）

| 端 | 结论 |
|---|---|
| **Android** | ✅ 键盘内完整实现（IME 进程内直接用 livekit-android） |
| **iOS 键盘扩展** | ❌ **Apple 限制：键盘扩展无法访问麦克风**（Full Access 只放网络） |
| iOS 分期 | P2.1：主 App 内语音（RN LiveKit，mac 阶段接 @livekit/react-native），结果复制/分享；键盘麦克风键隐藏。P2.2 方案评估：键盘唤起主 App 录音回传（openURL/共享容器）或等待 Apple 政策 |

### P2-M3 定案（2026-11-06）

**结论：iOS 键盘内语音输入不可行，语音能力放在 RN 主应用。**

依据：AVAudioSession 采集在键盘扩展进程内被系统拒绝（无麦克风权限弹窗机制、
Info.plist 的麦克风用途声明对扩展无效），行业实现（搜狗/Gboard iOS）均为
"主应用/系统输入面板承载录音"，键盘内直接录音不存在合法路径。

既定路径：
1. **P2-M2（已实现 Android 侧）**：RN 主应用语音测试页（`src/features/voice/VoiceTestScreen.tsx`，
   与键盘同一网关契约），iOS 侧待 mac 机器 `pod install`（@livekit/react-native 已入 package.json）。
2. **P2-M4（已实现）**：`scripts/mock-asr-agent/`（livekit-server-sdk）——mock ASR 网关
   （sendData 按契约广播 partial/final 序列）+ Token 生成器，配合 `livekit-server --dev` 联调。
3. **iOS 端上屏路径（P2-M3 后续，需产品决策）**：主 App 语音结果 → 共享剪贴板/分享面板，
   用户粘贴进目标应用；或评估 URL Scheme 唤起回填（受目标 App 限制，覆盖率低）。

### 本地联调步骤（Android 真机）

```bash
# 1) 本机跑 LiveKit Server（开发模式，下载 livekit-server 二进制或 docker）
livekit-server --dev
# 2) 跑 mock ASR Agent
cd scripts/mock-asr-agent && npm i && node mock-agent.js
# 3) 生成 Token（给手机设置页/测试页粘贴；URL 用电脑局域网 IP）
node make-token.js --room voice --url wss://<PC-LAN-IP>:7880
# 4) 手机与电脑同一局域网，按 phase2-plan §3 测试键盘 🎤，或设置页进"语音输入测试页"
```

## 5. 设置项（新增，SharedPreferences / App Group）

| 键 | 说明 |
|---|---|
| `voiceGatewayUrl` | LiveKit 服务器地址（wss://…），由后端提供 |
| `voiceToken` | LiveKit Access Token（JWT，含房间/发布权限）——运行时输入，不入仓库 |
| `voiceLang`（预留） | ASR 语言，默认 zh-CN |

> 安全约定：Token 仅存设备本地 prefs，不进仓库（敏感信息护栏会把示例 Token 拦在提交外）。

## 6. 里程碑

| 里程碑 | 内容 | 状态 |
|---|---|---|
| P2-M1 | Android：SDK 接入 + 控制器 + 键盘编排 + 设置页 | 本轮 |
| P2-M2 | RN 主 App 语音页（@livekit/react-native，mac/pod 阶段） | 待 mac |
| P2-M3 | iOS 语音方案定案（主 App 回传 or 键盘内） | 评估中 |
| P2-M4 | 后端联调（ASR Agent 按本契约发消息） | 与网关侧并行 |
