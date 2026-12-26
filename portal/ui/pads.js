// What the custom pad and the orbit pad send, with no screen in it (tested in portal/ui-test). A part on a pad
// moves; here that becomes keys, wheel and drags for the program in front of the computer.
(function (root) {
  'use strict';

  // By pad and by the word under the part. Keys are the program's own shortcuts; names as the engine knows them.
  const MAP = {
    Krita: {
      Size: { steps: ['leftbracket', 'rightbracket'], per: .04 },
      Opacity: { steps: ['i', 'o'], per: .1 },
      undo: ['ctrl', 'z'], redo: ['ctrl', 'shift', 'z'], drop: ['p'], find: ['1'], brush: ['b'], move: ['t']
    },
    Video: {
      Scrub: { steps: ['left', 'right'], per: .03 },
      undo: ['ctrl', 'z'], redo: ['ctrl', 'shift', 'z'], Undo: ['ctrl', 'z'], In: ['i'], Out: ['o'],
      Timeline: { wheel: 2400 }, Cut: ['ctrl', 'k'], play: ['space']
    },
    Game: {
      Brake: { hold: 's' }, Gas: { hold: 'w' }, Move: { keys: ['w', 'a', 's', 'd'] }, Look: { pointer: 14 },
      Y: ['y'], X: ['x'], B: ['b'], A: ['space'], Map: ['m']
    }
  };
  // The orbit pad's corners, in ZBrush's keys: draw, frame, wireframe, move.
  const CORNER = { otap: ['q'], oframe: ['f'], ocube: ['shift', 'f'], omove: ['w'] };

  const find = (pad, label) => (MAP[pad] || {})[label] || null;

  // out: { key(name, down), scroll(dx, dy), move(dx, dy), button(name, down) }
  const chord = (out, keys, down) => (down ? keys : keys.slice().reverse()).forEach(k => out.key(k, down));
  const tap = (out, keys) => { chord(out, keys, true); chord(out, keys, false); };

  // Whole steps out of a changing value. what is [down key, up key] or two chords.
  function steps(out, per, what) {
    let left = 0;
    return delta => {
      left += delta / per;
      const one = i => tap(out, [].concat(what[i]));
      for (; left >= 1; left--) one(1);
      for (; left <= -1; left++) one(0);
    };
  }

  // The keys a stick holds: up, left, down, right for pushes past a third.
  function stick(dx, dy, keys) {
    return [dy < -.35, dx < -.35, dy > .35, dx > .35].map((on, i) => on ? keys[i] : null).filter(Boolean);
  }

  // Holds exactly the wanted keys: what is new goes down, what is no longer wanted comes up.
  function holder(out) {
    let held = [];
    return want => {
      for (const k of held) if (!want.includes(k)) out.key(k, false);
      for (const k of want) if (!held.includes(k)) out.key(k, true);
      held = want.slice();
    };
  }

  // Which of the owner's layouts suits the program in front, or null when none is known.
  function layoutFor(app, title) {
    const s = `${app || ''} ${title || ''}`.toLowerCase();
    if (/zbrush/.test(s)) return 'orbit';
    if (/krita|photoshop|clip ?studio|sai2?\b|medibang|gimp|painter/.test(s)) return 'Krita';
    if (/premiere|resolve|davinci|capcut|kdenlive|shotcut|vegas|vlc|after ?effects|afterfx/.test(s)) return 'Video';
    if (/steam|\bgame\b|minecraft/.test(s)) return 'Game';
    return null;
  }

  const api = { MAP, CORNER, find, chord, tap, steps, stick, holder, layoutFor };
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.PortalPads = api;
})(typeof window === 'undefined' ? globalThis : window);
