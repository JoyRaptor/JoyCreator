// FACE-2: does the phone make the face mask exactly as the web pilot does?
// Replays MaskModelTest's edits through tools/avatarlab/al-mask.js + al-mask-poses.js (with the pilot's real landmark code,
// al-format.js) on the same head and compares the whole head after every step.
// Usage: node tools/jvm-harness/mask_parity.mjs <dump.json>   (run-avatar-mask.sh does it for you)
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url)), lab = path.join(here, '..', 'avatarlab');
const dump = JSON.parse(fs.readFileSync(process.argv[2], 'utf8'));
const ctx = { self: {} };
ctx.self.self = ctx.self;
vm.createContext(ctx);
// The tree helpers the mask uses, as al-model.js has them (AL.walk / AL.find / AL.boundsOf; pictures from the dump's sizes).
vm.runInContext(`self.AL = self.AL || {}; (function (AL) {
  AL.walk = function (n, fn, par, depth) { if (fn(n, par || null, depth || 0) === false) return; if (n.kids) for (var i = 0; i < n.kids.length; i++) AL.walk(n.kids[i], fn, n, (depth || 0) + 1); };
  AL.find = function (n, test) { var hit = null; AL.walk(n, function (k) { if (hit) return false; if (test(k)) { hit = k; return false; } }); return hit; };
  AL.img = { get: function (id) { var s = self.SIZES[id]; return s ? { w: s[0], h: s[1] } : null; } };
  AL.boundsOf = function (n) { var b = null; AL.walk(n, function (k) { if (k.type !== 'art') return; var im = AL.img.get(k.img); if (!im) return;
    var x0 = k.x, y0 = k.y, x1 = k.x + im.w, y1 = k.y + im.h; b = b ? { x0: Math.min(b.x0, x0), y0: Math.min(b.y0, y0), x1: Math.max(b.x1, x1), y1: Math.max(b.y1, y1) } : { x0: x0, y0: y0, x1: x1, y1: y1 }; }); return b; };
  AL.node = function () { return null; };
  AL.id = function (p) { return (p || 'n') + 'x'; };
})(self.AL);`, ctx);
ctx.self.SIZES = dump.sizes;
for (const f of ['al-format.js', process.env.MASK_PILOT_JS || 'al-mask.js', process.env.MASK_POSES_PILOT_JS || 'al-mask-poses.js'])
  vm.runInContext(fs.readFileSync(path.isAbsolute(f) ? f : path.join(lab, f), 'utf8'), ctx);
const AL = ctx.self.AL, M = AL.mask, MP = AL.maskPoses;

const set = JSON.parse(JSON.stringify(dump.fixture));
const TOL = 1e-6;
let fails = 0, compared = 0;
function same(where, a, b) {
  if (typeof a === 'number' || typeof b === 'number') {
    compared++;
    if (typeof a !== 'number' || typeof b !== 'number' || Math.abs(a - b) > TOL) { if (fails < 15) console.log(`FAIL  ${where}: phone ${JSON.stringify(a)} pilot ${JSON.stringify(b)}`); fails++; }
    return;
  }
  if (a === null || b === null || typeof a !== 'object' || typeof b !== 'object') {
    compared++;
    if (a !== b) { if (fails < 15) console.log(`FAIL  ${where}: phone ${JSON.stringify(a)} pilot ${JSON.stringify(b)}`); fails++; }
    return;
  }
  const ka = Object.keys(a), kb = Object.keys(b);
  for (const k of new Set([...ka, ...kb])) same(where + '.' + k, a[k], b[k]);
}

dump.steps.forEach((st, i) => {
  const [op, ...x] = st;
  switch (op) {
    case 'create': M.create(set); break;
    case 'snapAngle': M.snapAngle(set, x[0]); break;
    case 'place': M.place(set, x[0], x[1], x[2], x[3]); break;
    case 'hide': M.hide(set, x[0], x[1], x[2]); break;
    case 'setTurn': M.setTurn(set, x[0], x[1] == null ? null : [x[1], x[2]]); break;
    case 'addPoint': M.addPoint(set, x[0], x[1], x[2], x[3]); break;
    case 'ensurePoses': MP.ensure(set); break;
    case 'posMove': MP.move(set, x[0], x[1], x[2], x[3], x[4]); break;
    case 'swapSet': MP.swapSet(set, x[0], x[1], x[2], x[3]); break;
    case 'removePoint': M.removePoint(set, x[0]); break;
    case 'follow': M.follow(set, x[0], x[1]); break;
    case 'resetAngle': M.resetAngle(set, x[0]); break;
    case 'rename': M.rename(set, x[0], x[1]); break;
    case 'setHandle': M.setHandle(set, x[0], x[1]); break;
    case 'posCapture': MP.capture(set, x[0], x[1]); break;
    case 'posGuess': MP.guess(set, x[0], x[1]); break;
    case 'posClear': MP.clearAngle(set, x[0], x[1]); break;
    case 'posRename': MP.rename(set, x[0], x[1]); break;
    case 'posRemove': MP.remove(set, x[0]); break;
    default: throw new Error(op);
  }
  same(`step ${i + 1} ${op}`, dump.after[i], JSON.parse(JSON.stringify(set)));
});
if (fails) { console.log(`FAIL  phone and pilot disagree on ${fails} of ${compared} values`); process.exit(1); }
console.log(`PASS  the pilot makes the mask as the phone does (${compared} values over ${dump.steps.length} edits)`);
