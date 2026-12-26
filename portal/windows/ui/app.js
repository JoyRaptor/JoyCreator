'use strict';
// The real Joy Portal window, Shelf. It shows only what the engine says; nothing here is pretend.
const IC = {"laptop": "<rect x=\"4.500\" y=\"4.800\" width=\"15\" height=\"10.700\" rx=\"2.600\"/><rect x=\"1.800\" y=\"17.300\" width=\"20.400\" height=\"2.300\" rx=\"1.150\"/>", "phone": "<rect x=\"6.800\" y=\"1.800\" width=\"10.400\" height=\"20.400\" rx=\"3\"/><rect class=\"k\" x=\"10.300\" y=\"18.900\" width=\"3.400\" height=\"1.200\" rx=\".6\"/>", "folder": "<path d=\"M2.800 7.600A2.600 2.600 0 0 1 5.400 5h3.500c.7 0 1.400.3 1.900.8l1.500 1.500h6.300a2.600 2.600 0 0 1 2.600 2.600v7a2.600 2.600 0 0 1-2.600 2.600H5.400a2.600 2.600 0 0 1-2.600-2.600z\"/>", "clip": "<rect x=\"8.600\" y=\"8.600\" width=\"12.600\" height=\"12.600\" rx=\"3.800\"/><path class=\"s\" d=\"M15.600 5.700a2.900 2.900 0 0 0-2.800-2.200H6.400a2.900 2.900 0 0 0-2.900 2.900v6.400a2.900 2.900 0 0 0 2.200 2.800\"/>", "note": "<circle cx=\"7.300\" cy=\"17.500\" r=\"3.300\"/><circle cx=\"17.300\" cy=\"15.300\" r=\"3.300\"/><path class=\"s\" d=\"M9.700 17.500V6.700l9.900-2.300v10.900\"/>", "undo": "<path class=\"s\" d=\"M8.200 4.500 3.800 9l4.400 4.500M4.300 9h9.400a5.700 5.700 0 0 1 0 11.400H9.500\"/>", "redo": "<path class=\"s\" d=\"M15.800 4.500 20.200 9l-4.400 4.500M19.700 9h-9.400a5.700 5.700 0 0 0 0 11.400h4.200\"/>", "frame": "<path class=\"s\" d=\"M3.800 8.800V6.200a2.400 2.400 0 0 1 2.400-2.400h2.600M15.200 3.800h2.600a2.400 2.400 0 0 1 2.400 2.400v2.600M20.200 15.200v2.600a2.400 2.400 0 0 1-2.400 2.400h-2.600M8.800 20.200H6.200a2.400 2.400 0 0 1-2.400-2.400v-2.600\"/><circle cx=\"12\" cy=\"12\" r=\"2.600\"/>", "cube": "<path class=\"s\" d=\"M12 2.800 20 7.400v9.200l-8 4.600-8-4.600V7.400zM4.300 7.600 12 12l7.700-4.400M12 12v9\"/>", "link": "<path class=\"s\" d=\"M10 14a4.100 4.100 0 0 0 5.800 0l3.300-3.300a4.100 4.100 0 0 0-5.800-5.800L12 6.200M14 10a4.100 4.100 0 0 0-5.800 0l-3.300 3.300a4.100 4.100 0 0 0 5.800 5.800l1.300-1.300\"/>", "text": "<path class=\"s\" d=\"M4.800 6.500V5h14.400v1.500M12 5v14M9.200 19h5.600\"/>", "file": "<path d=\"M6.600 2.200h6.900L19.600 8.300v10.900a2.600 2.600 0 0 1-2.600 2.600H6.600A2.600 2.600 0 0 1 4 19.200V4.800a2.600 2.600 0 0 1 2.600-2.600z\"/><path class=\"ks\" d=\"M8 13h7.500M8 16.500h5\"/>", "pin": "<path d=\"M8.500 3h7v1.800l-1.300 1V11l3.300 3v1.800h-4.700V21l-.8 1-.8-1v-5.200H6.500V14l3.300-3V5.800l-1.300-1z\"/>", "moon": "<path d=\"M20.800 14.400A9 9 0 1 1 9.600 3.200a7.200 7.200 0 0 0 11.200 11.200z\"/>", "play": "<path d=\"M7 4.500v15a1.300 1.300 0 0 0 2 1.100l11.500-7.500a1.300 1.300 0 0 0 0-2.200L9 3.400a1.300 1.300 0 0 0-2 1.100z\"/>", "down": "<path class=\"s\" d=\"m6 9.500 6 6 6-6\"/>", "drop": "<path d=\"M12 2.200s7 7.100 7 12a7 7 0 0 1-14 0c0-4.900 7-12 7-12z\"/>", "pic": "<path fill-rule=\"evenodd\" d=\"M5 3.500h14A2.500 2.500 0 0 1 21.500 6v12a2.500 2.500 0 0 1-2.500 2.500H5A2.500 2.500 0 0 1 2.500 18V6A2.500 2.500 0 0 1 5 3.500zM5.500 17.500h13l-4.200-6-3.300 4.300-2-2.300z\"/>", "plus": "<path class=\"s\" d=\"M12 5v14M5 12h14\"/>", "grid": "<rect x=\"4\" y=\"4\" width=\"7\" height=\"7\" rx=\"1.500\"/><rect x=\"13\" y=\"4\" width=\"7\" height=\"7\" rx=\"1.500\"/><rect x=\"4\" y=\"13\" width=\"7\" height=\"7\" rx=\"1.500\"/><rect x=\"13\" y=\"13\" width=\"7\" height=\"7\" rx=\"1.500\"/>", "rows": "<rect x=\"4\" y=\"5\" width=\"16\" height=\"3\" rx=\"1.500\"/><rect x=\"4\" y=\"10.500\" width=\"16\" height=\"3\" rx=\"1.500\"/><rect x=\"4\" y=\"16\" width=\"16\" height=\"3\" rx=\"1.500\"/>", "bin": "<path d=\"M9 3h6l.8 1.800H20v2H4v-2h4.200zM5.500 8.300h13l-1 12.200h-11z\"/>"};
const $ = (q, r = document) => r.querySelector(q), $$ = (q, r = document) => [...r.querySelectorAll(q)];
const X = s => String(s ?? '').replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v));
const calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
const ic = (n, s = 20) => `<svg class="ic" viewBox="0 0 24 24" width="${s}" height="${s}" aria-hidden="true">${IC[n] || IC.file}</svg>`;
const btn = (t, act, o = {}) => `<button type="button" class="b ${o.c || ''}" data-act="${X(act)}" ${o.p != null ? `aria-pressed="${!!o.p}"` : ''} ${o.l ? `aria-label="${X(o.l)}"` : ''} ${o.off ? 'disabled' : ''}>${o.i ? ic(o.i, 18) : ''}${t ? `<span>${X(t)}</span>` : ''}</button>`;

// ---------- choices kept on this computer
const KEY = 'joyportal-window-1';
let C = { clips: 'list', color: 'miami', wall: 33, bot: true };
try { C = { ...C, ...JSON.parse(localStorage.getItem(KEY) || '{}') }; } catch { /* first run */ }
const keep = () => { try { localStorage.setItem(KEY, JSON.stringify(C)); } catch { /* not kept */ } };
const COLORS = { miami: ['#ff4f9a', '#b14dff', '#38c8ff'], sunset: ['#ffb14a', '#ff4f86', '#b23cff'], ocean: ['#4ff0d0', '#36b8ff', '#7a5cff'], joybot: ['#f06bff', '#b04dff', '#6a4cff'], flamingo: ['#ffd0a0', '#ff7a6b', '#ff3f93'], lagoon: ['#c4ffd9', '#4ff0d0', '#22b8d8'], moon: ['#ffffff', '#cfcbe4', '#8f8ab0'] };
// The wall runs from 0 (off) to 100 (strong). A choice made with the three old buttons is kept.
if (typeof C.wall !== 'number') C.wall = { faint: 33, more: 75, off: 0 }[C.wall] ?? 33;
const wallShade = v => (v * .004).toFixed(3);
const NS = 'http:' + '//www.w3.org/2000/svg';
const dunes = (a, b, c, d, e, sun) => `url('data:image/svg+xml,${encodeURIComponent(`<svg xmlns="${NS}" viewBox="0 0 1600 900" preserveAspectRatio="xMidYMid slice"><defs><linearGradient id="g" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="${a}"/><stop offset=".62" stop-color="${b}"/><stop offset="1" stop-color="${c}"/></linearGradient></defs><rect width="1600" height="900" fill="url(#g)"/><circle cx="1000" cy="560" r="170" fill="${sun}"/><path d="M0 640c260-90 420-60 700 10s560 60 900-70v320H0z" fill="${d}"/><path d="M0 760c300-90 560-20 820 20s520-10 780-90v210H0z" fill="${e}"/></svg>`).replace(/'/g, '%27').replace(/\(/g, '%28').replace(/\)/g, '%29')}')`;
const HERE = dunes('#0b0d2b', '#28245f', '#6b3a86', '#1a1746', '#0e0c2b', '#8f6bd0');
const PICS = [dunes('#1a0b2e', '#7b2a78', '#ff7a6b', '#4a1a63', '#260f42', '#ffc27a'), dunes('#2a0a24', '#a8327a', '#ffb38a', '#5c1546', '#2e0a24', '#ffe0c2'), dunes('#04231f', '#0f6b5e', '#7dffd6', '#0b4038', '#06221e', '#fff0c2'), dunes('#2a1405', '#a8601c', '#ffd08a', '#5c3410', '#2e1a07', '#fff0c2'), dunes('#071a2e', '#125a8c', '#7de0ff', '#0d3a5c', '#071f33', '#e6fbff')];
// Each device has its own gradient, chosen by the engine so that all devices agree. Blended as light, never gray.
const grad = col => col?.stops ? `linear-gradient(90deg in oklch,${col.stops.join(',')})` : 'linear-gradient(#d8d4ea,#d8d4ea)';
// Power, as Halo draws it: a plug, or a battery as full as it is, with the number when it runs low.
// d.power = {plugged: true|false, charge: 0 to 100, or null without a battery}. Unknown, or a device that is away, shows nothing.
const LOW = 20;
const powerWord = d => { const p = d.state === 'online' && d.power; return !p ? '' : p.plugged ? p.charge == null || p.charge > 99 ? 'plugged in' : `plugged in, ${p.charge}%` : p.charge == null ? '' : `on battery, ${p.charge}%`; };
const power = d => { const w = powerWord(d), p = d.power; if (!w) return ''; if (p.plugged) return '<svg class="pw plug" viewBox="0 0 10 12" aria-hidden="true"><path d="M3 .8v2.600M7 .8v2.600M5 8.500v2.700" stroke="currentColor" stroke-width="1.500" stroke-linecap="round"/><path d="M1.400 3.400h7.200v1.900a3.600 3.600 0 0 1-7.200 0z" fill="currentColor"/></svg>'; const low = p.charge <= LOW; return `<svg class="pw ${low ? 'low' : ''}" viewBox="0 0 19 10" aria-hidden="true"><rect x=".7" y=".7" width="15.600" height="8.600" rx="2.500" fill="none" stroke="currentColor" stroke-width="1.300"/><rect x="2.500" y="2.500" width="${(12 * Math.max(.08, p.charge / 100)).toFixed(1)}" height="5" rx="1.200" fill="currentColor"/><path d="M17.900 3.600v2.800" stroke="currentColor" stroke-width="1.500" stroke-linecap="round"/></svg>${low ? `<span class="pwn">${p.charge}</span>` : ''}`; };
const herePower = () => ({ state: 'online', power: S.mePower });
const spoken = d => powerWord(d) ? `<span class="sr">, ${powerWord(d)}</span>` : '';
const colorObj = id => id === 'here' ? S.me : byId(id)?.color;
const colorOf = id => colorObj(id)?.stops?.[1] || (id === 'here' ? '#ffffff' : '#8f8ab0');
const tint = id => `--c:${colorOf(id)};--g:${grad(colorObj(id))}`;
const shadeOf = id => { let h = 0; for (const x of String(id)) h = (h * 31 + x.charCodeAt(0)) % 997; return h; };

// ---------- the bridge to the program
let nextId = 0;
const waiting = new Map();
const cmd = (name, args = {}) => new Promise((ok, fail) => { const id = ++nextId; waiting.set(id, { ok, fail }); window.ipc.postMessage(JSON.stringify({ id, cmd: name, args })); });
window.__portalReply = json => { const r = typeof json === 'string' ? JSON.parse(json) : json, w = waiting.get(r.id); if (!w) return; waiting.delete(r.id); r.ok ? w.ok(r.data) : w.fail(new Error(r.error)); };
window.__portalEvent = json => { const e = typeof json === 'string' ? JSON.parse(json) : json; on[e.name]?.(e.data); };
let errT; const showError = t => { S.error = t; draw(); clearTimeout(errT); errT = setTimeout(() => { S.error = ''; draw(); }, 8000); };
const run = (name, args) => cmd(name, args).catch(e => { showError(e.message); return null; });

// ---------- what is known now
const S = { panel: 'files', sel: '', ready: false, failed: '', error: '', devices: [], jobs: new Map(), clips: [], folder: '', shared: [], startup: false, take: {}, vol: {}, thumbs: {}, asked: {}, me: null, mePower: null, music: '', pair: null, sure: '', drag: false, gag: null };
const byId = id => S.devices.find(d => d.id === id);
const nameOf = id => id === 'here' ? 'This PC' : byId(id)?.name || 'This PC';
const iconOf = id => id === 'here' ? 'laptop' : byId(id)?.kind === 'phone' ? 'phone' : 'cube';
const holds = c => [...new Set((c.on || []).map(id => byId(id) ? id : 'here'))];
const live = j => j.state === 'moving' || j.state === 'waiting';
// Alive means bytes really came in the last seconds. Otherwise it is held, whatever the word says.
const flying = j => j.state === 'moving' && performance.now() - j.beat < 3000;
const part = j => j.total ? clamp(j.done / j.total) : j.state === 'done' ? 1 : 0;
const pct = j => Math.round(part(j) * 100) + '%';
const jobsOf = id => [...S.jobs.values()].filter(j => live(j) && (j.to === id || j.from === id));
const ago = at => { if (typeof at !== 'number') return at || ''; const m = Math.floor((Date.now() - at) / 60000); return m < 1 ? 'just now' : m < 60 ? `${m} min ago` : m < 1440 ? `${Math.floor(m / 60)} h ago` : `${Math.floor(m / 1440)} d ago`; };
const size = n => n > 1e9 ? (n / 1e9).toFixed(1) + ' GB' : n > 1e6 ? Math.round(n / 1e6) + ' MB' : Math.max(1, Math.round(n / 1e3)) + ' KB';
const sayState = (d, short) => { const j = jobsOf(d.id)[0]; if (j && flying(j)) return `<i data-pct="${d.id}">${pct(j)}</i>`; if (d.state === 'asleep') return short ? 'Asleep' : 'Asleep. Files wait for it.'; if (d.state !== 'online') return short ? 'Away' : 'Away. Files wait until it is back.'; return d.path === 'relay' ? (short ? 'Ready' : 'Linked through a relay. Big files take a while.') : d.slow ? (short ? 'Slow link' : 'Linked, but the link is slow right now.') : short ? 'Ready' : 'Linked directly.'; };

// ---------- drawing: new HTML is folded into what is there, so focus and motion survive
function morph(a, b) { const key = n => n.dataset && n.dataset.key, by = new Map([...a.childNodes].filter(key).map(n => [key(n), n])); let i = 0; for (const n of [...b.childNodes]) { const k = key(n); let o = k ? by.get(k) : a.childNodes[i]; if (o && !k && key(o)) o = null; if (!o || o.nodeName !== n.nodeName || key(o) !== k) { a.insertBefore(n, a.childNodes[i] || null); i++; continue; } if (a.childNodes[i] !== o) a.insertBefore(o, a.childNodes[i]); if (o.nodeType === 3) { if (o.data !== n.data) o.data = n.data; } else if (o.nodeName !== 'CANVAS') { /* a canvas is left alone: touching its size wipes it */ for (const t of [...o.attributes]) if (!n.hasAttribute(t.name)) o.removeAttribute(t.name); for (const t of n.attributes) if (o.getAttribute(t.name) !== t.value) o.setAttribute(t.name, t.value); if (!('keep' in o.dataset)) morph(o, n); } i++; } while (a.childNodes.length > i) a.lastChild.remove(); }
let queued = false; const draw = () => { if (queued) return; queued = true; setTimeout(() => { queued = false; drawNow(); }, 0); }; // not a frame timer: those stop while the window is hidden, and Portal starts hidden
function drawNow() { const r = document.documentElement.style; COLORS[C.color].forEach((c, i) => r.setProperty('--p' + i, c)); r.setProperty('--wall', wallShade(C.wall)); const t = document.createElement('div'); t.innerHTML = view(); morph($('#app'), t); fit(); }

const sw = (t, act, v) => `<button type="button" class="sw" role="switch" aria-checked="${!!v}" data-act="${X(act)}"><span>${X(t)}</span><i></i></button>`;
/*SHARED END*/
const devW = { phone: .47, computer: 1.6 };
// Its own wallpaper when it has sent one; the drawn picture otherwise.
const walls = {};
const wallOf = (k, drawn) => walls[k] ? `url(data:image/jpeg;base64,${walls[k]})` : drawn;
async function loadWall(id) { const d = await cmd('wallpaper', id === 'here' ? {} : { to: id }).catch(() => null); if (d?.jpeg !== null && d?.jpeg !== undefined && walls[id] !== d.jpeg) { walls[id] = d.jpeg; draw(); } }
const screen = (id, kind, pic, h) => `<span class="pic ${kind}" style="height:${h}px"><i style="background-image:${X(pic)};width:${Math.round(h * devW[kind])}px"><s></s></i>${id !== 'here' && byId(id).state === 'asleep' ? ic('moon', 22) : ''}</span>`;
function stand() {
  const n = S.devices.length, w = innerWidth, h = Math.floor(clamp(Math.min(innerHeight * .2, (w - 60) / (S.devices.reduce((s, d) => s + (d.kind === 'phone' ? .62 : 1.12), 1.12)) - 18), 40, 150));
  const few = n > 5 || w / (n + 1) < 92;
  return `<div class="stand ${S.drag ? 'open' : ''} ${few ? 'many' : ''}" data-key="stand"><button type="button" class="dev here" style="${tint('here')}" data-key="d-here" data-id="here" data-act="panel:files" title="${powerWord(herePower())}">${screen('here', 'computer', wallOf('here', HERE), Math.round(h * .66))}<span class="nm">${power(herePower())}<b class="gt">This PC</b></span>${spoken(herePower())}<small>You are here</small></button>${S.devices.map(d => {
    const j = jobsOf(d.id)[0];
    return `<button type="button" class="dev ${d.state} ${d.path} ${S.sel === d.id && S.panel === 'dev' ? 'sel' : ''} ${j ? 'busy' : ''}" style="${tint(d.id)};--p:${j ? part(j) : 0}" data-key="d-${d.id}" data-id="${d.id}" data-act="dev:${d.id}" title="${powerWord(d)}">${screen(d.id, d.kind === 'phone' ? 'phone' : 'computer', wallOf(d.id, PICS[shadeOf(d.id) % PICS.length]), d.kind === 'phone' ? h : Math.round(h * .66))}<span class="nm">${power(d)}<b class="gt">${X(d.name)}</b></span>${spoken(d)}<small>${sayState(d, 1)}</small></button>`;
  }).join('')}</div>`;
}
const TABS = [['files', 'Files', 'folder'], ['clips', 'Omniclip', 'clip'], ['sound', 'Sound', 'note'], ['set', 'Settings', 'bot']];
const tabs = () => `<nav class="tabs" data-key="tabs">${TABS.map(([k, n, i]) => `<button type="button" data-act="panel:${k}" aria-pressed="${S.panel === k || k === 'files' && /^(dev|take)$/.test(S.panel)}">${i === 'bot' ? '<span class="boti"></span>' : ic(i, 22)}<span>${n}</span></button>`).join('')}</nav>`;

const jobWord = j => j.gone ? 'Stopped. Nothing half done was kept.' : j.state === 'done' ? j.dir === 'in' ? 'Arrived' : `Arrived on ${X(nameOf(j.to))}` : j.state === 'failed' ? 'It did not get through.' : flying(j) ? `${j.dir === 'in' ? j.from ? X(nameOf(j.from)) + ' to this PC' : 'Coming in' : 'This PC to ' + X(nameOf(j.to))}, <i data-jp="${X(j.job)}">${pct(j)}</i>` : part(j) > 0 ? `${pct(j)} is safe. Carries on by itself.` : j.to && byId(j.to)?.state !== 'online' ? `Waits until ${X(nameOf(j.to))} is ${byId(j.to)?.state === 'asleep' ? 'awake' : 'back'}` : 'About to start';
const jobRow = j => { const a = j.from || (j.dir === 'in' ? '' : 'here'), b = j.to || (j.dir === 'in' ? 'here' : ''), c = colorOf(j.to || j.from || 'here'); return `<div class="job ${j.state}" data-key="j${X(j.job)}">${ic('file', 22)}<div><b>${X(j.name)}</b><small>${jobWord(j)}</small>${live(j) ? `<span class="route"><i style="color:${a ? colorOf(a) : '#8f8ab0'}">${ic(a ? iconOf(a) : 'cube', 16)}</i><span class="line ${flying(j) ? 'on' : ''}" data-jl="${X(j.job)}" style="--p:${part(j)};--c:${c}"></span><i style="color:${colorOf(b || 'here')}">${ic(iconOf(b || 'here'), 16)}</i></span>` : ''}</div>${live(j) ? btn('Stop', 'cancel:' + j.job, { l: `Stop ${j.name}` }) : j.dir === 'in' && j.state === 'done' ? btn('Open folder', 'folder:' + j.job) : ''}</div>`; };
const flip = () => `<button type="button" class="flipb" data-act="flip" aria-label="Show as ${C.clips === 'grid' ? 'rows' : 'squares'}" title="Show as ${C.clips === 'grid' ? 'rows' : 'squares'}">${ic(C.clips === 'grid' ? 'rows' : 'grid', 18)}</button>`;
const clipIcon = c => c.kind === 'picture' ? 'pic' : c.kind === 'files' ? 'file' : /^https?:/.test(c.preview) ? 'link' : 'text';
// The engine cannot pin or delete copies yet. The buttons appear by themselves once a copy carries `pinned`.
const clipTools = c => !('pinned' in c) ? '' : `<span class="tl">${c.kind === 'text' || !c.kind ? `<button type="button" data-act="read:${X(c.id)}" aria-label="Read all of ${X(words(c))}">${ic('text', 15)}</button>` : ''}<button type="button" class="${c.pinned ? 'on' : ''}" aria-pressed="${!!c.pinned}" data-act="pin:${X(c.id)}" aria-label="Pin ${X(words(c))}">${ic('pin', 15)}</button><button type="button" data-act="bin:${X(c.id)}" aria-label="Delete ${X(words(c))} everywhere">${ic('bin', 15)}</button></span>`;
const lanes = () => ['here', ...S.devices.map(d => d.id)].filter(k => S.clips.some(c => holds(c).includes(k)));
// A short copy is big, a long one smaller, never under 12 px; what still does not fit fades and can be read whole.
const step = (n, tile) => (tile ? [10, 30, 80] : [40, 110, 260]).findIndex(m => n <= m) + 1 || 4;
const shade = c => `--c:${c.color?.stops?.[1] || '#d8d4ea'};--g:${grad(c.color)}`;
const words = c => c.kind === 'picture' ? `Picture ${c.width ? `${c.width} \u00d7 ${c.height}` : ''}` : String(c.preview).replace(/\s+/g, ' ').slice(0, 60);
const clipText = (c, tile) => `<span class="txt s${step(c.chars ?? (c.cut ? 9999 : c.preview.length), tile)}" data-fit="${c.cut ? 1 : 0}">${X(c.preview)}</span>`;
const readAll = c => c.kind === 'picture' || c.kind === 'files' ? '' : `<button type="button" class="ra" data-act="read:${X(c.id)}">${c.chars ? `${c.chars.toLocaleString('en-US')} characters, ` : ''}Read all</button>`;
const thumb = c => { const j = S.thumbs[c.id]; if (!j && !(Date.now() - S.asked[c.id] < 30000)) { S.asked[c.id] = Date.now(); cmd('clip_picture', { id: c.id, side: 480 }).then(d => { if (d?.jpeg) { S.thumbs[c.id] = d.jpeg; draw(); } }).catch(() => {}); } return j ? `<img class="thumb" alt="${X(words(c))}" src="data:image/jpeg;base64,${j}">` : `<span class="thumb wait">${ic('pic', 26)}</span>`; };
function fit() { for (const e of $$('[data-fit]')) e.closest('.clip,.tile')?.classList.toggle('more', e.dataset.fit === '1' || e.scrollHeight > e.clientHeight + 1); }

// The drawings and their words are in ways.js.
const HALO_KEY = 'Ctrl+Alt+J';
const NAMES = { shelf: 'Shelf', edge: 'Edge', halo: 'Halo' };
const opens = () => {
  const t = S.desk?.strip;
  if (!t) return '';
  const now = t.halo ? 'halo' : t.on ? 'edge' : 'shelf';
  const tip = WAY_SAY[now].join('. ') + (now === 'halo' ? ` Press ${HALO_KEY}.` : '');
  return `<div class="opens" role="radiogroup" aria-label="How it opens">${['shelf', 'edge', 'halo'].map(k => `<button type="button" role="radio" class="way" aria-checked="${now === k}" tabindex="${now === k ? 0 : -1}" data-act="open:${k}" data-key="way-${k}">${WAY_ART[k]}<b>${NAMES[k]}</b>${k === 'halo' ? `<small>${HALO_KEY}</small>` : ''}</button>`).join('')}</div><p class="tip">${tip}</p>${t.halo && S.desk.halo_taken ? `<p class="err" role="alert">${HALO_KEY} is already used by another program, so Halo cannot open. Free it there, then choose Halo again.</p>` : ''}${t.on ? `<div class="row">${btn('Left side', 'side:left', { p: t.side === 'left' })}${btn('Right side', 'side:right', { p: t.side === 'right' })}${S.desk.screens.length > 1 ? S.desk.screens.map((m, n) => btn('Screen ' + (n + 1), 'screen:' + m.name, { p: t.screen ? t.screen === m.name : m.main })).join('') : ''}</div>` : ''}`;
};
document.addEventListener('keydown', e => { const w = e.target.closest?.('.way'), d = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[e.key]; if (!w || !d) return; e.preventDefault(); const L = $$('.way'), n = L[(L.indexOf(w) + d + L.length) % L.length]; n.focus(); n.click(); });
const strip = change => run('strip_config', change).then(d => { if (d) { S.desk = d; draw(); } });
const clock = ms => `${Math.floor(ms / 60000)}:${String(Math.floor(ms / 1000) % 60).padStart(2, '0')}`;
const playing = m => !m?.title ? '' : `<p><b>${X(m.title)}</b>${m.artist ? '<br>' + X(m.artist) : ''}<br><small>${m.playing ? 'Playing' : 'Paused'}${m.length ? `, ${clock(m.position || 0)} of ${clock(m.length)}` : ''}</small></p>`;
// Messages from a phone of your own. Kept only while this window lives.
const texts = [];
const messages = () => texts.map(m => `<form class="err seen msg" data-msg="${m.key}" data-key="m-${m.key}"><p><b>${X(m.who)}</b> <small>${X(m.app)}, ${X(nameOf(m.to))}</small><br>${X(m.text)}</p><div class="row">${m.reply ? `<input id="r${m.key}" maxlength="1000" autocomplete="off" placeholder="${m.failed ? 'That did not go. Try again.' : 'Answer'}" ${m.sending ? 'disabled' : ''}><button class="b"><span>${m.sending ? 'Sending' : 'Send'}</span></button>` : ''}${btn('Close', 'unmsg:' + m.key)}</div></form>`).join('');
let textKey = 0;
function crossing() {
  const pcs = S.devices.filter(d => d.mine && d.kind !== 'phone'), c = S.cross;
  if (!c || !pcs.length) return '';
  const is = (id, side) => c.on && c.to === id && c.side === side;
  return `<h3>Cross to another PC</h3><p class="tip">Push the mouse off one side of this screen and it goes on on the other PC, keys too. ${X(c.back)} always brings them back. While this is on, Joy Portal watches all mouse movement and typing on this PC (a system-wide hook) so that it can pass them across. Nothing is kept.</p>${pcs.map(d => `<p><b>${X(d.name)}</b> sits</p><div class="row">${[['left', 'Left'], ['right', 'Right'], ['top', 'Above'], ['bottom', 'Below']].map(([s, n]) => btn(n, 'cross:' + s + ':' + d.id, { p: is(d.id, s) })).join('')}</div>`).join('')}<div class="row">${btn('Off', 'cross:off', { p: !c.on })}</div>`;
}
const P = {
  files() { const J = [...S.jobs.values()].reverse().slice(0, 12); return `${J.length ? J.map(jobRow).join('') : `<p>Nothing is moving. Drag files or folders onto a device.</p>`}${S.devices.some(d => d.state === 'online' && d.mine) ? `<h3>Take from</h3><div class="row">${S.devices.filter(d => d.state === 'online' && d.mine).map(d => btn(d.name, 'take:' + d.id, { i: iconOf(d.id) })).join('')}</div>` : ''}<p class="land">Files land in <button type="button" class="path" data-act="landed" title="Open this folder">${X(S.folder.replaceAll('/', '\\'))}</button></p>`; },
  dev() { const d = byId(S.sel); if (!d) return P.files(); return `<h2>${X(d.name)}</h2><p>${sayState(d)}${powerWord(d) ? `. ${powerWord(d)[0].toUpperCase() + powerWord(d).slice(1)}` : ''}</p><div class="row">${btn('Send files', 'send:' + d.id, { c: 'hot', i: 'file' })}${btn('Send a folder', 'sendf:' + d.id, { i: 'folder' })}${d.mine && d.state === 'online' && S.clips.length ? btn('Paste my copy there', 'paste:' + d.id, { i: 'clip' }) : ''}${d.state === 'online' && d.mine ? (S.far && d.kind !== 'phone' ? btn('Open its screen', 'far:' + d.id, { i: 'frame' }) : '') + btn('Take files', 'take:' + d.id) + btn('Its sound', 'music:' + d.id, { i: 'note' }) : ''}</div>${jobsOf(d.id).map(jobRow).join('')}${sw('This is my own device', 'mine:' + d.id, d.mine)}<p class="tip">Say yes on both devices, and they share what you copy and can control each other. Without it they can only send files.</p><div class="row">${S.sure === d.id ? btn('Yes, forget it', 'forget:' + d.id, { c: 'hot' }) + btn('Keep it', 'keep') : btn('Forget this device', 'sure:' + d.id)}</div>`; },
  read() { const r = S.reading, c = S.clips.find(c => c.id === r?.id); return `<div class="row">${btn('Back', 'panel:clips', { i: 'undo' })}${r?.parts ? btn('Use it', 'use:' + r.id, { c: 'hot', i: 'clip' }) : ''}</div>${!r?.parts ? '<p>Fetching…</p>' : `<div class="whole" style="${c ? shade(c) : ''}">${r.parts.slice(0, r.n).map((p, i) => `<span data-key="p${i}" data-keep>${X(p)}</span>`).join('')}</div>${r.n < r.parts.length ? `<div class="row">${btn(`Show more (${r.parts.slice(r.n).reduce((s, p) => s + p.length, 0).toLocaleString('en-US')} characters left)`, 'more')}</div>` : ''}`}`; },
  take() { const d = byId(S.sel); if (!d) return P.files(); const L = S.take[d.id]; return `<h2>From ${X(d.name)}</h2>${S.path ? `<div class="row">${btn('Back', 'up', { i: 'undo' })}<b class="where">${X(S.path)}</b></div>` : `<div class="row">${btn('New today', 'take:' + d.id, { p: !S.browse })}${btn('Its folders', 'browse:', { p: !!S.browse, i: 'folder' })}</div>`}<div class="shots">${!L ? '<p>Looking…</p>' : L.length ? L.map((f, i) => `<button type="button" class="shot" data-act="${f.dir ? 'browse:' + X(f.path) : 'fetch:' + i}"><span>${ic(f.dir ? 'folder' : /\.(png|jpe?g|webp|gif|heic)$/i.test(f.name) ? 'pic' : 'file', 28)}</span><b>${X(f.name)}</b><small>${f.dir ? 'Folder' : `${size(f.size)}${f.at ? ', ' + ago(f.at) : ''}`}</small></button>`).join('') : '<p>Nothing here that it lets you see.</p>'}</div><p class="tip">Press one to bring it here.</p>`; },
  clips() {
    const head = `<div class="ph"><h3>Omniclip</h3>${S.clips.length ? flip() : ''}</div>${S.binned ? `<div class="row">${btn('Undo delete', 'restore', { i: 'undo' })}</div>` : ''}`;
    if (!S.clips.length) return `${head}<p>Nothing copied yet. What you copy on any of your own devices shows up here.</p>`;
    if (C.clips === 'grid') return `${head}<div class="tiles">${S.clips.map((c, i) => `<div class="tile" data-key="${X(c.id)}" style="${shade(c)}"><button type="button" class="tm" data-act="use:${X(c.id)}" aria-label="Use ${X(words(c))}. On ${X(holds(c).map(nameOf).join(', '))}"><span class="sq ${i ? '' : 'top'} ${c.kind === 'picture' ? 'ispic' : ''}">${c.kind === 'picture' ? thumb(c) : c.kind === 'files' ? ic('file', 26) : clipText(c, 1)}<i class="dots">${holds(c).map(k => `<u style="--c:${colorOf(k)}"></u>`).join('')}</i></span><b>${i ? ago(c.at) : 'Pastes next'}</b></button>${readAll(c)}${clipTools(c)}</div>`).join('')}</div>`;
    return `${head}<div class="clips">${S.clips.map((c, i) => `<div class="clip ${i ? '' : 'top'} ${c.kind === 'picture' ? 'ispic' : ''}" data-key="${X(c.id)}" style="${shade(c)}"><div class="cc"><button type="button" class="cm" data-act="use:${X(c.id)}" aria-label="Use ${X(words(c))}"><span class="ci">${ic(clipIcon(c), 20)}</span><span class="ct">${c.kind === 'picture' ? thumb(c) : c.kind === 'files' ? `<b>${X(c.preview)}</b>` : clipText(c)}<small><u class="dot"></u>${i ? '' : 'Pastes next. '}${c.kind === 'picture' && c.width ? `${c.width} \u00d7 ${c.height}, ` : ''}${ago(c.at)}${holds(c).join() === 'here' ? ', only on this PC' : ''}</small></span></button>${readAll(c)}</div>${clipTools(c)}</div>`).join('')}</div>`;
  },
  sound() { const L = S.devices.filter(d => d.state === 'online' && d.mine), d = L.find(d => d.id === S.music) || L[0]; if (!d) return `<div class="ph"><h3>Sound</h3></div><p>When one of your own devices is linked, its music buttons and volume are here.</p>`; const v = S.vol[d.id]; return `<div class="ph"><h3>Sound on ${X(d.name)}</h3></div>${playing(S.now?.[d.id])}${L.length > 1 ? `<div class="row">${L.map(x => btn(x.name, 'music:' + x.id, { p: x === d, i: iconOf(x.id) })).join('')}</div>` : ''}<div class="row play">${btn('', `media:${d.id}:prev`, { i: 'undo', l: 'Back' })}${btn('Play or pause', `media:${d.id}:play`, { i: 'play', c: 'hot' })}${btn('', `media:${d.id}:next`, { i: 'redo', l: 'Next' })}${btn('Mute', `media:${d.id}:mute`)}</div><label class="vol">Volume<input type="range" min="0" max="100" value="${v ?? 50}" data-vol="${d.id}"></label>`; },
  set() { return `<div class="jb"><span class="big"></span><div><h2>Joybot</h2><p>Pick what to change.</p></div></div><h3>Color</h3><div class="sws">${Object.entries(COLORS).map(([k, c]) => `<button type="button" data-act="color:${k}" aria-pressed="${C.color === k}" aria-label="${k}" style="background:linear-gradient(120deg in oklch,${c})"></button>`).join('')}</div><h3 id="wl">Graffiti wall</h3><div class="slide"><span>Off</span><input type="range" min="0" max="100" value="${C.wall}" data-wall aria-labelledby="wl"><span>Strong</span></div><h3>How it opens</h3>${opens()}${crossing()}<h3>This PC</h3>${sw('Start with Windows', 'startup', S.startup)}${sw('Joybot talks when a link drops', 'bot', C.bot)}<h3>Folders your own devices may look at</h3><p class="tip">They can read them, not change them.</p>${S.shared.map((f, i) => `<div class="job">${ic('folder', 20)}<div>${f.fixed ? `<button type="button" class="path" data-act="where" title="Choose another folder">${X(f.path.replaceAll('/', '\\'))}</button><small>Where files arrive</small>` : `<b>${X(f.path.replaceAll('/', '\\'))}</b>`}</div>${f.fixed ? '' : btn('Stop sharing', 'unshare:' + i)}</div>`).join('')}<div class="row">${btn('Share another folder', 'share', { i: 'plus' })}</div>`; },
  pair() {
    const p = S.pair || {};
    if (p.step === 'number') return `<h2>Same number on ${X(p.name)}?</h2><p class="num">${X(p.number)}</p><div class="row">${p.said ? `<p>Waiting for ${X(p.name)} to say yes…</p>` : btn('Yes, the same', 'yes', { c: 'hot' }) + btn('No', 'no')}</div>`;
    if (p.step === 'done') return `<h2>Whose is ${X(p.name)}?</h2><div class="own">${btn('This is my own device', 'own:1', { c: 'hot' })}<p>Files, clipboard and control. Say yes on both devices.</p>${btn('Someone else’s', 'own:0')}<p>It may only send files. You can change this later.</p></div>`;
    return `<h2>Add a device</h2><div class="pair"><span class="qr">${p.qr ? `<img src="${X(p.qr)}" alt="Code to scan with the other device">` : 'Making the code…'}</span><div><p>Open Joy Portal on the other device, choose Add a device, and point it here.</p><p class="tip">No camera? Paste one device’s ticket into the other.</p>${p.ticket ? btn(p.copied ? 'Ticket copied' : 'Copy my ticket', 'ticket') : ''}<form id="join"><label for="other">The other device’s ticket</label><div class="row"><input id="other" autocomplete="off" spellcheck="false" placeholder="Paste it here"><button class="b"><span>Join</span></button></div></form></div></div><div class="row">${btn('Close', 'unpair')}</div>`;
  },
};
function view() {
  if (S.failed) return `<div class="wall"></div><header><h1>Joy Portal</h1></header><div class="first"><h2>Joy Portal could not start</h2><p>${X(S.failed)}</p><p>Close it from the clock and open it again. Nothing can be sent until it starts.</p></div>`;
  const first = S.ready && !S.devices.length && !S.pair && S.panel !== 'set';
  return `<div class="wall"></div><svg class="wires" data-key="wires" data-keep aria-hidden="true"></svg><header><h1>Joy Portal</h1><button type="button" class="addb" data-act="add">${ic('plus', 22)}<span>Add</span></button><button type="button" class="orb" data-act="panel:set" aria-label="Joybot, settings"><span></span></button></header>${S.error ? `<p class="err" role="alert" data-key="err">${X(S.error)}</p>` : ''}
  ${S.netNote ? `<p class="err seen" role="status" data-key="net">Windows may ask whether Joy Portal may use your network. Choose Allow, so that your own devices can find this computer directly. ${btn('OK', 'netok')}</p>` : ''}
  ${messages()}
  ${S.visited ? `<p class="err seen" role="status" data-key="visit">${ic('frame', 18)} ${X(S.visited.name)} has your mouse. ${btn('Stop', 'endvisit', { c: 'hot' })}</p>` : ''}
  ${S.watched ? `<p class="err seen" role="status" data-key="seen">${ic('frame', 18)} ${X(S.watched.name)} is using this screen${S.watched.hidden ? ', and it is hidden from the room' : ''}. ${btn('Stop', 'stopwatch:' + S.watched.from, { c: 'hot' })}</p>` : ''}
  ${first ? `<div class="first" data-key="first"><h2>Bring in your first device</h2><p>A phone, a tablet or another PC. It takes a minute.</p>${btn('Add a device', 'add', { c: 'hot', i: 'plus' })}</div>` : `${S.devices.length ? stand() : ''}<main class="panel p-${S.pair ? 'pair' : S.panel} ${!S.pair && S.panel === 'clips' && C.clips === 'list' && S.clips.length ? 'lanes' : ''}" style="--n:${lanes().length}" data-key="p-${S.pair ? 'pair' : S.panel}">${S.pair ? P.pair() : (P[S.panel] || P.files)()}</main>`}${tabs()}<div id="gag" data-key="gag" data-keep></div>`;
}

// ---------- doing things
// A long text is shown a part at a time, so that the page never stands still.
const PART = 12000;
function wholeText(id, text) {
  if (S.reading?.id !== id) return;
  const parts = [];
  for (let i = 0; i < text.length;) { let end = Math.min(text.length, i + PART); const nl = text.lastIndexOf('\n', end); if (end < text.length && nl > i + PART / 2) end = nl + 1; else if (/[\ud800-\udbff]/.test(text[end - 1])) end += 1; parts.push(text.slice(i, end)); i = end; }
  Object.assign(S.reading, { parts: parts.length ? parts : [''], n: 1 }); draw();
}
document.addEventListener('scroll', e => { const p = e.target, r = S.reading; if (S.panel === 'read' && r?.parts && r.n < r.parts.length && p.classList?.contains('panel') && p.scrollTop + p.clientHeight > p.scrollHeight - 600) { r.n += 1; draw(); } }, true);
const track = (p, more, name = 'Files') => p.then(d => { if (d?.job === undefined) return; S.jobs.set(d.job, { job: d.job, name, done: 0, total: 0, state: 'waiting', dir: more.from ? 'in' : 'out', beat: 0, ...S.jobs.get(d.job), ...more }); S.panel = 'files'; draw(); }).catch(e => showError(e.message));
async function look(id, path) { S.sel = id; S.panel = 'take'; S.browse = path !== undefined; S.path = path || ''; delete S.take[id]; draw(); const r = await run(S.browse ? 'browse' : 'just_now', S.browse ? { to: id, path } : { to: id }); if (!r) { S.take[id] = []; return draw(); } const L = S.browse ? r.items : r; if (S.browse ? !r.pending : L.length) { S.take[id] = L; draw(); } else setTimeout(() => { if (!S.take[id]) { S.take[id] = []; draw(); } }, 6000); }
let binT;
const act = {
  panel(k) { S.panel = k; S.pair && act.unpair(); S.sure = ''; if (k === 'set') run('shared').then(l => { if (Array.isArray(l)) { S.shared = l; draw(); } }); },
  dev(id) { S.sel = id; S.panel = 'dev'; S.sure = ''; if (S.pair) act.unpair(); },
  send(id) { track(cmd('pick_send', { to: id, folder: false }), { to: id }); }, sendf(id) { track(cmd('pick_send', { to: id, folder: true }), { to: id }); },
  take: id => look(id), browse: p => look(S.sel, p), up: () => look(S.sel, S.path.includes('/') ? S.path.replace(/\/[^/]*$/, '') : ''),
  fetch(i) { const f = S.take[S.sel]?.[i]; if (f) track(cmd('fetch', { from: S.sel, paths: [f.path] }), { from: S.sel, name: f.name }); },
  cancel(j) { const v = [...S.jobs.values()].find(v => String(v.job) === j); if (v) { v.gone = true; run('cancel', { job: v.job }); } },
  folder(j) { const v = [...S.jobs.values()].find(v => String(v.job) === j); if (v) run('open_folder', { name: v.name }); },
  landed: () => run('open_folder', { name: '' }),
  where: () => run('pick_folder').then(d => { if (d?.path) { S.folder = d.path; draw(); run('shared').then(l => { if (Array.isArray(l)) { S.shared = l; draw(); } }); } }),
  mine(id) { const d = byId(id); run('set_mine', { id, mine: !d.mine }).then(refresh); },
  sure(id) { S.sure = id; }, keep() { S.sure = ''; }, forget(id) { S.sure = ''; S.panel = 'files'; run('forget', { id }).then(refresh); },
  use: id => run('clip_use', { id }), pin(id) { const c = S.clips.find(c => c.id === id); run('clip_pin', { id, pinned: !c.pinned }); }, bin(id) { run('clip_delete', { id }); S.binned = id; clearTimeout(binT); binT = setTimeout(() => { S.binned = ''; draw(); }, 8000); }, restore() { run('clip_restore', { id: S.binned }); S.binned = ''; },
  paste(id) { run('clip_use', { id: S.clips[0].id, to: id }).then(d => { if (d) showError('It is on the clipboard of ' + nameOf(id) + '.'); }); },
  flip() { C.clips = C.clips === 'grid' ? 'list' : 'grid'; keep(); }, color(k) { C.color = k; keep(); }, bot() { C.bot = !C.bot; keep(); },
  music(id) { S.music = id; S.panel = 'sound'; run('media', { to: id }).then(m => { if (m?.volume != null) { S.vol[id] = m.volume; draw(); } }); }, media(id, k) { run('media', { to: id, do: k }); },
  startup: () => run('startup', { on: !S.startup }).then(d => { if (d) { S.startup = d.on; draw(); } }),
  share: () => run('pick_share').then(l => { if (Array.isArray(l)) { S.shared = l; draw(); } }), unshare(i) { run('share_remove', { path: S.shared[i].path }).then(l => { if (Array.isArray(l)) { S.shared = l; draw(); } }); },
  add() { S.pair = { step: 'code' }; run('pair_open').then(d => { if (!S.pair || S.pair.step !== 'code') return; if (!d) { S.pair = null; return draw(); } S.pair.ticket = d.ticket; S.pair.qr = d.qr.startsWith('data:image/') ? d.qr : d.qr.includes('<svg') ? 'data:image/svg+xml,' + encodeURIComponent(d.qr) : ''; draw(); }); },
  ticket() { const t = document.createElement('textarea'); t.value = S.pair.ticket; document.body.append(t); t.select(); document.execCommand('copy'); t.remove(); S.pair.copied = 1; },
  yes() { S.pair.said = 1; run('pair_answer', { yes: true }).then(r => { if (r === null) { S.pair = null; draw(); } }); }, no() { S.pair = null; run('pair_answer', { yes: false }); },
  unpair() { const p = S.pair; S.pair = null; if (p && p.step !== 'done') run('pair_close'); }, own(v) { const id = S.pair.id; S.pair = null; run('set_mine', { id, mine: v === '1' }).then(refresh); S.sel = id; S.panel = 'dev'; },
  far: id => run('far_open', { to: id }),
  open: v => strip({ on: v === 'edge', halo: v === 'halo' }), side: v => strip({ side: v }), screen: v => strip({ screen: v }),
  unmsg(k) { const i = texts.findIndex(m => m.key === +k); if (i >= 0) texts.splice(i, 1); },
  endvisit() { run('hop_end'); },
  cross(v) { const [side, to] = v.split(':'); run('cross_config', side === 'off' ? { on: false } : { on: true, to, side }).then(d => { if (d) { S.cross = d; if (to) run('screens', { to }); draw(); } }); },
  stopwatch(id) { run('watch_end', { from: id }); },
  read(id) { S.reading = { id }; S.panel = 'read'; run('clip_text', { id }).then(d => { if (d?.text !== undefined) wholeText(id, d.text); }); },
  more() { S.reading && (S.reading.n += 1); },
  netok() { S.netNote = false; run('firewall_noted'); },
  hush() { if (S.gag) S.gag.hush = 1; },
};
document.addEventListener('click', e => { const b = e.target.closest('[data-act]'); if (!b) return; const s = b.dataset.act, i = s.indexOf(':'), k = i < 0 ? s : s.slice(0, i), a = i < 0 ? '' : s.slice(i + 1); k === 'media' ? act.media(...a.split(':')) : act[k](a); draw(); });
document.addEventListener('submit', e => { e.preventDefault(); const k = e.target.dataset.msg; if (k) { const m = texts.find(m => m.key === +k), box = $('input', e.target); if (m && box.value.trim()) { m.sending = true; m.failed = false; run('text_reply', { to: m.to, id: m.id, text: box.value }).then(r => { if (!r) { m.sending = false; draw(); } }); box.value = ''; draw(); } return; } if (e.target.id === 'join') run('pair_join', { ticket: $('#other').value.trim() }); });
document.addEventListener('input', e => { if ('wall' in e.target.dataset) { C.wall = +e.target.value; document.documentElement.style.setProperty('--wall', wallShade(C.wall)); keep(); } });
document.addEventListener('change', e => { const id = e.target.dataset.vol; if (id) { S.vol[id] = +e.target.value; run('media', { to: id, volume: +e.target.value }); } });
addEventListener('resize', draw);
// A received file can be pulled out into any folder or program.
let pull = null;
const received = row => [...S.jobs.values()].find(j => row && row.dataset.key === 'j' + j.job && j.dir === 'in' && j.state === 'done');
document.addEventListener('mousedown', e => { const j = e.button === 0 && !e.target.closest('button') && received(e.target.closest('.job')); pull = j ? { j, x: e.clientX, y: e.clientY } : null; });
document.addEventListener('mousemove', e => { if (!pull || !(e.buttons & 1) || Math.hypot(e.clientX - pull.x, e.clientY - pull.y) < 6) return; const { j } = pull; pull = null; run('drag_out', { name: j.name }); });

// ---------- files dragged in. The program tells us the real paths and where the pointer is.
let dragPaths = [];
const under = (x, y) => { const z = devicePixelRatio || 1; const e = document.elementFromPoint(x / z, y / z)?.closest('.dev'); return e && byId(e.dataset.id) ? e : null; };
const light = e => { for (const t of $$('.dev')) t.classList.toggle('over', t === e); };
window.__portalDrag = ({ type, x, y, paths }) => {
  if (paths) dragPaths = paths;
  if (type === 'leave') { dragPaths = []; S.drag = false; light(null); return draw(); }
  if (!S.drag && type !== 'drop') { S.drag = true; draw(); }
  const e = under(x, y);
  if (type !== 'drop') return light(e);
  light(null); S.drag = false;
  if (e && dragPaths.length) { const n = dragPaths.length > 1 ? `${dragPaths.length} files` : dragPaths[0].split(/[\\/]/).pop(); track(cmd('send_files', { to: e.dataset.id, paths: dragPaths }), { to: e.dataset.id }, n); }
  else if (dragPaths.length) showError('Let go on top of a device to send it there.');
  dragPaths = []; draw();
};
window.__portalHidden = () => { if (S.pair) { S.pair = null; draw(); } };

// ---------- what the program tells us
const lostT = new Map();
function devicesCame(list) {
  if (!Array.isArray(list)) return;
  for (const d of list) { const was = byId(d.id); if (!was || was.state === d.state) continue; if (was.state === 'online' && d.state === 'offline') { clearTimeout(lostT.get(d.id)); lostT.set(d.id, setTimeout(() => { lostT.delete(d.id); if (byId(d.id)?.state === 'offline') { S.gag = gagOf('down', d.id); } }, 1500)); } else if (d.state === 'online') { if (lostT.has(d.id)) { clearTimeout(lostT.get(d.id)); lostT.delete(d.id); } else if (S.gag?.who === d.id || jobsOf(d.id).length) S.gag = gagOf('up', d.id); } }
  S.devices = list; S.ready = true; loadMe(); loadWall('here'); for (const d of list) if (d.mine && d.state === 'online') { loadWall(d.id); if (d.kind === 'phone') cmd('texts', { to: d.id }).catch(() => {}); } if (S.panel === 'dev' && !byId(S.sel)) S.panel = 'files'; draw();
}
const refresh = () => run('devices').then(devicesCame);
const loadMe = () => cmd('status').then(s => { if (s?.color && JSON.stringify([s.color, s.power]) !== JSON.stringify([S.me, S.mePower])) { S.me = s.color; S.mePower = s.power; draw(); } }).catch(() => {});
const loadClips = l => (Array.isArray(l) ? Promise.resolve(l) : run('clips')).then(l => { if (Array.isArray(l)) { S.clips = l; draw(); } });
const on = {
  devices: devicesCame, clips: loadClips,
  desk(d) { S.desk = d; draw(); },
  show({ panel, id }) { if (panel === 'add') act.add(); else if (panel === 'dev' && byId(id)) act.dev(id); else if (panel) act.panel(panel); draw(); },
  job(j) { const o = S.jobs.get(j.job) || { beat: 0 }, moved = j.done > (o.done || 0) || j.state === 'moving' && !o.beat; S.jobs.set(j.job, { ...o, ...j, name: o.from && o.name || j.name, beat: moved ? performance.now() : o.beat, end: live(j) ? 0 : o.end || performance.now() }); if (o.state === j.state) { for (const e of $$('[data-jp]')) if (e.dataset.jp === String(j.job)) e.textContent = pct(j); for (const e of $$('[data-jl]')) if (e.dataset.jl === String(j.job)) e.style.setProperty('--p', part(j)); const k = o.to || o.from, e = k && $(`.dev[data-id="${k}"]`); if (e) { e.style.setProperty('--p', part(j)); const i = $('[data-pct]', e); if (i) i.textContent = pct(j); else draw(); } } else draw(); },
  pair_number({ number, name }) { S.pair = { step: 'number', number, name }; draw(); },
  async paired({ id }) { await refresh(); S.pair = { step: 'done', id, name: byId(id)?.name || 'The new device' }; draw(); },
  just_now({ to, items }) { if (S.sel === to && !S.browse) { S.take[to] = items; draw(); } }, browse({ to, path, items }) { if (S.sel === to && S.browse && path === S.path) { S.take[to] = items; draw(); } },
  clip_text({ id, text }) { wholeText(id, text); },
  clip_picture({ id, jpeg }) { S.thumbs[id] = jpeg; draw(); },
  wallpaper({ to, jpeg }) { walls[to] = jpeg; draw(); },
  media(m) { (S.now ||= {})[m.to] = m; if (m.volume != null) S.vol[m.to] = m.volume; draw(); },
  text(m) { const i = texts.findIndex(o => o.to === m.to && o.id === m.id); if (i >= 0) texts.splice(i, 1); texts.unshift({ ...m, key: ++textKey }); texts.length = Math.min(texts.length, 5); draw(); },
  text_replied({ to, id, ok }) { const i = texts.findIndex(m => m.to === to && m.id === id); if (i < 0) return; if (ok) texts.splice(i, 1); else { texts[i].sending = false; texts[i].failed = true; } draw(); },
  visited(m) { S.visited = m.on ? m : null; draw(); },
  watched(m) { S.watched = m.on ? m : null; draw(); },
  error({ text }) { showError(text); if (S.pair?.said) { S.pair = null; } },
};

// ---------- lines. A line runs from where a thing is to where it goes, filled as far as it has got. Pulses mean bytes are really moving.
const ruler = document.createElementNS(NS, 'path'), f1 = v => v.toFixed(1);
const poly = (p, r = 6) => { let d = `M${p[0].map(f1)}`; for (let i = 1; i < p.length; i++) { const a = p[i - 1], b = p[i], c = p[i + 1]; if (!c) { d += `L${b.map(f1)}`; break; } const l1 = Math.hypot(b[0] - a[0], b[1] - a[1]) || 1, l2 = Math.hypot(c[0] - b[0], c[1] - b[1]) || 1, q = Math.min(r, l1 / 2, l2 / 2); d += `L${f1(b[0] - (b[0] - a[0]) * q / l1)} ${f1(b[1] - (b[1] - a[1]) * q / l1)}Q${b.map(f1)} ${f1(b[0] + (c[0] - b[0]) * q / l2)} ${f1(b[1] + (c[1] - b[1]) * q / l2)}`; } return d; };
function flow(d, p, c, st, now, o, n) { ruler.setAttribute('d', d); const L = ruler.getTotalLength(), at = l => ruler.getPointAtLength(clamp(l, 0, L)), h = at(L * p), go = st === 'moving', bad = st === 'failed', held = st === 'waiting'; let s = `<g opacity="${f1(o)}"><path d="${d}" class="rest"/><path d="${d}" class="gone ${held ? 'held' : ''}" style="stroke:${bad ? '#ff6a8a' : c}" stroke-dasharray="${f1(L * p)} ${f1(L + 9)}"/>`; if (go && !calm) { const gap = n > 1 ? 16 : 30, end = L * p; for (let l = (now / 14) % gap; l < end - 7; l += gap) { const q = at(l), k = Math.min(1, l / 14, (end - l) / 14); s += `<circle cx="${f1(q.x)}" cy="${f1(q.y)}" r="${f1(1.5 + k * 1.5)}" fill="#fff" opacity="${f1(.25 + k * .7)}"/>`; } } if (st === 'done') return s + '</g>'; s += `<circle cx="${f1(h.x)}" cy="${f1(h.y)}" r="7.5" fill="${bad ? '#ff6a8a' : held ? '#cfcbe4' : 'var(--p0)'}"/>`; s += n > 1 ? `<text x="${f1(h.x)}" y="${f1(h.y + 3.8)}">${n}</text>` : `<g transform="translate(${f1(h.x)} ${f1(h.y)})" fill="#14111f">${bad ? '<path d="M-1-4.5h2v5h-2zM-1 2h2v2h-2z"/>' : held ? '<path d="M-3-3.5h2v7h-2zM1-3.5h2v7h-2z"/>' : '<path d="M-2.800-4h3.600l2.200 2.200V4h-5.800z"/>'}</g>`; return s + '</g>'; }
function wires(now) {
  const g = $('svg.wires'); if (!g) return; let s = ''; const R = e => { const r = e.getBoundingClientRect(); return { l: r.left, t: r.top, r: r.right, b: r.bottom, x: r.left + r.width / 2, y: r.top + r.height / 2, w: r.width }; }, pic = k => { const e = $(`.dev[data-id="${k}"] .pic`); return e && R(e); };
  if (!S.drag) { const roads = new Map(); for (const j of S.jobs.values()) { const k = j.to || j.from; if (!k || !byId(k) || !(live(j) || j.end && now - j.end < 900)) continue; const id = (j.from ? '<' : '>') + k; roads.set(id, [...roads.get(id) || [], j]); }
    [...roads.values()].forEach((v, i) => { const run = v.filter(live), L = run.length ? run : v, j = L.find(flying) || L[0], a = pic(j.from || 'here'), b = pic(j.to || 'here'); if (!a || !b) return; const y = Math.max(58, Math.min(a.t, b.t) - 14 - i * 10 - Math.min(50, Math.abs(a.x - b.x) * .16)), st = live(j) ? flying(j) ? 'moving' : 'waiting' : j.state; s += flow(`M${f1(a.x)} ${f1(a.t - 4)}C${f1(a.x)} ${f1(y)} ${f1(b.x)} ${f1(y)} ${f1(b.x)} ${f1(b.t - 4)}`, L.reduce((s, j) => s + part(j), 0) / L.length, colorOf(j.to || j.from), st, now, j.end ? clamp(1 - (now - j.end) / 900) : 1, L.length); }); }
  const pan = $('.panel.lanes'); if (pan && !S.drag) { const q = R(pan), G = 6, gap = lanes().length > 6 ? 8 : 12, U = lanes().map(k => ({ k, p: $(`.dev[data-id="${k}"]`) })).filter(u => u.p).map(u => ({ k: u.k, p: R(u.p) })).sort((a, b) => a.p.x - b.p.x), n = U.length;
    U.forEach((u, i) => { const x = q.l + 12 + i * gap, c = colorOf(u.k), ys = S.clips.filter(v => holds(v).includes(u.k)).map(v => { const e = $(`.clip[data-key="${CSS.escape(v.id)}"]`, pan); return e && R(e).y; }).filter(y => y && y > q.t + 6 && y < q.b - 4); if (!ys.length) return; const by = q.t - (n - i) * G + 1, last = ys[ys.length - 1]; s += `<path class="lane" style="stroke:${c}" d="${poly([[u.p.x, u.p.b + 1], [u.p.x, by], [x, by], [x, last]])}"/>` + ys.map(y => `<circle class="held1" cx="${f1(x)}" cy="${f1(y)}" r="3.8" style="stroke:${c}"/>`).join(''); }); }
  if (g._s !== s) { g.innerHTML = s; g._s = s; }
}

// ---------- Joybot, when a link drops and when it comes back. A blink under 1.5 seconds never shows him.
const DOWN=`oops|We’re experiencing technical difficulties.
err|Oh, bother.
err|Fiddlesticks.
join|I’m giving her all I’ve got, Captain!
join|Come on, baby. Hold it together now.
join|Please stand by. Closer. I need a hand.
huh|It was like that when I got here.
join|Righty tighty, lefty... oh no.
oops|Nobody panic. I am panicking.
huh|Who unplugged the sky?
join|This bit goes here. No. Here.
join|Why are there two left ends?
oops|Turn me off and on again? Please don’t.
err|Crumbs.
err|Well, that’s not ideal.
join|Hold still, you wiggly little thing.
join|I had it. I had it!
huh|Somebody tripped over the internet.
err|Good gravy.
err|I’ve seen worse. Not today, but I have.
join|That is a lot of sparks.
join|One more twist should... nope.
huh|Where did everybody go?
join|Hang on. My other hand is busy too.`.split('\n').map(l=>l.split('|')),
UP=`We’re back!
Huzzah!
It lives!
Ta-da!
Told you I had it.
And we’re live!
Boom. Connected.
Good as new. Mostly.
Nobody touch anything.
Did you miss me?
She’s holding, Captain!
Look, Ma, no sparks!
That’s my baby.
Victory dance!
We have liftoff!
Hello again, world!
Fixed it with love. And tape.
Who’s a good little wire?
Back in business!
Snug as a bug.
High five! Anyone?
Hip hip, hooray!
Easy peasy. Ignore the smoke.
The band is back together!`.split('\n').map(l=>['yay',l]);

const bag = {}; const pick = k => { const L = k === 'down' ? DOWN : UP; if (!bag[k]?.length) { bag[k] = [...L].sort(() => Math.random() - .5); if (k === 'down' && !bag.said) { bag.said = 1; bag[k] = [...bag[k].filter(l => l !== DOWN[0]), DOWN[0]]; } } return bag[k].pop(); };
const gagOf = (m, who) => C.bot ? { m, who, t: performance.now(), qt: performance.now(), q: pick(m), n: 0 } : null;
const ACT = { join: ['join', [1, 1, 2, 2, 2, 1, 2, 2, 2, 4, 4, 2, 3, 3, 1, 1]], err: ['err', [3, 3, 4, 4, 4, 5, 5, 4, 6, 6]], oops: ['oops', [4, 5, 6, 7, 8, 9, 8, 7]], huh: ['huh', [2, 3, 4, 5, 6, 7]], yay: ['yay', [2, 3, 4, 5, 6, 7, 8, 9]], spin: ['spin', [1, 2, 3, 4, 5, 6, 7, 8, 9]] };
function gag(n) {
  const e = $('#gag'), g = S.gag; if (!e) return; const d = g && byId(g.who), work = d && jobsOf(g.who)[0];
  // With a file under way he stays until the link is back. Without one he says his line and goes.
  if (!g || !d || g.hush || S.drag || g.m === 'up' && n - g.t > 3400 || g.m === 'down' && !work && !S.stay && n - g.t > 7000) { if (g && g.m === 'up' || g && !d) S.gag = null; if (e.className) { e.className = ''; e.innerHTML = ''; } return; }
  if (g.m === 'down' && n - g.qt > 3400) { g.q = pick('down'); g.qt = n; g.n++; }
  const up = g.m === 'up', p = up ? Math.floor((n - g.t) / 900) % 3 === 1 ? 'spin' : 'yay' : g.q[0], [f, F] = ACT[p], i = calm ? F[F.length >> 1] : F[Math.floor((n - g.t) / (p === 'spin' ? 90 : 125)) % F.length];
  if (!e.firstChild) e.innerHTML = `<div class="gs" data-act="hush"><div class="gr"><i class="ge gl">${ic('laptop', 22)}</i><svg class="gw gl" viewBox="0 0 100 60" preserveAspectRatio="none"><path d="M0 30C40 30 50 48 100 33"/></svg><div class="gb"><span></span></div><svg class="gw gr2" viewBox="0 0 100 60" preserveAspectRatio="none"><path d="M100 30C60 30 50 48 0 33"/></svg><i class="ge gr2">${ic(iconOf(g.who), 22)}</i></div><p class="gq" role="status"></p><small></small></div>`;
  e.className = `on ${up ? 'up' : ''}`; e.style.setProperty('--c', colorOf(g.who)); const s = $('.gb span', e); s.className = 'bs-' + f; s.style.backgroundPosition = `${i % 8 / 7 * 100}% ${(i >> 3) * 100}%`; $('.gb', e).className = 'gb ' + p;
  const q = $('.gq', e); if (q.textContent !== g.q[1]) q.textContent = g.q[1]; const t = up ? `${d.name} is connected.` : `${d.name} dropped off. ${work ? `${pct(work)} of your file is safe.` : 'Nothing is lost.'} Trying again by itself.`, m = $('small', e); if (m.textContent !== t) m.textContent = t;
}
/*GAG END*/
let beat = 0; (function tick() { const n = performance.now(); if (!document.hidden) { wires(n); gag(n); if (n - beat > 1500) { beat = n; if ([...S.jobs.values()].some(live)) draw(); } } !document.hidden && (S.gag || [...S.jobs.values()].some(j => live(j) || j.end && n - j.end < 900)) ? requestAnimationFrame(tick) : setTimeout(tick, 200); })();

drawNow();
run('status').then(s => {
  if (s?.failed) { S.failed = s.failed; return draw(); }
  s?.errors?.forEach(showError); S.far = !!s?.far; // true once the program can open the far screen's window
  refresh().then(() => loadClips());
  run('receive_folder').then(d => { if (d?.path) { S.folder = d.path; draw(); } });
  run('desk').then(d => { if (d) { S.desk = d; draw(); } });
  run('cross_config').then(d => { if (d) { S.cross = d; draw(); if (d.on) run('screens', { to: d.to }); } });
  run('firewall_note').then(d => { if (d?.show) { S.netNote = true; draw(); } });
  run('startup').then(d => { if (d) { S.startup = d.on; draw(); } });
});
