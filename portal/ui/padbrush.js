// ZBrush's brushes on its pad: the last five by their pictures, and all of them on a page of their own (CONTRACT.md 1.25, `brushes`).
// On the whole screen they are a row, and tapping one is drawing with it. In a small or a wide pad the Draw key wears the brush he has
// and, held, offers the same five. padroom.js gives the places and the fingers; the looks are the pad's own. An older computer does not
// know `brushes`: there the pad keeps its Draw and Brushes keys, and nothing is said. The row can also hold five he chose himself
// (the part's job is "My five"): then nothing in it moves, and a brush held there can be changed for another.
(function (root) {
  'use strict';

  // ---------- the rules, without a page
  const MOST = 40, ROW = 5, FIRST = ['standard', 'claybuildup', 'move', 'damstandard', 'hpolish'], plain = s => String(s).toLowerCase().replace(/[^a-z0-9]/g, '');
  const fresh = () => ({ known: false, all: [], now: null, rec: [], pins: null, going: null, next: null, was: null, owed: false, stuck: 0 });
  const ASKS = 12, waits = (s, id) => `ZBrush has not taken ${named(s, id).name.replace(/_/g, ' ')}. It may be waiting for an answer on the computer.`;
  // The five places: what he used last, filled up with the brushes most sculptors begin with. One that is gone from the computer leaves.
  function five(rec, all) {
    const have = new Map(all.map(b => [b.id, b])), L = (all.length ? rec.filter(b => have.has(b.id)).map(b => have.get(b.id)) : rec).slice(0, ROW), add = b => { if (b && L.length < ROW && !L.some(r => r.id === b.id)) L.push(b); };
    FIRST.forEach(n => add(all.find(b => plain(b.name) === n)));
    all.forEach(add);
    return L;
  }
  // One that is in the row stays where it is, so that the finger finds it again. Another comes first, and the oldest leaves.
  const used = (rec, b) => rec.some(r => r.id === b.id) ? rec : [b, ...rec].slice(0, ROW);
  const named = (s, id) => s.all.find(b => b.id === id) || s.rec.find(b => b.id === id) || { id, name: String(id).replace(/^.*[\\/]/, '').replace(/\.[^.]*$/, '') };
  // What is shown as his brush: the one on its way before the one that is there.
  const shown = s => s.next || s.going || s.now;
  // A tap. Says what to send now, or null: while one is on its way only the last of several taps waits behind it.
  function pick(s, id) {
    if (!s.going) s.was = { now: s.now, rec: s.rec };
    s.rec = used(s.rec, named(s, id));
    if (s.going) { s.next = id === s.going ? null : id; return null; }
    s.going = id; s.stuck = 0;
    return id;
  }
  // What the computer says. Gives back {send}: the one that waited; {error}: put back, and why.
  function heard(s, now, error) {
    const owed = s.owed;
    s.owed = false;
    // A brush that was not taken may still be: ZBrush asks something first. Until it says another one, each touch asks again, silently.
    if (!s.going && s.stuck) { if (!now) return {}; if (now !== s.now) s.stuck = 0; error = ''; }
    if (!s.going) { if (now) { s.now = now; s.rec = used(s.rec, named(s, now)); } return error ? { error } : {}; }
    if (!error && owed && now !== s.going) { if (now) s.was.now = now; return {}; }          // asked before the tap
    // It says the brush of before: then it did not take this one, though nothing went wrong.
    const held = !error && !!now && now !== s.going && now === s.was.now;
    if (held) error = waits(s, s.going);
    // ZBrush may give it another id, or none it can name: it took the brush all the same.
    if (!error) { s.now = now || s.going; s.was.now = s.now; if (!s.next) s.rec = used(s.rec, named(s, s.now)); }
    const send = s.next;
    s.going = send; s.next = null;
    if (send) return { send };
    if (error) { s.now = s.was.now; s.rec = s.was.rec; if (held || /did not answer|is busy/.test(error)) s.stuck = ASKS; }
    s.was = null;
    return error ? { error } : {};
  }
  // It never answered: what was there before stays.
  const gaveUp = s => { const t = waits(s, s.going); s.next = null; return { ...heard(s, null, 'ZBrush did not answer.'), error: t }; };
  function listed(s, all) { if (all && all.length) s.all = all; s.rec = five(s.rec, s.all); }
  // His own five: as they stood when he chose so, until he puts another in one's place. One that is there already changes places with it.
  function pinned(s, i, b) {
    if (!s.pins) { const L = five(s.rec, s.all); if (L.length < ROW) return L; s.pins = L; }
    if (b) { const j = s.pins.findIndex(p => p.id === b.id), L = s.pins.slice(); if (j >= 0) L[j] = L[i]; L[i] = b; s.pins = L; }
    return s.pins;
  }
  // Which pictures to ask for: none twice, at most 40 at once.
  function due(pics, ids) { const L = [...new Set(ids)].filter(id => !pics.has(id)), out = []; for (let i = 0; i < L.length; i += MOST) out.push(L.slice(i, i + MOST)); return out; }
  const find = (all, t) => { const q = plain(t); return q ? all.filter(b => plain(b.name).includes(q)) : all; };
  // A long name breaks where a word begins.
  const cut = n => String(n).replace(/_/g, ' ').replace(/([a-z0-9])([A-Z])/g, '$1\u200b$2');
  const rules = { fresh, five, used, pinned, pick, heard, gaveUp, listed, due, find, shown, cut, MOST };
  if (typeof module !== 'undefined' && module.exports) { module.exports = rules; return; }

  const room = root.PadRoom, H = room && room.hands, portal = root.portal;
  if (!H || typeof SC === 'undefined') return;

  // ---------- what is known of each computer
  let kept = {};
  try { kept = JSON.parse(localStorage.getItem('portalBrushes')) || {}; } catch (e) { /* they come again */ }
  const sets = {}, timers = {};
  const of = to => sets[to] || (sets[to] = { ...fresh(), known: !!kept[to], rec: kept[to] && kept[to].rec || [], now: kept[to] && kept[to].now || null, pins: kept[to] && kept[to].pins || null, pics: new Map(), img: new Map(), says: '' });
  const keep = to => { const s = of(to); kept[to] = { rec: s.rec, now: s.now, ...(s.pins ? { pins: s.pins } : {}) }; try { localStorage.setItem('portalBrushes', JSON.stringify(kept)); } catch (e) { /* for this run */ } };
  const here = () => H.on().id, mine = to => to === here(), hasThem = d => !!d && d.parts.some(p => p.brush);
  // What the row of this pad shows: the last five, or his own.
  const row = d => { const s = of(here()); return d && d.parts.some(p => p.t === 'brushes' && p.job === 'My five') ? (s.pins || pinned(s) && keep(here()), s.pins || pinned(s)) : s.rec; };
  const X = t => String(t).replace(/[&<>"']/g, m => `&#${m.charCodeAt(0)};`);

  // Pictures: asked for together, kept on the page, and asked again only when one never came.
  const wanted = new Map();
  let askT = 0;
  function need(to, ids) {
    const s = of(to);
    for (const id of ids) if (!s.pics.has(id)) { if (!wanted.has(to)) wanted.set(to, new Set()); wanted.get(to).add(id); }
    if (wanted.size && !askT) askT = setTimeout(() => {
      askT = 0;
      for (const [to, set] of wanted) for (const L of due(of(to).pics, [...set])) {
        const s = of(to);
        L.forEach(id => s.pics.set(id, undefined));
        const late = () => { const L_ = L.filter(id => s.pics.has(id) && s.pics.get(id) === undefined); L_.forEach(id => s.pics.delete(id)); return L_.length && mine(to); };
        portal.cmd('brush_pics', { to, ids: L }).then(() => setTimeout(() => { if (late()) { again(); watch(); } }, 15000), late);
      }
      wanted.clear();
    }, 50);
  }
  portal.on('brush_pic', m => {
    const s = of(m.to);
    s.pics.set(m.id, m.png ? 'data:image/png;base64,' + m.png : null);
    if (m.png) { const i = new Image(); i.onload = () => { if (mine(m.to)) again(); }; i.src = s.pics.get(m.id); s.img.set(m.id, i); } else if (mine(m.to)) again();
    if (mine(m.to) && box) box.querySelectorAll('[data-b]').forEach(e => { if (e.dataset.b === m.id) dress(e, s); });
  });

  // ---------- asking and choosing
  // Until a list came the pad keeps its old keys: a computer that cannot say its brushes, or cannot say them now, takes nothing away.
  const missed = new Set();
  function ask() {
    const to = here(), s = of(to);
    s.owed = true;
    portal.cmd('brushes', { to }).catch(() => { s.owed = false; missed.add(to); });
  }
  portal.on('brushes', m => {
    const s = of(m.to), grew = !s.known && !!(m.all && m.all.length);
    s.says = m.error || '';
    if (m.error) s.owed = false;
    if (grew) s.known = true;
    listed(s, m.all);
    if (s.known) keep(m.to);
    if (!mine(m.to)) return;
    if (grew) H.redraw();
    if (s.known) need(m.to, s.rec.map(b => b.id));
    again(); fill();
    if (m.error) tells(m.to, m.error);
  });
  // After a brush that was not taken: what he touches next on the pad asks which one ZBrush holds by now.
  let askedAt = 0;
  H.root.addEventListener('pointerdown', e => { const s = of(here()); if (!s.stuck || s.going || Date.now() - askedAt < 1500 || !hasThem(H.cur()) || !e.target.closest || !e.target.closest('#pad')) return; askedAt = Date.now(); s.stuck--; setTimeout(ask, 350); }, true);
  // A link that was gone when it was asked is asked again when that computer is back.
  const there = new Map();
  portal.on('devices', L => (Array.isArray(L) ? L : []).forEach(d => { const now = d.state === 'online', was = there.get(d.id); there.set(d.id, now); if (now && was === false && missed.delete(d.id) && mine(d.id)) { last = ''; look(); } }));
  // The same words are not said twice in a row, and not over a pad whose program is closed: that says so itself.
  let said = '', saidAt = 0;
  function tells(to, t) { if (!mine(to) || !hasThem(H.cur()) || room.S.off || t === said && Date.now() - saidAt < 9000) return; said = t; saidAt = Date.now(); room.toast(t); }
  function settle(to, r) {
    const s = of(to);
    clearTimeout(timers[to]);
    if (r.send) send(to, r.send);
    if (!s.going) keep(to);
    need(to, s.rec.map(b => b.id));
    if (mine(to)) { again(); mark(); }
    if (r.error) tells(to, r.error);
  }
  function send(to, id) {
    timers[to] = setTimeout(() => settle(to, gaveUp(of(to))), 15000);
    portal.cmd('brush_pick', { to, id }).catch(e => { const s = of(to); if (s.going === id) settle(to, heard(s, null, e && e.message || 'Joy Portal could not do that.')); });
  }
  portal.on('brush_now', m => settle(m.to, heard(of(m.to), m.now, m.error)));
  // Choosing a brush is drawing with it: the pad's own steps (its key for Draw) go along.
  function choose(d, i, id, place) {
    const to = here(), s = of(to), go = pick(s, id);
    if (place != null) pinned(s, place, named(s, id));
    if (navigator.vibrate) navigator.vibrate(6);
    H.draws(d, i);
    if (go) { clearTimeout(timers[to]); send(to, go); }
    need(to, [id]);
    again(); mark();
  }

  // ---------- drawing
  let runT = 0;
  const calm = matchMedia('(prefers-reduced-motion:reduce)');
  const again = () => H.root.querySelectorAll('#pad .p').forEach(e => { const p = partAt(e); if (p && (p.t === 'brushes' || p.brush === 'key')) H.ink(e); });
  const partAt = e => { const d = H.cur(); return d && d.parts[+e.dataset.i]; };
  // The picture, or the name while there is none.
  function picture(c, s, b, x, y, z, a) {
    const i = s.img.get(b.id);
    c.save(); c.globalAlpha *= a;
    if (i && i.complete && i.naturalWidth) { c.imageSmoothingQuality = 'high'; c.drawImage(i, x - z / 2, y - z / 2, z, z); } else {
      const L = cut(b.name).split(/[\u200b ]/).reduce((l, w) => { if (l.length && (l[l.length - 1] + w).length < 9) l[l.length - 1] += w; else l.push(w); return l; }, []).slice(0, 3);
      L.forEach((t, k) => T(c, t, x, y + (k - (L.length - 1) / 2) * 13, 11.5, '#fff', 'center', 1, z + 4));
    }
    c.restore();
  }
  // Lit: his brush, and he draws with it. An outline: his brush while another tool is taken. On its way: the light runs round it.
  function frame(c, P, g, way, draws, h) {
    if (draws) { halo(c, P, g, .9); c.fillStyle = g(way ? .12 : .2); c.fill(P); }
    c.lineWidth = draws ? 1.8 : 1.2; c.strokeStyle = draws ? g(way ? .4 : 1) : W1(.5); c.stroke(P);
    if (way) { c.save(); c.lineWidth = 2.4; c.lineCap = 'round'; c.strokeStyle = '#fff'; c.setLineDash([h * .7, h * 1.9]); c.lineDashOffset = calm.matches ? 0 : -performance.now() / 1000 * h * 2.6; c.stroke(P); c.restore(); }
  }
  // `el`: a part of the pad; its canvas is ready and the theme is set.
  function ink(c, p, w, h, C, mode, hot) {
    const s = of(here()), now = shown(s), way = !!s.going, draws = !mode || mode === 'q', g = gr(c, 0, 0, w, h, C),
    L = row(H.cur());
    need(here(), L.map(b => b.id).concat(now || []));
    if (p.brush === 'key') {
      const z = Math.min(w, h) - 8;
      if (way) frame(c, SH.squircle(3, 3, w - 6, h - 6), g, 1, true, z);
      if (now) picture(c, s, named(s, now), w / 2, h / 2, z * .76, 1);
    } else {
      const cw = w / 6;
      for (let i = 0; i < 6; i++) {
        const x = i * cw, z = Math.min(cw - 6, h - 4), P = SH.soft(x + (cw - z) / 2, (h - z) / 2, z, z), b = L[i], m = x + cw / 2;
        if (i < 5 && !b) continue;
        if (hot && p.at_ === i) { c.fillStyle = W1(.12); c.fill(P); }
        // His brush is none of the five: then it is behind All.
        if (i === 5) { if (now && !L.some(b => b.id === now)) frame(c, P, gr(c, x, 0, x + cw, h, C), way, draws, z); icon(c, 'brushes', m, h / 2 - 8, Math.min(24, z * .44), '#fff'); T(c, 'All', m, h / 2 + z * .26, 12.5, '#fff', 'center', 1); continue; }
        if (b.id === now) frame(c, P, gr(c, x, 0, x + cw, h, C), way, draws, z);
        picture(c, s, b, m, h / 2, z * .84, b.id === now ? 1 : .84);
      }
    }
    if (way && !runT && !calm.matches) runT = requestAnimationFrame(() => { runT = 0; if (of(here()).going) again(); });
  }

  // ---------- fingers on the row and on the key
  const placeOf = (q, x) => Math.max(0, Math.min(5, Math.floor((x - q.b.left) / q.b.width * 6)));
  function down(q, e) {
    const i = q.o.at_ = placeOf(q, e.clientX);
    if (q.o.brush === 'key') q.hold = setTimeout(() => openFan(q), 260);
    // A slow tap is a tap. Only his own five can be changed by holding, and that takes longer.
    else if (i < 5 && q.o.job === 'My five') q.hold = setTimeout(() => { if (!q.moved) { q.done = 1; openAll(q.d, q.i, i); } }, 520);
  }
  function move(q, e) {
    if (q.fan) { over(e.clientX, e.clientY); return; }
    if (q.moved || Math.hypot(e.clientX - q.x, e.clientY - q.y) <= 9) return;
    q.moved = 1; clearTimeout(q.hold);
    if (q.o.brush === 'key') { openFan(q); if (q.fan) over(e.clientX, e.clientY); } else { q.o.at_ = -1; H.ink(q.el); }
  }
  function up(q, real) {
    clearTimeout(q.hold);
    delete q.o.at_;
    q.el.classList.remove('dn'); H.ink(q.el);
    if (q.fan) { q.fan = 0; const i = fan ? fan.i : -1; if (real && i >= 0) takes(i); else if (q.slid || !real) close(); return; }
    if (!real || q.done) return;
    if (q.o.brush === 'key') { H.draws(q.d, q.i); return; }
    if (q.moved) return;
    const i = placeOf(q, q.x), b = row(q.d)[i];
    if (i > 4) openAll(q.d, q.i); else if (b) choose(q.d, q.i, b.id);
  }

  // ---------- what opens over the pad: the five of the key, and the page with all of them
  const sheet = document.createElement('div'), style = document.createElement('link');
  style.rel = 'stylesheet'; style.href = 'padbrush.css';
  sheet.id = 'brushes';
  H.root.append(style, sheet);
  let fan = null, box = null, seen = null, from = null, asked = '';
  function close() {
    if (seen) seen.disconnect();
    fan = box = seen = null; asked = ''; sheet.textContent = '';
  }
  const colored = d => { const C = room.colors(d); return `--c1:${C[0]};--c2:${C[C.length - 1]}`; };
  const face = (s, b) => { const p = s.pics.get(b.id); return p ? `<img src="${p}" alt="">` : p === null ? '<i class="bare"></i>' : '<i></i>'; };
  const dress = (e, s) => { const i = e.firstElementChild, t = document.createElement('div'); t.innerHTML = face(s, { id: e.dataset.b }); i.replaceWith(t.firstChild); };
  // The first of them stands nearest to the key, and All at the far end. Above the key, or beside it: never under the hand.
  function openFan(q) {
    const s = of(here()), L = row(q.d), b = q.b, n = L.length + 1, W = innerWidth, right = b.left + b.width / 2 > W / 2, above = b.top - 100 > 8, side = right ? b.left - 20 : W - b.right - 20, cw = Math.min(74, ((above ? W - 16 : side) - 12) / n), w = n * cw + 12, h = 88;
    const x = above ? Math.max(8, Math.min(W - 8 - w, b.left + b.width / 2 - w / 2)) : right ? b.left - 12 - w : b.right + 12, y = above ? b.top - h - 12 : Math.max(8, Math.min(innerHeight - h - 8, b.top + b.height / 2 - h / 2));
    if (!L.length || fan) return;
    close();
    const at = i => right ? n - 1 - i : i;
    from = { d: q.d, i: q.i, to: here(), L }; fan = { i: -1, x, y, w, h, cw, n, at, q }; q.fan = 1;
    q.el.classList.remove('dn'); H.ink(q.el);
    if (navigator.vibrate) navigator.vibrate(10);
    need(here(), L.map(b => b.id));
    sheet.innerHTML = `<button type="button" class="veil bare" aria-label="Close"></button><div class="fan br" style="left:${x}px;top:${y}px;width:${w}px;height:${h}px;${colored(q.d)}">${L.map((b, i) => `<button type="button" data-n="${i}" data-b="${X(b.id)}" class="${b.id === shown(s) ? 'now' : ''}" style="left:${6 + at(i) * cw}px;width:${cw}px">${face(s, b)}<span>${X(cut(b.name))}</span></button>`).join('')}<button type="button" data-n="${n - 1}" style="left:${6 + at(n - 1) * cw}px;width:${cw}px">${H.sign('brushes', 30)}<span>All</span></button></div>`;
    box = sheet.querySelector('.fan');
  }
  function over(x, y) {
    const f = fan, i = f && x > f.x + 6 && x < f.x + f.w - 6 && y > f.y - 6 && y < f.y + f.h + 6 ? f.at(Math.min(f.n - 1, Math.floor((x - f.x - 6) / f.cw))) : -1;
    if (!f || i === f.i) return;
    if (i >= 0) f.q.slid = 1;
    f.i = i; box.querySelectorAll('button').forEach((e, k) => e.classList.toggle('cur', k === i));
  }
  function takes(i) {
    const f = from, b = f.L[i];
    close();
    if (!b) openAll(f.d, f.i); else choose(f.d, f.i, b.id);
  }
  // All of them: as wide as the screen, from the pad's top down, so that the top of the page and Joybot stay free.
  // `place`: one of his own five, which the next one he taps takes over.
  function openAll(d, i, place) {
    close();
    const pad = H.root.querySelector('#pad').getBoundingClientRect(), to = here();
    from = { d, i, place, to, top: pad.top - 4, low: pad.height > innerHeight * .5 && innerHeight > 480 ? pad.bottom + 2 : 0, W: innerWidth, H: innerHeight };
    sheet.innerHTML = `<button type="button" class="veil bare" aria-label="Close"></button><section class="all" role="dialog" aria-label="All brushes" style="${colored(d)}"><label>${H.sign('find', 20)}<input type="search" placeholder="${place == null ? 'Find a brush' : 'Which brush goes here?'}" autocomplete="off" autocapitalize="off" spellcheck="false" aria-label="Find a brush"></label><button type="button" class="shut" aria-label="Close">${H.sign('close', 22)}</button><div class="many"></div></section>`;
    box = sheet.querySelector('.all');
    lies();
    box.querySelector('input').addEventListener('input', e => { asked = e.target.value; fill(); box.querySelector('.many').scrollTop = 0; });
    if (!of(to).all.length) { of(to).says = ''; ask(); }
    fill();
    const on = box.querySelector('.many .now'), m = box.querySelector('.many');
    if (on && on.offsetTop + on.offsetHeight > m.offsetTop + m.clientHeight) m.scrollTop = on.offsetTop - m.offsetTop - 2;
  }
  // While the keyboard is up the page ends above it.
  function lies() {
    const keys = innerHeight < from.H - 80, end = !keys && from.low || innerHeight - 58;
    box.style.cssText += `;left:6px;top:${from.top}px;width:${innerWidth - 12}px;height:${Math.max(100, end - from.top)}px`;
  }
  function fill() {
    const m = box && box.querySelector('.many');
    if (!m) return;
    const to = here(), s = of(to), L = find(s.all, asked), at = m.scrollTop;
    if (seen) seen.disconnect();
    m.innerHTML = L.length ? L.map(b => `<button type="button" data-b="${X(b.id)}">${face(s, b)}<span>${X(cut(b.name))}</span></button>`).join('') : `<p>${X(s.all.length ? 'No brush has that in its name.' : s.says || 'Asking ZBrush for its brushes\u2026')}</p>`;
    m.scrollTop = at;
    mark();
    watch();
  }
  // Only what is about to be seen is asked for.
  function watch() {
    const m = box && box.querySelector('.many'), to = here();
    if (!m) return;
    if (seen) seen.disconnect();
    seen = new IntersectionObserver(l => need(to, l.filter(e => e.isIntersecting).map(e => e.target.dataset.b)), { root: m, rootMargin: '220px 0px' });
    m.querySelectorAll('[data-b]').forEach(e => seen.observe(e));
  }
  const mark = () => { if (!box) return; const s = of(here()), now = shown(s); box.querySelectorAll('[data-b]').forEach(e => e.classList.toggle('now', e.dataset.b === now)); };
  // A tap counts when the finger lifts where it came down, as everywhere in the pads; a list that scrolls takes the finger for itself.
  let tapped = null;
  sheet.addEventListener('pointerdown', e => { e.stopPropagation(); const t = e.target.closest('button'); tapped = t && !e.button ? { t, id: e.pointerId, x: e.clientX, y: e.clientY } : null; });
  sheet.addEventListener('pointermove', e => e.stopPropagation());
  sheet.addEventListener('pointercancel', () => { tapped = null; });
  sheet.addEventListener('pointerup', e => { e.stopPropagation(); const q = tapped; tapped = null; if (q && q.id === e.pointerId && Math.hypot(e.clientX - q.x, e.clientY - q.y) < 14) tap(q.t); });
  sheet.addEventListener('click', e => { const t = !e.detail && e.target.closest('button'); if (t) tap(t); });       // from a keyboard
  function tap(b) {
    const f = from;
    if (f.to !== here()) { close(); return; }
    if (b.dataset.n) { takes(+b.dataset.n); return; }
    if (!b.dataset.b) { close(); return; }
    close(); choose(f.d, f.i, b.dataset.b, f.place);
  }

  // ---------- when to ask: the pad opens, or ZBrush comes to the front. Never on a clock.
  let last = '';
  function look() {
    const d = room.shown() && !room.page() && !room.S.shut && !room.S.away && !room.S.off ? room.cur() : null, yes = hasThem(d) && here();
    if ((!yes || from && from.to !== here()) && (box || fan)) close();
    const f = room.front_() || {}, now = yes ? here() + '|' + (root.PadBook.program(f.app) === 'zbrush' ? 1 : 0) : '';
    if (now === last) return;
    const grew = now && (now.endsWith('1') || !last.startsWith(here() + '|'));
    last = now;
    if (grew) ask();
  }
  for (const k of ['show', 'run', 'shut', 'off', 'away', 'hide', 'front']) { const was = room[k]; room[k] = function () { const r = was.apply(this, arguments); look(); return r; }; }
  const back = room.up;
  room.up = function () { if (box || fan) { close(); return true; } return back.apply(this, arguments); };
  // The phone is turned: closed. The keyboard comes or goes: it only grows shorter or longer.
  addEventListener('resize', () => { if (!box) return; if (fan || innerWidth !== from.W) close(); else lies(); });

  root.PadBrushes = { ...rules, knows: to => of(to).known, wears: to => !!shown(of(to)), ink, down, move, up, close };
})(typeof window === 'undefined' ? globalThis : window);
