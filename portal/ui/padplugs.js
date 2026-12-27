// The plugs of the 3D handle: how each program carries out what the handle says (PADS.md, "The plug's fields"). The handle
// (padhandle.js) knows none of this. A plug is data; carry() is what reads it. No screen in it (tested in portal/ui-test).
(function (root) {
  'use strict';

  const PLUGS = {
    // Blender takes a number while it moves, scales or turns: G X 1.25, then Enter keeps it and Esc gives it up.
    // From its manual; not tried in the program yet.
    blender: {
      program: 'blender', up: 'z', way: 'value', keep: ['enter'], undo: ['escape'],
      // Its letter pressed twice means the object's own direction. `line` looks from the front; `orbit` is how far its view turns,
      // in degrees for one pointer step, while that mouse button is held.
      own: 'twice', line: ['num1'], orbit: { button: 'middle', per: .4 },
      move: { x: { start: ['g', 'x'] }, y: { start: ['g', 'y'] }, z: { start: ['g', 'z'] } },
      scale: { x: { start: ['s', 'x'] }, y: { start: ['s', 'y'] }, z: { start: ['s', 'z'] } },
      turn: { x: { start: ['r', 'x'] }, y: { start: ['r', 'y'] }, z: { start: ['r', 'z'] }, v: { start: ['r'], flip: true } },
      say: ['Press G, S or R, then X, Y or Z', 'Type the amount as you scrub', 'Press Enter to keep it, Esc to give it up', 'Press 1 on the number pad, only when you tap Line up'],
      note: 'The mouse has to rest over Blender\u2019s 3D view.', tried: false
    }
  };

  const axis = a => a === 'view' ? 'v' : a;
  // The three directions as he sees them from the front: across, up, and toward him. `send` and `sign` are the program's own and never
  // change; `name` and `turn` are what he calls them (`called`: one of NAMES), and only the picture and its number follow those.
  const NAMES = { z: { right: ['x', 1], up: ['z', 1], left: ['y', -1] }, near: { right: ['x', 1], up: ['y', 1], left: ['z', 1] }, far: { right: ['x', 1], up: ['y', 1], left: ['z', -1] } };
  const own = plug => plug.up === 'z' ? 'z' : 'near';
  const axes = (plug, called) => Object.fromEntries(['right', 'up', 'left'].map(d => { const [send, sign] = NAMES[own(plug)][d], [name, turn] = (NAMES[called] || NAMES[own(plug)])[d]; return [d, { send, sign, name, turn }]; }));
  // All the handle is told: the three directions, and which parts there are (in the program's own letters).
  const told = (plug, called) => ({ axes: axes(plug, called), ...Object.fromEntries(['move', 'scale', 'turn'].map(k => [k, [...'xyzv'].filter(a => plug[k] && plug[k][a] && !(plug[k][a].start && !plug[k][a].start.length)).join('')])) });

  // One the owner teaches: his keys for each direction, then the amount typed (value) or the mouse moved sideways (pointer).
  const blank = program => ({ program, up: 'y', way: 'value', keep: ['enter'], undo: ['escape'], move: {}, scale: {}, turn: {}, taught: 1 });
  const PER = { move: 60, scale: 200, turn: 3 };   // pointer steps for one unit, for twice the size, for one degree
  // "G, X" for X is most likely "G, Y" for Y: the other directions are filled in as a guess where they are empty.
  function guess(plug, deed, a) {
    const L = plug[deed][a] && plug[deed][a].start, last = L && L[L.length - 1];
    if (!last || !(last === a || last.endsWith('+' + a))) return;
    for (const b of 'xyz') if (b !== a && !(plug[deed][b] && plug[deed][b].start.length)) plug[deed][b] = { start: L.slice(0, -1).concat(last.slice(0, -1) + b), guess: 1 };
  }

  // How much a drag counts, learned from the drags before it (owner, 2026-12-26): one who pulls far wants far and gets more the next
  // time; one whose drags get short is zeroing in and gets less. Coming back the other way means it went too far. Within one drag
  // it never changes, so the finger and the thing stay together. After a rest it is as at first. Each deed learns by itself.
  // `way` is how far the finger went, 100 for the whole width of the handle.
  // Within a drag, the outer part counts a little more: a hand that far out wants more than it got (owner, 2026-12-26). It eases in
  // after a fifth of the handle's width and never gets steeper than double. It hangs on the place alone, so going back undoes it.
  const ramp = w => { const o = Math.max(0, Math.abs(w) - 20), k = Math.min(o, 34); return Math.sign(w) * (Math.abs(w) + .015 * k * k + (o - k) * 1.02); };
  const REACH = { move: [.05, 25], scale: [.1, 5], turn: [.1, 4] }, REST = 15000;
  function feel() {
    const L = {};
    return {
      start(deed, now) { const m = L[deed] = L[deed] || { g: 1, at: -1e9, sign: 0 }; if (now - m.at > REST) { m.g = 1; m.sign = 0; } return m.g; },
      end(deed, way, sign, now) {
        const m = L[deed];
        if (!m) return;
        m.at = now;
        if (way < 1.5) return;                          // a touch, not a drag
        const back = m.sign && sign && sign !== m.sign ? .7 : 1, k = Math.max(.4, Math.min(2.2, Math.pow(way / 28, .9))) * back, [least, most] = REACH[deed];
        m.g = Math.max(least, Math.min(most, m.g * k)); m.sign = sign;
      }
    };
  }

  const strokes = L => L.flatMap(k => { const K = k.split('+'); return K.map(q => ({ t: 'key', k: q, down: true })).concat(K.slice().reverse().map(q => ({ t: 'key', k: q, down: false }))); });
  // out.many(events) sends key events together and gives a promise. Gives back the one function that hears the handle.
  function carry(plug, out, later) {
    let typed = '', minus = false, fine = 0, busy = 0, next = null, open = false, deed = '', turn = 0, batch = [];
    let gone = 0;
    const tap = k => { if (k === 'click') { batch.push({ t: 'button', b: 'left', down: true }, { t: 'button', b: 'left', down: false }); return; } batch.push(...strokes([k])); };
    // From the first key to the last, the computer presses Escape by itself should it lose this phone.
    // Each amount travels as one: a digit at a time would fall behind the finger.
    const send = () => { const now = batch; batch = []; return now.length ? out.many(now) : Promise.resolve(); };
    const KEY = { '.': 'period' };
    // Only what differs is typed again. The minus key changes the sign wherever the typing stands.
    function type(n) {
      const text = String(+Math.abs(n).toFixed((deed === 'turn' ? 0 : 2) + fine)), neg = n < 0 && text !== '0';
      let same = 0;
      while (same < typed.length && typed[same] === text[same]) same++;
      if (same === typed.length && same === text.length && neg === minus) return;
      for (let i = typed.length; i > same; i--) tap('backspace');
      for (const c of text.slice(same)) tap(KEY[c] || c);
      if (neg !== minus) tap('minus');
      typed = text; minus = neg;
    }
    // The whole way since the start is counted, so nothing is lost in rounding.
    const shove = n => { const to = Math.round(n); if (to !== gone) batch.push({ t: 'move', dx: to - gone, dy: 0 }); gone = to; };
    const put = n => plug.way === 'pointer' ? shove(n) : type(n);
    const flush = mine => { if (mine !== turn) return; busy = 0; if (next != null && open) { const n = next; next = null; put(n); pace(); } };
    // The next one waits for the answer to this one, and a moment more.
    const pace = () => { const mine = turn, on = () => later(() => flush(mine), 40); busy = 1; send().then(on, on); };
    return said => {
      const part = (plug[said.handle] || {})[axis(said.axis)];
      if (!part) return;
      if (said.phase === 'start') { fine = said.fine ? 1 : 0; typed = ''; minus = false; gone = 0; next = null; open = true; deed = said.handle; busy = 0; turn++; batch.push({ t: 'iflost', on: true }); part.start.forEach(tap); if (said.space === 'own' && plug.own === 'twice') tap(part.start[part.start.length - 1]); send(); return; }
      if (!open) return;
      const n = plug.way === 'pointer' ? (said.by - (said.handle === 'scale' ? 1 : 0)) * (part.flip ? -1 : 1) * (part.per || PER[said.handle])
        : said.handle === 'scale' ? part.flip ? 1 / said.by : said.by : said.by * (part.flip ? -1 : 1) * (part.per || 1);
      if (said.phase === 'go') { if (busy) next = n; else { put(n); pace(); } return; }
      // Kept with the last amount; a touch that changed nothing is given up.
      next = null;
      const same = said.handle === 'scale' ? 1 : 0, keeps = said.phase === 'keep' && Math.abs(said.by - same) > (fine ? .0004 : .004);
      if (keeps) put(n);
      open = false;
      plug[keeps ? 'keep' : 'undo'].forEach(tap);
      batch.push({ t: 'iflost', on: false });
      send();
    };
  }

  const api = { PLUGS, PER, NAMES, told, axes, own, strokes, feel, ramp, carry, blank, guess };
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.PadPlugs = api;
})(typeof window === 'undefined' ? globalThis : window);
