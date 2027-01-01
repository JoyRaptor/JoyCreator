// Which of his devices know each other: the setting as two pictures of his own devices, and the quiet note when one came or went
// by itself. One file for the phone's page and the PC's, with its own style. Pure parts are tested in portal/ui-test.
(function (root) {
  'use strict';
  const paint = root.PortalColour || (typeof require === 'function' ? require('./colour.js') : null);
  const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const mid = color => { const s = paint.stops(color); return s[Math.floor(s.length / 2)]; };
  const W = 220, H = 140;

  // This one at the left, the others round it. Fewer than four are filled up with dotted ones: with two there is nothing to tell apart.
  function round(own, me) {
    const D = [{ ...me, me: true }, ...own].slice(0, 8);
    while (D.length < 4) D.push({ id: 'ghost' + D.length, ghost: true, kind: D.length % 2 ? 'computer' : 'phone', color: null });
    return D.map((d, i) => { const a = Math.PI + 2 * Math.PI * i / D.length; return { ...d, x: W / 2 + Math.cos(a) * 82, y: H / 2 + Math.sin(a) * 50 }; });
  }
  // The joins: each with each, or bridges, where some see some but not others.
  function pairs(n, all) {
    const out = [];
    for (let i = 0; i < n; i++) for (let k = i + 1; k < n; k++) if (all || !i && (k === 1 || k === n - 1) || k === i + 1 && i % 2) out.push([i, k]);
    return out;
  }
  function picture(own, me, all) {
    const D = round(own, me), u = all ? 'a' : 'o', tone = d => d.ghost ? '#6d6690' : mid(d.color), P = pairs(D.length, all);
    return `<svg class="kn-p" viewBox="0 0 ${W} ${H}" aria-hidden="true"><defs>${P.map(([i, k], n) => `<linearGradient id="kn-${u}${n}" gradientUnits="userSpaceOnUse" x1="${D[i].x.toFixed(1)}" y1="${D[i].y.toFixed(1)}" x2="${D[k].x.toFixed(1)}" y2="${(D[k].y + .01).toFixed(1)}"><stop stop-color="${esc(tone(D[i]))}"/><stop offset="1" stop-color="${esc(tone(D[k]))}"/></linearGradient>`).join('')}</defs>`
      + P.map(([i, k], n) => `<path class="kn-l${D[i].ghost || D[k].ghost ? ' g' : ''}" stroke="url(#kn-${u}${n})" d="M${D[i].x.toFixed(1)} ${D[i].y.toFixed(1)}L${D[k].x.toFixed(1)} ${(D[k].y + .01).toFixed(1)}"/>`).join('')
      + D.map(d => { const w = d.kind === 'phone' ? 15 : 32, h = d.kind === 'phone' ? 26 : 21; return `<rect class="kn-d${d.ghost ? ' g' : ''}" x="${(d.x - w / 2).toFixed(1)}" y="${(d.y - h / 2).toFixed(1)}" width="${w}" height="${h}" rx="4" style="--c:${esc(tone(d))}"/>`; }).join('') + '</svg>';
  }

  const WAYS = [[true, 'All know each other', 'Add a device once, and all of yours know it.'], [false, 'Only where I join them', 'Each knows only the ones you add to it.']];
  // s: {on, me: {kind, color}, devices}. The page hears `data-act="know:on"` or `know:off` (PC), or `data-act="know" data-id` (phone).
  function html(s, act) {
    const own = (s.devices || []).filter(d => d.mine);
    return `<div class="kn" role="radiogroup" aria-label="Which of your devices know each other">${WAYS.map(([on, name, says]) => `<button type="button" class="kn-b" role="radio" aria-checked="${!!s.on === on}" ${act(on ? 'on' : 'off')}>${picture(own, s.me, on)}<b>${name}</b><span>${says}</span></button>`).join('')}</div>`;
  }

  // What came or went by itself, in one line. `L`: all news of one kind that has not been read yet, {name, by}.
  const list = L => L.length < 2 ? L.join('') : L.slice(0, -1).join(', ') + ' and ' + L[L.length - 1];
  function words(kind, L) {
    const names = list(L.map(d => d.name)), who = L[0].by, one = L.length < 2;
    if (kind === 'mine') return `${names} ${one ? 'is' : 'are'} yours again`;
    return kind === 'added' ? `${names} ${one ? 'was' : 'were'} added${who ? ' by ' + who : ''}` : kind === 'again' ? `${names} ${one ? 'was' : 'were'} set up again. The old ${one ? 'one is' : 'ones are'} gone`
      : `${names} ${one ? 'is a friend’s device' : 'are friends’ devices'} now${who ? '. ' + who + ' said so' : ''}`;
  }
  const FRIEND = { ask: d => `Make ${d.name} a friend’s device`, sure: d => `${d.name} can still send you files. It can’t see your folders, your screens or what you copy, on any of your devices. You can turn it back.`, yes: 'Make it a friend’s', now: 'Yes, make it a friend’s', no: 'Keep it mine', back: d => `${d.name} is mine` };

  // Taking a device off everywhere: those that came through it, all ticked. An unknown one loses its tick and goes with it. Nothing is
  // shown when nobody came, or when the engine does not know the question.
  const CAME = 'These came with it. Keep them?';
  const brought = r => r && Array.isArray(r.devices) ? r.devices.filter(d => d && d.id && d.name) : [];
  const kept = (L, off) => L && L.length ? { keep: L.map(d => d.id).filter(id => !(off && off.has(id))) } : {};
  // act: id => the attributes of its button; color: id => the device's color.
  const came = (L, off, act, color) => !L || !L.length ? '' : `<div class="kn-c" role="group" aria-label="${CAME}"><p>${CAME}</p>${L.map(d => `<button type="button" role="checkbox" aria-checked="${!off.has(d.id)}" style="--c:${esc(mid(color(d.id)))}" ${act(d.id)}><i></i><span>${esc(d.name)}</span></button>`).join('')}</div>`;

  // What the engine answers to `introduce`: whether they know each other, and whether it can make a device a friend's on all of his at once.
  // `introduce` is older than `demote`, so the answer says so itself. Until it does nothing offers it, and the sentence is never untrue.
  const heard = r => ({ on: r && typeof r.on === 'boolean' ? r.on : null, demote: !!(r && r.demote === true) });

  const STYLE = `.kn{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:14px;margin:6px 0 14px}.kn-b{display:flex;flex-direction:column;align-items:center;gap:3px;padding:12px 12px 16px;border:0;border-radius:26px;background:none;color:#a49ec2;font:400 14px/1.350 Archivo,system-ui,sans-serif;text-align:center;box-shadow:inset 0 0 0 1px #ffffff42}.kn-b b{font-weight:600;font-size:16px;color:#ddd8f2}.kn-b[aria-checked=true]{box-shadow:inset 0 0 0 2px #ff4f9a,0 0 22px #ff4f9a33}.kn-b[aria-checked=true] b{color:#fff}.kn-b:focus-visible{outline:2px solid #fff;outline-offset:3px}
.grp .kn{grid-template-columns:1fr 1fr;gap:10px}.grp .kn-b{padding:8px 8px 12px;border-radius:20px;font-size:12.500px}.grp .kn-b b{font-size:14px}.grp .kn-d{stroke-width:3}.grp .kn-l{stroke-width:2.400}
.kn-p{width:100%;max-width:300px;overflow:visible;transition:opacity .2s}.kn-b[aria-checked=false] .kn-p{opacity:.8}.kn-l{fill:none;stroke-width:1.600}.kn-l.g,.kn-d.g{stroke-dasharray:3 4;opacity:.6}.kn-d{fill:#0b0912;stroke:var(--c);stroke-width:2}.kn-b[aria-checked=true] .kn-d{filter:drop-shadow(0 0 4px var(--c))}
.kn-c{margin:4px 0 14px}.kn-c p{margin:0 0 2px;color:#f3f0ff;font-size:14px}.kn-c button{display:flex;align-items:center;gap:12px;width:100%;min-height:44px;padding:0;border:0;border-radius:12px;background:none;box-shadow:none;color:#f3f0ff;font:500 15px/1.250 Archivo,system-ui,sans-serif;text-align:left}.kn-c i{flex:none;box-sizing:border-box;width:22px;height:22px;border-radius:7px;border:2px solid var(--c);display:grid;place-items:center}.kn-c i::after{content:"";width:6px;height:11px;margin-top:-3px;border:solid #0b0912;border-width:0 2.500px 2.500px 0;transform:rotate(45deg);opacity:0}.kn-c [aria-checked=true] i{background:var(--c)}.kn-c [aria-checked=true] i::after{opacity:1}.kn-c [aria-checked=false]{color:#a49ec2}.kn-c [aria-checked=false] i{opacity:.7}.kn-c button:focus-visible{outline:2px solid #fff;outline-offset:2px}
.kn-n{position:fixed;z-index:60;left:50%;top:calc(env(safe-area-inset-top,0px) + 14px);transform:translate(-50%,0);display:flex;align-items:center;gap:10px;box-sizing:border-box;width:max-content;max-width:min(460px,calc(100vw - 24px));min-height:52px;padding:4px 8px 4px 16px;border-radius:26px;background:#171322;color:#f3f0ff;font:500 14px/1.300 Archivo,system-ui,sans-serif;box-shadow:inset 0 0 0 1px #ffffff1f,0 10px 30px #000a;animation:kn-in .22s cubic-bezier(.2,.8,.2,1)}.kn-n i{flex:none;width:10px;height:10px;border-radius:50%;background:var(--c);box-shadow:0 0 8px var(--c)}.kn-n span{flex:1 1 auto;min-width:0;padding:6px 0}.kn-n>svg,.kn-n>img{flex:none;width:20px;height:20px;margin:-3px 0}.kn-n em{flex:none;display:flex;font-style:normal}.kn-n button{flex:none;min-width:44px;min-height:44px;padding:0 12px;border:0;border-radius:22px;background:none;color:#ff78b8;font:600 14px Archivo,system-ui,sans-serif}.kn-n button.x{color:#a49ec2;font-size:20px;padding:0}.kn-n.go{opacity:0;transition:opacity .3s}@keyframes kn-in{from{opacity:0;transform:translate(-50%,-12px)}}body:has(.grp) .kn-n{left:12px;transform:none;max-width:44vw;animation-name:kn-up}/* On a phone it stays within the height of the title: the tabs below it are never covered. */@media(max-width:699px){.kn-n{top:calc(env(safe-area-inset-top,0px) + 8px);min-height:44px;gap:8px;padding:2px 4px 2px 14px;font-size:13px;line-height:1.200;left:12px;transform:none;max-width:calc(100vw - 82px);animation-name:kn-up}.kn-n:has(em):not(.stay) .x{display:none}.kn-n.stay:has(em){padding-right:52px}.kn-n.stay:has(em) button.x{position:absolute;right:4px;top:4px;width:44px;height:44px}.kn-n:has(.do+.do){flex-wrap:wrap;gap:0 8px;padding:8px 8px 0 14px}.kn-n:has(.do+.do) span{padding:0}.kn-n:has(.do+.do) button{min-height:34px}.kn-n:has(.do+.do) em{flex-basis:100%;margin-left:8px}}@keyframes kn-up{from{opacity:0;transform:translateY(-12px)}}@media(prefers-reduced-motion:reduce){.kn-n{animation:none}}`;
  const dress = () => { if (!document.getElementById('kn-style')) document.head.append(Object.assign(document.createElement('style'), { id: 'kn-style', textContent: STYLE })); };

  // The note: it asks nothing and leaves by itself. More of the same join it instead of piling up.
  let news = null, box = null, going = 0, now = '';
  const tell = () => window.dispatchEvent(new Event('kn-note'));       // the page under it shows the name it covers somewhere else
  const away = () => { clearTimeout(going); if (box) box.remove(); box = news = null; now = ''; tell(); };
  // press: what can be done about it, [[words, do], …], two at most. `seen`: this one stays until he has touched it, and then that is called.
  function put(says, color, press, folder, seen) {
    const P = press || [];
    dress();
    if (!box) { box = document.createElement('div'); box.className = 'kn-n'; box.setAttribute('role', 'status'); }
    const on = document.querySelector('dialog[open]') || document.body;                 // an open window covers everything that is not in it
    if (box.parentNode !== on) { on.append(box); if (on !== document.body) { const b = box; on.addEventListener('close', () => { if (box === b) document.body.append(b); }, { once: true }); } }
    now = says;
    box.classList.remove('go');
    box.classList.toggle('stay', !!seen);      // it does not leave by itself, so its way out is always seen
    box.style.setProperty('--c', mid(color));
    box.innerHTML = `${folder ? paint.fileIcon('folder', color, 20) : '<i></i>'}<span>${esc(says)}</span>${P.length ? `<em>${P.map(p => `<button type="button" class="do">${esc(p[0])}</button>`).join('')}</em>` : ''}<button type="button" class="x" aria-label="Close">×</button>`;
    box.querySelectorAll('.do').forEach((b, i) => { b.onclick = () => { if (seen) seen(); away(); P[i][1](); }; });
    box.querySelector('.x').onclick = box.querySelector('span').onclick = () => { if (seen) seen(); away(); };
    tell();
    clearTimeout(going);
    if (!seen) going = setTimeout(() => { if (box) box.classList.add('go'); going = setTimeout(away, 320); }, 12000);
  }
  // Its buttons say what they do and to what, so that none is taken for the way to be rid of the note; for that there is OK.
  // kind: 'added' | 'again' | 'friend' | 'mine'; d: {id, name, by, color}; press: [words, do] for one that stands alone, or nothing.
  function note(kind, d, press) {
    news = news && news.kind === kind && news.by === (d.by || '') ? { ...news, L: [...news.L.filter(x => x.id !== d.id), d] } : { kind, by: d.by || '', L: [d] };
    put(words(kind, news.L), d.color, news.L.length < 2 && press ? [press, ['OK', () => {}]] : []);
  }

  const api = { CAME, brought, kept, came, heard, html, list, picture, pairs, round, words, note, put, shown: () => now, away, dress, FRIEND };
  if (typeof module !== 'undefined') module.exports = api; else root.PortalKnow = api;
})(typeof window !== 'undefined' ? window : globalThis);
