// node tools/portal-page-tests/home.test.js : what the room's first screen draws.
'use strict';
const assert = require('assert'), fs = require('fs'), path = require('path'), vm = require('vm');
const ui = path.join(__dirname, '..', '..', 'portal', 'ui');
const run = (file, box) => vm.runInNewContext(fs.readFileSync(path.join(ui, file), 'utf8'), box);

// In a plain browser (no app) it only offers its drawing functions and touches nothing.
const window = {};
run('home.js', { window });
const H = window.PortalHome, screens = [['room', 'Room'], ['draw', 'Drawing']];
const draw = change => H.render(Object.assign(H.fresh(), change), screens);

const real = { real: true, problem: '' };
const empty = draw({ about: real });
assert(empty.includes('No devices yet') && empty.includes('data-act="add"') && empty.includes('data-act="joybot"'));
for (const fake of ['Surface', 'MacBook', 'Night drive', 'pretend']) assert(!empty.includes(fake), fake);

// A name from another device is words, never markup.
const bad = draw({ devices: [{ id: 'a"><i', name: '<img src=x onerror=1>', kind: 'computer', state: 'offline', path: 'none', mine: false }] });
assert(!bad.includes('<img src=x') && bad.includes('&lt;img') && !bad.includes('a"><i'));
assert(bad.includes('Not reachable right now'));
assert.strictEqual(H.where({ state: 'online', path: 'relay' }), 'Ready, through a relay');
assert.strictEqual(H.where({ state: 'asleep' }), 'Asleep');

const jobs = draw({ jobs: [
  { job: '1', name: 'a.png', done: 500, total: 1000, state: 'moving', dir: 'out' },
  { job: '2', name: 'b.png', done: 9, total: 9, state: 'done', dir: 'in' }] });
assert(jobs.includes('Sending, 50%') && jobs.includes('Saved in Downloads') && jobs.match(/data-act="cancel"/g).length === 1);

const asking = draw({ forgetting: 'd', devices: [{ id: 'd', name: 'Desk', kind: 'computer', state: 'online', path: 'direct', mine: true }] });
assert(asking.includes('data-act="forgetyes"') && !asking.includes('data-act="send"'));

const number = draw({ view: 'number', number: '4821', peer: 'Desk' });
assert(number.includes('4821') && number.includes('data-act="yes"') && number.includes('data-act="no"'));
assert(draw({ view: 'unbuilt', screen: 'Drawing' }).includes('is not built yet'));
assert(draw({ about: { real: false, problem: '' } }).includes('has no engine'));
assert(draw({ about: { real: true, problem: 'Key gone', lost: true } }).includes('data-act="startover"'));
const add = draw({ view: 'add', ticket: 't<', qr: '<svg/>' });
assert(add.includes('data:image/svg+xml,%3Csvg%2F%3E') && add.includes('t&lt;') && add.includes('data-act="scan"'));

console.log('portal home page: ok');
