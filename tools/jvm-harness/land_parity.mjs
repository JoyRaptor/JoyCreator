// Writes the reference numbers for LandTest: the web pilot's own Land (tools/vislab-web/vislab-engine.js, loaded as it
// is) fed 400 s of a made-up song in uneven frames. Land.java must hold the same rows.
//
//   node tools/jvm-harness/land_parity.mjs   ->  tools/jvm-harness/fixtures/vislab_land.txt
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const ctx = { Math, Float32Array, console };
ctx.globalThis = ctx;
vm.createContext(ctx);
for (const f of ['vislab-audio.js', 'vislab-score.js', 'vislab-engine.js']) vm.runInContext(fs.readFileSync(path.resolve(here, '../vislab-web', f), 'utf8'), ctx);
const land = new ctx.VisEngine.Land();

let t = 0;
for (let i = 0; t < 400; i++) {
  const dt = [1 / 60, 1 / 30, 0.021, 0.7][i % 50 === 49 ? 3 : i % 3];   // mirrored in LandTest.feed
  land.hear({ bass: 0.5 + 0.5 * Math.sin(t * 0.9), mid: 0.5 + 0.5 * Math.sin(t * 0.31 + 1), high: 0.5 + 0.5 * Math.sin(t * 2.3 + 2), level: 0.5 + 0.5 * Math.sin(t * 0.07) }, dt);
  t += dt;
}
const out = [land.held.toFixed(6)];
for (let i = 0; i < land.rows.length; i += 29) out.push(land.rows[i].toFixed(6));
const dest = path.join(here, 'fixtures', 'vislab_land.txt');
fs.writeFileSync(dest, out.join('\n') + '\n');
console.log(`${dest}  ${out.length} numbers`);
