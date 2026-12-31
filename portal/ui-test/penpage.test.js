'use strict';
const test = require('node:test'), assert = require('node:assert');
const P = require('../ui/penpage.js');
const pen = (x, seen) => ({ id: 'a', name: 'sec_e-pen', side: 'right', second: 'middle', third: 'none', fourth: 'none', tip: 'draw', eraser: 'erase', swap: false, invert: [], seen: { eraser: false, buttons: ['side'], ...seen }, ...x });

test('only what the pen was seen to have is on the page', () => {
  assert.deepStrictEqual(P.parts(pen({})), ['side', 'tip']);
  assert.deepStrictEqual(P.parts(pen({}, { eraser: true, buttons: ['side', 'second'] })), ['eraser', 'second', 'side', 'tip']);
  assert.match(P.html({ pens: [pen({}, { buttons: [] })] }), /press its button/);
  assert.doesNotMatch(P.html({ pens: [pen({})] }), /data-id="eraser"/);
});
test('what each part does, in words', () => {
  assert.strictEqual(P.does(pen({}), 'side'), 'Right click');
  assert.strictEqual(P.does(pen({ side: 'keys:ctrl+z' }), 'side'), 'Undo');
  assert.strictEqual(P.does(pen({ side: 'keys:ctrl+shift+f5' }), 'side'), 'Ctrl + Shift + F5');
  assert.strictEqual(P.does(pen({ swap: true }), 'tip'), 'Right click');
  assert.strictEqual(P.does(pen({ swap: true }), 'side'), 'Left click');
});
test('one choice is always the one that holds, and swapping is a choice of the tip', () => {
  for (const [p, k] of [[pen({}), 'side'], [pen({ side: 'keys:alt+x' }), 'side'], [pen({}), 'tip'], [pen({ swap: true }), 'tip'], [pen({}, { eraser: true }), 'eraser']]) assert.strictEqual(P.choices(p, k).filter(c => c[2]).length, 1);
  assert.deepStrictEqual(P.choices(pen({}), 'tip').pop()[0], { tip: 'draw', swap: true });
  assert.strictEqual(P.choices(pen({}, { buttons: [] }), 'tip').length, 2);
  assert.strictEqual(P.choices(pen({ swap: true }), 'side')[0][0].swap, false);
});
test('names and keys', () => {
  assert.strictEqual(P.named('sec_e-pen'), 'S Pen');
  assert.strictEqual(P.named('goodix_ts:pen'), 'Pen');
  assert.strictEqual(P.named('Wacom One'), 'Wacom One');
  assert.strictEqual(P.own(['shift', 'ctrl'], ' Z '), 'ctrl+shift+z');
  assert.strictEqual(P.own([], ''), '');
  assert.doesNotMatch(P.html({ pens: [pen({ name: '<b>x' }), pen({ id: 'b' })] }), /<b>x/);
});
