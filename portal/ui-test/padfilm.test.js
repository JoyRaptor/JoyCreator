// node --test portal/ui-test/padfilm.test.js
'use strict';
const test = require('node:test'), assert = require('node:assert');
const R = require('../ui/padfilm.js'), B = require('../ui/padbook.js');

test('the time is said as a clock, and what is left in words', () => {
  assert.deepStrictEqual([R.clock(0), R.clock(65000), R.clock(3723000)], ['0:00', '1:05', '1:02:03']);
  assert.deepStrictEqual([R.left(6120000), R.left(3600000), R.left(1000)], ['1 h 42 min left', '1 h left', '1 min left']);
});
test('the film goes on by itself, stands while paused, and never runs past its end', () => {
  const f = { at: 1000, length: 9000, playing: true, heard: 100 };
  assert.strictEqual(R.at(f, 2100), 3000); assert.strictEqual(R.at({ ...f, playing: false }, 2100), 1000); assert.strictEqual(R.at(f, 1e6), 9000); assert.strictEqual(R.at(null, 5), 0);
});
test('only a picture from the phone’s own store is shown', () => {
  assert.strictEqual(R.picture('0'.repeat(32) + '.jpg'), '/preview/' + '0'.repeat(32) + '.jpg');
  for (const n of ['http://x/a.jpg', '../a.jpg', '', null, '0'.repeat(32) + '.svg']) assert.strictEqual(R.picture(n), '');
});
test('a finger on the line is a place, and its ends can be reached', () => {
  assert.deepStrictEqual([R.along(0, 10, 108), R.along(64, 10, 108), R.along(500, 10, 108)], [0, .5, 1]);
});
test('the joystick of the remote survives the way to the engine and back, with its tap', () => {
  const d = B.ready('kodi'), p = B.fromPad(JSON.parse(JSON.stringify(B.toPad(d)))).parts[0];
  assert.deepStrictEqual([p.t, p.rush, p.s, p.up, p.down], ['stick', 1, ['enter'], ['up'], ['down']]);
});
test('a film that did not start says so by its name, and why', () => {
  assert.strictEqual(R.unplayed({ do: 'play', error: 'That computer is busy.' }, 'Claude test film'), 'Claude test film did not start. That computer is busy.');
  assert.strictEqual(R.unplayed({ do: 'play' }, ''), 'It did not start.');
  assert.strictEqual(R.unplayed({ do: 'seek', error: 'That computer could not do it.' }, 'x'), 'The film stayed where it was. That computer could not do it.');
});
