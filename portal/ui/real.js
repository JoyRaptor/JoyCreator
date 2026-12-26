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

  // Who holds a clip. The engine's device list names the others, so an id that is not in it is this phone.
  function holders(on, devices) {
    const names = [];
    for (const id of on || []) {
      const d = (devices || []).find(x => x.id === id), n = d ? d.name : 'this phone';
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
    : String(clip.preview || '');

  // Short copies are big; longer ones get smaller so that they fit, never under 13 px.
  const fontFor = chars => chars <= 40 ? 26 : chars <= 100 ? 21 : chars <= 220 ? 17 : chars <= 420 ? 15 : 13;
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

  // Which device: a row of names in their colours, the chosen one with its line. Only when there is a choice.
  const names = (list, chosen, act, says) => `<div class="goes" role="group" aria-label="${esc(says)}"><div>${list.map(d =>
    `<button type="button" class="go" data-act="${act}" data-id="${esc(d.id)}" aria-pressed="${d.id === chosen}"><span style="${paint.words(d.color)}">${esc(d.name)}</span><i style="${paint.fill(d.color)}"></i></button>`).join('')}</div></div>`;

  const nobody = '<p class="dim pad">No computer of your own can be reached right now. On a computer you paired, both sides must say it is yours.</p>';
  const trouble = (text, act) => `<p class="note" role="alert">${esc(text)}</p>${button(act, 'Try again', '', 'main wide')}`;

  // One small dot a holder, in that device's own colour.
  function dots(on, devices, me) {
    const seen = {};
    return (on || []).map(id => {
      const d = (devices || []).find(x => x.id === id), name = d ? d.name : 'this phone';
      if (seen[name]) return null;
      seen[name] = true;
      return { name, color: d ? d.color : me };
    }).filter(Boolean);
  }
  const dotsHtml = list => list.map(d => `<i class="d" style="${paint.fill(d.color)}" title="${esc(d.name)}"></i>`).join('');

  // Pinned first, otherwise as the engine lists them.
  const ordered = clips => (clips || []).slice().sort((a, b) => !!b.pinned - !!a.pinned);

  function clipRow(c, s, now) {
    const usable = c.kind === 'text' || c.kind === 'picture', who = dots(c.on, s.devices, s.me);
    const when = [ago(c.at, now), held(c, s.devices)].filter(Boolean).join(' · ');
    const label = c.kind === 'picture' ? title(c) : String(c.preview || '').slice(0, 80);
    const pic = s.pics && s.pics[c.id];
    const chars = c.chars || String(c.preview || '').length;
    const inside = c.kind === 'picture'
      ? `<span class="edge" style="${paint.fill(c.color)}">${pic ? `<img alt="" src="${esc(pic)}">` : '<span class="wait">Picture</span>'}</span><span class="cap" style="${paint.words(c.color)}">${esc(title(c))}</span>`
      : `<span class="words" style="font-size:${fontFor(chars)}px;${paint.words(c.color)}">${esc(c.preview)}</span>`;
    return `<li class="clipcard${c.cut ? ' more' : ''}"><button type="button" class="clip" data-act="clipuse" data-id="${esc(c.id)}" aria-label="${esc(label + '. ' + when + (usable ? '' : '. Cannot be used yet'))}"${usable ? '' : ' disabled'}>${inside}</button>`
      + `<div class="meta"><span class="dots" role="img" aria-label="${esc(held(c, s.devices))}">${dotsHtml(who)}</span><small>${esc(ago(c.at, now))}${c.kind === 'text' && c.cut && c.chars && !s.squares ? ' · ' + count(c.chars) + ' characters' : ''}</small>`
      + (c.kind === 'text' ? sign('clipread', 'eye', readAll(c) + ': ' + label, c.id) : '')
      + sign('clippin', 'pin', (c.pinned ? 'Unpin: ' : 'Pin: ') + label, c.id, c.pinned ? 'lit' : '')
      + sign('clipbin', 'bin', 'Bin: ' + label, c.id) + '</div></li>';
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
  function omniView(s, now) {
    if (s.reading) return reading(s);
    const list = computers(s.devices), to = list.some(d => d.id === s.useOn) ? s.useOn : '';
    // First where a tap puts a clip, each name in its device's colour; the settings are behind one quiet sign.
    const goes = [{ id: '', name: 'This phone', color: s.me }].concat(list);
    let out = '<div class="clipbar">' + (list.length ? names(goes, to, 'clipto', 'A tap on a clip puts it on').replace('<div>', '<small>A tap puts it on</small><div>') : '<small class="goes">A tap copies it to this phone</small>')
      + sign('clipshape', s.squares ? 'rows' : 'squares', s.squares ? 'Rows' : 'Squares', '') + sign('clipmore', s.more ? 'close' : 'tune', 'Omniclip settings', '', '', ` aria-expanded="${!!s.more}"`) + '</div>';
    const all = ordered(s.clips).slice(0, 40), key = [], named = {};
    if (s.more) {
      for (const c of all) for (const d of dots(c.on, s.devices, s.me)) if (!named[d.name]) { named[d.name] = true; key.push(d); }
      out += '<section class="more">'
        + (s.auto === undefined ? '' : `<button type="button" class="hb wide switch plain" data-act="auto" role="switch" aria-checked="${!!s.auto}"><span>Add what I copied when I open Joy Portal</span><b>${s.auto ? 'On' : 'Off'}</b></button>`)
        + '<p class="dim pad">Android lets Portal read the clipboard only while Portal is in front. Clips marked secret are never read.</p>'
        + (key.length ? `<p class="dim pad key">A dot is a device that has the clip: ${key.map(d => `<span class="who">${dotsHtml([d])}<span style="${paint.words(d.color)}">${esc(d.name)}</span></span>`).join(' ')}</p>` : '') + '</section>';
    }
    out += !s.clips ? '<p class="dim pad">Reading the clips…</p>'
      : !all.length ? '<p class="dim pad empty">No clips yet. Copy something on one of your own computers, or add what you copied here.</p>'
        : `<ul class="clips${s.squares ? ' squares' : ''}">${all.map(c => clipRow(c, s, now)).join('')}</ul>`;
    // What just happened, and the one main action, always in reach at the bottom.
    const said = s.undo ? `<p role="status"><span class="grow">Clip removed from this phone’s list.</span>${button('clipundo', 'Undo', '', 'plain')}</p>` : s.said ? `<p role="status">${esc(s.said)}</p>` : '';
    return out + `<div class="foot">${said}${button('clipsend', 'Add my copy', '', 'main wide', ' aria-label="Add this phone’s clipboard"')}</div>`;
  }

  // A tap on a file gets it, a tap on a folder opens it; the sign at the end gets either.
  const row = (it, now, act) => `<li class="thing"><button type="button" class="what" data-act="${it.dir ? 'folder' : act}" data-id="${esc(it.path)}" aria-label="${it.dir ? 'Open' : 'Get'} ${esc(it.name)}">`
    + `${svg(it.dir ? 'folder' : 'file')}<span><b>${esc(it.name)}</b><small>${[it.dir ? '' : size(it.size || 0), ago(it.at, now)].filter(Boolean).join(' · ')}</small></span></button>`
    + sign(act, 'get', `Get ${it.name}`, it.path) + '</li>';

  // s: {devices, from, path, items (null while asking), error, slow}
  function filesView(s, now, fresh) {
    const list = computers(s.devices);
    const d = list.find(x => x.id === s.from);
    if (!d) return nobody;
    let out = list.length > 1 ? `<div class="clipbar">${names(list, d.id, 'from', 'Files of')}</div>` : `<p class="dim pad">On ${esc(d.name)}</p>`;
    if (!fresh && s.path) out += `<div class="path">${sign('up', 'back', 'Up one folder', '')}<span>${esc(s.path.split('/').join(' / '))}</span></div>`;
    if (s.error) return out + trouble(s.error, 'again');
    if (!s.items) return out + (s.slow ? trouble(`No answer from ${d.name} yet.`, 'again') : `<p class="dim pad">Asking ${esc(d.name)}…</p>`);
    if (!s.items.length) {
      const none = fresh ? `Nothing new in the folders ${d.name} shares.`
        : s.path ? 'This folder is empty.' : `${d.name} shares no folders yet. Choose them in Joy Portal on that computer.`;
      return out + `<p class="dim pad">${esc(none)}</p>` + button('again', 'Look again', '', 'wide');
    }
    const items = fresh ? s.items : s.items.slice().sort((a, b) => (b.dir - a.dir) || String(a.name).localeCompare(String(b.name)));
    return out + `<ul>${items.slice(0, 300).map(it => row(it, now, 'get')).join('')}</ul>`
      + '<p class="dim pad">What you get is saved in Downloads, in Joy Portal.</p>';
  }

  const api = { sign, ago, holders, title, fontFor, readAll, colourOf, computers, omniView, filesView, size, dots, ordered, PART };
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
  const data = { devices: [], me: null, clips: null, said: '', useOn: '', from: '', path: '', items: null, fresh: null, error: '', slow: false, squares: false, more: false, reading: '', full: null, part: 0, pics: {}, undo: '', auto: undefined };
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
  api.status = () => portal.cmd('status').then(r => { data.me = r && r.color || null; changed(); }, () => {});
  api.sendClip = () => portal.cmd('app_send_clip').then(r => {
    api.say(r.sent ? (computers(data.devices).length ? 'Sent to your devices.' : 'Added to the list. No device of your own is reachable right now.')
      : r.why === 'secret' ? 'This clipboard is marked secret, so it was not read.'
        : r.why === 'bad' ? 'That copy could not be read.' : 'There is nothing on this phone’s clipboard to add.');
    return api.clips();
  }, e => api.say(words(e)));
  // A clip onto this phone's clipboard, or onto a computer's. Answers what was done, in plain words.
  let waiting = null;      // the clip whose text must arrive here before it can be sent on
  const done = t => { api.say(t); return t; };
  api.useClip = (id, to) => {
    const d = data.devices.find(x => x.id === to);
    waiting = null;
    if (!d) return portal.cmd('clip_use', { id }).then(() => done('It goes on this phone’s clipboard.'), e => done(words(e)));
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
    Object.assign(data, { reading: id, full: null, part: 0 });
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
  api.more = to => { data.more = to === undefined ? !data.more : to; changed(); };
  api.pin = id => {
    const c = (data.clips || []).find(x => x.id === id);
    if (c) portal.cmd('clip_pin', { id, pinned: !c.pinned }).then(api.clips, e => api.say(words(e)));
  };
  let undoT = 0;
  const noUndo = () => { clearTimeout(undoT); data.undo = ''; changed(); };
  api.bin = id => portal.cmd('clip_delete', { id }).then(() => {
    clearTimeout(undoT);
    data.undo = id;
    undoT = setTimeout(noUndo, 60000);          // the engine keeps it that long
    return api.clips();
  }, e => api.say(words(e)));
  api.undo = () => {
    const id = data.undo;
    noUndo();
    if (id) portal.cmd('clip_restore', { id }).then(api.clips, e => api.say(words(e)));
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
