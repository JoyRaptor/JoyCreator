// Writes the reference numbers for SongMapTest: the web pilot's own SongMap and Score (tools/vislab-web, loaded as they
// are) fed a made-up song of 150 s with five passages. SongMap.java and Score.java must hold the same.
//
//   node tools/jvm-harness/songmap_parity.mjs   ->  tools/jvm-harness/fixtures/vislab_songmap.txt
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const ctx = { Math, Float32Array, Float64Array, console };
ctx.globalThis = ctx;
vm.createContext(ctx);
for (const f of ['vislab-audio.js', 'vislab-score.js']) vm.runInContext(fs.readFileSync(path.resolve(here, '../vislab-web', f), 'utf8'), ctx);
const { SongMap, Score } = ctx.VisScore;

// Mirrored in SongMapTest.at: one step of 1/60 s. Passages: quiet, full, quiet, loud and deep, full.
const PASSAGE = [[0, 0], [30, 1], [60, 0], [85, 2], [120, 1]];
const fr = Math.fround;
function at(n) {
  const t = n / 60;
  let kind = 0;
  for (const [from, k] of PASSAGE) if (t >= from) kind = k;
  const beat = n % 30, big = kind === 2 ? 1 : kind === 1 ? 0.7 : 0.25;
  const raw = new Float32Array(128);
  for (let k = 0; k < 128; k++) {
    let v = 0.1 * big * (1 + Math.sin(k * 0.3 + Math.floor(t * 2) * 0.7));
    if (k < 32) v += (kind === 0 ? 0.05 : 0.6 * big) * Math.exp(-beat / 6);                             // the low drum
    const tune = 62 + 12 * Math.sin(Math.floor(t * 4) * 1.3), d = k - tune;
    v += 0.6 * Math.exp(-d * d / 8) * Math.exp(-(n % 15) / 20);                                         // a plucked tune
    if (kind > 0 && k > 110 && n % 15 < 3) v += 0.3;                                                    // hats
    if (n >= 4200 && n < 4206 && k > 84 && k < 100) v += 0.9;                                           // one odd sound
    raw[k] = fr(Math.min(1, v));
  }
  return {
    raw, punch: fr(kind > 0 && beat === 0 ? 0.6 + 0.4 * big : 0), snareHit: fr(kind > 0 && n % 60 === 30 ? 0.8 : 0),
    hatHit: fr(kind > 0 && n % 15 === 0 ? 0.55 : 0), level: fr(big), mid: fr(0.3 * big), high: fr(0.2 * big), bright: fr(0.3 + 0.2 * big),
    barPhase: fr((n % 120) / 120), loudDb: fr(-40 + 30 * big), deepDb: fr(-60 + 40 * big)
  };
}

const out = [];
const put = (name, list) => out.push(name + ' ' + Array.from(list, (v) => v.toFixed(5)).join(' '));
const map = new SongMap(), heard = new SongMap();
const s = new Score();
const sample = (what) => { const a = []; for (let i = 0; i < s.rows.length; i += 53) a.push(s.rows[i]); put(what, a); };
for (let n = 1; n <= 150 * 60; n++) {
  const f = at(n);
  map.hear(f, 1 / 60);
  if (n <= 47 * 60) heard.hear(f, 1 / 60);
  if (n === 47 * 60) { s.stand(heard, heard.time); sample('live'); }
}
for (let l = 0; l < 7; l++) { const L = map.lanes[l]; put('lane' + l, [L.t.length, ...L.t.slice(-9), ...L.what.slice(-9), ...L.pitch.slice(-9), ...L.seed.slice(-9)]); }
map.finish();
put('poles', [map.poles.length, ...map.poles.slice(0, 20)]);
put('tune', map.tune.filter((v, i) => i % 7 === 0));
put('starts', map.starts.map((h) => h * 0.5)); put('labels', map.label);
for (const k of ['loud', 'deep', 'midd', 'keen', 'lift', 'mood', 'gust', 'seed', 'into', 'left']) put(k, map[k]);
s.stand(map, 0); sample('start');
s.stand(map, 71.37); sample('inside');
s.stand(map, 149.9); sample('end');
s.stand(map, 149.9, 150); sample('round');
s.stand(map, 450.23, 150); sample('round3');
s.stand(map, 47, 150, heard, 0.35); sample('over');
put('half', [s.half(16, 0), s.half(17, 0), s.half(16, 0, 1.37)]);
const dest = path.join(here, 'fixtures', 'vislab_songmap.txt');
fs.writeFileSync(dest, out.join('\n') + '\n');
console.log(`${dest}  ${out.length} lines; passages at ${map.starts.map((h) => h / 2)} numbered ${map.label}; landmarks ${map.lanes[6].t.map((t) => t.toFixed(1))}`);
