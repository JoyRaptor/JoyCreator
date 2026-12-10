// Runs the REAL export code of tools/spritelab/SpriteLab.html (buildJson, bakeList and the id helpers it
// calls, cut out of the page text, not copied) on a made-up sheet, and writes the two .sprite.json files
// the web page would download. tools/jvm-harness/SpriteLabWebSidecarTest.java then feeds them to the
// phone's own SpriteSheet.fromJson. P062.
//
// Usage: node tools/spritelab/sidecar_fixture.mjs <outDir> [--fault=<name>]
// --fault plants a deliberate mistake so the check can be shown to FAIL:
//   rename-cols   the grid width is written under the wrong key
//   drop-presets  the animations are left out
//   shift-frames  every animation frame is off by one
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const html = fs.readFileSync(path.join(here, 'SpriteLab.html'), 'utf8');
const out = process.argv[2];
const fault = (process.argv.find(a => a.startsWith('--fault=')) || '').slice(8);
if (!out) { console.error('usage: sidecar_fixture.mjs <outDir> [--fault=name]'); process.exit(2); }

function between(a, b) {
  const i = html.indexOf(a), j = html.indexOf(b, i);
  if (i < 0 || j < 0) { console.error('cannot find ' + a + ' ... ' + b + ' in SpriteLab.html'); process.exit(2); }
  return html.slice(i, j);
}
const code = [
  between('function sidOf(', '/* ── art'),
  between('function bakeList(', 'function goneFrameCount'),
  between('function buildJson(', 'function refreshJson'),
].join('\n');

// A 4 x 3 sheet, 8 px margin, 2 px gutters, cells 1 and 0 swapped on the grid (what dragging does).
const S = {
  sources: [{ name: 'hero.png', w: 420, h: 330, cols: 4, rows: 3, mgX: 8, mgY: 8, spX: 2, spY: 2,
              order: [1, 0, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11], keyColor: null, keyTol: 0, gone: false }],
  active: 0, fps: 10, seq: [], clips: [], xf: {}, names: {}, tags: {}, visemes: {},
  pivotX: 0.5, pivotY: 0.5, loopMode: 'loop', fmt: 'png',
};
S.names['s0:0'] = 'idle'; S.names['s0:5'] = 'blink';
S.tags['s0:5'] = ['face', 'eyes'];
S.visemes['s0:0'] = 'REST'; S.visemes['s0:3'] = 'OO';
S.clips.push({ id: 'walk', name: 'walk', fps: 12, type: 'pingpong',
  frames: [{ id: 's0:0', hold: 1 }, { id: 's0:2', hold: 3 }, { id: 's0:3', hold: 1 }] });
S.clips.push({ id: 'blink', name: 'blink', fps: 6, type: 'once',
  frames: [{ id: 's0:5', hold: 1 }, { id: 's0:6', hold: 1 }] });

const ctx = { S, Math, Object, JSON, uid: () => 'sheet-fixture',
  $: id => ({ iBase: { value: 'hero' } }[id]), src: () => S.sources[S.active] };
vm.createContext(ctx);
vm.runInContext(code + '\nthis.buildJson = buildJson; this.bakeList = bakeList;', ctx);

const grid = ctx.buildJson(null);
const baked = ctx.buildJson((() => { const b = ctx.bakeList(); return { ...b, cols: 3, rows: 2, map: b.map }; })());

function plant(j) {
  if (fault === 'rename-cols') { j.columns = j.cols; delete j.cols; }
  if (fault === 'drop-presets') delete j.presets;
  if (fault === 'shift-frames') (j.presets || []).forEach(p => { p.frames = p.frames.map(f => f + 1); });
  return j;
}
fs.mkdirSync(out, { recursive: true });
fs.writeFileSync(path.join(out, 'grid.sprite.json'), JSON.stringify(plant(grid), null, 2));
fs.writeFileSync(path.join(out, 'baked.sprite.json'), JSON.stringify(plant(baked), null, 2));
console.log('wrote grid.sprite.json and baked.sprite.json to ' + out + (fault ? ' (FAULT ' + fault + ')' : ''));
