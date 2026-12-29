// node --test portal/ui-test
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const { kinds, look_inside } = require('../ui/kinds.json');
const { kindOf } = require('../ui/colour.js');

// The table that the engine and the pages share. The pages still draw the kinds they had before; this one is ahead of them.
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

test('no ending the pages know today is missing from the table', () => {
  const all = new Set(kinds.flatMap(k => k.ends)), src = require('node:fs').readFileSync(require.resolve('../ui/colour.js'), 'utf8');
  const ends = src.slice(src.indexOf('const ENDS'), src.indexOf('const kinds = new')).match(/'[^']+'/g).flatMap(s => s.slice(1, -1).split(' '));
  assert.ok(ends.length > 150);
  for (const e of ends) { assert.ok(all.has(e), e); assert.notStrictEqual(kindOf('a.' + e), 'other'); }
});
