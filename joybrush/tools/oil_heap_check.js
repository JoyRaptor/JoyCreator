// oil_heap_check.js — OIL-KNIFE ledger E2: does a hair brush crossing thick wet paint squeeze it up at its flanks and
// heap it ahead of where it stops? Renders the lab sheet `oilheap` headless and reads the paint's thickness (p0.a, mm).
//   node joybrush/tools/oil_heap_check.js ["Oil round"] [extra query, e.g. "pb=heap:0"]
// Needs playwright-core (NODE_PATH) and Edge, as media_render.js. Exit 0 = heaped and squeezed (both bands 15 % thicker than with
// the heap off), 1 = not, 2 = broken.
// The sheet: a blue patch from doc y 516 to 800 px, a yellow stroke down x = 760 from y 1040 that stops at y 600.
const fs = require('fs');
const http = require('http');
const path = require('path');
const { chromium } = require('playwright-core');

const root = path.join(__dirname, '..');
const types = { '.html': 'text/html', '.js': 'text/javascript', '.json': 'application/json', '.png': 'image/png',
  '.glsl': 'text/plain', '.frag': 'text/plain', '.vert': 'text/plain', '.jpg': 'image/jpeg' };

const serve = () => new Promise(resolve => {
  const server = http.createServer((req, res) => {
    const p = path.join(root, decodeURIComponent(req.url.split('?')[0]));
    if (!p.startsWith(root) || !fs.existsSync(p) || fs.statSync(p).isDirectory()) { res.writeHead(404); res.end(); return; }
    res.writeHead(200, { 'Content-Type': types[path.extname(p)] || 'application/octet-stream' });
    fs.createReadStream(p).pipe(res);
  });
  server.listen(0, '127.0.0.1', () => resolve(server));
});

(async () => {
  const tool = process.argv[2] || 'Oil round';
  const extra = process.argv[3] ? '&' + process.argv[3] : '';
  const server = await serve();
  const browser = await chromium.launch({ executablePath: process.env.CHROME || 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
    args: ['--use-angle=d3d11', '--enable-gpu', '--ignore-gpu-blocklist'] });
  // The paint is lumpy (u_lump), so every figure is a band's mean thickness, and each is compared with the same band of the
  // same sheet drawn with the heap off (&pb=heap:0), whose stroke also sets where the bands are.
  const measure = async (query, at) => {
    const page = await browser.newPage({ viewport: { width: 800, height: 600 } });
    await page.goto(`http://127.0.0.1:${server.address().port}/lab/media/index.html?test=oilheap&tool=${encodeURIComponent(tool)}${query}`);
    await page.waitForFunction('window.__done === true', null, { timeout: 180000 });
    const err = await page.evaluate('window.__error || null');
    if (err) { console.error(err); process.exit(2); }
    const r = await page.evaluate(at => {
      const p = (x, y) => window.__probe(x, y).p0;
      const yellow = k => k[2] / (k[0] + k[1] + k[2] + 1e-9);   // K: yellow absorbs blue
      const box = (x0, x1, y0, y1) => { let s = 0, n = 0; for (let y = y0; y <= y1; y += 3) for (let x = x0; x <= x1; x += 3) { s += p(x, y)[3]; n++; } return s / n; };
      if (!at) {   // where the yellow stroke ends (smallest y where its middle is yellow) and its two edges at y 720
        let end = 1040; for (let y = 1000; y >= 520; y -= 2) { if (yellow(p(760, y)) > 0.12) end = y; else if (end < 1000) break; }
        let left = 760, right = 760;
        while (left > 640 && yellow(p(left - 2, 720)) > 0.08) left -= 2;
        while (right < 880 && yellow(p(right + 2, 720)) > 0.08) right += 2;
        at = { end, left, right };
      }
      const y0 = Math.max(at.end + 30, 650), y1 = 780;   // rows where the stroke ran through the patch
      return { at, flank: (box(at.right + 2, at.right + 16, y0, y1) + box(at.left - 16, at.left - 2, y0, y1)) / 2,
        ahead: box(735, 785, at.end - 60, at.end - 6) };
    }, at);
    await page.close();
    return r;
  };
  // The lab reads only the first pb, so a pb in [extra] takes the heap switch into itself for the heap-off sheet.
  const offQuery = /(^|&)pb=/.test(extra) ? extra.replace(/(^|&)pb=([^&]*)/, (m, a, v) => `${a}pb=${v},heap:0`) : extra + '&pb=heap:0';
  const off = await measure(offQuery, null);
  const on = await measure(extra, off.at);
  await browser.close(); server.close();
  const flankRatio = on.flank / off.flank, aheadRatio = on.ahead / off.ahead;
  const ok = flankRatio > 1.15 && aheadRatio > 1.15;
  console.log(JSON.stringify({ tool, ...off.at, flankOff: +off.flank.toFixed(4), flankOn: +on.flank.toFixed(4), aheadOff: +off.ahead.toFixed(4),
    aheadOn: +on.ahead.toFixed(4), flankRatio: +flankRatio.toFixed(3), aheadRatio: +aheadRatio.toFixed(3), pass: ok }));
  process.exit(ok ? 0 : 1);
})().catch(e => { console.error(e); process.exit(2); });
