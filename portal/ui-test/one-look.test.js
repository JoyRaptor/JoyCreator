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
test('the touchpad, the keys and Enter can each have their own look, and the phone wears it', () => {
  const omni = at(...java, 'PortalOmnibar.java'), skin = at(...java, 'PortalSkin.java');
  const names = [...app.match(/own=\[([^\]]*)\]\.filter/)[1].matchAll(/'(\w+)'/g)].map(m => m[1]);
  assert.deepEqual(names, ['pad', 'row', 'enter']);
  for (const n of names) assert(look.match(/new String\[\]\{("pad"[^}]*)\}/)[1].includes(`"${n}"`), n);
  assert(skin.includes('part("pad")') && omni.includes('this(c, "row")') && omni.includes('new Cap(c, "enter")'));
  const page = at('portal', 'ui', 'screens2.js').match(/SC\.keys=[\s\S]*?\}\)\}\}\};/)[0];
  assert(page.includes("box('pad','pad'") && page.includes("si:'row'") && page.includes("box('enter','shape'"));
});
test('every screen of the look page can be drawn', () => {
  const src = ['screens.js', 'screens2.js', 'padparts.js', 'padroom.js', 'pads.js'].map(f => at('portal', 'ui', f)).join('\n');
  for (const [, k] of app.match(/const SCR=.*/)[0].matchAll(/\['(\w+)','[A-Z]/g)) assert(new RegExp(`SC\\.${k}=`).test(src), k);
});
test('held sideways nothing stands across the whole width, and the wall has a color of its own', () => {
  const live = at('portal', 'ui', 'live.js'), css = at('portal', 'ui', 'home.css'), kit = at('portal', 'ui', 'kit.js');
  assert(/classList\.toggle\('aside', side\)/.test(live) && /if \(side\) return sideways\(W, H\)/.test(live));
  assert(/body\.live\.aside #livebar\{position:absolute;left:0;bottom:0;width:var\(--left/.test(css));
  assert(app.match(/DLV=\{[^}]*\}/)[0].includes('wallc:1') && app.match(/const lookOut=.*/)[0].includes("'wallc'"));
  assert(kit.includes('L.wallc==null?1:L.wallc'));
});
