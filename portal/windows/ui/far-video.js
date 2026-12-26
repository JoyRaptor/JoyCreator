'use strict';
// Fills <canvas id="far"> from the program's pictures (src/feed.rs), decoded here. The page itself only places it.
(() => {
  let running = null;
  const seen = window.__far = { pictures: 0, drawn: 0, asked: 0, errors: [], codec: '' };
  const hex = n => n.toString(16).padStart(2, '0');
  // "avc1." and the three bytes after the header of the parameter set that names the kind of stream.
  const codecOf = d => { for (let i = 0; i + 6 < d.length; i++) if (!d[i] && !d[i + 1] && d[i + 2] === 1 && (d[i + 3] & 31) === 7) return 'avc1.' + hex(d[i + 4]) + hex(d[i + 5]) + hex(d[i + 6]); return ''; };

  async function pump(watch) {
    let dec = null, frame = null, wantKey = true, config = null, asked = 0;
    const askKey = () => { wantKey = true; if (performance.now() - asked > 500) { asked = performance.now(); seen.asked++; cmd('watch_key', { watch }).catch(() => {}); } };
    const close = () => { if (dec && dec.state !== 'closed') dec.close(); dec = null; };
    // Only the newest picture is drawn; every one is closed.
    const paint = () => { const f = frame; frame = null; if (!f) return; const c = document.getElementById('far'); if (c && S.watch === watch) { if (c.width !== f.displayWidth || c.height !== f.displayHeight) { c.width = f.displayWidth; c.height = f.displayHeight; } c.getContext('2d').drawImage(f, 0, 0); seen.drawn++; } f.close(); };
    const output = f => { if (frame) frame.close(); else requestAnimationFrame(paint); frame = f; };
    const start = data => {
      const codec = codecOf(data) || (config && codecOf(config)); if (!codec) return false;
      seen.codec = codec; close();
      dec = new VideoDecoder({ output, error: e => { seen.errors.push(String(e.message)); close(); askKey(); } });
      dec.configure({ codec, optimizeForLatency: true, colorSpace: { primaries: 'bt709', transfer: 'bt709', matrix: 'bt709', fullRange: false } });
      return true;
    };
    while (S.watch === watch) {
      let b;
      try { b = await (await fetch('/video?watch=' + encodeURIComponent(watch), { cache: 'no-store' })).arrayBuffer(); } catch (e) { seen.errors.push(String(e.message)); await new Promise(r => setTimeout(r, 200)); continue; }
      const v = new DataView(b);
      for (let i = 0; i < b.byteLength && S.watch === watch;) {
        const kind = v.getUint8(i++);
        if (kind === 1) { const n = v.getUint32(i + 8, true); config = new Uint8Array(b, i + 12, n); i += 12 + n; wantKey = true; }
        else if (kind === 2) {
          const key = !!v.getUint8(i), time = Number(v.getBigUint64(i + 1, true)), n = v.getUint32(i + 9, true), data = new Uint8Array(b, i + 13, n); i += 13 + n;
          seen.pictures++;
          if (!key && dec && dec.decodeQueueSize > 8) askKey();
          if (wantKey && !key) continue;
          try { if (key && wantKey) { if (!start(data)) { askKey(); continue; } wantKey = false; } if (!dec) { askKey(); continue; } dec.decode(new EncodedVideoChunk({ type: key ? 'key' : 'delta', timestamp: time, data })); } catch (e) { seen.errors.push(String(e.message)); close(); askKey(); }
        } else if (kind === 4) askKey();
        else break;
      }
    }
    close(); if (frame) frame.close(); frame = null;
  }

  setInterval(() => { if (S.watch && S.state === 'started' && S.watch !== running) { running = S.watch; pump(running); } }, 30);
  // Full screen in the page only fills the window: the window has to follow.
  document.addEventListener('fullscreenchange', () => cmd('far_full', { on: !!document.fullscreenElement }).catch(() => {}));
})();
