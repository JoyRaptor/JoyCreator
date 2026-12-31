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
  assert.equal((html.match(/class="one"/g) || []).length, 1);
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
