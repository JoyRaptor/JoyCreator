// The live picture's plain parts: reading the phone's list, naming the format, keeping near now. Run: node live.test.js [live.js]
const L = require(require('path').resolve(process.argv[2] || __dirname + '/../../app/src/main/assets/web/js/live.js'));
let bad = 0, n = 0;
const is = (got, want, what) => {
    n++;
    if (JSON.stringify(got) !== JSON.stringify(want)) { bad++; console.log('FAIL: ' + what + ': ' + JSON.stringify(got)); }
};
const list = '#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:41\n#EXT-X-MAP:URI="/init.mp4?take=3"\n'
    + '#EXTINF:2.000,\n/seg-41.m4s\n#EXT-X-JOY-WHOLE\n#EXTINF:2.000,\n/seg-42.m4s\n';
is(L.readList(list), { header: '/init.mp4?take=3', first: 41, pieces: ['/seg-41.m4s', '/seg-42.m4s'], whole: [false, true] }, 'the list is read');
is(L.readList(''), { header: null, first: 0, pieces: [], whole: [] }, 'an empty list');
is(L.startAt([true, true, true, true]), 2, 'begins two pieces behind now');
is(L.startAt([true, false, false, false]), 0, 'goes back to the last whole picture');
is(L.startAt([false, false, false, true]), 3, 'or takes a brand new one');
is(L.startAt([false, false]), -1, 'waits when there is none');

is([L.wait('live', false), L.wait('waiting', true), L.wait('waiting', false)], [250, 200, 1000], 'looks often while a picture is due, seldom while nothing is filmed');
is([L.lost(new TypeError('Failed to fetch'), 1), L.lost(new TypeError('Failed to fetch'), 4), L.lost(new Error('append'), 1)], [false, true, true], 'one lost answer does not take the picture away');
is(L.startAt([true]), 0, 'the first piece of a take is enough');

is(L.jumpTo(0, [[100, 104]]), 100, 'starts at the first piece, whatever its time');
is(L.jumpTo(101, [[100, 104]]), null, 'playing: left alone');
is(L.jumpTo(104, [[100, 104]]), null, 'waiting at the end: left alone');
is(L.jumpTo(104, [[100, 104], [106, 108]]), 106, 'steps over a hole');
is(L.jumpTo(100, [[100, 130]]), 126, 'far behind: jumps near now');
is(L.jumpTo(100, [[100, 104], [128, 130]]), 128, 'far behind with a short last stretch: its start');
is(L.jumpTo(5, []), null, 'nothing loaded');

const bytes = (...p) => Uint8Array.from(p.flatMap((x) => typeof x === 'string' ? [...x].map((c) => c.charCodeAt(0)) : x));
is(L.typeOf(bytes('....avc1....avcC', [1, 0x64, 0, 0x28, 0xff], 'mp4a')), 'video/mp4; codecs="avc1.640028, mp4a.40.2"', 'H.264 with sound');
is(L.typeOf(bytes('avc1avcC', [1, 0x42, 0xc0, 0x1f])), 'video/mp4; codecs="avc1.42C01F"', 'H.264 without sound');
is(L.typeOf(bytes('hvc1hvcC', [1, 1, 0x60, 0, 0, 0, 0x90, 0, 0, 0, 0, 0, 93])), 'video/mp4; codecs="hvc1.1.6.L93.90"', 'HEVC main');
is(L.typeOf(bytes('nothing here')), null, 'an unknown format is not guessed');

// A take whose microphone gave nothing (12-22, emulator run 51242848106): the header promises sound, no piece holds any.
const n4 = (v) => [v >>> 24 & 255, v >>> 16 & 255, v >>> 8 & 255, v & 255];
const box = (kind, ...inside) => { const b = [...bytes(...inside)]; return [...n4(b.length + 8), ...bytes(kind), ...b]; };
const trak = (id, kind) => box('trak', box('tkhd', n4(0), n4(0), n4(0), n4(id)), box('mdia', box('hdlr', n4(0), n4(0), kind)));
const trex = (id) => box('trex', n4(0), n4(id));
const header = bytes(box('moov', trak(1, 'soun'), trak(2, 'vide'), box('mvex', trex(1), trex(2))), 'avc1avcC', [1, 0x42, 0xc0, 0x1f], 'mp4a');
const traf = (id, samples) => box('traf', box('tfhd', n4(0), n4(id)), box('trun', n4(0), n4(samples)));
const both = bytes(box('moof', traf(1, 95), traf(2, 6))), dumb = bytes(box('moof', traf(2, 60))), empty = bytes(box('moof', traf(1, 0), traf(2, 60)));
is(L.soundTracks(header), [1], 'the header promises sound on track 1');
is([both, dumb, empty].map((p) => L.heard(p, [1])), [true, false, false], 'whether a piece holds sound');
is(L.typeOf(header, false), 'video/mp4; codecs="avc1.42C01F"', 'opened as a silent film');
is(L.soundTracks(L.without(header, [1])), [], 'its header then promises none');
is([L.boxes(L.without(header, [1]), 'trak').length, L.boxes(L.without(header, [1]), 'trex').length], [1, 1], 'the picture stays');
is(L.boxes(L.without(both, [1]), 'traf').length, 1, 'sound in a piece is blanked out');
is(L.without(both, [1]).length, both.length, 'nothing moves');
const film = (deaf, tracks = [1]) => Object.assign(Object.create(L.prototype), { tracks, deaf, odd: 0 });
let f = film([1]);
is([dumb, both, dumb, ...Array(6).fill(both)].map((p) => f.changed(p)), [...Array(8).fill(false), true], 'sound that comes and stays opens it again');
f = film([]);
is([both, dumb, both, ...Array(6).fill(dumb)].map((p) => f.changed(p)), [...Array(8).fill(false), true], 'so does sound that stops');
f = film([], []);
is(Array(9).fill(dumb).map((p) => f.changed(p)), Array(9).fill(false), 'a take without a microphone is left alone');
console.log((bad ? 'FAIL' : 'PASS') + ' live ' + (n - bad) + '/' + n);
process.exit(bad ? 1 : 0);
