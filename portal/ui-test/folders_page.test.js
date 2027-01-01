'use strict';
// The folders' own page code, started without a browser: what it asks and what it tells the engine.
const test = require('node:test'), assert = require('node:assert');

function page(first) {
  const heard = {}, said = [], events = {}, maps = [];
  const el = () => ({ dataset: {}, style: {}, children: [], classList: { toggle() {} }, textContent: '', innerHTML: '', hidden: false, open: false, parentNode: null,
    append(...k) { for (const x of k) x.parentNode = this; }, setAttribute() {}, addEventListener(n, f) { this['on' + n] = f; }, contains: () => false,
    querySelector: () => el(), querySelectorAll: () => [], focus() {}, showModal() { this.open = true; }, close() { this.open = false; } });
  const made = [];
  global.document = { head: el(), body: el(), activeElement: null, hidden: false, visibilityState: 'visible', createElement() { const e = el(); made.push(e); return e; }, addEventListener(n, f) { events[n] = f; }, querySelector: () => null };
  global.PortalMap = { ...require('../ui/map.js'), open(box, s, ask) { const m = { s: { ...s }, ask, update(more) { Object.assign(m.s, more); }, back: () => false, close() {} }; maps.push(m); return m; } };
  const F = require('../ui/folders.js'), state = structuredClone(first);
  const keep = F.start({ here: 'phone', pick: 'pick', canOpen: true, on(n, f) { (heard[n] = heard[n] || []).push(f); }, look: () => ({ devices: state.devices || [], me: null, walls: {} }), redraw() {},
    cmd(n, a) { said.push([n, a]); return Promise.resolve(structuredClone({ folders: { folders: state.folders, offers: state.offers || [], versions: [] }, folder_map: state.map, folder_ready: [] }[n] ?? {})); } });
  return { keep, state, said, maps, box: made[1], toast: made[2], tell: (n, v) => (heard[n] || []).forEach(f => f(v)), rest: () => new Promise(r => setTimeout(r, 30)),
    tap(what, arg) { const b = { dataset: { fo: what, a: arg }, disabled: false }; events.click({ target: { closest: () => b }, preventDefault() {} }); } };
}
const kept = more => ({ id: 'f1', name: 'Art', mode: 'same', files: 9, bytes: 9, now: { is: 'same' }, with: [], receives: false, extra: 0, ...more });
const map = on => ({ folders: [{ id: 'f1', name: 'Art', on }], room: 9 });
const sets = p => p.said.filter(s => s[0] === 'folder_set').map(s => s[1]);

test('"The same" on the map asks before files that are only here go to all devices, as the folder\'s own sheet does', async () => {
  const p = page({ folders: [kept({ receives: true, extra: 3 })], map: map([{ device: 'here', how: 'receives', now: 'same', want: 'receive', files: 9, behind: 0 }]) });
  await p.keep.load(); await p.rest();
  p.tap('map');
  p.maps[0].ask('mode', { folder: 'f1', device: 'here', mode: 'same' });
  await p.rest();
  assert.deepEqual(sets(p), [], 'nothing is said to the engine before his yes');
  const q = p.maps[0].s.sure, foot = global.PortalMap.foot(p.maps[0].s);
  // Word for word what the sheet says.
  p.tap('close'); p.tap('open', 'f1'); p.tap('only'); p.tap('receive');
  for (const t of [q.head, q.says, q.yes, q.no]) { assert.ok(p.box.innerHTML.includes(t), t); assert.ok(foot.includes(t), t); }
  assert.match(q.head, /^3 files are only here$/);
  q.go();
  await p.rest();
  assert.deepEqual(sets(p), [{ id: 'f1', device: 'here', want: 'on' }]);
});
test('nothing is asked where nothing is at stake', async () => {
  const p = page({ folders: [kept({ receives: true, extra: 0 })], map: map([{ device: 'here', how: 'receives', now: 'same', want: 'receive', files: 9, behind: 0 }]) });
  await p.keep.load(); await p.rest();
  p.tap('map');
  p.maps[0].ask('mode', { folder: 'f1', device: 'here', mode: 'same' });
  assert.deepEqual(sets(p), [{ id: 'f1', device: 'here', want: 'on' }]);
  assert.ok(!p.maps[0].s.sure);
});

// The note itself, as know.js has it: what is shown, and what closing it does.
function notes() {
  const K = { ...require('../ui/know.js'), up: null, all: [], shown: () => K.up ? K.up.says : '', away() { K.up = null; }, put(says, color, press, folder, seen) { K.up = { says, press, seen }; K.all.push(says); } };
  global.PortalKnow = K;
  return K;
}
const later = () => new Promise(r => setTimeout(r, 700));
test('a folder that landed while the page was closed is told until he has seen it, and then no more', async () => {
  const K = notes(), p = page({ folders: [kept({ landed: { from: 'a', at_ms: 5 } })], map: map([]) });
  await p.keep.load(); await later();
  assert.equal(K.shown(), 'Art is now here too');
  assert.deepEqual(K.up.press.map(x => x[0]), ['Move it', 'Not on this one']);
  assert.match(p.keep.html(), /New here\. 9 files/);
  assert.ok(!p.said.some(s => s[0] === 'folder_seen'), 'showing it is not seeing it');
  K.up.seen(); K.away();
  assert.deepEqual(p.said.filter(s => s[0] === 'folder_seen').map(s => s[1]), [{ id: 'f1' }]);
  // An answer that was on its way already says it once more.
  await p.keep.load(); await later();
  assert.deepEqual(K.all, ['Art is now here too']);
  delete global.PortalKnow;
});
test('another note is not covered, and several folders are one note', async () => {
  const K = notes(), p = page({ folders: [kept({ landed: { from: 'a', at_ms: 5 } }), kept({ id: 'f2', name: 'Songs', landed: { from: 'a', at_ms: 6 } })], map: map([]) });
  K.up = { says: 'Desk was added' };
  await p.keep.load(); await later();
  assert.equal(K.shown(), 'Desk was added');
  K.away();
  await p.keep.load(); await later();
  assert.equal(K.shown(), 'Art and Songs are now here too');
  delete global.PortalKnow;
});
test('the dot counts what waits for his tap, also folders that ask before they come', async () => {
  const p = page({ folders: [kept(), kept({ id: 'f2', receives: true, asked: true })], offers: [{ id: 'o1', name: 'Big', why: 'files_there', files: 1, bytes: 1 }], map: map([]) });
  await p.keep.load();
  assert.equal(p.keep.count(), 2);
});
test('taken off here and back by Undo it is as it was: one that only received only receives', async () => {
  for (const [receives, back] of [[true, 'receive'], [false, 'on']]) {
    const K = notes(), p = page({ folders: [kept({ receives, landed: { from: 'a', at_ms: 5 } })], map: map([]) });
    await p.keep.load(); await later();
    K.up.press[1][1]();
    await p.rest();
    p.tap('undo');
    await p.rest();
    assert.deepEqual(sets(p).map(s => s.want), ['off', back]);
    delete global.PortalKnow;
  }
});
test('switched on again, here or from another device, where it only received: it asks, with both answers', async () => {
  const p = page({ folders: [kept({ receives: true, asked: true, extra: 2 })], map: map([]) });
  await p.keep.load();
  assert.match(p.keep.html(), /Shall it take part again\?/);
  p.tap('open', 'f1');
  assert.match(p.box.innerHTML, /2 files are only here/);
  assert.match(p.box.innerHTML, /deleted elsewhere is deleted here too/);
  p.tap('careful'); await p.rest();
  assert.deepEqual(sets(p), [{ id: 'f1', device: 'here', want: 'receive' }]);
  p.tap('receive', 'go'); await p.rest();
  assert.deepEqual(p.said.filter(s => s[0] === 'folder_receive').map(s => s[1]), [{ id: 'f1', on: false }]);
});
test('the map leads to what waits on this device, and to a folder that only asks', async () => {
  const on = [{ device: 'here', how: '', now: 'asks', want: 'on', waits: true, files: 0, behind: 0 }];
  const p = page({ folders: [], offers: [{ id: 'f1', name: 'Art', why: 'files_there', files: 1, bytes: 1 }], map: map(on) });
  await p.keep.load(); await p.rest();
  p.tap('map');
  const M = global.PortalMap, s = { ...p.maps[0].s, pick: { folder: 'f1' } };
  assert.match(M.foot(s), /asks you something on this phone\..*data-pm="go" data-a="f1">Show me</);
  p.maps[0].ask('go', { folder: 'f1' });
  assert.equal(p.box.dataset.k, 'offer');
});
test('a folder that is being moved says so, and offers nothing that cannot be done meanwhile', async () => {
  const p = page({ folders: [kept({ path: '/x/Art', paused: true, moves: true, now: { is: 'paused' } })], map: map([{ device: 'here', how: 'same', now: 'paused', want: 'on', files: 9, behind: 0 }]) });
  await p.keep.load(); await p.rest();
  assert.match(p.keep.html(), /Being moved/);
  p.tap('open', 'f1');
  assert.ok(!/data-fo="(pause|shift)"/.test(p.box.innerHTML));
  p.tap('close'); p.tap('map');
  assert.match(global.PortalMap.foot({ ...p.maps[0].s, pick: { folder: 'f1' } }), /is being moved on this phone/);
  // At rest the sheet has the button for it.
  p.state.folders = [kept({ path: '/x/Art' })];
  await p.keep.load();
  p.tap('close'); p.tap('open', 'f1');
  assert.match(p.box.innerHTML, /data-fo="shift"/);
});
