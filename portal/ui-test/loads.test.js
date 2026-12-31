'use strict';
// The page loads its scripts one after another into one world. A name declared twice, in one file or in two, stops a whole
// file there, and the page stays empty; the other tests take single files and would not see it.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

for (const page of ['../ui/index.html', '../windows/ui/index.html']) {
  const file = path.join(__dirname, page);
  if (!fs.existsSync(file)) continue;
  test('every script of ' + page + ' can be read, and no name is declared twice', () => {
    const dir = path.dirname(file);
    const names = [...fs.readFileSync(file, 'utf8').matchAll(/<script[^>]* src="([^"]+)"/g)].map(m => m[1]).filter(n => fs.existsSync(path.join(dir, n)));
    assert.ok(names.length > 0, 'the scripts were found');
    const all = names.map(n => fs.readFileSync(path.join(dir, n), 'utf8'));
    names.forEach((n, i) => assert.doesNotThrow(() => new vm.Script(all[i], { filename: n }), n));
    assert.doesNotThrow(() => new vm.Script(all.join('\n;\n'), { filename: 'all of them' }));
  });
}
