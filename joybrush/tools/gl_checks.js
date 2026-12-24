// Runs every shader check that needs nothing but the shaders and the core tests' fixtures, one after another:
//   ./gradlew -p joybrush :core:jvmTest   (makes the fixtures)   then   node joybrush/tools/gl_checks.js [name ...]
// The cloud runs this after the jb-core suite (tools/cloud/run-tests.sh), because a check nobody runs goes stale: three of
// these had failed for weeks, 12-24, each missing a value the shaders had begun to ask for. CHROME= picks the browser.
const { spawnSync } = require('child_process'), path = require('path'), fs = require('fs');
const CHROME = process.env.CHROME || ['C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', '/usr/bin/google-chrome'].find(p => fs.existsSync(p));
if (!CHROME) { console.log('shader checks: 0 passed, 1 failed: no browser, set CHROME'); process.exit(1); }
const CHECKS = [['shader_check'], ['contact_check'], ['blend_gpu_check'], ['commit_blend_check'], ['stamp_skip_check'],
  ['tile_paper_gpu_check'], ['unibrush_color_check'], ['unibrush_dual_check'], ['unibrush_profile_check'],
  ['unibrush_profile_check', '--quad'], ['unibrush_sample_check']];
const only = process.argv.slice(2); let failed = 0, ran = 0;
for (const [name, ...args] of CHECKS) {
  if (only.length && !only.includes(name)) continue;
  const start = Date.now();
  const r = spawnSync(process.execPath, ['-r', path.join(__dirname, 'gl_checks_browser.js'), path.join(__dirname, name + '.js'), ...args], { encoding: 'utf8', env: { ...process.env, CHROME }, timeout: 900000, maxBuffer: 1 << 28 });
  ran++;
  const ok = r.status === 0;
  if (!ok) { failed++; console.log((r.stdout || '').slice(-1500)); console.log((r.stderr || String(r.error || '')).slice(0, 1500)); }
  console.log(`${ok ? 'PASS' : 'FAIL'} ${[name, ...args].join(' ')} (${Math.round((Date.now() - start) / 1000)} s)`);
}
console.log(`shader checks: ${ran - failed} passed, ${failed} failed`);
process.exitCode = failed || !ran ? 1 : 0;
