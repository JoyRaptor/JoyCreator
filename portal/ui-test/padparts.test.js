// node --test portal/ui-test
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const B = require('../ui/padbook.js');
const P = require('../ui/padparts.js');

const clean = o => JSON.parse(JSON.stringify(o)), saved = d => B.fromPad(clean(B.toPad(d)));
const BOX = { tall: [387, 590], wide: [387, 186] };
const shown = (d, tab, way) => d.parts.map((o, i) => ({ o: { ...o, look: o.look || {} }, i, q: way === 'wide' ? o.wide && { ...o.wide, fit: o.fitw } : { ...o } })).filter(({ o, q }) => q && o.only !== (way === 'wide' ? 'tall' : 'wide') && (tab == null || o.tab == null || o.tab === tab));
const lay = (f, d, tab, way, [w, h] = BOX[way]) => f(shown(d, tab, way), 0, 0, w, h);

test('the first change writes every place down and nothing jumps, in both layouts and after saving', () => {
  for (const key of Object.keys(B.READY)) {
    const d = B.ready(key), n = saved({ ...P.bake(d, BOX), id: '1' });
    assert.strictEqual(n.parts.length, d.parts.length);
    for (const way of ['tall', 'wide']) {
      const a = lay(P.nest, d, d.tabs ? 0 : null, way), b = lay(P.stand, n, d.tabs ? 0 : null, way);
      a.forEach((z, k) => {
        z.at.forEach((v, j) => assert.ok(Math.abs(v - b[k].at[j]) < 1, `${key} ${way} ${z.o.t} ${z.o.l || ''}: ${z.at.map(Math.round)} became ${b[k].at.map(Math.round)}`));
        assert.strictEqual(!!z.short, !!b[k].short);
        assert.strictEqual(!!z.corner, !!b[k].corner, `${key} ${way} corner`);
        if (z.corner) { assert.strictEqual(z.corner.q, b[k].corner.q); assert.ok(Math.abs(b[k].corner.k - 1) < .03, `${key} ${way} the size of a corner: ${b[k].corner.k}`); }
      });
    }
  }
});

test('once written down, one piece moves alone and no size of the pad groups anything again', () => {
  const d = P.bake(B.ready('zbrush'), BOX), at = (d, box) => lay(P.stand, d, 0, 'tall', box);
  for (const box of [BOX.tall, [780, 300], [300, 500]]) {
    const was = at(d, box), i = was.findIndex(z => z.o.t === 'ball'), m = clean(d);
    m.parts[was[i].i].x += .2; m.parts[was[i].i].y += .05;
    at(m, box).forEach((z, k) => { if (k === i) assert.ok(Math.abs(z.at[0] - was[k].at[0] - .2 * box[0]) < .1); else assert.deepStrictEqual(z.at, was[k].at); });
    for (const z of was) if (!P.HOL.test(z.o.t)) assert.ok(Math.abs(z.cx - (z.o.x + z.o.w / 2) * box[0]) < .1 && Math.abs(z.cy - (z.o.y + z.o.h / 2) * box[1]) < .1, z.o.t);
  }
});

test('a pad he had before keeps each part in its own box', () => {
  const old = { name: 'x', id: '1', parts: [{ t: 'ball', x: .1, y: .1, w: .6, h: .5, s: [] }, { t: 'btn', x: .1, y: .1, w: .15, h: .15, s: ['f'], look: { shape: 'corner' } }, { t: 'dial', x: .12, y: .1, w: .6, h: .5, s: [] }] };
  const Z = lay(P.stand, old, null, 'tall', [400, 600]);
  assert.deepStrictEqual([Z[0], Z[2]].map(z => z.at.map(Math.round)), [[40, 60, 240, 300], [48, 60, 240, 300]]);
  assert.deepStrictEqual(Z[1].at.slice(0, 2).map(Math.round), [40, 60]);
  assert.strictEqual(Z[1].corner.q, 0);
  assert.deepStrictEqual([Z[1].corner.X, Z[1].corner.Y], [40, 60]);
});

test('a hollow part is touched on its band only, and a corner key only where it is drawn', () => {
  const L = lay(P.nest, B.ready('zbrush'), 0, 'tall');
  for (const z of L.filter(z => P.HOL.test(z.o.t))) { const [r, w] = P.bandOf(z); assert.ok(r - w / 2 > z.at[2] / 4, 'the middle is free'); }
  for (const z of L.filter(z => z.corner)) for (const [x, y] of P.edgeOf(z).slice(1)) assert.ok(Math.hypot(x + z.at[0] - z.corner.O.x, y + z.at[1] - z.corner.O.y) > z.corner.O.R - 1);
});

test('the old handle becomes pieces: nothing is lost, every place in the list stays, and the old pad is not touched', () => {
  const d = { id: '7', version: 2, name: 'x', programs: ['blender'], parts: [{ t: 'btn', x: 0, y: 0, w: .2, h: .1, s: ['a'] }, { t: 'giz', x: .1, y: .2, w: .8, h: .5, s: [], look: { color: 'ocean' } }, { t: 'btn', x: 0, y: .8, w: .2, h: .1, s: ['b'] }] }, was = clean(d), n = P.apart(d, true);
  assert.deepStrictEqual(clean(d), was);
  assert.deepStrictEqual([n.id, n.version, n.stale], ['7', 2, 1]);
  assert.deepStrictEqual(n.parts.slice(0, 3).map(p => [p.t, p.s]), was.parts.map(p => [p.t, p.s]));
  assert.deepStrictEqual(n.parts.slice(3).map(p => p.does || p.plug), ['v', 'snap', 'axes']);
  assert.strictEqual(P.apart(n, true), null);
  assert.strictEqual(P.apart(saved(n), true), null);
  assert.deepStrictEqual(clean(B.toPad(saved(n))), clean(B.toPad(n)));
});

test('each scrub key keeps a job of its own, and one Portal does not know asks for the keys', () => {
  const [a, b] = [1, 2].map(() => ({ t: 'scr', s: ['r'], l: 'Rotate', job: 'Turn view', button: 'right' }));
  assert.ok(P.setJob(a, 'zbrush', 'Size'));
  assert.deepStrictEqual([a.job, a.button, a.up.length, a.down.length, b.job, b.button], ['Size', undefined, 1, 1, 'Turn view', 'right']);
  assert.strictEqual(P.setJob(a, 'nothing known', 'Turn model'), false);
  assert.strictEqual(P.SCRUBS.length, 8);
  const turn = B.ready('zbrush').parts.filter(p => p.t === 'scr' && p.l === 'Rotate');
  assert.ok(turn.length && turn.every(p => p.job === 'Turn view'));
});

test('how a part is made is kept through load, save, copy, sharing and the first change, also what this version cannot draw', () => {
  const made = { n: 12, tk: 1.5, tp: -.4, len: 2.2, turn: .5, sn: 15, kind: 'gyro' }, d = B.ready('zbrush'), i = d.parts.findIndex(p => p.t === 'half');
  Object.assign(d.parts[i], made);
  const sent = clean(B.toPad(d));
  assert.strictEqual(sent.format, 3);
  sent.parts[i].own.later = 'x';                         // a field nobody knows yet
  const n = saved(P.bake(clean(B.fromPad(sent)), BOX)), own = B.toPad(n).parts[i].own;
  for (const k in made) { assert.strictEqual(n.parts[i][k], made[k]); assert.strictEqual(own[k], made[k]); }
  assert.strictEqual(own.later, 'x');
  assert.ok(Object.keys(own).length <= 20);
  assert.ok(n.parts[i].wide);
});

test('a half circle takes a length and a turn; nonsense there looks as today', () => {
  const o = { t: 'half', side: 'l' }, at = o => P.bandOf({ o, at: [0, 0, 200, 200] });
  assert.ok(Math.abs(at({ ...o, len: 1 })[3] - at({ ...o, len: 1 })[2] - 1.28) < .001);
  assert.ok(Math.abs(at({ ...o, turn: .5 })[2] - at(o)[2] - .5) < .001);
  assert.deepStrictEqual(at({ ...o, len: 'long', turn: 'x', kind: 7, n: 'many' }), at(o));
});

test('a part he adds gets a free place in the wide layout too', () => {
  const d = B.ready('vlc'), p = { t: 'btn', x: .4, y: .4, w: .3, h: .1, s: [] };
  d.parts.push(p);
  const r = P.room(d, p);
  assert.ok(r.x >= 0 && r.x + r.w <= 1 && r.y >= 0 && r.y + r.h <= 1);
});

// ---------- what the design review found
const again = d => B.fromPad(JSON.parse(JSON.stringify(B.toPad(d))));
test('a ready pad saved with other corner shapes and no places written down is still laid out as the ready one', () => {
  const d = B.ready('zbrush');
  d.parts.forEach(p => { if (p.look && p.look.shape === 'corner') p.look = { ...p.look, corner: 'wedge' }; });
  const saved = again(d);
  assert.ok(B.unlaid(saved, 'zbrush'));
  // Once his places are written down it stands as he left it.
  const baked = again(P.bake(saved, { tall: [387, 590], wide: [387, 186] }));
  assert.ok(!B.unlaid(baked, 'zbrush'));
  // One of the older ones, before there were two layouts, is left alone.
  assert.ok(!B.unlaid({ ...saved, parts: saved.parts.map(({ wide, only, ...p }) => p) }, 'zbrush'));
});
test('laid out, the ball is smaller than the ring and the ring smaller than the arcs, and a finger counts inside the ball only', () => {
  const L = B.ready('zbrush').parts.filter(p => p.tab === 0 && p.only !== 'wide').map((o, i) => ({ o, q: o, i })), Z = P.nest(L, 0, 0, 387, 590), of = t => Z.find(z => z.o.t === t), R = z => z.at[2] / 2;
  assert.ok(R(of('ball')) < P.loopG(R(of('loop')), of('loop').o).r1 && R(of('loop')) < R(of('half')));
  const b = P.bandOf(of('ball')), l = P.bandOf(of('loop'));
  assert.ok(Math.abs(b[0] + b[1] / 2 - R(of('ball'))) < .01);
  assert.ok(b[0] + b[1] / 2 <= l[0] - l[1] / 2 + .01);
  // Alone, with its name under it: the circle that is drawn, not its box.
  const [m, w] = P.bandOf({ at: [0, 0, 200, 220], o: { t: 'ball' }, nest: 0 });
  assert.ok(Math.abs(m + w / 2 - 94.08) < .01);
});
test('a time is shown only when the window in front carries the title that is heard', () => {
  const d = B.ready('vlc'), front = { app: 'vlc', title: 'A song of rain - VLC media player' }, heard = { title: 'A song of rain', length: 1000, position: 1 };
  assert.ok(B.playsHere(d, front, heard));
  assert.ok(!B.playsHere(d, front, { ...heard, title: 'Another' }));
  assert.ok(!B.playsHere(d, front, { ...heard, length: 0 }) && !B.playsHere(d, front, null) && !B.playsHere(d, undefined, heard));
  assert.ok(!B.playsHere(d, { app: 'chrome', title: front.title }, heard));
});
test('the shapes a finger finds on a pad never hide those of the 3D handle, and its first question says for which pad', () => {
  const read = f => require('node:fs').readFileSync(require('node:path').join(__dirname, '..', 'ui', f), 'utf8');
  assert.ok(!/[},\n]\.hit\b/.test(read('padroom.css')));
  for (const [q] of read('padroom.js').matchAll(/S\.ask = \{ l: '3D handle'[^\n]*/g)) assert.match(q, /S\.askOf = /);
});
