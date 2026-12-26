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
const STATE = { online: 'Online', asleep: 'Asleep. Files wait until it wakes.', offline: 'Not reachable' };
const takes = d => d && d.state !== 'offline';

function drawDevices(list) {
  if (!Array.isArray(list)) return;
  devices = list;
  $('devices').replaceChildren(...list.map(d => {
    const send = (label, folder) => el('button', {
      textContent: label, disabled: !takes(d),
      ariaLabel: `${folder ? 'Send a folder' : 'Send files'} to ${d.name}`,
      onclick: () => sent(d, cmd('pick_send', { to: d.id, folder })),
    });
    const li = el('li', { className: `dev ${d.kind === 'phone' ? 'phone' : 'computer'} ${d.state}` },
      el('div', {}, el('strong', { textContent: d.name }), el('small', { textContent: STATE[d.state] || d.state })),
      el('div', { className: 'row' }, send('Files', false), send('Folder', true)));
    li.dataset.id = d.id;
    if (seenState.has(d.id) && seenState.get(d.id) !== d.state) li.classList.add('changed');
    seenState.set(d.id, d.state);
    return li;
  }));
  if (!list.length) $('devices').append(el('li', { className: 'empty', textContent: 'No devices yet. Choose “Add a device” to pair one.' }));
}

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
    const to = target.has(j.job) ? ` to ${target.get(j.job)}` : '';
    const row = el('div', { className: 'row' }, el('div', { className: 'grow' },
      el('b', { textContent: j.name }), el('br'),
      el('small', { textContent: `${word}${to}${j.state === 'moving' ? `, ${pct}%` : ''}` })));
    if (j.state === 'waiting' || j.state === 'moving') {
      const b = el('button', { textContent: 'Cancel', ariaLabel: `Cancel ${j.name}`, onclick: () => { cancelled.add(j.job); run('cancel', { job: j.job }); } });
      b.dataset.job = j.job;
      row.append(b);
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
async function loadClips() {
  const list = await run('clips');
  if (!list) return;
  $('noclips').hidden = list.length > 0;
  $('clips').replaceChildren(...list.map(c => el('li', {}, el('div', { className: 'row' },
    el('div', { className: 'grow' }, el('b', { textContent: c.preview }), el('br'),
      el('small', { textContent: [c.kind, c.at, (c.on || []).join(', ')].filter(Boolean).join(' · ') })),
    el('button', { textContent: 'Use', ariaLabel: `Use ${c.preview}`, onclick: () => run('clip_use', { id: c.id }) })))));
}

// ---------- pairing
function showPair(open) {
  $('pair').hidden = !open;
  $('waiting').hidden = false;
  $('confirm').hidden = true;
}
$('add').onclick = async () => {
  showPair(true);
  $('ticket').textContent = '…';
  const data = await run('pair_open');
  if (!data) return;
  $('ticket').textContent = data.ticket;
  if (/^data:image\//.test(data.qr)) $('qr').replaceChildren(el('img', { src: data.qr, alt: 'Pairing QR code' }));
  $('other').focus();
};
$('pairclose').onclick = () => showPair(false);
$('join').onsubmit = e => { e.preventDefault(); run('pair_join', { ticket: $('other').value }); };
const answer = yes => () => { showPair(false); run('pair_answer', { yes }); };
$('yes').onclick = answer(true);
$('no').onclick = answer(false);

// ---------- settings and folder
$('gear').onclick = () => {
  $('settings').hidden = !$('settings').hidden;
  $('gear').ariaExpanded = String(!$('settings').hidden);
};
$('startup').onchange = async () => {
  const data = await run('startup', { on: $('startup').checked });
  if (!data) $('startup').checked = !$('startup').checked;
};
const showFolder = data => { if (data?.path) $('folder').textContent = data.path; };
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
  paired: () => run('devices').then(drawDevices),
  job: j => { jobs.set(j.job, j); drawJobs(j.job); },
  clips: loadClips,
  error: ({ text }) => showError(text),
};

run('devices').then(drawDevices);
run('receive_folder').then(showFolder);
run('startup').then(d => { if (d) $('startup').checked = d.on; });
loadClips();
