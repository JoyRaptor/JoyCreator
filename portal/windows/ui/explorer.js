// The Files page of the PC and of the phone: the files, drawn as pictures, and everything one does with them (CONTRACT
// of the engine: tasks/jobs/FILES-1_file_explorer.md). The phone's page (portal/ui/home.js) starts it with `touch`: then it
// works by finger, the tree is a drawer while the phone is upright, and his other devices stand above the files. The engine decides what may be shown and what a copy, a move or a step
// back does; this file only shows it and asks. app.js mounts it in the Files page once `files_home` answers; without
// that answer the page stays as it was. Shape says what a file is, color says which device has it.
(function (root) {
  'use strict';
  const X = t => String(t == null ? '' : t).replace(/[&<>"']/g, m => `&#${m.charCodeAt(0)};`);
  const clamp = (v, a, b) => Math.max(a, Math.min(b, v));

  // ---------- plain rules, tested in portal/ui-test/explorer.test.js
  const NAMES = {
    print: '3D print', model: '3D model', sculpt: 'ZBrush', monkey: 'Blender', game: 'Game project', cut: 'Film project', layers: 'Drawing', sprites: 'Sprite sheet', avatar: 'Avatar', title: 'Text look', visual: 'Visualizer', look: 'Look', palette: 'Palette', brush: 'Brush', plugin: 'Pack or plugin', picture: 'Picture', vector: 'Vector', video: 'Film', subs: 'Subtitles', music: 'Song', song: 'Music project', piano: 'MIDI', text: 'Note', page: 'Document', pdf: 'PDF', book: 'Book or comic', letters: 'Font', board: 'Board', table: 'Table', slides: 'Slides', mail: 'Mail', person: 'Contact', day: 'Calendar', torrent: 'Torrent', link: 'Link', key: 'Key or passwords', data: 'Database', disc: 'Disc or backup', packed: 'Packed', program: 'Program', code: 'Code', half: 'Still coming', folder: 'Folder', several: 'Several kinds', other: 'Anything else'
  };
  const cut = p => String(p).replace(/[\\/]+$/, ''), same = (a, b) => cut(a).toLowerCase() === cut(b).toLowerCase();
  const up = p => cut(p).replace(/[\\/][^\\/]*$/, ''), last = p => cut(p).split(/[\\/]/).pop();
  const within = (p, dir) => same(p, dir) || cut(p).toLowerCase().startsWith(cut(dir).toLowerCase() + '\\') || cut(p).toLowerCase().startsWith(cut(dir).toLowerCase() + '/');
  // The disk a path lies on: a letter, or a computer and its shared folder.
  // On Android the phone's own storage and a card are two disks.
  const disk = p => (/^(?:[a-z]:|[\\/]{2}[^\\/]+[\\/][^\\/]+|\/storage\/(?:emulated\/\d+|[^/]+))/i.exec(p) || [''])[0].toLowerCase();
  // A name in a folder, with the slash of the device it is on.
  const join = (dir, name) => cut(dir) + (/^[a-z]:|\\/i.test(dir) ? '\\' : '/') + name;
  // A thing on another device carries that device's id in `dev`; one that is here has none. So the same path on two devices is two things.
  const key = f => f.dev ? `${f.dev}|${f.path}` : f.path, loc = f => f.dev ? { device: f.dev, path: f.path } : f.path, bare = q => q && q.path != null ? q.path : q;
  // Windows' own rules: on one disk it moves, onto another it copies; Ctrl copies, Shift moves, Alt makes a shortcut.
  const how = (from, dir, k = {}) => k.altKey || (k.ctrlKey && k.shiftKey) ? 'link' : k.ctrlKey ? 'copy' : k.shiftKey ? 'move' : from.every(p => disk(p) === disk(dir)) ? 'move' : 'copy';
  // Whether letting go there would do anything at all: not into itself, not to where all of it is already.
  const sense = (from, dir, way) => from.length > 0 && !from.some(p => within(dir, p)) && !(way === 'move' && from.every(p => same(up(p), dir)));
  // A name without its ending, as it is shown and as it is renamed. A folder, and a file nobody knows, keep the whole name.
  const parts = f => { const m = !f.dir && f.kind !== 'other' && /^(.+?)((?:\.(?:joybrush|joycut|avatar|character|sprite|title|tar))?\.[a-z0-9_]{1,14})$/i.exec(f.name); return m ? [m[1], m[2]] : [f.name, '']; };
  const size = n => n < 1000 ? `${n} bytes` : n < 1e6 ? `${Math.max(1, Math.round(n / 1e3))} KB` : n < 1e9 ? `${(n / 1e6).toFixed(n < 1e7 ? 1 : 0)} MB` : `${(n / 1e9).toFixed(1)} GB`;
  const DAYS = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'], MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
  function when(at, now) {
    const s = (now - at) / 1000, a = new Date(at), b = new Date(now), days = Math.round((new Date(b).setHours(0, 0, 0, 0) - new Date(a).setHours(0, 0, 0, 0)) / 864e5);
    return s < 60 ? 'just now' : s < 3600 ? `${Math.floor(s / 60)} min ago` : days <= 0 ? 'today' : days === 1 ? 'yesterday' : days < 7 ? DAYS[a.getDay()] : `${MONTHS[a.getMonth()]} ${a.getDate()}${a.getFullYear() === b.getFullYear() ? '' : `, ${a.getFullYear()}`}`;
  }
  const length = ms => { const s = Math.round(ms / 1000), h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60, t = String(s % 60).padStart(2, '0'); return h ? `${h}:${String(m).padStart(2, '0')}:${t}` : `${m}:${t}`; };
  // How wide a file stands beside others: its own shape where it is known, within reason.
  const shape = f => clamp(f.ratio || (f.kind === 'video' ? 1.78 : plain(f) ? .8 : 1), .5, 2.6);
  // Files that Windows has hardly ever a picture of: only their sign stands there, and that needs less height.
  const plain = f => !f.ratio && !/^(picture|vector|video|layers|pdf|sprites|title|visual|avatar|cut|slides|book|model|print|sculpt|monkey|music)$/.test(f.kind);
  // Rows that run from edge to edge, everything in its own shape: [{h, w: [widths], n: first index}].
  function rows(shapes, W, H, gap) {
    const out = []; let from = 0, sum = 0;
    const tall = (n, s) => (W - gap * (n - 1)) / s;
    const put = (to, end) => { if (to <= from) return; const h = Math.min(tall(to - from, sum), H * (end ? 1 : 1.7)); out.push({ n: from, h, w: shapes.slice(from, to).map(r => h * r) }); from = to; sum = 0; };
    shapes.forEach((r, i) => {
      const n = i - from;
      if (n && tall(n + 1, sum + r) < H && Math.abs(tall(n, sum) - H) < Math.abs(tall(n + 1, sum + r) - H)) put(i);
      sum += r; if (tall(i - from + 1, sum) <= H) put(i + 1);
    });
    put(shapes.length, true);
    return out;
  }
  // What a finished job says. Nothing that went wrong is left out, and nothing is promised that the engine did not say.
  function ended(j) {
    const n = j.count || 0, to = last(bare(j.to)), one = j.first || 'It', bad = (j.failed || []).length, both = (j.kept_both || []).length;
    const why = bad ? (j.failed[0].why || '').replace(/\.?$/, '.') : '';
    if (!n) return j.state === 'stopped' ? 'Stopped. Nothing was changed.' : why || 'That did not work.';
    const what = j.what === 'link' ? n > 1 ? `${n} shortcuts are` : `A shortcut to ${one} is` : n > 1 ? `${n} are` : `${one} is`;
    return `${j.state === 'stopped' ? 'Stopped. ' : ''}${what} ${j.what === 'copy' ? 'also ' : ''}in ${to}${j.on ? ` on ${j.on}` : ''} now.${both ? both > 1 ? ` ${both} names were taken, so both are kept.` : ' That name was taken, so both are kept.' : ''}${bad ? ` ${bad > 1 ? `${bad} did` : 'One did'} not go: ${why}` : ''}`;
  }
  // What taking a finished job back will do, and what it did.
  function undoes(j, first) {
    const n = j.count || 0, one = first || 'It';
    return j.what === 'copy' ? n > 1 ? { did: `The ${n} copies are removed.` } : { did: `The copy of ${one} is removed.` } : j.what === 'move' ? { did: n > 1 ? `${n} are back where they were.` : `${one} is back where it was.` } : {};
  }
  // May these go into a folder of the device whose `can` is `there`? `here` is what this device can.
  const may = (l, there, here, way) => l.length > 0 && l.every(f => !f.dev) && (there || []).includes('copy') && (way !== 'move' || ['move', 'bin'].every(w => (here || []).includes(w)));
  // May these, of one other device whose `can` is `there`, come into a folder of this one?
  const brings = (l, here, there, way) => l.length > 0 && !!l[0].dev && l.every(f => f.dev === l[0].dev) && (here || []).includes('fetch') && (there || []).includes(way === 'move' ? 'move_out' : 'copy_out');
  // A name with no room gives up its middle, never the part that tells it from its neighbours: its end, or the last long number in it
  // (the time of a screenshot, after which the name of the app comes, the same on all). `wide` is how wide one letter is.
  function middle(name, room, wide) {
    if (!name) return '';   // one tile without a name must never stop the list
    const l = [...name], w = q => q.reduce((n, c) => n + wide(c), 0); if (w(l) <= room) return name;
    const m = [...name.matchAll(/\d{4,}/g)].pop(), from = m ? [...name.slice(0, m.index)].length : 0, till = from + (m ? m[0].length : 0), key = from >= 4, put = (h, t, e) => [...l.slice(0, h), '…', ...l.slice(e - t, e), ...(e < l.length ? ['…'] : [])];
    const end = key && w(put(4, l.length - from, l.length)) > room ? till : l.length, want = key ? end - from : Infinity, n = room * l.length / w(l), least = n < 9 ? 0 : Math.min(4, Math.floor(n / 5)); let h = key ? 0 : 1, t = 1;
    for (;;) { const back = t < want && (key ? h >= least : t <= h), q = back ? [h, t + 1] : [h + 1, t]; if (q[0] + q[1] >= end || w(put(...q, end)) > room) return put(h, t, end).join(''); [h, t] = q; }
  }
  // May these go to another app? Files only, of one other device at most, and where each of them says so.
  const shares = (l, cans) => { const far = [...new Set(l.map(f => f.dev).filter(Boolean))]; return l.length > 0 && l.every(f => !f.dir) && far.length < 2 && ['here', ...far].every(d => (cans[d] || []).includes('share')); };
  // What he gathered from several places, by the device it lies on; and what of it does not lie in that folder already.
  const groups = l => { const m = new Map(); for (const f of l) { const d = f.dev || 'here'; m.has(d) ? m.get(d).push(f) : m.set(d, [f]); } return [...m.values()]; };
  const absent = (l, dir, at) => l.filter(f => (f.dev || 'here') !== at || !same(up(f.path), dir));
  // A whole folder that came in at once would bury what is his own among the newest: it stands there as one thing with its number.
  function bunched(l) {
    const by = new Map(), at = new Map(), gone = new Set(); for (const f of l) { const d = `${f.dev || ''}|${up(f.path).toLowerCase()}`; by.has(d) ? by.get(d).push(f) : by.set(d, [f]); }
    for (const [d, q] of by) for (let i = 0; i < q.length;) { let n = i + 1; while (n < q.length && Math.abs(q[n - 1].at - q[n].at) <= 6e4) n++; if (n - i >= 12) { const some = q.slice(i, n); some.forEach(f => gone.add(f)); at.set(some[0], { bunch: true, path: `bunch|${d}|${i}`, go: up(some[0].path), name: last(up(some[0].path)), kind: 'folder', ratio: 1.35, count: n - i, size: n - i, at: some[0].at, newest: some.slice(0, 3) }); } i = n; }
    return l.flatMap(f => at.has(f) ? [at.get(f)] : gone.has(f) ? [] : [f]);
  }
  // A device's name breaks only where a word ends; one long word is set narrower until it fits in `w`.
  function worded(name, w) {
    const l = String(name).split(/(?<=[-_ ])|(?<=[a-z])(?=[A-Z])/), long = Math.max(...l.map(p => [...p].reduce((n, c) => n + (/[A-Z0-9]/.test(c) ? 9.6 : 7.4), 0)));
    return { l, stretch: long <= w ? 0 : Math.max(62, Math.floor(100 * w / long)) };
  }
  // Several jobs that were one deed of his: one line, one step back.
  const joined = l => ({ ...l[0], state: l.some(d => d.state === 'stopped') ? 'stopped' : l.some(d => d.state === 'done') ? 'done' : 'failed', count: l.reduce((n, d) => n + (d.count || 0), 0), failed: l.flatMap(d => d.failed || []), kept_both: l.flatMap(d => d.kept_both || []), undo: (u => u.length > 1 ? u : u[0])(l.map(d => d.undo).filter(Boolean)), cuts: l.flatMap(d => d.cuts || (d.again ? [{ id: d.again, undo: d.undo, job: d.job }] : [])) });
  // The steps back that are left when these cut jobs are carried on: theirs are dead, the new jobs bring their own.
  const kept = (undo, cuts) => [].concat(undo || []).filter(u => !cuts.some(c => c.undo === u));
  // No to carrying on, for now only: it may be asked again.
  // A device that only does not answer at this moment: its way changes, or it wakes. What is shown of it stays, and it is asked again.
  const soon = why => /cannot be reached right now|does not answer|is busy/.test(why || '');
  const later = why => /cannot be reached right now|still under way/.test(why || '');
  // What lies in Recently deleted goes by itself: when.
  const left = (until, now) => { const n = Math.ceil((until - now) / 864e5); return n < 1 ? 'goes today' : n === 1 ? '1 day left' : `${n} days left`; };
  // A copy or move that the closing of the app cut off.
  function cutoff(u, on) {
    const n = u.count || 1, what = n > 1 ? `${u.first} and ${n - 1} more` : u.first;
    return `${what} ${u.count > 1 ? 'were' : 'was'} cut off on the way to ${last(bare(u.to))}${on ? ` on ${on}` : ''}.${u.undo ? '' : ' Nothing was changed.'}`;
  }
  // Nothing was shared, and why.
  const unshared = d => { const q = (d.failed || [])[0] || {}, name = last(q.path || ''), why = (q.why || '').replace(/\.?$/, ''); return !why || /^Not everything arrived/.test(why) ? 'Not everything arrived, so nothing was shared.' : `Nothing was shared. ${name && !later(why) ? `${name}: ` : ''}${why}.`; };
  // What went out of Recently deleted without him.
  function emptied(e) {
    const say = (q, old) => q && q.count ? `${q.count} ${old ? 'old ' : ''}${q.count > 1 ? 'files' : 'file'}${old ? '' : ' to make room'} (${size(q.bytes)})` : '', l = [say(e.old, true), say(e.room)].filter(Boolean);
    return l.length ? `Recently deleted cleared ${l.join(' and ')}.` : '';
  }
  // A full path there, as the names its shared folders go by: what it could be, longest first.
  const shared = (path, names) => { const s = path.split(/[\\/]/).filter(Boolean); return s.map((n, i) => names.some(m => m.toLowerCase() === n.toLowerCase()) ? [names.find(m => m.toLowerCase() === n.toLowerCase()), ...s.slice(i + 1)].join('/') : '').filter(Boolean); };
  const some = (n, l) => `${n} ${l.every(f => !f.dir) ? 'files' : l.every(f => f.dir) ? 'folders' : 'things'}`;
  const rules = { soon, bunched, worded, groups, absent, joined, undoes, may, brings, shares, middle, left, cutoff, kept, later, emptied, shared, join, key, loc, bare, some, plain, NAMES, cut, same, up, last, within, disk, how, sense, parts, unshared, size, when, length, shape, rows, ended };
  if (typeof module === 'object' && module.exports) module.exports = rules;
  if (typeof document === 'undefined') return;

  // ---------- the page
  const line = (d, w = 1.9) => `<svg class="fx-ln" viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path d="${d}" stroke-width="${w}"/></svg>`;
  const sign = d => `<svg viewBox="0 0 24 24" width="27" height="27" fill="none" stroke="currentColor" stroke-width="1.800" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${d}</svg>`;
  const WAYS = {
    copy: ['Copy', sign('<path d="M12.500 6.500V5A2.500 2.500 0 0 0 10 2.500H5A2.500 2.500 0 0 0 2.500 5v7A2.500 2.500 0 0 0 5 14.500h1"/><rect x="9" y="8.500" width="12.500" height="13" rx="2.500"/><path d="M15.250 4v12.500M12 13.700l3.250 3.300 3.250-3.300" stroke-width="2.200"/>')],
    move: ['Move', sign('<circle cx="5" cy="7" r="2.900" fill="currentColor"/><path d="M11 7h3.500A3.500 3.500 0 0 1 18 10.500V19M13.500 15l4.500 4.700 4.500-4.700" stroke-width="2.200"/>')],
  };
  const I = {
    same: '<svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="2.400" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4.500 11a7.700 7.700 0 0 1 13.300-4.300L20 9M20 4v5h-5M19.500 13a7.700 7.700 0 0 1-13.300 4.300L4 15M4 20v-5h5"/></svg>',
    eye: '<svg viewBox="0 0 24 24" width="25" height="25" fill="none" stroke="currentColor" stroke-width="1.700" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2.500 12S6 5.500 12 5.500 21.500 12 21.500 12 18 18.500 12 18.500 2.500 12 2.500 12Z"/><circle cx="12" cy="12" r="2.800"/></svg>',
    map: '<svg viewBox="0 0 24 24" width="38" height="38" fill="none" stroke="currentColor" stroke-width="1.600" stroke-linecap="round" aria-hidden="true"><path d="M5.500 6C12 6 12 18 18.500 18M5.500 6h13M5.500 18C9 18 10 15 11 13"/><circle cx="4" cy="6" r="1.500"/><circle cx="4" cy="18" r="1.500"/><circle cx="20" cy="6" r="1.500"/><circle cx="20" cy="18" r="1.500"/></svg>',
    undo: line('M8.200 4.500 3.800 9l4.400 4.500M4.300 9h9.400a5.700 5.700 0 0 1 0 11.400H9.500', 2.1),
    back: line('M14.500 5 7.500 12l7 7', 2.2), next: line('M9.500 5l7 7-7 7', 2.2), find: line('M10.500 17a6.500 6.500 0 1 0 0-13 6.500 6.500 0 0 0 0 13zM15.400 15.400 20.500 20.500', 2.1), x: line('M6 6l12 12M18 6 6 18', 2),
    bin: '<svg viewBox="0 0 24 24" width="36" height="36" fill="none" stroke="currentColor" stroke-width="1.600" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 6.500h16M9 6.300V4.200h6v2.100M6.200 6.500l1 13.300h9.600l1-13.300M10 10.500v5.500M14 10.500v5.500"/></svg>',
    bin_: sign('<path d="M3.800 6.300h16.400M9 6V3.500h6V6M6 6.500l1.100 14h9.800l1.100-14M10 10.500v6M14 10.500v6"/>'), share: sign('<path d="M8.300 10.700l7.400-4.200M8.300 13.300l7.400 4.200"/><circle cx="5.800" cy="12" r="2.900"/><circle cx="18.200" cy="5" r="2.900"/><circle cx="18.200" cy="19" r="2.900"/>'), more: sign('<g fill="currentColor" stroke="none"><circle cx="12" cy="5" r="1.900"/><circle cx="12" cy="12" r="1.900"/><circle cx="12" cy="19" r="1.900"/></g>'),
    trash: line('M4 6.500h16M9 6.300V4.200h6v2.100M6.200 6.500l1 13.300h9.600l1-13.300M10 10.500v5.500M14 10.500v5.500'), pen: line('M4 20l1.200-4.600L16.500 4.100l3.400 3.400L8.600 18.800zM14 6.600l3.400 3.400'),
    move: line('M3 7.500a2 2 0 0 1 2-2h4l2 2.300h8a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM9 14h6.500M13 11.300l2.700 2.700L13 16.700'),
    tree: line('M5 3v13.500a2.500 2.500 0 0 0 2.500 2.500H11M5 9.500a2.500 2.500 0 0 0 2.500 2.500H11M14.500 12H20M14.500 19H20M9.500 5H20'), pin: line('M9 3.500h6M10 3.500v5.800L7 13v1.700h10V13l-3-3.700V3.500M12 14.700v6')
  };
  const KEEP = 'joyportal.files', PAGE = 120, el = (cls, html = '', tag = 'div') => { const e = document.createElement(tag); e.className = cls; e.innerHTML = html; return e; };

  class Explorer {
    constructor(host) {
      this.touch = !!host.touch; this.at = 'here'; this.per = new Map(); this.cans = {}; this.far = {}; this.sent = new Map();
      Object.assign(this, { host, el: el('fx'), known: false, path: '', levels: [], items: [], folders: [], places: [], can: [], picked: new Map(), only: new Set(), tiles: new Map(), pics: new Map(), open: new Set(), under: new Map(), jobs: new Map(), copyMove: 'copy', undos: [], told: new Map(), fresh: new Set(), tree: false, q: null, kind: '', H: this.touch ? 112 : 132, tw: 230, pins: [], recent: [] });
      try { const k = JSON.parse(localStorage.getItem(KEEP)) || {}; if (k.far && typeof k.far === 'object') this.far = k.far; if (k.way === 'move') this.copyMove = 'move'; for (const n of ['H', 'tw', 'tree', 'pins', 'recent']) if (typeof k[n] === typeof this[n]) this[n] = k[n]; } catch { /* the first time */ }
      const T = this.touch; if (T) { this.el.classList.add('fx-touch'); this.$tools = el('fx-tools'); this.$tools.onclick = e => this.click(e); if (!this.wide) this.tree = false; }
      this.el.innerHTML = `<span class="fx-defs" aria-hidden="true"></span>${T ? '<div class="fx-devs" role="group" aria-label="Whose files"></div><svg class="fx-thread" aria-hidden="true"></svg>' : ''}<div class="fx-head"></div><div class="fx-split"><aside class="fx-side"></aside><i class="fx-grip"></i><div class="fx-main">${T ? '<div class="fx-above"></div>' : ''}<div class="fx-piles"></div><div class="fx-grid"></div><p class="fx-none"></p></div></div>${T ? '<canvas class="fx-ground" aria-hidden="true"></canvas><button type="button" class="fx-veil" data-do="tree" aria-label="Close the tree"></button>' : ''}`;
      for (const n of ['devs', 'thread', 'above', 'ground', 'veil', 'defs', 'head', 'side', 'main', 'piles', 'grid', 'none']) this['$' + n] = this.el.querySelector('.fx-' + n);
      this.see = new IntersectionObserver(l => l.forEach(e => e.isIntersecting ? this.ask(e.target) : this.drop(e.target)), { rootMargin: '260px' });
      new ResizeObserver(() => { const w = this.$grid.clientWidth; if (T && this.look) this.shape(); if (w && w !== this.w) { this.w = w; this.shape(); this.grid(); this.wire(); if (T && this.tree) this.branches(); } }).observe(this.el);
      this.wires();
      host.on('files_recent', d => { if (this.whose(d?.device) !== this.at) return; clearTimeout(this.rt); this.rt = setTimeout(() => !this.path && this.q == null && this.load(true), 400); });
      host.on('files_changed', d => { const at = this.whose(d.device); if (at !== this.at) { this.per.get(at)?.under.clear(); return; } this.under.clear(); if (this.path && same(d.path, this.path) || !this.path) this.load(true); if (this.tree) this.branches(); });
      host.on('files_emptied', d => { if (this.tell_) { this.tell_.emptied = d; this.news(); this.swept(); } });
      host.on('files_preview_ready', d => this.ready(d));
      host.on('files_job', d => this.job(d));
      // The other device came or went while he reads that something was cut off: what he can do about it changes.
      host.on('devices', () => { if (!this.$toast?.dataset.cut || this.asks) return; this.asks = true; this.call('files_home', {}, 'here').then(d => { if (this.tell_) this.tell_.unfinished = d.unfinished; this.news(); }).catch(() => {}).finally(() => { this.asks = false; }); });
      // What stands on another device says by itself what changed there: while that page is shown, it is asked for its number.
      setInterval(() => this.peek(), 2500);
      this.start();
    }
    async peek() {
      if (this.peeks || this.at === 'here' || !this.print || this.q != null || this.trash || this.air || document.hidden || !this.$grid.clientWidth || !this.opens(this.at)) return;
      this.peeks = true; const turn = this.turn, was = this.print;
      try { const d = await this.call('files_seen', { path: this.path }); if (turn === this.turn && d.print && d.print !== was && !this.air) { this.under.clear(); await this.load(true); if (this.tree) this.branches(); } }
      catch (e) { if (turn === this.turn && /no longer there/.test(e.message) && this.path) await this.load(true); /* else not there at this moment */ }
      this.peeks = false;
    }
    keep() { try { localStorage.setItem(KEEP, JSON.stringify({ H: this.H, tw: this.tw, tree: this.tree, way: this.copyMove, pins: this.far.here?.pins || [], recent: this.far.here?.recent || [], ...(this.touch ? { far: Object.fromEntries(Object.entries(this.far).filter(([k]) => k !== 'here')) } : {}) })); } catch { /* not kept */ } }
    // On its side the phone has room for the tree beside the files, as the PC has; upright the tree is a drawer.
    get wide() { return this.touch ? innerWidth > innerHeight && innerWidth >= 600 : this.el.clientWidth >= 860; }
    get pane() { return this.touch ? this.$main : this.el.parentElement?.closest('.panel'); }
    stops(at = this.at) { return this.host.stops(at); }
    // ---------- whose files these are. Without `host.devices` (the PC's page) it is always this device.
    devices() { return this.host.devices?.() || []; }
    whose(id) { return id && this.devices().some(d => d.id === id && id !== 'here') ? id : 'here'; }
    called(at) { return this.host.name(at); }
    own(l, at = this.at) { if (at !== 'here') for (const f of l || []) f.dev = at; return l || []; }
    call(name, args = {}, at = this.at) { return this.host.cmd(name, at === 'here' ? args : { ...args, device: at }); }
    kept_() { return this.far[this.at] ||= { pins: [], recent: [] }; }
    get pins() { return this.kept_().pins; } set pins(l) { this.kept_().pins = l; }
    get recent() { return this.kept_().recent; } set recent(l) { this.kept_().recent = l; }
    // Whether its folders open here: his own, and there now.
    opens(id) { const d = this.devices().find(q => q.id === id); return !!d && (id === 'here' || d.mine && d.state === 'online'); }
    // To another device. What was read and unfolded of this one is kept, so that coming back is at once.
    to(at) {
      if (at === this.at) return; this.per.set(this.at, { under: this.under, tiles: this.tiles, open: this.open }); const p = this.per.get(at) || { under: new Map(), tiles: new Map(), open: new Set() };
      Object.assign(this, p, { at, trash: null, path: '', levels: [], items: [], folders: [], more: false, after: undefined, can: this.cans[at] || [], q: null, kind: '', count: null, turn: (this.turn || 0) + 1 }); this.$piles.replaceChildren();
      if (this.air && !this.air.opens.has(at)) this.air.opens.set(at, new Set(p.open));
    }
    visit(id) {
      if (this.look) return this.gives(id);
      if (id === this.at) { if (this.q != null) return this.do('nofind'); return this.path || this.trash ? this.goto('') : undefined; }
      if (!this.opens(id)) return this.say(this.devices().find(d => d.id === id)?.mine ? `${this.called(id)} is not here right now. What you drop on it goes there when it is back.` : `${this.called(id)} is a friend’s. Drop a file on it to send it.`);
      this.to(id); this.keep(); this.host.redraw(); this.draw(); this.top(); return this.load();
    }
    ico(f, side) { return root.PortalColour.fileIcon(f.dir ? 'folder' : f.kind, { stops: this.stops() }, side); }
    say(t) { this.toast(t); }

    // ---------- asking the engine
    async start() {
      try { const d = await this.call('files_home', { count: PAGE }, 'here'); if (this.at === 'here') this.took(d); else this.homes = d.folders; this.known = true; this.host.redraw(); }
      catch { this.known = false; }       // an engine without these answers: the page stays as it was
    }
    // By finger the places the tree begins with (a computer's drives) stand on the first page as well.
    took(d, top = []) { if (this.at === 'here') { this.homes = d.folders; this.tell_ = d; } this.places = d.folders; this.can = this.cans[this.at] = d.can || []; this.items = this.own(d.recent); for (const f of d.folders) this.own(f.newest); this.more = d.more; this.after = d.after; this.folders = d.folders.concat(top.filter(t => !d.folders.some(f => same(cut(f.path), cut(t.path))))).map(f => ({ ...f, dir: true, kind: 'folder' })); this.levels = []; this.own(this.folders); }
    // What happened while he was not looking, each told once.
    news() {
      const d = this.tell_; if (!d || this.at !== 'here' || !this.el.isConnected || this.air || this.look) return; const u = d.unfinished?.[0], cut = u && `${u.id} ${!!u.again}`, up = this.$toast?.isConnected && this.$toast; if (up && (!up.dataset.cut || !u || up.dataset.cut === cut)) return; const e = d.emptied && emptied(d.emptied), tell = (n, a) => this.call(n, a, 'here').catch(() => {});
      // It stays until he answers, and comes again if something else stood in its place.
      if (u) { const to = this.whose(u.to?.device), seen = () => { d.unfinished = (d.unfinished || []).filter(q => q.id !== u.id); return tell('files_unfinished', { seen: [u.id] }); }; this.toast(cutoff(u, to === 'here' ? '' : this.called(to)), u.undo, '', null, null, { put: 'Undo', did: 'It is as it was before.', stay: seen, again: u.again && (() => this.again([{ id: u.id, undo: u.undo }], { first: u.first, names: [u.first], src: u.from?.device ? this.called(this.whose(u.from.device)) : u.first, on: to === 'here' ? '' : this.called(to), at: to, dir: bare(u.to) }, u.undo, seen)) }); this.$toast.dataset.cut = cut; }
      else if (e) { d.emptied = null; this.toast(e); tell('files_emptied_seen', {}); }
    }

    // ---------- Recently deleted: the largest first, for that is what he comes for. Only where the phone keeps it itself.
    async swept() {
      if (!this.touch) return; const d = await this.call('files_deleted', { sort: 'size' }, 'here').catch(() => null), had = this.bin_?.count || 0; this.bin_ = d && (d.as_of && (!d.count || d.items[0]?.until)) ? d : null;
      const t = this.trash; if (t) { if (!this.bin_) return this.goto(''); const ids = new Set(d.items.map(f => f.id)); for (const id of t.got) if (!ids.has(id)) t.got.delete(id); this.grid(); this.bar(); } else if ((this.bin_?.count || 0) !== had) this.piles();
    }
    async trashed() { await this.swept(); if (!this.bin_) return; if (this.at !== 'here') this.to('here'); if (this.look) this.shut(true); this.$toast?.remove(); this.$toast = null; Object.assign(this, { trash: { got: new Set(), sure: false }, q: null, kind: '', path: '', levels: [] }); if (!this.wide) this.tree = false; this.host.redraw(); this.draw(); this.top(); }
    chosen() { return this.bin_.items.filter(f => this.trash.got.has(f.id)); }
    binned() {
      const b = this.bin_, big = Math.max(1, ...b.items.map(f => f.size)), now = Date.now(), more = b.count - b.items.length;
      const e = el('fx-dels', b.items.map(f => `<button type="button" class="fx-del" data-del="${X(f.id)}" aria-pressed="${this.trash.got.has(f.id)}" style="--s:${f.size / big}">${this.ico({ ...f, kind: root.PortalColour.kindOf(f.name) }, 34)}<span><b>${X(f.name)}</b><small${f.until - now < 3 * 864e5 ? ' class="soon"' : ''}>${X([last(up(f.was)), left(f.until, now)].filter(Boolean).join(', '))}</small></span><em>${X(size(f.size))}</em><i></i></button>`).join('') + (more > 0 ? `<p>and ${more} smaller ones</p>` : ''));
      this.$grid.replaceChildren(e); this.$none.textContent = b.count ? '' : 'What you delete waits here for 30 days.';
    }
    binTray() {
      const t = this.trash, b = this.bin_, l = this.chosen(), all = !l.length; if (!b.count) return; const n = all ? b.count : l.length, sz = size(all ? b.bytes : l.reduce((s, f) => s + f.size, 0)), what = n > 1 ? some(n, all ? b.items : l) : all ? b.items[0].name : l[0].name;
      const go = (k, w, c = '') => `<button type="button" class="fx-go ${c}" data-do="${k}">${w}</button>`;
      this.$tray = el('fx-tray fx-bin', t.sure ? `<p role="alert"><b>${X(what)}, ${X(sz)}.</b> Gone for good, this cannot be undone.</p><div class="fx-puts">${go('erase', 'Delete for good', 'fx-hot')}${go('unsure', 'Keep', 'fx-2nd')}</div>`
        : `<div class="fx-puts">${all ? go('sure', `Empty all, ${X(sz)}`, 'fx-2nd') : go('restore', 'Put back') + go('sure', `Delete ${X(sz)}`, 'fx-2nd')}</div>`);
      this.shelf(this.$tray);
    }
    async erase() {
      const t = this.trash, l = this.chosen(); if (!t.sure || Date.now() - t.sure < 500) return; /* the second half of a double tap is no yes */ t.sure = false; try { const d = await this.call('files_empty', l.length ? { items: l.map(f => f.id) } : { all: true, as_of: this.bin_.as_of }, 'here'), bad = d.failed || []; t.got.clear(); await this.swept(); this.toast(`${d.gone ? `${size(d.bytes)} ${d.gone > 1 ? `in ${d.gone} files ` : ''}freed.` : ''}${bad.length ? ` ${bad.length} stayed: ${bad[0].why}.` : ''}`.trim()); } catch (e) { this.bar(); this.say(e.message); }
    }
    async restore() {
      const t = this.trash, l = this.chosen(); try { const d = await this.call('files_restore', { items: l.map(f => f.id) }, 'here'), bad = d.failed || [], n = l.length - bad.length; t.got.clear(); this.under.clear(); await this.swept(); this.toast(`${n ? n > 1 ? `${n} are back where they were.` : `${(l.find(f => !bad.some(q => q.id === f.id)) || l[0]).name} is back in ${last(up(l[0].was))}.` : ''}${bad.length ? ` ${bad.length} stayed: ${bad[0].why}.` : ''}`.trim()); } catch (e) { this.say(e.message); }
    }
    // The phone may see its files now: everything is asked anew.
    again() { const p = this.at === 'here' ? this : this.per.get('here'); if (p) p.under = new Map(); return this.start().then(() => this.load()); }
    async load(quiet) {
      const turn = this.turn = (this.turn || 0) + 1, path = this.path, find = this.q != null, at = this.at, slow = setTimeout(() => this.el.classList.add('fx-slow'), 260);
      const count = quiet ? clamp(this.items.length, PAGE, 500) : PAGE; if (!quiet) this.print = null;
      try {
        if (find) {
          const ask = { count, text: this.q.trim(), kinds: this.kind ? [this.kind] : [] }, d = await this.call('files_list', ask);
          if (turn !== this.turn) return; Object.assign(this, { items: this.own(d.items), more: d.more, after: d.after, folders: [] });
        } else if (path) {
          const [d, t] = await Promise.all([this.call('files_list', { path, count }), this.call('files_folders', { path })]);
          if (turn !== this.turn) return; Object.assign(this, { items: this.own(d.items), more: d.more, after: d.after, folders: this.own(d.folders), levels: t.levels, print: d.print }); this.under.set(path, t.folders); this.lost(d);
        } else { const d = await this.call('files_home', { count }), top = this.touch ? await this.kids('') : []; if (turn !== this.turn) return; this.took(d, top); this.print = d.print; }
        this.tries = 0; this.draw(quiet); this.news(); if (at === 'here' && (this.trash || !path && !find)) this.swept();
      } catch (e) {
        if (turn !== this.turn) return;
        if (quiet && at !== 'here' && soon(e.message) && (this.tries = (this.tries || 0) + 1) < 8) { clearTimeout(this.rl); this.rl = setTimeout(() => turn === this.turn && this.load(true), 1500); return; }
        this.tries = 0; if (!quiet) this.say(e.message); else if (path) { this.path = ''; this.load(); return; }   // the folder he was in has gone
        if (at !== 'here' && !path && !this.air) { this.to('here'); this.host.redraw(); this.draw(); this.load(true); }   // a device that does not answer is not a page to stand on
      } finally { clearTimeout(slow); if (turn === this.turn) this.el.classList.remove('fx-slow'); }
    }
    // What he chose in this folder and is no longer in it: only where the whole list is here, and never what he chose elsewhere.
    lost(d) { if (d.more || d.folders_more || d.left_out) return; const there = new Set([...this.folders, ...this.items].map(key)); let n = 0; for (const [k, f] of this.picked) if ((f.dev || 'here') === this.at && same(up(f.path), this.path) && !there.has(k)) { this.picked.delete(k); this.only.delete(k); n++; } if (n) this.bar(); }
    // The next ones come before he reaches the end.
    nearly() { const p = this.pane; if (p && this.more && !this.busy && !this.trash && this.$grid.clientWidth && p.scrollHeight - p.scrollTop - p.clientHeight < 1200) this.further(); }
    async further() {
      if (!this.more || this.busy) return; this.busy = true; const turn = this.turn;
      try { const find = this.q != null, d = await this.call('files_list', { count: this.packed ? 500 : PAGE, after: this.after, ...(find ? { text: this.q.trim(), kinds: this.kind ? [this.kind] : [] } : this.path ? { path: this.path } : {}) }); if (turn === this.turn) { const have = new Set(this.items.map(f => f.path)); this.items.push(...this.own(d.items).filter(f => !have.has(f.path))); this.more = d.more && d.after !== this.after; this.after = d.after; this.grid(); } }
      catch { this.more = false; } this.busy = false; setTimeout(() => this.nearly(), 30);
    }
    goto(path) {
      if (this.path && !same(this.path, path)) { this.recent = [this.path, ...this.recent.filter(p => !same(p, this.path))].slice(0, 6); }
      this.trash = null; this.path = path; this.q = null; this.kind = ''; if (this.look) this.shut(true); if (!this.wide && this.tree && !this.air) this.tree = false; this.keep();
      this.host.redraw(); this.top(); return this.load();
    }
    top() { const p = this.pane; if (p) p.scrollTop = 0; }

    // ---------- drawing
    mount(box) { if (box && this.el.parentElement !== box) { box.append(this.el); this.w = this.$grid.clientWidth; this.draw(true); if (this.known && this.was) this.load(true); this.was = true; } else if (this.known && this.dressed !== this.stops().join()) this.draw(true); else this.wire(); if (this.known && box) { setTimeout(() => this.news(), 500); if (!this.bin_) this.swept(); } }
    shape() { const on = this.tree && this.q == null; this.el.classList.toggle('fx-wide', this.wide); this.el.classList.toggle('fx-tree', on); if (this.touch) this.drawer(on); this.el.style.setProperty('--tw', this.tw + 'px'); }
    draw(quiet) {
      if (this.touch) this.devs();
      const g = this.stops(); if (this.dressed !== g.join()) { this.dressed = g.join(); this.tiles.clear(); this.$piles.replaceChildren(); this.$defs.innerHTML = this.ico({ dir: true }, 1); if (this.q == null) this.head(); }
      this.el.style.setProperty('--g', `linear-gradient(90deg,${g.join()})`); this.el.style.setProperty('--c', root.PortalColour.main({ stops: g })); this.$tools?.style.setProperty('--c', root.PortalColour.main({ stops: g })); this.shape();
      const typing = this.q != null && (this.$tools || this.$head).querySelector('input'); if (!typing) this.head();
      this.piles(); this.grid(); if (this.q != null) this.kinds(); if (this.tree) this.branches(); this.bar(); this.wire();
      if (!quiet) this.$main.animate?.([{ opacity: .4 }, { opacity: 1 }], { duration: 140 });
    }
    // The way to a folder, written large: every level is a button back up, and the slashes are the device's own line.
    way() {
      const all = [{ name: this.touch ? this.called(this.at) : 'This PC', path: '' }, ...(this.trash ? [{ name: 'Recently deleted', path: '' }] : this.levels)], c = root.PortalColour.ramp(this.stops(), Math.max(2, all.length));
      return `<nav class="fx-path" aria-label="Where this is">${all.map((l, i) => `${i ? `<svg class="fx-sl" viewBox="0 0 13 30" width="13" height="30" aria-hidden="true"><path d="M2 3 11 27" stroke="${c[i]}"/></svg>` : ''}<button type="button" data-go="${X(l.path)}" ${i === all.length - 1 ? 'aria-current="page"' : ''}><span>${X(l.name)}</span></button>`).join('')}</nav>`;
    }
    head() {
      if (this.touch) return this.heads();
      const pinned = this.pins.some(p => same(p, this.path));
      this.$head.innerHTML = this.q != null
        ? `<button type="button" class="fx-ib" data-do="nofind" aria-label="Back">${I.back}</button><label class="fx-find">${I.find}<input value="${X(this.q)}" placeholder="Find on this PC" aria-label="Find a file on this PC" spellcheck="false" autocomplete="off"></label><div class="fx-kinds"></div>`
        : `${this.way()}${this.path && this.tree ? `<button type="button" class="fx-ib ${pinned ? 'on' : ''}" data-do="pin" aria-pressed="${pinned}" aria-label="Pin this folder" title="Pin this folder">${I.pin}</button>` : ''}<button type="button" class="fx-ib ${this.tree ? 'on' : ''}" data-do="tree" aria-pressed="${this.tree}" aria-label="The tree of folders" title="The tree of folders">${I.tree}</button><button type="button" class="fx-ib" data-do="find" aria-label="Find" title="Find">${I.find}</button>`;
      const w = this.$head.querySelector('.fx-path'); if (w) { w.scrollLeft = 9999; w.onscroll = () => w.classList.toggle('cut', w.scrollLeft > 4); w.onscroll(); }
    }
    // The phone: the two signs stand in the title's row, and the way to a folder has a row of its own only inside one.
    heads() {
      const pinned = this.pins.some(p => same(p, this.path)), find = this.q != null, on = this.tree;
      this.$tools.innerHTML = find ? `<button type="button" class="fx-ib" data-do="nofind" aria-label="Back">${I.back}</button><label class="fx-find">${I.find}<input value="${X(this.q)}" placeholder="Find on ${X(this.called(this.at))}" aria-label="Find a file on ${X(this.called(this.at))}" spellcheck="false" autocomplete="off" enterkeyhint="search"></label>`
        : `${this.undos.length ? `<button type="button" class="fx-ib" data-do="undone" aria-label="The last step">${I.undo}</button>` : ''}<button type="button" class="fx-ib ${on ? 'on' : ''}" data-do="tree" aria-pressed="${on}" aria-label="The tree of folders">${I.tree}</button><button type="button" class="fx-ib" data-do="find" aria-label="Find">${I.find}</button>`;
      this.$head.hidden = !find && !this.path && !this.trash; this.$head.innerHTML = find ? '<div class="fx-kinds"></div>' : this.trash ? this.way() : this.path ? `${this.way()}<button type="button" class="fx-ib ${pinned ? 'on' : ''}" data-do="pin" aria-pressed="${pinned}" aria-label="Pin this folder">${I.pin}</button>` : '';
      const w = this.$head.querySelector('.fx-path'); if (w) { w.scrollLeft = 9999; w.onscroll = () => w.classList.toggle('cut', w.scrollLeft > 4); w.onscroll(); }
    }
    dv(d, cls = '') { const g = this.stops(d.id), w = worded(d.name, 84); return `<button type="button" class="fx-dv ${cls} ${d.state === 'online' ? '' : 'away'}" data-dv="${X(d.id)}" style="--c:${root.PortalColour.main({ stops: g })}" aria-label="${X(d.name)}${d.state === 'online' ? '' : ', not here now'}"><span${w.stretch ? ` style="font-stretch:${w.stretch}%"` : ''}>${w.l.map(X).join('<wbr>')}</span><i class="fx-scrn ${d.kind === 'phone' ? 'ph' : ''}"${d.wall ? ` style="background-image:url(${X(d.wall)})"` : ''}></i></button>`; }
    devs() { const h = this.q != null ? '' : this.devices().map(d => this.dv(d, d.id === this.at ? 'on' : '')).join(''); if (h !== this.devsWas) { this.devsWas = h; this.$devs.innerHTML = h; } }
    // Upright the tree lies over the files, so it has its ground: the page's own wall goes on in it.
    drawer(on) {
      const up = !this.wide; this.el.classList.toggle('fx-out', on && up); this.$veil.hidden = !(on && up); this.$side.inert = up && !on; this.host.shaped?.({ wide: this.wide, find: this.q != null, look: !!this.look });
      const r = this.$thread.getBoundingClientRect(), o = this.el.getBoundingClientRect(); this.el.style.setProperty('--dt', Math.round((this.$devs.hidden ? 0 : r.top - o.top) + 19) + 'px'); if (on && up) this.host.ground?.(this.$ground);
    }
    async kinds() {
      const d = this.count || (this.count = await this.call('files_kinds', {}).catch(() => ({ kinds: {} }))), box = this.$head.querySelector('.fx-kinds'); if (!box) return;
      const n = this.wide ? 14 : Math.max(4, Math.floor(this.el.clientWidth / 74)), l = Object.entries(d.kinds).filter(([k]) => k !== 'other' && k !== 'folder').sort((a, b) => b[1] - a[1]).slice(0, n).map(([k]) => k); if (this.kind && !l.includes(this.kind)) l.push(this.kind);
      box.innerHTML = l.map(k => `<button type="button" data-kind="${k}" aria-pressed="${this.kind === k}">${root.PortalColour.fileIcon(k, this.kind === k ? { stops: this.stops() } : { stops: ['#f4f2fc', '#bdb8d4'] }, 24)}<span>${X(NAMES[k] || k)}</span></button>`).join('');
    }
    // Folders wear what is newest in them.
    piles() {
      const box = this.$piles, show = this.q == null && !this.trash, kept = this.touch && !this.path && this.at === 'here' && this.host.kept?.() || [], shelf = this.touch && !this.path, was = new Map([...box.children].filter(b => b.dataset.pile).map(b => [b.dataset.pile, b])); box.hidden = !show || (!this.folders.length && !kept.length && !this.path); box.classList.toggle('fx-shelf', shelf);
      if (!show) return;
      const list = this.folders.map(f => {
        let b = was.get(f.path);
        if (!b) { b = el('fx-pile', `<button type="button" class="fx-pb" data-go="${X(f.path)}"><span class="fx-stack">${this.ico(f, 52)}</span></button><b></b>`); b.dataset.pile = f.path; }
        // The same folder can stand on the first page and inside another: only there it can be chosen.
        const ck = b.querySelector('.ck'); if (this.path && !ck) b.insertAdjacentHTML('beforeend', '<button type="button" class="ck" data-ring aria-pressed="false"></button>'); else if (!this.path && ck) { ck.remove(); b.classList.remove('got'); }
        b.f = this.path ? f : null; b.querySelector('b').textContent = f.name; b.title = f.name; this.ring(b); if (!b.asked) { b.asked = true; f.newest ? this.stack(b, f.newest) : this.see.observe(b); } return b;
      });
      // On the phone's first page what his devices keep the same stands in the same row. The small sign says so and opens its page;
      // the folder itself opens like any other where the phone can look into it.
      for (const k of kept.slice().reverse()) {
        let b = k.path && list.find(q => same(q.dataset.pile, k.path)); const open = k.path && k.fo === 'open' && this.host.sees?.() !== false;
        if (!b) { b = open && was.get(k.path) || el('fx-pile', `<button type="button" class="fx-pb"><span class="fx-stack">${this.ico({ kind: 'folder', dir: true, name: k.name, path: k.path || '' }, 52)}</span></button><b></b>`); list.unshift(b); const a = b.querySelector('.fx-pb'); if (open) { b.dataset.pile = a.dataset.go = k.path; if (!b.asked) { b.asked = true; this.see.observe(b); } } else { a.dataset.fo = k.fo; a.dataset.a = k.id; } }
        b.querySelector('.fx-same')?.remove(); b.querySelector('b').textContent = b.title = k.name; const g = el(`fx-same${k.n ? ' need' : k.still ? ' still' : ''}`, k.n ? `<i>${k.n}</i>` : `<i>${I.same}</i>`, 'button'); g.type = 'button'; g.dataset.fo = k.fo; g.dataset.a = k.id; g.setAttribute('aria-label', `${k.name}: ${k.words}`); g.title = k.words; b.append(g);
      }
      const add = this.path ? this.can.includes('new_folder') && ['newdir', 'New folder'] : this.at === 'here' && !(this.touch && this.host.sees?.()) && ['addplace', 'Show a folder'];
      // "Show a folder" only lets him see one and adds nothing: an eye, no plus.
      const ghost = (what, name) => list.push(el('fx-pile fx-ghost', `<button type="button" class="fx-pb" ${what}><span class="fx-stack"><i></i></span></button><b>${name}</b>`));
      if (add) ghost(`data-do="${add[0]}"`, add[1]); if (shelf && add) { const q = list[list.length - 1]; q.classList.add('fx-eye'); q.querySelector('i').innerHTML = I.eye; } if (!this.path && this.at === 'here' && (kept.length || this.host.keepsNone())) ghost('data-fo="add" title="Change it on one device, it changes on all of them"', 'Sync a folder'); if (kept.length && this.host.mapped?.()) list.push(el('fx-pile fx-map', `<button type="button" class="fx-pb" data-fo="map"><span class="fx-stack">${I.map}</span></button><b>What is where</b>`));
      if (shelf && this.at === 'here' && this.bin_?.count) list.push(el('fx-pile fx-map', `<button type="button" class="fx-pb" data-do="trashed"><span class="fx-stack">${I.bin}</span></button><b>Recently deleted</b>`));
      box.replaceChildren(...list);
    }
    stack(b, newest) {
      const l = newest.filter(f => !f.away).slice(0, 3); if (!l.length) return; const box = b.querySelector('.fx-stack');
      Promise.all(l.map(f => this.picture(f, 240))).then(all => { const ok = all.filter(Boolean); if (!ok.length) return; box.classList.add('has'); box.innerHTML = ok.reverse().map(u => `<i style="background-image:url(${u})"></i>`).join(''); });
    }
    // How wide one letter of a name is. Measured once, and again when the page's own letters have come.
    wide_(c) {
      if (!this.letters) { this.letters = new Map(); if (document.fonts?.status === 'loading') document.fonts.ready.then(() => { this.letters = null; for (const m of [this.tiles, ...[...this.per.values()].map(p => p.tiles)]) for (const t of m.values()) t.fit = 0; if (this.known) this.grid(); }); }
      let w = this.letters.get(c); if (w == null) { const e = el('fx-n'); e.style.cssText = 'position:absolute;visibility:hidden;width:auto;padding:0;overflow:visible;white-space:pre'; e.textContent = c.repeat(10); this.el.append(e); w = e.getBoundingClientRect().width / 10; e.remove(); if (w) this.letters.set(c, w); } return w;
    }
    tile(f) {
      if (f.bunch) return this.bunch(f);
      let t = this.tiles.get(f.path);
      if (t && (t.f.at !== f.at || t.f.size !== f.size)) { this.see.unobserve(t); t = null; }
      if (!t) {
        t = el('fx-t'); const [stem] = parts(f);
        t.innerHTML = `<button type="button" class="fx-tb"><span class="fx-v">${this.ico(f, 64)}${f.length_ms ? `<time>${length(f.length_ms)}</time>` : ''}</span><span class="fx-n"><span></span></span></button><button type="button" class="ck" data-ring aria-pressed="false"></button>`;
        t.stem = stem; t.querySelector('.fx-n span').textContent = stem; t.firstElementChild.setAttribute('aria-label', f.name); t.title = f.name; this.tiles.set(f.path, t);
      }
      t.f = f; this.ring(t); return t;
    }
    bunch(f) {
      let t = this.tiles.get(f.path); if (t && t.was === f.newest[0].path) { t.querySelector('time').textContent = `${f.count}${this.more ? '+' : ''} files`; return t; }
      t = el('fx-t fx-bunch', `<button type="button" class="fx-tb" data-go="${X(f.go)}"><span class="fx-v"><span class="fx-stack">${this.ico({ dir: true }, 64)}</span><time>${f.count}${this.more ? '+' : ''} files</time></span><span class="fx-n"><span>${X(f.name)}</span></span></button>`); t.was = f.newest[0].path; t.stem = t.title = f.name; this.tiles.set(f.path, t); this.stack(t, f.newest); return t;
    }
    ring(t) { if (!t.f) return; const on = this.picked.has(key(t.f)), r = t.querySelector('.ck'); t.classList.toggle('got', on); r.setAttribute('aria-pressed', on); r.setAttribute('aria-label', `Choose ${t.f.name}`); r.textContent = on ? '✓' : ''; }
    shown() { return this.path || this.q != null ? this.items : bunched(this.items); }
    grid() {
      if (this.trash) return this.binned();
      const W = this.$grid.clientWidth; if (!W) return; const l = this.shown(), gap = this.wide ? 18 : 12; this.packed = l.some(f => f.bunch);
      const out = rows(l.map(shape), W, this.wide ? this.H * 1.2 : this.H, gap).map(r => { const e = el('fx-row'); e.style.gap = gap + 'px'; const flat = r.w.every((w, i) => { const f = l[r.n + i], v = this.tiles.get(f.path); return plain(f) && !v?.querySelector('.fx-v.has'); }); e.tall = r.h; e.classList.toggle('flat', flat); e.style.setProperty('--h', (flat ? Math.min(r.h, 92) : r.h) + 'px'); r.w.forEach((w, i) => { const t = this.tile(l[r.n + i]); t.style.width = w + 'px'; const n = Math.floor(w) - 3; if (t.fit !== n) { t.fit = n; t.querySelector('.fx-n span').textContent = middle(t.stem, n, c => this.wide_(c)); } t.classList.toggle('slim', w < 84); e.append(t); this.see.observe(t); if (t.f && this.fresh.delete(key(t.f).toLowerCase())) { t.classList.add('fresh'); setTimeout(() => t.classList.remove('fresh'), 2600); } }); return e; });
      this.$grid.replaceChildren(...out); this.$grid.after(this.$none); setTimeout(() => this.nearly(), 60);
      this.$none.textContent = l.length ? '' : this.q != null ? this.q.trim() || this.kind ? `Nothing like that on ${this.touch ? this.called(this.at) : 'this PC'}.` : '' : this.path ? this.folders.length ? '' : 'Nothing in here yet.' : this.at === 'here' ? 'What your devices send you lands here.' : this.folders.length || this.el.classList.contains('fx-slow') ? '' : this.host.older?.(this.at) ? `${this.called(this.at)} needs the newest Joy Portal to show its files here.` : `${this.called(this.at)} shows no folders yet. Choose them in Joy Portal there.`;
      const have = new Set(l.map(f => f.path)); if (this.tiles.size > have.size + 400) for (const p of this.tiles.keys()) if (!have.has(p)) this.tiles.delete(p);
    }
    // The line that joins devices on every page: here it falls from this PC and becomes the ground its files stand on.
    wire() {
      if (this.touch) return this.thread();
      const at = document.querySelector('.stand .here .pic'), s = this.$line || (this.$line = this.el.insertBefore(document.createElementNS('http://www.w3.org/2000/svg', 'svg'), this.el.firstChild)); s.setAttribute('class', 'fx-wire'); s.setAttribute('aria-hidden', 'true');
      const on = at && this.host.alone(); this.el.classList.toggle('fx-lined', !!on); document.body.classList.toggle('fx-line', !!on); if (!on) return;
      const r = s.getBoundingClientRect(), q = at.getBoundingClientRect(), x = clamp(q.left + q.width / 2 - r.left, 20, r.width - 20), w = r.width, h = 20, c = 10, g = this.stops(), down = this.tree && this.q == null && !this.look, tx = 9, id = 'fxw', p = x / w, k = p * (g.length - 1), i = Math.min(g.length - 2, Math.floor(k)); document.body.style.setProperty('--stem', g.length > 1 ? root.PortalColour.mix(g[i], g[i + 1], k - i) : g[0]);
      s.innerHTML = `<defs><linearGradient id="${id}" gradientUnits="userSpaceOnUse" x1="0" x2="${w}" y1="0" y2="0">${g.map((c, i) => `<stop offset="${i / Math.max(1, g.length - 1)}" stop-color="${c}"/>`).join('')}</linearGradient></defs><path stroke="url(#${id})" d="M${x} -4V${h - c}Q${x} ${h} ${x - c} ${h}H${down ? `${tx + c}Q${tx} ${h} ${tx} ${h + c}V74` : 0}M${x + .01} ${h - c}Q${x} ${h} ${x + c} ${h}H${w}"/>`;
    }

    // The phone's: it falls from the device he is in, runs on as the ground of its files and, with the tree open, down into the tree.
    thread() {
      const s = this.$thread, b = this.$devs.querySelector('.on .fx-scrn'); s.toggleAttribute('hidden', !b); if (!b) return; const r = s.getBoundingClientRect(), q = b.getBoundingClientRect(), w = r.width, x = clamp(q.left + q.width / 2 - r.left, 22, w - 22), g = this.stops(), n = g.length - 1, h = 18, c = 11, down = this.tree && this.q == null, tx = 27, low = this.wide ? 34 : 40; if (!w) return;
      s.innerHTML = `<defs><linearGradient id="fxh" gradientUnits="userSpaceOnUse" x1="0" x2="${w}" y1="0" y2="0">${g.map((k, i) => `<stop offset="${i / Math.max(1, n)}" stop-color="${k}"/>`).join('')}</linearGradient><linearGradient id="fxf" x1="0" x2="1" y1="0" y2="0"><stop offset="0" stop-color="#fff" stop-opacity="${down ? 1 : 0}"/><stop offset=".12" stop-color="#fff"/><stop offset=".88" stop-color="#fff"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></linearGradient><mask id="fxm" maskUnits="userSpaceOnUse" x="0" y="-4" width="${w}" height="90"><rect y="-4" width="${w}" height="90" fill="url(#fxf)"/></mask></defs><g mask="url(#fxm)"><path stroke="${down ? g[0] : 'url(#fxh)'}" d="M${x - .01} -2${down && Math.abs(x - tx) < 1.4 * c ? `C${x} ${h * .6} ${tx} ${h * .4} ${tx} ${h}V${low}` : `V${h - c}Q${x} ${h} ${x - c} ${h}H${down ? `${tx + c}Q${tx} ${h} ${tx} ${h + c}V${low}` : 0}`}"/><path stroke="url(#fxh)" d="M${x + .01} -2V${h - c}Q${x} ${h} ${x + c} ${h}H${w}"/></g>`;
    }

    // ---------- pictures: asked for only while they can be seen
    picture(f, side) {
      if (f.dir || f.away) return Promise.resolve(null); const k = `${key(f)}|${f.at}|${f.size}|${side}`; let p = this.pics.get(k); if (p) return p.done;
      p = { path: f.path, dev: f.dev || 'here', side }; p.done = new Promise(r => { p.tell = r; }); this.pics.set(k, p); if (this.pics.size > 3000) this.pics.delete(this.pics.keys().next().value);
      this.call('files_preview', { path: f.path, side }, p.dev).then(d => { if (!d.wait) p.tell(this.url(d)); }).catch(() => p.tell(null)); return p.done;
    }
    url(d) { return d.form === 'picture' && /^[0-9a-f]{32}\.(jpg|png|webp)$/.test(d.file || '') ? '/preview/' + d.file : null; }
    ready(d) { const at = this.whose(d.device); for (const p of this.pics.values()) if (p.dev === at && same(p.path, d.path) && Math.abs((d.side || p.side) - p.side) < 1) p.tell(this.url(d)); }
    ask(t) {
      if (t.dataset.pile) { this.see.unobserve(t); const at = this.at; this.call('files_list', { path: t.dataset.pile, count: 3 }).then(d => this.stack(t, this.own(d.items, at))).catch(() => 0); return; }
      if (!t.f || !t.isConnected || t.shown || t.asking) return; t.asking = true;
      const need = Math.max(t.offsetWidth, t.offsetHeight) * (devicePixelRatio || 1), side = [240, 320, 480, 720].find(s => s >= need) || 720;
      this.picture(t.f, side).then(u => { t.asking = false; t.shown = true; if (u) { const v = t.querySelector('.fx-v'), e = t.parentElement; v.classList.add('has'); if (e?.classList.contains('flat')) { e.classList.remove('flat'); e.style.setProperty('--h', e.tall + 'px'); } v.querySelector('svg')?.remove(); v.style.backgroundImage = `url(${u})`; } });
    }
    drop(t) { if (t.asking && !t.shown && t.f && !t.isConnected) { t.asking = false; const dev = t.f.dev || 'here'; this.call('files_preview_drop', { path: t.f.path }, dev).catch(() => 0); for (const [k, p] of this.pics) if (p.dev === dev && p.path === t.f.path) this.pics.delete(k); } }

    // ---------- the tree: it hangs on the device's line; the way to the open folder is lit, the rest stays quiet
    // What did not answer is not "no folders": it is asked again the next time.
    async kids(path) { const u = this.under; let l = u.get(path); if (!l) { const d = await this.call('files_folders', path ? { path } : {}).catch(() => null); if (!d) return []; l = d.folders; u.set(path, l); } return l; }
    // A device that shows no folders says so, and where what he carries goes: then all of its drawer takes it.
    bare() { return this.touch && this.at !== 'here' && this.q == null && !this.under.get('')?.length; }
    async branches() {
      const turn = this.bt = (this.bt || 0) + 1, list = [], on = p => this.path && within(this.path, p); for (const l of this.levels.slice(0, -1)) this.open.add(cut(l.path).toLowerCase());
      if (this.bare() && !this.$side.querySelector('.fx-mute')) { const at = this.at; this.$side.innerHTML = ''; setTimeout(() => { if (turn === this.bt && at === this.at && !this.$side.firstChild) this.$side.innerHTML = `<p class="fx-mute">Asking ${X(this.called(at))}…</p>`; }, 400); }
      if (this.touch) { const l = await this.kids(''); if (turn !== this.bt) return; if (l.length === 1 && !this.rooted?.has(this.at)) { (this.rooted ||= new Set()).add(this.at); this.open.add(cut(l[0].path).toLowerCase()); } }   // one place alone stands open
      const walk = async (path, d) => { for (const f of await this.kids(path)) { list.push({ ...f, d, up: path, inside: f.inside && this.under.get(f.path)?.length !== 0 }); if (f.inside && this.open.has(cut(f.path).toLowerCase())) await walk(f.path, d + 1); } }; await walk('', 0);
      if (turn !== this.bt) return;
      if (this.bare()) { const n = X(this.called(this.at)), up = this.opens(this.at); this.$side.innerHTML = `<p class="fx-mute">${up ? `${n} shows no folders right now.` : `${n} is not here right now.`}${this.air?.l && this.takes(this.air.l, this.at) ? `<b>Let go anywhere here to send it to ${n}.</b>` : ''}</p>`; if (this.air) this.float(this.air.x, this.air.y, this.air.k); return; }
      const T = this.touch, H = T ? this.wide ? 40 : 46 : this.wide ? 34 : 42, S = T ? 25 : 20, X0 = T ? 27 : 9, x = d => X0 + d * S, y = i => i * H + H / 2, g = this.stops(), dim = [], hot = [], h = list.length * H;
      list.forEach((r, i) => { const j = list.findIndex(q => q.path === r.up), y0 = j < 0 ? T ? -2 : -10 : y(j) + 12, c = T ? 9 : 8; (on(r.path) ? hot : dim).push(`M${x(r.d)} ${y0}V${y(i) - c}Q${x(r.d)} ${y(i)} ${x(r.d) + c} ${y(i)}H${x(r.d) + (T ? 12 : 15)}`); });
      const row = (path, name, pad, inside, open) => `<div class="fx-tr ${same(path, this.path) ? 'on' : ''}" style="height:${H}px;padding-left:${pad}px"><button type="button" class="fx-tn" data-tree="${X(path)}">${this.ico({ dir: true }, T ? 23 : 19)}<span>${X(name)}</span></button>${inside ? `<button type="button" class="fx-tf" data-fold="${X(path)}" aria-expanded="${open}" aria-label="What is in ${X(name)}">${line('M9 6l6 6-6 6', 2)}</button>` : ''}</div>`;
      const more = (t, l) => l.length ? `<h4>${t}</h4>${l.map(p => row(p, last(p), T ? 40 : 9, false)).join('')}` : '', old = this.recent.filter(p => !same(p, this.path) && !this.pins.some(q => same(p, q))).slice(0, 3), keep = this.$side.scrollTop;
      this.$side.innerHTML = `<div class="fx-tb2" style="height:${h}px"><svg class="fx-tw" width="100%" height="${h}" aria-hidden="true"><defs><linearGradient id="fxt" gradientUnits="userSpaceOnUse" x1="0" x2="0" y1="0" y2="${Math.max(1, h)}">${g.map((c, i) => `<stop offset="${i / Math.max(1, g.length - 1)}" stop-color="${c}"/>`).join('')}</linearGradient></defs><path class="q" d="${dim.join('')}"/><path stroke="url(#fxt)" d="${hot.join('')}"/></svg>${list.map(r => row(r.path, r.name, x(r.d) + (T ? 15 : 19), r.inside, this.open.has(cut(r.path).toLowerCase()))).join('')}</div>${more('Pins', this.pins)}${more('Recent', old)}`; this.$side.scrollTop = keep;
      [...this.$side.querySelectorAll('.fx-tb2 .fx-tr')].forEach((e, i) => { if (list[i].d) e.f = this.own([{ path: list[i].path, name: list[i].name, dir: true, kind: 'folder' }])[0]; });   // a folder is picked up here too; a whole place is not
      if (this.air) this.float(this.air.x, this.air.y, this.air.k);
    }

    // ---------- look closer: the thing itself, what it is, and what one can do with it
    async see1(f) {
      this.look = f; this.host.redraw(); this.top(); this.$over?.remove(); const [stem, end] = parts(f), kind = f.kind === 'other' ? 'File' : NAMES[f.kind] || 'File', can = n => this.can.includes(n), g = this.stops();
      const o = this.$over = el('fx-look', `<header><button type="button" class="fx-ib" data-do="shut" aria-label="Back">${I.back}</button><h2 spellcheck="false">${X(stem)}</h2>${!this.touch && this.items.length > 1 ? `<button type="button" class="fx-ib" data-step="-1" aria-label="The one before" title="The one before">${I.back}</button><button type="button" class="fx-ib" data-step="1" aria-label="The next one" title="The next one">${I.next}</button>` : ''}</header>
        <div class="fx-stage"><button type="button" class="fx-big" ${can('open') ? 'data-do="open" title="Open"' : 'tabindex="-1"'}>${this.ico(f, 130)}</button></div>
        <p class="fx-fact">${this.touch && this.items.length > 1 ? `<button type="button" class="fx-ib" data-step="-1" aria-label="The one before">${I.back}</button>` : ''}${this.ico(f, 18)}<span>${X([kind + (end ? ` (${end.slice(1).replace(/\..*$/, '').toUpperCase()})` : ''), f.length_ms ? length(f.length_ms) : '', size(f.size), when(f.at, Date.now())].filter(Boolean).join(', '))}</span>${this.touch && this.items.length > 1 ? `<button type="button" class="fx-ib" data-step="1" aria-label="The next one">${I.next}</button>` : ''}</p>${f.away ? '<p class="fx-hint">Its contents are only in the cloud. Opening it fetches it.</p>' : ''}
        ${this.touch ? `<svg class="fx-lw" aria-hidden="true"></svg><div class="fx-devs fx-to" role="group" aria-label="Where it is, and where it can go">${this.devices().map(d => this.dv(d, this.has(f, d.id) ? 'has' : 'not')).join('')}</div>${this.host.others() ? '<p class="fx-hint">Tap a device to send it there.</p>' : ''}` : this.host.others() ? '<p class="fx-hint">Click a device above to send it there.</p>' : ''}
        <div class="fx-acts">${can('open') ? '<button type="button" class="fx-go" data-do="open">Open</button>' : ''}${can('get') ? `<button type="button" class="fx-go" data-do="get">Copy to ${X(this.called('here'))}</button>` : ''}${can('rename') ? `<button type="button" class="fx-qt" data-do="name">${I.pen}Rename</button>` : ''}${can('move') ? `<button type="button" class="fx-qt" data-do="carry">${WAYS.move[1]}Move</button>` : ''}${this.touch && shares([f], this.cans) ? `<button type="button" class="fx-qt" data-do="share" ${this.sharing ? 'disabled' : ''}>${I.share}Share</button>` : ''}${can('bin') ? `<button type="button" class="fx-qt" data-do="bin">${I.trash}Delete</button>` : ''}</div>`);
      o.style.setProperty('--g', `linear-gradient(120deg,${g.join()})`); this.el.append(o); this.el.classList.add('fx-looking'); if (this.touch) this.shape(); else this.wire(); this.t0 = performance.now(); this.toastAt();
      let shown = 0; const big = o.querySelector('.fx-big'), fit = r => { shown = r; const st = o.querySelector('.fx-stage'), side = this.touch && this.wide, W = side ? st.clientWidth - 10 : o.clientWidth - 20, H = clamp(side ? this.el.clientHeight - 74 : this.touch ? this.el.clientHeight - [...o.children].reduce((n, q) => n + (q === st ? 0 : q.offsetHeight || 0), 0) - 66 : (this.el.closest('.panel')?.clientHeight || 400) - (o.scrollHeight - st.offsetHeight) - 66, 150, 620), w = Math.min(W, H * r); big.style.width = w + 'px'; big.style.height = w / r + 'px'; big.classList.add('has'); };
      // The page gives it more room a moment later, and again when he makes the window larger.
      this.room?.disconnect(); const room = this.touch ? this.el : this.el.closest('.panel'); if (room) { this.room = new ResizeObserver(() => { if (this.look !== f) return; if (shown) fit(shown); this.links(); }); this.room.observe(room); }
      const put = u => { if (!u || this.look !== f) return; const i = new Image(); i.onload = () => { if (this.look !== f) return; fit(i.naturalWidth / i.naturalHeight); big.innerHTML = ''; big.style.backgroundImage = `url(${u})`; }; i.src = u; };
      const small = this.tiles.get(f.path)?.querySelector('.fx-v.has'); if (this.touch) requestAnimationFrame(() => this.links()); if (small && f.ratio) { fit(f.ratio); big.innerHTML = ''; big.style.backgroundImage = small.style.backgroundImage; }   // what is here already, at once
      put(await this.picture(f, innerHeight > 1000 ? 1600 : 720));
    }
    // Which devices have it, as far as is known. The page never guesses that by a name.
    has(f, id) { return id === (f.dev || 'here') || (f.on || []).some(q => q === id || id === 'here' && this.whose(q) === 'here' && !f.dev); }
    links(neu) {
      const f = this.look, s = this.$over?.querySelector('.fx-lw'); if (!f || !s) return; const r = s.getBoundingClientRect(), w = r.width, h = r.height; if (!w) return;
      s.innerHTML = [...this.$over.querySelectorAll('.fx-to .has')].map(b => { const q = b.querySelector('.fx-scrn').getBoundingClientRect(), x = q.left + q.width / 2 - r.left, m = w / 2 + (x - w / 2) * .06; return `<path data-w="${X(b.dataset.dv)}" class="${b.dataset.dv === neu ? 'new' : ''}" pathLength="1" stroke="${b.style.getPropertyValue('--c')}" d="M${m} 0C${m} ${h * .6} ${x} ${h * .35} ${x} ${h - 4}"/>`; }).join('');
    }
    // A device under the open file was touched: it goes there.
    gives(id) { const f = this.look; if (this.has(f, id)) return this.say(`It is on ${this.called(id)} already.`); if (f.dev) return id === 'here' ? this.fetch([f]) : this.say(`Copy it to ${this.called('here')} first.`); this.give(id, [f]); }
    // It is on its way. What became of it he hears from `ride`.
    async give(id, l) {
      const n = l.length > 1 ? some(l.length, l) : parts(l[0])[0], d = this.devices().find(q => q.id === id); this.say(d && d.state !== 'online' ? `${d.name} is away. ${l.length > 1 ? 'They go' : 'It goes'} there when it is back.` : `${n} ${l.length > 1 ? 'are' : 'is'} on ${l.length > 1 ? 'their' : 'its'} way to ${this.called(id)}.`);
      try { const job = await this.host.send(id, l.map(f => f.path), n); if (job != null) { this.sent.set(String(job), { n, l, from: 'here', to: id, many: l.length > 1 }); this.host.flying?.(); } } catch (e) { this.say(e.message); }
    }
    // Dropped on this device itself and not into a folder: it goes to Downloads, and the line that says so opens it.
    async fetch(l) {
      const down = brings(l, this.cans.here, this.cans[l[0].dev], 'copy') && (this.homes || []).find(p => /^downloads?$/i.test(last(p.path)));
      return down ? this.put(l.map(loc), down.path, 'copy', { first: parts(l[0])[0], at: 'here' }) : this.get(l);
    }
    async get(l) { const from = l[0].dev, away = l.every(f => f.dev === from) && (this.cans[from] || []).includes('get'); if (!away) return this.say(`${this.called(from)} cannot send that here yet.`); const n = l.length > 1 ? some(l.length, l) : parts(l[0])[0]; try { const job = await this.host.get(from, l.map(f => f.path), l); this.say(`${n} ${l.length > 1 ? 'are' : 'is'} on ${l.length > 1 ? 'their' : 'its'} way here.`); if (job != null) this.sent.set(String(job), { n, l, from, to: 'here', many: l.length > 1 }); } catch (e) { this.say(e.message); } }
    ride(j) {
      const id = String(j.job), s = this.sent.get(id); if (!s) return;
      if (j.state === 'moving') { if (!s.since) { s.since = Date.now(); return; } if (Date.now() - s.since > 500) this.way_(id, this.called(s.from), this.called(s.to), j.total ? clamp(j.done / j.total, 0, 1) : 0, false); return; }
      if (j.state === 'waiting') return; this.sent.delete(id); if (j.state !== 'done') return this.say(j.error || `${s.n} did not get to ${this.called(s.to)}.`);
      for (const f of s.l) if (f.on && !f.on.includes(s.to)) f.on.push(s.to); this.toast(`${s.n} ${s.many ? 'are' : 'is'} on ${this.called(s.to)} now.`);
      if (this.look && s.l.includes(this.look)) { const b = [...this.$over.querySelectorAll('.fx-to .fx-dv')].find(q => q.dataset.dv === s.to); b?.classList.replace('not', 'has'); this.links(s.to); } if (s.to === 'here' && this.at === 'here') this.load(true);
    }
    // One step up, for the title and for Android's back. False: there is nothing above.
    up() {
      if (this.$menu) this.unmenu(); else if (this.look) this.shut(); else if (this.q != null) this.do('nofind'); else if (this.tree && !this.wide) this.do('tree');
      else if (this.trash?.sure) this.do('unsure'); else if (this.trash) this.goto(''); else if (this.path) this.goto(this.levels.length > 1 ? this.levels[this.levels.length - 2].path : ''); else return false; return true;
    }
    shut(quiet) { this.look = null; this.room?.disconnect(); this.$over?.remove(); this.$over = null; this.el.classList.remove('fx-looking'); if (this.touch) this.shape(); if (!quiet) { this.host.redraw(); this.wire(); } this.toastAt(); }
    step(n) { const i = this.items.findIndex(f => f.path === this.look.path), l = this.items.length; if (l > 1) this.see1(this.items[(i + n + l) % l]); }
    // The name is written where it stands. Enter or a click elsewhere keeps it, Escape leaves it.
    write(h, f, done, still) {
      const [stem, end] = parts(f); let over = false; h.contentEditable = 'plaintext-only'; h.focus(); getSelection().selectAllChildren(h);
      const stop = async keep => { if (over) return; over = true; const t = h.textContent.replace(/\s+/g, ' ').trim(); h.contentEditable = 'false'; h.onkeydown = h.onblur = null; if (!keep || !t || t === stem) { h.textContent = stem; return done?.(null); }
        try { const d = await this.call('files_rename', { path: f.path, name: t + end }, f.dev || 'here'); this.undid(d.undo); if (!still || d.kept_both) this.toast(`${d.kept_both ? 'That name was taken. ' : ''}It is called ${parts(d.item)[0]} now.`, d.undo); done?.(d.item); } catch (e) { h.textContent = stem; this.say(e.message); done?.(null); } };
      h.onkeydown = e => { e.stopPropagation(); if (e.key === 'Enter') { e.preventDefault(); stop(true); } else if (e.key === 'Escape') stop(false); }; h.onblur = () => stop(true);
    }

    // ---------- picked up: it comes along to other folders until he puts it down
    pick(f) { const k = key(f); this.picked.has(k) ? this.picked.delete(k) : this.picked.set(k, f); this.only.delete(k); for (const t of [this.tiles.get(f.path), ...this.$piles.children]) if (t?.f) this.ring(t); this.bar(); }
    act() { const l = [...this.picked.values()]; return this.only.size ? l.filter(f => this.only.has(key(f))) : l; }
    // From here to another device it is copied where that one can take it; a move also needs that this one can move and bin, for
    // the original goes into the bin here. From another device
    // it comes into a chosen folder here where both can; from an older one only by `get`, to where what is received lies.
    cross(l, at = this.at) { return l.some(f => (f.dev || 'here') !== at); }
    across(l, way) { return l[0]?.dev ? this.at === 'here' && brings(l, this.cans.here, this.cans[l[0].dev], way) : may(l, this.can, this.cans.here, way); }
    // ---------- by finger: one low bar, black, in front of everything.
    // Something is chosen: what he holds stands left, what he can do with it right, at once. He picks it up: those go, and the bar is a
    // place to set it down again, for when he is no longer sure where it should go. Copy or Move for a straight drop is chosen by
    // passing over one of the two.
    sign() { document.body.classList.toggle('fx-mv', this.touch && !!this.air?.l && this.copyMove === 'move'); }
    over(a) {
      if (!a.l || !this.$tray) return; for (const b of this.$tray.querySelectorAll('[data-way]')) { const q = b.getBoundingClientRect(); if (b.disabled || b.dataset.way === this.copyMove || a.x < q.left || a.x > q.right || a.y < q.top) continue; this.copyMove = b.dataset.way; this.keep(); navigator.vibrate?.(12); this.lit(); this.sign(); }
    }
    lit() { const e = this.$tray; if (!e) return; e.dataset.on = this.copyMove; for (const b of e.querySelectorAll('[data-way]')) b.setAttribute('aria-pressed', b.dataset.way === this.copyMove); }
    // What may be done with these at all, wherever they end up.
    may_(l) {
      const here = this.cans.here || [], g = groups(l), any = w => g.every(q => q[0].dev ? brings(q, here, this.cans[q[0].dev], w) : here.includes(w)), copy = any('copy');
      return { move: any('move'), copy: copy || !!l[0]?.dev && !!this.takes(l, 'here'), only: !!l[0]?.dev && !copy };
    }
    // Everything he holds, wherever it came from, into this folder.
    lands(l, dir, way) {
      const go = absent(l, dir, this.at); return go.length > 0 && groups(go).every(q => { const d = q[0].dev || 'here'; return d === this.at ? d === 'here' && this.can.includes(way) && sense(q.map(f => f.path), dir, 'move') : this.across(q, way); });
    }
    async putAll(l, dir, way, at = this.at) {
      const all = absent(l, dir, at), g = groups(all), batch = g.length > 1 ? { n: g.length, got: [] } : null; for (const f of l) if (!all.includes(f)) this.picked.delete(key(f));
      for (const q of g) await this.put(q.map(loc), dir, way, { first: parts(q[0])[0], at, batch });
    }
    rest() {
      const l = this.air.l, can = this.may_(l), had = [...this.picked.values()].filter(f => !l.includes(f)), e = this.$tray = el('fx-tray fx-rest', `${had.length ? '<i class="fx-one"></i>' : ''}<span>${had.length ? `Add ${l.length > 1 ? 'them' : 'it'} to<br>the ${had.length > 1 ? `other ${had.length}` : 'other one'}` : `Hold ${l.length > 1 ? 'them' : 'it'} here<br>for later`}</span>${['move', 'copy'].map(w => `<button type="button" class="fx-do" data-way="${w}" ${can[w] ? '' : 'disabled'}>${WAYS[w][1]}<small>${WAYS[w][0]}</small></button>`).join('')}`); this.was_ = this.copyMove; if (had.length) this.pile(e.querySelector('.fx-one'), had); this.shelf(e); this.lit();
    }
    // What he holds, lying on each other: the last three as they look, the newest in front.
    pile(box, l) {
      const t = l.slice(-3); box.style.setProperty('--n', t.length); box.innerHTML = t.map(f => `<i>${this.ico(f, f.dir ? 28 : 24)}</i>`).join('');
      t.forEach((f, i) => this.picture(f, 240).then(u => { const q = box.children[i]; if (u && q) { q.innerHTML = ''; q.style.backgroundImage = `url(${u})`; } }));
    }
    hand() {
      const l = [...this.picked.values()], files = l.filter(f => !f.dir), dirs = l.filter(f => f.dir), can = this.may_(l), here = this.q == null && this.path && !can.only, ok = w => !!here && can[w] && this.lands(l, this.path, w), last_ = files[files.length - 1], five = shares(l, this.cans);
      const act = (k, name, icon, c = '', off) => `<button type="button" class="fx-do ${c}" data-do="${k}" ${off ? 'disabled' : ''}>${icon}<small>${name}</small></button>`, way = w => act(ok(w) ? w === 'move' ? 'put' : 'copy' : w === 'copy' && can.only ? 'take' : 'to' + w, `${WAYS[w][0]}${ok(w) ? ' here' : ' to'}`, WAYS[w][1], ok(w) ? w : '', !can[w]);
      const e = this.$tray = el(`fx-tray fx-hand${five ? ' five' : ''}`, `${this.spread && l.length > 1 ? `<div class="fx-hold">${l.map((f, i) => `<button type="button" data-held="${i}" aria-label="Leave ${X(f.name)} out">${this.ico(f, 30)}</button>`).join('')}</div>` : ''}<div class="fx-have"><button type="button" class="fx-x" data-do="none" aria-label="Never mind"><i>${I.x}</i></button>${last_ ? `<button type="button" class="fx-do" data-do="spread" data-stack aria-label="${files.length} chosen"><i class="fx-one"></i><small>${files.length > 1 ? `${files.length} items` : '1 item'}</small></button>` : ''}${dirs.length ? `<button type="button" class="fx-do" data-do="spread" data-stack><i class="fx-dir">${this.ico(dirs[0], 36)}</i><small>${dirs.length > 1 ? `${dirs.length} folders` : '1 folder'}</small></button>` : ''}</div>${way('move')}${way('copy')}${five ? act('share', 'Share', I.share, '', this.sharing) : ''}${l.every(f => !f.dev) && (this.cans.here || []).includes('bin') ? act('binall', 'Delete', I.bin_) : ''}${act('more', 'More', I.more, 'slim')}`);
      const q = [...e.querySelectorAll('[data-stack]')]; if (q[0]) q[0].f = last_ || dirs[0]; if (q[1]) q[1].f = dirs[0]; if (last_) this.pile(e.querySelector('.fx-one'), files); if (l.length > (this.had_ || 0)) { e.classList.add('more'); this.onward(); } this.had_ = l.length;
      [...e.querySelectorAll('[data-held]')].forEach((b, i) => { b.f = l[i]; this.picture(l[i], 240).then(u => { if (u) { b.innerHTML = ''; b.style.backgroundImage = `url(${u})`; b.style.width = clamp(shape(l[i]), .75, 1.5) * 46 + 'px'; } }); });
      this.shelf(e);
    }
    // Move or Copy where nothing can land yet: the tree comes, and the folder he opens there is where it goes.
    async where() { const l = this.act(); if (l[0]?.dev && this.at !== 'here') await this.visit('here'); if (this.q != null) this.do('nofind'); if (!this.tree) this.do('tree'); else this.say(`Open the folder ${l.length > 1 ? 'they' : 'it'} should go to.`); }
    menu() {
      if (this.$menu) return this.unmenu(); const l = [...this.picked.values()], one = l.length === 1 && l[0], row = (k, icon, t, x = '') => `<button type="button" data-do="${k}" ${x}>${icon}<span>${X(t)}</span></button>`, all = this.q == null && !this.path ? this.shown().filter(f => !f.bunch) : [...this.folders, ...this.items], left = all.some(f => !this.picked.has(key(f)));
      const m = this.$menu = el('fx-menu', `<button type="button" class="veil" data-do="more" aria-label="Close"></button><div>${left ? row('all', line('M4 12.500l4 4L16.500 8M12 16.500l.5.5L21 8.500', 2), this.path ? 'Choose everything in here' : 'Choose everything shown') : ''}${one && !one.dev && (this.cans.here || []).includes('rename') ? row('rename', I.pen, 'Rename') : ''}${l.every(f => !f.dev) ? this.devices().filter(d => d.id !== 'here').map(d => row('sendto', `<i class="fx-scrn ${d.kind === 'phone' ? 'ph' : ''}" style="--c:${root.PortalColour.main({ stops: this.stops(d.id) })}"></i>`, `Send to ${d.name}${d.state === 'offline' ? ' (off)' : ''}`, `data-to="${X(d.id)}"${d.state === 'offline' ? ' disabled' : ''}`)).join('') : ''}</div>`);
      m.style.setProperty('--up', this.$tray.offsetHeight + 'px'); m.onclick = this.click; document.body.append(m);
    }
    unmenu() { this.$menu?.remove(); this.$menu = null; }
    let_go() { this.spread = false; this.had_ = 0; this.picked.clear(); this.only.clear(); this.draw(true); }
    bar() { this.tray(); this.sign(); this.toastAt(); }
    tray() {
      this.$tray?.remove(); this.$tray = null; this.unmenu(); if (this.touch && this.air?.l) return this.rest(); const l = [...this.picked.values()]; this.el.classList.toggle('fx-holds', l.length > 0); this.host.holds(l.length > 0); if (!l.length) this.had_ = 0; if (this.trash) return this.binTray(); if (!l.length || this.air) return this.toastAt(); if (this.touch) return this.hand();
      const a = this.act(), some = a.length < l.length, from = a.map(f => f.path), can = w => this.can.includes(w), far = this.cross(a), here = this.q == null && this.path, move = here && (far ? this.across(a, 'move') : can('move') && sense(from, this.path, 'move')), copy = here && (far ? this.across(a, 'copy') : can('copy') && sense(from, this.path, 'copy') && move), take = a.length > 0 && a.every(f => f.dev) && this.takes(a, 'here'), name = l.length > 1 ? some ? `${a.length} of ${l.length} items` : `${l.length} items` : parts(l[0])[0];
      const act = (k, w, icon, c = '', off) => `<button type="button" class="fx-do ${c}" data-do="${k}" ${off ? 'disabled' : ''}>${icon}<small>${w}</small></button>`, land = { move, copy }, way = w => act(land[w] ? w === 'move' ? 'put' : 'copy' : w === 'copy' && take ? 'take' : 'to' + w, `${WAYS[w][0]}${land[w] ? ' here' : w === 'copy' && take ? ` to ${X(this.called('here'))}` : ' to'}`, WAYS[w][1], land[w] ? w : '', !land[w] && !can(w) && !(w === 'copy' && take));
      const e = this.$tray = el('fx-tray fx-hand', `<button type="button" class="fx-x" data-do="none" aria-label="Let go" title="Let go"><i>${I.x}</i></button><div class="fx-hold">${l.map((f, i) => `<button type="button" class="${some && !this.only.has(key(f)) ? 'rest' : ''}" data-held="${i}" aria-pressed="${!some || this.only.has(key(f))}" aria-label="${X(f.name)}" title="${X(f.name)}">${this.ico(f, 30)}</button>`).join('')}<span>${X(name)}</span></div>${way('move')}${way('copy')}${can('bin') && !far ? act('binall', 'Delete', I.bin_) : ''}`);
      [...e.querySelectorAll('[data-held]')].forEach((b, i) => { b.f = l[i]; this.picture(l[i], 240).then(u => { if (u) { b.innerHTML = ''; b.style.backgroundImage = `url(${u})`; b.style.width = clamp(shape(l[i]), .75, 1.5) * 46 + 'px'; } }); });
      this.shelf(e); this.toastAt();
    }

    // ---------- putting down, and taking it back
    async put(from, to, way, more = {}) {
      const at = more.at || this.at, dev = q => q?.device || 'here', cross = from.some(q => dev(q) !== at), far = at !== 'here' || cross, held = from.map(q => q.path != null ? `${q.device}|${q.path}` : q), args = far ? { from: from.map(q => ({ device: dev(q), path: bare(q) })), to: { device: at, path: to } } : { from, to }, on = cross ? this.called(at) : '', src = cross ? this.called(dev(from[0])) : from.length ? last(up(bare(from[0]))) : 'Windows'; from = from.map(bare);
      const first = more.first || last(from[0] || ''); try { const d = await this.host.cmd('files_put', { ...args, ...(way ? { how: way } : {}), ...more.args }); const j = this.jobs.get(d.job) || {}; this.jobs.set(d.job, { ...j, batch: more.batch, first, src, on, at, names: from.map(last), from, dir: to }); for (const p of held) this.picked.delete(p); this.only.clear(); this.bar(); if (j.end) this.finish(j.end); }
      catch (e) { const b = more.batch; if (!b) return this.say(e.message); b.n--; if (b.n && b.got.length === b.n) this.whole(b); else if (!b.n) this.say(e.message); b.bad = e.message; }
    }
    // To another app, by the phone's own sheet. What he chose stays chosen: he may still move or copy it. What lies on another
    // device is fetched first, and its line says so; the sheet opens by itself at the end, unless he has left the app meanwhile.
    async share(l, job) {
      if (this.sharing) return; this.busy(true);
      try { const d = await this.host.cmd('app_share_files', job ? { job } : { files: l.map(loc) }), was = d.job && this.jobs.get(d.job); if (!d.job) this.busy(false); else if (was?.end) this.shared(was.end); else { this.sharing = d.job; this.jobs.set(d.job, { ...was, share: true, name: l.length === 1 ? l[0].name : '' }); if (!this.$toast) this.way_(d.job, this.called(l.find(f => f.dev).dev), this.called('here'), 0, true); } }
      catch (e) { this.busy(false); this.say(e.message); }
    }
    busy(on) { this.sharing = on; for (const b of document.querySelectorAll('.fx-tray [data-do=share],.fx-look [data-do=share]')) b.disabled = !!on; }
    shared(d) {
      const line = this.$toast?.dataset.job === String(d.job), n = d.count, name = last(d.name || '') || this.jobs.get(d.job)?.name; this.jobs.delete(d.job); this.busy(false); if (line) { this.leaves(this.$toast); this.$toast = null; }
      if (d.state === 'failed') return this.say(unshared(d)); if (d.state !== 'done' || d.shared) return;
      this.toast('', null, `share${d.job}`, `<span role="status">${X(n > 1 ? `${n} files are` : name ? `${name} is` : 'It is')} ready to share.</span><button type="button" data-yes>Share</button><button type="button" class="fx-shut" data-no aria-label="Not now">${I.x}</button>`, () => this.share([], d.job));
    }
    job(d) {
      if (d.what === 'share') { const j = this.jobs.get(d.job); if (d.state === 'moving') { if (j?.share) this.way_(d.job, this.called(this.whose(d.from?.device || d.from)), this.called('here'), d.total ? clamp(d.done / d.total, 0, 1) : 0, true); return; } if (j?.share || this.sharing !== true) this.shared(d); else this.jobs.set(d.job, { end: d }); return; }
      const j = this.jobs.get(d.job); if (d.state !== 'moving') { if (j?.first) this.finish(d); else this.jobs.set(d.job, { ...j, end: d }); return; }
      if (!j?.first) return; j.now = d; if (!j.since) { j.since = Date.now(); return; } if (Date.now() - j.since < 500) return;   // a quick one needs no line
      const p = d.total ? clamp(d.done / d.total, 0, 1) : 0; this.way_(d.job, j.src, j.on || last(bare(d.to)), p, true);
    }
    // From where to where, and how far it is: a line between the two.
    way_(id, from, to, p, stop) { if (this.$toast?.dataset.job !== String(id)) this.toast('', null, String(id), `<span class="fx-ride"><b>${X(from)}</b><i></i><b>${X(to)}</b></span>${stop ? '<button type="button" data-stop>Stop</button>' : ''}`); this.$toast.style.setProperty('--p', p); this.$toast.querySelector('i').setAttribute('aria-label', `${Math.round(p * 100)} percent`); }
    finish(d) {
      const j = this.jobs.get(d.job); this.jobs.delete(d.job); if (d.state !== 'failed') for (const n of j.names || []) this.fresh.add(key(this.own([{ path: join(j.dir, n) }], j.at)[0]).toLowerCase());
      if (j.batch) { const b = j.batch; b.got.push(d); b.j = j; return b.got.length === b.n ? this.whole(b) : undefined; }
      this.told_(d, j);
    }
    whole(b) { const d = joined(b.got); if (b.bad) d.failed.push({ why: b.bad }); this.told_(d, b.j); }
    // A cut job goes on as a new one: what has arrived is not sent twice, and one step takes back both tries.
    async again(cuts, j, undo, seen) {
      const e = this.$toast, rest = kept(undo, cuts), batch = { n: cuts.length, got: [], carried: true, rest }, info = { ...j, batch, from: [] }; let no = '';
      if (e) { if (e.dataset.busy) return; e.dataset.busy = 1; }
      const open = [];
      for (const c of cuts) try { const d = await this.host.cmd('files_again', { id: c.id }), was = this.jobs.get(d.job) || {}; this.jobs.set(d.job, { ...was, ...info }); open.push([d.job, was.end]); } catch (x) { no = no || x.message; batch.n--; (batch.cuts = batch.cuts || []).push(c); }
      if (e) { delete e.dataset.busy; if (this.$toast === e) { e.remove(); this.$toast = null; } }
      if (!open.length) return this.toast(no.replace(/\.?$/, '.'), undo, '', null, null, { put: 'Undo', did: 'It is as it was before.', stay: seen || (() => {}), again: later(no) && (() => this.again(cuts, j, undo, seen)) });
      if (seen) seen();
      if (no) { batch.bad = no; batch.rest = kept(undo, cuts.filter(c => !batch.cuts.includes(c))); if (batch.got.length && batch.got.length === batch.n) this.whole(batch); }
      this.undos = this.undos.filter(u => u !== undo); this.last();
      for (const [id, end] of open) if (end) this.finish(end); else if (!this.$toast) this.way_(id, j.src, j.on || last(j.dir), 0, true);
    }
    told_(d, j) {
      const b = j.batch, cuts = [...(d.cuts || (d.again ? [{ id: d.again, undo: d.undo }] : [])), ...(b?.cuts && later(b.bad) ? b.cuts : [])];
      if (b?.carried) { const u = [...b.rest, ...[].concat(d.undo || [])]; d.undo = u.length > 1 ? u : u[0]; }
      this.undid(d.undo); this.toast(ended({ ...d, first: j.first, on: j.on }) + (cuts.length && d.count && !d.failed?.length ? ' The rest was cut off.' : ''), d.undo, '', null, null, { ...(b?.carried || cuts.length ? { put: 'Undo', did: 'It is as it was before.' } : undoes(d, j.first)), ...(cuts.length ? { stay: () => { for (const c of cuts) this.call('files_unfinished', { seen: [c.id] }, 'here').catch(() => {}); }, again: () => this.again(cuts, { ...j, batch: null }, d.undo) } : {}), go: this.touch && d.count && !(j.at === this.at && same(j.dir, this.path)) ? { at: j.at, path: j.dir } : null }); this.under.clear(); for (const p of this.per.values()) p.under.clear();
      // The folder he stands in was moved: he goes along with it.
      const on = d.what === 'move' && d.state === 'done' && !j.on && j.at === this.at && this.path && (j.from || []).find(p => within(this.path, p)); if (on) this.path = this.follow(this.path, on, bare(d.to));
      if (this.air) { this.branches(); return; }   // he carries the next one already: nothing moves under his hand
      this.load(true);
    }
    follow(at, from, to) { return join(to, last(from)) + cut(at).slice(cut(from).length); }
    undid(u) { if (u) this.undos.push(u); this.last(); }
    // By finger the last step keeps its sign at the top while there is one. It undoes at once and says what it did.
    last() { if (this.touch && this.q == null) this.heads(); }
    undone() { this.back(); }
    // The last thing first, as often as he likes, also when its line has gone: Put back and Ctrl+Z are the same.
    async back(u = this.undos[this.undos.length - 1]) {
      if (!u) return; const was = this.undos, w = this.told.get(u); this.undos = this.undos.filter(q => q !== u);
      try { const s = []; if (Array.isArray(u)) while (u.length) { s.push(...(await this.host.cmd('files_undo', { undo: u[u.length - 1] })).stayed || []); u.pop(); } else s.push(...(await this.host.cmd('files_undo', { undo: u })).stayed || []); this.toast(s.length ? `${s.length > 1 ? `${s.length} stay` : `${s[0]} stays`} where ${s.length > 1 ? 'they are' : 'it is'}: something changed there since.` : w?.did || 'It is as it was before.'); if (this.look) this.shut(true); this.under.clear(); this.load(true); }
      // The other device is away: the step stays, for when it is back.
      catch (e) { if (!/cannot be reached right now/.test(e.message)) return this.say(e.message); this.undos = was.includes(u) ? was : [...was, u]; this.toast(e.message, u, '', null, null, { ...w, go: null }); }
      this.last();
    }
    async bin(l, sure) {
      const items = l.map(f => f.path), many = l.length > 1, name = many ? some(l.length, l) : l[0].name;
      try {
        if (!sure) { const q = await this.host.cmd('files_bin_ask', { items }); if (q.in_kept) return this.toast('', null, '', `<span role="alert"><b>${X(name)}</b> ${many ? 'are' : 'is'} in a folder your devices keep the same. ${many ? 'They' : 'It'} will go from those devices too.</span><button type="button" data-yes>Delete</button><button type="button" data-no>Keep</button>`, () => this.bin(l, true)); }
        const d = await this.host.cmd('files_bin', { items }), bad = d.failed || []; this.undid(d.undo); for (const f of l) this.picked.delete(key(f)); if (this.look && d.count) this.shut(true);
        this.toast(!d.count ? bad[0]?.why || 'That did not work.' : `${d.count > 1 ? `${some(d.count, l)} are` : `${many ? 'One' : name} is`} in ${this.host.bin || 'the Recycle Bin'}.${bad.length ? ` ${bad.length} stayed: ${bad[0].why}` : ''}`, d.undo, '', null, null, { go: d.count && this.bin_ ? { trash: this.host.bin } : null }); this.under.clear(); this.load(true);
      } catch (e) { this.say(e.message); }
    }
    // `go`: the folder it speaks of; a tap on the words opens it.
    // `put`: what the button does; `did`: what it did.
    toast(t, undo, job = '', html, yes, more = {}) {
      const { go, put = 'Undo', stay, again } = more, word = go && (go.trash || last(go.path)); if (undo) this.told.set(undo, more); this.leaves(this.$toast); clearTimeout(this.tt); const e = this.$toast = el('fx-toast', html || `<span role="status">${go ? X(t).replace(`in ${X(word)}`, `in <u>${X(word)}</u>`) : X(t)}</span>${undo ? `<button type="button" data-undo>${X(put)}</button>` : ''}${again ? '<button type="button" data-again>Carry on</button>' : ''}${stay ? `<button type="button" class="fx-shut" data-shut aria-label="Leave it so">${I.x}</button>` : ''}`); if (job) e.dataset.job = job; e.classList.toggle('fx-two', !!(undo && again));
      e.onclick = q => { const b = q.target.closest('button'); if (!b) { if (go && q.target.closest('span')) { e.remove(); this.$toast = null; if (go.trash) return this.trashed(); if (this.look) this.shut(true); this.tree = this.wide && this.tree; if (go.at !== this.at) { this.to(go.at); this.host.redraw(); } this.goto(go.path); } return; } const s = b.dataset; if ('again' in s) return again(); if (stay) stay(); if ('undo' in s) this.back(undo); else if ('stop' in s) this.host.cmd('files_cancel', { job }); else { e.remove(); this.$toast = null; if ('yes' in s) yes(); } };
      this.shelf(e); this.toastAt(); e.dataset.note = undo && this.touch && !stay ? 1 : ''; if (!job && !yes && !stay && !e.dataset.note) this.tt = setTimeout(() => { this.leaves(e); if (this.$toast === e) this.$toast = null; }, Math.max(undo ? 9000 : 6000, t.length * 90));
    }
    // Words that told him something fade as they came.
    // By finger its strip stays deaf for a moment after it is gone: a thumb on its way to it must not open the file below.
    leaves(e) {
      if (e?.isConnected && this.touch && !this.$tray) { const s = el('fx-deaf'); s.style.height = e.offsetHeight + 'px'; document.body.append(s); setTimeout(() => s.remove(), 600); }
      if (!e?.isConnected || !e.animate || matchMedia('(prefers-reduced-motion:reduce)').matches) return e?.remove(); e.style.pointerEvents = 'none'; e.animate([{ opacity: 1 }, { opacity: 0, translate: this.touch ? '0 6px' : '-50% 6px' }], { duration: 220, easing: 'ease-in', fill: 'forwards' }).onfinish = () => e.remove();
    }
    // A note with Undo stays until he goes on with something else.
    onward() { if (this.$toast?.dataset.note !== '1') return; this.leaves(this.$toast); this.$toast = null; }
    shelf(e) { document.body.append(e); if (e === this.$tray) { e.onclick = this.click; e.onpointerdown = this.grab; } }
    toastAt() { this.$toast?.style.setProperty('--up', (this.touch ? this.$tray?.isConnected ? this.$tray.offsetHeight : 0 : this.$tray?.isConnected ? this.$tray.offsetHeight + 10 : 14) + 'px'); this.$toast?.classList.toggle('over', !!this.$tray?.isConnected); this.el.classList.toggle('fx-noted', !!this.$toast); }
    gone() { this.unmenu(); document.body.classList.remove('fx-mv'); document.body.classList.remove('fx-line'); this.$tray?.remove(); this.$tray = null; if (this.$toast && !this.$toast.dataset.job) { this.$toast.remove(); this.$toast = null; } this.host.holds(false); }

    // ---------- in the air: a closed folder he rests on opens, so he gets as deep as he likes without letting go
    lift(l, n) { this.air = { l, n, home: { path: this.path, at: this.at, tree: this.tree }, opens: new Map([[this.at, new Set(this.open)]]), x: 0, y: 0, key: '' }; document.body.classList.add('fx-air'); this.$tray?.remove(); if (this.touch) this.tray(); this.sign(); if (this.touch && this.$toast && !this.$toast.dataset.job) { clearTimeout(this.tt); this.leaves(this.$toast); this.$toast = null; } if (this.look) this.shut(true); }
    aim(x, y) {
      const e = document.elementFromPoint(x, y); if (!e) return null; if (this.touch && e.closest('.fx-tray')) return { rest: true }; const d = e.closest('.stand .dev[data-id]'); if (d) return d.dataset.id === 'here' ? null : { e: d, dev: d.dataset.id }; const v = e.closest('.fx-dv'); if (v) return { e: v, dev: v.dataset.dv };
      if (this.touch ? !this.el.contains(e) : !e.closest('.panel')?.contains(this.el)) return null; const t = e.closest('[data-tree],[data-go]') || e.closest('.fx-tr')?.querySelector('[data-tree]') || e.closest('.fx-pile[data-pile]')?.querySelector('[data-go]'); const p = t && (t.dataset.tree ?? t.dataset.go);
      // An older device cannot be told a folder: wherever he lets go in its drawer, it goes to that device, and the label says so.
      // What comes from another device likewise goes to this one, not into a chosen folder.
      if (this.touch && this.air?.l && (this.at !== 'here' ? !this.can.includes('copy') && this.tree && e.closest('.fx-side') : this.air.l.every(f => f.dev) && !this.across(this.air.l, 'copy') && (e.closest('.fx-side') || this.$main.contains(e))) && this.takes(this.air.l, this.at)) return { e: e.closest('.fx-side') ? this.$side : this.$main, dev: this.at };
      return p ? { e: t.closest('.fx-pile') || t, dir: p, tree: 'tree' in t.dataset } : this.path && this.q == null && (this.touch ? this.$main.contains(e) : !e.closest('.fx-side')) ? { e: this.$main, dir: this.path, page: true } : null;
    }
    float(x, y, k) {
      const a = this.air; if (!a) return; Object.assign(a, { x, y, k }); if (this.touch) this.over(a); const t = this.aim(x, y); this.$tray?.classList.toggle('on', !!t?.rest);
      if (t?.rest) { clearTimeout(a.wait); clearTimeout(a.pull); Object.assign(a, { goal: t, key: '', edge: '' }); for (const q of document.querySelectorAll('.fx-drop,.fx-soon')) q.classList.remove('fx-drop', 'fx-soon'); return this.tell({ ...a, goal: null }); }
      const from = a.l ? a.l.map(f => f.path) : null, far = !!a.l && this.cross(a.l), way = !t || t.dev ? '' : this.touch && from ? this.copyMove === 'move' && !this.lands(a.l, t.dir, 'move') && this.lands(a.l, t.dir, 'copy') ? 'copy' : this.copyMove : from && !far ? how(from, t.dir, k) : 'copy';
      for (const q of document.querySelectorAll('.fx-drop,.fx-soon')) if (q !== t?.e) q.classList.remove('fx-drop', 'fx-soon');
      a.goal = !t ? null : t.dev ? from && this.takes(a.l, t.dev) : this.touch && from ? this.lands(a.l, t.dir, way) ? { dir: t.dir, way, tree: t.tree } : null : far ? this.across(a.l, way) ? { dir: t.dir, way, tree: t.tree } : null : !from || sense(from, t.dir, this.touch ? 'move' : way) && this.can.includes(way) ? { dir: t.dir, way, tree: t.tree } : null;
      if (t && !t.page) t.e.classList.toggle('fx-drop', !!a.goal || !t.dev || this.touch && t.dev !== this.at && this.opens(t.dev)); this.tell(a); if (this.touch) this.edge(a);
      const key = !t || t.page ? '' : t.dev ? this.touch ? 'v' + t.dev : '' : (t.tree ? 't' : 'g') + t.dir; if (a.far && Math.hypot(x - a.far[0], y - a.far[1]) < 14) return; a.far = null; if (key === a.key) return; a.key = key; clearTimeout(a.wait);
      const shut = key && (t.dev ? t.dev !== this.at && this.opens(t.dev) : (t.tree ? !this.open.has(cut(t.dir).toLowerCase()) && [...this.under.values()].flat().some(f => same(f.path, t.dir) && f.inside) : !same(t.dir, this.path)) && !(from && !far && from.some(p => within(t.dir, p))));
      if (shut) { t.e.classList.add('fx-soon'); a.wait = setTimeout(() => { a.key = ''; a.far = [a.x, a.y]; if (t.dev) { this.to(t.dev); this.host.redraw(); this.draw(); this.load().then(() => this.float(a.x, a.y, a.k)); } else if (t.tree) { this.open.add(cut(t.dir).toLowerCase()); this.branches(); } else this.goto(t.dir).then(() => this.float(a.x, a.y, a.k)); }, 650); }
    }
    // A device that is touched with something in the hand: it is sent there, or, from another device, comes here.
    takes(l, dev) { return l.every(f => !f.dev) ? dev !== 'here' && { dev } : dev === 'here' && l.every(f => f.dev === l[0].dev) && ['get', 'copy_out'].some(c => (this.cans[l[0].dev] || []).includes(c)) ? { dev } : null; }
    // Upright: carried to the left edge the drawer comes out to meet him; over the files that still show it goes back in. The finger's
    // place decides, never what lies under it, or the drawer would flap.
    edge(a) {
      if (this.wide || !a.l || this.q != null) return; const o = this.el.getBoundingClientRect(), top = this.$thread.getBoundingClientRect().bottom, w = this.$side.offsetWidth, want = !this.tree && a.x < o.left + 26 && a.y > top ? 'out' : this.tree && a.x > o.left + w + 12 && a.y > top ? 'in' : '';
      if (want === a.edge) return; clearTimeout(a.pull); a.edge = want; if (want) a.pull = setTimeout(() => { if (this.air !== a) return; this.tree = want === 'out'; a.edge = ''; this.heads(); this.shape(); this.wire(); if (this.tree) this.branches(); else this.float(a.x, a.y, a.k); }, want === 'out' ? 260 : 420);
    }
    tell(a) {
      // By finger the row in the tree says it itself, at its end: a label in the air would lie on the names above it.
      const g = a.goal, r0 = this.touch && g?.dir && !g.page && document.querySelector('.fx-side .fx-tn.fx-drop')?.parentElement; for (const q of document.querySelectorAll('.fx-tr[data-says]')) if (q !== r0) delete q.dataset.says;
      if (r0) { r0.dataset.way = g.way; r0.dataset.says = (g.way === 'copy' ? 'Copy' : 'Move') + (this.wide ? '' : ' here'); } if (!g || r0) { this.$where?.remove(); this.$where = null; return; } const e = this.$where || (this.$where = document.body.appendChild(el('fx-where'))), n = a.l ? a.l.length : a.n;
      const there = this.touch && this.at !== a.home.at ? `<span>on ${X(this.called(this.at))}</span>` : '', s = g.dev === 'here' ? `<span>Copy ${n > 1 ? n + ' ' : ''}to</span><b>${X(this.called('here'))}</b>` : g.dev ? `<span>${this.touch ? 'Copy' : 'Send'} ${n > 1 ? n + ' ' : ''}to</span><b>${X(this.host.name(g.dev))}</b>` : `<span>${g.way === 'link' ? n > 1 ? `${n} shortcuts in` : 'Shortcut in' : `${g.way === 'copy' ? 'Copy' : 'Move'} ${n > 1 ? n + ' ' : ''}to`}</span><b>${X(last(g.dir))}</b>${there}`; if (a.said !== s) e.innerHTML = a.said = s; else if (!e.innerHTML) e.innerHTML = s;
      const w = e.offsetWidth, r = a.x + (a.l ? 96 : 16), turn = this.touch ? a.x + 92 > innerWidth ? 96 : -4 : 14; e.style.transform = `translate(${r + w < innerWidth - 8 ? r : Math.max(8, a.x - turn - w)}px,${Math.max(8, a.y - (this.touch && a.l && r + w >= innerWidth - 8 && a.x - turn - w < 8 ? 112 : this.touch && a.l ? 62 : 50))}px)`;
    }
    land(ok) {
      const a = this.air; if (!a) return null; clearTimeout(a.wait); this.air = null; document.body.classList.remove('fx-air'); this.$where?.remove(); this.$where = null; for (const q of document.querySelectorAll('.fx-drop,.fx-soon')) q.classList.remove('fx-drop', 'fx-soon'); for (const q of document.querySelectorAll('.fx-tr[data-says]')) delete q.dataset.says;
      clearTimeout(a.pull); const g = ok ? a.goal : null, h = a.home;
      // What opened under his hand folds again, but for the way to where he put it.
      for (const [at, was] of a.opens) { const open = at === this.at ? this.open : this.per.get(at)?.open; for (const p of [...open || []]) if (!was.has(p) && !(g?.dir && at === this.at && within(g.dir, p))) open.delete(p); }
      // By finger, what he let go of in the tree or on a device went there; he himself stays where he took it, for the next one.
      if (g) g.at = this.at; const home = !g || this.touch && (g.dev || g.tree);
      if (home && (this.at !== h.at || !same(this.path, h.path))) { this.to(h.at); this.goto(h.path); this.tree = g ? this.wide && h.tree : h.tree; } else if (this.touch && !this.wide) this.tree = g ? false : h.tree;
      if (this.touch) { this.devs(); this.heads(); } this.shape(); this.wire(); if (this.tree) this.branches(); this.bar(); if (this.touch) this.host.redraw(); return g;
    }
    // Files that Windows carries over the window: app.js hears of them, because a page is not told where they lie.
    outside(type, x, y, n, ticket, names) {
      if (type === 'leave') { this.land(false); return true; } if (!this.known || !this.el.isConnected || !this.can.includes('copy')) return false;
      if (!this.air) this.lift(null, n); if (n) this.air.n = n; this.float(x, y, {}); if (type !== 'drop') return !!this.air.goal;
      const g = this.air.goal; if (!g?.dir || !ticket) { this.land(false); return false; } this.land(true); this.put([], g.dir, 'copy', { args: { ticket }, first: names[0] }); return true;     // from outside it is always copied: nothing of his leaves its place without his seeing it
    }

    // ---------- hands
    wires() {
      addEventListener('scroll', e => { if (e.target === this.pane) this.nearly(); }, { capture: true, passive: true });
      const R = this.el, on = (n, f, o) => R.addEventListener(n, f, o); let dg = null, held = 0, fin = null, sw = null, pinch = 0;
      // ---------- by finger. He holds a thing until it is picked up, and carries it without letting go. A finger belongs to the
      // element it came down on, and that one may go while he carries (a folder opens, the tray goes): so its own movements are listened
      // to on it, and the pointer is given to the page itself. Then nothing is lost in midair.
      const off = () => { clearTimeout(fin?.t); fin = null; }, grip = e => { try { document.body.setPointerCapture(e.pointerId); } catch { /* it has let go already */ } };
      const press = (e, f, now) => {
        off(); if (!e.isPrimary) return; const me = fin = { f, x: e.clientX, y: e.clientY, id: e.pointerId }; e.target.addEventListener('touchmove', q => { if (me.live && q.cancelable) q.preventDefault(); }, { passive: false });
        if (now) { me.solo = now === 'one'; dg = { f, x: me.x, y: me.y, by: me }; return; }
        me.t = setTimeout(() => { if (fin !== me || this.air) return; me.live = true; held = 1; me.had = this.picked.has(key(f)); me.solo = !me.had; if (!me.had) this.pick(f); navigator.vibrate?.(12); grip(e); dg = { f, x: me.x, y: me.y, by: me }; }, 420);
      };
      const reach = d => Math.hypot(d[0].clientX - d[1].clientX, d[0].clientY - d[1].clientY);
      if (this.touch) {
        on('scroll', () => { if (fin && !fin.live) off(); }, true);
        on('pointerdown', e => { const page = this.look && e.target.closest('.fx-stage'); sw = page || this.tree && !this.wide && e.target.closest('.fx-side,.fx-veil') ? { x: e.clientX, y: e.clientY, page } : null; });
        on('pointermove', e => { if (!sw || dg || (sw.page ? Math.abs(e.clientX - sw.x) < 36 : e.clientX - sw.x > -36) || Math.abs(e.clientY - sw.y) > 30) return; const page = sw.page, left = e.clientX < sw.x; sw = null; off(); held = 1; setTimeout(() => { held = 0; }, 300); if (page) this.step(left ? 1 : -1); else this.do('tree'); });
        on('touchmove', e => { if (e.touches.length !== 2 || this.look || this.air) return; e.preventDefault(); off(); const d = reach(e.touches); pinch ||= d; if (Math.abs(d / pinch - 1) > .12) { this.H = clamp(this.H * d / pinch, 74, 240); pinch = d; this.keep(); this.grid(); } }, { passive: false });
        on('touchend', () => { pinch = 0; });
      }
      const click = e => {
        const b = e.target.closest('button') || !e.target.isContentEditable && e.target.closest('.fx-pile')?.firstElementChild; if (!b || held) return; const s = b.dataset; if (!('undo' in s)) this.onward(); if (s.dv != null) return this.visit(s.dv); const t = b.closest('.fx-t,.fx-pile');
        if ('ring' in s) return this.pick(t.f);
        if (s.go != null) { if (t && (e.ctrlKey || t.f && this.picked.has(key(t.f)))) return this.pick(t.f); return this.goto(s.go); }
        if (s.tree) { const k = cut(s.tree).toLowerCase(); if (same(s.tree, this.path) && this.wide) { this.open.has(k) ? this.open.delete(k) : this.open.add(k); return this.branches(); } this.open.add(k); return this.goto(s.tree); }
        if (s.fold) { const k = cut(s.fold).toLowerCase(); this.open.has(k) ? this.open.delete(k) : this.open.add(k); return this.branches(); }
        if (s.kind) { this.kind = this.kind === s.kind ? '' : s.kind; return this.load(); }
        if (s.del) { const g = this.trash.got; g.has(s.del) ? g.delete(s.del) : g.add(s.del); this.trash.sure = false; b.setAttribute('aria-pressed', g.has(s.del)); return this.bar(); }
        if (s.held && this.touch) return this.pick(b.f);
        if (s.to) { const l = this.act(); this.let_go(); return this.give(s.to, l); }
        if (s.held) { const p = key(b.f); this.only.has(p) ? this.only.delete(p) : this.only.add(p); if (this.only.size === this.picked.size) this.only.clear(); return this.bar(); }
        if (s.step) return this.step(+s.step);
        if (b.matches('.fx-tb')) return this.picked.size || e.ctrlKey ? this.pick(t.f) : this.see1(t.f);
        this.do(s.do, b);
      };
      on('click', click); this.click = click;
      on('dblclick', e => { if (this.look && e.target.closest('.fx-look') && !e.target.closest('header,.fx-acts') && performance.now() - this.t0 < 600) this.do('open'); });
      on('contextmenu', e => { const t = e.target.closest('.fx-t,.fx-pile,.fx-tr'); if (t?.f) { e.preventDefault(); if (!fin && e.pointerType !== 'touch') this.pick(t.f); } });
      this.$tools?.addEventListener('input', e => type(e)); on('input', e => type(e)); const type = e => { if (e.target.matches('.fx-find input')) { this.q = e.target.value; clearTimeout(this.ft); this.ft = setTimeout(() => this.load(), 120); } };
      on('wheel', e => { if (!e.ctrlKey || this.look) return; e.preventDefault(); this.H = clamp(this.H * (e.deltaY < 0 ? 1.15 : .87), 76, 300); this.keep(); this.grid(); }, { passive: false });
      on('pointerdown', e => {
        if (e.target.closest('.fx-grip')) { const x0 = e.clientX, w0 = this.tw, mv = q => { this.tw = clamp(w0 + q.clientX - x0, 170, 420); R.style.setProperty('--tw', this.tw + 'px'); }; e.preventDefault(); addEventListener('pointermove', mv); addEventListener('pointerup', () => { removeEventListener('pointermove', mv); this.keep(); }, { once: true }); return; }
        const t = e.target.closest('.fx-t,.fx-pile,.fx-tr'); held = 0; if (e.pointerType !== 'mouse' && this.touch) { if (t?.f && !e.target.closest('.fx-tf') && !e.target.isContentEditable) press(e, t.f); return; } if (e.button === 0 && t?.f && !e.target.closest('.ck,.fx-tf') && !e.target.isContentEditable) { e.preventDefault(); dg = { f: t.f, x: e.clientX, y: e.clientY }; }
      });
      this.grab = e => { const b = e.target.closest('[data-held],[data-stack]'); if (b && e.button === 0) { held = 0; if (e.pointerType !== 'mouse' && this.touch) return press(e, b.f, 'held' in b.dataset ? 'one' : 'all'); dg = { f: b.f, x: e.clientX, y: e.clientY }; } };
      const end = (e, ok) => {
        const was = fin; off(); if (was?.live) setTimeout(() => { held = 0; }, 350); if (!dg) return; const d = dg; dg = null; if (!d.on) { if (ok && was?.had) this.pick(d.f); return; } d.on.remove(); held = 1; setTimeout(() => { held = 0; }, was ? 350 : 0); if (ok) this.float(e.clientX, e.clientY, e); const g = this.land(ok); if (!g) return; if (g.rest) { for (const f of d.l) this.picked.set(key(f), f); this.only.clear(); this.copyMove = this.was_; this.keep(); this.draw(true); return; } const from = d.l.map(loc);
        if (g.dev && this.touch) { g.dev === 'here' ? this.fetch(d.l) : this.give(g.dev, d.l); for (const f of d.l) this.picked.delete(key(f)); this.bar(); this.draw(true); } else if (g.dev) { this.host.send(g.dev, from, d.l.length > 1 ? `${d.l.length} files` : d.l[0].name); for (const p of from) this.picked.delete(p); this.bar(); } else if (this.touch) this.putAll(d.l, g.dir, g.way, g.at); else this.put(from, g.dir, g.way, { first: parts(d.l[0])[0], at: g.at });
      };
      addEventListener('pointerup', e => end(e, true)); addEventListener('pointercancel', e => end(e, false)); addEventListener('blur', () => dg?.on && end({}, false));
      addEventListener('pointermove', e => {
        if (fin && !fin.live && !dg && Math.hypot(e.clientX - fin.x, e.clientY - fin.y) > 10) off(); if (!dg) return; if (!(e.buttons & 1)) return end(e, false); if (!dg.on) {
          if (Math.hypot(e.clientX - dg.x, e.clientY - dg.y) < 8) return; const l = this.act(); dg.l = !dg.by?.solo && this.picked.has(key(dg.f)) && l.some(f => key(f) === key(dg.f)) ? l : [dg.f]; if (dg.by) { dg.by.live = true; grip(e); } const t = this.tiles.get(dg.f.path)?.querySelector('.fx-v.has');
          dg.on = document.body.appendChild(el('fx-ghost-pic', `${t ? '' : this.ico(dg.f, 38)}${dg.l.length > 1 ? `<b>${dg.l.length}</b>` : ''}`, 'i')); if (t) dg.on.style.backgroundImage = t.style.backgroundImage; this.lift(dg.l); this.roll();
        }
        // out of the window: Windows carries it on, but only what it may take (a file that arrived here)
        if (!this.touch && (e.clientX < 0 || e.clientY < 0 || e.clientX >= innerWidth || e.clientY >= innerHeight)) { if (this.can.includes('drag')) { const l = dg.l.map(f => f.path); dg.on.remove(); dg = null; this.land(false); this.host.drag(l); return; } const f = dg.l.length === 1 && dg.l[0]; if (f && !f.dir && this.host.received(f.path)) { dg.on.remove(); dg = null; this.land(false); this.host.out(f.name); return; } }
        // Over the names of the tree it is small, so that it lies on one row at most.
        const low = this.touch && !!document.elementFromPoint(e.clientX, e.clientY)?.closest('.fx-side'); dg.on.classList.toggle('low', low);
        dg.on.style.transform = low ? `translate(${Math.min(e.clientX + 16, innerWidth - 52)}px,${e.clientY - 54}px)` : `translate(${e.clientX + 14 + 78 > innerWidth ? e.clientX - 86 : e.clientX + 14}px,${e.clientY - (this.touch ? 68 : 56)}px)`; this.float(e.clientX, e.clientY, e);
      });
      for (const n of ['keydown', 'keyup']) addEventListener(n, e => { if (this.air && dg?.on && /^(Control|Shift|Alt)$/.test(e.key)) { e.preventDefault(); this.float(this.air.x, this.air.y, e); } });
      addEventListener('keydown', e => {
        if (!R.isConnected || e.defaultPrevented) return; const typing = e.target.closest?.('input,textarea,[contenteditable="plaintext-only"]'), k = e.key;
        if (k === 'Escape') { if (dg?.on) return end(e, false); if (this.look) return this.shut(); if (this.q != null) return this.do('nofind'); if (this.picked.size) return this.let_go(); return; } if (typing || document.querySelector('#joy')) return;
        if (e.ctrlKey && !e.shiftKey && k.toLowerCase() === 'z') { e.preventDefault(); this.back(); } else if (e.ctrlKey && k.toLowerCase() === 'f') { e.preventDefault(); this.do('find'); }
        else if (k === 'Delete' && this.can.includes('bin')) { const l = this.look ? [this.look] : this.act(); if (l.length) this.bin(l); } else if (k === 'F2' && this.look) this.do('name'); else if (this.look && (k === 'ArrowLeft' || k === 'ArrowRight')) this.step(k === 'ArrowLeft' ? -1 : 1);
        else if (k === 'Backspace' || (e.altKey && k === 'ArrowUp')) { if (this.look) this.shut(); else if (this.path) this.goto(this.levels.length > 1 ? this.levels[this.levels.length - 2].path : ''); }
      });
    }
    // Near the upper and lower edge the list goes on by itself while he carries.
    // Only when he stays there: on his way to the bar below it must not slide away under him.
    roll() { let still = 0; const go = () => { const a = this.air; if (!a) return; const p = document.elementFromPoint(a.x, a.y)?.closest(this.touch ? '.fx-side,.fx-main' : '.fx-side,.panel'); if (p) { const r = p.getBoundingClientRect(), low = Math.min(r.bottom, this.touch && this.$tray ? this.$tray.getBoundingClientRect().top : r.bottom), v = a.y < r.top + 34 ? -8 : a.y > low - 34 ? 8 : 0, s = p.scrollTop; still = v && p === a.pane_ ? still + 1 : 0; a.pane_ = p; if (still > (this.touch ? 22 : 0)) { p.scrollTop += v; if (p.scrollTop !== s) this.float(a.x, a.y, a.k); } } else still = 0; requestAnimationFrame(go); }; requestAnimationFrame(go); }
    // A device up there was clicked: with a file open or some in his hand, that sends them.
    device(id) { const l = this.look ? [this.look] : this.act(); if (!l.length || !this.el.isConnected) return false; this.host.send(id, l.map(f => f.path), l.length > 1 ? `${l.length} files` : l[0].name); if (this.look) this.shut(true); this.picked.clear(); this.only.clear(); this.bar(); return true; }
    do(what) {
      const f = this.look, redo = i => { if (i) { this.tiles.delete(f.path); this.look = i; this.see1(i); this.load(true); } };
      ({
        shut: () => this.shut(), open: () => f && this.can.includes('open') && this.call('files_open', { path: f.path }, f.dev || 'here').catch(e => this.say(e.message)), get: () => this.fetch([f]), take: () => { const l = this.act(); this.fetch(l); for (const q of l) this.picked.delete(key(q)); this.only.clear(); this.draw(true); }, name: () => this.write(this.$over.querySelector('h2'), f, redo), carry: () => { this.picked.set(key(f), f); this.shut(); this.draw(true); }, share: () => this.share(f ? [f] : this.act()), bin: () => this.bin([f]), binall: () => this.bin(this.act()), none: () => this.let_go(),
        put: () => this.touch ? this.putAll(this.act(), this.path, 'move') : this.put(this.act().map(loc), this.path, 'move', { first: parts(this.act()[0])[0] }), copy: () => this.touch ? this.putAll(this.act(), this.path, 'copy') : this.put(this.act().map(loc), this.path, 'copy', { first: parts(this.act()[0])[0] }),
        find: () => { if (this.look) this.shut(true); this.trash = null; this.q = ''; this.kind = ''; this.count = null; this.host.redraw(); this.draw(true); (this.$tools || this.$head).querySelector('input').focus(); this.load(true); }, nofind: () => { this.q = null; this.kind = ''; this.host.redraw(); this.head(); if (this.touch) this.draw(true); this.load(); },
        tree: () => { this.tree = !this.tree; this.keep(); this.head(); this.shape(); this.w = this.$grid.clientWidth; this.grid(); this.wire(); if (this.tree) this.branches(); },
        pin: () => { const has = this.pins.some(p => same(p, this.path)); this.pins = has ? this.pins.filter(p => !same(p, this.path)) : [...this.pins, this.path]; this.keep(); this.head(); this.branches(); },
        spread: () => { if (this.picked.size < 2) return; this.spread = !this.spread; this.bar(); }, more: () => this.menu(), tomove: () => this.where(), tocopy: () => this.where(), all: () => { for (const q of this.q == null && !this.path ? this.shown().filter(f => !f.bunch) : [...this.folders, ...this.items]) this.picked.set(key(q), q); this.draw(true); }, rename: () => { const q = this.act()[0]; this.let_go(); this.see1(q); setTimeout(() => this.look === q && this.do('name'), 60); },
        undone: () => this.undone(), trashed: () => this.trashed(), sure: () => { this.trash.sure = Date.now(); this.bar(); }, unsure: () => { this.trash.sure = false; this.bar(); }, erase: () => this.erase(), restore: () => this.restore(),
        newdir: async () => { try { const d = await this.call('files_new_folder', { path: this.path, name: 'New folder' }); this.undid(d.undo); await this.load(true); const b = [...this.$piles.children].find(q => q.dataset.pile === d.item.path), h = b?.querySelector('b'); if (!h) return; b.scrollIntoView({ block: 'nearest', inline: 'nearest' }); this.write(h, d.item, () => this.load(true), true); } catch (e) { this.say(e.message); } },
        addplace: async () => { const was = new Set(this.places.map(p => p.path)); if (!await this.host.addPlace()) return; await this.load(true); const n = this.places.find(p => !was.has(p.path)); if (n) this.toast(`${n.name} is here now. Your own devices can look into it too.`); }
      })[what]?.();
    }
  }
  root.PortalExplorer = { rules, start: host => new Explorer(host) };
})(typeof window === 'undefined' ? globalThis : window);
