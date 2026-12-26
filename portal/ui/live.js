// The Trackpad and Sound screens, for real: the mixer's own "steer" and "room" screens, in the owner's look, with
// their parts joined to the chosen computer. Only computers marked as his own are offered, and the other side
// refuses anyone it does not count as its own. With no computer chosen the mixer is as it was.
(function () {
  'use strict';
  if (!window.__portalNative || !window.PortalControl || typeof SC === 'undefined') return;
  const portal = window.portal, SCROLL = 5;
  let on = null;          // { id, name } of the computer being controlled
  let list = [];          // the computers that can be
  let volume = null, asking = false, wanted = null;
  const sender = PortalControl.Sender(
    ev => portal.cmd('input', { to: on.id, ev: [ev] }),
    f => requestAnimationFrame(f), (f, ms) => setTimeout(f, ms),
    e => problem(e.message));
  const fingers = PortalControl.Trackpad(sender);

  const bar_ = document.createElement('div');
  bar_.id = 'livebar';
  bar_.innerHTML = '<button type="button" data-l="leave">‹ Devices</button><p role="status"></p><button type="button" data-l="type">Type</button>';
  document.body.appendChild(bar_);
  const banner = bar_.querySelector('p');
  const problem = t => { banner.textContent = t; bar_.classList.add('bad'); };
  const calm = () => { banner.textContent = 'Controlling ' + on.name; bar_.classList.remove('bad'); };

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
    tabs_.up = () => { if (V.tab === 0) screen('room'); };
    return L;
  };

  // ---------- the Sound drawer
  let hits = {};
  const speak = (action) => {
    const args = { to: on.id };
    if (action) args.do = action;
    return portal.cmd('media', args).then(learn, e => problem(e.message));
  };
  const learn = d => { if (d && d.volume != null && wanted == null) volume = d.volume / 100; touch(); };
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

  const drawer = drawerIn;
  drawerIn = function (c, i, x, y, w, h, hot) {
    if (!on) return drawer(c, i, x, y, w, h, hot);
    hits = {};
    c.save();
    c.beginPath();
    c.rect(x, y, w, h);
    c.clip();
    const X = x + 12, W1_ = w - 24;
    if (i !== 0) {
      T(c, 'Not built yet', x + w / 2, y + h / 2, 14, FAINT, 'center');
    } else if (h > 70) {
      const s = Math.min(56, Math.max(36, (h - 90)), (W1_ - 24) / 4), by = y + (h > 150 ? 44 : 8);
      if (h > 150) {
        T(c, 'Sound on ' + on.name, X, y + 22, 16, '#fff', 'left', 1, W1_);
      }
      [['prev', 'undo'], ['play', 'play'], ['next', 'redo'], ['mute', null]].forEach(([name, ic], j) => {
        const bx = X + j * (W1_ - s) / 3;
        btn(c, S.shape, S.finish, bx, by, s, s, ic ? { ic, s: s * .5 } : { t: 'Mute' });
        hits[name] = [bx, by, s, s];
      });
      const vy = Math.min(y + h - 18, by + s + 30);
      if (vy - (by + s) > 12) {
        bar(c, S.bars, (t, n) => [X + t * W1_, vy + n], W1_, 20, volume == null ? .3 : volume, hot);
        hits.vol = [X, vy - 18, W1_, 36];
        if (volume == null && h > 190) T(c, 'Drag to set the computer’s volume', X, vy - 20, 12.5, FAINT, 'left', 0, W1_);
      }
    }
    c.restore();
  };

  const room = SC.room;
  SC.room = (W, H) => {
    const L = room(W, H);
    if (!on) return L;
    wire_(L);
    L.html = head(on.name, 'You are controlling this computer');
    const drw = part(L, 'drw');
    let what = null, x0 = 0, v0 = 0;
    const inside = (q, x, y) => q && x >= q[0] && x <= q[0] + q[2] && y >= q[1] && y <= q[1] + q[3];
    drw.down = (x, y) => {
      what = V.rt === 0 ? Object.keys(hits).find(k => inside(hits[k], x, y)) : null;
      x0 = x;
      v0 = volume == null ? .3 : volume;
    };
    drw.move = x => { if (what === 'vol' && Math.abs(x - x0) > 3) setVolume(v0 + (x - x0) / hits.vol[2]); };
    drw.up = (x, y) => { if (what && what !== 'vol' && inside(hits[what], x, y)) speak(what); what = null; };
    return L;
  };

  // ---------- in and out
  function fill() {
    DEV.length = 0;
    for (const d of list) DEV.push({ n: d.name, s: 'You are controlling this computer', a: 1.5, f: 'dusk', c: '#ff4fa0', k: 5 });
    V.dev = V.ci = Math.max(0, list.findIndex(d => d.id === on.id));
  }

  function screen(key) {
    letGo();
    scr = key;
    if (key === 'room') { V.rt = V.rtE = 0; V.open = 1; }
    V.tab = V.tabE = key === 'room' ? 0 : 1;
    calc();
    stopDemo();
    ptr.clear();
    relay();
    if (key === 'room') speak();
  }

  function choose(d, key) {
    letGo();
    on = { id: d.id, name: d.name };
    volume = wanted = null;
    fill();
    calm();
    screen(key);
  }

  const usable = devices => (devices || []).filter(d => d.kind === 'computer' && d.mine && d.state === 'online');

  function open(devices, id, key) {
    list = usable(devices);
    const d = list.find(x => x.id === id) || list[0];
    if (!d) return false;
    document.body.classList.add('live', 'full');
    document.body.classList.remove('home');
    choose(d, key || 'steer');
    portal.cmd('app_live', { on: true }).catch(() => {});
    requestAnimationFrame(() => { size(); relay(); });
    return true;
  }

  function close() {
    if (!on) return false;
    letGo();
    on = null;
    document.body.classList.remove('live', 'full');
    document.body.classList.add('home');
    portal.cmd('app_live', { on: false }).catch(() => {});
    return true;
  }

  // A call, a locked screen, another app in front.
  document.addEventListener('pointercancel', () => fingers.cancel(), true);
  document.addEventListener('visibilitychange', () => { if (on && document.hidden) letGo(); });
  portal.on('app_release', () => { if (on) letGo(); });
  portal.on('devices', devices => {
    if (!on) return;
    list = usable(devices);
    if (list.some(d => d.id === on.id)) { fill(); calm(); }
    else {
      fingers.reset();
      sender.drop();       // the computer lets go by itself when the link ends
      problem('Lost ' + on.name + '. Nothing is being sent.');
    }
  });

  bar_.addEventListener('click', e => {
    const what = e.target.dataset.l;
    if (what === 'leave') { close(); window.PortalLive.left(); }
    if (what === 'type' && on) { letGo(); portal.cmd('app_type', { to: on.id, name: on.name }).catch(x => problem(x.message)); }
  });

  window.PortalLive = { open, close, usable, left: () => {} };
})();
