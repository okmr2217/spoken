// Run all 32 combinations: 4 lanes (model x mode) in parallel, sequential within a lane.
// Usage: node run-all.mjs [--only <audio>] ; skips runs whose .jsonl already exists unless --force
import fs from 'node:fs';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { LOCAL } from './lib.mjs';

const models = ['gemini-transcribe-live-1', 'gemini-3.5-transcribe-live'];
const modes = ['VERBATIM', 'SMART'];
const audios = ['s1-long', 's2-list', 's3-correction', 's4-terms', 's5-pauses', 'silence-30', 'silence-60', 'silence-120'];
const force = process.argv.includes('--force');
const oi = process.argv.indexOf('--only'); const only = oi > 0 ? process.argv[oi + 1] : null;
fs.mkdirSync(path.join(LOCAL, 'results'), { recursive: true });
const here = path.dirname(new URL(import.meta.url).pathname);

const run = (extra) => new Promise((res) => {
  const p = spawn('node', [path.join(here, 'stream.mjs'), ...extra], { stdio: ['ignore', 'pipe', 'pipe'] });
  let o = ''; p.stdout.on('data', (d) => (o += d)); p.stderr.on('data', (d) => (o += d));
  p.on('close', (c) => res({ c, o: o.trim() }));
});

async function lane(model, mode) {
  for (const a of audios) {
    if (only && a !== only) continue;
    const out = path.join(LOCAL, 'results', `${a}__${model}__${mode}.jsonl`);
    if (!force && fs.existsSync(out + '.txt')) continue;
    const base = ['--model', model, '--mode', mode, '--audio', path.join(LOCAL, 'audio', a + '.pcm'), '--out', out];
    const r = await run(base);
    console.log(r.o.split('\n').slice(-3).join(' | '));
  }
}
await Promise.all(models.flatMap((m) => modes.map((mo) => lane(m, mo))));
console.log('done');
