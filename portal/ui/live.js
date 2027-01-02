// The room, for real: Portal's first screen is the mixer's own "room", in the owner's look, with its drawers and
// parts joined to real devices and the chosen computer. It works with no computer at all. Only computers marked as
// his own are controlled, and the other side refuses anyone it does not count as its own.
(function () {
  'use strict';
  if (!window.__portalNative || !window.PortalControl || typeof SC === 'undefined') return;
  const portal = window.portal, SCROLL = 5;
  let on = null;          // the computer being controlled, or NONE; null only while the mixer itself is shown
  const NONE = { id: '', name: 'Joy Portal' };
  let list = [];          // the computers that can be
  let shown_ = false, last = 1, drawnAs = '';   // the drawer to come back to     // the room is on screen (not one of the pages, not the mixer)
  let seen = { devices: [], jobs: [], walls: {}, message: '', problem: '', lost: false };
  let sel = '';           // the device brought to the middle of the lineup
  const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
  let volume = null, asking = false, wanted = null, heard = null, heardAt = 0;
  const real = window.PortalReal, data = real && real.data;
  let clickedAt = 0;
  const sender = PortalControl.Sender(
    ev => {
      if (ev.t === 'button' && ev.down && ev.b === 'left') clickedAt = Date.now();
      return on && on.id ? portal.cmd('input', { to: on.id, ev: [ev] }) : Promise.resolve();
    },
    f => requestAnimationFrame(f), (f, ms) => setTimeout(f, ms),
    e => problem(e.message));
  const fingers = PortalControl.Trackpad(sender);

  // How fast the touchpad is, for each computer by itself. While it changes the touchpad says so in place of its name.
  let said = '', saidT = 0, raw = 1;
  const pct = n => Math.round(n * 20) * 5;
  window.padSays = () => said;
  const shows = () => { said = 'Speed ' + pct(raw) + '%'; clearTimeout(saidT); saidT = setTimeout(() => { said = ''; touch(); }, 1100); touch(); };
  const setPace = n => { raw = fingers.pace.his = n; const id = on && on.id; if (id) return portal.cmd('app_pace', { to: id, pace: n }).then(() => {}, () => {}); return Promise.resolve(); };
  sender.pace = dx => {
    if (dx == null) { setPace(pct(raw) / 100); return; }
    raw = Math.max(.3, Math.min(4, raw * Math.exp(dx / 170)));
    fingers.pace.his = raw;
    shows();
  };
  window.PortalLivePace = { now: () => on && on.id ? pct(fingers.pace.his) : null, set: n => setPace(n / 100).then(shows) };
  let askAgain = 0;
  function askPace(again = 0) {
    clearTimeout(askAgain);
    if (!again) raw = fingers.pace.his = fingers.pace.start = 1;
    const id = on && on.id;
    if (!id) return;
    const take = r => { if (r && on && on.id === id && !said) { raw = fingers.pace.his = r.pace; fingers.pace.start = r.start; } };
    portal.cmd('app_pace', { to: id }).then(take, () => {});
    // The first answer can be empty: what is known so far. The computer's own comes later.
    portal.cmd('screens', { to: id }).then(r => {
      const wide = Math.max(0, ...((r && r.screens) || []).map(s => s.width || 0));
      if (!wide) throw new Error('not known yet');
      return portal.cmd('app_pace', { to: id, wide }).then(take);
    }).catch(() => { if (again < 6 && on && on.id === id) askAgain = setTimeout(() => askPace(again + 1), 5000); });   // not reached yet
  }

  const bar_ = document.createElement('div');
  bar_.id = 'livebar';
  bar_.innerHTML = '<p role="status"></p><button type="button" data-l="fix"></button>' + [['type', 'keys', 'Type'], ['play', 'pause', ''], ['screen', 'frame', 'Screen']].map(([k, ic, t]) => `<button type="button" data-l="${k}"><svg viewBox="0 0 24 24" aria-hidden="true">${IC[ic]}</svg>${t}</button>`).join('');
  document.body.appendChild(bar_);
  const banner = bar_.querySelector('p');
  const problem = t => { softly(banner, t); bar_.classList.add('bad'); bar_.classList.remove('empty'); };
  // One short line. A problem comes with one button.
  const calm = () => {
    const trouble = seen.problem || seen.message;
    softly(banner, trouble || '');
    bar_.classList.toggle('bad', !!trouble);
    bar_.classList.toggle('none', !on.id);
    bar_.classList.toggle('empty', !trouble && !on.id);
    bar_.querySelector('[data-l="fix"]').textContent = seen.problem ? (seen.lost ? 'Start again' : 'Try again') : seen.message ? 'OK' : '';
  };
  // Between the two while the computer plays something, and after a pause from here until it is gone on with.
  const player = bar_.querySelector('[data-l="play"]');
  let paused = false;
  player.hidden = true;
  const plays = () => {
    const now = !!(on && on.id && heard && heard.playing);
    if (now) paused = false;
    player.hidden = !now && !paused;
    if (player.hidden) return;
    const says = (now ? 'Pause ' : 'Play ') + (heard && heard.title || on.name);
    if (player.title === says) return;
    player.title = says;
    player.setAttribute('aria-label', says);
    player.querySelector('svg').innerHTML = now ? IC.pause : IC.play;
  };
  // Something that happened, for a moment, where it can be read.
  let toldT = 0;
  const tell = t => {
    softly(banner, t || '');
    bar_.classList.remove('bad');
    clearTimeout(toldT);
    toldT = setTimeout(() => { if (on && !bar_.classList.contains('bad')) calm(); }, 4000);
  };

  function letGo() {
    fingers.reset();
    sender.release();
  }

  // ---------- what each part of a screen does
  const BUTTONS = { bl: 'left', bm: 'middle', br: 'right' };
  function wire_(L) {
    for (const part of L.parts) {
      const b = BUTTONS[part.id];
      if (b) {
        // Only a real finger presses: the mixer's own demonstration passes no event.
        let down = false;
        part.down = (x, y, e) => { if (e) { down = true; sender.button(b, true); } };
        part.up = () => { if (down) sender.button(b, false); down = false; };
      } else if (part.id === 'pad') {
        part.down = function (x, y, e) { this.p = [x, y]; if (e) fingers.down(e.pointerId, x, y, e.timeStamp); };
        part.move = function (x, y, e) { this.p = [x, y]; if (e) fingers.move(e.pointerId, x, y); };
        part.up = (x, y, e) => { if (e) fingers.up(e.pointerId, x, y, e.timeStamp); };
      }
    }
  }

  const part = (L, id) => L.parts.find(p => p.id === id);

  // ---------- the Sound drawer
  let hits = {};
  const speak = (action) => {
    const args = { to: on.id };
    if (action) args.do = action;
    return portal.cmd('media', args).then(learn, e => problem(e.message));
  };
  // Only what the engine says. An answer without a position is its placeholder, not yet the computer's word.
  const learn = d => {
    if (d && d.volume != null && wanted == null) volume = d.volume / 100;
    if (d && 'position' in d) { heard = d; heardAt = Date.now(); plays(); }
    if (window.PadRoom) window.PadRoom.heard();
    touch();
  };
  portal.on('media', d => { if (on && d.to === on.id) learn(d); });
  // The position counts on by itself while something plays and the drawer is open.
  setInterval(() => { if (on && scr === 'room' && !document.hidden && heard && heard.playing && heard.length > 0) { window.PadRoom.heard(); touch(); } }, 1000);
  // One volume message on its way at a time; only the newest wish follows it.
  function setVolume(v) {
    volume = wanted = Math.min(1, Math.max(0, v));
    touch();
    if (asking) return;
    asking = true;
    const sent = wanted;
    portal.cmd('media', { to: on.id, volume: Math.round(sent * 100) }).then(() => {
      asking = false;
      if (wanted !== sent) setVolume(wanted); else wanted = null;
    }, e => { asking = false; wanted = null; problem(e.message); });
  }

  // ---------- the drawers. What can be tapped is kept as [x, y, w, h] under a name.
  const drawer = drawerIn;
  const tap = (name, x, y, w, h, act) => { hits[name] = [x, y, w, h]; acts[name] = act; };
  let acts = {};
  const note = (c, text, x, y, w, h) => {
    // Plain wrapped words in the middle of the drawer.
    const lines = [];
    let line = '';
    c.font = '500 14px Plex';
    for (const word of text.split(' ')) {
      if (line && c.measureText(line + ' ' + word).width > w - 28) { lines.push(line); line = word; }
      else line = line ? line + ' ' + word : word;
    }
    lines.push(line);
    lines.forEach((l, k) => T(c, l, x + w / 2, y + h / 2 + (k - (lines.length - 1) / 2) * 19, 14, FAINT, 'center'));
  };
  const chip = (c, label, x, y, w, h, act, name) => {
    btn(c, S.shape, S.finish, x, y, w, h, { t: label });
    tap(name || label, x, y, w, h, act);
  };

  const none = 'No computer of your own can be reached. Open Computers to add one.';

  // ---------- the Computers drawer: the devices as pictures in a line. The one you are on is big and in the middle, what is
  // here stands next to it, what sleeps or is away stands at the edges. The line under a picture is the link: whole is
  // straight to it, dashed goes through a relay, none is not here. A tap brings one to the middle; a tap on the middle one opens it.
  const pics = {};
  function picture(id) {
    const url = seen.walls[id];
    if (!url) return null;
    if (!pics[id] || pics[id].url !== url) {
      const img = new Image();
      img.onload = touch;
      img.src = url;
      pics[id] = { url, img };
    }
    return pics[id].img;
  }
  // Words in a device's own colour.
  const inColour = (c, color, x, y, w) => {
    const s = PortalColour.stops(color);
    if (s.length < 2) return s[0];
    const g = c.createLinearGradient(x, y, x + w, y);
    s.forEach((q, i) => g.addColorStop(i / (s.length - 1), q));
    return g;
  };
  const tone = d => { const s = PortalColour.stops(d.color); return s[Math.floor(s.length / 2)] || '#cfcbe4'; };
  // A thing in a drawer: a soft ground and no line.
  const ground = (c, x, y, w, h) => { c.beginPath(); c.roundRect(x, y, w, h, 13); c.lineWidth = 1; c.strokeStyle = W1(.2); c.stroke(); };
  // An icon with its word below: no frame, so that a row of them stays quiet.
  const iconed = (c, ic, label, cx, y, act, name) => {
    icon(c, ic, cx, y + 15, 21, '#fff');
    T(c, label, cx, y + 38, 12, FAINT, 'center', 0, 88);
    tap(name || label, cx - 36, y - 4, 72, 54, act);
  };
  // A file: its shape says what it is, its colour which device it is from.
  const sorts = {};
  window.addEventListener('kn-note', () => touch());
  function sort(c, it, color, x, y, s) {
    const svg = PortalColour.fileIcon(PortalColour.kindOf(it.name, it.dir), color, s * 2);
    if (!sorts[svg]) { const img = sorts[svg] = new Image(); img.onload = touch; img.src = 'data:image/svg+xml,' + encodeURIComponent(svg); }
    if (sorts[svg].complete && sorts[svg].naturalWidth) c.drawImage(sorts[svg], x - s / 2, y - s / 2, s, s);
  }
  // Power, left of the name: a plug when plugged in, otherwise a battery as full as it is, with its number once it is low.
  function power(c, d, x, y) {
    const p = d.state === 'online' && d.power;
    if (!p || (!p.plugged && p.charge == null)) return 0;
    const low = !p.plugged && p.charge <= 20;
    c.save();
    c.strokeStyle = c.fillStyle = low ? '#ffb14a' : FAINT;
    c.lineWidth = 1.3;
    c.lineCap = 'round';
    c.beginPath();
    if (p.plugged) {
      c.moveTo(x + 3, y - 5.5); c.lineTo(x + 3, y - 3); c.moveTo(x + 7, y - 5.5); c.lineTo(x + 7, y - 3); c.moveTo(x + 5, y + 2.5); c.lineTo(x + 5, y + 5.5);
      c.stroke();
      c.beginPath();
      c.moveTo(x + 1.4, y - 2.6); c.lineTo(x + 8.6, y - 2.6); c.lineTo(x + 8.6, y - .8); c.arc(x + 5, y - .8, 3.6, 0, Math.PI); c.closePath();
      c.fill();
    } else {
      c.roundRect(x + .6, y - 4.4, 15, 8.8, 2.5);
      c.stroke();
      c.beginPath();
      c.roundRect(x + 2.6, y - 2.4, 11 * Math.max(.1, p.charge / 100), 4.8, 1.2);
      c.fill();
      c.beginPath();
      c.moveTo(x + 17.4, y - 1.2); c.lineTo(x + 17.4, y + 1.2);
      c.stroke();
    }
    c.restore();
    if (!low) return p.plugged ? 14 : 23;
    T(c, String(p.charge), x + 21, y + .5, 11.5, '#ffb14a', 'left', 1);
    return 23 + (p.charge > 9 ? 16 : 9);
  }

  // Who stands where, from left to right. `mid` is the one in the middle.
  const lineup = (devices, mid) => PortalHome.lineup(devices, mid);
  const places = {};               // where each picture is now, on its way to where it belongs
  const going = j => j.state === 'moving' || j.state === 'waiting';
  const jobOf = d => seen.jobs.find(j => going(j) && (j.to === d.id || j.from === d.id));
  // Bytes really came in the last seconds; else a file is held, whatever the word says. One that is through stays in sight for a moment.
  const beat = {}, ended = {}, FADE = 900;
  portal.on('job', j => {
    const t = performance.now();
    if (!beat[j.job] || beat[j.job].done !== j.done) beat[j.job] = { done: j.done, t };
    if (going(j)) delete ended[j.job]; else if (!ended[j.job]) ended[j.job] = { j, t };
    if (shown_ && scr === 'room') touch();
  });
  const flying = j => j.state === 'moving' && !!beat[j.job] && performance.now() - beat[j.job].t < 3000;
  const fading = () => Object.values(ended).filter(e => performance.now() - e.t < FADE);
  // A file on its way, as on the PC: an arc from where it is to where it goes. In color what has gone, gray what is left. Slow pulses run
  // while it moves; none while it waits.
  function arc(c, a, b, top, p, color, state, now, seen_, n) {
    const L = [], pt = t => { const u = 1 - t; return [u * u * u * a[0] + 3 * u * u * t * a[0] + 3 * u * t * t * b[0] + t * t * t * b[0], u * u * u * a[1] + 3 * u * u * t * top + 3 * u * t * t * top + t * t * t * b[1]]; };
    let len = 0;
    for (let i = 0; i <= 48; i++) { const q = pt(i / 48); if (i) len += Math.hypot(q[0] - L[i - 1][0], q[1] - L[i - 1][1]); L.push([q[0], q[1], len]); }
    const at_ = d => { let i = L.findIndex(q => q[2] >= d); if (i < 0) i = 48; if (!i) i = 1; const q = L[i], o = L[i - 1], k = (d - o[2]) / (q[2] - o[2] || 1); return [o[0] + (q[0] - o[0]) * k, o[1] + (q[1] - o[1]) * k]; };
    const path = to => { c.beginPath(); c.moveTo(a[0], a[1]); for (const q of L) { if (q[2] >= to) break; c.lineTo(q[0], q[1]); } const e = at_(Math.min(to, len)); c.lineTo(e[0], e[1]); };
    const end = len * p, held = state === 'waiting', bad = state === 'failed';
    c.save();
    c.globalAlpha = seen_;
    c.lineCap = 'round';
    c.lineWidth = 3;
    c.strokeStyle = '#8f8ab066';
    path(len);
    c.stroke();
    c.strokeStyle = bad ? '#ff6a8a' : color;
    c.globalAlpha = seen_ * (held ? .45 : 1);
    path(end);
    c.stroke();
    if (state === 'moving' && !still) for (let d = (now / 26) % 34; d < end - 7; d += 34) { const q = at_(d), k = Math.min(1, d / 14, (end - d) / 14); c.beginPath(); c.arc(q[0], q[1], 1.5 + k * 1.5, 0, TAU); c.fillStyle = `rgba(255,255,255,${.25 + k * .7})`; c.fill(); }
    c.globalAlpha = seen_;
    if (state !== 'done') {
      const h = at_(end);
      c.beginPath();
      c.arc(h[0], h[1], 8, 0, TAU);
      c.fillStyle = bad ? '#ff6a8a' : held ? '#cfcbe4' : '#fff';
      c.fill();
      c.fillStyle = '#14111f';
      if (n > 1) T(c, String(n), h[0], h[1] + .5, 10, '#14111f', 'center', 1);
      else if (bad) { c.fillRect(h[0] - 1, h[1] - 4.500, 2, 5); c.fillRect(h[0] - 1, h[1] + 2, 2, 2); }
      else if (held) { c.fillRect(h[0] - 3, h[1] - 3.500, 2, 7); c.fillRect(h[0] + 1, h[1] - 3.500, 2, 7); }
      else { c.beginPath(); c.roundRect(h[0] - 2.600, h[1] - 3.500, 5.200, 7, 1); c.fill(); }
    }
    c.restore();
  }
  const middle = () => seen.devices.find(d => d.id === sel) || seen.devices.find(d => d.id === on.id) || lineup(seen.devices, '')[0];

  let seenAt = {}, drawn = [0, 0, 0, 0];               // where each picture is seen, and the drawer it is seen in
  // The picture's place in the page, for the live screen that grows out of it. Null when none is in sight.
  function from(id) {
    const q = seenAt[id], b = document.getElementById('pc').getBoundingClientRect();
    if (!q || !shown_ || V.open < .5 || pads.full() || room_.page() || !W) return null;
    const x = Math.max(q[0] + 1, drawn[0]), y = Math.max(q[1] + 1, drawn[1]), w = Math.min(q[0] + q[2] - 1, drawn[0] + drawn[2]) - x, h = Math.min(q[1] + q[3] - 1, drawn[1] + drawn[3]) - y, k = b.width / W, n = v => Math.round(v * 10) / 10;
    return w > 8 && h > 8 ? { x: n(b.left + x * k), y: n(b.top + y * k), w: n(w * k), h: n(h * k) } : null;
  }

  // The one under the finger lights up at once: it is a moment before its screen can set off. Only its edge, for it grows from a picture of this.
  let lit = null;
  const light = (id, ms) => { lit = id ? { id, end: performance.now() + ms } : null; touch(); };
  const litUp = id => {
    if (!lit || lit.id !== id || !id) return 0;
    const a = Math.max(0, Math.min(1, (lit.end - performance.now()) / 250));
    if (a) setTimeout(touch, a < 1 ? 16 : 120); else lit = null;
    return a;
  };

  function oneScreen(c, d, x, y, w, h, big, alone_) {
    seenAt[d.id] = [x, y, w, h];
    const here = d.state === 'online', self = d.id === '', img = picture(d.id), r = Math.min(9, w * .1 + 2), P = new Path2D(), job = jobOf(d), col_ = tone(d);
    P.roundRect(x, y, w, h, r);
    c.save();
    c.globalAlpha = here ? 1 : d.state === 'asleep' ? .5 : .3;
    if (img && img.naturalWidth) fitPic(c, img, x, y, w, h, r);
    else {
      const g = c.createLinearGradient(x, y, x + w, y + h);
      g.addColorStop(0, blend(col_, '#0b0916', .55));
      g.addColorStop(1, '#0b0916');
      c.fillStyle = g;
      c.fill(P);
    }
    c.restore();
    if (d.state === 'asleep') icon(c, 'moon', x + w / 2, y + h / 2, big ? 26 : 15, '#cfcbe4');
    const up_ = litUp(d.id);
    if (big && here || up_) halo(c, P, a => col(col_, a), (big && here ? .8 : 0) + up_ * 1.6);
    c.save();
    c.lineWidth = big ? 1.8 : 1.2;
    const sought = !here && PortalHome.sought(d, seen.look);
    if (!here && (sought || d.state !== 'asleep')) c.setLineDash([3, 4]);
    if (sought && !still) { c.lineDashOffset = -performance.now() / 45 % 7; setTimeout(touch, 40); }      // its edge runs round while it is looked for
    c.strokeStyle = col(col_, here || sought ? .95 : .4);
    c.stroke(P);
    if (up_) { c.setLineDash([]); c.lineWidth += up_; c.strokeStyle = `rgba(255,255,255,${.9 * up_})`; c.stroke(P); }
    c.restore();
    if (here && !self) {
      c.save();
      c.strokeStyle = col_;
      c.lineWidth = 2;
      c.lineCap = 'round';
      if (d.path === 'relay') c.setLineDash([3, 5]);
      c.beginPath();
      c.moveTo(x - 2, y + h + 8);
      c.lineTo(x + w + 2, y + h + 8);
      c.stroke();
      c.restore();
    }
    if (job && !alone_) {            // what has gone, along the same line, in white
      c.fillStyle = '#fff';
      c.beginPath();
      c.arc(x - 2 + (w + 4) * (job.total > 0 ? Math.min(1, job.done / job.total) : 0), y + h + 8, 4, 0, TAU);
      c.fill();
    }
  }

  // The place for one more device: dotted, with a large thin cross.
  const cross = (c, cx, cy, r) => { c.save(); c.strokeStyle = '#cfcbe4'; c.lineWidth = 1; c.beginPath(); c.moveTo(cx - r, cy); c.lineTo(cx + r, cy); c.moveTo(cx, cy - r); c.lineTo(cx, cy + r); c.stroke(); c.restore(); };
  function ghost(c, x, y, w, h) {
    c.save();
    c.strokeStyle = '#cfcbe466';
    c.lineWidth = 1.2;
    c.setLineDash([2, 5]);
    c.lineCap = 'round';
    c.beginPath();
    c.roundRect(x, y, w, h, Math.min(9, w * .1 + 2));
    c.stroke();
    c.restore();
    cross(c, x + w / 2, y + h / 2, h * .27);
  }

  // The strip, small above what a drawer lists: this phone and all its devices, the one you are on lit. A tap changes it.
  function strip(c, x, y, w) {
    const all = [{ id: '', kind: 'phone', state: 'online', color: data.me }].concat(seen.devices), step = Math.min(58, w / all.length), mid = middle();
    all.forEach((d, i) => {
      const lit = mid && d.id === mid.id, k = lit ? 1.15 : .9, pw = (d.kind === 'phone' ? 13 : 32) * k * Math.min(1, step / 42), ph = (d.kind === 'phone' ? 23 : 21) * k * Math.min(1, step / 42), cx = x + step * (i + .5);
      oneScreen(c, d, cx - pw / 2, y + 28 - ph, pw, ph, lit);
      if (d.id) tap('dev:' + d.id, cx - step / 2, y - 4, step, 44, () => bring(d));
    });
  }

  function computers(c, x, y, w, h) {
    if (!seen.devices.length) {
      const gh = Math.min(90, h - 60);
      ghost(c, x + w / 2 - gh * .75, y + (h - gh - 34) / 2, gh * 1.5, gh);
      T(c, 'Add your computer or another phone', x + w / 2, y + (h + gh - 34) / 2 + 24, 13, FAINT, 'center', 0, w - 40);
      return tap('add', x, y, w, h, () => page('add'));
    }
    const mid = middle(), all = lineup(seen.devices, mid.id), at = all.indexOf(mid);
    const jobs = seen.jobs.filter(going), job = jobs[jobs.length - 1];
    const roads = jobs.concat(fading().map(e => e.j).filter(j => !jobs.some(o => o.job === j.job))), me = roads.length ? 27 : 0, high = me ? 26 : 0;      // while a file is on its way this phone stands in the row too
    const strip = job && h > 170 ? 32 : 0, tall = h - strip - 58 - high;
    // Sizes fall away from the middle; everything shrinks together when there are many.
    const ratio = d => d.kind === 'phone' ? .5 : 1.55, step = [1, .62, .46, .36], size_ = i => step[Math.min(3, Math.abs(i - at))];
    let top = Math.max(26, Math.min(tall, w * .46 / 1.55));
    // With many, or in a narrow drawer, only the middle one is named; a tap brings another there.
    const crowd = all.length > 5 || w < 300, least = crowd ? 26 : 54, gap = crowd ? 9 : 14;
    // Adding: with one or two devices the empty place for the next one, then a cross after the last, with many a cross in the corner.
    const add = all.length < 3 ? 'ghost' : all.length < 5 && w >= 300 ? 'side' : 'corner';
    const extra = k => add === 'ghost' ? Math.max(54, k * .62 * 1.4) + gap : add === 'side' ? 30 + gap : 0;
    const wide = k => all.reduce((s, d, i) => s + Math.max(i === at ? 82 : least, ratio(d) * size_(i) * (d.kind === 'phone' ? 1.25 : 1) * k), 0) + (all.length - 1) * gap + extra(k) + (me ? me + gap + 6 : 0);
    while (wide(top) > w - 20 && top > 26) top -= 2;
    const widths = all.map((d, i) => ratio(d) * size_(i) * (d.kind === 'phone' ? 1.25 : 1) * top), slots = widths.map((q, i) => Math.max(i === at ? 82 : least, q));
    // The middle one stays in the middle, unless that would push others out.
    const before = slots.slice(0, at).reduce((s, q) => s + q + gap, 0), after = slots.slice(at + 1).reduce((s, q) => s + q + gap, 0) + extra(top);
    let left = x + w / 2 - slots[at] / 2 - before;
    left = Math.max(x + 10 + (me ? me + gap + 6 : 0), Math.min(left, x + w - 10 - (before + slots[at] + after)));
    const base = y + 14 + high + Math.max(0, (tall - top) / 2) + top, mine = [left - me - gap - 6, base - me * 1.75, me, me * 1.75];
    // First, because a device's own tap area reaches up to the corner.
    if (add === 'corner') { cross(c, x + w - 26, y + 24, 10); tap('add', x + w - 52, y, 52, 50, () => page('add')); }
    let moving = false;
    all.forEach((d, i) => {
      const sh_ = (d.kind === 'phone' ? 1.25 : 1) * size_(i) * top, want = [left + (slots[i] - widths[i]) / 2, base - Math.min(sh_, tall + 8), widths[i], Math.min(sh_, tall + 8)];
      const now = places[d.id] = places[d.id] && !still ? places[d.id].map((q, k) => Math.abs(want[k] - q) < .5 ? want[k] : (moving = true, q + (want[k] - q) * .24)) : want;
      oneScreen(c, d, ...now, i === at, 1);
      const cx = now[0] + now[2] / 2, room_ = i === at ? (crowd || all.length < 2 ? w * .7 : slots[i] + 14) : slots[i] + 12, size__ = i === at ? 15 : 12;
      const names = i === at || !crowd;
      // Its name is the page's title. While a note lies over that, it stands here, for the pad below goes on moving this one.
      if (i === at && d.id === on.id && !document.querySelector('.kn-n')) {
        if (d.power) { const probe = d.power.plugged ? 10 : d.power.charge <= 20 ? 36 : 19; power(c, d, cx - probe / 2, base + 24); }
      } else if (names) {
        c.font = SMALL[small](size__);
        const pw = d.state === 'online' && d.power ? i === at || (!d.power.plugged && d.power.charge <= 20) ? 1 : 0 : 0;
        const pad_ = pw ? (d.power.plugged ? 14 : d.power.charge <= 20 ? 39 : 23) : 0, tw = Math.min(room_ - (i === at ? pad_ : 0), c.measureText(d.name).width);
        if (i === at) {
          const sx = cx - (tw + pad_) / 2, ny = base + 24;
          if (pw) power(c, d, sx, ny);
          T(c, d.name, sx + pad_, ny, 15, inColour(c, d.color, sx + pad_, ny, tw), 'left', 1, room_ - pad_);
        } else {
          T(c, d.name, cx, base + 22, 12, d.state === 'online' ? inColour(c, d.color, cx - tw / 2, base, tw) : FAINT, 'center', 0, room_);
          if (pw && base + 44 < y + h) power(c, d, cx - 18, base + 38);
        }
      }
      tap(i === at ? 'mid' : 'dev:' + d.id, left - gap / 2, y, slots[i] + gap, base + 34 - y, i === at ? () => open_(d) : () => bring(d));
      left += slots[i] + gap;
    });
    if (me) {
      const now = performance.now(), by = new Map();
      oneScreen(c, { id: '', kind: 'phone', state: 'online', color: data.me }, ...mine, 0, 1);
      for (const j of roads) { const id = j.to && places[j.to] ? j.to : j.from, k = (j.to === id ? '>' : '<') + id; if (places[id]) by.set(k, [...by.get(k) || [], j]); }
      let busy = false, i = 0;
      for (const [k, v] of by) {
        const run = v.filter(going), some = run.length ? run : v, j = some.find(flying) || some[0], q = places[k.slice(1)], d = seen.devices.find(d => d.id === k.slice(1)), top_ = r => [r[0] + r[2] / 2, r[1] - 5], [a, b] = k[0] === '>' ? [top_(mine), top_(q)] : [top_(q), top_(mine)];
        if (!d) continue;
        const state = going(j) ? flying(j) ? 'moving' : 'waiting' : j.state, part_ = o => o.state === 'done' ? 1 : o.total > 0 ? Math.min(1, o.done / o.total) : 0, gone = ended[j.job];
        arc(c, a, b, Math.max(y - 4, Math.min(a[1], b[1]) - 20 - Math.min(26, Math.abs(a[0] - b[0]) * .16) - i++ * 9), some.reduce((s, o) => s + part_(o), 0) / some.length, k[0] === '<' ? tone(d) : tone({ color: data.me }), state, now, gone && !going(j) ? Math.max(0, 1 - (now - gone.t) / FADE) : 1, some.length);
        busy = busy || state === 'moving' || !!gone;
      }
      if (busy) setTimeout(touch, 40);                  // only as long as something really moves
    }
    if (add !== 'corner') {
      const aw = extra(top) - gap, ah = add === 'ghost' ? top * .62 : 0;
      if (ah) { ghost(c, left, base - ah, aw, ah); T(c, 'Add', left + aw / 2, base + 22, 12, FAINT, 'center'); }
      else cross(c, left + aw / 2, base - top * .31, 11);
      tap('add', left - gap / 2, y, aw + gap, base + 34 - y, () => page('add'));
    }
    const says = job ? strip ? '' : PortalHome.jobWords(job) : PortalHome.short(mid, seen.look);
    if (says && base + 48 < y + h) T(c, says, x + w / 2, base + 42, 12, FAINT, 'center', 0, w - 40);
    if (moving) requestAnimationFrame(touch);
    if (strip) {
      const sy = y + h - strip + 2;
      const sent = seen.devices.find(d => d.id === job.from);
      sort(c, { name: job.name }, sent ? sent.color : data.me, x + 26, sy + 13, 22);
      T(c, (jobs.length > 1 ? jobs.length + ' files. ' : '') + job.name + (job.total > 0 ? ', ' + Math.floor(job.done / job.total * 100) + '%' : ''), x + 46, sy + 13, 13, '#fff', 'left', 1, w - 106);
      icon(c, 'close', x + w - 30, sy + 13, 16, '#fff');
      tap('cancel', x + w - 56, sy - 10, 52, 48, () => window.PortalLive.left('cancel', job.job));
    }
  }

  // Comes to the middle. A computer that can be controlled is then the one you are on.
  function bring(d) {
    sel = d.id;
    if (list.some(p => p.id === d.id) && on.id !== d.id) choose(d, 1); else touch();
  }
  // The middle one, tapped: his own computer or phone shows its screen, and a computer that is away is looked for first; for anything else, files are what can be sent.
  // One that is only quiet for a moment (quiet_ms) still stands there, and is opened like one that answers.
  const open_ = d => window.PortalLive.left(PortalHome.actions(d.quiet_ms != null && d.quiet_ms < 6000 ? { ...d, state: 'online' } : d).some(a => a[0] === 'screen') ? 'screen' : PortalHome.lost(d) ? 'look' : 'send', d.id);

  // The pads, in the region above the touchpad (controls.js). On a phone on its side the sign for the whole screen stands below them.
  let caret = null, padsSeen = false;
  function controls(c, x, y, w, h) {
    if (!on.id) { pads.sign(null); return note(c, none, x, y, w, h); }
    const at = caret && caret();
    padsSeen = true;
    pads.sign(at ? [W - 54, at.y - 27, 50, 44] : [x + w - 46, y + h - 38, 48, 40]);
    pads.draw(c, [x, y, w, at ? h : h - 32]);
  }

  function sound(c, x, y, w, h, hot) {
    const X = x + 12, W1_ = w - 24;
    if (h <= 56) return;
    if (!on.id) return note(c, none, x, y, w, h);
    const s = Math.max(48, Math.min(60, h - 110, (W1_ - 24) / 4)), tall = h > 150, by = y + (tall ? 44 : 6);
    if (tall) {
      const says = PortalControl.playing(heard, Date.now() - heardAt, on.name);
      T(c, says.title, X, y + (says.sub ? 17 : 22), says.sub ? 15 : 16, '#fff', 'left', 1, W1_);
      if (says.sub) T(c, says.sub, X, y + 34, 12, FAINT, 'left', 0, W1_);
    }
    // Play with its two wings, as on the pads of the players; what silences stands apart.
    const PP = window.PadParts, D = Math.min(s * 1.28, (W1_ - s) / 3), f = D * .76, mid = X + D * 1.5, fy = by + (D - f) / 2, reach = Math.sqrt((D / 2 + 5) ** 2 - (f / 2) ** 2);
    PP.flank(c, 'prev', true, PAL, mid - reach - f, fy, f, f, 0, S.finish); tap('prev', mid - reach - f, fy, f, f, () => speak('prev'));
    PP.flank(c, 'next', false, PAL, mid + reach, fy, f, f, 0, S.finish); tap('next', mid + reach, fy, f, f, () => speak('next'));
    PP.play(c, 'playpause', PAL, mid - D / 2, by, D, D, 0, S.finish); tap('play', mid - D / 2, by, D, D, () => speak('play'));
    const q = s * .86, my = by + (D - q) / 2;
    btn(c, 'round', S.finish, X + W1_ - q, my, q, q, { ic: 'mute', s: q * .46 }); tap('mute', X + W1_ - q, my, q, q, () => speak('mute'));
    const vy = Math.min(y + h - 24, by + D + 46);
    if (vy - (by + D) > 20) {
      T(c, volume == null ? 'Volume unknown. Slide to set it.' : 'Volume ' + Math.round(volume * 100), X, vy - 18, 12.5, FAINT, 'left', 0, W1_);
      if (volume == null) {        // not known: a dotted way without a knob, so that it never looks like silence
        c.save();
        c.strokeStyle = '#cfcbe48c';
        c.lineWidth = 3;
        c.lineCap = 'round';
        c.setLineDash([.1, 9]);
        c.beginPath();
        c.moveTo(X + 2, vy);
        c.lineTo(X + W1_ - 2, vy);
        c.stroke();
        c.restore();
      } else bar(c, S.bars, (t, n) => [X + t * W1_, vy + n], W1_, 20, volume, hot);
      hits.vol = [X, vy - 24, W1_, 48];
    }
  }

  function files(c, x, y, w, h) {
    const X = x + 10, W1_ = w - 20, d = middle(), its = on.id && (!d || d.id === on.id), list = data.fresh, head_ = h > 190 ? 46 : 0, rows = Math.max(0, Math.floor((h - 62 - head_) / 54));
    if (!d) return note(c, none, x, y, w, h);
    if (head_) strip(c, X, y, W1_);
    if (!its) note(c, d.state === 'online' ? 'Send files to ' + d.name : 'Files for ' + d.name + ' wait until it is back', x, y, w, h - 56);
    else if (data.error) note(c, data.error, x, y, w, h - 56);
    else if (!list) note(c, data.slow ? 'No answer from ' + on.name + ' yet' : 'Asking ' + on.name + '…', x, y, w, h - 56);
    else if (!list.length) note(c, 'Nothing new in the folders ' + on.name + ' shares', x, y, w, h - 56);
    else list.slice(0, rows).forEach((it, j) => {
      const top = y + 2 + head_ + j * 54;
      ground(c, X, top, W1_, 48);
      sort(c, it, on.color, X + 23, top + 24, 26);
      T(c, it.name, X + 42, top + 16, 14, '#fff', 'left', 1, W1_ - 100);
      T(c, real.size(it.size || 0) + ' · ' + real.ago(it.at, Date.now()), X + 42, top + 33, 12, FAINT, 'left', 0, W1_ - 100);
      icon(c, 'get', X + W1_ - 24, top + 24, 20, '#fff');
      tap('get' + j, X, top, W1_, 48, () => { tell('Getting ' + it.name); real.get(it.path); });
    });
    if (h > 56) {
      const r = [['send', 'Send files', 'send', () => window.PortalLive.left('send', d.id)]];
      if (its) r.push(['clock', 'Just now', 'fresh', () => page('fresh')]);
      if (its || window.PortalKeeps || window.PortalFiles) r.push(['folder', 'Folders', 'all', () => page('files')]);
      r.forEach(([ic, label, name, act], i) => iconed(c, ic, label, x + w * (i + .5) / r.length, y + h - 52, act, name));
      const n = (window.tabDots || {})[2], i = r.findIndex(q => q[2] === 'all');
      if (n && i >= 0) tabDot(c, 2, x + w * (i + .5) / r.length + 15, y + h - 44, n);
    }
  }

  function two(c, text, width, most = 2) {
    c.font = SMALL[small](14);
    const lines = [];
    let line = '';
    for (const word of String(text).slice(0, 100 * most).split(/\s+/).filter(Boolean)) {
      const next = line ? line + ' ' + word : word;
      if (c.measureText(next).width <= width || !line) line = next;
      else { lines.push(line); line = word; }
      if (lines.length >= most) break;
    }
    lines.push(line);
    return lines.slice(0, most);
  }
  function clips(c, x, y, w, h) {
    const X = x + 10, W1_ = w - 20, list = data.clips, head_ = h > 190 ? 42 : 0, end = y + h - 60;
    let top = y + 6 + head_;
    if (head_) strip(c, X, y, W1_);
    if (!list) note(c, 'Reading the clips…', x, y, w, h - 56);
    else if (!list.length) note(c, 'No clips yet', x, y, w, h - 56);
    else real.ordered(list).every((q, j, all) => {
      // What is left, shared among the clips still to come: at least a line, at most six, and a picture as tall as that.
      const share = (end - top) / Math.min(all.length - j, Math.max(1, Math.floor((end - top) / 54))), most = Math.max(2, Math.min(6, Math.floor((share - 20) / 17)));
      const img = q.kind === 'picture' && real.picture(q.id), file = q.kind === 'files' && PortalColour.clipFiles(q, 1).all, ink = q.kind === 'text' && real.colourIn(q.preview);
      let left = X + (ink ? 34 : file ? 42 : 14);
      if (img) {
        const ih = Math.max(48, Math.min(150, share - 6)), iw = Math.min(W1_, ih * Math.min(16 / 9, Math.max(9 / 16, (q.width || 16) / (q.height || 10))));
        if (top + ih > end) return false;
        const P = new Path2D();
        P.roundRect(X, top, iw, ih, 11);
        fitPic(c, img, X, top, iw, ih, 11);
        c.lineWidth = 1.3;
        c.strokeStyle = tone(q);
        c.stroke(P);
        tap('clip' + j, X, top, W1_, ih + 4, () => real.useClip(q.id, on.id).then(tell));
        top += ih + 6;
        return true;
      }
      const wide = W1_ - (left - X) - 20, lines = two(c, real.title(q), wide, most);
      const tall = lines.length > 1 ? 14 + lines.length * 17 : 40;
      if (top + tall > end) return false;
      ground(c, X, top, W1_, tall);
      if (ink) { c.fillStyle = ink; c.strokeStyle = '#ffffff40'; c.lineWidth = 1; c.beginPath(); c.arc(X + 20, top + tall / 2, 6, 0, TAU); c.fill(); c.stroke(); }
      if (file) sort(c, { name: file.some(f => !f.dir) ? file.map(f => f.name).join('\n') : file[0].name, dir: file.every(f => f.dir) }, q.color, X + 23, top + tall / 2, 22);
      const paint = inColour(c, q.color, left, top, wide);
      lines.forEach((t, k) => T(c, t, left, top + (lines.length > 1 ? 16 + k * 17 : tall / 2), 14, paint, 'left', 0, wide));
      tap('clip' + j, X, top, W1_, tall + 4, () => real.useClip(q.id, on.id).then(tell));
      top += tall + 6;
      return true;
    });
    if (h > 56) {
      iconed(c, 'plus', 'Add my copy', x + w * .3, y + h - 52, () => real.sendClip().then(() => tell(data.said)), 'sendclip');
      iconed(c, 'clip', 'All clips', x + w * .7, y + h - 52, () => page('omni'), 'omni');
    }
  }

  drawerIn = function (c, i, x, y, w, h, hot) {
    if (!on) return drawer(c, i, x, y, w, h, hot);
    hits = {};
    acts = {};
    seenAt = {};
    drawn = [x, y, w, h];
    if (i === 4) return controls(c, x, y, w, h);         // the hexagons go on past the edge of the drawer
    c.save();
    c.beginPath();
    c.rect(x, y, w, h);
    c.clip();
    if (i === 5) note(c, 'Agents are not built yet', x, y, w, h);
    else [sound, computers, files, clips][i](c, x, y, w, h, hot);
    c.restore();
  };

  // What a drawer needs is asked for when it opens.
  function wantDrawer(i) {
    if (!real) return;
    if (i === 2 && on.id) { if (data.from !== on.id) real.choose(on.id); real.justNow(); }
    if (i === 3) real.clips();
  }
  if (real) {
    let told = '';
    real.watch(() => {
      if (!on) return;
      if (data.said !== told) { told = data.said; if (told) tell(told); }
      touch();
    });
    portal.on('job', j => {
      if (!on || j.dir !== 'in') return;
      tell(j.state === 'done' ? j.name + ' is in your Joy Portal folder'
        : j.state === 'failed' ? j.name + ' stopped'
          : 'Getting ' + j.name + (j.total > 0 ? ', ' + Math.floor(j.done / j.total * 100) + '%' : ''));
    });
  }

  // What a finger does in an open drawer. `open` says which drawer is showing, or -1.
  function fingerDrawer(drw) {
    let what = null, x0 = 0, y0 = 0, v0 = 0, pulled = 0;
    const inside = (q, x, y) => q && x >= q[0] && x <= q[0] + q[2] && y >= q[1] && y <= q[1] + q[3];
    let held = 0;
    drw.down = (x, y) => {
      what = Object.keys(hits).find(k => inside(hits[k], x, y)) || null;
      x0 = x;
      y0 = y;
      pulled = 0;
      v0 = volume == null ? hits.vol ? Math.max(0, Math.min(1, (x - hits.vol[0]) / hits.vol[2])) : 0 : volume;
      // Holding a device opens what can be done with it.
      clearTimeout(held);
      const id = what === 'mid' ? middle().id : /^dev:/.test(what || '') ? what.slice(4) : '';
      light(id, 700);
      if (id) held = setTimeout(() => { light(''); what = null; window.PortalLive.left('held', id); }, 450);
    };
    drw.move = (x, y) => {
      if (Math.hypot(x - x0, y - y0) > 10) { clearTimeout(held); if (lit) light(''); }
      if (what === 'vol' && Math.abs(x - x0) > 3) setVolume(v0 + (x - x0) / hits.vol[2]);
      if (V.rt === 1 && Math.abs(x - x0) > 36 && Math.abs(x - x0) > Math.abs(y - y0)) pulled = x < x0 ? 1 : -1;
    };
    drw.up = (x, y) => {
      clearTimeout(held);
      if (lit) light(lit.id, what === 'mid' ? 700 : 250);
      // A swipe along the lineup brings the next one to the middle.
      if (pulled) {
        const all = lineup(seen.devices, middle() ? middle().id : ''), next = all[all.indexOf(middle()) + pulled];
        if (next) bring(next);
        what = null;
        return;
      }
      if (what && what !== 'vol' && hits[what] && inside(hits[what], x, y)) acts[what]();
      what = null;
    };
  }

  // A drawer asks for its things when it is first shown, however it was opened.
  function asks(L, open) {
    let shown = -1;
    const draw = L.draw;
    L.draw = function (c) {
      draw.call(this, c);
      const i = open();
      if (i !== shown) { shown = i; if (i >= 0) setTimeout(() => on && wantDrawer(i), 0); }
    };
  }

  // Held sideways nothing goes across the whole width (owner, 2027-01-02): the touchpad and its buttons have the right side from top
  // to foot, and the tabs, the drawer and under it Type and Screen the left. So on a phone and on a tablet.
  const wide = () => innerWidth > innerHeight * 1.2;
  const FOOT = 56;
  function sideways(W, H) {
    const top = 62, bh = 50, x = Math.round(W > 1000 ? Math.max(480, W * .42) : W * .48), w = W - x - 14, py = 8;
    const by = H - bh - 8, ph = by - 8 - py, dw = x - 24, dy = top + 56, dh = H - dy - FOOT;
    bar_.style.setProperty('--left', x - 12 + 'px');
    const L = {
      // The name keeps to its own corner, clear of the touchpad.
      html: `<div style="position:absolute;left:0;top:0;height:${top}px;width:${x - 4}px">${head(PortalHome.esc(on.name), subtitle_())}</div>`,
      parts: [box('pad', 'pad', x, py, w - 40, ph),
        box('scr', 'bars', x + w - 30, py, 30, ph, {}, 4),
        box('bl', 'shape', x, by, w * .39, bh), box('bm', 'shape', x + w * .41, by, w * .18, bh),
        box('br', 'shape', x + w * .61, by, w * .39, bh)],
      draw(c) {
        const p = this.parts[0].p || [];
        pad(c, S.pad, x, py, w - 40, ph, h('pad'), ...p);
        const word = 1 - Math.min(1, h('pad') * 1.6);     // it goes as the light comes
        if (said) T(c, said, x + (w - 40) / 2, py + ph / 2, 15, '#ffffff', 'center');
        else if (word > .02) { c.save(); c.globalAlpha *= word; T(c, 'Touchpad', x + (w - 40) / 2, py + ph / 2, 13.5, '#a9a3bc', 'center'); c.restore(); }
        bar(c, S.bars, (t, n) => [x + w - 15 + n, py + 4 + (ph - 8) * t], ph - 8, 20, .5, h('scr'));
        [['bl', 0, .39, 'Left'], ['bm', .41, .18, ''], ['br', .61, .39, 'Right']].forEach(([id, a, b, t]) =>
          as(id, () => btn(c, S.shape, S.finish, x + w * a, by, w * b, bh, { t, hot: h(id) })));
        wheel(c, x + w * .5, by, bh);
        tabs(c, S.tabs, 8, top, dw, 52, V.rt, { bare: 1 });
        drawerIn(c, V.rt, 8, dy, dw, dh, h('drw'));
      }
    };
    wire_(L);
    let last = 0;
    const scr_ = part(L, 'scr');
    scr_.down = (x_, y) => { last = y; };
    scr_.move = (x_, y) => { sender.scroll(0, Math.round((y - last) * SCROLL)); last = y; };
    const tabs_ = box('tabs', 'tabs', 8, top, dw, 52, {
      down(x_) { V.rt = V.tab = Math.max(0, Math.min(TABS - 1, Math.floor((x_ - 8) / dw * TABS))); }
    });
    const drw = box('drw', 'nest', 8, dy, dw, dh);
    caret = null;
    fingerDrawer(drw);
    L.parts.push(tabs_, drw);
    asks(L, () => V.rt);
    withPads(L, drw);
    return L;
  }

  const subtitle_ = () => PortalHome.subtitle(seen.devices, on.id, seen.look);

  // ---------- the pads: their home and the one that runs, in the drawer or over the whole screen
  const pads = window.PortalControls, room_ = window.PadRoom, out = { key: sender.key, scroll: sender.scroll, move: sender.move, button: sender.button, click: sender.click,
    pace: dx => sender.pace(dx), speed: fingers.pace, many: ev => on && on.id ? portal.cmd('input', { to: on.id, ev }) : Promise.resolve() };
  room_.left = () => up();
  // Any player of the computer may be the one that is heard. It is this pad's only when its window in front carries the same title.
  room_.volume = () => volume;
  room_.time = d => PadBook.playsHere(d, fronts[on.id], heard) ? [Math.min(heard.length, heard.position + (heard.playing ? Date.now() - heardAt : 0)), heard.length] : null;
  room_.orb = () => window.PortalLive.left('joybot');
  // A finger on a pad's part has the page's own light too.
  room_.light = (kind, e) => { const [x, y] = at(e); if (kind === 'down') press(e.pointerId, x, y, null, e); else if (kind === 'move') slide(e.pointerId, x, y, e); else lift(e.pointerId, x, y, e); };
  // The drawer's fingers are the pads' own while it shows them. What hangs over the page, the sign beside the grip and the three
  // things under a held pad, is asked first.
  function withPads(L, drw) {
    const { down, move, up: lift_ } = drw, draw = L.draw, theirs = () => V.rt === 4 && on.id, tick = L.tick;
    let mine = false;
    drw.down = (x, y, e) => { mine = !!theirs(); if (mine) pads.finger.down(x, y, e); else down(x, y, e); };
    drw.move = (x, y, e) => mine ? pads.finger.move(x, y, e) : move(x, y, e);
    drw.up = (x, y, e) => mine ? pads.finger.up(x, y, e) : lift_(x, y, e);
    const over = (id, hit, up_) => ({ id, cat: 'nest', quiet: 1, hit: (x, y) => theirs() && hit(x, y), tie: () => [], ...up_ });
    L.parts.unshift(over('ctlmenu', () => pads.menu(), pads.finger), over('ctlsign', (x, y) => pads.on(x, y), { up: (x, y, e) => { if (pads.on(x, y) && e && e.type !== 'pointercancel') pads.toggle(1); } }));
    L.tick = dt => (tick ? tick.call(L, dt) : 0) | pads.tick(dt);
    L.draw = function (c) { padsSeen = false; draw.call(this, c); if (padsSeen) pads.over(c); else pads.sign(null); seeBar(padsSeen); };
  }
  // Pulled further than the drawer goes, the grip opens the whole screen. The size he gives the drawer for a pad that runs is that
  // one's, and the home keeps its own.
  let padTall = -1;
  try { padTall = +(localStorage.getItem('portalPadTall') || -1); } catch (e) { /* as it comes */ }
  window.drawerWish = (tab, free, lo, hi, H) => tab !== 4 || !on ? 0 : pads.running() ? padTall >= 0 ? lo + padTall * (hi - lo) : pads.wish(1, H) : free ? pads.wish(0, H) : 0;
  function pulls(c) {
    const { down, move, up: lift_ } = c;
    let was = null, past = false;
    c.down = function (x, y, e) { was = DZ.slice(); past = false; down.call(this, x, y, e); };
    c.move = function (x, y, e) { move.call(this, x, y, e); const t = this.tie()[0]; if (V.rt === 4 && on.id && t && Math.abs(y - t.y) > 46 && (t.y > H * .5) === (y > t.y)) past = true; };
    c.up = function (x, y, e) {
      lift_.call(this, x, y, e);
      if (V.rt === 4 && on.id && was && pads.running() && DZ[4] !== was[4]) { padTall = DZ[4]; try { localStorage.setItem('portalPadTall', padTall); } catch (x_) { /* for this run */ } }
      if (V.rt === 4 && on.id && was && (past || pads.running())) { DZ.splice(0, DZ.length, ...was); save(); }
      if (past) pads.toggle(1);
      was = null;
    };
  }
  const whole = (W, H) => {
    const L = { html: room_.page() ? '' : pads.running() ? '<div class="orb"><img src="art/bot.png" alt=""></div>' : head('Controls', ''), play: null, draw(c) { room_.away(false); pads.draw(c, null); seeBar(!room_.page()); }, tick: pads.tick,
      parts: [{ id: 'ctl', cat: 'nest', quiet: 1, hit: () => !room_.page(), tie: () => [], ...pads.finger }] };
    return L;
  };

  const room = SC.room;
  SC.room = (W, H) => {
    const all = !!(on && on.id && (pads.full() && V.rt === 4 || room_.page())), side = !!on && !all && wide();
    document.body.classList.toggle('aside', side);
    if (all) return whole(W, H);
    if (side) return sideways(W, H);
    const L = room(W, H);
    if (!on) return L;
    wire_(L);
    L.html = head(PortalHome.esc(on.name), subtitle_());
    fingerDrawer(part(L, 'drw'));
    asks(L, () => V.open ? V.rt : -1);
    const grip = part(L, 'caret');
    caret = () => grip.tie()[0];
    pulls(grip);
    withPads(L, part(L, 'drw'));
    return L;
  };
  // A page of the pads, the editor, opens or closes over the room.
  const said_ = room_.changed;
  let paged = false;
  room_.changed = () => { said_(); if (paged !== room_.page()) { paged = room_.page(); if (on && shown_) relay(); } };
  pads.join({ computer: () => on ? on.name : '', relay: () => { if (on && shown_) relay(); }, on: () => V.rt === 4 && (V.open === 1 || pads.full()),
    standing: d => standing(d), forward: (d, asked) => forward(d, asked), open: d => openIt(d), opens: () => !!bars[on.id], lacks: d => has(d) === '', opening: d => !!opening && room_.keyOf(opening) === room_.keyOf(d) });

  // ---------- the pads follow the program in front, never under a finger
  const fronts = {};
  // The windows open there, as the key bar gets them, while the pads are on the screen. `recent`: the last in front first.
  const bars = {};
  let watching = '', unwatchT = 0, opening = null, openT = 0;
  const pinned = new Set(), prog = PadBook.program;
  const titled = id => { const b = bars[id], f = fronts[id]; if (b && f && b.front && b.front.window && prog(b.front.app) === prog(f.app)) b.titles[b.front.window] = f.title; };
  const bar_watch = (to, yes) => portal.cmd('bar_watch', { to, on: yes, by: 'pads' });
  const unsee = () => { clearTimeout(unwatchT); unwatchT = 0; if (watching) bar_watch(watching, false).catch(() => { /* it is gone */ }); watching = ''; };
  function seeBar(yes) {
    const id = yes && shown_ && on && on.id && !document.hidden ? on.id : '';
    if (id === watching) { clearTimeout(unwatchT); unwatchT = 0; return; }
    if (!id) { if (document.hidden) unsee(); else if (!unwatchT) unwatchT = setTimeout(unsee, 1500); return; }
    unsee();
    watching = id;
    // An older one: its open programs are known all the same. One that cannot be reached is asked again.
    bar_watch(id, true).catch(e => { bars[id] = null; if (!/newest/.test(e && e.message)) setTimeout(() => { if (watching === id) { watching = ''; touch(); } }, 4000); touch(); });
  }
  portal.on('bar', d => {
    const b = bars[d.to] = bars[d.to] || { recent: [], titles: {} }, w = d.front && d.front.window;
    b.windows = d.windows || []; b.front = d.front; b.programs = d.programs;
    if (w) b.recent = [w, ...b.recent.filter(i => i !== w)];
    b.recent = b.recent.filter(i => b.windows.some(e => e.window === i));
    for (const i of Object.keys(b.titles)) if (!b.windows.some(e => e.window === i)) delete b.titles[i];
    titled(d.to);
    if (!on || d.to !== on.id) return;
    if (opening && b.windows.some(e => opening.programs.some(p => prog(p) === prog(e.app)))) opening = null;
    // What a pad is for is remembered over there while it is open, so that it can be opened from here later.
    const due = [...new Set(b.windows.map(e => e.app))].filter(a => !pinned.has(d.to + a) && room_.list().some(p => p.programs.some(q => prog(q) === prog(a))));
    due.forEach(a => pinned.add(d.to + a));
    if (due.length) out.many(due.map(app => ({ t: 'bar', do: 'pin', app }))).catch(() => due.forEach(a => pinned.delete(d.to + a)));
    touch();
  });
  portal.on('bar_icon', d => room_.face(d.app, d.png, d.to));
  portal.on('bar_said', d => {
    if (d.do === 'watch') bars[d.to] = null;
    if (!on || d.to !== on.id || d.do !== 'launch') return;
    if (opening) room_.toast(!has(opening) ? `Open ${opening.name} once on ${on.name}. After that it opens from here.` : d.error);
    opening = null;
    touch();
  });
  const standing = d => PadBook.standing(d, fronts[on.id] || { app: '', title: '' }, bars[on.id], room_.apps());
  // By his tap only. `asked`: he tapped the icon itself, so he is told when it cannot be.
  function forward(d, asked) {
    const s = standing(d);
    if (s.is !== 'behind') return;
    if (s.window) out.many([{ t: 'bar', do: 'switch', window: s.window }]).catch(room_.bad); else if (asked) room_.toast(`That needs the newest Joy Portal on ${on.name}.`);
  }
  // A player whose window is behind comes to the front before an ordinary key goes to it, or the key would go to another program.
  room_.first = async d => {
    if (!PadBook.unseen(d) || standing(d).is !== 'behind') return;
    forward(d, true);
    for (let i = 0; i < 30 && standing(d).is === 'behind'; i++) await new Promise(y => setTimeout(y, 50));
    if (standing(d).is === 'behind') throw new Error(`${d.name} did not come to the front.`);
  };
  // Which program of a pad is installed there: '' none, null when that computer did not say.
  const has = d => PadBook.installed(d, (bars[on.id] || {}).programs);
  function openIt(d) {
    opening = d;
    clearTimeout(openT);
    openT = setTimeout(() => { opening = null; touch(); }, 20000);
    out.many([{ t: 'bar', do: 'launch', app: has(d) || prog(d.programs[0]) }]).catch(e => { opening = null; room_.bad(e); });
    touch();
  }
  let followT = 0;
  function follow() {
    clearTimeout(followT);
    const front = on && fronts[on.id];
    if (!front) return;
    if (ptr.size || room_.fingers()) { followT = setTimeout(follow, 250); return; }
    room_.front(front);
  }
  portal.on('focus', d => {
    const was = fronts[d.id];
    fronts[d.id] = { app: d.app, title: d.title };
    titled(d.id);
    if (on && d.id === on.id && (!was || was.app !== d.app || was.title !== d.title)) follow();
  });

  // A text field tapped over there, just after a click from here: the phone's keyboard comes up.
  portal.on('field', d => {
    if (!on || d.id !== on.id || d.field === 'none' || Date.now() - clickedAt > 2500) return;
    clickedAt = 0;
    letGo();
    portal.cmd('app_type', { to: on.id, name: on.name, field: d.field }).catch(x => problem(x.message));
  });

  // ---------- in and out
  function fill() {
    DEV.length = 0;
    for (const d of list.length ? list : [NONE]) {
      DEV.push({ n: d.name, s: subtitle_(), a: 1.5, f: 'dusk', u: seen.walls[d.id], c: '#b14dff', k: 5 });
    }
    V.dev = V.ci = Math.max(0, list.findIndex(d => d.id === on.id));
  }

  function screen(drawerNo) {
    letGo();
    pads.rest();
    scr = 'room';
    V.rt = V.rtE = drawerNo == null ? last : drawerNo;
    V.open = V.openE = 1;
    V.tab = V.tabE = 0;
    calc();
    stopDemo();
    ptr.clear();
    if (on.id) room_.show(on, out, fronts[on.id]); else room_.hide();
    relay();
    calm();
    if (on.id) speak();
    awake(true);
  }

  function choose(d, drawerNo) {
    letGo();
    if (!on || !d || d.id !== on.id) pads.stop();
    on = d && d.id ? { id: d.id, name: d.name } : NONE;
    window.portalLive = !!on.id;
    volume = wanted = null;
    heard = null;
    paused = false;
    plays();
    if (on.id) try { localStorage.setItem('portalPc', on.id); } catch (e) { /* kept for this run */ }
    fill();
    screen(drawerNo);
    inUse();
  }
  // The phone's volume buttons turn the one in use.
  const inUse = () => { askPace(); portal.cmd('app_live', { on: !!on.id, to: on.id, name: on.name }).catch(() => {}); };

  const usable = devices => (devices || []).filter(d => d.kind === 'computer' && d.mine && d.state === 'online');
  const preferred = () => {
    let kept = '';
    try { kept = localStorage.getItem('portalPc') || ''; } catch (e) { /* the first */ }
    return list.find(d => on && d.id === on.id) || list.find(d => d.id === kept) || list[0] || NONE;
  };

  // The room. With an id that computer is chosen; `drawerNo` is the drawer that is open.
  function open(id, drawerNo) {
    list = usable(seen.devices);
    const d = list.find(x => x.id === id) || preferred();
    document.body.classList.add('live', 'full');
    document.body.classList.remove('home');
    shown_ = true;
    choose(d, drawerNo);
    requestAnimationFrame(() => { size(); relay(); });
  }

  // A page takes the room's place; nothing stays held on the computer.
  function hide() {
    if (on) { letGo(); if (shown_) last = V.rt; }
    pads.rest();
    room_.hide();
    shown_ = false;
    seeBar(false);
    use();
    document.body.classList.remove('live', 'full');
    document.body.classList.add('home');
  }

  // The mixer itself, behind Joybot.
  function close() {
    hide();
    on = null;
    window.portalLive = false;
    portal.cmd('app_live', { on: false }).catch(() => {});
  }

  // The computer he is on went out of reach. A second or two changes nothing on the page; after that Joybot has the floor until it is
  // back. A tap goes on without it. One that fell asleep or was taken away is no lost link.
  let lostT = 0, alone = '';
  function dropped() {
    const d = on && on.id && seen.devices.find(d => d.id === on.id), gone = d && d.mine && d.state === 'offline';
    if (!gone || !shown_ || alone === on.id) {
      if (d && d.state === 'online') alone = '';
      clearTimeout(lostT);
      lostT = 0;
      if (PortalGag.mode() === 'down') { if (d && d.state === 'online' && shown_) PortalGag.back(d); else PortalGag.close(); }
      return false;
    }
    if (!lostT) {
      fingers.reset();
      sender.drop();                                   // the computer lets go by itself when the link ends
      lostT = setTimeout(() => PortalGag.lost(d, () => { alone = d.id; update({}); }), PortalGag.rest(d.quiet_ms));
    }
    return true;
  }

  // The engine asks a device that is in use twice a second, so that a lost one is noticed at once. In use is the computer he has in front:
  // not under another page, not with the app away, and not two minutes after the last touch, for the screen stays on in here.
  const REST = 120000;
  let used = '', usedAs = '', resting = false, restT = 0;
  function use() {
    const d = on && on.id && shown_ && !resting && !document.hidden && seen.devices.find(d => d.id === on.id), to = d ? d.id : '', as_ = d ? d.state + d.path : '';
    const say = (id, now) => { portal.cmd('using', { to: id, on: now }).catch(() => {}); };
    if (used && used !== to) say(used, false);
    if (to && d.state === 'online' && (used !== to || usedAs !== as_)) say(to, true);      // a new connection has to be told again
    used = to;
    usedAs = as_;
  }
  function awake(now) {
    clearTimeout(restT);
    resting = !now;
    if (now) restT = setTimeout(awake, REST);
    use();
  }
  for (const n of ['pointerdown', 'keydown']) document.addEventListener(n, () => { if (on) awake(true); }, true);

  // What the engine knows now.
  function update(more) {
    Object.assign(seen, more);
    if (!on) return;
    use();
    list = usable(seen.devices);
    if (dropped()) return;
    const next = preferred();
    if (next.id !== on.id) {
      const lost = on.id && !list.some(d => d.id === on.id) ? on.name : '';
      if (!shown_) { on = next; heard = null; paused = false; plays(); inUse(); if (on.id) speak(); return; }
      if (on.id) { fingers.reset(); sender.drop(); }   // the computer lets go by itself when the link ends
      choose(next, V.rt);
      if (lost) problem('Lost ' + lost + '. Nothing is being sent.');
      return;
    }
    if (!shown_) return;
    if (on.id) on.name = (list.find(d => d.id === on.id) || on).name;
    fill();
    if (!bar_.classList.contains('bad') || more.message !== undefined) calm();
    const as_ = JSON.stringify([seen.devices, Object.keys(seen.walls)]);
    if (as_ !== drawnAs && !ptr.size) { drawnAs = as_; relay(); }
    touch();
  }

  const page = (view, id) => { hide(); window.PortalLive.left(view, id); };

  // One level up, exactly one: a question or a menu, the pad that runs, the whole screen. False at the top.
  const up = () => shown_ && pads.up();

  // The big title goes up a level and Joybot opens his menu: both are drawn under the touch layer.
  const over = (e, q) => {
    const el = document.querySelector('#txt ' + q);
    if (!el) return false;
    const r = el.getBoundingClientRect();
    return e.clientX >= r.left - 10 && e.clientX <= r.right + 10 && e.clientY >= r.top - 10 && e.clientY <= r.bottom + 10;
  };
  let pressed = '';
  $('stage').addEventListener('pointerdown', e => {
    pressed = !shown_ ? '' : over(e, '.ti') ? 'title' : over(e, '.orb') ? 'orb' : '';
    if (pressed) e.stopPropagation();
  }, true);
  $('stage').addEventListener('pointerup', e => {
    const was = pressed;
    pressed = '';
    if (!was) return;
    e.stopPropagation();
    if (was === 'orb') window.PortalLive.left('joybot'); else if (pads.full()) up();
  }, true);

  // A call, a locked screen, another app in front.
  document.addEventListener('pointercancel', () => fingers.cancel(), true);
  document.addEventListener('visibilitychange', () => { if (on && document.hidden) { room_.rest(); letGo(); seeBar(false); } if (on) awake(!document.hidden); touch(); });
  // "Watch me": Joybot learns from the computer's keyboard. The red sign stands over everything here too, and stops it too.
  let sign = null, signT = 0;
  portal.on('keys_watch', m => {
    clearInterval(signT);
    if (sign) sign.remove();
    sign = null;
    if (!m.on) return;
    const end = Date.now() + (m.left == null ? 120 : m.left) * 1000, tick = () => { const s = Math.max(0, Math.round((end - Date.now()) / 1000)); sign.children[2].textContent = `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`; };
    sign = document.createElement('div');
    sign.className = 'watching'; sign.setAttribute('role', 'alert');
    sign.innerHTML = '<i></i><b>Joybot is watching your keys</b><span></span><button type="button">Stop</button>';
    sign.lastChild.addEventListener('click', () => portal.cmd('keys_watch_stop', { to: m.to }).catch(e => { sign.children[1].textContent = e.message; }));
    document.body.append(sign);
    tick(); signT = setInterval(tick, 1000);
  });
  portal.on('app_release', () => { if (on) { room_.rest(); letGo(); awake(false); } });
  portal.on('app_resume', () => { if (on) awake(true); });
  bar_.addEventListener('click', e => {
    const b = e.target.closest('[data-l]'), what = b && b.dataset.l;
    if (what === 'fix') window.PortalLive.left('fix');
    if (what === 'screen' && on) { letGo(); portal.cmd('app_screen', { to: on.id, name: on.name, from: from(on.id) || undefined }).catch(x => problem(x.message)); }
    if (what === 'play' && on && on.id) {
      const now = !!(heard && heard.playing);
      paused = now;
      heard = Object.assign({}, heard, { playing: !now });       // at once; the computer says so a moment later
      plays();
      portal.cmd('media', { to: on.id, do: 'play' }).catch(x => problem(x.message));
    }
    if (what === 'type' && on) { letGo(); portal.cmd('app_type', { to: on.id, name: on.name }).catch(x => problem(x.message)); }
  });

  window.PortalLive = { hits: () => hits, tab: () => shown_ && V.open > .5 ? V.rt : -1, from, middle: () => on && seen.devices.length ? middle() : null, open, hide, close, up, update, usable, shown: () => shown_, left: () => {} };
})();
