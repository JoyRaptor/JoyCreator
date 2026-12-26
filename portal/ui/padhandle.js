// The 3D handle: arrows move, boxes scale, quarter rings turn, the outer ring turns about the screen. It knows nothing of any
// program. All it says is {handle, axis, by, phase}; all it is told is which way is up and which parts there are.
(function () {
  'use strict';
  if (typeof document === 'undefined') return;
  const HUE = { x: '#ff5f72', y: '#93d657', z: '#559fff', view: '#e6e3f2' }, DEED = { m: 'move', s: 'scale', r: 'turn', o: 'turn' };
  // The three directions on the screen, as they lean toward him: right, up, left. With Z up, the left one is Y seen from
  // its far side, so its arrow is drawn the other way and its amounts run the other way.
  const AT = { right: [.87, .5], up: [0, -1], left: [-.87, .5] }, NEXT = { right: ['up', 'left'], up: ['left', 'right'], left: ['right', 'up'] };
  const axes = up => up === 'z' ? { right: ['x', 1], up: ['z', 1], left: ['y', -1] } : { right: ['x', 1], up: ['y', 1], left: ['z', 1] };
  let snap = false;

  function draw(can) {
    const A = axes(can.up), has = (k, d) => (can[DEED[k]] || '').includes(d), pt = (a, r) => [50 + AT[a][0] * r, 50 + AT[a][1] * r], f = n => n.toFixed(1);
    let s = !has('o', 'v') ? '' : `<g data-g="o"><circle class="hit" cx="50" cy="50" r="47"/><circle class="ln" cx="50" cy="50" r="47" stroke="${HUE.view}"/></g>`;
    for (const a in NEXT) {
      const [n] = A[a], [b, c] = NEXT[a], d = [];
      if (!has('r', n)) continue;
      for (let i = 1; i < 12; i++) { const t = i / 12 * Math.PI / 2, u = pt(b, 27 * Math.cos(t)), v = pt(c, 27 * Math.sin(t)); d.push(f(u[0] + v[0] - 50) + ' ' + f(u[1] + v[1] - 50)); }
      s += `<g data-g="r:${a}"><path class="hit" d="M${d.join('L')}"/><path class="ln" d="M${d.join('L')}" stroke="${HUE[n]}"/></g>`;
    }
    for (const a in AT) {
      const [n, g] = A[a], [x, y] = pt(a, 38 * g), [u, v] = pt(a, 28 * g), [k, l] = pt(a, -34 * g), side = [-AT[a][1] * 5.2, AT[a][0] * 5.2];
      if (has('s', n)) s += `<g data-g="s:${a}"><circle class="hit dot" cx="${f(k)}" cy="${f(l)}" r="8.500"/><path class="th" d="M50 50 ${f(k)} ${f(l)}" stroke="${HUE[n]}"/><rect x="${f(k - 4.2)}" y="${f(l - 4.2)}" width="8.400" height="8.400" rx="1.500" fill="${HUE[n]}"/></g>`;
      if (has('m', n)) s += `<g data-g="m:${a}"><circle class="hit dot" cx="${f(x - AT[a][0] * 3 * g)}" cy="${f(y - AT[a][1] * 3 * g)}" r="9"/><path class="ln" d="M50 50 ${f(u)} ${f(v)}" stroke="${HUE[n]}"/><path d="M${f(x + AT[a][0] * 3 * g)} ${f(y + AT[a][1] * 3 * g)} ${f(u + side[0])} ${f(v + side[1])} ${f(u - side[0])} ${f(v - side[1])}Z" fill="${HUE[n]}" stroke="${HUE[n]}" stroke-width="1.500" stroke-linejoin="round"/></g>`;
    }
    return `<svg class="gz" viewBox="0 0 100 100"><circle cx="50" cy="50" r="47" fill="#100d19"/>${s}</svg><span class="snap ${snap ? 'on' : ''}">Snap</span><span class="amt"></span><span class="no"><svg class="ic" viewBox="0 0 24 24"><path class="s" d="M6 6l12 12M18 6 6 18"/></svg></span>`;
  }

  const $ = (q, e) => e.querySelector(q);
  const units = (q, e) => { const r = q.svg.getBoundingClientRect(), k = 100 / Math.min(r.width, r.height); return [(e.clientX - r.left - r.width / 2) * k, (e.clientY - r.top - r.height / 2) * k]; };
  const say = (q, phase, by) => { q.by = by; q.hear({ handle: DEED[q.k], axis: q.name, by: +by.toFixed(4), phase }); };

  // hear(said) is the plug. False when nothing of the handle was touched.
  function down(q, e, can, hear) {
    const s = e.target.closest('.snap'), g = e.target.closest('[data-g]');
    if (s) { snap = !snap; s.classList.toggle('on', snap); return; }
    if (!g) return;
    [q.k, q.a] = g.dataset.g.split(':');
    [q.name, q.sign] = q.a ? axes(can.up)[q.a] : ['view', 1];
    q.hear = hear; q.svg = $('.gz', q.el); q.from = q.last = units(q, e); q.turn = 0;
    g.classList.add('cur'); q.el.classList.add('hold'); q.el.classList.toggle('left', q.from[0] > 0);
    say(q, 'start', q.k === 's' ? 1 : 0);
  }
  function move(q, e) {
    if (!q.hear) return;
    const { k, a } = q, u = units(q, e), d = [u[0] - q.from[0], u[1] - q.from[1]], n = $('.no', q.el), b = n.getBoundingClientRect(), st = (v, s) => snap ? Math.round(v / s) * s : v;
    const along = a ? d[0] * AT[a][0] + d[1] * AT[a][1] : 0;
    let by, words;
    if (k === 'o') { const w = Math.atan2(u[1], u[0]) - Math.atan2(q.last[1], q.last[0]); q.turn += Math.atan2(Math.sin(w), Math.cos(w)) * 57.3; q.last = u; by = st(-q.turn, 15); }
    if (k === 'm') by = st(along * .03 * q.sign, .25);
    if (k === 's') by = Math.max(.1, st(1 - along * .025 * q.sign, .1));
    if (k === 'r') { const [b1, c1] = NEXT[a], t = [AT[c1][0] - AT[b1][0], AT[c1][1] - AT[b1][1]]; by = st((d[0] * t[0] + d[1] * t[1]) / Math.hypot(...t) * 2.2 * q.sign, 15); }
    if (k === 'm') words = `${by < 0 ? '\u2212' : '+'}${Math.abs(by).toFixed(2)}`; else words = k === 's' ? `\u00d7${by.toFixed(2)}` : `${Math.round(by)}\u00b0`;
    q.off = Math.hypot(e.clientX - b.left - b.width / 2, e.clientY - b.top - b.height / 2) < 34;
    n.classList.toggle('on', q.off);
    say(q, 'go', q.off ? k === 's' ? 1 : 0 : by);
    $('.amt', q.el).textContent = q.off ? 'As it was' : `${a ? q.name.toUpperCase() + ' ' : ''}${words}`;
  }
  function up(q, real) {
    if (!q.hear) return;
    say(q, !real || q.off ? 'undo' : 'keep', q.by);
    q.el.classList.remove('hold', 'left');
    const c = $('.cur', q.el);
    if (c) c.classList.remove('cur');
    $('.no', q.el).classList.remove('on');
    $('.amt', q.el).textContent = '';
  }
  window.PadHandle = { draw, down, move, up, HUE };
})();
