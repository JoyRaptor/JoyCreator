// Loaded before each check by gl_checks.js: off Windows there is no Direct3D, so the browser draws with its own software GL.
if (process.platform !== 'win32') {
  const { chromium } = require('playwright-core'), launch = chromium.launch.bind(chromium);
  chromium.launch = o => launch({ ...o, args: [...((o && o.args) || []).filter(a => !a.startsWith('--use-angle') && !a.startsWith('--use-gl')),
    '--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist', '--no-sandbox'] });
}
