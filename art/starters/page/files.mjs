// What the review page is made of: the path it is served at -> where that file lives in the repo.
// The pilot's own rig files are used as they are (never copied into this folder), so the page poses the starters with the same
// arithmetic the Avatar pilot and the phone port use.
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const repo = join(here, '..', '..', '..');
const al = (n) => join(repo, 'tools', 'avatarlab', n);
const st = (n) => join(here, '..', n);

export const FILES = {
  'index.html': join(here, 'index.html'),
  'page.js': join(here, 'page.js'),
  'st-kit.js': st('st-kit.js'), 'st-mouths.js': st('st-mouths.js'), 'st-faces.js': st('st-faces.js'), 'st-bodies.js': st('st-bodies.js'), 'st-rig.js': st('st-rig.js'),
  'al/al-format.js': al('al-format.js'), 'al/al-model.js': al('al-model.js'), 'al/al-solve.js': al('al-solve.js'), 'al/al-gl.js': al('al-gl.js'),
  'al/al-autorig.js': al('al-autorig.js'), 'al/al-walk.js': al('al-walk.js'), 'al/al-inputs.js': al('al-inputs.js')
};
// Joybot's own talking picture (seven frames in a row), handed to the page as text inside a script, because a published page
// may only show pictures that are inside it. Made when asked for; never kept in the repo.
export const JOYBOT = join(repo, 'app', 'src', 'main', 'assets', 'joybot', 'talk.webp');
export const joybotJs = (bytes) => 'window.JOYBOT = "data:image/webp;base64,' + bytes.toString('base64') + '";\n';
