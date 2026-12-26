// The plugs of the 3D handle: how each program carries out what the handle says (PADS.md, "The plug's fields"). The handle
// (padhandle.js) knows none of this. A plug is data; carry() is what reads it. No screen in it (tested in portal/ui-test).
(function (root) {
  'use strict';

  const PLUGS = {
    // Blender takes a number while it moves, scales or turns: G X 1.25, then Enter keeps it and Esc gives it up.
    // From its manual; not tried in the program yet.
    blender: {
      program: 'blender', up: 'z', way: 'value', keep: ['enter'], undo: ['escape'],
      move: { x: { start: ['g', 'x'] }, y: { start: ['g', 'y'] }, z: { start: ['g', 'z'] } },
      scale: { x: { start: ['s', 'x'] }, y: { start: ['s', 'y'] }, z: { start: ['s', 'z'] } },
      turn: { x: { start: ['r', 'x'] }, y: { start: ['r', 'y'] }, z: { start: ['r', 'z'] }, v: { start: ['r'], flip: true } },
      say: ['Press G, S or R, then X, Y or Z', 'Type the amount as you scrub', 'Press Enter to keep it, Esc to give it up'],
      note: 'The mouse has to rest over Blender\u2019s 3D view.', tried: false
    }
  };

  const axis = a => a === 'view' ? 'v' : a;
  // All the handle is told: which way is up there, and which parts there are.
  const told = plug => ({ up: plug.up, ...Object.fromEntries(['move', 'scale', 'turn'].map(k => [k, Object.keys(plug[k] || {}).join('')])) });

  // out.many(events) sends key events together and gives a promise. Gives back the one function that hears the handle.
  function carry(plug, out, later) {
    let typed = '', minus = false, busy = 0, next = null, open = false, deed = '', turn = 0, batch = [];
    const tap = k => { const L = k.split('+'); L.forEach(q => batch.push({ t: 'key', k: q, down: true })); L.slice().reverse().forEach(q => batch.push({ t: 'key', k: q, down: false })); };
    // From the first key to the last, the computer presses Escape by itself should it lose this phone.
    // Each amount travels as one: a digit at a time would fall behind the finger.
    const send = () => { const now = batch; batch = []; return now.length ? out.many(now) : Promise.resolve(); };
    const KEY = { '.': 'period' };
    // Only what differs is typed again. The minus key changes the sign wherever the typing stands.
    function type(n) {
      const text = String(+Math.abs(n).toFixed(deed === 'turn' ? 0 : 2)), neg = n < 0 && text !== '0';
      let same = 0;
      while (same < typed.length && typed[same] === text[same]) same++;
      if (same === typed.length && same === text.length && neg === minus) return;
      for (let i = typed.length; i > same; i--) tap('backspace');
      for (const c of text.slice(same)) tap(KEY[c] || c);
      if (neg !== minus) tap('minus');
      typed = text; minus = neg;
    }
    const flush = mine => { if (mine !== turn) return; busy = 0; if (next != null && open) { const n = next; next = null; type(n); pace(); } };
    // The next one waits for the answer to this one, and a moment more.
    const pace = () => { const mine = turn, on = () => later(() => flush(mine), 40); busy = 1; send().then(on, on); };
    return said => {
      const part = (plug[said.handle] || {})[axis(said.axis)];
      if (!part) return;
      if (said.phase === 'start') { typed = ''; minus = false; next = null; open = true; deed = said.handle; busy = 0; turn++; batch.push({ t: 'iflost', on: true }); part.start.forEach(tap); send(); return; }
      if (!open) return;
      const n = said.by * (part.flip ? -1 : 1) * (part.per || 1);
      if (said.phase === 'go') { if (busy) next = n; else { type(n); pace(); } return; }
      // Kept with the last amount; a touch that changed nothing is given up.
      next = null;
      const same = said.handle === 'scale' ? 1 : 0, keeps = said.phase === 'keep' && Math.abs(said.by - same) > .004;
      if (keeps) type(n);
      open = false;
      plug[keeps ? 'keep' : 'undo'].forEach(tap);
      batch.push({ t: 'iflost', on: false });
      send();
    };
  }

  const api = { PLUGS, told, carry };
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.PadPlugs = api;
})(typeof window === 'undefined' ? globalThis : window);
