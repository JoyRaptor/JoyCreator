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
});

test('safe is said only when the engine says so, and never of a device that waits for his answer', () => {
  assert.deepStrictEqual(F.told(w('a'), f()), ['Everything is safe on Laptop', true]);
  assert.deepStrictEqual(F.told(w('a', { left_out: 12 }), f()), ['Everything is safe on Laptop, except 12 files it leaves out', true]);
  const unsure = [
    [w('a'), f({ paused: true })], [w('a', { here: false }), f()], [w('a', { joined: false }), f()],
    [w('a', { resting: true }), f()], [w('a', { has_all: false, lacks: null }), f()], [w('a'), f({ vanished: [v] })], [w('a'), f({ now: { is: 'not_found' } })]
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
  assert.match(html, /Add it to Old phone/);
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
  assert.match(F.SHEETS.two({ id: 'f', i: 0 }, st), /class="fo-own" style="[^"]*">&lt;b(>|&gt;)one/);
});

test('two texts as one: what is only here, what is only there, and the changed words', () => {
  const m = F.merged('one\nPC version\nend\n', 'one\nphone version\nend');
  assert.deepStrictEqual([m.only, m.same], [[1, 1], 2]);
  assert.deepStrictEqual(m.lines.map(l => [l.is || '', l.t.slice(...(l.mark || [0, 0]))]), [['', ''], ['was', 'phone'], ['own', 'PC'], ['', '']]);
  assert.deepStrictEqual(F.merged('a\nb\nc\nd\ne', 'a\nc\nd\ne\nf').lines.map(l => l && (l.is || '') + l.t), ['a', 'ownb', 'c', null, 'e', 'wasf']);
  assert.deepStrictEqual(F.merged('a\r\nb', 'a\nb').only, [0, 0]);
  assert.deepStrictEqual(F.merged('x\nx', 'x').only, [1, 0]);
  assert.deepStrictEqual(F.merged('a 1\nb 1', 'a 2\nb 2').lines.map(l => l.t), ['a 2', 'a 1', 'b 2', 'b 1']);
});

test('a file with two versions shows at once how they differ', () => {
  const d = { main: 'a.md', other: 'b.md', from: 'Laptop', times_ms: [1e12, 1e12 + 72e5], sizes: [1300, 36], shown: 'q' };
  const html = F.SHEETS.folder({ id: 'f' }, s({ now: 1e12 + 9e6, texts: { 'f:a.md': 'one\ntwo\nthree', 'f:b.md': 'one' }, folders: [f({ doubles: [d] })] }));
  for (const w of [/a\.md has two versions/, /From this phone/, /From Laptop/, /Newer by 2 hours/, /1\.3 KB, 1\.3 KB bigger/, /36 B/, /2 lines only here/, /Nothing only here/, /Compare them/]) assert.match(html, w);
});

test('each kind of file says in its own words what the difference is', () => {
  const g = (main, apart, more) => { const d = { main, other: 'o', from: 'Laptop', times_ms: [1, 2], sizes: [1000, 1000], shown: 'q', ...more }, st = s({ apart: { 'f:o:q': apart }, folders: [f({ doubles: [d] })] }); return [F.gist(d, st.folders[0], st), F.SHEETS.two({ id: 'f', i: 0 }, st)]; };
  const song = g('a.mp3', { sides: [{ long_ms: 183200, kbps: 320, hz: 44100, channels: 2 }, { long_ms: 183900, kbps: 128, hz: 44100, channels: 2 }], alike: { front: 0, back: 0, of: 9 } });
  assert.match(song[1], /3:03\.200 long.*class="df">320 kbps.*3:03\.900 long.*128 kbps/);
  assert.ok(!/kHz|same size/.test(song[1]), 'what is the same in both does not help him choose');
  const q = { long_ms: 9000, kbps: 128, hz: 44100, channels: 2 };
  assert.match(g('a.mp3', { sides: [q, q], alike: { front: 0, back: 0, of: 9 } })[0], /the sound itself differs/);
  assert.match(g('a.mp3', { sides: [{}, {}], core: true })[0], /sound itself is exactly the same/);
  assert.match(g('a.png', { sides: [{ wide: 1920, high: 1080 }, { wide: 1280, high: 720 }], seen: { share: .031, where: [0, 0, .2, .2] } }).join(), /About 3% of the picture.*1,920 × 1,080/s);
  assert.match(g('a.png', { sides: [{}, {}], seen: { share: 0 } })[0], /look the same/);
  const cut = g('a.joyproject', { sides: [{}, {}], changes: { all: 2, list: [{ at: ['timeline', 'clips', '1 (beach.mp4)', 'speedMultiplier'], is: ['1', '2'] }, { at: ['title'], is: [null, '<b>'] }] } });
  assert.match(cut.join(), /2 things are different.*Beach\.mp4: speed.*1×.*From this phone.*2×.*From Laptop/s);
  assert.match(cut[1], /Not there.*&lt;b/s);
  assert.match(g('a.joyproject', { sides: [{}, {}], changes: { all: 0, saved: true, list: [] } })[0], /Only the time/);
  assert.match(g('a.zip', { sides: [{}, {}], inside: { all: 1, same: 4, list: [{ name: 'x/b.png', is: [2000, null] }] } }).join(), /1 of the 5 parts.*B\.png.*2\.0 KB/s);
  assert.match(g('a.blend', { sides: [{}, {}], alike: { front: 82000, back: 0, of: 100000 } })[0], /82% of it is the same/);
  const one = g('a.blend', { sides: [{}, {}], same: true });
  assert.match(one[0], /exactly the same/);
  assert.ok(!one[1].includes('Keep both'));
  assert.match(g('a.docx', { sides: [{}, {}], texts: ['one\ntwo', 'one\n2'] }).join(), /1 line is the same.*From Laptop/s);
});

test('no part of the style is lost: every name the pages use is drawn', () => {
  const src = require('fs').readFileSync(require.resolve('../ui/folders.js'), 'utf8'), css = src.match(/const CSS = `([\s\S]*?)`;/)[1];
  const used = new Set([...src.replace(css, '').matchAll(/class="([^"$]*)/g)].flatMap(m => m[1].split(/\s+/)).filter(k => /^fo-/.test(k)));
  assert.deepStrictEqual([...used].filter(k => k !== 'fo-two' && !css.includes('.' + k)), []);
});

test('of two versions, none is said to be from here when it is not', () => {
  const w = (from, others, more) => F.whose({ from, ...more }, { with: others.map(name => ({ name })) }, { here: 'PC', devices: [{ name: 'Laptop' }, { name: 'Tablet' }] }).map(x => x[0]);
  assert.deepStrictEqual(w('Laptop', ['Laptop']), ['From this PC', 'From Laptop']);
  assert.deepStrictEqual(w('Studio', ['Laptop']), ['From Laptop', 'From this PC']);                      // the engine named this device itself
  assert.deepStrictEqual(w('Laptop', ['Laptop', 'Tablet']), ['The other one', 'From Laptop']);           // the Tablet may have written it
  assert.deepStrictEqual(w('Studio', ['Laptop', 'Tablet']), ['The other one', 'From Studio']);           // not sure enough to say "this PC"
  assert.deepStrictEqual(w('Studio', ['Laptop', 'Tablet'], { mine: true }), ['The other one', 'From this PC']);
  assert.deepStrictEqual(w('Laptop', ['Laptop'], { mine: true }), ['From Laptop', 'From this PC']);      // two devices of one name
  assert.deepStrictEqual(w('', ['Laptop']), ['The first', 'The other']);
});

test('where to look for a deleted file is said only as long as there is no list of what happened', () => {
  const h = up => F.SHEETS.earlier({ id: 'f', up, list: [{ n: 1, path: 'a.md', when_ms: 1, size: 1, by: 'a', why: 'deleted' }] }, s());
  assert.match(h(), /kept on your other devices/);
  assert.doesNotMatch(h({ k: 'diary' }), /other devices/);
});

test('an offer that is not counted yet has no number', () => {
  const o = { id: 'o', name: 'Art', from: 'a', mode: 'same', files: 0, bytes: 0 }, st = s({ offers: [o] });
  for (const h of [F.rows(st), F.SHEETS.offer({ id: 'o' }, st)]) { assert.match(h, /From Laptop/); assert.doesNotMatch(h, /\b0 (files|B)/); }
});

test('a longer list than could be shown is never counted too small', () => {
  const st = s({ folders: [f({ vanished: [{ ...v, files: 60000 }] })] });
  assert.match(F.SHEETS.look({ id: 'f', from: 'a', keep: { a: 1 }, list: [{ path: 'a', size: 1 }, { path: 'b', size: 1 }] }, st), /Keep 1, delete 59,999/);
});

test('while two versions flicker, neither can be chosen by accident', () => {
  const st = s({ folders: [f({ doubles: [{ main: 'a.png', other: 'b.png', from: 'Laptop', times_ms: [1, 2], sizes: [1, 2], shown: 'q' }] })] });
  assert.match(F.SHEETS.two({ id: 'f', i: 0, blink: true }, st), /data-fo="keep"[^>]* disabled>/);
  assert.ok(!/data-fo="keep"[^>]* disabled>/.test(F.SHEETS.two({ id: 'f', i: 0, pick: 1 }, st)));
});

test('nothing is chosen for him, and the button names the one he keeps', () => {
  const st = s({ folders: [f({ doubles: [{ main: 'a.mp3', other: 'b.mp3', from: 'Laptop', times_ms: [1, 2], sizes: [1, 2], shown: 'q' }] })] });
  const none = F.SHEETS.two({ id: 'f', i: 1 }, st), one = F.SHEETS.two({ id: 'f', i: 1, pick: 1 }, st);
  assert.match(none, /data-a="other"[^>]* disabled>|data-a="main"[^>]* disabled>/);
  assert.ok(!none.includes('aria-checked="true"'));
  assert.match(one, /data-fo="keep" data-a="other">Keep the one from Laptop</);
  assert.match(none, /data-fo="hear" data-a="0".*data-fo="hear" data-a="1"/s);
  assert.strictEqual(F.place(['timeline', 'clips', '2 (city.mp4)']), 'city.mp4 (clip)');
  assert.strictEqual(F.place(['timeline', 'layers', '3', 'volumeLevel']), 'layer 3: volume');
  assert.deepStrictEqual([['volumeLevel', '0.5'], ['speedMultiplier', '2'], ['inPointMs', '2500'], ['rotationDegrees', '90'], ['name', 'x']].map(q => F.amount(...q)), ['50%', '2×', '2.5 s', '90°', 'x']);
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

test('no room is a normal event: said calmly, on which device, and nobody is called', () => {
  const full = f({ now: { is: 'no_room', bytes: 4.2e9 }, with: [w('a', { has_all: false, short: 4.2e9 })] });
  assert.deepStrictEqual(F.say(full, devices), ['Waiting for room, 4.2 GB', 0]);
  const html = F.SHEETS.folder({ id: 'f' }, s({ folders: [full] }));
  assert.match(html, /4\.2 GB on this phone\. Nothing is lost/);
  assert.match(html, /Laptop waits for room, 4\.2 GB\. Nothing is lost/);
  assert.ok(!html.includes('fo-q'));
});

const e = more => Object.assign({ n: 7, device: 'a', from_ms: 1, to_ms: 2, made: 0, changed: 0, renamed: 0, deleted: 0, bytes: 1, names: [], growing: false, back: 0, undoes: 0, undone: 0 }, more);
test('what happened is said in as few words as it takes', () => {
  assert.strictEqual(F.did(e({ changed: 40 })), '40 files changed');
  assert.strictEqual(F.did(e({ changed: 40, made: 3, deleted: 1 })), '1 deleted, 40 changed, 3 new');
  assert.strictEqual(F.did(e({ made: 1 })), '1 new file');
  assert.strictEqual(F.did(e({ deleted: 1, names: [{ path: 'a/b.md', what: 'deleted' }] })), 'b.md was deleted');
  assert.strictEqual(F.did(e({ changed: 12, undoes: 3 })), '12 files put back');
  assert.match(F.whence(e(), devices), /^From Laptop at /);
  assert.match(F.whence(e({ device: 'here' }), devices, 'Yesterday'), /^Here yesterday at /);
  assert.match(F.whence(e({ device: '' }), devices, 'Monday'), /^Monday at /);
  assert.strictEqual(F.whence(e({ growing: true }), devices), 'From Laptop just now');
});

test('what came of putting back: nothing newer is overwritten, and what still has to come is said', () => {
  assert.strictEqual(F.wentBack({ back: 40, since: 0, coming: 0 }, f()), '40 files are back.');
  assert.strictEqual(F.wentBack({ back: 1, since: 1, coming: 0 }, f()), 'One file is back. 1 file was changed since, so it stays as it is.');
  assert.match(F.wentBack({ back: 5, since: 0, coming: 5 }, f({ with: [w('a', { here: false })] })), /^5 files still have to come from another device\. That can wait/);
  assert.match(F.wentBack({ back: 0, since: 0, coming: 0 }, f()), /Nothing was changed/);
});

test('a paused folder may be moved, and only once it is let go of', () => {
  const page = more => F.SHEETS.folder({ id: 'f' }, s({ folders: [f(more)] }));
  assert.match(page({ paused: true, now: { is: 'paused' } }), /move or rename the folder now/);
  for (const more of [{}, { paused: true }]) assert.ok(!page(more).includes('move or rename'));
});

test('the button says how many go back; only one kind of them can be chosen; and none where it cannot be', () => {
  const list = [{ path: 'a.png', what: 'changed', size: 1, back: true, old: 3 }, { path: 'b.png', what: 'changed', size: 1, back: false, old: 4 }, { path: 'c.png', what: 'deleted', size: 1, back: true }, { path: 'd.png', what: 'made', size: 1, back: true }];
  const o = { id: 'f', e: e({ changed: 2, deleted: 1, made: 1, back: 3, since: 1 }), list, pick: {}, side: 1 };
  assert.match(F.SHEETS.did(o, s()), /Put 3 files back/);
  assert.match(F.SHEETS.did(o, s()), /1 file was changed since and stays as it is/);
  assert.match(F.SHEETS.did({ ...o, pick: { deleted: 1 } }, s()), /Put the 1 deleted back/);
  for (const more of [{ paused: true }, { mode: 'keep' }, { now: { is: 'drive_away' } }]) assert.ok(!F.SHEETS.did(o, s({ folders: [f(more)] })).includes('data-fo="putback"'));
  assert.deepStrictEqual(F.sides(list[2]), [{ path: 'c.png', none: true }, null]);
  assert.deepStrictEqual(F.sides(list[3]), [null, { path: 'd.png', n: 0 }]);
});

test('names in what happened are never read as page code', () => {
  const bad = '<img src=x onerror=1>"', q = { path: bad, was: bad, what: 'renamed', size: 1, back: true }, x = e({ renamed: 1, names: [{ path: bad, what: 'renamed' }] });
  for (const html of [F.SHEETS.diary({ id: 'f', list: [x] }, s()), F.SHEETS.did({ id: 'f', e: x, list: [q], pick: {}, side: 0 }, s()), F.SHEETS.then({ id: 'f', e: x, q, side: 0 }, s())]) assert.ok(!html.includes('<img src=x'), html.slice(0, 300));
});

test('what programs make again is offered to be left out where a folder has it', () => {
  const st = s({ ready: [{ name: 'Films', what: ['*.mp4'] }, { name: 'Search indexes that programs make again', what: ['x'] }] }), o = { name: 'Notes', on: { a: 1 }, mode: 'same', found: { files: 1, bytes: 1, fits: [1] } };
  assert.match(F.SHEETS.add(o, st), /aria-checked="true" data-fo="fit"[^>]*><span>Leave out search indexes/);
  assert.ok(!F.SHEETS.add({ ...o, found: { files: 1, bytes: 1 } }, st).includes('data-fo="fit"'));
});

test('undo names the files of its own press, a renamed one by the name it has again', () => {
  assert.deepStrictEqual(F.pressed([{ path: 'a.png', what: 'changed' }, { path: 'new.png', was: 'old.png', what: 'renamed' }]), ['a.png', 'old.png']);
  // A name that was taken meanwhile: the file stands beside it, and Undo must mean that one, never a stranger.
  const at = (n, there) => F.standing([].concat(n), there);
  assert.deepStrictEqual(at('Art/old.png', ['Art/old (2).png', 'Art/older (2).png']), ['Art/old (2).png']);
  assert.deepStrictEqual(at(['a.png', 'b'], ['B (3)', 'A.png', 'a (2).png']), ['a.png', 'B (3)']);
  assert.deepStrictEqual(at(['a.png', 'a (2).png'], ['a (2).png']), ['a.png', 'a (2).png']);
  assert.deepStrictEqual(at(['p/.gitignore', 'v1.2/notes', 'notes.from last summer in the garden'], ['p/.gitignore (2)', 'v1.2/notes (2)', 'notes.from last summer in the garden (2)']), ['p/.gitignore (2)', 'v1.2/notes (2)', 'notes.from last summer in the garden (2)']);
  assert.deepStrictEqual(at('a.png', ['a (new).png', 'b/a (2).png', 'a (2).jpg']), ['a.png']);
});

test('a device that only receives says so, and what is only there is counted', () => {
  const one = f({ receives: true, extra: 3 });
  assert.deepStrictEqual(F.say(one, devices), ['Only receives, 1,204 files', 0]);
  const open = F.SHEETS.folder({ id: 'f', only: true }, s({ folders: [one] }));
  assert.match(open, /This phone only receives: what is deleted elsewhere stays here/);
  assert.match(open, /3 files are only here\./);
  assert.match(open, /aria-checked="true" data-fo="receive"/);
  assert.match(F.SHEETS.folder({ id: 'f', only: true, let: true }, s({ folders: [one] })), /They go to all your devices.*data-fo="receive" data-a="go"/s);
  assert.ok(!/data-fo="only"/.test(F.SHEETS.folder({ id: 'f' }, s({ folders: [f({ mode: 'keep', receives: true })] }))), 'a safe copy has nothing to choose');
  assert.deepStrictEqual(F.told(w('a', { receives: true }), f()), ['Everything is safe on Laptop. It only receives', true]);
});

test('an offer asks how to take it only where there is a choice, and says when nothing will come yet', () => {
  const offer = more => F.SHEETS.offer({ id: 'o' }, s({ offers: [Object.assign({ id: 'o', name: 'Art', mode: 'same', from: 'a', files: 2, bytes: 9 }, more)] }));
  assert.match(offer(), /data-fo="how"/);
  assert.ok(!/data-fo="how"/.test(offer({ mode: 'keep' })));
  assert.ok(!/Nothing comes from/.test(offer()));
  assert.match(offer({ receives: true }), /Nothing comes from Laptop itself/);
});

test('a folder that was moved asks where it is, and is never called deleted elsewhere', () => {
  const lost = f({ now: { is: 'not_found' } });
  assert.deepStrictEqual(F.say(lost, devices), ['It is not where it was', 1]);
  assert.match(F.SHEETS.folder({ id: 'f' }, s({ folders: [lost] })), /Nothing is deleted on your other devices\..*data-fo="moved"/s);
});

test('damage is asked about in its own words, both numbers when both happened', () => {
  const q = more => F.SHEETS.folder({ id: 'f' }, s({ folders: [f({ vanished: [Object.assign({}, v, more)], now: { is: 'vanished' } })] }));
  assert.ok(!/unreadable/.test(q()) && /430 files were deleted on Laptop/.test(q()));
  assert.match(q({ damaged: 430 }), /430 files were damaged on Laptop.*unreadable into them\. .*Bring the good ones back.*It was meant/s);
  assert.match(q({ damaged: 30 }), /430 files were deleted or damaged on Laptop.*into 30 of them/s);
  assert.match(q({ damaged: 430, earlier: 49 }), /49 more were damaged just before, and are everywhere already/);
  assert.match(F.say(f({ vanished: [Object.assign({}, v, { damaged: 430 })] }), devices)[0], /^430 damaged on Laptop$/);
});

test('a device that has not said yes is not among those that keep the folder', () => {
  const html = F.SHEETS.folder({ id: 'f' }, s({ folders: [f({ with: [w('a'), w('b', { joined: false })] })] }));
  const [kept, rest] = html.split('Waiting for a yes');
  assert.ok(/kept on/.test(kept) && /data-a="a"/.test(kept) && !/data-a="b"/.test(kept)); assert.match(rest, /data-a="b"/);
});
