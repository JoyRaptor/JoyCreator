// node --test portal/ui-test
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const { PLUGS, NAMES, axes, told, carry, blank, guess } = require('../ui/padplugs.js');

// A Blender that only knows its own typing: what is on its line, and what became of it.
function blender() {
  const waits = [], keys = [];
  let line = null, done = null;
  const out = {
    many(events) { events.forEach(e => { if (e.t === 'iflost') out.armed = e.on; else if (e.down) out.key(e.k); }); return { then: f => { f(); } }; },
    key(k) {
      keys.push(k);
      if (/^[gsr]$/.test(k) && !line) { line = { deed: k, axis: '', text: '', neg: false }; return; }
      if (!line) { done = 'stray ' + k; return; }
      if (/^[xyz]$/.test(k)) line.axis = k;
      else if (k === 'backspace') line.text = line.text.slice(0, -1);
      else if (k === 'minus') line.neg = !line.neg;
      else if (k === 'enter' || k === 'escape') { done = k === 'enter' ? `${line.deed}${line.axis} ${line.neg ? '-' : ''}${line.text}` : 'as it was'; line = null; }
      else line.text += k === 'period' ? '.' : k;
    }
  };
  return { armed: () => out.armed, out, later: f => waits.push(f), tick: () => waits.splice(0).forEach(f => f()), keys, done: () => done, now: () => line && (line.neg ? '-' : '') + line.text };
}
const says = (hear, handle, axis) => (phase, by) => hear({ handle, axis, by, phase });

test('scale along Y: the amount is typed as it changes and kept', () => {
  const b = blender(), s = says(carry(PLUGS.blender, b.out, b.later), 'scale', 'y');
  s('start', 1); assert.strictEqual(b.armed(), true); s('go', 1.1); assert.strictEqual(b.now(), '1.1');
  s('go', 1.2); s('go', 1.25); assert.strictEqual(b.now(), '1.1');       // paced: the newest waits
  b.tick(); assert.strictEqual(b.now(), '1.25');
  b.tick(); s('go', 1.3); s('keep', 1.31);
  assert.strictEqual(b.done(), 'sy 1.31');
  assert.strictEqual(b.armed(), false);
});

test('the sign turns over without typing it all again', () => {
  const b = blender(), s = says(carry(PLUGS.blender, b.out, b.later), 'move', 'z');
  s('start', 0); s('go', .5); b.tick(); s('go', -.5);
  assert.strictEqual(b.now(), '-0.5');
  assert.strictEqual(b.keys.filter(k => k === 'backspace').length, 0);
  s('keep', -.5);
  assert.strictEqual(b.done(), 'gz -0.5');
});

test('given up, or touched without a change: as it was, and nothing comes after', () => {
  for (const end of [['undo', 2], ['keep', 0]]) {
    const b = blender(), s = says(carry(PLUGS.blender, b.out, b.later), 'move', 'x');
    s('start', 0); s('go', end[1]); s('go', end[1] / 2); s(...end); b.tick();
    assert.strictEqual(b.done(), 'as it was');
  }
});

test('turning about the screen has no axis key', () => {
  const b = blender(), s = says(carry(PLUGS.blender, b.out, b.later), 'turn', 'view');
  s('start', 0); s('go', 30); s('keep', 30);
  assert.strictEqual(b.done(), 'r -30');
});

test('the handle is told only which way is up and which parts there are', () => {
  assert.deepStrictEqual(told(PLUGS.blender), { axes: axes(PLUGS.blender), move: 'xyz', scale: 'xyz', turn: 'xyzv' });
  assert.deepStrictEqual(told({ up: 'y', scale: { y: {} } }), { axes: axes({ up: 'y' }), move: '', scale: 'y', turn: '' });
});

test('a taught program: the other directions are guessed, never written over, and only taught parts are shown', () => {
  const g = blank('maya');
  g.move.x = { start: ['g', 'x'] }; g.move.z = { start: ['f5'] };
  guess(g, 'move', 'x');
  assert.deepStrictEqual([g.move.y.start, g.move.z.start], [['g', 'y'], ['f5']]);
  g.scale.x = { start: [] };
  assert.deepStrictEqual(told(g), { axes: axes({ up: 'y' }), move: 'xyz', scale: '', turn: '' });
  g.turn.x = { start: ['ctrl+x'] }; guess(g, 'turn', 'x');
  assert.deepStrictEqual(g.turn.y.start, ['ctrl+y']);
});

test('with the mouse: the whole way adds up, a click keeps it, Escape gives it up', () => {
  const sent = [], waits = [], out = { many(ev) { sent.push(...ev); return { then: f => f() }; } };
  const g = { ...blank('x'), way: 'pointer', keep: ['click'], move: { x: { start: ['w'], per: 10, flip: true } } }, s = says(carry(g, out, f => waits.push(f)), 'move', 'x');
  const tick = () => waits.splice(0).forEach(f => f()), way = () => sent.filter(e => e.t === 'move').reduce((n, e) => n + e.dx, 0);
  s('start', 0); s('go', .33); tick(); s('go', .77); tick(); s('go', 1.26); tick();
  assert.strictEqual(way(), -13);
  s('keep', 1.26);
  assert.strictEqual(way(), -13);
  assert.deepStrictEqual(sent.slice(-3), [{ t: 'button', b: 'left', down: true }, { t: 'button', b: 'left', down: false }, { t: 'iflost', on: false }]);
  s('start', 0); s('go', 1); s('undo', 0);
  assert.deepStrictEqual(sent.slice(-3).map(e => e.k || e.t), ['escape', 'escape', 'iflost']);
});

test('what he calls the directions never changes what the program is sent', () => {
  for (const plug of [PLUGS.blender, blank('x')]) for (const called of Object.keys(NAMES)) {
    const its = axes(plug), his = axes(plug, called);
    for (const d of ['right', 'up', 'left']) assert.deepStrictEqual([his[d].send, his[d].sign], [its[d].send, its[d].sign], `${plug.program} ${called} ${d}`);
    assert.deepStrictEqual(['right', 'up', 'left'].map(d => his[d].name).sort(), ['x', 'y', 'z']);
  }
  assert.deepStrictEqual(axes(PLUGS.blender, 'near').up, { send: 'z', sign: 1, name: 'y', turn: 1 });
  assert.deepStrictEqual(axes(PLUGS.blender, 'far').left, { send: 'y', sign: -1, name: 'z', turn: -1 });
});

test('the object\u2019s own direction is its letter pressed twice, and only when asked for', () => {
  for (const [space, want] of [[undefined, ['g', 'z', 'escape']], ['own', ['g', 'z', 'z', 'escape']]]) {
    const b = blender(), hear = carry(PLUGS.blender, b.out, () => {});
    hear({ handle: 'move', axis: 'z', by: 0, phase: 'start', space }); hear({ handle: 'move', axis: 'z', by: 0, phase: 'undo', space });
    assert.deepStrictEqual(b.keys, want);
  }
});
