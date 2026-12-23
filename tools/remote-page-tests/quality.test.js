// When Auto may lower the phone's quality, and what a newly opened page puts right. Run: node quality.test.js [quality.js]
const Q = require(require('path').resolve(process.argv[2] || __dirname + '/../../app/src/main/assets/web/js/quality.js'));
let bad = 0, n = 0;
const is = (got, want, what) => { n++; if (got !== want) { bad++; console.log('FAIL: ' + what + ': ' + got); } };
const idle = { quality: 'HIGH', isRecording: false, activeConnections: 1 }, rec = { ...idle, isRecording: true };

let q = new Q(null);
for (let take = 0; take < 3; take++) {               // short takes in a row: each one waits while it starts
    const t = 1000 + take * 15000;
    q.running(true, t); q.stalled(t + 100); q.stalled(t + 1500); q.stalled(t + 4000);
    is(q.step(t + 5000, rec), null, 'a take that is starting does not count, take ' + take);
    q.running(false, t + 12000);
}
q = new Q('auto');
q.running(true, 1000); q.stalled(20000); q.stalled(30000);
is(q.step(31000, rec), null, 'two stalls are not enough');
q.stalled(40000);
is(q.step(41000, rec), 'LOW', 'three stalls of a running picture are');
is(q.step(42000, rec), null, 'said once');
is(q.wanted(), 'LOW', 'and it knows it lowered it');
is(q.step(150000, rec), null, 'not back too soon');
is(q.step(161000, rec), 'HIGH', 'back after two calm minutes');
q = new Q('auto'); q.running(true, 1000); q.stalled(20000); q.stalled(90000); q.stalled(160000);
is(q.step(161000, rec), null, 'three stalls far apart are not');

const low = { ...idle, quality: 'LOW' };
is(new Q('auto').step(1, low), 'HIGH', 'a new page puts back what an earlier one lowered');
is(new Q('auto').step(1, idle), null, 'nothing to put right');
is(new Q('LOW').step(1, idle), 'LOW', 'the choice kept in this browser reaches a phone that forgot it');
is(new Q('auto').step(1, { ...low, activeConnections: 2 }), null, 'somebody else is watching: left alone');
is(new Q('auto').step(1, { ...low, quality: undefined }), null, 'a phone that does not say is left alone');
q = new Q('auto');
is(q.step(1, { ...low, isRecording: true }), null, 'not in the middle of a take');
is(q.step(2, low), 'HIGH', 'but after it');
q = new Q('auto'); q.choose('LOW');
is(q.step(1, idle), null, 'a tap tells the phone itself');
q.running(true, 1000); [20000, 21000, 22000].forEach((t) => q.stalled(t));
is(q.step(23000, rec), null, 'a chosen quality is never changed');
console.log((bad ? 'FAIL' : 'PASS') + ' quality.js: ' + (n - bad) + '/' + n);
process.exit(bad ? 1 : 0);
