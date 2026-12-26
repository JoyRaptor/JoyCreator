'use strict';
// Halo: the owner's devices bloom around the pointer. Everything shown comes from the program.
const root = document.getElementById('halo');
const X = s => String(s ?? '').replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
let nextId = 0;
const waiting = new Map();
const cmd = (name, args = {}) => new Promise((ok, fail) => { const id = ++nextId; waiting.set(id, { ok, fail }); window.ipc.postMessage(JSON.stringify({ id, cmd: name, args })); });
window.__portalReply = json => { const r = typeof json === 'string' ? JSON.parse(json) : json, w = waiting.get(r.id); if (!w) return; waiting.delete(r.id); r.ok ? w.ok(r.data) : w.fail(new Error(r.error)); };
window.__portalEvent = json => { const e = typeof json === 'string' ? JSON.parse(json) : json; on[e.name]?.(e.data); };

const S = { devices: [], clips: [], walls: {}, sel: '', note: '' };
const grad = col => col?.stops ? `linear-gradient(90deg in oklch,${col.stops.join(',')})` : 'linear-gradient(#d8d4ea,#d8d4ea)';
const tint = col => `--c:${col?.stops?.[1] || '#d8d4ea'};--g:${grad(col)}`;
const byId = id => S.devices.find(d => d.id === id);
const word = d => d.state === 'asleep' ? 'Asleep' : d.state !== 'online' ? 'Away' : d.path === 'relay' ? 'Through a relay' : d.slow ? 'Slow link' : 'Ready';
const angle = i => -Math.PI / 2 + i * 2 * Math.PI / Math.max(1, S.devices.length);
const R = 150;
const at = (a, r) => `left:${(Math.cos(a) * r).toFixed(1)}px;top:${(Math.sin(a) * r).toFixed(1)}px`;
const ticks = Array.from({ length: 96 }, (_, i) => `<line x1="${R - (i % 8 ? 5 : 9)}" x2="${R + (i % 8 ? 5 : 9)}" y1="0" y2="0" transform="rotate(${i * 3.75})" data-tick="${i * 3.75}"/>`).join('');
const places = d => `<div class="places" style="left:0;top:0"><span class="who gt" style="${tint(d.color)}">${X(d.name)}</span><button type="button" data-act="send">Send files</button>${d.mine && d.state === 'online' && S.clips.length ? '<button type="button" data-act="paste">Paste my copy there</button>' : ''}${d.mine && d.state === 'online' && d.kind !== 'phone' ? '<button type="button" data-act="screen">Open its screen</button>' : ''}<button type="button" data-act="more">Open in Joy Portal</button><button type="button" data-act="back">Back</button></div>`;
function core() {
  if (S.note) return `<button type="button" class="core" data-act="close"><small>${X(S.note)}</small></button>`;
  if (!S.devices.length) return '<button type="button" class="core" data-act="add"><b>Hello</b><small>Add a device</small></button>';
  const c = S.clips[0];
  return `<button type="button" class="core" data-act="clips" aria-label="Omniclip">${c ? `<b class="gt" style="${tint(c.color)}">${X(c.preview)}</b><small>Pastes next</small>` : '<b>Omniclip</b><small>Nothing copied yet</small>'}</button>`;
}
function draw() {
  const d = byId(S.sel);
  root.innerHTML = `<div class="ground" data-act="close"></div><svg width="${2 * R + 40}" height="${2 * R + 40}" viewBox="${-R - 20} ${-R - 20} ${2 * R + 40} ${2 * R + 40}" aria-hidden="true">${ticks}</svg>${d ? places(d) : core() + S.devices.map((v, i) => `<button type="button" class="pet ${v.state} ${v.path}" style="${tint(v.color)};${at(angle(i), R)}" data-id="${v.id}" aria-label="${X(v.name)}, ${word(v)}"><i class="${v.kind === 'phone' ? 'phone' : ''}" style="${S.walls[v.id] ? `background-image:url(data:image/jpeg;base64,${S.walls[v.id]})` : ''}"></i><b class="gt">${X(v.name)}</b><small>${word(v)}</small></button>`).join('')}`;
}
const close = () => cmd('halo_close').catch(() => {});
const main = args => { cmd('open_main', args).catch(() => {}); close(); };
const fail = e => { S.sel = ''; S.note = e.message; draw(); };
document.addEventListener('click', e => {
  const pet = e.target.closest('.pet');
  if (pet) { S.sel = pet.dataset.id; S.note = ''; return draw(); }
  const a = e.target.closest('[data-act]')?.dataset.act;
  if (!a) return close();
  if (a === 'close') return close();
  if (a === 'back') { S.sel = ''; return draw(); }
  if (a === 'clips') return main({ panel: 'clips' });
  if (a === 'add') return main({ panel: 'add' });
  const id = S.sel;
  if (a === 'more') return main({ panel: 'dev', id });
  if (a === 'screen') { cmd('far_open', { to: id }).then(close, fail); return; }
  if (a === 'send') { cmd('pick_send', { to: id, folder: false }).catch(fail); return; }
  if (a === 'paste') cmd('clip_use', { id: S.clips[0].id, to: id }).then(close, fail);
});
document.addEventListener('keydown', e => { if (e.key === 'Escape') { if (S.sel) { S.sel = ''; draw(); } else close(); } });

// Files held over a device and let go there are sent to it. The program gives the real paths.
let paths = [];
window.__portalDrag = ({ type, x, y, paths: p }) => {
  if (p) paths = p;
  const z = devicePixelRatio || 1, under = type === 'leave' ? null : document.elementFromPoint(x / z, y / z)?.closest('.pet');
  for (const e of document.querySelectorAll('.pet')) e.classList.toggle('hot', e === under);
  const aim = under && angle(S.devices.findIndex(d => d.id === under.dataset.id)) * 180 / Math.PI;
  for (const t of document.querySelectorAll('[data-tick]')) t.classList.toggle('lit', !!under && Math.abs(((+t.dataset.tick - aim) % 360 + 540) % 360 - 180) < 24);
  if (type !== 'drop') return;
  if (under && paths.length) cmd('send_files', { to: under.dataset.id, paths }).then(close, fail);
  else close();
  paths = [];
};

async function load() {
  const [devices, clips] = await Promise.all([cmd('devices').catch(() => []), cmd('clips').catch(() => [])]);
  Object.assign(S, { devices: devices || [], clips: clips || [] });
  draw();
  for (const d of S.devices) if (d.mine && d.state === 'online') cmd('wallpaper', { to: d.id }).then(w => { if (w?.jpeg) { S.walls[d.id] = w.jpeg; draw(); } }).catch(() => {});
}
const on = {
  bloom() { S.sel = ''; S.note = ''; root.style.animation = 'none'; void root.offsetWidth; root.style.animation = ''; load(); },
  devices(list) { S.devices = list; draw(); },
  clips(list) { S.clips = list; draw(); },
  wallpaper({ to, jpeg }) { S.walls[to] = jpeg; draw(); },
};
load();
