'use strict';
const $ = id => document.getElementById(id);
const el = (tag, props = {}, ...kids) => { const e = Object.assign(document.createElement(tag), props); e.append(...kids); return e; };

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

let errorTimer;
function showError(text) {
  $('error').textContent = text;
  $('error').hidden = false;
  clearTimeout(errorTimer);
  errorTimer = setTimeout(() => { $('error').hidden = true; }, 8000);
}
const run = (name, args) => cmd(name, args).catch(e => { showError(e.message); return null; });

// ---------- devices
let devices = [];
const seenState = new Map();
const STATE = { asleep: 'Asleep. Files wait until it wakes.', offline: 'Not reachable. Files wait until it is back.' };
const PATH = { direct: 'Online, direct', relay: 'Online, through a relay', none: 'Online' };
const stateWord = d => d.state === 'online' ? PATH[d.path] || 'Online' : STATE[d.state] || d.state;
// Files for a device that is away wait in line, so every paired device takes them.
const takes = d => !!d;

function drawDevices(list) {
  if (!Array.isArray(list)) return;
  devices = list;
  $('first').hidden = list.length > 0;
  $('draghint').hidden = list.length === 0;
  $('devices').replaceChildren(...list.map(d => {
    const send = (label, folder) => el('button', {
      textContent: label, disabled: !takes(d),
      ariaLabel: `${folder ? 'Send a folder' : 'Send files'} to ${d.name}`,
      onclick: () => sent(d, cmd('pick_send', { to: d.id, folder })),
    });
    const li = el('li', { className: `dev ${d.kind === 'phone' ? 'phone' : 'computer'} ${d.state}` },
      el('div', {}, el('strong', { textContent: d.name }), el('small', { textContent: stateWord(d) })),
      el('div', { className: 'row' }, send('Files', false), send('Folder', true)),
      own(d), forget(d));
    li.dataset.id = d.id;
    if (seenState.has(d.id) && seenState.get(d.id) !== d.state) li.classList.add('changed');
    seenState.set(d.id, d.state);
    return li;
  }));
}

function own(d) {
  const box = el('input', { type: 'checkbox', checked: !!d.mine, ariaLabel: `${d.name} is my own device`,
    onchange: async () => {
      if (await run('set_mine', { id: d.id, mine: box.checked }) === null) box.checked = !box.checked;
    } });
  return el('label', { className: 'row own', title: 'Tick on both devices to share what you copy and to allow control.' }, box, 'My own device');
}

// Two presses, so that a slip does not unpair.
function forget(d) {
  const b = el('button', { className: 'forget', textContent: 'Forget', ariaLabel: `Forget ${d.name}` });
  b.onclick = () => {
    if (b.dataset.sure) { run('forget', { id: d.id }).then(refresh); return; }
    b.dataset.sure = '1';
    b.textContent = 'Press again to forget';
    setTimeout(() => { delete b.dataset.sure; b.textContent = 'Forget'; }, 4000);
  };
  return b;
}
const refresh = () => run('devices').then(drawDevices);

// ---------- transfers
const jobs = new Map();
const target = new Map();   // job -> device name
const cancelled = new Set();
const WORD = { waiting: 'Waiting', moving: 'Moving', done: 'Done', failed: 'Failed' };

function sent(device, promise) {
  promise.then(data => {
    if (data?.job === undefined) return;   // the picker was closed
    target.set(data.job, device.name);
    drawJobs();
  }).catch(e => showError(e.message));
}

function drawJobs(changed) {
  const focused = document.activeElement?.dataset?.job;
  $('nojobs').hidden = jobs.size > 0;
  $('jobs').replaceChildren(...[...jobs.values()].reverse().map(j => {
    const pct = j.total ? Math.round(j.done / j.total * 100) : 0;
    const word = cancelled.has(j.job) && j.state === 'failed' ? 'Cancelled' : WORD[j.state] || j.state;
    const incoming = j.dir === 'in';
    const to = target.has(j.job) ? ` to ${target.get(j.job)}` : incoming ? ' from another device' : '';
    const row = el('div', { className: 'row' }, el('div', { className: 'grow' },
      el('b', { textContent: j.name }), el('br'),
      el('small', { textContent: `${word}${to}${j.state === 'moving' ? `, ${pct}%` : ''}` })));
    if (j.state === 'waiting' || j.state === 'moving') {
      const b = el('button', { textContent: 'Cancel', ariaLabel: `Cancel ${j.name}`, onclick: () => { cancelled.add(j.job); run('cancel', { job: j.job }); } });
      b.dataset.job = j.job;
      row.append(b);
    }
    if (incoming && j.state === 'done') {
      row.append(el('button', { textContent: 'Open folder', ariaLabel: `Open the folder with ${j.name}`,
        onclick: () => run('open_folder', { name: j.name }) }));
    }
    const fill = el('i');
    fill.style.width = `${pct}%`;
    return el('li', { className: j.state + (changed === j.job && j.state === 'done' ? ' changed' : '') }, row, el('div', { className: 'bar' }, fill));
  }));
  if (focused) document.querySelector(`[data-job="${focused}"]`)?.focus();
}

// ---------- files dragged in. The program tells us the real paths and where the pointer is.
let dragPaths = [];
function tileAt(x, y) {
  const s = window.devicePixelRatio || 1;
  const tile = document.elementFromPoint(x / s, y / s)?.closest('.dev');
  const device = tile && devices.find(d => d.id === tile.dataset.id);
  return dragPaths.length && takes(device) ? { tile, device } : null;
}
function light(tile) {
  for (const t of document.querySelectorAll('.dev')) t.classList.toggle('lit', t === tile);
}
window.__portalDrag = ({ type, x, y, paths }) => {
  if (paths) dragPaths = paths;
  if (type === 'leave') { dragPaths = []; light(null); return; }
  const hit = tileAt(x, y);
  if (type !== 'drop') { light(hit?.tile); return; }
  light(null);
  if (hit) sent(hit.device, cmd('send_files', { to: hit.device.id, paths: dragPaths }));
  dragPaths = [];
};

// ---------- omniclip
const ago = at => {
  if (typeof at !== 'number') return at;
  const min = Math.floor((Date.now() - at) / 60000);
  return min < 1 ? 'just now' : min < 60 ? `${min} min ago` : min < 1440 ? `${Math.floor(min / 60)} h ago` : `${Math.floor(min / 1440)} d ago`;
};
const who = id => devices.find(d => d.id === id)?.name || (/^[0-9a-f]{64}$/.test(id) ? 'This computer' : id);
async function loadClips() {
  const list = await run('clips');
  if (!list) return;
  $('noclips').hidden = list.length > 0;
  $('clips').replaceChildren(...list.map(c => el('li', {}, el('div', { className: 'row' },
    el('div', { className: 'grow' }, el('b', { textContent: c.preview }), el('br'),
      el('small', { textContent: [c.kind, ago(c.at), [...new Set((c.on || []).map(who))].join(', ')].filter(Boolean).join(' · ') })),
    el('button', { textContent: 'Use', ariaLabel: `Use ${c.preview}`, onclick: () => run('clip_use', { id: c.id }) })))));
}

// ---------- pairing
function showPair(open) {
  $('pair').hidden = !open;
  $('waiting').hidden = false;
  for (const id of ['confirm', 'done', 'half']) $(id).hidden = true;
  $('yes').disabled = false;
}
const closePair = () => { showPair(false); run('pair_close'); };
window.__portalHidden = () => { if (!$('pair').hidden) showPair(false); };
$('add').onclick = async () => {
  showPair(true);
  $('ticket').textContent = '…';
  $('qr').textContent = 'Making the code…';
  $('other').value = '';
  const data = await run('pair_open');
  if (!data) { showPair(false); return; }
  $('ticket').textContent = data.ticket;
  if (data.qr.startsWith('data:image/') || data.qr.includes('<svg')) {
    const src = data.qr.startsWith('data:') ? data.qr : `data:image/svg+xml,${encodeURIComponent(data.qr)}`;
    $('qr').replaceChildren(el('img', { src, alt: 'Pairing QR code' }));
  } else {
    $('qr').textContent = 'No picture. Use the ticket.';
  }
  $('other').focus();
};
$('pairclose').onclick = closePair;
$('pairdone').onclick = () => showPair(false);
$('join').onsubmit = async e => {
  e.preventDefault();
  await run('pair_join', { ticket: $('other').value });
};
$('yes').onclick = async () => {
  $('yes').disabled = true;
  if (await run('pair_answer', { yes: true }) === null) { showPair(false); return; }
  $('half').hidden = false;
};
$('no').onclick = () => { showPair(false); run('pair_answer', { yes: false }); };
let newId = '';
async function paired({ id }) {
  await refresh();
  newId = id;
  showPair(true);
  $('waiting').hidden = true;
  $('done').hidden = false;
  $('newname').textContent = devices.find(d => d.id === id)?.name || 'The new device';
  $('newmine').checked = !!devices.find(d => d.id === id)?.mine;
}
$('newmine').onchange = async () => {
  if (await run('set_mine', { id: newId, mine: $('newmine').checked }) === null) $('newmine').checked = !$('newmine').checked;
  refresh();
};

// ---------- shared folders
function drawShared(list) {
  if (!Array.isArray(list)) return;
  $('shared').replaceChildren(...list.map(f => el('li', { className: 'row' },
    el('span', { className: 'grow', textContent: f.path + (f.fixed ? ' (where files arrive)' : '') }),
    ...(f.fixed ? [] : [el('button', { textContent: 'Stop sharing', ariaLabel: `Stop sharing ${f.path}`,
      onclick: () => run('share_remove', { path: f.path }).then(drawShared) })]))));
}
$('share').onclick = () => run('pick_share').then(drawShared);

// ---------- settings and folder
$('gear').onclick = () => {
  $('settings').hidden = !$('settings').hidden;
  $('gear').ariaExpanded = String(!$('settings').hidden);
};
$('startup').onchange = async () => {
  const data = await run('startup', { on: $('startup').checked });
  if (!data) $('startup').checked = !$('startup').checked;
};
const showFolder = data => { if (data?.path) { $('folder').textContent = data.path; run('shared').then(drawShared); } };
$('choose').onclick = () => run('pick_folder').then(showFolder);

const on = {
  devices: drawDevices,
  pair_number: ({ number, name }) => {
    showPair(true);
    $('waiting').hidden = true;
    $('confirm').hidden = false;
    $('number').textContent = number;
    $('pairname').textContent = name;
    $('pair').scrollIntoView({ block: 'nearest' });
  },
  paired,
  job: j => { jobs.set(j.job, j); drawJobs(j.job); },
  clips: loadClips,
  error: ({ text }) => {
    showError(text);
    if (!$('half').hidden) showPair(false);
  },
};

run('status').then(s => {
  if (s?.failed) {
    $('why').textContent = s.failed;
    $('failed').hidden = false;
    document.querySelector('main').hidden = true;
    $('add').disabled = $('gear').disabled = true;
    return;
  }
  s?.errors?.forEach(showError);
  refresh().then(loadClips);
  run('receive_folder').then(showFolder);
  run('startup').then(d => { if (d) $('startup').checked = d.on; });
});
