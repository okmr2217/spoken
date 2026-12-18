// Usage: node report.mjs  -> local/results/summary.md
import fs from 'node:fs';
import path from 'node:path';
import { LOCAL, BYTES_PER_SEC, customVocabulary } from './lib.mjs';

const RES = path.join(LOCAL, 'results');
const AUD = path.join(LOCAL, 'audio');
const vocab = customVocabulary();
const files = fs.readdirSync(RES).filter((f) => f.endsWith('.jsonl') && !f.startsWith('_'));
const runs = [];
for (const f of files) {
  const [audio, model, mode] = f.replace(/\.jsonl$/, '').split('__');
  const evs = fs.readFileSync(path.join(RES, f), 'utf8').split('\n').filter(Boolean).map((l) => JSON.parse(l));
  const txtFile = path.join(RES, f + '.txt');
  const transcript = fs.existsSync(txtFile) ? fs.readFileSync(txtFile, 'utf8') : '';
  const server = evs.filter((e) => e.kind === 'server');
  const isTr = (e) => e.data?.serverContent?.interimInputTranscription || e.data?.serverContent?.inputTranscription;
  const interims = server.filter((e) => e.data?.serverContent?.interimInputTranscription);
  const finals = server.filter((e) => e.data?.serverContent?.inputTranscription);
  const nonEmpty = (e) => (e.data.serverContent.interimInputTranscription ?? e.data.serverContent.inputTranscription).text;
  const timed = server.filter((e) => e.t_ms !== null);
  const gap = (arr) => { let m = 0, at = 0; for (let i = 1; i < arr.length; i++) { const g = arr[i].t_ms - arr[i - 1].t_ms; if (g > m) { m = g; at = arr[i - 1].t_ms; } } return [m, at]; };
  const trTimed = timed.filter((e) => isTr(e) && nonEmpty(e));
  const close = evs.findLast((e) => e.kind === 'close')?.data;
  const errors = evs.filter((e) => e.kind === 'error').map((e) => e.data.message);
  const apiErr = server.filter((e) => e.data?.error || e.data?.goAway).map((e) => JSON.stringify(e.data).slice(0, 300));
  const last = evs.findLast((e) => e.kind === 'stream_end_sent');
  const setupOk = server.some((e) => 'setupComplete' in e.data);
  const r = { audio, model, mode, transcript, interims: interims.length, finals: finals.length, firstInterim: trTimed[0]?.t_ms ?? null,
    maxGapAll: gap(timed), maxGapTr: gap(trTimed), close, errors: errors.concat(apiErr), streamEnded: !!last, setupOk,
    endAudioMs: evs.filter((e) => e.kind === 'server').at(-1)?.audio_ms, trTimed, events: evs, setup: evs.find((e) => e.kind === 'setup_sent')?.data };
  const m = audio.match(/^silence-(\d+)$/);
  if (m) {
    const s3 = fs.statSync(path.join(AUD, 's3-correction.pcm')).size / BYTES_PER_SEC * 1000;
    const start = s3, end = s3 + Number(m[1]) * 1000;
    const during = trTimed.filter((e) => e.t_ms >= start && e.t_ms < end);
    const after = trTimed.filter((e) => e.t_ms >= end);
    r.sil = { start, end, during: during.length, firstAfter: after[0] ? after[0].t_ms - end : null, afterCount: after.length, lastBefore: trTimed.filter((e) => e.t_ms < start).at(-1)?.t_ms };
  }
  runs.push(r);
}
const order = ['s1-long', 's2-list', 's3-correction', 's4-terms', 's5-pauses', 'silence-30', 'silence-60', 'silence-120'];
runs.sort((a, b) => order.indexOf(a.audio) - order.indexOf(b.audio) || a.model.localeCompare(b.model) || a.mode.localeCompare(b.mode));
const audios = [...new Set(runs.map((r) => r.audio))];
const sec = (ms) => (ms === null || ms === undefined ? '-' : (ms / 1000).toFixed(1) + 's');
const L = [];
L.push('# Stage 0 summary', '', `generated: ${new Date().toISOString()}`, '', `customVocabulary: ${vocab.length} terms`, '');
L.push('## Overview', '', '| audio | model | mode | setup | interim | final | first interim | max gap (all msgs) | max gap (transcription) | close | stream_end | notes |', '|---|---|---|---|---|---|---|---|---|---|---|---|');
for (const r of runs) {
  const notes = [r.setup?.mode === null ? 'no mode' : '', r.setup?.vocab === 0 ? 'no vocab' : '', ...r.errors.map((e) => 'ERR ' + e.slice(0, 120))].filter(Boolean).join('; ');
  L.push(`| ${r.audio} | ${r.model} | ${r.mode} | ${r.setupOk ? 'ok' : 'NO'} | ${r.interims} | ${r.finals} | ${sec(r.firstInterim)} | ${sec(r.maxGapAll[0])} @${sec(r.maxGapAll[1])} | ${sec(r.maxGapTr[0])} @${sec(r.maxGapTr[1])} | ${r.close ? r.close.code + ' ' + (r.close.reason || '') : '?'} | ${r.streamEnded ? 'yes' : 'NO'} | ${notes} |`);
}
const silRuns = runs.filter((r) => r.sil);
if (silRuns.length) {
  L.push('', '## Silence tests', '', 'Audio = s3-correction + N s zero PCM (streamed in real time) + s2-list. Times are relative to first audio chunk.', '',
    '| audio | model | mode | silence region | transcriptions inside silence | first transcription after silence end | transcription msgs after | close |', '|---|---|---|---|---|---|---|---|');
  for (const r of silRuns) L.push(`| ${r.audio} | ${r.model} | ${r.mode} | ${sec(r.sil.start)}-${sec(r.sil.end)} | ${r.sil.during} | ${r.sil.firstAfter === null ? 'NONE' : '+' + sec(r.sil.firstAfter)} | ${r.sil.afterCount} | ${r.close ? r.close.code + ' ' + (r.close.reason || '') : '?'} |`);
}
L.push('', '## Transcripts per audio', '');
for (const a of audios) {
  L.push(`### ${a}`, '');
  for (const r of runs.filter((x) => x.audio === a)) {
    const hits = vocab.filter((v) => r.transcript.toLowerCase().includes(v.toLowerCase()));
    L.push(`#### ${r.model} / ${r.mode}`, '', `vocab terms found (${hits.length}/${vocab.length}): ${hits.join(', ') || '-'}`, '', '```', r.transcript || '(empty)', '```', '');
  }
}
fs.writeFileSync(path.join(RES, 'summary.md'), L.join('\n'));
console.log('wrote summary.md,', runs.length, 'runs');
