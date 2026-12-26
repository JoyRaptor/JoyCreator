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
  let sel = '', forgetting = false, scroll = 0;   // the device opened in the Computers drawer, and how far its list is pulled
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

  const bar_ = document.createElement('div');
  bar_.id = 'livebar';
  bar_.innerHTML = '<p role="status"></p><button type="button" data-l="fix"></button><button type="button" data-l="screen">Screen</button><button type="button" data-l="type">Type</button>';
  document.body.appendChild(bar_);
  const banner = bar_.querySelector('p');
  const problem = t => { banner.textContent = t; bar_.classList.add('bad'); bar_.classList.remove('empty'); };
  // One short line. A problem comes with one button.
  const calm = () => {
    const trouble = seen.problem || seen.message;
    banner.textContent = trouble || (on.id ? 'Controlling ' + on.name : '');
    bar_.classList.toggle('bad', !!trouble);
    bar_.classList.toggle('none', !on.id);
    bar_.classList.toggle('empty', !trouble && !on.id);
    bar_.querySelector('[data-l="fix"]').textContent = seen.problem ? (seen.lost ? 'Start again' : 'Try again') : seen.message ? 'OK' : '';
  };
  // Something that happened, for a moment, where it can be read.
  let toldT = 0;
  const tell = t => {
    banner.textContent = t;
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

  const steer = SC.steer;
  SC.steer = (W, H) => {
    if (on && short(W, H)) return sideways(W, H, false);
    const L = steer(W, H);
    if (!on) return L;
    wire_(L);
    const scr_ = part(L, 'scr'), grab = scr_.down, drag = scr_.move;
    let last = 0;
    scr_.down = (x, y) => { last = y; grab(x, y); };
    scr_.move = (x, y) => { sender.scroll(0, Math.round((y - last) * SCROLL)); last = y; drag(x, y); };
    const car = part(L, 'car');
    car.down = function (x) { this.x = x; };
    car.move = () => {};
    car.up = function (x) {
      if (list.length < 2) return;
      const step = x - this.x > 30 || (Math.abs(x - this.x) <= 30 && x < W * .3) ? -1 : 1;
      choose(list[(V.dev + step + list.length) % list.length], 'steer');
    };
    const tabs_ = part(L, 'tabs');
    tabs_.up = () => { screen('room', V.tab); };
    return L;
  };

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
    if (d && 'position' in d) { heard = d; heardAt = Date.now(); }
    touch();
  };
  portal.on('media', d => { if (on && d.to === on.id) learn(d); });
  // The position counts on by itself while something plays and the drawer is open.
  setInterval(() => { if (on && scr === 'room' && !document.hidden && heard && heard.playing && heard.length > 0) touch(); }, 1000);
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

  // ---------- the Computers drawer: every device, its state, and the way to all that can be done with it
  const dotOf = { online: '#4ff0d0', asleep: '#8f8ab0', offline: '#55516b' };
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
  // A row of the drawer: a picture or not, a name in the device's colour, what is known, and a dot.
  function line(c, X, top, wide_, title, sub, o) {
    btn(c, S.shape, S.finish, X, top, wide_, 48);
    let left = X + 14;
    if (o.picture) {   // its wallpaper; dimmed while it is away; a plain drawn one when none was ever seen
      c.save();
      if (o.away) c.globalAlpha = .4;
      if (o.img && o.img.naturalWidth) fitPic(c, o.img, X + 6, top + 5, 30, 38, 5);
      else {
        const g = c.createLinearGradient(X + 6, top + 5, X + 36, top + 43);
        g.addColorStop(0, '#3a3266');
        g.addColorStop(1, '#141026');
        c.fillStyle = g;
        c.beginPath();
        c.roundRect(X + 6, top + 5, 30, 38, 5);
        c.fill();
        icon(c, 'laptop', X + 21, top + 24, 18, '#cfcbe4');
      }
      c.restore();
      left = X + 44;
    }
    const room_ = wide_ - (left - X) - (o.word ? 80 : 34);
    T(c, title, left, top + 17, 15, o.color ? inColour(c, o.color, left, top, room_) : '#fff', 'left', 1, room_);
    T(c, sub, left, top + 34, 12, FAINT, 'left', 0, room_);
    if (o.dot) { c.beginPath(); c.arc(X + wide_ - 18, top + 24, 5, 0, TAU); c.fillStyle = o.dot; c.fill(); }
    if (o.word) T(c, o.word, X + wide_ - 16, top + 24, 14, '#fff', 'right', 1);
  }

  // Everything that can be done with one device, where it was tapped.
  function oneDevice(c, x, y, w, h, d) {
    const X = x + 10, W1_ = w - 20, third = (W1_ - 16) / 3;
    chip(c, '‹', X, y + 6, 48, 48, () => { sel = ''; forgetting = false; touch(); }, 'back');
    line(c, X + 56, y + 6, W1_ - 56, d.name, PortalHome.where(d), { color: d.color, picture: 1, away: d.state !== 'online', img: picture(d.id), dot: dotOf[d.state] || dotOf.offline });
    let acts_ = PortalHome.actions(d);
    if (forgetting) {
      note(c, 'Forget ' + d.name + '? You would have to pair it again.', x, y + 56, w, 56);
      acts_ = [['keep', 'Keep'], ['forgetyes', 'Yes, forget']];
    }
    const cols = forgetting ? 2 : 3, width = forgetting ? (W1_ - 8) / 2 : third;
    acts_.forEach(([act, label], i) => {
      const top = y + (forgetting ? 116 : 62) + Math.floor(i / cols) * 54;
      if (top + 46 > y + h) return;
      chip(c, label, X + (i % cols) * (width + 8), top, width, 46, () => deviceAct(act, d), act);
    });
  }

  function deviceAct(act, d) {
    if (act === 'forget' || act === 'keep') { forgetting = act === 'forget'; touch(); return; }
    if (act === 'forgetyes') { forgetting = false; sel = ''; touch(); }
    if (act === 'control') { choose(d, 'steer'); return; }
    if (act === 'sound') { choose(d, 'room', 0); return; }
    window.PortalLive.left(act, d.id);
  }

  function computers(c, x, y, w, h) {
    const d = seen.devices.find(x_ => x_.id === sel);
    if (d) return oneDevice(c, x, y, w, h, d);
    sel = '';
    const X = x + 10, W1_ = w - 20, foot = 54, view = h - foot - 6;
    const jobs = seen.jobs.slice().reverse().slice(0, 8);
    const tall = (seen.devices.length + jobs.length) * 54;
    scroll = Math.max(0, Math.min(scroll, tall - view));
    c.save();
    c.beginPath();
    c.rect(x, y, w, view + 4);
    c.clip();
    let top = y + 6 - scroll;
    const put = (name, act, title, sub, o) => {
      if (top + 48 > y && top < y + view) {
        line(c, X, top, W1_, title, sub, o);
        const from = Math.max(top, y), to = Math.min(top + 48, y + view + 6);
        if (act && to - from > 20) tap(name, X, from, W1_, to - from, act);
      }
      top += 54;
    };
    seen.devices.forEach((q, i) => put('dev' + i, () => {
      sel = q.id;
      forgetting = false;
      if (list.some(p => p.id === q.id) && on.id !== q.id) choose(q, 'room', 1); else touch();
    }, q.name, PortalHome.where(q) + (q.mine ? '' : ' · not marked yours'), { dot: dotOf[q.state] || dotOf.offline, picture: 1, away: q.state !== 'online', img: picture(q.id), color: q.color }));
    jobs.forEach((j, i) => {
      const moving = j.state === 'moving' || j.state === 'waiting';
      put('job' + i, moving ? () => window.PortalLive.left('cancel', j.job) : null, j.name, PortalHome.jobWords(j), moving ? { word: 'Cancel' } : {});
    });
    c.restore();
    if (!seen.devices.length) note(c, 'No devices yet. Add your computer or another phone.', x, y, w, view);
    chip(c, 'Add a device', X, y + h - 54, W1_, 48, () => page('add'), 'add');
  }

  const ask = name => { letGo(); portal.cmd(name, { to: on.id, name: on.name }).catch(x => problem(x.message)); };
  function controls(c, x, y, w, h) {
    if (!on.id) return note(c, none, x, y, w, h);
    const X = x + 10, W1_ = w - 20, half = (W1_ - 8) / 2;
    [['Trackpad', () => screen('steer')], ['See screen', () => ask('app_screen')],
      ['Custom pad', () => { screen('xpad'); follow(true); }], ['Orbit pad', () => screen('orbit')],
      ['Type', () => ask('app_type')]].forEach(([label, act], i) => {
      const top = y + 8 + Math.floor(i / 2) * 58;
      if (top + 48 <= y + h) chip(c, label, X + (i % 2) * (half + 8), top, half, 48, act);
    });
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
    [['prev', 'prev'], ['play', 'playpause'], ['next', 'next'], ['mute', null]].forEach(([name, ic], j) => {
      const bx = X + j * (W1_ - s) / 3;
      btn(c, S.shape, S.finish, bx, by, s, s, ic ? { ic, s: s * .46 } : { t: 'Mute' });
      tap(name, bx, by, s, s, () => speak(name));
    });
    const vy = Math.min(y + h - 24, by + s + 46);
    if (vy - (by + s) > 20) {
      T(c, volume == null ? 'Volume: drag to set it' : 'Volume ' + Math.round(volume * 100), X, vy - 18, 12.5, FAINT, 'left', 0, W1_);
      bar(c, S.bars, (t, n) => [X + t * W1_, vy + n], W1_, 20, volume == null ? 0 : volume, hot);
      hits.vol = [X, vy - 24, W1_, 48];
    }
  }

  function files(c, x, y, w, h) {
    const X = x + 10, W1_ = w - 20, list = data.fresh, rows = Math.max(0, Math.floor((h - 62) / 54));
    if (!on.id) return note(c, none, x, y, w, h);
    if (data.error) note(c, data.error, x, y, w, h - 56);
    else if (!list) note(c, data.slow ? 'No answer from ' + on.name + ' yet' : 'Asking ' + on.name + '…', x, y, w, h - 56);
    else if (!list.length) note(c, 'Nothing new in the folders ' + on.name + ' shares', x, y, w, h - 56);
    else list.slice(0, rows).forEach((it, j) => {
      const top = y + 6 + j * 54;
      btn(c, S.shape, S.finish, X, top, W1_, 48);
      icon(c, 'file', X + 22, top + 24, 20, '#fff');
      T(c, it.name, X + 42, top + 16, 14, '#fff', 'left', 1, W1_ - 100);
      T(c, real.size(it.size || 0) + ' · ' + real.ago(it.at, Date.now()), X + 42, top + 33, 12, FAINT, 'left', 0, W1_ - 100);
      T(c, 'Get', X + W1_ - 16, top + 24, 14, '#fff', 'right', 1);
      tap('get' + j, X, top, W1_, 48, () => { tell('Getting ' + it.name); real.get(it.path); });
    });
    if (h > 56) {
      const half = (W1_ - 8) / 2;
      chip(c, 'Just now', X, y + h - 54, half, 48, () => page('fresh'), 'fresh');
      chip(c, 'All folders', X + half + 8, y + h - 54, half, 48, () => page('files'), 'all');
    }
  }

  function two(c, text, width) {
    c.font = SMALL[small](14);
    const lines = [];
    let line = '';
    for (const word of String(text).slice(0, 200).split(/\s+/).filter(Boolean)) {
      const next = line ? line + ' ' + word : word;
      if (c.measureText(next).width <= width || !line) line = next;
      else { lines.push(line); line = word; }
      if (lines.length > 1) break;
    }
    lines.push(line);
    return lines.slice(0, 2);
  }
  function clips(c, x, y, w, h) {
    const X = x + 10, W1_ = w - 20, list = data.clips, head_ = h > 190 ? 22 : 0, rows = Math.max(0, Math.floor((h - 62 - head_) / 54));
    if (head_) T(c, on.id ? 'Tap a clip to put it on ' + on.name : 'Tap a clip to copy it here', X, y + 16, 12.5, FAINT, 'left', 0, W1_);
    if (!list) note(c, 'Reading the clips…', x, y, w, h - 56);
    else if (!list.length) note(c, 'No clips yet', x, y, w, h - 56);
    else real.ordered(list).slice(0, rows).forEach((q, j) => {
      const top = y + 6 + head_ + j * 54, img = q.kind === 'picture' && real.picture(q.id);
      btn(c, S.shape, S.finish, X, top, W1_, 48);
      let left = X + 14;
      if (img) { fitPic(c, img, X + 6, top + 5, 38, 38, 5); left = X + 52; }
      const wide = W1_ - (left - X) - 20, lines = two(c, real.title(q), wide);
      const paint = inColour(c, q.color, left, top, wide);
      lines.forEach((t, k) => T(c, t, left, top + (lines.length > 1 ? 16 + k * 17 : 24), 14, paint, 'left', 0, wide));
      if (q.kind !== 'files') tap('clip' + j, X, top, W1_, 48, () => real.useClip(q.id, on.id).then(tell));
    });
    if (h > 56) {
      const half = (W1_ - 8) / 2;
      chip(c, 'Add my copy', X, y + h - 54, half, 48, () => real.sendClip().then(() => tell(data.said)), 'sendclip');
      chip(c, 'Open Omniclip', X + half + 8, y + h - 54, half, 48, () => page('omni'), 'omni');
    }
  }

  drawerIn = function (c, i, x, y, w, h, hot) {
    if (!on) return drawer(c, i, x, y, w, h, hot);
    hits = {};
    acts = {};
    c.save();
    c.beginPath();
    c.rect(x, y, w, h);
    c.clip();
    if (i === 5) note(c, 'Agents are not built yet', x, y, w, h);
    else [sound, computers, files, clips, controls][i](c, x, y, w, h, hot);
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
      tell(j.state === 'done' ? j.name + ' is in Downloads, in Joy Portal'
        : j.state === 'failed' ? j.name + ' stopped'
          : 'Getting ' + j.name + (j.total > 0 ? ', ' + Math.floor(j.done / j.total * 100) + '%' : ''));
    });
  }

  // What a finger does in an open drawer. `open` says which drawer is showing, or -1.
  function fingerDrawer(drw) {
    let what = null, x0 = 0, y0 = 0, v0 = 0, from = 0, pulled = false;
    const inside = (q, x, y) => q && x >= q[0] && x <= q[0] + q[2] && y >= q[1] && y <= q[1] + q[3];
    drw.down = (x, y) => {
      what = Object.keys(hits).find(k => inside(hits[k], x, y)) || null;
      x0 = x;
      y0 = y;
      from = scroll;
      pulled = false;
      v0 = volume == null ? 0 : volume;
    };
    drw.move = (x, y) => {
      if (what === 'vol' && Math.abs(x - x0) > 3) setVolume(v0 + (x - x0) / hits.vol[2]);
      if (V.rt === 1 && !sel && (pulled || Math.abs(y - y0) > 8)) { pulled = true; scroll = from + y0 - y; touch(); }
    };
    drw.up = (x, y) => { if (!pulled && what && what !== 'vol' && hits[what] && inside(hits[what], x, y)) acts[what](); what = null; };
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

  // A phone on its side is too short to stack the mixer's parts: the touchpad and its buttons stand to the right,
  // and on the Sound, Files and Omniclip screens the tabs and drawer stand to the left.
  const short = (W, H) => H < 440 && W > H * 1.3;
  function sideways(W, H, drawers) {
    const top = 62, bh = 50, x = drawers ? Math.round(W * .48) : 14, w = W - x - 14, py = drawers ? 8 : top;
    const by = H - bh - 8, ph = by - 8 - py, dw = x - 24, dy = top + 56, dh = H - dy - 8;
    const sx = drawers ? [x, w * .5, w] : [x, w, w];
    const L = {
      // The name keeps to its own corner, clear of the touchpad and the Drawers button.
      html: `<div style="position:absolute;left:0;top:0;height:${top}px;width:${drawers ? x - 4 : W - 194}px">${head(on.name, subtitle_())}</div>`,
      parts: [box('pad', 'pad', x, py, w - 40, ph),
        box('scr', 'bars', x + w - 30, py, 30, ph, {}, 4),
        box('bl', 'shape', x, by, w * .39, bh), box('bm', 'shape', x + w * .41, by, w * .18, bh),
        box('br', 'shape', x + w * .61, by, w * .39, bh)],
      draw(c) {
        const p = this.parts[0].p || [];
        pad(c, S.pad, x, py, w - 40, ph, h('pad'), ...p);
        if (!h('pad')) T(c, 'Touchpad', x + (w - 40) / 2, py + ph / 2, 13.5, W1(.42), 'center');
        bar(c, S.bars, (t, n) => [x + w - 15 + n, py + 4 + (ph - 8) * t], ph - 8, 20, .5, h('scr'));
        [['bl', 0, .39, 'Left'], ['bm', .41, .18, ''], ['br', .61, .39, 'Right']].forEach(([id, a, b, t]) =>
          as(id, () => btn(c, S.shape, S.finish, x + w * a, by, w * b, bh, { t, hot: h(id) })));
        wheel(c, x + w * .5, by, bh);
        if (drawers) {
          tabs(c, S.tabs, 8, top, dw, 52, V.rt, { bare: 1 });
          drawerIn(c, V.rt, 8, dy, dw, dh, h('drw'));
        }
      }
    };
    wire_(L);
    let last = 0;
    const scr_ = part(L, 'scr');
    scr_.down = (x_, y) => { last = y; };
    scr_.move = (x_, y) => { sender.scroll(0, Math.round((y - last) * SCROLL)); last = y; };
    if (drawers) {
      const tabs_ = box('tabs', 'tabs', 8, top, dw, 52, {
        down(x_) { V.rt = V.tab = Math.max(0, Math.min(TABS - 1, Math.floor((x_ - 8) / dw * TABS))); }
      });
      const drw = box('drw', 'nest', 8, dy, dw, dh);
      fingerDrawer(drw);
      L.parts.push(tabs_, drw);
      asks(L, () => V.rt);
    } else {
      L.parts.push(box('tabs', 'tabs', W - 190, 8, 110, 48, { t: 1, up() { screen('room', V.rt); } }));
      const draw = L.draw;
      L.draw = function (c) {
        draw.call(this, c);
        btn(c, S.shape, S.finish, W - 190, 8, 110, 48, { t: 'Drawers' });
      };
    }
    return L;
  }

  const subtitle_ = () => PortalHome.subtitle(seen.devices, on.id);

  const room = SC.room;
  SC.room = (W, H) => {
    if (on && short(W, H)) return sideways(W, H, true);
    const L = room(W, H);
    if (!on) return L;
    wire_(L);
    L.html = head(on.name, subtitle_());
    fingerDrawer(part(L, 'drw'));
    asks(L, () => V.open ? V.rt : -1);
    return L;
  };

  // ---------- the custom pad and the orbit pad: the same parts, now pressing keys on the computer
  const Pads = window.PortalPads;
  const out = { key: sender.key, scroll: sender.scroll, move: sender.move, button: sender.button };
  const timers = new Set();
  function quiet() {
    timers.forEach(clearInterval);
    timers.clear();
  }
  const subtitle = (L, text) => {
    L.html = L.html.replace(/(<p class="su" id="su">)[^<]*/, (m, open_) => open_ + text.replace(/[&<>]/g, ' '));
  };
  // Puts "after" behind what a part already does, and only for a real finger (the design's demo has none).
  function joined(part_, begin, change, end) {
    if (!part_) return;
    const down = part_.down, move = part_.move, up = part_.up;
    let real_ = false;
    part_.down = function (x, y, e) {
      real_ = !!e;
      if (real_ && begin) begin(x, y);
      if (down) down.call(this, x, y, e);
      if (real_ && change) change(x, y);
    };
    part_.move = function (x, y, e) {
      if (move) move.call(this, x, y, e);
      if (real_ && change) change(x, y);
    };
    part_.up = function (x, y, e) {
      if (up) up.call(this, x, y, e);
      if (real_ && end) end(x, y);
      real_ = false;
    };
  }

  function hookPad(part_, b) {
    const spec = Pads.find(V.preset, b.l);
    if (!spec) {
      joined(part_, () => tell(b.t === 'sw' ? 'The colours do not send anything yet' : b.l + ' does not send anything yet'));
      return;
    }
    if (Array.isArray(spec)) {
      joined(part_, () => Pads.chord(out, spec, true), null, () => Pads.chord(out, spec, false));
    } else if (spec.steps) {
      // A dial turns for ever (its angle), a bar has two ends (its value).
      const value = () => b.t === 'dial' ? b.a / 5 : b.v, turn = Pads.steps(out, spec.per, spec.steps);
      let was = 0;
      joined(part_, () => { was = value(); }, () => { turn(value() - was); was = value(); });
    } else if (spec.wheel) {
      let was = 0, rest = 0;
      joined(part_, () => { was = b.v; }, () => {
        rest += (b.v - was) * spec.wheel;
        was = b.v;
        const n = Math.round(rest);
        rest -= n;
        sender.scroll(n, 0);
      });
    } else if (spec.hold) {
      const hold = Pads.holder(out);
      joined(part_, null, () => hold(b.v > .15 ? [spec.hold] : []), () => { b.v = 0; hold([]); });
    } else if (spec.keys) {
      const hold = Pads.holder(out);
      joined(part_, null, () => hold(Pads.stick(b.dx, b.dy, spec.keys)), () => hold([]));
    } else if (spec.pointer) {
      let timer = 0;
      joined(part_, () => {
        timer = setInterval(() => sender.move(b.dx * spec.pointer, b.dy * spec.pointer), 30);
        timers.add(timer);
      }, null, () => { clearInterval(timer); timers.delete(timer); });
    }
  }

  const xpad = SC.xpad;
  SC.xpad = (W, H) => {
    const L = xpad(W, H);
    if (!on) return L;
    quiet();
    for (const name of Object.keys(PADS)) {
      joined(part(L, 'p' + name), () => sender.release(), null,
        () => { try { localStorage.setItem('portalPreset', name); } catch (e) { /* kept for this run */ } });
    }
    if (V.edit) return L;                        // arranging sends nothing
    subtitle(L, 'Keys go to ' + on.name);
    PADS[V.preset].forEach((b, i) => hookPad(part(L, 'k' + i), b));
    return L;
  };

  const orbit = SC.orbit;
  SC.orbit = (W, H) => {
    const L = orbit(W, H);
    if (!on) return L;
    quiet();
    subtitle(L, 'ZBrush keys, sent to ' + on.name);
    // A drag turns the model: the right button, held while the finger moves.
    const turning = (part_, moved) => {
      let held = false, at = null;
      joined(part_, (x, y) => { at = moved.from(x, y); }, (x, y) => {
        const [dx, dy, next] = moved.by(at, x, y);
        at = next;
        if (!dx && !dy) return;
        if (!held) { sender.button('right', true); held = true; }
        sender.move(dx, dy);
      }, () => { if (held) sender.button('right', false); held = false; });
    };
    turning(part(L, 'ball'), { from: (x, y) => [x, y], by: (a, x, y) => [(x - a[0]) * 2, (y - a[1]) * 2, [x, y]] });
    const spin = () => V.yaw, around = { from: spin, by: a => [Math.atan2(Math.sin(V.yaw - a), Math.cos(V.yaw - a)) * 180, 0, V.yaw] };
    turning(part(L, 'ring'), around);
    turning(part(L, 'w-turn'), around);
    for (const id of ['arcL', 'w-size']) {
      const turn = Pads.steps(out, 1 / 12, ['leftbracket', 'rightbracket']);
      let was = 0;
      joined(part(L, id), () => { was = V.size; }, () => { turn(V.size - was); was = V.size; });
    }
    const history = Pads.steps(out, 1, [['ctrl', 'z'], ['ctrl', 'shift', 'z']]);
    let step = 0;
    joined(part(L, 'arcR'), () => { step = V.vi; }, () => { history(V.vi - step); step = V.vi; });
    for (const id in Pads.CORNER) joined(part(L, id), null, null, () => Pads.tap(out, Pads.CORNER[id]));
    return L;
  };

  // ---------- the pads follow the program in front, never under a finger
  const fronts = {};
  let followT = 0;
  function follow(now) {
    clearTimeout(followT);
    const front = on && fronts[on.id];
    if (!front || (!now && scr !== 'xpad' && scr !== 'orbit')) return;
    const layout = Pads.layoutFor(front.app, front.title);
    if (!layout) return;
    if (ptr.size || V.edit) { followT = setTimeout(follow, 500); return; }
    if (layout === 'orbit') { if (scr !== 'orbit') screen('orbit'); return; }
    if (V.preset === layout && scr === 'xpad') return;
    V.preset = layout;
    if (scr === 'xpad') { sender.release(); relay(); } else screen('xpad');
  }
  portal.on('focus', d => {
    const was = fronts[d.id];
    fronts[d.id] = { app: d.app, title: d.title };
    if (on && d.id === on.id && (!was || was.app !== d.app)) follow();
  });
  try {
    const kept = localStorage.getItem('portalPreset');
    if (PADS[kept]) V.preset = kept;
  } catch (e) { /* the first layout */ }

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
      DEV.push({ n: d.name, s: subtitle_(), a: .9, f: 'dusk', u: seen.walls[d.id], c: '#b14dff', k: 5 });
    }
    V.dev = V.ci = Math.max(0, list.findIndex(d => d.id === on.id));
  }

  function screen(key, drawerNo) {
    letGo();
    quiet();
    // The orbit pad's undo arc starts in the middle, so that there is room both ways.
    if (key === 'orbit') { while (V.views.length < 12) V.views.push({ yaw: V.yaw, pitch: V.pitch }); V.vi = 6; }
    scr = key;
    if (key === 'room') { V.rt = V.rtE = drawerNo == null ? last : drawerNo; V.open = V.openE = 1; }
    V.tab = V.tabE = key === 'room' ? 0 : 1;
    calc();
    stopDemo();
    ptr.clear();
    relay();
    calm();
    if (key === 'room' && V.rt === 0 && on.id) speak();
  }

  function choose(d, key, drawerNo) {
    letGo();
    on = d && d.id ? { id: d.id, name: d.name } : NONE;
    window.portalLive = !!on.id;
    volume = wanted = null;
    heard = null;
    if (on.id) try { localStorage.setItem('portalPc', on.id); } catch (e) { /* kept for this run */ }
    fill();
    screen(key, drawerNo);
    if (key === 'xpad' || key === 'orbit') follow(true);
    portal.cmd('app_live', { on: !!on.id }).catch(() => {});
  }

  const usable = devices => (devices || []).filter(d => d.kind === 'computer' && d.mine && d.state === 'online');
  const preferred = () => {
    let kept = '';
    try { kept = localStorage.getItem('portalPc') || ''; } catch (e) { /* the first */ }
    return list.find(d => on && d.id === on.id) || list.find(d => d.id === kept) || list[0] || NONE;
  };

  // The room. With an id that computer is chosen; `key` picks the screen, `drawerNo` the drawer that is open.
  function open(id, key, drawerNo) {
    list = usable(seen.devices);
    const d = list.find(x => x.id === id) || preferred();
    document.body.classList.add('live', 'full');
    document.body.classList.remove('home');
    shown_ = true;
    choose(d, d.id ? key || 'room' : 'room', drawerNo);
    requestAnimationFrame(() => { size(); relay(); });
  }

  // A page takes the room's place; nothing stays held on the computer.
  function hide() {
    if (on) { letGo(); quiet(); if (shown_ && scr === 'room') last = V.rt; }
    shown_ = false;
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

  // What the engine knows now.
  function update(more) {
    Object.assign(seen, more);
    if (!on) return;
    list = usable(seen.devices);
    const next = preferred();
    if (next.id !== on.id) {
      const lost = on.id && !list.some(d => d.id === on.id) ? on.name : '';
      if (!shown_) { on = next; return; }
      if (on.id) { fingers.reset(); sender.drop(); }   // the computer lets go by itself when the link ends
      const room_ = scr === 'room' || !next.id;
      choose(next, room_ ? 'room' : scr, scr === 'room' ? V.rt : last);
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

  // One level up: from a pad or the trackpad to the room. False at the top.
  function up() {
    if (shown_ && scr === 'room' && sel) { sel = ''; forgetting = false; touch(); return true; }
    if (!shown_ || scr === 'room') return false;
    screen('room', 1);
    return true;
  }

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
    if (was === 'orb') window.PortalLive.left('joybot'); else up();
  }, true);

  // A call, a locked screen, another app in front.
  document.addEventListener('pointercancel', () => fingers.cancel(), true);
  document.addEventListener('visibilitychange', () => { if (on && document.hidden) letGo(); });
  portal.on('app_release', () => { if (on) { quiet(); letGo(); } });
  bar_.addEventListener('click', e => {
    const what = e.target.dataset.l;
    if (what === 'fix') window.PortalLive.left('fix');
    if (what === 'screen' && on) { letGo(); portal.cmd('app_screen', { to: on.id, name: on.name }).catch(x => problem(x.message)); }
    if (what === 'type' && on) { letGo(); portal.cmd('app_type', { to: on.id, name: on.name }).catch(x => problem(x.message)); }
  });

  window.PortalLive = { open, hide, close, up, update, usable, shown: () => shown_, left: () => {} };
})();
