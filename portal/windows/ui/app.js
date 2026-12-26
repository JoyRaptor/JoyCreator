'use strict';
// One page, two windows: the edge strip and the map. Everything shown comes from the program; nothing is made up.
const VIEW = new URLSearchParams(location.search).get('v') === 'strip' ? 'strip' : 'map';
const app = document.getElementById('app');
const el = (tag, props = {}, ...kids) => {
  const e = tag === 'svg' || tag === 'path' ? document.createElementNS('http://www.w3.org/2000/svg', tag) : document.createElement(tag);
  for (const [k, v] of Object.entries(props)) {
    if (v === undefined || v === null || v === false) continue;
    if (k === 'class') e.setAttribute('class', v);
    else if (k === 'style') e.style.cssText = v;
    else if (k.startsWith('on')) e[k] = v;
    else if (k in e && typeof e[k] !== 'object') e[k] = v;
    else e.setAttribute(k, v);
  }
  e.append(...kids.flat().filter(k => k !== null && k !== undefined && k !== false));
  return e;
};
const ICONS = {
  plus: 'M12 5v14M5 12h14', x: 'M6 6l12 12M18 6 6 18', clip: 'M9 9h11v11H9zM15 9V4H4v11h5',
  file: 'M6 3h8l5 5v13H6zM14 3v5h5', folder: 'M3 6h6l2 2h10v11H3z', clock: 'M12 3a9 9 0 1 0 0 18 9 9 0 1 0 0-18M12 7v5l3 3',
  note: 'M9 17V5l10-2v12M9 17a3 3 0 1 1-6 0 3 3 0 0 1 6 0M19 15a3 3 0 1 1-6 0 3 3 0 0 1 6 0', moving: 'M4 8h13l-4-4M20 16H7l4 4',
  play: 'M7 4v16l13-8z', prev: 'M19 5 9 12l10 7zM5 5v14', next: 'M5 5l10 7-10 7zM19 5v14', mute: 'M4 9h4l5-4v14l-5-4H4zM17 9l5 6M22 9l-5 6',
  gear: 'M12 8a4 4 0 1 0 0 8 4 4 0 1 0 0-8M12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2M17 17l2 2M19 5l-2 2M7 17l-2 2', moon: 'M20 14A8.5 8.5 0 0 1 10 4a8.5 8.5 0 1 0 10 10',
};
const ic = name => el('svg', { class: 'ic', viewBox: '0 0 24 24' }, el('path', { d: ICONS[name] }));
const btn = (label, onclick, o = {}) => el('button', { class: `b ${o.hot ? 'hot' : ''}`, textContent: label, onclick, disabled: o.disabled, title: o.title });

// ---------- the bridge
let nextId = 0;
const waiting = new Map();
const cmd = (name, args = {}) => new Promise((ok, fail) => {
  const id = ++nextId;
  waiting.set(id, { ok, fail });
  window.ipc.postMessage(JSON.stringify({ id, cmd: name, args }));
});
window.__portalReply = json => {
  const r = typeof json === 'string' ? JSON.parse(json) : json;
  const w = waiting.get(r.id);
  if (!w) return;
  waiting.delete(r.id);
  r.ok ? w.ok(r.data) : w.fail(new Error(r.error));
};
window.__portalEvent = json => {
  const e = typeof json === 'string' ? JSON.parse(json) : json;
  on[e.name]?.(e.data);
};
let noteTimer;
function note(text) {
  const n = document.getElementById('note');
  n.textContent = text;
  n.hidden = false;
  clearTimeout(noteTimer);
  noteTimer = setTimeout(() => { n.hidden = true; }, 8000);
}
const run = (name, args) => cmd(name, args).catch(e => { note(e.message); return null; });

// ---------- what is known
const S = {
  devices: [], jobs: new Map(), to: new Map(), cancelled: new Set(), clips: [], shared: [],
  panel: '', sel: '', mode: 'rest', drag: null, side: 'right', folder: '', pair: null,
  browse: new Map(), path: new Map(), justNow: new Map(), media: new Map(), failed: null, desk: null, startup: false,
};
const hue = id => [...id].reduce((h, c) => (h * 31 + c.charCodeAt(0)) % 360, 7);
const color = d => `hsl(${hue(d.id)} 85% 70%)`;
const dev = id => S.devices.find(d => d.id === id);
const nameOf = id => dev(id)?.name || (/^[0-9a-f]{64}$/.test(id) ? 'This computer' : id);
const WORD = { asleep: 'Asleep', offline: 'Away' };
const stateWord = d => d.state !== 'online' ? WORD[d.state] || d.state : d.slow ? 'Slow link' : d.path === 'relay' ? 'Through a relay' : 'Connected';
const busy = id => {
  const js = [...S.jobs.values()].filter(j => (S.to.get(j.job) === id) && (j.state === 'moving' || j.state === 'waiting'));
  if (!js.length) return null;
  const [done, total] = js.reduce((a, j) => [a[0] + j.done, a[1] + j.total], [0, 0]);
  return total ? done / total : 0;
};
const ago = at => {
  if (typeof at !== 'number') return at || '';
  const min = Math.floor((Date.now() - at) / 60000);
  return min < 1 ? 'just now' : min < 60 ? `${min} min ago` : min < 1440 ? `${Math.floor(min / 60)} h ago` : `${Math.floor(min / 1440)} d ago`;
};
const size = n => n > 1e9 ? `${(n / 1e9).toFixed(1)} GB` : n > 1e6 ? `${(n / 1e6).toFixed(1)} MB` : n > 1e3 ? `${Math.round(n / 1e3)} KB` : `${n} B`;

// ---------- devices as screens
function device(d, o = {}) {
  const p = busy(d.id);
  return el('button', {
    class: `dev ${d.state} ${d.path} ${S.sel === d.id ? 'sel' : ''}`, 'data-id': d.id, 'data-p': p === null ? undefined : '1',
    style: `--c:${color(d)};--p:${p ?? 0}`, title: `${d.name}: ${stateWord(d)}`, 'aria-label': `${d.name}, ${stateWord(d)}`,
    onclick: () => open('dev', d.id),
  },
  el('span', { class: `pic ${d.kind}` }, d.state === 'asleep' ? ic('moon') : null),
  el('span', { class: 'link' }),
  el('b', { textContent: d.name }),
  o.words ? el('small', { textContent: stateWord(d) }) : null);
}

// ---------- panels, shared by the strip's drawer and the map's side
const head = title => el('div', { class: 'head' }, el('h2', { textContent: title }),
  el('button', { class: 'shut', 'aria-label': 'Close', onclick: () => open('') }, ic('x')));
const quiet = text => el('p', { class: 'quiet', textContent: text });

// A device to look at, when the panel is about one.
function chooser(kind) {
  const here = S.devices.filter(d => d.state === 'online');
  if (!here.length) return [quiet('None of your devices is connected right now.'), null];
  if (!here.some(d => d.id === S.sel)) S.sel = here[0].id;
  return [el('div', { class: 'chips' }, here.map(d => el('button', {
    class: 'b', 'aria-pressed': String(d.id === S.sel), textContent: d.name, onclick: () => open(kind, d.id),
  }))), dev(S.sel)];
}

const PANELS = {
  dev() {
    const d = dev(S.sel);
    if (!d) return [head('Device'), quiet('That device is gone.')];
    const online = d.state === 'online';
    const mine = el('input', { type: 'checkbox', checked: !!d.mine, onchange: async () => {
      if (await run('set_mine', { id: d.id, mine: mine.checked }) === null) mine.checked = !mine.checked;
      refresh();
    } });
    const forget = btn('Forget this device', () => {
      if (!forget.dataset.sure) { forget.dataset.sure = 1; forget.textContent = 'Press again to forget'; return; }
      run('forget', { id: d.id }).then(() => { open(''); refresh(); });
    });
    return [head(d.name), el('p', { class: 'dim', textContent: online ? stateWord(d) : `${stateWord(d)}. Files you send wait until it is back.` }),
      el('div', { class: 'row' }, btn('Send files', () => pick(d, false), { hot: true }), btn('Send a folder', () => pick(d, true))),
      el('div', { class: 'row', style: 'margin-top:8px' },
        btn('Its files', () => open('files', d.id), { disabled: !online }), btn('Just now', () => open('now', d.id), { disabled: !online }),
        d.mine ? btn('Sound', () => open('sound', d.id), { disabled: !online }) : null),
      el('label', { class: 'sw' }, mine, el('span', { textContent: 'This is my own device' })),
      el('p', { class: 'dim', textContent: 'Tick it on both devices to share what you copy and to allow control.' }),
      d.kind === 'computer' ? el('p', { class: 'dim', textContent: 'Seeing and using its screen from here is not built yet.' }) : null,
      el('div', { class: 'row' }, forget)];
  },

  moving() {
    const jobs = [...S.jobs.values()].reverse();
    return [head('Moving'),
      jobs.length ? el('div', {}, jobs.map(jobRow)) : quiet('Nothing has been sent yet. Drop files on a device to send them.'),
      el('div', { class: 'row', style: 'margin-top:12px' }, el('span', { class: 'grow dim', textContent: `Files arrive in ${S.folder || '...'}` }),
        btn('Open', () => run('open_folder', { name: '' })))];
  },

  clip() {
    return [head('Omniclip'),
      S.clips.length ? el('div', {}, S.clips.map((c, i) => el('button', { class: 'item', title: 'Use this: it becomes what you paste',
        onclick: () => run('clip_use', { id: c.id }).then(r => r && note('Ready to paste.')) },
        ic(c.kind === 'text' ? 'clip' : 'file'),
        el('span', { class: 'grow' }, el('b', { textContent: c.preview }),
          el('small', { textContent: [i ? '' : 'Pastes next', ago(c.at), [...new Set((c.on || []).map(nameOf))].join(', ')].filter(Boolean).join(' · ') })))))
      : quiet('Nothing copied yet. What you copy on your own devices shows up here.')];
  },

  files() {
    const [chips, d] = chooser('files');
    if (!d) return [head('Files'), chips];
    const path = S.path.get(d.id) || '';
    if (!S.browse.has(`${d.id}/${path}`)) look(d.id, path);
    const items = S.browse.get(`${d.id}/${path}`);
    return [head('Files'), chips,
      path ? el('div', { class: 'row' }, btn('Back', () => { S.path.set(d.id, path.split('/').slice(0, -1).join('/')); draw(); }), el('span', { class: 'grow dim', textContent: path })) : null,
      !items ? quiet('Asking...') : items.length ? el('div', {}, items.map(i => fileRow(d, i, () => { S.path.set(d.id, i.path); draw(); })))
        : quiet(path ? 'This folder is empty.' : 'That device shares no folders yet.')];
  },

  now() {
    const [chips, d] = chooser('now');
    if (!d) return [head('Just now'), chips];
    if (!S.justNow.has(d.id)) lookNow(d.id);
    const items = S.justNow.get(d.id);
    return [head('Just now'), chips,
      !items ? quiet('Asking...') : items.length ? el('div', {}, items.map(i => fileRow(d, i))) : quiet('Nothing new in the folders it shares.')];
  },

  sound() {
    const [chips, d] = chooser('sound');
    if (!d) return [head('Sound'), chips];
    if (!d.mine) return [head('Sound'), chips, quiet('Tick "This is my own device" on both to control its sound.')];
    if (!S.media.has(d.id)) media(d.id);
    const m = S.media.get(d.id) || {};
    const key = (what, icon, label) => el('button', { class: 'b', 'aria-label': label, title: label, onclick: () => media(d.id, { do: what }) }, ic(icon));
    return [head('Sound'), chips,
      el('p', {}, el('b', { textContent: m.title || 'It does not say what is playing yet.' }), m.artist ? el('small', { textContent: ` ${m.artist}` }) : null),
      el('div', { class: 'row' }, key('prev', 'prev', 'Previous'), key('play', 'play', 'Play or pause'), key('next', 'next', 'Next'), key('mute', 'mute', 'Sound off or on')),
      el('p', { class: 'dim', style: 'margin-top:12px', textContent: 'Volume there' }),
      el('input', { type: 'range', min: 0, max: 100, value: m.volume ?? 50, 'aria-label': 'Volume', onchange: e => media(d.id, { volume: +e.target.value }) })];
  },

  add() {
    const p = S.pair || {};
    if (p.done) {
      const mine = el('input', { type: 'checkbox', checked: !!dev(p.done)?.mine, onchange: async () => {
        if (await run('set_mine', { id: p.done, mine: mine.checked }) === null) mine.checked = !mine.checked;
        refresh();
      } });
      return [head('Paired'), el('p', {}, el('b', { textContent: nameOf(p.done) }), ' is paired.'),
        el('label', { class: 'sw' }, mine, el('span', { textContent: 'This is my own device' })),
        el('p', { class: 'dim', textContent: 'Tick it on both devices and they share what you copy and can control each other. Without it they can only send each other files.' }),
        btn('Done', () => open(''), { hot: true })];
    }
    if (p.number) {
      return [head('Same number?'), el('p', {}, 'Does ', el('b', { textContent: p.name }), ' show this same number?'), el('div', { class: 'num', textContent: p.number }),
        el('div', { class: 'row' }, btn('Yes, the same', async () => {
          if (await run('pair_answer', { yes: true }) !== null) { S.pair.half = true; draw(); } else open('');
        }, { hot: true, disabled: p.half }), btn('No', () => { run('pair_answer', { yes: false }); open(''); })),
        p.half ? el('p', { class: 'dim', style: 'margin-top:8px', textContent: 'Waiting for the other device to say yes...' }) : null];
    }
    const other = el('input', { type: 'text', id: 'other', 'aria-label': "The other device's ticket", placeholder: "Paste the other device's ticket", value: p.typed || '', oninput: e => { p.typed = e.target.value; } });
    const src = !p.qr ? '' : p.qr.startsWith('data:') ? p.qr : p.qr.includes('<svg') ? `data:image/svg+xml,${encodeURIComponent(p.qr)}` : '';
    return [head('Add a device'),
      el('p', { class: 'dim', textContent: 'On the other device choose "Add a device". Scan this picture there, or copy the long code and paste it there.' }),
      el('div', { class: 'row', style: 'align-items:flex-start;margin-bottom:10px' },
        el('div', { class: 'qr' }, src ? el('img', { src, alt: 'Pairing code to scan' }) : (p.ticket ? 'No picture. Use the code.' : 'Making the code...')),
        el('code', { class: 'grow', textContent: p.ticket || '' })),
      el('form', { onsubmit: e => { e.preventDefault(); run('pair_join', { ticket: other.value }); } }, other, el('button', { class: 'b', textContent: 'Join' }))];
  },

  settings() {
    const desk = S.desk || { strip: {}, screens: [] };
    const set = change => run('strip_config', change).then(d => { if (d) { S.desk = d; draw(); } });
    const strip = el('input', { type: 'checkbox', checked: desk.strip.on !== false, onchange: e => set({ on: e.target.checked }) });
    const startup = el('input', { type: 'checkbox', checked: S.startup, onchange: async e => {
      const d = await run('startup', { on: e.target.checked });
      S.startup = d ? d.on : !e.target.checked; draw();
    } });
    return [head('Settings'),
      el('label', { class: 'sw' }, strip, el('span', { textContent: 'Strip at the edge of the screen' })),
      el('div', { class: 'row', style: 'padding:8px 0' }, el('span', { class: 'grow', textContent: 'Which side' }),
        ['left', 'right'].map(side => el('button', { class: 'b', textContent: side === 'left' ? 'Left' : 'Right', 'aria-pressed': String(desk.strip.side === side), onclick: () => set({ side }) }))),
      desk.screens.length > 1 ? el('div', { class: 'row', style: 'padding-bottom:8px' }, el('span', { class: 'grow', textContent: 'Which screen' }),
        el('select', { onchange: e => set({ screen: e.target.value }) }, desk.screens.map((s, i) => el('option', { value: s.name, textContent: `Screen ${i + 1}${s.main ? ' (main)' : ''}`, selected: s.name === desk.strip.screen || (!desk.strip.screen && s.main) })))) : null,
      el('label', { class: 'sw' }, startup, el('span', { textContent: 'Start with Windows' })),
      el('div', { class: 'row', style: 'padding:10px 0' }, el('span', { class: 'grow dim', textContent: `Files arrive in ${S.folder || '...'}` }),
        btn('Choose', () => run('pick_folder').then(showFolder))),
      el('p', { class: 'dim', textContent: 'Folders your own devices may look at. They can read them, not change them.' }),
      el('div', {}, S.shared.map(f => el('div', { class: 'item' }, el('span', { class: 'grow', textContent: f.path + (f.fixed ? ' (where files arrive)' : '') }),
        f.fixed ? null : btn('Stop', () => run('share_remove', { path: f.path }).then(shared))))),
      btn('Share another folder', () => run('pick_share').then(shared))];
  },
};

function jobRow(j) {
  const pct = j.total ? j.done / j.total : 0;
  const moving = j.state === 'moving' || j.state === 'waiting';
  const word = j.state === 'failed' ? (S.cancelled.has(j.job) ? 'Cancelled' : 'Failed') : { waiting: 'Waiting', moving: 'Moving', done: 'Done' }[j.state] || j.state;
  const where = S.to.has(j.job) ? ` to ${nameOf(S.to.get(j.job))}` : j.dir === 'in' ? ' from another device' : '';
  const got = j.dir === 'in' && j.state === 'done';
  const row = el('div', { class: `item ${j.state} ${got ? 'draggable' : ''}`, 'data-job': j.job, style: `--p:${pct}`,
    title: got ? 'Drag it from here into any folder or program' : undefined },
    ic(got ? 'file' : 'moving'),
    el('span', { class: 'grow' }, el('b', { textContent: j.name }),
      el('small', { textContent: `${word}${where}${j.state === 'moving' ? `, ${Math.round(pct * 100)}%` : ''}` }), el('span', { class: 'line' })),
    moving ? btn('Cancel', () => { S.cancelled.add(j.job); run('cancel', { job: j.job }); }) : null,
    got ? btn('Show', () => run('open_folder', { name: j.name })) : null);
  if (got) dragOut(row, j.name);
  return row;
}

// Pressing and pulling starts a real Windows drag of the file.
function dragOut(row, name) {
  let from = null;
  row.onmousedown = e => { if (e.button === 0 && !e.target.closest('button')) from = [e.clientX, e.clientY]; };
  row.onmousemove = e => {
    if (!from || !(e.buttons & 1) || Math.hypot(e.clientX - from[0], e.clientY - from[1]) < 6) return;
    from = null;
    run('drag_out', { name });
  };
}

function fileRow(d, i, enter) {
  return el(i.dir && enter ? 'button' : 'div', { class: 'item', onclick: i.dir && enter ? enter : undefined },
    ic(i.dir ? 'folder' : 'file'),
    el('span', { class: 'grow' }, el('b', { textContent: i.name }), el('small', { textContent: i.dir ? 'Folder' : `${size(i.size)} · ${ago(i.at)}` })),
    i.dir ? null : btn('Get', async () => {
      const got = await run('fetch', { from: d.id, paths: [i.path] });
      if (got) note('Coming. It shows under Moving, ready to drag out.');
    }));
}

async function look(id, path) {
  S.browse.set(`${id}/${path}`, null);
  const d = await run('browse', { to: id, path });
  if (d && !d.pending) { S.browse.set(`${id}/${path}`, d.items); draw(); }
}
async function lookNow(id) {
  S.justNow.set(id, null);
  const d = await run('just_now', { to: id });
  if (d && d.items?.length) { S.justNow.set(id, d.items); draw(); }
}
async function media(id, args = {}) {
  if (!S.media.has(id)) S.media.set(id, {});
  const d = await run('media', { to: id, ...args });
  if (d) { S.media.set(id, d); draw(); }
}
const showFolder = d => { if (d?.path) { S.folder = d.path; run('shared').then(shared); } };
const shared = list => { if (Array.isArray(list)) { S.shared = list; draw(); } };

function sent(d, promise) {
  promise.then(data => {
    if (data?.job === undefined) return;    // the picker was closed
    S.to.set(data.job, d.id);
    draw();
  }).catch(e => note(e.message));
}
// The strip stays open while Windows' own file picker is up.
function pick(d, folder) {
  S.dialog = true;
  sent(d, cmd('pick_send', { to: d.id, folder }).finally(() => { S.dialog = false; }));
}

// ---------- opening and closing
function open(panel, id) {
  if (panel === 'add') {
    if (VIEW === 'strip') { run('open_map', { panel: 'add' }); return; }
    S.pair = {};
    run('pair_open').then(d => { if (d && S.pair && S.panel === 'add') { Object.assign(S.pair, d); draw(); } });
  } else if (S.panel === 'add' && S.pair && !S.pair.done) {
    run('pair_close');
  }
  if (id !== undefined) S.sel = id;
  S.panel = S.panel === panel && id === undefined ? '' : panel;
  if (panel === 'now') S.justNow.delete(S.sel);
  if (panel === 'files') S.browse.clear();
  if (panel === 'clip') loadClips();
  if (panel === 'sound') S.media.delete(S.sel);
  if (VIEW === 'strip') mode(S.panel ? 'drawer' : 'strip');
  draw();
}

// ---------- the strip window
function mode(m) {
  if (S.mode === m) return;
  S.mode = m;
  run('strip', { mode: m });
  draw();
}
let restTimer, hoverTimer;
const stayOpen = () => S.drag || S.dialog || S.mode === 'hint';
function later(ms) {
  clearTimeout(restTimer);
  restTimer = setTimeout(() => {
    if (stayOpen()) return;
    S.panel = '';
    mode('rest');
    draw();
  }, ms);
}
if (VIEW === 'strip') {
  const root = document.documentElement;
  root.addEventListener('mouseenter', () => {
    clearTimeout(restTimer);
    if (S.mode === 'rest') hoverTimer = setTimeout(() => mode('strip'), 180);
  });
  root.addEventListener('mouseleave', () => { clearTimeout(hoverTimer); if (S.mode !== 'rest' && S.mode !== 'hint') later(S.mode === 'drawer' ? 1600 : 700); });
  // The window never takes the keyboard, so a click on the line opens it at once.
  root.addEventListener('mousedown', () => { if (S.mode === 'rest') mode('strip'); });
}

const TOOLS = [['moving', 'moving', 'Moving'], ['clip', 'clip', 'Omniclip'], ['now', 'clock', 'Just now'], ['files', 'folder', 'Files'], ['sound', 'note', 'Sound']];

function drawStrip() {
  document.body.classList.toggle('left', S.side === 'left');
  if (S.mode === 'rest') {
    const list = S.devices.length ? S.devices : [null];
    return el('button', { class: 'hair', 'aria-label': 'Open Joy Portal' }, list.map(d => d
      ? el('i', { class: `${d.state} ${d.path}`, 'data-p': busy(d.id) === null ? undefined : '1', style: `--c:${color(d)};--p:${busy(d.id) ?? 0}` })
      : el('i')));
  }
  if (S.mode === 'hint') {
    return el('div', { class: 'hint' }, el('img', { src: '/art/bot.png', alt: '' }),
      el('div', {}, el('p', { textContent: 'Joy Portal lives here.' }),
        el('p', { class: 'dim', textContent: 'Drag a file to this side of the screen, or rest the pointer on the line.' }),
        btn('Got it', () => { run('hint_seen'); mode('rest'); })));
  }
  const dragging = S.mode === 'drag';
  const strip = el('div', { class: 'strip' },
    dragging ? null : el('button', { class: 'orb', 'aria-label': 'Open the map', title: 'Open the map', onclick: () => run('open_map', {}) }, el('img', { src: '/art/bot.png', alt: '' })),
    el('div', { class: 'slots' }, S.devices.length ? S.devices.map(d => device(d)) : el('button', { class: 'dev', onclick: () => open('add') }, ic('plus'), el('b', { textContent: 'Add a device' }))),
    dragging ? null : [
      el('button', { class: 'tool', 'aria-label': 'Add a device', title: 'Add a device', onclick: () => open('add') }, ic('plus')),
      TOOLS.map(([key, icon, label]) => {
        const n = key === 'moving' ? [...S.jobs.values()].filter(j => j.state === 'moving' || j.state === 'waiting').length : 0;
        return el('button', { class: 'tool', 'aria-label': label, title: label, 'aria-pressed': String(S.panel === key), onclick: () => open(key) }, ic(icon), n ? el('span', { class: 'n', textContent: n }) : null);
      })]);
  if (dragging) return el('div', { class: 'edge drag' }, strip);
  return el('div', { class: 'edge' },
    S.mode === 'drawer' && S.panel ? el('div', { class: 'drawer' }, el('div', { class: 'panel' }, PANELS[S.panel]())) : null,
    strip);
}

// ---------- the map window
function thisPc() {
  const desk = S.desk;
  if (!desk?.screens.length) return el('div', { class: 'here' }, el('b', { textContent: 'This computer' }));
  const [minX, minY] = [Math.min(...desk.screens.map(s => s.x)), Math.min(...desk.screens.map(s => s.y))];
  const w = Math.max(...desk.screens.map(s => s.x + s.w)) - minX, h = Math.max(...desk.screens.map(s => s.y + s.h)) - minY;
  const k = Math.min(300 / w, 140 / h);
  return el('div', { class: 'here', 'data-here': '1' },
    el('div', { style: `position:relative;width:${w * k}px;height:${h * k}px` }, desk.screens.map(s => el('div', { class: 'scr',
      style: `position:absolute;left:${(s.x - minX) * k}px;top:${(s.y - minY) * k}px;width:${s.w * k - 3}px;height:${s.h * k - 3}px;${desk.wallpaper ? 'background-image:url(/wall/here)' : ''}` }))),
    el('b', { textContent: 'This computer' }),
    el('small', { textContent: desk.screens.length > 1 ? `${desk.screens.length} screens` : 'One screen' }));
}

function drawMap() {
  const desk = el('div', { class: 'desk' });
  if (!S.devices.length) {
    desk.append(thisPc(), el('div', { class: 'first' }, el('h2', { textContent: 'Bring in your first device' }),
      el('p', { class: 'dim', textContent: 'A phone, a tablet or another PC. Open Joy Portal there (on a phone: Portal in Joy Creator), press "Add a device" on both, and compare the number.' }),
      btn('Add a device', () => open('add'), { hot: true })));
  } else {
    desk.append(thisPc(), el('div', { class: 'around' }, S.devices.map(d => device(d, { words: true }))),
      el('small', { textContent: 'Drop files or folders onto a device to send them.' }));
  }
  const title = el('h1', { class: 'ti', textContent: 'Your desk' });
  return el('div', { class: 'map' },
    el('div', { class: 'wall' }),
    el('header', {}, title,
      el('button', { class: 'b', onclick: () => open('add') }, ic('plus'), 'Add'),
      el('button', { class: 'b', 'aria-label': 'Settings', title: 'Settings', onclick: () => open('settings') }, ic('gear')),
      el('span', { class: 'orb', 'aria-hidden': 'true' }, el('img', { src: '/art/bot.png', alt: '' }))),
    el('div', { class: 'mid' }, desk,
      S.panel ? el('div', { class: 'side' }, el('div', { class: 'panel' }, PANELS[S.panel]())) : null),
    el('nav', { class: 'tabs' }, TOOLS.map(([key, icon, label]) =>
      el('button', { 'aria-pressed': String(S.panel === key), onclick: () => open(key) }, ic(icon), label))));
}

// ---------- drawing, and the line from where to where
let queued = false;
function draw() {
  if (queued) return;
  queued = true;
  queueMicrotask(() => {
    queued = false;
    const focus = document.activeElement?.id;
    const scroll = app.querySelector('.panel')?.scrollTop;
    if (S.failed) {
      app.replaceChildren(el('div', { class: 'failbox' }, el('h2', { textContent: 'Joy Portal could not start' }), el('p', { textContent: S.failed }),
        el('p', { class: 'dim', textContent: 'Close it from the tray icon and open it again.' })));
      return;
    }
    app.replaceChildren(VIEW === 'strip' ? drawStrip() : drawMap());
    if (scroll) app.querySelector('.panel')?.scrollTo(0, scroll);
    if (focus) document.getElementById(focus)?.focus();
    wires();
  });
}

// One line from the file's row to the device it goes to (or comes from). Colour: already flown.
function roads() {
  const panel = app.querySelector('.panel');
  if (!panel) return [];
  return [...S.jobs.values()].filter(j => j.state === 'moving' || j.state === 'waiting' || j.state === 'failed').flatMap(j => {
    const id = S.to.get(j.job);
    const row = panel.querySelector(`[data-job="${j.job}"]`);
    const end = app.querySelector(`.slots .dev[data-id="${id}"], .around .dev[data-id="${id}"]`);
    if (!row || !end) return [];
    const a = row.getBoundingClientRect(), b = end.getBoundingClientRect();
    const right = b.left > a.left;
    const x1 = right ? a.right - 4 : a.left + 4, y1 = a.top + a.height / 2;
    const x2 = right ? b.left + 2 : b.right - 2, y2 = b.top + b.height / 2;
    const bend = (x2 - x1) / 2;
    return [{ j, c: color(dev(id) || { id }), d: `M${x1} ${y1}C${x1 + bend} ${y1} ${x2 - bend} ${y2} ${x2} ${y2}` }];
  });
}
function wires() {
  const list = roads();
  if (!list.length) return;
  const svg = el('svg', { class: 'wires', 'aria-hidden': 'true' });
  for (const { j, c, d } of list) {
    const share = j.total ? j.done / j.total : 0;
    const flown = el('path', { d, class: 'flown', style: `--c:${c}` });
    svg.append(el('path', { d }), flown);
    app.append(svg);
    const n = flown.getTotalLength();
    flown.style.strokeDasharray = `${n * share} ${n}`;
  }
}
// Called only when bytes really arrived.
function pulse(job) {
  const road = roads().find(r => r.j.job === job);
  if (!road) return;
  const dot = el('i', { class: 'pulse', style: `--c:${road.c};offset-path:path('${road.d}')` });
  dot.addEventListener('animationend', () => dot.remove());
  app.append(dot);
}

// ---------- data from the program
async function refresh() {
  const list = await run('devices');
  if (Array.isArray(list)) { S.devices = list; draw(); }
}
async function loadClips() {
  const list = await run('clips');
  if (list) { S.clips = list; draw(); }
}
const on = {
  devices: list => { if (Array.isArray(list)) { S.devices = list; draw(); } },
  pair_number: ({ number, name }) => {
    if (VIEW !== 'map') return;
    S.pair = { number, name };
    S.panel = 'add';
    draw();
  },
  paired: async ({ id }) => {
    await refresh();
    if (VIEW !== 'map') return;
    S.pair = { done: id };
    S.panel = 'add';
    draw();
  },
  job: j => {
    const before = S.jobs.get(j.job);
    S.jobs.set(j.job, j);
    draw();
    // After the redraw, so the line is where it is shown.
    if (j.state === 'moving' && j.done > (before?.done || 0)) queueMicrotask(() => pulse(j.job));
  },
  clips: loadClips,
  browse: ({ to, path, items }) => { S.browse.set(`${to}/${path}`, items); draw(); },
  just_now: ({ to, items }) => { S.justNow.set(to, items); draw(); },
  media: d => { if (d?.id) { S.media.set(d.id, d); draw(); } },
  error: ({ text }) => note(text),
  desk: d => { S.desk = d; S.side = d.strip.side; draw(); },
  // The program moved the strip itself (tray, full-screen program, first run).
  strip_mode: ({ mode: m }) => { S.mode = m; draw(); },
  show: ({ panel }) => { if (panel) { S.panel = ''; open(panel); } },
  hidden: () => { if (S.panel === 'add') { S.panel = ''; S.pair = null; draw(); } },
};

// ---------- files dragged in from Explorer. The program tells the real paths and where the pointer is.
let dragPaths = [];
function tileAt(x, y) {
  const s = window.devicePixelRatio || 1;
  const tile = document.elementFromPoint(x / s, y / s)?.closest('.dev[data-id]');
  return tile && dragPaths.length ? { tile, device: dev(tile.dataset.id) } : null;
}
const light = tile => document.querySelectorAll('.dev').forEach(t => t.classList.toggle('over', t === tile));
let leave;
window.__portalDrag = ({ type, x, y, paths }) => {
  if (paths) dragPaths = paths;
  clearTimeout(leave);
  if (type === 'enter' || type === 'over') {
    S.drag = true;
    if (VIEW === 'strip' && S.mode !== 'drawer') mode('drag');
  }
  if (type === 'leave') {
    light(null);
    leave = setTimeout(() => { S.drag = null; dragPaths = []; if (VIEW === 'strip' && S.mode === 'drag') { mode('strip'); later(500); } }, 350);
    return;
  }
  const hit = tileAt(x, y);
  if (type !== 'drop') { light(hit?.tile); return; }
  light(null);
  S.drag = null;
  if (hit?.device) {
    sent(hit.device, cmd('send_files', { to: hit.device.id, paths: dragPaths }));
    if (VIEW === 'strip') { S.panel = 'moving'; mode('drawer'); later(4000); }
    else { S.panel = 'moving'; draw(); }
  } else if (VIEW === 'strip') {
    note('Let go on a device to send.');
    mode('strip');
    later(2000);
  }
  dragPaths = [];
};

// ---------- start
(async () => {
  const s = VIEW === 'map' ? await run('status') : null;
  if (s?.failed) { S.failed = s.failed; draw(); return; }
  s?.errors?.forEach(note);
  const desk = await run('desk');
  if (desk) { S.desk = desk; S.side = desk.strip.side; S.mode = desk.mode; }
  await refresh();
  loadClips();
  run('receive_folder').then(showFolder);
  if (VIEW === 'map') run('startup').then(d => { if (d) { S.startup = d.on; draw(); } });
  draw();
})();
