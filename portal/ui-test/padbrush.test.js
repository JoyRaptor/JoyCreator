// node --test portal/ui-test/padbrush.test.js
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const R = require('../ui/padbrush.js');
const B = require('../ui/padbook.js');

const all = ['Anchors', 'Clay', 'ClayBuildup', 'Dam_Standard', 'hPolish', 'Move', 'Standard', 'TrimDynamic'].map(name => ({ id: 'x\\' + name + '.ZBP', name }));
const id = n => 'x\\' + n + '.ZBP', names = L => L.map(b => b.name);
const ready = () => { const s = R.fresh(); R.listed(s, all); R.heard(s, id('Standard')); return s; };

test('the row begins with the brushes most sculptors begin with, and is never empty', () => {
  assert.deepStrictEqual(names(ready().rec), ['Standard', 'ClayBuildup', 'Move', 'Dam_Standard', 'hPolish']);
  assert.deepStrictEqual(names(R.five([], all.slice(0, 2))), ['Anchors', 'Clay']);
  assert.deepStrictEqual(names(R.five([{ id: 'gone', name: 'Gone' }, all[7]], all)).slice(0, 2), ['TrimDynamic', 'Standard']);
  assert.deepStrictEqual(names(R.five([{ id: 'gone', name: 'Gone' }], [])), ['Gone'], 'before the list came the last known ones stay');
});

test('one from the row leaves the order alone; another comes first and the oldest leaves', () => {
  const s = ready();
  assert.strictEqual(R.pick(s, id('Move')), id('Move'));
  assert.deepStrictEqual(names(s.rec), ['Standard', 'ClayBuildup', 'Move', 'Dam_Standard', 'hPolish']);
  R.heard(s, id('Move'));
  R.pick(s, id('Clay'));
  assert.deepStrictEqual(names(s.rec), ['Clay', 'Standard', 'ClayBuildup', 'Move', 'Dam_Standard']);
});

test('the tapped one is shown at once, and of several quick taps only the last is sent after the first', () => {
  const s = ready();
  assert.strictEqual(R.pick(s, id('Move')), id('Move'));
  assert.strictEqual(R.shown(s), id('Move'));
  assert.strictEqual(R.pick(s, id('Clay')), null);
  assert.strictEqual(R.pick(s, id('Anchors')), null);
  assert.strictEqual(R.shown(s), id('Anchors'));
  assert.deepStrictEqual(R.heard(s, id('Move')), { send: id('Anchors') });
  assert.deepStrictEqual(R.heard(s, id('Anchors')), {});
  assert.deepStrictEqual([s.now, s.going, s.next], [id('Anchors'), null, null]);
});

test('tapping back to the one on its way sends nothing more', () => {
  const s = ready();
  R.pick(s, id('Move')); R.pick(s, id('Clay')); R.pick(s, id('Move'));
  assert.deepStrictEqual(R.heard(s, id('Move')), {});
  assert.strictEqual(R.shown(s), id('Move'));
});

test('an error puts the old brush and the old row back, and says why', () => {
  const s = ready(), was = names(s.rec);
  R.pick(s, id('Clay'));
  assert.deepStrictEqual(R.heard(s, null, 'ZBrush is busy. Look at its window.'), { error: 'ZBrush is busy. Look at its window.' });
  assert.deepStrictEqual([R.shown(s), names(s.rec)], [id('Standard'), was]);
  R.pick(s, id('Clay'));
  assert.ok(R.gaveUp(s).error);
  assert.strictEqual(R.shown(s), id('Standard'));
});

test('an answer from before the tap does not take the tapped one away', () => {
  const s = ready();
  s.owed = true;          // it was asked which one is there just before
  R.pick(s, id('Clay'));
  assert.deepStrictEqual(R.heard(s, id('hPolish')), {});
  assert.strictEqual(R.shown(s), id('Clay'));
  R.heard(s, null, 'no');
  assert.strictEqual(R.shown(s), id('hPolish'), 'what ZBrush said last is what is put back');
});

test('a brush ZBrush took under another id, or cannot name, is taken all the same', () => {
  const s = ready();
  R.pick(s, id('Clay'));
  assert.deepStrictEqual(R.heard(s, 'other\\Clay.ZBP'), {});
  assert.deepStrictEqual([s.now, s.going], ['other\\Clay.ZBP', null]);
  R.pick(s, id('Move'));
  assert.deepStrictEqual(R.heard(s, null), {});
  assert.strictEqual(R.shown(s), id('Move'));
});

test('his own five stay as they are until he puts another in one place', () => {
  const s = ready(), five = names(R.pinned(s));
  R.pick(s, id('Clay')); R.heard(s, id('Clay'));
  assert.deepStrictEqual(names(R.pinned(s)), five);
  assert.deepStrictEqual(names(R.pinned(s, 1, all[0])), ['Standard', 'Anchors', 'Move', 'Dam_Standard', 'hPolish']);
  assert.deepStrictEqual(names(R.pinned(s, 0, all[5])), ['Move', 'Anchors', 'Standard', 'Dam_Standard', 'hPolish'], 'one that is there changes places');
  assert.strictEqual(R.pinned(R.fresh()).length, 0);
});

test('a brush he took in ZBrush itself comes into the row', () => {
  const s = ready();
  R.heard(s, id('TrimDynamic'));
  assert.deepStrictEqual([s.now, s.rec[0].name], [id('TrimDynamic'), 'TrimDynamic']);
});

test('pictures: at most 40 at once, none twice; names are found however they are written', () => {
  const ids = Array.from({ length: 95 }, (_, i) => 'b' + i), L = R.due(new Map([['b0', 'x'], ['b1', null]]), ids.concat(ids));
  assert.deepStrictEqual(L.map(l => l.length), [40, 40, 13]);
  assert.deepStrictEqual(names(R.find(all, 'dam st')), ['Dam_Standard']);
  assert.strictEqual(R.find(all, '').length, all.length);
  assert.strictEqual(R.cut('ClayBuildup'), 'Clay\u200bBuildup');
});

test('the ready pad has both: the row for a computer that tells its brushes, the old keys for one that does not', () => {
  const on = k => B.ready('zbrush').parts.filter(p => p.tab === 0 && p.only !== 'wide' && p.brush === k), box = p => [p.x, p.y, p.x + p.w, p.y + p.h];
  assert.deepStrictEqual(on('old').map(p => p.s[0]), ['q', 'w', 'e', 'r', 'b', 'x', 'l']);
  assert.deepStrictEqual(on('new').map(p => p.s[0]), ['w', 'e', 'r', 'x', 'l', 'q']);
  for (const k of ['old', 'new']) on(k).forEach((a, i, L) => { const [x, y, u, v] = box(a); assert.ok(x >= -.001 && u <= 1.001); L.slice(i + 1).forEach(b => { const [p, q, r, s] = box(b); assert.ok(u <= p + .001 || r <= x + .001 || v <= q + .001 || s <= y + .001, `${k} ${a.s} ${b.s}`); }); });
  assert.strictEqual(B.ready('zbrush').parts.filter(p => p.brush === 'key' && p.only === 'wide').length, 1);
  const back = B.fromPad(JSON.parse(JSON.stringify(B.toPad(B.ready('zbrush')))));
  assert.deepStrictEqual(back.parts.map(p => [p.t, p.brush]), B.ready('zbrush').parts.map(p => [p.t, p.brush]));
});

test('a brush ZBrush asks about first is not taken: he hears it, and it shows when ZBrush has it after all', () => {
  const s = ready();
  R.pick(s, id('Clay'));
  assert.match(R.heard(s, id('Standard')).error, /has not taken Clay.*on the computer/);
  assert.strictEqual(R.shown(s), id('Standard'));
  assert.ok(s.stuck > 0);
  assert.deepStrictEqual(R.heard(s, null, 'ZBrush is busy. Look at its window.'), {}, 'asking again is silent');
  assert.deepStrictEqual(R.heard(s, id('Standard')), {}); assert.ok(s.stuck > 0);
  assert.deepStrictEqual(R.heard(s, id('Clay')), {});
  assert.deepStrictEqual([R.shown(s), s.stuck], [id('Clay'), 0]);
  R.pick(s, id('Move')); assert.match(R.gaveUp(s).error, /has not taken Move/); assert.ok(s.stuck > 0);
  R.pick(s, id('Move')); R.heard(s, id('Move')); assert.deepStrictEqual([R.shown(s), s.stuck], [id('Move'), 0]);
  R.pick(s, id('Move')); assert.deepStrictEqual(R.heard(s, id('Move')), {}, 'the one he has already is simply there');
});
