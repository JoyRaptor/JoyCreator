// Draw a MusicScape look on this PC with a real song, to pictures or a film: the app's own shaders, looks and
// knobs (app/src/main/assets/vislab) through the web engine, in Edge or Chrome without a window.
//
//   node tools/vislab-web/render.mjs --look northern-lights --at 12,40,70 --out C:/Temp/shots
//   node tools/vislab-web/render.mjs --look northern-lights --film 20,12 --fps 30 --out C:/Temp/shots
//   ... --size 1280x720 (default), 720x1280 ...      --song <any sound file> (default: the demo song)
//   ... --set "Mountains.height=1.2;post.bloom=0.4;palette=#3CFFB4,#23D5C7,#3E8BFF,#8B5CFF,#E0AAFF"
//   ... --only "Aurora,Stars" (draw just these layers)   --silent (no music at all)   --bench (GPU time a frame)
//   ... --live (as from a microphone: the look does not know what comes next)
//
// The song is heard as Studio hears it: 22050 Hz mono, 2048-point spectrum, 60 steps a second from its start, so the
// same moment always gives the same picture. Needs ffmpeg on the PATH. Nothing is installed and nothing leaves the PC.
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import http from 'node:http';
import { spawn, spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const args = {};
for (let i = 2; i < process.argv.length; i++) {
  const a = process.argv[i];
  if (!a.startsWith('--')) continue;
  const next = process.argv[i + 1];
  if (next === undefined || next.startsWith('--')) args[a.slice(2)] = true;
  else { args[a.slice(2)] = next; i++; }
}
const assets = args.assets ? path.resolve(args.assets) : path.resolve(here, '../../app/src/main/assets/vislab');
const read = (p) => fs.readFileSync(p, 'utf8');
const look = args.look || 'northern-lights';
const lookFile = fs.existsSync(look) ? look : path.join(assets, 'scenes', look + '.vis.json');
const [W, H] = String(args.size || '1280x720').split('x').map(Number);
const out = path.resolve(args.out || path.join(os.tmpdir(), 'vislab-shots'));
const tag = args.tag || path.basename(lookFile).replace('.vis.json', '');
const fps = Number(args.fps || 30);
fs.mkdirSync(out, { recursive: true });

// ---- the song, as Studio hears it ----
const RATE = 22050;
const song = args.song || path.join(assets, 'demo', 'vislab_demo.m4a');
let pcm = Buffer.alloc(RATE * 4 * 120);
if (!args.silent) {
  const r = spawnSync('ffmpeg', ['-v', 'error', '-i', song, '-ac', '1', '-ar', String(RATE), '-f', 'f32le', '-'], { maxBuffer: 1 << 30 });
  if (r.status !== 0) { console.error('ffmpeg could not read ' + song + '\n' + r.stderr); process.exit(1); }
  pcm = r.stdout;
}

// ---- what the page needs ----
const shaders = {};
for (const f of fs.readdirSync(path.join(assets, 'shaders'))) shaders[f] = read(path.join(assets, 'shaders', f));
const scene = JSON.parse(read(lookFile));
const job = {
  W, H, RATE, fps, tag,
  at: args.film ? [] : String(args.at || '12,40').split(',').map(Number),
  film: args.film ? String(args.film).split(',').map(Number) : null,
  set: typeof args.set === 'string' ? args.set : '',
  only: typeof args.only === 'string' ? args.only.split(',') : null,
  bench: !!args.bench,
  live: !!args.live
};

function page() {
  const J = JOB, log = (m) => fetch('/log', { method: 'POST', body: String(m) });
  const srgb = (hex) => hex;
  (async () => {
    try {
      const A = await (await fetch('/assets.json')).json();
      const song = new Float32Array(await (await fetch('/pcm')).arrayBuffer());
      const scene = A.scene;
      for (const s of J.set.split(';').filter(Boolean)) {
        const [k, v] = s.split('=');
        if (k === 'palette') { scene.palette = v.split(',').map(srgb); continue; }
        if (k === 'background') { scene.background = v; continue; }
        const dot = k.lastIndexOf('.'), who = k.slice(0, dot), knob = k.slice(dot + 1);
        if (who === 'post') { scene.post = scene.post || { p: {} }; scene.post.p[knob] = Number(v); continue; }
        const L = scene.layers.find((l) => l.name === who || l.type === who);
        if (!L) { await log('no layer called ' + who); continue; }
        if (['opacity', 'react', 'soft', 'x', 'y', 'size', 'turn', 'res', 'seed', 'add'].includes(knob)) L[knob] = Number(v);
        else L.p[knob] = Number(v);
      }
      if (J.only) scene.layers = scene.layers.filter((l) => J.only.includes(l.name) || J.only.includes(l.type));
      const c = document.createElement('canvas');
      c.width = J.W; c.height = J.H;
      const gl = c.getContext('webgl2', { alpha: false, antialias: false, preserveDrawingBuffer: true, powerPreference: 'high-performance' });
      const dbg = gl.getExtension('WEBGL_debug_renderer_info');
      await log('GPU ' + (dbg ? gl.getParameter(dbg.UNMASKED_RENDERER_WEBGL) : '?'));
      const engine = new VisEngine(gl, { types: A.types, shaders: A.shaders });
      engine.onError = (l, e) => log('BROKEN ' + (l.name || l.type) + ': ' + e.message);
      engine.setScene(scene);

      // The spectrum: Blackman window, FFT, dB, smoothed by nothing (SpectrumAnalyzer.java).
      const N = 2048, win = new Float32Array(N), re = new Float64Array(N), im = new Float64Array(N);
      for (let i = 0; i < N; i++) { const x = 2 * Math.PI * i / N; win[i] = 0.42 - 0.5 * Math.cos(x) + 0.08 * Math.cos(2 * x); }
      const fft = () => {
        for (let i = 1, j = 0; i < N; i++) {
          let bit = N >> 1;
          for (; j & bit; bit >>= 1) j ^= bit;
          j ^= bit;
          if (i < j) { let t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; }
        }
        for (let len = 2; len <= N; len <<= 1) {
          const ang = -2 * Math.PI / len, half = len >> 1;
          for (let k = 0; k < half; k++) {
            const wr = Math.cos(ang * k), wi = Math.sin(ang * k);
            for (let i = k; i < N; i += len) {
              const b = i + half, vr = re[b] * wr - im[b] * wi, vi = re[b] * wi + im[b] * wr;
              re[b] = re[i] - vr; im[b] = im[i] - vi; re[i] += vr; im[i] += vi;
            }
          }
        }
      };
      const ex = new VisAudio.FeatureExtractor(J.RATE, N);
      const db = new Float32Array(N / 2), wave = new Float32Array(N);
      let step = 0, f = null, map = null;
      const listen = (ex) => {
        const end = Math.round(step / 60 * J.RATE);
        for (let i = 0; i < N; i++) { const s = end - N + i; wave[i] = s >= 0 && s < song.length ? song[s] : 0; re[i] = wave[i] * win[i]; im[i] = 0; }
        fft();
        for (let i = 0; i < N / 2; i++) db[i] = 20 * Math.log10(Math.hypot(re[i], im[i]) / N + 1e-12);
        return ex.update(db, wave, null, 1 / 60);
      };
      const hear = () => { step++; f = listen(ex); engine.hearLand(f, 1 / 60); };
      // A recorded song is heard to its end first, as Studio does; --live knows only what has been heard.
      if (!J.live) {
        const first = new VisAudio.FeatureExtractor(J.RATE, N), end = Math.floor(song.length / J.RATE * 60);
        map = new VisScore.SongMap();
        for (step = 1; step <= end; step++) map.hear(listen(first), 1 / 60);
        map.finish();
        step = 0;
        engine.setSong(map, () => step / 60);
      }
      const send = async (name) => {
        // Text, not a Blob: the browser keeps Blobs until it tidies up, and after some 380 of them every send failed.
        await fetch('/shot?name=' + encodeURIComponent(name), { method: 'POST', body: c.toDataURL('image/png').split(',')[1] });
      };
      // Living layers (snow, trails) need the seconds before a moment drawn too; the rest only needs to be heard.
      const upTo = (t, warm) => {
        while (step < Math.round(t * 60)) {
          hear();
          if (step > Math.round(t * 60) - warm) { engine.time = (step - 1) / 60; engine.render(f, 1 / 60, J.W, J.H); }
        }
      };
      if (J.film) {
        const [from, len] = J.film, n = Math.round(len * J.fps);
        upTo(from, 360);
        if (!f) hear();                       // from the very start: nothing heard yet
        for (let i = 0; i < n; i++) {
          const t = from + i / J.fps, was = step;
          while (step < Math.round(t * 60)) hear();
          engine.time = was / 60;
          engine.render(f, Math.max(0, (step - was) / 60), J.W, J.H);
          await send('f' + String(i).padStart(5, '0'));
        }
      } else {
        for (const t of J.at) {
          upTo(t, 360);
          await send(J.tag + '-' + String(t).replace('.', '_') + 's');
        }
      }
      if (J.bench) {
        const px = new Uint8Array(4), run = (k) => {
          const t0 = performance.now();
          for (let i = 0; i < k; i++) { engine.render(f, 1 / 60, J.W, J.H); }
          gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, px);
          return (performance.now() - t0) / k;
        };
        run(30);
        const whole = run(120);
        await log('BENCH all layers ' + whole.toFixed(2) + ' ms a frame at ' + J.W + 'x' + J.H);
        for (const l of scene.layers) {
          l.on = false; run(10);
          const t = run(120);
          l.on = true;
          await log('BENCH   ' + (l.name || l.type) + ' ' + (whole - t).toFixed(2) + ' ms');
        }
      }
      if (engine.errors.length) await log('ERRORS ' + engine.errors.join(' | '));
    } catch (e) { await log('FAILED ' + (e && e.stack || e)); }
    await fetch('/done', { method: 'POST', body: '' });
  })();
}

const html = '<!doctype html><meta charset="utf-8"><body><script>'
  + read(path.join(here, 'vislab-engine.js')).replace(/<\//g, '<\\/') + '</script><script>'
  + read(path.join(here, 'vislab-audio.js')).replace(/<\//g, '<\\/') + '</script><script>'
  + read(path.join(here, 'vislab-score.js')).replace(/<\//g, '<\\/') + '</script><script>'
  + read(path.join(here, 'vislab-words.js')).replace(/<\//g, '<\\/') + '</script><script>const JOB = '
  + JSON.stringify(job) + ';(' + page + ')();</script></body>';

let bad = 0, finish;
const finished = new Promise((r) => { finish = r; });
const frames = path.join(out, tag + '-frames');
if (job.film) { fs.rmSync(frames, { recursive: true, force: true }); fs.mkdirSync(frames, { recursive: true }); }
const server = http.createServer((q, s) => {
  const u = new URL(q.url, 'http://x'), parts = [];
  q.on('data', (d) => parts.push(d));
  q.on('end', () => {
    const body = Buffer.concat(parts);
    if (u.pathname === '/') { s.setHeader('content-type', 'text/html'); s.end(html); return; }
    if (u.pathname === '/assets.json') { s.end(JSON.stringify({ types: JSON.parse(read(path.join(assets, 'types.json'))), shaders, scene })); return; }
    if (u.pathname === '/pcm') { s.end(pcm); return; }
    if (u.pathname === '/log') { const m = body.toString(); if (/^(BROKEN|FAILED|ERRORS|no layer)/.test(m)) bad++; console.log(m); s.end(); return; }
    if (u.pathname === '/shot') {
      const name = path.basename(u.searchParams.get('name'));
      const to = path.join(job.film ? frames : out, name + '.png');
      fs.writeFileSync(to, Buffer.from(body.toString('latin1'), 'base64'));
      if (!job.film) console.log(to);
      s.end(); return;
    }
    if (u.pathname === '/done') { s.end(); finish(); return; }
    s.statusCode = 404; s.end();
  });
});
await new Promise((r) => server.listen(0, '127.0.0.1', r));
const browsers = [process.env.VISLAB_BROWSER, 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', 'C:/Program Files/Microsoft/Edge/Application/msedge.exe',
  'C:/Program Files/Google/Chrome/Application/chrome.exe', '/opt/pw-browsers/chromium', '/usr/bin/chromium', '/usr/bin/google-chrome'];
const exe = browsers.find((b) => b && fs.existsSync(b));
if (!exe) { console.error('no Edge or Chrome found; set VISLAB_BROWSER'); process.exit(1); }
const profile = fs.mkdtempSync(path.join(os.tmpdir(), 'vislab-render-'));
const child = spawn(exe, ['--headless=new', '--no-first-run', '--disable-extensions', '--user-data-dir=' + profile,
  '--enable-gpu', '--ignore-gpu-blocklist', '--disable-background-timer-throttling', 'http://127.0.0.1:' + server.address().port + '/'], { stdio: 'ignore' });
const late = setTimeout(() => { console.error('gave up after ' + (args.limit || 600) + ' s'); bad++; finish(); }, Number(args.limit || 600) * 1000);
await finished;
clearTimeout(late);
child.kill();
server.close();
server.closeAllConnections();
await new Promise((r) => setTimeout(r, 500));
try { fs.rmSync(profile, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 }); } catch { /* Edge still holds it: the temp folder's */ }
if (job.film && !bad) {
  const film = path.join(out, tag + '.mp4');
  const r = spawnSync('ffmpeg', ['-v', 'error', '-y', '-framerate', String(fps), '-i', path.join(frames, 'f%05d.png'),
    ...(args.silent ? [] : ['-ss', String(job.film[0]), '-t', String(job.film[1]), '-i', song, '-c:a', 'aac', '-b:a', '192k']),
    '-c:v', 'libx264', '-crf', '16', '-preset', 'medium', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', '-shortest', film], { stdio: 'inherit' });
  if (r.status === 0) { console.log(film); if (!args.keep) fs.rmSync(frames, { recursive: true, force: true }); } else bad++;
}
process.exit(bad ? 1 : 0);
