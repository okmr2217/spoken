// Usage: node stream.mjs --model <name> --mode VERBATIM|SMART --audio <pcm> --out <jsonl> [--no-vocab] [--no-mode]
import fs from 'node:fs';
import { apiKey, customVocabulary, RATE } from './lib.mjs';

const args = {};
for (let i = 2; i < process.argv.length; i++) {
  const a = process.argv[i];
  if (a.startsWith('--')) { const k = a.slice(2); const n = process.argv[i + 1]; if (n === undefined || n.startsWith('--')) args[k] = true; else { args[k] = n; i++; } }
}
const { model, mode, audio, out } = args;
if (!model || !audio || !out) { console.error('need --model --audio --out [--mode]'); process.exit(2); }

const CHUNK_MS = 100, CHUNK_BYTES = (RATE * 2 * CHUNK_MS) / 1000;
const pcm = fs.readFileSync(audio);
const log = fs.createWriteStream(out);
let t0 = null; // first audio chunk (ms, performance.now)
const tStart = performance.now();
let audioMs = 0, finals = [], interims = 0, finalCount = 0, closeInfo = null, streamEnded = false, lastMsgAt = performance.now();
function ev(kind, data) {
  const now = performance.now();
  log.write(JSON.stringify({ t_ms: t0 === null ? null : Math.round(now - t0), wall_ms: Math.round(now - tStart), audio_ms: audioMs, kind, data }) + '\n');
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const url = `wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=${apiKey()}`;
const ws = new WebSocket(url);
let setupResolve; const setupDone = new Promise((r) => (setupResolve = r));
let closed = false; const closedP = new Promise((r) => ws.addEventListener('close', () => r()));

async function decode(d) {
  if (typeof d === 'string') return d;
  if (d instanceof Blob) return await d.text();
  return Buffer.from(d).toString('utf8');
}
ws.addEventListener('open', () => {
  ev('open', null);
  const t = { languageCodes: ['ja-JP'] };
  if (!args['no-mode']) t.mode = mode;
  if (!args['no-vocab']) t.customVocabulary = customVocabulary();
  ws.send(JSON.stringify({ setup: { model: 'models/' + model, generationConfig: { responseModalities: ['TEXT'] }, inputAudioTranscription: t } }));
  ev('setup_sent', { mode: t.mode ?? null, vocab: t.customVocabulary?.length ?? 0 });
});
ws.addEventListener('message', async (e) => {
  const txt = await decode(e.data);
  lastMsgAt = performance.now();
  let j; try { j = JSON.parse(txt); } catch { j = { _raw: txt.slice(0, 500) }; }
  ev('server', j);
  if ('setupComplete' in j) setupResolve();
  const sc = j.serverContent;
  if (sc?.interimInputTranscription) interims++;
  if (sc?.inputTranscription) { finalCount++; finals.push(sc.inputTranscription.text ?? ''); }
});
ws.addEventListener('error', (e) => { ev('error', { message: String(e.message ?? e.type) }); setupResolve(); });
ws.addEventListener('close', (e) => { closed = true; closeInfo = { code: e.code, reason: e.reason }; ev('close', closeInfo); setupResolve(); });

// wait for setupComplete (or first message / failure), max 15 s
await Promise.race([setupDone, sleep(15000), closedP]);

let sentAll = false;
if (!closed) {
  t0 = performance.now();
  const n = Math.ceil(pcm.length / CHUNK_BYTES);
  for (let i = 0; i < n && !closed; i++) {
    const target = t0 + i * CHUNK_MS;
    const wait = target - performance.now();
    if (wait > 0) await sleep(wait);
    const chunk = pcm.subarray(i * CHUNK_BYTES, (i + 1) * CHUNK_BYTES);
    ws.send(JSON.stringify({ realtimeInput: { audio: { data: chunk.toString('base64'), mimeType: `audio/pcm;rate=${RATE}` } } }));
    audioMs = Math.round(((i * CHUNK_BYTES + chunk.length) / (RATE * 2)) * 1000);
  }
  sentAll = !closed;
  if (sentAll) {
    ws.send(JSON.stringify({ realtimeInput: { audioStreamEnd: true } }));
    streamEnded = true; ev('stream_end_sent', null);
    const endAt = performance.now(); lastMsgAt = endAt;
    while (!closed && performance.now() - lastMsgAt < 10000 && performance.now() - endAt < 30000) await sleep(200);
  }
}
if (!closed) { ws.close(1000); await Promise.race([closedP, sleep(3000)]); }
if (!closeInfo) { closeInfo = { code: null, reason: 'no close event' }; }

const final = mode === 'SMART' ? (finals.at(-1) ?? '') : finals.join('');
fs.writeFileSync(out + '.txt', final);
await new Promise((r) => log.end(r));
console.log(`${out.split('/').pop()}: finals=${finalCount} interims=${interims} close=${closeInfo.code} "${closeInfo.reason}" audio_sent=${sentAll} (${(audioMs / 1000).toFixed(1)}s)`);
