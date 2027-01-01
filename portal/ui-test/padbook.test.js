// node --test portal/ui-test
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const B = require('../ui/padbook.js');

const clean = o => JSON.parse(JSON.stringify(o));

test('every ready pad and shape survives the way to the engine and back', () => {
  const all = Object.keys(B.READY).map(B.ready).concat(B.SHAPES.map(([name, f]) => ({ name, programs: ['x'], sites: [], title: [], tabs: null, look: {}, parts: f() })));
  for (const d of all) {
    const sent = B.toPad(d), again = B.fromPad(clean(sent));
    assert.deepStrictEqual(clean(B.toPad(again)), clean(sent), d.name);
    assert.strictEqual(again.parts.length, d.parts.length);
  }
});

test('what is sent keeps to the contract: names, places, limits', () => {
  // The names portal/crates/engine/src/keys.rs knows, apart from letters, digits, f1 to f24 and numpad0 to 9.
  const names = new Set(('enter escape backspace tab space minus equals leftbracket rightbracket backslash semicolon quote backquote comma period slash capslock '
    + 'printscreen scrolllock pause insert home pageup delete end pagedown right left down up numlock divide multiply subtract add decimal menu '
    + 'ctrl shift alt win rightctrl rightshift rightalt rightwin').split(' '));
  const ok = k => names.has(k) || /^[a-z0-9]$/.test(k) || /^f([1-9]|1\d|2[0-4])$/.test(k) || /^numpad\d$/.test(k);
  for (const row of Object.values(B.BOARD).flat()) for (const k of row) {
    const s = B.toStep(k);
    assert.ok(s.media ? ['play', 'next', 'prev', 'mute', 'louder', 'quieter'].includes(s.media) : ok(s.keys), k);
  }
  for (const m of B.MODS) assert.ok(ok(B.toStep(m).keys), m);
  for (const key in B.READY) {
    const d = B.toPad(B.ready(key));
    // A pad for older devices keeps to the smaller limits (CONTRACT.md, Pads).
    const long = d.format === 3;
    assert.ok(JSON.stringify(d).length < (long ? 60000 : 16000) && d.parts.length <= (long ? 160 : 48) && (d.tabs || []).length <= 8, key);
    assert.ok(Object.keys(d.own || {}).length <= 80);
    for (const p of d.parts) {
      for (const k of ['x', 'y', 'w', 'h']) assert.ok(p[k] >= 0 && p[k] <= 1);
      assert.ok(p.x + p.w <= 1.001 && p.y + p.h <= 1.001, `${key} ${p.label} is off the pad`);
      if (p.wide) assert.ok(p.wide.x >= 0 && p.wide.y >= 0 && p.wide.x + p.wide.w <= 1.001 && p.wide.y + p.wide.h <= 1.001, `${key} ${p.label} is off the wide pad`);
      assert.ok((p.items || []).length <= (long ? 32 : 6) && Object.keys(p.own || {}).length <= 20 && (p.items || []).every(i => !i || (i.steps || []).length <= 8));
      const lists = [p.steps, p.onHold, p.onDouble, p.up, p.down, p.left, p.right, p.shifted && p.shifted.steps, ...(p.items || []).map(i => i && i.steps)].filter(Boolean);
      for (const s of lists.flat()) for (const k of (s.keys || '').split('+').filter(Boolean)) assert.ok(ok(k), `${key}: ${k}`);
      assert.ok([p.onHold, p.repeat, p.stays].filter(Boolean).length <= 1 && !(p.onDouble && (p.repeat || p.stays)));
      assert.ok(p.tab == null || p.tab < d.tabs.length);
    }
  }
});

test('a dial keeps its shape and its color together', () => {
  const p = { t: 'dial', x: 0, y: 0, w: .4, h: .4, s: [], up: [']'], look: { color: 'ocean', style: 'knurl' } };
  const o = B.toPad({ name: 'a', parts: [p] }).parts[0];
  assert.deepStrictEqual(o.look, { color: 'ocean', style: 'knurl', shape: 'dial' });
  const back = B.fromPad({ name: 'a', parts: [o] }).parts[0];
  assert.strictEqual(back.t, 'dial');
  assert.deepStrictEqual(back.look, { color: 'ocean', style: 'knurl' });
});

test('steps other than keys, and fields not drawn yet, are never lost', () => {
  const part = { kind: 'key', x: 0, y: 0, w: .2, h: .2, steps: [{ text: 'a:b\nc' }, { wheel: -3 }, { pause: 200 }, { hold: 'shift' }, { media: 'prev' }], turns: [{ steps: [{ keys: 'a' }], label: 'One' }], times: 3, every: 100,
    shifted: [{ by: 's1', steps: [{ keys: 'b' }] }, { by: 's2', steps: [{ keys: 'c' }] }] };
  assert.deepStrictEqual(clean(B.toPad(B.fromPad({ name: 'a', parts: [part] })).parts[0]), part);
  assert.strictEqual(B.fromPad({ name: 'a', parts: [{ ...part, kind: 'something new' }] }), null);
});

test('the pad follows the site before the browser, and the program by its file name', () => {
  const yt = B.ready('youtube'), kr = B.ready('krita'), web = { name: 'Browser', programs: ['chrome'], sites: [], title: [], parts: [] };
  assert.strictEqual(B.match([web, yt, kr], 'chrome.exe', 'A song - YouTube - Google Chrome'), yt);
  assert.strictEqual(B.match([web, yt, kr], 'chrome.exe', 'News'), web);
  assert.strictEqual(B.match([web, yt, kr], 'Krita.exe', 'x'), kr);
  assert.strictEqual(B.match([web, yt, kr], 'explorer.exe', 'Downloads'), null);
});

test('the parts of a controller lie apart and stay on the canvas, and its codes never reach the engine', () => {
  const codes = 'up down left right start back ls rs lb rb a b x y lt rt'.split(' '), parts = codes.map(c => B.hardPart(c));
  parts.forEach((p, i) => {
    assert.ok(p.x >= 0 && p.y >= 0 && p.x + p.w <= 1 && p.y + p.h <= 1, codes[i]);
    parts.slice(0, i).forEach((q, j) => assert.ok(p.x >= q.x + q.w || q.x >= p.x + p.w || p.y >= q.y + q.h || q.y >= p.y + p.h, `${codes[i]} on ${codes[j]}`));
  });
  assert.strictEqual(B.hardName('playstation', 'lt'), 'L2');
  assert.ok(!/"code"|"controller"/.test(JSON.stringify(B.toPad({ name: 'x', programs: [B.HARDWARE], parts, controller: { id: 'k' } }))));
});

test('times, turns and conditions go to the engine and come back, without empty ones', () => {
  const d = { name: 'x', programs: ['krita'], sites: [], title: [], look: {}, tabs: ['One', 'Two'], parts: [{ t: 'btn', x: 0, y: 0, w: .3, h: .2, s: ['b'], times: 5, every: 50, turns: [{ s: ['e'] }, { s: [] }], when: [{ is: 'tab', value: 'Two', s: ['ctrl+z'] }, { is: 'program', value: 'krita', s: [] }] }] };
  const o = B.toPad(d).parts[0];
  assert.deepStrictEqual([o.times, o.every, o.turns, o.turnsBack, o.when], [5, 50, [{ steps: [{ keys: 'e' }] }], true, [{ is: 'tab', value: 'Two', steps: [{ keys: 'ctrl+z' }] }]]);
  assert.deepStrictEqual(clean(B.toPad(B.fromPad(clean(B.toPad(d))))), clean(B.toPad(d)));
});

test('a touchpad and a mouse button come back as what they are, and so does every ready pad', () => {
  for (const key of Object.keys(B.READY)) {
    const d = B.ready(key), back = B.fromPad(clean(B.toPad(d)));
    assert.deepStrictEqual(back.parts.map(p => p.t), d.parts.map(p => p.t), key);
    assert.deepStrictEqual(back.parts.map(p => (p.look || {}).shape), d.parts.map(p => (p.look || {}).shape), key);
  }
  const o = B.toPad(B.ready('touchpad')).parts;
  assert.deepStrictEqual(o.map(p => [p.kind, p.look, p.mouse || p.button]), [['stick', 'touch', true], ['turn', 'mouse', 'left'], ['turn', 'mouse', 'middle'], ['turn', 'mouse', 'right']]);
});

test('sideways a pad opens in two halves, nothing over anything, and one that cannot be cut stays whole', () => {
  // Only pages without a wide layout of their own are cut in two.
  for (const k of ['krita', 'blender']) for (const tab of [0, 1, 2]) {
    const L = B.ready(k).parts.filter(p => (p.tab == null || p.tab === tab) && p.only !== 'wide'), lay = B.sideways(L);
    if (L.every(p => p.wide || p.only === 'tall')) continue;
    assert.ok(lay, `${k} ${tab}`);
    const R = L.map(p => ({ ...lay(p), corner: (p.look || {}).shape === 'corner' }));
    for (const r of R) assert.ok(r.x >= 0 && r.y >= -.01 && r.x + r.w <= 1.001 && r.y + r.h <= 1.02, `${k} ${tab} inside`);
    R.forEach((a, i) => R.slice(i + 1).forEach(b => a.corner || b.corner || assert.ok(a.x + a.w <= b.x + .001 || b.x + b.w <= a.x + .001 || a.y + a.h <= b.y + .001 || b.y + b.h <= a.y + .001, `${k} ${tab} apart`)));
  }
  assert.strictEqual(B.sideways(B.ready('touchpad').parts), null);
  assert.strictEqual(B.sideways([]), null);
});

test('a ready pad he only pressed takes the newest layout; one he changed stays his', () => {
  for (const k of Object.keys(B.READY)) assert.ok(B.MADE[k].split(' ').includes(B.print(B.ready(k))), `add the print of ${k}: ${B.print(B.ready(k))}`);
  const engine = d => ({ ...B.fromPad(clean(B.toPad(d))), id: 'k1', version: 3 }), old = B.ready('blender');
  old.parts = old.parts.filter(p => !(p.look && p.look.shape === 'corner'));
  const was = B.MADE.blender;
  B.MADE.blender += ' ' + B.print(old);
  try {
    const n = B.renew(engine(old), 'blender');
    assert.deepStrictEqual([n.id, n.version, n.stale, n.parts.length], ['k1', 3, 1, B.ready('blender').parts.length]);
    const his = engine(old);
    his.parts[0].x += .05;
    assert.strictEqual(B.renew(his, 'blender'), null);
    assert.strictEqual(B.renew(engine(B.ready('blender')), 'blender'), null);
  } finally { B.MADE.blender = was; }
});

test('a number stays a number', () => {
  const d = { name: 'x', programs: ['krita'], sites: [], title: [], look: {}, parts: [{ t: 'dial', x: 0, y: 0, w: .4, h: .34, s: [] }, { t: 'num', x: .1, y: .1, w: .2, h: .1, s: [] }] };
  assert.deepStrictEqual(B.fromPad(clean(B.toPad(d))).parts.map(p => p.t), ['dial', 'num']);
});

// ---------- one pad for each ready one, however often it is saved
// The engine's own rules for an id: the same pad again changes nothing, another one is refused, a deleted one too.
function engine() {
  const all = new Map(), gone = new Set();
  let made = 0;
  return { all, gone, save: async p => {
    const id = p.id || 'new' + ++made, old = all.get(id), plain = JSON.stringify({ ...p, id: 0, version: 0 });
    if (old || gone.has(id)) {
      if (old && old.plain === plain) return old.pad;
      if (gone.has(id) || p.version !== old.pad.version) throw Object.assign(new Error('This pad was changed on Phone.'), gone.has(id) ? {} : { pad: old.pad });
    }
    const pad = { ...JSON.parse(JSON.stringify(p)), id, version: 1 };
    all.set(id, { pad, plain });
    return pad;
  } };
}
test('a ready pad saved ten times, by a dial that was still turning, is one pad', async () => {
  const e = engine();
  for (let i = 0; i < 10; i++) await B.saveReady(B.ready('krita'), e.save);
  assert.equal(e.all.size, 1);
  assert.match([...e.all.keys()][0], /^[0-9a-f]{32}$/);
});
test('each ready pad has its own id, the same on every device', () => {
  const ids = Object.keys(B.READY).flatMap(k => [0, 1, 2].map(n => B.readyId(k, n)));
  assert.equal(new Set(ids).size, ids.length);
  assert.equal(B.readyId('krita'), B.readyId('krita'));
});
test('one he deleted comes back as a new one, and one he changed is never written over', async () => {
  const e = engine(), first = await B.saveReady(B.ready('krita'), e.save);
  e.all.delete(first.id); e.gone.add(first.id);
  assert.notEqual((await B.saveReady(B.ready('krita'), e.save)).id, first.id);
  const f = engine(), his = { ...B.ready('vlc'), name: 'Mine' };
  await B.saveReady(his, f.save);
  await assert.rejects(B.saveReady(B.ready('vlc'), f.save), x => x.pad.name === 'Mine');
  assert.equal(f.all.size, 1);
});
test('another failure is told and tried no second time', async () => {
  let n = 0;
  await assert.rejects(B.saveReady(B.ready('vlc'), async () => { n++; throw new Error('The pad could not be saved.'); }), /could not be saved/);
  assert.equal(n, 1);
});
test('his pad for a program stands for the ready one', () => {
  const r = B.ready('krita');
  assert.equal(B.standsFor([{ ...r, id: 'a' }, { ...B.ready('vlc'), id: 'b' }], r).length, 1);
  assert.equal(B.standsFor([{ ...B.ready('youtube'), id: 'y' }], B.ready('youtube')).length, 1);
  assert.equal(B.standsFor([], r).length, 0);
});

test('the search key is the page\'s own: it is kept with the pad and holds no steps', () => {
  const pad = B.toPad(B.ready('youtube')), key = pad.parts.filter(p => p.own && p.own.does === 'search');
  assert.strictEqual(key.length, 1); assert.deepStrictEqual(key[0].steps, []);
  assert.strictEqual(B.fromPad(JSON.parse(JSON.stringify(pad))).parts.filter(p => p.does === 'search').length, 1);
});

test('the words of a search stay within 400 bytes, and no letter is cut in two', () => {
  assert.strictEqual(B.short('  Garfield '), 'Garfield');
  const s = B.short('\u{1F431}'.repeat(150)); assert.strictEqual(new TextEncoder().encode(s).length, 400); assert.ok(!s.includes('\uFFFD'));
});

test('a key that came with a ready pad needs no word, and one from elsewhere does', () => {
  const eraser = B.fromPad(clean(B.toPad(B.ready('krita')))).parts.find(p => p.s2 && p.s2[0] === 'delete');
  assert.ok(B.ours('krita', eraser));
  assert.ok(B.ours('krita', { ...eraser, say: ['Press E', 'shifted: Press Delete'] }));
  assert.ok(!B.ours('krita', { ...eraser, s: ['alt+f4'] }));
  assert.ok(!B.ours('krita', { ...eraser, hold: ['ctrl+w'] }));
  assert.ok(!B.ours('', eraser));
  assert.ok(!B.ours('zbrush', eraser));
});
