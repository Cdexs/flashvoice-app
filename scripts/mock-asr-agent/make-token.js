#!/usr/bin/env node
/**
 * 生成给手机设置页粘贴的 LiveKit Access Token（联调用）。
 * 用法: node make-token.js [--room voice] [--identity phone1] [--url wss://192.168.x.x:7880]
 */
'use strict';

const { AccessToken } = require('livekit-server-sdk');

const args = process.argv.slice(2);
function arg(name, dflt) {
  const i = args.indexOf(name);
  return i >= 0 && args[i + 1] ? args[i + 1] : dflt;
}

const room = arg('--room', process.env.LIVEKIT_ROOM || 'voice');
const identity = arg('--identity', 'flashvoice-phone');
const apiKey = arg('--key', process.env.LIVEKIT_KEY || 'devkey');
const apiSecret = arg('--secret', process.env.LIVEKIT_SECRET || 'secret');
const livekitUrl = arg('--url', process.env.LIVEKIT_WS_URL || 'wss://<PC-LAN-IP>:7880');

async function main() {
  const token = new AccessToken(apiKey, apiSecret, { identity, ttl: '12h' });
  token.addGrant({ room, roomJoin: true, canPublish: true, canSubscribe: false });
  const jwt = await token.toJwt();
  console.log('LiveKit 服务器地址（设置页第一栏）:');
  console.log(`  ${livekitUrl}`);
  console.log('Access Token（设置页第二栏）:');
  console.log(`  ${jwt}`);
}

main().catch((e) => {
  console.error('token generation failed:', e.message);
  process.exit(1);
});
