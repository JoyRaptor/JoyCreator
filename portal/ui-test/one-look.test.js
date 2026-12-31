// One look in the whole room: whatever he can choose in the mixer, the phone's native screens must know how to draw too.
const test = require('node:test'), assert = require('node:assert'), fs = require('fs'), path = require('path');
const at = (...p) => fs.readFileSync(path.join(__dirname, '..', '..', ...p), 'utf8').replace(/\r/g, '');
const app = at('portal', 'ui', 'app.js'), java = 'app/src/main/java/cc/joycreator/portal/'.split('/').filter(Boolean);
const look = at(...java, 'PortalLook.java'), light = at(...java, 'PortalTouchLight.java');
const choices = k => { const m = app.match(new RegExp('\\n ' + k + ':\\{n:\'[^\']*\',o:\\{([^}]*)\\}')); assert(m, k); return [...m[1].matchAll(/(\w+):'/g)].map(x => x[1]); };
// the last branch of each switch, and the two ways of letting go that draw nothing in the light
const rest = { shape: ['slant'], finish: ['outline'], pad: ['outline'], touch: ['circuit'], letgo: ['fade', 'flash'], title: ['black'], small: ['plex', 'archivo'] };
for (const [k, src] of [['shape', look], ['finish', look], ['pad', look], ['title', look], ['small', look], ['touch', light], ['letgo', light]])
  test('native screens draw every choice of ' + k, () => { for (const id of choices(k)) assert(rest[k].includes(id) || src.includes(`"${id}"`), `${k}: ${id} is missing in the native look`); });
test('all levels that matter there are sent', () => {
  const sent = app.match(/const lookOut=.*/)[0];
  for (const [, id] of look.matchAll(/level\(o, "(\w+)"/g)) assert(sent.includes(`'${id}'`), id);
});
