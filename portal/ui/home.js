// What the designed screens do not draw on the canvas: connecting a device, Omniclip and files, in the same design. The
// room (live.js) is home, and is where devices and transfers live. In a plain browser this does nothing.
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

(function () {
  'use strict';
  const root = typeof window === 'undefined' ? globalThis : window;
  const paint = root.PortalColour || require('./colour.js');

  const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g,
    c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

  const size = n => n < 1e3 ? n + ' B' : n < 1e6 ? Math.round(n / 1e3) + ' KB' : n < 1e9 ? (n / 1e6).toFixed(1) + ' MB' : (n / 1e9).toFixed(2) + ' GB';

  // What to call the thing in his hand: the app runs on both, and the bridge does not say which.
  const hand = () => root.screen && Math.min(root.screen.width, root.screen.height) >= 600 ? 'tablet' : 'phone';

  // What is said about a device is only what the engine knows.
  function where(d) {
    if (d.state === 'online') return d.path === 'relay' ? 'Connected, through a relay' : 'Connected';
    return d.state === 'asleep' ? 'Asleep' : 'Not reachable right now';
  }

  const button = (act, label, more, kind) =>
    `<button type="button" class="hb${kind ? ' ' + kind : ''}" data-act="${act}"${more ? ` data-id="${esc(more)}"` : ''}>${label}</button>`;

  // Whose screen can be opened from here: any own device that is here, his other phones and tablets too. What only a computer has
  // (trackpad, sound, media keys, windows) goes by PortalReal.computers and stays there.
  const visible = d => !!d.mine && d.state === 'online' && (d.kind === 'computer' || d.kind === 'phone');

  // What can be done with one device, as [act, words].
  function actions(d) {
    const out = d.kind === 'computer' && d.mine && d.state === 'online'
      ? [['control', 'Trackpad'], ['screen', 'See screen'], ['type', 'Type'], ['sound', 'Sound']] : visible(d) ? [['screen', 'See screen']] : [];
    return out.concat([['send', 'Send files'], ['mine', d.mine ? 'Mine: yes' : 'Mine: no'], ['forget', 'Forget']]);
  }

  const subtitle = (devices, controlling, look) => controlling || devices.some(d => sought(d, look)) ? ''
    : devices.length ? 'No computer of yours is reachable now' : 'Add a device to begin';

  // The devices from left to right: `mid` in the middle, those that are here next to it, then asleep, then away at the edges.
  function lineup(devices, mid) {
    const rank = d => d.id === mid ? -1 : d.state === 'online' ? (d.mine ? 0 : 1) : d.state === 'asleep' ? 2 : 3;
    const line = [];
    devices.map((d, i) => [d, i]).sort((a, b) => rank(a[0]) - rank(b[0]) || a[1] - b[1])
      .forEach(([d], i) => { if (i % 2) line.unshift(d); else line.push(d); });
    return line;
  }

  // Under the one in the middle, only what the picture does not say.
  // `look`: {id, missed} while a tap on it has this phone look for it, and once that found nothing.
  const lost = d => d.kind === 'computer' && !!d.mine && d.state !== 'online';
  // `stranger`: it answered, but no longer has this phone in its list. Waiting does not help then, only adding it again.
  const forgot = d => lost(d) && !!d.stranger;
  // `any`: Portal was just opened and is calling them all.
  const sought = (d, look) => !!look && (look.any ? lost(d) && !forgot(d) && d.state !== 'asleep' : look.id === d.id && !look.missed);
  const short = (d, look) => forgot(d) ? 'Tap to add it again' : look && look.any && sought(d, look) ? 'Connecting…' : lost(d) ? look && look.id === d.id ? look.missed ? 'No answer. Is it on, with Joy Portal open?' : 'Looking for it…'
    : (d.state === 'asleep' ? 'Asleep' : 'Not reachable') + '. Tap to try again.'
    : d.state === 'asleep' ? 'Asleep. Files wait for it.' : d.state !== 'online' ? 'Not reachable. Files wait for it.'
    : d.slow ? 'Slow link' : d.path === 'relay' ? 'Through a relay' : d.mine ? '' : 'Can send you files';

  // How much of the omniclip is kept: [name, words, choices, how a choice reads].
  const mb = n => n >= 1000 ? (n / 1000).toFixed(1).replace('.0', '') + ' GB' : n + ' MB';
  const LIMITS = [['pins', 'Pinned clips, at most', [20, 50, 100, 200, 500], n => String(n)], ['megabytes', 'Room for pins', [50, 200, 500, 1000, 2000], mb],
    ['days', 'Keep a pin', [0, 30, 90, 365], n => n ? n === 365 ? 'For a year' : 'For ' + n + ' days' : 'Until I unpin it'], ['list', 'Recent clips, at most', [25, 50, 100, 200, 500], n => String(n)]];
  const usedWords = l => l.used.pins ? l.used.pins + (l.used.pins === 1 ? ' pin, ' : ' pins, ') + mb(Math.max(1, Math.round(l.used.megabytes))) : 'None yet';
  const limitRows = l => LIMITS.map(([k, words, all, says]) => `<label class="lim"><span>${words}</span><select data-limit="${k}">${[...new Set([...all, l[k]])].sort((a, b) => a - b).map(n => `<option value="${n}"${n === l[k] ? ' selected' : ''}>${says(n)}</option>`).join('')}</select></label>`).join('');

  // What is seldom done to a device. Joybot has it, for the one in the middle.
  const seldom = d => [['mine', d.name + ' is mine'], ['forget', 'Forget ' + d.name]];
  const know_ = root.PortalKnow || (typeof require === 'function' ? require('./know.js') : null);

  // Whether "everywhere" means more than "only here": it is his own, and he has another own device besides this one.
  const more = (L, d) => !!d.mine && (L || []).some(x => x.mine && x.id !== d.id);

  // What Joybot offers in his conversation, by page (LOOK.md, "What Joybot can set"). Data only: the app draws it with the chat's
  // own parts and says what was touched; what it does is done here. q: {d: the device meant, ways, stay, limits, ai: {service}}.
  function options(page, q) {
    const d = q.d, has = L => L.filter(Boolean), one = hand();
    // It counts only once both have said it, so that comes first.
    const own = d => `Has to be on in both places: here and on ${d.name}. Then they share what you copy and can control each other. Until then they only send files.`;
    const says = d => { const w = where(d); return `${d.name} is ${w[0].toLowerCase()}${w.slice(1)}.`; };
    const stay = q.stay == null ? null : { id: 'stay', kind: 'switch', words: 'Stay connected', on: !!q.stay, note: `Your own devices reach this ${one} while Joy Portal is closed. Android shows a small notice, and it uses some battery.` };
    const limits = !q.limits ? [] : LIMITS.map(([k, words, all, says]) => ({ id: 'limit:' + k, kind: 'choice', words, now: String(q.limits[k]), all: [...new Set([...all, q.limits[k]])].sort((a, b) => a - b).map(n => [String(n), says(n)]) }));
    const pins = limits.length ? { id: 'pins', kind: 'group', words: 'Pinned clips', now: usedWords(q.limits), rows: limits } : null;
    // Whether his computer may ask this phone's AI. The key is never here; only the service's name is.
    const think = d => !q.ai || !d.mine || d.kind !== 'computer' ? [] : [{ id: 'think:' + d.id, kind: 'switch', words: `Joybot on ${d.name} may use this ${one}’s AI`, on: !!d.think, note: `Your key stays on this ${one}. What you ask there goes through it to ${q.ai.service || 'the AI service you set up'}.` }];
    // To make it his own he hands over the keys, which is a page: so that way it is a way out of the chat, not a switch.
    // Those that came through it, all ticked, in the same question: they part from it too when it goes, or becomes a friend's.
    const came = d => { const L = (q.brought || {})[d.id]; return L && L.length ? { asks: know_.CAME, ticks: L.map(x => [x.id, x.name]) } : {}; };
    const about = d => !d ? [] : [...(d.mine && !q.demote ? [] : [d.mine ? { id: 'friend:' + d.id, kind: 'ask', words: know_.FRIEND.ask(d), sure: know_.FRIEND.sure(d), yes: know_.FRIEND.yes, no: know_.FRIEND.no, ...came(d) } : { id: 'mine:' + d.id, kind: 'go', words: seldom(d)[0][1], note: own(d) }]),
      ...think(d),
      { id: 'forget:' + d.id, kind: 'ask', words: seldom(d)[1][1], sure: `Forget ${d.name}? It has to be added again to come back.`, yes: 'Yes, forget it', no: 'Keep it', ...(more(q.devices, d) ? { sure: `Remove ${d.name}? Your files stay. “Everywhere” takes it off your other devices too, and asks for your fingerprint or PIN.`, yes: 'Remove here', other: 'Remove everywhere', no: 'Cancel', ...came(d) } : {}) }], its = about(d);
    // Everything is everything: all his devices, the one in the middle first, each folded with its own two rows.
    const each = d ? [d, ...(q.devices || []).filter(x => x.id !== d.id)] : [];
    const w = q.ways, copies = !w ? [] : has([{ id: 'way', kind: 'choice', open: true, words: 'What I copy goes to my devices', now: w.now, all: w.all }, w.need && (w.press === 'Turn it on' ? { id: 'allow', kind: 'do', words: w.press, note: w.need } : { id: 'allow', kind: 'fix', words: w.need, yes: w.press })]);
    const go = (id, words) => ({ id, kind: 'go', words });
    // Quicker with three fingers on the touchpad itself; here for one hand.
    const pace = q.pace == null || !d || d.kind !== 'computer' ? null : { id: 'pace', kind: 'choice', words: 'Touchpad speed', now: String(q.pace), all: [...new Set([50, 70, 85, 100, 120, 150, 200, 300, q.pace])].sort((a, b) => a - b).map(n => [String(n), n + '%']), note: 'Or slide three fingers sideways on the touchpad.' };
    // Only once a pen was here. No page says that there is none, and nothing comes up when a new one is met.
    const pen = q.pens && q.pens.length ? go('pen', 'What the pen’s buttons do') : null;
    const know = q.know == null || !(q.devices || []).some(x => x.mine) ? null : go('know', 'Which devices know each other');
    const all = has([stay, pace, ...copies.map(c => ({ ...c, open: false })), pins, ...each.map(x => ({ id: 'its:' + x.id, kind: 'group', words: x.name, now: x.mine ? 'My own device' : '', rows: about(x) })), know, pen, go('design', 'Look and design'), go('texts', 'Messages on your computer'), go('wall', `Choose this ${one}’s picture`), { id: 'ownwall', kind: 'do', words: `Use the ${one}’s own wallpaper` }]);
    const at = page === 'omni' ? [copies.length || pins ? 'Copies marked secret are never read. The rest goes where you say.' : '', has([...copies, pins])]
      : page === 'device' && d ? [says(d), actions(d).filter(a => ['screen', 'type', 'send'].includes(a[0])).map(a => go(a[0] + ':' + d.id, a[1])).concat(its)]
        : page === 'room' && d ? [says(d), has([pace, ...its, pen, stay])]
          : page === 'files' && stay ? ['Files can come in while Joy Portal is closed, if I stay connected.', [stay]] : ['', []];
    return at[0] && at[1].length ? { say: at[0], rows: at[1], all: { say: 'Here is everything.', rows: all } } : { say: 'What would you like to change?', rows: all, all: null };
  }

  // With nothing paired the app is the connection screen; the first pairing takes it home.
  function landing(devices, view, auto) {
    if (!devices.length && view === 'room') return 'add';
    if (devices.length && view === 'add' && auto) return 'room';
    return view;
  }

  function jobWords(j) {
    const pct = j.total > 0 ? Math.min(100, Math.floor(j.done / j.total * 100)) : 0;
    return j.state === 'done' ? (j.dir === 'in' ? 'In your Joy Portal folder' : 'Sent')
      : j.state === 'failed' ? 'Stopped'
        : j.state === 'waiting' ? 'Waiting for the other device'
          : (j.dir === 'in' ? 'Arriving' : 'Sending') + (j.total > 0 ? `, ${pct}% of ${size(j.total)}` : '');
  }

  function job(j, s) {
    const active = j.state === 'moving' || j.state === 'waiting';
    const pct = j.total > 0 ? Math.min(100, Math.floor(j.done / j.total * 100)) : 0;
    const d = s.devices.find(x => x.id === j.from), whose = d && d.color;
    return `<li class="job"><div class="row">${paint.fileIcon(paint.kindOf(j.name), whose, 30)}<div class="grow"><b>${esc(j.name)}</b><span class="dim">${jobWords(j)}</span></div>${active ? root.PortalReal.sign('cancel', 'close', 'Cancel ' + j.name, j.job) : ''}</div>`
      + (active ? `<div class="meter"><i style="width:${pct}%;${paint.fill(whose)}"></i></div>` : '') + '</li>';
  }

  // A problem is one short line with one button.
  function notes(s) {
    let out = '';
    if (s.about && !s.about.real) out += '<p class="note">This build has no engine. The devices here are pretend and nothing is sent.</p>';
    if (s.about && s.about.problem) out += `<div class="row note" role="alert"><span class="grow">${esc(s.about.problem)}</span>${s.about.lost ? button('startover', 'Start again', '') : button('retry', 'Try again', '')}</div>`;
    else if (s.message) out += `<div class="row note" role="alert"><span class="grow">${esc(s.message)}</span>${button('dismiss', 'OK', '')}</div>`;
    return out;
  }

  function transfers(s) {
    const mine = s.jobs.filter(j => j.dir === 'in');
    return mine.length ? `<h2>Coming to this ${hand()}</h2><ul>${mine.slice().reverse().slice(0, 5).map(j => job(j, s)).join('')}</ul>` : '';
  }

  const theirs = () => `<div class="row">${button('scan', 'Scan their code', '')}${button('paste', 'Paste their code', '')}</div>`;

  // What pairing makes: this phone, the other device, and the line that will join them.
  const PAIR = '<svg class="pair" viewBox="0 0 300 120" aria-hidden="true"><defs><linearGradient id="pl" x1="0" x2="1"><stop offset="0" stop-color="#ff6f8f"/><stop offset="1" stop-color="#38c8ff"/></linearGradient></defs>'
    + '<rect x="26" y="20" width="44" height="82" rx="9" stroke="#ff8a7a"/><path d="M42 93h12" stroke="#ff8a7a"/><rect x="170" y="20" width="104" height="66" rx="8" stroke="#38c8ff"/><path d="M156 100h132" stroke="#38c8ff"/>'
    + '<path class="link" d="M78 60.500h84.500" stroke="#c08bff"/></svg>';

  const seen_ = s => ({ devices: s.devices, walls: s.walls, jobs: s.jobs });
  const VIEWS = {
    // The connection screen: one main action at a time.
    add(s) {
      const back = s.back && s.devices.find(x => x.id === s.back);
      if (back) {
        return PAIR + (s.joining ? `<p class="lead mid">Calling ${esc(back.name)}…</p><p class="dim pad mid">Both will show a number.</p>`
          : `<p class="lead mid">${esc(back.name)} doesn’t know this ${hand()} anymore.</p><p class="pad mid">Click <b>Add a device</b> there, then point this ${hand()} at the code. Your files are safe.</p>` + button('scan', 'Scan its code', '', 'main wide'));
      }
      if (s.typing) {
        return `<textarea id="theirs" rows="4" placeholder="Paste their code here" aria-label="The other device’s code">${esc(s.theirs)}</textarea>`
          + button('join', s.joining ? 'Calling…' : 'Connect', '', 'main wide');
      }
      if (s.ticket) {
        return `<img class="qr" alt="Pairing code" src="data:image/svg+xml,${encodeURIComponent(s.qr)}">`
          + `<p class="dim pad mid">Scan this with the other device. Keep it open until both show a number.</p>`
          + `<textarea readonly rows="2" aria-label="This phone’s code">${esc(s.ticket)}</textarea>`
          + `<div class="row">${button('copy', 'Copy', '')}${button('share', 'Send it', '')}</div>` + theirs();
      }
      return PAIR + '<p class="lead">Connect your computer or another phone.</p><p class="dim pad">Open Joy Portal on it too.</p>'
        + button('show', 'Show my code', '', 'main wide') + theirs();
    },
    number(s) {
      return `<p class="pad">Does <b>${esc(s.peer)}</b> show the same number?</p><p class="num">${esc(s.number)}</p>`
        + (s.answered ? '<p class="dim pad">Waiting for the other side…</p>' : `<div class="row">${button('no', 'No', '', 'wide')}${button('yes', 'Yes, the same', '', 'main wide')}</div>`)
        + button('home', 'Cancel', '', 'wide');
    },
    own(s) {
      const d = s.devices.find(x => x.id === s.ownId);
      return HandKeys.html(d || { id: s.ownId, name: 'that device' }, 'phone');
    },
    same(s) {
      const q = s.twin || {}, d = s.devices.find(x => x.id === q.id) || { id: q.id, name: q.name };
      return HandKeys.same(d, { tone: paint.main(d.color), folders: (s.folders || []).some(f => (f.with || []).some(w => w.id === q.old)) });
    },
    omni(s) { return root.PortalReal.omniView(Object.assign({}, s.real, seen_(s), tiles()), Date.now()); },
    // This phone's own part of Files: the folders that are the same on his devices, each on the wires of those that keep it.
    kept(s) {
      const L = s.folders || [], on = {}, all = [{ id: '', color: s.real.me }].concat(s.devices);
      const has = f => [''].concat((f.with || []).map(w => w.id));
      L.forEach((f, k) => { for (const id of has(f)) on[id] = k; });
      const wires = all.filter(d => d.id in on).map(d => ({ id: d.id, color: d.color, last: on[d.id] }));
      const lanes = wires.length ? Object.assign((f, k) => root.PortalReal.wiresHtml(wires, k, has(f)), { n: wires.length }) : null;
      return `<div class="omni${wires.length ? ' wired' : ''}"><div class="clipbar">${root.PortalReal.strip(Object.assign({}, s.real, seen_(s)), { can: [''].concat(root.PortalReal.computers(s.devices).map(d => d.id)), chosen: '', act: 'from', says: 'Files of', having: on })}</div>${s.keeps(lanes)}</div>` + transfers(s);
    },
    files(s) { if (s.keeps && s.kept) return VIEWS.kept(s); return root.PortalReal.filesView(Object.assign({}, s.real, seen_(s), { keeps: !!s.keeps }), Date.now()) + transfers(s); },
    know(s) { return `<div class="knowp">${know_.html({ on: s.know, me: { kind: 'phone', color: s.real.me }, devices: s.devices }, k => `data-act="know" data-id="${k}"`)}</div>`; },
    pen(s) { return root.PortalPen.html(s.pen, (root.innerHeight || 740) < 480); },
    fresh(s) { return root.PortalReal.filesView(Object.assign({}, s.real, seen_(s), { items: s.real.fresh }), Date.now(), true) + transfers(s); }
  };

  // How many columns of squares fit, and how wide one is.
  const tiles = () => { const w = Math.min(root.innerWidth || 412, 900), n = Math.max(2, Math.min(6, Math.floor(w / 114))); return { columns: n, column: (w - 24 - (n - 1) * 8) / n }; };
  const TITLES = { add: 'Add a device', number: 'Same number?', own: 'The keys', same: 'Added', omni: 'Omniclip', files: 'Files', fresh: 'Just now', pen: 'Pen', know: 'Together' };

  // Where a tap on the big title, or Android's back, goes. 'room' is home; 'leave' is out of Joy Portal.
  function parent(s) {
    if (s.view === 'omni' && s.real.reading) return 'closeread';
    if (s.view === 'omni' && Object.keys(s.real.chosen || {}).length) return 'choosenone';
    if (s.view === 'pen' && s.pen.keys) return 'penback';
    if (s.view === 'pen' && s.pen.open) return 'penshut';
    if (s.view === 'files' && s.real.path && !(s.keeps && s.kept)) return 'folderup';
    if (s.view === 'add' && s.back) return 'room';
    if (s.view === 'add' && (s.typing || s.ticket)) return 'connect';
    if (s.view === 'number' || (s.view === 'own' && !s.devices.length)) return 'connect';
    if (s.view === 'add' && !s.devices.length) return 'leave';
    return 'room';
  }

  function render(s, style) {
    const title = s.view === 'add' && !s.devices.length ? 'Joy Portal' : s.view === 'add' && s.back ? 'Add it again' : TITLES[s.view];
    return `<header><h1 class="ti ${style || ''}" data-act="up" role="button" aria-label="Up a level">${title}</h1><button type="button" class="orb" data-act="joybot" aria-label="Joybot: settings"><img src="art/bot.png" alt=""></button></header>`
      + `<div class="body">${notes(s)}${VIEWS[s.view](s)}</div>`;
  }

  const fresh = () => ({ know: null, demote: false, brought: {}, keeps: null, kept: true, folders: [], view: 'room', auto: false, typing: false, walls: {}, about: null, devices: [], jobs: [], ticket: '', qr: '', theirs: '', joining: false, peer: '', number: '', answered: false, ownId: '', message: '', pen: { pens: [], at: '', open: '', keys: null, wrong: '' }, real: { clips: null, said: '', useOn: '', from: '', path: '', items: null, fresh: null, error: '', slow: false, squares: false, reading: '', full: null, undo: '' } });

  // Who went with a removed device: what it had brought here goes too, and he is told by name. `m` is the answer of `forget`, or the
  // event `removed_by`, which also says who removed it.
  const wentWith = (m, name) => {
    const L = (m && m.also || []).map(d => d.name), gone = name || m && m.name || '', all = L.length > 1 ? L.slice(0, -1).join(', ') + ' and ' + L[L.length - 1] : L[0] || '';
    const first = m && m.by ? (gone ? `${m.by} removed ${gone}, so it is gone here too.` : `${m.by} removed a device.`) : gone && L.length ? `${gone} is forgotten.` : '';
    return [first, all && `${all} came with it and ${L.length > 1 ? 'are' : 'is'} gone too.`].filter(Boolean).join(' ');
  };
  root.PortalHome = { options, wentWith, limitRows, usedWords, render, fresh, parent, landing, actions, lineup, short, lost, sought, seldom, subtitle, jobWords, where, esc };
  if (typeof module === 'object' && module.exports) module.exports = root.PortalHome;
  if (typeof document === 'undefined' || !root.__portalNative) return;

  const $ = id => document.getElementById(id), portal = root.portal;
  const state = fresh();
  const real = root.PortalReal;
  state.real = real.data;
  const home = document.createElement('div');
  home.id = 'home';
  $('stage').appendChild(home);
  const back = document.createElement('button');
  back.type = 'button';
  back.id = 'leave';
  back.setAttribute('aria-label', 'Back to Joy Portal');
  back.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M15 5l-7 7 7 7"/></svg>';
  document.body.insertBefore(back, $('scr'));
  const menu = document.createElement('dialog');
  menu.className = 'joybot';
  menu.innerHTML = '<h2 tabindex="-1" autofocus>Joybot</h2>' + root.PortalReal.sign('', 'close', 'Close', '', '', ' data-m="close"') + '<div class="here"></div><div class="dl2"><button type="button" data-m="stay" class="stay" role="switch" aria-checked="false"><span>Stay connected</span><b>Off</b></button><p class="stayw">Your own devices can reach this ' + hand() + ' while Joy Portal is closed; Android shows a small notice, and it uses some battery.</p><button type="button" data-m="design">Look and design</button><div class="pins"></div><button type="button" data-m="texts">Messages on your computer</button><button type="button" data-m="wall">Choose this ' + hand() + '’s picture</button><button type="button" data-m="ownwall">Use the ' + hand() + '’s own wallpaper</button></div><div class="dl2 its"></div><div class="dl2 rest"><button type="button" data-m="all">All settings</button></div>';
  document.body.appendChild(menu);
  const room = root.PortalLive;
  // What the chat shows of this page, and what he touched there. Sent anew whenever something in it has changed, so that a card
  // always says what is true. `chat` is the page, and empty while the chat is not open.
  let staying = null, chat = '', told = '';
  const offer = () => root.PortalHome.options(chat, { d: about ? state.devices.find(x => x.id === about) : room.middle(), devices: state.devices, ways: root.PortalReal.ways(real.data), stay: staying, pace: root.PortalLivePace && !about ? root.PortalLivePace.now() : null, limits, ai, pens: state.pen.pens, know: state.know, demote: state.demote, brought: state.brought });
  // Who came through whom, asked when he may want to take one off.
  const cameBy = done => Promise.all(state.devices.filter(d => more(state.devices, d)).map(d => ask('brought', { id: d.id }).then(r => [d.id, know_.brought(r)], () => [d.id, []])))
    .then(L => { state.brought = Object.fromEntries(L.filter(x => x[1].length)); done(); });
  const tell = say => {
    if (!chat) return;
    const o = offer(), s = JSON.stringify(o);
    if (s === told && !say) return;
    told = s;
    portal.cmd('joybot_rows', say ? { ...o, wrong: say } : o).catch(() => {});
  };
  portal.on('joybot_closed', () => { chat = about = ''; });
  portal.on('joybot_set', ({ id, value, keep }) => {
    const [k, a] = String(id).split(/:(.*)/s), v = String(value), sorry = e => { if (chat) tell(e && e.message || String(e)); else fail(e); }; // once the chat has gone, the page says it
    if (k === 'stay') ask('app_stay', { on: value === true }).then(() => stay(), sorry);
    else if (k === 'pace') root.PortalLivePace.set(+v).then(() => tell());
    else if (k === 'way') real.way(v);
    else if (k === 'allow') real.allow();
    else if (k === 'limit') ask('clip_limits', { [a]: +v }).then(l => { limits = l; tell(); }, sorry);
    else if (k === 'mine') ACT.mine(a);
    else if (k === 'friend') { if (value === 'yes') ACT.friend(a, Array.isArray(keep) ? { keep } : {}); }
    else if (k === 'know') go('know');
    else if (k === 'think') ask('set_think', { id: a, on: value === true }).then(devices, sorry);
    else if (k === 'forget') { if (value === 'yes' || value === 'other') ACT.forgetyes(a, value === 'other', Array.isArray(keep) ? { keep } : {}); }
    else if (k === 'screen' || k === 'type' || k === 'send') ACT[k](a);
    else if (k === 'design') design(true);
    else if (k === 'pen') go('pen');
    else if (k === 'texts' || k === 'wall' || k === 'ownwall') ask({ texts: 'app_texts', wall: 'app_pick_wallpaper', ownwall: 'app_own_wallpaper' }[k]).catch(sorry);
  });
  // "Stay connected", as the phone has it.
  function stay(on) {
    ask('app_stay', on === undefined ? {} : { on }).then(r => {
      const b = menu.querySelector('.stay'), is = staying = !!(r && r.on);
      tell();
      b.setAttribute('aria-checked', is);
      b.querySelector('b').textContent = is ? 'On' : 'Off';
    }, () => {});
  }
  // One device: what can be done with it, whose it is, and forgetting it, which asks once more. With Joybot's own list it is
  // the one in the middle; a device that is held has the list to itself.
  let about = '', here = '';
  const unticked = new Set();
  const ticks = d => know_.came(state.brought[d.id], unticked, id => `data-m="keeps" data-dev="${esc(id)}"`, id => (state.devices.find(x => x.id === id) || {}).color);
  let asking = true;       // which question the menu has open: forgetting it (true), or 'friend'
  // What he offers first belongs to the page he is called from. On Omniclip that is all of it; the rest is one tap further.
  function ours() {
    const at = document.activeElement, had = menu.contains(at) && at.dataset.act ? [at.dataset.act, at.dataset.id] : null;
    menu.classList.toggle('ctx', !!here);
    menu.querySelector('.here').innerHTML = !here ? '' : real.waysHtml(real.data) + '<p class="stayw">A copy marked secret is never read.</p>';
    if (had) for (const b of menu.querySelectorAll('.here [data-act]')) if (b.dataset.act === had[0] && b.dataset.id === had[1]) b.focus();
  }
  function its(sure) {
    const d = about ? state.devices.find(x => x.id === about) : room.middle(), row = (act, words) => `<button type="button" data-m="${act}" data-id="${esc(d.id)}">${esc(words)}</button>`;
    menu.classList.toggle('one', !!(about && d));
    menu.querySelector('h2').textContent = about && d ? d.name : here ? 'Omniclip' : 'Joybot';
    menu.querySelector('.its').innerHTML = !d ? '' : (about ? `<p class="stayw">${esc(where(d))}</p>` + actions(d).filter(a => ['screen', 'type', 'send'].includes(a[0])).map(a => row(a[0], a[1])).join('') : '')
      + (sure === 'friend' ? ticks(d) + row('friendyes', know_.FRIEND.now) + row('friendno', know_.FRIEND.no) + `<p class="stayw">${esc(know_.FRIEND.sure(d))}</p>` : d.mine ? state.demote ? row('friend', know_.FRIEND.ask(d)) : '' : row('mine', know_.FRIEND.back(d)))
      + (sure === true && more(state.devices, d) ? ticks(d) + row('forgetyes', `Remove ${d.name}: only here`) + row('forgetall', `Remove ${d.name}: everywhere`) : row(sure === true ? 'forgetyes' : 'forget', sure === true ? 'Tap again to forget ' + d.name : seldom(d)[1][1]));
  }
  // Pinned clips and their limits: one line that says what is used, and opens. Not there before the engine knows the command.
  let limits = null, limitsOpen = false;
  function pins() {
    tell();
    menu.querySelector('.pins').innerHTML = !limits ? '' : `<button type="button" data-m="pins" aria-expanded="${limitsOpen}"><span>Pinned clips</span><small>${esc(usedWords(limits))}</small></button>${limitsOpen ? limitRows(limits) : ''}`;
  }
  const askLimits = () => ask('clip_limits').then(l => { limits = l && l.used ? l : null; pins(); }, () => {});
  menu.addEventListener('change', e => {
    const k = e.target.dataset.limit;
    if (k) ask('clip_limits', { [k]: +e.target.value }).then(l => { limits = l; pins(); }, x => { askLimits(); menu.close(); fail(x); });
  });
  // The AI this phone has set up, by the name of its service. Not there in an app that cannot say.
  let ai = null;
  const askAi = () => ask('app_ai').then(a => { ai = a || null; tell(); }, () => {});
  // His button opens Joy Creator's own chat over this page (LOOK.md, "What Joybot can set"). Until the app can do that, and from the chat's
  // own settings button, it is the list of settings.
  const joybot = id => {
    about = id || '';
    const omni = !id && (state.view === 'omni' || state.view === 'room' && room.tab() === 3);
    chat = id ? 'device' : omni ? 'omni' : state.view;
    const o = offer(), old = () => { chat = ''; settings(id); };
    told = JSON.stringify(o);
    const e = document.querySelector('#room .orb, .orb'), r = e && e.getBoundingClientRect();
    portal.cmd('joybot', { page: chat, ...o, from: r ? [r.left, r.top, r.width, r.height].map(Math.round) : null }).then(a => {
      if (!a || !a.open) { old(); return; }
      stay(); askLimits(); askAi(); cameBy(tell);
      if (omni) { real.auto(); real.alone(); }
    }, old);
  };
  portal.on('joybot_settings', () => settings());
  const settings = id => {
    about = id || '';
    here = !about && (state.view === 'omni' || state.view === 'room' && room.tab() === 3) ? 'omni' : '';
    if (!about) { stay(); limitsOpen = false; pins(); askLimits(); }
    cameBy(() => {});
    if (here) { real.auto(); real.alone(); }
    ours();
    its();
    if (!menu.open) menu.showModal();
  };
  // The folders that are the same on his devices. Before the engine knows them, Files is only what the others share.
  const keep = root.PortalFolders && root.PortalFolders.start({
    here: 'phone', pick: 'app_pick_place', cmd: (n, a) => portal.cmd(n, a), on: (n, f) => portal.on(n, f),
    look: () => ({ devices: state.devices, me: real.data.me, walls: state.walls }),
    redraw() { state.keeps = keep.known() ? keep.html : null; state.folders = keep.data.folders; root.tabDots = keep.count() ? { 2: keep.count() } : null; root.PortalKeeps = keep.known(); draw(); }
  });
  try { state.kept = localStorage.getItem('portalFiles') !== 'theirs'; } catch (e) { /* this phone's */ }
  const mine_ = on => { state.kept = on; try { localStorage.setItem('portalFiles', on ? 'mine' : 'theirs'); } catch (e) { /* for this run */ } };
  const inDesign = () => !document.body.classList.contains('home') && !room.shown();

  // His files: the PC's own explorer (portal/windows/ui/explorer.js), by finger. It has a place of its own that is never drawn anew, because
  // a finger that carries a file loses it when the element it came down on goes. Until the engine answers for this phone's files,
  // and in a build without the explorer, Files stays the page it was.
  const mineOf = id => state.devices.find(d => d.id === id);
  const files = root.PortalExplorer && root.PortalExplorer.start({
    touch: true, bin: 'Recently deleted', cmd: far, on: (n, f) => portal.on(n, f), redraw() { root.PortalFiles = files && files.known; draw(); }, stops: id => paint.stops(!id || id === 'here' ? real.data.me : (mineOf(id) || {}).color),
    name: id => !id || id === 'here' ? hand() === 'tablet' ? 'Tablet' : 'Phone' : (mineOf(id) || { name: 'that device' }).name, others: () => state.devices.length > 0,
    devices: () => [{ id: 'here', name: hand() === 'tablet' ? 'Tablet' : 'Phone', kind: 'phone', state: 'online', mine: true, wall: state.walls.me }].concat(state.devices.map(d => ({ id: d.id, name: d.name, kind: d.kind, state: d.state, mine: d.mine, wall: state.walls[d.id] }))),
    older: id => older.has(id), alone: () => true, keepsNone: () => state.devices.length > 0 && !!keep && keep.known() && !(keep.data.folders.length + keep.data.offers.length), holds: () => {}, received: () => false,
    // For the row of folders: what is kept the same with other devices, and whether Android lets the page see everything already.
    kept: () => !keep || !keep.known() ? [] : [...keep.data.folders.map(f => { const [words, n] = root.PortalFolders.say(f, state.devices, keep.data.versions); return { fo: 'open', id: f.id, name: f.name, path: f.path, n, still: !!f.paused, words }; }), ...keep.data.offers.map(o => ({ fo: 'offer', id: o.id, name: o.name, n: 1, words: 'Take it?' }))],
    sees: () => !!(state.access && state.access.allowed), mapped: () => !!(keep && keep.data.map && keep.data.map.folders && keep.data.map.folders.length), out() {}, drag() {},
    send: (id, paths) => ask('send_files', { to: id, paths }).then(r => r && r.job), get: (id, paths, l) => names_(id, paths, l).then(p => ask('fetch', { from: id, paths: p })).then(r => r && r.job), flying: () => rides(),
    addPlace: () => ask('app_pick_place').then(() => true, e => { fail(e); return false; }), shaped: q => { if (shell) for (const k of ['wide', 'find', 'look']) shell.classList.toggle(k, !!q[k]); },
    // The wall goes on in the drawer: the very picture that is behind the page now.
    ground(c) { const b = $('bg'), p = b.getBoundingClientRect(), q = c.parentElement.getBoundingClientRect(), t = c.offsetTop, w = c.offsetWidth, h = c.offsetHeight, k = b.width / (p.width || 1); if (!w || !h || !b.width) return; c.width = w * k; c.height = h * k; c.getContext('2d').drawImage(b, (q.left - p.left) * k, (q.top + t - p.top) * k, w * k, h * k, 0, 0, w * k, h * k); }
  });
  // A device whose Joy Portal does not know the explorer's questions yet still shows what it shares, by name, and gives it.
  const older = new Set(), asks = [];
  portal.on('browse', d => { for (const q of asks.splice(0)) if (q.to === d.to && q.path === (d.path || '')) q.yes(d.items || []); else asks.push(q); });
  const look_ = (to, path) => new Promise((yes, no) => {
    const q = { to, path, yes }, late = setTimeout(() => { if (asks.includes(q)) asks.splice(asks.indexOf(q), 1); no(new Error(`${(mineOf(to) || { name: 'That device' }).name} does not answer right now.`)); }, 9000);
    asks.push(q); q.yes = l => { clearTimeout(late); yes(l); }; q.no = e => { clearTimeout(late); no(e); };
    ask('browse', { to, path }).then(r => { if (r && !r.pending && asks.includes(q)) { asks.splice(asks.indexOf(q), 1); q.yes(r.items || []); } }, e => { clearTimeout(late); if (asks.includes(q)) asks.splice(asks.indexOf(q), 1); no(e); });
  });
  function far(name, a) {
    const to = a && a.device; if (!to || to === 'here') return ask(name, a);
    // The drawer may ask for the places before the page has heard that this device is an older one.
    // One that only could not answer just now is not older: it is asked again. And an older one may have been brought up to date since.
    if (!older.has(to) || name === 'files_home') return ask(name, a).then(r => { older.delete(to); return r; }).then(r => name === 'files_home' && r ? { ...r, can: [...new Set([...(r.can || []), 'get'])] } : r).catch(e => { if (root.PortalExplorer.rules.soon(e.message) || name !== 'files_home' && !(name === 'files_folders' && !a.path)) throw e; return simple(to, name, a).then(r => { if (name === 'files_home') older.add(to); return r; }); });
    return simple(to, name, a);
  }
  // Getting still goes by the names of the folders a device shares. A file the explorer shows by its full path is looked up there, and
  // taken only when the one that lies there has the same name and size: never another one.
  async function names_(to, paths, l) {
    if (older.has(to)) return paths;
    const roots = (await look_(to, '')).filter(i => i.dir).map(i => i.path || i.name), out = [];
    for (const [i, p] of paths.entries()) {
      const f = (l && l[i]) || {}; let hit = '';
      for (const c of root.PortalExplorer.rules.shared(p, roots)) {
        const at = c.lastIndexOf('/'), there = await look_(to, at < 0 ? '' : c.slice(0, at)).catch(() => []), name = c.slice(at + 1).toLowerCase();
        if (there.some(q => q.name.toLowerCase() === name && !!q.dir === !!f.dir && (q.dir || q.size === f.size))) { hit = c; break; }
      }
      if (!hit) throw new Error(`${(mineOf(to) || { name: 'That device' }).name} only gives what is in a folder it shares. ${f.name || 'This'} is not in one.`);
      out.push(hit);
    }
    return out;
  }
  async function simple(to, name, a) {
    const item = i => ({ id: i.path, name: i.name, path: i.path, dir: !!i.dir, size: i.size || 0, at: i.at, kind: i.dir ? 'folder' : paint.kindOf(i.name), on: [to] }), of = l => [l.filter(i => i.dir).map(item).sort((x, y) => x.name.localeCompare(y.name)), l.filter(i => !i.dir).map(item).sort((x, y) => y.at - x.at)];
    if (name === 'files_home') { const [folders, recent] = of(await look_(to, '')); return { folders, recent, more: false, can: ['get'] }; }
    if (name === 'files_list' && a.path) { const [folders, items] = of(await look_(to, a.path)), q = a.after ? [] : items.slice(0, a.count || 500); return { items: q, folders, total: items.length, more: false }; }
    if (name === 'files_folders') { let at = ''; return { folders: of(await look_(to, a.path || ''))[0].map(f => ({ path: f.path, name: f.name, inside: true, on: [to] })), levels: String(a.path || '').split('/').filter(Boolean).map(n => ({ name: n, path: at += (at ? '/' : '') + n })) }; }
    if (name === 'files_list') { const q = String(a.text || '').toLowerCase(), l = of(await look_(to, ''))[1]; return { items: l.filter(f => (!q || f.name.toLowerCase().includes(q)) && (!a.kinds || !a.kinds.length || a.kinds.includes(f.kind))), folders: [], more: false }; }
    if (name === 'files_kinds') return { kinds: {} };
    if (name === 'files_preview') return { form: 'none' };
    throw new Error('That device cannot do that yet.');
  }
  let shell = null, above = '', shelf = '';
  const onFiles = () => state.view === 'files' && !!files && files.known;
  // Whether Android lets Joy Portal see the phone's files at all. Asked again each time he comes back: he may have changed it there.
  const access = more => ask('app_files_access', more || {}).then(a => { const had = state.access && state.access.allowed; state.access = a && 'allowed' in a ? a : null; if (files && a && a.allowed && had === false) return files.again(); draw(); }, () => { state.access = null; });
  const rides = () => { if (files) for (const j of state.jobs) files.ride(j); };
  function filesPage() {
    if (!shell) {
      shell = document.createElement('div'); shell.className = 'fxp';
      shell.innerHTML = '<header class="fxh"><h1 class="ti" data-act="up" role="button" aria-label="Up a level">Files</h1><button type="button" class="orb" data-act="joybot" aria-label="Joybot: settings"><img src="art/bot.png" alt=""></button></header><div class="fxs"></div>';
      shell.querySelector('h1').after(files.$tools);
    }
    shell.querySelector('h1').className = 'ti ' + (typeof S === 'undefined' ? '' : S.title);
    if (shell.parentNode !== home) { home.replaceChildren(shell); above = null; }
    drawn = ''; document.body.classList.add('fx-phone');
    if (files.air) return;                                  // nothing changes under his hand; it is drawn when he has put it down
    files.mount(shell.querySelector('.fxs')); files.devs(); files.wire(); rides();
    const first = files.at === 'here' && !files.path && files.q == null && !files.look;
    const html = notes(state) + (files.at === 'here' && state.access && !state.access.allowed && state.access.askable ? '<div class="fx-ask"><p>Android keeps your files hidden until you allow Joy Portal to see them.</p><button type="button" class="fx-go" data-act="seefiles">Show my files</button></div>' : '') + (first ? transfers(state) : '');
    const row = first ? JSON.stringify([files.host.kept(), files.host.sees(), files.host.mapped()]) : ''; if (first && row !== shelf) { shelf = row; files.piles(); }
    if (html !== above) { above = html; files.$above.innerHTML = html; requestAnimationFrame(dress); }
  }

  let drawn = '';
  function draw() {
    news();
    if (state.view === 'room') return;
    if (onFiles()) return filesPage();
    const html = render(state, typeof S === 'undefined' ? '' : S.title);
    if (html === drawn) return;
    drawn = html;
    const box = $('theirs'), had = box && document.activeElement === box, at = home.querySelector('.body');
    const top = at && at.dataset.view === state.view ? at.scrollTop : 0;
    home.innerHTML = html;
    home.querySelector('.body').dataset.view = state.view;
    requestAnimationFrame(() => { clipLines(); dress(); });
    home.querySelector('.body').scrollTop = top;
    if (had && $('theirs')) $('theirs').focus();
  }

  const news = () => room.update({ devices: state.devices, look: state.look || (waking ? { any: true } : null), jobs: state.jobs, walls: state.walls, message: state.message,
    problem: state.about && state.about.problem || '', lost: !!(state.about && state.about.lost) });

  // Buttons are drawn by the look's own painter, so these screens are the same design as the room.
  const drawnAs = new Map();
  function skin(w, h, kind, main) {
    const key = [kind, w, h, main, S.shape, S.finish, S.pad, S.color].join();
    if (!drawnAs.has(key)) {
      const q = Math.min(2.5, devicePixelRatio || 1), k = document.createElement('canvas');
      k.width = w * q;
      k.height = h * q;
      const c = k.getContext('2d');
      c.scale(q, q);
      btn(c, S.shape, S.finish, 3, 3, w - 6, h - 6, { on: main ? .85 : 0 });
      drawnAs.set(key, `url(${k.toDataURL()})`);
    }
    return drawnAs.get(key);
  }
  function dress() {
    if (typeof btn !== 'function') return;
    const was = scr;
    scr = 'room';
    calc();
    setPal(S.color, LV.vivid);
    for (const [q, kind] of [['.hb:not(.plain)', 'button']]) {
      for (const el of home.querySelectorAll(q)) {
        const w = el.offsetWidth, h = el.offsetHeight;
        if (!w || !h || h > 600) continue;
        el.style.background = `${skin(w, h, kind, el.classList.contains('main'))} center/100% 100% no-repeat`;
        el.style.borderColor = 'transparent';
      }
    }
    scr = was;
    calc();
    setPal(S.color, LV.vivid);
  }

  // A clip with more than fits fades out at its last line and offers the whole text.
  function clipLines() {
    // From each small device down to its lane beside the list.
    // What is on its way travels between them: gray still to go, what has gone in the sender's colour.
    for (const row of home.querySelectorAll('.goes')) {
      const o = row.getBoundingClientRect(), at = b => { const q = b.querySelector('.mini').getBoundingClientRect(); return [q.left - o.left + q.width / 2, q.top - o.top - 3]; }, me = row.querySelector('.dv');
      const ways = [...row.querySelectorAll('.dv[data-way]')].map(b => {
        const a = at(me), z = at(b), [p, q] = b.dataset.way === 'in' ? [z, a] : [a, z], up = Math.min(p[1], q[1]) - 12, d = `M${p[0]} ${p[1]}C${p[0]} ${up} ${q[0]} ${up} ${q[0]} ${q[1]}`;
        return `<path d="${d}" stroke="#ffffff38"/><path d="${d}" pathLength="1" stroke-dasharray="${b.dataset.part} 2" stroke="${(b.dataset.way === 'in' ? b : me).style.getPropertyValue('--c') || '#fff'}"/>`;
      });
      if (ways.length) row.insertAdjacentHTML('beforeend', `<svg class="ways" aria-hidden="true">${ways.join('')}</svg>`);
    }
    const box = home.querySelector('.omni.wired'), list = box && box.querySelector('.clips');
    if (box && list) {
      const o = box.getBoundingClientRect(), top = list.getBoundingClientRect().top - o.top, all = [...box.querySelectorAll('.dv[data-wire]')], n = all.length;
      const x0 = list.getBoundingClientRect().left - o.left, r = 5;
      box.insertAdjacentHTML('afterbegin', `<svg class="wires" aria-hidden="true" width="${Math.round(o.width)}" height="${Math.ceil(top + 1)}">${all.map((b, i) => {
        const q = b.getBoundingClientRect(), x = q.left - o.left + q.width / 2, y = q.bottom - o.top + 1, lane = x0 + i * 10 + 4, turn = top - 4 - (n - i) * 5;
        return `<path style="stroke:${b.style.getPropertyValue('--c')}" d="M${x} ${y}V${turn - r}Q${x} ${turn} ${x - r} ${turn}H${lane + r}Q${lane} ${turn} ${lane} ${turn + r}V${top + 1}"/>`;
      }).join('')}</svg>`);
    }
    for (const w of home.querySelectorAll('.words')) {
      if (w.scrollHeight > w.clientHeight + 4) w.closest('.clipcard').classList.add('more');
    }
  }
  addEventListener('resize', () => { drawn = ''; draw(); });

  // Stays until he has read it, like any message.
  const left_ = t => { if (t) { state.message = t; draw(); } };
  portal.on('removed_by', m => left_(wentWith(m)));
  // What another of his devices did for this one: said, never asked.
  const knows = r => { ({ on: state.know, demote: state.demote } = know_.heard(r)); if (state.view === 'know') draw(); tell(); };
  const heard = (kind, press) => d => devices().then(() => know_.note(kind, { ...d, color: (state.devices.find(x => x.id === d.id) || {}).color }, press && press(d)));   // the list first: it has the color
  portal.on('introduced', heard('added', d => ['Remove ' + d.name, () => ACT.forgetyes(d.id)]));
  portal.on('replaced', heard('again'));
  portal.on('demoted', heard('friend'));
  portal.on('mine_again', heard('mine'));
  const fail = e => { state.message = e && e.message || 'Joy Portal could not do that.'; tell(state.message); state.joining = false; draw(); };
  const ask = (name, args) => portal.cmd(name, args);

  function devices() {
    return ask('devices').then(seen, fail);
  }

  // Each own computer's wallpaper, small, asked once each time it can be reached.
  const asked = new Set();
  try { state.walls = JSON.parse(localStorage.getItem('portalWalls')) || {}; } catch (e) { /* none kept */ }
  const keepWalls = walls => {
    state.walls = walls;
    try { localStorage.setItem('portalWalls', JSON.stringify(walls)); } catch (e) { /* kept for this run */ }
  };
  const wall = (id, jpeg) => {
    if (jpeg) keepWalls(Object.assign({}, state.walls, { [id]: 'data:image/jpeg;base64,' + jpeg }));
    else if (state.walls[id]) { const left = Object.assign({}, state.walls); delete left[id]; keepWalls(left); }
    draw();
  };
  // A tap on his own computer always means "take me there". One that is away is looked for, and its screen opens when it answers,
  // unless he has gone on to something else meanwhile.
  const LOOKS = 12000, WAKES = 6000;
  // Just opened, or back after a while: the calls are on their way, so nothing is said to be out of reach yet.
  let waking = 0;
  function wake() {
    clearTimeout(waking);
    waking = setTimeout(() => { waking = 0; draw(); }, WAKES);
  }
  let looking = 0;
  function look(id) {
    if (forgot(state.devices.find(x => x.id === id) || {})) { leaveAdd(); Object.assign(state, { back: id, auto: false }); return go('add'); }
    if (state.look && state.look.id === id && !state.look.missed) return;
    state.look = { id, missed: false };
    clearTimeout(looking);
    looking = setTimeout(() => { if (state.look) { state.look.missed = true; draw(); } }, LOOKS);
    draw();
    ask('network_changed').catch(() => {});
  }
  function found() {
    const l = state.look, d = l && state.devices.find(x => x.id === l.id), at = room.middle();
    if (!l || d && d.state !== 'online') return;
    clearTimeout(looking);
    state.look = null;
    if (d && !l.missed && state.view === 'room' && room.shown() && at && at.id === d.id) ACT.screen(d.id);
  }
  function seen(d) {
    state.devices = d || [];
    found();
    const gone = Object.keys(state.walls).filter(id => !state.devices.some(x => x.id === id));
    if (gone.length) keepWalls(Object.fromEntries(Object.entries(state.walls).filter(([id]) => !gone.includes(id))));
    real.devices(state.devices);
    tell();
    for (const x of state.devices) {
      if (x.state !== 'online') asked.delete(x.id);
      else if (x.mine && !asked.has(x.id)) {
        asked.add(x.id);
        ask('wallpaper', { to: x.id }).then(r => { if (r && r.jpeg) wall(x.id, r.jpeg); }, () => {});
      }
    }
    real.status();
    land();
  }
  function land() {
    const to = landing(state.devices, state.view, state.auto);
    if (to === state.view) return draw();
    state.auto = to === 'add';
    if (to === 'room') leaveAdd();
    go(to);
  }

  // Ask again for what the open screen shows.
  function lookAgain() {
    if (state.view === 'omni') real.clips();
    if (state.view === 'files') { if (onFiles()) files.load(true); else real.browse(real.data.path); }
    if (state.view === 'fresh') real.justNow();
  }

  function refresh() {
    return ask('app_about').then(a => {
      state.about = a;
      if (a.problem) return land();
      draw();
      ask('app_jobs').then(j => { state.jobs = j || []; draw(); }, fail);
      if (keep) keep.load();
      if (files) { access(); if (!files.known) files.start(); }
      return devices().then(lookAgain);
    }, fail);
  }

  // The pen's page: the engine listens for as long as it is open. A listening of its own ends after a minute, so it is asked again.
  let penT = 0;
  const pen_ = () => state.pen.pens.find(p => p.id === state.pen.at) || state.pen.pens[0];
  const pens = r => { state.pen.pens = r && r.pens || []; if (state.view === 'pen') draw(); tell(); };
  const penHear = () => { if (!document.hidden) ask('pen_learn').catch(() => {}); };
  function penOn() {
    Object.assign(state.pen, { open: '', keys: null, wrong: '' });
    ask('pens').then(pens, fail);
    ask('app_pen_feel', { on: true }).catch(() => {});
    penHear();
    clearInterval(penT);
    penT = setInterval(penHear, 55000);
  }
  function penOff() {
    clearInterval(penT);
    ask('pen_learn', { stop: true }).catch(() => {});
    ask('app_pen_feel', { on: false }).catch(() => {});
  }
  function penSet(what) {
    ask('pen_set', { id: pen_().id, ...what }).then(r => { Object.assign(state.pen, { open: '', keys: null, wrong: '' }); pens(r); }, e => { state.pen.wrong = e.message; draw(); });
  }
  portal.on('pens', pens);
  portal.on('pen_heard', h => {
    if (state.view !== 'pen') return;
    const p = state.pen.pens.find(x => x.id === h.id);
    if (p && h.invert && !(p.invert || []).includes(h.what)) ask('pen_set', { id: h.id, invert: [...(p.invert || []), h.what] }).then(pens, () => {});
    if (!state.pen.keys) Object.assign(state.pen, { at: h.id, open: h.what, wrong: '' });
    draw();
    penHear();
  });
  document.addEventListener('visibilitychange', () => {
    if (state.view !== 'pen') return;
    if (document.hidden) penOff(); else { ask('app_pen_feel', { on: true }).catch(() => {}); penHear(); penT = setInterval(penHear, 55000); }
  });
  ask('pens').then(pens, () => {});              // an engine without pens: no way to the page

  function leaveAdd() {
    if (state.view === 'add' || state.view === 'number') ask('pair_close').catch(() => {});
    Object.assign(state, { ticket: '', qr: '', theirs: '', joining: false, answered: false, typing: false, back: '' });
  }

  function go(view) {
    if (document.body.classList.contains('early')) root.dispatchEvent(new Event('portal-first'));
    if (view !== state.view && files) { files.gone(); document.body.classList.remove('fx-phone'); }
    if (view !== state.view) { if (view === 'pen') penOn(); else if (state.view === 'pen') penOff(); }
    state.view = view;
    state.message = '';
    if (view === 'room') {
      drawn = '';
      home.innerHTML = '';
      news();
      room.open('');
      return;
    }
    room.hide();
    draw();
  }

  // The design page shows a pretend screen. Its name is the device he came from, not one he does not have.
  let came = null;
  root.PortalPreview = () => came && [esc(came.name), esc(where(came))];

  function design(on) {
    if (on) {
      came = room.middle() || came;
      room.close();
      // The pretend drawer has its second one large in the middle: that is his too.
      const i = came ? DEV.findIndex(d => d.n === came.name) : -1;
      if (i >= 0) { const [d] = DEV.splice(i, 1); DEV.splice(1, 0, d); V.dev = V.ci = DEV.indexOf(d); }
      // And they carry their own wallpapers, as in the room.
      for (const [j, d] of DEV.entries()) if (d.u) { const p = PIC['own' + j] = new Image(); p.onload = () => { dP = 1; kick(); }; p.src = d.u; d.f = 'own' + j; }
      document.body.classList.remove('home');
      root.dispatchEvent(new Event('portal-design'));
    } else go('room');
  }

  function up() {
    if (onFiles() && files.up()) return true;
    const to = parent(state);
    if (to === 'closeread') real.closeRead();
    else if (to === 'choosenone') real.unpick();
    else if (to === 'folderup') ACT.up_folder();
    else if (to === 'penback') { state.pen.keys = null; draw(); }
    else if (to === 'penshut') { state.pen.open = ''; draw(); }
    else if (to === 'connect') { leaveAdd(); state.auto = !state.devices.length; go('add'); }
    else if (to === 'room') { leaveAdd(); go('room'); }
    else return false;
    return true;
  }

  const ACT = {
    seefiles() { access({ ask: true }); },
    up,
    home() { leaveAdd(); state.auto = !state.devices.length; go(state.devices.length ? 'room' : 'add'); },
    omni() { leaveAdd(); real.data.said = ''; go('omni'); real.devices(state.devices); real.status(); real.auto(); real.alone(); real.clips(); },
    files() { leaveAdd(); if (keep && keep.count()) mine_(true); if (keep) keep.load(); if (files && !files.known) files.start(); go('files'); real.devices(state.devices); if (!onFiles()) real.browse(real.data.path); },
    fresh() { leaveAdd(); go('fresh'); real.devices(state.devices); real.justNow(); },
    fix() {
      if (state.about && state.about.problem) return state.about.lost ? ACT.startover() : refresh();
      ACT.dismiss();
    },
    clipsend() { real.sendClip(); },
    way(id) { real.way(id); },
    allow() { real.allow(); },
    clipto(id) { real.data.useOn = id || ''; draw(); },
    clipuse(id) { real.useClip(id, real.data.useOn); },
    clipread(id) { real.read(id); home.querySelector('.body').scrollTop = 0; },
    clipclose() { real.closeRead(); },
    partback() { real.turn(-1); home.querySelector('.body').scrollTop = 0; },
    partnext() { real.turn(1); home.querySelector('.body').scrollTop = 0; },
    clippick(id) { real.pick(id); },
    clipnone() { real.unpick(); },
    clipno() { real.say('This clip cannot be used yet.'); },
    clippin() { real.pin(); },
    clipbin() { real.bin(); },
    clipundo() { real.undo(); },
    clipshape() { real.shape(); },
    held(id) { joybot(id); },
    from(id) { if (!id) { mine_(true); keep.load(); draw(); return; } if (state.view === 'files') mine_(false); real.choose(id); lookAgain(); },
    folder(path) { if (state.view !== 'files') go('files'); real.browse(path); },
    up_folder() { real.browse(real.data.path.split('/').slice(0, -1).join('/')); },
    again() { lookAgain(); },
    get(path) { real.get(path); },
    joybot,
    penuse(id) { Object.assign(state.pen, { at: id, open: '', keys: null }); draw(); },
    penpart(id) { Object.assign(state.pen, { open: state.pen.open === id ? '' : id, keys: null, wrong: '' }); draw(); },
    penset(i) { const c = root.PortalPen.choices(pen_(), state.pen.open)[+i]; if (c) penSet(c[0]); },
    penown() { state.pen.keys = { mods: [], key: '' }; draw(); },
    penmod(m) { const k = state.pen.keys, L = k.mods; k.key = $('penkey').value; k.mods = L.includes(m) ? L.filter(x => x !== m) : [...L, m]; draw(); },
    penkeys() { const k = root.PortalPen.own(state.pen.keys.mods, $('penkey').value); if (k) penSet({ [state.pen.open]: 'keys:' + k, ...(state.pen.open === 'side' ? { swap: false } : {}) }); },
    penglass() { ask('app_pen').catch(fail); },
    add() { leaveAdd(); state.auto = !state.devices.length; go('add'); },
    look,
    screen(id) { const d = state.devices.find(x => x.id === id); if (d) ask('app_screen', { to: id, name: d.name, kind: d.kind, from: window.PortalLive.from(id) || undefined }).catch(fail); },
    type(id) { const d = state.devices.find(x => x.id === id); if (d) ask('app_type', { to: id, name: d.name }).catch(fail); },
    design() { design(true); },
    dismiss() { state.message = ''; draw(); },
    retry: refresh,
    startover() { ask('app_start_over').then(a => { state.about = a; refresh(); }, fail); },
    show() { ask('pair_open').then(d => { state.ticket = d.ticket; state.qr = d.qr; draw(); }, fail); },
    copy() { ask('app_copy', { text: state.ticket }).catch(fail); },
    share() { ask('app_share_code', { text: state.ticket }).catch(fail); },
    paste() { ask('app_paste').then(d => { state.theirs = d.text; state.typing = true; draw(); }, fail); },
    scan() { ask('app_scan').catch(fail); },
    join() {
      const ticket = state.theirs.trim();
      if (!ticket) return fail(new Error('Paste or scan the other device’s code first.'));
      state.joining = true;
      state.message = '';
      draw();
      ask('pair_join', { ticket }).catch(fail);
    },
    yes() { state.answered = true; draw(); ask('pair_answer', { yes: true }).catch(fail); },
    no() { ask('pair_answer', { yes: false }).catch(fail); ACT.home(); },
    notmine() { state.twin = null; go('room'); },
    sameno() { state.twin = null; go('room'); },
    sameyes() { const q = state.twin; state.twin = null; go('room'); if (HandKeys.asks(q, state.devices)) ask('forget', { id: q.old, everywhere: false }).then(r => { left_(wentWith(r, '')); devices(); }, fail); },
    send(id) { ask('app_pick_send', { to: id }).catch(fail); },
    mine(id) { const d = state.devices.find(x => x.id === id); if (!d) return; if (!d.mine) { state.ownId = id; go('own'); } },
    // On all his devices at once.
    friend(id, keep) { ask('demote', { id, ...keep }).then(devices, fail); },
    know(k) { ask('introduce', { on: k === 'on' }).then(knows, fail); },
    // keep: {keep: [ids]} of those that came with it, or nothing where nobody was asked about.
    forgetyes(id, everywhere, keep) { const d = state.devices.find(x => x.id === id); ask('forget', { id, everywhere: !!everywhere, ...keep }).then(r => { left_([everywhere && d ? `${d.name} is gone here. Your other devices take it off when they are next connected.` : '', wentWith(r, everywhere ? '' : d && d.name)].filter(Boolean).join(' ')); devices(); }, fail); },
    cancel(id) {
      (String(id).startsWith('copy-') ? ask('app_stop') : ask('cancel', { job: id })).catch(fail);
    }
  };

  // Back from Android's own settings: what was missing may be there now.
  const again = () => { if (!document.hidden && menu.open && here) real.alone(); };
  addEventListener('focus', again);
  document.addEventListener('visibilitychange', again);
  // A tap on the drawn page can change it before the browser sends its click, which would then press what lies under the finger on
  // the new page: such a click began elsewhere and is nobody's.
  let began = null;
  addEventListener('pointerdown', e => { began = e.target; }, true);
  addEventListener('click', e => { if (e.detail && began && began.id === 'fx' && e.target !== began) { e.preventDefault(); e.stopImmediatePropagation(); } }, true);
  home.addEventListener('click', e => {
    const b = e.target.closest('[data-act]');
    const was = held;
    held = false;
    if (b && !(was && b.matches('.clip, .dv'))) ACT[b.dataset.act](b.dataset.id);
  });
  // Holding a clip chooses it. The finger may tremble, but not travel; letting go is then not a tap.
  let hold = 0, heldAt = 0, held = false, from = null;
  const free = () => { clearTimeout(hold); hold = 0; };
  const pickHeld = b => { free(); if (Date.now() < heldAt + 700) return; heldAt = Date.now(); held = !!from; if (b.dataset.dev) joybot(b.dataset.dev); else if (b.dataset.dev == null) real.pick(b.dataset.id); };
  home.addEventListener('pointerdown', e => {
    const b = e.target.closest('.clip, .dv');
    free();
    held = false;
    if (!b || e.button) return;
    from = [e.clientX, e.clientY];
    hold = setTimeout(() => pickHeld(b), 420);
  });
  home.addEventListener('pointermove', e => { if (hold && Math.hypot(e.clientX - from[0], e.clientY - from[1]) > 10) free(); });
  for (const n of ['pointerup', 'pointercancel']) addEventListener(n, free);
  home.addEventListener('contextmenu', e => { const b = e.target.closest('.clip, .dv'); if (b) { e.preventDefault(); pickHeld(b); } });
  home.addEventListener('input', e => { if (e.target.id === 'theirs') state.theirs = e.target.value; });
  back.addEventListener('click', () => design(false));
  menu.addEventListener('click', e => {
    const deed = e.target.closest('.here [data-act]');
    if (deed) { ACT[deed.dataset.act](deed.dataset.id); return; }
    const at = e.target.closest('[data-m]'), m = at && at.dataset.m;
    if (!m) return;
    if (m === 'stay') { stay(at.getAttribute('aria-checked') !== 'true'); return; }
    if (m === 'all') { here = ''; ours(); its(); menu.querySelector('h2').focus(); return; }
    if (m === 'pins') { limitsOpen = !limitsOpen; pins(); return; }
    if (m === 'forget' || m === 'friend') { unticked.clear(); its(asking = m === 'friend' ? 'friend' : true); return; }
    if (m === 'keeps') { const id = at.dataset.dev; unticked.has(id) ? unticked.delete(id) : unticked.add(id); its(asking); for (const b of menu.querySelectorAll('[data-m=keeps]')) if (b.dataset.dev === id) b.focus(); return; }
    if (m === 'friendno') { its(); return; }
    menu.close();
    if (m === 'forgetyes' || m === 'forgetall' || m === 'friendyes') {
      const id = at.dataset.id, keep = know_.kept(more(state.devices, state.devices.find(x => x.id === id) || {}) ? state.brought[id] : null, unticked);
      if (m === 'friendyes') ACT.friend(id, keep); else ACT.forgetyes(id, m === 'forgetall', keep);
      return;
    }
    if (at.dataset.id) { ACT[m](at.dataset.id); return; }
    if (m === 'design') design(true);
    if (m === 'texts') ask('app_texts').catch(fail);
    if (m === 'wall') ask('app_pick_wallpaper').catch(fail);
    if (m === 'ownwall') ask('app_own_wallpaper').catch(fail);
  });
  HandKeys.listen(id => { state.given = id; ask('set_mine', { id, mine: true }).then(devices, fail); if (state.view === 'own') go(twin(id) ? 'same' : 'room'); });
  // Known before or after he answered "Is it yours?": the question comes right after that answer, or when it is known.
  const twin = id => state.twin && state.twin.id === id && HandKeys.asks(state.twin, state.devices);
  portal.on('same_again', d => {
    state.twin = { id: d.id, old: d.old, name: d.name };
    if (state.view === 'room' && (state.given === d.id || state.devices.some(x => x.id === d.id && x.mine)) && twin(d.id)) go('same');
  });
  // The backing's color comes from Joy Creator's own picker, the one of the whole app. Without it the browser's opens, as on a PC.
  let swatch = null;
  document.addEventListener('click', e => {
    const b = e.target.id === 'behind' && e.target;
    if (!b || !window.__portalNative || b.dataset.plain) return;
    e.preventDefault();
    swatch = b;
    portal.cmd('app_color', { title: 'Backing', color: b.value }).catch(() => { swatch = null; b.dataset.plain = 1; });
  });
  portal.on('color', d => {
    const b = swatch && (document.getElementById('behind') || swatch);
    if (!b) return;
    if (/^#[0-9a-f]{6}$/i.test(d.color || '')) { b.value = d.color; b.dispatchEvent(new Event('input', { bubbles: true })); }
    if (d.done) { b.dispatchEvent(new Event('change', { bubbles: true })); swatch = null; }
  });
  portal.on('devices', seen);
  portal.on('wallpaper', d => wall(d.to, d.jpeg));
  portal.on('app_copied', () => { real.say('Added what you copied.'); real.clips(); });
  real.watch(() => { draw(); tell(); if (menu.open && here) ours(); });
  // Known before he is called for the first time, so that his first answer is the right one at once.
  stay(); askLimits(); real.auto(); real.alone();
  know_.dress();
  ask('introduce').then(knows, () => {});               // an engine that has no such setting shows none
  portal.on('pair_number', d => { Object.assign(state, { number: d.number, peer: d.name, answered: false, joining: false }); go('number'); });
  portal.on('paired', d => { Object.assign(state, { ownId: d.id, ticket: '', qr: '', theirs: '', back: '', typing: false }); go('own'); devices(); });
  portal.on('job', j => {
    const i = state.jobs.findIndex(x => x.job === j.job);
    if (i < 0) state.jobs.push(j); else state.jobs[i] = j;
    draw();
  });
  portal.on('app_jobs', j => { state.jobs = j || []; draw(); });
  portal.on('app_scanned', code => { state.theirs = code; if (state.view === 'add') { state.typing = true; ACT.join(); } else draw(); });
  portal.on('look_levels', d => { if (typeof levels === 'function') levels(d); });
  portal.on('app_design', d => { design(true); if (d && d.screen && typeof goScreen === 'function') goScreen(d.screen); });
  portal.on('app_resume', () => { wake(); refresh(); });
  portal.on('error', d => {
    // A question of the files page that got no answer: that page says it, once. An older Joy Portal does not know the question.
    const ours = /^(That device could not answer|That device does not allow this|It is not there any more)/.test(d.text), mine = ours ? asks.filter(q => q.no) : [];
    if (ours && !mine.length && state.view === 'files' && files && files.at !== 'here' && older.has(files.at)) return;
    if (mine.length) { for (const q of mine) { asks.splice(asks.indexOf(q), 1); q.no(new Error(/could not answer/.test(d.text) ? `${(mineOf(q.to) || { name: 'That device' }).name} needs the newest Joy Portal to show its files here.` : d.text)); } return; }
    state.message = d.text;
    state.joining = false;
    if (state.view === 'number') state.view = 'add';
    draw();
  });

  // The phone's back button: true when the page used it. At the top it is not used, and Joy Portal is left.
  root.portalBack = () => {
    if (keep && keep.back()) return true;
    if (inDesign()) { design(false); return true; }
    if (state.view !== 'room') return up();
    return room.up();
  };

  // The room's drawers, title and Joybot open the pages here.
  room.left = (view, id) => { if (view === 'joybot') joybot(); else ACT[view](id); };
  room.hide();

  drawn = '';
  wake();
  refresh().then(() => { if (state.view === 'room' && !room.shown()) go(state.devices.length || !state.about || state.about.problem ? 'room' : 'add'); });
})();
