// node --test portal/ui-test
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const R = require('../windows/ui/explorer.js');
const kinds = JSON.parse(fs.readFileSync(path.join(__dirname, '../ui/kinds.json'), 'utf8')).kinds;

test('every kind has the name the shared table gives it', () => {
  assert.deepStrictEqual(R.NAMES, Object.fromEntries(kinds.map(k => [k.kind, k.name])));
});

test('as in Windows: one disk moves, another copies, and the keys decide', () => {
  assert.strictEqual(R.how(['C:\\a\\b.png'], 'C:\\c'), 'move');
  assert.strictEqual(R.how(['C:\\a\\b.png'], 'd:\\c'), 'copy');
  assert.strictEqual(R.how(['C:\\a\\b.png', 'D:\\x.png'], 'C:\\c'), 'copy');
  assert.strictEqual(R.how(['\\\\nas\\art\\b.png'], '\\\\nas\\films'), 'copy');
  assert.strictEqual(R.how(['C:\\a'], 'C:\\c', { ctrlKey: true }), 'copy');
  assert.strictEqual(R.how(['C:\\a'], 'D:\\c', { shiftKey: true }), 'move');
  assert.strictEqual(R.how(['C:\\a'], 'D:\\c', { altKey: true }), 'link');
});

test('nothing goes into itself, nor to where all of it is already', () => {
  assert.ok(!R.sense(['C:\\Art'], 'C:\\Art', 'copy'));
  assert.ok(!R.sense(['C:\\Art'], 'C:\\Art\\Sea', 'move'));
  assert.ok(R.sense(['C:\\Art'], 'C:\\Art 2', 'move'), 'a neighbour whose name begins the same');
  assert.ok(!R.sense(['C:\\Art\\a.png'], 'c:\\art\\', 'move'));
  assert.ok(R.sense(['C:\\Art\\a.png'], 'C:\\Art', 'copy'));
  assert.ok(R.sense(['C:\\Art\\a.png', 'C:\\b.png'], 'C:\\Art', 'move'));
  assert.ok(!R.sense([], 'C:\\Art', 'move'));
});

test('a name is shown without its ending and never loses it', () => {
  assert.deepStrictEqual(R.parts({ name: 'Joy at sea.joybrush.png', kind: 'layers' }), ['Joy at sea', '.joybrush.png']);
  assert.deepStrictEqual(R.parts({ name: 'Version 1.2.pdf', kind: 'pdf' }), ['Version 1.2', '.pdf']);
  assert.deepStrictEqual(R.parts({ name: 'mystery.xyz', kind: 'other' }), ['mystery.xyz', '']);
  assert.deepStrictEqual(R.parts({ name: 'Trip 1.5', dir: true, kind: 'folder' }), ['Trip 1.5', '']);
  assert.deepStrictEqual(R.parts({ name: '.env', kind: 'text' }), ['.env', '']);
});

test('rows run from edge to edge, hold everything once and in order', () => {
  for (const [W, H] of [[330, 110], [580, 132], [1100, 170]]) for (const n of [0, 1, 2, 7, 40]) {
    const l = Array.from({ length: n }, (_, i) => R.shape({ ratio: [1.6, .7, 3.9, 1, .2][i % 5] })), out = R.rows(l, W, H, 12);
    assert.strictEqual(out.reduce((s, r) => s + r.w.length, 0), n);
    let at = 0; out.forEach((r, i) => {
      assert.strictEqual(r.n, at); at += r.w.length; const w = r.w.reduce((a, b) => a + b, 0) + 12 * (r.w.length - 1);
      assert.ok(w <= W + .01 && r.h <= H * 1.7 + .01); if (i < out.length - 1 && r.h < H * 1.69) assert.ok(Math.abs(w - W) < .01);
    });
  }
});

test('a finished job says what went, what kept both, and what did not go', () => {
  const j = { what: 'move', to: 'D:\\Art\\Sea', state: 'done', first: 'Tide.png' };
  assert.strictEqual(R.ended({ ...j, count: 1 }), 'Tide.png is in Sea now.');
  assert.strictEqual(R.ended({ ...j, count: 3, what: 'copy' }), '3 are also in Sea now.');
  assert.match(R.ended({ ...j, count: 1, kept_both: ['Tide (2).png'] }), /both are kept/);
  assert.match(R.ended({ ...j, count: 2, failed: [{ path: 'x', why: 'It is open in another program' }] }), /One did not go: It is open in another program\.$/);
  assert.strictEqual(R.ended({ ...j, count: 0, state: 'failed', failed: [{ why: 'The disk is full' }] }), 'The disk is full.');
  assert.strictEqual(R.ended({ ...j, count: 0, state: 'stopped' }), 'Stopped. Nothing was changed.');
});

test('days and lengths in plain words', () => {
  const now = new Date(2026, 11, 30, 15, 0).getTime();
  assert.strictEqual(R.when(now - 30e3, now), 'just now');
  assert.strictEqual(R.when(new Date(2026, 11, 30, 9).getTime(), now), 'today');
  assert.strictEqual(R.when(new Date(2026, 11, 29, 23, 59).getTime(), now), 'yesterday');
  assert.strictEqual(R.when(new Date(2025, 5, 3).getTime(), now), 'June 3, 2025');
  assert.strictEqual(R.length(3723e3), '1:02:03');
});

test('files that hardly ever have a picture are known, so that their rows stay low', () => {
  const R_ = R.rules || R;
  for (const kind of ['text', 'code', 'table', 'packed', 'letters', 'other']) assert.ok(R_.plain({ kind }), kind);
  for (const kind of ['picture', 'video', 'pdf', 'layers', 'music']) assert.ok(!R_.plain({ kind }), kind);
  assert.ok(!R_.plain({ kind: 'other', ratio: 1.5 }));
  assert.ok(R_.shape({ kind: 'text' }) < R_.shape({ kind: 'picture' }));
});

test('on the phone: its storage and a card are two disks, and names get the slash of their device', () => {
  const P = '/storage/emulated/0';
  assert.strictEqual(R.how([`${P}/DCIM/a.jpg`], `${P}/Joy`), 'move');
  assert.strictEqual(R.how([`${P}/DCIM/a.jpg`], '/storage/1A2B-3C4D/Joy'), 'copy');
  assert.strictEqual(R.join(`${P}/Joy`, 'Sea'), `${P}/Joy/Sea`);
  assert.strictEqual(R.join('D:\\Art\\', 'Sea'), 'D:\\Art\\Sea');
  assert.ok(!R.sense([`${P}/Joy`], `${P}/Joy/Sea`, 'move'));
});

test('the same path on two devices is two things', () => {
  const a = { path: 'D:\\Art\\a.png' }, b = { ...a, dev: 'pc' };
  assert.notStrictEqual(R.key(a), R.key(b));
  assert.deepStrictEqual([R.loc(a), R.loc(b)], [a.path, { device: 'pc', path: a.path }]);
  assert.deepStrictEqual([R.bare(R.loc(a)), R.bare(R.loc(b))], [a.path, a.path]);
});

test('a job to a folder on another device names the folder', () => {
  assert.strictEqual(R.ended({ what: 'copy', to: { device: 'pc', path: 'D:\\Art\\Sea' }, state: 'done', count: 1, first: 'Tide' }).includes('Sea'), true);
});

test('into a folder of another device: what it can take, and a move only where this one can', () => {
  const mine = [{ path: '/a' }], theirs = [{ path: 'D:\\a', dev: 'pc' }], all = ['move', 'copy', 'bin'];
  assert.ok(R.may(mine, ['copy'], all, 'copy'));
  assert.ok(R.may(mine, ['copy'], all, 'move'));
  assert.ok(!R.may(mine, ['copy'], ['copy'], 'move') && !R.may(mine, ['copy'], ['copy', 'move'], 'move'), 'the original has to go into the bin here');
  assert.ok(!R.may(mine, [], all, 'copy'));
  assert.ok(!R.may(theirs, all, all, 'copy'), 'from another device never into a chosen folder');
  assert.ok(!R.may([], ['copy'], all, 'copy'));
});

test('a full path is looked for under the folders a device shares', () => {
  assert.deepStrictEqual(R.shared('D:\\Art\\Sea\\Deep.png', ['Art', 'Films']), ['Art/Sea/Deep.png']);
  assert.deepStrictEqual(R.shared('D:\\art\\Art\\x.png', ['Art']), ['Art/Art/x.png', 'Art/x.png']);
  assert.deepStrictEqual(R.shared('C:\\Secret\\x.png', ['Art']), []);
});

test('taking back says what it will do and what it did', () => {
  assert.deepStrictEqual(R.undoes({ what: 'copy', count: 1 }, 'Tide.png'), { did: 'The copy of Tide.png is removed.' });
  assert.strictEqual(R.undoes({ what: 'copy', count: 3 }, 'Tide.png').put, undefined);
  assert.deepStrictEqual(R.undoes({ what: 'move', count: 1 }, 'Tide.png'), { did: 'Tide.png is back where it was.' });
  assert.deepStrictEqual(R.undoes({ what: 'link', count: 1 }, 'Tide.png'), {});
});

test('a file of another device comes into a chosen folder only where both can', () => {
  const l = [{ dev: 'pc', path: 'C:\\a' }], out = ['copy', 'copy_out', 'move_out'];
  assert.ok(R.brings(l, ['fetch'], out, 'copy')); assert.ok(R.brings(l, ['fetch'], out, 'move'));
  assert.ok(!R.brings(l, ['fetch'], ['copy', 'copy_out'], 'move')); assert.ok(!R.brings(l, ['move'], out, 'copy'));
  assert.ok(!R.brings([...l, { dev: 'tab', path: 'b' }], ['fetch'], out, 'copy')); assert.ok(!R.brings([{ path: 'a' }], ['fetch'], out, 'copy'));
});
test('what was cut off is said as it is', () => {
  const u = { first: 'Rain.jpg', count: 1, to: { device: 'pc', path: 'C:\\Pictures' } };
  assert.strictEqual(R.cutoff({ ...u, what: 'copy' }, 'Laptop'), 'Rain.jpg was cut off on the way to Pictures on Laptop. Nothing was changed.');
  assert.match(R.cutoff({ ...u, what: 'move', count: 3, undo: 'x', to: '/a/Camera' }, ''), /^Rain\.jpg and 2 more were cut off on the way to Camera\.$/);
});
test('what left Recently deleted by itself, and when the rest will', () => {
  assert.strictEqual(R.emptied({ old: { count: 2, bytes: 3e9 }, room: { count: 1, bytes: 2e9 } }), 'Recently deleted cleared 2 old files (3.0 GB) and 1 file to make room (2.0 GB).');
  assert.strictEqual(R.emptied({}), ''); assert.strictEqual(R.left(864e5, 0), '1 day left'); assert.strictEqual(R.left(0, 5), 'goes today'); assert.strictEqual(R.left(864e5 * 3.2, 0), '4 days left');
});
test('things gathered from several places go in one deed', () => {
  const l = [{ path: '/a/1.jpg' }, { path: '/b/2.jpg' }, { dev: 'pc', path: 'C:\\x\\3.jpg' }];
  assert.deepStrictEqual(R.groups(l).map(g => g.length), [2, 1]);
  assert.deepStrictEqual(R.absent(l, '/a', 'here').map(f => f.path), ['/b/2.jpg', 'C:\\x\\3.jpg']);
  const d = R.joined([{ what: 'move', state: 'done', count: 2, undo: 'a', failed: [] }, { what: 'move', state: 'failed', count: 0, failed: [{ why: 'x' }] }, { what: 'move', state: 'done', count: 1, undo: 'b' }]);
  assert.strictEqual(d.count, 3); assert.strictEqual(d.state, 'done'); assert.deepStrictEqual(d.undo, ['a', 'b']); assert.strictEqual(d.failed.length, 1);
  assert.strictEqual(R.joined([{ state: 'done', count: 1, undo: 'a' }]).undo, 'a');
});
test('a cut job that goes on brings its own step back, and a no for now may be asked again', () => {
  const d = R.joined([{ state: 'done', count: 2, undo: 'a' }, { state: 'failed', count: 1, undo: 'b', again: 'b1' }]);
  assert.deepStrictEqual(d.cuts.map(c => [c.id, c.undo]), [['b1', 'b']]);
  assert.deepStrictEqual(R.kept(d.undo, d.cuts), ['a']); assert.deepStrictEqual(R.kept('b', d.cuts), []); assert.deepStrictEqual(R.kept(undefined, d.cuts), []);
  assert.ok(R.later('That device cannot be reached right now.')); assert.ok(!R.later('That cannot be carried on any more'));
});
test('a folder that came in at once is one thing among the newest, his own files are not', () => {
  const l = []; for (let i = 0; i < 40; i++) l.push({ path: `/Holiday/${i}.jpg`, at: 1e9 - i * 900 }); l.splice(5, 0, { path: '/Camera/mine.jpg', at: 1e9 - 4000 });
  for (let i = 0; i < 8; i++) l.push({ path: `/Camera/${i}.jpg`, at: 9e8 - i * 1000 });
  const b = R.bunched(l); assert.strictEqual(b.length, 10); assert.strictEqual(b[0].count, 40); assert.strictEqual(b[0].go, '/Holiday'); assert.strictEqual(b[1].path, '/Camera/mine.jpg');
  const slow = Array.from({ length: 30 }, (_, i) => ({ path: `/Camera/${i}.jpg`, at: 1e9 - i * 36e5 })); assert.strictEqual(R.bunched(slow).length, 30);
});
test('a device name breaks only where a word ends', () => {
  assert.deepStrictEqual(R.worded('SURFACESTUDIO', 84).l, ['SURFACESTUDIO']); assert.ok(R.worded('SURFACESTUDIO', 84).stretch < 80);
  assert.deepStrictEqual(R.worded('GUN-SAMSUNG', 84).l, ['GUN-', 'SAMSUNG']); assert.strictEqual(R.worded('GUN-SAMSUNG', 84).stretch, 0);
  assert.deepStrictEqual(R.worded('JoyRoom', 84).l, ['Joy', 'Room']);
});

test('files go to another app only where every device they lie on says so, and no folder among them', () => {
  const cans = { here: ['move', 'share'], a: ['copy', 'share'], b: ['copy', 'share'], old: ['copy'] }, f = (dev, dir) => ({ dev, dir, path: '/x' });
  assert.ok(R.shares([f()], cans)); assert.ok(R.shares([f('a'), f('a')], cans)); assert.ok(R.shares([f(), f('a')], cans), 'from here and one other device');
  assert.ok(!R.shares([f('a'), f('b')], cans), 'two other devices'); assert.ok(!R.shares([f(), f(undefined, true)], cans)); assert.ok(!R.shares([f('old')], cans)); assert.ok(!R.shares([], cans));
  assert.ok(!R.shares([f()], { here: ['move', 'copy', 'bin'] }), 'Windows has no such sheet'); assert.ok(!R.shares([f('a')], { ...cans, here: ['move'] }));
});

test('nothing was shared: it says so, and why', () => {
  assert.strictEqual(R.unshared({ failed: [{ path: 'C:\\a\\Sea.jpg', why: 'That device cannot be reached right now.' }] }), 'Nothing was shared. That device cannot be reached right now.');
  assert.strictEqual(R.unshared({ failed: [{ path: 'C:\\a\\Sea.jpg', why: 'That is no longer there' }] }), 'Nothing was shared. Sea.jpg: That is no longer there.');
  assert.strictEqual(R.unshared({ failed: [{ path: '', why: 'Not everything arrived, so nothing was shared' }] }), 'Not everything arrived, so nothing was shared.');
  assert.strictEqual(R.unshared({}), 'Not everything arrived, so nothing was shared.');
});

test('a name without room keeps what tells it from its neighbours', () => {
  const m = (n, r) => R.middle(n, r * 7, () => 7), shot = t => `Screenshot_20261231-${t}_Joy Portal`;
  assert.strictEqual(m('IMG_2031', 8), 'IMG_2031');
  for (const r of [7, 9, 12, 14, 20, 26, 40]) {
    assert.notStrictEqual(m(shot('235959'), r), m(shot('235812'), r), `two screenshots, ${r} letters`);
    for (const n of [shot('235959'), 'audio_1767250713618', 'Grandmas birthday song final mix', '2026 summer trip to the lake house']) assert.ok([...m(n, r)].length <= r, `${n} in ${r}`);
  }
  assert.match(m(shot('235959'), 26), /^Scre.*235959_Joy Portal$/); assert.match(m('audio_1767250713618', 12), /^au.*713618$/);
  assert.match(m('Grandmas birthday song final mix', 20), /^Grandmas.*final mix$/);
  assert.match(m('2026 summer trip to the lake house', 20), /^2026.*house$/, 'a year at the front is no number to end at');
});

test('a tile without a name does not stop the list, and a folder tile has its name', () => {
  assert.equal(R.middle(undefined, 100, () => 8), '');
  const src = fs.readFileSync(path.join(__dirname, '../windows/ui/explorer.js'), 'utf8');
  assert.match(src.slice(src.indexOf('    bunch(f) {'), src.indexOf('    ring(t) {')), /t\.stem = /);
});

test('a device that does not answer at this moment is not an older one, and its folder has not gone', () => {
  for (const w of ['That device cannot be reached right now.', 'That device is busy. Try again in a moment.', 'GUN does not answer right now.']) assert.ok(R.soon(w), w);
  for (const w of ['The Joy Portal on that device is too old for this.', 'That device does not count this one as yours.', 'That folder is no longer there', '', undefined]) assert.ok(!R.soon(w), String(w));
});

test('a folder of another device that is shown follows what happens there, and only then', () => {
  const src = fs.readFileSync(path.join(__dirname, '../windows/ui/explorer.js'), 'utf8'), body = src.slice(src.indexOf('    async peek() {'), src.indexOf('    keep() {'));
  const peek = new Function('document', `return ({${body.trim()}}).peek`), asked = [];
  const page = o => ({ at: 'pc', path: 'C:/x', print: 'a', q: null, turn: 1, loads: 0, under: new Map(), $grid: { clientWidth: 300 }, opens: () => true, load() { this.loads++; }, branches() {}, call(n, a) { asked.push([n, a.path]); return Promise.resolve({ print: this.there || 'a' }); }, ...o });
  const run = async (o, hidden = false) => { const p = page(o); await peek({ hidden }).call(p); return p.loads; };
  return (async () => {
    assert.equal(await run({ there: 'b' }), 1); assert.equal(await run({}), 0); assert.deepEqual(asked[0], ['files_seen', 'C:/x']);
    const n = asked.length;
    for (const o of [{ at: 'here' }, { print: undefined }, { q: 'x' }, { trash: {} }, { air: {} }, { $grid: { clientWidth: 0 } }, { opens: () => false }]) assert.equal(await run({ there: 'b', ...o }), 0);
    assert.equal(await run({ there: 'b' }, true), 0); assert.equal(asked.length, n, 'nobody looks, nobody asks');
    assert.equal(await run({ call: () => Promise.reject(new Error('That device cannot be reached right now.')) }), 0);
    assert.equal(await run({ call: () => Promise.reject(new Error('That is no longer there')) }), 1);
  })();
});

test('what he chose and is gone from this folder no longer counts, what he chose elsewhere does', () => {
  const src = fs.readFileSync(path.join(__dirname, '../windows/ui/explorer.js'), 'utf8'), body = src.slice(src.indexOf('    lost(d) {'), src.indexOf('    // The next ones come before'));
  const lost = new Function('key', 'same', 'up', `return ({${body.trim()}}).lost`)(f => f.dev ? `${f.dev}|${f.path}` : f.path, (a, b) => a === b, p => p.replace(/\/[^/]*$/, ''));
  const run = d => { const l = ['/a/gone', '/a/here', '/b/other'].map(p => ({ dev: 'pc', path: p })).concat({ path: '/a/mine' }); const p = { at: 'pc', path: '/a', folders: [], items: [{ dev: 'pc', path: '/a/here' }], picked: new Map(l.map(f => [f.dev ? `pc|${f.path}` : f.path, f])), only: new Set(), bar() {} }; lost.call(p, d); return [...p.picked.keys()]; };
  assert.deepEqual(run({}), ['pc|/a/here', 'pc|/b/other', '/a/mine']);
  assert.equal(run({ more: true }).length, 4, 'not all of the list is here'); assert.equal(run({ folders_more: true }).length, 4);
});
