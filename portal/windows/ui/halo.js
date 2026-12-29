'use strict';
// Halo: the owner's devices bloom around the pointer. Everything shown comes from the program.
// A copied color shows itself (the same rule as the big window's Omniclip).
const COLOR = /(^|[\s(\[{"'`,:;=])(#(?:[0-9a-f]{8}|[0-9a-f]{6}|(?=[0-9]*[a-f])[0-9a-f]{3,4})|(?=[0-9a-f]*[0-9])(?=[0-9a-f]*[a-f])[0-9a-f]{6}|f{6}|rgba?\([\d\s.,%\/]{5,40}\))(?![\w-])/gi, colorIn = t => { COLOR.lastIndex = 0; const m = COLOR.exec(String(t || '').slice(0, 400)); return m ? /^[0-9a-f]{6}$/i.test(m[2]) ? '#' + m[2] : m[2] : ''; };
const root = document.getElementById('halo');
const X = s => String(s ?? '').replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v));
let nextId = 0;
const waiting = new Map();
const cmd = (name, args = {}) => new Promise((ok, fail) => { const id = ++nextId; waiting.set(id, { ok, fail }); window.ipc.postMessage(JSON.stringify({ id, cmd: name, args })); });
window.__portalReply = json => { const r = typeof json === 'string' ? JSON.parse(json) : json, w = waiting.get(r.id); if (!w) return; waiting.delete(r.id); r.ok ? w.ok(r.data) : w.fail(new Error(r.error)); };
window.__portalEvent = json => { const e = typeof json === 'string' ? JSON.parse(json) : json; on[e.name]?.(e.data); };

const S = { devices: [], clips: [], walls: {}, thumbs: {}, jobs: new Map(), sel: '', note: '', drag: false, hot: '', spot: '', sent: '', lost: '' };
const byId = id => S.devices.find(d => d.id === id);
const grad = col => col?.stops ? `linear-gradient(90deg in oklch,${col.stops.join(',')})` : 'linear-gradient(#d8d4ea,#d8d4ea)';
const hue = col => col?.stops?.[1] || '#d8d4ea';
const tint = col => `--c:${hue(col)};--g:${grad(col)}`;
const live = j => j.state === 'moving' || j.state === 'waiting';
const part = j => j.total ? clamp(j.done / j.total) : j.state === 'done' ? 1 : 0;
const pct = j => Math.round(part(j) * 100) + '%';
const jobOf = id => [...S.jobs.values()].find(j => live(j) && (j.to === id || j.from === id));
const word = d => { const j = jobOf(d.id); return j?.state === 'moving' ? pct(j) : d.state === 'asleep' ? 'Asleep' : d.state !== 'online' ? 'Away' : d.path === 'relay' ? 'Through a relay' : d.slow ? 'Slow link' : 'Ready'; };
// Ready is what the line round it says already, so it is only spoken.
const shown = d => word(d) === 'Ready' ? '' : `<small>${word(d)}</small>`;

// ---------- power. A plug means nothing to think about. A battery is drawn as full as it is; the number joins in when it runs low.
// d.power = {plugged: true|false, charge: 0 to 100, or null without a battery}. Unknown, or a device that is away, shows nothing.
const LOW = 20;
const powerWord = d => { const p = d.state === 'online' && d.power; return !p ? '' : p.plugged ? p.charge == null || p.charge > 99 ? 'plugged in' : `plugged in, ${p.charge}%` : p.charge == null ? '' : `on battery, ${p.charge}%`; };
const power = d => { const w = powerWord(d), p = d.power; if (!w) return ''; if (p.plugged) return '<svg class="pw plug" viewBox="0 0 10 12" aria-hidden="true"><path d="M3 .8v2.600M7 .8v2.600M5 8.500v2.700" stroke="currentColor" stroke-width="1.500" stroke-linecap="round"/><path d="M1.400 3.400h7.200v1.900a3.600 3.600 0 0 1-7.200 0z" fill="currentColor"/></svg>'; const low = p.charge <= LOW; return `<svg class="pw ${low ? 'low' : ''}" viewBox="0 0 19 10" aria-hidden="true"><rect x=".7" y=".7" width="15.600" height="8.600" rx="2.500" fill="none" stroke="currentColor" stroke-width="1.300"/><rect x="2.500" y="2.500" width="${(12 * Math.max(.08, p.charge / 100)).toFixed(1)}" height="5" rx="1.200" fill="currentColor"/><path d="M17.900 3.600v2.800" stroke="currentColor" stroke-width="1.500" stroke-linecap="round"/></svg>${low ? `<span class="pwn">${p.charge}</span>` : ''}`; };

// ---------- the ring
const R = 150, OUT = 88;
const angle = i => -Math.PI / 2 + i * 2 * Math.PI / Math.max(1, S.devices.length);
const angleOf = id => angle(S.devices.findIndex(d => d.id === id));
const at = (a, r) => `left:${(Math.cos(a) * r).toFixed(1)}px;top:${(Math.sin(a) * r).toFixed(1)}px`;
const ticks = Array.from({ length: 96 }, (_, i) => `<line x1="${R - (i % 8 ? 5 : 9)}" x2="${R + (i % 8 ? 5 : 9)}" y1="0" y2="0" transform="rotate(${i * 3.75})" data-tick="${i * 3.75}"/>`).join('');
const FOLDER = '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M3 7.500A2.500 2.500 0 0 1 5.500 5H9l2.500 2.500h7A2.500 2.500 0 0 1 21 10v7a2.500 2.500 0 0 1-2.500 2.500h-13A2.500 2.500 0 0 1 3 17z"/></svg>', FRAME = '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><rect x="3" y="4.500" width="18" height="12" rx="2.500"/><path d="M8.500 20h7"/></svg>';
const SEND = '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M12 20.500V4.500M5.500 11 12 4.500l6.500 6.500"/></svg>', PASTE = '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><rect x="8.600" y="8.600" width="12" height="12" rx="3.500"/><path d="M15.600 5.700a2.900 2.900 0 0 0-2.800-2.200H6.400a2.900 2.900 0 0 0-2.900 2.900v6.400a2.900 2.900 0 0 0 2.200 2.800"/></svg>', MORE = '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><rect x="3.500" y="4.500" width="17" height="15" rx="3"/><path d="M3.500 9h17"/></svg>';
// While dragging, a second ring opens on the device you point at. Its screen can only open on a computer of your own that is here.
const canSee = d => d.mine && d.state === 'online';
const spots = d => canSee(d) && d.kind !== 'phone' ? [['folder', FOLDER + 'Its folder'], ['screen', FRAME + 'Its screen']] : [];
function spotAt(a, i) { const lim = Math.min(innerWidth, innerHeight) / 2, r = Math.min(R + OUT, lim - 24), b = a + (i ? .27 : -.27) * (Math.abs(Math.cos(a)) > .5 ? 1 : 1.15); return [clamp(Math.cos(b) * r, 66 - lim, lim - 66), clamp(Math.sin(b) * r, 24 - lim, lim - 24)]; }

// A file on its way: from the middle to its device. Colour is what has gone, gray what is left.
function flight() {
  const j = S.jobs.get(S.sent); if (!j || !byId(j.to) || S.drag) return '';
  const a = angleOf(j.to), p = part(j), A = 74, B = R - 34, x = r => (Math.cos(a) * r).toFixed(1), y = r => (Math.sin(a) * r).toFixed(1), h = A + (B - A) * p, held = j.state === 'waiting';
  return `<g style="${tint(byId(j.to).color)}"><path class="left ${held ? 'held' : ''}" d="M${x(A)} ${y(A)}L${x(B)} ${y(B)}"/>${held ? '' : `<path class="gone" d="M${x(A)} ${y(A)}L${x(h)} ${y(h)}"/><circle class="glow" cx="${x(h)}" cy="${y(h)}" r="9"/><circle class="head" cx="${x(h)}" cy="${y(h)}" r="4.500"/>`}</g>`;
}
function core() {
  if (S.drag) return `<div class="core ${S.hot ? '' : 'off'}"><small>Let go here to cancel</small></div>`;
  if (S.lost) return `<button type="button" class="core lost" data-act="close"><img src="/art/bot.png" alt=""><b>We’re experiencing technical difficulties.</b><small>${X(S.lost)}</small></button>`;
  if (S.note) return `<button type="button" class="core" data-act="close"><small>${X(S.note)}</small></button>`;
  const j = S.jobs.get(S.sent), d = j && byId(j.to);
  if (d) return `<button type="button" class="core" data-act="close">${PortalColour.fileIcon(PortalColour.kindOf(j.name), S.me, 24)}<b>${X(j.name)}</b><small>${j.state === 'done' ? `Arrived on ${X(d.name)}` : j.state === 'waiting' && d.state !== 'online' ? `Waits until ${X(d.name)} is back` : `${pct(j)} to ${X(d.name)}`}</small></button>`;
  if (!S.devices.length) return '<button type="button" class="core" data-act="add"><b>Hello</b><small>Add a device</small></button>';
  const c = S.clips[0], t = c?.kind === 'picture' && S.thumbs[c.id];
  if (t) return `<button type="button" class="core shot" data-act="clips" data-f="core" aria-label="Omniclip. A picture pastes next" style="${tint(c.color)};background-image:linear-gradient(#0000 45%,#07060de6 78%),url(data:image/jpeg;base64,${t})"><small>Pastes next</small></button>`;
  return `<button type="button" class="core" data-act="clips" data-f="core" aria-label="Omniclip">${c ? `${colorIn(c.preview) ? `<i class="drop" style="background:${X(colorIn(c.preview))}"></i>` : ''}<b class="gt" style="${tint(c.color)}">${X(c.preview || 'A picture')}</b><small>Pastes next</small>` : '<b>Omniclip</b><small>Nothing copied yet</small>'}</button>`;
}
function acts(d) {
  const b = (k, t, i) => `<button type="button" data-act="${k}" data-f="${k}">${i}<span>${t}</span></button>`, up = d.mine && d.state === 'online', p = powerWord(d);
  return `<div class="acts"><h2 class="gt" style="${tint(d.color)}">${X(d.name)}</h2>${p ? `<p>${p[0].toUpperCase() + p.slice(1)}</p>` : ''}<div class="four">${b('send', 'Send files', SEND)}${up && S.clips.length ? b('paste', 'Paste my copy', PASTE) : ''}${canSee(d) ? b('screen', 'Its screen', FRAME) : ''}${b('more', 'Open window', MORE)}</div></div>`;
}
const pet = (d, i) => { const j = jobOf(d.id), pw = powerWord(d); return `<button type="button" class="pet ${d.state} ${d.path} ${j ? 'busy' : ''} ${S.hot === d.id ? 'hot' : ''} ${S.sel === d.id ? 'on' : ''}" style="${tint(d.color)};--p:${j ? part(j) : 0};${at(angle(i), R)}" data-id="${X(d.id)}" data-f="${X(d.id)}" aria-label="${X(d.name)}, ${word(d)}${pw ? ', ' + pw : ''}" title="${pw ? pw[0].toUpperCase() + pw.slice(1) : ''}"><i class="${d.kind === 'phone' ? 'phone' : ''}"${S.walls[d.id] ? ` style="background-image:url(data:image/jpeg;base64,${S.walls[d.id]})"` : ''}></i><span class="nm">${power(d)}<b class="gt">${X(d.name)}</b></span>${shown(d)}</button>`; };
function draw() {
  const had = document.activeElement?.dataset?.f, d = byId(S.sel), h = byId(S.hot), aim = h ? angleOf(h.id) * 180 / Math.PI : 0;
  root.className = `${root.classList.contains('bloom') ? 'bloom' : ''} ${d ? 'sel' : ''} ${h ? 'some' : ''}`;
  root.innerHTML = `<div class="ground"></div><svg class="ring" width="${2 * R + 40}" height="${2 * R + 40}" viewBox="${-R - 20} ${-R - 20} ${2 * R + 40} ${2 * R + 40}" aria-hidden="true">${ticks}${flight()}</svg>${d && !S.drag ? acts(d) : core()}${S.devices.map(pet).join('')}${S.drag && h ? spots(h).map(([k, t], i) => { const [x, y] = spotAt(angleOf(h.id), i); return `<span class="place ${S.spot === k ? 'hot' : ''}" data-spot="${k}" style="--c:${hue(h.color)};left:${x.toFixed(1)}px;top:${y.toFixed(1)}px">${S.spot === 'screen' && k === 'screen' ? '<span class="fill"></span>' : ''}${t}</span>`; }).join('') : ''}`;
  if (h) { root.style.setProperty('--h', hue(h.color)); for (const t of root.querySelectorAll('[data-tick]')) t.classList.toggle('lit', Math.abs(((+t.dataset.tick - aim) % 360 + 540) % 360 - 180) < 24); }
  if (had) root.querySelector(`[data-f="${CSS.escape(had)}"]`)?.focus({ preventScroll: true });
}

// ---------- closing by itself, once what you did has been seen to happen
let byeT; const bye = ms => { clearTimeout(byeT); byeT = setTimeout(() => { if (!S.drag && !S.sel) close(); }, ms); };
const stay = () => clearTimeout(byeT);
const close = () => { stay(); clearTimeout(openT); cmd('halo_close').catch(() => {}); };
const main = args => { cmd('open_main', args).catch(() => {}); close(); };
const fail = e => { S.sel = ''; S.sent = ''; S.note = e.message; draw(); };
function sent(d, to, name) { if (!d?.job) return; S.jobs.set(d.job, { job: d.job, name, done: 0, total: 0, state: 'waiting', ...S.jobs.get(d.job), to }); S.sent = d.job; S.sel = ''; S.note = ''; draw(); bye(3500); }

document.addEventListener('click', e => {
  stay();
  const p = e.target.closest('.pet');
  if (p) { S.sel = S.sel === p.dataset.id ? '' : p.dataset.id; S.note = ''; S.sent = ''; return draw(); }
  const a = e.target.closest('[data-act]')?.dataset.act;
  if (!a) { if (S.sel && e.target.closest('.ground,.acts')) { S.sel = ''; return draw(); } return close(); }
  if (a === 'close') return close();
  if (a === 'clips') return main({ panel: 'clips' });
  if (a === 'add') return main({ panel: 'add' });
  const id = S.sel;
  if (a === 'more') return main({ panel: 'dev', id });
  if (a === 'screen') return void cmd('far_open', { to: id }).then(close, fail);
  if (a === 'send') return void cmd('pick_send', { to: id, folder: false }).then(d => sent(d, id, 'Files'), fail);
  if (a === 'paste') cmd('clip_use', { id: S.clips[0].id, to: id }).then(close, fail);
});
// Escape goes back, then closes. Arrows walk round the ring; 1 to 9 picks a device, clockwise from the top.
document.addEventListener('keydown', e => {
  if (e.key === 'Escape') { if (S.sel) { S.sel = ''; draw(); } else close(); return; }
  const L = [...root.querySelectorAll('.pet')], k = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[e.key];
  if (k && L.length) { e.preventDefault(); stay(); const i = L.indexOf(document.activeElement); L[i < 0 ? (k > 0 ? 0 : L.length - 1) : (i + k + L.length) % L.length].focus(); }
  if (/^[1-9]$/.test(e.key)) L[e.key - 1]?.click();
});

// ---------- files held over the ring. You only need the right direction, not the exact spot; the middle cancels.
let paths = [], openT;
function aimAt(x, y) {
  const dx = x - innerWidth / 2, dy = y - innerHeight / 2;
  if (Math.hypot(dx, dy) < 72 || !S.devices.length) return ['', ''];
  const h = byId(S.hot), near = h && spots(h).map(([k], i) => [k, Math.hypot((dx - spotAt(angleOf(h.id), i)[0]) / 1.7, dy - spotAt(angleOf(h.id), i)[1])]).sort((a, b) => a[1] - b[1])[0];
  if (near && near[1] < 34) return [h.id, near[0]];
  const a = Math.atan2(dy, dx), off = i => Math.abs(((angle(i) - a) % (2 * Math.PI) + 3 * Math.PI) % (2 * Math.PI) - Math.PI);
  return [S.devices.map((d, i) => [d.id, off(i)]).sort((p, q) => p[1] - q[1])[0][0], ''];
}
window.__portalDrag = ({ type, x, y, paths: p }) => {
  if (p) paths = p;
  stay();
  const z = devicePixelRatio || 1, [hot, spot] = type === 'leave' ? ['', ''] : aimAt(x / z, y / z), was = S.drag + S.hot + S.spot;
  if (type === 'drop') {
    Object.assign(S, { drag: false, hot: '', spot: '' }); clearTimeout(openT);
    const L = paths; paths = [];
    if (!hot || !L.length) return close();
    draw();
    return void cmd('send_files', { to: hot, paths: L }).then(d => sent(d, hot, L.length > 1 ? `${L.length} files` : L[0].split(/[\\/]/).pop()), fail);
  }
  if (spot !== S.spot) { clearTimeout(openT); if (spot === 'screen') openT = setTimeout(() => cmd('far_open', { to: hot }).then(close, fail), 650); }   // then let go exactly where you want it, over there
  Object.assign(S, { drag: type !== 'leave', hot, spot, sel: '', note: '', sent: '', lost: '' });
  if (was !== S.drag + S.hot + S.spot) draw();
};

// The newest copy, when it is a picture. It may come at once or later, as an event.
function thumb() { const c = S.clips[0]; if (c?.kind === 'picture' && !S.thumbs[c.id]) cmd('clip_picture', { id: c.id, side: 280 }).then(r => { if (r?.jpeg) { S.thumbs = { [c.id]: r.jpeg }; draw(); } }).catch(() => {}); }
async function load() {
  const [devices, clips] = await Promise.all([cmd('devices').catch(() => []), cmd('clips').catch(() => [])]);
  Object.assign(S, { devices: devices || [], clips: clips || [] });
  draw(); thumb();
  for (const d of S.devices) if (d.mine && d.state === 'online') cmd('wallpaper', { to: d.id }).then(w => { if (w?.jpeg && w.jpeg !== S.walls[d.id]) { S.walls[d.id] = w.jpeg; draw(); } }).catch(() => {});
}
const on = {
  bloom() { stay(); Object.assign(S, { sel: '', note: '', sent: '', lost: '', drag: false, hot: '', spot: '' }); root.classList.remove('bloom'); void root.offsetWidth; root.classList.add('bloom'); load(); },
  devices(list) { S.devices = list; const j = S.jobs.get(S.sent), d = j && live(j) && byId(j.to); if (d && d.state === 'offline' && part(j) > 0) { S.lost = `${pct(j)} is safe. ${d.name} dropped off. Trying again.`; bye(4500); } else if (S.lost && d?.state === 'online') { S.lost = ''; bye(3000); } draw(); },
  clips(list) { S.clips = list; draw(); thumb(); },
  clip_picture({ id, jpeg }) { if (jpeg && id === S.clips[0]?.id) { S.thumbs = { [id]: jpeg }; draw(); } },
  wallpaper({ to, jpeg }) { S.walls[to] = jpeg; draw(); },
  job(j) { const o = S.jobs.get(j.job); S.jobs.set(j.job, { ...o, ...j, name: o?.to && o.name !== 'Files' ? o.name : j.name || o?.name }); if (S.sent === j.job) { if (j.state === 'done') bye(1300); if (j.state === 'failed') { S.sent = ''; S.note = `${o.name} did not get through.`; stay(); } } draw(); if (!live(j) && S.sent !== j.job) S.jobs.delete(j.job); },
};
load();
cmd('status').then(r => { S.me = r?.color; draw(); }, () => {});
