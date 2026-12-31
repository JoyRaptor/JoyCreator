'use strict';
const test = require('node:test'), assert = require('node:assert');
const K = require('../ui/know.js');
const col = { name: 'x', stops: ['#ff4f86', '#ffb38a'] }, me = { kind: 'phone', color: col };

test('all of them: a line between any two; bridges: some see some but not others', () => {
  assert.equal(K.pairs(6, true).length, 15);
  assert.deepEqual(K.pairs(4, false), [[0, 1], [0, 3], [1, 2]]);
  assert.deepEqual(K.pairs(6, false), [[0, 1], [0, 5], [1, 2], [3, 4]]);
});
test('with few devices dotted ones make up the picture, so that the two never look alike', () => {
  const D = K.round([{ id: 'a', kind: 'computer', color: col }], me);
  assert.deepEqual(D.map(d => !!d.ghost), [false, false, true, true]);
  assert.notEqual(K.picture([], me, true).split('<path').length, K.picture([], me, false).split('<path').length);
});
test('a friend\u2019s device is not in the pictures of his own', () => {
  const h = K.html({ on: true, me, devices: [{ id: 'f', mine: false, kind: 'computer', color: { name: 'y', stops: ['#123456'] } }] }, k => `data-act="know:${k}"`);
  assert.ok(!h.includes('#123456'));
  assert.match(h, /aria-checked="true" data-act="know:on"/);
  assert.match(h, /aria-checked="false" data-act="know:off"/);
});
test('the notes say what happened and ask nothing', () => {
  assert.equal(K.words('added', [{ name: 'Fold', by: 'Gun Samsung' }]), 'Fold was added by Gun Samsung');
  assert.equal(K.words('added', [{ name: 'Fold', by: 'P' }, { name: 'Tablet' }, { name: 'Laptop' }]), 'Fold, Tablet and Laptop were added by P');
  assert.equal(K.words('again', [{ name: 'Fold' }]), 'Fold was set up again. The old one is gone');
  assert.equal(K.words('friend', [{ name: 'Fold', by: 'Desk' }]), 'Fold is a friend\u2019s device now. Desk said so');
  assert.equal(K.words('mine', [{ name: 'Laptop', by: 'Desk' }]), 'Laptop is yours again');
  assert.equal(K.words('mine', [{ name: 'Laptop' }, { name: 'Tablet' }]), 'Laptop and Tablet are yours again');
});
test('a friend\u2019s device is offered only where the answer of introduce says so', () => {
  assert.deepEqual(K.heard({ on: true, demote: true }), { on: true, demote: true });
  assert.deepEqual(K.heard({ on: false }), { on: false, demote: false });     // every engine since 1.16: the pictures, but not the row
  assert.deepEqual(K.heard(undefined), { on: null, demote: false });
});
test('those that came with a removed device are all ticked, and only what stays ticked is kept', () => {
  const L = K.brought({ devices: [{ id: 'a', name: 'Tablet' }, { id: 'b', name: 'Who <is> this' }, { id: 'c' }] });
  assert.deepEqual(L.map(d => d.id), ['a', 'b']);
  const h = K.came(L, new Set(['b']), id => `data-act="keeps:${id}"`, () => col);
  assert.match(h, /These came with it\. Keep them\?/);
  assert.match(h, /aria-checked="true"[^>]*data-act="keeps:a"/);
  assert.match(h, /aria-checked="false"[^>]*data-act="keeps:b"/);
  assert.ok(!h.includes('<is>'));
  assert.deepEqual(K.kept(L, new Set(['b'])), { keep: ['a'] });
  assert.deepEqual(K.kept(L, new Set(['a', 'b'])), { keep: [] });            // none of them: said, not left out
  // Nobody came, or an engine that does not know the question: no list, and the command goes as it always did.
  for (const none of [undefined, null, {}, { devices: [] }]) { assert.equal(K.came(K.brought(none), new Set(), () => '', () => col), ''); assert.deepEqual(K.kept(K.brought(none)), {}); }
});
