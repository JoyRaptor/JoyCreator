// The trackpad's rules, with no screen in them (tested in portal/ui-test): what fingers mean, and the queue
// that carries it to the computer. Movement is merged while it waits, never stacked up; clicks and keys are
// never dropped or reordered.
(function (root) {
  'use strict';

  // send(ev) gives a promise that fails with "keeping up" when the link is full. soon(fn) runs at the next
  // frame, later(fn, ms) after a while. lost(error) is told when the computer cannot be reached.
  function Sender(send, soon, later, lost) {
    // Movement does not wait for each answer (the phone can be slow to give one): a few may be on their way.
    // A click or key goes only when all before it are answered, so it always lands where the pointer was.
    const ABROAD = 6, PRESS_MS = 40;
    let queue = [], abroad = 0, click = false, resting = false, waiting = false, life = 0;
    const held = { button: new Set(), key: new Set() };
    const merges = t => t === 'move' || t === 'scroll';

    function push(ev) {
      const last = queue[queue.length - 1];
      if (merges(ev.t) && last && last.t === ev.t) { last.dx += ev.dx; last.dy += ev.dy; }
      else queue.push(ev);
      if (ev.t === 'button' || ev.t === 'key') {
        const set = held[ev.t], id = ev.t === 'button' ? ev.b : ev.k;
        if (ev.down) set.add(id); else set.delete(id);
      }
      wake();
    }

    const may = () => queue.length && !click && !resting && (merges(queue[0].t) ? abroad < ABROAD : !abroad);

    function wake() {
      if (waiting || !may()) return;
      waiting = true;
      soon(flush);
    }

    function flush() {
      waiting = false;
      if (!may()) return;
      const ev = queue.shift(), mine = life;
      abroad++;
      click = !merges(ev.t);
      const back = () => { if (mine === life) { abroad--; click = false; } return mine === life; };
      send(ev).then(() => {
        if (!back()) return;
        // A tap is down and up in one: some programs (ZBrush's own notes) only see a button that stays down a moment.
        const up = queue[0];
        if (ev.t === 'button' && ev.down && up && up.t === 'button' && up.b === ev.b && !up.down) {
          resting = true;
          later(() => { resting = false; if (mine === life) flush(); }, PRESS_MS);
          return;
        }
        // A click goes at once; movement waits for the next frame and gathers meanwhile.
        if (queue.length && !merges(queue[0].t)) flush(); else wake();
      }, e => {
        if (!back()) return;
        if (/keeping up/.test(e && e.message)) {
          const next = queue[0];
          if (merges(ev.t) && next && next.t === ev.t) { next.dx += ev.dx; next.dy += ev.dy; }
          else queue.unshift(ev);
          if (!resting) { resting = true; later(() => { resting = false; flush(); }, 30); }
        } else {
          drop();
          lost(e);
        }
      });
      if (queue.length && merges(ev.t)) wake();
    }

    // The link is gone: nothing old may arrive later. The computer lets go by itself when a link ends.
    function drop() {
      queue = [];
      life++;
      abroad = 0;
      click = false;
      held.button.clear();
      held.key.clear();
    }

    return {
      move: (dx, dy) => (dx || dy) && push({ t: 'move', dx, dy }),
      scroll: (dx, dy) => (dx || dy) && push({ t: 'scroll', dx, dy }),
      button: (b, down) => push({ t: 'button', b, down }),
      key: (k, down) => push({ t: 'key', k, down }),
      click(b) { push({ t: 'button', b, down: true }); push({ t: 'button', b, down: false }); },
      // Leaving the screen, or a call: unsent movement is forgotten and everything held comes up.
      release() {
        queue = queue.filter(e => !merges(e.t));
        for (const b of [...held.button]) push({ t: 'button', b, down: false });
        for (const k of [...held.key]) push({ t: 'key', k, down: false });
      },
      drop,
      held: () => held.button.size + held.key.size,
      waiting: () => queue.length
    };
  }

  const SPEED = 1.6, NOTCH = 5, SLOP = 8, TAP_MS = 260, AGAIN_MS = 300;

  // out is a Sender. One finger moves; tap clicks; two-finger tap right-clicks; two fingers scroll;
  // tap, then press and move, drags.
  function Trackpad(out, pace = { his: 1, start: 1 }) {
    const f = new Map();
    // pace.his: how fast he set it; pace.start: what that computer's screen asks for. Three fingers slid sideways set the first. A
    // touchpad inside a pad is given the page's own, so that both are always equally fast.
    let most = 0, moved = false, started = 0, lastTap = -1e9, lastAt = null, drag = 'no';

    function end() {
      if (drag === 'yes') out.button('left', false);
      if (moved && most === 3 && f.size) out.pace && out.pace(null);
      drag = 'no';
      f.clear();
      most = 0;
    }

    return {
      pace,
      down(id, x, y, t) {
        if (!f.size) {
          started = t;
          moved = false;
          most = 0;
          drag = t - lastTap < AGAIN_MS && lastAt && Math.hypot(x - lastAt[0], y - lastAt[1]) < 40 ? 'ready' : 'no';
        }
        f.set(id, { x, y, x0: x, y0: y });
        most = Math.max(most, f.size);
        if (f.size > 1 && drag === 'ready') drag = 'no';
      },
      move(id, x, y) {
        const p = f.get(id);
        if (!p) return;
        const dx = x - p.x, dy = y - p.y;
        p.x = x;
        p.y = y;
        if (!moved) {
          if (Math.hypot(x - p.x0, y - p.y0) < SLOP) return;
          moved = true;
          if (drag === 'ready') { out.button('left', true); drag = 'yes'; }
          return;                                  // the slop itself does not move anything
        }
        if (most === 1) out.move(dx * SPEED * pace.his * pace.start, dy * SPEED * pace.his * pace.start);
        // Fingers up shows what is further down, as on the phone.
        else if (most === 2) out.scroll(Math.round(-dx * NOTCH / f.size), Math.round(dy * NOTCH / f.size));
        else if (most === 3 && out.pace) out.pace(dx / 3);
      },
      up(id, x, y, t) {
        if (!f.delete(id) || f.size) return;
        const quick = !moved && t - started < TAP_MS;
        if (drag === 'yes') out.button('left', false);
        else if (quick && most === 1) { out.click('left'); lastTap = t; lastAt = [x, y]; }
        else if (quick && most === 2) out.click('right');
        else if (moved && most === 3 && out.pace) out.pace(null);
        drag = 'no';
        most = 0;
      },
      cancel: end,
      reset: end
    };
  }

  // What plays over there, in words. Nothing is made up: unknown is neutral, silence is said.
  const clock = ms => { const s = Math.floor(ms / 1000); return (s >= 3600 ? Math.floor(s / 3600) + ':' + String(Math.floor(s / 60) % 60).padStart(2, '0') : Math.floor(s / 60)) + ':' + String(s % 60).padStart(2, '0'); };
  function playing(m, since, name) {
    if (!m) return { title: 'Sound on ' + name, sub: '' };
    if (!m.title && !m.playing) return { title: 'Nothing is playing on ' + name, sub: '' };
    const at = Math.min(m.length, m.position + (m.playing ? since : 0));
    return {
      title: m.title || 'Playing, no title given',
      sub: [m.artist, m.playing ? '' : 'Paused', m.length > 0 ? clock(at) + ' / ' + clock(m.length) : ''].filter(Boolean).join(' · ')
    };
  }

  const api = { Sender, Trackpad, playing };
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.PortalControl = api;
})(typeof window === 'undefined' ? globalThis : window);
