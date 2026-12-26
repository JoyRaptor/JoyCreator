// The Trackpad and Sound screens, for real: the mixer's own "steer" and "room" screens, in the owner's look, with
// their parts joined to the chosen computer. Only computers marked as his own are offered, and the other side
// refuses anyone it does not count as its own. With no computer chosen the mixer is as it was.
(function () {
  'use strict';
  if (!window.__portalNative || !window.PortalControl || typeof SC === 'undefined') return;
  const portal = window.portal, SCROLL = 5;
  let on = null;          // { id, name } of the computer being controlled
  let list = [];          // the computers that can be
  let volume = null, asking = false, wanted = null, heard = null, heardAt = 0;
  const real = window.PortalReal, data = real && real.data;
  let clickedAt = 0;
  const sender = PortalControl.Sender(
    ev => {
      if (ev.t === 'button' && ev.down && ev.b === 'left') clickedAt = Date.now();
      return portal.cmd('input', { to: on.id, ev: [ev] });
    },
    f => requestAnimationFrame(f), (f, ms) => setTimeout(f, ms),
    e => problem(e.message));
  const fingers = PortalControl.Trackpad(sender);

  const bar_ = document.createElement('div');
  bar_.id = 'livebar';
  bar_.innerHTML = '<button type="button" data-l="leave">‹ Devices</button><p role="status"></p><button type="button" data-l="screen">Screen</button><button type="button" data-l="type">Type</button>';
  document.body.appendChild(bar_);
  const banner = bar_.querySelector('p');
  const problem = t => { banner.textContent = t; bar_.classList.add('bad'); };
  const calm = () => { banner.textContent = 'Controlling ' + on.name; bar_.classList.remove('bad'); };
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

  function sound(c, x, y, w, h, hot) {
    const X = x + 12, W1_ = w - 24;
    if (h <= 56) return;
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
    if (h > 56) chip(c, 'All folders', X, y + h - 54, W1_, 48, () => leave('files'), 'all');
  }

  function clips(c, x, y, w, h) {
    const X = x + 10, W1_ = w - 20, list = data.clips, head_ = h > 190 ? 22 : 0, rows = Math.max(0, Math.floor((h - 62 - head_) / 54));
    if (head_) T(c, 'Tap a clip to put it on ' + on.name, X, y + 16, 12.5, FAINT, 'left', 0, W1_);
    if (!list) note(c, 'Reading the clips…', x, y, w, h - 56);
    else if (!list.length) note(c, 'No clips yet', x, y, w, h - 56);
    else real.ordered(list).slice(0, rows).forEach((q, j) => {
      const top = y + 6 + head_ + j * 54, l = real.look(q, data.devices, Date.now());
      as('c' + j, () => clip(c, S.clips == 'bands' ? 'flatrow' : S.clips, j + 1, 5, X, top, W1_, 48, l));
      real.dots(q.on, data.devices).forEach((d, k) => {
        c.beginPath();
        c.arc(X + W1_ - 8 - k * 11, top + 8, 4, 0, TAU);
        c.fillStyle = { me: '#ff7ab0', c0: '#b98aff', c1: '#4ff0d0', c2: '#6fb6ff', c3: '#ffd166', c4: '#9be564' }[d.cls];
        c.fill();
      });
      if (q.kind === 'text') tap('clip' + j, X, top, W1_, 48, () => real.useClip(q.id, on.id).then(tell));
    });
    if (h > 56) chip(c, 'Send this phone’s clipboard', X, y + h - 54, W1_, 48, () => real.sendClip(), 'sendclip');
  }

  drawerIn = function (c, i, x, y, w, h, hot) {
    if (!on) return drawer(c, i, x, y, w, h, hot);
    hits = {};
    acts = {};
    c.save();
    c.beginPath();
    c.rect(x, y, w, h);
    c.clip();
    if (i === 0) sound(c, x, y, w, h, hot);
    else if (i === 2) files(c, x, y, w, h);
    else if (i === 3) clips(c, x, y, w, h);
    else note(c, ['', 'Computers: tap Devices to choose one', '', '', 'Controls are not built yet', 'Agents are not built yet'][i], x, y, w, h);
    c.restore();
  };

  // What a drawer needs is asked for when it opens.
  function wantDrawer(i) {
    if (!real) return;
    if (i === 2) { if (data.from !== on.id) real.choose(on.id); real.justNow(); }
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
    let what = null, x0 = 0, v0 = 0;
    const inside = (q, x, y) => q && x >= q[0] && x <= q[0] + q[2] && y >= q[1] && y <= q[1] + q[3];
    drw.down = (x, y) => {
      what = Object.keys(hits).find(k => inside(hits[k], x, y)) || null;
      x0 = x;
      v0 = volume == null ? 0 : volume;
    };
    drw.move = x => { if (what === 'vol' && Math.abs(x - x0) > 3) setVolume(v0 + (x - x0) / hits.vol[2]); };
    drw.up = (x, y) => { if (what && what !== 'vol' && inside(hits[what], x, y)) acts[what](); what = null; };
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
      html: `<div style="position:absolute;left:0;top:0;height:${top}px;width:${drawers ? x - 4 : W - 194}px">${head(on.name, 'You are controlling this computer')}</div>`,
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
        down(x_) { V.rt = V.tab = Math.max(0, Math.min(5, Math.floor((x_ - 8) / dw * 6))); }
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

  const room = SC.room;
  SC.room = (W, H) => {
    if (on && short(W, H)) return sideways(W, H, true);
    const L = room(W, H);
    if (!on) return L;
    wire_(L);
    L.html = head(on.name, 'You are controlling this computer');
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
    for (const d of list) DEV.push({ n: d.name, s: 'You are controlling this computer', a: 1.5, f: 'dusk', c: '#b14dff', k: 5 });
    V.dev = V.ci = Math.max(0, list.findIndex(d => d.id === on.id));
  }

  function screen(key, drawerNo) {
    letGo();
    quiet();
    // The orbit pad's undo arc starts in the middle, so that there is room both ways.
    if (key === 'orbit') { while (V.views.length < 12) V.views.push({ yaw: V.yaw, pitch: V.pitch }); V.vi = 6; }
    scr = key;
    if (key === 'room') { V.rt = V.rtE = drawerNo || 0; V.open = 1; }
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
    window.portalLive = true;
    volume = wanted = null;
    heard = null;
    if (real) { real.devices(devicesNow); }
    fill();
    calm();
    screen(key);
    if (key === 'xpad' || key === 'orbit') follow(true);
  }

  const usable = devices => (devices || []).filter(d => d.kind === 'computer' && d.mine && d.state === 'online');

  let devicesNow = [];
  function open(devices, id, key, drawerNo) {
    devicesNow = devices;
    list = usable(devices);
    const d = list.find(x => x.id === id) || list[0];
    if (!d) return false;
    document.body.classList.add('live', 'full');
    document.body.classList.remove('home');
    choose(d, key || 'steer');
    if (drawerNo) screen('room', drawerNo);
    portal.cmd('app_live', { on: true }).catch(() => {});
    requestAnimationFrame(() => { size(); relay(); });
    return true;
  }

  // From a drawer to the screen that has the rest of it.
  function leave(view) {
    close();
    window.PortalLive.left(view);
  }

  function close() {
    if (!on) return false;
    letGo();
    quiet();
    on = null;
    window.portalLive = false;
    document.body.classList.remove('live', 'full');
    document.body.classList.add('home');
    portal.cmd('app_live', { on: false }).catch(() => {});
    return true;
  }

  // A call, a locked screen, another app in front.
  document.addEventListener('pointercancel', () => fingers.cancel(), true);
  document.addEventListener('visibilitychange', () => { if (on && document.hidden) letGo(); });
  portal.on('app_release', () => { if (on) { quiet(); letGo(); } });
  portal.on('devices', devices => {
    devicesNow = devices;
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
    if (what === 'screen' && on) { letGo(); portal.cmd('app_screen', { to: on.id, name: on.name }).catch(x => problem(x.message)); }
    if (what === 'type' && on) { letGo(); portal.cmd('app_type', { to: on.id, name: on.name }).catch(x => problem(x.message)); }
  });

  window.PortalLive = { open, close, usable, left: () => {} };
})();
