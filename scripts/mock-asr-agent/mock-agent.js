#!/usr/bin/env node
/**
 * FlashVoice Mock ASR 网关 Agent（联调用）
 *
 * 作用：模拟后端 ASR 服务。键盘（或 RN 语音页）连入 LiveKit 房间并发布麦克风流后，
 * 本 Agent 通过 RoomService 的 sendData 广播按 docs/phase2-plan.md §2 契约定义的
 * asr.partial / asr.final 序列消息，供端上验证整条链路（不真实转写音频）。
 *
 * 依赖真实 LiveKit Server 运行（开发模式即可）：
 *   livekit-server --dev          # 默认 127.0.0.1:7880，API key/secret: devkey/secret
 *   node mock-agent.js            # 或带参数：--url http://127.0.0.1:7880 --key devkey --secret secret
 *
 * Token 生成（给手机设置页粘贴）：
 *   node make-token.js --room voice
 */
'use strict';

const { RoomServiceClient, DataPacket_Kind } = require('livekit-server-sdk');

const args = process.argv.slice(2);
function arg(name, dflt) {
  const i = args.indexOf(name);
  return i >= 0 && args[i + 1] ? args[i + 1] : dflt;
}

const URL_ = arg('--url', process.env.LIVEKIT_URL || 'http://127.0.0.1:7880');
const KEY = arg('--key', process.env.LIVEKIT_KEY || 'devkey');
const SECRET = arg('--secret', process.env.LIVEKIT_SECRET || 'secret');
const ROOM = arg('--room', process.env.LIVEKIT_ROOM || 'voice');
const INTERVAL = parseInt(arg('--interval', '1600'), 10);

const roomClient = new RoomServiceClient(URL_, KEY, SECRET);

// 模拟转写序列（partial 逐字呈现，final 完整句），循环播放
const SCRIPTS = [
  {
    final: '今天天气不错，我们出去走走吧。',
    partials: ['今天', '今天天气', '今天天气不错', '今天天气不错，', '今天天气不错，我们', '今天天气不错，我们出去走走吧'],
  },
  {
    final: '明天下午三点开产品评审会。',
    partials: ['明天', '明天下午', '明天下午三点', '明天下午三点开', '明天下午三点开产品评审会'],
  },
  {
    final: '请帮我把这段文字输入到备忘录里。',
    partials: ['请帮我', '请帮我把', '请帮我把这段', '请帮我把这段文字', '请帮我把这段文字输入到备忘录里'],
  },
];

const seenParticipants = new Set();
const activeTimers = new Map();

function send(participant, obj) {
  const payload = Buffer.from(JSON.stringify(obj), 'utf8');
  roomClient
    .sendData(ROOM, payload, DataPacket_Kind.RELIABLE, [participant.identity])
    .catch((e) => console.error('sendData failed:', e.message));
}

function startScriptFor(participant) {
  let scriptIndex = 0;
  let step = 0;
  console.log(`agent: participant ${participant.identity} joined, start mock ASR`);
  const timer = setInterval(() => {
    const script = SCRIPTS[scriptIndex % SCRIPTS.length];
    if (step < script.partials.length) {
      send(participant, { type: 'asr.partial', text: script.partials[step] });
      step += 1;
    } else {
      send(participant, { type: 'asr.final', text: script.final });
      scriptIndex += 1;
      step = 0;
    }
  }, INTERVAL);
  activeTimers.set(participant.identity, timer);
}

function stopScriptFor(identity) {
  const timer = activeTimers.get(identity);
  if (timer) {
    clearInterval(timer);
    activeTimers.delete(identity);
    console.log(`agent: participant ${identity} left, stop mock ASR`);
  }
}

async function poll() {
  try {
    const participants = await roomClient.listParticipants(ROOM);
    const identities = new Set();
    for (const p of participants) {
      identities.add(p.identity);
      if (!seenParticipants.has(p.identity)) startScriptFor(p);
    }
    for (const id of [...seenParticipants]) {
      if (!identities.has(id)) stopScriptFor(id);
    }
    seenParticipants.clear();
    identities.forEach((id) => seenParticipants.add(id));
  } catch (e) {
    // 房间不存在属正常（无人加入时），静默重试
  }
}

console.log(`mock-asr-agent: url=${URL_} room=${ROOM} interval=${INTERVAL}ms`);
console.log('waiting for participants... (Ctrl+C to stop)');
poll();
setInterval(poll, 2000);

process.on('SIGINT', () => {
  activeTimers.forEach((t) => clearInterval(t));
  process.exit(0);
});
