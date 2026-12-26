// node --test portal/ui-test
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const P = require('../ui/pads.js');
const { Sender } = require('../ui/control.js');

function rig() {
  const got = [];
  const out = {
    key: (k, down) => got.push(k + (down ? '+' : '-')),
    scroll: (x, y) => got.push(`scroll ${x},${y}`), move: (x, y) => got.push(`move ${x},${y}`),
    button: (b, down) => got.push(b + (down ? '+' : '-'))
  };
  return { out, got };
}

test('a chord goes down in order and comes up backwards', () => {
  const r = rig();
  P.tap(r.out, P.find('Krita', 'redo'));
  assert.deepStrictEqual(r.got, ['ctrl+', 'shift+', 'z+', 'z-', 'shift-', 'ctrl-']);
});

test('a turning dial gives one key for each whole step, either way', () => {
  const r = rig(), spec = P.find('Krita', 'Size'), turn = P.steps(r.out, spec.per, spec.steps);
  turn(.03); turn(.02);
  assert.deepStrictEqual(r.got, ['rightbracket+', 'rightbracket-']);
  r.got.length = 0;
  turn(-.1);
  assert.deepStrictEqual(r.got, ['leftbracket+', 'leftbracket-', 'leftbracket+', 'leftbracket-']);
});

test('a stick holds the keys of its eight ways and lets them go', () => {
  const r = rig(), hold = P.holder(r.out), keys = P.find('Game', 'Move').keys;
  hold(P.stick(0, -1, keys));
  hold(P.stick(.7, -.7, keys));
  hold(P.stick(.9, 0, keys));
  hold(P.stick(0, 0, keys));
  assert.deepStrictEqual(r.got, ['w+', 'd+', 'w-', 'd-']);
});

test('the layout follows the program, and says nothing about one it does not know', () => {
  assert.strictEqual(P.layoutFor('krita.exe', 'x'), 'Krita');
  assert.strictEqual(P.layoutFor('ZBrush.exe', ''), 'orbit');
  assert.strictEqual(P.layoutFor('AfterFX.exe', ''), 'Video');
  assert.strictEqual(P.layoutFor('explorer.exe', 'Downloads'), null);
});

test('leaving a pad lets go of what it held on the computer', async () => {
  const sent = [];
  const s = Sender(ev => { sent.push(ev); return Promise.resolve(); }, f => f(), f => f(), () => {});
  const hold = P.holder({ key: s.key });
  hold(['w']);
  s.release();
  await new Promise(r => setImmediate(r));
  await new Promise(r => setImmediate(r));
  assert.deepStrictEqual(sent.map(e => e.k + e.down), ['wtrue', 'wfalse']);
});
