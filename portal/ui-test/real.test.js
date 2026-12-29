// node --test portal/ui-test
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const R = require('../ui/real.js');

const devices = [{ id: 'pc', name: 'Laptop', kind: 'computer', mine: true, state: 'online' },
  { id: 'tab', name: 'Tablet', kind: 'phone', mine: true, state: 'online' }];
const now = 10_000_000;

test('a clip says how old it is; a picture is called by its size; an unknown id is this phone', () => {
  assert.strictEqual(R.ago(now - 120_000, now), '2 min ago');
  assert.deepStrictEqual(R.holders(['pc', 'me'], devices), ['Laptop', 'this phone']);
  assert.strictEqual(R.title({ kind: 'picture', width: 800, height: 600, size: 340000 }), 'Picture 800 × 600 340 KB');
  assert.strictEqual(R.colourOf('me', devices, 'mine'), 'mine');
});

test('the omniclip has no settings of its own; files can be used like the rest', () => {
  const html = R.omniView({ devices, useOn: '', clips: [{ id: 'a', kind: 'files', preview: '<b>', on: ['pc'] }] }, now);
  assert.ok(!html.includes('settings'), 'the settings are Joybot’s');
  assert.match(html, /A tap on a clip puts it on.*data-act="clipto" data-id="pc"/s);
  assert.match(html, /data-act="clipuse" data-id="a"/);
  assert.match(R.omniView({ devices, useOn: '', clips: [{ id: 'a', kind: 'new', preview: 'x', on: ['pc'] }] }, now), /disabled/);
  assert.match(html, /&lt;b&gt;/);
});

test('files: honest about asking, silence, refusal, and nothing shared', () => {
  const s = { devices, from: 'pc', path: '', items: null };
  assert.match(R.filesView(s, now), /Asking Laptop/);
  assert.match(R.filesView({ ...s, slow: true }, now), /No answer from Laptop yet/);
  assert.match(R.filesView({ ...s, error: 'That device does not let this one look at its files.' }, now), /does not let/);
  assert.match(R.filesView({ ...s, items: [] }, now), /shares no folders yet/);
  assert.match(R.filesView({ ...s, items: [] }, now, true), /Nothing new/);
  assert.match(R.filesView({ ...s, devices: [] }, now), /No computer of your own/);
  const list = R.filesView({ ...s, items: [{ name: 'a.png', path: 'Art/a.png', dir: false, size: 2e6, at: now }] }, now);
  assert.match(list, /data-act="get" data-id="Art\/a.png"/);
  assert.match(list, /2\.0 MB/);
});

test('the omniclip: wires in the list, holding chooses, then read, pin and bin; undo; rows or squares', () => {
  const clips = [{ id: 'a', kind: 'text', preview: 'one', on: ['pc', 'me'], pinned: false }, { id: 'b', kind: 'text', preview: 'two', on: ['tab'], pinned: true }];
  const html = R.omniView({ devices, useOn: '', clips, squares: false, undo: ['x'] }, now);
  const whole = R.omniView({ devices, clips, reading: 'a', full: '<i>all of it' }, now);
  const one = R.omniView({ devices, clips, chosen: { b: true } }, now), both = R.omniView({ devices, clips, chosen: { a: true, b: true }, squares: true }, now);
  assert.deepStrictEqual(R.dots(['pc', 'me'], devices).map(d => d.name), ['Laptop', 'this phone']);
  assert.deepStrictEqual(R.ordered(clips).map(c => c.id), ['b', 'a']);
  for (const act of ['clipundo', 'clipuse', 'clipshape', 'clipsend']) assert.match(html, new RegExp(`data-act="${act}"`));
  for (const act of ['clipread', 'clippin', 'clipbin']) assert.ok(!html.includes(`data-act="${act}"`), act);
  for (const act of ['clipread', 'clippin', 'clipbin', 'clipnone', 'clippick']) assert.match(one, new RegExp(`data-act="${act}"`));
  assert.match(one, /aria-label="Unpin"/);
  assert.match(both, /2 chosen/);
  assert.ok(!both.includes('data-act="clipread"') && !both.includes('data-act="clipuse"'));
  assert.match(html, /Hold a clip/);
  assert.match(html, /class="lanes"/);
  assert.ok(!both.includes('class="lanes"'));
  assert.match(html, /data-act="clipshape" aria-label="Squares"/);
  for (const [, label] of html.matchAll(/class="ib[^>]*aria-label="([^"]*)"/g)) assert.ok(label);
  assert.match(whole, /data-act="clipclose"/);
  assert.match(whole, /&lt;i&gt;all of it/);
  assert.match(both, /class="clips squares/);
});

test('a copy that names a colour shows it; a pairing number does not', () => {
  assert.strictEqual(R.colourIn('Hot pink FF2FA8'), '#FF2FA8');
  assert.strictEqual(R.colourIn('#fab'), '#fab');
  assert.strictEqual(R.colourIn('rgb(10, 20, 30) is dark'), 'rgb(10, 20, 30)');
  for (const t of ['807807', 'facade', '#123', 'see issue #1234', 'https://a.b/ab12cd', 'x-ab12cd-y', 'ab12cde']) assert.strictEqual(R.colourIn(t), '', t);
  assert.match(R.inked('<b> #ff0000'), /^&lt;b&gt; <span class="ink"><i class="drop" style="background:#ff0000"><\/i>#ff0000<\/span>$/);
});

test('squares pack tight: nothing lost, the newest on top, columns about as tall as each other', () => {
  const clips = Array.from({ length: 12 }, (_, i) => ({ id: 'c' + i, kind: 'text', preview: 'word '.repeat(i % 4 ? 30 : 1) }));
  const cols = R.columns(clips, 3, 120);
  assert.deepStrictEqual(cols.flat().map(c => c.id).sort(), clips.map(c => c.id).sort());
  assert.deepStrictEqual(cols.map(q => q[0].id), ['c0', 'c1', 'c2']);
});

test('one pin alone goes all the way across, two share the width', () => {
  const c = (id, pinned) => ({ id, kind: 'text', preview: 'words', on: ['pc'], pinned }), sets = (...L) => R.omniView({ devices, clips: L, squares: true }, now).match(/<div class="clips squares[^]*?<\/div>/g);
  const [pins, rest] = sets(c('a', true), c('b'), c('c'), c('d'), c('e'));
  assert.match(pins, /squares solo/);
  assert.strictEqual(pins.match(/<ul>/g).length, 1);
  assert.ok(!rest.includes('solo'));
  assert.strictEqual(rest.match(/<ul>/g).length, 3);
  assert.strictEqual(sets(c('a', true), c('b', true))[0].match(/<ul>/g).length, 2);
});

test('a file shows what it is by its shape and where it is from by its colour', () => {
  const P = require('../ui/colour.js'), color = { stops: ['#112233', '#445566'] };
  for (const [name, kind] of [['a.PNG', 'picture'], ['sky.psd', 'layers'], ['x.kra', 'layers'], ['song.flac', 'music'], ['a.b.md', 'text'], ['f.pdf', 'pdf'], ['v.mov', 'video'], ['i.html', 'code'], ['x.zip', 'packed'], ['m.blend', 'monkey'], ['m.stl', 'print'], ['m.ztl', 'sculpt'], ['none', 'other'], ['.hidden', 'other'], ['a.png\nb.jpg', 'picture'], ['a.png\nb.mp3', 'several']]) assert.strictEqual(P.kindOf(name), kind, name);
  assert.strictEqual(P.kindOf('Art.psd', true), 'folder');
  for (const k of P.KINDS) assert.match(P.fileIcon(k, color, 30), /^<svg[^]*<path[^]*<\/svg>$/);
  assert.strictEqual(new Set(P.KINDS.map(k => P.fileIcon(k, color))).size, P.KINDS.length);
  const html = R.filesView({ devices: [{ ...devices[0], color }], from: 'pc', path: '', items: [{ name: 'a.png', path: 'a.png', dir: false, size: 1, at: now }] }, now);
  assert.ok(html.includes(P.fileIcon('picture', color, 30)));
});

test('a folder can be opened or fetched whole', () => {
  const list = R.filesView({ devices, from: 'pc', path: '', items: [{ name: 'Art', path: 'Art', dir: true }] }, now);
  assert.match(list, /data-act="folder" data-id="Art"/);
  assert.match(list, /data-act="get" data-id="Art"/);
  assert.match(R.filesView({ devices, from: 'pc', path: 'Art/New', items: [] }, now), /data-act="up" aria-label="Up one folder".*Art \/ New/);
});

test('a clip of files: each with its shape, what is left is counted, and it can be used', () => {
  const paint = require('../ui/colour.js');
  const c = { id: 'q', kind: 'files', preview: 'Sketches\nSea.psd\n<b>.md\nd\ne', folders: [true, false, false, false, false], size: 2e6, at: 1, on: ['a'], color: null };
  const f = paint.clipFiles(c, 4);
  assert.deepStrictEqual([f.few.length, f.more, f.words, f.few[0].dir], [3, 'and 2 more', '4 files, 1 folder', true]);
  assert.strictEqual(paint.clipFiles({ preview: 'a\nb', cut: true }, 4).more, 'and many more');
  assert.strictEqual(paint.clipFiles({ preview: 'a' }, 4).words, '1 file');
  const s = { devices: [], me: null, clips: [c], chosen: {}, going: { q: { state: 'moving', done: 1, total: 4 } } };
  const html = R.omniView(s, 2);
  assert.match(html, /data-act="clipuse"/);
  assert.match(html, /25%/);
  assert.ok(!html.includes('<b>.md'));
});
