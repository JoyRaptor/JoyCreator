// The home theater on its pad: the picture of the film that runs lies behind the keys and fades into the wallpaper, its title and its time
// stand above them, and its films are found by their posters, on the phone. Only for a computer that answers `film` (PADS.md, "Films");
// with an older one the pad is a remote like any other and nothing is said.
(function (root) {
  'use strict';

  // ---------- the rules, without a page
  const clock = ms => { const s = Math.max(0, Math.round(ms / 1000)), t = n => String(n).padStart(2, '0'), h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60; return h ? `${h}:${t(m)}:${t(s % 60)}` : `${m}:${t(s % 60)}`; };
  const left = ms => { const m = Math.max(1, Math.round(ms / 60000)), h = Math.floor(m / 60); return h ? `${h} h${m % 60 ? ` ${m % 60} min` : ''} left` : `${m} min left`; };
  // Where it is now: it goes on by itself between two words from the computer.
  const at = (f, now) => !f || !f.length ? 0 : Math.min(f.length, Math.max(0, f.at + (f.playing ? now - f.heard : 0)));
  const picture = n => /^[0-9a-f]{32}\.(jpg|png|webp)$/.test(n || '') ? '/preview/' + n : '';
  // A short press of the finger on the line is a place; so is where it is let go. The ends are easy to hit.
  const along = (x, l, w) => Math.min(1, Math.max(0, (x - l - 4) / Math.max(1, w - 8)));
  const unplayed = (m, name) => `${m.do === 'seek' ? 'The film stayed where it was.' : name ? `${name} did not start.` : 'It did not start.'} ${m.error || ''}`.trim();
  const rules = { clock, left, at, picture, along, unplayed };
  if (typeof module !== 'undefined' && module.exports) { module.exports = rules; return; }

  const room = root.PadRoom, H = room && room.hands, portal = root.portal, bg = document.getElementById('bg');
  if (!H || !portal || !bg) return;
  const X = t => String(t == null ? '' : t).replace(/[&<>"']/g, m => `&#${m.charCodeAt(0)};`), el = (c, h) => { const e = document.createElement('div'); e.className = c; if (h) e.innerHTML = h; return e; };

  const art = el('cine'), now_ = el('', ''), css = document.createElement('link');
  bg.after(art); css.rel = 'stylesheet'; css.href = 'padfilm.css'; now_.id = 'film'; H.root.append(css, now_);
  const light = document.createElement('style'); light.textContent = '#stage:has(>#padroom.hunting)>:not(#bg):not(#padroom),body:has(#padroom.hunting)>#scr{visibility:hidden!important}.cine{position:absolute;left:0;top:0;pointer-events:none;overflow:hidden}.cine i{position:absolute;inset:0;background:center 22%/cover no-repeat;opacity:0;transition:opacity .9s}.cine i.on{opacity:1}.cine:after{content:"";position:absolute;inset:0;z-index:1;background:linear-gradient(100deg,#05030c99,#05030c5c 45%,#05030c1a 80%)}'; document.head.append(light);

  const films = {}, knows = new Set(), refused = new Set();
  let picked_ = '', watched = '', drag = null, drawn = '', shownArt = null, seek = null, ticking = 0;
  const here = () => H.on().id, kodi = d => !!d && /^(kodi|jellyfin)/.test(root.PadBook.program(d.programs && d.programs[0]) || '');
  const open = () => room.shown() && !room.page() && !room.building() && !room.S.shut && !room.S.away && !room.S.off && kodi(room.cur());
  const film = () => films[here()];

  portal.on('film', m => {
    knows.add(m.to);
    films[m.to] = m.title ? { ...m, heard: Date.now() } : null;
    if (m.to === here()) look();
  });
  // It was asked and could not be done: said where he is now, and the line goes back to where the film really is.
  portal.on('film_failed', m => {
    if (m.to !== here() || !open()) return;
    room.toast(unplayed(m, picked_)); picked_ = '';
    if (m.do === 'seek') tell({ watch: true }).catch(() => 0);
  });
  // How often a lean to the side may repeat: once while a film runs, as often as he likes in the library, a few times where nobody knows.
  H.calm = () => !knows.has(here()) ? 4 : film() ? 1 : Infinity;
  const tell = (args) => portal.cmd('film', { to: here(), ...args });
  function watch(yes) {
    const to = yes ? here() : '';
    if (to === watched) return;
    if (watched) portal.cmd('film', { to: watched, watch: false }).catch(() => 0);
    watched = to;
    if (to && !refused.has(to)) tell({ watch: true }).catch(() => { refused.add(to); });
  }
  portal.on('devices', () => refused.clear());       // perhaps a newer one by now

  function look() {
    const yes = !!open(), f = yes && knows.has(here()) ? film() : null, b = room.S.seated;
    watch(yes);
    const full = b && b[1] < 110, tall = full && innerHeight > innerWidth, on = !!f && !!b;
    const was = H.root.host.classList.contains('film');
    H.root.host.classList.toggle('film', on && tall);
    if (was !== (on && tall)) room.resize();
    const key = yes && knows.has(here()) && b ? [f && f.title, f && f.sub, f && f.logo, f && f.playing, f && f.length, b.join(), tall, full, innerWidth].join('|') : '';
    if (key !== drawn && !drag) { drawn = key; draw(f, b, full, tall, !!key); }
    behind(f, b, full, tall);
    clearTimeout(ticking);
    if (on) { time(); ticking = setTimeout(look, 1000); }
  }
  function draw(f, b, full, tall, any) {
    now_.innerHTML = '';
    if (!any) return;
    const end = b[0] + b[2], top = full ? 11 : b[1] - 51, find = `<button type="button" class="find" data-f="find" aria-label="Find a film" style="top:${top}px;left:${(full ? innerWidth - (tall ? 112 : 158) : end - 46).toFixed(0)}px">${H.sign('find', 23)}</button>`;
    if (!f) { now_.innerHTML = find; return; }
    const line = f.length ? `<div class="line" role="slider" tabindex="0" aria-label="Along the film" aria-valuemin="0" aria-valuemax="${Math.round(f.length / 1000)}"><i></i><b></b></div>` : '', name = picture(f.logo) && tall ? `<img class="logo" alt="${X(f.title)}" src="${picture(f.logo)}">` : `<strong>${X(f.title)}</strong>`;
    const x = tall ? 20 : full ? 196 : b[0] + 158, w = tall ? innerWidth - 40 : (full ? innerWidth - 170 : end - 52) - x;
    now_.innerHTML = find + `<section class="${tall ? 'tall' : ''}" style="left:${x}px;top:${tall ? 78 : top + 1}px;width:${Math.max(60, w)}px">${tall ? `<div class="nm">${name}${f.sub ? `<span>${X(f.sub)}</span>` : ''}</div>` : name}${line}${tall && f.length ? '<p><span></span><span></span></p>' : ''}</section>`;
  }
  function time() {
    const f = film(), l = now_.querySelector('.line');
    if (!f || !l) return;
    const t = drag ? drag.v * f.length : at(f, Date.now()), v = t / f.length, p = now_.querySelectorAll('p span');
    l.style.setProperty('--v', v.toFixed(4)); l.setAttribute('aria-valuenow', Math.round(t / 1000)); l.setAttribute('aria-valuetext', clock(t)); l.classList.toggle('held', !!drag);
    l.querySelector('b').dataset.t = clock(t);
    if (p.length) { p[0].textContent = clock(t); p[1].textContent = left(f.length - t); }
  }
  // The picture: two layers, so that the next film comes through the one before. It fades to nothing before the thumb's keys begin.
  function behind(f, b, full, tall) {
    const u = f ? picture(f.wide) : '', z = !b ? '' : full ? [0, 0, innerWidth, tall ? Math.min(innerHeight * .52, innerWidth * 1.02) : innerHeight] : [b[0] < 20 ? 0 : b[0] - 4, b[1] - 56, b[0] < 20 && b[2] > innerWidth - 60 ? innerWidth : b[2] + 8, b[3] + 62];
    if (z && u) {
      const down = tall ? 'linear-gradient(#0009,#000 22%,#000d 46%,#0000)' : full ? 'linear-gradient(#000d,#000c 60%,#0006)' : 'linear-gradient(#0000,#000d 22%,#000b 62%,#0000)', side = tall ? 'linear-gradient(#000,#000)' : 'linear-gradient(90deg,#0005,#000e 35%,#000e 65%,#0005)';
      Object.assign(art.style, { left: z[0] + 'px', top: z[1] + 'px', width: z[2] + 'px', height: z[3] + 'px', webkitMaskImage: `${down},${side}`, maskImage: `${down},${side}`, webkitMaskComposite: 'source-in', maskComposite: 'intersect' });
    }
    if (u === shownArt) return;
    shownArt = u;
    const old = [...art.children];
    old.forEach(i => { i.classList.remove('on'); setTimeout(() => i.remove(), 950); });
    if (!u) return;
    const i = document.createElement('i'), im = new Image();
    im.onload = () => { if (shownArt !== u) return; i.style.backgroundImage = `url(${u})`; art.append(i); i.offsetWidth; i.classList.add('on'); };
    im.src = u;
  }

  for (const k of ['touchstart', 'touchend', 'pointerup', 'pointerdown', 'keydown']) now_.addEventListener(k, e => e.stopPropagation());
  // ---------- fingers on the line: the film goes there when he lets go
  const lineAt = e => { const r = now_.querySelector('.line').getBoundingClientRect(); return along(e.clientX, r.left, r.width); };
  const go = v => { const f = film(); f.at = v * f.length; f.heard = Date.now(); tell({ do: 'seek', at: Math.round(f.at) }).catch(e => room.toast(e.message)); };
  now_.addEventListener('pointerdown', e => { e.stopPropagation(); const l = e.target.closest('.line'); if (!l || !film()) return; l.setPointerCapture(e.pointerId); drag = { id: e.pointerId, v: lineAt(e) }; time(); });
  now_.addEventListener('pointermove', e => { e.stopPropagation(); if (drag && drag.id === e.pointerId) { drag.v = lineAt(e); time(); } });
  now_.addEventListener('pointerup', e => { e.stopPropagation(); if (!drag || drag.id !== e.pointerId) return; const v = drag.v; drag = null; if (film()) { go(v); time(); } });
  now_.addEventListener('pointercancel', () => { drag = null; time(); });
  now_.addEventListener('keydown', e => { const f = film(), d = { ArrowRight: 1, ArrowLeft: -1 }[e.key]; if (d && f && e.target.closest('.line')) { go(Math.min(1, Math.max(0, at(f, Date.now()) / f.length + d * 10000 / f.length))); time(); } });
  now_.addEventListener('click', e => { if (e.target.closest('[data-f="find"]')) finder(); });

  // ---------- finding a film: the words on the phone's own keyboard, the posters as they come, one tap plays it there
  function shut() { if (!seek) return false; clearTimeout(seek.t); seek.e.remove(); seek = null; H.root.host.classList.remove('hunting'); room.seeking = false; root.dispatchEvent(new Event('kn-note')); return true; }
  function finder() {
    shut();
    const to = here(), e = el('hunt', `<button type="button" data-f="shut" aria-label="Back">${H.sign('back', 23)}</button><label>${H.sign('find', 21)}<input type="search" enterkeyhint="search" placeholder="Find a film or a show" autocomplete="off" autocapitalize="off" spellcheck="false" aria-label="Find a film or a show"></label><div class="found" role="list"></div>`);
    H.root.append(e); H.root.host.classList.add('hunting'); room.seeking = true; root.dispatchEvent(new Event('kn-note')); seek = { e, to, t: 0, words: null };
    const box = e.querySelector('input'), ask = () => { const w = box.value.trim(); if (!seek || w === seek.words) return; seek.words = w; portal.cmd('film_find', { to, words: root.PadBook.short(w) }).catch(x => { if (seek && seek.words === w) say(x.message); }); };
    for (const k of ['pointerdown', 'pointermove', 'pointerup', 'touchstart', 'touchend', 'keydown', 'keyup', 'beforeinput', 'input', 'paste']) e.addEventListener(k, x => x.stopPropagation());
    box.addEventListener('input', () => { clearTimeout(seek.t); seek.t = setTimeout(ask, 220); });
    box.addEventListener('keydown', x => { if (x.key === 'Enter') { clearTimeout(seek.t); ask(); box.blur(); } });
    e.addEventListener('click', x => {
      const b = x.target.closest('button');
      if (!b) return;
      if (b.dataset.f) { shut(); return; }
      picked_ = (b.querySelector('b') || b).textContent.trim(); portal.cmd('film', { to, do: 'play', id: b.dataset.id }).then(() => shut(), y => say(y.message));
    });
    box.focus(); ask();                                       // without words: what was added last
  }
  const say = t => { const m = seek && seek.e.querySelector('.found'); if (m) m.innerHTML = `<p>${X(t)}</p>`; };
  portal.on('film_find', m => {
    if (!seek || m.to !== seek.to || m.words !== seek.words) return;
    if (m.error) { say(m.error); return; }
    const L = m.items || [];
    if (!L.length) { say(seek.words ? 'Nothing there has that in its name.' : 'There are no films in its library yet.'); return; }
    seek.e.querySelector('.found').innerHTML = L.map(i => `<button type="button" role="listitem" data-id="${X(i.id)}"><span class="post">${H.sign('film', 30)}${picture(i.art) ? `<img src="${picture(i.art)}" alt="" loading="lazy">` : ''}</span><b>${X(i.name)}</b>${i.sub ? `<small>${X(i.sub)}</small>` : ''}</button>`).join('');
  });

  for (const k of ['show', 'run', 'shut', 'off', 'away', 'hide', 'front', 'seat', 'page']) if (k !== 'page') { const was = room[k]; room[k] = function () { const r = was.apply(this, arguments); if (k !== 'seat') { if (!open()) shut(); look(); } else if (open() && !drag) look(); return r; }; }
  const back = room.up; room.up = function () { return shut() || back.apply(this, arguments); };
  root.PadFilm = rules;
})(typeof window === 'undefined' ? globalThis : window);
