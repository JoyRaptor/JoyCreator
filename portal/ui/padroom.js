// The pads: buttons, sliders, dials, sticks and rings for a program, and the one editor that changes them. controls.js draws the
// home they are chosen from and says where the one that runs has its place; here are its parts, and what a finger on them does.
// They are drawn with the theme editor's own shapes and colors (kit.js, screens2.js) and run by the engine
// (CONTRACT.md, "Pads"); this page never decides what a control may do. live.js opens and closes it.
(function (THEME) {
  'use strict';
  if (!THEME || typeof SC === 'undefined' || !window.PadBook || !window.PadParts) return;
  const B = window.PadBook, PP = window.PadParts, portal = window.portal;
  const host = document.createElement('div');
  host.id = 'padroom';
  host.style.cssText = 'position:absolute;inset:0;z-index:4;display:none;touch-action:none;pointer-events:none';
  const root = host.attachShadow({ mode: 'open' });
  root.innerHTML = '<link rel="stylesheet" href="padroom.css"><div id="phone"></div>';
  document.getElementById('stage').append(host);

  const $ = (q, e = root) => e.querySelector(q), clamp = (v, a, b) => Math.max(a, Math.min(b, v)), copy = o => JSON.parse(JSON.stringify(o));
  const X = t => String(t).replace(/[&<>"']/g, m => `&#${m.charCodeAt(0)};`);
  const ic = (n, z = 22) => `<svg class="ic" style="width:${z}px;height:${z}px" viewBox="0 0 24 24" aria-hidden="true">${n === 'lock' ? '<rect x="4.500" y="10.500" width="15" height="10.500" rx="2.500"/><path class="s" d="M8 10.500V7.500a4 4 0 0 1 8 0v3"/>' : n === 'tick' ? '<path class="s" style="stroke-width:2.600" d="m5 12.500 4.800 4.800L19.500 7"/>' : IC[n] || ''}</svg>`;
  const cross = '<span class="ghost"><svg viewBox="0 0 24 24"><path d="M12 2v20M2 12h20"/></svg></span>';

  let on = { id: '', name: '' }, out = null, shown = false;
  let list = [], apps = [], front = { app: '', title: '' }, unknown = 0;       // unknown: pads a newer version made
  let bd = null;                                    // the editor where the pad stands (padbuild.js); the PC's own page has none
  const building = () => !!bd && bd.on();
  const S = { run: null, wide: false, mode: 'use', pad: null, sel: -1, rec: null, mods: {}, sheet: '', plus: false, past: [], hint: '', layer: 0, once: 0, wedge: 0, extra: false, side: 'does', scope: 'part', kb: 'Letters', tab: {}, top: -1, next: 0, toast: null, ask: null, make: null, fan: null };
  // What was put away: ready pads he removed.
  let away = { ready: [] };
  try { away = { ...away, ...JSON.parse(localStorage.getItem('portalPadsAway')) }; } catch (e) { /* nothing yet */ }
  const keepAway = () => { try { localStorage.setItem('portalPadsAway', JSON.stringify(away)); } catch (e) { /* for this run */ } };

  // ---------- which pad
  // A touchpad is a part like any other. The one for no program at all is offered on the PC only: on the phone the page has its own.
  const isPlain = B.isPlain;
  const readyOnes = () => Object.keys(B.READY).filter(k => !away.ready.includes(k)).map(k => B.ready(k)).filter(r => r.programs.length || r.sites.length || api.hub && !list.some(isPlain)).filter(r => !(r.programs.length || r.sites.length) || !B.standsFor(list, r).length);
  let ready = [], order = [], hues = {};
  try { order = JSON.parse(localStorage.getItem('portalPadOrder')) || []; hues = JSON.parse(localStorage.getItem('portalPadHues')) || {}; } catch (e) { /* as they come */ }
  const keyOf = B.keyOf, all = () => B.arrange(list.concat(ready), order);
  const keep = (k, v) => { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) { /* for this run */ } };
  // After every change: each pad has its place, and a gradient of its own that no other one wears as long as there are enough.
  const HUES = ['ocean', 'flamingo', 'joybot', 'lagoon', 'sunset', 'miami'], hueKey = d => book(d) || (d.programs[0] && B.program(d.programs[0])) || d.sites[0] || keyOf(d);
  function settle() {
    ready = readyOnes();
    const seen = list.concat(ready), next = B.settle(seen, order, book), was = JSON.stringify(hues);
    if (next.join() !== order.join()) keep('portalPadOrder', order = next);
    for (const d of seen) { const k = hueKey(d), n = h => seen.filter(e => hues[hueKey(e)] === h).length; if (!COLORS['app-' + k] && !hues[k]) hues[k] = HUES.slice().sort((a, b) => n(a) - n(b))[0]; }
    if (JSON.stringify(hues) !== was) keep('portalPadHues', hues);
    api.changed();
  }
  const follow = () => B.match(all(), front.app, front.title);
  // The pad that runs: the one he opened, or with AutoX the first that fits the program in front.
  const cur = () => S.mode !== 'use' ? S.pad : S.run === 'auto' ? follow() : S.run && all().find(d => keyOf(d) === S.run) || null;
  const book = d => { const k = (d.programs.map(B.program).concat(d.sites.map(s => s.toLowerCase()))).find(k => B.NAMES[k]); return k || ''; };
  const appOf = d => apps.find(a => d.sites.includes(a.site)) || apps.find(a => d.programs.some(p => B.program(p) === B.program(a.id)));
  // Portal's own window is no program to make a pad for, and nobody knows a program by its file.
  const self = () => /^(joy-?portal|cc\.joycreator)/i.test(B.program(front.app)), NAMED = { explorer: 'File Explorer', chrome: 'Chrome', msedge: 'Edge', firefox: 'Firefox', code: 'VS Code', winword: 'Word', excel: 'Excel', powerpnt: 'PowerPoint', cmd: 'Command Prompt', windowsterminal: 'Terminal', applicationframehost: 'Windows app' };
  const frontName = () => { if (self()) return ''; const a = apps.find(a => a.front && a.site) || apps.find(a => B.program(a.id) === B.program(front.app)), k = B.program(front.app); return (a && (a.site || a.name)) || B.NAMES[k] || NAMED[k] || k.replace(/[-_]+/g, ' ').replace(/^./, c => c.toUpperCase()); };
  // The program's own picture where the computer sent one; else a sign of ours for what it is for, in its colors.
  const SIGNS = { touchpad: ['pad', '#3b2f63', '#7a5cff'], krita: ['brush', '#ff5fa8', '#5b6cff'], photoshop: ['rows', '#0a2f55', '#31a8ff'], youtube: ['play', '#ff2d2d', '#b80f2a'], zbrush: ['drop', '#4a4a52', '#d9722e'], blender: ['cube', '#e87d0d', '#24579b'], kodi: ['tv', '#123f5c', '#17b2e7'], jellyfin: ['tv', '#a95cff', '#2f7fd6'], vlc: ['film', '#ff9a3d', '#e0561b'], 'media center': ['note', '#1f7f8f', '#3f7dff'], afterfx: ['frame', '#2b1a5e', '#8b5cff'] };
  const sign = (a, name) => {
    if (a && a.icon) return `<img class="app" src="data:image/png;base64,${X(a.icon)}" alt="">`;
    const k = Object.keys(SIGNS).find(k => k === String(name || '').toLowerCase()), [i, c1, c2] = SIGNS[k] || ['squares', '#3a3354', '#241e38'];
    return `<span class="app" style="background:linear-gradient(135deg,${c1},${c2})">${ic(i, 24)}</span>`;
  };

  // The same for the home, which draws it itself: a picture, or a sign's name, or nothing.
  // The pictures of the programs that pads are for are kept on the phone, for each computer its own: there at once, and while it is away.
  let shelf = {};
  try { shelf = JSON.parse(localStorage.getItem('portalFaces')) || {}; localStorage.removeItem('portalIcons'); } catch (e) { /* they come again */ }
  const facesOf = id => shelf[id] || {};
  function pictured(id, png, from = on.id) {
    const k = B.program(id);
    if (!from || !list.some(d => d.programs.some(p => B.program(p) === k)) && !B.READY[k] || !B.shelve(shelf, from, k, png)) return;
    keep('portalFaces', shelf);
    if (from === on.id) api.changed();
  }
  const pics = {}, iconOf_ = d => {
    const a = appOf(d), k = book(d), its = facesOf(on.id), png = its[d.programs.map(B.program).find(p => its[p])] || a && !a.site && a.icon;
    if (png) { const p = pics[png] = pics[png] || new Image(); if (!p.src) { p.onload = () => api.changed(); p.src = 'data:image/png;base64,' + png; } return { pic: p }; }
    return SIGNS[k] ? { sign: SIGNS[k][0] } : null;
  };

  // ---------- a part's look: the theme everywhere, then this pad's, then its own
  const STYLE = { btn: 'finish', shift: 'finish', bar: 'bars', hbar: 'bars', dial: 'dials', stick: 'sticks', touch: 'pad', mb: 'finish', giz: 'finish', loop: 'ring', half: 'bars', vol: 'bars', cross: 'sticks', mod: 'finish', scr: 'finish' };
  // Drawn by padparts.js, words and all. The others keep their faces: a touchpad, a number, a ring of tools, the parts of a controller.
  const DRAWN = /^(btn|shift|mb|bar|hbar|dial|stick|ball|loop|half|vol|word|mod|scr|ribbon|tips|brushes|pile|cross)$/, drawn = p => (DRAWN.test(p.t) || PP.turns(p)) && !p.code;
  const lookOf = (d, p) => {
    const k = STYLE[p.t], own = 'app-' + (d && d.programs ? book(d) : ''), o = { color: COLORS[own] ? own : d && d.programs && !d.controller && hues[hueKey(d)] || THEME.color, shape: THEME.shape, style: k ? THEME[k] : '' };
    for (const v of [d.look, p.look]) if (v) for (const n of ['color', 'shape', 'style']) if (v[n] && (n === 'color' ? CAT.color.o[v[n]] : n === 'shape' ? CAT.shape.o[v[n]] || PP.OWN_SHAPES[v[n]] : k && (CAT[k].o[v[n]] || p.t === 'loop' && v[n] === 'dial'))) o[n] = v[n];
    if ((p.t === 'vol' || p.t === 'cross') && !(p.look && p.look.style)) o.style = p.t === 'vol' ? 'own' : 'cross';
    o.corner = !!(p.look && p.look.shape === 'corner');
    return o;
  };
  // The shape of a key beside a round thing: its own, else the pad's, else the one of the theme.
  const cornerOf = (d, p) => [p.look, d.look].map(l => l && l.corner).find(k => CAT.corner.o[k]) || THEME.corner || 'hug';
  // Runs f as if this look were the theme.
  function dressed(l, k, f) {
    const T_ = THEME, was = { ...T_ }, pal = PAL;
    T_.shape = l.shape;
    if (k) T_[k] = l.style;
    setPal(l.color, LV.vivid);
    try { return f(T_); } finally { Object.assign(T_, was); PAL = pal; }
  }
  const PAD = 12;                                 // room round a part for its glow
  // A round part and where its circle lies in its box. A button marked as a corner hugs the one it stands on.
  const ROUND = /^(giz|ball|ring|dial|stick)$/;
  function circle(o, w, h) {
    const [y, R] = o.t === 'giz' ? [h / 2, (Math.min(w, h) - 8) * .5] : o.t === 'ball' ? o.l ? [(h - 18) / 2, Math.min(w - 4, h - 22) * .48] : [h / 2, (Math.min(w, h) - 8) * .48] : o.t === 'ring' ? [(h - 20) / 2, Math.min(w - 4, h - 24) * .47] : [Math.min(w, h - 20) / 2, Math.min(w, h - 20) / 2 - 3];
    return { x: w / 2, y, R };
  }
  const roundOf = (d, p) => d.parts.find(o => o !== p && ROUND.test(o.t) && (o.tab == null || p.tab == null ? here(d, o) : o.tab === p.tab) && p.x + p.w / 2 > o.x && p.x + p.w / 2 < o.x + o.w && p.y + p.h / 2 > o.y && p.y + p.h / 2 < o.y + o.h);
  // Draws one corner; its word or sign goes where the corner is widest.
  function corn(c, T_, q, X, Y, O_, o, f) {
    const k = T_.corner || 'hug', O = { ...O_, R: O_.R + 4, in: clamp((O_.R - 130) * .3, -9, 3) };      // further out round a small one, or nothing is left of it
    cornerBtn(c, k, T_.finish, q, X, Y, O, { ...o, s: 20 });
    const at_ = k === 'same' ? [X + (q % 2 ? -23 : 23), Y + (q > 1 ? -23 : 23)] : corner(k, q, X, Y, O).at;
    f.style.left = (at_[0] + (q % 2 ? -2 : 2)).toFixed(1) + 'px'; f.style.top = at_[1].toFixed(1) + 'px';
  }
  const canvas = (cv, w, h, PAD_ = PAD) => {
    const dpr = Math.min(3, window.devicePixelRatio || 1), c = cv.getContext('2d');
    if (cv.width !== Math.round((w + PAD_ * 2) * dpr) || cv.height !== Math.round((h + PAD_ * 2) * dpr)) { cv.width = Math.round((w + PAD_ * 2) * dpr); cv.height = Math.round((h + PAD_ * 2) * dpr); cv.style.width = w + PAD_ * 2 + 'px'; cv.style.height = h + PAD_ * 2 + 'px'; }
    if ((cv.out || PAD) !== PAD_) { cv.out = PAD_; cv.style.left = cv.style.top = -PAD_ + 'px'; }
    c.setTransform(dpr, 0, 0, dpr, PAD_ * dpr, PAD_ * dpr);
    c.clearRect(-PAD_, -PAD_, w + PAD_ * 2, h + PAD_ * 2);
    return c;
  };
  // The handle's own two corners.
  function inkOwn(el, d, o) {
    const W_ = el.offsetWidth, H_ = el.offsetHeight, O = circle(o, W_, H_);
    if (W_) dressed(lookOf(d, o), '', T_ => el.querySelectorAll('.gc').forEach(g => {
      const q = +g.dataset.q, w = W_ / 2, c = canvas($('canvas', g), w, H_ / 2), on_ = g.dataset.gc === 'snap' && window.PadHandle.snap();
      corn(c, T_, q, q ? w : 0, 0, { ...O, x: q ? 0 : w }, { on: on_ ? 1 : 0 }, $('.f', g));
      g.classList.toggle('dk', !!on_ && /^(full|flat)$/.test(T_.finish));
    }));
  }
  // The handle's outer ring: the theme's own ring, as on the orbit page. Its light runs to the finger, goes round with it and fades.
  const still = matchMedia('(prefers-reduced-motion:reduce)');
  function band(el, d, o) {
    const cv = $('.ro', el), w = el.offsetWidth, h = el.offsetHeight, s = el.ro = el.ro || { a: -.85, h: 0 }, q = Object.values(at).find(q => q.el === el && q.hear && q.k === 'o');
    if (!cv || !w || !h) return;
    const go = still.matches ? 1 : .26, da = q ? Math.atan2(Math.sin(q.at - s.a), Math.cos(q.at - s.a)) : 0, dh = (q ? 1 : 0) - s.h;
    s.a += da * (still.matches ? 1 : .5); s.h += dh * go;
    const c = canvas(cv, w, h), R = (Math.min(w, h) - 8) * .5;
    dressed(lookOf(d, o), '', T_ => ring(c, T_.ring, w / 2, h / 2, R - 1, R * .84, s.a, .35 + .65 * s.h));
    cancelAnimationFrame(s.f);
    if (q || Math.abs(dh) > .01) s.f = requestAnimationFrame(() => { if (el.isConnected) band(el, d, o); });
  }
  function ink(el) {
    const cv = $('canvas', el), d = cur(), o = d && d.parts[+el.dataset.i];
    if (!cv || !o) return;
    if (o.t === 'giz' && !PP.turns(o)) { inkOwn(el, d, o); band(el, d, o); return; }
    const p = eff(o), w = el.offsetWidth, h = el.offsetHeight, hot = el.classList.contains('dn') ? 1 : 0;
    if (!w || !h) return;
    // A thick slider and a letter that is pulled reach out of their box.
    const m_ = PP.made(p), c = canvas(cv, w, h, PAD + (o.ax != null ? Math.ceil(Math.min(w, h) * .2) : m_.tk > 1 ? Math.ceil((m_.tk - 1) * 17) : 0)), l = lookOf(d, o), mini = el.tagName === 'SPAN', z = el.geo;
    if (p.t === 'touch') { dressed(l, '', () => pad(c, p.look && p.look.style || 'corners', 3, 3, w - 6, h - 6, hot)); return; }      // clear: its corners say where it is
    if (p.code) { if (taught(p)) dressed(l, 'finish', T_ => { btn(c, T_.shape, T_.finish, 3, 3, w - 6, h - 6, { hot, on: p.alt ? .5 : 0 }); el.classList.toggle('dk', T_.finish === 'full' || T_.finish === 'flat' && !!hot); }); return; }
    // A key shines in the pad's color and wears its own on its sign; everything else wears its own.
    const st = stateOf(d), key = PP.KEY.test(p.t), tint = o.look && COLORS[o.look.color] ? colorOf(d, o) : null, body = key ? colorOf(d, { t: p.t }) : colorOf(d, o), corner_ = z && z.corner, sub = p.t === 'mod' ? subOf(d, p) : '', was = small;
    const time = p.t === 'half' && timeOf(d, p), its = brushed() && (p.t === 'brushes' || p.brush === 'key' && window.PadBrushes.wears(on.id)), name = its ? '' : named_(d, p, o), slim = tight(d);
    const now = { ...p, v: p.t === 'word' || p.t === 'ribbon' || p.t === 'pile' ? o.v || 0 : o.v == null ? knows(d, p) : o.v, a: o.a == null ? -.85 : o.a, m: o.m, off: o.off, pick: o.pick, dx: el.u, dy: el.v, nest: z && z.nest, full: z && z.full, short: z && z.short, held: hot, rx: o.rx, ry: o.ry, ax: o.ax, am: o.am };
    if (m_.kind === 'xyz') Object.assign(now, lettersOf(d, o));
    if (p.t === 'ribbon') { now.list = blends(p).map(i => i.l); now.unset = o.v == null; }
    small = 'archivo';
    dressed(l, STYLE[p.t], T_ => PP.part(c, {
      C: body, own: tint, shape: p.t === 'shift' && !(o.look && o.look.shape) ? 'pill' : slim && h > w * 1.2 && !PP.OWN_SHAPES[T_.shape] ? 'squircle' : T_.shape, fin: T_.finish, style: l.style, name, short: slim ? B.BRIEF[name] : undefined, ic: its ? '' : signOf(d, p, o), hot,
      on: p.alt ? .5 : o.on || p.mode && (st.mode || its && 'q') === p.mode || p.opens && st.busy === p.opens || p.role > 0 && st.busy || p.does === 'snap' && window.PadHandle && window.PadHandle.snap() ? .8 : p.lit ? .55 : 0,
      sub: IC[sub] ? '' : sub, subic: IC[sub] ? sub : '', both: sub && heldOf().length > 1, many: p.more && p.t !== 'tips' && !p.abs || p.hold && p.hold.length, say: hot && el.say || time && clock(time[0]) || '', labels: !mini, dim: p.needs && !able(p),
      corner: corner_ && { ...corner_, X: corner_.X - z.at[0], Y: corner_.Y - z.at[1], O: corner_.k ? corner_.O : { ...corner_.O, x: corner_.O.x - z.at[0], y: corner_.O.y - z.at[1] } }
    }, now, 0, 0, w, h));
    if (!mini) el.named = !!name;
    if (its) window.PadBrushes.ink(c, o, w, h, body, st.mode, hot);
    small = was;
    if (now.tips) el.tips = now.tips;
  }
  // Everything that turns with the one view, at most once a picture; the rest of the pad is left as it is.
  let spinning = 0;
  const spin = () => { spinning = spinning || requestAnimationFrame(() => { spinning = 0; const d = cur(); if (d) root.querySelectorAll('#pad .p.ball, #pad .p.giz').forEach(el => { const o = d.parts[+el.dataset.i]; if (o && PP.turns(o)) ink(el); }); }); };
  // A number near the middle of a ring stands in its very middle, whatever the shape of the screen.
  function seat(e) {
    const d = cur(), n = d && d.parts[+e.dataset.i], p = n && S.mode === 'use' && counts(d, n), o = p && p.t === 'dial' && root.querySelector(`#pad .p[data-i="${d.parts.indexOf(p)}"]`);
    if (!o) return;
    const c = circle(p, o.offsetWidth, o.offsetHeight), x = o.offsetLeft + c.x - e.offsetLeft - e.offsetWidth / 2, y = o.offsetTop + c.y - e.offsetTop - e.offsetHeight / 2;
    if (Math.hypot(x, y) < c.R * .4) e.style.transform = `translate(${x}px,${y}px)`;
  }
  // Ready pads that nobody changed are laid out by nest(); so is one whose keys were changed and whose places were never written down. In every other pad each part stands where its own place says.
  const sizes = {}, untouched = new WeakMap();
  function loose(d) {
    if (d.set || d.controller) return true;
    if (!d.id) return false;
    if (!untouched.has(d)) { const k = book(d) || (isPlain(d) ? 'touchpad' : ''); untouched.set(d, !!B.MADE[k] && (B.MADE[k].split(' ').includes(B.print(d)) || B.unlaid(d, k))); }
    return !untouched.get(d);
  }
  // As it is before he changes anything: every place written down, for the size he uses it in.
  const settled = d => { if (loose(d) || d.controller) return copy(d); const t = d.tabs ? 1 : 0, w = innerWidth < innerHeight ? innerWidth - 24 : 387; return { ...PP.bake(copy(d), { tall: sizes['tall' + t] || [w, t ? 590 : 625], wide: sizes['wide' + t] || [w, 186] }, o => ({ ...o, look: { ...o.look, style: lookOf(d, o).style, corner: cornerOf(d, o) } })), set: 1 }; };
  // Where every part has its place now: what has one middle stands inside one another (PadParts.nest).
  function settleParts() {
    const b = $('#pad'), d = cur();
    if (!b || !d || !b.clientWidth) return;
    const els = [...b.querySelectorAll(':scope > .p')], q = spread(d), L = els.map(el => { const o = d.parts[+el.dataset.i]; return { o: { ...o, look: { ...o.look, style: lookOf(d, o).style, corner: cornerOf(d, o) } }, q: q(o), el }; });
    if (S.mode === 'use' && innerWidth < innerHeight) sizes[(S.lay ? 'wide' : 'tall') + (d.tabs ? 1 : 0)] = [b.clientWidth, b.clientHeight];
    const wide = broad(d);
    if (!wide) L.forEach(l => { l.q = { ...l.q, fit: l.o.fit }; }); else L.forEach(l => { l.q = { ...l.q, fit: l.o.fitw }; });
    (loose(d) ? PP.stand : PP.nest)(L, 0, 0, b.clientWidth, b.clientHeight).forEach((z, i) => {
      const el = els[i], hit = $(':scope > .hit', el);   // its own; the handle has some too
      el.geo = z; el.classList.toggle('crn', !!z.corner);
      const rnd = !!hit && (PP.HOL.test(z.o.t) || z.on || z.sm || z.nest && PP.isRound(z.o) || PP.turns(z.o) || !!z.corner);
      el.classList.toggle('rnd', rnd);
      ['left', 'top', 'width', 'height'].forEach((k, j) => { el.style[k] = z.at[j].toFixed(1) + 'px'; });
      if (z.o.t === 'ring') { const w = z.at[2] - 4, h = z.at[3] - 24, lb = $('.lb', el); if (lb) Object.assign(lb.style, h > w ? { bottom: 'auto', top: (2 + (h + w) / 2 + 2).toFixed(1) + 'px' } : { bottom: '', top: '' }); }
      if (z.corner && hit) hit.innerHTML = `<polygon points="${PP.edgeOf(z).map(p => p.map(v => v.toFixed(1)).join()).join(' ')}"/>`;
      else if (rnd) { const w = z.at[2], h = z.at[3] - (PP.turns(z.o) && !z.nest ? 20 : 0), R = Math.min(w, h) / 2, g = PP.bandOf(z) || [R / 2, R, 0, 6.2832], at_ = a => `${(w / 2 + Math.cos(a) * g[0]).toFixed(1)} ${(h / 2 + Math.sin(a) * g[0]).toFixed(1)}`, m = (g[2] + g[3]) / 2; hit.innerHTML = `<path d="M${at_(g[2])}A${g[0].toFixed(1)} ${g[0].toFixed(1)} 0 0 1 ${at_(m)}A${g[0].toFixed(1)} ${g[0].toFixed(1)} 0 0 1 ${at_(g[3] - .001)}" stroke-width="${g[1].toFixed(1)}"/>`; }
    });
  }
  const inkAll = () => { settleParts(); root.querySelectorAll('.p').forEach(ink); root.querySelectorAll('#pad .p.num').forEach(seat); };

  // ---------- parts
  const WAYS = { btn: [['s', '']], bar: [['up', 'Sliding up'], ['down', 'Sliding down']], hbar: [['up', 'Sliding right'], ['down', 'Sliding left']], dial: [['up', 'Turning right'], ['down', 'Turning left']], stick: [['up', 'Up'], ['down', 'Down'], ['left', 'Left'], ['right', 'Right'], ['s', 'Tap does']], ball: [], shift: [], ring: [], giz: [], txt: [], num: [], touch: [], mb: [],
    loop: [['up', 'Turning right'], ['down', 'Turning left']], half: [['up', 'Sliding up'], ['down', 'Sliding down']], vol: [['up', 'Louder'], ['down', 'Quieter'], ['s', 'Tapping the speaker']], word: [['up', 'Sliding right'], ['down', 'Sliding left']], scr: [['up', 'Sliding right'], ['down', 'Sliding left'], ['s', 'Tap does']], mod: [['s', 'Holds']], ribbon: [], tips: [], brushes: [['s', 'Tapping a brush']], cross: [['up', 'Up'], ['down', 'Down'], ['left', 'Left'], ['right', 'Right']],
    pile: [['up', 'The layer above'], ['down', 'The layer below'], ['right', 'Up, with Ctrl held'], ['left', 'Down, with Ctrl held']] };
  // The 3D handle is offered only where a program has a plug. Its keys ask once for each computer, like a pad's.
  // One he taught comes before the one that came with Portal. While the editor is open it lies with the pad, so Undo takes it back too.
  let mine = {};
  try { mine = JSON.parse(localStorage.getItem('portalTaught')) || {}; } catch (e) { /* none taught yet */ }
  const plugOf = d => { if (!window.PadPlugs) return null; if (d.plug) return d.plug; const all = { ...window.PadPlugs.PLUGS, ...mine }; return all[d.programs.map(B.program).find(p => all[p])]; };
  const ANY = () => ({ ...window.PadPlugs.told(window.PadPlugs.blank('')), move: 'xyz', scale: 'xyz', turn: 'xyzv' }), anyOf = g => !!g && ['move', 'scale', 'turn'].some(k => Object.values(g[k]).some(e => e.start.length));
  // What he calls the three directions, and what the arrows follow, for each program. In the editor the program's own names stand, for
  // there he says which of its keys is which.
  let ways = {};
  try { ways = JSON.parse(localStorage.getItem('portalAxes')) || {}; } catch (e) { /* as each program has it */ }
  const lookGiz = (d, p) => ({ fin: lookOf(d, p).style, edge: LV.edge, glow: LV.glow, fat: p.bare && tight(d) });
  const wayOf = g => { const w = S.mode === 'edit' ? {} : ways[g.program] || {}; return { called: w.called || window.PadPlugs.own(g), view: w.view === 'world' && g.line && g.orbit || w.view === 'own' && g.own ? w.view : 'fixed' }; };
  const setWay = (g, k, v) => { (ways[g.program] = ways[g.program] || {})[k] = v; try { localStorage.setItem('portalAxes', JSON.stringify(ways)); } catch (e) { /* for this run */ } };
  // Where the far view stands, as far as it was turned from here.
  const eyes = {}, eyeAt = g => eyes[`${on.id} ${g.program}`] = eyes[`${on.id} ${g.program}`] || { ...window.PadHandle.HOME }, eyeOf = g => wayOf(g).view === 'world' ? eyeAt(g) : window.PadHandle.HOME;
  const VIEWS = { fixed: ['Fixed', 'The handle keeps still, however the view turns.'], world: ['World', 'It turns along when you turn the view with the ball here. After turning it with the mouse, line up again.'], own: ['Its own', 'Moves along the object\u2019s own directions. How the object is turned cannot be shown here.'] };
  const CALLED = { z: 'Z up', near: 'Y up, Z to you', far: 'Y up, Z away' };
  // The programs that bring a pad up: what is open there now, and what is already on its list.
  const bringers = d => {
    const has = a => a.site ? d.sites.includes(a.site) : d.programs.some(p => B.program(p) === B.program(a.id)), seen = new Set(), out = [];
    for (const a of apps.concat(d.programs.map(p => ({ id: B.program(p), name: B.NAMES[B.program(p)] || p, icon: facesOf(on.id)[B.program(p)] })), d.sites.map(s => ({ id: s, site: s, name: s })))) { const k = a.site || B.program(a.id); if (!seen.has(k)) { seen.add(k); out.push({ ...a, on: has(a) }); } }
    return out;
  };
  const fromHtml = d => { const l = bringers(d).filter(a => a.on), n = l.slice(0, 4); return `<button type="button" class="from" data-act="from"><span>Opens by itself with</span>${n.map(a => sign(a, a.site || a.name)).join('')}${l.length > 4 ? `<b>+${l.length - 4}</b>` : l.length ? '' : '<b>nothing yet</b>'}<i>${ic('plus', 15)}</i></button>`; };
  const fromSheet = d => `<button type="button" class="veil" data-act="from" aria-label="Close"></button><div class="sheet high"><b class="big">${X(d.name)} opens by itself with</b><div class="grid froms">${bringers(d).map((a, i) => `<button type="button" data-act="bring:${i}" aria-pressed="${a.on}">${sign(a, a.site || a.name)}${X(a.site || a.name || a.id)}</button>`).join('')}</div>${apps.length ? '' : `<p class="way">Open a program on ${X(on.name)} to add it.</p>`}</div>`;
  function axesHtml(d) {
    const g = plugOf(d);
    if (!anyOf(g)) return '';
    const w = wayOf(g), its = window.PadPlugs.own(g), V = Object.keys(VIEWS).filter(k => k === 'fixed' || (k === 'world' ? g.line && g.orbit : g.own)), pick = (k, v) => `data-act="way:${k}:${v}" aria-pressed="${w[k] === v}"`;
    return `<button type="button" class="veil" data-act="sheet" aria-label="Close"></button><div class="sheet low">${V.length > 1 ? `<b class="big">The arrows follow</b><div class="sets">${V.map(v => `<button type="button" ${pick('view', v)}>${v === 'fixed' ? 'Nothing' : v === 'world' ? 'The view' : 'The object'}</button>`).join('')}</div><p class="way">${VIEWS[w.view][1]}</p>${w.view === 'world' ? '<button type="button" class="press main" data-act="line">Line up, from the front</button>' : ''}` : ''}<b class="big">Names</b><div class="axs">${Object.keys(CALLED).map(k => `<button type="button" ${pick('called', k)}>${window.PadHandle.tiny(window.PadPlugs.axes(g, k))}<span>${CALLED[k]}</span>${k === its ? `<small>As in ${X(d.name)}</small>` : ''}</button>`).join('')}</div></div>`;
  }
  const ownCorners = g => `<span class="gc" data-gc="snap" data-q="0"><canvas></canvas><span class="f" title="Snap">${ic('magnet', 23)}</span></span><span class="gc" data-gc="axes" data-q="1"><canvas></canvas><span class="f" title="Axes">${ic({ fixed: 'axes', world: 'eye', own: 'cube' }[wayOf(g).view], 23)}</span></span>`;
  // The view was turned: the handles turn with it, at most once a picture, and never one that is held.
  let turning = 0;
  const turnHandles = () => { turning = turning || requestAnimationFrame(() => { turning = 0; const d = cur(), g = d && plugOf(d); if (g) root.querySelectorAll('#pad .p.giz:not(.hold)').forEach(el => { if (!$('.gz', el)) return; const t = document.createElement('div'); t.innerHTML = window.PadHandle.draw(canOf(g, d.parts[+el.dataset.i]), eyeOf(g), lookGiz(d, d.parts[+el.dataset.i])); $('.gz', el).replaceWith($('.gz', t)); }); }); };
  // What the handle can do there. Its outer ring is a part of its own now, unless the pad is still an old one.
  const canOf = (g, p) => { const can = window.PadPlugs.told(g, wayOf(g).called); return p.bare ? { ...can, turn: String(can.turn || '').replace('v', '') } : can; };
  // The letters of an xyz ball: how they lie, as that program names its directions, and which have a job. A job is his own keys, for pulling out
  // and for pushing in (`more`, two for each letter), or the program's own way to move along that direction (the plug).
  const lettersOf = (d, p) => {
    const g = plugOf(d), A = Object.entries(window.PadPlugs.axes(g || { up: 'y' }, g && wayOf(g).called)), V = { right: [1, 0, 0], up: [0, -1, 0], left: [0, 0, 1] };
    const L = ['x', 'y', 'z'].map((n, i) => { const [k, a] = A.find(e => e[1].name === n), keys = [0, 1].some(j => p.more && p.more[2 * i + j] && p.more[2 * i + j].s.length); return { v: V[k].map(q => q * a.turn), ...a, keys, plug: !keys && !!(g && g.move && g.move[a.send] && g.move[a.send].start.length) }; });
    return { dirs: L.map(l => l.v), has: L.map(l => l.keys || l.plug), letters: L };
  };
  const DEEDS = { move: ['Move', 'move along'], scale: ['Scale', 'scale along'], turn: ['Rotate', 'rotate around'] };
  let plugs = {};
  try { plugs = JSON.parse(localStorage.getItem('portalPlugs')) || {}; } catch (e) { /* none allowed yet */ }
  const plugKey = plug => `${on.id} ${plug.program} ${JSON.stringify([plug.move, plug.scale, plug.turn, plug.keep, plug.undo, plug.way].concat(plug.line ? [plug.line, plug.own] : []), (k, v) => k === 'tried' || k === 'guess' ? undefined : v)}`;
  const plugSay = g => g.say || Object.keys(DEEDS).filter(k => Object.values(g[k]).some(e => e.start.length)).map(k => `${DEEDS[k][0]}: ${Object.values(g[k]).filter(e => e.start.length).map(e => e.start.map(B.keysOf).join(' then ')).join(', ')}`).concat(`${g.way === 'pointer' ? 'Move the mouse' : 'Type the amount'}, then ${g.keep[0] === 'click' ? 'click' : 'Enter'} to keep it or Esc to give it up`);
  const KIND = { btn: 'Button', bar: 'Slider', dial: 'Dial', stick: 'Stick', ring: 'Ring', ball: 'Ball', shift: 'Switch', touch: 'Touchpad', mb: 'Mouse button', num: 'Number' };
  const itemsOf = p => p.items || [];
  const eff = p => !S.layer || p.t !== 'btn' ? p : p.s2 && p.s2.length || S.mode === 'edit' ? { ...p, s: p.s2 || [], l: p.l2, hold: 0, dbl: 0, rep: 0, latch: 0, times: 0, turns: 0, when: 0, alt: p.s2 && p.s2.length } : p;
  const taught = p => p.code || /^(ball|giz|shift|txt|num|touch|mb)$/.test(p.t) || p.mouse || p.keys || p.button || p.plug || p.does || p.needs || p.more && p.more.some(i => i.s.length) || itemsOf(p).some(q => q && q.length) || (WAYS[p.t] || []).some(([k]) => p[k] && p[k].length);
  // Whether anything at all would happen. A part whose program has no key for it says so instead.
  const able = p => taught({ ...p, needs: 0 }), blends = p => (p.more || []).filter(i => i.s.length);
  // What this phone last did there: the tool he took, and whether something is open that waits for Done or Cancel.
  const states = {}, stateOf = d => states[keyOf(d)] = states[keyOf(d)] || {};
  // The keys held by fingers, each as often as fingers hold it. All of them go up when the last one does, and with letgo().
  const downs = new Map();
  const keyDown = k => { const n = downs.get(k) || 0; downs.set(k, n + 1); if (!n) out.key(k, true); }, keyUp = k => { const n = downs.get(k) || 0; if (n > 1) downs.set(k, n - 1); else if (n) { downs.delete(k); out.key(k, false); } };
  const MODKEY = { shift: 'Shift', ctrl: 'Ctrl', alt: 'Alt', space: 'Space' }, heldOf = () => { const d = cur(), l = new Set(); for (const k in at) for (const m of at[k].mods || []) if (d && m.p.keys) l.add(MODKEY[m.p.keys] || m.p.keys); return [...l].sort(); };
  // What a held key means just now: by the page, and by what is under way.
  const subOf = (d, p) => { const own_ = d.own || {}, st = stateOf(d), at_ = own_[`${st.busy}.Shift`] ? st.busy : own_[`${tabNow(d)}.Shift`] ? tabNow(d) : 'both', h = heldOf(), me = MODKEY[p.keys]; return h.length > 1 && h.includes(me) && own_[`${at_}.${h.join('')}`] || own_[`${at_}.${me}`] || p.sub || ''; };
  const named_ = (d, p, o) => { const h = heldOf(); return o.pick != null && p.mode && p.more[o.pick] ? p.more[o.pick].l : p.sub && p.abs && h.includes('Shift') || p.sub && p.t === 'pile' && h.includes('Ctrl') ? p.sub : label(book(d), p) || (S.mode === 'edit' && !able(p) ? 'Tap' : ''); };
  const signOf = (d, p, o) => o.pick != null && p.mode && p.more[o.pick] ? p.more[o.pick].ic : p.ic || (p.t === 'shift' ? 'shift' : p.t === 'mb' ? p.button === 'middle' ? 'mouse' : '' : p.t === 'btn' && p.s.length === 1 ? iconOf(book(d), p.s[0]) : '');
  const SPAN = { Bigger: 'Size', Smaller: 'Size', Louder: 'Volume', Quieter: 'Volume', Stronger: 'Strength', Fainter: 'Strength' };
  const hard = (d, p) => B.hardName(d.controller && d.controller.kind, p.code);
  const label = (b, p) => p.l || (p.t === 'shift' ? 'Shift' : p.t === 'ring' ? 'Ring' : p.t === 'mb' ? { left: 'Left', right: 'Right' }[p.button || 'left'] || '' : p.t === 'mod' && p.keys ? MODKEY[p.keys] || '' : p.t === 'btn' ? p.s.length ? B.nameOf(b, p.s[0]) : '' : p.t === 'ball' ? '' : SPAN[(B.known(b, (p.up || p.down || [''])[0] || '') || [])[0]] || '');
  // What the computer says itself: how loud it is, and where in it the player is that this pad belongs to. Nothing else is known here:
  // null, and the slider claims nothing until a finger moves it.
  const SOUNDS = p => /^(vol|bar|hbar)$/.test(p.t) && (p.up || [])[0] === 'media louder', timeOf = (d, p) => p.job === 'Time' && p.t !== 'loop' ? api.time(d) : null, clock = ms => { const s = Math.max(0, Math.floor(ms / 1000)), t = n => String(n).padStart(2, '0'); return s >= 3600 ? `${Math.floor(s / 3600)}:${t(Math.floor(s / 60) % 60)}:${t(s % 60)}` : `${Math.floor(s / 60)}:${t(s % 60)}`; };
  const knows = (d, p) => { if (SOUNDS(p)) return api.volume(); const t = timeOf(d, p); return t ? clamp(t[0] / t[1], 0, 1) : null; };
  // A slider that knows its value starts from it. A time goes on by what each step is, not by how far the finger went.
  const starts = q => { const v = q.o.v == null ? knows(q.d, q.p) : null; if (v == null) return; q.o.v = v; q.known = 1; q.time = timeOf(q.d, q.p); q.sum = 0; };
  const timed = q => { if (!q.time || !q.p.sec) return; const ms = clamp(q.time[0] + Math.trunc(q.sum) * q.p.sec * 1000, 0, q.time[1]); q.o.v = ms / q.time[1]; if (q.p.t === 'half') q.el.say = clock(ms); };
  // Let go, it keeps what he set until the computer has said the new one.
  const rests = q => { const { o, el } = q; if (!q.known) { delete o.v; return; } setTimeout(() => { if (Object.values(at).some(k => k.o === o)) return; delete o.v; if (el.isConnected) ink(el); }, 900); };
  const vOf = p => p.v == null ? .5 : p.v, rate = p => p.rep > 1 ? p.rep : 8;
  const tabNow = d => d.tabs ? Math.min(S.tab[keyOf(d)] || 0, d.tabs.length - 1) : 0, here = (d, p) => (!d.tabs || p.tab == null || p.tab === tabNow(d)) && (p.during == null || (p.during === 'busy') === (S.mode === 'use' && !!stateOf(d).busy)) && p.only !== (broad(d) ? 'tall' : 'wide') && (!p.brush || p.brush === 'key' || broad(d) || (p.brush === 'new') === brushed());
  // ---------- searching YouTube. He types on the phone; only the finished words go over, so it does not matter what is in front there.
  // The computer answers by an event, a few seconds later; one that is too old says so itself.
  const drafts = {}, tubes = d => !!d && ((d.sites || []).includes('YouTube') || book(d) === 'youtube');
  let seek = null;
  // A pad of his own is never changed for him. He is told once, and the key is put there by his own tap, to be placed where he wants it.
  function offer(d) {
    if (!d || !d.id || d.stale || S.mode !== 'use' || api.hub || !tubes(d) || d.parts.some(p => p.does === 'search') || S.toast || S.ask) return;
    try { if (localStorage.getItem('portalSearchTold')) return; localStorage.setItem('portalSearchTold', '1'); } catch (e) { return; }
    toast('YouTube can be searched from this pad now.', 'Add the key', () => { build(d, S.lay); act.new('btn'); S.rec = null; const o = S.pad.parts[S.sel]; if (o.wide) o.wide = PP.room(S.pad, o, .16); setJob('search'); bd.note('Put it where you like it, then tap the check'); });
  }
  portal.on('web_search', r => { if (seek && r && r.to === seek.to) seek.said(r.error || ''); });
  function unseek() { if (!seek) return false; const e = seek; seek = null; clearTimeout(e.late); e.querySelector('input').blur(); e.remove(); return true; }
  function search(d) {
    const to = { id: on.id, name: on.name }; unseek();
    const e = seek = document.createElement('div'), C = colorOf(d, { t: 'btn' }); e.className = 'seek'; e.style.cssText = `--c1:${C[0]};--c2:${C[C.length - 1]}`;
    e.innerHTML = `<button type="button" class="veil bare" aria-label="Close"></button><form action="#"><p role="alert" hidden></p><label>${ic('find', 22)}<input type="search" enterkeyhint="search" maxlength="200" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="Search YouTube" aria-label="Search YouTube on ${X(to.name)}"></label><button class="go" aria-label="Search"><svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="2.300" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 12h14M13 6l6 6-6 6"/></svg></button></form>`;
    const box = e.querySelector('input'), p = e.querySelector('p'), form = e.querySelector('form'); box.value = drafts[to.id] || '';
    box.oninput = () => { drafts[to.id] = box.value; p.hidden = true; }; e.querySelector('.veil').onclick = unseek;
    form.onsubmit = async q => {
      q.preventDefault(); const words = B.short(box.value); if (!words || e.classList.contains('busy')) return;
      e.classList.add('busy'); p.hidden = true; clearTimeout(e.late);
      e.late = setTimeout(() => e.said(`${to.name} did not answer.`), 12000);
      try { await portal.cmd('web_search', { to: to.id, site: 'youtube', words }); } catch (x) { e.said(x.message); }
    };
    // How it went: '' when it is there. What he wrote stays until then.
    e.said = error => {
      clearTimeout(e.late); if (!e.classList.contains('busy')) return; e.classList.remove('busy');
      if (!error) { delete drafts[to.id]; if (seek === e) unseek(); } else if (seek === e) { p.textContent = error; p.hidden = false; box.focus(); }
    };
    // In the tap itself, or the phone's keyboard stays down.
    e.to = to.id; root.append(e); box.focus(); box.select();
  }
  // Whether that computer can say which brushes its ZBrush has (padbrush.js). Until it does, the keys for it stand there.
  const brushed = () => !!window.PadBrushes && window.PadBrushes.knows(on.id);
  // A page lies wide in a layout of its own when each of its parts has a place there; else it is opened like a book (sideways).
  // The small layout in the drawer, on a phone held upright.
  const tight = d => (S.mode === 'use' || building()) && innerWidth < innerHeight && broad(d);
  const broad = d => lies(d) && d.parts.every(p => d.tabs && p.tab != null && p.tab !== tabNow(d) || p.only === 'tall' || p.wide) && d.parts.some(p => p.wide);
  const iconOf = (b, k) => (B.known(b, k) || [])[1] || '';
  // A place on a ring: the tool's picture, else its name, else a small dot where nothing lies yet.
  const ringSign = (b, L, x, y) => { const n = L.length ? iconOf(b, L[0]) : ''; return n ? ic(n).replace('<svg', `<svg x="${x - 10}" y="${y - 10}" width="20" height="20"`).replace(/ style="[^"]*"/, '') : L.length ? `<text class="rn" x="${x}" y="${y + 3}">${X(B.nameOf(b, L[0]))}</text>` : `<circle cx="${x}" cy="${y}" r="2.500" fill="#ffffff59"/>`; };
  const inRing = (b, k) => { const n = iconOf(b, k); return `<span>${n ? ic(n, 24) : ''}${X(B.nameOf(b, k))}</span>`; };
  const spots = r => [0, 1, 2, 3, 4, 5].map(i => [Math.sin(i * Math.PI / 3) * r, -Math.cos(i * Math.PI / 3) * r]);
  // The families' colors, for their signs.
  const KINS = () => `<svg width="0" height="0" style="position:absolute" aria-hidden="true"><defs>${Object.keys(CAT.color.o).map(k => { const was = PAL; setPal(k, LV.vivid); const c = PAL; PAL = was; return `<linearGradient id="kin-${k}" gradientUnits="userSpaceOnUse" x1="3" y1="2" x2="21" y2="22"><stop stop-color="${c[0]}"/><stop offset="1" stop-color="${c[2]}"/></linearGradient>`; }).join('')}</defs></svg>`;
  // A number tells of the ring or slider it lies on, or of the nearest. How far that one stands, from 0 to 100, as it is drawn.
  const counts = (d, n) => { const x = n.x + n.w / 2, y = n.y + n.h / 2, far = p => Math.hypot(Math.max(p.x - x, 0, x - p.x - p.w), Math.max(p.y - y, 0, y - p.y - p.h)); return d.parts.filter(p => /^(dial|bar|hbar)$/.test(p.t) && (p.tab == null || n.tab == null || p.tab === n.tab)).sort((a, b) => far(a) - far(b))[0]; };
  const numOf = (d, n) => { const p = counts(d, n); const v = p && (p.v == null ? knows(d, p) : p.v); return v == null ? '\u2013' : Math.round(v * 100); };
  const tell = d => root.querySelectorAll('#pad .p.num').forEach(e => { const n = d.parts[+e.dataset.i], f_ = $('.f', e); if (n && f_) f_.textContent = numOf(d, n); });
  function face(d, p, o = p) {
    const b = book(d), l = X(label(b, p)), cv = STYLE[p.t] || drawn(p) ? '<canvas></canvas>' : '';
    if (drawn(p)) return `${cv}${PP.isRound(o) || PP.isC(o) ? '<svg class="hit"></svg>' : ''}${p.t === 'btn' && p.turns && p.turns.length ? `<span class="tn">${[0].concat(p.turns).map((c, i) => `<i class="${i === (p.at || 0) ? 'on' : ''}"></i>`).join('')}</span>` : ''}`;
    // A part of a real controller says what is printed on it, and under that what it does.
    if (p.code) { const n = X(hard(d, p)); return `${cv}<span class="f">${l ? `<span>${l}</span><small>${n}</small>` : `<span>${n}</span>`}</span>`; }
    if (p.t === 'touch') return cv;
    if (p.t === 'num') return `<span class="f">${numOf(d, p)}</span>`;
    if (p.t === 'txt') return `<span class="f"><span>${l}</span></span>`;
    if (p.t === 'ring') return `<svg class="rd" viewBox="0 0 100 100"><circle class="bd" cx="50" cy="50" r="47" stroke="#ffffff66"/>${spots(30).map(([x, y], i) => ringSign(b, itemsOf(p)[i] || [], 50 + x, 50 + y)).join('')}</svg><span class="lb">${l}</span>`;
    if (p.t === 'giz') { const g = plugOf(d), ok = anyOf(g), s = ok ? window.PadHandle.draw(canOf(g, p), eyeOf(g), lookGiz(d, o)) : S.mode === 'edit' ? window.PadHandle.draw(ANY(), undefined, lookGiz(d, o)) : ''; return (ok && !p.bare ? ownCorners(g) : '') + (s.includes('data-g="o"') ? '<canvas class="ro"></canvas>' : '') + s; }
    return `${cv}<span class="lb">${l}</span>`;
  }
  const colorOf = (d, p) => { const l = lookOf(d, p), was = PAL; setPal(l.color, LV.vivid); const c = PAL; PAL = was; return c; };
  const place = p => `left:${p.x * 100}%;top:${p.y * 100}%;width:${p.w * 100}%;height:${p.h * 100}%`;
  const cls = (d, o, p, i) => `p ${p.t} ${taught(p) ? '' : 'none'} ${o.on || p.t === 'shift' && S.layer ? 'dn' : ''} ${S.mode === 'edit' && S.sel === i ? 'sel' : ''} ${S.mode === 'edit' && S.top === i ? 'top' : ''} ${o.code && S.fell === o.code ? 'fall' : ''}`;
  const untried = d => d.parts.filter(p => p.guess && !p.tried);
  // In the small region and on a phone on its side a pad lies wide, and only while it is used: the editor shows it as it is kept.
  const lies = d => !!d && !api.hub && (building() ? bd.wide() : S.mode === 'use' && S.wide);
  const spread = d => broad(d) ? p => p.wide || p : lies(d) && B.sideways(d.parts.filter(o => here(d, o))) || (p => p);
  const partsHtml = (d, every, tag = 'button', fresh = untried(d), lay = tag === 'button' ? spread(d) : p => p) => d.parts.map((o, i) => {
    const e = eff(o), q = lay(o), p = q === o ? e : { ...e, ...q };
    if (!(tag === 'span' ? !o.tab : here(d, o)) || !(every || taught(o) || o.s2 && o.s2.length)) return '';
    return `<${tag}${tag === 'button' ? ' type="button"' : ''} class="${cls(d, o, p, i)}" data-i="${i}" style="${place(p)};--c1:${colorOf(d, o)[0]}${o.look && o.look.color ? `;--kin:url(#kin-${X(lookOf(d, o).color)})` : ''}" aria-label="${X(label(book(d), p) || KIND[p.t] || 'Part')}">${face(d, p, o)}${S.mode === 'edit' && !building() && tag === 'button' && fresh.length < 4 && fresh.includes(o) ? '<i class="gs"></i>' : ''}</${tag}>`;
  }).join('');

  // ---------- the page
  const sq = (a, i, t, x = '') => `<button type="button" class="sq" data-act="${a}" aria-label="${t}" title="${t}" ${x}>${i}</button>`;
  const head = (t, right, line, orb) => `<header><h1 data-act="up" class="${t.length > 11 ? 'long' : t.length > 7 ? 'mid' : ''}">${X(t)}</h1>${right}${orb ? '<button type="button" class="orb" data-act="orb" aria-label="Joybot"><img src="art/bot.png" alt=""></button>' : ''}</header>${line == null ? '' : `<p class="say" role="status">${X(line)}</p>`}`;
  const listOf = (p, k) => k.startsWith('giz-') ? gizOf(k).start : /^(turns|when)\d$/.test(k) ? p[k.slice(0, -1)][+k.slice(-1)].s : /^more\d+$/.test(k) ? p.more[+k.slice(4)].s : /^ax\d$/.test(k) ? (p.more = p.more || PULLS.map(([l]) => ({ l, s: [] })))[+k.slice(2)].s : k === 'item' ? (p.items = p.items || [])[S.wedge] = (p.items[S.wedge] || []) : p[k] = p[k] || [];
  function slot(b, k, words, L, big) {
    if (!L.length) return big ? `${words ? `<p class="way">${words}</p>` : ''}<button type="button" class="press" data-act="rec:${k}">Choose the keys</button>` : `<div class="row slim"><span class="way g">${words}</span><button type="button" class="pk" data-act="rec:${k}">Choose keys</button></div>`;
    return `<div class="row slim"><span class="way g">${words}</span>${L.length < 4 && /^(s|s2|hold|dbl|item|turns\d|when\d)$/.test(k) ? `<button type="button" class="quiet" data-act="rec:${k}">Add a step</button>` : ''}</div>${L.map((s, j) => `<div class="row st">${L.length > 1 ? `<small>${j + 1}</small>` : ''}<b class="g">${X(B.nameOf(b, s))}</b><span class="kb">${X(B.keysOf(s))}</span>${sq(`unstep:${k}:${j}`, ic('close', 17), 'Take this step away')}</div>`).join('')}`;
  }
  const switchName = d => { const p = d.parts.find(p => p.t === 'shift' && here(d, p)); return p ? label('', p) : 'Shift'; };
  const swRow = (k, words, yes) => `<button type="button" class="row slim" data-act="flag:${k}" role="switch" aria-checked="${!!yes}"><span class="g">${words}</span><span class="sw ${yes ? 'on' : ''}">${yes ? 'On' : 'Off'}</span></button>`;
  const SETS = { mouse: ['Mouse'], wasd: ['W A S D', 'w', 's', 'a', 'd'], arrows: ['Arrows', 'up', 'down', 'left', 'right'] }, DIRS = ['up', 'down', 'left', 'right'];
  const setOf = p => p.mouse ? 'mouse' : Object.keys(SETS).find(k => SETS[k][1] && DIRS.every((d, i) => (p[d] || []).join() === SETS[k][i + 1])) || '';
  // Three deeper things, each seen only once it is used: a number of times, the next tap, and a condition.
  const conditions = d => (d.tabs || []).map(n => ['tab', n, `${n} is open`]).concat([...new Set(d.programs.map(B.program).concat(apps.filter(a => !a.site).map(a => B.program(a.id))))].map(p => ['program', p, `${B.NAMES[p] || (apps.find(a => B.program(a.id) === p) || {}).name || p} is in front`]));
  function deep(d, o, b) {
    if (o.rep || o.latch) return '';
    const C = conditions(d), n = o.turns ? o.turns.length : 0, a = 1000 / (o.every || 100);
    return (o.times > 1 ? `<div class="row slim"><span class="way g">One tap does it</span><button type="button" class="quiet" data-act="deep:times">Only once</button></div><label class="row slim rate"><input type="range" id="times" min="2" max="50" value="${o.times}" aria-label="How many times"><span>${o.times} times</span></label><label class="row slim rate"><input type="range" id="every" min="1" max="20" value="${Math.round(a)}" aria-label="How fast"><span>${Math.round(a)} a second</span></label>` : '')
      + (o.turns || []).map((c, i) => slot(b, 'turns' + i, i ? 'And the next' : 'The next tap does', c.s)).join('') + (n ? swRow('back', 'Starts over in another program', o.back !== 0) : '')
      + (o.when || []).map((c, i) => `<label class="row slim if"><span class="way">If</span><select data-if="${i}" aria-label="If">${C.concat(C.some(x => x[0] === c.is && x[1] === c.value) ? [] : [[c.is, c.value, c.value]]).map(x => `<option value="${X(x[0] + ':' + x[1])}"${x[0] === c.is && x[1] === c.value ? ' selected' : ''}>${X(x[2])}</option>`).join('')}</select>${sq('unif:' + i, ic('close', 17), 'Take this away')}</label>${slot(b, 'when' + i, 'it does', c.s)}`).join('')
      + (S.extra ? `<div class="sets more3">${o.times > 1 ? '' : '<button type="button" data-act="deep:times">More times</button>'}${n < 5 ? '<button type="button" data-act="deep:turns">Next tap</button>' : ''}${C.length && (o.when || []).length < 4 ? '<button type="button" data-act="deep:when">If</button>' : ''}</div>` : '');
  }
  const gizOf = k => { const [, deed, a] = k.split('-'), g = S.pad.plug; return g[deed][a] = g[deed][a] || { start: [] }; };
  // Teaching the handle a program: his keys for each direction, one try on the computer, and what he saw there.
  function teachHtml(d) {
    const g = plugOf(d), name = frontName() && B.program(front.app) === B.program(d.programs[0] || '') ? frontName() : d.name;
    if (api.hub || g && !g.taught) return '<p class="way">Arrows move, boxes scale, rings turn. The outer ring turns it as you see it.</p>' + (api.hub ? '' : '<button type="button" class="quiet" data-act="teach">My keys are different</button>');
    const k = S.deed || 'move', E = g ? g[k] : {}, has = a => E[a] && E[a].start.length, want = [...'xyz'].find(a => !has(a)), pick = (n, at, L) => `<div class="sets">${L.map(([v, w]) => `<button type="button" data-act="plug:${n}:${v}" aria-pressed="${at === v}">${w}</button>`).join('')}</div>`;
    if (S.trial) {
      const A = S.trial.a.toUpperCase();
      return `<b class="big">${k === 'move' ? `Did it move the way the ${A} arrow points?` : k === 'scale' ? `Did it grow along ${A}?` : `Did it turn around ${A}?`}</b><button type="button" class="press main" data-act="saw:yes">Yes</button><div class="two"><button type="button" class="press" data-act="saw:flip">The other way</button><button type="button" class="press" data-act="saw:no">Nothing happened</button></div>${g.way === 'pointer' ? '<div class="two"><button type="button" class="press" data-act="saw:more">Too little</button><button type="button" class="press" data-act="saw:less">Too far</button></div>' : ''}`;
    }
    const row = a => `<div class="row st"><b class="ax" style="color:${window.PadHandle.HUE[a] || '#fff'}">${a === 'v' ? 'As seen' : a.toUpperCase()}</b><span class="g">${has(a) ? E[a].start.map(s => `<span class="kb">${X(B.keysOf(s))}</span>`).join(' ') : ''}${E[a] && E[a].tried ? ' ' + ic('tick', 15) : ''}</span>${has(a) ? (E[a].start.length < 4 ? `<button type="button" class="quiet" data-act="rec:giz-${k}-${a}">Add a key</button>` : '') + sq(`ungiz:${k}:${a}`, ic('close', 17), 'Take these keys away') : `<button type="button" class="pk" data-act="rec:giz-${k}-${a}">Choose keys</button>`}</div>`;
    return `<div class="sets">${Object.entries(DEEDS).map(([v, [w]]) => `<button type="button" data-act="deed:${v}" aria-pressed="${k === v}">${w}</button>`).join('')}</div>${want ? `<p class="way">How do you ${DEEDS[k][1]} ${want.toUpperCase()} in ${X(name)}?</p>` : ''}${[...'xyz'].concat(k === 'turn' && S.extra ? 'v' : []).map(row).join('')}`
      + ([...'xyzv'].some(has) ? `<p class="way">Then, for how far</p>${pick('way', g.way, [['value', 'Type the amount'], ['pointer', 'Move the mouse']])}${S.extra ? `<p class="way">Keep it with</p>${pick('keep', g.keep[0], [['enter', 'Enter'], ['click', 'A click']])}<p class="way">Which way is up?</p>${pick('up', g.up, [['y', 'Y'], ['z', 'Z']])}` : ''}<button type="button" class="press main" data-act="try">Try it on ${X(on.name)}</button><button type="button" class="quiet" data-act="extra">${S.extra ? 'Less' : 'More'}</button>` : '');
  }
  // A scrub key: what sliding on it does is its own, one of eight, and the last one takes any keys he likes.
  function scrubHtml(d, o, b) {
    const now = o.job || 'Any shortcut', any = now === 'Any shortcut' || !(o.button || o.plug || (o.up || []).length || (o.down || []).length), known = now !== 'Any shortcut' && PP.jobIn(b, now);
    return `<p class="way">Sliding on it does:</p><div class="sets jobs">${PP.SCRUBS.map(([k, i]) => `<button type="button" data-act="job:${k}" aria-pressed="${now === k}">${ic(i, 20)}${k}</button>`).join('')}</div>${known || now === 'Any shortcut' ? '' : `<p class="way">Portal does not know the keys for this in ${X(d.name)}. Choose them:</p>`}${any || !known ? WAYS.scr.slice(0, 2).map(([k, w]) => slot(b, k, w, o[k] || [])).join('') : ''}${slot(b, 's', 'Tap does', o.s || [])}`;
  }
  // Several keys in one part: its family, the brushes, the ways to mix.
  const manyHtml = (o, b) => `<p class="way">${o.t === 'btn' ? 'Held, it offers' : 'What it offers'}</p>${o.more.map((i, n) => i.s.length ? `<div class="row st"><b class="g">${X(i.l || B.nameOf(b, i.s[0]))}</b><span class="kb">${X(i.s.map(B.keysOf).join(', '))}</span>${sq(`unstep:more${n}:0`, ic('close', 17), 'Take these keys away')}</div>` : `<div class="row slim"><span class="way g">${X(i.l || '')}</span><button type="button" class="pk" data-act="rec:more${n}">Choose keys</button></div>`).join('')}`;
  // What the letters of an xyz ball do. Where the program moves along them by itself there is nothing to choose.
  const PULLS = 'XYZ'.split('').flatMap(l => [[l + ' +', `Pulling ${l} out`], [l + ' \u2212', `Pushing ${l} in`]]);
  const lettersHtml = (d, o, b) => PP.made(o).kind !== 'xyz' ? '' : lettersOf(d, o).letters.map((l, i) => l.plug ? '' : [0, 1].map(j => slot(b, `ax${2 * i + j}`, PULLS[2 * i + j][1], o.more && o.more[2 * i + j] ? o.more[2 * i + j].s : [])).join('')).join('') || '<p class="way">Pulling X, Y or Z moves what is selected along it.</p>';
  function sheetHtml(d, o) {
    const b = book(d), p = eff(o), L = k => o[k] || [];
    let body = '';
    if (S.side === 'looks' && !S.layer) body = looksHtml(d, o);
    else if (S.layer && o.t === 'btn') body = slot(b, 's2', `While ${X(switchName(d))} is on`, L('s2'), true);
    // One press, one thing: the keys stay down as long as the button does.
    else if (o.code) body = slot(b, 's', '', L('s'), true);
    else if (o.t === 'btn') body = slot(b, 's', 'Tap does', L('s'), true) + (L('s').length ? (o.rep || o.latch ? '' : slot(b, 'hold', 'Hold does', L('hold')))
      + (S.extra ? (o.rep || o.latch ? '' : slot(b, 'dbl', 'Double tap does', L('dbl'))) + swRow('rep', 'Repeats while I hold it', o.rep) + (o.rep ? `<label class="row slim rate"><input type="range" id="rate" min="2" max="20" value="${rate(o)}" aria-label="How often"><span>${rate(o)} a second</span></label>` : '') + swRow('latch', 'Stays down until I tap again', o.latch) : '') + deep(d, o, b) + (o.more ? manyHtml(o, b) : '') : '');
    else if (o.t === 'scr') body = scrubHtml(d, o, b);
    else if (o.t === 'mod') body = `<p class="way">While your finger is on it, it holds:</p><div class="sets">${Object.entries(MODKEY).map(([k, w]) => `<button type="button" data-act="mod:${k}" aria-pressed="${o.keys === k}">${w}</button>`).join('')}<button type="button" data-act="mod:any" aria-pressed="${!o.keys}">Any key</button></div>${o.keys ? '' : slot(b, 's', 'Holds', L('s'), true)}`;
    else if (o.does) body = `<p class="way">${o.does === 'search' ? 'A tap opens the keyboard. Enter shows the results on that computer.' : 'It belongs to the 3D handle.'}</p>`;
    else if (o.t === 'ribbon' || o.t === 'tips' || o.abs) body = manyHtml(o, b);
    else if (/^(loop|half)$/.test(o.t)) body = o.plug ? '<p class="way">It turns what is selected, as you see it.</p>' : o.button ? `<p class="way">It drags the mouse there: ${X(o.job || 'Turn view')}.</p><button type="button" class="quiet" data-act="job:Any shortcut">Use keys instead</button>` : WAYS[o.t].map(([k, w]) => slot(b, k, w, L(k))).join('');
    else if (o.t === 'ball') body = `<p class="way">Dragging it turns the model, with this mouse button held:</p><div class="sets">${['left', 'middle', 'right'].map(k => `<button type="button" data-act="mb:${k}" aria-pressed="${(o.button || 'right') === k}">${k[0].toUpperCase() + k.slice(1)}</button>`).join('')}</div>${lettersHtml(d, o, b)}`;
    else if (o.t === 'giz') body = teachHtml(d);
    else if (o.t === 'touch') body = '<p class="way">One finger moves the mouse, two scroll. A tap clicks.</p>';
    else if (o.t === 'mb') body = `<div class="sets">${['left', 'middle', 'right'].map(k => `<button type="button" data-act="mb:${k}" aria-pressed="${(o.button || 'left') === k}">${k[0].toUpperCase() + k.slice(1)}</button>`).join('')}</div>`;
    else if (o.t === 'shift') body = `${swRow('stay', 'Stays on until I tap again', o.stay)}<p class="way">${o.stay ? 'While it is on' : 'While you hold it'}, the buttons you choose do something else.</p><button type="button" class="press main" data-act="layer">Choose what it changes</button>`;
    else if (o.t === 'ring') body = `<div class="whl">${spots(84).map(([x, y], i) => `<button type="button" class="it ${i === S.wedge ? 'cur' : ''}" data-act="wedge:${i}" style="--x:${x.toFixed(1)}px;--y:${y.toFixed(1)}px">${itemsOf(o)[i] && itemsOf(o)[i].length ? inRing(b, itemsOf(o)[i][0]) : '+'}</button>`).join('')}</div>${slot(b, 'item', '', itemsOf(o)[S.wedge] || [], true)}`;
    else if (o.t === 'stick') body = `<div class="sets">${Object.entries(SETS).map(([k, [w]]) => `<button type="button" data-act="set:${k}" aria-pressed="${setOf(o) === k}">${w}</button>`).join('')}</div>` + (o.mouse ? '<p class="way">Slow near the middle, fast at the edge.</p>' : setOf(o) && !S.extra ? '<button type="button" class="quiet" data-act="extra">Each way by itself</button>' : WAYS.stick.map(([k, w]) => slot(b, k, w, L(k))).join(''));
    else body = (WAYS[o.t] || []).map(([k, w]) => slot(b, k, w, L(k))).join('');
    if (d.tabs && !S.layer && S.side === 'does' && (S.extra || o.t !== 'btn')) body += swRow('every', 'On every tab', o.tab == null);
    const more = o.t === 'btn' && !o.code && !S.layer && S.side === 'does' && L('s').length;
    return `<div class="sheet ${o.y + o.h / 2 < .5 ? 'low' : 'high'} ${o.x + o.w / 2 < .5 ? 'east' : 'west'}"><div class="row"><input id="pname" value="${X(label(b, p))}" placeholder="${o.code ? X(hard(d, o)) : 'Name'}" aria-label="Name" maxlength="24" autocomplete="off">${S.layer ? '' : sq('drop', ic('bin'), 'Take this part away')}${sq('unsel', ic('close', 19), 'Close')}</div>${S.layer ? '' : `<div class="side">${['does', 'looks'].map(k => `<button type="button" data-act="side:${k}" aria-pressed="${S.side === k}">${k === 'does' ? 'Does' : 'Looks'}</button>`).join('')}</div>`}${o.guess && !o.tried && S.side === 'does' ? `<p class="way warn">Not tried in ${X(d.name)} yet. Try it once.</p>` : ''}${body}${more ? `<button type="button" class="quiet" data-act="extra">${S.extra ? 'Less' : 'More'}</button>` : ''}</div>`;
  }
  // The theme editor's own choices, drawn by it: color, shape and style.
  function looksHtml(d, o) {
    const l = lookOf(d, o), k = STYLE[o.t], row = (n, cat) => `<div class="opts">${Object.entries(CAT[cat].o).map(([v, w]) => `<button type="button" data-act="look:${n}:${v}" aria-pressed="${l[n] === v}"><canvas data-th="${cat}:${v}"></canvas>${w}</button>`).join('')}</div>`;
    return `${row('color', 'color')}${/^(btn|shift|mod|scr)$/.test(o.t) ? row('shape', 'shape') : ''}${o.t === 'btn' && roundOf(d, o) ? `<button type="button" class="row slim" data-act="corner" role="switch" aria-checked="${l.corner}"><span class="g">Fits the corner</span><span class="sw ${l.corner ? 'on' : ''}">${l.corner ? 'On' : 'Off'}</span></button>` : ''}${k ? row('style', k) : ''}<div class="row slim scope">${Object.entries({ part: 'This part', pad: d.controller ? 'All of it' : 'This pad', ...(api.hub ? {} : { app: 'All of Portal' }) }).map(([k, w]) => `<button type="button" data-act="scope:${k}" aria-pressed="${S.scope === k}">${w}</button>`).join('')}</div>`;
  }
  function thumbs(d, o) {
    const l = lookOf(d, o);
    root.querySelectorAll('canvas[data-th]').forEach(cv => {
      const [cat, v] = cv.dataset.th.split(':'), c = cv.getContext('2d'), z = 2;
      cv.width = TW * z; cv.height = TH2 * z; c.scale(z, z);
      dressed(l, STYLE[o.t], () => thumb[cat](c, v));
    });
    root.querySelectorAll('.opts').forEach(e => { const b = $('[aria-pressed=true]', e); if (b) e.scrollLeft = b.offsetLeft - e.clientWidth / 2 + b.offsetWidth / 2; });
  }
  function board(d, o) {
    if (S.rec.hear) return `<div class="sheet low board"><div class="row slim"><b class="g">Press the keys on ${X(on.name)} now</b>${sq('norec', ic('close', 19), 'Close')}</div><p class="way hear wait">Listening. Portal\u2019s window came forward there.</p></div>`;
    const mods = B.MODS.filter(m => S.mods[m]), nm = k => k.startsWith('media') ? B.nameOf('', k) : (B.SIGN[k] || k.toUpperCase()).replace(/^Num (?=\S+$)(?!lock)/, ''), key = k => `<button type="button" data-k="${X(k)}">${X(nm(k))}</button>`, mod = m => `<button type="button" data-k="${m}" aria-pressed="${!!S.mods[m]}">${B.SIGN[m].replace('Right ', '')}</button>`;
    return `<div class="sheet low board"><div class="row slim"><b class="g">${mods.length ? X(mods.map(m => B.SIGN[m]).join(' ')) + ' and\u2026' : X(label(book(d), eff(o)) || 'Keys')}</b>${mods.length ? `<button type="button" class="pk" data-act="just">Only ${mods.length > 1 ? 'these' : 'this'}</button>` : api.hub ? '<span class="way">or press them</span>' : on.id ? `<button type="button" class="quiet" data-act="hear">Press them on ${X(on.name)}</button>` : ''}${sq('norec', ic('close', 19), 'Close')}</div><div class="groups">${Object.keys(B.BOARD).map(g => `<button type="button" data-act="group:${g}" aria-pressed="${S.kb === g}">${g}</button>`).join('')}</div><div class="kbd">${B.BOARD[S.kb].map(r => `<div>${r.map(key).join('')}</div>`).join('')}</div><div class="kbd mods"><div><small>Left</small>${B.MODS.slice(0, 4).map(mod).join('')}</div><div><small>Right</small>${B.MODS.slice(4).map(mod).join('')}</div></div></div>`;
  }
  // A line from the switch to every button it changes.
  function wires(d) {
    const from = d.parts.find(p => p.t === 'shift' && here(d, p));
    if (!from) return '';
    const x = (from.x + from.w / 2) * 100, to = d.parts.filter(p => p.t === 'btn' && here(d, p) && p.s2 && p.s2.length).map(p => [(p.x + p.w / 2) * 100, (p.y + (p.y < from.y ? p.h : 0)) * 100]);
    return `<svg class="wire" viewBox="0 0 100 100" preserveAspectRatio="none">${to.map(([a, b]) => { const s = (b < (from.y + from.h / 2) * 100 ? from.y : from.y + from.h) * 100; return `<path d="M${x} ${s}C${x} ${(s + b) / 2} ${a} ${(s + b) / 2} ${a} ${b}"/>`; }).join('')}</svg>${to.map(([a, b]) => `<i class="knot" style="left:${a}%;top:${b}%"></i>`).join('')}`;
  }
  // In the small region the pages of a full pad are signs, so that its name has room.
  const tabSign = (d, i) => S.mode === 'use' && lies(d) && innerWidth < innerHeight * 1.3 && d.own && d.own['tab.' + i];
  const tabsHtml = (d, ed) => !d.tabs ? '' : `<div class="tabs${tabSign(d, 0) ? ' signs' : ''}" role="tablist">${d.tabs.map((n, i) => ed && i === tabNow(d) ? `<input id="tname" value="${X(n)}" aria-label="Name of this tab" maxlength="14" size="${Math.max(4, n.length)}" autocomplete="off">` : `<button type="button" role="tab" data-act="tab:${i}" aria-selected="${i === tabNow(d)}" aria-label="${X(n)}">${tabSign(d, i) ? ic(tabSign(d, i), 21) : X(n)}</button>`).join('')}</div>`;
  // What a control does, said by the engine, before it may do it for the first time.
  const ASK = { onHold: 'Hold', onDouble: 'Double tap', shifted: 'With the switch', up: 'Up', down: 'Down', left: 'Left', right: 'Right' };
  const askHtml = (d, p) => `<button type="button" class="veil" data-act="noask" aria-label="Not now"></button><div class="sheet low"><b class="big">${X(label(book(d), p) || 'This part')}</b><p class="way">May it do this on ${X(on.name)}?</p>${(p.say || []).map(s => { const [, k, r] = /^(\w+): ([^]*)$/.exec(s) || []; return `<div class="row st"><b class="g">${X(k && (ASK[k] || /^item/.test(k)) ? r : s)}</b>${k && ASK[k] ? `<small>${ASK[k]}</small>` : ''}</div>`; }).join('')}${p.note ? `<p class="way">${X(p.note)}</p>` : ''}<div class="two"><button type="button" class="press" data-act="noask">Not now</button><button type="button" class="press main" data-act="allow">Allow</button></div></div>`;

  const toastHtml = () => `<div class="toast" role="status"><span style="flex:1">${X(S.toast.t)}</span>${S.toast.b ? `<button type="button" data-act="back">${X(S.toast.b)}</button>` : ''}</div>`;
  function draw(fresh) {
    if (!shown) return;
    if (S.mode === 'use') Promise.resolve().then(() => offer(cur()));
    const ph = $('#phone'), d = cur(), typing = root.activeElement && root.activeElement.id;
    let h;
    document.body.classList.toggle('choosing', S.mode === 'add' || S.mode === 'shape');
    const edit_ = building(), page = S.mode !== 'use' && !edit_ || !!api.hub;
    S.lay = lies(d); ph.className = (edit_ ? 'bld' : S.mode === 'edit' ? 'ed' : '') + (S.lay ? ' lies' : '') + (page ? ' page' : ' in') + (S.shut && !edit_ ? ' shut' : '') + (S.away ? ' away' : '') + (S.wait ? ' wait' : '') + (S.off && !edit_ ? ' off' : '') + (S.typing && edit_ ? ' typing' : '') + (api.hub ? ' hub' : '') + (S.mode === 'edit' && d.controller ? ' hard' : '');
    host.style.pointerEvents = page ? 'auto' : 'none';
    if (S.mode === 'add') {
      const free = apps.filter(a => !api.hub || !all().some(d => a.site ? d.sites.includes(a.site) : d.programs.some(p => B.program(p) === B.program(a.id))));
      h = head('Add a pad', sq('cancel', ic('close'), 'Close'), free.length ? `Open on ${on.name} now:` : api.hub ? `Every program open on ${on.name} has a pad.` : `Open a program on ${on.name} to make a pad for it.`) + `<div class="grid pick">${free.map(a => `<button type="button" data-act="choose:${apps.indexOf(a)}">${sign(a, a.site || a.name)}${X(a.site || a.name)}</button>`).join('')}</div>`;
    } else if (S.mode === 'shape') {
      h = head('Choose a layout', sq('cancel', ic('close'), 'Close'), `For ${S.make.name}`) + `<div class="shapes">${shapes().map(([n], i) => `<button type="button" data-act="shape:${i}"><span class="mini" data-shape="${i}"></span>${n}</button>`).join('')}</div>`;
    } else if (edit_) {
      const p = d.parts[S.sel];
      h = `${tabsHtml(d, bd.naming())}<div id="pad">${partsHtml(d, true)}</div>${S.sheet === 'from' ? fromSheet(d) : p && S.rec ? board(d, p) : p && S.sheet === 'more' ? `<button type="button" class="veil" data-act="unmore" aria-label="Close"></button>${sheetHtml(d, p)}` : ''}`;
    } else if (S.mode === 'edit') {
      const p = d.parts[S.sel];
      h = head(d.name, (S.layer ? '' : (api.hub && S.sel < 0 && (d.id || d.ready) ? sq('bin', ic('bin'), d.controller ? 'Forget this set' : 'Remove this pad', 'style="color:var(--dim)"') : '') + sq('undo', ic('undo'), 'Undo', S.past.length ? '' : 'disabled') + (d.controller ? '' : sq('plus', ic(S.plus ? 'close' : 'plus'), 'Add a part'))) + `<button type="button" class="sq tick" data-act="${S.layer ? 'layer' : 'done'}" aria-label="Done" title="Done">${ic('tick')}</button>`, S.layer ? `What ${switchName(d)} changes: tap a button and choose.` : S.hint || (d.controller && api.hub ? api.hub.line(d) : untried(d).length > 3 ? `Not tried in ${d.name} yet: try each part once.` : 'Drag to move, pull the dot to resize, tap to teach.'))
        + (d.controller && api.hub && !S.layer ? api.hub.choice() : '') + (api.hub || d.controller || S.layer ? '' : fromHtml(d)) + tabsHtml(d, !S.layer) + `<div id="pad">${partsHtml(d, true)}${S.layer ? wires(d) : ''}</div><div class="tools" ${S.plus ? '' : 'hidden'}>${S.plus ? Object.keys(KIND).concat(plugOf(d) || !api.hub && d.programs.length ? 'giz' : []).map(k => `<button type="button" class="kind" data-act="new:${k}">${KIND[k] || '3D handle'}</button>`).join('') + '<button type="button" class="kind" data-act="newtab">Tab</button>' : ''}</div>${S.sheet === 'from' ? fromSheet(d) : p ? S.rec ? board(d, p) : sheetHtml(d, p) : ''}`;
    } else if (api.hub) {
      h = api.hub.home() + (S.ask ? askHtml(S.askOf, S.ask) : '') + (S.toast ? toastHtml() : '');
    } else {
      h = d ? `${tabsHtml(d)}<div id="pad" class="${fresh ? 'fresh' : ''}">${partsHtml(d)}</div>` : '';
      if (S.fan && d) h += fanHtml();
      if (S.sheet && d) h += axesHtml(d);
      if (S.ask) h += askHtml(S.askOf, S.ask);
      if (S.toast) h += toastHtml();
    }
    ph.style.setProperty('--body', LV.under || 0); ph.style.setProperty('--behind', THEME.behind || '#000');
    if (edit_) bd.put(ph, h + KINS()); else ph.innerHTML = h + KINS();
    S.fell = '';
    if (S.mode === 'shape') {
      const was = S.pad;
      root.querySelectorAll('.mini').forEach(e => { S.pad = { ...S.make, parts: shapes()[+e.dataset.shape][1]() }; e.innerHTML = partsHtml(S.pad, true, 'span'); e.querySelectorAll('.p').forEach(ink); });
      S.pad = was;
    } else inkAll();
    if (edit_) bd.drawn();
    if (S.mode === 'edit' && S.sel >= 0 && S.side === 'looks' && !S.rec && !S.layer) thumbs(d, d.parts[S.sel]);
    if (typing === 'pname' || typing === 'tname') { const e = $('#' + typing); if (e) { e.focus(); e.setSelectionRange(99, 99); } }
    if (api.hub) api.hub.drawn(); else if (page !== S.page) { S.page = page; api.changed(); }
  }
  const shapes = () => { const k = S.make && (S.make.sites.concat(S.make.programs)).map(s => s.toLowerCase()).find(k => B.READY[k]); return (k ? [['Ready for ' + B.NAMES[k], () => B.ready(k).parts]] : []).concat(B.SHAPES).slice(0, 4); };

  // ---------- the engine
  let waitT;
  let toastT;
  function toast(t, b, f) { S.toast = { t, b, f }; clearTimeout(toastT); toastT = setTimeout(() => { S.toast = null; if (S.mode === 'use' && !fingers) draw(); }, 8000); if (!fingers) draw(); }
  const bad = e => toast(e && e.message || 'Joy Portal could not do that.');
  const STATE = ['a', 'on', 'at', 'pick', 'off'], keepState = (q, p) => { for (const k of STATE) if (q[k]) p[k] = q[k]; if (q.v != null && (p.abs || /^(ribbon|pile|word)$/.test(p.t))) p.v = q.v; };
  let loaded = null;
  const load = () => loaded = portal.cmd('pads', {}).then(took).catch(e => { loaded = null; throw e; });
  function took(raw) {
    const was = JSON.stringify(list), read = (Array.isArray(raw) ? raw : []).map(B.fromPad);
    const old = new Map(list.map(d => [d.id, d]));
    unknown = read.filter(d => !d).length;
    list = read.filter(d => d && (api.hub ? (api.hub.mine(d), 1) : !d.programs.includes(B.HARDWARE)));      // a real controller's set belongs to the PC it is plugged into
    list = list.map(d => !d.controller && B.renew(d, book(d) || (isPlain(d) ? 'touchpad' : '')) || d);
    // A pad from before its handle was taken apart. Its old form stays where it is saved until the new one is saved in its place.
    list = list.map(d => { const g = plugOf(d); return PP.apart(d, !g || !!(g.turn.v && g.turn.v.start.length)) || d; });
    // Which way a dial points and what is down is this phone's own, and stays as long as the pad is the same.
    for (const d of list) { const o = old.get(d.id); if (o && o.version === d.version) d.parts.forEach((p, i) => { const q = o.parts[i]; if (q) { keepState(q, p); } }); }
    settle();
    if (S.mode === 'use' && !fingers && (JSON.stringify(list) !== was)) draw();
  }
  portal.on('pads', l => { took(l); loaded = Promise.resolve(); });
  portal.on('key_heard', m => { if (!S.rec || !S.rec.hear || m.to !== on.id) return; if (m.keys) pressed(B.pageKeys(m.keys)); else { S.rec = { k: S.rec.k }; draw(); } });
  const known = l => { apps = l; l.forEach(a => { if (!a.site && !facesOf(on.id)[B.program(a.id)]) pictured(a.id, a.icon); }); api.changed(); };
  portal.on('apps', d => { if (d.to && d.to !== on.id) return; known(d.apps || []); if (S.mode !== 'edit' && !fingers) draw(); });
  const look4 = () => portal.cmd('apps', { to: on.id }).then(r => { if (r && r.apps) { known(r.apps); if (S.mode !== 'edit' && !fingers) draw(); } }).catch(() => { /* the names are enough */ });

  // Saves a pad, and gives back the engine's own copy of it.
  async function store(d) {
    const send = pad => portal.cmd('pad_save', { pad }), r = B.fromPad(await (d.id || !d.ready || B.standsFor(list, d).length ? send(B.toPad(d)) : B.saveReady(d, send)));
    if (!r) throw new Error('This pad could not be read back.');
    if (api.hub) await api.hub.saved(d, r);
    list = list.filter(e => e.id !== r.id).concat(r);
    if (d.ready && order.includes('ready:' + d.ready)) order = order.map(k => k === 'ready:' + d.ready ? r.id : k);
    if (hues[hueKey(d)]) hues[hueKey(r)] = hues[hueKey(d)];
    if (S.run === keyOf(d)) S.run = r.id;
    // What fingers hold goes on with the saved one, and so does what this phone knows of it.
    if (d.parts.length === r.parts.length) { d.parts.forEach((p, i) => keepState(p, r.parts[i])); for (const k in at) if (at[k].d === d) { const q = at[k], v = q.o.v; q.d = r; q.o = r.parts[q.i]; if (v != null) q.o.v = v; if (!q.p.alt) q.p = q.o; } }
    if (states[keyOf(d)]) states[r.id] = states[keyOf(d)];
    if (d.ready && !d.id) api.became(keyOf(d), r.id);
    settle();
    if (S.tab[keyOf(d)] != null) S.tab[r.id] = S.tab[keyOf(d)];
    return r;
  }
  // A ready pad becomes his at the first press. Nothing is written for only looking at it.
  // Only once: what still holds the ready one after it was saved (a finger, a tap that waits) goes on with the saved one, and nothing
  // is saved before this phone knows what it has. null: he has another pad for that program, and what was pressed is not on it.
  const owning = {};
  const own = d => d.id && !d.stale ? Promise.resolve(d) : owning[keyOf(d)] || (owning[keyOf(d)] = (d.id ? store(d) : adopt(d)).finally(() => { delete owning[keyOf(d)]; }));
  async function adopt(d) {
    await (loaded || load());
    const same = () => { const l = B.standsFor(list, d), p = B.print(d); return l.length ? l.find(e => B.print(e) === p) || null : undefined; }, e = same();
    if (e !== undefined) return e && e.stale ? store(e) : e;
    try { return await store(d); } catch (x) {
      const there = x.pad && B.fromPad(x.pad);
      if (!there) throw x;
      list = list.filter(e => e.id !== there.id).concat(there); settle();
      return same() || null;
    }
  }
  const stepsOf = (p, a = 'steps') => { const m = /^(item|turn|when)(\d+)$/.exec(a), k = { steps: 's', onHold: 'hold', onDouble: 'dbl', shifted: 's2' }[a] || a; return (m ? m[1] === 'item' ? (p.more ? (p.more[+m[2]] || {}).s : itemsOf(p)[+m[2]]) : ((p[m[1] === 'turn' ? 'turns' : 'when'] || [])[+m[2]] || {}).s : p[k]) || []; };
  async function run(d, i, act, down) {
    let undo = null;
    try {
      const was = d.id;
      const e = await own(d);
      if (!e) { if (!fingers) draw(); return; }
      const p = e.parts[i], L = stepsOf(p, act);
      // A player goes on unseen while something else is in front; only its own window hears an ordinary key.
      if (down !== false && api.first && L.some(k => !k.startsWith('media '))) await api.first(e);
      if (!was && d.parts[i].at) p.at = d.parts[i].at;
      if (!was && !fingers) draw();
      if (p.ask && !p.allowed && down !== false && B.ours(book(e), p)) { await portal.cmd('pad_allow', { id: e.id, part: i }); p.allowed = true; }
      if (p.ask && !p.allowed && down !== false) { S.toast = null; S.ask = p; S.askOf = e; p.i = i; fingers ? S.late = 1 : draw(); return; }
      p.tried = true;
      // The next in turn comes only after one that really ran.
      if (p.turns && p.turns.length && /^(steps|turn\d)$/.test(act || 'steps')) { const was = p.at || 0; undo = () => { p.at = was; dots(i); }; p.at = ((act || 'steps') === 'steps' ? 1 : +act.slice(4) + 2) % (p.turns.length + 1); dots(i); }
      await portal.cmd('pad_run', { to: on.id, id: e.id, part: i, ...(act && act !== 'steps' ? { act } : {}), ...(down == null ? {} : { down }) });
      opened(e, p, act);
      // Those steps let a key go that a finger still holds.
      for (const k of downs.keys()) if (down == null && L.some(q => B.engineKeys(q.replace(/^hold:/, '')).includes(k))) out.key(k, true);
      return true;
    } catch (x) { if (undo) undo(); bad(x); }
  }
  const said = (t, phase, by) => t.hear({ handle: t.deed, axis: t.a === 'v' ? 'view' : t.a, phase, by });
  const endTrial = () => { const t = S.trial; S.trial = null; if (t) said(t, 'undo', t.deed === 'scale' ? 1 : 0); };
  const letgo = () => { endTrial(); stopLoops(); downs.clear(); S.fan = null; tell_(); for (const k in states) delete states[k].busy; for (const d of all()) for (const p of d.parts) if (p.at && p.back !== 0) delete p.at; if (on.id) portal.cmd('input', { to: on.id, ev: [{ t: 'letgo' }] }).catch(() => { /* it lets go by itself when the link ends */ }); for (const d of all()) for (const p of d.parts) delete p.on; };

  // ---------- what a tap does
  const mark = () => { S.past.push(JSON.stringify(S.pad)); if (S.past.length > 60) S.past.shift(); };
  // ---------- what the editor on the phone needs of this room (padbuild.js)
  // What a slider, a dial or a ring can do there: {up, down} or a drag of the mouse. Only what is known for that program.
  const RUNS = [['Size', 'brush'], ['Strength', 'bw'], ['Volume', 'speaker'], ['Time', 'clock'], ['Zoom', 'find'], ['Scroll', 'lead'], ['Rotate', 'turn'], ['Undo steps', 'undo'], ['Speed', 'next']], DRAGS = { 'Turn view': ['turn', 'right'], Move: ['move', 'middle'], Zoom: ['find', ''] };
  function runs(d, o, n) {
    const b = book(d), key = w => B.jobsOf(b, true).filter(j => j[1] === w).map(j => j[0]), pair = (u, v) => u.length && v.length ? { up: [u[0]], down: [v[0]] } : null;
    if (n === 'Volume') return { up: ['media louder'], down: ['media quieter'], ...(o.t === 'vol' ? { s: ['media mute'] } : {}) };
    if (n === 'Scroll') return { up: ['wheel:1'], down: ['wheel:-1'] };
    if (n === 'Strength') return pair(key('Stronger'), key('Fainter'));
    if (n === 'Rotate') return o.t === 'loop' ? PP.jobIn(b, 'Turn model') || PP.jobIn(b, 'Turn view') : null;
    const j = PP.jobIn(b, n);
    return j && j.up ? j : null;
  }
  function setRun(o, n, j) { for (const k of ['button', 'keys', 'left', 'up', 'down', 'plug', 'sec', 'needs', 'guess', 'job']) delete o[k]; if (o.t === 'vol') o.s = []; Object.assign(o, copy(j)); if (!/^(Volume|Scroll|Strength)$/.test(n)) o.job = n === 'Rotate' ? j.plug ? 'Turn model' : 'Turn view' : n; o.l = n; }
  const isRun = (o, n, j) => n === 'Rotate' ? /^Turn/.test(o.job || '') : o.job ? o.job === n : !!(o.up && o.up[0] === j.up[0]);
  const ANYKEYS = ['any', 'Any shortcut', 'keys'];
  // The jobs offered for a part: [what it is, its name, its sign, whether it has it now].
  function jobsFor(o) {
    const d = S.pad, b = book(d);
    if (o.t === 'btn' && (!o.does || o.does === 'search')) { const L = B.jobsOf(b), now = o.s.length === 1 && L.some(j => j[0] === o.s[0]) ? o.s[0] : ''; const S_ = tubes(d) ? [['search', 'Search', 'find', o.does === 'search']] : []; return S_.concat(now || !o.s.length ? [] : [['', label(b, o) || 'Keys', signOf(d, o, o) || 'keys', 1]]).concat(L.map(([s, n, i]) => [s, n, i, s === now]), [ANYKEYS]); }
    if (o.t === 'brushes') return [['Last five', 'Last five', 'brushes', o.job !== 'My five'], ['My five', 'My five', 'pin', o.job === 'My five']];
    if (o.t === 'mod') return Object.entries(MODKEY).map(([k, n]) => [k, n, k === 'shift' ? 'shift' : '', o.keys === k]).concat([[...ANYKEYS, !o.keys]]);
    if (o.t === 'scr') return PP.SCRUBS.filter(r => r[0] === 'Any shortcut' || PP.jobIn(b, r[0])).map(r => [r[0], r[0], r[1], (o.job || '') === r[0]]);
    if (/^(bar|hbar|half|dial|loop|vol|word)$/.test(o.t)) return RUNS.map(([n, i]) => [n, i, runs(d, o, n)]).filter(r => r[2]).map(([n, i, j]) => [n, n, i, isRun(o, n, j)]).concat([ANYKEYS]);
    if (o.t === 'ball') return Object.entries(DRAGS).filter(([n]) => (PP.jobIn(b, n) || {}).button || !b && DRAGS[n][1]).map(([n, [i]]) => [n, n, i, (o.job || 'Turn view') === n]);
    if (o.t === 'stick' || o.t === 'cross') return Object.keys(SETS).filter(k => k !== 'mouse' || o.t === 'stick').map(k => [k, SETS[k][0], k === 'mouse' ? 'mouse' : 'keys', setOf(o) === k]);
    return [];
  }
  function setJob(id) {
    const d = S.pad, o = d.parts[S.sel], b = book(d);
    if (!o || id === '') return;
    if (o.t === 'brushes') { mark(); if (id === 'My five') o.job = id; else delete o.job; draw(); bd.note(o.job ? 'On the pad, hold a brush to put another in its place' : 'A brush you take from All comes first'); return; }
    if (o.t === 'mod') act.mod(id); else if (o.t === 'scr') act.job(id); else if (id === 'any') { act.rec(o.t === 'btn' ? 's' : 'up'); S.rec.fresh = 1; } else if (o.t === 'stick' || o.t === 'cross') act.set(id); else {
      mark();
      if (o.t === 'btn') { for (const k of ['l', 'ic', 'mode', 'opens', 'role', 'more', 'needs', 'guess', 'rep', 'turns', 'at', 'when', 'times', 'every', 'hold', 'dbl', 'does']) delete o[k]; if (id === 'search') Object.assign(o, { s: [], does: 'search', l: 'Search', ic: 'find' }); else o.s = [id]; if (/^ctrl\+(shift\+)?z$/.test(id)) o.rep = 8; }
      else if (o.t === 'ball') { if (!PP.setJob(o, b, id)) o.button = DRAGS[id][1]; } else setRun(o, id, runs(d, o, id));
    }
    draw();
  }
  function firstJob(o, n) {
    const d = S.pad, b = book(d);
    if (o.t === 'scr') { if (!PP.setJob(o, b, n)) PP.setJob(o, b, 'Zoom'); } else if (o.t === 'ball') { if (!PP.setJob(o, b, n)) o.button = 'right'; } else if (o.t === 'stick') { o.mouse = 1; o.l = 'Mouse'; } else if (o.t === 'cross') DIRS.forEach((k, i) => { o[k] = [SETS.arrows[i + 1]]; });
    else if (n) { const m = [n, o.t === 'loop' ? 'Scroll' : 'Volume'].find(m => runs(d, o, m)); setRun(o, m, runs(d, o, m)); }
  }
  // A part drawn small, for the drawer.
  function sample(cv, o, w, h) {
    const c = canvas(cv, w, h, 5), l = lookOf(S.pad, o), was = small;
    if (o.look && o.look.style && o.t === 'btn') l.style = o.look.style;
    small = 'archivo';
    dressed(l, STYLE[o.t], T_ => o.t === 'touch' ? pad(c, o.look && o.look.style || 'outline', 2, 2, w - 4, h - 4, 0) : PP.part(c, { C: colorOf(S.pad, o.look ? o : { ...o, look: {} }), own: null, shape: l.shape, fin: T_.finish, style: l.style, name: o.l || '', ic: o.ic || '', hot: 0, on: 0 }, { ...o, v: o.v == null ? .6 : o.v, a: -.9, dx: o.t === 'stick' ? .5 : 0, dy: o.t === 'stick' ? -.4 : 0 }, 0, 0, w, h));
    small = was;
  }
  const lend = () => ({
    S, $, act, B, X, ic, root, mark, draw, ink, settle: settleParts, bringers, sign, still: () => still.matches, jobs: jobsFor, job: setJob, jobOf: firstJob, sample,
    placed: p => bd.wide() && p.wide || p, here: p => here(S.pad, p), look: o => lookOf(S.pad, o), corner: o => cornerOf(S.pad, o), face: o => face(S.pad, o), tab: () => tabNow(S.pad),
    colors: () => Object.keys(CAT.color.o), colorName: c => CAT.color.o[c], tint: c => colorOf(S.pad, c ? { look: { color: c } } : {}), giz: o => window.PadHandle.draw(ANY(), undefined, lookGiz(S.pad, o)),
    cornered(cv, kind, w, h) { const c = canvas(cv, w, h, 5); dressed(lookOf(S.pad, { t: 'btn' }), 'finish', () => cornerBtn(c, kind, 'double', 0, kind === 'hug' ? 4 : 8, 3, { x: kind === 'hug' ? 60 : 70, y: kind === 'hug' ? 59 : 65, R: 44, in: -999 }, {})); },
    lay() { draw(); api.changed(); }, theme: () => THEME.color,
    // The small layout was only worked out from the large one: it is written down, so that it can be changed by itself.
    widen() { const d = S.pad; if (broad(d)) return; const q = spread(d); for (const p of d.parts.filter(p => here(d, p))) { const v = q(p); p.wide = { x: v.x, y: v.y, w: v.w, h: v.h }; if (p.fit) p.fitw = p.fit; delete p.only; } },
    // A bar that is turned over in one layout stays as it is in the other: it is two parts from then on.
    apart(o) { const w = bd.wide(); if (w ? o.only === 'wide' : !o.wide || o.only === 'tall') return; const c = copy(o); if (w) { c.only = 'tall'; o.only = 'wide'; delete c.wide; delete c.fitw; } else { c.only = 'wide'; o.only = 'tall'; delete o.wide; delete o.fitw; } S.pad.parts.push(c); }
  });
  function build(d, small) { begin(d); if (!bd) bd = window.PadBuild.room(lend()); bd.open(small); api.editing(true, d); draw(); }
  function begin(d, hint = '') { letgo(); S.pad = settled(d); S.before = JSON.stringify(B.toPad(S.pad)); Object.assign(S, { layer: 0, top: -1, mode: 'edit', sel: -1, past: [], plus: false, hint, sheet: '', rec: null, side: 'does' }); }
  const act = {
    up() { if (!api.up()) api.left(); }, orb() { letgo(); api.orb(); },
    sheet() { S.sheet = ''; },
    from() { S.sel = -1; S.plus = false; S.sheet = S.sheet === 'from' ? '' : 'from'; if (S.sheet) look4(); },
    bring(i) {
      const d = S.pad, a = bringers(d)[+i], k = a.site ? 'sites' : 'programs';
      if (!a.on && d[k].length >= 8) return;
      mark();
      const r = building() && !a.on && !d.parts.length && !d.id && !d.ready && B.program(a.id);
      if (building() && !a.on && d.name === 'New pad') d.name = (a.site || a.name || a.id).slice(0, 40);
      if (r && B.READY[r] && !a.site) Object.assign(d, settled(B.ready(r)), { ready: undefined });
      else d[k] = a.on ? d[k].filter(v => a.site ? v !== a.site : B.program(v) !== B.program(a.id)) : d[k].concat(a.site || B.program(a.id));
    },
    add() { S.sheet = ''; S.mode = 'add'; look4(); }, cancel() { S.mode = 'use'; S.make = null; },
    choose(i) {
      const a = i == null ? apps.find(a => a.front) || { id: B.program(front.app), name: frontName(), site: '' } : apps[+i];
      S.make = { name: (a.site || a.name || a.id).slice(0, 40), programs: a.site ? [] : [B.program(a.id)], sites: a.site ? [a.site] : [], title: [], tabs: null, look: {}, parts: [] };
      S.mode = 'shape';
    },
    shape(i) { const [n, f] = shapes()[+i], k = n.startsWith('Ready') && B.ready(book(S.make)); begin(k || { ...S.make, parts: f() }); S.before = ''; S.make = null; },
    async done() {
      const d = S.pad, here_ = building(), again = m => { const was = S.before; build(d); S.before = was; bd.note(m); };
      if (here_) { bd.close(); S.mode = 'use'; api.editing(false, d); if (!d.id && !d.ready && !d.parts.length) { S.sheet = ''; S.rec = null; return; } }
      S.sheet = '';
      S.layer = 0; S.rec = null; S.sel = -1;
      if (d.tabs) {                                // an empty tab goes away by itself
        const used = d.tabs.map((n, i) => d.parts.some(p => p.tab === i)), at = i => used.slice(0, i).filter(Boolean).length;
        d.parts.forEach(p => { if (p.tab != null) p.tab = at(p.tab); });
        d.tabs = d.tabs.filter((n, i) => used[i]);
        S.tab[keyOf(d)] = 0;
        if (d.tabs.length < 2) { d.tabs = null; d.parts.forEach(p => delete p.tab); }
      }
      S.mode = 'use';
      if (d.plug) { if (anyOf(d.plug)) mine[d.plug.program] = d.plug; else delete mine[d.plug.program]; delete d.plug; try { localStorage.setItem('portalTaught', JSON.stringify(mine)); } catch (e) { /* for this run */ } }
      if (S.before === JSON.stringify(B.toPad(d))) return;
      const key = keyOf(d), fresh = !d.id && !d.ready, save = async e => { const r = await store(e); draw(); if (fresh) api.came(r.id); };
      if (d.id) list = list.map(e => e.id === d.id ? d : e); else if (d.ready) ready = ready.map(e => keyOf(e) === key ? d : e);
      try { await save(d); } catch (x) {
        if (x.pad) { const newer = B.fromPad(x.pad); if (newer) list = list.map(e => e.id === newer.id ? newer : e); toast(x.message, 'Keep mine', () => { save({ ...d, version: newer ? newer.version : d.version }).catch(bad); }); } else if (here_) again(x.message); else { S.mode = 'edit'; S.pad = d; S.hint = x.message; draw(); }
      }
    },
    undo() { if (S.past.length) S.pad = JSON.parse(S.past.pop()); S.sel = -1; },
    plus() { S.plus = !S.plus; S.sel = -1; },
    new(t) {
      mark();
      const z = { btn: [.3, .16], bar: [.17, .4], dial: [.4, .34], stick: [.44, .36], ring: [.4, .34], ball: [.5, .34], shift: [.3, .13], giz: [.8, .44], touch: [.6, .4], mb: [.3, .14], num: [.2, .1] }[t], d = S.pad;
      let to = [.5 - z[0] / 2, .5 - z[1] / 2];
      find: for (let y = .02; y + z[1] <= 1; y += .02) for (let x = .02; x + z[0] <= 1; x += .02) if (!d.parts.some(p => here(d, p) && x < p.x + p.w && x + z[0] > p.x && y < p.y + p.h && y + z[1] > p.y)) { to = [x, y]; break find; }
      // A number goes into the middle of the first ring that has none.
      const free = t === 'num' && d.parts.find(p => p.t === 'dial' && here(d, p) && !d.parts.some(n => n.t === 'num' && counts(d, n) === p));
      const W_ = $('#pad').clientWidth, H_ = $('#pad').clientHeight;
      if (free) to = [free.x + free.w / 2 - z[0] / 2, free.y + circle(free, free.w * W_, free.h * H_).y / H_ - z[1] / 2];
      if (d.parts.length >= 160) { S.past.pop(); S.hint = 'A pad has room for 160 parts.'; S.plus = false; return; }
      d.parts.push({ t, x: to[0], y: to[1], w: z[0], h: z[1], s: [], ...(t === 'stick' ? { mouse: 1, l: 'Mouse' } : {}), ...(d.tabs ? { tab: tabNow(d) } : {}) });
      const p = d.parts[d.parts.length - 1];
      if (d.parts.some(q => q.wide)) p.wide = PP.room(d, p);
      Object.assign(S, { wedge: 0, extra: false, sel: d.parts.length - 1, plus: false, hint: '', side: 'does' });
      if (t === 'btn') act.rec('s');
    },
    newtab() { const d = S.pad; if (d.tabs && d.tabs.length >= 8) { S.hint = 'A pad has room for 8 tabs.'; S.plus = false; return; } mark(); if (!d.tabs) { d.tabs = ['Tab 1']; d.parts.forEach(p => { p.tab = 0; }); } d.tabs.push(`Tab ${d.tabs.length + 1}`); S.tab[keyOf(d)] = d.tabs.length - 1; S.plus = false; },
    unmore() { S.sheet = ''; },
    tab(i) { if (building()) bd.name(+i === tabNow(S.pad) && !bd.naming()); S.layer = 0; S.tab[keyOf(cur())] = +i; S.sel = -1; S.rec = null; }, side(k) { S.side = k; }, scope(k) { S.scope = k; }, group(...g) { S.kb = g.join(':'); },
    corner() { mark(); const o = S.pad.parts[S.sel], on_ = o.look && o.look.shape === 'corner'; o.look = o.look || {}; if (on_) delete o.look.shape; else o.look.shape = 'corner'; },
    look(k, v) {
      mark();
      const d = S.pad, o = d.parts[S.sel], kind = STYLE[o.t], drop = p => { if (p.look) delete p.look[k]; };
      if (S.scope === 'part') (o.look = o.look || {})[k] = v;
      // Styles belong to a kind of part, so on a whole pad they go to all parts of that kind.
      else if (k === 'style' && S.scope === 'pad') d.parts.forEach(p => { if (STYLE[p.t] === kind) (p.look = p.look || {}).style = v; });
      else if (S.scope === 'pad') { d.parts.forEach(drop); (d.look = d.look || {})[k] = v; } else {
        d.parts.forEach(p => { if (k !== 'style' || STYLE[p.t] === kind) drop(p); }); if (d.look) delete d.look[k];
        G.s[k === 'style' ? kind : k] = v; calc(); window.save();
      }
    },
    just() { pressed(B.MODS.filter(m => S.mods[m]).join('+')); },
    unsel() { S.sel = -1; S.rec = null; if (S.sheet === 'more') S.sheet = ''; },
    drop() { mark(); S.pad.parts.splice(S.sel, 1); act.unsel(); },
    rec(k) { if (k.startsWith('giz-') && !S.pad.plug) act.teach(); S.rec = { k }; S.mods = {}; if (root.activeElement) root.activeElement.blur(); }, norec() { if (S.rec && S.rec.hear) portal.cmd('key_listen_stop', { to: on.id }).catch(() => { /* it ends by itself */ }); S.rec = null; },
    // The keys may also be pressed where they will be used.
    hear() {
      const r = S.rec, d = S.pad;
      r.hear = 1;
      portal.cmd('key_listen', { to: on.id, label: label(book(d), eff(d.parts[S.sel])).slice(0, 24) }).catch(x => { if (S.rec !== r) return; S.rec = { k: r.k }; S.hint = x.message; draw(); });
    },
    unstep(k, j) { mark(); const p = S.pad.parts[S.sel]; listOf(p, k).splice(+j, 1); if (p.turns) { p.turns = p.turns.filter(c => c.s.length); if (!p.turns.length) delete p.turns; } },
    wedge(i) { S.wedge = +i; }, extra() { S.extra = !S.extra; }, layer() { S.layer = 1 - S.layer; S.sel = -1; S.rec = null; },
    teach() { mark(); const p = B.program(S.pad.programs[0]), g = plugOf(S.pad); S.pad.plug = g ? { ...copy(g), say: undefined, note: undefined, taught: 1 } : window.PadPlugs.blank(p); },
    deed(k) { S.deed = k; }, ungiz(k, a) { act.teach(); delete S.pad.plug[k][a]; },
    plug(n, v) { act.teach(); const g = S.pad.plug; if (n === 'way' && g.way !== v) for (const k in DEEDS) for (const e of Object.values(g[k])) { delete e.per; delete e.flip; delete e.tried; } g[n] = n === 'keep' ? [v] : v; },
    // Straight on the computer: the first direction not tried yet, a little way, and it waits there for the answer.
    try(again) {
      const g = S.pad.plug || (act.teach(), S.pad.plug), deed = S.deed || 'move', a = again || [...'xyzv'].find(b => g[deed][b] && g[deed][b].start.length && !g[deed][b].tried) || [...'xyzv'].find(b => g[deed][b] && g[deed][b].start.length);
      if (!a || !on.id) return;
      const t = S.trial = { deed, a, hear: window.PadPlugs.carry(g, out, (f, ms) => setTimeout(f, ms)) };
      said(t, 'start', deed === 'scale' ? 1 : 0);
      said(t, 'go', { move: 1, scale: 1.5, turn: 30 }[deed]);
    },
    saw(k) {
      const t = S.trial;
      if (!t) return;
      const e = S.pad.plug[t.deed][t.a];
      endTrial(); S.hint = '';
      if (k === 'yes') { e.tried = 1; delete e.guess; return; }
      if (k === 'no') { S.hint = `Rest the mouse over the model on ${on.name}, with something selected, and try again.`; return; }
      mark();
      if (k === 'flip') { if (e.flip) delete e.flip; else e.flip = true; } else e.per = (e.per || window.PadPlugs.PER[t.deed]) * (k === 'more' ? 2 : .5);
      setTimeout(() => { if (S.mode === 'edit' && !S.trial) { act.try(t.a); draw(); } }, 250);
    },
    // What a scrub key does when he slides on it is kept with that key alone.
    job(...k) { mark(); const d = S.pad, p = d.parts[S.sel], n = k.join(':'), known = PP.setJob(p, book(d), n); delete p.needs; if (n === 'Any shortcut' || !known) act.rec('up'); },
    mod(k) { mark(); const p = S.pad.parts[S.sel]; if (!p.l || Object.values(MODKEY).includes(p.l)) delete p.l; delete p.sub; if (k === 'any') { delete p.keys; act.rec('s'); } else { p.keys = k; p.s = []; } },
    nofan() { S.fan = null; }, fan(i) { fanDo(+i); },
    mb(k) { mark(); S.pad.parts[S.sel].button = k; },
    deep(k) {
      mark();
      const p = S.pad.parts[S.sel];
      if (k === 'times') { if (p.times > 1) { delete p.times; delete p.every; } else { p.times = 5; p.every = 100; } return; }
      if (k === 'turns') { (p.turns = p.turns || []).push({ s: [] }); act.rec('turns' + (p.turns.length - 1)); return; }
      const used = p.when || [], c = conditions(S.pad).find(x => !used.some(w => w.is === x[0] && w.value === x[1])) || conditions(S.pad)[0];
      p.when = used.concat({ is: c[0], value: c[1], s: [] });
    },
    unif(i) { mark(); const p = S.pad.parts[S.sel]; p.when.splice(+i, 1); if (!p.when.length) delete p.when; },
    flag(k) {
      mark();
      const p = S.pad.parts[S.sel], yes = !p[k];
      if (k === 'back') { p.back = p.back === 0 ? 1 : 0; return; }
      if (k === 'every') { if (p.tab == null) p.tab = tabNow(S.pad); else delete p.tab; return; }
      if (k === 'stay') { if (yes) p.stay = 1; else delete p.stay; return; }
      delete p.rep; delete p.latch;
      if (yes) { p[k] = k === 'rep' ? 8 : 1; for (const q of ['hold', 'dbl', 'times', 'every', 'turns', 'when']) delete p[q]; }
    },
    set(k) { mark(); const p = S.pad.parts[S.sel], auto = !p.l || Object.values(SETS).some(s => s[0] === p.l); if (k === 'mouse') p.mouse = 1; else { delete p.mouse; DIRS.forEach((d, i) => { p[d] = [SETS[k][i + 1]]; }); } if (auto) p.l = SETS[k][0]; },
    remove(e) {
      const d = e || cur();
      letgo(); if (S.run === keyOf(d)) S.run = null; S.sheet = '';
      if (!d.id) { away.ready.push(d.ready); keepAway(); settle(); toast(`${d.name}\u2019s pad is removed.`, 'Undo', () => { away.ready = away.ready.filter(k => k !== d.ready); keepAway(); settle(); }); return; }
      const k = book(d);
      if (k && !away.ready.includes(k)) { away.ready.push(k); keepAway(); }
      list = list.filter(e => e !== d); settle();
      portal.cmd('pad_delete', { id: d.id }).then(() => toast(`${d.name}\u2019s pad is removed.`, 'Undo', () => portal.cmd('pad_restore', { id: d.id }).catch(bad))).catch(x => { list.push(d); settle(); bad(x); });
    },
    back() { const t = S.toast; S.toast = null; if (t && t.f) t.f(); },
    noask() { S.ask = null; },
    way(k, v) { setWay(plugOf(cur()), k, v); },
    // Both look from the front: the program by its own key, the handle here.
    line() {
      const d = cur(), g = plugOf(d);
      if (!plugs[plugKey(g)]) { S.sheet = ''; S.ask = { l: '3D handle', say: plugSay(g), note: g.note, plug: plugKey(g) }; S.askOf = d; return; }
      out.many(window.PadPlugs.strokes(g.line)).then(() => { Object.assign(eyeAt(g), { yaw: 0, pitch: 0 }); S.sheet = ''; draw(); }, bad);
    },
    allow() {
      const p = S.ask, d = S.askOf;
      S.ask = null;
      if (p.all) { Promise.all(p.all.map(part => portal.cmd('pad_allow', { id: d.id, part }))).then(() => toast(`${d.name} is ready.`)).catch(bad); return; }
      if (p.plug) { plugs[p.plug] = 1; try { localStorage.setItem('portalPlugs', JSON.stringify(plugs)); } catch (e) { /* for this run */ } toast('The 3D handle is ready.'); return; }
      portal.cmd('pad_allow', { id: d.id, part: p.i }).then(() => { p.allowed = true; toast(`${label(book(d), p) || 'It'} is ready.`); }).catch(bad);
    }
  };
  function pressed(s) {
    if (!S.rec) return;
    mark();
    const p = S.pad.parts[S.sel], fresh = S.rec.fresh;
    // Chosen in the drawer: these keys in place of what it did.
    if (fresh) { for (const k of ['button', 'keys', 'left', 'plug', 'sec', 'mode', 'opens', 'role', 'more']) delete p[k]; if (p.t === 'btn') { p.s = []; delete p.l; delete p.ic; delete p.rep; } else { p.up = []; p.down = []; p.job = 'Any shortcut'; delete p.l; } }
    listOf(p, S.rec.k).push(s);
    delete p.needs;
    // Both ways of a slide are asked for, one after the other. It is called what its first key does.
    if (p.t === 'scr' && S.rec.k === 'up' && p.job === 'Any shortcut' && (!p.l || p.l === 'Any')) p.l = B.nameOf(book(S.pad), s);
    if (/^ax[024]$/.test(S.rec.k) && !p.more[+S.rec.k.slice(2) + 1].s.length) { S.rec = { k: 'ax' + (+S.rec.k.slice(2) + 1) }; S.mods = {}; draw(); return; }
    if (p.t === 'scr' && S.rec.k === 'up' && !(p.down || []).length) { S.rec = { k: 'down' }; S.mods = {}; draw(); return; }
    if (S.rec.k.startsWith('giz-')) { const [, deed, a] = S.rec.k.split('-'), e = S.pad.plug[deed][a]; delete e.tried; delete e.guess; window.PadPlugs.guess(S.pad.plug, deed, a); }
    delete p.guess;
    S.rec = null; S.mods = {};
    draw();
  }
  // A tap counts when the finger lifts where it came down. The browser's own click is not waited for: it leaves one out
  // after a drag, and would fall on whatever is drawn next under the finger.
  let tapped = null;
  root.addEventListener('pointerdown', e => { const t = e.target.closest('[data-act],[data-k]'); tapped = t && !e.button ? { t, id: e.pointerId, x: e.clientX, y: e.clientY } : null; });
  root.addEventListener('pointercancel', () => { tapped = null; });
  root.addEventListener('pointerup', e => { const q = tapped; if (!q || q.id !== e.pointerId) return; tapped = null; if (Math.hypot(e.clientX - q.x, e.clientY - q.y) < 14) tap(q.t); });
  // On what was touched, not on the root: it may be redrawn before the finger lifts, and the browser would then give the same
  // tap to whatever lies there now, a slider of the sheet that just opened.
  const once = e => { if (e.cancelable) e.preventDefault(); };
  root.addEventListener('touchstart', e => { if (!/^(INPUT|SELECT|TEXTAREA)$/.test(e.target.tagName) && !e.target.closest('.seek')) e.target.addEventListener('touchend', once, { passive: false, once: true }); }, { passive: true });
  root.addEventListener('click', e => { const t = !e.detail && e.target.closest('[data-act],[data-k]'); if (t) tap(t); });       // from a keyboard
  function tap(t) {
    if (t.dataset.k) { const k = t.dataset.k; if (B.MODS.includes(k)) { S.mods[k] = !S.mods[k]; draw(); } else pressed(B.MODS.filter(m => S.mods[m]).concat(k).join('+')); return; }
    const [n, ...a] = t.dataset.act.split(':');
    if (n !== 'saw' && S.trial) endTrial();
    if (!['rec', 'group', 'just', 'hear'].includes(n)) act.norec();
    if (S.toast && n !== 'back' && n !== 'remove') S.toast = null;
    if ((act[n] || api.hub.act[n])(...a) !== false) draw();
  }
  let named = null;
  root.addEventListener('focusin', e => { if (e.target.id === 'pname' || e.target.id === 'tname') named = null; });
  root.addEventListener('focusout', e => { if (e.target.id === 'tname' && building() && bd.naming()) { bd.name(0); setTimeout(() => { if (building()) draw(); }, 60); } });
  // Not in the search field: there Enter sends, and a blur before it would stop that.
  root.addEventListener('keydown', e => { if (e.key === 'Enter' && e.target.tagName === 'INPUT' && !e.target.closest('.seek')) e.target.blur(); });
  root.addEventListener('input', e => {
    const t = e.target.value.trim(), d = S.pad;
    if (named !== e.target.id) { mark(); named = e.target.id; }
    if (e.target.id === 'tname') { const was = d.tabs[tabNow(d)], n = d.tabs[tabNow(d)] = t || 'Tab'; d.parts.forEach(p => (p.when || []).forEach(c => { if (c.is === 'tab' && c.value === was) c.value = n; })); return; }
    const p = d.parts[S.sel];
    if (e.target.dataset.if) { const v = e.target.value, i = v.indexOf(':'); Object.assign(p.when[+e.target.dataset.if], { is: v.slice(0, i), value: v.slice(i + 1) }); return; }
    if (e.target.id === 'times') { p.times = +e.target.value; e.target.nextElementSibling.textContent = `${p.times} times`; return; }
    if (e.target.id === 'every') { p.every = Math.round(1000 / e.target.value); e.target.nextElementSibling.textContent = `${e.target.value} a second`; return; }
    if (e.target.id === 'rate') { p.rep = +e.target.value; e.target.nextElementSibling.textContent = `${p.rep} a second`; return; }
    if (e.target.id !== 'pname') return;
    const n = S.layer ? 'l2' : 'l';
    if (t) p[n] = t; else delete p[n];
    const b = $(`.p[data-i="${S.sel}"]`);
    if (b) { b.innerHTML = face(d, eff(p)); ink(b); }
  });

  // ---------- fingers on the pad
  const at = {};
  // The trackpad's own fingers: one moves, two scroll, a tap clicks, tap and drag drags.
  // It is as fast as the page's own, for each computer, and three fingers slid sideways set that speed here too.
  let pointer = null;
  const pointing = () => { pointer = window.PortalControl && out && window.PortalControl.Trackpad(Object.fromEntries(['move', 'scroll', 'click', 'button', 'pace'].map(k => [k, (...a) => out[k] && out[k](...a)])), out.speed); };
  let fingers = 0, onceT;
  // The switch: the faces change in place, so the finger that holds it stays where it is. Letting go always returns.
  function shift(yes, once) {
    clearTimeout(onceT);
    S.layer = yes ? 1 : 0; S.once = yes && once ? 1 : 0;
    if (S.once) onceT = setTimeout(() => shift(0), 4000);
    const d = cur();
    root.querySelectorAll('#pad .p').forEach(el => { const o = d.parts[+el.dataset.i], p = eff(o); if (o.t === 'btn') { el.innerHTML = face(d, p); el.classList.toggle('none', !taught(p)); } if (o.t === 'shift') el.classList.toggle('dn', !!yes); ink(el); });
  }
  const pend = new Map();
  const does = (q, act_, down) => run(q.d, q.i, act_, down), tapAct = q => q.p.alt ? 'shifted' : 'steps';
  // What one tap does now: the first condition that is true, else the next in turn, else its steps.
  const isSo = (d, c) => c.is === 'tab' ? !!d.tabs && d.tabs[tabNow(d)] === c.value : c.is === 'program' && B.program(front.app) === B.program(c.value);
  function chosen(q) {
    const { p, o, d } = q, w = (p.when || []).findIndex(c => c.s.length && isSo(d, c));
    if (p.alt) return 'shifted';
    if (w >= 0) return 'when' + w;
    if (!p.turns || !p.turns.length) return 'steps';
    const at = o.at || 0;
    return at ? 'turn' + (at - 1) : 'steps';
  }
  const dots = i => { const el = $(`#pad .p[data-i="${i}"] .tn`), o = cur() && cur().parts[i]; if (el && o) [...el.children].forEach((e, j) => e.classList.toggle('on', j === (o.at || 0))); };
  // A number of times: this page counts, so it all ends when the page does, or at a second tap.
  const loops = new Map(), stopLoops = () => { loops.forEach(l => { l.stop = 1; }); loops.clear(); };
  async function tapped1(q) {
    const { p, o } = q;
    if (loops.has(o)) { loops.get(o).stop = 1; loops.delete(o); return; }
    const a = chosen(q);
    if (!(p.times > 1)) { does(q, a); return; }
    const me = {}, light = yes => { const el = $(`#pad .p[data-i="${q.i}"]`); if (el && cur() === q.d) { el.classList.toggle('dn', yes); ink(el); } };
    loops.set(o, me);
    for (let i = 0; i < p.times && !me.stop; i++) {
      if (!await does(q, a)) break;
      light(true);
      if (i < p.times - 1) await new Promise(y => setTimeout(y, p.every || 100));
    }
    if (loops.get(o) === me) loops.delete(o);
    light(false);
  }
  function press(q) {
    const { p, o } = q;
    if (p.latch) { o.on = !o.on; does(q, 'steps', !!o.on); return; }
    if (p.rep) { does(q, tapAct(q)); q.t = setTimeout(() => { q.t = setInterval(() => does(q, tapAct(q)), 1000 / rate(p)); }, 420); return; }
    if (!(p.hold && p.hold.length) && !(p.dbl && p.dbl.length)) { tapped1(q); return; }
    q.late = 1;
    if (p.hold && p.hold.length) q.t = setTimeout(() => { q.late = 0; does(q, 'onHold'); }, 380);
  }
  function lifted(q, real) {
    clearTimeout(q.t); clearInterval(q.t);
    if (!q.late || !real) return;
    if (!(q.p.dbl && q.p.dbl.length)) { tapped1(q); return; }
    if (pend.has(q.o)) { clearTimeout(pend.get(q.o)); pend.delete(q.o); does(q, 'onDouble'); } else pend.set(q.o, setTimeout(() => { pend.delete(q.o); tapped1(q); }, 260));
  }
  function openRing(q, e) {
    const r = $('#pad').getBoundingClientRect(), R = 122, m = document.createElement('div'), b = book(q.d);
    q.cx = clamp(e.clientX, r.left + R, r.right - R); q.cy = clamp(e.clientY, r.top + R, r.bottom - R);
    m.className = 'whl open'; m.style.cssText = `left:${q.cx - r.left}px;top:${q.cy - r.top}px`;
    m.innerHTML = spots(84).map(([x, y], i) => { const L = itemsOf(q.p)[i] || []; return `<span class="it ${L.length ? '' : 'no'}" style="--x:${x.toFixed(1)}px;--y:${y.toFixed(1)}px">${L.length ? inRing(b, L[0]) : ''}</span>`; }).join('');
    $('#pad').append(m); q.menu = m; q.pick = -1;
    // A quick tap right on a tool's picture is that tool; from the middle, or held, the finger slides to it.
    const k = q.el.querySelector('.rd').getBoundingClientRect(), x = e.clientX - k.x - k.width / 2, y = e.clientY - k.y - k.height / 2;
    q.el.classList.add('says');
    const nm = document.createElement('b'); nm.className = 'nm'; m.append(nm); q.says = i => { nm.textContent = i >= 0 && itemsOf(q.p)[i] && itemsOf(q.p)[i].length ? B.nameOf(b, itemsOf(q.p)[i][0]) || '' : ''; };
    q.tap = Math.hypot(x, y) < Math.min(k.width, k.height) * .17 ? -1 : (Math.round(Math.atan2(x, -y) / (Math.PI / 3)) + 6) % 6; q.since = Date.now(); q.says(q.tap); setTimeout(() => { if (q.pick < 0) q.says(-1); }, 350);
  }
  // A stick's keys stay down as long as it leans. One that must be allowed first goes the engine's way instead.
  function lean(q, u, v) {
    const p = q.o, want = [[v < -.35, 'up'], [v > .35, 'down'], [u < -.35, 'left'], [u > .35, 'right']].filter(z => z[0]).map(z => z[1]).filter(d => p[d] && p[d].length);
    const plain = d => q.d.id && !(p.ask && !p.allowed) && p[d].length === 1 && !/[: ]/.test(p[d][0]);
    const held = q.dirs || [];
    for (const d of held) if (!want.includes(d) && q.down[d]) { q.down[d].slice().reverse().forEach(k => out.key(k, false)); delete q.down[d]; }
    for (const d of want) if (!held.includes(d)) { if (plain(d)) { (q.down = q.down || {})[d] = B.engineKeys(p[d][0]); q.down[d].forEach(k => out.key(k, true)); } else { q.down = q.down || {}; does(q, d); } }
    q.dirs = want; q.down = q.down || {};
  }
  function roam(q) {
    const m = Math.hypot(q.u || 0, q.v || 0);
    if (m < .08) return;
    const k = 1 + 17 * m * m;
    out.move(q.u * k, q.v * k);
  }
  const turn = (q, d) => { q.n += d / .04; for (; q.n >= 1; q.n--) if (q.o.up && q.o.up.length) does(q, 'up'); for (; q.n <= -1; q.n++) if (q.o.down && q.o.down.length) does(q, 'down'); };
  // ---------- what is slid, scrubbed, turned or held
  // One finger between two hold keys holds both.
  const all4 = f => root.querySelectorAll('#pad .p').forEach(f), tell_ = () => { if (S.mode === 'use') all4(ink); };
  function holds(q, e) {
    const d = q.d;
    q.mods = [];
    all4(el => { const i = +el.dataset.i, p = d.parts[i], b = el.getBoundingClientRect(); if (p.t === 'mod' && e.clientX > b.left - 11 && e.clientX < b.right + 11 && e.clientY > b.top - 11 && e.clientY < b.bottom + 11) q.mods.push({ el, p, i }); });
    for (const m of q.mods) { m.el.classList.add('dn'); if (m.p.keys) B.engineKeys(m.p.keys).forEach(keyDown); else run(d, m.i, 'steps', true); }
    tell_();
  }
  function frees(q) {
    for (const m of q.mods || []) { if (m.p.keys) B.engineKeys(m.p.keys).reverse().forEach(keyUp); else run(q.d, m.i, 'steps', false); if (!Object.values(at).some(o => (o.mods || []).some(n => n.el === m.el))) m.el.classList.remove('dn'); }
    tell_();
  }
  // A part without a key: what is missing, and the way to give it one.
  function lacks(d, i, p) { toast(`${d.name} has no key for ${label(book(d), p) || 'this'}. Give it one there, then set it here.`, 'Set it', () => { begin(d); Object.assign(S, { sel: i, side: 'does', extra: false }); }); S.late = 1; ends(); }
  // One step of the computer's own volume is a twentieth of all of it.
  const loud = q => q.known && SOUNDS(q.p) ? .8 : 1;
  const plays = { loop: 1, half: 1, vol: 1, word: 1, scr: 1, ribbon: 1, tips: 1, pile: 1, cross: 1 };
  const middle = (q, e) => Math.atan2(e.clientY - q.b.top - q.b.height / 2, e.clientX - q.b.left - q.b.width / 2), round_ = a => Math.atan2(Math.sin(a), Math.cos(a));
  // The words over a finger that slides.
  function note(q, t) {
    let n = q.note;
    if (!t) { if (n) { n.remove(); q.note = null; } return; }
    if (!n) { n = q.note = document.createElement('span'); n.className = 'say2'; $('#pad').append(n); }
    n.textContent = t;
    const r = $('#pad').getBoundingClientRect(), w = n.offsetWidth / 2;
    n.style.left = clamp(q.b.left + q.b.width / 2, w + 8, innerWidth - w - 8) - r.left + 'px'; n.style.top = Math.max(q.b.top - 20, 24) - r.top + 'px';
  }
  function begins(q, e) {
    const { p, o, d } = q;
    q.play = 1; q.v0 = o.v || 0; q.none = o.v == null; q.m = 0; q.sum = 0; starts(q);
    if (p.t === 'btn') press2(q); else if (p.t === 'loop') q.a = o.a = middle(q, e);
    if (p.t === 'vol') q.tap = e.clientY > q.b.bottom - 32;
    if (p.t === 'scr') { o.m = 0; ink(q.el); }
    if (p.t === 'cross') leans(q, e);
    if (p.more && !p.abs && p.t !== 'tips') q.hold = setTimeout(() => { if (at[e.pointerId] === q && !q.moved) fanOpen(q); }, 260);
    if (/^(loop|half)$/.test(p.t) && !p.sec) note(q, label(book(d), p));
  }
  const press2 = q => { if (q.p.rep) press(q); };
  // It drags the computer's mouse, with a button and keys down as long as the finger slides; or it turns what is selected (the plug); or
  // it is steps to one side and to the other.
  function drags(q, dx, dy, d) {
    const { p } = q;
    if (p.plug) {
      const g = plugOf(q.d);
      if (!g) return;
      if (!q.hear) { if (!plugs[plugKey(g)]) { S.ask = { l: '3D handle', say: plugSay(g), note: g.note, plug: plugKey(g) }; S.askOf = q.d; S.late = 1; q.dead = 1; return; } q.hear = window.PadPlugs.carry(g, out, (f, ms) => setTimeout(f, ms)); q.hear({ handle: 'turn', axis: 'view', phase: 'start', by: 0 }); }
      q.sum -= d * 57.3; q.by = window.PadHandle.snap() ? Math.round(q.sum / 15) * 15 : q.sum;
      q.hear({ handle: 'turn', axis: 'view', phase: 'go', by: +q.by.toFixed(2) }); note(q, `${Math.round(q.by)}\u00b0`);
      return;
    }
    if (p.button) {
      if (!q.dragging) { q.dragging = (p.keys ? B.engineKeys(p.keys) : []).concat(!p.ask && p.left && p.left.length === 1 && !/[: ]/.test(p.left[0]) ? B.engineKeys(p.left[0]) : []); q.dragging.forEach(keyDown); out.button(p.button, true); }
      out.move(dx, dy);
    } else { turn(q, d); if (p.sec) { q.sum += d / .04; const n = Math.trunc(q.sum) * p.sec, t = `${n < 0 ? '\u2212' : '+'}${Math.abs(n) >= 60 ? Math.floor(Math.abs(n) / 60) + ':' + String(Math.round(Math.abs(n) % 60)).padStart(2, '0') : +Math.abs(n).toFixed(2) + ' s'}`; if (p.t === 'half') q.el.say = t; else note(q, t); } }
  }
  const undrags = (q, keep) => { if (q.hear) q.hear({ handle: 'turn', axis: 'view', phase: keep ? 'keep' : 'undo', by: q.by || 0 }); if (q.dragging) { out.button(q.p.button, false); q.dragging.reverse().forEach(keyUp); q.dragging = null; } };
  // One step at once, then again and again: near the middle two a second, at the edge fourteen. Another way begins anew.
  function rushes(q) {
    const a = Math.abs(q.u), b = Math.abs(q.v), m = Math.hypot(q.u, q.v), way = m < .3 ? '' : q.way && m > .3 && Math.abs(a - b) < .18 ? q.way : a > b ? q.u > 0 ? 'right' : 'left' : q.v > 0 ? 'down' : 'up';
    if (way === (q.way || '')) return;
    clearTimeout(q.t); q.way = way;
    if (!way || !(q.p[way] || []).length) return;
    q.ran = 1;
    // To the side a film jumps, and each quick repeat jumps further than the last: there a lean is one jump (padfilm.js says when).
    let many = /left|right/.test(way) && api.hands.calm ? api.hands.calm() : Infinity;
    const go = first => { does(q, way); if (--many < 1) return; q.t = setTimeout(go, Math.max(first === true ? 260 : 0, 480 - 410 * Math.min(1, Math.max(0, (Math.hypot(q.u, q.v) - .3) / .65)))); };
    go(true);
  }
  // A cross repeats, as an arrow key on a keyboard does.
  function leans(q, e) {
    const R = q.b.width / 2, u = (e.clientX - q.b.left - R) / R, v = (e.clientY - q.b.top - q.b.height / 2) / (q.b.height / 2), m = Math.max(1, Math.hypot(u, v)), way = Math.hypot(u, v) < .25 ? '' : Math.abs(u) > Math.abs(v) ? u > 0 ? 'right' : 'left' : v > 0 ? 'down' : 'up';
    q.el.u = way === 'left' || way === 'right' ? u / m : 0; q.el.v = way === 'up' || way === 'down' ? v / m : 0; ink(q.el);
    if (way === q.way) return;
    clearTimeout(q.t); clearInterval(q.t); q.way = way;
    if (!way || !(q.p[way] || []).length) return;
    does(q, way); q.t = setTimeout(() => { q.t = setInterval(() => does(q, way), 90); }, 350);
  }
  // What he set, said once the finger rests: two digits at once would be another number to the program.
  const tenth = q => { const i = Math.round(clamp(q.o.v == null ? 1 : q.o.v, .1, 1) * 10) - 1; if (i !== q.sent && (q.p.more[i] || { s: [] }).s.length) { q.sent = i; does(q, 'item' + i); } };
  // A ring, a ball or a dial with clicks turns by whole ones, each felt as one step. Without them it turns freely.
  const clicked = (q, k, d) => { const s = PP.clicksOf(q.p), n = PP.notch(q, k, s, d); if (s && n && navigator.vibrate) navigator.vibrate(10); return n; };
  // A slider with notches of its own stands on one of them: [where from, how far].
  const stepped = (q, v, d) => { const n = /^(bar|hbar|half)$/.test(q.p.t) && PP.made(q.p).n; return n > 1 ? [Math.round(v * n) / n, PP.notch(q, 'en', 1 / n, d, 1)] : [v, d]; };
  // A finger on a letter of an xyz ball: true when it pulls that letter. One without a job is only asked about when it is tapped.
  function letter(q, e) {
    const { p, el, b, d, o } = q, z = el.geo;
    if (PP.made(p).kind !== 'xyz') return false;
    const R = PP.roundR(z && z.nest, b.width, b.height), got = PP.pick(el.tips, e.clientX - b.left, e.clientY - b.top, R);
    if (!got) return false;
    const l = lettersOf(d, p).letters[got.ax], g = plugOf(d), n = 'XYZ'[got.ax];
    if (!l.keys && !l.plug) { q.dim = n; return false; }
    if (l.plug && !plugs[plugKey(g)]) { S.ask = { l: '3D handle', say: plugSay(g), note: g.note, plug: plugKey(g) }; S.askOf = d; S.late = 1; q.dead = 1; return true; }
    o.ax = got.ax; o.am = 0;
    q.pull = { ...got, l, n, R, sum: 0, all: 0, by: 0, hear: l.plug && window.PadPlugs.carry(g, out, (f, ms) => setTimeout(f, ms)), gain: l.plug && window.PadHandle.learned.start('move', performance.now()), space: wayOf(g || {}).view === 'own' ? { space: 'own' } : {} };
    spin();
    return true;
  }
  // As the arrow of the 3D handle: the same reach, the same steps while Snap is on, and it is kept when the finger lifts.
  const toPlug = (u, phase) => u.hear({ handle: 'move', axis: u.l.send, by: +(u.by * u.l.turn * u.l.sign).toFixed(4), phase, ...u.space, ...(u.gain < .5 ? { fine: true } : {}) }), sgn = n => n < 0 ? '\u2212' : '+';
  function pulls(q, mx, my) {
    const { o } = q, u = q.pull, [a, b] = u.dir, d = (mx * a + my * b) / Math.max(.35, Math.hypot(a, b));
    o.am += d;
    if (u.hear) {
      if (!u.on) { u.on = 1; toPlug(u, 'start'); }
      u.way = o.am * 50 / u.R * .9;
      const v = window.PadPlugs.ramp(u.way) * .03 * u.gain;
      u.by = window.PadHandle.snap() ? Math.round(v / .25) * .25 : v; toPlug(u, 'go');
      note(q, `${u.n} ${sgn(u.by)}${Math.abs(u.by).toFixed(u.gain < .5 ? 3 : 2)}`);
    } else {
      for (u.sum += d / 14; Math.abs(u.sum) >= 1;) { const s = Math.sign(u.sum); u.sum -= s; u.all += s; if (S.ask) break; does(q, 'item' + (2 * u.ax + (s < 0 ? 1 : 0))); }
      note(q, `${u.n} ${sgn(u.all)}${Math.abs(u.all)}`);
    }
    spin();
  }
  function pulled(q, up) {
    const u = q.pull;
    if (u.on) { toPlug(u, up ? 'keep' : 'undo'); if (up) window.PadHandle.learned.end('move', Math.abs(u.way), Math.sign(u.way), performance.now()); }
    note(q, ''); delete q.o.ax; delete q.o.am;
  }
  // What a ball holds down on the computer while it turns the view there.
  function grasp(q) { const { p, d } = q, g = plugOf(d); q.btn = p.button || (p.t === 'giz' && g && g.orbit ? g.orbit.button : 'right'); q.keys = p.keys ? B.engineKeys(p.keys) : []; q.keys.forEach(keyDown); out.button(q.btn, true);
    // What this ball turns in the far view, the handle may follow. A view upside down turns the other way about, until it is let go.
    q.eye = g && g.orbit && !q.keys.length && q.btn === g.orbit.button ? eyeAt(g) : null;
    if (q.eye) { q.per = g.orbit.per * 2 * Math.PI / 180; q.over = Math.cos(q.eye.pitch) < 0 ? -1 : 1; }
  }
  // With clicks the view there goes by just as many degrees as the ball here, where that is known (the plug's `orbit`).
  function rolls(q, mx, my) {
    const { o, p, b } = q, s = PP.clicksOf(p), x = clicked(q, 'ex', mx * .012), y = clicked(q, 'ey', my * .012), k = q.eye ? q.per : .012, u = s ? x / k : mx, v = s ? y / k : my;
    if (!x && !y) return;
    PP.rolled(x, y);
    if (PP.made(p).kind === 'dots') { const R = Math.min(b.width, b.height) * 1.4; o.rx = (o.rx || 0) + u / R; o.ry = (o.ry || 0) + v / R; }
    spin(); out.move(u * 2, v * 2);
    if (q.eye) { q.eye.yaw -= u * q.per * q.over; q.eye.pitch += v * q.per; turnHandles(); }
  }
  function goes(q, e, mx, my) {
    const { p, o, el } = q, far = Math.hypot(e.clientX - q.x, e.clientY - q.y);
    if (S.fan && S.fan.q === q) { fanAt(e.clientX, e.clientY); return; }
    if (q.dead) return;
    if (!q.moved) { if (far < (p.t === 'scr' || p.t === 'ribbon' || p.t === 'btn' ? 7 : 4)) return; q.moved = 1; if (p.t !== 'btn') clearTimeout(q.hold); mx = e.clientX - q.x; my = e.clientY - q.y; }
    if (p.t === 'loop') { const a = middle(q, e), t = clicked(q, 'er', round_(a - q.a)); q.a = a; if (!t) return; o.a += t; o.v = clamp(vOf(o) + t / 5, 0, 1); PP.spun(t); drags(q, t * 140, 0, t / 5); spin(); }
    if (p.t === 'half') {
      const R = Math.min(q.b.width, q.b.height) / 2, g = PP.halfG(R, { ...p, short: el.geo && el.geo.short }), now = o.v == null ? .5 : o.v;
      let dv;
      if (p.side === 'o' || p.len || p.turn) { const a = middle(q, e); dv = (/[rb]/.test(p.side) ? -1 : 1) * round_(a - (q.a == null ? Math.atan2(q.y - q.b.top - q.b.height / 2, q.x - q.b.left - q.b.width / 2) : q.a)) / g.A; q.a = a; } else dv = (p.side === 'l' || p.side === 'r' ? -my : mx) / (2 * g.rr * Math.sin(g.A / 2));
      const [from, by] = stepped(q, now, dv); o.v = clamp(from + by, 0, 1); if (by) drags(q, 0, -by * 260, by); timed(q);
    }
    if (p.t === 'vol' && !q.tap) { const v = vOf(o); o.off = 0; o.v = clamp(v - my / (q.b.height - 34), 0, 1); turn(q, (o.v - v) * loud(q)); }
    if (p.t === 'word') { const v = o.v == null ? .3 : o.v; o.v = clamp(v + mx / (q.b.width * 1.4), 0, 1); o.a = (o.a || 0) + mx; turn(q, (o.v - v) * .04 / (p.per || .04)); }
    if (p.t === 'scr') { o.m = (o.m || 0) + mx; if (/^Turn/.test(p.job) || p.t === 'ball') PP.rolled(mx * .014, my * .014); drags(q, mx * 1.6, my * 1.6, mx * .04 / (p.per || 14)); if (!p.sec && !p.plug) note(q, label(book(q.d), p)); if (/^Turn/.test(p.job)) spin(); }
    if (p.t === 'ribbon') o.v = clamp((o.v || 0) - mx / 78, 0, blends(p).length - 1);
    if (p.t === 'pile') { o.v = (o.v || 0) - my / 26; q.m += my / 26; const c = heldOf().includes('Ctrl') && p.right; for (; q.m >= 1; q.m--) does(q, c ? 'right' : 'up'); for (; q.m <= -1; q.m++) does(q, c ? 'left' : 'down'); }
    if (p.t === 'cross') leans(q, e);
    if (p.abs) { const w = q.b.width, there = p.t === 'bar' ? 1 - (e.clientY - q.b.top - 4) / (q.b.height - 32) : (e.clientX - q.b.left - 6) / (w - 12); if (o.v == null) o.v = there; else o.v = clamp(o.v + (p.t === 'bar' ? -my / (q.b.height - 32) : mx / (w - 12)), 0, 1); o.v = clamp(o.v, .1, 1); note(q, `${Math.round(o.v * 10) * 10}%`); clearTimeout(q.t); q.t = setTimeout(() => tenth(q), 320); }
    ink(el);
  }
  function stops(q, up, e) {
    const { p, o, el, d } = q, still_ = up && !q.moved;
    clearTimeout(q.hold); note(q, ''); el.say = '';
    if (p.t === 'cross' || p.abs) { clearTimeout(q.t); clearInterval(q.t); }
    undrags(q, up);
    if (S.fan && S.fan.q === q) { S.fan.q = null; if (up && S.fan.i >= 0) fanDo(S.fan.i); else if (q.moved || !up) act.nofan(); S.late = 1; } else {
      if (p.t === 'btn') { clearInterval(q.t); clearTimeout(q.t); if (still_ && !p.rep) { const back = p.mode && stateOf(d).mode === p.mode && (p.left || []).length; does(q, back ? 'left' : 'steps'); took_(q, back); } }
      if (p.t === 'scr' && still_) { if (p.s.length) does(q, 'steps'); took_(q); }
      if (p.t === 'vol' && q.tap && still_ && p.s.length) { does(q, 'steps'); o.off = o.off ? 0 : 1; }
      if (p.t === 'ribbon' && q.none && still_) { fanOpen(q); if (S.fan) S.fan.q = null; S.late = 1; }
      else if (p.t === 'ribbon' && q.none && !up) delete o.v;
      else if (p.t === 'ribbon') { const L = blends(p), was = Math.round(q.v0), x = (q.x - q.b.left) / q.b.width; o.v = clamp(Math.round((o.v || 0) + (still_ ? x > .62 ? 1 : x < .38 ? -1 : 0 : 0)), 0, L.length - 1); if (up && (q.none || o.v !== was)) does(q, 'item' + p.more.indexOf(L[o.v])); }
      if (p.t === 'pile') o.v = Math.round(o.v || 0);
      if (p.t === 'tips' && still_) { const i = clamp(Math.floor((q.x - q.b.left) / q.b.width * 5), 0, 4); o.pick = i; if (p.more[i].s.length) does(q, 'item' + i); else lacks(d, q.i, { l: p.more[i].l }); }
      if (p.abs && q.moved && up) tenth(q);
    }
    if (/^(half|vol|loop|word)$/.test(p.t)) rests(q);
    el.u = el.v = 0; el.classList.remove('dn'); ink(el);
  }
  // A tool he took is lit until he takes another; tapped again it gives back the one before. What opens a window or handles waits for
  // Done or Cancel, and until then Undo and Redo are those.
  function took_(q, back) { if (q.p.mode) { stateOf(q.d).mode = back ? q.p.left[0] : q.p.mode; tell_(); } }
  // Only when it really ran: the first time he may have to allow it.
  function opened(d, p, act = 'steps') {
    const st = stateOf(d), k = act.startsWith('item') && p.more && p.more[+act.slice(4)], now = act === 'steps' ? p.role ? '' : p.opens : k && k.opens ? p.opens || k.l : null;
    if (now == null || now === (st.busy || '')) return;
    st.busy = now;
    if (fingers) S.late = 1; else draw();
  }

  // ---------- a family: held for a moment a key shows its relatives, and the finger slides onto one
  function fanOpen(q) {
    const { p, b, el } = q, L = p.more, grid = L.some(i => i.at != null), W_ = innerWidth, H_ = innerHeight;
    if (q.dragging) return;
    const n = grid ? 5 : L.length > 5 ? 4 : L.length, cw = grid ? (Math.min(W_ - 12, 430) - 10) / 5 : Math.min(84, (W_ - 28) / n), ch = grid ? H_ < 440 ? 30 : 38 : 66, rows = grid ? 7 : Math.ceil(L.length / n), w = n * cw + 12, h = rows * ch + 12;
    const x = clamp(b.left + b.width / 2 - w / 2, 8, W_ - 8 - w), y = b.top - h - 12 > $('#pad').getBoundingClientRect().top - 4 ? b.top - h - 12 : Math.min(b.bottom + 12, H_ - h - 8);
    S.fan = { q, d: q.d, part: q.i, i: -1, box: [x, y, w, h], C: colorOf(q.d, { t: 'btn' }), at: L.map((k, i) => { const c = grid ? Math.floor(k.at / 7) : i % n, r_ = grid ? k.at % 7 : Math.floor(i / n); return [x + 6 + c * cw, y + 6 + r_ * ch, cw, ch]; }) };
    el.classList.remove('dn'); ink(el);
    if (navigator.vibrate) navigator.vibrate(10);
    const t = document.createElement('div');
    t.innerHTML = fanHtml(); $('#phone').append(...t.children);
  }
  const fanHtml = () => { const { d, part, box, at: at_, C, i: on_ } = S.fan, p = d.parts[part], b = root.host.getBoundingClientRect(), o = p; return `<button type="button" class="veil bare" data-act="nofan" aria-label="Close"></button><div class="fan" style="left:${box[0] - b.left}px;top:${box[1] - b.top}px;width:${box[2]}px;height:${box[3]}px;--c1:${C[0]};--c2:${C[2]}">${p.more.map((k, i) => `<button type="button" data-act="fan:${i}" class="${k.s.length ? '' : 'na'} ${i === on_ ? 'cur' : ''} ${(p.t === 'ribbon' ? o.v != null && blends(p)[Math.round(o.v)] === k : o.pick === i) ? 'now' : ''}" style="left:${at_[i][0] - box[0]}px;top:${at_[i][1] - box[1]}px;width:${at_[i][2]}px;height:${at_[i][3]}px">${k.ic ? ic(k.ic, 25) : ''}<span>${X(k.l || B.nameOf(book(d), k.s[0]))}</span></button>`).join('')}</div>`; };
  function fanAt(x, y) {
    const i = S.fan.at.findIndex(([a, b, w, h]) => x > a && x < a + w && y > b && y < b + h);
    if (i >= 0) S.fan.q.moved = 1;
    if (i === S.fan.i) return;
    S.fan.i = i; root.querySelectorAll('.fan button').forEach((e, j) => e.classList.toggle('cur', j === i));
  }
  function fanDo(i) {
    const { d: d0, part } = S.fan, d = cur() || d0, p = d.parts[part], k = p.more[i], st = stateOf(d);
    S.fan = null;
    if (!k) return;
    if (!k.s.length) { lacks(d, part, { l: k.l }); return; }
    run(d, part, 'item' + i);
    if (p.t === 'ribbon') p.v = blends(p).indexOf(k); else if (p.mode) { if (k.l === 'Next kind') { /* which one it is now only the program knows */ } else p.pick = i; st.mode = p.mode; }
  }

  root.addEventListener('pointerdown', e => {
    e.stopPropagation();
    if (building()) { bd.down(e); return; }
    const pad = $('#pad'), el = e.target.closest('#pad .p');
    if (S.mode === 'edit') {
      if (!el) { if (e.target.id === 'pad' && S.sel >= 0) { act.unsel(); draw(); } return; }
      const p = S.pad.parts[+el.dataset.i], b = el.getBoundingClientRect(), r = pad.getBoundingClientRect();
      el.setPointerCapture(e.pointerId);
      at[e.pointerId] = { el, p, i: +el.dataset.i, r, x: e.clientX, y: e.clientY, o: { ...p }, size: e.clientX > b.right - 26 && e.clientY > b.bottom - 26 };
      return;
    }
    if (!el || S.sheet || S.ask) return;
    if (!on.id) { bad(new Error('No computer of yours is reachable now.')); return; }
    const d = cur(), i = +el.dataset.i, o = d.parts[i], p = eff(o), b = el.getBoundingClientRect();
    const gc = e.target.closest('.gc');
    if (gc) { if (gc.dataset.gc === 'snap') { window.PadHandle.snap(!window.PadHandle.snap()); ink(el); } else { S.sheet = 'axes'; fingers ? S.late = 1 : draw(); } return; }
    fingers++; el.setPointerCapture(e.pointerId); api.light('down', e);
    const q = at[e.pointerId] = { el, o, p, d, i, b, x: e.clientX, y: e.clientY, use: 1, n: 0 };
    if (p.needs && !able(p)) { delete at[e.pointerId]; fingers--; api.light('up', e); lacks(d, i, p); return; }
    if (p.t === 'mod') { holds(q, e); return; }
    if (p.t !== 'shift' && (p.t !== 'giz' || PP.turns(p))) { el.classList.add('dn'); ink(el); }
    if (p.does) return;
    if ((p.t === 'brushes' || p.brush === 'key') && brushed()) { q.br = 1; window.PadBrushes.down(q, e); ink(el); return; }
    if (PP.turns(p)) { if (!letter(q, e) && !q.dim) grasp(q); return; }
    if (plays[p.t] || p.more) { begins(q, e); return; }
    if (p.t === 'touch' && pointer) { q.tp = 1; pointer.down(e.pointerId, e.clientX, e.clientY, Date.now()); return; }
    if (p.t === 'mb') out.button(p.button || 'left', true);
    if (p.t === 'btn') press(q);
    if (p.t === 'shift' && p.stay) shift(!S.layer);
    else if (p.t === 'shift') { q.since = Date.now(); q.was = S.once; shift(1); }
    if (p.t === 'ring') openRing(q, e);
    if (p.t === 'giz' && plugOf(d)) {
      const g = plugOf(d);
      if (!plugs[plugKey(g)] && e.target.closest('[data-g]')) { S.ask = { l: '3D handle', say: plugSay(g), note: g.note, plug: plugKey(g) }; S.askOf = d; S.late = 1; return; }
      window.PadHandle.down(q, e, canOf(g, p), window.PadPlugs.carry(g, out, (f, ms) => setTimeout(f, ms)), eyeOf(g), wayOf(g).view === 'own' ? 'own' : '');
      if (q.k === 'o') { el.classList.add('oh'); band(el, d, o); }
    }
    if (/^(bar|hbar)$/.test(p.t)) starts(q);
    if (p.mouse) q.t = setInterval(() => roam(q), 30);
    if (p.t === 'dial') q.a = Math.atan2(e.clientY - b.top - (b.height - 20) / 2, e.clientX - b.left - b.width / 2);
  });
  root.addEventListener('pointermove', e => {
    e.stopPropagation();
    if (building()) { bd.move(e); return; }
    const q = at[e.pointerId];
    if (!q) return;
    if (q.use) api.light('move', e);
    const { p, el, o } = q, dx = e.clientX - q.x, dy = e.clientY - q.y, mx = e.clientX - (q.lx == null ? q.x : q.lx), my = e.clientY - (q.ly == null ? q.y : q.ly);
    if (q.tp) { pointer.move(e.pointerId, e.clientX, e.clientY); return; }
    if (!q.use) {
      if (!q.moved && Math.hypot(dx, dy) < 6) return;
      if (!q.moved) { mark(); q.moved = 1; S.top = q.i; }
      const g = v => Math.round(v * 48) / 48, lo = p.code ? [.06, .08] : p.t === 'btn' || p.t === 'shift' ? [.14, .08] : p.t === 'bar' ? [.12, .2] : p.t === 'hbar' ? [.24, .1] : [.16, .16];
      if (q.size) {
        p.w = clamp(g(q.o.w + dx / q.r.width), lo[0], 1 - p.x); p.h = clamp(g(q.o.h + dy / q.r.height), lo[1], 1 - p.y);
        const wide = p.w * q.r.width, tall = p.h * q.r.height, t = p.t === 'bar' && wide > tall * 1.25 ? 'hbar' : p.t === 'hbar' && tall > wide * 1.25 ? 'bar' : p.t;
        if (t !== p.t) { p.t = t; el.className = `p ${t}`; el.innerHTML = face(S.pad, p); }
      } else { p.x = clamp(g(q.o.x + dx / q.r.width), 0, 1 - p.w); p.y = clamp(g(q.o.y + dy / q.r.height), 0, 1 - p.h) }
      inkAll();
      return;
    }
    q.lx = e.clientX; q.ly = e.clientY;
    if (p.t === 'mod' || p.does) return;
    if (q.br) { window.PadBrushes.move(q, e); return; }
    if (q.play) { goes(q, e, mx, my); return; }
    if (PP.turns(p)) {
      if (q.dead) return;
      if (q.pull) { if (q.pull.on || Math.hypot(dx, dy) >= 4) pulls(q, q.pull.on ? mx : dx, q.pull.on ? my : dy); return; }
      if (!q.btn) { if (Math.hypot(dx, dy) < 4) return; grasp(q); }
      rolls(q, mx, my); return;
    }
    if (p.t === 'bar' || p.t === 'hbar') { const [v, by] = stepped(q, vOf(o), p.t === 'bar' ? -my / (q.b.height - 32) : mx / (q.b.width - 12)); o.v = clamp(v + by, 0, 1); turn(q, (o.v - v) * loud(q)); if (q.time) { q.sum += (o.v - v) / .04; timed(q); } ink(el); tell(q.d); }
    if (p.t === 'dial') { const a = Math.atan2(e.clientY - q.b.top - (q.b.height - 20) / 2, e.clientX - q.b.left - q.b.width / 2), d = clicked(q, 'er', Math.atan2(Math.sin(a - q.a), Math.cos(a - q.a))); q.a = a; o.a = (o.a || 0) + d; o.v = clamp(vOf(o) + d / 6, 0, 1); turn(q, d / 6); ink(el); tell(q.d); }
    if (p.t === 'giz') window.PadHandle.move(q, e);
    if (p.t === 'ring') { const x = e.clientX - q.cx, y = e.clientY - q.cy, i = Math.hypot(x, y) < 38 ? -1 : (Math.round(Math.atan2(x, -y) / (Math.PI / 3)) + 6) % 6; if (i !== q.pick) { q.pick = i; q.says(i); [...q.menu.children].forEach((c, j) => c.classList.toggle('cur', j === i && !!(itemsOf(p)[i] || []).length)); } }
    if (p.t === 'stick') { const R = Math.min(q.b.width, q.b.height) / (p.rush ? 3.2 : 2), m = Math.max(1, Math.hypot(dx, dy) / R); q.u = el.u = dx / R / m; q.v = el.v = dy / R / m; ink(el); if (p.rush) rushes(q); else if (!p.mouse) lean(q, q.u, q.v); }
  });
  function lift(e) {
    if (building() && e.clientX != null) { bd.up(e); return; }
    const q = at[e.pointerId], up = e.type === 'pointerup';
    if (!q) return;
    delete at[e.pointerId];
    if (!q.use && !q.tp) {
      if (!q.moved && up) {
        if (S.layer && q.p.t !== 'btn') { draw(); return; }
        Object.assign(S, { sel: q.i, wedge: 0, extra: false, rec: null, plus: false, hint: '', side: 'does' });
        if (q.p.t === 'btn' && !q.p.code && !eff(q.p).s.length) act.rec(S.layer ? 's2' : 's');
      }
      draw();
      return;
    }
    fingers = Math.max(0, fingers - 1);
    if (e.clientX != null) api.light('up', e);
    if (q.tp) { if (up) pointer.up(e.pointerId, e.clientX, e.clientY, Date.now()); else pointer.cancel(); q.el.classList.remove('dn'); ink(q.el); } else {
      const { p, el } = q;
      if (p.t === 'mod') { frees(q); return ends(); }
      if (q.br) { window.PadBrushes.up(q, up); return ends(); }
      if (q.play) { stops(q, up, e); return ends(); }
      if (p.does) { if (up) { if (p.does === 'search') search(q.d); else if (p.does === 'snap') window.PadHandle.snap(!window.PadHandle.snap()); else { S.sheet = 'axes'; S.late = 1; } } el.classList.remove('dn'); ink(el); return ends(); }
      if (PP.turns(p)) { if (q.pull) pulled(q, up); if (q.btn) { out.button(q.btn, false); q.keys.reverse().forEach(keyUp); } else if (q.dim && up) lacks(q.d, q.i, { l: q.dim }); }
      else if (p.t === 'giz') { window.PadHandle.up(q, up); el.classList.remove('oh'); }
      if (p.t === 'btn') { lifted(q, up); if (up) took_(q); } else clearInterval(q.t);
      if (p.t === 'mb') out.button(p.button || 'left', false);
      if (p.rush) { clearTimeout(q.t); if (up && !q.way && !q.ran && !q.moved && p.s.length) does(q, 'steps'); } else if (p.t === 'stick' && !p.mouse) lean(q, 0, 0);
      if (p.t === 'shift' && p.stay) { /* it stays as it is */ }
      else if (p.t === 'shift') { if (up && !q.used && !q.was && Date.now() - q.since < 280) shift(1, 1); else shift(0); }
      else { for (const k in at) if (at[k].p && at[k].p.t === 'shift') at[k].used = 1; if (S.once && p.t === 'btn') shift(0); }
      if (q.menu) { q.menu.remove(); q.el.classList.remove('says'); if (q.pick < 0 && Date.now() - q.since < 350) q.pick = q.tap; if (up && (itemsOf(p)[q.pick] || []).length) does(q, 'item' + q.pick); }
      if (p.t === 'stick') { el.u = el.v = 0; }
      if (STYLE[p.t] === 'bars' || p.t === 'dial') rests(q);
      if (p.t !== 'shift') { el.classList.toggle('dn', !!q.o.on); ink(el); }
    }
    ends();
  }
  const ends = () => { if (!fingers && (S.late || S.toast)) { S.late = 0; draw(); } };
  root.addEventListener('pointerup', e => { e.stopPropagation(); lift(e); });
  root.addEventListener('pointercancel', lift);
  root.addEventListener('contextmenu', e => e.preventDefault());
  // Everything up, at once: a call, a locked screen, the page left.
  function drop() { if (pointer) pointer.cancel(); for (const k in at) lift({ pointerId: k, type: 'pointercancel' }); pend.forEach(clearTimeout); pend.clear(); if (S.mode === 'use' && S.layer) shift(0); }

  // ---------- in and out (live.js)
  const api = window.PadRoom = {
    left() {}, orb() {}, first: null,
    // controls.js: something about the pads is not as it was.
    changed() {}, became() {}, came() {},
    // controls.js: a pad begins to be changed where it stands, or that is over.
    editing() {}, light() {},
    // live.js: how loud the computer is, 0 to 1, and [where, how long] for the player of a pad; null when it did not say.
    volume: () => null, time: () => null,
    heard() { if (shown && S.mode === 'use' && S.run && !S.shut) { const d = cur(); if (d) { all4(el => { const p = d.parts[+el.dataset.i]; if (p && (SOUNDS(p) || p.job === 'Time') && !Object.values(at).some(q => q.el === el)) ink(el); }); tell(d); } } },
    show(computer, way, now) {
      if (on.id !== computer.id) apps = [];
      on = computer; out = way; front = now || { app: '', title: '' }; pointing();
      if (!shown) { shown = true; host.style.display = ''; if (S.mode !== 'edit') S.mode = 'use'; S.sheet = ''; S.ask = null; S.layer = 0; }
      if (seek && on.id !== seek.to) unseek();
      settle();
      draw(true);
      load().catch(bad);
      look4();
    },
    // A pad begins to run: `key` is its own, or 'auto'. null: none does.
    // `wait`: for so long its parts take no finger, because a second quick tap means something else.
    run(key, wait) {
      clearTimeout(waitT); S.wait = !!wait;
      if (wait) waitT = setTimeout(() => { S.wait = false; const p = $('#phone'); if (p) p.classList.remove('wait'); }, wait);
      if (S.run === key && !S.shut) return;
      drop(); letgo();
      Object.assign(S, { run: key, shut: false, layer: 0, ask: null, sheet: '' });
      if (key) look4();
      draw(true);
    },
    // It goes back into its place in the home: nothing stays held, nothing more is pressed.
    shut() { if (S.shut) return; unseek(); drop(); letgo(); S.shut = true; S.ask = null; S.sheet = ''; $('#phone').classList.add('shut'); draw(); },
    // His name for the pad that is changed is being typed (controls.js).
    typing(yes) { S.typing = yes; $('#phone').classList.toggle('typing', !!yes && building()); },
    // Its program is not open: the parts are there but dim and take no finger; controls.js says why.
    off(yes) { if (!!S.off === yes) return; S.off = yes; if (yes) { drop(); letgo(); } $('#phone').classList.toggle('off', yes); },
    // Another drawer lies over its place: it goes on running, unseen, and nothing of it is held.
    away(yes) { if (!!S.away === yes) return; S.away = yes; if (yes) { drop(); if (S.run) letgo(); } $('#phone').classList.toggle('away', yes); },
    // Where the running pad lies in the page, whether it lies wide, where its pages' names stand, and how far it has come: by z of its
    // size, moved by dx and dy, and a of it to be seen.
    seat(b, wide, tabs, z, dx, dy, a) {
      const st = $('#phone').style, as_ = [b.join(), tabs.join(), wide].join('|');
      st.setProperty('--z', z.toFixed(3)); st.setProperty('--dx', dx.toFixed(1) + 'px'); st.setProperty('--dy', dy.toFixed(1) + 'px'); st.setProperty('--a', a.toFixed(3));
      if (as_ === S.seat) return;
      S.seat = as_; S.seated = b;
      ['--x', '--y', '--w', '--h'].forEach((k, i) => st.setProperty(k, b[i].toFixed(1) + 'px')); ['--tx', '--ty', '--tw'].forEach((k, i) => st.setProperty(k, tabs[i].toFixed(1) + 'px'));
      if (building()) { S.wide = wide; draw(); } else if (S.wide !== wide) { S.wide = wide; if (S.mode === 'use' && S.run) { drop(); letgo(); draw(); } } else if (S.mode === 'use') inkAll();
    },
    // The app is going away or another screen comes: what is being changed is kept, nothing stays held.
    hide() { if (!shown) return; drop(); letgo(); if (S.mode === 'edit') act.done(); S.mode = 'use'; S.ask = null; S.toast = null; shown = false; host.style.display = 'none'; },
    rest() { if (!shown) return; drop(); letgo(); if (S.mode === 'edit' && S.pad.id) { const d = S.pad; store(copy(d)).then(r => { d.version = r.version; S.before = JSON.stringify(B.toPad(d)); }).catch(() => { /* it is still open here */ }); } },
    // Another program is in front. Never while he is changing a pad; that no finger is down, live.js sees to.
    front(now) {
      const was = cur(), other = front.app !== now.app || front.title !== now.title;
      if (S.run === 'auto' && S.mode === 'use' && B.match(all(), now.app, now.title) !== was) { drop(); letgo(); S.layer = 0; S.ask = null; front = now; draw(true); } else front = now;
      if (!shown) return;
      if (other) look4();
      api.changed();
    },
    shown: () => shown, face: pictured, toast,
    // A whole page of its own: the editor, or choosing a program or a layout.
    page: () => shown && S.mode !== 'use' && !building(),
    // The one that is changed now where it stands: whether in its small layout, and its new name.
    building: () => building() ? { small: bd.small() } : null, named(n) { mark(); S.pad.name = n; draw(); api.changed(); },
    busy: () => !!(S.ask || S.sheet), fingers: () => fingers, cur, best: follow, keyOf, front_: () => front, frontName: () => front.app ? frontName() : '', bad,
    colors: d => colorOf(d, {}), unknown: () => unknown, icon: iconOf_,
    // From the home: a new one, for the program in front or for one to be chosen; changing one; its name; its place.
    add(now) {
      if (!api.hub) { const a = front.app && !self() && !follow() && (now || !list.some(d => d.programs.some(p => B.program(p) === B.program(front.app)))) ? apps.find(a => a.front && a.site) || { id: B.program(front.app), name: frontName(), site: '' } : null; build({ name: a ? (a.site || a.name || a.id).slice(0, 40) : 'New pad', programs: a && !a.site ? [B.program(a.id)] : [], sites: a && a.site ? [a.site] : [], title: [], tabs: null, look: {}, parts: [] }); S.before = ''; look4(); return; }
      if (now && front.app && !self()) act.choose(); else act.add(); draw();
    },
    edit(d, small) { if (api.hub) { begin(d); draw(); } else build(d, small); },
    rename(d, name) { const e = { ...copy(d), name }; if (d.id) list = list.map(q => q === d ? e : q); else ready = ready.map(q => q === d ? e : q); api.changed(); return store(e).catch(x => { if (d.id) list = list.map(q => q === e ? d : q); settle(); bad(x); }); },
    move(d, to) { keep('portalPadOrder', order = B.moved(order, all().map(keyOf), keyOf(d), to)); api.changed(); },
    // One level up inside this room; false when there is none.
    up() {
      if (!shown) return false;
      if (unseek()) return true;
      if (S.ask) S.ask = null; else if (S.rec) act.norec(); else if (S.sheet) S.sheet = ''; else if (building()) { if (bd.back()) return true; act.done(); } else if (S.mode === 'add' || S.mode === 'shape') act.cancel();
      else if (S.mode === 'edit') { if (S.sel >= 0) act.unsel(); else if (S.plus) S.plus = false; else if (S.layer) act.layer(); else act.done(); } else return false;
      draw();
      return true;
    },
    resize() { if (!shown) return; inkAll(); if (building()) bd.aimed(); }, S, list: all,
    // For padbrush.js: the same places, signs and drawing; `draws` does a part's own steps and says that he draws now.
    hands: { root, cur, ink, sign: ic, on: () => on, redraw: () => { if (S.mode !== 'edit' && !fingers) draw(); else S.late = 1; }, draws: (d, i) => { stateOf(d).mode = 'q'; tell_(); run(d, i, 'steps'); } },
    // For the PC's own page (portal/windows/ui/hub.js), which sets `hub`.
    hub: null, draw, begin, pressed, remove: d => act.remove(d), apps: () => apps, cross, sign: d => sign(appOf(d), d.name),
    // A press on the controller that is being taught: a new part comes onto the canvas, a known one lights up.
    press(c) {
      const d = S.mode === 'edit' && S.pad;
      if (!d || !d.controller) return;
      const i = d.parts.findIndex(p => p.code === c.code), el = i >= 0 && $(`.p[data-i="${i}"]`);
      if (i >= 0) { if (el) { el.classList.toggle('dn', !!c.down); ink(el); } return; }
      if (!c.down) return;
      // One at a time: the one that is open is finished first.
      if (S.sel >= 0) { S.hint = `Close ${label('', d.parts[S.sel]) || (d.parts[S.sel].code ? hard(d, d.parts[S.sel]) : 'this one')} first, then press the next.`; draw(); return; }
      if (d.parts.length >= 48) { S.hint = 'There is room for 48 parts.'; draw(); return; }
      mark();
      const p = B.hardPart(c.code), over = (x, y) => d.parts.some(q => here(d, q) && x < q.x + q.w && x + p.w > q.x && y < q.y + q.h && y + p.h > q.y);
      if (S.rain || !(p.x || p.y) || over(p.x, p.y)) {
        const free = [];
        for (let y = .02; y + p.h <= 1; y += .04) for (let x = .02; x + p.w <= 1; x += .04) if (!over(x, y)) free.push([x, y]);
        [p.x, p.y] = free.length ? free[S.rain ? Math.floor(Math.random() * free.length) : 0] : [.5 - p.w / 2, .5 - p.h / 2];
      }
      d.parts.push(p);
      Object.assign(S, { fell: p.code, hint: '', plus: false, side: 'does', extra: false, sel: S.rain ? -1 : d.parts.length - 1 });
      draw();
    }
  };
  addEventListener('resize', () => api.resize());
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(inkAll);
})(typeof S === 'undefined' ? null : S);
