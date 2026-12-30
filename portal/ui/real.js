// The omniclip, the files and "Just now", for real: what is known about them, the commands that fill them, and
// their three screens. In a plain browser with no app it only offers the pure parts (tested in portal/ui-test).
(function (root) {
  'use strict';
  const paint = root.PortalColour || (typeof require === 'function' ? require('./colour.js') : null);
  const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g,
    c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const size = n => n < 1e3 ? n + ' B' : n < 1e6 ? Math.round(n / 1e3) + ' KB' : n < 1e9 ? (n / 1e6).toFixed(1) + ' MB' : (n / 1e9).toFixed(2) + ' GB';

  function ago(at, now) {
    if (!at) return '';
    const s = Math.max(0, Math.round((now - at) / 1000));
    return s < 60 ? 'Just now' : s < 3600 ? Math.floor(s / 60) + ' min ago' : s < 86400 ? Math.floor(s / 3600) + ' h ago' : Math.floor(s / 86400) + ' d ago';
  }

  // The app runs on both; what he holds is called what it is (home.js does the same).
  const hand = () => root.screen && Math.min(root.screen.width, root.screen.height) >= 600 ? 'tablet' : 'phone';

  // Who holds a clip. The engine's device list names the others, so an id that is not in it is this phone.
  function holders(on, devices) {
    const names = [];
    for (const id of on || []) {
      const d = (devices || []).find(x => x.id === id), n = d ? d.name : 'this ' + hand();
      if (!names.includes(n)) names.push(n);
    }
    return names;
  }

  const held = (clip, devices) => {
    const n = holders(clip.on, devices);
    return n.length ? 'On ' + n.join(', ') : '';
  };

  const bytes = n => n ? size(n) : '';
  // What a clip is called where its words cannot be shown whole.
  const title = clip => clip.kind === 'picture'
    ? ['Picture', clip.width && clip.height ? clip.width + ' × ' + clip.height : '', bytes(clip.size)].filter(Boolean).join(' ')
    : clip.kind === 'files' ? (f => [f.few[0].name, f.more].filter(Boolean).join(' '))(paint.clipFiles(clip, 1)) : String(clip.preview || '');
  // An id that no device of the list has is this phone's own.
  const isHere = (clip, devices) => (clip.on || []).some(id => !(devices || []).some(d => d.id === id));
  // Files of a clip on their way here, or null.
  const coming = (clip, s) => { const j = s.going && s.going[clip.id]; return j && /^(moving|waiting)$/.test(j.state) ? Math.min(1, j.total > 0 ? j.done / j.total : 0) : null; };

  // Short copies are big; longer ones get smaller so that they fit, never under 13 px.
  const fontFor = chars => chars <= 40 ? 19 : chars <= 100 ? 16.5 : chars <= 220 ? 15 : 13;
  const tileFont = chars => chars <= 24 ? 15.5 : 13;
  // A colour written in a copy: #ff2fa8, #fab, rgb(…), or six characters that can only be one (FF2FA8, not 807807).
  const COLOUR = /(^|[\s(\[{"'`,:;=])(#(?:[0-9a-f]{8}|[0-9a-f]{6}|(?=[0-9]*[a-f])[0-9a-f]{3,4})|(?=[0-9a-f]*[0-9])(?=[0-9a-f]*[a-f])[0-9a-f]{6}|f{6}|rgba?\([\d\s.,%\/]{5,40}\))(?![\w-])/gi;
  const cssColour = q => /^[0-9a-f]{6}$/i.test(q) ? '#' + q : q;
  const colourIn = text => { COLOUR.lastIndex = 0; const m = COLOUR.exec(String(text).slice(0, 400)); return m ? cssColour(m[2]) : ''; };
  // The words, with a drop of the colour itself before each colour that is named.
  function inked(text) {
    let out = '', at = 0;
    const t = String(text == null ? '' : text);
    for (const m of t.matchAll(COLOUR)) {
      const start = m.index + m[1].length;
      out += esc(t.slice(at, start)) + `<span class="ink"><i class="drop" style="background:${esc(cssColour(m[2]))}"></i>${esc(m[2].slice(0, 9))}</span>`;
      at = start + Math.min(9, m[2].length);
    }
    return out + esc(t.slice(at));
  }
  const count = n => String(n).replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  const readAll = clip => (clip.chars ? count(clip.chars) + ' characters, ' : '') + 'Read all';

  // The colour of the device that has this id. An id the list does not know is this phone.
  const colourOf = (id, devices, me) => {
    const d = (devices || []).find(x => x.id === id);
    return d ? d.color : me;
  };

  const computers = devices => (devices || []).filter(d => d.kind === 'computer' && d.mine && d.state === 'online');

  const button = (act, label, more, kind, extra) =>
    `<button type="button" class="hb${kind ? ' ' + kind : ''}" data-act="${act}"${more != null && more !== '' ? ` data-id="${esc(more)}"` : ''}${extra || ''}>${label}</button>`;

  // A sign everybody knows stands alone; what it does is spoken.
  const svg = name => typeof IC !== 'undefined' && IC[name] ? `<svg class="ic" viewBox="0 0 24 24" aria-hidden="true">${IC[name]}</svg>` : '';
  const sign = (act, ic, label, id, kind, extra) =>
    `<button type="button" class="ib${kind ? ' ' + kind : ''}" data-act="${act}"${id ? ` data-id="${esc(id)}"` : ''} aria-label="${esc(label)}"${extra || ''}>${svg(ic)}</button>`;

  const middle = color => { const s = paint.stops(color); return s[Math.floor(s.length / 2)]; };
  const going = j => j.state === 'moving' || j.state === 'waiting';
  // The strip, the same on every page: this phone and all its devices, small. The lit one is who the page is about, a tap
  // changes that, holding one opens what can be done with it, and what is on its way travels between them.
  // o: {can: which may be chosen, chosen, act, says, having: which get a wire}
  function strip(s, o) {
    const all = [{ id: '', name: 'This phone', color: s.me, kind: 'phone', state: 'online', me: true }].concat(s.devices || []);
    return `<div class="goes${all.length > 6 ? ' many' : ''}" role="group" aria-label="${esc(o.says)}">${all.map(d => {
      const ok = o.can.includes(d.id), wall = s.walls && s.walls[d.id], j = !d.me && (s.jobs || []).find(q => going(q) && (q.to === d.id || q.from === d.id));
      const says = d.name + (d.state === 'asleep' ? ', asleep' : d.state !== 'online' ? ', not here' : '') + (j ? ', a file is on its way' : '');
      return `<button type="button" class="dv ${d.state}${ok ? '' : ' off'}" data-act="${ok ? o.act : 'held'}" data-id="${esc(d.id)}" data-dev="${esc(d.id)}" aria-label="${esc(says)}" aria-pressed="${ok && d.id === o.chosen}" style="--c:${esc(middle(d.color))}"${o.having && d.id in o.having ? ' data-wire' : ''}`
        + `${j ? ` data-way="${j.from === d.id ? 'in' : 'out'}" data-part="${(j.total > 0 ? Math.min(1, j.done / j.total) : 0).toFixed(3)}"` : ''}><span class="mini ${d.kind === 'phone' ? 'ph' : ''}"${wall ? ` style="background-image:url(${esc(wall)})"` : ''}></span><b>${esc(d.name)}</b></button>`;
    }).join('')}</div>`;
  }

  const nobody = '<p class="dim pad">No computer of your own can be reached right now. On a computer you paired, both sides must say it is yours.</p>';
  const trouble = (text, act) => `<p class="note" role="alert">${esc(text)}</p>${button(act, 'Try again', '', 'main wide')}`;

  // One small dot a holder, in that device's own colour.
  function dots(on, devices, me) {
    const seen = {};
    return (on || []).map(id => {
      const d = (devices || []).find(x => x.id === id), name = d ? d.name : 'this ' + hand();
      if (seen[name]) return null;
      seen[name] = true;
      return { id: d ? d.id : '', name, color: d ? d.color : me };
    }).filter(Boolean);
  }
  const dotsHtml = list => list.map(d => `<i class="d" style="${paint.fill(d.color)}" title="${esc(d.name)}"></i>`).join('');

  // Pinned first, otherwise as the engine lists them.
  const ordered = clips => (clips || []).slice().sort((a, b) => !!b.pinned - !!a.pinned);

  const ratio = c => Math.min(16 / 9, Math.max(9 / 16, (c.width || 16) / (c.height || 10)));
  const lengthOf = c => c.chars || String(c.preview || '').length;

  // One clip: its words or its picture and nothing to press but itself. Held, it is chosen, and the signs come up below.
  // `wires` in the list: [{color, last}], one a device, `last` the last row that device has.
  function clipBox(c, s, now, wires, k) {
    const usable = /^(text|picture|files)$/.test(c.kind), choosing = Object.keys(s.chosen || {}).length, on = !!(s.chosen && s.chosen[c.id]);
    const label = c.kind === 'picture' ? title(c) : c.kind === 'files' ? paint.clipFiles(c, 1).words + ': ' + title(c) : String(c.preview || '').slice(0, 80);
    const says = [label, ago(c.at, now), held(c, s.devices), c.cut && c.chars ? count(c.chars) + ' characters' : '', usable ? '' : 'Cannot be used yet'].filter(Boolean).join('. ');
    const pic = s.pics && s.pics[c.id], file = c.kind === 'files' && paint.clipFiles(c, 4), come = file ? coming(c, s) : null;
    const small = file ? [file.more, bytes(c.size)].filter(Boolean).join(', ') : '';
    const inside = c.kind === 'picture'
      ? `<span class="edge" style="${paint.fill(c.color)}">${pic ? `<img alt="" src="${esc(pic)}" style="aspect-ratio:${ratio(c).toFixed(3)}">` : `<span class="wait" style="aspect-ratio:${ratio(c).toFixed(3)}"></span>`}</span>`
      : file ? `<span class="files${file.few.length > 1 ? ' many' : ''}">${file.few.map(f => `<span class="ff">${paint.fileIcon(paint.kindOf(f.name, f.dir), c.color, file.few.length > 1 ? 21 : 30)}<span class="words" style="font-size:${file.few.length > 1 || s.squares ? 13 : 15}px;${paint.words(c.color)}">${esc(f.name)}</span></span>`).join('')}${small ? `<span class="fs">${esc(small)}</span>` : ''}</span>`
      : `<span class="words" style="font-size:${(s.squares ? tileFont : fontFor)(lengthOf(c))}px;${paint.words(c.color)}">${inked(c.preview)}</span>`;
    return `<li class="clipcard${c.cut ? ' more' : ''}${c.kind === 'picture' ? ' pic' : ''}${on ? ' on' : ''}">${wires ? wiresHtml(wires, k, dots(c.on, s.devices, s.me).map(d => d.id)) : ''}`
      + `<button type="button" class="clip" data-act="${choosing ? 'clippick' : usable ? 'clipuse' : 'clipno'}" data-id="${esc(c.id)}" aria-label="${esc(says)}"${usable ? '' : ' aria-disabled="true"'}${choosing ? ` aria-pressed="${on}"` : ''}>${inside}`
      + `${s.squares ? '' : `<small>${esc(come != null ? Math.floor(come * 100) + '%' : ago(c.at, now))}</small>`}${come != null ? `<i class="come" style="width:${(come * 100).toFixed(1)}%;${paint.fill(c.color)}"></i>` : ''}${choosing ? `<i class="ring">${on ? '✓' : ''}</i>` : ''}</button></li>`;
  }
  // The wires beside one row of the list: each runs down to the last clip its device has, with a dot at every clip it has.
  const wiresHtml = (wires, k, has) => `<span class="lanes" aria-hidden="true">${wires.map((w, i) => w.last < k ? '' :
    `<i class="${has.includes(w.id) ? 'at' : ''}${w.last === k ? ' end' : ''}" style="--x:${i};--c:${esc(middle(w.color))}"></i>`).join('')}</span>`;

  // Into columns, each clip under the shortest one, so that nothing leaves a hole. `wide` is one column's width.
  function columns(clips, n, wide) {
    const cols = Array.from({ length: n }, () => ({ h: 0, clips: [] }));
    for (const c of clips) {
      const size = tileFont(lengthOf(c)), text = String(c.preview || '');
      const lines = text.split('\n').reduce((sum, t) => sum + Math.max(1, Math.ceil(t.length * size * .58 / (wide - 24))), 0);
      const to = cols.reduce((a, b) => b.h < a.h - 1 ? b : a);
      to.h += (c.kind === 'picture' ? wide / ratio(c) : Math.min(size > 13 ? 4 : 10, lines) * size * 1.32 + 24) + 8;
      to.clips.push(c);
    }
    return cols.map(q => q.clips);
  }

  // Fewer clips than columns share the whole width: one alone goes all the way across, as in the list.
  function across(clips, s) {
    const n = s.columns || 3, wide = s.column || 120, use = Math.max(1, Math.min(n, clips.length));
    return columns(clips, use, (n * (wide + 8)) / use - 8);
  }

  // The whole text is shown a part at a time, so that even a very long one stays quick.
  const PART = 20000;
  function reading(s) {
    if (s.full == null) return `<section class="card full"><p class="dim">Getting the whole text…</p></section><div class="foot">${button('clipclose', 'Close', '', 'wide')}</div>`;
    const parts = Math.max(1, Math.ceil(s.full.length / PART)), at = Math.min(parts - 1, Math.max(0, s.part || 0));
    const clip = (s.clips || []).find(x => x.id === s.reading);
    const turn = parts > 1 ? `<div class="row">${button('partback', '‹ Before', '')}<span class="grow dim mid">Part ${at + 1} of ${count(parts)}</span>${button('partnext', 'Next ›', '')}</div>` : '';
    return `<section class="card full"><pre style="${paint.words(clip && clip.color)}">${esc(s.full.slice(at * PART, (at + 1) * PART))}</pre></section><div class="foot">${turn}${button('clipclose', 'Close', '', 'wide')}</div>`;
  }

  // s: {devices, me (this phone's colour), clips (null until read), useOn, said, squares, reading, full, part, pics, undo, auto}
  // When what is copied on this phone goes to the others: one choice of three. What is still missing for the third is said
  // under it only once he wants it, with the one thing to press.
  function ways(s) {
    if (s.auto === undefined) return null;
    const a = s.alone && s.alone.supported ? s.alone : null, now = a && (a.on || s.wants) ? 'alone' : s.auto ? 'open' : 'hand';
    const need = now === 'alone' && !(a.on && a.connected) ? a.say || '' : '', press = !need ? '' : !a.overlay ? 'Allow it' : a.logs && !a.connected ? 'Turn it on' : '';
    return { now, need, press, all: [['hand', 'When I add it'], ['open', 'When I open Joy Portal'], a && ['alone', 'By itself']].filter(Boolean) };
  }
  function waysHtml(s) {
    const w = ways(s);
    if (!w) return '';
    const { now, need, press, all } = w;
    return '<div class="copyway" role="radiogroup" aria-label="What I copy goes to my devices"><h3>What I copy goes to my devices</h3>'
      + all.map(([id, t]) =>
        `<button type="button" class="cw" data-act="way" data-id="${id}" role="radio" aria-checked="${id === now}"><i></i>${t}</button>`).join('')
      + (need ? `<div class="cneed"><p>${esc(need)}</p>${press ? `<button type="button" class="hb" data-act="allow">${press}</button>` : ''}</div>` : '') + '</div>';
  }

  function omniView(s, now) {
    if (s.reading) return reading(s);
    const list = computers(s.devices), to = list.some(d => d.id === s.useOn) ? s.useOn : '';
    const all = ordered(s.clips).slice(0, 40), chosen = all.filter(c => s.chosen && s.chosen[c.id]);
    const parts = [['Pinned', all.filter(c => c.pinned)], ['Recent', all.filter(c => !c.pinned)]].filter(p => p[1].length), heads = !!parts[0] && parts[0][0] === 'Pinned';
    const can = [''].concat(list.map(d => d.id));
    const having = {}, items = [];
    for (const [name, clips] of parts) { if (heads) items.push(name); items.push(...clips); }
    if (!s.squares) items.forEach((c, k) => { if (typeof c === 'object') for (const d of dots(c.on, s.devices, s.me)) having[d.id] = k; });
    const wires = s.squares ? null : [{ id: '', color: s.me }].concat(s.devices || []).filter(d => d.id in having).map(d => ({ id: d.id, color: d.color, last: having[d.id] }));
    let out = '<div class="clipbar">' + strip(s, { can, chosen: to, act: 'clipto', says: 'A tap on a clip puts it on', having })
      + sign('clipshape', s.squares ? 'rows' : 'squares', s.squares ? 'Rows' : 'Squares', '') + '</div>';
    out += !s.clips ? '<p class="dim pad">Reading the clips…</p>'
      : !all.length ? '<p class="dim pad empty">No clips yet. Copy something on one of your own computers, or add what you copied here.</p>'
        : s.squares ? parts.map(([name, clips]) => (heads ? `<h3 class="part">${name}</h3>` : '') + `<div class="clips squares${clips.length === 1 ? ' solo' : clips.length < (s.columns || 3) ? ' few' : ''}">${across(clips, s).map(q => `<ul>${q.map(c => clipBox(c, s, now)).join('')}</ul>`).join('')}</div>`).join('')
          : `<ul class="clips" style="--n:${wires.length}">${items.map((c, k) => typeof c === 'string' ? `<li class="part">${wiresHtml(wires, k, [])}<h3>${c}</h3></li>` : clipBox(c, s, now, wires, k)).join('')}</ul>`;
    if (all.length && !chosen.length) out += '<p class="dim hint">Hold a clip to read, pin or bin it.</p>';
    out = `<div class="omni${wires && wires.length ? ' wired' : ''}">${out}</div>`;
    if (chosen.length) {
      const c = chosen[0], one = chosen.length === 1, pinned = chosen.every(q => q.pinned);
      return out + `<div class="foot chosen">${sign('clipnone', 'close', 'Choose nothing', '')}<p role="status"><b>${chosen.length} chosen</b><small>${esc(one ? [ago(c.at, now), held(c, s.devices), c.chars > 260 ? count(c.chars) + ' characters' : ''].filter(Boolean).join(' · ') : '')}</small></p>`
        + (one && c.kind === 'text' ? sign('clipread', 'eye', readAll(c), c.id) : '') + sign('clippin', 'pin', pinned ? 'Unpin' : 'Pin', '', pinned ? 'lit' : '') + sign('clipbin', 'bin', 'Remove from this ' + hand() + '’s list', '') + '</div>';
    }
    // What just happened, and the one main action, always in reach at the bottom.
    const gone = [].concat(s.undo || []).length, said = gone ? `<p role="status"><span class="grow">${gone > 1 ? gone + ' clips' : 'Clip'} removed from this ${hand()}’s list.</span>${button('clipundo', 'Undo', '', 'plain')}</p>` : s.said ? `<p role="status">${esc(s.said)}</p>` : '';
    return out + `<div class="foot">${said}${button('clipsend', 'Add my copy', '', 'main wide', ' aria-label="Add this ' + hand() + '’s clipboard"')}</div>`;
  }

  // The shape says what it is, the colour whose it is. A tap on a file gets it, a tap on a folder opens it; the sign at the end gets either.
  const row = (it, now, act, color) => `<li class="thing"><button type="button" class="what" data-act="${it.dir ? 'folder' : act}" data-id="${esc(it.path)}" aria-label="${it.dir ? 'Open' : 'Get'} ${esc(it.name)}">`
    + `${paint.fileIcon(paint.kindOf(it.name, it.dir), color, 30)}<span><b>${esc(it.name)}</b><small>${[it.dir ? '' : size(it.size || 0), ago(it.at, now)].filter(Boolean).join(' · ')}</small></span></button>`
    + sign(act, 'get', `Get ${it.name}`, it.path) + '</li>';

  // s: {devices, from, path, items (null while asking), error, slow}
  function filesView(s, now, fresh) {
    const list = computers(s.devices);
    const d = list.find(x => x.id === s.from);
    if (!d) return nobody;
    let out = `<div class="clipbar">${strip(s, { can: (s.keeps && !fresh ? [''] : []).concat(list.map(x => x.id)), chosen: d.id, act: 'from', says: 'Files of' })}</div>`;
    if (!fresh && s.path) out += `<div class="path">${sign('up', 'back', 'Up one folder', '')}<span>${esc(s.path.split('/').join(' / '))}</span></div>`;
    if (s.error) return out + trouble(s.error, 'again');
    if (!s.items) return out + (s.slow ? trouble(`No answer from ${d.name} yet.`, 'again') : `<p class="dim pad">Asking ${esc(d.name)}…</p>`);
    if (!s.items.length) {
      const none = fresh ? `Nothing new in the folders ${d.name} shares.`
        : s.path ? 'This folder is empty.' : `${d.name} shares no folders yet. Choose them in Joy Portal on that computer.`;
      return out + `<p class="dim pad">${esc(none)}</p>` + button('again', 'Look again', '', 'wide');
    }
    const items = fresh ? s.items : s.items.slice().sort((a, b) => (b.dir - a.dir) || String(a.name).localeCompare(String(b.name)));
    return out + `<ul>${items.slice(0, 300).map(it => row(it, now, 'get', d.color)).join('')}</ul>`
      + '<p class="dim pad">What you get is saved in Downloads, in Joy Portal.</p>';
  }

  const api = { wiresHtml, sign, ago, holders, title, fontFor, readAll, ways, waysHtml, across, colourIn, inked, columns, strip, colourOf, computers, omniView, filesView, size, dots, ordered, PART };
  root.PortalReal = api;
  if (typeof module === 'object' && module.exports) module.exports = api;
  if (typeof document === 'undefined' || !root.__portalNative) return;

  // ---------- no pretend pictures in the app: one quiet picture until real wallpapers exist
  const quiet = 'data:image/svg+xml,' + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="800" viewBox="0 0 1280 800"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#1b1730"/><stop offset="1" stop-color="#0c0a16"/></linearGradient></defs><rect width="1280" height="800" fill="url(#g)"/></svg>');
  if (typeof PIC !== 'undefined') for (const k of Object.keys(PIC)) PIC[k].src = quiet;
  document.documentElement.style.setProperty('--quiet', `url("${quiet}")`);
  document.body.classList.add('real');
  if (typeof TABS !== 'undefined') TABS = 5;
  if (typeof desk === 'function') {
    const picture = new Image();
    picture.src = quiet;
    desk = () => picture;            // the live screen's design shows no invented desktop
  }

  // ---------- the store both the room and the first screen read
  const portal = root.portal;
  const data = { devices: [], me: null, clips: null, said: '', useOn: '', chosen: {}, from: '', path: '', items: null, fresh: null, error: '', slow: false, squares: false, reading: '', full: null, part: 0, pics: {}, going: {}, undo: [], auto: undefined };
  try { data.squares = localStorage.getItem('portalClips') === 'squares'; } catch (e) { /* rows */ }
  const watchers = [];
  const changed = () => watchers.forEach(f => f());
  const words = e => e && e.message || 'Joy Portal could not do that.';
  let waitT = 0;
  const wait = () => {
    clearTimeout(waitT);
    data.slow = false;
    waitT = setTimeout(() => { data.slow = true; changed(); }, 8000);
  };

  api.data = data;
  api.watch = f => watchers.push(f);
  api.say = t => { data.said = t; changed(); };
  api.devices = list => {
    data.devices = list || [];
    const can = computers(data.devices);
    if (!can.some(d => d.id === data.from)) Object.assign(data, { from: can.length ? can[0].id : '', path: '', items: null, fresh: null, error: '' });
    changed();
  };
  // The small pictures of the picture clips, asked once each.
  const asked = {}, images = {};
  const keep = (id, jpeg) => {
    if (!jpeg) return;
    data.pics[id] = 'data:image/jpeg;base64,' + jpeg;
    changed();
  };
  const pictures = () => (data.clips || []).forEach(c => {
    if (c.kind !== 'picture' || asked[c.id]) return;
    asked[c.id] = true;
    portal.cmd('clip_picture', { id: c.id, side: 360 }).then(r => { if (r && !r.pending) keep(c.id, r.jpeg); }, () => { asked[c.id] = false; });
  });
  portal.on('clip_picture', r => keep(r.id, r.jpeg));
  // Copied files come only when somebody uses them; their clip shows how far they are and says where they went.
  portal.on('job', j => {
    if (!j.clip) return;
    const was = data.going[j.clip];
    data.going[j.clip] = j;
    if (j.state === 'done' && !(was && was.state === 'done')) done('In your Joy Portal folder.');
    else if (j.state === 'failed' && !(was && was.state === 'failed')) done('They did not come through. Tap to try again.');
    else changed();
  });
  api.picture = id => {
    const url = data.pics[id];
    if (!url) return null;
    if (!images[id]) {
      images[id] = new Image();
      images[id].onload = changed;
      images[id].src = url;
    }
    return images[id].complete ? images[id] : null;
  };
  api.clips = () => portal.cmd('clips').then(c => { data.clips = c || []; pictures(); changed(); }, e => api.say(words(e)));
  api.auto = on => portal.cmd('app_auto_copy', on === undefined ? {} : { on }).then(r => { data.auto = !!(r && r.on); changed(); }, () => {});
  // "By itself": before the app knows the command there is no such choice. What he chose is kept while a permission is
  // still missing, so that it goes on by itself once he comes back with it.
  api.alone = on => portal.cmd('app_auto_send', on === undefined ? {} : { on }).then(r => {
    data.alone = r && 'supported' in r ? r : null;
    if (data.alone && data.alone.on) data.wants = false;
    changed();
    if (on === undefined && data.wants && r.logs && r.overlay) return api.alone(true);
  }, () => {});
  api.way = way => {
    data.wants = way === 'alone';
    if (way === 'alone') return api.alone(true);
    return Promise.all([data.alone && data.alone.on ? api.alone(false) : null, api.auto(way === 'open')]);
  };
  // The next thing that is missing: the permission, or staying connected.
  api.allow = () => (data.alone && !data.alone.overlay ? portal.cmd('app_auto_send_allow') : portal.cmd('app_stay', { on: true }))
    .then(() => api.alone(), e => { api.say(words(e)); return api.alone(); });
  api.status = () => portal.cmd('status').then(r => { data.me = r && r.color || null; changed(); }, () => {});
  api.sendClip = () => portal.cmd('app_send_clip').then(r => {
    api.say(r.sent ? (computers(data.devices).length ? 'Sent to your devices.' : 'Added to the list. No device of your own is reachable right now.')
      : r.why === 'secret' ? 'This clipboard is marked secret, so it was not read.'
        : r.why === 'bad' ? 'That copy could not be read.' : 'There is nothing on this ' + hand() + '’s clipboard to add.');
    return api.clips();
  }, e => api.say(words(e)));
  // A clip onto this phone's clipboard, or onto a computer's. Answers what was done, in plain words.
  let waiting = null;      // the clip whose text must arrive here before it can be sent on
  const done = t => { api.say(t); return t; };
  api.useClip = (id, to) => {
    const d = data.devices.find(x => x.id === to);
    waiting = null;
    // Files can only be sent on by the device they were copied on, so here a tap always brings them to this phone.
    const c = (data.clips || []).find(x => x.id === id);
    if (c && c.kind === 'files') {
      if (coming(c, data) != null) return Promise.resolve(done('They are on their way.'));
      return portal.cmd('clip_use', { id }).then(() => done(isHere(c, data.devices) ? 'In your Joy Portal folder.' : 'Getting ' + paint.clipFiles(c, 1).words.replace(/^M/, 'm') + '…'), e => done(words(e)));
    }
    if (!d) return portal.cmd('clip_use', { id }).then(() => done('It goes on this ' + hand() + '’s clipboard.'), e => done(words(e)));
    const sent = () => done('Sent to ' + d.name + '’s clipboard.');
    return portal.cmd('clip_use', { id, to }).then(sent, e => {
      if (!/Open it on this device first/.test(words(e))) return done(words(e));
      waiting = { id, to };
      return portal.cmd('clip_text', { id }).then(r => {
        if (r.pending) return done('Getting the whole clip first…');
        waiting = null;
        return portal.cmd('clip_use', { id, to }).then(sent, x => done(words(x)));
      }, x => done(words(x)));
    });
  };
  api.read = id => {
    Object.assign(data, { reading: id, full: null, part: 0, chosen: {} });
    changed();
    portal.cmd('clip_text', { id }).then(r => { if (data.reading === id && !r.pending) { data.full = r.text; changed(); } },
      e => { data.reading = ''; api.say(words(e)); });
  };
  api.turn = by => {
    data.part = Math.max(0, Math.min(Math.ceil((data.full || '').length / PART) - 1, data.part + by));
    changed();
  };
  api.closeRead = () => { Object.assign(data, { reading: '', full: null }); changed(); };
  api.shape = () => {
    data.squares = !data.squares;
    try { localStorage.setItem('portalClips', data.squares ? 'squares' : 'rows'); } catch (e) { /* not kept */ }
    changed();
  };
  // Held, a clip is chosen; then a tap chooses more. What is done next is done to all that are chosen.
  api.pick = id => { const c = Object.assign({}, data.chosen); if (c[id]) delete c[id]; else c[id] = true; data.chosen = c; changed(); };
  api.unpick = () => { data.chosen = {}; changed(); };
  const picked = () => { const c = (data.clips || []).filter(x => data.chosen[x.id]); data.chosen = {}; changed(); return c; };
  const each = (clips, name, more) => Promise.all(clips.map(c => portal.cmd(name, Object.assign({ id: c.id }, more)))).then(api.clips, e => { api.say(words(e)); return api.clips(); });
  api.pin = () => { const c = picked(); if (c.length) each(c, 'clip_pin', { pinned: !c.every(x => x.pinned) }); };
  let undoT = 0;
  const noUndo = () => { clearTimeout(undoT); data.undo = []; changed(); };
  api.bin = () => {
    const c = picked();
    if (!c.length) return;
    clearTimeout(undoT);
    data.undo = c.map(x => x.id);
    undoT = setTimeout(noUndo, 55000);          // the engine keeps them for 60 seconds
    each(c, 'clip_delete');
  };
  api.undo = () => {
    const c = data.undo.map(id => ({ id }));
    noUndo();
    if (c.length) each(c, 'clip_restore');
  };
  portal.on('clip_text', r => {
    if (data.reading === r.id) { data.full = r.text; changed(); }
    if (waiting && waiting.id === r.id) api.useClip(waiting.id, waiting.to);
  });

  // Both ask, show what is already known, and the fresh list follows as an event.
  api.browse = path => {
    Object.assign(data, { path: path || '', items: null, error: '' });
    changed();
    if (!data.from) return;
    wait();
    const from = data.from, at = data.path;
    portal.cmd('browse', { to: from, path: at }).then(r => {
      if (from === data.from && at === data.path && !r.pending) { data.items = r.items || []; changed(); }
    }, e => { if (from === data.from && at === data.path) { data.error = words(e); changed(); } });
  };
  api.justNow = () => {
    data.error = '';
    changed();
    if (!data.from) return;
    wait();
    const from = data.from;
    portal.cmd('just_now', { to: from }).then(list => {
      if (from === data.from && list && list.length) { data.fresh = list; changed(); }
    }, e => { if (from === data.from) { data.error = words(e); changed(); } });
  };
  api.choose = id => { Object.assign(data, { from: id, path: '', items: null, fresh: null, error: '' }); changed(); };
  api.get = path => portal.cmd('fetch', { from: data.from, paths: [path] }).catch(e => api.say(words(e)));

  portal.on('clips', c => { data.clips = c || []; pictures(); changed(); });
  portal.on('browse', d => {
    if (d.to !== data.from || d.path !== data.path) return;
    clearTimeout(waitT);
    Object.assign(data, { items: d.items || [], error: '' });
    changed();
  });
  portal.on('just_now', d => {
    if (d.to !== data.from) return;
    clearTimeout(waitT);
    Object.assign(data, { fresh: d.items || [], error: '' });
    changed();
  });
  portal.on('devices', d => api.devices(d));
})(typeof window === 'undefined' ? globalThis : window);
