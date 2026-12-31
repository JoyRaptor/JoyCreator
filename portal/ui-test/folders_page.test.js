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
