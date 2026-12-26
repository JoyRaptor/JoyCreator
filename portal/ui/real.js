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

  // s: {devices, clips (null until read), useOn, said}
  function omniView(s, now) {
    const list = computers(s.devices), to = list.some(d => d.id === s.useOn) ? s.useOn : '';
    let out = button('clipsend', 'Send this phone’s clipboard', '', 'main wide')
      + '<p class="dim pad">Android lets Portal read the clipboard only while Portal is open, so it goes when you tap. Clips marked secret are never read.</p>';
    if (s.said) out += `<p class="note" role="status">${esc(s.said)}</p>`;
    if (list.length) out += '<h2>A tap on a clip</h2>' + chooser(list, to, 'clipto', 'Copies it here').replace(/>([^<]+)<\/button>/g, (m, n) => `>${n === 'Copies it here' ? n : 'Types it on ' + n}</button>`);
    if (!s.clips) return out + '<p class="dim pad">Reading the clips…</p>';
    if (!s.clips.length) return out + '<p class="dim pad">No clips yet. Copy something on one of your own computers, or send this phone’s.</p>';
    return out + '<ul class="clips">' + s.clips.slice(0, 40).map((c, i) => {
      const l = look(c, s.devices, now), usable = c.kind === 'text';
      return `<li><button type="button" class="clip" data-act="clipuse" data-id="${esc(c.id)}" data-i="${i}" aria-label="${esc(l.title + '. ' + l.sub + (usable ? '' : '. Cannot be used yet'))}"${usable ? '' : ' disabled'}><canvas></canvas></button><span class="dim held">${esc(held(c, s.devices))}</span></li>`;
    }).join('') + '</ul>';
  }

  const row = (it, now, act) => `<li class="card"><div class="row"><div class="grow"><b>${esc(it.name)}</b><span class="dim">${[it.dir ? 'Folder' : size(it.size || 0), ago(it.at, now)].filter(Boolean).join(' · ')}</span></div>`
    + (it.dir ? button('folder', 'Open', it.path, '', ` aria-label="Open ${esc(it.name)}"`) : button(act, 'Get', it.path, 'main', ` aria-label="Get ${esc(it.name)}"`)) + '</div></li>';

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

  const api = { ago, holders, look, computers, omniView, filesView, size };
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
  const data = { devices: [], clips: null, said: '', useOn: '', from: '', path: '', items: null, fresh: null, error: '', slow: false };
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
  api.useClip = (id, to) => {
    const c = (data.clips || []).find(x => x.id === id), d = data.devices.find(x => x.id === to);
    if (!c) return Promise.resolve();
    api.say(d ? 'Typing it on ' + d.name + '…' : '');
    return portal.cmd('app_clip', { id, preview: c.preview, to: d ? d.id : '' })
      .then(() => { if (!d) api.say('On this phone’s clipboard now.'); }, e => api.say(words(e)));
  };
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
  portal.on('app_typed', r => api.say(r.why ? 'It did not all arrive: ' + r.why : 'Typed.'));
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
