#!/usr/bin/env node
/**
 * FlashVoice: 生成 librime-predict 的建库输入（v1 = 接龙联想 + 句首高频词）
 *
 * 数据来源（Apache-2.0）：
 *   词频表（默认 native-core/data/essay.t2s.txt，可传参指定）—— 词\t频
 *   源表 vendor/rime-essay/essay.txt 为繁体，请先用 opencc 转简体：
 *     opencc -c t2s.json -i vendor/rime-essay/essay.txt -o native-core/data/essay.t2s.txt
 *
 * 输出（stdout，喂给 build_predict）：key\tvalue\tweight
 *   - 接龙：key=已提交词 A（频≥KEY_MIN_FREQ），value=以 A 尾字开头的高频词 B（B 频降序 top N）
 *   - 句首：key="$"，value=全局高频词（top M）
 *
 * 用法: node scripts/build-predict-data.js [词频表路径] > triplets.tsv
 */
'use strict';

const fs = require('fs');
const path = require('path');

const ROOT = path.join(__dirname, '..');
const CORPUS = process.argv[2] || path.join(ROOT, 'native-core', 'data', 'essay.t2s.txt');
const CHAIN_TOP = 8;        // 每个接龙 key 的候选数
const START_TOP = 30;       // 句首候选数
const MIN_FREQ = 1;         // 词表收录门槛
const KEY_MIN_FREQ = 5;     // 作为联想 key 的词频门槛
const VALUE_MIN_FREQ = 10;  // 作为联想 value 的词频门槛
const MAX_WORD_LEN = 6;
const MAX_ENTRIES = 600000; // 条目总量上限（控制 db 体积）

const reChinese = /^[\u4e00-\u9fff]+$/;

// 1. 读词频表（繁转简可能产生同词多源 → 合并取最大频）
const freqMap = new Map();
const raw = fs.readFileSync(CORPUS, 'utf8');
for (const line of raw.split('\n')) {
  const idx = line.lastIndexOf('\t');
  if (idx < 0) continue;
  const text = line.slice(0, idx).trim();
  const freq = parseInt(line.slice(idx + 1).trim(), 10);
  if (!Number.isFinite(freq) || freq < MIN_FREQ) continue;
  if (!reChinese.test(text)) continue;
  if (text.length < 1 || text.length > MAX_WORD_LEN) continue;
  const prev = freqMap.get(text) || 0;
  if (freq > prev) freqMap.set(text, freq);
}

const words = [...freqMap.entries()].map(([text, freq]) => ({ text, freq }));
if (words.length === 0) {
  console.error('词频表解析为空: ' + CORPUS);
  process.exit(1);
}

// 全局频降序（同频按字序稳定化）
words.sort((a, b) => b.freq - a.freq || (a.text < b.text ? -1 : 1));

// 2. 首字索引
const byFirstChar = new Map();
for (const w of words) {
  const c = w.text[0];
  if (!byFirstChar.has(c)) byFirstChar.set(c, []);
  byFirstChar.get(c).push(w);
}

// 3. 接龙条目：key=词A（常用），value=以 A 尾字开头的常用词 B
const out = [];
const seen = new Set();
for (const a of words) {
  if (out.length >= MAX_ENTRIES) break;
  if (a.freq < KEY_MIN_FREQ) continue;
  const tail = a.text[a.text.length - 1];
  const cands = (byFirstChar.get(tail) || []).filter(
    (b) => b.text !== a.text && b.freq >= VALUE_MIN_FREQ,
  );
  if (cands.length === 0) continue;
  let n = 0;
  for (const b of cands) {
    if (n >= CHAIN_TOP || out.length >= MAX_ENTRIES) break;
    const sig = `${a.text}\t${b.text}`;
    if (seen.has(sig)) continue;
    seen.add(sig);
    out.push(`${a.text}\t${b.text}\t${b.freq}`);
    n++;
  }
}

// 4. 句首条目（全局高频词）
for (let i = 0; i < Math.min(START_TOP, words.length); i++) {
  out.push(`$\t${words[i].text}\t${words[i].freq}`);
}

process.stdout.write(out.join('\n') + '\n');
console.error(`words=${words.length} entries=${out.length}`);
