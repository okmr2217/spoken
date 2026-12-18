// Synthesize scripts to 16k mono PCM. Usage: node tts.mjs
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { ROOT, LOCAL, apiKey, parseScript, silence, pcmToWav, pcmSec } from './lib.mjs';

const MODEL = 'gemini-3.8-flash-tts';
const VOICE = 'Kore';
const STYLE = 'none';
const AUDIO = path.join(LOCAL, 'audio');
const CACHE = path.join(AUDIO, 'cache');
fs.mkdirSync(CACHE, { recursive: true });
const key = apiKey();

async function synthInteractions(text) {
  const hash = crypto.createHash('sha1').update([MODEL, VOICE, STYLE, text].join('\n')).digest('hex').slice(0, 16);
  const f = path.join(CACHE, hash + '.pcm');
  if (fs.existsSync(f)) return fs.readFileSync(f);
  const body = {
    model: MODEL,
    input: [{ type: 'user_input', content: [{ type: 'text', text }] }],
    generation_config: { speech_config: [{ voice: VOICE }] },
  };
  for (let attempt = 1; ; attempt++) {
    const res = await fetch('https://generativelanguage.googleapis.com/v1beta/interactions', {
      method: 'POST', headers: { 'x-goog-api-key': key, 'content-type': 'application/json' }, body: JSON.stringify(body),
    });
    const txt = await res.text();
    if (!res.ok) {
      if (res.status === 429 && /per day/.test(txt)) throw new Error('DAILY_LIMIT');
      if (res.status === 429 && attempt < 40) { const m = txt.match(/retry in ([\d.]+)s/); const w = (m ? Number(m[1]) : 60) + 3; console.log(`  [tts] 429, waiting ${w}s`); await new Promise((r) => setTimeout(r, w * 1000)); continue; }
      if (attempt < 3 && res.status >= 500) continue;
      throw new Error(`TTS HTTP ${res.status}: ${txt.slice(0, 600)}`);
    }
    const j = JSON.parse(txt);
    let data, mime;
    for (const s of j.steps ?? []) if (s.type === 'model_output') for (const c of s.content ?? []) if (c.type === 'audio') { data = c.data; mime = c.mime_type; }
    if (!data) throw new Error('no audio in response: ' + txt.slice(0, 600));
    let pcm = Buffer.from(data, 'base64');
    console.log(`  [tts] mime=${mime} bytes=${pcm.length} head=${pcm.subarray(0, 4).toString('latin1').replace(/[^\x20-\x7e]/g, '.')}`);
    // Interactions API returns WAV (24 kHz mono 16-bit) by default; resample to 16 kHz raw PCM via ffmpeg (docker).
    if (pcm.subarray(0, 4).toString('latin1') === 'RIFF') {
      const rate = pcm.readUInt32LE(24);
      if (rate === 16000) pcm = pcm.subarray(44);
      else {
        const tmp = path.join(CACHE, hash + '.src.wav'); fs.writeFileSync(tmp, pcm);
        execFileSync('docker', ['run', '--rm', '-u', `${process.getuid()}:${process.getgid()}`, '-v', `${ROOT}:/w`, '-w', '/w', 'spoken-ffmpeg', '-y', '-loglevel', 'error', '-i', path.relative(ROOT, tmp), '-ar', '16000', '-ac', '1', '-f', 's16le', path.relative(ROOT, f)]);
        fs.unlinkSync(tmp);
        return fs.readFileSync(f);
      }
    }
    fs.writeFileSync(f, pcm);
    return pcm;
  }
}

// Fallback: generateContent TTS models (free tier of gemini-3.8-flash-tts is 10 requests/day).
const FALLBACKS = ['gemini-3.1-flash-tts-preview', 'gemini-2.5-flash-preview-tts'];
let dailyLimited = false;
async function synthFallback(text) {
  for (const m of FALLBACKS) {
    const hash = crypto.createHash('sha1').update([m, VOICE, text].join('\n')).digest('hex').slice(0, 16);
    const f = path.join(CACHE, hash + '.pcm');
    if (fs.existsSync(f)) return fs.readFileSync(f);
    for (let attempt = 1; attempt <= 12; attempt++) {
      const res = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${m}:generateContent`, {
        method: 'POST', headers: { 'x-goog-api-key': key, 'content-type': 'application/json' },
        body: JSON.stringify({ contents: [{ parts: [{ text }] }], generationConfig: { responseModalities: ['AUDIO'], speechConfig: { voiceConfig: { prebuiltVoiceConfig: { voiceName: VOICE } } } } }),
      });
      const txt = await res.text();
      if (res.status === 429 && attempt < 12 && !/per day/i.test(txt)) { await new Promise((r) => setTimeout(r, 25000)); continue; }
      if (res.status === 400 && /only be used for TTS/.test(txt) && attempt < 6) continue;
      if (!res.ok) { console.log(`  [tts:${m}] HTTP ${res.status} ${txt.slice(0, 200).replace(/\s+/g, ' ')}`); break; }
      const part = JSON.parse(txt).candidates?.[0]?.content?.parts?.find((p) => p.inlineData);
      if (!part) { console.log(`  [tts:${m}] no audio`); break; }
      const raw = Buffer.from(part.inlineData.data, 'base64');
      console.log(`  [tts:${m}] mime=${part.inlineData.mimeType} bytes=${raw.length}`);
      const tmp = path.join(CACHE, hash + '.src.raw'); fs.writeFileSync(tmp, raw);
      execFileSync('docker', ['run', '--rm', '-u', `${process.getuid()}:${process.getgid()}`, '-v', `${ROOT}:/w`, '-w', '/w', 'spoken-ffmpeg', '-y', '-loglevel', 'error', '-f', 's16le', '-ar', '24000', '-ac', '1', '-i', path.relative(ROOT, tmp), '-ar', '16000', '-ac', '1', '-f', 's16le', path.relative(ROOT, f)]);
      fs.unlinkSync(tmp);
      return fs.readFileSync(f);
    }
  }
  throw new Error('all TTS routes failed for: ' + text.slice(0, 30));
}
async function synth(text) {
  if (!dailyLimited) {
    try { return await synthInteractions(text); } catch (e) { if (e.message !== 'DAILY_LIMIT') throw e; dailyLimited = true; console.log('  [tts] gemini-3.8-flash-tts daily limit reached; using fallback models'); }
  }
  return synthFallback(text);
}

export function save(name, pcm) {
  fs.writeFileSync(path.join(AUDIO, name + '.pcm'), pcm);
  fs.writeFileSync(path.join(AUDIO, name + '.wav'), pcmToWav(pcm));
  console.log(`${name}: ${pcmSec(pcm).toFixed(1)} s`);
}

const names = ['s1-long', 's2-list', 's3-correction', 's4-terms', 's5-pauses'];
const out = {};
for (const n of names) {
  const items = parseScript(path.join(ROOT, 'tools/stage0/scripts', n + '.txt'));
  const parts = [];
  for (let i = 0; i < items.length; i++) {
    const it = items[i];
    if (it.type === 'pause') parts.push(silence(it.sec));
    else {
      parts.push(await synth(it.text));
      if (items[i + 1]?.type === 'text') parts.push(silence(0.6));
    }
  }
  out[n] = Buffer.concat(parts);
  save(n, out[n]);
}
for (const s of [30, 60, 120]) save(`silence-${s}`, Buffer.concat([out['s3-correction'], silence(s), out['s2-list']]));
