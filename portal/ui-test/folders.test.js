// node --test portal/ui-test
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const F = require('../ui/folders.js');

const col = { stops: ['#112233', '#445566', '#778899'] };
const devices = [
  { id: 'a', name: 'Laptop', kind: 'computer', mine: true, state: 'online', color: col },
  { id: 'b', name: 'Old phone', kind: 'phone', mine: true, state: 'offline', color: col },
  { id: 'c', name: 'A friend', kind: 'phone', mine: false, state: 'online', color: col }
];
const w = (id, more) => Object.assign({ id, name: devices.find(d => d.id === id).name, here: true, joined: true, has_all: true, lacks: { files: 0, bytes: 0 }, short: 0, left_out: 0, resting: false }, more);
const f = more => Object.assign({ id: 'f', name: 'Art', mode: 'same', paused: false, leave_out: [], files: 1204, bytes: 5e6, apart: 0, now: { is: 'same' }, with: [w('a')], doubles: [], moving: [], stuck: [], vanished: [] }, more);
const v = { id: 'a', files: 430, bytes: 1, names: [], when_ms: 1, what: 'x' };
const s = more => Object.assign({ now: 2, here: 'phone', devices, folders: [f()], offers: [], ready: [], me: col, walls: {} }, more);

test('a folder says one thing, the gravest, and only calls when he is needed', () => {
  assert.deepStrictEqual(F.say(f(), devices), ['1,204 files', 0]);
  assert.deepStrictEqual(F.say(f({ now: { is: 'paused' }, paused: true }), devices), ['Paused', 0]);
  assert.deepStrictEqual(F.say(f({ now: { is: 'alone' } }), devices), ['Waiting for the others', 0]);
  assert.strictEqual(F.say(f({ stuck: [{ path: 'x', why: 'busy' }], now: { is: 'held', files: 1 } }), devices)[1], 0);
  assert.deepStrictEqual(F.say(f({ vanished: [v], doubles: [{}], now: { is: 'vanished' } }), devices), ['430 deleted on Laptop', 2]);
  assert.strictEqual(F.say(f({ now: { is: 'no_room', bytes: 4.2e9 } }), devices)[0], 'No room. 4.2 GB needed');
});

test('safe is said only when the engine says so, and never of a device that waits for his answer', () => {
  assert.deepStrictEqual(F.told(w('a'), f()), ['Everything is safe on Laptop', true]);
  assert.deepStrictEqual(F.told(w('a', { left_out: 12 }), f()), ['Everything is safe on Laptop, except 12 files it leaves out', true]);
  const unsure = [
    [w('a'), f({ paused: true })], [w('a', { here: false }), f()], [w('a', { joined: false }), f()],
    [w('a', { resting: true }), f()], [w('a', { has_all: false, lacks: null }), f()], [w('a'), f({ vanished: [v] })]
  ];
  for (const [dev, fold] of unsure) {
    const [words, ok] = F.told(dev, fold);
    assert.ok(!ok && !/safe/.test(words), words);
  }
});

test('another version of Joy Portal is said at that device, calmly, and never as safe', () => {
  const there = [{ id: 'a', newer: false }], here = [{ id: 'a', newer: true }];
  assert.deepStrictEqual(F.told(w('a'), f(), 1, there), ['Update Joy Portal on Laptop. Until then nothing goes to and fro', false]);
  assert.match(F.told(w('a', { here: false }), f(), 1, here)[0], /^Update Joy Portal here/);
  assert.deepStrictEqual(F.say(f({ now: { is: 'alone' } }), devices, there), ['Update Joy Portal on Laptop', 0]);
  assert.deepStrictEqual(F.say(f({ paused: true, now: { is: 'paused' } }), devices, there), ['Paused', 0]);
  assert.deepStrictEqual(F.say(f(), devices, [{ id: 'b', newer: false }]), ['1,204 files', 0]);   // not one that keeps this folder
});

test('what no device has any more is said in the folder, as plain text', () => {
  assert.match(F.SHEETS.folder({ id: 'f' }, s({ folders: [f({ lost: ['a/<b>.flac'] })] })), /&lt;b&gt;\.flac could not be brought back\. No other device had it\./);
  assert.match(F.SHEETS.folder({ id: 'f' }, s({ folders: [f({ lost: ['1', '2'] })] })), /2 files could not be brought back\. No other device had them\./);
  assert.ok(!/brought back/.test(F.SHEETS.folder({ id: 'f' }, s())));
});

test('a folder that is taken never mixes with what already lies in the chosen place', () => {
  assert.strictEqual(F.goesTo('/storage/emulated/0/Documents', 'Brushes', 12), '/storage/emulated/0/Documents/Brushes');
  assert.strictEqual(F.goesTo('D:\\Art\\', 'Brushes', 12), 'D:\\Art\\Brushes');
  assert.strictEqual(F.goesTo('D:\\Art\\brushes', 'Brushes', 12), 'D:\\Art\\brushes');
  assert.strictEqual(F.goesTo('/a/Empty', 'Brushes', 0), '/a/Empty');
  assert.strictEqual(F.goesTo('/a', '..\\x/y', 3).split('/').length, 3);
});

test('the question is answered in the folder; an own device can be added, a friend’s cannot', () => {
  const html = F.SHEETS.folder({ id: 'f' }, s({ folders: [f({ vanished: [v] })] }));
  for (const act of ['look', 'keepall', 'delall']) assert.match(html, new RegExp(`data-fo="${act}"`));
  assert.match(html, /Nothing is gone until you choose/);
  assert.match(html, /Keep it on Old phone too/);
  assert.ok(!html.includes('A friend'));
});

test('looking: what is marked is kept, and the button says both numbers', () => {
  const list = ['x/1.png', 'x/2.png', '3.md'].map(path => ({ path, size: 1, here: null }));
  const o = { id: 'f', from: 'a', at: 0, keep: {}, list }, st = s({ folders: [f({ vanished: [{ ...v, files: 3 }] })] });
  assert.match(F.SHEETS.look(o, st), /Keep them all/);
  o.keep['3.md'] = 1;
  const html = F.SHEETS.look(o, st);
  assert.match(html, /Keep 1, delete 2/);
  assert.ok(!html.includes('delall'));
  assert.strictEqual(F.groups(list, 'Art').length, 2);
});

test('two versions of a note: only what is different, with a line around it', () => {
  assert.deepStrictEqual(F.differs('a\nb\nc\nd\ne\nf', 'a\nb\nc\nd\nE\nf'), [null, { t: 'd', own: false }, { t: 'e', own: true }, { t: 'f', own: false }]);
  assert.deepStrictEqual(F.differs('a\r\nb', 'a\nb\nc'), []);
  assert.deepStrictEqual(F.differs('x\nx', 'x'), [{ t: 'x', own: false }, { t: 'x', own: true }]);
  const st = s({ texts: { 'f:a.md': '<b>one</b>', 'f:b.md': 'two' }, folders: [f({ doubles: [{ main: 'a.md', other: 'b.md', from: 'Laptop', times_ms: [1, 2], sizes: [1, 2], shown: 'q' }] })] });
  assert.match(F.SHEETS.two({ id: 'f', i: 0 }, st), /class="own">&lt;b>one|class="own">&lt;b&gt;one/);
});

test('a longer list than could be shown is never counted too small', () => {
  const st = s({ folders: [f({ vanished: [{ ...v, files: 60000 }] })] });
  assert.match(F.SHEETS.look({ id: 'f', from: 'a', keep: { a: 1 }, list: [{ path: 'a', size: 1 }, { path: 'b', size: 1 }] }, st), /Keep 1, delete 59,999/);
});

test('while two versions flicker, neither can be chosen by accident', () => {
  const st = s({ folders: [f({ doubles: [{ main: 'a.png', other: 'b.png', from: 'Laptop', times_ms: [1, 2], sizes: [1, 2], shown: 'q' }] })] });
  assert.match(F.SHEETS.two({ id: 'f', i: 0, blink: true }, st), /data-fo="keep"[^>]* disabled>/);
  assert.ok(!/data-fo="keep"[^>]* disabled>/.test(F.SHEETS.two({ id: 'f', i: 0 }, st)));
});

test('names from files and devices are never read as page code', () => {
  const bad = '<img src=x onerror=1>"';
  const st = s({
    folders: [f({
      name: bad, with: [w('a', { name: bad, has_all: false })], moving: [{ path: bad, done: 1, size: 2 }],
      stuck: [{ path: bad, why: 'busy' }, { path: bad, why: 'zeros' }],
      doubles: [{ main: bad, other: bad, from: bad, times_ms: [1, 2], sizes: [1, 2], shown: 'q' }]
    })],
    offers: [{ id: 'o', name: bad, from: 'a', mode: 'same', files: 1, bytes: 1 }]
  });
  const pages = [
    F.rows(st), F.SHEETS.folder({ id: 'f', name: bad, dev: 'a' }, st), F.SHEETS.two({ id: 'f', i: 0 }, st),
    F.SHEETS.offer({ id: 'o', to: bad }, st), F.SHEETS.add({ name: bad, on: {}, mode: 'same' }, st),
    F.SHEETS.earlier({ id: 'f', list: [{ n: 1, path: bad, when_ms: 1, size: 1, by: 'a', why: 'deleted' }] }, st)
  ];
  for (const html of pages) assert.ok(!html.includes('<img src=x'), html.slice(0, 200));
});
