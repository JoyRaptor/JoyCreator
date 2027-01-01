// The sums of the editor that changes a pad where it stands (padbuild.js).
const test = require('node:test'), assert = require('node:assert/strict');
const PP = require('../ui/padparts.js'), E = require('../ui/padbuild.js'), B = require('../ui/padbook.js');
const W = 380, H = 620, near = (a, b, m) => assert.ok(Math.abs(a - b) < 1e-6, `${m || ''} ${a} is not ${b}`);
const lay = parts => PP.stand(parts.map((o, i) => ({ o, q: o, i })), 0, 0, W, H);
const sq = (t, cx, cy, r, more) => ({ t, x: (cx - r) / W, y: (cy - r) / H, w: 2 * r / W, h: 2 * r / H, s: [], ...more });

test('a part stays inside the pad; of a half circle only what one sees has to', () => {
  const q = { x: -.2, y: .95, w: .3, h: .1 };
  E.keepIn({ t: 'btn' }, q);
  near(q.x, 0); near(q.y, .9);
  const half = sq('half', 0, 300, 120, { side: 'r' }), v = E.keepIn(half, { ...half });
  assert.ok(v.x < -.2, 'its empty side may lie outside');
  const s = E.seen(half, v.x, v.y, v.w, v.h);
  assert.ok(s[0] >= -1e-9 && s[0] + s[2] <= 1 + 1e-9);
});
test('a group is moved as one and stops as one at the edge', () => {
  const G = [[{ t: 'btn' }, { x: .1, y: .1, w: .2, h: .1 }], [{ t: 'btn' }, { x: .5, y: .1, w: .2, h: .1 }]], g = E.group(G, 0, 0, .6, 0, 1);
  near(g.L[1][1].x, .8); near(g.L[0][1].x, .4);
});
test('a group is scaled about its middle, never larger than the pad', () => {
  const G = [[{ t: 'loop' }, { x: .25, y: .25, w: .5, h: .5 }], [{ t: 'ball' }, { x: .4, y: .4, w: .2, h: .2 }]], g = E.group(G, .5, .5, 0, 0, 9);
  near(g.k, 2); near(g.L[0][1].w, 1); near(g.L[1][1].x, .3); near(g.L[1][1].w, .4);
  near(E.group(G, .5, .5, 0, 0, .01).k, .35);
});
test('holding a ring takes what stands in it and around it, and nothing else', () => {
  const Z = lay([sq('loop', 190, 200, 100), sq('ball', 190, 200, 70), sq('half', 190, 200, 125, { side: 'l' }), { t: 'btn', x: .05, y: .8, w: .2, h: .1, s: [] }]);
  assert.deepEqual(E.around(Z, 0).sort(), [0, 1, 2]); assert.deepEqual(E.around(Z, 1).sort(), [0, 1, 2]);
  assert.deepEqual(E.around(Z, 3), [3]);
});
test('a finger means the small thing on top, a ring only on its band', () => {
  const Z = lay([sq('loop', 190, 200, 100), { t: 'btn', x: (190 - 30) / W, y: (200 - 20) / H, w: 60 / W, h: 40 / H, s: [] }]);
  assert.deepEqual(E.under(Z, 190, 200).map(z => z.i), [1]); assert.deepEqual(E.under(Z, 190 + 92, 200).map(z => z.i), [0]); assert.deepEqual(E.under(Z, 190, 255).map(z => z.i), []);
});
test('lines: a part that nearly lines up is taken there, and the line is told', () => {
  const Z = lay([{ t: 'btn', x: .1, y: .1, w: .2, h: .1, s: [] }, { t: 'btn', x: .5, y: .5, w: .2, h: .1, s: [] }]);
  const [x, y] = E.guide(Z, 1, { x: .1 + 4 / W, y: .6, w: .2, h: .1 }, false, W, H);
  near(x[0], -4); near(x[1], .2 * W, 'the middles count first'); assert.equal(y, null);
});
test('the magnet has three steps, and off it lets everything be', () => {
  assert.deepEqual(E.MAGS, [['Fine', 4, 5], ['Medium', 8, 15], ['Coarse', 16, 45]]);
  assert.equal(E.toStep(13, 8), 16); assert.equal(E.toStep(13.3, 0), 13.3);
});
test('a corner key is cut towards the round thing it stands at', () => {
  const Z = lay([sq('ball', 190, 200, 80), { t: 'btn', x: 0, y: 0, w: .1, h: .06, s: [], look: { shape: 'corner' } }]), at = (x, y) => ({ x: x / W, y: y / H, w: 40 / W, h: 40 / H });
  assert.equal(E.facing(Z, 1, at(80, 90), W, H)[1], '0'); assert.equal(E.facing(Z, 1, at(260, 90), W, H)[1], '1'); assert.equal(E.facing(Z, 1, at(80, 270), W, H)[1], '2');
  assert.equal(E.facing(Z, 1, at(260, 270), W, H, 'c0,50,51,40'), 'c3,50,51,40');
  assert.equal(E.facing(Z, 1, at(0, 560), W, H, 'c1,50,51,40'), 'c1,50,51,40', 'alone it keeps its cut');
});
test('numbers: notches, thickness, taper, length, turn and clicks, each only where it means something', () => {
  const names = (o, k) => E.tunes(o, k, 200, 200, 15).map(t => t[0]);
  assert.deepEqual(names({ t: 'hbar' }, 'ticks'), ['Notches', 'Thick', 'Taper']); assert.deepEqual(names({ t: 'half', side: 'l' }, 'dots'), ['Notches', 'Thick', 'Taper', 'Length', 'Turn']);
  assert.deepEqual(names({ t: 'loop' }, 'ticks'), ['Notches', 'Thick', 'Clicks']); assert.deepEqual(names({ t: 'ball', kind: 'dots' }), []); assert.deepEqual(names({ t: 'btn' }, 'flat'), []); assert.deepEqual(names({ t: 'brushes' }), []);
  const o = { t: 'bar' }, set = (k, n, v) => E.tunes(o, k, 40, 200, 15).find(t => t[0] === n)[3](v);
  set('ticks', 'Notches', 500); assert.equal(o.n, 100); set('glow', 'Notches', 1); assert.equal(o.n, 0); set('glow', 'Thick', 9); assert.equal(o.tk, 3); set('glow', 'Taper', -.52); assert.equal(o.tp, -.5);
  const h = { t: 'half', side: 'l' };
  E.tunes(h, 'glow', 200, 200, 15).find(t => t[0] === 'Turn')[3](50); near(h.turn, 45 * Math.PI / 180);
});
test('a new part finds room, or is told that there is none', () => {
  assert.deepEqual(E.free([{ x: 0, y: 0, w: .5, h: 1 }], .4, .2), { x: .5, y: 0, w: .4, h: .2 }); assert.equal(E.free([{ x: 0, y: 0, w: 1, h: 1 }], .4, .2), null);
});
test('everything in the drawer is a part the engine knows, and comes back as it was', () => {
  for (const [t, , w, h] of E.LIB) if (t !== 'tab') {
    const p = B.toPad({ name: 'A', programs: ['a'], sites: [], title: [], tabs: null, look: {}, parts: [{ t, x: 0, y: 0, w, h, s: [], n: 12, tk: 1.5 }] });
    assert.equal(B.fromPad(p).parts[0].t, t); assert.equal(B.fromPad(p).parts[0].n, 12);
  }
});
test('the jobs of a button are the keys its program knows, each once, with a picture', () => {
  for (const b of ['krita', 'photoshop', 'zbrush', '']) { const L = B.jobsOf(b); assert.ok(L.length >= 6, b); assert.equal(new Set(L.map(j => j[0])).size, L.length); assert.ok(L.every(j => j[1] && j[2])); }
});
test('the frame goes round what is drawn: a dial with its name is less than its place', () => {
  const near_ = (a, b) => a.forEach((v, i) => near(v, b[i]));
  near_(E.drawn({ t: 'mod' }, [10, 20, 100, 80]), [10, 20, 100, 80]);
  near_(E.drawn({ t: 'dial' }, [0, 0, 100, 200], 1), [0, 40, 100, 124]);
  near_(E.drawn({ t: 'dial' }, [0, 0, 200, 100], 0), [50, 0, 100, 100]);
  near_(E.drawn({ t: 'ball' }, [0, 0, 200, 100], 0), [50, 0, 100, 100]);
  for (const t of ['dial', 'stick', 'cross', 'ring', 'ball']) for (const at of [[0, 0, 90, 200], [0, 0, 200, 110], [5, 5, 120, 120]]) for (const named of [0, 1]) { const d = E.drawn({ t }, at, named); assert.ok(d[0] >= at[0] - .01 && d[1] >= at[1] - .01 && d[0] + d[2] <= at[0] + at[2] + .01 && d[1] + d[3] <= at[1] + at[3] + 4.01, t + at + named + ' ' + d); }
});
test('the magnet lines up with what is drawn, not with the empty place round it', () => {
  const Z = lay([{ t: 'dial', x: 0, y: 0, w: 200 / W, h: 100 / H, s: [] }, { t: 'btn', x: .5, y: .5, w: 60 / W, h: 40 / H, s: [] }]);
  const [x] = E.guide(Z, 1, { x: 153 / W, y: .6, w: 60 / W, h: 40 / H }, false, W, H);
  near(x[0], -3); near(x[1], 150);
});
test('clicks say in words what they do', () => {
  const o = { t: 'dial' }, c = () => E.tunes(o, 'outline', 100, 100, 15).find(t => t[0] === 'Clicks');
  assert.equal(c()[1], 'Turns freely'); c()[3](4); assert.equal(c()[1], 'Every 15\u00b0'); c()[3](0); assert.equal(c()[1], 'Turns freely');
});
