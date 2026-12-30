// The Files page of the PC: this PC's own files, drawn as pictures, and everything one does with them (CONTRACT of the
// engine: tasks/jobs/FILES-1_file_explorer.md). The engine decides what may be shown and what a copy, a move or a step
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
  const disk = p => (/^(?:[a-z]:|[\\/]{2}[^\\/]+[\\/][^\\/]+)/i.exec(p) || [''])[0].toLowerCase();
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
    const n = j.count || 0, to = last(j.to), one = j.first || 'It', bad = (j.failed || []).length, both = (j.kept_both || []).length;
    const why = bad ? (j.failed[0].why || '').replace(/\.?$/, '.') : '';
    if (!n) return j.state === 'stopped' ? 'Stopped. Nothing was changed.' : why || 'That did not work.';
    const what = j.what === 'link' ? n > 1 ? `${n} shortcuts are` : `A shortcut to ${one} is` : n > 1 ? `${n} are` : `${one} is`;
    return `${j.state === 'stopped' ? 'Stopped. ' : ''}${what} ${j.what === 'copy' ? 'also ' : ''}in ${to} now.${both ? both > 1 ? ` ${both} names were taken, so both are kept.` : ' That name was taken, so both are kept.' : ''}${bad ? ` ${bad > 1 ? `${bad} did` : 'One did'} not go: ${why}` : ''}`;
  }
  const some = (n, l) => `${n} ${l.every(f => !f.dir) ? 'files' : l.every(f => f.dir) ? 'folders' : 'things'}`;
  const rules = { some, plain, NAMES, cut, same, up, last, within, disk, how, sense, parts, size, when, length, shape, rows, ended };
  if (typeof module === 'object' && module.exports) module.exports = rules;
  if (typeof document === 'undefined') return;

  // ---------- the page
  const line = (d, w = 1.9) => `<svg class="fx-ln" viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path d="${d}" stroke-width="${w}"/></svg>`;
  const I = {
    back: line('M14.500 5 7.500 12l7 7', 2.2), next: line('M9.500 5l7 7-7 7', 2.2), find: line('M10.500 17a6.500 6.500 0 1 0 0-13 6.500 6.500 0 0 0 0 13zM15.400 15.400 20.500 20.500', 2.1), x: line('M6 6l12 12M18 6 6 18', 2),
    trash: line('M4 6.500h16M9 6.300V4.200h6v2.100M6.200 6.500l1 13.300h9.600l1-13.300M10 10.500v5.500M14 10.500v5.500'), pen: line('M4 20l1.200-4.600L16.500 4.100l3.400 3.400L8.600 18.800zM14 6.600l3.400 3.400'),
    move: line('M3 7.500a2 2 0 0 1 2-2h4l2 2.300h8a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM9 14h6.500M13 11.300l2.700 2.700L13 16.700'),
    tree: line('M5 3v13.500a2.500 2.500 0 0 0 2.500 2.500H11M5 9.500a2.500 2.500 0 0 0 2.500 2.500H11M14.500 12H20M14.500 19H20M9.500 5H20'), pin: line('M9 3.500h6M10 3.500v5.800L7 13v1.700h10V13l-3-3.700V3.500M12 14.700v6')
  };
  const KEEP = 'joyportal.files', PAGE = 120, el = (cls, html = '', tag = 'div') => { const e = document.createElement(tag); e.className = cls; e.innerHTML = html; return e; };

  class Explorer {
    constructor(host) {
      Object.assign(this, { host, el: el('fx'), known: false, path: '', levels: [], items: [], folders: [], places: [], can: [], picked: new Map(), only: new Set(), tiles: new Map(), pics: new Map(), open: new Set(), under: new Map(), jobs: new Map(), undos: [], fresh: new Set(), tree: false, q: null, kind: '', H: 132, tw: 230, pins: [], recent: [] });
      try { const k = JSON.parse(localStorage.getItem(KEEP)) || {}; for (const n of ['H', 'tw', 'tree', 'pins', 'recent']) if (typeof k[n] === typeof this[n]) this[n] = k[n]; } catch { /* the first time */ }
      this.el.innerHTML = '<span class="fx-defs" aria-hidden="true"></span><div class="fx-head"></div><div class="fx-split"><aside class="fx-side"></aside><i class="fx-grip"></i><div class="fx-main"><div class="fx-piles"></div><div class="fx-grid"></div><p class="fx-none"></p></div></div>';
      for (const n of ['defs', 'head', 'side', 'main', 'piles', 'grid', 'none']) this['$' + n] = this.el.querySelector('.fx-' + n);
      this.see = new IntersectionObserver(l => l.forEach(e => e.isIntersecting ? this.ask(e.target) : this.drop(e.target)), { rootMargin: '260px' });
      new ResizeObserver(() => { const w = this.$grid.clientWidth; if (w && w !== this.w) { this.w = w; this.shape(); this.grid(); this.wire(); } }).observe(this.el);
      this.wires();
      host.on('files_recent', () => { clearTimeout(this.rt); this.rt = setTimeout(() => !this.path && this.q == null && this.load(true), 400); });
      host.on('files_changed', d => { this.under.clear(); if (this.path && same(d.path, this.path) || !this.path) this.load(true); if (this.tree) this.branches(); });
      host.on('files_preview_ready', d => this.ready(d));
      host.on('files_job', d => this.job(d));
      this.start();
    }
    keep() { try { localStorage.setItem(KEEP, JSON.stringify({ H: this.H, tw: this.tw, tree: this.tree, pins: this.pins, recent: this.recent })); } catch { /* not kept */ } }
    get wide() { return this.el.clientWidth >= 860; }
    stops() { return this.host.stops(); }
    ico(f, side) { return root.PortalColour.fileIcon(f.dir ? 'folder' : f.kind, { stops: this.stops() }, side); }
    say(t) { this.toast(t); }

    // ---------- asking the engine
    async start() {
      try { const d = await this.host.cmd('files_home', { count: PAGE }); this.took(d); this.known = true; this.host.redraw(); }
      catch { this.known = false; }       // an engine without these answers: the page stays as it was
    }
    took(d) { this.places = d.folders; this.can = d.can || []; this.items = d.recent; this.more = d.more; this.after = d.after; this.folders = d.folders.map(f => ({ ...f, dir: true, kind: 'folder' })); this.levels = []; }
    async load(quiet) {
      const turn = this.turn = (this.turn || 0) + 1, path = this.path, find = this.q != null, slow = setTimeout(() => this.el.classList.add('fx-slow'), 260);
      const count = quiet ? clamp(this.items.length, PAGE, 500) : PAGE;
      try {
        if (find) {
          const ask = { count, text: this.q.trim(), kinds: this.kind ? [this.kind] : [] }, d = await this.host.cmd('files_list', ask);
          if (turn !== this.turn) return; Object.assign(this, { items: d.items, more: d.more, after: d.after, folders: [] });
        } else if (path) {
          const [d, t] = await Promise.all([this.host.cmd('files_list', { path, count }), this.host.cmd('files_folders', { path })]);
          if (turn !== this.turn) return; Object.assign(this, { items: d.items, more: d.more, after: d.after, folders: d.folders, levels: t.levels }); this.under.set(path, t.folders);
        } else { const d = await this.host.cmd('files_home', { count }); if (turn !== this.turn) return; this.took(d); }
        this.draw(quiet);
      } catch (e) {
        if (turn !== this.turn) return;
        if (!quiet) this.say(e.message); else if (path) { this.path = ''; this.load(); }   // the folder he was in has gone
      } finally { clearTimeout(slow); if (turn === this.turn) this.el.classList.remove('fx-slow'); }
    }
    async further() {
      if (!this.more || this.busy) return; this.busy = true; const turn = this.turn;
      try { const find = this.q != null, d = await this.host.cmd('files_list', { count: PAGE, after: this.after, ...(find ? { text: this.q.trim(), kinds: this.kind ? [this.kind] : [] } : this.path ? { path: this.path } : {}) }); if (turn === this.turn) { const have = new Set(this.items.map(f => f.path)); this.items.push(...d.items.filter(f => !have.has(f.path))); this.more = d.more && d.after !== this.after; this.after = d.after; this.grid(); } }
      catch { this.more = false; } this.busy = false;
    }
    goto(path) {
      if (this.path && !same(this.path, path)) { this.recent = [this.path, ...this.recent.filter(p => !same(p, this.path))].slice(0, 6); }
      this.path = path; this.q = null; this.kind = ''; if (this.look) this.shut(true); if (!this.wide && this.tree && !this.air) this.tree = false; this.keep();
      this.host.redraw(); this.top(); return this.load();
    }
    top() { const p = this.el.parentElement?.closest('.panel'); if (p) p.scrollTop = 0; }

    // ---------- drawing
    mount(box) { if (box && this.el.parentElement !== box) { box.append(this.el); this.w = this.$grid.clientWidth; this.draw(true); if (this.known && this.was) this.load(true); this.was = true; } else if (this.known && this.dressed !== this.stops().join()) this.draw(true); else this.wire(); }
    shape() { this.el.classList.toggle('fx-wide', this.wide); this.el.classList.toggle('fx-tree', this.tree && this.q == null); this.el.style.setProperty('--tw', this.tw + 'px'); }
    draw(quiet) {
      const g = this.stops(); if (this.dressed !== g.join()) { this.dressed = g.join(); this.tiles.clear(); this.$piles.replaceChildren(); this.$defs.innerHTML = this.ico({ dir: true }, 1); if (this.q == null) this.head(); }
      this.el.style.setProperty('--g', `linear-gradient(90deg,${g.join()})`); this.el.style.setProperty('--c', root.PortalColour.main({ stops: g })); this.shape();
      const typing = this.q != null && this.$head.querySelector('input'); if (!typing) this.head();
      this.piles(); this.grid(); if (this.q != null) this.kinds(); if (this.tree) this.branches(); this.bar(); this.wire();
      if (!quiet) this.$main.animate?.([{ opacity: .4 }, { opacity: 1 }], { duration: 140 });
    }
    // The way to a folder, written large: every level is a button back up, and the slashes are the device's own line.
    way() {
      const all = [{ name: 'This PC', path: '' }, ...this.levels], c = root.PortalColour.ramp(this.stops(), Math.max(2, all.length));
      return `<nav class="fx-path" aria-label="Where this is">${all.map((l, i) => `${i ? `<svg class="fx-sl" viewBox="0 0 13 30" width="13" height="30" aria-hidden="true"><path d="M2 3 11 27" stroke="${c[i]}"/></svg>` : ''}<button type="button" data-go="${X(l.path)}" ${i === all.length - 1 ? 'aria-current="page"' : ''}><span>${X(l.name)}</span></button>`).join('')}</nav>`;
    }
    head() {
      const pinned = this.pins.some(p => same(p, this.path));
      this.$head.innerHTML = this.q != null
        ? `<button type="button" class="fx-ib" data-do="nofind" aria-label="Back">${I.back}</button><label class="fx-find">${I.find}<input value="${X(this.q)}" placeholder="Find on this PC" aria-label="Find a file on this PC" spellcheck="false" autocomplete="off"></label><div class="fx-kinds"></div>`
        : `${this.way()}${this.path && this.tree ? `<button type="button" class="fx-ib ${pinned ? 'on' : ''}" data-do="pin" aria-pressed="${pinned}" aria-label="Pin this folder" title="Pin this folder">${I.pin}</button>` : ''}<button type="button" class="fx-ib ${this.tree ? 'on' : ''}" data-do="tree" aria-pressed="${this.tree}" aria-label="The tree of folders" title="The tree of folders">${I.tree}</button><button type="button" class="fx-ib" data-do="find" aria-label="Find" title="Find">${I.find}</button>`;
      const w = this.$head.querySelector('.fx-path'); if (w) { w.scrollLeft = 9999; w.onscroll = () => w.classList.toggle('cut', w.scrollLeft > 4); w.onscroll(); }
    }
    async kinds() {
      const d = this.count || (this.count = await this.host.cmd('files_kinds', {}).catch(() => ({ kinds: {} }))), box = this.$head.querySelector('.fx-kinds'); if (!box) return;
      const n = this.wide ? 14 : Math.max(4, Math.floor(this.el.clientWidth / 74)), l = Object.entries(d.kinds).filter(([k]) => k !== 'other' && k !== 'folder').sort((a, b) => b[1] - a[1]).slice(0, n).map(([k]) => k); if (this.kind && !l.includes(this.kind)) l.push(this.kind);
      box.innerHTML = l.map(k => `<button type="button" data-kind="${k}" aria-pressed="${this.kind === k}">${root.PortalColour.fileIcon(k, this.kind === k ? { stops: this.stops() } : { stops: ['#f4f2fc', '#bdb8d4'] }, 24)}<span>${X(NAMES[k] || k)}</span></button>`).join('');
    }
    // Folders wear what is newest in them.
    piles() {
      const box = this.$piles, show = this.q == null, was = new Map([...box.children].filter(b => b.dataset.pile).map(b => [b.dataset.pile, b])); box.hidden = !show || (!this.folders.length && !this.path);
      if (!show) return;
      const list = this.folders.map(f => {
        let b = was.get(f.path);
        if (!b) { b = el('fx-pile', `<button type="button" class="fx-pb" data-go="${X(f.path)}"><span class="fx-stack">${this.ico(f, 52)}</span></button><b></b>${this.path ? '<button type="button" class="ck" data-ring aria-pressed="false"></button>' : ''}`); b.dataset.pile = f.path; }
        b.f = this.path ? f : null; b.querySelector('b').textContent = f.name; b.title = f.name; this.ring(b); if (!b.asked) { b.asked = true; f.newest ? this.stack(b, f.newest) : this.see.observe(b); } return b;
      });
      const add = this.path ? this.can.includes('new_folder') && ['newdir', 'New folder'] : ['addplace', 'Show a folder'];
      const ghost = (what, name) => list.push(el('fx-pile fx-ghost', `<button type="button" class="fx-pb" ${what}><span class="fx-stack"><i></i></span></button><b>${name}</b>`));
      if (add) ghost(`data-do="${add[0]}"`, add[1]); if (!this.path && this.host.keepsNone()) ghost('data-fo="add" title="Change it on one device, it changes on all of them"', 'Sync a folder');
      box.replaceChildren(...list);
    }
    stack(b, newest) {
      const l = newest.filter(f => !f.away).slice(0, 3); if (!l.length) return; const box = b.querySelector('.fx-stack');
      Promise.all(l.map(f => this.picture(f, 240))).then(all => { const ok = all.filter(Boolean); if (!ok.length) return; box.classList.add('has'); box.innerHTML = ok.reverse().map(u => `<i style="background-image:url(${u})"></i>`).join(''); });
    }
    tile(f) {
      let t = this.tiles.get(f.path);
      if (t && (t.f.at !== f.at || t.f.size !== f.size)) { this.see.unobserve(t); t = null; }
      if (!t) {
        t = el('fx-t'); const [stem] = parts(f);
        t.innerHTML = `<button type="button" class="fx-tb"><span class="fx-v">${this.ico(f, 64)}${f.length_ms ? `<time>${length(f.length_ms)}</time>` : ''}</span><span class="fx-n"><span></span></span></button><button type="button" class="ck" data-ring aria-pressed="false"></button>`;
        t.querySelector('.fx-n span').textContent = stem; t.title = f.name; this.tiles.set(f.path, t);
      }
      t.f = f; this.ring(t); return t;
    }
    ring(t) { if (!t.f) return; const on = this.picked.has(t.f.path), r = t.querySelector('.ck'); t.classList.toggle('got', on); r.setAttribute('aria-pressed', on); r.setAttribute('aria-label', `Choose ${t.f.name}`); r.textContent = on ? '✓' : ''; }
    grid() {
      const W = this.$grid.clientWidth; if (!W) return; const l = this.items, gap = this.wide ? 18 : 12;
      const out = rows(l.map(shape), W, this.wide ? this.H * 1.2 : this.H, gap).map(r => { const e = el('fx-row'); e.style.gap = gap + 'px'; const flat = r.w.every((w, i) => { const f = l[r.n + i], v = this.tiles.get(f.path); return plain(f) && !v?.querySelector('.fx-v.has'); }); e.tall = r.h; e.classList.toggle('flat', flat); e.style.setProperty('--h', (flat ? Math.min(r.h, 92) : r.h) + 'px'); r.w.forEach((w, i) => { const t = this.tile(l[r.n + i]); t.style.width = w + 'px'; t.classList.toggle('slim', w < 84); e.append(t); this.see.observe(t); if (this.fresh.delete(t.f.path.toLowerCase())) { t.classList.add('fresh'); setTimeout(() => t.classList.remove('fresh'), 2600); } }); return e; });
      this.$grid.replaceChildren(...out); this.$grid.after(this.$none);
      this.$none.textContent = l.length ? '' : this.q != null ? this.q.trim() || this.kind ? 'Nothing like that on this PC.' : '' : this.path ? this.folders.length ? '' : 'Nothing in here yet.' : 'What your devices send you lands here.';
      const have = new Set(l.map(f => f.path)); if (this.tiles.size > have.size + 400) for (const p of this.tiles.keys()) if (!have.has(p)) this.tiles.delete(p);
    }
    // The line that joins devices on every page: here it falls from this PC and becomes the ground its files stand on.
    wire() {
      const at = document.querySelector('.stand .here .pic'), s = this.$line || (this.$line = this.el.insertBefore(document.createElementNS('http://www.w3.org/2000/svg', 'svg'), this.el.firstChild)); s.setAttribute('class', 'fx-wire'); s.setAttribute('aria-hidden', 'true');
      const on = at && this.host.alone(); this.el.classList.toggle('fx-lined', !!on); document.body.classList.toggle('fx-line', !!on); if (!on) return;
      const r = s.getBoundingClientRect(), q = at.getBoundingClientRect(), x = clamp(q.left + q.width / 2 - r.left, 20, r.width - 20), w = r.width, h = 20, c = 10, g = this.stops(), down = this.tree && this.q == null, tx = 9, id = 'fxw', p = x / w, k = p * (g.length - 1), i = Math.min(g.length - 2, Math.floor(k)); document.body.style.setProperty('--stem', g.length > 1 ? root.PortalColour.mix(g[i], g[i + 1], k - i) : g[0]);
      s.innerHTML = `<defs><linearGradient id="${id}" gradientUnits="userSpaceOnUse" x1="0" x2="${w}" y1="0" y2="0">${g.map((c, i) => `<stop offset="${i / Math.max(1, g.length - 1)}" stop-color="${c}"/>`).join('')}</linearGradient></defs><path stroke="url(#${id})" d="M${x} -4V${h - c}Q${x} ${h} ${x - c} ${h}H${down ? `${tx + c}Q${tx} ${h} ${tx} ${h + c}V74` : 0}M${x + .01} ${h - c}Q${x} ${h} ${x + c} ${h}H${w}"/>`;
    }

    // ---------- pictures: asked for only while they can be seen
    picture(f, side) {
      if (f.dir || f.away) return Promise.resolve(null); const key = `${f.path}|${f.at}|${f.size}|${side}`; let p = this.pics.get(key); if (p) return p.done;
      p = { path: f.path, side }; p.done = new Promise(r => { p.tell = r; }); this.pics.set(key, p); if (this.pics.size > 3000) this.pics.delete(this.pics.keys().next().value);
      this.host.cmd('files_preview', { path: f.path, side }).then(d => { if (!d.wait) p.tell(this.url(d)); }).catch(() => p.tell(null)); return p.done;
    }
    url(d) { return d.form === 'picture' && /^[0-9a-f]{32}\.(jpg|png|webp)$/.test(d.file || '') ? '/preview/' + d.file : null; }
    ready(d) { for (const p of this.pics.values()) if (same(p.path, d.path) && Math.abs((d.side || p.side) - p.side) < 1) p.tell(this.url(d)); }
    ask(t) {
      if (t.dataset.pile) { this.see.unobserve(t); this.host.cmd('files_list', { path: t.dataset.pile, count: 3 }).then(d => this.stack(t, d.items)).catch(() => 0); return; }
      if (!t.isConnected || t.shown || t.asking) return; t.asking = true;
      const need = Math.max(t.offsetWidth, t.offsetHeight) * (devicePixelRatio || 1), side = [240, 320, 480, 720].find(s => s >= need) || 720;
      this.picture(t.f, side).then(u => { t.asking = false; t.shown = true; if (u) { const v = t.querySelector('.fx-v'), e = t.parentElement; v.classList.add('has'); if (e?.classList.contains('flat')) { e.classList.remove('flat'); e.style.setProperty('--h', e.tall + 'px'); } v.querySelector('svg')?.remove(); v.style.backgroundImage = `url(${u})`; } });
    }
    drop(t) { if (t.asking && !t.shown && t.f && !t.isConnected) { t.asking = false; this.host.cmd('files_preview_drop', { path: t.f.path }).catch(() => 0); for (const [k, p] of this.pics) if (p.path === t.f.path) this.pics.delete(k); } }

    // ---------- the tree: it hangs on the device's line; the way to the open folder is lit, the rest stays quiet
    async kids(path) { let l = this.under.get(path); if (!l) { l = (await this.host.cmd('files_folders', path ? { path } : {}).catch(() => ({ folders: [] }))).folders; this.under.set(path, l); } return l; }
    async branches() {
      const turn = this.bt = (this.bt || 0) + 1, list = [], on = p => this.path && within(this.path, p); for (const l of this.levels.slice(0, -1)) this.open.add(cut(l.path).toLowerCase());
      const walk = async (path, d) => { for (const f of await this.kids(path)) { list.push({ ...f, d, up: path }); if (f.inside && this.open.has(cut(f.path).toLowerCase())) await walk(f.path, d + 1); } }; await walk('', 0);
      if (turn !== this.bt) return;
      const H = this.wide ? 34 : 42, S = 20, x = d => 9 + d * S, y = i => i * H + H / 2, g = this.stops(), dim = [], hot = [], h = list.length * H;
      list.forEach((r, i) => { const j = list.findIndex(q => q.path === r.up), y0 = j < 0 ? -10 : y(j) + 12, c = 8; (on(r.path) ? hot : dim).push(`M${x(r.d)} ${y0}V${y(i) - c}Q${x(r.d)} ${y(i)} ${x(r.d) + c} ${y(i)}H${x(r.d) + 15}`); });
      const row = (path, name, pad, inside, open) => `<div class="fx-tr ${same(path, this.path) ? 'on' : ''}" style="height:${H}px;padding-left:${pad}px"><button type="button" class="fx-tn" data-tree="${X(path)}">${this.ico({ dir: true }, 19)}<span>${X(name)}</span></button>${inside ? `<button type="button" class="fx-tf" data-fold="${X(path)}" aria-expanded="${open}" aria-label="What is in ${X(name)}">${line('M9 6l6 6-6 6', 2)}</button>` : ''}</div>`;
      const more = (t, l) => l.length ? `<h4>${t}</h4>${l.map(p => row(p, last(p), 9, false)).join('')}` : '', old = this.recent.filter(p => !same(p, this.path) && !this.pins.some(q => same(p, q))).slice(0, 3), keep = this.$side.scrollTop;
      this.$side.innerHTML = `<div class="fx-tb2" style="height:${h}px"><svg class="fx-tw" width="100%" height="${h}" aria-hidden="true"><defs><linearGradient id="fxt" gradientUnits="userSpaceOnUse" x1="0" x2="0" y1="0" y2="${Math.max(1, h)}">${g.map((c, i) => `<stop offset="${i / Math.max(1, g.length - 1)}" stop-color="${c}"/>`).join('')}</linearGradient></defs><path class="q" d="${dim.join('')}"/><path stroke="url(#fxt)" d="${hot.join('')}"/></svg>${list.map(r => row(r.path, r.name, x(r.d) + 19, r.inside, this.open.has(cut(r.path).toLowerCase()))).join('')}</div>${more('Pins', this.pins)}${more('Recent', old)}`; this.$side.scrollTop = keep;
      [...this.$side.querySelectorAll('.fx-tb2 .fx-tr')].forEach((e, i) => { if (list[i].d) e.f = { path: list[i].path, name: list[i].name, dir: true, kind: 'folder' }; });   // a folder is picked up here too; a whole place is not
      if (this.air) this.float(this.air.x, this.air.y, this.air.k);
    }

    // ---------- look closer: the thing itself, what it is, and what one can do with it
    async see1(f) {
      this.look = f; this.host.redraw(); this.top(); this.$over?.remove(); const [stem, end] = parts(f), kind = f.kind === 'other' ? 'File' : NAMES[f.kind] || 'File', can = n => this.can.includes(n), g = this.stops();
      const o = this.$over = el('fx-look', `<header><button type="button" class="fx-ib" data-do="shut" aria-label="Back">${I.back}</button><h2 spellcheck="false">${X(stem)}</h2>${this.items.length > 1 ? `<button type="button" class="fx-ib" data-step="-1" aria-label="The one before" title="The one before">${I.back}</button><button type="button" class="fx-ib" data-step="1" aria-label="The next one" title="The next one">${I.next}</button>` : ''}</header>
        <div class="fx-stage"><button type="button" class="fx-big" ${can('open') ? 'data-do="open" title="Open"' : 'tabindex="-1"'}>${this.ico(f, 130)}</button></div>
        <p class="fx-fact">${this.ico(f, 18)}<span>${X([kind + (end ? ` (${end.slice(1).toUpperCase()})` : ''), f.length_ms ? length(f.length_ms) : '', size(f.size), when(f.at, Date.now())].filter(Boolean).join(', '))}</span></p>${f.away ? '<p class="fx-hint">Its contents are only in the cloud. Opening it fetches it.</p>' : ''}
        ${this.host.others() ? '<p class="fx-hint">Click a device above to send it there.</p>' : ''}
        <div class="fx-acts">${can('open') ? '<button type="button" class="fx-go" data-do="open">Open</button>' : ''}${can('rename') ? `<button type="button" class="fx-qt" data-do="name">${I.pen}Rename</button>` : ''}${can('move') ? `<button type="button" class="fx-qt" data-do="carry">${I.move}Move</button>` : ''}${can('bin') ? `<button type="button" class="fx-qt" data-do="bin">${I.trash}Delete</button>` : ''}</div>`);
      o.style.setProperty('--g', `linear-gradient(120deg,${g.join()})`); this.el.append(o); this.el.classList.add('fx-looking'); this.t0 = performance.now(); this.toastAt();
      let shown = 0; const big = o.querySelector('.fx-big'), fit = r => { shown = r; const W = o.clientWidth - 20, H = clamp((this.el.closest('.panel')?.clientHeight || 400) - (o.scrollHeight - o.querySelector('.fx-stage').offsetHeight) - 66, 150, 620), w = Math.min(W, H * r); big.style.width = w + 'px'; big.style.height = w / r + 'px'; big.classList.add('has'); };
      // The page gives it more room a moment later, and again when he makes the window larger.
      this.room?.disconnect(); const room = this.el.closest('.panel'); if (room) { this.room = new ResizeObserver(() => { if (this.look === f && shown) fit(shown); }); this.room.observe(room); }
      const put = u => { if (!u || this.look !== f) return; const i = new Image(); i.onload = () => { if (this.look !== f) return; fit(i.naturalWidth / i.naturalHeight); big.innerHTML = ''; big.style.backgroundImage = `url(${u})`; }; i.src = u; };
      const small = this.tiles.get(f.path)?.querySelector('.fx-v.has'); if (small && f.ratio) { fit(f.ratio); big.innerHTML = ''; big.style.backgroundImage = small.style.backgroundImage; }   // what is here already, at once
      put(await this.picture(f, innerHeight > 1000 ? 1600 : 720));
    }
    shut(quiet) { this.look = null; this.room?.disconnect(); this.$over?.remove(); this.$over = null; this.el.classList.remove('fx-looking'); if (!quiet) { this.host.redraw(); this.wire(); } this.toastAt(); }
    step(n) { const i = this.items.findIndex(f => f.path === this.look.path), l = this.items.length; if (l > 1) this.see1(this.items[(i + n + l) % l]); }
    // The name is written where it stands. Enter or a click elsewhere keeps it, Escape leaves it.
    write(h, f, done, still) {
      const [stem, end] = parts(f); let over = false; h.contentEditable = 'plaintext-only'; h.focus(); getSelection().selectAllChildren(h);
      const stop = async keep => { if (over) return; over = true; const t = h.textContent.replace(/\s+/g, ' ').trim(); h.contentEditable = 'false'; h.onkeydown = h.onblur = null; if (!keep || !t || t === stem) { h.textContent = stem; return done?.(null); }
        try { const d = await this.host.cmd('files_rename', { path: f.path, name: t + end }); this.undid(d.undo); if (!still || d.kept_both) this.toast(`${d.kept_both ? 'That name was taken. ' : ''}It is called ${parts(d.item)[0]} now.`, d.undo); done?.(d.item); } catch (e) { h.textContent = stem; this.say(e.message); done?.(null); } };
      h.onkeydown = e => { e.stopPropagation(); if (e.key === 'Enter') { e.preventDefault(); stop(true); } else if (e.key === 'Escape') stop(false); }; h.onblur = () => stop(true);
    }

    // ---------- picked up: it comes along to other folders until he puts it down
    pick(f) { this.picked.has(f.path) ? this.picked.delete(f.path) : this.picked.set(f.path, f); this.only.delete(f.path); for (const t of [this.tiles.get(f.path), ...this.$piles.children]) if (t?.f) this.ring(t); this.bar(); }
    act() { const l = [...this.picked.values()]; return this.only.size ? l.filter(f => this.only.has(f.path)) : l; }
    let_go() { this.picked.clear(); this.only.clear(); this.draw(true); }
    bar() {
      this.$tray?.remove(); this.$tray = null; const l = [...this.picked.values()]; this.el.classList.toggle('fx-holds', l.length > 0); this.host.holds(l.length > 0); if (!l.length || this.air) return this.toastAt();
      const a = this.act(), some = a.length < l.length, from = a.map(f => f.path), n = some ? `${a.length} ` : '', can = w => this.can.includes(w), move = this.path && can('move') && sense(from, this.path, 'move'), copy = this.path && can('copy') && sense(from, this.path, 'copy') && move, name = l.length > 1 ? some ? `${a.length} of ${l.length} chosen` : `${l.length} chosen` : l[0].name;
      const e = this.$tray = el('fx-tray', `<div class="fx-hold">${l.map((f, i) => `<button type="button" class="${some && !this.only.has(f.path) ? 'rest' : ''}" data-held="${i}" aria-pressed="${!some || this.only.has(f.path)}" aria-label="${X(f.name)}" title="${X(f.name)}">${this.ico(f, 30)}</button>`).join('')}</div>${can('bin') ? `<button type="button" class="fx-ib" data-do="binall" aria-label="Delete" title="Delete">${I.trash}</button>` : ''}<button type="button" class="fx-ib" data-do="none" aria-label="Let go" title="Let go">${I.x}</button>
        ${move ? `<div class="fx-puts"><button type="button" class="fx-go" data-do="put">Move ${n}here</button>${copy ? `<button type="button" class="fx-go two" data-do="copy">Copy ${n}here</button>` : ''}</div>` : `<p><b>${X(name)}</b>${can('move') ? `. Go to a folder to put ${a.length > 1 ? 'them' : 'it'} there${this.host.others() ? ', or click a device' : ''}.` : ''}</p>`}`);
      [...e.querySelectorAll('[data-held]')].forEach((b, i) => { b.f = l[i]; this.picture(l[i], 240).then(u => { if (u) { b.innerHTML = ''; b.style.backgroundImage = `url(${u})`; b.style.width = clamp(shape(l[i]), .75, 1.5) * 46 + 'px'; } }); });
      this.shelf(e); this.toastAt();
    }

    // ---------- putting down, and taking it back
    async put(from, to, way, more = {}) {
      const first = more.first || last(from[0] || ''); try { const d = await this.host.cmd('files_put', { from, to, ...(way ? { how: way } : {}), ...more.args }); const j = this.jobs.get(d.job) || {}; this.jobs.set(d.job, { ...j, first, src: from.length ? last(up(from[0])) : 'Windows', names: from.map(last), from, dir: to }); for (const p of from) this.picked.delete(p); this.only.clear(); this.bar(); if (j.end) this.finish(j.end); }
      catch (e) { this.say(e.message); }
    }
    job(d) {
      const j = this.jobs.get(d.job); if (d.state !== 'moving') { if (j?.first) this.finish(d); else this.jobs.set(d.job, { ...j, end: d }); return; }
      if (!j?.first) return; j.now = d; if (!j.since) { j.since = Date.now(); return; } if (Date.now() - j.since < 500) return;   // a quick one needs no line
      const p = d.total ? clamp(d.done / d.total, 0, 1) : 0; if (this.$toast?.dataset.job !== d.job) this.toast('', null, d.job, `<span class="fx-ride"><b>${X(j.src)}</b><i></i><b>${X(last(d.to))}</b></span>${'<button type="button" data-stop>Stop</button>'}`); this.$toast.style.setProperty('--p', p); this.$toast.querySelector('i').setAttribute('aria-label', `${Math.round(p * 100)} percent`);
    }
    finish(d) {
      const j = this.jobs.get(d.job); this.jobs.delete(d.job); if (d.state !== 'failed') for (const n of j.names || []) this.fresh.add(`${cut(j.dir)}\\${n}`.toLowerCase());
      this.undid(d.undo); this.toast(ended({ ...d, first: j.first }), d.undo); this.under.clear();
      // The folder he stands in was moved: he goes along with it.
      const on = d.what === 'move' && d.state === 'done' && this.path && (j.from || []).find(p => within(this.path, p)); if (on) this.path = this.follow(this.path, on, d.to);
      this.load(true);
    }
    follow(at, from, to) { return `${cut(to)}\\${last(from)}${cut(at).slice(cut(from).length)}`; }
    undid(u) { if (u) this.undos.push(u); }
    // The last thing first, as often as he likes, also when its line has gone: Put back and Ctrl+Z are the same.
    async back(u = this.undos[this.undos.length - 1]) {
      if (!u) return; this.undos = this.undos.filter(q => q !== u);
      try { const d = await this.host.cmd('files_undo', { undo: u }); const s = d.stayed || []; this.toast(s.length ? `${s.length > 1 ? `${s.length} stay` : `${s[0]} stays`} where ${s.length > 1 ? 'they are' : 'it is'}: something changed there since.` : 'It is as it was before.'); if (this.look) this.shut(true); this.under.clear(); this.load(true); } catch (e) { this.say(e.message); }
    }
    async bin(l, sure) {
      const items = l.map(f => f.path), many = l.length > 1, name = many ? some(l.length, l) : l[0].name;
      try {
        if (!sure) { const q = await this.host.cmd('files_bin_ask', { items }); if (q.in_kept) return this.toast('', null, '', `<span role="alert"><b>${X(name)}</b> ${many ? 'are' : 'is'} in a folder your devices keep the same. ${many ? 'They' : 'It'} will go from those devices too.</span><button type="button" data-yes>Delete</button><button type="button" data-no>Keep</button>`, () => this.bin(l, true)); }
        const d = await this.host.cmd('files_bin', { items }), bad = d.failed || []; this.undid(d.undo); for (const p of items) this.picked.delete(p); if (this.look && d.count) this.shut(true);
        this.toast(!d.count ? bad[0]?.why || 'That did not work.' : `${d.count > 1 ? `${some(d.count, l)} are` : `${many ? 'One' : name} is`} in the Recycle Bin.${bad.length ? ` ${bad.length} stayed: ${bad[0].why}` : ''}`, d.undo); this.under.clear(); this.load(true);
      } catch (e) { this.say(e.message); }
    }
    toast(t, undo, job = '', html, yes) {
      this.leaves(this.$toast); clearTimeout(this.tt); const e = this.$toast = el('fx-toast', html || `<span role="status">${X(t)}</span>${undo ? '<button type="button" data-undo>Put back</button>' : ''}`); if (job) e.dataset.job = job;
      e.onclick = q => { const b = q.target.closest('button'); if (!b) return; const s = b.dataset; if ('undo' in s) this.back(undo); else if ('stop' in s) this.host.cmd('files_cancel', { job }); else { e.remove(); this.$toast = null; if ('yes' in s) yes(); } };
      this.shelf(e); this.toastAt(); if (!job && !yes) this.tt = setTimeout(() => { this.leaves(e); if (this.$toast === e) this.$toast = null; }, undo ? 9000 : 6000);
    }
    // Words that told him something fade as they came.
    leaves(e) { if (!e?.isConnected || !e.animate || matchMedia('(prefers-reduced-motion:reduce)').matches) return e?.remove(); e.style.pointerEvents = 'none'; e.animate([{ opacity: 1 }, { opacity: 0, translate: '-50% 6px' }], { duration: 220, easing: 'ease-in', fill: 'forwards' }).onfinish = () => e.remove(); }
    shelf(e) { document.body.append(e); if (e === this.$tray) { e.onclick = this.click; e.onpointerdown = this.grab; } }
    toastAt() { this.$toast?.style.setProperty('--up', (this.$tray?.isConnected ? this.$tray.offsetHeight + 10 : 14) + 'px'); }
    gone() { document.body.classList.remove('fx-line'); this.$tray?.remove(); this.$tray = null; if (this.$toast && !this.$toast.dataset.job) { this.$toast.remove(); this.$toast = null; } this.host.holds(false); }

    // ---------- in the air: a closed folder he rests on opens, so he gets as deep as he likes without letting go
    lift(l, n) { this.air = { l, n, home: this.path, x: 0, y: 0, key: '' }; document.body.classList.add('fx-air'); this.$tray?.remove(); if (this.look) this.shut(true); }
    aim(x, y) {
      const e = document.elementFromPoint(x, y); if (!e) return null; const d = e.closest('.stand .dev[data-id]'); if (d) return d.dataset.id === 'here' ? null : { e: d, dev: d.dataset.id };
      const pane = e.closest('.panel'); if (!pane?.contains(this.el)) return null; const t = e.closest('[data-tree],[data-go]') || e.closest('.fx-tr')?.querySelector('[data-tree]') || e.closest('.fx-pile[data-pile]')?.querySelector('[data-go]'); const p = t && (t.dataset.tree ?? t.dataset.go);
      return p ? { e: t.closest('.fx-pile') || t, dir: p, tree: 'tree' in t.dataset } : this.path && this.q == null && !e.closest('.fx-side') ? { e: this.$main, dir: this.path, page: true } : null;
    }
    float(x, y, k) {
      const a = this.air; if (!a) return; Object.assign(a, { x, y, k }); const t = this.aim(x, y), from = a.l ? a.l.map(f => f.path) : null, way = !t || t.dev ? '' : from ? how(from, t.dir, k) : 'copy';
      for (const q of document.querySelectorAll('.fx-drop,.fx-soon')) if (q !== t?.e) q.classList.remove('fx-drop', 'fx-soon');
      a.goal = !t ? null : t.dev ? from && { dev: t.dev } : !from || sense(from, t.dir, way) && this.can.includes(way) ? { dir: t.dir, way } : null;
      if (t && !t.page) t.e.classList.toggle('fx-drop', !!a.goal || !t.dev); this.tell(a);
      const key = t && !t.page && !t.dev ? (t.tree ? 't' : 'g') + t.dir : ''; if (a.far && Math.hypot(x - a.far[0], y - a.far[1]) < 14) return; a.far = null; if (key === a.key) return; a.key = key; clearTimeout(a.wait);
      const shut = key && (t.tree ? !this.open.has(cut(t.dir).toLowerCase()) && [...this.under.values()].flat().some(f => same(f.path, t.dir) && f.inside) : !same(t.dir, this.path)) && !(from && from.some(p => within(t.dir, p)));
      if (shut) { t.e.classList.add('fx-soon'); a.wait = setTimeout(() => { a.key = ''; a.far = [a.x, a.y]; if (t.tree) { this.open.add(cut(t.dir).toLowerCase()); this.branches(); } else this.goto(t.dir).then(() => this.float(a.x, a.y, a.k)); }, 650); }
    }
    tell(a) {
      const g = a.goal; if (!g) { this.$where?.remove(); this.$where = null; return; } const e = this.$where || (this.$where = document.body.appendChild(el('fx-where'))), n = a.l ? a.l.length : a.n;
      const s = g.dev ? `<span>Send ${n > 1 ? n + ' ' : ''}to</span><b>${X(this.host.name(g.dev))}</b>` : `<span>${g.way === 'link' ? n > 1 ? `${n} shortcuts in` : 'Shortcut in' : `${g.way === 'copy' ? 'Copy' : 'Move'} ${n > 1 ? n + ' ' : ''}to`}</span><b>${X(last(g.dir))}</b>`; if (a.said !== s) e.innerHTML = a.said = s; else if (!e.innerHTML) e.innerHTML = s;
      const w = e.offsetWidth, r = a.x + (a.l ? 96 : 16); e.style.transform = `translate(${r + w < innerWidth - 8 ? r : Math.max(8, a.x - 14 - w)}px,${Math.max(8, a.y - 50)}px)`;
    }
    land(ok) {
      const a = this.air; if (!a) return null; clearTimeout(a.wait); this.air = null; document.body.classList.remove('fx-air'); this.$where?.remove(); this.$where = null; for (const q of document.querySelectorAll('.fx-drop,.fx-soon')) q.classList.remove('fx-drop', 'fx-soon');
      const g = ok ? a.goal : null; if (!g && !same(this.path, a.home)) this.goto(a.home); else this.bar(); return g;
    }
    // Files that Windows carries over the window: app.js hears of them, because a page is not told where they lie.
    outside(type, x, y, n, ticket, names) {
      if (type === 'leave') { this.land(false); return true; } if (!this.known || !this.el.isConnected || !this.can.includes('copy')) return false;
      if (!this.air) this.lift(null, n); if (n) this.air.n = n; this.float(x, y, {}); if (type !== 'drop') return !!this.air.goal;
      const g = this.air.goal; if (!g?.dir || !ticket) { this.land(false); return false; } this.land(true); this.put([], g.dir, 'copy', { args: { ticket }, first: names[0] }); return true;     // from outside it is always copied: nothing of his leaves its place without his seeing it
    }

    // ---------- hands
    wires() {
      const R = this.el, on = (n, f, o) => R.addEventListener(n, f, o); let dg = null, held = 0;
      const click = e => {
        const b = e.target.closest('button') || !e.target.isContentEditable && e.target.closest('.fx-pile')?.firstElementChild; if (!b || held) return; const s = b.dataset, t = b.closest('.fx-t,.fx-pile');
        if ('ring' in s) return this.pick(t.f);
        if (s.go != null) { if (t && (e.ctrlKey || this.picked.has(t.f?.path))) return this.pick(t.f); return this.goto(s.go); }
        if (s.tree) { const k = cut(s.tree).toLowerCase(); if (same(s.tree, this.path) && this.wide) { this.open.has(k) ? this.open.delete(k) : this.open.add(k); return this.branches(); } this.open.add(k); return this.goto(s.tree); }
        if (s.fold) { const k = cut(s.fold).toLowerCase(); this.open.has(k) ? this.open.delete(k) : this.open.add(k); return this.branches(); }
        if (s.kind) { this.kind = this.kind === s.kind ? '' : s.kind; return this.load(); }
        if (s.held) { const p = b.f.path; this.only.has(p) ? this.only.delete(p) : this.only.add(p); if (this.only.size === this.picked.size) this.only.clear(); return this.bar(); }
        if (s.step) return this.step(+s.step);
        if (b.matches('.fx-tb')) return this.picked.size || e.ctrlKey ? this.pick(t.f) : this.see1(t.f);
        this.do(s.do, b);
      };
      on('click', click); this.click = click;
      on('dblclick', e => { if (this.look && e.target.closest('.fx-look') && !e.target.closest('header,.fx-acts') && performance.now() - this.t0 < 600) this.do('open'); });
      on('contextmenu', e => { const t = e.target.closest('.fx-t,.fx-pile'); if (t?.f) { e.preventDefault(); this.pick(t.f); } });
      on('input', e => { if (e.target.matches('.fx-find input')) { this.q = e.target.value; clearTimeout(this.ft); this.ft = setTimeout(() => this.load(), 120); } });
      on('wheel', e => { if (!e.ctrlKey || this.look) return; e.preventDefault(); this.H = clamp(this.H * (e.deltaY < 0 ? 1.15 : .87), 76, 300); this.keep(); this.grid(); }, { passive: false });
      on('pointerdown', e => {
        if (e.target.closest('.fx-grip')) { const x0 = e.clientX, w0 = this.tw, mv = q => { this.tw = clamp(w0 + q.clientX - x0, 170, 420); R.style.setProperty('--tw', this.tw + 'px'); }; e.preventDefault(); addEventListener('pointermove', mv); addEventListener('pointerup', () => { removeEventListener('pointermove', mv); this.keep(); }, { once: true }); return; }
        const t = e.target.closest('.fx-t,.fx-pile,.fx-tr'); held = 0; if (e.button === 0 && t?.f && !e.target.closest('.ck,.fx-tf') && !e.target.isContentEditable) { e.preventDefault(); dg = { f: t.f, x: e.clientX, y: e.clientY }; }
      });
      this.grab = e => { const b = e.target.closest('[data-held]'); if (b && e.button === 0) { held = 0; dg = { f: b.f, x: e.clientX, y: e.clientY }; } };
      const end = (e, ok) => {
        if (!dg) return; const d = dg; dg = null; if (!d.on) return; d.on.remove(); held = 1; setTimeout(() => { held = 0; }, 0); if (ok) this.float(e.clientX, e.clientY, e); const g = this.land(ok); if (!g) return; const from = d.l.map(f => f.path);
        if (g.dev) { this.host.send(g.dev, from, d.l.length > 1 ? `${d.l.length} files` : d.l[0].name); for (const p of from) this.picked.delete(p); this.bar(); } else this.put(from, g.dir, g.way);
      };
      addEventListener('pointerup', e => end(e, true)); addEventListener('pointercancel', e => end(e, false)); addEventListener('blur', () => dg?.on && end({}, false));
      addEventListener('pointermove', e => {
        if (!dg) return; if (!(e.buttons & 1)) return end(e, false); if (!dg.on) {
          if (Math.hypot(e.clientX - dg.x, e.clientY - dg.y) < 8) return; const l = this.act(); dg.l = this.picked.has(dg.f.path) && l.includes(dg.f) ? l : [dg.f]; const t = this.tiles.get(dg.f.path)?.querySelector('.fx-v.has');
          dg.on = document.body.appendChild(el('fx-ghost-pic', `${t ? '' : this.ico(dg.f, 38)}${dg.l.length > 1 ? `<b>${dg.l.length}</b>` : ''}`, 'i')); if (t) dg.on.style.backgroundImage = t.style.backgroundImage; this.lift(dg.l); this.roll();
        }
        // out of the window: Windows carries it on, but only what it may take (a file that arrived here)
        if (e.clientX < 0 || e.clientY < 0 || e.clientX >= innerWidth || e.clientY >= innerHeight) { if (this.can.includes('drag')) { const l = dg.l.map(f => f.path); dg.on.remove(); dg = null; this.land(false); this.host.drag(l); return; } const f = dg.l.length === 1 && dg.l[0]; if (f && !f.dir && this.host.received(f.path)) { dg.on.remove(); dg = null; this.land(false); this.host.out(f.name); return; } }
        dg.on.style.transform = `translate(${e.clientX + 14 + 78 > innerWidth ? e.clientX - 86 : e.clientX + 14}px,${e.clientY - 56}px)`; this.float(e.clientX, e.clientY, e);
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
    roll() { const go = () => { const a = this.air; if (!a) return; const p = document.elementFromPoint(a.x, a.y)?.closest('.fx-side,.panel'); if (p) { const r = p.getBoundingClientRect(), v = a.y < r.top + 34 ? -8 : a.y > r.bottom - 34 ? 8 : 0, s = p.scrollTop; if (v) { p.scrollTop += v; if (p.scrollTop !== s) this.float(a.x, a.y, a.k); } } requestAnimationFrame(go); }; requestAnimationFrame(go); }
    // A device up there was clicked: with a file open or some in his hand, that sends them.
    device(id) { const l = this.look ? [this.look] : this.act(); if (!l.length || !this.el.isConnected) return false; this.host.send(id, l.map(f => f.path), l.length > 1 ? `${l.length} files` : l[0].name); if (this.look) this.shut(true); this.picked.clear(); this.only.clear(); this.bar(); return true; }
    do(what) {
      const f = this.look, redo = i => { if (i) { this.tiles.delete(f.path); this.look = i; this.see1(i); this.load(true); } };
      ({
        shut: () => this.shut(), open: () => f && this.can.includes('open') && this.host.cmd('files_open', { path: f.path }).catch(e => this.say(e.message)), name: () => this.write(this.$over.querySelector('h2'), f, redo), carry: () => { this.picked.set(f.path, f); this.shut(); this.draw(true); }, bin: () => this.bin([f]), binall: () => this.bin(this.act()), none: () => this.let_go(),
        put: () => this.put(this.act().map(q => q.path), this.path, 'move'), copy: () => this.put(this.act().map(q => q.path), this.path, 'copy'),
        find: () => { if (this.look) this.shut(true); this.q = ''; this.kind = ''; this.count = null; this.host.redraw(); this.draw(true); this.$head.querySelector('input').focus(); this.load(true); }, nofind: () => { this.q = null; this.kind = ''; this.host.redraw(); this.head(); this.load(); },
        tree: () => { this.tree = !this.tree; this.keep(); this.head(); this.shape(); this.w = this.$grid.clientWidth; this.grid(); this.wire(); if (this.tree) this.branches(); },
        pin: () => { const has = this.pins.some(p => same(p, this.path)); this.pins = has ? this.pins.filter(p => !same(p, this.path)) : [...this.pins, this.path]; this.keep(); this.head(); this.branches(); },
        newdir: async () => { try { const d = await this.host.cmd('files_new_folder', { path: this.path, name: 'New folder' }); this.undid(d.undo); await this.load(true); const b = [...this.$piles.children].find(q => q.dataset.pile === d.item.path), h = b?.querySelector('b'); if (!h) return; b.scrollIntoView({ block: 'nearest', inline: 'nearest' }); this.write(h, d.item, () => this.load(true), true); } catch (e) { this.say(e.message); } },
        addplace: async () => { const was = new Set(this.places.map(p => p.path)); if (!await this.host.addPlace()) return; await this.load(true); const n = this.places.find(p => !was.has(p.path)); if (n) this.toast(`${n.name} is here now. Your own devices can look into it too.`); }
      })[what]?.();
    }
  }
  root.PortalExplorer = { rules, start: host => new Explorer(host) };
})(typeof window === 'undefined' ? globalThis : window);
