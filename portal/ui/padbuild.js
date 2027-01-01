// Changing a pad where it stands: the running pad keeps its real size and every part of it can be moved, sized, turned, dressed and given
// a job, with a drawer below that drops away while something moves. The sums are first and have no page in them (tested in
// portal/ui-test); room() is the screen, and padroom.js gives it its tools. The PC's own page keeps its editor (padroom.js).
(function (root) {
  'use strict';
  const PP = root.PadParts || require('./padparts.js'), clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v)), TAU = Math.PI * 2;
  const HOL = PP.HOL, isC = PP.isC, round = o => PP.isRound(o) || PP.turns(o);

  // ---------- the magnet: how many points a move jumps, how many degrees a turn
  const MAGS = [['Fine', 4, 5], ['Medium', 8, 15], ['Coarse', 16, 45]], toStep = (v, s) => s ? Math.round(v / s) * s : v;
  const mid = o => PP.MID[o.side || 'l'] + (Number.isFinite(o.turn) ? o.turn : 0);
  // What one sees of a part: of a half circle only its own side.
  function seen(o, x, y, w, h) {
    if (o.t !== 'half') return [x, y, w, h];
    const g = PP.halfG(100, o), m = mid(o);
    let a = 9, b = 9, d = -9, e = -9;
    for (let i = 0; i <= 24; i++) for (const R of [1, (g.rr - g.th / 2) / 100]) { const q = m - g.A / 2 + g.A * i / 24, u = .5 + .5 * R * Math.cos(q), v = .5 + .5 * R * Math.sin(q); a = Math.min(a, u); d = Math.max(d, u); b = Math.min(b, v); e = Math.max(e, v); }
    return [x + w * a, y + h * b, w * (d - a), h * (e - b)];
  }
  // The box that is drawn of a part standing at `at` (in points): a round one with its name under it is less than its place. The frame
  // and the magnet both go by it.
  function drawn(o, at, named) {
    const [x, y, w, h] = at;
    if (o.t === 'half') return seen(o, x, y, w, h);
    if (o.t === 'dial') { const low = named ? 20 : 0, R = Math.min(w / 2, (h - low) / 2); return [x + w / 2 - R, y + (h - low) / 2 - R, 2 * R, 2 * R + (low && 24)]; }
    if (o.t === 'stick' || o.t === 'cross') { const low = named && h > 90 ? 18 : 0, R = Math.min(w / 2, (h - low) / 2), top = y + (h - low) / 2 - R; return [x + w / 2 - R, top, 2 * R, low ? y + h - top : 2 * R]; }
    if (o.t === 'ring') { const m = Math.min(w - 4, h - 24), top = y + 2 + (h - 24 - m) / 2; return [x + w / 2 - m / 2, top, m, h - 24 > w - 4 ? m + 21 : y + h - top]; }
    if (o.t === 'ball' && !named) { const m = Math.min(w, h); return [x + (w - m) / 2, y + (h - m) / 2, m, m]; }
    return [x, y, w, h];
  }
  // Its place `q` stays inside the pad.
  function keepIn(o, q) { const [a, b, d, e] = seen(o, q.x, q.y, q.w, q.h); q.x += clamp(a, 0, Math.max(0, 1 - d)) - a; q.y += clamp(b, 0, Math.max(0, 1 - e)) - b; return q; }
  // A group moved and scaled as one, kept inside the pad. G: [[part, where it was]], about (cx, cy), all as shares of the pad.
  function group(G, cx, cy, dx, dy, f) {
    const at = k => G.map(([o, v]) => [o, cx + (v.x + v.w / 2 - cx) * k - v.w * k / 2 + dx, cy + (v.y + v.h / 2 - cy) * k - v.h * k / 2 + dy, v.w * k, v.h * k]);
    const span = L => { const M = L.map(q => seen(...q)); return [Math.min(...M.map(q => q[0])), Math.min(...M.map(q => q[1])), Math.max(...M.map(q => q[0] + q[2])), Math.max(...M.map(q => q[1] + q[3]))]; };
    const one = span(at(1)), k = f === 1 ? 1 : clamp(f, .35, Math.max(.35, Math.min(1 / (one[2] - one[0]), 1 / (one[3] - one[1])))), L = at(k), b = span(L);
    const sx = b[0] < 0 ? -b[0] : b[2] > 1 ? 1 - b[2] : 0, sy = b[1] < 0 ? -b[1] : b[3] > 1 ? 1 - b[3] : 0;
    return { k, L: L.map(([o, x, y, w, h]) => [o, { x: x + sx, y: y + sy, w, h }]) };
  }
  // What stands in and around the largest round thing at part i: held, it is taken along. Z: as PadParts.stand gives it.
  function around(Z, i) {
    const z = Z.find(k => k.i === i);
    if (!z) return [i];
    const big = Z.filter(k => round(k.o) && !isC(k.o) && (k === z || Math.hypot(k.cx - z.cx, k.cy - z.cy) < k.R * (isC(z.o) ? 1.8 : .5))).sort((a, b) => b.R - a.R)[0];
    return big ? [big.i, ...Z.filter(k => k !== big && Math.hypot(k.cx - big.cx, k.cy - big.cy) < big.R * (isC(k.o) ? 1.8 : .8)).map(k => k.i)] : [i];
  }
  // Lines a part up when it nearly is: with the middle and the edges of the others, and with the middle of the pad.
  // Gives how far to go and where the line is, for both ways; null where nothing is near.
  function guide(Z, i, q, half, w, h) {
    const me = Z.find(z => z.i === i), others = Z.filter(z => z.i !== i), own = me && !half ? drawn(me.o, [q.x * w, q.y * h, q.w * w, q.h * h], me.named) : [q.x * w, q.y * h, q.w * w, q.h * h];
    const mine = others.map(z => z.o.t === 'half' ? null : drawn(z.o, z.at, z.named)), one = (len, up) => {
      const c0 = own[up] + own[up + 2] / 2, r = half ? 0 : own[up + 2] / 2;
      let best = null;
      const t = (v, own) => { const d = v - own; if (Math.abs(d) < 6 && (!best || Math.abs(d) < Math.abs(best[0]) - .01)) best = [d, v]; };
      t(len / 2, c0);
      others.forEach((z, n) => { const d = mine[n]; t(d ? d[up] + d[up + 2] / 2 : up ? z.cy : z.cx, c0); if (r && d) for (const v of [d[up], d[up] + d[up + 2]]) { t(v, c0 - r); t(v, c0 + r); } });
      return best;
    };
    return [one(w, 0), one(h, 1)];
  }
  // Which way a corner key is cut: towards the round thing it stands at.
  function facing(Z, i, q, w, h, fit) {
    const x = (q.x + q.w / 2) * w, y = (q.y + q.h / 2) * h, k = Z.filter(z => z.i !== i && round(z.o) && !isC(z.o) && z.R > 30 && Math.hypot(z.cx - x, z.cy - y) < z.R * 1.9).sort((a, b) => b.R - a.R)[0], was = fit && fit[0] === 'c' ? fit.slice(1).split(',') : ['0', '62', '62', '44'];
    return 'c' + [k ? (x < k.cx ? 0 : 1) + (y < k.cy ? 0 : 2) : was[0], ...was.slice(1)].join();
  }
  // The parts under a finger, the one it means first: what is drawn on top and small before what is large, a hollow thing on its band only.
  function under(Z, x, y) {
    const on = z => {
      const [a, b, w, h] = z.at, cx = a + w / 2, cy = b + h / 2, d = Math.hypot(x - cx, y - cy);
      if (HOL.test(z.o.t)) { const g = PP.bandOf(z), t = Math.atan2(y - cy, x - cx), m = (g[2] + g[3]) / 2, off = Math.abs(Math.atan2(Math.sin(t - m), Math.cos(t - m))); return Math.abs(d - g[0]) < g[1] / 2 + 2 && (z.o.t === 'loop' || off <= (g[3] - g[2]) / 2 + .05); }
      return x >= a - 2 && x <= a + w + 2 && y >= b - 2 && y <= b + h + 2 && (!round(z.o) || isC(z.o) || d < Math.min(w, h) / 2 + 4);
    };
    return Z.filter(on).sort((a, b) => (HOL.test(a.o.t) ? 1 : 0) - (HOL.test(b.o.t) ? 1 : 0) || a.at[2] * a.at[3] - b.at[2] * b.at[3]);
  }
  // Room for a new one of w by h (shares) among the places L; null when there is none.
  function free(L, w, h) {
    const hit = (x, y) => L.some(o => x < o.x + o.w - .01 && x + w > o.x + .01 && y < o.y + o.h - .01 && y + h > o.y + .01);
    for (let y = 0; y + h <= 1.001; y += .05) for (let x = 0; x + w <= 1.001; x += .05) if (!hit(x, y)) return { x: +x.toFixed(3), y: +y.toFixed(3), w, h };
    return null;
  }
  // The numbers of a part that are slid: [name, what it says, its value, what a new value makes of the part, how much a point is].
  const SNAPS = [0, 1, 5, 10, 15, 30, 45, 90], NOTCHED_ = /^(blocks|ticks|dots)$/, TAPER = { wedge: .9, own: .75, dots: .8 }, pc = v => Math.round(v * 100) + '%';
  const many = (k, len, th) => k === 'blocks' ? Math.max(5, Math.round(len / 11)) : k === 'ticks' ? Math.max(9, Math.round(len / 6.2)) : k === 'dots' ? Math.max(5, Math.round(len / (th * .66))) : 0;
  const degOf = o => ((Math.round((mid(o) - Math.PI) * 180 / Math.PI) % 360) + 360) % 360;
  function tunes(o, style, w, h, deg) {
    const L = [], R = Math.min(w, h) / 2;
    if (/^(h?bar|half|vol)$/.test(o.t)) {
      const g = PP.halfG(R, o), dots = style === 'dots', len = o.t === 'hbar' ? w - 12 : o.t === 'half' ? g.rr * g.A : o.t === 'vol' ? h - 34 : h - 26, th = o.t === 'half' ? g.th : o.t === 'hbar' ? Math.min(dots ? 34 : 22, h * .5) : Math.min(dots ? 34 : 24, w * .62), lo = NOTCHED_.test(style) ? 2 : 0, n = o.n != null ? o.n : many(style, len, th), tp = o.tp != null ? o.tp : TAPER[style] || 0;
      L.push(['Notches', n > 1 ? String(n) : 'Smooth', n, v => { const q = clamp(Math.round(v), lo, 100); o.n = q < 2 && !lo ? 0 : Math.max(2, q); }, .35], ['Thick', pc(o.tk || 1), o.tk || 1, v => { o.tk = clamp(Math.round(v * 20) / 20, .15, 3); }, .012], ['Taper', tp ? pc(tp) : 'None', tp, v => { o.tp = clamp(Math.round(v * 20) / 20, -1, 1); }, .012]);
    }
    if (o.t === 'half') { const A = PP.halfG(100, o).A * 180 / Math.PI; L.push(['Length', Math.round(A) + '\u00b0', A, v => { o.len = clamp(toStep(v, deg || 1), 15, 345) * Math.PI / 180; }, 1], ['Turn', degOf(o) + '\u00b0', (o.turn || 0) * 180 / Math.PI, v => { o.turn = toStep(v, deg || 1) * Math.PI / 180; }, 1.2]); }
    if (o.t === 'loop') { if (style === 'ticks') L.push(['Notches', String(o.n || 72), o.n || 72, v => { o.n = clamp(Math.round(v), 4, 120); }, .4]); if (style !== 'dial') L.push(['Thick', pc(o.tk || 1), o.tk || 1, v => { o.tk = clamp(Math.round(v * 20) / 20, .15, 3.5); }, .012]); }
    if (/^(loop|dial)$/.test(o.t) || o.t === 'ball' && o.kind !== 'dots' || o.t === 'giz' && o.kind === 'turn') L.push(['Clicks', o.sn ? 'Every ' + o.sn + '\u00b0' : 'Turns freely', Math.max(0, SNAPS.indexOf(o.sn || 0)), v => { const n = SNAPS[clamp(Math.round(v), 0, SNAPS.length - 1)]; if (n) o.sn = n; else delete o.sn; }, .045]);
    return L;
  }

  // ---------- what can be put into a pad: [kind, name, width, height]
  const LIB = [['loop', 'Ring', .7, .5], ['half', 'Half circle', .7, .5], ['ball', 'Ball', .4, .28], ['giz', 'XYZ handle', .5, .36], ['stick', 'Joystick', .42, .3], ['cross', 'Arrow keys', .42, .3], ['btn', 'Button', .3, .15], ['dial', 'Knob', .32, .24],
    ['bar', 'Slider', .16, .42], ['vol', 'Volume', .16, .42], ['touch', 'Trackpad', .6, .34], ['mod', 'Hold key', .3, .14], ['scr', 'Scrub key', .24, .14], ['word', 'Word', .36, .13], ['tab', 'Tab', 0, 0]];
  const FITS = /^(ball|giz|stick|cross|dial|btn|touch|mod|scr|bar|hbar|vol|word)$/;
  const CORNERS = [['hug', 'Hugs it'], ['quarter', 'Quarter'], ['wedge', 'Triangle'], ['chop', 'Deep cut'], ['drop', 'Teardrop'], ['bracket', 'Bracket']], SHAPES = [['soft', 'Rounded'], ['squircle', 'Squircle'], ['round', 'Round'], ['pill', 'Pill'], ['hex', 'Hexagon'], ['cut', 'Cut'], ['leaf', 'Leaf'], ['slant', 'Diagonal']], FINS = [['double', 'Two lines'], ['outline', 'One line'], ['glow', 'Inner glow'], ['edge', 'Lit edge'], ['flat', 'Flat'], ['full', 'Full color'], ['bare', 'Bare']];
  const BARS = [['glow', 'Inner glow'], ['flat', 'Flat'], ['line', 'Thin line'], ['blocks', 'Blocks'], ['ticks', 'Ticks'], ['wedge', 'Wedge'], ['dots', 'Dots']], STICKS = [['ring', 'Ring'], ['cross', '4 way'], ['petals', '8 way'], ['field', 'Dot field'], ['gate', 'Octagon'], ['line', 'Crosshair']];
  const KINDS = { bar: BARS, hbar: BARS, half: BARS, vol: [['own', 'Wedge'], ...BARS.filter(b => b[0] !== 'wedge')], loop: [['ticks', 'Ticks'], ['glow', 'Inner glow'], ['line', 'Outline'], ['flat', 'Flat'], ['sunset', 'Sunset'], ['film', 'Film'], ['broken', 'Broken'], ['dial', 'Two rings']], dial: [['knurl', 'Knurled'], ['outline', 'Outline'], ['arc', 'Arc'], ['face', 'Flat face'], ['film', 'Film'], ['glow', 'Inner glow'], ['half', 'Half gauge']], stick: STICKS, cross: STICKS,
    touch: [['corners', 'Corners'], ['outline', 'Outline'], ['sheet', 'Flat'], ['glow', 'Inner glow'], ['dots', 'Dots'], ['horizon', 'Horizon'], ['open', 'No edge']], ball: [['globe', 'Globe'], ['xyz', 'XYZ'], ['cube', 'Cube'], ['gyro', 'Gyro'], ['stars', 'Stars'], ['dots', 'Roller']], giz: [['still', 'Stands still'], ['turn', 'Turns']] };
  const KEYS = /^(btn|mod|scr|shift|mb)$/, SLIDES = /^(bar|hbar|half|dial|loop|vol|word)$/;

  // ---------- the screen. `k` is what padroom.js lends: its state S, its page, its acts and how it draws.
  function room(k) {
    const { S, $, act, B, X, ic, root: R } = k;
    let M = { on: 1, i: 1 }, b = null, q = null, raf = 0, fast = 0;
    try { M = { ...M, ...JSON.parse(localStorage.getItem('portalMagnet')) }; } catch (e) { /* as it comes */ }
    const step = () => M.on ? MAGS[M.i][1] : 0, deg = () => M.on ? MAGS[M.i][2] : 0, buzz = () => { if (navigator.vibrate) navigator.vibrate(12); };
    const W = () => R.host.clientWidth, H = () => R.host.clientHeight, land = () => W() > H() * 1.3 && H() < 440, wide = () => b.small || land();
    const LIBH = 248, DT = () => land() ? W() - 300 : H() - LIBH - 52, DOFF = () => land() ? 286 : H() - 74 - DT(), HEAD = () => land() ? 0 : S.pad.tabs ? 118 : 66;
    // What stays on the page while everything else is drawn again: a finger may be on it.
    const node = (id, cls = '') => { const e = document.createElement('div'); e.id = id; e.className = cls; return e; };
    const bp = node('bp'), dw = node('dw'), hd = node('hd'), ov = node('ov');

    // ---------- where the parts are
    const pad = () => $('#pad'), Z = () => [...pad().querySelectorAll(':scope > .p')].map(e => e.geo && { ...e.geo, i: +e.dataset.i, el: e, named: e.named }).filter(Boolean);
    const zOf = i => Z().find(z => z.i === i), at = p => k.placed(p), els = i => pad().querySelector(`:scope > .p[data-i="${i}"]`);
    const chosen = () => S.pad.parts[S.sel] || null, box = v => ({ x: v.x, y: v.y, w: v.w, h: v.h });
    // Before the first change: Undo can come back to here, and where the small layout was only worked out it is written down now.
    function keep() { k.mark(); if (wide()) k.widen(); }
    // The pad as large as it is used, and how far it is pushed up so that all of it can be reached beside the drawer.
    const most = () => { const s = S.seated; return s ? Math.max(0, land() ? s[0] + s[2] + 54 - DT() : s[1] + s[3] + 54 - DT()) : 0; };
    function aim() {
      if (!b || !pad()) return;
      const down = !!(b.busy || b.low && !(S.sel >= 0 && !b.fresh)), m = most();
      if (b.busy) { b.to = 0; b.saw = -1; } else if (down) b.to = 0; else if (S.sel >= 0 && b.saw !== S.sel) {
        const z = zOf(S.sel), s = S.seated;
        b.saw = S.sel;
        if (z && s) { const v = seen(z.o, ...z.at), a = land() ? s[0] + v[0] : s[1] + v[1], n = land() ? v[2] : v[3], top = land() ? 10 : HEAD() + 16; b.to = Math.min(Math.max(b.to, a + n + 56 - DT()), Math.max(0, a - top)); }
      }
      b.to = clamp(b.to, 0, m);
      dw.classList.toggle('down', down);
      if (b.sh !== b.to && !raf) { fast = performance.now(); raf = requestAnimationFrame(slide); }
      push();
    }
    function slide(t) {
      raf = 0;
      if (!b || !pad()) return;
      const dt = Math.min(50, Math.max(8, t - fast)); fast = t;
      b.sh = k.still() || Math.abs(b.sh - b.to) < .4 ? b.to : b.sh + (b.to - b.sh) * (1 - Math.exp(-dt / 70));
      push();
      if (q && q.go) q.go();
      if (b.sh !== b.to) raf = requestAnimationFrame(slide);
    }
    function push() {
      const e = pad(), s = S.seated, l = land(), over = s ? l ? 0 : HEAD() - (s[1] - b.sh) : 0;
      e.style.translate = b.sh ? l ? `${-b.sh}px 0` : `0 ${-b.sh}px` : '';
      e.style.clipPath = over > 0 ? `inset(${over}px -40px -80px -40px)` : '';
    }

    // ---------- the frame round what is chosen
    const line = (o, z, g) => {
      const [x, y, w, h] = z.at, r = Math.min(w, h) / 2, D = drawn(o, z.at, z.named), cx = x + w / 2, cy = y + h / 2, ring = r => `M${cx - r} ${cy}a${r} ${r} 0 1 0 ${2 * r} 0a${r} ${r} 0 1 0 ${-2 * r} 0`;
      if (o.t === 'loop') { const e = (r + 16) * .7071, n = (r + 11) * .7071; return { d: ring(r + 3) + ring(Math.max(6, PP.loopG(r, o).r1 - 3)), x: [cx + e, cy - e], z: [cx + n, cy + n] }; }
      if (o.t === 'half') {
        const g = PP.halfG(r, { ...o, short: z.short }), L = g.rr * g.A, T = PP.halfM(cx, cy, g.rr, g.A, o), th = g.th / 2 + 5, side = (n, back) => { const P = []; for (let i = 0; i <= 24; i++) P.push(T((back ? 24 - i : i) / 24 * 1.06 - .03, n)); return P.map(p => p[0].toFixed(1) + ' ' + p[1].toFixed(1)).join('L'); };
        return { d: `M${side(th)}L${side(-th, 1)}Z`, x: T(1.03 + 24 / L, 2), z: T(-.03 - 15 / L, 2), t: T(.5, L < 60 ? 26 : 2) };
      }
      return { d: rounded(D[0] - 2, D[1] - 2, D[2] + 4, D[3] + 4, 12), x: [D[0] + D[2] + 12, D[1] - 12], z: [D[0] + D[2] + 10, D[1] + D[3] + 10] };
    };
    const rounded = (x, y, w, h, r) => { r = Math.min(r, w / 2, h / 2); return `M${x + r} ${y}h${w - 2 * r}a${r} ${r} 0 0 1 ${r} ${r}v${h - 2 * r}a${r} ${r} 0 0 1 ${-r} ${r}h${2 * r - w}a${r} ${r} 0 0 1 ${-r} ${-r}v${2 * r - h}a${r} ${r} 0 0 1 ${r} ${-r}z`; };
    function frame() {
      const e = pad();
      if (!b || !e) return;
      if (ov.parentNode !== e) e.append(ov);
      const w = e.clientWidth, h = e.clientHeight, z = S.sel >= 0 && zOf(S.sel), st = step() && [24, 16, 16][M.i], g = b.grp;
      ov.classList.toggle('mesh', !!(M.on && z));
      ov.style.setProperty('--st', st + 'px'); ov.style.setProperty('--sx', w / 2 - st / 2 + 'px'); ov.style.setProperty('--sy', h / 2 - st / 2 + 'px');
      if (!z) { ov.innerHTML = ''; return; }
      let f = line(z.o, z);
      if (g) {
        const V = Z().filter(z => g.includes(z.i)).map(z => seen(z.o, ...z.at)), x0 = Math.min(...V.map(v => v[0])) - 5, y0 = Math.min(...V.map(v => v[1])) - 5, x1 = Math.max(...V.map(v => v[0] + v[2])) + 5, y1 = Math.max(...V.map(v => v[1] + v[3])) + 5;
        f = { d: rounded(x0, y0, x1 - x0, y1 - y0, 18), x: [x1 + 8, y0 - 8], z: [x1 + 6, y1 + 6] };
      }
      // Both handles stay on the screen, clear of the head, the drawer and the bar below, and never closer to each other than a finger.
      const s = S.seated || [0, 0], l_ = land(), dx = l_ && !b.busy ? DT() + b.to - 44 : W() - 22, lo = (l_ || !b.to ? 81 : HEAD() + 22) - s[1] + (l_ ? 0 : b.to), hi = l_ ? H() - s[1] - 22 : 1e5;
      for (const p of [f.z, f.x]) { p[0] = Math.min(p[0], dx - s[0]); p[1] = clamp(p[1], lo, hi); }
      if (z.o.t !== 'half' || g) { const n = 45 - (f.z[1] - f.x[1]); if (n > 0) { if (f.x[1] - n >= lo) f.x[1] -= n; else f.z[1] = f.x[1] + 45; } }
      const hand = (n, p, i, l) => `<button type="button" class="h ${n}" data-h="${n}" aria-label="${l}" style="left:${p[0].toFixed(1)}px;top:${p[1].toFixed(1)}px"><i>${i}</i></button>`;
      ov.innerHTML = `<div class="fr"><svg width="${w}" height="${h}"><path d="${f.d}"/></svg>${hand('hz', f.z, '', 'Size')}${hand('hx', f.x, ic('close', 15), 'Delete')}${f.t && !g ? hand('ht', f.t, ic('turn', 16), 'Turn') : ''}</div><i class="gl v"></i><i class="gl u"></i><b class="note"></b>`;
    }
    const lines = L => { const v = $('.gl.v', ov), u = $('.gl.u', ov); if (!v) return; const set = (e, p, a) => { e.style.display = p == null ? 'none' : 'block'; if (p != null) e.style[a] = p + 'px'; }; set(v, L && L[0] && L[0][1], 'left'); set(u, L && L[1] && L[1][1], 'top'); };

    // ---------- fingers
    const local = (x, y) => { const s = S.seated; return land() ? [x - s[0] + b.sh, y - s[1]] : [x - s[0], y - s[1] + b.sh]; };
    const pick = (i, grp) => { b.grp = grp || null; b.fresh = 0; S.sel = i; b.saw = -1; };
    const sized = () => { const s = S.seated; return [s[2], s[3]]; };
    function down(e) {
      const t = e.target, h = t.closest('[data-h]');
      if (q || e.button) return true;
      if (dw.contains(t)) return drawer(e, t);
      if (hd.contains(t)) { const m = t.closest('[data-act="bk:mag"]'); if (m) { b.held = 0; const tm = setTimeout(() => { b.held = 1; b.mag = 1; buzz(); heads(); }, 380); q = { id: e.pointerId, move() {}, up() { clearTimeout(tm); } }; } return true; }
      if (!t.closest('#pad')) return false;
      if (b.mag) { b.mag = 0; heads(); }
      const [x, y] = local(e.clientX, e.clientY), [w, hh] = sized();
      q = { id: e.pointerId, x0: e.clientX, y0: e.clientY, X: x, Y: y, x: e.clientX, y: e.clientY };
      pad().setPointerCapture(e.pointerId);
      if (h) return handle(h.dataset.h, x, y, w, hh);
      const L = under(Z(), x, y);
      if (!L.length) { const s0 = b.sh; q.move = () => { b.sh = b.to = clamp(s0 - (land() ? q.x - q.x0 : q.y - q.y0), 0, b.low ? 0 : most()); push(); }; q.up = () => { if (!q.moved) choose(-1); }; return true; }
      const i = (b.grp && L.find(z => b.grp.includes(z.i)) || L[0]).i;
      const hold = setTimeout(() => { if (!q || q.moved) return; const G = around(Z(), i); if (G.length < 2) return; pick(G[0], G); q.took = 1; q.i = G[0]; buzz(); shown(); }, 380);
      q.i = i;
      q.move = () => { clearTimeout(hold); if (!q.G) lift(q.i); };
      q.up = () => { clearTimeout(hold); if (q.moved || q.took) return; if (b.grp) choose(i); else if (S.sel === i && b.fresh) { b.fresh = 0; b.saw = -1; shown(); } else choose(S.sel === i ? -1 : i); };
      return true;
    }
    // A part, or the group that is held, is taken along by the finger.
    function lift(i, made) {
      const [w, h] = sized();
      if (!made) keep();
      if (!b.grp || !b.grp.includes(i)) { if (!made) pick(i); b.grp = null; }
      const P = S.pad.parts, list = b.grp || [i];
      q.G = list.map(n => [P[n], box(at(P[n])), n]); q.moved = 1; b.busy = 1;
      const crowd = !b.grp && !made && P[i].t === 'loop' && around(Z(), i).length > 1;
      frame(); ov.classList.add('go'); aim();
      const from = new Map(q.G.map(([, v, n]) => [n, v]));
      q.go = () => {
        const [x, y] = local(q.x, q.y), dx = (x - q.X) / w, dy = (y - q.Y) / h, st = step();
        if (q.G.length > 1) { const g = group(q.G, 0, 0, toStep(dx * w, st) / w, toStep(dy * h, st) / h, 1); g.L.forEach(([o, v]) => Object.assign(at(o), v)); lines(null); } else {
          const [o, v0] = q.G[0], v = at(o), m = round(o) || HOL.test(o.t) ? .5 : 0, near = (a, size, len) => (toStep((a + size * m - .5) * len, st) / len + .5) - size * m;
          v.x = v0.x + dx; v.y = v0.y + dy;
          if (M.on) { const L = guide(b.others = b.others || Z(), i, v, o.t === 'half', w, h); v.x = L[0] ? v.x + L[0][0] / w : near(v.x, v.w, w); v.y = L[1] ? v.y + L[1][0] / h : near(v.y, v.h, h); lines(L); }
          keepIn(o, v);
          const key = wide() ? 'fitw' : 'fit', f = isC(o) && facing(b.others = b.others || Z(), i, v, w, h, o[key]);
          if (f && f !== o[key]) { o[key] = f; from.set(i, box(v)); const e = els(i); if (e) e.style.translate = ''; k.settle(); k.ink(e); frame(); ov.classList.add('go'); }
        }
        for (const [o, , n] of q.G) { const e = els(n), v = at(o), s = from.get(n); if (e) e.style.translate = `${((v.x - s.x) * w).toFixed(1)}px ${((v.y - s.y) * h).toFixed(1)}px`; }
        const s = from.get(q.G[0][2]), v = at(q.G[0][0]), fr = $('.fr', ov);
        if (fr) fr.style.translate = `${((v.x - s.x) * w).toFixed(1)}px ${((v.y - s.y) * h).toFixed(1)}px`;
      };
      q.move = q.go;
      q.up = () => { for (const [, , n] of q.G) { const e = els(n); if (e) e.style.translate = ''; } settled(); if (crowd && !b.told) { b.told = 1; note('Hold a ring first to move everything with it'); } };
      q.go();
    }
    function settled() { b.busy = 0; b.others = null; b.saw = -1; ov.classList.remove('go'); k.settle(); shown(); }
    const later = f => { if (!q.wait) q.wait = requestAnimationFrame(() => { if (q) { q.wait = 0; f(); } }); };
    function handle(n, x, y, w, h) {
      const i = S.sel, P = S.pad.parts, o = P[i];
      if (n === 'hx') { q.move = () => {}; q.up = () => { if (!q.moved) remove(); }; return true; }
      const z = zOf(i), start = () => { if (!q.on) { keep(); q.on = 1; b.busy = 1; ov.classList.add('go'); aim(); } };
      if (n === 'ht') {
        const c = [z.cx, z.cy], a0 = Math.atan2(y - c[1], x - c[0]), t0 = o.turn || 0;
        q.go = () => { const [x, y] = local(q.x, q.y), v = t0 + Math.atan2(y - c[1], x - c[0]) - a0; o.turn = toStep(v * 180 / Math.PI, deg() || 1) * Math.PI / 180; keepIn(o, at(o)); k.settle(); k.ink(els(i)); frame(); ov.classList.add('go'); const m = $('.note', ov); m.textContent = degOf(o) + '\u00b0'; m.style.left = c[0] + 'px'; m.style.top = c[1] + 'px'; m.style.display = 'block'; };
        q.move = () => { start(); later(q.go); }; q.up = () => { if (q.on) { if (Math.abs(o.turn) < .001) delete o.turn; settled(); } };
        return true;
      }
      const many_ = b.grp || (round(o) || isC(o) || HOL.test(o.t) ? [i] : null);
      let G = null, v0 = null;
      const begin = () => {
      v0 = box(at(o)); G = many_ && many_.map(n => [P[n], box(at(P[n])), n]);
      if (G) {
        const v = G[0][1], cx = v.x + v.w / 2, cy = v.y + v.h / 2, far = Math.max(30, Math.hypot(x - cx * w, y - cy * h)), d0 = Math.min(v.w * w, v.h * h);
        q.go = () => {
          const [x, y] = local(q.x, q.y), st = step();
          let f = Math.hypot(x - cx * w, y - cy * h) / far;
          if (st) f = Math.max(st * 2, toStep(d0 * f, st * 2)) / d0;
          const g = group(G, cx, cy, 0, 0, f);
          g.L.forEach(([o, v]) => Object.assign(at(o), v));
          if (G.length === 1) { k.settle(); k.ink(els(i)); frame(); ov.classList.add('go'); return; }
          // Many at once are only stretched while the finger is down, and drawn anew when it lifts.
          G.forEach(([o, s, n]) => { const e = els(n), v = at(o); if (e) { e.style.translate = `${((v.x + v.w / 2 - s.x - s.w / 2) * w).toFixed(1)}px ${((v.y + v.h / 2 - s.y - s.h / 2) * h).toFixed(1)}px`; e.style.scale = g.k.toFixed(4); } });
          const s = G[0][1], n = at(G[0][0]), fr = $('.fr', ov);
          fr.style.transformOrigin = `${(s.x + s.w / 2) * w}px ${(s.y + s.h / 2) * h}px`; fr.style.scale = g.k; fr.style.translate = `${(n.x + n.w / 2 - s.x - s.w / 2) * w}px ${(n.y + n.h / 2 - s.y - s.h / 2) * h}px`;
        };
      } else q.go = () => {
        const [x, y] = local(q.x, q.y), st = step(), v = at(o);
        v.w = clamp(toStep(v0.w * w + x - q.X, st) / w, 28 / w, 1 - v.x); v.h = clamp(toStep(v0.h * h + y - q.Y, st) / h, 24 / h, 1 - v.y);
        const a = v.w * w, c = v.h * h, t = o.t === 'bar' && a > c * 1.3 ? 'hbar' : o.t === 'hbar' && c > a * 1.3 ? 'bar' : o.t;
        if (t !== o.t) { k.apart(o); o.t = t; els(i).className = `p ${t}`; }
        k.settle(); k.ink(els(i)); frame(); ov.classList.add('go');
      };
      };
      q.move = () => { if (!q.on) { start(); begin(); } later(q.go); };
      q.up = () => { if (!q.on) return; q.go(); (G || []).forEach(([, , n]) => { const e = els(n); if (e) e.style.translate = e.style.scale = ''; }); settled(); (G || []).forEach(([, , n]) => k.ink(els(n))); };
      return true;
    }
    // It goes from the layout he is changing; from the other one he takes it there.
    function remove() {
      keep();
      const P = S.pad.parts, L = (b.grp || [S.sel]).map(i => P[i]);
      for (const o of L) { const there = wide() ? o.only !== 'wide' : o.wide && o.only !== 'tall'; if (!there) P.splice(P.indexOf(o), 1); else if (wide()) { delete o.wide; delete o.fitw; o.only = 'tall'; } else o.only = 'wide'; }
      S.sel = -1; b.grp = null; b.fresh = 0;
      k.draw();
    }
    function choose(i) { pick(i); shown(); }
    // What is chosen is shown: its frame, its rows in the drawer, and the pad is pushed so far that it can be seen.
    function shown() { aim(); frame(); fill(); heads(); }

    // ---------- the drawer
    const LCOL = Math.ceil(LIB.length / 2), scrolls = {};
    function drawer(e, t) {
      const lib = t.closest('[data-lib]'), tn = t.closest('[data-tn]');
      if (t.closest('.grip')) { q = { id: e.pointerId, x0: e.clientX, y0: e.clientY, move() {}, up() { const d = land() ? q.x - q.x0 : q.y - q.y0; b.low = Math.abs(d) > 12 ? d > 0 ? 1 : 0 : b.low ? 0 : 1; if (b.low) { S.sel = -1; b.grp = null; } b.fresh = 0; shown(); } }; t.closest('.grip').setPointerCapture(e.pointerId); return true; }
      if (tn) {
        const o = chosen(), i = +tn.dataset.tn, z = els(S.sel), T0 = tuned(o)[i], v0 = T0[2];
        tn.setPointerCapture(e.pointerId);
        q = { id: e.pointerId, x0: e.clientX, y0: e.clientY };
        q.go = () => { const T = tuned(o)[i]; T[3](v0 + (q.x - q.x0) * T0[4]); if (o.t === 'half') keepIn(o, at(o)); k.settle(); k.ink(z); frame(); const n = tuned(o)[i]; tn.firstChild.textContent = n[1]; $('.sc', tn).style.backgroundPositionX = q.x - q.x0 + 'px'; };
        q.move = () => { if (!q.on) { if (Math.abs(q.x - q.x0) < 4) return; q.on = 1; keep(); tn.classList.add('on'); heads(); } later(q.go); };
        q.up = () => { if (q.on) q.go(); tn.classList.remove('on'); if (q.on) fill(); };
        return true;
      }
      if (lib) {
        const l = LIB[+lib.dataset.lib];
        q = { id: e.pointerId, x0: e.clientX, y0: e.clientY };
        q.move = () => {
          const dx = Math.abs(q.x - q.x0), dy = Math.abs(q.y - q.y0);
          if (l[0] === 'tab' || q.no || Math.max(dx, dy) < 8) return;
          if (land() ? dy > dx : dx > dy) { q.no = 1; return; }
          bring(l, e.pointerId);
        };
        q.up = () => { if (!q.moved || !q.no && Math.hypot(q.x - q.x0, q.y - q.y0) < 14) put(l); };
        return true;
      }
      return true;
    }
    // A new part of a kind, with a job it can do in this pad's program.
    function fresh(l) {
      const o = { t: l[0], x: 0, y: 0, w: l[2], h: b.small && !land() ? Math.min(.9, l[3] * 2.2) : land() ? Math.min(.96, l[3] * 1.8) : l[3], s: [], ...(l[0] === 'half' ? { side: 'l' } : {}), ...(l[0] === 'btn' ? { look: { shape: 'soft' } } : {}), ...(l[0] === 'mod' ? { l: 'Alt', keys: 'alt' } : {}), ...(l[0] === 'giz' ? { bare: 1 } : {}), ...(l[0] === 'loop' ? { look: { style: 'ticks' } } : l[0] === 'half' ? { look: { style: 'dots' } } : {}) };
      k.jobOf(o, { loop: 'Rotate', half: 'Size', bar: 'Size', dial: 'Size', vol: 'Volume', ball: 'Turn view', stick: 'Mouse', cross: 'Arrows', scr: 'Turn view', word: 'Size' }[l[0]]);
      if (S.pad.tabs) o.tab = k.tab();
      const [w, h] = sized();
      if (round(o) || HOL.test(o.t)) { const m = Math.min(o.w * w, o.h * h); o.w = m / w; o.h = m / h; }
      return o;
    }
    const full = () => { if (S.pad.parts.length < 160) return false; note('A pad has room for 160 parts.'); return true; };
    function add(o) {
      const P = S.pad.parts;
      if (wide()) { o.wide = box(o); if (!land()) o.only = 'wide'; else { const v = free(P.filter(p => k.here(p) && p.only !== 'wide'), .3, .15) || { x: .35, y: .42, w: .3, h: .15 }; Object.assign(o, v); } } else if (P.some(p => p.wide)) { const v = free(P.filter(p => p.wide && p.only !== 'tall' && (p.tab == null || p.tab === o.tab)).map(p => p.wide), .11, .3); if (v) o.wide = v; else o.only = 'tall'; }
      P.push(o); keepIn(o, at(o));
      S.sel = P.length - 1; b.grp = null; b.low = 0; b.saw = -1;
    }
    // Dragged out of the drawer: from here on it is a part like any other, under the finger.
    function bring(l, id) {
      if (full()) { q.no = 1; return; }
      keep();
      const o = fresh(l), [w, h] = sized(), [x, y] = local(q.x, q.y);
      o.x = x / w - o.w / 2; o.y = (y - 30) / h - o.h / 2;
      add(o); b.fresh = 1; b.busy = 1; aim();
      k.draw();
      q.X = x; q.Y = y; dw.setPointerCapture(id);
      lift(S.sel, 1);
      b.fresh = 1;
    }
    // Tapped: into an empty ring, round one, or where there is room.
    function put(l) {
      if (l[0] === 'tab') { act.newtab(); b.name = 1; k.draw(); return; }
      if (full()) return;
      const L = Z(), o = fresh(l), [w, h] = sized(), near = (z, k_) => Math.hypot(z.cx - k_.cx, z.cy - k_.cy);
      const ring = L.find(z => z.o.t === 'loop' && (o.t === 'half' ? L.filter(k_ => k_.o.t === 'half' && near(z, k_) < 6).length < 4 : FITS.test(o.t) && !L.some(k_ => k_ !== z && !HOL.test(k_.o.t) && !isC(k_.o) && near(z, k_) < z.R * .4)));
      keep();
      if (ring && o.t === 'half') {
        const busy = L.filter(k_ => k_.o.t === 'half' && near(ring, k_) < 6), mate = busy.find(k_ => k_.R > ring.R);
        o.side = ['l', 'r', 't', 'b'].find(s => !busy.some(k_ => k_.o.side === s));
        let r = mate ? mate.R : ring.R;
        if (!mate) while (PP.halfG(r, o).in < ring.R + 2 && r < 999) r++;
        const room_ = Math.min(ring.cx, w - ring.cx, ring.cy, h - ring.cy);
        if (r > room_ && !mate) { const f = Math.max(.35, room_ / r); group(around(L, ring.i).map(i => [S.pad.parts[i], box(at(S.pad.parts[i]))]), ring.cx / w, ring.cy / h, 0, 0, f).L.forEach(([p, v]) => Object.assign(at(p), v)); r *= f; }
        Object.assign(o, { w: 2 * r / w, h: 2 * r / h, x: (ring.cx - r) / w, y: (ring.cy - r) / h });
      } else if (ring) {
        const r = PP.loopG(ring.R, ring.o).in;
        if (round(o)) { o.w = 2 * r / w; o.h = 2 * r / h; o[wide() ? 'fitw' : 'fit'] = 'i'; } else { const n = 2.7, f = Math.min(1, r / ((o.w * w / 2) ** n + (o.h * h / 2) ** n) ** (1 / n)); o.w *= f; o.h *= f; }
        o.x = ring.cx / w - o.w / 2; o.y = ring.cy / h - o.h / 2;
      } else Object.assign(o, free(S.pad.parts.filter(k.here).map(at), o.w, o.h) || { x: .5 - o.w / 2, y: .5 - o.h / 2 });
      add(o); b.fresh = 1;
      k.draw();
    }

    const tuned = o => { const z = zOf(S.sel), l = k.look(o); return z ? tunes(o, o.t === 'ball' ? o.kind : l.style, z.at[2], z.at[3], deg()) : []; };
    const HEX = [0, 1, 2, 3, 4, 5].map(i => `${(Math.cos(Math.PI / 6 + i * TAU / 6) * 14).toFixed(1)} ${(Math.sin(Math.PI / 6 + i * TAU / 6) * 14).toFixed(1)}`).join('L');
    const cell = (a, on, l, i = '<canvas></canvas>', x = '') => `<button type="button" data-act="bk:${X(a)}" aria-pressed="${!!on}" ${x}>${i}<span>${X(l)}</span></button>`;
    // A row of the drawer keeps where it was slid to.
    const row = (n, h, inner) => `<div class="rw ${n}" data-rw="${n}" style="height:${h}px">${inner}</div>`;
    function rows(o) {
      const l = k.look(o), key = KEYS.test(o.t), kinds = KINDS[o.t], z = zOf(S.sel), T = tuned(o), J = k.jobs(o), two = J.length > 6 && (o.t === 'btn' || land() && key), corner = o.look && o.look.shape === 'corner', ring = o.t === 'btn' && z && Z().some(q => q !== z && round(q.o) && !isC(q.o) && q.R > 48 && Math.hypot(q.cx - z.cx, q.cy - z.cy) < q.R * 1.6);
      const now = o.t === 'ball' ? PP.made(o).kind : o.t === 'giz' ? o.kind === 'turn' ? 'turn' : 'still' : l.style, tint = o.look && o.look.color || '';
      let h = '';
      if (key) h += row('st', 76, (corner || ring || b.was === o ? CORNERS.map(([v, t]) => cell('corner:' + v, corner && k.corner(o) === v, t)).join('') : '') + SHAPES.map(([v, t]) => cell('shape:' + v, !corner && l.shape === v, t)).join('') + '<i class="sep"></i>' + FINS.map(([v, t]) => cell('style:' + v, l.style === v, t)).join(''));
      else if (kinds) h += row('st', 76, kinds.map(([v, t]) => cell((/^(ball|giz)$/.test(o.t) ? 'kind:' : 'style:') + v, now === v, t, o.t === 'giz' && v === 'still' ? k.giz(o) : undefined)).join(''));
      if (T.length) h += row('si', 46, T.map((t, i) => `<div class="tnr" data-tn="${i}" role="slider" aria-label="${t[0]}"><b>${t[1]}</b><span>${t[0]}</span><i class="sc"></i></div>`).join(''));
      if (key || kinds) h += `<div class="cor">${row('co', 48, [''].concat(k.colors()).map(c => { const C = k.tint(c), id = 'bk' + (c || 'own'); return cell('color:' + c, tint === c, '', `<svg viewBox="-20 -20 40 40"><defs><linearGradient id="${id}" x1="0" y1="0" x2="1" y2="1"><stop stop-color="${C[0]}"/><stop offset=".5" stop-color="${C[1]}"/><stop offset="1" stop-color="${C[2]}"/></linearGradient></defs><path class="${c ? '' : 'own'}" d="M${HEX}Z" fill="url(#${id})"/>${tint === c ? `<path class="now" d="M${HEX}Z" transform="scale(1.35)"/>` : ''}</svg>`, `aria-label="${c ? X(k.colorName(c)) : 'As the pad'}"`); }).join(''))}</div>`;
      h += row('jo' + (two ? ' duo' : ''), two ? 100 : 54, J.map(([n, t, i, on]) => cell('job:' + n, on, t, i ? ic(i, 22) : '')).join('') + cell('more', 0, 'More', ic('tune', 22)));
      return h;
    }
    function fill() {
      if (!b) return;
      dw.style.setProperty('--kin', `url(#kin-${k.theme()})`);
      const mine = !b.grp && chosen(), o = !b.fresh && mine, side = mine ? `<button type="button" class="sty" data-act="bk:side">${ic(b.fresh ? 'brush' : 'plus', 17)}${b.fresh ? 'Style' : 'Parts'}</button>` : '', as = o ? 'look' + S.sel : 'lib', d = S.pad;
      dw.querySelectorAll('[data-rw]').forEach(e => { scrolls[e.dataset.rw] = land() && e.classList.contains('lib') ? e.scrollTop : e.scrollLeft; });
      const was = b.as; b.as = as;
      const list = k.bringers(d).filter(a => a.on), top = `<button type="button" class="grip" aria-label="Move the drawer"><svg viewBox="0 0 28 12"><path d="M1 2 14 10 27 2"/></svg></button>` + (land() ? side && `<div class="lay">${side}</div>` : `<div class="lay">${['Whole screen', 'Small'].map((t, i) => `<button type="button" data-act="bk:lay:${i}" aria-pressed="${!!b.small === !!i}">${t}</button>`).join('')}${side || `<button type="button" class="prog" data-act="from"><span>Opens by itself with</span>${list.slice(0, 3).map(a => k.sign(a, a.site || a.name)).join('')}<i>${ic('plus', 15)}</i></button>`}</div>`);
      dw.classList.toggle('mine', !!mine);
      dw.innerHTML = top + (o ? `<div class="rows">${rows(o)}</div>` : `<div class="rw lib" data-rw="lib" style="--n:${LCOL}">${LIB.map((l, i) => `<button type="button" data-lib="${i}" style="${land() ? '' : `grid-area:${i < LCOL ? 1 : 2}/${i % LCOL + 1}`}" aria-label="Add: ${l[1]}">${l[0] === 'giz' ? k.giz({ t: 'giz' }) : l[0] === 'tab' ? `<i class="tb">${ic('plus', 20)}</i>` : '<canvas></canvas>'}<span>${l[1]}</span></button>`).join('')}</div>`);
      dw.querySelectorAll('[data-rw]').forEach(e => { const n = e.dataset.rw, on = $('[aria-pressed=true]', e); if (was === as || n === 'lib') e[land() && n === 'lib' ? 'scrollTop' : 'scrollLeft'] = scrolls[n] || 0; else if (on && on.offsetLeft > e.clientWidth * .8) e.scrollLeft = on.offsetLeft - e.clientWidth / 2 + on.offsetWidth / 2; });
      if (o) samples(o); else dw.querySelectorAll('[data-lib] canvas').forEach(cv => { const l = LIB[+cv.parentNode.dataset.lib], t = l[0], s = 60, w = /^(bar|vol)$/.test(t) ? 32 : t === 'touch' ? 64 : s, h = /^(btn|mod|scr|word)$/.test(t) ? 46 : t === 'touch' ? 48 : s; k.sample(cv, { t, s: [], nest: t === 'ball' ? 1 : 0, ...(t === 'mod' ? { l: 'Alt' } : t === 'btn' ? { ic: 'tap', look: { shape: 'soft' } } : t === 'scr' ? { l: 'Turn', ic: 'turn', look: { shape: 'soft' } } : t === 'word' ? { l: 'Soft', v: .3 } : t === 'loop' ? { look: { style: 'ticks' } } : t === 'half' ? { side: 'l', look: { style: 'dots' } } : t === 'dial' ? { look: { style: 'knurl' } } : {}) }, w, h); });
    }
    function samples(o) {
      const l = k.look(o), s = $('[data-rw="st"]', dw);
      if (!s) return;
      s.querySelectorAll('canvas').forEach(cv => {
        const [, n, v] = cv.parentNode.dataset.act.split(':'), color = o.look && o.look.color, C = color ? { color } : {};
        if (n === 'corner') { k.cornered(cv, v, 52, 44); return; }
        if (KEYS.test(o.t)) { const sh = n === 'shape' ? v : l.shape, r = sh === 'round'; k.sample(cv, { t: 'btn', s: [], look: { ...C, shape: sh, style: n === 'style' ? v : 'double' } }, r ? 44 : 54, r ? 44 : 42); return; }
        if (o.t === 'half') { k.sample(cv, { t: 'half', s: [], side: 't', look: { ...C, style: v } }, 84, 84); cv.style.marginBottom = '-54px'; cv.style.clipPath = 'inset(0 0 50px 0)'; return; }
        const flat = o.t === 'hbar', tall = /^(bar|vol)$/.test(o.t);
        k.sample(cv, { ...o, wide: 0, l: '', job: '', n: null, tk: null, tp: null, len: null, turn: null, ...(n === 'kind' ? { kind: v, nest: 1 } : {}), look: { ...C, ...(n === 'kind' || v === 'own' ? {} : { style: v }) } }, flat ? 74 : tall ? 32 : o.t === 'touch' ? 64 : 48, flat ? 40 : tall ? 50 : o.t === 'touch' ? 44 : 48);
      });
    }

    // ---------- the top: magnet, undo, done
    function heads() {
      if (!b) return;
      if (!hd.firstChild) hd.innerHTML = `<button type="button" class="mg" data-act="bk:mag" aria-label="Magnet">${ic('magnet', 26)}</button><button type="button" class="un" data-act="bk:undo" aria-label="Undo">${ic('undo', 27)}</button><button type="button" class="ok" data-act="bk:done" aria-label="Done"><svg viewBox="0 0 32 32"><path d="M4 17l8 8L28 7"/></svg></button><div class="mags" hidden></div><p class="emp" hidden></p>`;
      const m = $('.mg', hd), L = $('.mags', hd), e = $('.emp', hd);
      m.classList.toggle('on', !!M.on); m.setAttribute('aria-pressed', !!M.on);
      $('.un', hd).disabled = !S.past.length;
      L.hidden = !b.mag; e.hidden = !!b.busy || S.pad.parts.some(k.here);
      if (b.mag) L.innerHTML = MAGS.map(([t, , d], i) => `<button type="button" data-act="bk:step:${i}" aria-pressed="${!!M.on && M.i === i}"><b>${t}</b><span>${d}\u00b0</span></button>`).join('');
      e.innerHTML = `<b>Drag something in from ${land() ? 'the right' : 'below'}</b>or tap it`;
    }
    let noteT = 0;
    function note(t) { clearTimeout(noteT); let n = $('#bnote'); if (!n) { n = node('bnote'); bp.parentNode.append(n); } n.textContent = t; n.classList.add('on'); noteT = setTimeout(() => n.classList.remove('on'), 2600); }

    // ---------- what a tap does (data-act="bk:…"). Only what has to be drawn again is.
    // One change of the chosen part's look: at once on the pad, then in the drawer.
    function change(f) { const o = chosen(); if (!o) return; keep(); f(o); if (o.look && !Object.keys(o.look).length) delete o.look; const e = els(S.sel); e.innerHTML = k.face(o); k.settle(); k.ink(e); frame(); fill(); heads(); }
    const put_ = (o, n, v) => { o.look = { ...o.look }; if (v) o.look[n] = v; else delete o.look[n]; };
    const taps = {
      mag() { if (b.held) { b.held = 0; return; } M.on = M.on ? 0 : 1; b.mag = 0; save(); heads(); frame(); note(M.on ? 'Magnet on' : 'Magnet off'); },
      step(i) { M = { on: 1, i: +i }; b.mag = 0; save(); heads(); frame(); },
      undo() { b.grp = null; b.fresh = 0; act.undo(); k.draw(); },
      done() { act.done(); k.draw(); },
      lay(i) { if (!!b.small === !!+i) return; b.small = +i; S.sel = -1; b.grp = null; b.sh = b.to = 0; k.lay(); },
      none() { choose(-1); },
      // The parts and the looks of the chosen one, each one tap from the other.
      side() { b.fresh = b.fresh ? 0 : 1; b.saw = -1; shown(); },
      shape(v) { change(o => { if (isC(o)) b.was = o; put_(o, 'shape', v); delete o.look.corner; }); },
      corner(v) { change(o => { put_(o, 'shape', 'corner'); o.look.corner = v; const [w, h] = sized(), key = wide() ? 'fitw' : 'fit', p = at(o); o[key] = facing(Z(), S.sel, p, w, h, o[key]); if (Math.abs(p.w * w - p.h * h) > 1) { const m = clamp(Math.min(p.w * w, p.h * h), 40, 90), cx = p.x + p.w / 2, cy = p.y + p.h / 2; Object.assign(p, { w: m / w, h: m / h, x: cx - m / w / 2, y: cy - m / h / 2 }); keepIn(o, p); } }); },
      style(v) { change(o => put_(o, 'style', v === 'own' ? '' : v)); },
      kind(v) { change(o => { if (v === 'globe' || v === 'still') delete o.kind; else o.kind = v; }); },
      color(v = '') { change(o => put_(o, 'color', v)); },
      job(...n) { k.job(n.join(':')); },
      more() { S.sheet = 'more'; S.side = 'does'; k.draw(); }
    };
    const save = () => { try { localStorage.setItem('portalMagnet', JSON.stringify(M)); } catch (e) { /* for this run */ } };
    act.bk = (n, ...a) => { taps[n](...a); return false; };

    return {
      on: () => !!b, small: () => !!(b && b.small), wide: () => !!b && wide(), naming: () => !!(b && b.name), down, note,
      open(small) { b = { small: small && !land() ? 1 : 0, sh: 0, to: 0, saw: -1 }; q = null; },
      close() { b = null; q = null; cancelAnimationFrame(raf); raf = 0; dw.innerHTML = hd.innerHTML = ov.innerHTML = ''; },
      // Everything but the drawer is written anew.
      put(ph, html) { if (bp.parentNode !== ph) { ph.innerHTML = ''; ph.append(bp, dw, hd); dw.classList.add('new'); requestAnimationFrame(() => requestAnimationFrame(() => dw.classList.remove('new'))); } bp.innerHTML = html; },
      drawn() { if (!b) return; if (S.sel < 0) b.grp = null; if (S.sel >= S.pad.parts.length) S.sel = -1; if (!q || !q.G) shown(); else { aim(); frame(); } const n = b.name && $('#tname'); if (n && R.activeElement !== n) { n.focus(); n.select(); } },
      name(v) { if (b) b.name = v; },
      aimed() { if (b) { b.saw = -1; aim(); frame(); } },
      move(e) { if (!q || q.id !== e.pointerId) return; q.x = e.clientX; q.y = e.clientY; if (!q.moved && Math.hypot(q.x - q.x0, q.y - q.y0) > 6) q.moved = 1; if (q.move && (q.moved || q.on)) q.move(); },
      up(e) { if (!q || q.id !== e.pointerId) return; const f = q.up; if (q.x == null) { q.x = q.x0; q.y = q.y0; } if (q.wait) cancelAnimationFrame(q.wait); if (e.type === 'pointercancel') { if (q.G || q.on) f(); } else if (f) f(); q = null; },
      // One level back inside the editor; false: it is left.
      back() { if (b.mag) { b.mag = 0; heads(); } else if (S.sel >= 0) choose(-1); else return false; return true; }
    };
  }


  const api = { room, LIB, MAGS, toStep, seen, drawn, keepIn, group, around, guide, facing, under, free, tunes, degOf };
  if (typeof module === 'object' && module.exports) { module.exports = api; return; }
  root.PadBuild = api;
})(typeof window === 'undefined' ? globalThis : window);
