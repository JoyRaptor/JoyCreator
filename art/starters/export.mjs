// Writes the starters into the app: node art/starters/export.mjs
// The drawings are code, so they are painted by a browser (Edge or Chrome, no window) and rigged by the pilot's own rig, then saved
// exactly as the pilot saves a character for the phone (AL.toJson), one file per body plus one for each face no body wears. What the app does with them is assets/avatar/characters.json.
// Ids are counted, not random, so the same drawings always give the same files.
import { createServer } from 'node:http';
import { spawn } from 'node:child_process';
import { existsSync, mkdtempSync } from 'node:fs';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { crc32 } from 'node:zlib';
import { FILES } from './page/files.mjs';

const OUT = join(dirname(fileURLToPath(import.meta.url)), '..', '..', 'app', 'src', 'main', 'assets', 'avatar', 'starters');
const BROWSER = [process.env.BROWSER, 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', 'C:/Program Files/Google/Chrome/Application/chrome.exe', '/usr/bin/google-chrome'].find((b) => b && existsSync(b));
if (!BROWSER) { console.error('No Edge or Chrome here: set BROWSER to one.'); process.exit(1); }

const scripts = Object.keys(FILES).filter((f) => f.endsWith('.js') && f !== 'page.js').sort((a, b) => b.startsWith('al/') - a.startsWith('al/'));      // (the rig first, as the page loads them)
const page = '<!doctype html><meta charset="utf-8"><body>' + scripts.map((s) => `<script src="/${s}"></script>`).join('') + `<script>
(async function () {
  function send(name, body) { return fetch('/put/' + name, { method: 'POST', body: body }); }
  try {
    var AL = window.AL, ST = window.ST, seq = 0;
    AL.id = function (p) { seq++; return (p || 'n') + '_s' + seq.toString(36); };
    async function put(id, ch) {
      var o = AL.toJson(ch, true); o.demo = id; delete o.starter; delete o.uid;
      await send(id + '.character.json', JSON.stringify(o));
    }
    for (var B of ST.bodies) { await put(B.id, ST.bodySource(B.id)); }
    for (var F of ST.faces) {
      if (!ST.bodies.some(function (b) { return b.face === F.id; })) await put(F.id + '-face', ST.faceSource(F.id));
    }
    await send('done', 'ok');
  } catch (e) { await send('done', String(e && e.stack || e)); }
})();
</script>`;

// A picture's text can by chance hold letters that look like an API key, which the repository's key guard (rightly) refuses. Such a
// picture gets a harmless "Comment" of a few letters inside its PNG, which moves all the text after it; the drawing is untouched.
const KEYLIKE = new RegExp((await readFile(join(dirname(fileURLToPath(import.meta.url)), '..', '..', '.githooks', 'keyguard.sh'), 'utf8')).match(/pattern='(.*)'/)[1]);
function commented(b64, n) {
  const png = Buffer.from(b64, 'base64'), body = Buffer.from('tEXtComment\0' + 'x'.repeat(n), 'latin1'), chunk = Buffer.alloc(body.length + 8);
  chunk.writeUInt32BE(body.length - 4, 0); body.copy(chunk, 4); chunk.writeUInt32BE(crc32(body), body.length + 4);
  return Buffer.concat([png.subarray(0, 33), chunk, png.subarray(33)]).toString('base64');        // (33: after the signature and the header)
}
function noKeyLike(json) {
  if (!KEYLIKE.test(json)) return json;
  const doc = JSON.parse(json), head = 'data:image/png;base64,';
  for (const [id, text] of Object.entries(doc.pictures)) {
    let t = text;
    for (let n = 1; KEYLIKE.test(t) && n < 40; n++) t = head + commented(text.slice(head.length), n);
    if (t !== text) console.log('  ' + id + ': its text looked like a key by chance, stored with a comment');
    doc.pictures[id] = t;
  }
  return JSON.stringify(doc);
}

let browser;
const server = createServer(async (req, res) => {
  const rel = decodeURIComponent(new URL(req.url, 'http://x').pathname).slice(1);
  if (req.method === 'POST' && rel.startsWith('put/')) {
    const parts = []; for await (const c of req) parts.push(c);
    const body = Buffer.concat(parts), name = rel.slice(4); res.end('ok');
    if (name === 'done') { browser.kill(); server.close(); if (String(body) !== 'ok') { console.error(String(body)); process.exit(1); } console.log('done'); process.exit(0); }
    if (!/^[a-z-]+\.character\.json$/.test(name)) return;
    await writeFile(join(OUT, name), noKeyLike(String(body))); console.log(name, Math.round(body.length / 1024) + ' KB'); return;
  }
  if (!rel) { res.writeHead(200, { 'content-type': 'text/html; charset=utf-8' }).end(page); return; }
  if (!FILES[rel]) { res.writeHead(404).end(); return; }
  res.writeHead(200, { 'content-type': 'text/javascript; charset=utf-8' }).end(await readFile(FILES[rel]));
});
await mkdir(OUT, { recursive: true });
server.listen(0, '127.0.0.1', () => {
  browser = spawn(BROWSER, ['--headless=new', '--disable-gpu', '--no-first-run', '--user-data-dir=' + mkdtempSync(join(tmpdir(), 'starters-')), 'http://127.0.0.1:' + server.address().port + '/'], { stdio: 'ignore' });
});
setTimeout(() => { console.error('The browser did not finish.'); if (browser) browser.kill(); process.exit(1); }, 100000).unref();
