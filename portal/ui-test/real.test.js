// node --test portal/ui-test
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const R = require('../ui/real.js');

const devices = [{ id: 'pc', name: 'Laptop', kind: 'computer', mine: true, state: 'online' },
  { id: 'tab', name: 'Tablet', kind: 'phone', mine: true, state: 'online' }];
const now = 10_000_000;

test('a clip says how old it is and which devices hold it; an unknown id is this phone', () => {
  const l = R.look({ preview: 'https://example.org', on: ['pc', 'me'], at: now - 120_000 }, devices, now);
  assert.strictEqual(l.sub, '2 min ago · On Laptop, this phone');
  assert.strictEqual(l.ic, 'link');
  assert.strictEqual(R.look({ preview: '#ff2fa8', on: [] }, devices, now).sw, '#ff2fa8');
});

test('the omniclip says plainly what Android allows, and only text can be used', () => {
  const html = R.omniView({ devices, useOn: '', clips: [{ id: 'a', kind: 'picture', preview: '<b>', on: ['pc'] }] }, now);
  assert.match(html, /only while Portal is open/);
  assert.match(html, /Puts it on Laptop/);
  assert.match(html, /disabled/);
  assert.ok(!html.includes('<b>'));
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

test('the omniclip: a dot a holder, pin, bin with undo, whole text, rows or squares', () => {
  const clips = [{ id: 'a', kind: 'text', preview: 'one', on: ['pc', 'me'], pinned: false }, { id: 'b', kind: 'text', preview: 'two', on: ['tab'], pinned: true }];
  const html = R.omniView({ devices, useOn: '', clips, squares: false, undo: 'x', reading: 'a', full: '<i>all of it' }, now);
  assert.deepStrictEqual(R.dots(['pc', 'me'], devices).map(d => d.name), ['Laptop', 'this phone']);
  assert.deepStrictEqual(R.ordered(clips).map(c => c.id), ['b', 'a']);
  for (const act of ['clipundo', 'clipread', 'clippin', 'clipbin', 'clipclose', 'clipshape']) assert.match(html, new RegExp(`data-act="${act}"`));
  assert.match(html, /Unpin/);
  assert.match(html, />Squares</);
  assert.match(html, /&lt;i&gt;all of it/);
  assert.match(R.omniView({ devices, clips, squares: true }, now), /class="clips squares"/);
});

test('a folder can be opened or fetched whole', () => {
  const list = R.filesView({ devices, from: 'pc', path: '', items: [{ name: 'Art', path: 'Art', dir: true }] }, now);
  assert.match(list, /data-act="folder" data-id="Art"/);
  assert.match(list, /data-act="get" data-id="Art"/);
});

