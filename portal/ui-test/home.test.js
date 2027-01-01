// node --test portal/ui-test
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const C = require('../ui/colour.js');
const H = require('../ui/home.js');
const R = require('../ui/real.js');

const pc = { id: 'pc', name: 'Laptop', kind: 'computer', mine: true, state: 'online' };
const away = Object.assign({}, pc, { state: 'offline' });
const acts = d => H.actions(d).map(a => a[0]);

test('nothing paired: the connection screen, one main action, back leaves', () => {
  assert.strictEqual(H.landing([], 'room'), 'add');
  const s = Object.assign(H.fresh(), { view: 'add', auto: true, about: { real: true, problem: '' } });
  const html = H.render(s, 'black');
  assert.match(html, />Joy Portal<\/h1>/);
  assert.strictEqual((html.match(/class="hb main/g) || []).length, 1);
  for (const act of ['show', 'scan', 'paste', 'joybot']) assert.match(html, new RegExp(`data-act="${act}"`));
  assert.strictEqual(H.parent(s), 'leave');
  assert.strictEqual(H.parent(Object.assign(s, { ticket: 'x' })), 'connect');
  assert.strictEqual(H.landing([pc], 'add', true), 'room');
});

test('all away: home stays, with what can still be done and no control', () => {
  assert.strictEqual(H.landing([away], 'room'), 'room');
  assert.strictEqual(H.subtitle([away], ''), 'No computer of yours is reachable now');
  assert.strictEqual(H.where(away), 'Not reachable right now');
  assert.deepStrictEqual(acts(away), ['send', 'mine', 'forget']);
});

test('one online: home with everything for it', () => {
  assert.strictEqual(H.landing([pc], 'room'), 'room');
  assert.strictEqual(H.subtitle([pc], 'pc'), '');
  assert.deepStrictEqual(acts(pc), ['control', 'screen', 'type', 'sound', 'send', 'mine', 'forget']);
});

test('his other phones and tablets: their screen opens, and nothing that only a computer has', () => {
  const tab = { ...pc, id: 'tab', name: 'Tablet', kind: 'phone' };
  assert.deepStrictEqual(acts(tab), ['screen', 'send', 'mine', 'forget']);
  for (const x of [{ mine: false }, { state: 'offline' }, { state: 'asleep' }]) assert.deepStrictEqual(acts({ ...tab, ...x }), ['send', 'mine', 'forget']);
  assert.deepStrictEqual(R.computers([pc, tab]).map(d => d.id), ['pc']);
  const rows = H.options('device', { d: tab, devices: [pc, tab], stay: false }).rows.map(r => r.id);
  assert.ok(rows.includes('screen:tab') && !rows.includes('type:tab'));
});

test('the page says to the app what kind of device it opens', () => {
  const src = require('node:fs').readFileSync(require.resolve('../ui/home.js'), 'utf8');
  assert.match(src, /'app_screen', \{ to: id, name: d\.name, kind: d\.kind/);
});

test('the lineup: yours in the middle, what is here beside it, asleep then away at the edges, nobody missing', () => {
  const d = (id, state) => ({ id, name: id, kind: 'computer', mine: true, state });
  const five = [d('away', 'offline'), d('nap', 'asleep'), d('a', 'online'), d('b', 'online'), d('c', 'online')];
  const ids = H.lineup(five, 'b').map(x => x.id);
  assert.strictEqual(ids[2], 'b');
  assert.deepStrictEqual([ids[1], ids[3]].sort(), ['a', 'c']);
  assert.deepStrictEqual([ids[0], ids[4]].sort(), ['away', 'nap']);
  assert.deepStrictEqual(H.lineup([five[0]], '').map(x => x.id), ['away']);
  assert.deepStrictEqual(H.lineup([], ''), []);
});

test('what is seldom done to a device is with Joybot, by its name', () => {
  assert.deepStrictEqual(H.seldom(pc).map(a => a[0]), ['mine', 'forget']);
  assert.ok(H.seldom(pc).every(a => a[1].includes(pc.name)));
  assert.strictEqual(H.short(pc), '');
  // His own computer: a tap looks for it. Anything else can only be sent files, and those wait.
  assert.match(H.short(away), /^Not reachable\. Tap/);
  assert.match(H.short({ ...away, state: 'asleep' }), /^Asleep\. Tap/);
  assert.match(H.short(away, { id: away.id }), /^Looking/);
  assert.match(H.short(away, { id: away.id, missed: true }), /^No answer/);
  assert.match(H.short(away, { id: 'another' }), /Tap/);
  // Just opened: it is being called, so nothing says yet that it is out of reach. What sleeps is said to sleep.
  assert.strictEqual(H.short(away, { any: true }), 'Connecting…');
  assert.strictEqual(H.subtitle([away], '', { any: true }), '');
  assert.match(H.short({ ...away, state: 'asleep' }, { any: true }), /^Asleep/);
  assert.strictEqual(H.short(pc, { any: true }), '');
  for (const x of [{ kind: 'phone' }, { mine: false }]) assert.match(H.short({ ...away, ...x }, { id: away.id }), /Files wait/);
  // it answered, but this phone is not in its list anymore: waiting would never help
  assert.match(H.short({ ...away, stranger: true }), /^Tap to add it again$/);
  assert.match(H.short({ ...away, stranger: true }, { id: away.id }), /Tap to add/);
  assert.strictEqual(H.short({ ...pc, stranger: true }), '');
});

test('one level up: a clip and a folder first, then home; a problem is one line with one button', () => {
  const s = Object.assign(H.fresh(), { devices: [pc] });
  for (const view of ['add', 'omni', 'files', 'fresh']) assert.strictEqual(H.parent(Object.assign(s, { view, real: {} })), 'room');
  assert.strictEqual(H.parent(Object.assign(s, { view: 'omni', real: { reading: 'a' } })), 'closeread');
  assert.strictEqual(H.parent(Object.assign(s, { view: 'files', real: { path: 'Art' } })), 'folderup');
  const html = H.render(Object.assign(s, { view: 'add', about: { real: true, problem: 'No network.' } }), '');
  assert.match(html, /No network\..*data-act="retry"/);
  assert.doesNotMatch(html, /design preview|pretend/i);
});

test('gradients keep their strength in the middle and take the short way round', () => {
  const mid = C.mix('#ff0000', '#00ff00', .5), [, chroma] = C.toLch(C.parse(mid));
  assert.ok(chroma > .15, mid);
  assert.ok(C.toLch(C.parse(C.mix('#ffd200', '#2400ff', .5)))[1] > .1, 'nearly opposite ends stay vivid');
  assert.strictEqual(C.mix('#cc27ff', '#5c43fd', 0), '#cc27ff');
  assert.match(C.words({ stops: ['#ff0000', '#00ff00', '#0000ff'] }), /color:#00ff00;.*linear-gradient\(90deg,.*linear-gradient\(90deg in oklch,#ff0000,#00ff00,#0000ff\)/);
  assert.strictEqual(C.words(undefined), 'color:#f2f0fb');
});

test('a long copy gets smaller type, offers the whole text, and a very long one is shown in parts', () => {
  assert.ok(R.fontFor(10) > R.fontFor(150) && R.fontFor(150) > R.fontFor(5000));
  assert.strictEqual(R.fontFor(5_000_000), 13);
  assert.strictEqual(R.readAll({ chars: 12400 }), '12,400 characters, Read all');
  const devices = [{ id: 'pc', name: 'Laptop', color: { stops: ['#ff0000', '#ffaa00', '#ffff00'] } }];
  const clips = [{ id: 'a', kind: 'text', preview: 'two\nlines', chars: 12400, cut: true, color: devices[0].color, on: ['pc'] }];
  const html = R.omniView({ devices, clips }, 0);
  assert.match(html, /clipcard more/);
  assert.match(html, /12,400 characters/);
  assert.match(html, /two\nlines/);
  assert.match(html, /in oklch,#ff0000,#ffaa00,#ffff00/);
  assert.match(R.waysHtml({ auto: true }), /data-id="open" role="radio" aria-checked="true"/);
  const long = R.omniView({ devices, clips, reading: 'a', full: 'x'.repeat(5_000_000), part: 1 }, 0);
  assert.match(long, /Part 2 of 250/);
  assert.ok(long.length < 30000);
});

test('the limits of pinned clips: what is used said once, his own value always among the choices', () => {
  const l = { pins: 75, megabytes: 1000, days: 0, list: 100, used: { pins: 12, megabytes: 33.6 } }, html = H.limitRows(l);
  assert.strictEqual(H.usedWords(l), '12 pins, 34 MB');
  assert.strictEqual(H.usedWords({ used: { pins: 0, megabytes: 0 } }), 'None yet');
  for (const t of ['value="75" selected', '1 GB', 'Until I unpin it', 'data-limit="list"']) assert.ok(html.includes(t), t);
});

test('copies that go by themselves: a choice only where the phone can, and what is missing is said once it is wanted', () => {
  const show = (alone, more) => R.waysHtml({ auto: false, alone, ...more });
  const can = { on: false, logs: true, overlay: false, connected: false, supported: true, say: 'Missing: "Display over other apps".' };
  assert.doesNotMatch(show(undefined), /By itself/);
  assert.doesNotMatch(show({ ...can, supported: false }), /By itself|Missing/);
  assert.match(show(can), /By itself/);
  assert.doesNotMatch(show(can), /Missing/);
  assert.match(show(can, { wants: true }), /data-id="alone" role="radio" aria-checked="true"[\s\S]*Missing: &quot;Display[\s\S]*Allow it/);
  assert.match(show({ ...can, on: true, overlay: true, say: 'Turn on "Stay connected" for this to work.' }), /Turn it on/);
  assert.doesNotMatch(show({ ...can, logs: false, overlay: true, say: 'Missing: log reading.' }, { wants: true }), /data-act="allow"/);
  assert.doesNotMatch(show({ ...can, on: true, overlay: true, connected: true, say: 'Ready.' }), /Ready|class="cneed"/);
});
test('handing over the keys: the phone and the PC say and draw the same', () => {
  const fs = require('fs'), path = require('path'), part = f => { const s = fs.readFileSync(path.join(__dirname, '..', f), 'utf8').replace(/\r/g, ''), i = s.indexOf('/*KEYS'), j = s.indexOf('/*KEYS END*/'); assert.ok(i >= 0 && j > i, f); return s.slice(i, j); };
  assert.strictEqual(part('ui/home.js'), part('windows/ui/app.js'));
  assert.strictEqual(part('ui/home.css'), part('windows/ui/style.css'));
});

test('Joybot says the same on the phone and the PC when a link drops, and never the same twice in a row', () => {
  const fs = require('node:fs'), path = require('node:path'), G = require('../ui/gag.js');
  const pc = fs.readFileSync(path.join(__dirname, '../windows/ui/app.js'), 'utf8').replace(/\r/g, ''), cut = (a, b) => pc.slice(pc.indexOf(a) + a.length, pc.indexOf(b, pc.indexOf(a)));
  assert.strictEqual(G.DOWN.map(l => l.join('|')).join('\n'), cut('DOWN=`', '`.split'));
  assert.strictEqual(G.UP.map(l => l[1]).join('\n'), cut('UP=`', '`.split'));
  assert.ok(G.DOWN.length >= 20 && G.UP.length >= 20 && G.WAIT >= 1500);
  const next = G.bag(G.DOWN), L = G.DOWN.map(() => next()[1]);
  assert.strictEqual(new Set(L).size, G.DOWN.length);
});

test('a silence that the engine has already waited for is not waited for again, and never less than nothing', () => {
  const { rest } = require('../ui/gag.js');
  assert.deepStrictEqual([null, undefined, 0, 600, 1500, 4000].map(rest), [1500, 1500, 1500, 900, 0, 0]);
});

test('a removed device says by name who went with it', () => {
  const w = H.wentWith, L = n => n.map(name => ({ name }));
  assert.strictEqual(w({ also: [] }, 'Tablet'), '');
  assert.strictEqual(w({ also: L(['Surface']) }, 'Tablet'), 'Tablet is forgotten. Surface came with it and is gone too.');
  assert.strictEqual(w({ name: 'Tablet', by: 'Laptop', also: L(['Surface', 'Old phone', 'Studio PC']) }), 'Laptop removed Tablet, so it is gone here too. Surface, Old phone and Studio PC came with it and are gone too.');
  assert.strictEqual(w({ name: null, by: 'Laptop', also: L(['Surface']) }), 'Laptop removed a device. Surface came with it and is gone too.');
  const fs = require('node:fs'), path = require('node:path'), body = f => { const s = fs.readFileSync(path.join(__dirname, f), 'utf8').replace(/\r/g, ''), i = s.indexOf('const wentWith = '); return s.slice(i, s.indexOf('};', i)).replace(/\n +/g, '\n'); };
  assert.strictEqual(body('../ui/home.js'), body('../windows/ui/app.js'));
});

test('what Joybot offers belongs to the page he is called on, and everything is one step further', () => {
  const d = { id: 'pc', name: 'Laptop', kind: 'computer', mine: true, state: 'online', path: 'direct' }, limits = { pins: 50, megabytes: 200, days: 0, list: 100, used: { pins: 12, megabytes: 33.6 } };
  const ways = { now: 'open', need: '', press: '', all: [['hand', 'When I add it'], ['open', 'When I open Joy Portal']] }, q = { d, ways, stay: false, limits, demote: true }, ids = o => o.rows.map(r => r.id);
  assert.deepStrictEqual(ids(H.options('omni', q)), ['way', 'pins']);
  assert.deepStrictEqual(ids(H.options('room', q)), ['friend:pc', 'forget:pc', 'stay']);
  // An engine that cannot do it on all his devices is not offered it.
  assert.deepStrictEqual(ids(H.options('room', { ...q, demote: false })), ['forget:pc', 'stay']);
  assert.deepStrictEqual(ids(H.options('files', q)), ['stay']);
  assert.deepStrictEqual(ids(H.options('device', q)), ['screen:pc', 'type:pc', 'send:pc', 'friend:pc', 'forget:pc']);
  assert.deepStrictEqual(ids(H.options('omni', { ...q, ways: { ...ways, need: 'One thing is missing.', press: 'Allow it' } })), ['way', 'allow', 'pins']);
  // What only Android can allow leads out of the chat; what the app can turn on by itself is done where it stands.
  const need = press => H.options('omni', { ...q, ways: { ...ways, need: 'One thing is missing.', press } }).rows[1];
  assert.deepStrictEqual([need('Allow it').kind, need('').kind, need('Turn it on').kind, need('Turn it on').note], ['fix', 'fix', 'do', 'One thing is missing.']);
  // A page with nothing of its own, or before anything is known: the whole list at once, and no way to a second one.
  for (const o of [H.options('add', q), H.options('files', { ...q, stay: null }), H.options('omni', {}), H.options('room', { limits })]) { assert.strictEqual(o.all, null); assert.ok(o.rows.length && o.say); }
  // Every page can reach everything, and nothing that can be lost goes without a question.
  const flat = L => L.flatMap(r => [r, ...flat(r.rows || [])]), all = flat(H.options('room', q).all.rows);
  for (const id of ['stay', 'way', 'pins', 'limit:pins', 'limit:megabytes', 'limit:days', 'limit:list', 'friend:pc', 'forget:pc', 'design', 'texts', 'wall', 'ownwall']) assert.ok(all.some(r => r.id === id), id);
  for (const r of all) { assert.match(r.kind, /^(switch|choice|group|go|do|ask|fix)$/); assert.ok(r.words); if (r.kind === 'choice') assert.ok(r.all.some(a => a[0] === r.now), r.id); }
  const f = all.find(r => r.id === 'forget:pc');
  assert.deepStrictEqual([f.kind, f.no], ['ask', 'Keep it']);
  assert.match(f.sure, /Laptop/);
  // With another own device beside it he says how far it goes; a friend's device, or his only one, has the plain question.
  const far = (x, L) => H.options('room', { ...q, d: { ...d, ...x }, devices: L }).rows.find(r => r.id === 'forget:pc'), desk = m => ({ ...d, id: 'desk', name: 'Desk', mine: m });
  assert.deepStrictEqual([far({}, [d, desk(true)]).yes, far({}, [d, desk(true)]).other], ['Remove here', 'Remove everywhere']);
  for (const r of [far({}, [d]), far({}, [d, desk(false)]), far({ mine: false }, [d, desk(true)])]) assert.deepStrictEqual([r.yes, r.other], ['Yes, forget it', undefined]);
  // Who came through it is in the same question, and only there.
  const with_ = H.options('room', { ...q, d, devices: [d, desk(true)], brought: { pc: [{ id: 't', name: 'Tablet' }] } }).rows.find(r => r.id === 'forget:pc');
  assert.deepStrictEqual([with_.asks, with_.ticks], ['These came with it. Keep them?', [['t', 'Tablet']]]);
  const lower = H.options('room', { ...q, d, devices: [d, desk(true)], brought: { pc: [{ id: 't', name: 'Tablet' }] } }).rows.find(r => r.id === 'friend:pc');
  assert.deepStrictEqual([lower.asks, lower.ticks], [with_.asks, with_.ticks]);
  assert.strictEqual(far({}, [d, desk(true)]).ticks, undefined);
  // Making a device his own hands over the keys, which is a page: the chat has to step aside. Making it a friend's asks once, for it
  // counts on all his devices.
  assert.strictEqual(H.options('room', { ...q, d: { ...d, mine: false } }).rows[0].kind, 'go');
  assert.strictEqual(H.options('room', q).rows[0].kind, 'ask');
  // The phone's AI: one switch, only for a computer that is his own, and only where the app can say what the AI is.
  const think = (x, ai) => H.options('room', { ...q, ai, d: { ...d, ...x } }).rows.find(r => r.id === 'think:pc');
  assert.deepStrictEqual(think({}, { service: 'OpenRouter' }), { id: 'think:pc', kind: 'switch', words: 'Joybot on Laptop may use this phone’s AI', on: false, note: 'Your key stays on this phone. What you ask there goes through it to OpenRouter.' });
  assert.strictEqual(think({ think: true }, {}).on, true);
  for (const [x, ai] of [[{ mine: false }, {}], [{ kind: 'phone' }, {}], [{}, undefined]]) assert.strictEqual(think(x, ai), undefined);
  // He says plainly how it is, and that it takes both; "everything" has every device, the middle one first.
  const say = x => H.options('room', { ...q, d: { ...d, ...x } }).say;
  assert.deepStrictEqual([say({}), say({ path: 'relay' }), say({ state: 'asleep' }), say({ state: 'offline' })], ['Laptop is connected.', 'Laptop is connected, through a relay.', 'Laptop is asleep.', 'Laptop is not reachable right now.']);
  assert.match(H.options('room', { ...q, d: { ...d, mine: false } }).rows[0].note, /^Has to be on in both places: here and on Laptop\./);
  const every = H.options('room', { ...q, devices: [{ ...d, id: 'desk', name: 'Desk', mine: false, state: 'asleep' }, d] }).all.rows.filter(r => r.id.startsWith('its:'));
  assert.deepStrictEqual(every.map(r => [r.words, r.now, r.rows.map(x => x.id).join()]), [['Laptop', 'My own device', 'friend:pc,forget:pc'], ['Desk', '', 'mine:desk,forget:desk']]);
});

test('on the PC: opened again the card stands above the last exchange, ideas that do not fit are left out, and his buttons reach pages that exist', () => {
  const fs = require('node:fs'), path = require('node:path'), pc = fs.readFileSync(path.join(__dirname, '../windows/ui/app.js'), 'utf8').replace(/\r/g, '');
  const take = name => eval('(' + pc.match(new RegExp(`^const ${name} = (.*);$`, 'm'))[1] + ')');
  const above = take('above'), own = { id: 'own', own: 1, who: 'bot' }, l = (id, who = 'bot') => ({ id, who }), ids = L => above(L).map(x => x.id);
  assert.deepStrictEqual(ids([l('q', 'me'), l('a'), l('r', 'me'), l('b'), l('c'), own]), ['q', 'a', 'own', 'r', 'b', 'c']);
  assert.deepStrictEqual(ids([l('a'), l('b'), own]), ['own', 'a', 'b']);
  assert.deepStrictEqual(ids([own]), ['own']);
  const fit = take('fit_ideas'), row = (...widths) => { const kids = widths.slice(); return { kids, clientWidth: 315, get scrollWidth() { return kids.reduce((a, b) => a + b, 0); }, get lastElementChild() { return kids.length ? { remove: () => kids.pop() } : null; } }; };
  for (const [widths, left] of [[[150, 150], 2], [[150, 150, 150], 2], [[200, 150], 1], [[400], 0]]) { const r = row(...widths); fit(r); assert.strictEqual(r.kids.length, left, String(widths)); }
  // What the engine asks the page to show, the page can show.
  assert.match(pc, /const TABS = \[.*\['clips', 'Omniclip'/);
  assert.match(pc, /open_landed\(\) \{ act\.landed\(\); \},/);
  assert.match(pc, /landed: \(\) => run\('open_folder', \{ name: '' \}\),/);
});

test('on a tablet the words say tablet', () => {
  const was = globalThis.screen, d = { id: 'pc', name: 'Laptop', mine: true, state: 'online' }, words = () => JSON.stringify(H.options('room', { d, stay: false }));
  try {
    globalThis.screen = { width: 1280, height: 800 }; assert.match(words(), /reach this tablet/); assert.doesNotMatch(words(), /phone/);
    globalThis.screen = { width: 740, height: 360 }; assert.match(words(), /reach this phone/);
  } finally { globalThis.screen = was; }
});

test('the same one as before? is asked only about two of his own, while the old one is out of reach', () => {
  const src = require('node:fs').readFileSync(require('node:path').join(__dirname, '../ui/home.js'), 'utf8').replace(/\r/g, ''), i = src.indexOf('const HandKeys');
  const K = new Function(src.slice(i, src.indexOf('/*KEYS END*/')) + ';return HandKeys')();
  const q = { id: 'new', old: 'old', name: 'Laptop' }, now = { id: 'new', name: 'Laptop', kind: 'computer', mine: true, state: 'online' }, was = { ...now, id: 'old', state: 'offline' };
  assert.strictEqual(K.asks(q, [was, now]), true);
  assert.strictEqual(K.asks(q, [{ ...was, state: 'online' }, now]), false);
  assert.strictEqual(K.asks(q, [{ ...was, mine: false }, now]), false);
  assert.strictEqual(K.asks(q, [now]), false);
  assert.strictEqual(K.asks({ ...q, old: 'new' }, [now]), false);
  assert.strictEqual(K.asks(null, [was, now]), false);
  const say = H.render({ ...H.fresh(), view: 'same', twin: q, devices: [was, now], folders: [] });
  assert.match(say, /data-act="sameyes"/); assert.match(say, /data-act="sameno"/); assert.doesNotMatch(say, /added again/);
  assert.match(H.render({ ...H.fresh(), view: 'same', twin: { ...q, name: '<b>' }, devices: [was, { ...now, name: '<b>' }], folders: [{ with: [{ id: 'old' }] }] }), /&lt;b&gt;.*added again/s);
  assert.strictEqual(H.parent({ ...H.fresh(), view: 'same', devices: [was, now] }), 'room');
});
