// node --test portal/ui-test
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const { kinds, look_inside } = require('../ui/kinds.json');
const { kindOf, KINDS } = require('../ui/colour.js');

// The table that the engine and the pages share.
test('every ending belongs to one kind only, and is written plainly', () => {
  const seen = new Map();
  for (const k of kinds) for (const e of k.ends) {
    assert.match(e, /^[a-z0-9]+(\.[a-z0-9]+)?$/);
    assert.ok(!seen.has(e), `${e}: ${seen.get(e)} and ${k.kind}`);
    seen.set(e, k.kind);
  }
  assert.strictEqual(new Set(kinds.map(k => k.kind)).size, kinds.length);
  for (const e of Object.keys(look_inside)) assert.ok(seen.has(e), e);
  for (const k of ['folder', 'several', 'other']) assert.deepStrictEqual(kinds.find(q => q.kind === k).ends, []);
});

test('the pages know every kind and every ending of the table, and draw each', () => {
  for (const k of kinds) {
    assert.ok(KINDS.includes(k.kind), k.kind);
    for (const e of k.ends) assert.strictEqual(kindOf('a.' + e), k.kind, e);
  }
  assert.deepStrictEqual([...KINDS].sort(), kinds.map(k => k.kind).sort());
});

test('an ending of two parts goes before its last part', () => {
  for (const [name, kind] of [['Hop.sprite.json', 'sprites'], ['Hop.SPRITE.PNG', 'sprites'], ['plan.excalidraw.md', 'board'], ['a.b.json', 'code'], ['notes.v2.md', 'text'], ['sprite.json', 'code'], ['x.torrent', 'torrent'], ['.torrent', 'torrent'], ['a.', 'other']]) assert.strictEqual(kindOf(name), kind, name);
});
