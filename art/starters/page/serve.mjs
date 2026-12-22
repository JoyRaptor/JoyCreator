// The starters review page, served from the repo as it stands:  node art/starters/page/serve.mjs [port]
// (caching off, so an edit shows on reload). `node art/starters/page/serve.mjs --list <file>` writes Joybot's picture script to
// <file> (outside the repo) and prints the list of files to publish.
import { createServer } from 'node:http';
import { readFile, writeFile } from 'node:fs/promises';
import { extname } from 'node:path';
import { FILES, JOYBOT, joybotJs } from './files.mjs';

if (process.argv[2] === '--list') {
  const out = process.argv[3]; if (!out) { console.error('say where to write joybot.js (a file outside the repo)'); process.exit(1); }
  await writeFile(out, joybotJs(await readFile(JOYBOT)));
  console.log(JSON.stringify(Object.keys(FILES).map((as) => ({ as, path: FILES[as] })).concat([{ as: 'joybot.js', path: out }]), null, 1)); process.exit(0);
}
const port = Number(process.argv[2]) || 8797;
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.webp': 'image/webp', '.png': 'image/png' };
createServer(async (req, res) => {
  try {
    const rel = decodeURIComponent(new URL(req.url, 'http://x').pathname).replace(/^\/+/, '') || 'index.html';
    if (rel === 'joybot.js') { res.writeHead(200, { 'content-type': TYPES['.js'], 'cache-control': 'no-store' }); res.end(joybotJs(await readFile(JOYBOT))); return; }
    const file = FILES[rel];
    if (!file) { res.writeHead(404).end('not found'); return; }
    res.writeHead(200, { 'content-type': TYPES[extname(file)] || 'application/octet-stream', 'cache-control': 'no-store' }); res.end(await readFile(file));
  } catch (e) { res.writeHead(404).end('not found'); }
}).listen(port, '127.0.0.1', () => console.log('starters page on http://127.0.0.1:' + port));
