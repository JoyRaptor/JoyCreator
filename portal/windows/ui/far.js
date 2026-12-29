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
let C = { clips: 'list', color: 'miami', wall: 'faint', bot: true, hue: {} };
try { C = { ...C, ...JSON.parse(localStorage.getItem(KEY) || '{}') }; } catch { /* first run */ }
const keep = () => { try { localStorage.setItem(KEY, JSON.stringify(C)); } catch { /* not kept */ } };
const COLORS = { miami: ['#ff4f9a', '#b14dff', '#38c8ff'], sunset: ['#ffb14a', '#ff4f86', '#b23cff'], ocean: ['#4ff0d0', '#36b8ff', '#7a5cff'], joybot: ['#f06bff', '#b04dff', '#6a4cff'], flamingo: ['#ffd0a0', '#ff7a6b', '#ff3f93'], lagoon: ['#c4ffd9', '#4ff0d0', '#22b8d8'], moon: ['#ffffff', '#cfcbe4', '#8f8ab0'] };
const WALLS = { faint: .13, more: .3, off: 0 };
const HUES = ['#c08bff', '#ff6fa8', '#4ff0d0', '#ffb14a', '#7de0ff', '#d6f26b', '#ff8f6b', '#9fb0ff'];
const NS = 'http:' + '//www.w3.org/2000/svg';
const dunes = (a, b, c, d, e, sun) => `url('data:image/svg+xml,${encodeURIComponent(`<svg xmlns="${NS}" viewBox="0 0 1600 900" preserveAspectRatio="xMidYMid slice"><defs><linearGradient id="g" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="${a}"/><stop offset=".62" stop-color="${b}"/><stop offset="1" stop-color="${c}"/></linearGradient></defs><rect width="1600" height="900" fill="url(#g)"/><circle cx="1000" cy="560" r="170" fill="${sun}"/><path d="M0 640c260-90 420-60 700 10s560 60 900-70v320H0z" fill="${d}"/><path d="M0 760c300-90 560-20 820 20s520-10 780-90v210H0z" fill="${e}"/></svg>`).replace(/'/g, '%27').replace(/\(/g, '%28').replace(/\)/g, '%29')}')`;
const HERE = dunes('#0b0d2b', '#28245f', '#6b3a86', '#1a1746', '#0e0c2b', '#8f6bd0');
const PICS = [dunes('#1a0b2e', '#7b2a78', '#ff7a6b', '#4a1a63', '#260f42', '#ffc27a'), dunes('#2a0a24', '#a8327a', '#ffb38a', '#5c1546', '#2e0a24', '#ffe0c2'), dunes('#04231f', '#0f6b5e', '#7dffd6', '#0b4038', '#06221e', '#fff0c2'), dunes('#2a1405', '#a8601c', '#ffd08a', '#5c3410', '#2e1a07', '#fff0c2'), dunes('#071a2e', '#125a8c', '#7de0ff', '#0d3a5c', '#071f33', '#e6fbff')];
const hueOf = id => { if (C.hue[id] == null) { const used = Object.values(C.hue); let i = HUES.findIndex((_, n) => !used.includes(n)); if (i < 0) i = used.length % HUES.length; C.hue[id] = i; keep(); } return C.hue[id]; };
const colorOf = id => id === 'here' ? '#ffffff' : byId(id)?.color?.stops?.[1] || (byId(id) ? HUES[hueOf(id)] : '#8f8ab0');

// ---------- the bridge to the program
let nextId = 0;
const waiting = new Map();
const cmd = (name, args = {}) => new Promise((ok, fail) => { const id = ++nextId; waiting.set(id, { ok, fail }); window.ipc.postMessage(JSON.stringify({ id, cmd: name, args })); });
window.__portalReply = json => { const r = typeof json === 'string' ? JSON.parse(json) : json, w = waiting.get(r.id); if (!w) return; waiting.delete(r.id); r.ok ? w.ok(r.data) : w.fail(new Error(r.error)); };
window.__portalEvent = json => { const e = typeof json === 'string' ? JSON.parse(json) : json; on[e.name]?.(e.data); };
let errT; const showError = t => { S.error = t; draw(); clearTimeout(errT); errT = setTimeout(() => { S.error = ''; draw(); }, 8000); };
const run = (name, args) => cmd(name, args).catch(e => { showError(e.message); return null; });

// ---------- what is known now
const S = { panel: 'files', sel: '', ready: false, failed: '', error: '', devices: [], jobs: new Map(), clips: [], folder: '', shared: [], startup: false, take: {}, vol: {}, music: '', pair: null, sure: '', drag: false, gag: null };
const byId = id => S.devices.find(d => d.id === id);
const nameOf = id => id === 'here' ? 'This PC' : byId(id)?.name || 'This PC';
const iconOf = id => id === 'here' ? 'laptop' : byId(id)?.kind === 'phone' ? 'phone' : 'laptop';
const holds = c => [...new Set((c.on || []).map(id => byId(id) ? id : 'here'))];
const live = j => j.state === 'moving' || j.state === 'waiting';
// Alive means bytes really came in the last seconds. Otherwise it is held, whatever the word says.
const flying = j => j.state === 'moving' && performance.now() - j.beat < 3000;
const part = j => j.total ? clamp(j.done / j.total) : j.state === 'done' ? 1 : 0;
const pct = j => Math.round(part(j) * 100) + '%';
let jobsOf = id => [...S.jobs.values()].filter(j => live(j) && (j.to === id || j.from === id));
const ago = at => { if (typeof at !== 'number') return at || ''; const m = Math.floor((Date.now() - at) / 60000); return m < 1 ? 'just now' : m < 60 ? `${m} min ago` : m < 1440 ? `${Math.floor(m / 60)} h ago` : `${Math.floor(m / 1440)} d ago`; };
const size = n => n > 1e9 ? (n / 1e9).toFixed(1) + ' GB' : n > 1e6 ? Math.round(n / 1e6) + ' MB' : Math.max(1, Math.round(n / 1e3)) + ' KB';
const sayState = (d, short) => { const j = jobsOf(d.id)[0]; if (j && flying(j)) return `<i data-pct="${d.id}">${pct(j)}</i>`; if (d.state === 'asleep') return short ? 'Asleep' : 'Asleep. Files wait for it.'; if (d.state !== 'online') return short ? 'Away' : 'Away. Files wait until it is back.'; return d.path === 'relay' ? (short ? 'Ready' : 'Linked through a relay. Big files take a while.') : d.slow ? (short ? 'Slow link' : 'Linked, but the link is slow right now.') : short ? 'Ready' : 'Linked directly.'; };

// ---------- drawing: new HTML is folded into what is there, so focus and motion survive
function morph(a, b) { const key = n => n.dataset && n.dataset.key, by = new Map([...a.childNodes].filter(key).map(n => [key(n), n])); let i = 0; for (const n of [...b.childNodes]) { const k = key(n); let o = k ? by.get(k) : a.childNodes[i]; if (o && !k && key(o)) o = null; if (!o || o.nodeName !== n.nodeName || key(o) !== k) { a.insertBefore(n, a.childNodes[i] || null); i++; continue; } if (a.childNodes[i] !== o) a.insertBefore(o, a.childNodes[i]); if (o.nodeType === 3) { if (o.data !== n.data) o.data = n.data; } else if (o.nodeName !== 'CANVAS') { /* a canvas is left alone: touching its size wipes it */ for (const t of [...o.attributes]) if (!n.hasAttribute(t.name)) o.removeAttribute(t.name); for (const t of n.attributes) if (o.getAttribute(t.name) !== t.value) o.setAttribute(t.name, t.value); if (!('keep' in o.dataset)) morph(o, n); } i++; } while (a.childNodes.length > i) a.lastChild.remove(); }
let queued = false; const draw = () => { if (queued) return; queued = true; setTimeout(() => { queued = false; drawNow(); }, 0); }; // not a frame timer: those stop while the window is hidden, and Portal starts hidden
function drawNow() { const r = document.documentElement.style; COLORS[C.color].forEach((c, i) => r.setProperty('--p' + i, c)); r.setProperty('--wall', typeof C.wall === 'number' ? (C.wall * .004).toFixed(3) : WALLS[C.wall] ?? .13); const t = document.createElement('div'); t.innerHTML = view(); morph($('#app'), t); }

const sw = (t, act, v) => `<button type="button" class="sw" role="switch" aria-checked="${!!v}" data-act="${X(act)}"><span>${X(t)}</span><i></i></button>`;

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

// ---------- the far computer's screen, in its own window. Open it as portal://localhost/far#to=<device id>
// The picture goes into <canvas id="far">. The program's code fills it: set its width and height to the picture's own size
// and draw, with any kind of context. This page never draws in it; it only places, sizes, shows, hides and empties it.
const to = new URLSearchParams(location.hash.slice(1)).get('to') || '';
Object.assign(S, { screens: [], screen: null, watch: null, state: 'idle', size: [16, 9], why: '', ctl: true, full: false, mouse: 'point', fit: 'fit', pan: [0, 0], cur: null, shape: null, near: null, noPen: false, note: '', stay: true, had: false, jobs: new Map() });
C = { ...C, hide: false, lock: false };
try { C = { ...C, ...JSON.parse(localStorage.getItem('joyportal-far') || '{}') }; } catch { /* first run */ }
const isPhone = () => me()?.kind === 'phone';
// The phone says whether this window may tap there (event `hands {to, on}`). Until it has said so nothing is claimed.
const looking = () => isPhone() && S.hands === false;
const HANDS = 'On the phone, pull down its notifications and press “Let it tap too”. You do this once.';
const me = () => byId(to), nm = () => me()?.name || 'That computer', up = () => me()?.state === 'online';
jobsOf = () => [...S.jobs.values()].filter(live);

function view() {
  const d = me(), seg = (k, v, o) => `<span class="seg" role="group">${o.map(([a, t]) => `<button type="button" data-act="${k}:${a}" aria-pressed="${String(v) === String(a)}">${X(t)}</button>`).join('')}</span>`, j = jobsOf()[0], ord = ['First', 'Second', 'Third', 'Fourth'];
  const say = !d ? 'Not paired with this PC' : !up() ? 'Lost touch, trying again' : S.state === 'asking' ? 'Asking…' : S.state !== 'started' ? '' : d.slow ? 'Slow link, softer picture' : d.path === 'relay' ? 'Through a relay' : 'Direct';
  const mid = !d ? ['This computer is not paired', 'Add it in Joy Portal first.', ''] : S.state === 'started' || !up() ? null : S.state === 'asking' ? isPhone() ? [`Opening ${nm()}`, 'If it asks, say yes there. It asks only once.', S.late ? btn('Ask again', 'again', { c: 'hot' }) : ''] : S.late ? [`${nm()} has not answered`, 'It may be locked, or waiting for a yes on its own screen.', btn('Ask again', 'again', { c: 'hot' })] : [`Opening ${nm()}`, 'This takes a moment.', ''] : [isPhone() && S.why === 'not allowed' ? `${nm()} did not say yes` : S.why || 'The picture stopped', '', btn('Open it again', 'again', { c: 'hot' })];
  return `<div class="wall" data-key="wall"></div><header class="fh"><b>${X(nm())}</b><small>${[say, j && `${X(j.name)} ${pct(j)}`].filter(Boolean).join(', ')}</small><span class="sp"></span><span id="cross" data-key="cross" data-keep data-slot="crossing"></span>${btn(S.full ? 'Leave full screen' : 'Full screen', 'full', { i: 'frame' })}${btn('Controls', 'ctl', { p: S.ctl })}${btn('Close', 'close')}</header>
  ${S.error ? `<p class="err" role="alert" data-key="err">${X(S.error)}</p>` : ''}
  <div class="fb" data-key="fb"><div id="hole" class="${showing() ? 'on' : ''} ${showing() && !looking() ? 'live' : ''} ${isPhone() ? 'ph1' : ''} ${showing() && !up() ? 'lost' : ''} ${S.drag ? 'drop' : ''} m-${S.mouse}" data-key="hole" tabindex="0" aria-label="The screen of ${X(nm())}. Mouse, keys and pen go there."><canvas id="far" data-key="far"></canvas><div id="edge" data-key="edge"></div><canvas id="ptr" data-key="ptr" data-keep></canvas>${mid ? `<div class="mid" data-key="mid"><h2>${X(mid[0])}</h2>${mid[1] ? `<p>${X(mid[1])}</p>` : ''}${mid[2]}</div>` : ''}${S.drag ? `<p class="hint" data-key="hint">Let go to send it to ${X(nm())}.${isPhone() ? '' : ' Over a folder there, it goes into that folder.'}</p>` : S.note ? `<p class="hint" data-key="note">${X(S.note)}</p>` : ''}<div id="path" data-key="path" data-keep data-slot="path-check"></div><div id="gag" data-key="gag" data-keep></div></div>
  ${S.ctl && !S.full ? isPhone() ? `<aside data-key="ctl"><h3>Buttons</h3><span class="seg" role="group">${[['41', 'Back'], ['227', 'Home'], ['101', 'Recent']].map(([k, t]) => `<button type="button" data-act="tap:${k}"${liveNow() ? '' : ' disabled'}>${t}</button>`).join('')}</span>${looking() ? `<p class="lk"><b>You are only looking.</b> To tap and type from here: ${HANDS[0].toLowerCase() + HANDS.slice(1)}</p>` : `<p>Right click is Back too. Click a field there and type.</p>${S.hands || !seen() ? '' : `<p>If clicks do nothing: ${HANDS[0].toLowerCase() + HANDS.slice(1)}</p>`}`}<h3>Size</h3>${seg('fit', S.fit, [['fit', 'Fit'], ['actual', 'Actual']])}${S.fit === 'actual' ? '<p>Move to a side to look further.</p>' : ''}</aside>` : `<aside data-key="ctl"><h3>Mouse</h3>${seg('mouse', S.mouse, [['point', 'Points'], ['turn', 'Turns']])}<p>${S.mouse === 'turn' ? 'For 3D and games. Click the picture to start, press Esc to get your mouse back.' : 'Goes where you point.'}</p>${S.screens.length > 1 ? `<h3>Screens</h3>${seg('screen', S.screen, S.screens.map((s, i) => [s.screen, ord[i] || String(i + 1)]))}` : ''}<h3>Size</h3>${seg('fit', S.fit, [['fit', 'Fit'], ['actual', 'Actual']])}${S.fit === 'actual' ? '<p>Move to a side to look further.</p>' : ''}<h3>At the far desk</h3>${sw('Hide its screen', 'wish:hide', C.hide)}${sw('Lock it when I finish', 'wish:lock', C.lock)}<p>${C.hide ? 'Someone sitting there sees that it is in use, not your work.' : 'Someone sitting there sees everything you do.'}</p>${S.noPen ? '<p>Your pen works as a mouse there for now. No pressure yet.</p>' : ''}</aside>` : ''}</div>`;
}

// ---------- the hole and the picture's place in it. While the link is lost the last picture stays, dark, behind Joybot.
const showing = () => S.had && (S.state === 'started' || !up());
// Empties the canvas without asking for a context, which would decide its kind for the builder.
const empty = () => { const c = $('#far'); if (c) try { c.width = c.width; } catch { /* handed to a worker: it empties its own */ } };
function rect() { const h = $('#hole'); if (!h) return null; const b = h.getBoundingClientRect(), [w, k] = S.size, z = devicePixelRatio || 1, m = isPhone() ? 16 : 0, s = S.fit === 'actual' ? 1 / z : Math.min((b.width - m) / w, (b.height - m) / k), W = w * s, H = k * s, px = W > b.width ? -S.pan[0] * (W - b.width) : (b.width - W) / 2, py = H > b.height ? -S.pan[1] * (H - b.height) : (b.height - H) / 2; return { x: b.left + px, y: b.top + py, width: W, height: H, scale: z, clip: { x: b.left, y: b.top, width: b.width, height: b.height }, visible: showing(), watch: S.watch }; }
function place() { const r = rect(); if (!r) return; const e = $('#edge'), c = r.clip; e.style.setProperty('--c', colorOf(to)); Object.assign(e.style, { left: Math.max(0, r.x - c.x) + 'px', top: Math.max(0, r.y - c.y) + 'px', width: Math.min(r.width, c.width) + 'px', height: Math.min(r.height, c.height) + 'px' }); const f = $('#far').style; f.display = r.visible ? 'block' : 'none'; f.width = r.width + 'px'; f.height = r.height + 'px'; f.transform = `translate(${r.x - c.x}px,${r.y - c.y}px)`; }
const spot = e => { const r = rect(), x = (e.clientX - r.x) / r.width, y = (e.clientY - r.y) / r.height; return [clamp(x), clamp(y), x >= 0 && x <= 1 && y >= 0 && y <= 1]; };

// ---------- opening and closing the picture
let lateT, wanted = 0; const gone = new Set();
async function open(again) { if (!to || !up() || S.state === 'asking' && !again) return; const my = ++wanted; if (S.watch) { gone.add(S.watch); run('watch_stop', { watch: S.watch }); } S.watch = null; S.had = false; empty(); S.state = 'asking'; S.late = false; S.why = ''; S.hands = null; draw(); clearTimeout(lateT); lateT = setTimeout(() => { if (S.state === 'asking') { S.late = true; draw(); } }, 12000); try { if (S.screen == null) { const s = await cmd('screens', { to }); gotScreens(s.screens); } const h = $('#hole').getBoundingClientRect(), q = S.screens.find(s => s.screen === S.screen), w = await cmd('watch', { to, screen: S.screen ?? 0, width: Math.max(320, Math.round((S.fit === 'actual' ? q?.width || h.width : q ? Math.min(h.width, h.height * q.width / q.height) : h.width) * (devicePixelRatio || 1))), fps: 60, hide: C.hide, lock: C.lock }); if (my !== wanted) return run('watch_stop', { watch: w.watch }); if (S.state === 'asking') S.watch = w.watch; } catch (e) { if (my !== wanted) return; S.state = 'ended'; S.why = e.message; draw(); } }
function gotScreens(l) { if (!Array.isArray(l) || !l.length) return; S.screens = l; if (!l.some(s => s.screen === S.screen)) S.screen = l[0].screen; draw(); }
const stop = () => { wanted++; if (S.watch) { cmd('watch_stop', { watch: S.watch }).catch(() => {}); S.watch = null; } S.state = 'idle'; letgo(); };

const act = {
  pathsend() { const d = unsure; unsure = null; askPath(); if (d) sendPlain(d.n, d.paths); }, pathno() { unsure = null; askPath(); },
  tap(k) { put({ t: 'key', k: +k, down: true }); put({ t: 'key', k: +k, down: false }, 1); $('#hole')?.focus({ preventScroll: true }); },
  again: () => open(true), ctl() { S.ctl = !S.ctl; }, close() { stop(); cmd('far_close').catch(() => window.close()); }, hush() { if (S.gag) S.gag.hush = 1; },
  full() { S.full = !S.full; (S.full ? document.documentElement.requestFullscreen() : document.exitFullscreen()).catch(() => {}); }, mouse(k) { S.mouse = k; if (k === 'point') document.exitPointerLock?.(); }, fit(k) { S.fit = k; S.pan = [0, 0]; open(true); },
  screen(k) { S.screen = +k; S.cur = null; open(true); }, wish(k) { C[k] = !C[k]; try { localStorage.setItem('joyportal-far', JSON.stringify({ hide: C.hide, lock: C.lock })); } catch { /* not kept */ } if (S.watch) run('watch_wishes', { watch: S.watch, hide: C.hide, lock: C.lock }); },
};
document.addEventListener('click', e => { const b = e.target.closest('[data-act]'); if (!b) return; const [k, a] = b.dataset.act.split(':'); act[k](a); draw(); });
document.addEventListener('fullscreenchange', () => { S.full = !!document.fullscreenElement; draw(); });
addEventListener('resize', draw); addEventListener('storage', e => { if (e.key === KEY) try { const { color, wall } = JSON.parse(e.newValue); C.color = COLORS[color] ? color : C.color; C.wall = wall ?? C.wall; draw(); } catch { /* as it was */ } }); addEventListener('pagehide', stop);

// ---------- mouse, keys and pen. Only while the picture is live. Moves are gathered and sent once a frame; clicks and keys go at once, after the move before them.
let ev = [], pts = [], flushing = 0, held = new Set(), keys = new Set(), inkOn = false;
const seen = () => S.state === 'started' && up(), liveNow = () => seen() && !looking();
const panTo = e => { if (S.fit !== 'actual') return; const c = rect().clip, f = v => clamp((v - .06) / .88); S.pan = [f((e.clientX - c.x) / c.width), f((e.clientY - c.y) / c.height)]; };
function flush() { flushing = 0; if (ev.length) { const L = ev; ev = []; for (let i = 0; i < L.length; i += 400) cmd('input', { to, ev: L.slice(i, i + 400) }).catch(e => showError(e.message)); } if (pts.length) { const L = pts; pts = []; for (let i = 0; i < L.length; i += 200) cmd('pen', { to, screen: S.screen, pts: L.slice(i, i + 200) }).catch(e => { if (/cannot do that/.test(e.message)) { if (!S.noPen) { S.noPen = true; draw(); } } else if (up()) showError(e.message); }); } }
const put = (e, now) => { const last = ev[ev.length - 1]; if (e.t === 'to' && last?.t === 'to') ev[ev.length - 1] = e; else if (e.t === 'move' && last?.t === 'move') { last.dx += e.dx; last.dy += e.dy; } else ev.push(e); if (now) flush(); else if (!flushing) flushing = setTimeout(flush, 8); };
function letgo() { if (held.size || keys.size) { held.clear(); keys.clear(); ev = []; cmd('input', { to, ev: [{ t: 'letgo' }] }).catch(() => {}); } if (inkOn) { inkOn = false; cmd('pen', { to, leave: true }).catch(() => {}); } }
const B = ['left', 'middle', 'right', 'back', 'forward'], locked = () => document.pointerLockElement?.id === 'hole';
const inHole = e => e.target.closest?.('#hole') && !e.target.closest('.mid,#gag.on,#path:not(:empty)');
const isPen = e => e.pointerType === 'pen' && !S.noPen;
function penPoints(e) { const L = e.type === 'pointermove' && e.getCoalescedEvents?.().length ? e.getCoalescedEvents() : [e]; for (const p of L) { const [x, y] = spot(p), b = p.buttons, down = b & 33 && p.pressure > 0; pts.push([Math.round(p.timeStamp * 1000), +x.toFixed(6), +y.toFixed(6), +p.pressure.toFixed(4), p.tiltX || 0, p.tiltY || 0, p.twist || 0, (down ? 1 : 0) | (b & 2 ? 2 : 0) | (b & 32 ? 8 : 0) | 16 | (p.twist ? 32 : 0)]); } inkOn = true; if (!flushing) flushing = setTimeout(flush, 4); }
document.addEventListener('pointerdown', e => { if (inHole(e) && seen() && looking()) return note(`You are only looking. ${S.ctl && !S.full ? 'How to tap too stands on the right, under the buttons.' : HANDS}`); if (!inHole(e) || !liveNow()) return; $('#hole').focus({ preventScroll: true }); if (S.mouse === 'turn' && !locked() && e.pointerType === 'mouse') { $('#hole').requestPointerLock?.(); return; } const [x, y, on] = spot(e); if (!on && !locked()) return; e.preventDefault(); $('#hole').setPointerCapture?.(e.pointerId); if (isPen(e)) return penPoints(e); if (!locked()) put({ t: 'to', screen: S.screen, x, y }); held.add(e.button); put({ t: 'button', b: B[e.button] || 'left', down: true }, 1); });
document.addEventListener('pointermove', e => { if (seen() && looking() && inHole(e)) panTo(e); if (!liveNow()) return; if (locked()) { put({ t: 'move', dx: e.movementX, dy: e.movementY }); return; } if (!inHole(e) && !held.size) { S.near = null; return; } const [x, y, on] = spot(e); panTo(e); if (!on && !held.size) { S.near = null; return; } S.near = [x, y, performance.now()]; if (isPen(e)) return penPoints(e);
  // two buttons pressed one after the other arrive as moves
  for (const [bit, i] of [[1, 0], [4, 1], [2, 2]]) { if (e.buttons & bit && !held.has(i) && held.size) { held.add(i); put({ t: 'button', b: B[i], down: true }, 1); } else if (!(e.buttons & bit) && held.has(i)) { held.delete(i); put({ t: 'button', b: B[i], down: false }, 1); } }
  if (S.mouse === 'point') put({ t: 'to', screen: S.screen, x, y }); });
document.addEventListener('pointerup', e => { if (isPen(e) && inkOn) return penPoints(e); if (!held.delete(e.button)) return; if (!locked()) { const [x, y] = spot(e); put({ t: 'to', screen: S.screen, x, y }); } put({ t: 'button', b: B[e.button] || 'left', down: false }, 1); });
document.addEventListener('pointercancel', letgo);
document.addEventListener('pointerout', e => { if (e.pointerType === 'pen' && !e.relatedTarget && inkOn) { flush(); inkOn = false; cmd('pen', { to, leave: true }).catch(() => {}); } });
document.addEventListener('contextmenu', e => { if (e.target.closest('#hole')) e.preventDefault(); });
let wx = 0, wy = 0;
document.addEventListener('wheel', e => { if (!inHole(e) || !liveNow()) return; e.preventDefault(); const k = e.deltaMode === 1 ? 40 : 1; wx += e.deltaX * k * SCROLL; wy += e.deltaY * k * SCROLL * -1; const dx = Math.trunc(wx), dy = Math.trunc(wy); wx -= dx; wy -= dy; if (dx || dy) put({ t: 'scroll', dx, dy }); }, { passive: false });
// one notch of a Windows wheel is 120, and the browser calls it 100 or 120 pixels
const SCROLL = 1.2;
const KEYS = (() => { const m = {}; for (let i = 0; i < 26; i++) m['Key' + String.fromCharCode(65 + i)] = 4 + i; for (let i = 1; i <= 9; i++) { m['Digit' + i] = 29 + i; m['Numpad' + i] = 88 + i; } for (let i = 1; i <= 12; i++) m['F' + i] = 57 + i; for (let i = 13; i <= 24; i++) m['F' + i] = 91 + i; 'Digit0 Enter Escape Backspace Tab Space Minus Equal BracketLeft BracketRight Backslash - Semicolon Quote Backquote Comma Period Slash CapsLock'.split(' ').forEach((k, i) => m[k] = 39 + i); 'PrintScreen ScrollLock Pause Insert Home PageUp Delete End PageDown ArrowRight ArrowLeft ArrowDown ArrowUp NumLock NumpadDivide NumpadMultiply NumpadSubtract NumpadAdd NumpadEnter'.split(' ').forEach((k, i) => m[k] = 70 + i); m.Numpad0 = 98; m.NumpadDecimal = 99; m.IntlBackslash = 100; m.ContextMenu = 101; 'ControlLeft ShiftLeft AltLeft MetaLeft ControlRight ShiftRight AltRight MetaRight'.split(' ').forEach((k, i) => m[k] = 224 + i); return m; })();
const key = down => e => {
  // A phone is given the letters themselves, whatever keyboard this is. Its few keys go as keys.
  if (isPhone() && down && document.activeElement?.id === 'hole' && liveNow() && [...e.key].length === 1 && !e.ctrlKey && !e.metaKey || isPhone() && down && e.key.length === 1 && e.getModifierState('AltGraph') && document.activeElement?.id === 'hole' && liveNow()) { e.preventDefault(); put({ t: 'text', s: e.key }, 1); return; }
  if (document.activeElement?.id !== 'hole' || !liveNow() || locked() && e.code === 'Escape') return; const k = KEYS[e.code]; if (!k) return; e.preventDefault(); if (!down && !keys.has(k)) return; down ? keys.add(k) : keys.delete(k); put({ t: 'key', k, down }, 1); };
document.addEventListener('keydown', key(true)); document.addEventListener('keyup', key(false));
addEventListener('blur', letgo); document.addEventListener('pointerlockchange', () => { if (!locked()) letgo(); });

// ---------- files dropped on it. Until the engine can say which folder is under the pointer, they go to its own folder.
let dragPaths = [], unsure = null;
const drops = new Map();
const follow = (job, name) => { S.jobs.set(job, { job, name, to, done: 0, total: 0, state: 'waiting', beat: 0, ...S.jobs.get(job), mine: 1 }); draw(); };
const sendPlain = (n, paths) => cmd('send_files', { to, paths }).then(d => follow(d.job, n), e => showError(e.message));
const askPath = () => { const p = $('#path'); if (p) p.innerHTML = unsure ? `<div class="hint"><p>Not sure which folder is under there. Nothing was sent.</p>${btn('Send to its Joy Portal folder', 'pathsend', { c: 'hot' })}${btn('Cancel', 'pathno')}</div>` : ''; };
window.__portalDrag = ({ type, x, y, paths }) => { if (paths) dragPaths = paths; const z = devicePixelRatio || 1, on = !!document.elementFromPoint(x / z, y / z)?.closest('#hole') && type !== 'leave'; if (type === 'drop' && on && dragPaths.length) { const n = dragPaths.length > 1 ? `${dragPaths.length} files` : dragPaths[0].split(/[\\/]/).pop(); const [px, py] = spot({ clientX: x / z, clientY: y / z }); const paths = dragPaths; if (isPhone()) sendPlain(n, paths); else cmd('drop', { to, screen: S.screen, x: px, y: py, paths }).then(d => { drops.set(d.drop, { n, paths }); }, () => sendPlain(n, paths)); } if (type === 'drop' || type === 'leave') dragPaths = []; const was = S.drag; S.drag = on && type !== 'drop'; if (was !== S.drag || type === 'drop') draw(); };

// ---------- what the program tells us
let lostT; const note = t => { S.note = t; draw(); setTimeout(() => { if (S.note === t) { S.note = ''; draw(); } }, 5000); };
const on = {
  drop(m) { const d = drops.get(m.drop); if (!d || m.to !== to) return; drops.delete(m.drop); if (m.sure) { if (m.job !== undefined) follow(m.job, d.n); note(`${d.n} goes into ${m.name || 'that folder'}.`); } else { unsure = d; askPath(); } },
  devices(l) { if (!Array.isArray(l)) return; const was = up(); S.devices = l; S.ready = true; const quiet = me()?.quiet_ms; if (was && !up()) { letgo(); /* silent, but the connection stands: the picture may go on where it stopped */ if (quiet == null) { if (S.watch) gone.add(S.watch); S.watch = null; if (S.state !== 'idle') S.state = 'ended'; } clearTimeout(lostT); lostT = setTimeout(() => { if (!up()) S.gag = gagOf('down', to); draw(); }, Math.max(0, 1500 - (quiet || 0))); } else if (!was && up()) { clearTimeout(lostT); if (S.gag) S.gag = gagOf('up', to); if (!S.watch) open(true); } draw(); },
  hands(m) { if (m.to !== to) return; if (!m.on) letgo(); else if (S.note.startsWith('You are only')) S.note = ''; S.hands = !!m.on; draw(); },
  screens(m) { if (m.to === to) gotScreens(m.screens); },
  watch(m) { if (m.to !== to || gone.has(m.watch) || S.watch && m.watch !== S.watch) return; if (m.state === 'started') { clearTimeout(lateT); S.watch = m.watch; S.state = 'started'; S.had = true; S.size = [m.width || 16, m.height || 9]; if (m.screen != null) S.screen = m.screen; } else if (m.state === 'ended') { S.watch = null; S.state = 'ended'; S.why = m.why || ''; if (S.gag && up()) S.gag.hush = 1; letgo(); } draw(); },
  cursor(m) { if (m.watch === S.watch) S.cur = m; }, cursor_shape(m) { if (m.watch !== S.watch) return; try { const b = Uint8ClampedArray.from(atob(m.rgba), c => c.charCodeAt(0)); S.shape = { ...m, img: new ImageData(b, m.width, m.height) }; } catch { S.shape = null; } S.drawn = null; },
  job(j) { const o = S.jobs.get(j.job); if (!o) return; S.jobs.set(j.job, { ...o, ...j, name: o.name }); if (j.state === 'done') note(`${o.name} is on ${nm()}.`); if (j.state === 'failed') showError(`${o.name} did not get through.`); draw(); },
  error({ text }) { showError(text); },
};
// The far pointer. While you point, it is drawn under your hand at once; otherwise where the far side says it is.
function pointer(n) { const c = $('#ptr'); if (!c) return; const r = rect(), s = S.shape, local = S.near && n - S.near[2] < 500 && S.mouse === 'point', p = local ? S.near : S.cur && [S.cur.x, S.cur.y], seen = r.visible && p && (S.cur ? S.cur.visible : local); c.style.display = seen ? 'block' : 'none'; if (!seen) return; const k = Math.max(.6, r.width / S.size[0]); if (S.drawn !== (s || 1)) { S.drawn = s || 1; const g = c.getContext('2d'); if (s) { c.width = s.width; c.height = s.height; g.putImageData(s.img, 0, 0); } else { c.width = 18; c.height = 26; g.fillStyle = '#fff'; g.strokeStyle = '#000'; g.beginPath(); for (const [x, y] of [[1, 1], [1, 20], [6, 16], [9, 24], [12, 22.5], [9, 15], [15, 15]]) g.lineTo(x, y); g.closePath(); g.fill(); g.stroke(); } } c.style.width = c.width * k + 'px'; c.style.transform = `translate(${r.x - r.clip.x + p[0] * r.width - (s?.hot_x || 1) * k}px,${r.y - r.clip.y + p[1] * r.height - (s?.hot_y || 1) * k}px)`; }
(function tick() { const n = performance.now(); if (!document.hidden) { place(); pointer(n); gag(n); } requestAnimationFrame(tick); })();

drawNow();
run('status').then(s => { if (s?.failed) { S.failed = s.failed; S.why = s.failed; } run('devices').then(l => { on.devices(l); }); });
