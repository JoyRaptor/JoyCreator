// Controls: the home of the pads, a honeycomb of hexagons, and the one that runs. It lies in the drawer above the page's own touchpad,
// or fills the whole screen. Here is where everything lies and what a finger does there; the parts of a pad are padroom.js, the page
// around it is live.js. The upper half has no screen in it (tested in portal/ui-test).
(function (root) {
  'use strict';
  const SQ = Math.sqrt(3);

  // The small home: rows that begin at the left and go on to the right. Add and AutoX stand side by side on top, then his own, down
  // and to the right. Two rows, unless he pulls the region much taller. Places are from the region's own upper left corner.
  function small(n, h) {
    const R = 44, px = R * SQ + 7, rp = R * 1.5 + 7, need = 2 * R, room = h - 8, rows = room < need + rp ? 1 : Math.max(2, 1 + Math.floor((room - 40 - need) / rp)), y0 = (h - need - (rows - 1) * rp) / 2 + R, at = [];
    const slot = i => rows < 2 ? i : i === 1 ? rows : i > 1 && i <= rows ? i - 1 : i;
    for (let i = 0; i < n; i++) { const s = slot(i), row = s % rows; at.push([R * SQ / 2 + Math.floor(s / rows) * px + (row % 2) * px / 2, y0 + row * rp]); }
    return { at, R, rows, end: Math.max(...at.map(q => q[0])) + R };
  }
  // The whole screen: rows of so many and one fewer, with the full names under them.
  function whole(n, W, land) {
    const px = land ? 100 : Math.min(98, (W - 14) / 4), R = land ? 41 : Math.min(47, px * .485), rp = 2 * R + (land ? 34 : 32), most = Math.max(2, Math.floor((W - (land ? 40 : 12)) / px)), y0 = (land ? 66 : 92) + R, at = [];
    for (let i = 0, row = 0; i < n; row++) { const m = row % 2 ? most - 1 : most; for (let k = 0; k < m && i < n; k++, i++) at.push([W / 2 + (k - (m - 1) / 2) * px, y0 + row * rp]); }
    return { at, R, px, end: Math.max(...at.map(q => q[1])) + R + 34 };
  }
  // How tall the drawer wants to be as long as he has not said it himself: two rows of hexagons, or room for a pad.
  const HOME_H = 196, wish = (running, H) => running ? Math.max(HOME_H, Math.min(270, H * .5 - 134)) : HOME_H;

  const api = { small, whole, wish };
  if (typeof module === 'object' && module.exports) { module.exports = api; return; }
  if (!root.__portalNative || !root.PadRoom || typeof SC === 'undefined') return;

  // ---------------------------------------------------------------- on the screen
  const room = root.PadRoom, stage = document.getElementById('stage'), still = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const inn = (q, x, y, m = 0) => !!q && x >= q[0] - m && x <= q[0] + q[2] + m && y >= q[1] - m && y <= q[1] + q[3] + m;
  const ADD = { id: 'add', add: 1 }, AUTO = { id: 'auto', auto: 1 };
  let env = { computer: () => '', relay() {}, on: () => false, standing: () => ({ is: '' }), forward() {}, open() {}, opening: () => false, lacks: () => false, opens: () => false };
  let full = 0, f = 0;                             // the whole screen, and how far it is on its way there
  let run = null, r = 0, rT = 0, opened = 0, tapped = null;       // 'auto' or a pad's key; how far it has come out of its cell; when it was tapped
  let ed = null;                                   // while a pad is changed where it stands: how it was before, to come back to
  let menu = null, drag = null, held = null, scr = 0, vel = 0, come = '', land = false, box = [14, 134, 384, 196], sign = null, plans = '', order = '', PS = small(2, 196), PF = whole(2, 412, false);
  const pos = new Map(), keyOf = p => p.add || p.auto ? p.id : room.keyOf(p), cells = () => [ADD, AUTO, ...room.list()];
  const ease = (a, b, dt, t) => still || Math.abs(a - b) < .0015 ? b : mix(a, b, 1 - Math.exp(-dt / t));
  const byKey = k => cells().find(p => keyOf(p) === k), lead = () => byKey(run) || (run === 'new' ? ADD : AUTO);

  // A place for every cell, in the small and in the full home; it glides there. `from`: the others make room, the nearest first.
  function place(now, from = -1) {
    const L = cells(), live = new Set(L.map(keyOf));
    PS = small(L.length, box[3]); PF = whole(L.length, W, land);
    for (const k of pos.keys()) if (!live.has(k)) pos.delete(k);
    L.forEach((p, i) => {
      let o = pos.get(keyOf(p));
      if (!o) pos.set(keyOf(p), o = { s: PS.at[i].slice(), f: PF.at[i].slice(), wait: 0, pop: now ? 1 : 0 });
      o.ts = PS.at[i]; o.tf = PF.at[i];
      if (now || still) { o.s = o.ts.slice(); o.f = o.tf.slice(); o.pop = 1; o.wait = 0; } else if (from >= 0) o.wait = Math.abs(i - from) * 26;
    });
    scr = clamp(scr, 0, most());
  }
  const most = () => Math.max(0, full ? PF.end - (H - (land ? 8 : 52)) : PS.end - box[2]);
  const where = p => { const o = pos.get(keyOf(p)); return { x: mix(box[0] + o.s[0] - (full ? 0 : scr), o.f[0], f), y: mix(box[1] + o.s[1], o.f[1] - (full ? scr : 0), f), R: mix(PS.R, PF.R, f) }; };
  const target = p => { const o = pos.get(keyOf(p)); return full ? [o.tf[0], o.tf[1] - scr] : [box[0] + o.ts[0] - scr, box[1] + o.ts[1]]; };
  const hexagon = (x, y, R) => poly([0, 1, 2, 3, 4, 5].map(i => [x + Math.cos(Math.PI / 6 + i * TAU / 6) * R, y + Math.sin(Math.PI / 6 + i * TAU / 6) * R, R * .2]));

  // ---------- one cell, painted once and then only moved
  let sprites = {}, wearing = '';
  const isFront = p => !!p && !p.add && !p.auto && !!PadBook.match([p], room.front_().app, room.front_().title);
  function mark(c, p, x, y, s) {
    const i = room.icon(p);
    if (!i || i.pic && !i.pic.naturalWidth) return false;
    if (i.pic) { c.save(); c.imageSmoothingQuality = 'high'; const k = Math.min(s / i.pic.naturalWidth, s / i.pic.naturalHeight), w = i.pic.naturalWidth * k, h = i.pic.naturalHeight * k; c.drawImage(i.pic, x - w / 2, y - h / 2, w, h); c.restore(); } else icon(c, i.sign, x, y, s * .86, '#fff');
    return true;
  }
  // lit: its program is in front. 0: it is not. -1: it is not open.
  function sprite(p, lit) {
    const wear = JSON.stringify([S.small, S.color, LV.glow, LV.edge, LV.vivid, LV.round]);
    if (wear !== wearing) { wearing = wear; sprites = {}; }
    const best = p.auto && room.best(), i = !p.add && (best || !p.auto) && room.icon(best || p), key = [keyOf(p), lit, p.name, best && keyOf(best), i ? i.sign || !!i.pic.naturalWidth && i.pic.src.length : 0].join('|');
    if (sprites[key]) return sprites[key];
    const Q = Math.min(3, devicePixelRatio || 1), R = 50, s = 144, k = document.createElement('canvas'), c = k.getContext('2d'), x = s / 2, y = s / 2, P = hexagon(x, y, R), In = hexagon(x, y, R - 5);
    k.width = k.height = Math.round(s * Q); c.scale(k.width / s, k.height / s); c.lineJoin = 'round';
    if (p.add) {
      c.setLineDash([5, 6]); c.lineWidth = 1.5; c.strokeStyle = W1(.62); c.stroke(P); c.setLineDash([]);
      c.lineWidth = 1.6; c.lineCap = 'round'; c.strokeStyle = '#fff'; c.beginPath(); c.moveTo(x - 12, y); c.lineTo(x + 12, y); c.moveTo(x, y - 12); c.lineTo(x, y + 12); c.stroke();
      return sprites[key] = k;
    }
    const shut = lit < 0, g = gr(c, x - R, y - R, x + R, y + R, shut ? ['#8d86ad', '#8d86ad'] : p.auto ? PAL : room.colors(p));
    if (lit > 0) halo(c, P, g, 1);
    c.lineWidth = 1.1; c.strokeStyle = W1(.3); c.stroke(P);
    if (!shut) { c.fillStyle = g(lit ? .42 : .26); c.fill(In); c.save(); c.clip(In); for (const [w, a] of [[26, .1], [14, .16]]) { c.lineWidth = w; c.strokeStyle = g(a); c.stroke(In); } c.restore(); }
    c.lineWidth = 1.9; c.strokeStyle = g(1); c.stroke(In);
    if (shut) { c.filter = 'grayscale(1)'; c.globalAlpha = .75; }
    if (p.auto) { T(c, 'AutoX', x, y + (best ? -15 : 0), 15, '#fff', 'center', 1, 74); if (best) mark(c, best, x, y + 13, 30) || T(c, best.name, x, y + 13, 12, '#fff', 'center', 1, 70); }
    else if (!mark(c, p, x, y, 46)) { const w = p.name.trim().split(/\s+/)[0] || '?'; c.font = 'expanded 800 22px Archivo'; c.font = `expanded 800 ${Math.max(9, Math.min(22, 22 * 62 / c.measureText(w).width))}px Archivo`; c.fillStyle = '#fff'; c.textAlign = 'center'; c.textBaseline = 'middle'; c.fillText(w, x, y + 1, 70); }
    return sprites[key] = k;
  }
  const put = (c, p, x, y, R, a = 1, lit = 0) => { const s = R / 50 * 144; c.save(); c.globalAlpha *= a; c.drawImage(sprite(p, +lit), x - s / 2, y - s / 2, s, s); c.restore(); };

  // Larger and smaller: an arrow to the lower right corner it stands in and one to the upper left, both ways round.
  function corners(c, x, y, s, into) {
    c.save(); c.strokeStyle = '#e9e5ff'; c.lineWidth = 2; c.lineCap = c.lineJoin = 'round';
    const h = s / 2, g = 2.6, k = s * .36, tip = into ? g : h, end = into ? h : g, e = into ? 1 : -1;
    for (const d of [1, -1]) { const X = (u, v) => [x + d * u, y + d * v]; c.beginPath(); c.moveTo(...X(end, end)); c.lineTo(...X(tip, tip)); c.moveTo(...X(tip + e * k, tip)); c.lineTo(...X(tip, tip)); c.lineTo(...X(tip, tip + e * k)); c.stroke(); }
    c.restore();
  }

  // ---------- the name of the running pad: a title like the page's own, in its style, only smaller
  const name = document.createElement('div');
  name.style.cssText = 'position:absolute;left:0;top:0;height:40px;transform-origin:0 50%;pointer-events:none;z-index:3;display:none';
  name.innerHTML = '<h1 class="ti" style="left:0;top:50%;translate:0 -50%"></h1>';
  stage.append(name);
  let nameW = 0, nameAs = '';
  const at_ = () => f < .5 ? { ix: box[0] + 20, iy: box[1] + 25, iR: 21.5, x: box[0] + 48, y: box[1] + (run === 'auto' ? 30 : 26), s: run === 'auto' ? 18 : 19 } : { ix: 36, iy: 35, iR: 24, x: 68, y: run === 'auto' ? 40 : 35, s: run === 'auto' ? 24 : 27 };
  function title(d, n, room_, a) {
    name.style.display = a > .01 && d && !room.seeking ? '' : 'none';
    if (!d || a <= .01) return;
    const h = name.firstChild, as_ = d.name + '|' + S.title;
    if (nameAs !== as_) { nameAs = as_; h.className = 'ti ' + S.title; h.textContent = d.name; }
    const w = h.offsetWidth || 1, k = Math.min(n.s / 30, room_ / w);
    nameW = w * k;
    name.style.opacity = a;
    name.style.transform = `translate(${n.x}px,${n.y - 20}px) scale(${k})`;
  }

  // ---------- the whole picture. In the drawer the region is given, on the whole screen it is null.
  let button = null;                                // the one button there may be in place of a pad
  function draw(c, region) {
    land = W > H * 1.3 && H < 440;
    if (region) box = region;
    const keys = cells().map(keyOf).join(), as_ = [box.join(), W, H, land].join();
    if (as_ !== plans) { plans = as_; order = keys; place(1); } else if (order !== keys) { order = keys; place(0); }
    const E = r * r * (3 - 2 * r), d = run && room.cur(), page = room.page();
    c.save();
    if (region && f < .02) { c.beginPath(); c.rect(box[0] < 20 ? 0 : box[0] - 6, box[1] - 4, (box[0] + box[2] > W - 20 ? W : box[0] + box[2] + 4) - (box[0] < 20 ? 0 : box[0] - 6), box[3] + 10); c.clip(); }
    if (r < .995 && !page) home(c, E);
    c.restore();
    // What slides under the title or under the grip fades out; the wallpaper is behind this canvas and stays.
    if (full && !run && most() > 0) for (const [y0, y1, t] of land ? [[0, 62, scr]] : [[0, 84, scr], [H, H - 64, most() - scr]]) if (t > 1) {
      const g = c.createLinearGradient(0, y0, 0, y1);
      g.addColorStop(0, '#000'); g.addColorStop(.72, '#000'); g.addColorStop(1, '#0000');
      c.save(); c.globalCompositeOperation = 'destination-out'; c.fillStyle = g; c.fillRect(0, Math.min(y0, y1), W, Math.abs(y1 - y0)); c.restore();
    }
    button = null;
    if (run && r > .02 && !page) { c.save(); if (room.seeking) c.translate(0, -9999); running(c, d, E); c.restore(); }   // while a film is sought, its page has the whole screen
    else title(null);
    if (ed && full) sign = null;
    if (!page && !ed) {
      const Y = H - 24;
      if (full && !land) {
        const g = held && held.k === 'grip';
        c.save(); c.globalAlpha = .8 * f; c.lineCap = c.lineJoin = 'round'; c.strokeStyle = g ? PAL[0] : '#a9a3c6'; c.lineWidth = 2;
        c.beginPath(); c.moveTo(W / 2 - 58, Y); c.lineTo(W / 2 - 24, Y); c.moveTo(W / 2 + 24, Y); c.lineTo(W / 2 + 58, Y); c.stroke();
        c.lineWidth = 3; c.beginPath(); c.moveTo(W / 2 - 13, Y - 4); c.lineTo(W / 2, Y + 4); c.lineTo(W / 2 + 13, Y - 4); c.stroke(); c.restore();
        const q = root.padSays && root.padSays();
        if (q) T(c, q, W / 2, Y - 22, 15, '#fff', 'center');
      }
      if (full) sign = land ? [W - 118, 11, 48, 48] : [W - 52, H - 48, 52, 48];
      if (sign) { c.save(); c.globalAlpha = .92; corners(c, sign[0] + sign[2] / 2 - (land && full || sign[2] < 50 ? 0 : 2), sign[1] + sign[3] / 2, 17, !!full); c.restore(); }
      if (full && !run && room.unknown()) T(c, 'Some pads need a newer Joy Portal', W / 2, H - 58, 12.5, FAINT, 'center', 0, W - 30);
    }
    if (!region) over(c);
  }
  // What lies above everything: the pad he drags, and the three things under a held one. In the drawer live.js asks for it last, when
  // the grip and the sign beside it are drawn.
  function over(c) {
    if (drag && byKey(drag.k)) { const p = byKey(drag.k); c.save(); c.shadowColor = '#000'; c.shadowBlur = 26; c.shadowOffsetY = 14; put(c, p, drag.x, drag.y, where(p).R * 1.18, 1, 1); c.restore(); }
    if (menu) menuDraw(c);
  }

  // The full name, on two lines when it is long.
  function under(c, t, x, y, fill, b) {
    const max = PF.px - 4, w = t.split(' ');
    c.font = b ? bold(SMALL[S.small](13)) : SMALL[S.small](13);
    let n = w.length;
    while (n > 1 && c.measureText(w.slice(0, n).join(' ')).width > max) n--;
    T(c, w.slice(0, n).join(' '), x, y, 13, fill, 'center', b, max);
    if (n < w.length) T(c, w.slice(n).join(' '), x, y + 14, 13, fill, 'center', b, max);
  }
  function home(c, E) {
    const all = cells(), me = run && lead(), dg = drag && byKey(drag.k);
    c.save();
    c.globalAlpha = clamp(1 - E * 1.7);
    if (me) { const q = where(me), z = 1 + E * 1.5; c.translate(q.x, q.y); c.scale(z, z); c.translate(-q.x, -q.y); }
    if (dg) { const q = target(dg); c.save(); c.setLineDash([4, 6]); c.lineWidth = 1.6; c.strokeStyle = room.colors(dg)[0]; c.stroke(hexagon(q[0], q[1], (full ? PF.R : PS.R) * .94)); c.restore(); }
    for (const p of all) {
      if (p === dg || p === me && r > .02) continue;
      const q = where(p), o = pos.get(keyOf(p));
      if (q.x < -70 || q.x > W + 70 || q.y < -70 || q.y > H + 70) continue;
      const m = menu && menu.k === keyOf(p), dim = menu && !m ? .45 : 1;
      put(c, p, q.x, q.y, q.R * o.pop * (m ? 1.1 : 1), dim, isFront(p));
      if (f > .4 && !p.auto) { c.save(); c.globalAlpha *= clamp((f - .4) / .5) * dim; under(c, p.add ? 'Add' : p.name, q.x, q.y + q.R + 12, p.add ? FAINT : '#fff', !p.add); c.restore(); }
    }
    c.restore();
  }

  function running(c, d, E) {
    const n = at_(), src = where(lead()), a = clamp(r * 2 - 1), bd = room.building(), wide = bd ? bd.small || land : f < .5 || land, tabs = d && d.tabs, is = d ? env.standing(d).is : '', dead = is === 'closed' && !bd;
    // The icon goes from its cell to its place beside the name.
    const ix = mix(src.x, n.ix, E), iy = mix(src.y, n.iy, E), iR = mix(src.R, n.iR, E), who = d || byKey(run) || AUTO, lit = is === 'front';
    if (lit) { const g = c.createRadialGradient(ix, iy, iR * .7, ix, iy, iR * 2), C = room.colors(d)[0]; g.addColorStop(0, col(C, .44)); g.addColorStop(1, col(C, 0)); c.save(); c.globalAlpha *= E; c.fillStyle = g; c.fillRect(ix - iR * 2, iy - iR * 2, iR * 4, iR * 4); c.restore(); }
    put(c, who, ix, iy, iR, is === 'behind' && !bd ? mix(1, .36, E) : 1, dead ? -1 : lit);
    room.off(dead);
    const end = full ? W - (land ? 126 : 70) : box[0] + box[2], tw = tabs && !dead ? Math.min((end - n.x) * .62, tabs.length * 78) : 0;
    // While it is changed: a pen behind the name, and room for the magnet, Undo and Done.
    const why = dead && closed(d), ow = why && why[1] ? 88 : 0;
    title(d || byKey(run) || { name: 'AutoX' }, why ? { ...n, y: n.y - 7 } : n, (why ? end - ow - 12 : bd ? W - 244 - (land ? tw : 0) : full && !land ? end : end - tw - 12) - n.x, a);
    if (bd) { c.save(); c.globalAlpha = a; icon(c, 'pen', n.x + nameW + 15, n.y, 17, '#cfc9ea'); c.restore(); }
    if (run === 'auto' && d) { c.save(); c.globalAlpha = a; T(c, 'AutoX', n.x + 1, n.y - n.s * .5 - 7, 11.5, PAL[0], 'left', 1); c.restore(); }
    // Its program is not open: that is said in the head, with Open beside it, so that the pad below is free to be seen.
    if (why && a > .01) {
      c.save(); c.globalAlpha = a;
      T(c, why[0], n.x + 1, n.y + n.s * .5 + 7, 13, '#e6e2f6', 'left', 0, end - ow - 12 - n.x);
      if (ow) { button = { q: [end - ow, n.y - 20, ow, 42], f: why[2] }; btn(c, S.shape, S.finish, ...button.q, { t: why[1], on: .7 }); }
      c.restore();
    }
    const top = tabs && full && !land ? 124 : 88, b = bd && bd.small && !land ? [box[0], 184, box[2], Math.max(40, box[3] - 54)] : !full ? [box[0], box[1] + 50, box[2], Math.max(40, box[3] - 54)] : land ? [26, 68, W - 52, H - 78] : [14, top, W - 28, H - 48 - top];
    const seen = full ? f > .6 || land : f < .4, z = mix(.3, 1, E), cx = b[0] + b[2] / 2, cy = b[1] + b[3] / 2;
    room.seat(b, wide, full && !land ? [18, 98, W - 36] : [bd ? W - 210 - tw : end - tw, full ? 35 : box[1] + 25, tw], z, mix(src.x, cx, E) - cx, mix(src.y, cy, E) - cy, seen ? clamp(E * 1.6 - .6) : 0);
    if (!d && rT && a > .01) instead(c, b, a, run === 'auto' ? nothing() : null);
  }
  // In place of a pad: a line, and one button.
  const nothing = () => { const n = room.frontName(); return n ? ['No pad for ' + n + ' yet', 'Make one', () => room.add(1)] : ['No program is in front on ' + env.computer(), '', null]; };
  const closed = d => env.opening(d) ? ['Opening', '', null] : env.lacks(d) ? ['Not installed on ' + env.computer(), '', null] : ['Not open on ' + env.computer(), env.opens() ? 'Open' : '', () => env.open(d)];
  function instead(c, b, a, says) {
    if (!says) return;
    const cx = b[0] + b[2] / 2, cy = b[1] + b[3] / 2;
    c.save(); c.globalAlpha = a;
    T(c, says[0], cx, cy - (says[1] ? 26 : 0), 15, '#fff', 'center', 1, b[2] - 12);
    if (says[1]) { button = { q: [cx - 70, cy - 4, 140, 52], f: says[2] }; btn(c, S.shape, S.finish, ...button.q, { t: says[1], on: .7 }); }
    c.restore();
  }

  // ---------- hold: three things, right under the cell
  function menuDraw(c) {
    const p = byKey(menu.k);
    if (!p) { menu = null; return; }
    const q = where(p), w = 264, h = 74, x = clamp(q.x - w / 2, 10, W - w - 10), gap = full ? 28 : 12, y = q.y + q.R + gap + h < H - 6 ? q.y + q.R + gap : q.y - q.R - 14 - h;
    menu.q = [x, y, w, h];
    c.save(); c.shadowColor = '#000c'; c.shadowBlur = 30; c.fillStyle = '#17122a'; c.fill(SH.soft(x, y, w, h)); c.shadowBlur = 0; c.shadowColor = '#0000'; c.lineWidth = 1.1; c.strokeStyle = '#ffffff2e'; c.stroke(SH.soft(x, y, w, h));
    [['pen', 'Rename'], ['tune', 'Customize'], ['bin', 'Delete']].forEach(([i, t], k) => { const X = x + w * (k + .5) / 3, F = k === 2 ? '#ff8fb4' : '#fff'; icon(c, i, X, y + 27, 23, F); T(c, t, X, y + 54, 13, F, 'center', 1, 84); });
    c.restore();
  }
  const form = document.createElement('form');
  form.id = 'padname';
  form.hidden = true;
  form.innerHTML = '<input aria-label="Name" maxlength="40" autocomplete="off" enterkeyhint="done"><button>Save</button>';
  stage.append(form);
  let naming = null;
  function rename(p) { naming = keyOf(p); form.hidden = false; if (ed) room.typing(1); form.firstChild.value = p.name; form.firstChild.focus(); form.firstChild.select(); }
  const unname = () => { naming = null; room.typing(0); form.hidden = true; form.firstChild.blur(); };
  form.onsubmit = e => { e.preventDefault(); const p = byKey(naming), n = form.firstChild.value.trim(), now = ed && room.cur(); unname(); if (now) { if (n && n !== now.name) room.named(n); } else if (p && n && n !== p.name) room.rename(p, n); };

  // The keyboard's own Done is Save. Some keyboards send it as a new line and not as Enter.
  form.firstChild.addEventListener('keydown', e => { if (e.key === 'Enter' && !e.isComposing) { e.preventDefault(); if (naming) form.onsubmit(e); } });
  form.firstChild.addEventListener('beforeinput', e => { if (e.inputType === 'insertLineBreak') { e.preventDefault(); if (naming) form.onsubmit(e); } });

  // ---------- in and out
  function into(p) {
    run = p.auto ? 'auto' : keyOf(p); rT = 1; opened = performance.now();
    if (still) r = 1;
    // A program that can do nothing behind another comes to the front with the first tap; one that can waits for a second.
    const later = !p.auto && PadBook.unseen(p);
    room.run(run, later ? 380 : 0);
    if (!p.auto && !later) env.forward(p);
    if (full) env.relay();
    touch();
  }
  function out() { rT = 0; room.shut(); if (still) gone(); touch(); }
  function gone() { r = 0; run = null; room.run(null); if (full) env.relay(); }
  function toggle(v = full ? 0 : 1) { if (full === v) return; full = v; scr = 0; menu = null; if (still) f = v; env.relay(); touch(); }
  // One level up, exactly one. False when there is none.
  function up() {
    if (naming) unname(); else if (menu) menu = null;
    else if (room.up()) { /* its question, its editor */ }
    else if (run && rT && env.on()) out(); else if (full) toggle(0); else return false;
    touch();
    return true;
  }

  // ---------- fingers on the home and on the head of a pad; those on its parts are padroom.js
  const hexIn = (x, y) => { if (full ? y < 70 && !land : y < box[1] - 4 || y > box[1] + box[3] + 6) return null; let b = null, d = 1e9; for (const p of cells()) { const q = where(p), k = Math.hypot(x - q.x, y - q.y); if (k < d && (k < q.R * 1.04 || full && Math.abs(x - q.x) < 46 && y > q.y && y < q.y + q.R + 24)) { d = k; b = p; } } return b; };
  let q = null;
  const finger = {
    down(x, y, e) {
      if (q) return;                                  // one finger at a time; the touchpad below has its own
      q = { x0: x, y0: y, lx: x, ly: y, t: performance.now() }; vel = 0;
      if (menu) { const m = menu, k = inn(m.q, x, y) ? clamp(Math.floor((x - m.q[0]) / m.q[2] * 3), 0, 2) : -1; q.f = () => { const p = byKey(m.k); menu = null; if (!p) return; if (k === 0) rename(p); if (k === 1) room.edit(p); if (k === 2) room.remove(p); }; return; }
      // What is changed has its own fingers (padbuild.js); here there is only its name.
      if (ed) { const n = at_(); if (inn([n.ix - 24, n.iy - 24, n.x - n.ix + 24 + nameW + 34, 48], x, y)) q.f = () => { const d = room.cur(); if (d) rename(d); }; return; }
      if (full && inn(sign, x, y)) { q.f = () => toggle(); return; }
      if (full && !land && y > H - 48 && Math.abs(x - W / 2) < 92) { q.k = 'grip'; held = q; q.f = () => toggle(0); return; }
      if (run) {
        const n = at_(), d = room.cur();
        if (tapped && performance.now() - opened < 380 && Math.hypot(x - tapped[0], y - tapped[1]) < 44) { tapped = null; if (run !== 'auto' && d) env.forward(d); return; }
        if (button && inn(button.q, x, y, 6)) q.f = button.f;
        else if (d && Math.hypot(x - n.ix, y - n.iy) < n.iR + 5 && ['front', 'behind'].includes(env.standing(d).is)) q.f = () => env.forward(d, 1);
        else if (inn([n.ix - 24, n.iy - 24, n.x - n.ix + 24 + nameW + 12, 48], x, y)) q.f = out;
        // Held, the name or the icon: the pad is changed right where it stands.
        if (d && rT && inn([n.ix - 27, n.iy - 27, n.x - n.ix + 27 + nameW + 12, 54], x, y)) q.hold = setTimeout(() => { if (!q || q.moved) return; q.held = 1; if (navigator.vibrate) navigator.vibrate(12); room.edit(d, !full && !land); }, 420);
        return;
      }
      const p = hexIn(x, y);
      q.k = 'cell'; q.s = scr;
      if (!p) return;
      q.p = p;
      q.f = () => { if (p.add) return room.add(); tapped = [x, y]; into(p); };
      if (!p.add && !p.auto) q.hold = setTimeout(() => { if (!q || q.p !== p || q.moved) return; q.held = 1; menu = { k: keyOf(p) }; if (navigator.vibrate) navigator.vibrate(12); touch(); }, 420);
    },
    move(x, y) {
      if (!q) return;
      const d = Math.hypot(x - q.x0, y - q.y0);
      if (d > 9) { q.moved = 1; clearTimeout(q.hold); }
      if (q.k === 'grip' && y < q.y0 - 60) { q = held = null; toggle(0); return; }
      if (q.k === 'cell') {
        if (q.held && d > 12 && !drag) { menu = null; drag = { k: keyOf(q.p), x, y }; }
        if (drag) { drag.x = x; drag.y = y - 10; reorder(); } else if (!q.held && q.moved) { const D = full ? q.ly - y : q.lx - x, now = performance.now(); scr = clamp(scr + D, -40, most() + 40); vel = mix(vel, D / Math.max(6, now - (q.lt || now - 16)), .5); q.lt = now; }
      }
      q.lx = x; q.ly = y;
      touch();
    },
    up(x, y, e) {
      const was = q;
      q = held = null;
      if (!was) return;
      clearTimeout(was.hold);
      if (drag && pos.get(drag.k)) { const o = pos.get(drag.k), a = full ? o.f : o.s; a[0] = drag.x - (full ? 0 : box[0] - scr); a[1] = drag.y - (full ? -scr : box[1]); drag = null; } else if (was.f && !was.moved && !was.held && !(e && e.type === 'pointercancel')) was.f();
      touch();
    }
  };
  // The nearest place takes the dragged one, and the others move over.
  function reorder() {
    let b = -1, d = 60;
    cells().forEach((p, i) => { if (i < 2) return; const t = target(p), k = Math.hypot(drag.x - t[0], drag.y - t[1]); if (k < d) { d = k; b = i; } });
    const L = room.list();
    if (b < 2 || keyOf(L[b - 2]) === drag.k || !byKey(drag.k)) return;
    room.move(byKey(drag.k), b - 2);
    order = cells().map(keyOf).join();
    place(0, b);
  }

  // ---------- time
  function tick(dt) {
    let go = 0;
    const mv = (a, b, t) => { const n = ease(a, b, dt, t); if (n !== b) go = 1; return n; };
    if (f !== full) { f = mv(f, full, 70); go = 1; }
    if (run && r !== rT) { r = mv(r, rT, 75); go = 1; if (r === 0 && !rT) gone(); }
    for (const [k, o] of pos) {
      if (drag && drag.k === k) continue;
      if (o.wait > 0) { o.wait -= dt; go = 1; continue; }
      for (const [a, b] of [[o.s, o.ts], [o.f, o.tf]]) for (const i of [0, 1]) if (a[i] !== b[i]) { a[i] = Math.abs(a[i] - b[i]) > .2 ? mix(a[i], b[i], 1 - Math.exp(-dt / 75)) : b[i]; go = 1; }
      if (o.pop < 1) { o.pop = mv(o.pop, 1, 70); go = 1; }
    }
    const new_ = come && pos.get(come);                            // a pad he just made: the home goes to where it is, unless his finger is on it
    if (new_) {
      const z = clamp(full ? new_.tf[1] - H / 2 : new_.ts[0] - box[2] / 2, 0, most());
      if (q) come = ''; else if (still || Math.abs(z - scr) < .5) { scr = z; come = ''; } else scr = mix(scr, z, 1 - Math.exp(-dt / 110));
      vel = 0; go = 1;
    }
    if (!q || q.k !== 'cell') {
      if (Math.abs(vel) > .02) { scr += vel * dt; vel *= Math.exp(-dt / 260); go = 1; }
      const z = clamp(scr, 0, most());
      if (z !== scr) { scr = Math.abs(scr - z) < .5 ? z : mix(scr, z, 1 - Math.exp(-dt / 70)); vel = 0; go = 1; }
    }
    if (drag) { const e = full ? drag.y > H - 74 ? 1 : drag.y < 110 ? -1 : 0 : drag.x > W - 40 ? 1 : drag.x < 40 ? -1 : 0, s = clamp(scr + e * dt * .35, 0, most()); if (e && s !== scr) { scr = s; reorder(); go = 1; } }
    return go;
  }

  Object.assign(api, {
    join(e) { env = e; }, draw, tick, finger, up, toggle,
    // In the drawer: where the sign for the whole screen stands. null: the drawer shows something else, and no pad is seen.
    sign(at) { sign = at; if (!at) { title(null); room.away(true); } else room.away(false); },
    over, full: () => !!full, running: () => !!(run && rT), menu: () => !!menu, on: (x, y) => !full && inn(sign, x, y),
    // The page is left, or another computer is chosen.
    rest() { clearTimeout(q && q.hold); q = held = drag = menu = null; if (naming) unname(); },
    stop() { api.rest(); if (run) gone(); rT = 0; },
    menuBox: () => menu && menu.q, state: () => ({ full, f, r, run, menu: !!menu, scr, most: most(), box, sign, order: room.list().map(keyOf), at: k => { const p = cells().find(p => keyOf(p) === k); return p && where(p); } })
  });
  room.changed = () => touch();
  // Changed on the whole screen, and afterwards exactly where he was: small stays small, and from the home it goes back into its cell.
  room.editing = (yes, d) => {
    if (yes) { if (!ed) ed = { full, run: rT ? run : null }; menu = null; if (!ed.run) { run = d.id || d.ready ? keyOf(d) : 'new'; if (still) r = 1; } rT = 1; toggle(1); env.relay(); } else if (ed) {
      const was = ed;
      ed = null;
      if (!was.run) { rT = 0; if (still) gone(); }
      toggle(was.full); env.relay();
    }
    touch();
  };
  room.came = k => { come = k; touch(); };
  // A ready pad got its own id at the first press: it is still the same one.
  room.became = (was, now) => { if (pos.has(was)) { pos.set(now, pos.get(was)); pos.delete(was); order = ''; } if (run === was) run = now; };
  root.PortalControls = api;
})(typeof window === 'undefined' ? globalThis : window);
