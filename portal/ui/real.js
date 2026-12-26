// The omniclip, the files and "Just now", for real: what is known about them, the commands that fill them, and
// their three screens. In a plain browser with no app it only offers the pure parts (tested in portal/ui-test).
(function (root) {
  'use strict';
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

  function look(clip, devices, now) {
    const text = String(clip.preview || ''), colour = /^#[0-9a-f]{6}$/i.test(text.trim());
    const held = holders(clip.on, devices);
    return {
      title: text,
      sub: [ago(clip.at, now), held.length ? 'On ' + held.join(', ') : ''].filter(Boolean).join(' · '),
      ic: /^https?:\/\//i.test(text) ? 'link' : colour ? 'drop' : 'text',
      sw: colour ? text.trim() : null
    };
  }

  const computers = devices => (devices || []).filter(d => d.kind === 'computer' && d.mine && d.state === 'online');

  const button = (act, label, more, kind, extra) =>
    `<button type="button" class="hb${kind ? ' ' + kind : ''}" data-act="${act}"${more != null && more !== '' ? ` data-id="${esc(more)}"` : ''}${extra || ''}>${label}</button>`;

  // Which computer: chips, only when there is a choice.
  function chooser(list, chosen, act, first) {
    const all = (first ? [{ id: '', name: first }] : []).concat(list);
    if (all.length < 2) return '';
    return `<div class="row chips" role="group">${all.map(d => button(act, esc(d.name), d.id, d.id === chosen ? 'main' : '', ` aria-pressed="${d.id === chosen}"`)).join('')}</div>`;
  }

  const nobody = '<p class="dim pad">No computer of your own can be reached right now. On a computer you paired, both sides must say it is yours.</p>';
  const trouble = (text, act) => `<p class="note" role="alert">${esc(text)}</p>${button(act, 'Try again', '', 'main wide')}`;

  // One small dot a holder: this phone has its own colour, the others keep theirs by their place among the devices.
  function dots(on, devices) {
    const ids = (devices || []).map(d => d.id).sort(), seen = {};
    return (on || []).map(id => {
      const k = ids.indexOf(id), cls = k < 0 ? 'me' : 'c' + k % 5, name = k < 0 ? 'this phone' : devices.find(d => d.id === id).name;
      if (seen[name]) return null;
      seen[name] = true;
      return { cls, name };
    }).filter(Boolean);
  }
  const dotsHtml = list => list.map(d => `<i class="d ${d.cls}" title="${esc(d.name)}"></i>`).join('');

  // Pinned first, otherwise as the engine lists them.
  const ordered = clips => (clips || []).slice().sort((a, b) => !!b.pinned - !!a.pinned);

  function clipRow(c, i, s, now) {
    const l = look(c, s.devices, now), usable = c.kind === 'text', who = dots(c.on, s.devices);
    const small = (act, label) => button(act, label, c.id, '', ` aria-label="${esc(label + ': ' + l.title)}"`);
    return `<li><button type="button" class="clip" data-act="clipuse" data-id="${esc(c.id)}" data-i="${i}" aria-label="${esc(l.title + '. ' + l.sub + (usable ? '' : '. Cannot be used yet'))}"${usable ? '' : ' disabled'}><canvas></canvas></button>`
      + `<div class="meta"><span class="dots" role="img" aria-label="${esc(held(c, s.devices))}">${dotsHtml(who)}</span>`
      + (usable ? small('clipread', 'Read') : '') + small('clippin', c.pinned ? 'Unpin' : 'Pin') + small('clipbin', 'Bin') + '</div></li>';
  }

  // s: {devices, clips (null until read), useOn, said, squares, reading, full, undo}
  function omniView(s, now) {
    const list = computers(s.devices), to = list.some(d => d.id === s.useOn) ? s.useOn : '';
    let out = button('clipsend', 'Send this phone’s clipboard', '', 'main wide')
      + '<p class="dim pad">Android lets Portal read the clipboard only while Portal is open, so it goes when you tap. Clips marked secret are never read.</p>';
    if (s.said) out += `<p class="note" role="status">${esc(s.said)}</p>`;
    if (s.undo) out += `<div class="row note" role="status"><span class="grow">Clip removed from this phone’s list.</span>${button('clipundo', 'Undo', '')}</div>`;
    if (s.reading) out += `<section class="card full">${s.full == null ? '<p class="dim">Getting the whole text…</p>' : `<pre>${esc(s.full)}</pre>`}${button('clipclose', 'Close', '', 'wide')}</section>`;
    if (list.length) out += '<h2>A tap on a clip</h2>' + chooser(list, to, 'clipto', 'Copies it here').replace(/>([^<]+)<\/button>/g, (m, n) => `>${n === 'Copies it here' ? n : 'Puts it on ' + n}</button>`);
    if (!s.clips) return out + '<p class="dim pad">Reading the clips…</p>';
    if (!s.clips.length) return out + '<p class="dim pad">No clips yet. Copy something on one of your own computers, or send this phone’s.</p>';
    const all = ordered(s.clips).slice(0, 40), key = [], named = {};
    for (const c of all) for (const d of dots(c.on, s.devices)) if (!named[d.name]) { named[d.name] = true; key.push(d); }
    out += `<div class="row keys"><span class="grow dim">${key.map(d => dotsHtml([d]) + ' ' + esc(d.name)).join(' &nbsp; ')}</span>${button('clipshape', s.squares ? 'Rows' : 'Squares', '')}</div>`;
    return out + `<ul class="clips${s.squares ? ' squares' : ''}">${all.map((c, i) => clipRow(c, i, s, now)).join('')}</ul>`;
  }

  const row = (it, now, act) => `<li class="card"><div class="row"><div class="grow"><b>${esc(it.name)}</b><span class="dim">${[it.dir ? 'Folder' : size(it.size || 0), ago(it.at, now)].filter(Boolean).join(' · ')}</span></div>`
    + (it.dir ? button('folder', 'Open', it.path, '', ` aria-label="Open ${esc(it.name)}"`) : '')
    + button(act, it.dir ? 'Get folder' : 'Get', it.path, 'main', ` aria-label="Get ${esc(it.name)}"`) + '</div></li>';

  // s: {devices, from, path, items (null while asking), error, slow}
  function filesView(s, now, fresh) {
    const list = computers(s.devices);
    const d = list.find(x => x.id === s.from);
    if (!d) return nobody;
    let out = chooser(list, d.id, 'from');
    if (!fresh && s.path) out += `<div class="row">${button('up', '‹ Back', '')}<span class="grow dim">${esc(s.path)}</span></div>`;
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

  const api = { ago, holders, look, computers, omniView, filesView, size, dots, ordered };
  root.PortalReal = api;
  if (typeof module === 'object' && module.exports) module.exports = api;
  if (typeof document === 'undefined' || !root.__portalNative) return;

  // ---------- no pretend pictures in the app: one quiet picture until real wallpapers exist
  const quiet = 'data:image/svg+xml,' + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="800" viewBox="0 0 1280 800"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#1b1730"/><stop offset="1" stop-color="#0c0a16"/></linearGradient></defs><rect width="1280" height="800" fill="url(#g)"/></svg>');
  if (typeof PIC !== 'undefined') for (const k of Object.keys(PIC)) PIC[k].src = quiet;
  document.documentElement.style.setProperty('--quiet', `url("${quiet}")`);
  document.body.classList.add('real');
  if (typeof desk === 'function') {
    const picture = new Image();
    picture.src = quiet;
    desk = () => picture;            // the live screen's design shows no invented desktop
  }

  // ---------- the store both the room and the first screen read
  const portal = root.portal;
  const data = { devices: [], clips: null, said: '', useOn: '', from: '', path: '', items: null, fresh: null, error: '', slow: false, squares: false, reading: '', full: null, undo: '' };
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
  api.clips = () => portal.cmd('clips').then(c => { data.clips = c || []; changed(); }, e => api.say(words(e)));
  api.sendClip = () => portal.cmd('app_send_clip').then(r => {
    api.say(r.sent ? (computers(data.devices).length ? 'Sent to your devices.' : 'Added to the list. No device of your own is reachable right now.')
      : r.why === 'secret' ? 'This clipboard is marked secret, so it was not read.' : 'There is no text on this phone’s clipboard.');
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
    Object.assign(data, { reading: id, full: null });
    changed();
    portal.cmd('clip_text', { id }).then(r => { if (data.reading === id && !r.pending) { data.full = r.text; changed(); } },
      e => { data.reading = ''; api.say(words(e)); });
  };
  api.closeRead = () => { Object.assign(data, { reading: '', full: null }); changed(); };
  api.shape = () => {
    data.squares = !data.squares;
    try { localStorage.setItem('portalClips', data.squares ? 'squares' : 'rows'); } catch (e) { /* not kept */ }
    changed();
  };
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

  portal.on('clips', c => { data.clips = c || []; changed(); });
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
