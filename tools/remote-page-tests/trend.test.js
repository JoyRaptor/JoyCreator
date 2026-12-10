// Joybot's storage/battery trend warnings (app/src/main/assets/web/js/trend.js). Run: node tools/remote-page-tests/trend.test.js [path-to-trend.js]
const path = require('path');
const T = require(path.resolve(process.argv[2] || 'app/src/main/assets/web/js/trend.js'));
let fails = 0, passes = 0;
const check = (ok, what) => { if (ok) passes++; else { fails++; console.log('FAIL: ' + what); } };
const min = 60000;
const fill = (start, perMin, n) => Array.from({ length: n }, (_, i) => ({ t: i * min, v: start + perMin * i }));

check(JSON.stringify(T.parseUsage('42% (21.0/50.0 GB)')) === JSON.stringify({ percent: 42, usedGb: 21, totalGb: 50 }), 'parses usage text');
check(T.parseUsage('unknown') === null, 'unknown usage is null');
check(T.storageMinutes(fill(40, 1, 6), 50) === 5, 'storage filling 1 GB/min with 5 GB left: 5 minutes');
check(T.storageMinutes(fill(10, 0.01, 6), 50) === null, 'slow fill: no warning');
check(T.storageMinutes(fill(40, 0, 6), 50) === null, 'flat storage: no warning');
check(T.storageMinutes(fill(40, -1, 6), 50) === null, 'storage freeing up: no warning');
check(T.storageMinutes(fill(40, 1, 2), 50) === null, 'two samples: too little to say');
check(T.storageMinutes([{ t: 0, v: 1 }, { t: 1000, v: 5 }, { t: 2000, v: 9 }], 50) === null, 'under a minute of samples: no warning');
check(T.batteryMinutes(fill(30, -1, 6)) === 25, 'battery dropping 1%/min from 25%: 25 minutes');
check(T.batteryMinutes(fill(90, -0.2, 6)) === null, 'slow drain: no warning');
check(T.batteryMinutes(fill(30, 1, 6)) === null, 'charging up: no warning');
console.log((fails ? 'FAIL' : 'PASS') + ' trend.test ' + passes + '/' + (passes + fails));
process.exit(fails ? 1 : 0);
