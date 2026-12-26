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
  const told = plug => ({ up: plug.up, ...Object.fromEntries(['move', 'scale', 'turn'].map(k => [k, [...'xyzv'].filter(a => plug[k] && plug[k][a] && !(plug[k][a].start && !plug[k][a].start.length)).join('')])) });

  // One the owner teaches: his keys for each direction, then the amount typed (value) or the mouse moved sideways (pointer).
  const blank = program => ({ program, up: 'y', way: 'value', keep: ['enter'], undo: ['escape'], move: {}, scale: {}, turn: {}, taught: 1 });
  const PER = { move: 60, scale: 200, turn: 3 };   // pointer steps for one unit, for twice the size, for one degree
  // "G, X" for X is most likely "G, Y" for Y: the other directions are filled in as a guess where they are empty.
  function guess(plug, deed, a) {
    const L = plug[deed][a] && plug[deed][a].start, last = L && L[L.length - 1];
    if (!last || !(last === a || last.endsWith('+' + a))) return;
    for (const b of 'xyz') if (b !== a && !(plug[deed][b] && plug[deed][b].start.length)) plug[deed][b] = { start: L.slice(0, -1).concat(last.slice(0, -1) + b), guess: 1 };
  }

  // out.many(events) sends key events together and gives a promise. Gives back the one function that hears the handle.
  function carry(plug, out, later) {
    let typed = '', minus = false, busy = 0, next = null, open = false, deed = '', turn = 0, batch = [];
    let gone = 0;
    const tap = k => { if (k === 'click') { batch.push({ t: 'button', b: 'left', down: true }, { t: 'button', b: 'left', down: false }); return; } const L = k.split('+'); L.forEach(q => batch.push({ t: 'key', k: q, down: true })); L.slice().reverse().forEach(q => batch.push({ t: 'key', k: q, down: false })); };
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
    // The whole way since the start is counted, so nothing is lost in rounding.
    const shove = n => { const to = Math.round(n); if (to !== gone) batch.push({ t: 'move', dx: to - gone, dy: 0 }); gone = to; };
    const put = n => plug.way === 'pointer' ? shove(n) : type(n);
    const flush = mine => { if (mine !== turn) return; busy = 0; if (next != null && open) { const n = next; next = null; put(n); pace(); } };
    // The next one waits for the answer to this one, and a moment more.
    const pace = () => { const mine = turn, on = () => later(() => flush(mine), 40); busy = 1; send().then(on, on); };
    return said => {
      const part = (plug[said.handle] || {})[axis(said.axis)];
      if (!part) return;
      if (said.phase === 'start') { typed = ''; minus = false; gone = 0; next = null; open = true; deed = said.handle; busy = 0; turn++; batch.push({ t: 'iflost', on: true }); part.start.forEach(tap); send(); return; }
      if (!open) return;
      const n = plug.way === 'pointer' ? (said.by - (said.handle === 'scale' ? 1 : 0)) * (part.flip ? -1 : 1) * (part.per || PER[said.handle])
        : said.handle === 'scale' ? part.flip ? 1 / said.by : said.by : said.by * (part.flip ? -1 : 1) * (part.per || 1);
      if (said.phase === 'go') { if (busy) next = n; else { put(n); pace(); } return; }
      // Kept with the last amount; a touch that changed nothing is given up.
      next = null;
      const same = said.handle === 'scale' ? 1 : 0, keeps = said.phase === 'keep' && Math.abs(said.by - same) > .004;
      if (keeps) put(n);
      open = false;
      plug[keeps ? 'keep' : 'undo'].forEach(tap);
      batch.push({ t: 'iflost', on: false });
      send();
    };
  }

  const api = { PLUGS, PER, told, carry, blank, guess };
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.PadPlugs = api;
})(typeof window === 'undefined' ? globalThis : window);
