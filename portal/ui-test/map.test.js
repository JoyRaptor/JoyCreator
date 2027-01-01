'use strict';
const test = require('node:test'), assert = require('node:assert');
const M = require('../ui/map.js');
const col = { name: 'x', stops: ['#ff4f86', '#ffb38a'] };
const S = () => ({ folders: [{ id: 'a', name: 'Notes' }, { id: 'b', name: 'Music', bytes: 62e9 }, { id: 'c', name: '<Old>' }],
  devices: [{ id: 'me', me: true, name: 'P', kind: 'phone', color: col }, { id: 'pc', name: 'Studio', kind: 'computer', color: col }, { id: 'off', name: 'Laptop', kind: 'computer', state: 'offline', color: col }],
  lines: [{ folder: 'a', device: 'pc', mode: 'same', is: 'done', part: 1 }, { folder: 'b', device: 'me', mode: 'same', is: 'moving', part: .4, left: 8e9 }, { folder: 'b', device: 'pc', mode: 'copy', is: 'done', part: 1 }] });

test('folders that share devices stand together, and those kept nowhere are last', () => assert.deepEqual(M.order(S()), ['b', 'a', 'c']));
test('twelve folders and eight devices fit into the room, more make it scroll', () => {
  const G = M.layout(12, 8, 360, 568);
  assert.equal(G.tall, 568); assert.ok(G.step >= 46 && G.f[0] - G.step / 2 >= 0 && G.f[11] + G.step / 2 <= 568);
  assert.ok(M.layout(20, 8, 360, 568).tall > 568);
  assert.ok(G.x2 - G.x1 > 90);
});
test('a tap picks, a tap on the other side draws or takes off, the same tap lets go', () => {
  const s = S();
  assert.deepEqual(M.tapped(s, 'folder', 'a'), { pick: { folder: 'a' } });
  s.pick = { folder: 'a' };
  assert.deepEqual(M.tapped(s, 'folder', 'b'), { pick: { folder: 'b' } });
  assert.deepEqual(M.tapped(s, 'folder', 'a'), { pick: null });
  assert.deepEqual(M.tapped(s, 'device', 'me'), { ask: { folder: 'a', device: 'me' } });
});
test('the last line of a folder stays', () => {
  assert.match(M.last(S(), { folder: 'a', device: 'pc' }), /Notes is only there/);
  assert.equal(M.last(S(), { folder: 'b', device: 'pc' }), '');
  assert.equal(M.last(S(), { folder: 'a', device: 'me' }), '');
});
test('a line is as full as the folder is there', () => {
  const { html } = M.draw(S(), 360, 500);
  assert.match(html, /stroke-dasharray="0.400 2"/);
  // At rest there are only lines. The arrow of a safe copy shows with the folder or device that is picked.
  const arrows = s => (M.draw(s, 360, 500).html.match(/class="one"/g) || []).length, copy = S().lines.find(l => l.mode === 'copy');
  assert.deepEqual([arrows(S()), arrows({ ...S(), pick: { folder: copy.folder } })], [0, copy.is === 'room' ? 0 : 1]);
  assert.ok(html.includes('&lt;Old&gt;') && !html.includes('<Old>'));
});
test('what is said of a line', () => {
  const [, pc, off] = S().devices;
  assert.equal(M.told({ is: 'room', left: 12e9 }, pc), 'waits for 12 GB of room on Studio. It goes on by itself.');
  assert.equal(M.told({ is: 'done', part: .7 }, off), 'goes to Laptop when it is back.');
  assert.match(M.foot({ ...S(), last: ['a', 'me'] }), /no longer kept the same on this phone. Its files stay there/);
});
test('the nearest line within a finger', () => {
  const L = [{ at: [0, 0, 100, 0] }, { at: [0, 60, 100, 60] }];
  assert.equal(M.nearest(L, 50, 8, 18), L[0]);
  assert.equal(M.nearest(L, 50, 30, 18), null);
});

test('from the engine: only his own devices, what he took off is gone, and a folder this device does not hold is there too', () => {
  const col = { name: 'x', stops: ['#ffffff'] }, look = { here: 'phone', me: col, walls: {}, devices: [{ id: 'a', name: 'Desk', mine: true, kind: 'computer', color: col }, { id: 'b', name: 'Fold', mine: true, kind: 'phone', color: col }, { id: 'g', name: 'Guest', mine: false, kind: 'computer', color: col }] };
  const s = M.from({ folders: [{ id: 'm', name: 'Music', on: [{ device: 'a', how: 'same', now: 'same', files: 100, bytes: 9e9, behind: 0, want: 'on' }, { device: 'b', how: 'receives', now: 'room', files: 25, bytes: 1e9, behind: 75, want: 'receive' }, { device: 'g', how: 'same', now: 'same', files: 100, want: 'on' }] },
    { id: 'n', name: 'Notes', on: [{ device: 'here', how: 'same', now: 'working', files: 50, behind: 50, want: 'on' }, { device: 'a', how: 'same', now: 'same', files: 100, want: 'off' }, { device: 'b', want: 'on', waits: true }] }] }, look);
  assert.deepEqual(s.devices.map(d => d.id), ['here', 'a', 'b']);
  assert.deepEqual(s.lines.map(l => [l.folder, l.device, l.mode, l.is, l.part]), [['m', 'a', 'same', 'done', 1], ['m', 'b', 'copy', 'room', 1 / 9], ['n', 'here', 'same', 'moving', .5], ['n', 'b', 'same', 'waits', 0]]);
  assert.equal(M.told(s.lines[2], s.devices[0]), 'is on its way to this phone, 50 files to come.');
  assert.equal(s.folders[0].bytes, 9e9);
});

test('what a device asks is told apart: his yes to take part again, or a question whose answer may be no', () => {
  const look = { here: 'PC', me: null, walls: {}, devices: [{ id: 'a', name: 'Desk', mine: true, kind: 'computer', color: { name: 'x', stops: ['#ffffff'] } }] };
  const one = x => M.from({ folders: [{ id: 'f', name: 'F', on: [{ device: 'a', files: 9, bytes: 9, behind: 0, ...x }] }] }, look).lines[0], says = x => M.told(one(x), look.devices[0]);
  assert.deepEqual([says({ how: 'receives', want: 'on', now: 'asks' }), one({ how: 'receives', want: 'on', now: 'asks' }).mode], ['waits for your yes on Desk.', 'same']);
  assert.equal(says({ how: 'receives', want: 'receive', now: 'asks' }), 'asks you something on Desk.');
  assert.equal(says({ how: 'same', want: 'on', now: 'stuck' }), 'has files that need a look on Desk.');
  assert.deepEqual(['copy', 'receives', 'gives', 'same'].map(how => one({ how, now: 'same', want: how === 'receives' ? 'receive' : 'on' }).mode), ['copy', 'copy', 'same', 'same']);
});
// Written by the engine's own test: the answer of a real `folder_map` with every value in it.
const sample = require('node:path').join(__dirname, 'folder_map.json'), there = require('node:fs').existsSync(sample);
test('the engine\u2019s own sample is understood, every value of it', { skip: !there && 'the engine has not written it yet' }, () => {
  const r = JSON.parse(require('node:fs').readFileSync(sample, 'utf8')), all = r.folders.flatMap(f => f.on), known = { how: ['same', 'receives', 'gives', 'copy', ''], now: ['same', 'working', 'waits', 'asks', 'room', 'paused', 'missing', 'stuck', ''], want: ['off', 'on', 'receive'] };
  for (const x of all) for (const k in known) assert.ok(known[k].includes(x[k]), `${k}: ${x[k]}`);
  const devices = [...new Set(all.map(x => x.device))].filter(d => d !== 'here').map(id => ({ id, name: id, mine: true, kind: 'computer', color: { name: 'x', stops: ['#ffffff'] } }));
  const s = M.from(r, { here: 'PC', me: null, walls: {}, devices });
  assert.equal(s.lines.length, all.filter(x => x.want !== 'off').length);
  for (const l of s.lines) assert.match(M.told(l, s.devices.find(d => d.id === l.device)), /^[a-z].*\.$/);
});

test('a folder that has not arrived is never called the same, and he is told what it waits for', () => {
  const look = { here: 'phone', me: null, walls: {}, devices: [{ id: 'a', name: 'Desk', mine: true, state: 'offline', kind: 'computer', color: col }] };
  const says = (on, state) => { const s = M.from({ folders: [{ id: 'f', name: 'F', on }] }, { ...look, devices: [{ ...look.devices[0], state }] }), l = s.lines[0]; return [M.told(l, s.devices.find(d => d.id === l.device)), l.is, l.part]; };
  const comes = 'comes to this phone when a device that has it is back.', here = x => ({ device: 'here', want: 'on', how: 'same', files: 0, behind: 0, ...x });
  assert.deepEqual(says([here({ now: 'waits' })], 'offline'), [comes, 'waits', 0]);
  assert.deepEqual(says([here({ how: '', now: '', waits: true })], 'offline'), [comes, 'waits', 0]);
  // The one that has it is there: then it does come.
  assert.equal(says([here({ how: '', now: '', waits: true }), { device: 'a', how: 'same', now: 'same', files: 9, want: 'on' }], 'online')[0], 'is on its way to this phone.');
  assert.equal(says([here({ now: 'waits', files: 6, behind: 3 })], 'offline')[0], comes);
  assert.equal(says([here({ now: 'same', files: 9 })], 'offline')[0], 'is the same on this phone.');
  assert.equal(says([{ device: 'a', want: 'on', how: 'same', now: 'waits', files: 0, behind: 0 }], 'offline')[0], 'goes to Desk when it is back.');
  assert.equal(says([{ device: 'a', want: 'on', how: 'same', now: 'waits', files: 0, behind: 0 }], 'online')[0], 'comes to Desk when a device that has it is back.');
});

test('a device that counts, or went away while it did, is never said to have no files', () => {
  const look = state => ({ here: 'phone', me: null, walls: {}, devices: [{ id: 'a', name: 'Desk', mine: true, state, kind: 'computer', color: col }] });
  const one = (x, state) => M.from({ folders: [{ id: 'f', name: 'F', on: [{ device: 'here', how: 'same', now: 'same', want: 'on', files: 12, bytes: 120, behind: 0, age_ms: 0, counted_ms: 0 }, { device: 'a', how: 'same', now: 'working', want: 'on', ...x }] }] }, look(state)).lines[1], says = (x, state) => M.told(one(x, state), look(state).devices[0]);
  const never = { files: null, bytes: null, behind: null, counted_ms: null }, before = { files: 1200, bytes: 120, behind: 0, counted_ms: 2 * 36e5 };
  assert.equal(says({ ...never, age_ms: 0 }, 'online'), 'is being counted on Desk. How many files it has there is not known yet.');
  assert.equal(says({ ...never, age_ms: 6e4 }, 'offline'), 'was still being counted on Desk. How many files it has there is not known yet.');
  assert.equal(says({ ...before, age_ms: 6e4 }, 'offline'), 'was still being counted on Desk. 1,200 files at the last count, 2 hours ago.');
  assert.deepEqual([one({ ...never, age_ms: 6e4 }, 'offline').part, one({ ...never, age_ms: 6e4 }, 'offline').left], [0, 0]);
  // Its last word was a finished count: as ever.
  assert.equal(says({ now: 'same', files: 12, bytes: 120, behind: 0, age_ms: 6e4, counted_ms: 6e4 }, 'offline'), 'is the same on Desk.');
  assert.equal(says({ files: 9, bytes: 90, behind: 3, age_ms: 0, counted_ms: 0 }, 'online'), 'is on its way to Desk, 1 KB to come.');
});

test('a line is as full as the bytes that are there, not as the number of files', () => {
  const look = { here: 'phone', me: null, walls: {}, devices: [{ id: 'a', name: 'Desk', mine: true, state: 'online', kind: 'computer', color: col }] };
  const l = x => M.from({ folders: [{ id: 'f', name: 'F', on: [{ device: 'here', how: 'same', now: 'same', want: 'on', files: 1140, bytes: 5.8e9, behind: 0 }, { device: 'a', how: 'same', now: 'working', want: 'on', ...x }] }] }, look).lines[1];
  const some = l({ files: 905, bytes: .8e9, behind: 235 });
  assert.ok(Math.abs(some.part - .8 / 5.8) < .001);
  assert.match(M.told(some, look.devices[0]), /is on its way to Desk, 5 GB to come/);
  // Only a changed file is missing, and the size says nothing: then the number does.
  assert.equal(l({ files: 1139, bytes: 5.8e9, behind: 1 }).part, 1139 / 1140);
  assert.equal(l({ now: 'same', files: 1140, bytes: 5.8e9, behind: 0 }).part, 1);
});
