// The 3D handle: arrows move, boxes scale, quarter rings turn, the outer ring turns about the screen. It knows nothing of any
// program. All it says is {handle, axis, by, phase, space?, fine?}; all it is told is what the three directions are called here and
// there (`axes`, made by PadPlugs.axes) and which parts there are. It draws from one small camera, `eye`.
(function () {
  'use strict';
  if (typeof document === 'undefined') return;
  // Joy Creator's own gradients: red is Capture's into its hot pink, green is Studio's, blue is the one of picture layers.
  const GRAD = { x: ['#fa3d5d', '#ff008c'], y: ['#35f6bf', '#97fe8b'], z: ['#4397fd', '#55e0f9'] }, HUE = { x: '#ff2f7d', y: '#62fba6', z: '#4cb9fb', view: '#ffffff' }, DEED = { m: 'move', s: 'scale', r: 'turn', o: 'turn' };
  // right: across. up. left: toward him. Each is followed by the two it turns, in the order a right hand turns them.
  const V3 = { right: [1, 0, 0], up: [0, 1, 0], left: [0, 0, 1] }, NEXT = { right: ['up', 'left'], up: ['left', 'right'], left: ['right', 'up'] };
  const HOME = { yaw: Math.PI / 4, pitch: .6155 }, calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
  const learned = window.PadPlugs.feel();
  let snap = false, drawn = 0;

  // [right, down, toward him] on the screen, for one unit along a direction.
  // Everything is a little smaller when one looks straight at two of them, so that nothing pokes into the outer ring.
  function fit(eye) {
    const c = Math.abs(Math.cos(eye.yaw)), s = Math.abs(Math.sin(eye.yaw)), q = Math.abs(Math.sin(eye.pitch));
    return Math.min(1.130, .93 / Math.max(Math.hypot(c, s * q), Math.hypot(s, c * q), Math.abs(Math.cos(eye.pitch))));
  }
  function see(a, eye, k = fit(eye)) {
    const [x, y, z] = V3[a], c = Math.cos(eye.yaw), s = Math.sin(eye.yaw), X = x * c - z * s, D = x * s + z * c, p = Math.cos(eye.pitch), q = Math.sin(eye.pitch);
    return [k * X, -k * (y * p - D * q), y * q + D * p];
  }
  const f = n => n.toFixed(2), P = L => 'M' + L.map(p => f(p[0]) + ' ' + f(p[1])).join('L');

  // The outline of a rod or an arc, r to each side of its line. What it is filled with is his backing, clear to begin with.
  function tube(d, r) {
    const L = d.slice(1).split('L').map(p => p.split(' ').map(Number)), side = k => L.map((p, i) => { const a = L[Math.max(0, i - 1)], b = L[Math.min(L.length - 1, i + 1)], n = Math.hypot(b[0] - a[0], b[1] - a[1]) || 1; return [p[0] - (b[1] - a[1]) / n * r * k, p[1] + (b[0] - a[0]) / n * r * k]; });
    const A = side(1), B = side(-1).reverse(), end = p => `A${f(r)} ${f(r)} 0 0 0 ${f(p[0])} ${f(p[1])}`;
    return P(A) + end(B[0]) + P(B).replace('M', 'L') + end(A[0]) + 'Z';
  }

  // look: {fin, edge, glow, fat}, the buttons' own finish and strengths; `fat`: larger, with thicker grips, for a small ring. Full and flat are solid; the others are glass with a lit edge.
  function draw(can, eye = HOME, look = {}) {
    const solid = /^(full|flat)$/.test(look.fin || ''), glow = look.glow == null ? .6 : look.glow, lit = .55 + .45 * Math.min(1, look.edge == null ? .65 : look.edge), line = (d, w, g, k = '') => `<path d="${d}" fill="none" stroke="${g}" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round" ${k}/>`;
    // A rod or an arc; and a flat shape in the same manner.
    const fat = !!look.fat, rod = (d, g, w = fat ? 5.6 : 4.4) => solid ? line(d, w - 1.100, g, 'class="ln"') : (glow > .02 ? line(d, w + 6, g, `class="gw" opacity="${f(.13 * glow)}"`) + line(d, w + 2.800, g, `class="gw" opacity="${f(.2 * glow)}"`) : '') + (t => `<path class="bk" d="${t}"/><path class="in" d="${t}" fill="${g}"/><path d="${t}" fill="none" stroke="${g}" stroke-width=".85" stroke-linejoin="round" opacity="${f(lit)}"/>`)(tube(d, (w - .800) / 2));
    const plate = (d, c, g, dark) => solid ? `<path d="${d}" fill="${c}" stroke="${c}" stroke-width=".4" stroke-linejoin="round"/>${dark ? `<path d="${d}" fill="#05030f" opacity="${dark}"/>` : ''}` : `<path class="bk" d="${d}"/><path class="in" d="${d}" fill="${c}"/><path d="${d}" fill="none" stroke="${g}" stroke-width=".85" stroke-linejoin="round" opacity="${f(lit)}"/>`;
   
    const E = { right: see('right', eye), up: see('up', eye), left: see('left', eye) }, has = (k, a) => (can[DEED[k]] || '').includes(a === 'v' ? 'v' : can.axes[a].send), pt = (a, r) => [50 + E[a][0] * r, 50 + E[a][1] * r];
    const N = ++drawn, pal = typeof PAL === 'undefined' ? ['#ff4f9a', '#b14dff', '#38c8ff'] : PAL;
    let defs = '', s = '';
    const grad = (id, a, b, L) => { id += N; defs += `<linearGradient id="${id}" gradientUnits="userSpaceOnUse" x1="${f(a[0])}" y1="${f(a[1])}" x2="${f(b[0])}" y2="${f(b[1])}">${L.map((c, i) => `<stop offset="${i / (L.length - 1)}" stop-color="${c}"/>`).join('')}</linearGradient>`; return `url(#${id})`; };
    if (has('o', 'v')) {
      // The outer ring is the theme's own, drawn by the page under this picture; here is only where it is held.
      s += '<g data-g="o"><circle class="hit" cx="50" cy="50" r="45"/></g>';
    }
    // The whole body of an arrow or a box can be held. The rings cross them, so the bodies lie under the rings.
    for (const a in V3) for (const [k, r, w] of [['s', -36, -13], ['m', 38, 9]]) if (has(k, a) && Math.hypot(E[a][0], E[a][1]) >= .24) s += `<path class="hit" data-g="${k}:${a}" data-body="1" d="${P([pt(a, w * can.axes[a].turn), pt(a, r * can.axes[a].turn)])}"/>`;
    for (const a in NEXT) {
      const { name, send } = can.axes[a], [b, c] = NEXT[a], at = t => { const u = pt(b, 30 * Math.cos(t)), v = pt(c, 30 * Math.sin(t)); return [u[0] + v[0] - 50, u[1] + v[1] - 50]; }, d = [], all = [];
      if (!has('r', a)) continue;
      for (let i = 0; i <= 10; i++) d.push(at((.21 + .058 * i) * Math.PI / 2));     // short of the heads and boxes at its ends
      // Its sign: it goes both ways. Where an arrow crosses the middle it stands beside it.
      const mid = (can.axes[a].turn < 0 ? .36 : .5) * Math.PI / 2, m0 = at(mid), m1 = at(mid + .02), tl = Math.hypot(m1[0] - m0[0], m1[1] - m0[1]) || 1, tx = (m1[0] - m0[0]) / tl, ty = (m1[1] - m0[1]) / tl, two = [1, -1].map(q => P([[m0[0] + q * tx * 5, m0[1] + q * ty * 5], [m0[0] + q * tx * 1.1 - ty * 3.1, m0[1] + q * ty * 1.1 + tx * 3.1], [m0[0] + q * tx * 1.1 + ty * 3.1, m0[1] + q * ty * 1.1 - tx * 3.1]]) + 'Z').join('');
      for (let i = 0; i < 48; i++) all.push(at(i / 24 * Math.PI));
      s += `<g data-g="r:${a}" data-n="${send}"><path class="hit" d="${P(d)}"/><g class="mv" data-mv="r"><path class="orb" d="${P(all)}Z" stroke="${HUE[name]}"/>${rod(P(d), grad('gzr' + a, d[0], d[10], GRAD[name]))}<path class="two" d="${two}" fill="${GRAD[name][1]}" stroke="#0b0814" stroke-width=".7" stroke-linejoin="round"/></g></g>`;
    }
    // What points away lies behind what comes toward him.
    const bits = [];
    for (const a in V3) {
      const { name, turn } = can.axes[a], [ux, uy, near] = E[a], len = Math.hypot(ux, uy), flat = len < .24 ? ' class="gone"' : '', L = GRAD[name];
      if (has('s', a)) {
        const [k, l] = pt(a, -36 * turn), H = 4.300, faces = [];
        for (const b in V3) {
          const g = Math.sign(E[b][2]) || 1, [c, e] = Object.keys(V3).filter(q => q !== b), q = (m, n) => [k + H * (g * E[b][0] + m * E[c][0] + n * E[e][0]), l + H * (g * E[b][1] + m * E[c][1] + n * E[e][1])];
          faces.push(plate(P([q(1, 1), q(1, -1), q(-1, -1), q(-1, 1)]) + 'Z', b === 'up' ? L[1] : L[0], b === 'up' ? L[1] : L[0], b === 'up' ? 0 : b === 'left' ? .16 : .42));
        }
        bits.push([-near * turn, `<g data-g="s:${a}"${flat}><circle class="hit dot" cx="${f(k)}" cy="${f(l)}" r="8.500"/><path class="th" d="${P([[50, 50], [k, l]])}" stroke="${L[0]}"/><g class="mv" data-mv="s">${faces.join('')}</g></g>`]);
      }
      if (has('m', a)) {
        const [x, y] = pt(a, 41 * turn), [u, v] = pt(a, 25.5 * turn), wd = fat ? 5.200 : 4.200, w = [-uy / (len || 1) * wd, ux / (len || 1) * wd], g = grad('gzm' + a, [50, 50], [x, y], L), o = [ux / (len || 1) * turn, uy / (len || 1) * turn];
        const chev = [5, 10, 15, 20].map(r => { const h = [50 + o[0] * (r + 2.200), 50 + o[1] * (r + 2.200)], t = n => [50 + o[0] * r + n * w[0] * .5, 50 + o[1] * r + n * w[1] * .5]; return P([t(1), h, t(-1)]); }).join('');
        bits.push([near * turn, `<g data-g="m:${a}"${flat}><circle class="hit dot" cx="${f((x + u) / 2)}" cy="${f((y + v) / 2)}" r="${fat ? 10 : 8.500}"/><g class="mv" data-mv="sh">${rod(P([[50, 50], [u, v]]), g)}</g><path class="mv fl" data-mv="fl" d="${chev}" stroke="#fff"/>`
          + `<g class="mv" data-mv="tip">${plate(P([[x, y], [u + w[0], v + w[1]], [u - w[0], v - w[1]]]) + 'Z', L[1], L[1])}${solid ? `<path d="${P([[x, y], [u, v], [u - w[0], v - w[1]]])}Z" fill="#05030f" opacity=".2"/>` : ''}<text class="${solid ? 'dkt' : ''}" x="${f(u * .73 + x * .27)}" y="${f(v * .73 + y * .27 + 1.500)}">${name.toUpperCase()}</text></g></g>`]);
      }
    }
    s += bits.sort((a, b) => a[0] - b[0]).map(b => b[1]).join('');
    return `<svg class="gz${fat ? ' fat' : ''}" ${fat ? 'data-wide="81" viewBox="9.500 9.500 81 81"' : 'viewBox="0 0 100 100"'}><defs>${defs}</defs><circle class="bd" cx="50" cy="50" r="${fat ? 40.5 : 50}"/>${s}</svg><span class="amt"></span><span class="no"><svg class="ic" viewBox="0 0 24 24"><path class="s" d="M6 6l12 12M18 6 6 18"/></svg></span>`;
  }

  // The three directions alone, for choosing what they are called.
  function tiny(axes) {
    const N = ++drawn;
    let s = '', defs = '';
    for (const a in V3) {
      const [x, y] = see(a, HOME), { name, turn } = axes[a], u = 50 + x * 32 * turn, v = 50 + y * 32 * turn, L = GRAD[name];
      defs += `<linearGradient id="gzt${a}${N}" gradientUnits="userSpaceOnUse" x1="50" y1="50" x2="${f(u)}" y2="${f(v)}"><stop stop-color="${L[0]}"/><stop offset="1" stop-color="${L[1]}"/></linearGradient>`;
      s += `<path d="M50 50L${f(u)} ${f(v)}" stroke="url(#gzt${a}${N})"/><circle cx="${f(u)}" cy="${f(v)}" r="12" fill="${L[1]}"/><text x="${f(u)}" y="${f(v + 6)}">${name.toUpperCase()}</text>`;
    }
    return `<svg class="ax3" viewBox="0 0 100 100"><defs>${defs}</defs>${s}</svg>`;
  }

  const $ = (q, e) => e.querySelector(q);
  const units = (q, e) => { const r = q.svg.getBoundingClientRect(), k = (+q.svg.dataset.wide || 100) / Math.min(r.width, r.height); return [(e.clientX - r.left - r.width / 2) * k, (e.clientY - r.top - r.height / 2) * k]; };
  // `real` is along the true direction; what is sent has the program's sign, what is shown has his own.
  const say = (q, phase, by) => { q.by = by; q.hear({ handle: DEED[q.k], axis: q.name, by: +(q.k === 's' ? by : by * q.sign).toFixed(4), phase, ...(q.space ? { space: q.space } : {}), ...(q.gain < .5 ? { fine: true } : {}) }); };

  // Only what is held moves, by transform alone: an arrow streams along its line, a box stretches along its own, a ring turns in
  // its own plane.
  function alive(q, by) {
    const M = (n, a, b, c, d) => q.cur.querySelectorAll(`[data-mv="${n}"]`).forEach(e => { e.style.transform = `matrix(${[a, b, c, d, 50 - a * 50 - c * 50, 50 - b * 50 - d * 50].map(v => v.toFixed(4)).join()})`; });
    const [x, y] = q.dir || [0, 0], along = (n, k, cx, cy) => { const a = 1 + (k - 1) * x * x, b = (k - 1) * x * y, d = 1 + (k - 1) * y * y; q.cur.querySelectorAll(`[data-mv="${n}"]`).forEach(e => { e.style.transform = `matrix(${[a, b, b, d, cx - a * cx - b * cy, cy - b * cx - d * cy].map(v => v.toFixed(4)).join()})`; }); };
    if (q.k === 'm') {
      const u = by / .03, go = 9 * Math.tanh(u / 40), out = go * q.turn, slip = calm ? 0 : ((u * q.turn * .6) % 6 + 6) % 6 * q.turn;
      along('sh', Math.max(.4, 1 + out / (25.5 * q.len)), 50, 50);
      $('[data-mv=tip]', q.cur).style.transform = `translate(${(x * go).toFixed(2)}px,${(y * go).toFixed(2)}px)`;
      $('[data-mv=fl]', q.cur).style.transform = `translate(${(x * slip).toFixed(2)}px,${(y * slip).toFixed(2)}px)`;
    }
    if (q.k === 's') { const e = $('.dot', q.cur); along('s', Math.max(.3, Math.min(3, by)), +e.getAttribute('cx'), +e.getAttribute('cy')); }
    if (q.k === 'r' && q.flat) {
      // The same turn, seen from where he looks: into the ring's own plane, round, and back.
      const [b, c, D] = q.flat, t = by / 57.3, k = Math.cos(t), n = Math.sin(t), p = [b[0] * k + c[0] * n, b[1] * k + c[1] * n], r = [c[0] * k - b[0] * n, c[1] * k - b[1] * n];
      M('r', (p[0] * c[1] - r[0] * b[1]) / D, (p[1] * c[1] - r[1] * b[1]) / D, (r[0] * b[0] - p[0] * c[0]) / D, (r[1] * b[0] - p[1] * c[0]) / D);
    }
  }

  // hear(said) is the plug. Nothing happens when nothing of the handle was touched.
  function down(q, e, can, hear, eye = HOME, space = '') {
    const g = e.target.closest('[data-g]');
    if (!g || g.classList.contains('gone')) return;
    [q.k, q.a] = g.dataset.g.split(':');
    const A = q.a && can.axes[q.a], v = q.a && see(q.a, eye);
    Object.assign(q, A ? { name: A.send, sign: A.sign, shown: A.name, turn: A.turn, len: Math.max(.35, Math.hypot(v[0], v[1])), dir: [v[0] / (Math.hypot(v[0], v[1]) || 1), v[1] / (Math.hypot(v[0], v[1]) || 1)] } : { name: 'view', sign: 1, shown: '', turn: 1, dir: null });
    if (q.k === 'r') { const [b, c] = NEXT[q.a].map(n => see(n, eye)), D = b[0] * c[1] - b[1] * c[0]; q.flat = Math.abs(D) > .12 ? [b, c, D] : null; q.way = [c[0] - b[0], c[1] - b[1]]; }
    q.space = q.k === 'o' ? '' : space;
    q.gain = learned.start(DEED[q.k], performance.now()); q.went = 0; q.turned = 0;
    q.hear = hear; q.cur = g.dataset.body ? $(`g[data-g="${g.dataset.g}"]`, q.el) : g; q.svg = $('.gz', q.el); q.from = q.last = units(q, e); q.round = 0;
    q.cur.classList.add('cur'); q.el.classList.add('hold'); q.el.classList.toggle('left', q.from[0] > 0);
    if (q.k === 'o') q.at = Math.atan2(q.from[1], q.from[0]);
    say(q, 'start', q.k === 's' ? 1 : 0);
  }
  function move(q, e) {
    if (!q.hear) return;
    const { k } = q, u = units(q, e), d = [u[0] - q.from[0], u[1] - q.from[1]], n = $('.no', q.el), b = n.getBoundingClientRect(), st = (v, s) => snap ? Math.round(v / s) * s : v;
    const along = q.dir ? (d[0] * q.dir[0] + d[1] * q.dir[1]) / q.len * .9 : 0, angle = (p, o) => { const w = Math.atan2(p[1], p[0]) - Math.atan2(o[1], o[0]); return Math.atan2(Math.sin(w), Math.cos(w)) * 57.3; };
    let by, words;
    if (k === 'o') { q.at = Math.atan2(u[1], u[0]); q.round += angle(u, q.last); q.turned = -q.round; by = st(q.turned * q.gain, 15); }
    if (k === 'm') by = st(window.PadPlugs.ramp(along) * .03 * q.gain, .25);
    // As far to half as to double, so that it never runs into nothing.
    if (k === 's') { const v = -window.PadPlugs.ramp(along) * .025 * q.turn * q.gain; by = Math.max(snap ? .1 : .01, st(v < 0 ? 1 / (1 - v) : 1 + v, .1)); }
    if (k === 'r') {
      // The finger's place in the plane of the ring; seen edge on there is none, and the way along it counts.
      if (q.flat) { const [B, C, D] = q.flat, into = p => [(p[0] * C[1] - p[1] * C[0]) / D, (p[1] * B[0] - p[0] * B[1]) / D]; if (Math.hypot(...u) > 5) q.round += angle(into(u), into(q.last)); q.turned = q.round; } else q.turned = (d[0] * q.way[0] + d[1] * q.way[1]) / (Math.hypot(...q.way) || 1) * 2.200;
      by = st(q.turned * q.gain, 15);
    }
    q.last = u;
    q.went = k === 'm' || k === 's' ? along : q.turned * (k === 'o' ? .4 : .6);
    q.off = Math.hypot(e.clientX - b.left - b.width / 2, e.clientY - b.top - b.height / 2) < 34;
    if (q.off) by = k === 's' ? 1 : 0;
    const mine = k === 's' ? by : by * q.turn;
    if (k === 'm') words = `${mine < 0 ? '\u2212' : '+'}${Math.abs(mine).toFixed(q.gain < .5 ? 3 : 2)}`; else words = k === 's' ? `\u00d7${by.toFixed(q.gain < .5 ? 3 : 2)}` : `${q.gain < .5 ? mine.toFixed(1) : Math.round(mine)}\u00b0`;
    n.classList.toggle('on', q.off);
    say(q, 'go', by);
    alive(q, k === 'm' && !q.off ? along * .03 : by);       // the arrow goes with the finger, whatever it counts for
    $('.amt', q.el).textContent = q.off ? 'As it was' : `${q.shown ? q.shown.toUpperCase() + ' ' : ''}${words}`;
  }
  function up(q, real) {
    if (!q.hear) return;
    say(q, !real || q.off ? 'undo' : 'keep', q.by);
    if (real && !q.off) learned.end(DEED[q.k], Math.abs(q.went), Math.sign(q.went), performance.now());
    q.el.classList.remove('hold', 'left');
    q.cur.classList.remove('cur');
    q.cur.querySelectorAll('.mv').forEach(e => { e.style.transform = ''; });
    $('.no', q.el).classList.remove('on');
    $('.amt', q.el).textContent = '';
  }
  window.PadHandle = { draw, tiny, down, move, up, learned, HUE, HOME, snap: v => v == null ? snap : snap = v };
})();
