// One map of everything that is shared: his folders on one side, his devices on the other, a line where a folder is kept.
// A line is as full as the folder is there, in the color of the device. A tap on a folder or a device brings its lines
// forward, a tap on the other side draws one or takes it off. One file for the phone's page and the PC's, with its own style.
// The engine decides, this only shows and asks. Pure parts are tested in portal/ui-test.
(function (root) {
  'use strict';
  const paint = root.PortalColour || (typeof require === 'function' ? require('./colour.js') : null);
  const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const size = n => n < 1e6 ? Math.max(1, Math.round(n / 1e3)) + ' KB' : n < 1e9 ? Math.round(n / 1e6) + ' MB' : (n / 1e9).toFixed(n < 1e10 ? 1 : 0).replace('.0', '') + ' GB';
  const ago = ms => { const [n, w] = ms < 36e5 ? [Math.round(ms / 6e4), 'minute'] : ms < 864e5 ? [Math.round(ms / 36e5), 'hour'] : [Math.round(ms / 864e5), 'day']; return n < 1 ? 'just now' : `${n} ${w}${n === 1 ? '' : 's'} ago`; };
  const mid = color => { const s = paint.stops(color); return s[Math.floor(s.length / 2)]; };

  // Lines of one folder and one device: {folder, device, mode: 'same'|'copy', is: 'done'|'moving'|'room'|'waits', part: 0 to 1, left: bytes, by?}
  const lineOf = (s, f, d) => s.lines.find(l => l.folder === f && l.device === d);

  // Folders whose devices stand high stand high too: fewer lines cross. Worked out when the map opens, not while he draws.
  function order(s) {
    const at = new Map(s.devices.map((d, i) => [d.id, i]));
    const mean = f => { const L = s.lines.filter(l => l.folder === f.id && at.has(l.device)); return L.length ? L.reduce((n, l) => n + at.get(l.device), 0) / L.length : 1e3; };
    return s.folders.map((f, i) => [f, mean(f), i]).sort((a, b) => a[1] - b[1] || a[2] - b[2]).map(x => x[0].id);
  }

  // Where everything stands in a room of this size. It may be taller than the room: then the map scrolls as one.
  const LOW = 46, HIGH = 88;
  function layout(folders, devices, w, h) {
    const wide = Math.min(w, 860), left = (w - wide) / 2, side = Math.max(112, Math.min(230, wide * (wide < 420 ? .36 : .335))), n = Math.max(folders, devices, 1);
    const tall = Math.max(h, n * LOW + 8), col = k => { const step = Math.min(HIGH, (tall - 8) / Math.max(1, k)), top = (tall - step * k) / 2; return Array.from({ length: k }, (_, i) => top + step * (i + .5)); };
    return { w, tall, side, left, x1: left + side, x2: left + wide - side, f: col(folders), d: col(devices), step: Math.min(HIGH, (tall - 8) / n) };
  }
  const curve = (x1, y1, x2, y2) => { const b = (x2 - x1) * .52; return `M${x1} ${y1.toFixed(1)}C${(x1 + b).toFixed(1)} ${y1.toFixed(1)} ${(x2 - b).toFixed(1)} ${y2.toFixed(1)} ${x2} ${y2.toFixed(1)}`; };
  const spot = (x1, y1, x2, y2, t) => { const b = (x2 - x1) * .52, u = 1 - t, k = [u * u * u, 3 * u * u * t, 3 * u * t * t, t * t * t]; return [k[0] * x1 + k[1] * (x1 + b) + k[2] * (x2 - b) + k[3] * x2, (k[0] + k[1]) * y1 + (k[2] + k[3]) * y2]; };

  // The line nearest to a tap, or none within a finger's width.
  function nearest(lines, x, y, far) {
    let best = null, near = far;
    for (const l of lines) for (let t = 0; t <= 1; t += .04) { const p = spot(...l.at, t), q = Math.hypot(p[0] - x, p[1] - y); if (q < near) { near = q; best = l; } }
    return best;
  }

  // From the engine's `folder_map`: `on` has one entry for each device that keeps the folder or is wished to. 'here' is this device.
  // Only his own devices are on the map, and what he has taken off is gone from it at once, also where the device is away.
  const WHY = ['asks', 'paused', 'missing', 'stuck'];
  function from(r, look) {
    const me = { id: 'here', name: '', me: true, kind: look.here === 'phone' ? 'phone' : 'computer', color: look.me, state: 'online', room: r.room }, own = (look.devices || []).filter(d => d.mine);
    const lines = [], folders = (r.folders || []).map(f => {
      const L = f.on || [], most = Math.max(0, ...L.map(x => x.files || 0)), whole = Math.max(0, ...L.map(x => x.bytes || 0));
      for (const x of L) {
        if (x.want === 'off' || x.device !== 'here' && !own.some(d => d.id === x.device)) continue;
        // It counts at the moment, or did when it went: the numbers are from before, or there are none yet.
        const unknown = x.counted_ms === null, counts = unknown || x.counted_ms > (x.age_ms || 0);
        const behind = x.behind || 0, all = Math.max(most, (x.files || 0) + behind), idle = x.now === 'waits',      // nobody who has it is there: whatever is missing is not known, so it is never called done
          // By size, not by number: many small files are little of a folder with films in it.
          left = x.how && !unknown && (behind || idle) ? Math.max(0, whole - (x.bytes || 0)) : 0,
          part = !x.how || unknown ? 0 : left ? (x.bytes || 0) / whole : behind ? Math.max(0, all - behind) / all : idle ? all ? (x.files || 0) / all : 0 : 1, again = x.how === 'receives' && x.want === 'on',      // it only receives, and he wants it to take part again
          // Chosen for this very device: it only comes when one that has it is there.
          first = x.device === 'here' && !x.how, giver = first && L.some(y => y.how && y.device !== 'here' && own.some(d => d.id === y.device && d.state === 'online')),
          why = x.device === 'here' && (look.folders || []).some(q => q.id === f.id && q.moves) ? 'moves' : !WHY.includes(x.now) ? '' : x.now === 'asks' && again ? 'yes' : x.now;
        lines.push({ folder: f.id, device: x.device, mode: x.how === 'copy' || !again && (x.how === 'receives' || !x.how && x.want === 'receive') ? 'copy' : 'same', is: x.now === 'room' ? 'room' : first && !why ? giver ? 'moving' : 'waits' : x.waits || why || idle ? 'waits' : part < 1 || x.now === 'working' ? 'moving' : 'done', part, left, togo: behind, why, idle: idle || first, ...(counts && !idle ? { count: unknown ? null : { files: x.files, age: x.counted_ms } } : {}) });
      }
      return { id: f.id, name: f.name, bytes: Math.max(0, ...L.map(x => x.bytes || 0)) };
    });
    return { folders, devices: [me, ...own.map(d => ({ id: d.id, name: d.name, kind: d.kind, color: d.color, state: d.state }))], lines, walls: { ...look.walls, here: look.walls && look.walls.me } };
  }

  // What is said of one line: where the folder is, and how far.
  const here = d => d.me ? `this ${d.kind === 'phone' ? 'phone' : 'computer'}` : d.name;
  function told(l, d) {
    const on = here(d);
    const come = l.left ? size(l.left) : l.togo ? `${l.togo.toLocaleString('en-US')} file${l.togo === 1 ? '' : 's'}` : '';
    if (l.why) return { yes: `waits for your yes on ${on}.`, asks: `asks you something on ${on}.`, paused: `is paused on ${on}.`, moves: `is being moved on ${on}.`, missing: `cannot be found on ${on}.`, stuck: `has files that need a look on ${on}.` }[l.why];
    if (l.is === 'room') return `waits for ${l.left ? size(l.left) + ' of ' : ''}room on ${on}. It goes on by itself.`;
    if (l.count !== undefined) return `${d.state === 'offline' ? 'was still being counted on' : 'is being counted on'} ${on}. ${l.count ? `${l.count.files.toLocaleString('en-US')} file${l.count.files === 1 ? '' : 's'} at the last count, ${ago(l.count.age)}.` : 'How many files it has there is not known yet.'}`;
    if (l.is === 'moving') return `is on its way to ${on}${come ? `, ${come} to come` : ''}.`;
    if (l.is === 'waits' && (d.me || l.idle && d.state !== 'offline')) return `comes to ${on} when a device that has it is back.`;
    if (l.is === 'waits' || d.state === 'offline' && l.part < 1) return `goes to ${on} when it is back.`;
    return l.mode === 'copy' ? `has a safe copy on ${on}. What is deleted elsewhere stays there.` : `is the same on ${on}.`;
  }

  const DEVICE = {
    computer: '<rect x="1.500" y="1.500" width="37" height="24" rx="4"/><path d="M14 30.500h12"/>',
    phone: '<rect x="11.500" y="1.500" width="17" height="30" rx="4"/><path d="M18 27.500h4"/>'
  };
  const device = (d, walls) => {
    const c = mid(d.color), pic = walls && walls[d.id], r = d.kind === 'phone' ? 'x="11.500" y="1.500" width="17" height="30"' : 'x="1.500" y="1.500" width="37" height="24"', id = 'pm-c-' + esc(d.id);
    return `<svg class="pm-dv" viewBox="0 0 40 33" aria-hidden="true" style="--c:${esc(c)}">${pic ? `<clipPath id="${id}"><rect ${r} rx="4"/></clipPath><image href="${esc(pic)}" ${r} preserveAspectRatio="xMidYMid slice" clip-path="url(#${id})"/>` : ''}${DEVICE[d.kind === 'phone' ? 'phone' : 'computer']}</svg>`;
  };
  const folder = (f, s) => {
    const all = s.devices.filter(d => lineOf(s, f.id, d.id)).map(d => mid(d.color));
    return paint.fileIcon('folder', all.length ? { name: 'all', stops: all } : null, 36);
  };

  function draw(s, w, h) {
    const F = (s.order || order(s)).map(id => s.folders.find(f => f.id === id)).filter(Boolean), D = s.devices, G = layout(F.length, D.length, w, h), p = s.pick || {};
    const lit = l => p.line ? p.line[0] === l.folder && p.line[1] === l.device : p.folder ? p.folder === l.folder : p.device ? p.device === l.device : null;
    const lines = s.lines.map(l => ({ ...l, i: F.findIndex(f => f.id === l.folder), k: D.findIndex(d => d.id === l.device) })).filter(l => l.i >= 0 && l.k >= 0)
      .map(l => ({ ...l, at: [G.x1 + 8, G.f[l.i], G.x2 - 8, G.d[l.k]], on: lit(l) })).sort((a, b) => !!a.on - !!b.on);
    const one = l => {
      const path = curve(...l.at), part = Math.max(0, Math.min(1, l.part)), end = part < 1 && part > 0 ? spot(...l.at, part) : null, m = spot(...l.at, .5), n = spot(...l.at, .52), turn = Math.atan2(n[1] - m[1], n[0] - m[0]) * 180 / Math.PI;
      return `<g class="pm-l ${l.is} ${l.on ? 'on' : l.on === false ? 'off' : ''}" style="--c:${esc(mid(D[l.k].color))}" stroke="url(#pm-g${l.k})"><path class="way" d="${path}"/><path class="full" d="${path}" pathLength="1" stroke-dasharray="${part < 1 ? part.toFixed(3) + ' 2' : 'none'}"/>`
        + (l.is === 'moving' ? `<path class="run" d="${path}" pathLength="1" style="--p:${part.toFixed(3)}"/>` : '') + (end ? `<circle class="tip" cx="${end[0].toFixed(1)}" cy="${end[1].toFixed(1)}" r="${l.is === 'room' && l.on ? 4.500 : 3}"/>` : '')
        + (l.on && l.mode === 'copy' && l.is !== 'room' ? `<path class="one" d="M-4-5 3 0l-7 5" transform="translate(${m[0].toFixed(1)} ${m[1].toFixed(1)}) rotate(${turn.toFixed(1)})"/>` : '') + '</g>';
    };
    const node = (q, kind, y, i) => {
      const f = kind === 'folder', mine = p[kind] === q.id || p.line && p.line[f ? 0 : 1] === q.id, over = f ? p.device : p.folder;
      const l = over ? lineOf(s, f ? q.id : over, f ? over : q.id) : null, faint = p.line ? !mine : p[kind] ? !mine : false;
      const says = over ? (f ? q.name : q.me ? 'This one' : q.name) + (l ? ', kept there. Take it off' : ', not there. Keep it there') : q.name;
      return `<button type="button" class="pm-n ${f ? 'f' : 'd'} ${mine ? 'mine' : ''} ${faint ? 'faint' : ''} ${over ? l ? 'has' : 'free' : ''} ${q.state === 'offline' || q.state === 'asleep' ? 'away' : ''}" data-pm="${kind}" data-a="${esc(q.id)}" ${over ? `aria-pressed="${!!l}"` : `aria-expanded="${!!mine}"`} aria-label="${esc(says)}"`
        + ` style="--c:${esc(f ? '#ffffff' : mid(q.color))};top:${(y - G.step / 2).toFixed(1)}px;height:${G.step.toFixed(1)}px;width:${G.side.toFixed(1)}px;${f ? 'left' : 'right'}:${G.left}px"><span>${esc(q.me ? 'This ' + (q.kind === 'phone' ? 'phone' : 'computer') : q.name)}${!f && (q.state === 'offline' || q.state === 'asleep') ? '<small>Away</small>' : ''}</span>${f ? folder(q, s) : device(q, s.walls)}<i></i></button>`;
    };
    return { lines, G, html: `<div class="pm-in" style="height:${G.tall}px"><svg class="pm-w" width="${w}" height="${G.tall}" aria-hidden="true"><defs>${D.map((d, k) => { const c = paint.stops(d.color); return `<linearGradient id="pm-g${k}" gradientUnits="userSpaceOnUse" x1="${G.x1}" x2="${G.x2}" y1="0" y2="0">${c.map((q, i) => `<stop offset="${c.length > 1 ? i / (c.length - 1) : 0}" stop-color="${esc(q)}"/>`).join('')}</linearGradient>`; }).join('')}</defs>${lines.map(one).join('')}</svg>`
      + `${F.map((f, i) => node(f, 'folder', G.f[i])).join('')}${D.map((d, k) => node(d, 'device', G.d[k])).join('')}</div>` };
  }

  // What waits for him on this very device is one tap away.
  const go = (l, d) => l && d && d.me && /^(yes|asks|missing|stuck)$/.test(l.why) ? `<button type="button" class="pm-b" data-pm="go" data-a="${esc(l.folder)}">Show me</button>` : '';

  // The line at the foot: always one height, so that nothing jumps.
  function foot(s) {
    const p = s.pick || {}, f = s.folders.find(q => q.id === (p.line ? p.line[0] : p.folder)), d = s.devices.find(q => q.id === (p.line ? p.line[1] : p.device));
    if (s.wrong) return `<p role="alert">${esc(s.wrong)}</p>`;
    if (s.sure) return `<p role="alert"><b>${esc(s.sure.head)}.</b> ${esc(s.sure.says)}</p><button type="button" class="pm-b" data-pm="sure">${esc(s.sure.yes)}</button><button type="button" class="pm-b" data-pm="unsure">${esc(s.sure.no)}</button>`;
    // What he did last is said with its choice; a line that was tapped as well.
    const at = p.line || s.last, F = at && s.folders.find(q => q.id === at[0]), D = at && s.devices.find(q => q.id === at[1]);
    if (F && D) {
      const l = lineOf(s, F.id, D.id);
      if (!l) return `<p role="status"><b>${esc(F.name)}</b> is no longer kept the same on ${esc(here(D))}. Its files stay there.</p><button type="button" class="pm-b" data-pm="toggle">Put it back</button>`;
      return `<p role="status"><b>${esc(F.name)}</b> ${esc(told(l, D))}</p>${go(l, D)}<div class="pm-seg" role="radiogroup" aria-label="How">${[['same', 'The same'], ['copy', 'Safe copy']].map(([k, w]) => `<button type="button" role="radio" aria-checked="${l.mode === k}" data-pm="mode" data-a="${k}">${w}</button>`).join('')}</div><button type="button" class="pm-b" data-pm="toggle">Take off</button>`;
    }
    // What is not done yet is said with the folder; the marks on its lines need no guessing then.
    if (f) {
      const open = s.lines.filter(q => q.folder === f.id && q.is !== 'done'), l = open.find(q => go(q, s.devices.find(x => x.id === q.device))) || open[0], on = l && s.devices.find(q => q.id === l.device);
      return `<p role="status"><b>${esc(f.name)}</b>${on ? ' ' + esc(told(l, on)) : `${f.bytes ? ', ' + size(f.bytes) : ''}. Tap a device to turn it on or off. Files already there stay.`}</p>${go(l, on)}`;
    }
    if (d) return `<p role="status"><b>${esc(d.me ? 'This ' + (d.kind === 'phone' ? 'phone' : 'computer') : d.name)}</b>${d.room ? ` has ${size(d.room)} free` : ''}. Tap a folder to turn it on or off. Files already there stay.</p>`;
    return '<p role="status">Tap a folder or a device.</p>';
  }

  // Why this line stays, or nothing: the last one would leave the folder kept nowhere.
  const last = (s, q) => lineOf(s, q.folder, q.device) && s.lines.filter(l => l.folder === q.folder).length < 2 ? `${(s.folders.find(f => f.id === q.folder) || {}).name} is only there. Keep it on another device first.` : '';

  // A tap: what is picked next, and what to ask the engine for.
  function tapped(s, kind, id) {
    const p = s.pick || {}, other = kind === 'folder' ? p.device : p.folder;
    if (other) return { ask: { folder: kind === 'folder' ? id : other, device: kind === 'folder' ? other : id } };
    return { pick: p[kind] === id ? null : { [kind]: id } };
  }

  const STYLE = `.pm{display:flex;flex-direction:column;height:100%;min-height:0;color:#f3f0ff;font-family:Archivo,system-ui,sans-serif}.pm-r{flex:1;min-height:0;overflow:auto;overscroll-behavior:contain}.pm-in{position:relative}
.pm-w{position:absolute;inset:0;overflow:visible}.pm-l{fill:none;stroke-width:1.800;stroke-linecap:round;transition:opacity .2s}.pm-l .way{opacity:.2}.pm-l .full{opacity:.8}.pm-l.done .way{display:none}.pm-l.on{stroke-width:3.200}.pm-l.on .full{opacity:1;filter:drop-shadow(0 0 5px var(--c))}.pm-l.on .way{opacity:.34}.pm-l.off{opacity:.1}
.pm-l .tip{fill:var(--c);stroke:none}.pm-l.room.on .tip{fill:#0b0912;stroke:var(--c);stroke-width:2}.pm-l .one{stroke:var(--c);stroke-width:2.200;stroke-linejoin:round;fill:none}.pm-l.on .one{stroke:#fff;stroke-width:2.600}
.pm-l .run{stroke:#fff;stroke-width:2.600;stroke-dasharray:.05 2;animation:pm-run 1.900s linear infinite}@keyframes pm-run{from{stroke-dashoffset:.05;opacity:0}20%{opacity:.95}80%{opacity:.95}to{stroke-dashoffset:calc(-1*var(--p));opacity:0}}
.pm-n{position:absolute;display:flex;align-items:center;gap:9px;padding:0 0 0 14px;margin:0;border:0;background:none;color:inherit;font:500 13px/1.200 Archivo,system-ui,sans-serif;text-align:right;transition:opacity .2s;-webkit-tap-highlight-color:transparent}.pm-n.d{flex-direction:row-reverse;text-align:left;padding:0 14px 0 0}.pm-n span{flex:1;min-width:0;overflow:hidden;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow-wrap:break-word;color:#ddd8f2}.pm-n>svg,.pm-n>img{flex:none;width:36px;height:36px}.pm-dv{fill:#0b0912;stroke:var(--c);stroke-width:2.200;stroke-linecap:round}.pm-n.d>.pm-dv{width:40px;height:33px}
.pm-n i{position:absolute;top:50%;width:7px;height:7px;margin:-3.500px;border-radius:50%;background:#4a4468}.pm-n.f i{right:-8px}.pm-n.d i{left:-8px;background:var(--c)}.pm-n small{display:block;font-size:.86em;color:#a49ec2}.pm-n.faint{opacity:.35}.pm-n.mine span{color:#fff}.pm-n.mine>svg{filter:drop-shadow(0 0 9px color-mix(in srgb,var(--c) 70%,transparent))}
.pm-n.has span{color:#fff}.pm-n.free span{color:#a49ec2}.pm-n.free>svg{opacity:.45}.pm-n.free i{width:15px;height:15px;margin:-7.500px;background:linear-gradient(#cfc8ee,#cfc8ee) center/9px 1.500px no-repeat,linear-gradient(#cfc8ee,#cfc8ee) center/1.500px 9px no-repeat,#0b0912;box-shadow:0 0 0 1px #57507a}.pm-n:focus-visible{outline:2px solid #ff4f9a;outline-offset:-4px;border-radius:14px}.pm-n:hover span{color:#fff}
.pm-f{flex:none;display:flex;flex-wrap:wrap;align-items:center;justify-content:center;gap:8px 12px;min-height:112px;padding:8px 16px 14px;box-sizing:border-box}.pm-f p{margin:0;font-size:14px;line-height:1.350;color:#c3bfda;text-align:center}.pm-f b{color:#fff}.pm .pm-f button.pm-b,.pm-seg button{min-height:44px;padding:0 15px;border:0;border-radius:22px;background:#1d1830;color:#f3f0ff;font:600 14px Archivo,system-ui,sans-serif}.pm-seg{display:flex;background:#1d1830;border-radius:22px}.pm-seg button{background:none;color:#a49ec2}.pm-seg button[aria-checked=true]{background:#3a2f5e;color:#fff}
.pm .pm-in button.pm-n.f{text-align:right}.pm .pm-in button.pm-n.d{text-align:left}.pm-n.d.free i{left:-13px}.pm-n.f.free i{right:-13px}.pm .pm-in button.pm-n{background:none;box-shadow:none;border-radius:12px;min-height:0;min-width:0;font:500 13px/1.200 Archivo,system-ui,sans-serif}@media(max-width:480px){.pm .pm-in button.pm-n{font-size:12.500px;font-stretch:100%;gap:5px;padding-left:4px}.pm .pm-in button.pm-n.d{padding:0 4px 0 12px}.pm-n.f>svg,.pm-n.f>img{width:30px;height:30px}.pm-n.d>.pm-dv{width:32px;height:27px}}@media(min-width:700px){.pm-f{min-height:64px}.pm .pm-in button.pm-n{font-size:15px}}@media(prefers-reduced-motion:reduce){.pm-l .run{animation:none;opacity:0}.pm-l,.pm-n{transition:none}}`;

  // On a page: `ask(what, args)` tells the engine; it may ask him first with `update({sure: {head, says, yes, no, go}})`; `close` leaves. The page gives the news with `update`.
  function open(box, first, ask) {
    let s = { pick: null, ...first }, now = null;
    s.order = order(s);
    if (!document.getElementById('pm-style')) document.head.append(Object.assign(document.createElement('style'), { id: 'pm-style', textContent: STYLE }));
    box.innerHTML = '<div class="pm"><div class="pm-r"></div><div class="pm-f"></div></div>';
    const room = box.querySelector('.pm-r'), low = box.querySelector('.pm-f');
    const show = () => {
      const at = document.activeElement && room.contains(document.activeElement) ? document.activeElement.dataset : null, top = room.scrollTop;
      now = draw(s, room.clientWidth, room.clientHeight);
      room.innerHTML = now.html;
      room.scrollTop = top;
      low.innerHTML = foot(s);
      if (at && at.pm) { const b = [...room.querySelectorAll('[data-pm]')].find(q => q.dataset.pm === at.pm && q.dataset.a === at.a); if (b) b.focus({ preventScroll: true }); }
    };
    const toggle = q => { const l = lineOf(s, q.folder, q.device); s.wrong = last(s, q); const was = s.last && s.last[0] === q.folder && s.last[1] === q.device && s.last[2]; s.last = null; if (s.wrong) return; s.last = [q.folder, q.device, l ? l.mode : '']; ask(l ? 'off' : 'on', { ...q, mode: l ? l.mode : was || (s.lines.find(x => x.folder === q.folder) || {}).mode || 'same' }); };
    room.addEventListener('click', e => {
      const b = e.target.closest('[data-pm]');
      s.wrong = '';
      s.sure = null;
      if (b) { const t = tapped(s, b.dataset.pm, b.dataset.a); if (t.ask) toggle(t.ask); else { s.pick = t.pick; s.last = null; } return show(); }
      const r = room.firstChild.getBoundingClientRect(), hit = nearest(now.lines.filter(l => l.on !== false), e.clientX - r.left, e.clientY - r.top, 18);
      s.last = null;
      s.pick = hit ? { line: [hit.folder, hit.device] } : null;
      show();
    });
    low.addEventListener('click', e => {
      const b = e.target.closest('[data-pm]'), p = s.pick && s.pick.line || s.last;
      if (!b) return;
      if (/sure/.test(b.dataset.pm)) { const go = s.sure && s.sure.go; s.sure = null; if (b.dataset.pm === 'sure' && go) go(); return show(); }
      if (b.dataset.pm === 'go') return ask('go', { folder: b.dataset.a });
      if (!p) return;
      const q = { folder: p[0], device: p[1] };
      if (b.dataset.pm === 'mode') ask('mode', { ...q, mode: b.dataset.a }); else toggle(q);
      show();
    });
    const watch = new ResizeObserver(show);
    watch.observe(room);
    show();
    return { update(more) { Object.assign(s, more); for (const f of s.folders) if (!s.order.includes(f.id)) s.order.push(f.id); show(); }, back() { if (!s.pick) return false; s.pick = s.last = s.sure = null; s.wrong = ''; show(); return true; }, close() { watch.disconnect(); box.textContent = ''; } };
  }

  const api = { open, from, order, layout, nearest, told, tapped, last, draw, foot, spot, device, STYLE };
  if (typeof module !== 'undefined') module.exports = api; else root.PortalMap = api;
})(typeof window !== 'undefined' ? window : globalThis);
