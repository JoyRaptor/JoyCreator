'use strict';
// The real Joy Portal window, Shelf. It shows only what the engine says; nothing here is pretend.
const IC = {"laptop": "<rect x=\"4.500\" y=\"4.800\" width=\"15\" height=\"10.700\" rx=\"2.600\"/><rect x=\"1.800\" y=\"17.300\" width=\"20.400\" height=\"2.300\" rx=\"1.150\"/>", "phone": "<rect x=\"6.800\" y=\"1.800\" width=\"10.400\" height=\"20.400\" rx=\"3\"/><rect class=\"k\" x=\"10.300\" y=\"18.900\" width=\"3.400\" height=\"1.200\" rx=\".6\"/>", "folder": "<path d=\"M2.800 7.600A2.600 2.600 0 0 1 5.400 5h3.500c.7 0 1.400.3 1.900.8l1.500 1.500h6.300a2.600 2.600 0 0 1 2.600 2.600v7a2.600 2.600 0 0 1-2.600 2.600H5.400a2.600 2.600 0 0 1-2.600-2.600z\"/>", "clip": "<rect x=\"8.600\" y=\"8.600\" width=\"12.600\" height=\"12.600\" rx=\"3.800\"/><path class=\"s\" d=\"M15.600 5.700a2.900 2.900 0 0 0-2.800-2.200H6.400a2.900 2.900 0 0 0-2.900 2.900v6.400a2.900 2.900 0 0 0 2.200 2.800\"/>", "note": "<circle cx=\"7.300\" cy=\"17.500\" r=\"3.300\"/><circle cx=\"17.300\" cy=\"15.300\" r=\"3.300\"/><path class=\"s\" d=\"M9.700 17.500V6.700l9.900-2.300v10.900\"/>", "undo": "<path class=\"s\" d=\"M8.200 4.500 3.800 9l4.400 4.500M4.300 9h9.400a5.700 5.700 0 0 1 0 11.400H9.500\"/>", "redo": "<path class=\"s\" d=\"M15.800 4.500 20.200 9l-4.400 4.500M19.700 9h-9.400a5.700 5.700 0 0 0 0 11.400h4.200\"/>", "frame": "<path class=\"s\" d=\"M3.800 8.800V6.200a2.400 2.400 0 0 1 2.400-2.400h2.600M15.200 3.800h2.600a2.400 2.400 0 0 1 2.400 2.400v2.600M20.200 15.200v2.600a2.400 2.400 0 0 1-2.400 2.400h-2.600M8.800 20.200H6.200a2.400 2.400 0 0 1-2.400-2.400v-2.600\"/><circle cx=\"12\" cy=\"12\" r=\"2.600\"/>", "cube": "<path class=\"s\" d=\"M12 2.800 20 7.400v9.200l-8 4.600-8-4.600V7.400zM4.300 7.600 12 12l7.700-4.400M12 12v9\"/>", "link": "<path class=\"s\" d=\"M10 14a4.100 4.100 0 0 0 5.800 0l3.300-3.300a4.100 4.100 0 0 0-5.800-5.800L12 6.200M14 10a4.100 4.100 0 0 0-5.800 0l-3.300 3.300a4.100 4.100 0 0 0 5.800 5.800l1.300-1.300\"/>", "text": "<path class=\"s\" d=\"M4.800 6.500V5h14.400v1.500M12 5v14M9.200 19h5.600\"/>", "file": "<path d=\"M6.600 2.200h6.900L19.600 8.300v10.900a2.600 2.600 0 0 1-2.600 2.600H6.600A2.600 2.600 0 0 1 4 19.200V4.800a2.600 2.600 0 0 1 2.600-2.600z\"/><path class=\"ks\" d=\"M8 13h7.500M8 16.500h5\"/>", "pin": "<path d=\"M8.500 3h7v1.800l-1.300 1V11l3.300 3v1.800h-4.700V21l-.8 1-.8-1v-5.200H6.500V14l3.300-3V5.800l-1.300-1z\"/>", "moon": "<path d=\"M20.800 14.400A9 9 0 1 1 9.600 3.200a7.200 7.200 0 0 0 11.200 11.200z\"/>", "play": "<path d=\"M7 4.500v15a1.300 1.300 0 0 0 2 1.100l11.500-7.500a1.300 1.300 0 0 0 0-2.200L9 3.400a1.300 1.300 0 0 0-2 1.100z\"/>", "down": "<path class=\"s\" d=\"m6 9.500 6 6 6-6\"/>", "drop": "<path d=\"M12 2.200s7 7.100 7 12a7 7 0 0 1-14 0c0-4.900 7-12 7-12z\"/>", "pic": "<path fill-rule=\"evenodd\" d=\"M5 3.500h14A2.500 2.500 0 0 1 21.500 6v12a2.500 2.500 0 0 1-2.500 2.500H5A2.500 2.500 0 0 1 2.500 18V6A2.500 2.500 0 0 1 5 3.500zM5.500 17.500h13l-4.200-6-3.300 4.300-2-2.300z\"/>", "plus": "<path class=\"s\" d=\"M12 5v14M5 12h14\"/>", "grid": "<rect x=\"4\" y=\"4\" width=\"7\" height=\"7\" rx=\"1.500\"/><rect x=\"13\" y=\"4\" width=\"7\" height=\"7\" rx=\"1.500\"/><rect x=\"4\" y=\"13\" width=\"7\" height=\"7\" rx=\"1.500\"/><rect x=\"13\" y=\"13\" width=\"7\" height=\"7\" rx=\"1.500\"/>", "rows": "<rect x=\"4\" y=\"5\" width=\"16\" height=\"3\" rx=\"1.500\"/><rect x=\"4\" y=\"10.500\" width=\"16\" height=\"3\" rx=\"1.500\"/><rect x=\"4\" y=\"16\" width=\"16\" height=\"3\" rx=\"1.500\"/>", "bin": "<path d=\"M9 3h6l.8 1.800H20v2H4v-2h4.200zM5.500 8.300h13l-1 12.200h-11z\"/>", "eye": "<path d=\"M12 5C6.800 5 3 9 1.700 12 3 15 6.800 19 12 19s9-4 10.300-7C21 9 17.200 5 12 5z\"/><circle class=\"k\" cx=\"12\" cy=\"12\" r=\"3.400\"/>", "prev": "<path d=\"M19 5v14l-9.5-7z\"/><rect x=\"5\" y=\"5\" width=\"2.6\" height=\"14\" rx=\"1\"/>", "next": "<path d=\"M5 5v14l9.5-7z\"/><rect x=\"16.4\" y=\"5\" width=\"2.6\" height=\"14\" rx=\"1\"/>", "playpause": "<path d=\"M3.500 5.500v13l9-6.500z\"/><rect x=\"14\" y=\"5.500\" width=\"2.600\" height=\"13\" rx=\"1\"/><rect x=\"18.400\" y=\"5.500\" width=\"2.600\" height=\"13\" rx=\"1\"/>", "get": "<path class=\"s\" d=\"M12 4v11M7 10.500l5 5 5-5M5 19.500h14\"/>", "close": "<path class=\"s\" d=\"m6 6 12 12M18 6 6 18\"/>", "back": "<path class=\"s\" d=\"m14.500 5-7 7 7 7\"/>", "send": "<path class=\"s\" d=\"M12 20.500V4.500M5.500 11 12 4.500l6.500 6.500\"/>", "more": "<circle cx=\"5\" cy=\"12\" r=\"2.200\"/><circle cx=\"12\" cy=\"12\" r=\"2.200\"/><circle cx=\"19\" cy=\"12\" r=\"2.200\"/>", "mute": "<path d=\"M3 9.200h3.600L12 4.800v14.400l-5.400-4.400H3z\"/><path class=\"s\" d=\"m15.500 9.500 5 5M20.500 9.500l-5 5\"/>"};
IC.gear = '<path class="s" d="M12 8.700a3.300 3.300 0 1 0 0 6.600 3.300 3.300 0 0 0 0-6.600zM12 2.800v2.500M12 18.700v2.500M2.800 12h2.500M18.700 12h2.500M5.500 5.500l1.800 1.800M16.700 16.700l1.800 1.800M5.500 18.500l1.800-1.800M16.700 7.300l1.800-1.800"/>';
IC.pad = '<path d="M7.500 6.500h9a5.700 5.700 0 0 1 5.600 4.900l.7 4.300a2.700 2.700 0 0 1-4.700 2.200L16 15.500H8l-2.100 2.400a2.700 2.700 0 0 1-4.700-2.200l.7-4.300a5.700 5.700 0 0 1 5.600-4.900z"/><path class="ks" d="M7.800 9.200v3.600M6 11h3.600"/><circle class="k" cx="15.200" cy="12.100" r="1.100"/><circle class="k" cx="17.400" cy="9.900" r="1.100"/>';
const $ = (q, r = document) => r.querySelector(q), $$ = (q, r = document) => [...r.querySelectorAll(q)];
const X = s => String(s ?? '').replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v));
const calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
const ic = (n, s = 20) => `<svg class="ic" viewBox="0 0 24 24" width="${s}" height="${s}" aria-hidden="true">${IC[n] || IC.file}</svg>`;
// A file: its shape says what it is, its colour which device it is from. Drawn by the phone's own file, so that both are the same.
const fi = (name, color, s = 26, dir) => PortalColour.fileIcon(PortalColour.kindOf(name, dir), color, s);
const btn = (t, act, o = {}) => `<button type="button" class="b ${o.c || ''}" data-act="${X(act)}" ${o.p != null ? `aria-pressed="${!!o.p}"` : ''} ${o.l ? `aria-label="${X(o.l)}"` : ''} ${o.off ? 'disabled' : ''}>${o.i ? ic(o.i, 18) : ''}${t ? `<span>${X(t)}</span>` : ''}</button>`;

// A deed as a sign with its word below. A row of them stays quiet where framed buttons would shout.
const sign = (t, act, i, o = {}) => `<button type="button" class="sg ${o.c || ''}" data-act="${X(act)}" ${o.p != null ? `aria-pressed="${!!o.p}"` : ''}>${ic(i, 23)}<span>${X(t)}</span></button>`;
// Which device: a row of names in their own colours, the chosen one with its line.
const names = (L, chosen, act, says) => `<div class="goes" role="group" aria-label="${X(says)}">${L.map(d => `<button type="button" class="go" style="${tint(d.id)}" data-act="${act}:${X(d.id)}" aria-pressed="${d.id === chosen}"><b class="gt">${X(d.name)}</b></button>`).join('')}</div>`;

// How much of the omniclip is kept: [name, words, choices, how a choice reads].
const mb = n => n >= 1000 ? (n / 1000).toFixed(1).replace('.0', '') + ' GB' : n + ' MB';
const LIMITS = [['pins', 'Pinned clips, at most', [20, 50, 100, 200, 500], n => String(n)], ['megabytes', 'Room for pins', [50, 200, 500, 1000, 2000], mb],
  ['days', 'Keep a pin', [0, 30, 90, 365], n => n ? n === 365 ? 'For a year' : 'For ' + n + ' days' : 'Until I unpin it'], ['list', 'Recent clips, at most', [25, 50, 100, 200, 500], n => String(n)]];
const usedWords = l => l.used.pins ? l.used.pins + (l.used.pins === 1 ? ' pin, ' : ' pins, ') + mb(Math.max(1, Math.round(l.used.megabytes))) : 'None yet';
const limitRows = l => LIMITS.map(([k, words, all, says]) => `<label class="lim"><span>${words}</span><select data-limit="${k}">${[...new Set([...all, l[k]])].sort((a, b) => a - b).map(n => `<option value="${n}"${n === l[k] ? ' selected' : ''}>${says(n)}</option>`).join('')}</select></label>`).join('');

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
window.__portalReply = json => { const r = typeof json === 'string' ? JSON.parse(json) : json, w = waiting.get(r.id); if (!w) return; waiting.delete(r.id); r.ok ? w.ok(r.data) : w.fail(Object.assign(new Error(r.error), r.pad ? { pad: r.pad } : {})); };
window.__portalEvent = json => { const e = typeof json === 'string' ? JSON.parse(json) : json; on[e.name]?.(e.data); heard[e.name]?.forEach(f => f(e.data)); if (/^(pads|apps|controller)$/.test(e.name)) $('#pads')?.contentWindow?.hubEvent?.(e.name, e.data); };
// Who went with a removed device: what it had brought here goes too, and he is told by name. `m` is the answer of `forget`, or the
// event `removed_by`, which also says who removed it.
const wentWith = (m, name) => {
  const L = (m && m.also || []).map(d => d.name), gone = name || m && m.name || '', all = L.length > 1 ? L.slice(0, -1).join(', ') + ' and ' + L[L.length - 1] : L[0] || '';
  const first = m && m.by ? (gone ? `${m.by} removed ${gone}, so it is gone here too.` : `${m.by} removed a device.`) : gone && L.length ? `${gone} is forgotten.` : '';
  return [first, all && `${all} came with it and ${L.length > 1 ? 'are' : 'is'} gone too.`].filter(Boolean).join(' ');
};
let errT; const showError = t => { if (S.joy) return Joy.say(t); S.error = t; draw(); clearTimeout(errT); errT = setTimeout(() => { S.error = ''; draw(); }, 8000); };
const run = (name, args) => cmd(name, args).catch(e => { showError(e.message); return null; });

// ---------- what is known now
const S = { pick: {}, panel: 'files', sel: '', ready: false, failed: '', error: '', devices: [], jobs: new Map(), clips: [], folder: '', shared: [], startup: false, take: {}, vol: {}, thumbs: {}, asked: {}, me: null, mePower: null, music: '', pair: null, sure: '', drag: false, gag: null };
const byId = id => S.devices.find(d => d.id === id);
const nameOf = id => id === 'here' ? 'This PC' : byId(id)?.name || 'This PC';
const iconOf = id => id === 'here' ? 'laptop' : byId(id)?.kind === 'phone' ? 'phone' : 'laptop';
const holds = c => [...new Set((c.on || []).map(id => byId(id) ? id : 'here'))];
const live = j => j.state === 'moving' || j.state === 'waiting';
// Alive means bytes really came in the last seconds. Otherwise it is held, whatever the word says.
const flying = j => j.state === 'moving' && performance.now() - j.beat < 3000;
const part = j => j.total ? clamp(j.done / j.total) : j.state === 'done' ? 1 : 0;
const pct = j => Math.round(part(j) * 100) + '%';
const jobsOf = id => [...S.jobs.values()].filter(j => live(j) && (j.to === id || j.from === id));
const ago = at => { if (typeof at !== 'number') return at || ''; const m = Math.floor((Date.now() - at) / 60000); return m < 1 ? 'just now' : m < 60 ? `${m} min ago` : m < 1440 ? `${Math.floor(m / 60)} h ago` : `${Math.floor(m / 1440)} d ago`; };
const size = n => n > 1e9 ? (n / 1e9).toFixed(1) + ' GB' : n > 1e6 ? Math.round(n / 1e6) + ' MB' : Math.max(1, Math.round(n / 1e3)) + ' KB';
const sayState = (d, short) => { const j = jobsOf(d.id)[0]; if (j && flying(j)) return `<i data-pct="${d.id}">${pct(j)}</i>`; if (d.state === 'asleep') return short ? 'Asleep' : 'Asleep. Files wait for it.'; if (d.state !== 'online') return short ? 'Away' : 'Away. Files wait until it is back.'; return d.path === 'relay' ? (short ? '' : 'Linked through a relay. Big files take a while.') : d.slow ? (short ? 'Slow link' : 'Linked, but the link is slow right now.') : short ? '' : 'Linked directly.'; };

// ---------- drawing: new HTML is folded into what is there, so focus and motion survive
function morph(a, b) { const key = n => n.dataset && n.dataset.key, by = new Map([...a.childNodes].filter(key).map(n => [key(n), n])); let i = 0; for (const n of [...b.childNodes]) { const k = key(n); let o = k ? by.get(k) : a.childNodes[i]; if (o && !k && key(o)) o = null; if (!o || o.nodeName !== n.nodeName || key(o) !== k) { a.insertBefore(n, a.childNodes[i] || null); i++; continue; } if (a.childNodes[i] !== o) a.insertBefore(o, a.childNodes[i]); if (o.nodeType === 3) { if (o.data !== n.data) o.data = n.data; } else if (o.nodeName !== 'CANVAS') { /* a canvas is left alone: touching its size wipes it */ for (const t of [...o.attributes]) if (!n.hasAttribute(t.name)) o.removeAttribute(t.name); for (const t of n.attributes) if (o.getAttribute(t.name) !== t.value) o.setAttribute(t.name, t.value); if (!('keep' in o.dataset)) morph(o, n); } i++; } while (a.childNodes.length > i) a.lastChild.remove(); }
let queued = false; const draw = () => { if (queued) return; queued = true; setTimeout(() => { queued = false; drawNow(); }, 0); }; // not a frame timer: those stop while the window is hidden, and Portal starts hidden
// The page's own width: a chat beside it takes its part.
function drawNow() { const r = document.documentElement.style; COLORS[C.color].forEach((c, i) => r.setProperty('--p' + i, c)); r.setProperty('--wall', wallShade(C.wall)); const t = document.createElement('div'); t.innerHTML = view(); morph($('#app'), t); fit(); const own = $('#files'); own ? files.mount(own) : files?.gone(); if (S.joy) { if (Joy.at !== S.panel + S.sel) Joy.offer(S.panel); Joy.draw(); } }

const sw = (t, act, v) => `<button type="button" class="sw" role="switch" aria-checked="${!!v}" data-act="${X(act)}"><span>${X(t)}</span><i></i></button>`;
/*SHARED END*/
/*KEYS: the same lines on the phone's page (portal/ui/home.js) and the PC's (portal/windows/ui/app.js); a test compares them.
Handing over the keys. "Mine" opens this device to another one, so it is asked in plain words and given with the hand: a key is slid
across, and what it opens lights up on its way. `here` is this device: only what it really gives is named (door.rs, Rights::MINE;
a phone's screen can be asked for, never taken). Files stay lit: a device that is not his may send those too. */
const HandKeys = (() => {
  const E = s => String(s == null ? '' : s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
  const I = {
    file: '<path d="M6 3.500h7.500L18.500 8.500v12H6z"/><path d="M13.500 3.500v5h5"/>', copies: '<rect x="8.500" y="8.500" width="11.500" height="11.500" rx="2.500"/><path d="M15.500 5.500V5A1.500 1.500 0 0 0 14 3.500H5.500A2 2 0 0 0 3.500 5.500V14a1.500 1.500 0 0 0 1.500 1.500h.5"/>',
    screen: '<rect x="3" y="4.500" width="18" height="12" rx="2"/><path d="M8.500 20h7"/>', keys: '<rect x="2.500" y="6.500" width="19" height="11.500" rx="2.500"/><path d="M6.500 10.200h.01M10.200 10.200h.01M13.900 10.200h.01M17.500 10.200h.01M8 14.200h8"/>',
    sound: '<path d="M4 9.500v5h3.200l4.300 3.700V5.800L7.200 9.500z"/><path d="M15 9.300a4 4 0 0 1 0 5.400M17.700 6.700a7.600 7.600 0 0 1 0 10.600"/>', words: '<path d="M4 5h16v11h-8.500L7 19.800V16H4z"/>',
    phone: '<rect x="7" y="2.800" width="10" height="18.400" rx="2.500"/><path d="M10.700 18.300h2.600"/>'
  };
  const ic = n => `<svg viewBox="0 0 24 24" aria-hidden="true">${I[n]}</svg>`;
  const GIVES = { computer: [['file', 'Files'], ['screen', 'Screen'], ['keys', 'Keyboard'], ['sound', 'Sound'], ['copies', 'Copies']], phone: [['file', 'Files'], ['phone', 'Screen'], ['copies', 'Copies'], ['words', 'Messages']] };
  // The key and the lock it goes into: the other device, with a keyhole. The key is cut off where it goes in, so that it goes in.
  const lock = d => '<div class="lock"><svg class="hk-lock" viewBox="0 0 76 84" aria-hidden="true">'
    + (d.kind === 'phone' ? '<rect x="20" y="6" width="36" height="72" rx="8"/>' : '<rect x="4" y="17" width="68" height="48" rx="7"/><path d="M0 76h76"/>')
    + '<path class="hk-in" d="M38 31a7 7 0 0 1 3.600 13l2.200 9h-11.600l2.200-9A7 7 0 0 1 38 31z"/></svg><span>Slide it in</span>'
    + '<div class="hk-way"><i></i><button type="button" class="key" aria-label="It’s mine, hand over the keys"><svg viewBox="0 0 104 52" aria-hidden="true">'
    + '<defs><linearGradient id="hkg" gradientUnits="userSpaceOnUse" x1="2" y1="8" x2="102" y2="40"><stop stop-color="#ff3d98"/><stop offset=".55" stop-color="#b06bff"/><stop offset="1" stop-color="#38c8ff"/></linearGradient></defs>'
    + '<g fill="url(#hkg)" stroke="none"><path fill-rule="evenodd" d="M25 3a23 23 0 1 1 0 46a23 23 0 1 1 0-46zM21 17a9 9 0 1 0 0 18a9 9 0 1 0 0-18z"/><rect x="44" y="21" width="58" height="10" rx="5"/><rect x="82" y="26" width="7" height="16" rx="2.500"/><rect x="93" y="26" width="7" height="19" rx="2.500"/></g>'
    + '<path class="hk-shine" d="M8.500 18a18.500 18.500 0 0 1 28-6.500M50 23.500h47"/></svg></button></div></div>';
  const html = (d, here) => `<div class="hk" data-id="${E(d.id)}"><h2>Is <em>${E(d.name)}</em> yours?</h2>`
    + `<ul>${GIVES[here].map(([i, w], n) => `<li class="${n ? '' : 'lit'}">${ic(i)}<span>${w}</span></li>`).join('')}</ul>`
    + `<p class="scam">If somebody asked you to do this, it isn’t yours.</p>`
    + lock(d) + `<button type="button" class="nope" data-act="notmine">Not mine</button></div>`;
  // Paired anew while one of his own of that name is out of reach: the same machine with a new key, or a second one. Only he knows.
  // Asked after he said that the new one is his, never of somebody else's device that happens to be called the same.
  const same = (d, q) => `<div class="hk same" data-id="${E(d.id)}"><h2>Is <em>${E(d.name)}</em> the same one as before?</h2>`
    + `<svg class="twin" viewBox="0 0 300 104" aria-hidden="true">${d.kind === 'phone' ? '<g class="was"><rect x="52" y="8" width="46" height="88" rx="9"/></g><path class="to" d="M122 52h54"/><path d="M178 44l8 8-8 8"/><g style="stroke:' + E(q.tone) + '"><rect x="206" y="8" width="46" height="88" rx="9"/><path d="M223 87h12"/></g>' : '<g class="was"><rect x="12" y="16" width="98" height="62" rx="8"/><path d="M4 92h114"/></g><path class="to" d="M130 50h30"/><path d="M162 42l8 8-8 8"/><g style="stroke:' + E(q.tone) + '"><rect x="190" y="16" width="98" height="62" rx="8"/><path d="M182 92h114"/></g>'}</svg>`
    + `<p>Yes takes the old one off your list. Your files stay.${q.folders ? ' Folders you sync with it have to be added again.' : ''}</p>`
    + `<div class="end"><button type="button" class="sure" data-act="sameyes">Yes, replace the old one</button><button type="button" class="nope" data-act="sameno">No, keep both</button></div></div>`;
  // Is there still something to ask? The new one is his, and the old one is still there and still out of reach.
  const asks = (q, devices) => { const at = id => (devices || []).find(d => d.id === id), old = q && at(q.old), d = q && at(q.id); return !!(old && d && old.mine && q.old !== q.id && old.state !== 'online'); };
  // The lock opens: circuits run out from the keyhole, the same as from a key of the omnibar that counts (PortalTouchLight).
  const RUNS = ['#ff4f9a', '#b14dff', '#38c8ff'], LASTS = 620, R = 180;
  function circuits(at, starts) {
    const b = at.getBoundingClientRect(), k = document.createElement('canvas'), c = k.getContext('2d'), z = Math.min(3, window.devicePixelRatio || 1), t0 = performance.now(), TAU = 2 * Math.PI;
    k.width = k.height = 2 * R * z; k.style.cssText = `position:fixed;z-index:60;pointer-events:none;left:${b.left + b.width / 2 - R}px;top:${b.top + b.height / 2 - R}px;width:${2 * R}px;height:${2 * R}px`;
    const hits = starts.map(from => ({ from, ways: Array.from({ length: 11 }, () => { let a = Math.round(Math.random() * 8) * TAU / 8, q = [0, 0]; const p = [q]; for (let i = 0; i < 4; i++) { const l = 14 + Math.random() * 26; q = [q[0] + Math.cos(a) * l, q[1] + Math.sin(a) * l]; p.push(q); a += (Math.random() < .5 ? 1 : -1) * TAU / 8; } return p; }) }));
    const frame = now => {
      let more = false; c.setTransform(z, 0, 0, z, R * z, R * z); c.clearRect(-R, -R, 2 * R, 2 * R); c.lineCap = c.lineJoin = 'round';
      for (const h of hits) {
        const u = (now - t0 - h.from) / LASTS, a = 1 - u; if (u < 1) more = true; if (u < 0 || u >= 1) continue;
        const g = c.createRadialGradient(0, 0, 0, 0, 0, 70); g.addColorStop(0, RUNS[0]); g.addColorStop(1, '#ff4f9a00'); c.globalAlpha = .75 * a; c.fillStyle = g; c.fillRect(-70, -70, 140, 140);
        c.globalAlpha = a; c.lineWidth = 2.6 * a + .4; c.strokeStyle = '#ff9cc8'; c.beginPath(); c.arc(0, 0, 14 + 62 * (1 - a * a), 0, TAU); c.stroke();
        h.ways.forEach((p, i) => {
          const l = c.createLinearGradient(0, 0, p[4][0], p[4][1]), s = Math.min(4, u * 9); l.addColorStop(0, '#fff'); l.addColorStop(.4, RUNS[i % 3]); l.addColorStop(1, RUNS[(i + 1) % 3]);
          c.strokeStyle = l; c.lineWidth = 2; c.beginPath(); c.moveTo(0, 0);
          for (let n = 1; n <= Math.ceil(s); n++) { const f = Math.min(1, s - n + 1), v = p[n - 1], w = p[n]; c.lineTo(v[0] + (w[0] - v[0]) * f, v[1] + (w[1] - v[1]) * f); }
          c.stroke(); if (s >= 4) { c.fillStyle = RUNS[(i + 1) % 3]; c.beginPath(); c.arc(p[4][0], p[4][1], 2.4, 0, TAU); c.fill(); }
        });
      }
      if (more) requestAnimationFrame(frame); else k.remove();
    };
    document.body.append(k); requestAnimationFrame(frame);
  }
  // done(id) once the key has arrived. A slide let go before the end gives nothing: the key goes home and the lights go out.
  function listen(done) {
    let q = null;
    const at = (box, v) => { box.style.setProperty('--k', v); const L = [...box.querySelectorAll('li')]; L.forEach((e, i) => e.classList.toggle('lit', !i || v >= i / (L.length - 1) * .96)); };
    const home = box => { box.classList.add('glide'); at(box, 0); setTimeout(() => box.classList.remove('glide'), 320); };
    const give = (box, wait) => { if (box.classList.contains('given')) return; box.style.setProperty('--w', wait + 'ms'); box.classList.add('glide', 'given'); at(box, 1); const calm = matchMedia('(prefers-reduced-motion:reduce)').matches; if (!calm) setTimeout(() => box.isConnected && circuits(box.querySelector('.hk-in'), [0, 190]), wait + 210); setTimeout(() => done(box.dataset.id), calm ? 500 : wait + 1050); };
    addEventListener('pointerdown', e => {
      const lock = e.target.closest && e.target.closest('.hk .lock'), box = lock && lock.closest('.hk');
      if (!box || e.button || box.classList.contains('given')) return;
      const key = lock.querySelector('.key');
      if (!e.target.closest('.key')) { box.classList.add('glide'); at(box, .12); setTimeout(() => home(box), 200); return; }   // a tap shows how it goes
      q = { box, x: e.clientX, w: lock.clientWidth - 128, id: e.pointerId, v: 0 };
      try { key.setPointerCapture(e.pointerId); } catch (x) { /* followed on the window all the same */ }
    });
    addEventListener('pointermove', e => { if (!q || e.pointerId !== q.id) return; q.v = Math.max(0, Math.min(1, (e.clientX - q.x) / q.w)); at(q.box, q.v); });
    const up = e => { if (!q || e.pointerId !== q.id) return; const { box, v } = q; q = null; if (e.type === 'pointerup' && v > .94) give(box, 90); else home(box); };
    addEventListener('pointerup', up); addEventListener('pointercancel', up);
    // From a keyboard or a screen reader there is nothing to slide.
    addEventListener('click', e => { const k = !e.detail && e.target.closest && e.target.closest('.hk .key'); if (k) give(k.closest('.hk'), 330); });
  }
  return { html, same, asks, listen };
})();
/*KEYS END*/
HandKeys.listen(() => { if (S.pair) act.own('1'); draw(); });
// The new one is his, and one of his own of that name is out of reach: is it the same machine? (event `same_again`)
const askSame = () => { const q = S.twin; if (S.pair || !q || !(S.given === q.id || byId(q.id)?.mine) || !HandKeys.asks(q, S.devices)) return; S.pair = { ...q, step: 'same' }; };
const devW = { phone: .47, computer: 1.6 };
// Its own wallpaper when it has sent one; the drawn picture otherwise.
const walls = {};
const wallOf = (k, drawn) => walls[k] ? `url(data:image/jpeg;base64,${walls[k]})` : drawn;
async function loadWall(id) { const d = await cmd('wallpaper', id === 'here' ? {} : { to: id }).catch(() => null); if (d?.jpeg !== null && d?.jpeg !== undefined && walls[id] !== d.jpeg) { walls[id] = d.jpeg; draw(); } }
const screen = (id, kind, pic, h) => `<span class="pic ${kind}" style="height:${h}px"><i style="background-image:${X(pic)};width:${Math.round(h * devW[kind])}px"><s></s></i>${id !== 'here' && byId(id).state === 'asleep' ? ic('moon', 22) : ''}</span>`;
// This PC in the middle, what is here beside it, asleep then away at the edges, smaller. The phone places them the same way.
function lineup() {
  const rank = d => d.state === 'online' ? d.mine ? 0 : 1 : d.state === 'asleep' ? 2 : 3, line = [null];
  S.devices.map((d, i) => [d, i]).sort((a, b) => rank(a[0]) - rank(b[0]) || a[1] - b[1]).forEach(([d], i) => i % 2 ? line.unshift(d) : line.push(d));
  return line;
}
const CROSS = '<svg class="cross" viewBox="0 0 32 32" aria-hidden="true"><path d="M16 3v26M3 16h26"/></svg>';
// Is there room for the empty place after the last device?
const roomy = () => S.devices.length < 4 && innerWidth / (S.devices.length + 2) >= 108;
function stand() {
  // In a tight row each has a place of the same width: the name takes up to two lines there, and the battery the line below it, so
  // that a charge is never cut. This PC's own is left to Windows then.
  const n = S.devices.length + (roomy() ? 2 : 1), w = innerWidth, far = d => d.state === 'online' || S.drag ? 1 : .68, cell = (w - 28 - 6 * (n - 1)) / n, tight = w / n < 200;
  const h = Math.floor(clamp(Math.min(tight ? cell / 1.08 : 999, innerHeight * .22, (w - 60) / (S.devices.reduce((s, d) => s + (d.kind === 'phone' ? .62 : 1.12) * (d.state === 'online' ? 1 : .68), 1.12) + (roomy() ? .8 : 0)) - 18), 40, 170) * (low() ? .62 : 1));
  return `<div class="stand ${low() ? 'low' : S.drag ? 'open' : ''} ${tight ? 'many' : ''} ${cell < 66 ? 'most' : ''}" data-key="stand">${lineup().map(d => {
    if (!d) return `<button type="button" class="dev here" style="${tint('here')}" data-key="d-here" data-id="here" data-act="panel:files" title="${powerWord(herePower())}">${screen('here', 'computer', wallOf('here', HERE), Math.round(h * .66))}<span class="nm">${tight ? '' : power(herePower())}<b class="gt">This PC</b></span>${spoken(herePower())}<small></small></button>`;
    const j = jobsOf(d.id)[0], k = far(d), say = sayState(d, 1);
    return `<button type="button" class="dev ${d.state} ${d.path} ${S.panel === 'dev' && S.sel === d.id || S.panel === 'sound' && (S.music || S.devices.find(x => x.mine && x.state === 'online')?.id) === d.id ? 'sel' : ''} ${j ? 'busy' : ''}" style="${tint(d.id)};--p:${j ? part(j) : 0}" data-key="d-${d.id}" data-id="${d.id}" data-act="dev:${d.id}" title="${powerWord(d)}">${screen(d.id, d.kind === 'phone' ? 'phone' : 'computer', wallOf(d.id, PICS[shadeOf(d.id) % PICS.length]), Math.round((d.kind === 'phone' ? h : h * .66) * k))}<span class="nm">${tight ? '' : power(d)}<b class="gt">${X(d.name)}</b></span>${spoken(d)}<small>${tight ? power(d) : ''}${say || `<span class="sr">${d.path === 'relay' ? 'Ready, through a relay' : 'Ready'}</span>`}</small></button>`;
  }).join('')}${roomy() ? `<button type="button" class="dev ghost" data-key="d-add" data-act="add"><span class="hole" style="height:${Math.round(h * .46)}px;width:${Math.round(h * .7)}px">${CROSS}</span><span class="nm">Add</span><small></small></button>` : ''}</div>`;
}
const TABS = [['files', 'Files', 'folder'], ['clips', 'Omniclip', 'clip'], ['sound', 'Sound', 'note']];
// Controls is there once the program can read controllers and serves the page for it (portal/PADS.md).
const tabList = () => S.hub ? [...TABS, ['pads', 'Controls', 'pad']] : TABS;
const tabs = () => `<nav class="tabs" data-key="tabs">${tabList().map(([k, n, i]) => `<button type="button" data-act="panel:${k}" aria-pressed="${S.panel === k || k === 'files' && /^(dev|take)$/.test(S.panel)}">${ic(i, 22)}${k === 'files' && keeps?.count() ? `<em class="nq" aria-label="${keeps.count()} waiting for you">${keeps.count()}</em>` : ''}<span>${n}</span></button>`).join('')}</nav>`;

const jobWord = j => j.gone ? 'Stopped. Nothing half done was kept.' : j.state === 'done' ? j.dir === 'in' ? 'Arrived' : `Arrived on ${X(nameOf(j.to))}` : j.state === 'failed' ? 'It did not get through.' : flying(j) ? `${j.dir === 'in' ? j.from ? X(nameOf(j.from)) + ' to this PC' : 'Coming in' : 'This PC to ' + X(nameOf(j.to))}, <i data-jp="${X(j.job)}">${pct(j)}</i>` : part(j) > 0 ? `${pct(j)} is safe. Carries on by itself.` : j.to && byId(j.to)?.state !== 'online' ? `Waits until ${X(nameOf(j.to))} is ${byId(j.to)?.state === 'asleep' ? 'awake' : 'back'}` : 'About to start';
const jobRow = j => { const a = j.from || (j.dir === 'in' ? '' : 'here'), b = j.to || (j.dir === 'in' ? 'here' : ''), c = colorOf(j.from || 'here'); return `<div class="job ${j.state}" data-key="j${X(j.job)}">${fi(j.name, colorObj(j.from || 'here'), 28)}<div><b>${X(j.name)}</b><small>${jobWord(j)}</small>${live(j) ? `<span class="route"><i style="color:${a ? colorOf(a) : '#8f8ab0'}">${ic(a ? iconOf(a) : 'cube', 16)}</i><span class="line ${flying(j) ? 'on' : ''}" data-jl="${X(j.job)}" style="--p:${part(j)};--c:${c}"></span><i style="color:${colorOf(b || 'here')}">${ic(iconOf(b || 'here'), 16)}</i></span>` : ''}</div>${live(j) ? btn('Stop', 'cancel:' + j.job, { l: `Stop ${j.name}` }) : j.dir === 'in' && j.state === 'done' ? btn('Open folder', 'folder:' + j.job) : ''}</div>`; };
const flip = () => `<button type="button" class="flipb" data-act="flip" aria-label="Show as ${C.clips === 'grid' ? 'rows' : 'squares'}" title="Show as ${C.clips === 'grid' ? 'rows' : 'squares'}">${ic(C.clips === 'grid' ? 'rows' : 'grid', 18)}</button>`;
const clipIcon = c => c.kind === 'picture' ? 'pic' : c.kind === 'files' ? 'file' : /^https?:/.test(c.preview) ? 'link' : 'text';
// A clip has nothing to press but itself. The ring in its corner (or the right button) chooses it, and the signs come up at the top.
const picks = () => S.clips.filter(c => S.pick[c.id]);
// The devices that keep at least one of the folders kept here, from left to right as they stand.
const holdersOf = () => S.devices.map(d => d.id).filter(id => keeps?.data.folders.some(f => (f.with || []).some(w => w.id === id))).concat('here');
const lanes = () => ['here', ...S.devices.map(d => d.id)].filter(k => S.clips.some(c => holds(c).includes(k)));
// A color written in a copy gets a drop of it: #ff2fa8, #fab, rgb(...), or six characters that can only be one (FF2FA8, not 807807).
const COLOR = /(^|[\s(\[{"'`,:;=])(#(?:[0-9a-f]{8}|[0-9a-f]{6}|(?=[0-9]*[a-f])[0-9a-f]{3,4})|(?=[0-9a-f]*[0-9])(?=[0-9a-f]*[a-f])[0-9a-f]{6}|f{6}|rgba?\([\d\s.,%\/]{5,40}\))(?![\w-])/gi;
function inked(t) {
  let out = '', at = 0;
  for (const m of String(t).matchAll(COLOR)) { const q = m[2], i = m.index + m[1].length, n = Math.min(9, q.length); out += `${X(t.slice(at, i))}<span class="ink"><i class="drop" style="background:${X(/^[0-9a-f]{6}$/i.test(q) ? '#' + q : q)}"></i>${X(q.slice(0, n))}</span>`; at = i + n; }
  return out + X(t.slice(at));
}
const ratio = c => clamp((c.width || 16) / (c.height || 10), 9 / 16, 16 / 9);
// Squares: columns of one width, each clip under the shortest one, so that nothing leaves a hole.
// Fewer clips than columns share the whole width: one alone goes all the way across, as in the list.
const most = () => Math.max(2, Math.floor((innerWidth - 34) / 168));
function columns(L) {
  const n = clamp(L.length, 1, most()), wide = (innerWidth - 40) / n - 8, cols = Array.from({ length: n }, () => ({ h: 0, L: [] }));
  for (const c of L) {
    const big = (c.chars ?? c.preview.length) <= 24, lines = String(c.preview).split('\n').reduce((s, t) => s + Math.max(1, Math.ceil(t.length * (big ? 9.5 : 7.2) / (wide - 26))), 0), to = cols.reduce((a, b) => b.h < a.h - 1 ? b : a);
    to.h += (c.kind === 'picture' ? wide / ratio(c) : Math.min(big ? 4 : 10, lines) * (big ? 22 : 17.5) + 24) + 8; to.L.push(c);
  }
  return cols.map(q => q.L);
}
// A short copy is big, a long one smaller, never under 12 px; what still does not fit fades and can be read whole.
const step = (n, tile) => (tile ? [24, 24, 24] : [40, 110, 260]).findIndex(m => n <= m) + 1 || 4;
const shade = c => `--c:${c.color?.stops?.[1] || '#d8d4ea'};--g:${grad(c.color)}`;
const clipJob = c => [...S.jobs.values()].reverse().find(j => j.clip === c.id && live(j));
const words = c => c.kind === 'files' ? (f => `${f.words}: ${f.few[0].name} ${f.more}`)(PortalColour.clipFiles(c, 1)) : c.kind === 'picture' ? `Picture ${c.width ? `${c.width} \u00d7 ${c.height}` : ''}` : String(c.preview).replace(/\s+/g, ' ').slice(0, 60);
const clipText = (c, tile) => `<span class="txt s${step(c.chars ?? (c.cut ? 9999 : c.preview.length), tile)}" data-fit="${c.cut ? 1 : 0}">${inked(c.preview)}</span>`;
const thumb = c => { const j = S.thumbs[c.id]; if (!j && !(Date.now() - S.asked[c.id] < 30000)) { S.asked[c.id] = Date.now(); cmd('clip_picture', { id: c.id, side: 480 }).then(d => { if (d?.jpeg) { S.thumbs[c.id] = d.jpeg; draw(); } }).catch(() => {}); } return j ? `<img class="thumb" style="aspect-ratio:${ratio(c).toFixed(3)}" alt="${X(words(c))}" src="data:image/jpeg;base64,${j}">` : `<span class="thumb wait" style="aspect-ratio:${ratio(c).toFixed(3)}">${ic('pic', 26)}</span>`; };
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
// What plays there now. The place counts on by itself between two words from that device.
const placeOf = m => Math.min(m.length || 0, (m.position || 0) + (m.playing && m.got ? Date.now() - m.got : 0));
const line = (p, x = '') => `<span class="ln" ${x} style="--p:${p.toFixed(4)}"></span>`;
const playing = (m, id) => !m?.title ? '' : `<div class="np" style="${tint(id)}"><b class="gt">${X(m.title)}</b>${m.artist ? `<span>${X(m.artist)}</span>` : ''}${m.length ? `${line(placeOf(m) / m.length, 'data-nl')}<small><span data-nt>${clock(placeOf(m))}</span> of ${clock(m.length)}${m.playing ? '' : ', paused'}</small>` : `<small>${m.playing ? 'Playing' : 'Paused'}</small>`}</div>`;
setInterval(() => {
  const m = S.panel === 'sound' && !document.hidden && S.now?.[$('.vol input')?.dataset.vol], t = $('[data-nt]');
  if (!m?.playing || !m.length || !t) return;
  t.textContent = clock(placeOf(m)); $('[data-nl]')?.style.setProperty('--p', placeOf(m) / m.length);
}, 1000);
// Omniplay: what was played on all of his devices. Here only when the engine has a list (`plays`), as rows or squares like Omniclip.
// {id, device ('' is this PC), title, artist, at, position, length, here: it can go on on this PC}
const backOn = p => p.here ? 'here' : (d => d?.state === 'online' && S.now?.[p.device]?.title === p.title && !S.now[p.device].playing ? 'there' : '')(byId(p.device));
function plays() {
  const L = (S.plays || []).filter(p => p.title && !(S.now?.[p.device]?.playing && S.now[p.device].title === p.title)), sq = C.clips === 'grid';
  if (!L.length) return '';
  const box = p => {
    const go = backOn(p), who = p.device ? nameOf(p.device) : 'This PC', far = p.length ? line(clamp((p.position || 0) / p.length, 0, 1)) : '', in_ = `<b class="gt">${X(p.title)}</b><small>${sq ? '' : `${X(who)}, `}${ago(p.at)}${p.position && p.length ? `, ${clock(p.position)}` : ''}</small>${far}`, say = `${X(p.title)}, ${X(who)}, ${ago(p.at)}`;
    return `<div class="${sq ? 'tile' : 'clip'} pl" data-key="pl${X(p.id)}" style="${tint(p.device || 'here')}">${go ? `<button type="button" class="cm" data-act="goon:${X(p.id)}" title="Carry on ${go === 'here' ? 'here' : 'on ' + X(who)}" aria-label="Carry on: ${say}">${in_}</button>` : `<div class="cm" aria-label="${say}">${in_}</div>`}</div>`;
  };
  return `<div class="ph om"><h3>Omniplay</h3>${flip()}</div>${sq ? `<div class="tiles">${(n => Array.from({ length: n }, (_, i) => `<div>${L.filter((_, k) => k % n === i).map(box).join('')}</div>`).join(''))(Math.max(2, Math.floor((innerWidth - 34) / 168)))}</div>` : `<div class="clips">${L.map(box).join('')}</div>`}`;
}
// Messages from a phone of your own. Kept only while this window lives.
const texts = [];
const messages = () => texts.map(m => `<form class="err seen msg" data-msg="${m.key}" data-key="m-${m.key}"><p><b>${X(m.who)}</b> <small>${X(m.app)}, ${X(nameOf(m.to))}</small><br>${X(m.text)}</p><div class="row">${m.reply ? `<input id="r${m.key}" maxlength="1000" autocomplete="off" placeholder="${m.failed ? 'That did not go. Try again.' : 'Answer'}" ${m.sending ? 'disabled' : ''}><button class="b"><span>${m.sending ? 'Sending' : 'Send'}</span></button>` : ''}${btn('Close', 'unmsg:' + m.key)}</div></form>`).join('');
let textKey = 0;
const SIDES = { left: 'On the left', right: 'On the right', top: 'Above', bottom: 'Below' };
function crossing() {
  const pcs = S.devices.filter(d => d.mine && d.kind !== 'phone'), c = S.cross;
  if (!c || !pcs.length) return '';
  const d = pcs.find(d => d.id === S.crossTo) || pcs.find(d => d.id === c.to) || pcs[0], here = s => c.on && c.to === d.id && c.side === s;
  return `<p class="tip">Where does ${X(d.name)} sit? Push the mouse off that side of this screen and it goes on over there, keys too. ${X(c.back)} always brings it back.</p>${pcs.length > 1 ? names(pcs, d.id, 'crossto', 'Which PC') : ''}<div class="four" style="${tint(d.id)}"><span class="mid" style="background-image:${X(wallOf('here', HERE))}"></span>${Object.entries(SIDES).map(([s, n]) => `<button type="button" class="${s}" data-act="cross:${s}:${d.id}" aria-pressed="${here(s)}" aria-label="${X(d.name)}: ${n}"><span>${here(s) ? X(d.name) : { left: 'Left', right: 'Right', top: 'Above', bottom: 'Below' }[s]}</span></button>`).join('')}</div>${c.on ? `<div class="row">${btn('Stop crossing', 'cross:off')}</div>` : ''}<p class="tip">While this is on, Joy Portal watches all mouse movement and typing on this PC (a system-wide hook) to pass them across. Nothing is kept.</p>`;
}
// Folders that are the same on his devices: the page of the phone too (portal/ui/folders.js). Without it, or before the engine knows them, nothing shows.
const heard = {};
const keeps = window.PortalFolders?.start({ here: 'PC', pick: 'pick_place', canOpen: true, cmd: (n, a) => cmd(n, a), on: (n, f) => (heard[n] ||= []).push(f), look: () => ({ devices: S.devices, me: S.me, walls: Object.fromEntries([['me', walls.here], ...S.devices.map(d => [d.id, walls[d.id]])].filter(w => w[1]).map(w => [w[0], 'data:image/jpeg;base64,' + w[1]])) }), redraw: () => draw() });
// This PC's own files (explorer.js). Until the engine answers for them the Files page is as it was.
const files = window.PortalExplorer?.start({
  cmd: (n, a) => cmd(n, a), on: (n, f) => (heard[n] ||= []).push(f), redraw: () => draw(), stops: () => PortalColour.stops(colorObj('here')), name: nameOf, others: () => S.devices.length > 0,
  alone: () => !keptShown(), keepsNone: () => S.devices.length > 0 && !!keeps?.known() && !keepsAny(), holds: v => document.body.classList.toggle('fx-holding', v), send: (id, paths, name) => track(cmd('send_files', { to: id, paths }), { to: id }, name),
  received: p => PortalExplorer.rules.same(PortalExplorer.rules.up(p).replaceAll('\\', '/'), S.folder.replaceAll('\\', '/')), out: name => run('drag_out', { name }), drag: paths => run('drag_out', { paths }), addPlace: () => run('pick_share').then(l => { if (Array.isArray(l)) S.shared = l; return Array.isArray(l); })
});
// Deeper in, only the files show; what the devices are doing stands on the first page.
const deep = () => files?.known && (files.path || files.q != null || files.look);
// There the devices stand smaller, so that the files have the room, and nothing jumps while he carries; what is on its way needs the sky above them.
const low = () => S.panel === 'files' && !S.pair && (deep() || files?.known && files.tree) && ![...S.jobs.values()].some(live);
// Before a folder is kept the same anywhere, the offer to do so stands among his places, not in a part of its own.
const keepsAny = () => keeps?.data.folders.length + keeps?.data.offers.length > 0;
const keptShown = () => S.panel === 'files' && !S.pair && !deep() && keeps?.data.folders.length > 0;
const P = {
  pads() { return '<iframe id="pads" class="pads" data-key="pads" data-keep title="Controls" src="/pad/hub.html"></iframe>'; },
  files() { const J = [...S.jobs.values()].reverse().slice(0, 12); if (files?.known) return `${deep() ? '' : `${keeps?.known() && keepsAny() ? `<div class="keeps" data-key="keeps">${keeps.html()}</div>` : ''}${J.filter(j => live(j) || j.state === 'failed').map(jobRow).join('')}`}<div id="files" data-key="files" data-keep></div>`; return `${keeps?.known() ? `<div class="keeps" data-key="keeps">${keeps.html()}</div>` : ''}${J.length ? J.map(jobRow).join('') : `<p>Drag files onto a device, or click it to take some.</p>`}${S.devices.some(d => d.state === 'online' && d.mine) ? `` : ''}<p class="land">Files land in <button type="button" class="path" data-act="landed" title="Open ${X(S.folder.replaceAll('/', '\\'))}">${X(S.folder.split(/[\\/]/).filter(Boolean).pop() || '')}</button></p>`; },
  dev() {
    const d = byId(S.sel); if (!d) return P.files();
    const up = d.mine && d.state === 'online', w = powerWord(d);
    return `<h2 class="gt" style="${tint(d.id)}">${X(d.name)}</h2><p>${sayState(d)}${w ? ` ${w[0].toUpperCase() + w.slice(1)}.` : ''}</p><div class="signs">${sign('Send files', 'send:' + d.id, 'send')}${sign('Send a folder', 'sendf:' + d.id, 'folder')}${up && S.far ? sign('Open its screen', 'far:' + d.id, 'frame') : ''}${up ? sign('Take files', 'take:' + d.id, 'get') : ''}${up && S.clips.length ? sign('Paste my copy there', 'paste:' + d.id, 'clip') : ''}</div>${jobsOf(d.id).map(jobRow).join('')}${d.mine ? '' : `<button type="button" class="lk" data-act="whose">Is it yours?</button>`}`;
  },
  read() { const r = S.reading, c = S.clips.find(c => c.id === r?.id); return `<div class="row">${btn('Back', 'panel:clips', { i: 'undo' })}${r?.parts ? btn('Use it', 'use:' + r.id, { c: 'hot', i: 'clip' }) : ''}</div>${!r?.parts ? '<p>Fetching…</p>' : `<div class="whole" style="${c ? shade(c) : ''}">${r.parts.slice(0, r.n).map((p, i) => `<span data-key="p${i}" data-keep>${X(p)}</span>`).join('')}</div>${r.n < r.parts.length ? `<div class="row">${btn(`Show more (${r.parts.slice(r.n).reduce((s, p) => s + p.length, 0).toLocaleString('en-US')} characters left)`, 'more')}</div>` : ''}`}`; },
  take() { const d = byId(S.sel); if (!d) return P.files(); const L = S.take[d.id]; return `<h2>From ${X(d.name)}</h2>${S.path ? `<div class="row">${btn('Back', 'up', { i: 'undo' })}<b class="where">${X(S.path)}</b></div>` : `<div class="row">${btn('New today', 'take:' + d.id, { p: !S.browse })}${btn('Its folders', 'browse:', { p: !!S.browse, i: 'folder' })}</div>`}<div class="shots">${!L ? '<p>Looking…</p>' : L.length ? L.map((f, i) => `<button type="button" class="shot" data-act="${f.dir ? 'browse:' + X(f.path) : 'fetch:' + i}"><span>${fi(f.name, d.color, 34, f.dir)}</span><b>${X(f.name)}</b><small>${f.dir ? 'Folder' : `${size(f.size)}${f.at ? ', ' + ago(f.at) : ''}`}</small></button>`).join('') : '<p>Nothing here that it lets you see.</p>'}</div><p class="tip">Press one to bring it here.</p>`; },
  clips() {
    const L = picks(), one = L.length === 1 && L[0], sq = C.clips === 'grid', pin = L.length && L.every(c => c.pinned), tool = (a, i, t, on) => `<button type="button" class="flipb ${on ? 'on' : ''}" data-act="${a}" aria-label="${t}" title="${t}">${ic(i, 19)}</button>`;
    const head = `<div class="ph">${L.length ? `<h3><b>${L.length} chosen</b>${one ? ` \u00b7 ${ago(one.at)}, on ${X(holds(one).map(nameOf).join(', '))}${one.chars > 260 ? ` \u00b7 ${one.chars.toLocaleString('en-US')} characters` : ''}` : ''}</h3>${one && one.kind !== 'picture' && one.kind !== 'files' ? tool('read:' + one.id, 'eye', 'Read all') : ''}${tool('pin', 'pin', pin ? 'Unpin' : 'Pin', pin)}${tool('bin', 'bin', 'Delete from this PC’s list')}${tool('unpick', 'close', 'Choose nothing')}` : `<h3>Omniclip</h3>${S.clips.length ? flip() : ''}`}</div>${S.binned ? `<p class="undo" role="status">${S.binned.length > 1 ? S.binned.length + ' deleted from this PC’s list.' : 'Deleted from this PC’s list.'} <button type="button" class="lk" data-act="restore">Undo</button></p>` : ''}`;
    if (!S.clips.length) return `${head}<p>Nothing copied yet. What you copy on any of your own devices shows up here.</p>`;
    const body = c => c.kind === 'picture' ? thumb(c) : c.kind === 'files' ? (f => `<span class="fls">${f.few.map(q => `<span class="fl ${f.few.length > 1 ? 'n' : ''}">${fi(q.name, c.color, f.few.length > 1 ? 21 : 28, q.dir)}<b class="gt">${X(q.name)}</b></span>`).join('')}${f.more || c.size ? `<small>${X([f.more, c.size ? size(c.size) : ''].filter(Boolean).join(', '))}</small>` : ''}</span>`)(PortalColour.clipFiles(c, 4)) : clipText(c, sq);
    const box = (c, _, __, j = clipJob(c)) => `<div class="${sq ? 'tile' : 'clip'} ${c.kind === 'picture' ? 'ispic' : ''} ${S.pick[c.id] ? 'picked' : ''}" data-key="${X(c.id)}" data-clip="${X(c.id)}" style="${shade(c)}"><button type="button" class="cm" data-act="${L.length ? 'pick' : 'use'}:${X(c.id)}" aria-label="${L.length ? 'Choose' : 'Use'} ${X(words(c))}">${body(c)}</button>${sq ? '' : `<small>${j ? `<i data-jp="${X(j.job)}">${pct(j)}</i>` : c === S.clips[0] && (c.kind !== 'files' || holds(c).includes('here')) ? 'Pastes next' : ago(c.at)}</small>`}${j ? `<span class="line cl ${flying(j) ? 'on' : ''}" data-jl="${X(j.job)}" style="--p:${part(j)}"></span>` : ''}${'pinned' in c ? `<button type="button" class="ck" data-act="pick:${X(c.id)}" aria-pressed="${!!S.pick[c.id]}" aria-label="Choose ${X(words(c))}">${S.pick[c.id] ? '\u2713' : ''}</button>` : ''}</div>`;
    const parts = [['Pinned', S.clips.filter(c => c.pinned)], ['Recent', S.clips.filter(c => !c.pinned)]].filter(p => p[1].length), heads = parts[0][0] === 'Pinned';
    return `${head}<div class="${L.length ? 'picking' : ''}">${parts.map(([n, V]) => `${heads ? `<h3 class="pt">${n}</h3>` : ''}${sq ? `<div class="tiles ${V.length < most() ? 'few' : ''}">${columns(V).map(q => `<div>${q.map(box).join('')}</div>`).join('')}</div>` : `<div class="clips">${V.map(box).join('')}</div>`}`).join('')}</div>`;
  },
  sound() { const L = S.devices.filter(d => d.state === 'online' && d.mine), d = L.find(d => d.id === S.music) || L[0]; if (!d) return `<div class="ph"><h3>Sound</h3></div><p>When one of your own devices is linked, its music buttons and volume are here.</p>${plays()}`; const v = S.vol[d.id]; return `<div class="ph"><h3>Sound on ${X(d.name)}</h3></div>${playing(S.now?.[d.id], d.id)}<div class="row play">${btn('', `media:${d.id}:prev`, { i: 'prev', l: 'Back' })}${btn('', `media:${d.id}:play`, { i: 'playpause', c: 'hot', l: 'Play or pause' })}${btn('', `media:${d.id}:next`, { i: 'next', l: 'Next' })}${btn('', `media:${d.id}:mute`, { i: 'mute', l: 'Mute' })}</div><label class="vol">${v == null ? 'Volume unknown. Slide to set it.' : 'Volume'}<input type="range" min="0" max="100" value="${v ?? 50}" data-vol="${d.id}" class="${v == null ? 'unk' : ''}"${v == null ? ' aria-valuetext="unknown"' : ''}></label>${plays()}`; },
};
// Everything that can be set, each with its name, what it is now, and its inside. Joybot shows them in his conversation (Joy.offer).
const OWN = '<p class="tip">Say so on both devices, and they share what you copy and can control each other. Off, it can only send files.</p>';
const more = d => d.mine && S.devices.some(x => x.mine && x.id !== d.id); // "everywhere" means more than "only here"
const K = window.PortalKnow;
// Who sees this screen now: one line for all of them, and an end for each: with several their names with a cross, for
// "Stop Laptop" could mean the laptop.
function watchers() {
  const L = S.watched || [], names = L.map(w => w.name || 'A device'), n = L.length;
  if (!n) return '';
  const hid = L.some(w => w.hidden) ? 'It is hidden from the room.' : '';
  return `<p class="err seen" role="status" data-key="seen">${ic('frame', 18)} ${n > 1 ? `${hid} Using this screen:` : `${X(names[0])} is using this screen. ${hid}`} <span class="ends">${L.map((w, i) => btn(n > 1 ? names[i] : 'Stop', 'stopwatch:' + w.from, { c: 'hot', i: n > 1 ? 'close' : '', l: n > 1 ? names[i] + ': stop using this screen' : '' })).join('')}</span></p>`;
}
// Which of his devices know each other, as two pictures of them.
const together = () => S.know == null || !K || !S.devices.some(d => d.mine) ? '' : K.html({ on: S.know, me: { kind: 'computer', color: colorObj('here') }, devices: S.devices }, k => `data-act="know:${k}"`);
const keeping = id => K && S.came?.of === id && (S.sure === id || S.sure === 'f' + id) ? K.kept(S.came.L, S.came.off) : {};
const lk = (says, act) => `<button type="button" class="lk" data-act="${act}">${X(says)}</button>`;
// One device's lines: its question while one is open, else what can be done with it. Under its name in the list the words are short.
const ticks = d => K && S.came?.of === d.id ? K.came(S.came.L, S.came.off, id => `data-act="keeps:${id}"`, id => byId(id)?.color) : '';
const forgets = d => more(d) ? `<p>Remove ${X(d.name)}? Your files stay. “Everywhere” takes it off your other devices too, and Windows asks that it is you.</p>${ticks(d)}<div class="row">${btn('Cancel', 'keep')}${btn('Remove here', 'forget:' + d.id)}${btn('Remove everywhere', 'forgetall:' + d.id, { c: 'hot' })}</div>` : `<p>Forget ${X(d.name)}? It has to be added again to come back.</p><div class="row">${btn('Yes, forget it', 'forget:' + d.id, { c: 'hot' })}${btn('Keep it', 'keep')}</div>`;
const deeds = (d, one) => S.sure === d.id ? forgets(d) : K && S.sure === 'f' + d.id ? `<p>${X(K.FRIEND.sure(d))}</p>${ticks(d)}<div class="row">${btn(K.FRIEND.no, 'keep')}${btn(K.FRIEND.yes, 'friend:' + d.id, { c: 'hot' })}</div>`
  : `<div class="lks">${!K || d.mine && !S.demote ? '' : d.mine ? lk(one ? K.FRIEND.ask(d) : K.FRIEND.yes, 'sure:f' + d.id) : lk(one ? K.FRIEND.back(d) : 'This one is mine', 'mine:' + d.id)}${lk(one ? (more(d) ? 'Remove ' : 'Forget ') + d.name : more(d) ? 'Remove it' : 'Forget it', 'sure:' + d.id)}</div>`;
// In the list a name alone: what can be done with a device comes under the one he clicks, so a long list stays a list.
const whose = (L, one) => (one ? '' : together()) + L.map(d => { const open = one || !K || S.which === d.id || S.sure === d.id || S.sure === 'f' + d.id; return (K ? `${one ? '' : `<h3 class="who"><button type="button" data-act="which:${d.id}" aria-expanded="${open}"><span class="gt" style="${tint(d.id)}">${X(d.name)}</span>${ic('down', 16)}</button></h3>`}${d.mine ? '' : '<p class="tip">A friend’s device: it can only send files.</p>'}` : sw(one ? 'My own device' : d.name, 'mine:' + d.id, d.mine)) + (open ? deeds(d, one) : ''); }).join('');
const groups = () => {
    const t = S.desk?.strip, k = S.cross, pc = k?.on && byId(k.to);
    return [
      ['look', 'Color and wall', C.color[0].toUpperCase() + C.color.slice(1), () => `<div class="sws">${Object.entries(COLORS).map(([k, c]) => `<button type="button" data-act="color:${k}" aria-pressed="${C.color === k}" aria-label="${k}" style="background:linear-gradient(120deg in oklch,${c})"></button>`).join('')}</div><h3 id="wl">Graffiti wall</h3><div class="slide"><span>Off</span><input type="range" min="0" max="100" value="${C.wall}" data-wall aria-labelledby="wl"><span>Strong</span></div>`],
      t && ['opens', 'How it opens', t.halo ? 'Halo' : t.on ? 'Edge' : 'Shelf', opens],
      crossing() && ['cross', 'Cross to another PC', pc ? `${pc.name}, ${SIDES[k.side].toLowerCase()}` : 'Off', crossing],
      S.limits && ['pins', 'Pinned clips', usedWords(S.limits), () => limitRows(S.limits)],
      ['pc', 'This PC', S.startup ? 'Starts with Windows' : '', () => sw('Start with Windows', 'startup', S.startup) + sw('Joybot talks when a link drops', 'bot', C.bot)],
      S.devices.length && ['whose', 'Your devices', String(S.devices.length), () => whose(S.devices)],
      ['folders', 'Folders your devices may look at', S.shared.length ? String(S.shared.length) : '', () => `<p class="tip">They can read them, not change them.</p>${S.shared.map((f, i) => `<div class="job">${ic('folder', 20)}<div>${f.fixed ? `<button type="button" class="path" data-act="where" title="Choose another folder">${X(f.path.replaceAll('/', '\\'))}</button><small>Where files arrive</small>` : `<b>${X(f.path.replaceAll('/', '\\'))}</b>`}</div>${f.fixed ? '' : btn('Stop sharing', 'unshare:' + i)}</div>`).join('')}<div class="row">${btn('Share another folder', 'share', { i: 'plus' })}</div>`],
    ].filter(Boolean);
};
const allSet = () => groups().map(([k, name, now, body]) => { const open = S.group === k; return `<section class="grp ${open ? 'open' : ''}" data-key="g-${k}"><button type="button" class="gh" data-act="group:${k}" aria-expanded="${open}"><b>${name}</b><small>${X(open ? '' : now)}</small>${ic('down', 18)}</button>${open ? `<div class="gd">${body()}</div>` : ''}</section>`; }).join('');
Object.assign(P, {
  pair() {
    const p = S.pair || {};
    if (p.step === 'number') return `<h2>Same number on ${X(p.name)}?</h2><p class="num">${X(p.number)}</p><div class="row">${p.said ? `<p>Waiting for ${X(p.name)} to say yes…</p>` : btn('Yes, the same', 'yes', { c: 'hot' }) + btn('No', 'no')}</div>`;
    if (p.step === 'done') return `<div data-key="hk-${X(p.id)}" data-keep>${HandKeys.html({ ...byId(p.id), id: p.id, name: p.name }, 'computer')}</div>`;
    if (p.step === 'same') return `<div data-key="hs-${X(p.id)}" data-keep>${HandKeys.same({ kind: 'computer', ...byId(p.id), id: p.id, name: p.name }, { tone: colorOf(p.id), folders: !!keeps?.data.folders.some(f => (f.with || []).some(w => w.id === p.old)) })}</div>`;
    return `<h2>Add a device</h2><div class="pair"><span class="qr">${p.qr ? `<img src="${X(p.qr)}" alt="Code to scan with the other device">` : 'Making the code…'}</span><div><p>Open Joy Portal on the other device, choose Add a device, and point it here.</p>${!p.blind ? '' : `<p class="tip">Paste one device’s ticket into the other.</p>${p.ticket ? btn(p.copied ? 'Ticket copied' : 'Copy my ticket', 'ticket') : ''}<form id="join"><label for="other">The other device’s ticket</label><div class="row"><input id="other" autocomplete="off" spellcheck="false" placeholder="Paste it here"><button class="b"><span>Join</span></button></div></form>`}</div></div><div class="row">${p.blind ? '' : btn('No camera?', 'blind')}${btn('Close', 'unpair')}</div>`;
  },
});
// What pairing makes: this PC, the other device, and the line that will join them.
const PAIR = '<svg class="pairart" viewBox="0 0 300 120" aria-hidden="true"><rect x="26" y="20" width="104" height="66" rx="8" stroke="var(--p2)"/><path d="M12 100h132" stroke="var(--p2)"/><rect x="230" y="20" width="44" height="82" rx="9" stroke="var(--p0)"/><path d="M246 93h12" stroke="var(--p0)"/><path class="link" d="M139 60h83" stroke="var(--p1)"/></svg>';
function view() {
  // Its key or its list of devices is gone: nothing that waiting or opening again would mend, but one button does.
  if (S.lost) return `<div class="wall"></div><header><h1>Joy Portal</h1></header><div class="first" data-key="lost">${PAIR}<h2>This PC lost its list of devices</h2><p>Your files are safe. Your phone and your other devices only have to be added again.</p>${S.error ? `<p class="err" role="alert">${X(S.error)}</p>` : ''}${btn(S.fresh ? 'One moment…' : 'Start again', 'startover', { c: 'hot', off: S.fresh })}</div>`;
  if (S.failed) return `<div class="wall"></div><header><h1>Joy Portal</h1></header><div class="first"><h2>Joy Portal could not start</h2><p>${X(S.failed)}</p><p>Close it from the clock and open it again. Nothing can be sent until it starts.</p></div>`;
  const first = S.ready && !S.devices.length && !S.pair && !(C.solo && files?.known);
  return `<div class="wall"></div><svg class="wires" data-key="wires" data-keep aria-hidden="true"></svg><header><h1>Joy Portal</h1>${S.devices.length && !roomy() ? `<button type="button" class="addb" data-act="add" aria-label="Add a device" title="Add a device">${CROSS}</button>` : ''}<button type="button" class="orb" data-act="joybot" aria-label="Joybot"><span></span></button></header>${watchSign()}${hearSign()}${S.error ? `<p class="err" role="alert" data-key="err">${X(S.error)}</p>` : ''}${S.gone ? `<p class="err seen" role="status" data-key="gone">${X(S.gone)} ${btn('OK', 'gone')}</p>` : ''}
  ${S.netNote ? `<p class="err seen" role="status" data-key="net">Windows may ask whether Joy Portal may use your network. Choose Allow, so that your own devices can find this computer directly. ${btn('OK', 'netok')}</p>` : ''}
  ${messages()}
  ${S.visited ? `<p class="err seen" role="status" data-key="visit">${ic('frame', 18)} ${X(S.visited.name)} has your mouse. ${btn('Stop', 'endvisit', { c: 'hot' })}</p>` : ''}
  ${watchers()}
  ${first ? `<div class="first" data-key="first">${PAIR}<h2>Bring in your first device</h2><p>A phone, a tablet or another PC. It takes a minute.</p>${btn('Add a device', 'add', { c: 'hot', i: 'plus' })}${files?.known ? btn('Look at my files first', 'solo', { c: 'solo' }) : ''}</div>` : `${S.devices.length || C.solo && files?.known ? stand() : ''}<main class="panel p-${S.pair ? 'pair' : S.panel} ${!S.pair && S.panel === 'clips' && C.clips === 'list' && S.clips.length ? 'lanes' : ''} ${keptShown() ? 'kept' : ''}" style="--n:${!S.pair && S.panel === 'files' ? holdersOf().length : lanes().length}" data-key="p-${S.pair ? 'pair' : S.panel}">${S.pair ? P.pair() : (P[S.panel] || P.files)()}</main>`}${tabs()}<div id="gag" data-key="gag" data-keep></div>${listenCover()}`;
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
// Before the program knows the command, the line is not there.
const askLimits = () => cmd('clip_limits').then(l => { S.limits = l?.used ? l : null; draw(); }, () => {});
document.addEventListener('change', e => { const k = e.target.dataset?.limit; if (k) run('clip_limits', { [k]: +e.target.value }).then(l => { if (l) { S.limits = l; draw(); } else askLimits(); }); });
const act = {
  joybot() { Joy.open(); }, unwatch() { cmd('keys_watch_stop').catch(e => showError(e.message)); },
  panel(k) { if (k === 'set') { Joy.open('set'); return; } if (S.panel === 'pads' && k !== 'pads') leavePads(); if (k === 'files' && S.panel === k && !S.pair && deep()) files.goto(''); S.panel = k; S.pick = {}; S.pair && act.unpair(); S.sure = ''; },
  // On the Sound page a device up there is chosen for its sound; everywhere else it opens.
  dev(id) { const d = byId(id); if (S.panel === 'files' && files?.device(id)) return; if (S.panel === 'sound' && !S.pair && d?.mine && d.state === 'online') act.music(id); else act.about(id); },
  about(id) { S.sel = id; S.panel = 'dev'; S.sure = ''; if (S.pair) act.unpair(); },
  send(id) { track(cmd('pick_send', { to: id, folder: false }), { to: id }); }, sendf(id) { track(cmd('pick_send', { to: id, folder: true }), { to: id }); },
  take: id => look(id), browse: p => look(S.sel, p), up: () => look(S.sel, S.path.includes('/') ? S.path.replace(/\/[^/]*$/, '') : ''),
  fetch(i) { const f = S.take[S.sel]?.[i]; if (f) track(cmd('fetch', { from: S.sel, paths: [f.path] }), { from: S.sel, name: f.name }); },
  cancel(j) { const v = [...S.jobs.values()].find(v => String(v.job) === j); if (v) { v.gone = true; run('cancel', { job: v.job }); } },
  folder(j) { const v = [...S.jobs.values()].find(v => String(v.job) === j); if (v) run('open_folder', { name: v.name }); },
  landed: () => run('open_folder', { name: '' }),
  where: () => run('pick_folder').then(d => { if (d?.path) { S.folder = d.path; draw(); run('shared').then(l => { if (Array.isArray(l)) { S.shared = l; draw(); } }); } }),
  // On all his devices at once.
  friend(id) { const k = keeping(id); S.sure = ''; cmd('demote', { id, ...k }).then(refresh, e => showError(e.message)); },
  know(k) { run('introduce', { on: k === 'on' }).then(r => { if (r) { S.know = r.on; draw(); } }); },
  mine(id) { const d = byId(id); if (d.mine) { run('set_mine', { id, mine: false }).then(refresh); return; } if (S.joy) Joy.close(); S.pair = { id, name: d.name, step: 'done', later: 1 }; }, notmine() { S.twin = null; act.own('0'); },
  sameno() { S.pair = S.twin = null; }, sameyes() { const q = S.twin; S.pair = S.twin = null; if (HandKeys.asks(q, S.devices)) run('forget', { id: q.old, everywhere: false }).then(r => { if (r) S.gone = wentWith(r, ''); refresh(); }); },
  sure(k) { S.sure = k; S.came = null; const d = byId(k) || k[0] === 'f' && byId(k.slice(1)), id = d?.id; if (K && d && more(d)) cmd('brought', { id }).then(r => { const L = K.brought(r); if (S.sure === k && L.length) { S.came = { of: id, L, off: new Set() }; draw(); } }, () => {}); },
  keeps(id) { const off = S.came?.off; if (off) off.has(id) ? off.delete(id) : off.add(id); }, keep() { S.sure = ''; }, forget(id) { const n = nameOf(id), k = keeping(id); S.sure = ''; run('forget', { id, everywhere: false, ...k }).then(r => { if (r) S.gone = wentWith(r, n); refresh(); }); },
  forgetall(id) { const n = nameOf(id), k = keeping(id); S.sure = ''; run('forget', { id, everywhere: true, ...k }).then(r => { if (r) S.gone = [`${n} is gone here. Your other devices take it off when they are next connected.`, wentWith(r, '')].filter(Boolean).join(' '); refresh(); }); }, gone() { S.gone = ''; },
  use(id) { const c = S.clips.find(c => c.id === id); if (!(c && clipJob(c))) run('clip_use', { id }); }, pick(id) { S.pick[id] ? delete S.pick[id] : S.pick[id] = 1; }, unpick() { S.pick = {}; },
  pin() { const L = picks(), on = !L.every(c => c.pinned); S.pick = {}; for (const c of L) run('clip_pin', { id: c.id, pinned: on }); },
  bin() { const L = picks().map(c => c.id); S.pick = {}; if (!L.length) return; for (const id of L) run('clip_delete', { id }); S.binned = L; clearTimeout(binT); binT = setTimeout(() => { S.binned = ''; draw(); }, 8000); }, restore() { for (const id of S.binned) run('clip_restore', { id }); S.binned = ''; },
  paste(id) { run('clip_use', { id: S.clips[0].id, to: id }).then(d => { if (d) showError('It is on the clipboard of ' + nameOf(id) + '.'); }); },
  whose() { Joy.open('dev'); },
  group(k) { S.group = S.group === k ? '' : k; S.which = ''; }, which(id) { S.which = S.which === id ? '' : id; S.sure = ''; }, crossto(id) { S.crossTo = id; },
  flip() { C.clips = C.clips === 'grid' ? 'list' : 'grid'; keep(); }, color(k) { C.color = k; keep(); }, bot() { C.bot = !C.bot; keep(); },
  music(id) { S.music = id; S.panel = 'sound'; run('media', { to: id }).then(m => { if (m?.volume != null) { S.vol[id] = m.volume; draw(); } }); }, media(id, k) { run('media', { to: id, do: k }); },
  goon(id) { const p = (S.plays || []).find(p => p.id === id), go = p && backOn(p); if (go === 'here') run('play_on', { id }); else if (go) { S.music = p.device; run('media', { to: p.device, do: 'play' }); } },
  startup: () => run('startup', { on: !S.startup }).then(d => { if (d) { S.startup = d.on; draw(); } }),
  share: () => run('pick_share').then(l => { if (Array.isArray(l)) { S.shared = l; draw(); } }), unshare(i) { run('share_remove', { path: S.shared[i].path }).then(l => { if (Array.isArray(l)) { S.shared = l; draw(); } }); },
  // The code to scan is there at once afterwards: it is the only thing left to do.
  solo() { C.solo = true; keep(); },
  startover() { S.fresh = true; S.error = ''; draw(); run('start_over').then(d => { S.fresh = false; if (!d) return draw(); S.lost = false; S.failed = ''; begin(); act.add(); }); },
  add() { S.pair = { step: 'code' }; run('pair_open').then(d => { if (!S.pair || S.pair.step !== 'code') return; if (!d) { S.pair = null; return draw(); } S.pair.ticket = d.ticket; S.pair.qr = d.qr.startsWith('data:image/') ? d.qr : d.qr.includes('<svg') ? 'data:image/svg+xml,' + encodeURIComponent(d.qr) : ''; draw(); }); },
  blind() { S.pair.blind = true; },
  ticket() { const t = document.createElement('textarea'); t.value = S.pair.ticket; document.body.append(t); t.select(); document.execCommand('copy'); t.remove(); S.pair.copied = 1; },
  yes() { S.pair.said = 1; run('pair_answer', { yes: true }).then(r => { if (r === null) { S.pair = null; draw(); } }); }, no() { S.pair = null; run('pair_answer', { yes: false }); },
  unpair() { const p = S.pair; S.pair = null; if (p?.step === 'same') S.twin = null; else if (p && p.step !== 'done') run('pair_close'); }, own(v) { if (!S.pair) return; const { id, later } = S.pair; S.pair = null; run('set_mine', { id, mine: v === '1' }).then(refresh); if (!later) { S.sel = id; S.panel = 'dev'; } if (v === '1') { S.given = id; askSame(); } },
  far: id => run('far_open', { to: id }),
  open: v => strip({ on: v === 'edge', halo: v === 'halo' }), side: v => strip({ side: v }), screen: v => strip({ screen: v }),
  unmsg(k) { const i = texts.findIndex(m => m.key === +k); if (i >= 0) texts.splice(i, 1); },
  endvisit() { run('hop_end'); },
  cross(v) { const [side, to] = v.split(':'); run('cross_config', side === 'off' ? { on: false } : { on: true, to, side }).then(d => { if (d) { S.cross = d; if (to) run('screens', { to }); draw(); } }); },
  stopwatch(id) { run('watch_end', { from: id }); }, unhear() { run('listened_stop'); },
  read(id) { S.pick = {}; S.reading = { id }; S.panel = 'read'; run('clip_text', { id }).then(d => { if (d?.text !== undefined) wholeText(id, d.text); }); },
  more() { S.reading && (S.reading.n += 1); },
  netok() { S.netNote = false; run('firewall_noted'); },
  hush() { if (S.gag) S.gag.hush = 1; },
};
document.addEventListener('click', e => { const b = e.target.closest('[data-act]'); if (!b) return; const s = b.dataset.act, i = s.indexOf(':'), k = i < 0 ? s : s.slice(0, i), a = i < 0 ? '' : s.slice(i + 1); k === 'media' ? act.media(...a.split(':')) : act[k](a); draw(); });
document.addEventListener('submit', e => { e.preventDefault(); const k = e.target.dataset.msg; if (k) { const m = texts.find(m => m.key === +k), box = $('input', e.target); if (m && box.value.trim()) { m.sending = true; m.failed = false; run('text_reply', { to: m.to, id: m.id, text: box.value }).then(r => { if (!r) { m.sending = false; draw(); } }); box.value = ''; draw(); } return; } if (e.target.id === 'join') run('pair_join', { ticket: $('#other').value.trim() }); });
document.addEventListener('input', e => { const id = e.target.dataset.vol; if (id && S.vol[id] == null) { S.vol[id] = +e.target.value; draw(); } if ('wall' in e.target.dataset) { C.wall = +e.target.value; document.documentElement.style.setProperty('--wall', wallShade(C.wall)); keep(); } });
document.addEventListener('change', e => { const id = e.target.dataset.vol; if (id) { S.vol[id] = +e.target.value; run('media', { to: id, volume: +e.target.value }); } });
addEventListener('resize', draw);
// The right button chooses a clip, or opens a device; Escape chooses nothing.
document.addEventListener('contextmenu', e => { const c = e.target.closest('[data-clip]')?.dataset.clip, d = e.target.closest('.dev')?.dataset.id; if (c) act.pick(c); else if (d && d !== 'here') act.about(d); else return; e.preventDefault(); draw(); });
document.addEventListener('keydown', e => { if (e.key === 'Escape' && $('.hk')) { act.own('0'); draw(); return; } if (e.key === 'Escape' && picks().length) { act.unpick(); draw(); } });
// The clip under the mouse, or the one the keys are on, shows with lines which devices have it.
const inHand = e => { const c = e.target.closest?.('[data-clip]')?.dataset.clip || ''; if (c !== S.hand) { S.hand = c; wires(performance.now()); } };
document.addEventListener('mouseover', inHand); document.addEventListener('focusin', inHand); document.documentElement.addEventListener('mouseleave', () => { S.hand = ''; });
// A received file can be pulled out into any folder or program.
let pull = null;
const received = row => [...S.jobs.values()].find(j => row && row.dataset.key === 'j' + j.job && j.dir === 'in' && j.state === 'done');
document.addEventListener('mousedown', e => { const j = e.button === 0 && !e.target.closest('button') && received(e.target.closest('.job')); pull = j ? { j, x: e.clientX, y: e.clientY } : null; });
document.addEventListener('mousemove', e => { if (!pull || !(e.buttons & 1) || Math.hypot(e.clientX - pull.x, e.clientY - pull.y) < 6) return; const { j } = pull; pull = null; run('drag_out', { name: j.name }); });

// ---------- files dragged in. The program tells us the real paths and where the pointer is.
let dragPaths = [];
const under = (x, y) => { const z = devicePixelRatio || 1; const e = document.elementFromPoint(x / z, y / z)?.closest('.dev'); return e && byId(e.dataset.id) ? e : null; };
const light = e => { for (const t of $$('.dev')) t.classList.toggle('over', t === e); };
window.__portalDrag = ({ type, x, y, paths, ticket }) => {
  if (paths) dragPaths = paths;
  if (type === 'leave') { files?.outside(type); dragPaths = []; S.drag = false; light(null); return draw(); }
  if (!S.drag && type !== 'drop') { S.drag = true; draw(); }
  const e = under(x, y), z = devicePixelRatio || 1, taken = files?.outside(e ? 'leave' : type, x / z, y / z, dragPaths.length, ticket, dragPaths.map(p => p.split(/[\\/]/).pop()));
  if (type !== 'drop') return light(e);
  light(null); S.drag = false;
  if (e && dragPaths.length) { const n = dragPaths.length > 1 ? `${dragPaths.length} files` : dragPaths[0].split(/[\\/]/).pop(); track(cmd('send_files', { to: e.dataset.id, paths: dragPaths }), { to: e.dataset.id }, n); }
  else if (dragPaths.length && !taken) showError(files?.known ? 'Let go on a device to send it there, or in a folder to put it there.' : 'Let go on top of a device to send it there.');
  dragPaths = []; draw();
};
window.__portalHidden = () => { if (S.pair) { S.pair = null; draw(); } };

// ---------- "Watch me": while Joybot learns from this keyboard, the sign stands on top of everything, on both screens.
const leftOf = s => `${Math.floor(s / 60)}:${String(Math.floor(s % 60)).padStart(2, '0')}`;
// As long as another device hears this PC's sound (CONTRACT.md, "Sound"), it says so.
const EAR = '<svg class="ic" viewBox="0 0 24 24" width="22" height="22" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.900" stroke-linecap="round" stroke-linejoin="round"><path class="s" d="M6.300 9.300a5.700 5.700 0 0 1 11.400 0c0 2.500-1.300 3.700-2.500 4.900-1.100 1.100-1.200 2-1.600 3.500a3.200 3.200 0 0 1-6.100.4"/><path class="s" d="M9.300 9.400a2.700 2.700 0 0 1 5.400 0c0 1.700-2.100 1.900-2.100 3.700"/><path class="s" d="M20.200 6.200a7 7 0 0 1 0 6.200" stroke="#ff4f9a"/></svg>';
const hearSign = () => S.heardBy ? `<p class="heard" role="status" data-key="heard" style="${tint(S.heardBy)}">${EAR}<b>${X(byId(S.heardBy)?.name || 'A device')} hears this PC</b>${btn('Stop', 'unhear')}</p>` : '';
const watchSign = () => S.keysOn ? `<p class="err keys" role="alert" data-key="keys"><i></i><b>Joybot is watching your keys</b><span class="left">${leftOf(Math.max(0, (S.keysOn.end - Date.now()) / 1000))}</span>${btn('Stop', 'unwatch', { c: 'hot' })}</p>` : '';
setInterval(() => { const e = S.keysOn && $('.keys .left'); if (e) e.textContent = leftOf(Math.max(0, (S.keysOn.end - Date.now()) / 1000)); }, 1000);

// ---------- Joybot's chat, copied from Joy Creator's own (ai/ChatPane.java, activity_chat_assistant.xml): the X where he
// came out, his name large, his words in color with the tail toward his seat, yours in gray, his ideas beside him.
// He comes down from his button at the width of a chat, as in Studio, and what is behind him is blurred; the rest of the window stays in sight
// and in reach (the owner, 2026-12-29). It draws what the engine says and decides nothing, but for one thing: what can be set belongs to this window, so its cards are made
// here (the owner, 2026-12-27: the options are in the conversation, no list in front of it). They are not kept, and no AI gets them.
// Without the engine's `joybot` he has only these, and no line to write on.
const OPENS = {
  clips: ['pins', () => 'Pins stay when older copies go. This is how much I keep.'],
  files: ['folders', () => 'These are the folders your own devices may look into.'],
  dev: ['one', () => byId(S.sel).mine ? `${nameOf(S.sel)} is one of your own.` : `Is ${nameOf(S.sel)} yours?`],
};
OPENS.take = OPENS.files; OPENS.read = OPENS.clips;
// Opened again, the page's card goes above the last exchange, so that his last answer stays in sight.
const above = lines => { const own = lines.find(l => l.own), rest = lines.filter(l => l !== own); let at = rest.length - 1; while (at > 0 && rest[at].who !== 'me') at--; rest.splice(Math.max(0, at), 0, own); return rest; };
// Only the ideas that fit whole beside him: nothing there is scrolled to.
const fit_ideas = row => { while (row.lastElementChild && row.scrollWidth > row.clientWidth) row.lastElementChild.remove(); };
const Joy = {
  on: false, deaf: true, lines: [], ideas: [], busy: '', model: '', el: null,
  async open(asked) {
    const at = asked || S.panel;
    if (this.on) { this.offer(at); return this.draw(true); }
    let r = null;
    try { r = await cmd('joybot', { page: S.panel }); } catch { /* not there yet */ }
    Object.assign(this, { on: true, deaf: !r?.lines, lines: r?.lines || [], ideas: r?.ideas || [], busy: r?.busy || '', model: r?.model || '' });
    S.joy = true; S.group = S.sure = '';
    askLimits(); K?.dress(); cmd('introduce').then(r => { if (K) ({ on: S.know, demote: S.demote } = K.heard(r)); draw(); }, () => {}); cmd('shared').then(l => { if (Array.isArray(l)) { S.shared = l; draw(); } }, () => {});
    this.offer(at);
    // Asked for by name ("Is it yours?"), the card is what he came to see.
    if (!asked && this.lines.length > 1) this.lines = above(this.lines);
    if (!this.el) { this.el = document.createElement('div'); this.el.id = 'joy'; this.el.setAttribute('role', 'dialog'); this.el.setAttribute('aria-label', 'Joybot'); document.body.append(this.el); this.listen(); }
    this.el.innerHTML = `<div class="jh"><button type="button" class="jb x" data-joy="close" aria-label="Close Joybot" title="Close Joybot">${ic('close', 20)}</button><h2>${[...'JOYBOT'].map((c, i) => `<i style="--i:${i}">${c}</i>`).join('')}</h2><small></small></div><div class="jm" role="log"></div><div class="jr"><span class="seat"></span><div class="ji"></div></div><form class="jf" ${this.deaf ? 'hidden' : ''}><textarea rows="1" placeholder="${this.model ? 'Ask anything' : 'Ask about devices, copies or files'}" aria-label="Your message to Joybot" maxlength="4000"></textarea><button type="submit" class="go2" aria-label="Send your message to Joybot"></button></form>`;
    this.falls?.cancel(); Show.stop();
    this.el.className = 'on'; document.body.classList.add('away'); draw(); this.draw(true); $(this.deaf ? '.x' : 'textarea', this.el).focus({ preventScroll: true });
    // Measured while it lies in its place, then it falls like a curtain; he comes out of his button at the same moment.
    const seat = $('.seat', this.el);
    Show.come($('.orb') || this.el, seat, () => { if (this.on) { Him.sit(seat, true); this.el.classList.add('here'); if (this.busy) Him.do('think'); } });
    this.el.animate([{ transform: 'translateY(-100%)' }, { transform: 'none' }], { duration: 360, delay: 40, easing: 'cubic-bezier(.32,.72,0,1)', fill: 'backwards' });
  },
  // What this page can set, as his answer. A page without anything of its own gets the whole list at once.
  offer(at) {
    const q = OPENS[at], has = q && (q[0] === 'one' ? byId(S.sel) : groups().some(g => g[0] === q[0]) || q[0] === 'pins');
    this.lines = this.lines.filter(l => !l.own);
    this.put(has ? q[1]() : 'What would you like to change?', has ? q[0] : 'all');
    this.group = S.group = S.sure = '';
    this.at = S.panel + S.sel;
  },
  put(text, set) { this.lines.push({ id: 'own' + Date.now(), own: 1, who: 'bot', text, set }); },
  say(text) { this.put(text); this.draw(true); this.talk(text); },
  talk(text) { Him.do('talk', Math.min(6000, 900 + 35 * text.length)); },
  // Read anew at each drawing, so that a card always says what is true now, however far up it stands.
  // One card as in all rooms of Joy Creator (RoomCard): his sentence on top, last a quiet way to everything, which turns this same card.
  options({ set: k, text }) {
    const d = byId(S.sel), g = groups().find(g => g[0] === k), in_ = k === 'all' ? allSet() : k === 'one' ? d ? whose([d], 1) : '' : g ? g[3]() : '';
    return `<div class="cd set ${k}"><p class="sy">${X(text)}</p>${in_}${k === 'all' ? '' : '<button type="button" class="mo" data-joy="all">All settings</button>'}</div>`;
  },
  close() {
    if (!this.on) return;
    this.on = S.joy = false; S.group = S.sure = '';
    const from = Him.el?.getBoundingClientRect(), home = () => document.body.classList.remove('away');
    Him.leave(); Show.stop(); draw(); $('.orb')?.focus({ preventScroll: true });
    if (from && $('.orb')) Show.go(from, $('.orb'), home); else home();
    this.falls = this.el.animate([{ transform: 'none' }, { transform: 'translateY(-100%)' }], { duration: 220, easing: 'cubic-bezier(.5,0,.9,.6)', fill: 'forwards' });
    this.falls.onfinish = () => { this.el.className = ''; this.falls.cancel(); };
  },
  line(l) {
    if (l.set) return this.options(l);
    if (l.card) return this.card(l);
    if (l.who === 'tool') return `<p class="tl">${X(l.text)}</p>`;
    return `<p class="bb ${l.who === 'me' ? 'me' : ''}">${X(l.text || 'Thinking\u2026')}</p>`;
  },
  // What only this room has, made of the chat's own card and buttons: a file on its way, the steps of a control, a starting pad.
  card(l) {
    const c = l.card, j = c.job != null && S.jobs.get(c.job), buttons = (c.buttons || []).map(b => `<button type="button" class="pill ${b.best ? 'best' : ''}" data-joy="do:${X(b.id)}" title="${X(b.hint)}" ${l.old ? 'disabled' : ''}>${X(b.label)}</button>`).join('');
    const file = j ? `<div class="way2" style="--p:${j.total ? clamp(j.done / j.total) : j.state === 'done' ? 1 : 0};--a:${colorOf(j.from || 'here')};--b:${colorOf(j.to || 'here')}"><span>${X(j.from ? byId(j.from)?.name : 'This PC')}</span><i></i><span>${X(j.to ? byId(j.to)?.name : 'This PC')}</span></div>` : '';
    const steps = c.steps ? `<ol>${c.steps.map(s => `<li>${X(s)}</li>`).join('')}</ol>` : '';
    const pad = c.parts ? `<div class="padp">${c.parts.map(p => `<i class="${/ring|stick|turn|handle/.test(p.kind) || p.look === 'dial' ? 'o' : ''}" style="left:${p.x * 100}%;top:${p.y * 100}%;width:${p.w * 100}%;height:${p.h * 100}%"></i>`).join('')}</div>` : '';
    return `<div class="cd"><b>${X(c.title)}</b>${c.details ? `<p>${X(c.details)}</p>` : ''}${file}${steps}${pad}${buttons ? `<div class="bs">${buttons}</div>` : ''}</div>`;
  },
  draw(down) {
    if (!this.on) return;
    const m = $('.jm', this.el), low = down || m.scrollHeight - m.scrollTop - m.clientHeight < 60;
    $('small', this.el).textContent = this.model;
    const t = document.createElement('div');
    t.innerHTML = this.lines.map(l => this.line(l).replace(/^<\w+/, `$& data-key="j${X(l.id)}"`)).join('');
    morph(m, t);
    $('.ji', this.el).innerHTML = this.busy ? `<span class="tl">${X(this.busy)}</span>` : this.ideas.map((i, n) => `<button type="button" class="pill ${n ? '' : 'best'}" data-joy="do:${X(i.id)}" title="${X(i.hint)}">${X(i.label)}</button>`).join('');
    fit_ideas($('.ji', this.el));
    const b = $('.go2', this.el);
    b.classList.toggle('stop', !!this.busy); b.setAttribute('aria-label', this.busy ? 'Stop what Joybot is doing' : 'Send your message to Joybot'); b.title = b.getAttribute('aria-label');
    b.innerHTML = this.busy ? '<svg viewBox="0 0 24 24" width="22" height="22"><rect x="7" y="7" width="10" height="10" rx="1.500" fill="currentColor"/></svg>' : '<svg viewBox="0 0 24 24" width="22" height="22"><path d="M3 20.500 21.500 12 3 3.500v6.600l12 1.900-12 1.900z" fill="currentColor"/></svg>';
    // What has just been opened starts at its own name, not at its end.
    const e = S.group !== this.group && $('.grp.open', m);
    this.group = S.group;
    if (e) m.scrollTop += e.getBoundingClientRect().top - m.getBoundingClientRect().top - 52; else if (low) m.scrollTop = m.scrollHeight;
  },
  // {line} is new or takes the place of the one with its id; {ideas}, {busy} and {model} replace what was there.
  came(m) {
    if (m.line) { const i = this.lines.findIndex(l => l.id === m.line.id); if (i < 0) this.lines.push(m.line); else this.lines[i] = m.line; }
    if (m.ideas) this.ideas = m.ideas;
    if (m.busy != null) { this.busy = m.busy; if (m.busy) Him.do('think'); else if (Him.want === 'think') Him.do('idle'); }
    if (this.on && m.line?.who === 'bot' && m.line.text) this.talk(m.line.text);
    if (m.model != null) this.model = m.model;
    this.draw();
  },
  tell(name, args) { cmd(name, args).catch(e => { this.lines.push({ id: 'x' + Date.now(), who: 'bot', text: e.message }); this.draw(true); }); },
  listen() {
    this.el.addEventListener('click', e => {
      const k = e.target.closest('[data-joy]')?.dataset.joy;
      if (!k) return;
      if (k === 'close') { this.close(); draw(); } else if (k === 'all') { Object.assign(this.lines.find(l => l.set), { set: 'all', text: 'Here is everything.' }); this.draw(true); $('.gh', this.el)?.focus(); } else this.tell('joybot_do', { id: k.slice(3) });
    });
    const box = () => $('textarea', this.el);
    this.el.addEventListener('submit', e => {
      e.preventDefault();
      if (this.busy) return this.tell('joybot_stop');
      const text = box().value.trim();
      if (!text) return;
      box().value = ''; box().style.height = '';
      this.tell('joybot_say', { text }); this.draw(true);
    });
    this.el.addEventListener('input', e => { const t = box(); if (e.target !== t) return; Him.do('notes', 1600); t.style.height = 'auto'; t.style.height = Math.min(t.scrollHeight, 110) + 'px'; });
    this.el.addEventListener('keydown', e => { if (!e.target.closest('.way')) e.stopPropagation(); if (e.key === 'Escape') { this.close(); draw(); } if (e.key === 'Enter' && !e.shiftKey && !e.isComposing && e.target === box()) { e.preventDefault(); $('form', this.el).requestSubmit(); } });
  }
};

// ---------- Joybot's arrival. His first page is the source (Joy Creator, tasks/design/UI-Joybot-chat-arrival-options.html, 14 Nov 2026)
// with what the owner picked and the app added since (ui/lobby/arrival: Flight, CornerSwoop; ui/lobby/JoybotBody): the drawer drops
// like a curtain, he flies one of the owner's seven paths from his button to his seat, never the same twice running, comes down as a
// rocket, with a plop or skimming in, bounces twice and lifts to his hover. Closed, he swoops home into the button.
// He always moves, whatever the system says about animations: the owner's ruling. Only pictures and light: nothing waits for him.
const Show = (() => {
  const CELL = 85, BX = .475 * CELL, BY = .5396 * CELL, PEG = 32, HOVER = 12, T0 = 80, TAU = Math.PI * 2;
  const lerp = (a, b, t) => a + (b - a) * t, sm = t => (t = clamp(t), t * t * (3 - 2 * t)), io = t => (t = clamp(t), t < .5 ? 4 * t * t * t : 1 - (2 - 2 * t) ** 3 / 2), out = t => 1 - (1 - t) ** 3, rnd = (a, b) => a + Math.random() * (b - a);
  // The owner's own drawing, each path stretched: its start is 0,0 and its end 1000,1000.
  const PATHS = '0,0 -7,41 -10,82 -15,122 -19,163 -22,204 -24,245 -26,286 -28,327 -28,368 -26,409 -18,449 -3,490 19,529 50,567 90,602 138,635 197,662 264,684 340,697 420,698 499,691 575,678 649,661 720,642 788,621 849,594 904,565 952,532 992,496 1026,459 1054,421 1077,382 1092,342 1100,301 1099,260 1076,221 1025,190 950,177 870,179 797,195 735,221 683,252 639,286 601,322 566,359 534,397 504,435 474,473 442,510 410,548 378,585 345,622 311,660 275,696 237,732 196,767 149,801 94,830 21,844 -40,820 -63,780 -65,740 -51,699 -26,661 5,623 42,587 86,552 136,520 190,490 248,462 310,436 376,413 447,393 520,377 596,364 674,354 754,350 834,353 909,366 970,392 1007,428 1020,469 1024,510 1027,550 1026,591 1024,632 1022,673 1021,714 1020,755 1019,796 1019,837 1014,878 1005,918 1002,959 1000,1000|0,0 -17,28 -22,58 -16,87 -5,116 10,144 32,172 70,194 121,208 178,215 237,216 294,210 350,201 404,190 456,176 509,163 563,151 618,141 674,134 732,127 790,125 848,129 904,138 954,153 995,174 1025,199 1043,227 1052,256 1044,286 1026,314 1002,341 971,366 933,388 889,408 840,424 790,439 740,454 688,468 634,480 578,488 521,496 466,505 411,516 357,527 304,540 254,556 207,573 163,593 126,616 94,640 69,667 56,696 59,725 68,754 86,782 114,808 150,832 188,854 230,875 276,893 328,907 382,918 437,928 494,936 551,943 609,948 667,950 726,952 784,952 843,950 900,943 954,932 1005,917 1047,897 1077,872 1093,843 1105,814 1095,785 1065,760 1023,740 969,730 911,732 866,751 851,779 850,809 870,836 903,861 948,880 1000,879 1017,851 1009,856 1006,885 1006,915 1005,944 1010,974 1000,1000|0,0 2,19 5,38 7,56 8,76 9,94 9,114 9,133 9,152 9,171 8,190 7,209 5,228 3,247 1,266 0,284 -1,304 -2,322 -3,342 -3,361 -4,380 -4,399 -4,418 -3,437 -3,456 -3,475 -2,494 -3,513 -3,532 -4,551 -5,570 -5,589 -6,608 -6,627 -7,646 -8,665 -8,684 -9,703 -9,722 -9,741 -8,760 -6,779 -4,798 -3,817 -1,836 1,855 2,874 3,893 4,912 6,931 8,950 4,969 -4,975 -5,956 -4,937 -2,918 2,899 15,882 25,899 40,917 67,930 100,938 136,938 169,930 201,922 235,915 271,912 308,912 343,918 376,925 410,933 443,941 476,948 510,956 545,961 581,964 617,966 654,966 690,962 723,955 755,945 784,934 812,922 848,919 882,926 913,936 943,946 975,956 1009,962 1045,963 1073,952 1055,942 1024,951 998,962 1000,981 1000,1000|0,0 7,34 8,68 11,102 16,136 26,169 37,203 51,236 69,268 93,300 120,331 150,361 185,390 227,417 276,439 333,457 398,462 462,453 512,432 523,400 490,371 436,351 373,342 310,351 256,370 213,396 181,426 166,459 167,493 175,526 192,559 214,591 244,622 280,650 322,676 368,700 420,721 478,738 540,749 606,753 672,749 731,735 784,714 831,690 870,663 904,634 931,602 953,570 971,538 983,504 985,470 977,437 950,406 905,382 852,361 792,347 726,345 663,355 604,370 553,391 509,417 473,445 443,476 417,507 394,539 376,572 363,605 355,638 351,672 353,706 359,740 374,773 400,804 433,834 471,862 509,890 549,916 598,939 652,959 710,975 773,986 839,984 896,968 941,942 977,914 999,882 1006,848 1010,814 1006,781 995,799 989,833 988,867 994,901 993,935 1002,968 1000,1000|0,0 -5,18 -6,37 -5,56 -3,74 -1,93 2,111 5,130 9,148 13,166 18,185 25,203 34,221 42,239 53,257 66,274 83,291 106,305 136,316 170,322 206,323 241,318 272,309 298,296 324,282 347,268 368,253 387,237 408,222 431,208 455,194 480,180 507,168 539,159 573,153 610,152 646,155 678,163 705,176 728,190 748,206 763,222 773,240 779,259 781,277 780,296 778,314 773,333 768,351 763,370 757,388 751,406 746,424 743,443 741,462 738,480 737,499 739,517 750,535 767,551 792,565 826,567 859,559 886,547 911,533 936,520 962,507 994,499 1027,506 1048,521 1061,538 1066,556 1068,575 1067,594 1064,612 1059,630 1054,649 1052,667 1049,686 1045,704 1041,723 1038,741 1033,760 1028,778 1023,796 1019,815 1014,833 1010,852 1008,870 1005,889 1002,907 1000,926 998,944 998,963 1001,982 1000,1000|0,0 22,18 73,28 126,35 180,39 234,43 288,47 343,50 397,54 451,56 506,57 560,57 615,56 670,54 724,52 779,51 833,52 888,54 942,58 993,67 1036,84 1059,109 1070,136 1064,163 1044,188 1014,211 977,232 934,248 888,263 840,277 792,289 742,300 691,311 640,321 590,331 539,342 489,353 439,364 390,375 341,388 294,402 249,418 207,435 167,454 130,474 100,497 72,521 56,547 51,574 50,602 50,630 54,657 63,684 74,711 86,738 102,764 117,791 134,817 153,843 175,868 198,893 226,916 260,938 302,956 346,972 394,985 443,998 493,1008 544,1019 596,1027 650,1031 704,1033 758,1030 811,1022 860,1010 907,996 951,980 991,961 1025,940 1056,917 1080,892 1097,866 1107,839 1110,812 1104,784 1078,761 1032,757 1008,781 1002,809 996,836 996,864 995,891 994,919 995,946 996,974 1000,1000|0,0 -1,15 -3,29 -4,44 -5,58 -6,73 -7,88 -8,102 -9,117 -9,132 -10,146 -10,161 -10,176 -10,190 -10,205 -10,219 -10,234 -10,249 -9,263 -9,278 -9,293 -9,307 -9,322 -8,336 -8,351 -8,366 -7,380 -6,395 -5,410 -4,424 -4,439 -2,454 -1,468 0,483 2,497 4,512 5,526 7,541 9,556 10,570 12,585 14,600 16,614 17,629 19,643 21,658 23,673 25,687 28,702 30,716 32,731 35,746 38,760 41,775 44,789 48,804 52,818 56,833 61,847 67,862 74,876 82,890 91,904 102,917 116,930 132,943 152,954 175,963 200,970 228,977 255,982 283,988 312,992 341,995 371,997 401,998 431,998 461,998 491,998 520,997 550,997 580,996 610,996 640,997 670,998 700,998 730,998 760,999 790,999 820,1000 850,1000 880,1000 910,1000 940,1000 970,1000 1000,1000'.split('|').map(p => p.split(' ').map(q => q.split(',').map(n => n / 1000)));
  let went = -1, el = null, raf = 0, end = null;

  // --- the line he flies: x, y and heading (0 = up) at a share of its length
  function line(P) {
    const o = [];
    P.forEach((b, i) => {
      if (i === P.length - 1) return o.push(b);
      const a = P[Math.max(0, i - 1)], c = P[i + 1], d = P[Math.min(P.length - 1, i + 2)];
      for (const t of [0, .5]) o.push([0, 1].map(j => .5 * (2 * b[j] + (c[j] - a[j]) * t + (2 * a[j] - 5 * b[j] + 4 * c[j] - d[j]) * t * t + (3 * b[j] - a[j] - 3 * c[j] + d[j]) * t * t * t)));
    });
    const L = [0], H = [];
    for (let i = 1; i < o.length; i++) L.push(L[i - 1] + Math.hypot(o[i][0] - o[i - 1][0], o[i][1] - o[i - 1][1]));
    o.forEach((_, i) => {
      const a = o[Math.max(0, i - 1)], b = o[Math.min(o.length - 1, i + 1)];
      let h = Math.atan2(b[1] - a[1], b[0] - a[0]) * 180 / Math.PI + 90;
      if (i) h -= Math.round((h - H[i - 1]) / 360) * 360;
      H.push(h);
    });
    const total = L.at(-1) || 1;
    const at = u => {
      const d = clamp(u) * total;
      let lo = 0, hi = L.length - 1;
      while (hi - lo > 1) { const m = (lo + hi) >> 1; if (L[m] < d) lo = m; else hi = m; }
      const f = (d - L[lo]) / ((L[hi] - L[lo]) || 1);
      return [lerp(o[lo][0], o[hi][0], f), lerp(o[lo][1], o[hi][1], f), lerp(H[lo], H[hi], f)];
    };
    return { at, total };
  }
  // The last steep stretch, where his thrusters fire: late in the way or low over the ground, and over before the end.
  function steep(at, ground, top) {
    const N = 200, down = [], ys = [];
    for (let i = 0; i <= N; i++) { const p = at(Math.min(i / N, .994)), q = at(Math.min(i / N + .006, 1)); down.push((q[1] - p[1]) / (Math.hypot(q[0] - p[0], q[1] - p[1]) || 1)); ys.push(p[1] + PEG); }
    for (let k = N; k > 0;) {
      while (k > 0 && down[k] <= .72) k--;
      if (k <= 0) break;
      const e = k;
      while (k > 0 && down[k - 1] > .55) k--;
      const s = k--, fe = e / N, fs = s / N;
      if (fe - fs < .035 || fe <= .3 || (fe < .8 && ground - ys[e] >= .22 * (ground - top))) continue;
      const b = Math.min(fe - .015, .965), a = Math.max(fs, b - .25);
      if (b - a >= .03) return { a, b, hover: 1 - b > .12 };
    }
    return null;
  }
  const blur = (v, half) => { for (let n = 0; n < 2; n++) v = v.map((_, i) => { let s = 0, c = 0; for (let k = Math.max(0, i - half); k <= Math.min(v.length - 1, i + half); k++) { s += v[k]; c++; } return s / c; }); return v; };
  const SOFT = [[0, 1.14, .86, 0], [110, .96, 1.05, 0], [220, 1.02, .98, 0], [300, 1, 1, 0]], TWICE = [[0, 1.3, .72, 0], [110, .86, 1.18, -8], [250, .95, 1.06, -22], [390, 1.2, .82, 0], [470, .96, 1.05, 0], [560, 1, 1, 0]];

  // --- the whole flight, planned at once: S his button, E his body's middle on the seat
  function plan(S, E) {
    let i;
    do i = Math.floor(Math.random() * PATHS.length); while (i === went);
    went = i;
    const way = ['rocket', 'plop', 'skim'][Math.floor(Math.random() * 3)], rocket = way === 'rocket', skim = way === 'skim', ex = E.x + (skim ? 70 : 0);
    const { at, total } = line(PATHS[i].map(([u, v]) => [S.x + u * (ex - S.x), S.y + v * (E.y - S.y)]));
    const leg = rocket ? { a: .7, b: .95 } : skim ? null : steep(at, E.y + PEG, S.y);
    const speed = u => {
      const s = u < .08 ? .45 + .55 * sm(u / .08) : 1;
      if (!leg) return u > .88 && skim ? lerp(1, .6, sm((u - .88) / .12)) : s;
      if (u > leg.b) return rocket ? .16 : leg.hover ? lerp(.24, .6, sm((u - leg.b) / .06)) : lerp(.24, 1.15, sm((u - leg.b) / (1 - leg.b)));
      return u < leg.a ? s : Math.min(s, lerp(1, rocket ? .16 : .24, sm((u - leg.a) / (leg.b - leg.a))));
    };
    const W = [0];
    for (let k = 1; k <= 240; k++) W.push(W[k - 1] + 1 / 240 / speed((k - .5) / 240));
    const part = f => { const t = clamp(f) * W[240]; let lo = 0, hi = 240; while (hi - lo > 1) { const m = (lo + hi) >> 1; if (W[m] < t) lo = m; else hi = m; } return (lo + (t - W[lo]) / (W[hi] - W[lo])) / 240; };
    const dur = Math.round(clamp(total / 1.55, 650, 1700) * W[240]);
    // Where the path turns back on itself he comes toward us, up to 2.8 times his size; near the ground he is his own size.
    const chord = Math.atan2(E.y - S.y, ex - S.x) * 180 / Math.PI + 90, back = blur(Array.from({ length: 201 }, (_, k) => .5 - .5 * Math.cos((at(k / 200)[2] - chord) * Math.PI / 180)), 14), n = Math.floor(dur / 8) + 2;
    const near = blur(Array.from({ length: n }, (_, k) => {
      const u = part(k * 8 / dur), low = sm(1 - clamp((E.y - at(u)[1] - 40) / 220)), burn = leg ? sm((u - leg.a + .14) / .1) : 0;
      return 2.5 * back[Math.round(u * 200)] * sm((u - .1) / .12) * (1 - Math.max(low, burn));
    }), 9).map((v, k) => 1 + v * sm((n - 1 - k) / 12));
    const flip = rocket ? .72 : way === 'plop' ? .94 : .86, h0 = at(.1)[2], hf = at(flip)[2], up = Math.round(hf / 360) * 360;
    const turn = u => u < .1 ? lerp(-360, h0, io(u / .1)) : u < flip ? at(u)[2] : rocket ? lerp(hf, up, io((u - flip) / .12)) : lerp(hf, up - (skim ? 14 : 0), io((u - flip) / (1 - flip)));
    const lands = (rocket ? 300 : 560) + (skim ? 640 : 0), tLand = T0 + dur;
    let face = 1, last = null;
    const fly = t => {
      const u = part((t - T0) / dur), [x, y] = at(u), burst = leg && u >= leg.a && u <= leg.b, after = leg && u > leg.b && !rocket;
      // near the ground, and before he fires, he rights himself
      const right = u > .3 ? Math.max(sm(1 - clamp((E.y - y - 20) / 130)), leg ? sm((u - leg.a + .08) / .08) : 0) : 0, r = turn(u);
      const vx = last ? (x - last.x) / Math.max(1, t - last.t) : 0;
      last = { x, t };
      if (right > .5 && Math.abs(vx) > .06) face = vx < 0 ? -1 : 1;
      const sp = Math.sin(Math.PI * u), f = (t - T0) / 8, k = clamp(Math.floor(f), 0, n - 2), drop = after && !leg.hover;
      return {
        x, y, face, r: lerp(r, Math.round(r / 360) * 360, right), sx: burst ? 1.04 : drop ? .95 : 1 - .07 * sp, sy: burst ? .96 : drop ? 1.07 : 1 + .1 * sp,
        s: lerp(.35, 1, out(clamp((t - T0) / 160))) * lerp(near[k], near[k + 1], f - k), spin: u < .1 ? Math.floor((t - T0) / 55) % 10 : 0,
        mode: burst ? 'burst' : after ? leg.hover ? 'hover' : 'coast' : 'fly', k: burst ? 1 - .6 * (u - leg.a) / (leg.b - leg.a) : 0
      };
    };
    const land = raw => {
      const sk = clamp((raw - 120) / 520), slide = skim ? 70 * (1 - io(sk)) : 0, lt = !skim ? raw : raw < 120 ? raw : Math.max(0, raw - 640), K = rocket ? SOFT : TWICE, skid = slide > 1 && raw > 100;
      let q = [0, 1, 1, 0];
      for (let j = 0; j < K.length - 1; j++) if (lt >= K[j][0] && lt < K[j + 1][0]) { const f = sm((lt - K[j][0]) / (K[j + 1][0] - K[j][0])); q = K[j].map((v, m) => lerp(v, K[j + 1][m], f)); }
      if (skid) face = -1; else if (raw > (skim ? 660 : 220)) face = 1;
      return { x: E.x + slide, y: E.y + q[3] - (HOVER - 4) * sm((raw - lands) / 320), r: skim ? -12 * Math.sin(Math.PI * sk) : 0, face, sx: q[1], sy: q[2], s: 1, spin: 0, mode: skid ? 'skid' : 'calm', down: true };
    };
    return { settled: tLand + lands + 360, at: t => t < T0 ? null : Object.assign(t < tLand ? fly(t) : land(t - tLand), { way }) };
  }

  // --- his light: one streak of himself in hot pink and warm white, rings off his thruster, sparks, glints, the flash where he lands
  const EVERY = { ring: { burst: 34, fly: 150, hover: 230, calm: 1100 }, spark: { burst: 9, fly: 20, skid: 14, hover: 40, coast: 70 } }, WARM = { calm: 0, coast: .45, skid: .7, hover: .7 }, GLOW = { fly: .45, skid: .5, hover: .5, coast: .15, calm: .28 };
  function light(g, W, H) {
    const D = g.canvas.width / W, trail = document.createElement('canvas'), tg = trail.getContext('2d'), due = { ring: 0, spark: 0, glint: 0 };
    trail.width = g.canvas.width; trail.height = g.canvas.height;
    let rings = [], sparks = [], glints = [], flash = null, last = null, v = { x: 0, y: 0 }, heat = 0, landed = false;
    return (t, p, E) => {
      const ms = clamp(last ? t - last.t : 16, 1, 60), dt = ms / 1000, th = p.r * Math.PI / 180, dn = { x: -Math.sin(th), y: Math.cos(th) }, peg = { x: p.x + dn.x * PEG * p.s, y: p.y + dn.y * PEG * p.s }, m = p.mode, S = Math.sqrt(p.s), calm = m === 'calm';
      if (last) { const k = Math.min(1, dt * 18); v.x += ((p.x - last.x) / dt - v.x) * k; v.y += ((p.y - last.y) / dt - v.y) * k; }
      const want = WARM[m] ?? 1;
      heat += (want - heat) * Math.min(1, dt * (want < heat ? 1.6 : 6));
      for (const k in due) due[k] += ms;
      if (due.ring >= (EVERY.ring[m] ?? 1e9) && rings.length < 60) {
        const b = m === 'burst' ? 1.8 + 1.4 * p.k : calm ? .4 : .6, f = rnd(.25, 1) * S;
        due.ring = 0;
        rings.push({ x: peg.x, y: peg.y, vx: dn.x * (10 + 14 * b) + v.x * .02, vy: dn.y * (10 + 14 * b) + v.y * .02, age: 0, life: calm ? 1300 : 560 + 300 * Math.min(b, 2.5), r: (3 + 1.6 * b) * f, grow: (9 + 9 * Math.min(b, 3)) * f, th, calm });
      }
      for (const every = EVERY.spark[m] ?? 900; due.spark >= every && sparks.length < 160; due.spark -= every) {
        if (m === 'skid') { sparks.push({ x: peg.x + rnd(-4, 4), y: peg.y, vx: -v.x * .35 + rnd(30, 130), vy: rnd(-90, -15), g: 520, age: 0, life: rnd(260, 480), s: rnd(.8, 1.8) }); continue; }
        const a = rnd(-.7, .7), sp = m === 'burst' ? rnd(80, 230) : rnd(25, 110), x = dn.x * Math.cos(a) - dn.y * Math.sin(a), y = dn.x * Math.sin(a) + dn.y * Math.cos(a);
        sparks.push({ x: peg.x + rnd(-3, 3), y: peg.y + rnd(-3, 3), vx: x * sp + v.x * .15, vy: y * sp + v.y * .15, g: calm ? -30 : 240, age: 0, life: calm ? 900 : rnd(240, 560), s: (calm ? rnd(.6, 1) : rnd(.8, 2.2)) * S });
      }
      if ((m === 'fly' || m === 'burst') && due.glint >= 70) { due.glint = 0; if (Math.random() < .65) glints.push({ x: peg.x + rnd(-10, 10) - v.x * .02, y: peg.y + rnd(-8, 8) - v.y * .02, age: 0, life: rnd(300, 460), s: rnd(3, 7) * S, a: rnd(0, .8) }); }
      if (p.down && !landed) {
        const b = { plop: 1, rocket: .6, skim: .4 }[p.way];
        landed = true; flash = { x: peg.x, y: peg.y, age: 0, s: b };
        for (let i = 0; i < 18 * b; i++) sparks.push({ x: peg.x + rnd(-6, 6), y: peg.y, vx: (Math.random() < .5 ? -1 : 1) * rnd(60, 240) * b, vy: rnd(-160, -30) * b, g: 620, age: 0, life: rnd(300, 600), s: rnd(1, 2.4) });
      }
      g.setTransform(1, 0, 0, 1, 0, 0); g.clearRect(0, 0, g.canvas.width, g.canvas.height); g.setTransform(D, 0, 0, D, 0, 0);
      tg.setTransform(1, 0, 0, 1, 0, 0); tg.globalAlpha = 1; tg.globalCompositeOperation = 'destination-out'; tg.fillStyle = `rgba(0,0,0,${1 - .0015 ** dt})`; tg.fillRect(0, 0, trail.width, trail.height); tg.globalCompositeOperation = 'source-over';
      const me = tinted();
      if (me && last && !calm && Math.hypot(v.x, v.y) > 300) {
        const n = clamp(Math.ceil(Math.hypot(p.x - last.x, p.y - last.y) / 6), 1, 6);
        tg.globalAlpha = Math.min(.45, .3 * heat / Math.sqrt(n));
        for (let i = 1; i <= n; i++) { const q = i / n, s = lerp(last.s, p.s, q); tg.setTransform(D, 0, 0, D, lerp(last.x, p.x, q) * D, lerp(last.y, p.y, q) * D); tg.rotate(lerp(last.r, p.r, q) * Math.PI / 180); tg.scale(p.face * s, s); tg.drawImage(me, -BX, -BY, CELL, CELL); }
      }
      last = { t, x: p.x, y: p.y, r: p.r, s: p.s };
      g.globalCompositeOperation = 'screen'; g.globalAlpha = clamp(heat * 1.5); g.drawImage(trail, 0, 0, W, H); g.globalAlpha = 1; g.globalCompositeOperation = 'lighter';
      if (calm) { const a = (1 - heat) * (.2 + .06 * Math.sin(t / 2400 * TAU)); g.save(); g.translate(E.x, E.y + PEG + 2); g.scale(1, .3); spot(g, 0, 0, 34, [[0, `rgba(255,70,200,${a})`], [1, '#ff46c800']]); g.restore(); }
      const young = L => L.filter(q => (q.age += ms) < q.life);
      rings = young(rings);
      for (const q of rings) {
        const f = q.age / q.life, R = q.r + q.grow * (1 - (1 - f) ** 2), a = (1 - f) ** 1.6 * (q.calm ? .55 : 1), hot = Math.max(0, 1 - f * 2.2);
        q.x += q.vx * dt; q.y += q.vy * dt; q.vx *= .3 ** dt; q.vy *= .3 ** dt;
        g.beginPath(); g.ellipse(q.x, q.y, R, R * .3, q.th, 0, TAU);
        g.lineWidth = 5 + 8 * f; g.strokeStyle = `rgba(255,40,190,${a * .2})`; g.stroke();
        g.lineWidth = 2 + 1.2 * f; g.strokeStyle = `rgba(255,${70 + 110 * hot},${200 + 45 * hot},${a * (.55 + .4 * hot)})`; g.stroke();
      }
      const glow = m === 'burst' ? .65 + .5 * p.k : GLOW[m];
      spot(g, peg.x, peg.y, (12 + 22 * glow) * p.s, [[0, `rgba(255,235,250,${.5 * glow})`], [.3, `rgba(255,60,200,${.35 * glow})`], [1, '#ff28b400']]);
      sparks = young(sparks);
      for (const q of sparks) { const f = q.age / q.life, c = Math.max(0, 1 - f * 2.5); q.vy += q.g * dt; q.vx *= .4 ** dt; q.vy *= .6 ** dt; q.x += q.vx * dt; q.y += q.vy * dt; g.fillStyle = `rgba(255,${80 + 170 * c},${200 + 50 * c},${(1 - f) ** 2})`; g.beginPath(); g.arc(q.x, q.y, q.s * (1 - f * .5), 0, TAU); g.fill(); }
      glints = young(glints);
      for (const q of glints) { const k = Math.sin(Math.PI * q.age / q.life); g.fillStyle = `rgba(255,220,245,${.9 * k})`; g.beginPath(); for (let i = 0; i < 8; i++) { const R = q.s * k * (i % 2 ? .3 : 1.6), a = q.a + i * Math.PI / 4; g.lineTo(q.x + Math.sin(a) * R, q.y + Math.cos(a) * R); } g.fill(); }
      if (flash && (flash.age += ms) < 320) {
        const f = flash.age / 320, R = (10 + 60 * flash.s) * out(f), a = (1 - f) * (.9 * flash.s + .1);
        g.save(); g.translate(flash.x, flash.y); g.scale(1, .28);
        spot(g, 0, 0, R + 1, [[0, `rgba(255,240,250,${a * .8})`], [.6, `rgba(255,70,200,${a * .5})`], [1, '#ff3cbe00']]);
        g.lineWidth = 3; g.strokeStyle = `rgba(255,150,225,${a})`; g.beginPath(); g.arc(0, 0, R * 1.1, 0, TAU); g.stroke(); g.restore();
      }
      g.globalCompositeOperation = 'source-over';
      return heat;
    };
  }
  const spot = (g, x, y, r, stops) => { const f = g.createRadialGradient(x, y, 0, x, y, r); stops.forEach(s => f.addColorStop(...s)); g.fillStyle = f; g.beginPath(); g.arc(x, y, r, 0, TAU); g.fill(); };
  // His home pose as one color: hot pink in the darks, a warm white in the lights. Made once.
  let tint = null, pic = null;
  function tinted() {
    if (tint) return tint;
    if (!pic) { pic = new Image(); pic.src = '/pack/7e6d0936e9.webp'; }
    if (!pic.complete || !pic.naturalWidth) return null;
    tint = document.createElement('canvas'); tint.width = tint.height = 200;
    const x = tint.getContext('2d');
    x.drawImage(pic, 0, 0, 200, 200, 0, 0, 200, 200);
    const d = x.getImageData(0, 0, 200, 200), p = d.data;
    for (let i = 0; i < p.length; i += 4) { const l = clamp(((.3 * p[i] + .59 * p[i + 1] + .11 * p[i + 2]) / 255 - .12) / .76); p[i] = 255; p[i + 1] = 30 + 216 * l; p[i + 2] = 170 + 35 * l; }
    x.putImageData(d, 0, 0);
    return tint;
  }

  // --- the layer he flies on, over everything and never in the way of a hand
  function layer() {
    stop();
    el = document.createElement('div'); el.id = 'show'; el.setAttribute('aria-hidden', 'true');
    el.innerHTML = '<svg width="0" height="0"><filter id="heat" x="-30%" y="-30%" width="160%" height="160%" color-interpolation-filters="sRGB"><feTurbulence type="fractalNoise" baseFrequency=".05 .12" numOctaves="2" seed="5" result="n"/><feDisplacementMap in="SourceGraphic" in2="n" scale="12" xChannelSelector="R" yChannelSelector="G"/></filter></svg><i class="hz"></i><i class="hz"></i><i class="hz"></i><canvas></canvas><i class="him"></i>';
    document.body.append(el);
    const c = $('canvas', el), D = Math.min(2, devicePixelRatio || 1);
    c.width = innerWidth * D; c.height = innerHeight * D;
    return { him: $('.him', el), hz: [...el.querySelectorAll('.hz')], g: c.getContext('2d') };
  }
  const put = (him, p) => {
    him.style.transform = `translate(${p.x - BX}px,${p.y - BY}px) rotate(${p.r}deg) scale(${p.s})`;
    him.style.setProperty('--sq', `${p.face * p.sx} ${p.sy}`);
    him.style.setProperty('--f', p.spin ? `${-(p.spin % 8) * CELL}px ${-Math.floor(p.spin / 8) * CELL}px` : '0 0');
  };
  function stop() { cancelAnimationFrame(raf); el?.remove(); el = null; const f = end; end = null; f?.(); }
  const loop = f => { const t0 = performance.now(), go = now => { if (f(Math.max(0, now - t0)) !== false) raf = requestAnimationFrame(go); }; go(t0); };
  const mid = r => ({ x: r.left + r.width / 2, y: r.top + r.height / 2 });
  addEventListener('resize', stop);      // his way was measured for the old window: he is simply there

  return {
    CELL, lerp, io, sm, rnd, stop,
    // Everything that takes time is done once while nothing happens, so that his first coming is as smooth as the later ones.
    warm() {
      tinted();
      Him.load();
      pic.decode().then(() => {
        if (el || !tinted()) return;                 // he is out already
        // His light and the bent air are drawn once where nobody sees them: a corner, a hundredth strong, three frames.
        const { him, hz, g } = layer(), mine = el;
        him.style.opacity = .01;
        hz.forEach(h => { h.style.opacity = .01; });
        light(g, innerWidth, innerHeight)(0, { x: 0, y: 0, r: 0, s: 1, face: 1, mode: 'fly' }, { x: 0, y: 0 });
        mine.style.opacity = .01;
        let n = 3;
        const next = () => { if (el === mine) n-- ? requestAnimationFrame(next) : stop(); };
        next();
      }, () => {});
    },
    // From his button to his seat; landed() once he sits. The last of his light goes out after that.
    come(button, seat, landed) {
      const { him, hz, g } = layer(), s = seat.getBoundingClientRect(), E = { x: s.left + s.width / 2, y: s.bottom - 4 - PEG }, F = plan(mid(button.getBoundingClientRect()), E), shine = light(g, innerWidth, innerHeight), was = [];
      let sat = false;
      const sit = () => { if (!sat) { sat = true; landed(); } };
      end = sit;
      loop(t => {
        const p = F.at(t), over = t - F.settled;
        if (over >= 0) sit();
        him.hidden = !p || sat;
        if (!p) return;
        put(him, p);
        const heat = shine(t, p, E);
        // the air bends where he has just been
        if (p.mode !== 'calm') { const th = p.r * Math.PI / 180; was.unshift([p.x - Math.sin(th) * PEG * p.s, p.y + Math.cos(th) * PEG * p.s, p.s]); was.length = Math.min(was.length, 14); }
        hz.forEach((h, i) => { const w = was[i * 6]; h.style.opacity = w ? heat * (1 - i / 3) : 0; if (w) h.style.transform = `translate(${w[0] - 30}px,${w[1] - 30}px) scale(${.9 * w[2]})`; });
        if (over > 1200) el.style.opacity = 1 - clamp((over - 1200) / 500);
        if (over > 1700) { stop(); return false; }
      });
    },
    // Home into the button: a crouch, one big arc toward you, a plop. A press anywhere skips to the landing. home() as he touches it.
    go(from, button, home) {
      const WIND = 350, LAND = 2150, { him, g } = layer(), S = mid(from), B = mid(button.getBoundingClientRect()), W = Math.min(innerWidth, 900), H = innerHeight, m = 24, puffs = [], D = g.canvas.width / innerWidth;
      const A = { x: clamp(S.x - .42 * W, m, innerWidth - m), y: clamp(S.y - .24 * H, m, H - m) }, C = { x: clamp(B.x - .56 * W, m, innerWidth - m), y: clamp(B.y - .335 * H, m, H - m) }, l = Math.hypot(A.x - S.x, A.y - S.y) || 1;
      const bez = (u, k) => { const n = 1 - u; return n * n * n * S[k] + 3 * n * n * u * A[k] + 3 * n * u * u * C[k] + u * u * u * B[k]; };
      let skip = 0, now = 0, there = false;
      const hurry = () => { if (now < LAND) skip += LAND - now; }, arrive = () => { if (!there) { there = true; home(); } };
      end = () => { removeEventListener('pointerdown', hurry); arrive(); };
      addEventListener('pointerdown', hurry);
      loop(t => {
        now = t += skip;
        g.setTransform(1, 0, 0, 1, 0, 0); g.clearRect(0, 0, g.canvas.width, g.canvas.height); g.setTransform(D, 0, 0, D, 0, 0);
        if (t < WIND) {
          const s = Math.sin(Math.PI * t / WIND);
          put(him, { x: S.x + (S.x - A.x) / l * 10 * s, y: S.y + (S.y - A.y) / l * 10 * s + 7 * s, r: 0, s: 1, face: 1, sx: 1 + .08 * s, sy: 1 - .1 * s });
        } else if (t < LAND) {
          const k = (t - WIND) / (LAND - WIND), u = io(k), n = 1 - u, w = sm((k - .55) / .45), dx = 3 * n * n * (A.x - S.x) + 6 * n * u * (C.x - A.x) + 3 * u * u * (B.x - C.x);
          const r = clamp(12.4 * dx / W, -20, 20) * sm(u / .12) * (1 - sm((u - .8) / .2)), s = (1 - w) * (1 + 1.5 * Math.sin(Math.PI * k)) + w * .5, x = bez(u, 'x'), y = bez(u, 'y');
          put(him, { x, y, r, s, face: 1, sx: 1, sy: 1 });
          // one unbroken line, however fast he goes
          const p = [x - Math.sin(r * Math.PI / 180) * PEG * s, y + Math.cos(r * Math.PI / 180) * PEG * s, t, s], q = puffs.at(-1) || p, gaps = clamp(Math.ceil(Math.hypot(p[0] - q[0], p[1] - q[1]) / 5), 1, 12);
          for (let i = 1; i <= gaps; i++) puffs.push(p.map((v, j) => lerp(q[j], v, i / gaps)));
        } else {
          const v = clamp((t - LAND) / 700), q = Math.exp(-6 * v) * Math.cos(v * 18) * (1 - sm((v - .85) / .15)), R = 10 + 46 * v;
          arrive();
          put(him, { x: B.x, y: B.y, r: 0, s: .5, face: 1, sx: 1 + .22 * q, sy: 1 - .22 * q });
          him.style.opacity = 1 - sm((v - .35) / .3);
          g.beginPath(); g.ellipse(B.x, B.y + PEG * .5, R, R * .36, 0, 0, TAU);
          g.lineWidth = 6; g.strokeStyle = `rgba(204,39,255,${.3 * (1 - v)})`; g.stroke();
          g.lineWidth = 2; g.strokeStyle = `rgba(228,155,255,${1 - v})`; g.stroke();
        }
        while (puffs.length && t - puffs[0][2] > 280) puffs.shift();
        for (const [x, y, at, s] of puffs) { const f = (t - at) / 280, a = (1 - f) ** 2; spot(g, x, y, (8 - 2 * f) * s, [[0, `rgba(255,${190 + 50 * (1 - f)},240,${a})`], [.35, `rgba(255,40,190,${.45 * a})`], [1, '#ff28be00']]); }
        if (t > LAND + 700) { stop(); return false; }
      });
    }
  };
})();
// On his seat: he hovers a little over it, drifts, leans, glances, and now and then his thruster puffs. What he does shows what is going
// on: he thinks while he works, takes notes while you type, talks when he answers. His pictures are /joybot.webp, a row for each act
// (row, frames a second, way in, what goes on, way out, only once); without that file he keeps his home pose and still moves.
const Him = {
  ACTS: { idle: [0, 8, [], [1, 2, 3, 4, 5, 6, 7, 8, 9], []], talk: [1, 6, [0, 1, 2], [3, 4, 5, 6], [2, 1, 0]], think: [2, 8, [0, 1], [2, 3, 4, 5, 6, 7, 8, 9], [1, 0]], notes: [3, 8, [0, 1, 2], [3, 4, 5, 6, 7, 8], [2, 1, 0]], salute: [4, 8, [0, 1, 2], [3, 4, 5, 5, 6, 6, 6, 7, 7, 8, 9, 3], [2, 1, 0], 1], bow: [5, 8, [0, 1, 2, 3], [4, 5, 6, 6, 6, 7], [8, 9, 0], 1] },
  el: null, act: 'idle', want: 'idle', until: 0, sheet: 0, raf: 0,
  sit(seat, greet) {
    this.leave();
    this.el = document.createElement('i'); this.el.className = 'him'; seat.append(this.el);
    this.load();
    const now = performance.now();
    Object.assign(this, { act: 'idle', want: greet ? Math.random() < .5 ? 'salute' : 'bow' : 'idle', until: 0, film: [], at: 0, since: now, puffed: now, habit: null, was: null });
    const go = t => { this.raf = requestAnimationFrame(go); if (!document.hidden) this.frame(t); };
    this.raf = requestAnimationFrame(go);
  },
  // Kept, and unpacked before it is first shown. Without the file he keeps his home pose.
  load() {
    if (this.sheet) return;
    this.sheet = 1; this.pic = new Image(); this.pic.src = '/joybot.webp';
    this.pic.decode().then(() => { this.sheet = 2; }, () => {});
  },
  leave() { cancelAnimationFrame(this.raf); this.el?.remove(); this.el = null; },
  // act, and for how long; without a time until something else is wanted
  do(act, ms = 0) { this.want = act; this.until = ms ? performance.now() + ms : 0; },
  step(now) {
    this.at = now;
    if (!this.film.length) {
      const [row, , , on, leave, once] = this.ACTS[this.act];
      if (once && this.want === this.act) this.want = 'idle';
      if (this.want === this.act) this.film = on.map(i => [row, i]);
      else {
        const [r, , come, goes] = this.ACTS[this.want];
        this.film = [...leave.map(i => [row, i]), ...come.map(i => [r, i]), ...goes.map(i => [r, i])];
        this.act = this.want; this.since = now; this.was = this.pose;
      }
    }
    const [row, i] = this.film.shift();
    if (this.sheet !== 2) return;
    this.el.classList.add('acts');
    this.el.style.setProperty('--f', `${-i * Show.CELL}px ${-row * Show.CELL}px`);
  },
  frame(now) {
    const { lerp, io, sm, rnd } = Show, wave = (t, n) => Math.sin(Math.PI * 2 * t / n);
    if (this.until && now > this.until) this.do('idle');
    if (now - this.at > 1000 / this.ACTS[this.act][1]) this.step(now);
    const t = now / 1000, tk = (now - this.since) / 1000, a = this.act, calm = { notes: .6, think: .8 }[a] || 1, low = Math.max(0, wave(t + .28, 2.9));
    const p = { x: 2.6 * calm * wave(t, 5.2), y: 3.4 * calm * wave(t + .28, 2.9), r: 3 * calm * wave(t + 1.3, 5.2), sx: 1 + .025 * low * low, sy: 1 - .025 * low * low };
    if (a === 'talk') { p.r -= 2.5; p.y -= 1.6 * Math.abs(wave(tk, .45)); }
    if (a === 'notes') { p.r -= 1.5; p.y -= .6 * wave(tk, .2); }
    if (a === 'think') { p.x += 7 * wave(tk, 4); p.r += 3 * wave(tk + 1, 4); }
    if (a === 'salute' || a === 'bow') p.y -= 4 * Math.sin(Math.PI * Math.min(1, tk / .8));
    if (a === 'idle') {
      if (!this.habit || now > this.habit.end) { const kind = Math.floor(rnd(0, 5)), at = now + rnd(2500, 6500); this.habit = { kind, at, end: at + [1100, 1100, 550, 1300, 1300][kind], dir: Math.random() < .5 ? -1 : 1 }; }
      const h = this.habit, u = (now - h.at) / (h.end - h.at), b = Math.sin(Math.PI * u);
      if (u > 0) {
        if (h.kind === 0) p.r += 7 * h.dir * Math.min(1, b * 1.6);                                                                                  // a glance
        else if (h.kind === 1) { const f = u < .25 ? io(u / .25) : 1 - io((u - .25) / .75); p.x += 8 * h.dir * f; p.r += 4 * h.dir * f; }           // a dart
        else if (h.kind === 2) p.y -= 6 * b;                                                                                                        // a hop
        else { p.y -= 4 * (u < .18 ? 1 - (1 - u / .18) ** 3 : 1 - io((u - .18) / .82)); if (!h.done) { h.done = 1; this.ring(1.15, .9); } }          // a puff
      }
    }
    if (this.was && tk < .35) for (const k in p) p[k] = lerp(this.was[k], p[k], sm(tk / .35)); else this.pose = p;
    this.el.style.transform = `translate(${p.x}px,${p.y}px) rotate(${p.r}deg)`;
    this.el.style.setProperty('--sq', `${p.sx} ${p.sy}`);
    if (now - this.puffed > 1100) this.ring(rnd(.3, 1), .55);
  },
  ring(size, strong) {
    const r = document.createElement('i');
    this.puffed = performance.now(); r.className = 'rg'; this.el.parentNode.append(r);
    r.animate([{ transform: `scale(${size * .25})`, opacity: strong }, { transform: `translateY(9px) scale(${size})`, opacity: 0 }], { duration: 1300, easing: 'cubic-bezier(.2,.7,.4,1)' }).onfinish = () => r.remove();
  }
};

// ---------- the page for controllers and pads (hub.js) asks and answers through this window.
window.hubCmd = (name, args) => cmd(name, args);
window.hubColor = () => C.color;
// The strip of devices is only hidden, never taken out: a frame that moves in the page starts anew.
window.hubMaking = yes => document.body.classList.toggle('making', yes);
function leavePads() { try { $('#pads')?.contentWindow?.hubLeave?.(); } catch { /* it had not opened yet */ } }

// ---------- one press, taken in this window while it is in front. Named as the engine names keys.
const CODES = { BracketLeft: 'leftbracket', BracketRight: 'rightbracket', Semicolon: 'semicolon', Quote: 'quote', Comma: 'comma', Period: 'period', Slash: 'slash', Backslash: 'backslash', IntlBackslash: 'backslash', Minus: 'minus', Equal: 'equals', Backquote: 'backquote', NumpadAdd: 'add', NumpadSubtract: 'subtract', NumpadMultiply: 'multiply', NumpadDivide: 'divide', NumpadDecimal: 'decimal', NumpadEnter: 'enter', ContextMenu: 'menu',
  ArrowLeft: 'left', ArrowRight: 'right', ArrowUp: 'up', ArrowDown: 'down', ControlLeft: 'ctrl', ControlRight: 'rightctrl', ShiftLeft: 'shift', ShiftRight: 'rightshift', AltLeft: 'alt', AltRight: 'rightalt', MetaLeft: 'win', MetaRight: 'rightwin' };
const keyName = c => CODES[c] || (/^(Key|Digit).$/.test(c) ? c.slice(-1).toLowerCase() : /^Numpad\d$|^F\d+$|^(Escape|Tab|Space|Enter|Backspace|Insert|Delete|Home|End|PageUp|PageDown|Pause|CapsLock|NumLock|ScrollLock|PrintScreen)$/.test(c) ? c.toLowerCase() : '');
const MODS = /^(right)?(ctrl|shift|alt|win)$/;
// says(keys so far), done(keys) once: a key ends it, or the first one let go. Escape held for a second gives up: ''.
window.takeChord = (win, says, done) => {
  let down = [], escT = 0, over = false;
  const end = k => { if (over) return; over = true; stop(); done(k); };
  const dn = e => {
    e.preventDefault(); e.stopImmediatePropagation();
    const k = keyName(e.code);
    if (!k || e.repeat) return;
    if (k === 'rightalt' && e.key === 'AltGraph') down = down.filter(m => m !== 'ctrl');      // Windows adds a Ctrl of its own
    if (k === 'escape' && !down.length) { escT = setTimeout(() => end(''), 1000); return; }
    if (!down.includes(k)) down.push(k);
    says(down.join('+'));
    if (!MODS.test(k)) end(down.join('+'));
  };
  const up = e => { e.preventDefault(); e.stopImmediatePropagation(); if (escT && e.code === 'Escape') end('escape'); else if (down.length) end(down.join('+')); };
  const blur = () => end('');
  const stop = () => { clearTimeout(escT); win.removeEventListener('keydown', dn, true); win.removeEventListener('keyup', up, true); win.removeEventListener('blur', blur); };
  win.addEventListener('keydown', dn, true); win.addEventListener('keyup', up, true); win.addEventListener('blur', blur);
  return () => { over = true; stop(); };
};
const KEYWORD = { ctrl: 'Ctrl', rightctrl: 'Right Ctrl', rightshift: 'Right Shift', rightalt: 'Right Alt', win: 'Windows', rightwin: 'Right Windows', leftbracket: '[', rightbracket: ']', semicolon: ';', quote: "'", comma: ',', period: '.', slash: '/', backslash: '\\', minus: '-', equals: '=', backquote: '`', escape: 'Esc', pageup: 'Page up', pagedown: 'Page down' };
const keyWords = s => s.split('+').map(k => KEYWORD[k] || (/^numpad/.test(k) ? 'Num ' + k.slice(6) : k[0].toUpperCase() + k.slice(1)));
const listenCover = () => S.listen ? `<div class="hear" data-key="hear" role="dialog" aria-modal="true" aria-label="Press the keys"><h2>${S.listen.label ? `Press the keys for ${X(S.listen.label)}` : 'Press the keys'}</h2><p class="caps">${S.listen.keys ? keyWords(S.listen.keys).map(k => `<kbd>${X(k)}</kbd>`).join('') : '<kbd class="wait">&nbsp;</kbd>'}</p><p>${X(byId(S.listen.from)?.name || 'Your phone')} will learn them. Hold Esc to stop.</p></div>` : '';

// ---------- what the program tells us
const lostT = new Map();
function devicesCame(list) {
  if (!Array.isArray(list)) return;
  for (const d of list) { const was = byId(d.id); if (!was || was.state === d.state) continue; if (was.state === 'online' && d.state === 'offline') { clearTimeout(lostT.get(d.id)); lostT.set(d.id, setTimeout(() => { lostT.delete(d.id); if (byId(d.id)?.state === 'offline') { S.gag = gagOf('down', d.id); } }, Math.max(0, 1500 - (d.quiet_ms || 0)))); } else if (d.state === 'online') { if (lostT.has(d.id)) { clearTimeout(lostT.get(d.id)); lostT.delete(d.id); } else if (S.gag?.who === d.id || jobsOf(d.id).length) S.gag = gagOf('up', d.id); } }
  S.devices = list; S.ready = true; keeps?.load(); loadMe(); loadWall('here'); for (const d of list) if (d.mine && d.state === 'online') { loadWall(d.id); if (d.kind === 'phone') cmd('texts', { to: d.id }).catch(() => {}); } if (S.panel === 'dev' && !byId(S.sel)) S.panel = 'files'; draw();
}
const refresh = () => run('devices').then(devicesCame);
const loadMe = () => cmd('status').then(s => { if (s?.color && JSON.stringify([s.color, s.power]) !== JSON.stringify([S.me, S.mePower])) { S.me = s.color; S.mePower = s.power; draw(); } }).catch(() => {});
// An engine that keeps no list says so, and then there is none: no word about it.
const loadPlays = () => cmd('plays').then(l => on.plays(l), () => {});
const loadClips = l => (Array.isArray(l) ? Promise.resolve(l) : run('clips')).then(l => { if (Array.isArray(l)) { S.clips = l; draw(); } });
const on = {
  devices: devicesCame, clips: loadClips,
  desk(d) { S.desk = d; draw(); },
  joybot(m) { Joy.came(m); },
  // His "Open the folder": the same as the page's own link to where files land.
  open_landed() { act.landed(); },
  listened(m) { S.heardBy = m.on ? m.id : ''; draw(); },
  keys_watch(m) { S.keysOn = m.on ? { end: Date.now() + (m.left ?? 120) * 1000 } : null; draw(); },
  key_listen(m) {
    S.listen?.stop(); clearTimeout(S.heardT);
    // What was heard stays to be read for a moment.
    if (!m.on) { if (S.listen?.keys) S.heardT = setTimeout(() => { S.listen = null; draw(); }, 700); else S.listen = null; return draw(); }
    document.activeElement?.blur(); window.focus();
    const now = S.listen = { label: m.label, from: m.from, keys: '' };
    now.stop = window.takeChord(window, k => { now.keys = k; draw(); }, k => { now.keys = k; draw(); cmd('key_listened', { keys: k }).catch(() => {}); });
    draw();
  },
  // A page of the window would open behind his chat, so the chat goes first (LOOK.md).
  show({ panel, id }) { if (Joy.on && panel !== 'set') Joy.close(); if (panel === 'add') act.add(); else if (panel === 'dev' && byId(id)) act.dev(id); else if (panel) act.panel(panel); draw(); },
  job(j) { const o = S.jobs.get(j.job) || { beat: 0 }, moved = j.done > (o.done || 0) || j.state === 'moving' && !o.beat; S.jobs.set(j.job, { ...o, ...j, name: o.from && o.name || j.name, beat: moved ? performance.now() : o.beat, end: live(j) ? 0 : o.end || performance.now() }); if (o.state === j.state) { for (const e of $$('[data-jp]')) if (e.dataset.jp === String(j.job)) e.textContent = pct(j); for (const e of $$('[data-jl]')) if (e.dataset.jl === String(j.job)) e.style.setProperty('--p', part(j)); const k = o.to || o.from, e = k && $(`.dev[data-id="${k}"]`); if (e) { e.style.setProperty('--p', part(j)); const i = $('[data-pct]', e); if (i) i.textContent = pct(j); else draw(); } } else draw(); },
  pair_number({ number, name }) { S.pair = { step: 'number', number, name }; draw(); },
  async paired({ id }) { await refresh(); S.pair = { step: 'done', id, name: byId(id)?.name || 'The new device' }; draw(); },
  same_again({ id, old, name }) { S.twin = { id, old, name }; askSame(); draw(); },
  just_now({ to, items }) { if (S.sel === to && !S.browse) { S.take[to] = items; draw(); } }, browse({ to, path, items }) { if (S.sel === to && S.browse && path === S.path) { S.take[to] = items; draw(); } },
  clip_text({ id, text }) { wholeText(id, text); },
  clip_picture({ id, jpeg }) { S.thumbs[id] = jpeg; draw(); },
  wallpaper({ to, jpeg }) { walls[to] = jpeg; draw(); },
  removed_by(m) { S.gone = wentWith(m); draw(); },
  // What another of his devices did for this one: said, never asked.
  async introduced(d) { await refresh(); K?.note('added', { ...d, color: byId(d.id)?.color }, ['Remove ' + d.name, () => act.forget(d.id)]); },
  async replaced(d) { await refresh(); K?.note('again', { ...d, color: byId(d.id)?.color }); },
  async mine_again(d) { await refresh(); K?.note('mine', { ...d, color: byId(d.id)?.color }); },
  async demoted(d) { await refresh(); K?.note('friend', { ...d, color: byId(d.id)?.color }); },
  plays(l) { if (Array.isArray(l)) { S.plays = l; draw(); } },
  media(m) { (S.now ||= {})[m.to] = { ...m, got: Date.now() }; if (m.volume != null) S.vol[m.to] = m.volume; draw(); },
  text(m) { const i = texts.findIndex(o => o.to === m.to && o.id === m.id); if (i >= 0) texts.splice(i, 1); texts.unshift({ ...m, key: ++textKey }); texts.length = Math.min(texts.length, 5); draw(); },
  text_replied({ to, id, ok }) { const i = texts.findIndex(m => m.to === to && m.id === id); if (i < 0) return; if (ok) texts.splice(i, 1); else { texts[i].sending = false; texts[i].failed = true; } draw(); },
  visited(m) { if (m.on) S.visited = m; else if (S.visited?.from === m.from) S.visited = null; draw(); },
  // Several may watch at once: each comes and goes by itself.
  watched(m) { const L = (S.watched || []).filter(w => w.from !== m.from); S.watched = m.on ? [...L, m] : L; draw(); },
  error({ text }) { showError(text); if (S.pair?.said) { S.pair = null; } },
};

// ---------- lines. A line runs from where a thing is to where it goes, filled as far as it has got. Pulses mean bytes are really moving.
const ruler = document.createElementNS(NS, 'path'), f1 = v => v.toFixed(1);
const poly = (p, r = 6) => { let d = `M${p[0].map(f1)}`; for (let i = 1; i < p.length; i++) { const a = p[i - 1], b = p[i], c = p[i + 1]; if (!c) { d += `L${b.map(f1)}`; break; } const l1 = Math.hypot(b[0] - a[0], b[1] - a[1]) || 1, l2 = Math.hypot(c[0] - b[0], c[1] - b[1]) || 1, q = Math.min(r, l1 / 2, l2 / 2); d += `L${f1(b[0] - (b[0] - a[0]) * q / l1)} ${f1(b[1] - (b[1] - a[1]) * q / l1)}Q${b.map(f1)} ${f1(b[0] + (c[0] - b[0]) * q / l2)} ${f1(b[1] + (c[1] - b[1]) * q / l2)}`; } return d; };
function flow(d, p, c, st, now, o, n) { ruler.setAttribute('d', d); const L = ruler.getTotalLength(), at = l => ruler.getPointAtLength(clamp(l, 0, L)), h = at(L * p), go = st === 'moving', bad = st === 'failed', held = st === 'waiting'; let s = `<g opacity="${f1(o)}"><path d="${d}" class="rest"/><path d="${d}" class="gone ${held ? 'held' : ''}" style="stroke:${bad ? '#ff6a8a' : c}" stroke-dasharray="${f1(L * p)} ${f1(L + 9)}"/>`; if (go && !calm) { const gap = n > 1 ? 16 : 30, end = L * p; for (let l = (now / 14) % gap; l < end - 7; l += gap) { const q = at(l), k = Math.min(1, l / 14, (end - l) / 14); s += `<circle cx="${f1(q.x)}" cy="${f1(q.y)}" r="${f1(1.5 + k * 1.5)}" fill="#fff" opacity="${f1(.25 + k * .7)}"/>`; } } if (st === 'done') return s + '</g>'; s += `<circle cx="${f1(h.x)}" cy="${f1(h.y)}" r="7.5" fill="${bad ? '#ff6a8a' : held ? '#cfcbe4' : 'var(--p0)'}"/>`; s += n > 1 ? `<text x="${f1(h.x)}" y="${f1(h.y + 3.8)}">${n}</text>` : `<g transform="translate(${f1(h.x)} ${f1(h.y)})" fill="#14111f">${bad ? '<path d="M-1-4.5h2v5h-2zM-1 2h2v2h-2z"/>' : held ? '<path d="M-3-3.5h2v7h-2zM1-3.5h2v7h-2z"/>' : '<path d="M-2.800-4h3.600l2.200 2.200V4h-5.800z"/>'}</g>`; return s + '</g>'; }
function wires(now) {
  const g = $('svg.wires'); if (!g) return; let s = ''; const R = e => { const r = e.getBoundingClientRect(); return { l: r.left, t: r.top, r: r.right, b: r.bottom, x: r.left + r.width / 2, y: r.top + r.height / 2, w: r.width }; }, pic = k => { const e = $(`.dev[data-id="${k}"] .pic`); return e && R(e); };
  if (!S.drag) { const roads = new Map(); for (const j of S.jobs.values()) { const k = j.to || j.from; if (!k || !byId(k) || !(live(j) || j.end && now - j.end < 900)) continue; const id = (j.from ? '<' : '>') + k; roads.set(id, [...roads.get(id) || [], j]); }
    [...roads.values()].forEach((v, i) => { const run = v.filter(live), L = run.length ? run : v, j = L.find(flying) || L[0], a = pic(j.from || 'here'), b = pic(j.to || 'here'); if (!a || !b) return; const y = Math.max(58, Math.min(a.t, b.t) - 14 - i * 10 - Math.min(50, Math.abs(a.x - b.x) * .16)), st = live(j) ? flying(j) ? 'moving' : 'waiting' : j.state; s += flow(`M${f1(a.x)} ${f1(a.t - 4)}C${f1(a.x)} ${f1(y)} ${f1(b.x)} ${f1(y)} ${f1(b.x)} ${f1(b.t - 4)}`, L.reduce((s, j) => s + part(j), 0) / L.length, colorOf(j.from || 'here'), st, now, j.end ? clamp(1 - (now - j.end) / 900) : 1, L.length); }); }
  // The list: a faint wire from each device down to the clips it has, a dot at each.
  const pn = $('.panel.lanes'); if (pn && !S.drag) { const q = R(pn), G = 6, L = lanes(), gap = L.length > 6 ? 8 : 12, U = L.map(k => ({ k, p: $(`.dev[data-id="${CSS.escape(k)}"]`) })).filter(u => u.p).map(u => ({ k: u.k, p: R(u.p) })).sort((a, b) => a.p.x - b.p.x), n = U.length, hand = S.clips.find(c => c.id === S.hand);
    U.forEach((u, i) => { const x = q.l + 12 + i * gap, all = S.clips.filter(v => holds(v).includes(u.k)).map(v => { const e = $(`.clip[data-clip="${CSS.escape(v.id)}"]`, pn); return e && R(e).y; }).filter(Boolean), ys = all.filter(y => y > q.t + 6 && y < q.b - 4), low = all.some(y => y >= q.b - 4); if (!ys.length && !low) return; const by = q.t - (n - i) * G + 1; s += `<g class="${hand && holds(hand).includes(u.k) ? 'lit' : ''}"><path class="lane" style="stroke:${colorOf(u.k)}" d="${poly([[u.p.x, u.p.b - 8], [u.p.x, by], [x, by], [x, low ? q.b - 2 : Math.max(...ys)]])}"/>${ys.map(y => `<circle cx="${f1(x)}" cy="${f1(y)}" r="3.6" style="fill:${colorOf(u.k)}"/>`).join('')}</g>`; }); }
  // Kept folders: from each device down to those it keeps, in the first row of them. Under the mouse, one stands out.
  const fl = !S.drag && !S.pair && $('.panel.p-files.kept'), F = fl && [...fl.querySelectorAll('[data-folder]')].map(e => ({ e, p: R(e.querySelector('.fo-p')), f: keeps.data.folders.find(f => f.id === e.dataset.folder) })).filter(q => q.f && Math.abs(q.p.t - R(fl.querySelector('.fo-p')).t) < 4);
  if (F && F.length) { const q = R(fl), top = F[0].p.t - 2, U = holdersOf().map(k => ({ k, p: $(`.dev[data-id="${CSS.escape(k)}"]`) })).filter(u => u.p).map(u => ({ k: u.k, p: R(u.p) })), n = U.length;
    if (top > q.t - 4) U.forEach((u, i) => { const by = q.t - (n - i) * 6 + 2; for (const { e, p, f } of F) { if (u.k !== 'here' && !(f.with || []).some(w => w.id === u.k)) continue; const x = p.x + (i - (n - 1) / 2) * Math.min(9, 40 / n); s += `<g class="${e.matches(':hover,:focus-visible') ? 'lit' : ''}"><path class="lane" style="stroke:${colorOf(u.k)}" d="${poly([[u.p.x, u.p.b - 8], [u.p.x, by], [x, by], [x, top]])}"/><circle cx="${f1(x)}" cy="${f1(top)}" r="3" style="fill:${colorOf(u.k)}"/></g>`; } }); }
  const c = S.hand && C.clips === 'grid' && S.panel === 'clips' && !S.pair && !S.drag && S.clips.find(c => c.id === S.hand), e = c && $(`[data-clip="${CSS.escape(c.id)}"]`), pan = e && R($('.panel'));
  for (const u of $$('.dev')) u.classList.toggle('has', !!c && holds(c).includes(u.dataset.id));
  if (c) { const q = R(e), H = holds(c).map(k => ({ k, p: $(`.dev[data-id="${CSS.escape(k)}"]`) })).filter(u => u.p).map(u => ({ k: u.k, p: R(u.p) })).sort((a, b) => a.p.x - b.p.x), G = Math.min(5, 14 / H.length), y = clamp(q.t + 22, pan.t + 8, pan.b - 8);
    H.forEach((u, i) => { const x = Math.max(6, q.l - 6 - (H.length - 1 - i) * G), by = pan.t - (H.length - i) * G + 6; s += `<path class="lane" style="stroke:${colorOf(u.k)}" d="${poly([[u.p.x, u.p.b - 8], [u.p.x, by], [x, by], [x, y + i * G], [q.l + 2, y + i * G]])}"/>`; }); }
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
(window.requestIdleCallback || (f => setTimeout(f, 1500)))(() => Show.warm(), { timeout: 4000 });
const begin = () => run('status').then(s => {
  if (s?.failed) { S.failed = s.failed; S.lost = !!s.lost; return draw(); }
  cmd('controllers').then(() => { const i = new Image(); i.onload = () => { S.hub = true; draw(); }; i.src = '/pad/art/bot.png'; }, () => {});   // refused until the engine runs; the picture is served only together with that page
  s?.errors?.forEach(showError); S.far = !!s?.far; // true once the program can open the far screen's window
  refresh().then(() => { loadClips(); loadPlays(); });
  run('receive_folder').then(d => { if (d?.path) { S.folder = d.path; draw(); } });
  run('desk').then(d => { if (d) { S.desk = d; draw(); } });
  run('cross_config').then(d => { if (d) { S.cross = d; draw(); if (d.on) run('screens', { to: d.to }); } });
  run('firewall_note').then(d => { if (d?.show) { S.netNote = true; draw(); } });
  run('startup').then(d => { if (d) { S.startup = d.on; draw(); } });
});
begin();
