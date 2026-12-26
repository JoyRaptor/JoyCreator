// The room's first screen inside the app: the real devices and transfers (portal/SPEC.md). The mixer stays as it
// is, behind the Joybot button, as the design preview. In a plain browser this does nothing.
(function () {
  'use strict';
  const root = typeof window === 'undefined' ? globalThis : window;

  const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g,
    c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

  const size = n => n < 1e3 ? n + ' B' : n < 1e6 ? Math.round(n / 1e3) + ' KB' : n < 1e9 ? (n / 1e6).toFixed(1) + ' MB' : (n / 1e9).toFixed(2) + ' GB';

  // What is said about a device is only what the engine knows.
  function where(d) {
    if (d.state === 'online') return d.path === 'relay' ? 'Ready, through a relay' : d.path === 'direct' ? 'Ready, straight to it' : 'Ready';
    return d.state === 'asleep' ? 'Asleep' : 'Not reachable right now';
  }

  const button = (act, label, more, kind) =>
    `<button type="button" class="hb${kind ? ' ' + kind : ''}" data-act="${act}"${more ? ` data-id="${esc(more)}"` : ''}>${label}</button>`;

  function device(d, forgetting) {
    return `<li class="card"><div class="row"><div class="grow"><b>${esc(d.name)}</b><span class="dim">${d.kind === 'phone' ? 'Phone or tablet' : 'Computer'} · ${where(d)}</span></div><i class="dot ${esc(d.state)}"></i></div>`
      + (forgetting === d.id
        // The app's web view shows no confirm box, so the question stands here.
        ? `<p>Forget it? You would have to pair it again.</p><div class="row">${button('keep', 'Keep', d.id)}${button('forgetyes', 'Yes, forget', d.id, 'main')}</div></li>`
        : (d.kind === 'computer' && d.mine && d.state === 'online' ? `<div class="row">${button('control', 'Trackpad', d.id, 'main')}${button('screen', 'See screen', d.id)}${button('sound', 'Sound', d.id)}${button('type', 'Type', d.id)}</div>` : '')
        + `<div class="row">${button('send', 'Send files', d.id, 'main')}${button('mine', d.mine ? 'My own device: yes' : 'My own device: no', d.id)}${button('forget', 'Forget', d.id)}</div></li>`);
  }

  function job(j) {
    const active = j.state === 'moving' || j.state === 'waiting';
    const pct = j.total > 0 ? Math.min(100, Math.floor(j.done / j.total * 100)) : 0;
    const words = j.state === 'done' ? (j.dir === 'in' ? 'Saved in Downloads, in Joy Portal' : 'Sent')
      : j.state === 'failed' ? 'Stopped'
        : j.state === 'waiting' ? (j.dir === 'in' ? 'Waiting for the other device. It goes on by itself while Portal stays open' : 'Waiting for the other device')
          : (j.dir === 'in' ? 'Arriving' : 'Sending') + (j.total > 0 ? `, ${pct}% of ${size(j.total)}` : '');
    return `<li class="card"><div class="row"><div class="grow"><b>${esc(j.name)}</b><span class="dim">${words}</span></div>${active ? button('cancel', 'Cancel', j.job) : ''}</div>`
      + (active ? `<div class="meter"><i style="width:${pct}%"></i></div>` : '') + '</li>';
  }

  function notes(s) {
    let out = '';
    if (s.about && !s.about.real) out += '<p class="note">This build has no engine. The devices here are pretend and nothing is sent.</p>';
    if (s.about && s.about.problem) out += `<p class="note">${esc(s.about.problem)}</p>` + (s.about.lost ? button('startover', 'Start again', '', 'main') : button('retry', 'Try again', '', 'main'));
    if (s.message) out += `<p class="note" role="alert">${esc(s.message)} ${button('dismiss', 'OK', '')}</p>`;
    return out;
  }

  function transfers(s) {
    const mine = s.jobs.filter(j => j.dir === 'in');
    return mine.length ? `<h2>Coming to this phone</h2><ul>${mine.slice().reverse().slice(0, 5).map(job).join('')}</ul>` : '';
  }

  const VIEWS = {
    devices(s) {
      const list = s.devices.length ? `<ul>${s.devices.map(d => device(d, s.forgetting)).join('')}</ul>`
        : '<p class="dim pad">No devices yet. Add your computer or another phone.</p>';
      const jobs = s.jobs.length ? `<h2>Transfers</h2><ul>${s.jobs.slice().reverse().map(job).join('')}</ul>` : '';
      return list + button('add', 'Add a device', '', 'main wide') + jobs
        + '<p class="dim pad">This phone can be reached while this room is open, or while files are moving.</p>';
    },
    add(s) {
      const mine = s.ticket
        ? `<img class="qr" alt="Pairing code" src="data:image/svg+xml,${encodeURIComponent(s.qr)}"><textarea readonly rows="3" aria-label="This phone’s code">${esc(s.ticket)}</textarea>`
          + `<div class="row">${button('copy', 'Copy', '')}${button('share', 'Send it', '')}</div><p class="dim">Keep this screen open until both show a number.</p>`
        : button('show', 'Show my code', '', 'main wide');
      return `<h2>On the other device, or here</h2>${mine}<h2>Or use the other device’s code</h2>`
        + `<textarea id="theirs" rows="3" placeholder="Paste its code here" aria-label="The other device’s code">${esc(s.theirs)}</textarea>`
        + `<div class="row">${button('paste', 'Paste', '')}${button('scan', 'Scan', '')}${button('join', s.joining ? 'Calling…' : 'Connect', '', 'main')}</div>`
        + button('home', 'Cancel', '', 'wide');
    },
    number(s) {
      return `<p class="pad">Does <b>${esc(s.peer)}</b> show the same number?</p><p class="num">${esc(s.number)}</p>`
        + (s.answered ? '<p class="dim pad">Waiting for the other side…</p>' : `<div class="row">${button('no', 'No', '', 'wide')}${button('yes', 'Yes, the same', '', 'main wide')}</div>`)
        + button('home', 'Cancel', '', 'wide');
    },
    own(s) {
      const d = s.devices.find(x => x.id === s.ownId);
      return `<p class="pad">Paired. Is <b>${esc(d ? d.name : 'that device')}</b> your own device?</p>`
        + '<p class="dim pad">Say yes on both devices to share more than files. Until then it may only send files.</p>'
        + `<div class="row">${button('notmine', 'Not mine', '', 'wide')}${button('ismine', 'It is mine', '', 'main wide')}</div>`;
    },
    omni(s) { return root.PortalReal.omniView(Object.assign({}, s.real, { devices: s.devices }), Date.now()); },
    files(s) { return root.PortalReal.filesView(Object.assign({}, s.real, { devices: s.devices }), Date.now()) + transfers(s); },
    fresh(s) { return root.PortalReal.filesView(Object.assign({}, s.real, { devices: s.devices, items: s.real.fresh }), Date.now(), true) + transfers(s); },
    unbuilt(s) {
      return `<p class="pad"><b>${esc(s.screen)}</b> is not built yet, so it does nothing for now.</p>`
        + button('design', 'Look at its design', '', 'wide') + button('home', 'Back to devices', '', 'main wide');
    }
  };

  const TITLES = { devices: 'Joy Portal', add: 'Add a device', number: 'Same number?', own: 'Your own device?', omni: 'Omniclip', files: 'Files', fresh: 'Just now', unbuilt: 'Not built yet' };
  // Real screens with no design of their own in the mixer's list.
  const REAL = [['omni', 'Omniclip'], ['files', 'Files'], ['fresh', 'Just now']];

  // screens: the mixer's [key, name] list.
  function render(s, screens) {
    const real = REAL.some(r => r[0] === s.view);
    const nav = `<nav class="hnav">${button('home', 'Devices', '', s.view === 'unbuilt' || real ? '' : 'on')}${REAL.map(([k, n]) => button(k, n, '', s.view === k ? 'on' : '')).join('')}${(screens || []).filter(([k]) => k !== 'omni').map(([k, n]) =>
      `<button type="button" class="hb${s.view === 'unbuilt' && s.screen === n ? ' on' : ''}" data-act="unbuilt" data-id="${esc(n)}">${esc(n)}</button>`).join('')}</nav>`;
    return `<header><h1 class="ti">${TITLES[s.view]}</h1><button type="button" class="orb" data-act="joybot" aria-label="Joybot: settings"><img src="art/bot.png" alt=""></button></header>`
      + nav + `<div class="body">${notes(s)}${VIEWS[s.view](s)}</div>`;
  }

  const fresh = () => ({ view: 'devices', about: null, devices: [], jobs: [], ticket: '', qr: '', theirs: '', joining: false, peer: '', number: '', answered: false, ownId: '', screen: '', message: '', forgetting: '', real: { clips: null, said: '', useOn: '', from: '', path: '', items: null, fresh: null, error: '', slow: false, squares: false, reading: '', full: null, undo: '' } });

  root.PortalHome = { render, fresh, where, esc };
  if (typeof document === 'undefined' || !root.__portalNative) return;

  const $ = id => document.getElementById(id), portal = root.portal;
  const state = fresh();
  const real = root.PortalReal;
  state.real = real.data;
  const screens = typeof SCR === 'undefined' ? [] : SCR;
  const home = document.createElement('div');
  home.id = 'home';
  $('stage').appendChild(home);
  const back = document.createElement('button');
  back.type = 'button';
  back.id = 'leave';
  back.textContent = '‹ Devices · design preview, nothing is sent';
  $('stage').appendChild(back);
  const menu = document.createElement('dialog');
  menu.innerHTML = '<h2>Joybot</h2><div class="dl2"><button type="button" data-m="design">Look and design</button><button type="button" data-m="texts">Messages on your computer</button><button type="button" data-m="close">Close</button></div>';
  document.body.appendChild(menu);
  document.body.classList.add('home');

  let drawn = '';
  function draw() {
    const html = render(state, screens);
    if (html === drawn) return;
    drawn = html;
    const box = $('theirs'), had = box && document.activeElement === box, at = home.querySelector('.body');
    const top = at ? at.scrollTop : 0;
    home.innerHTML = html;
    requestAnimationFrame(paintClips);
    home.querySelector('.body').scrollTop = top;
    if (had && $('theirs')) $('theirs').focus();
  }

  // The clips are drawn in the owner's chosen clip style, and each can have its own, as in the design.
  function paintClips() {
    const canvases = home.querySelectorAll('.clip canvas');
    if (!canvases.length || typeof clip !== 'function') return;
    const was = scr, q = Math.min(2.5, devicePixelRatio || 1);
    scr = 'omni';
    calc();
    setPal(S.color, LV.vivid);
    canvases.forEach((cv_, i) => {
      const id = cv_.parentNode.dataset.id, item = (real.data.clips || []).find(x => x.id === id);
      const w = cv_.parentNode.clientWidth, h = real.data.squares ? Math.min(w, 170) : 58;
      if (!item || !w) return;
      cv_.width = w * q;
      cv_.height = h * q;
      cv_.style.height = h + 'px';
      const c = cv_.getContext('2d');
      c.scale(q, q);
      // Never the style's big first card: it is made for a picture, and squeezes words.
      const l = real.look(item, state.devices, Date.now());
      l.sub = real.ago(item.at, Date.now());
      l.on = i ? 0 : .6;
      as('c' + i, () => clip(c, S.clips, i + 1, canvases.length + 1, 3, 3, w - 6, h - 6, l));
    });
    scr = was;
    calc();
    setPal(S.color, LV.vivid);
  }
  addEventListener('resize', () => { drawn = ''; draw(); });

  const fail = e => { state.message = e && e.message || 'Joy Portal could not do that.'; state.joining = false; draw(); };
  const ask = (name, args) => portal.cmd(name, args);

  function devices() {
    return ask('devices').then(d => { state.devices = d || []; real.devices(state.devices); draw(); }, fail);
  }

  // Ask again for what the open screen shows.
  function lookAgain() {
    if (state.view === 'omni') real.clips();
    if (state.view === 'files') real.browse(real.data.path);
    if (state.view === 'fresh') real.justNow();
  }

  function refresh() {
    return ask('app_about').then(a => {
      state.about = a;
      draw();
      if (a.problem) return;
      ask('app_jobs').then(j => { state.jobs = j || []; draw(); }, fail);
      return devices().then(lookAgain);
    }, fail);
  }

  function leaveAdd() {
    if (state.view === 'add' || state.view === 'number') ask('pair_close').catch(() => {});
    Object.assign(state, { ticket: '', qr: '', theirs: '', joining: false, answered: false });
  }

  function go(view) { state.view = view; state.message = ''; draw(); }

  function design(on) {
    document.body.classList.toggle('home', !on);
    if (!on) draw();
  }

  const ACT = {
    home() { leaveAdd(); go('devices'); },
    omni() { leaveAdd(); real.data.said = ''; go('omni'); real.devices(state.devices); real.clips(); },
    files() { leaveAdd(); go('files'); real.devices(state.devices); real.browse(real.data.path); },
    fresh() { leaveAdd(); go('fresh'); real.devices(state.devices); real.justNow(); },
    clipsend() { real.sendClip(); },
    clipto(id) { real.data.useOn = id || ''; draw(); },
    clipuse(id) { real.useClip(id, real.data.useOn); },
    clipread(id) { real.read(id); home.querySelector('.body').scrollTop = 0; },
    clipclose() { real.closeRead(); },
    clippin(id) { real.pin(id); },
    clipbin(id) { real.bin(id); },
    clipundo() { real.undo(); },
    clipshape() { real.shape(); },
    from(id) { real.choose(id); lookAgain(); },
    folder(path) { if (state.view !== 'files') go('files'); real.browse(path); },
    up() { real.browse(real.data.path.split('/').slice(0, -1).join('/')); },
    again() { lookAgain(); },
    get(path) { real.get(path); },
    joybot() { menu.showModal(); },
    add() { leaveAdd(); go('add'); },
    unbuilt(name) {
      leaveAdd();
      if (name === 'Live screen') {
        const pc = root.PortalLive && root.PortalLive.usable(state.devices)[0];
        if (pc) return ACT.screen(pc.id);
      }
      const live = { Trackpad: 'steer', 'Whole room': 'room', 'Custom pad': 'xpad', 'Orbit pad': 'orbit' }[name];
      if (live && root.PortalLive && root.PortalLive.open(state.devices, '', live)) return;
      state.screen = name;
      go('unbuilt');
      if (live) { state.message = 'This needs a computer marked as your own, and reachable now.'; draw(); }
    },
    screen(id) { const d = state.devices.find(x => x.id === id); if (d) ask('app_screen', { to: id, name: d.name }).catch(fail); },
    control(id) { leaveAdd(); root.PortalLive.open(state.devices, id, 'steer'); },
    sound(id) { leaveAdd(); root.PortalLive.open(state.devices, id, 'room'); },
    type(id) { const d = state.devices.find(x => x.id === id); if (d) ask('app_type', { to: id, name: d.name }).catch(fail); },
    design() { design(true); },
    dismiss() { state.message = ''; draw(); },
    retry: refresh,
    startover() { ask('app_start_over').then(a => { state.about = a; refresh(); }, fail); },
    show() { ask('pair_open').then(d => { state.ticket = d.ticket; state.qr = d.qr; draw(); }, fail); },
    copy() { ask('app_copy', { text: state.ticket }).catch(fail); },
    share() { ask('app_share_code', { text: state.ticket }).catch(fail); },
    paste() { ask('app_paste').then(d => { state.theirs = d.text; draw(); }, fail); },
    scan() { ask('app_scan').catch(fail); },
    join() {
      const ticket = state.theirs.trim();
      if (!ticket) return fail(new Error('Paste or scan the other device’s code first.'));
      state.joining = true;
      state.message = '';
      draw();
      ask('pair_join', { ticket }).catch(fail);
    },
    yes() { state.answered = true; draw(); ask('pair_answer', { yes: true }).catch(fail); },
    no() { ask('pair_answer', { yes: false }).catch(fail); ACT.home(); },
    ismine() { ask('set_mine', { id: state.ownId, mine: true }).then(devices, fail); go('devices'); },
    notmine() { go('devices'); },
    send(id) { ask('app_pick_send', { to: id }).catch(fail); },
    mine(id) { const d = state.devices.find(x => x.id === id); if (d) ask('set_mine', { id, mine: !d.mine }).then(devices, fail); },
    forget(id) { state.forgetting = id; draw(); },
    keep() { state.forgetting = ''; draw(); },
    forgetyes(id) { state.forgetting = ''; ask('forget', { id }).then(devices, fail); },
    cancel(id) {
      (String(id).startsWith('copy-') ? ask('app_stop') : ask('cancel', { job: id })).catch(fail);
    }
  };

  home.addEventListener('click', e => {
    const b = e.target.closest('[data-act]');
    if (b) ACT[b.dataset.act](b.dataset.id);
  });
  home.addEventListener('input', e => { if (e.target.id === 'theirs') state.theirs = e.target.value; });
  back.addEventListener('click', () => design(false));
  menu.addEventListener('click', e => {
    const m = e.target.dataset.m;
    if (!m) return;
    menu.close();
    if (m === 'design') design(true);
    if (m === 'texts') ask('app_texts').catch(fail);
  });

  portal.on('devices', d => { state.devices = d || []; draw(); });
  real.watch(draw);
  portal.on('pair_number', d => { Object.assign(state, { view: 'number', number: d.number, peer: d.name, answered: false, joining: false, message: '' }); draw(); });
  portal.on('paired', d => { Object.assign(state, { ownId: d.id, ticket: '', qr: '', theirs: '' }); go('own'); devices(); });
  portal.on('job', j => {
    const i = state.jobs.findIndex(x => x.job === j.job);
    if (i < 0) state.jobs.push(j); else state.jobs[i] = j;
    draw();
  });
  portal.on('app_jobs', j => { state.jobs = j || []; draw(); });
  portal.on('app_scanned', code => { state.theirs = code; if (state.view === 'add') ACT.join(); else draw(); });
  portal.on('app_resume', refresh);
  portal.on('error', d => {
    state.message = d.text;
    state.joining = false;
    if (state.view === 'number') state.view = 'add';
    draw();
  });

  // The phone's back button: true when the page used it.
  root.portalBack = () => {
    if (root.PortalLive && root.PortalLive.close()) { go('devices'); return true; }
    if (!document.body.classList.contains('home')) { design(false); return true; }
    if (state.view === 'devices') return false;
    ACT.home();
    return true;
  };

  if (root.PortalLive) root.PortalLive.left = view => { go('devices'); if (view) ACT[view](); };

  draw();
  refresh();
})();
