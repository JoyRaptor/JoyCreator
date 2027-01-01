// node --test portal/ui-test
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const { Sender, Trackpad } = require('../ui/control.js');

// A link the test answers by hand.
function rig() {
  const sent = [], frames = [], timers = [], pending = [], lost = [];
  const send = ev => new Promise((yes, no) => { sent.push({ ...ev }); pending.push({ yes, no }); });
  const s = Sender(send, f => frames.push(f), f => timers.push(f), e => lost.push(e.message));
  const tick = () => new Promise(r => setImmediate(r));
  const frame = () => frames.splice(0).forEach(f => f());
  const ok = async () => { pending.shift().yes(); await tick(); };
  const fail = async m => { pending.shift().no(new Error(m)); await tick(); };
  const drain = async () => { for (let i = 0; i < 999 && (pending.length || frames.length || timers.length); i++) { if (pending.length) await ok(); frame(); timers.splice(0).forEach(f => f()); } };
  return { s, sent, frame, ok, fail, drain, lost, timers };
}
const short = e => e.t === 'move' || e.t === 'scroll' ? `${e.t}:${e.dx},${e.dy}` : `${e.b || e.k}:${e.down ? 'down' : 'up'}`;

test('movement within a frame is one message, and merges while the link is busy', async () => {
  const r = rig();
  r.s.move(1, 1); r.s.move(2, 0); r.frame();
  r.s.move(5, 5); r.s.move(5, 5);             // the first one is still on its way
  await r.drain();
  assert.deepStrictEqual(r.sent.map(short), ['move:3,1', 'move:10,10']);
});

test('clicks keep their place between movements and survive a full link', async () => {
  const r = rig();
  r.s.move(1, 0); r.s.button('left', true); r.s.move(2, 0); r.s.button('left', false); r.s.move(3, 0);
  r.frame();
  await r.fail('That device is not keeping up.');
  r.s.move(4, 0);
  await r.drain();
  assert.deepStrictEqual(r.sent.map(short), ['move:1,0', 'move:1,0', 'left:down', 'move:2,0', 'left:up', 'move:7,0']);
});

test('movement keeps going while answers are slow, a few at a time', async () => {
  const r = rig();
  for (let i = 0; i < 9; i++) { r.s.move(1, 0); r.frame(); }
  assert.equal(r.sent.length, 6);
  await r.drain();
  assert.deepStrictEqual(r.sent.map(short), ['move:1,0', 'move:1,0', 'move:1,0', 'move:1,0', 'move:1,0', 'move:1,0', 'move:3,0']);
});

test('a click waits for every movement before it, and a failed one goes first again', async () => {
  const r = rig();
  r.s.move(1, 0); r.frame(); r.s.move(2, 0); r.frame();
  r.s.button('left', true); r.frame();
  assert.equal(r.sent.length, 2);
  await r.fail('That device is not keeping up.');
  await r.ok();
  await r.drain();
  assert.deepStrictEqual(r.sent.map(short), ['move:1,0', 'move:2,0', 'move:1,0', 'left:down']);
});

test('answers from before a lost link change nothing after it', async () => {
  const r = rig();
  r.s.move(1, 0); r.frame(); r.s.move(2, 0); r.frame();
  await r.fail('That device cannot be reached right now.');
  r.s.button('left', true); r.frame();
  await r.fail('That device is not keeping up.');   // the old second movement
  assert.equal(r.lost.length, 1);
  await r.drain();
  assert.deepStrictEqual(r.sent.map(short), ['move:1,0', 'move:2,0', 'left:down']);
});

test('a lost link drops everything and says so', async () => {
  const r = rig();
  r.s.button('left', true); r.s.move(1, 1); r.frame();
  await r.fail('That device cannot be reached right now.');
  await r.drain();
  assert.equal(r.sent.length, 1);
  assert.equal(r.s.waiting(), 0);
  assert.equal(r.s.held(), 0);
  assert.equal(r.lost.length, 1);
});

test('release forgets unsent movement and lets go of what is held', async () => {
  const r = rig();
  r.s.button('left', true); r.s.key('shift', true); r.frame();
  r.s.move(9, 9);
  r.s.release();
  await r.drain();
  assert.deepStrictEqual(r.sent.map(short), ['left:down', 'shift:down', 'left:up', 'shift:up']);
  assert.equal(r.s.held(), 0);
});

function pad() {
  const log = [];
  const out = { move: (x, y) => log.push(`move`), scroll: (x, y) => log.push(`scroll:${x},${y}`), button: (b, d) => log.push(`${b}:${d ? 'down' : 'up'}`), click: b => log.push('click:' + b) };
  return { p: Trackpad(out), log };
}

test('tap is a click, two-finger tap a right click', () => {
  const { p, log } = pad();
  p.down(1, 10, 10, 0); p.up(1, 11, 10, 80);
  p.down(1, 10, 10, 1000); p.down(2, 40, 10, 1010); p.up(1, 10, 10, 1060); p.up(2, 40, 10, 1070);
  assert.deepStrictEqual(log, ['click:left', 'click:right']);
});

test('one finger moves and does not click', () => {
  const { p, log } = pad();
  p.down(1, 0, 0, 0); p.move(1, 20, 0); p.move(1, 30, 0); p.up(1, 30, 0, 100);
  assert.deepStrictEqual(log, ['move']);
});

test('tap then press and move drags, and lifting lets go', () => {
  const { p, log } = pad();
  p.down(1, 10, 10, 0); p.up(1, 10, 10, 50);
  p.down(1, 12, 10, 150); p.move(1, 40, 10); p.move(1, 50, 10); p.up(1, 50, 10, 600);
  assert.deepStrictEqual(log, ['click:left', 'left:down', 'move', 'left:up']);
});

test('two taps are two clicks', () => {
  const { p, log } = pad();
  p.down(1, 10, 10, 0); p.up(1, 10, 10, 50); p.down(1, 10, 10, 150); p.up(1, 10, 10, 200);
  assert.deepStrictEqual(log, ['click:left', 'click:left']);
});

test('two fingers scroll, fingers up shows what is further down', () => {
  const { p, log } = pad();
  p.down(1, 0, 100, 0); p.down(2, 50, 100, 0);
  p.move(1, 0, 70); p.move(2, 50, 70); p.move(1, 0, 60);
  p.up(1, 0, 60, 500); p.up(2, 50, 70, 510);
  assert.ok(log.length && log.every(l => /^scroll:0,-\d+$/.test(l)), log.join(' '));
});

test('a cancelled drag lets go', () => {
  const { p, log } = pad();
  p.down(1, 10, 10, 0); p.up(1, 10, 10, 50);
  p.down(1, 10, 10, 100); p.move(1, 60, 10); p.cancel();
  assert.equal(log.at(-1), 'left:up');
});

test('what plays is said only when the computer says it', () => {
  const { playing } = require('../ui/control.js');
  assert.deepStrictEqual(playing(null, 0, 'Laptop'), { title: 'Sound on Laptop', sub: '' });
  assert.strictEqual(playing({ title: '', artist: '', playing: false, position: 0, length: 0 }, 0, 'Laptop').title, 'Nothing is playing on Laptop');
  assert.deepStrictEqual(playing({ title: 'Song', artist: 'Who', playing: true, position: 60000, length: 90000 }, 5000, 'L'), { title: 'Song', sub: 'Who · 1:05 / 1:30' });
  assert.strictEqual(playing({ title: 'Song', artist: '', playing: false, position: 61000, length: 90000 }, 5000, 'L').sub, 'Paused · 1:01 / 1:30');
});

test('three fingers slid sideways set the speed, and neither move, scroll nor click', () => {
  const did = [];
  const out = { move: (x, y) => did.push(['move', x, y]), scroll: () => did.push(['scroll']), button: () => did.push(['button']), click: () => did.push(['click']), pace: d => did.push(['pace', d == null ? null : Math.round(d)]) };
  const p = Trackpad(out);
  for (const i of [1, 2, 3]) p.down(i, i * 50, 100, 0);
  for (const i of [1, 2, 3]) p.move(i, i * 50 + 10, 100);
  for (const i of [1, 2, 3]) p.move(i, i * 50 + 40, 100);
  for (const i of [1, 2, 3]) p.up(i, i * 50 + 40, 100, 400);
  assert.ok(did.length > 2 && did.every(d => d[0] === 'pace'), JSON.stringify(did));
  assert.deepStrictEqual(did[did.length - 1], ['pace', null]);
  did.length = 0;
  p.pace.his = 2; p.pace.start = 1.5;
  p.down(1, 0, 0, 1000); p.move(1, 20, 0); p.move(1, 30, 0); p.up(1, 30, 0, 1500);
  assert.deepStrictEqual(did, [['move', 10 * 1.6 * 3, 0]]);
});

test('a tap holds the button down for a moment, and one he holds himself goes as it is', async () => {
  const r = rig();
  r.s.click('left'); r.s.move(3, 0); r.frame();
  await r.ok(); r.frame();
  assert.deepStrictEqual(r.sent.map(short), ['left:down']);
  assert.strictEqual(r.timers.length, 1);
  await r.drain();
  assert.deepStrictEqual(r.sent.map(short), ['left:down', 'left:up', 'move:3,0']);
});
