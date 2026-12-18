import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

export const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
export const LOCAL = path.join(ROOT, 'local');
export const RATE = 16000;
export const BYTES_PER_SEC = RATE * 2;

export function loadEnv(file = path.join(LOCAL, '.env')) {
  const env = {};
  for (const line of fs.readFileSync(file, 'utf8').split('\n')) {
    const m = line.match(/^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$/);
    if (!m || line.trim().startsWith('#')) continue;
    env[m[1]] = m[2].replace(/^(['"])(.*)\1$/, '$2');
  }
  return env;
}
export function apiKey() {
  const k = process.env.GEMINI_API_KEY || loadEnv().GEMINI_API_KEY;
  if (!k) throw new Error('GEMINI_API_KEY not found');
  return k;
}

export function loadGlossary(file = path.join(LOCAL, 'glossary.txt')) {
  const pairs = [];
  for (const raw of fs.readFileSync(file, 'utf8').split('\n')) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    const i = line.indexOf('→');
    if (i < 0) continue;
    pairs.push([line.slice(0, i).trim(), line.slice(i + 1).trim()]);
  }
  return pairs;
}
export function customVocabulary() {
  return [...new Set(loadGlossary().map((p) => p[1]).filter(Boolean))];
}

export function silence(sec) {
  return Buffer.alloc(Math.round(sec * RATE) * 2);
}
export function pcmToWav(pcm) {
  const h = Buffer.alloc(44);
  h.write('RIFF', 0); h.writeUInt32LE(36 + pcm.length, 4); h.write('WAVE', 8);
  h.write('fmt ', 12); h.writeUInt32LE(16, 16); h.writeUInt16LE(1, 20); h.writeUInt16LE(1, 22);
  h.writeUInt32LE(RATE, 24); h.writeUInt32LE(BYTES_PER_SEC, 28); h.writeUInt16LE(2, 32); h.writeUInt16LE(16, 34);
  h.write('data', 36); h.writeUInt32LE(pcm.length, 40);
  return Buffer.concat([h, pcm]);
}
export const pcmSec = (b) => b.length / BYTES_PER_SEC;

// Parse script into items: {type:'text',text} | {type:'pause',sec}
export function parseScript(file) {
  const items = [];
  for (const raw of fs.readFileSync(file, 'utf8').split('\n')) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    const m = line.match(/^\[間\s*([\d.]+)\s*秒\]$/);
    if (m) items.push({ type: 'pause', sec: Number(m[1]) });
    else items.push({ type: 'text', text: line });
  }
  return items;
}
