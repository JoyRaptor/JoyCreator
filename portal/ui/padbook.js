// What a pad is on this page, and how it becomes the engine's own form (CONTRACT.md, "Pads") and back. The ready pads
// and what their keys are called are here too. No screen in it (tested in portal/ui-test).
(function (root) {
  'use strict';

  // ---------- keys: short names on the page, the engine's names when saved
  const TO = {
    '[': 'leftbracket', ']': 'rightbracket', ';': 'semicolon', "'": 'quote', ',': 'comma', '.': 'period', '/': 'slash', '\\': 'backslash',
    '-': 'minus', '=': 'equals', '`': 'backquote', esc: 'escape', numplus: 'add', numminus: 'subtract', numtimes: 'multiply',
    numdivide: 'divide', numdot: 'decimal', rctrl: 'rightctrl', rshift: 'rightshift', ralt: 'rightalt', rwin: 'rightwin', print: 'printscreen'
  };
  for (let i = 0; i < 10; i++) TO['num' + i] = 'numpad' + i;
  const FROM = Object.fromEntries(Object.entries(TO).map(([a, b]) => [b, a]));
  const engineKeys = s => s.split('+').map(k => TO[k] || k);
  const pageKeys = s => s.split('+').map(k => FROM[k] || k).join('+');

  // A step is one short text here: "ctrl+j", "media play", "text:Hello", "wheel:-3", "pause:200", "hold:shift".
  const toStep = s => {
    const [, kind, rest] = /^(text|wheel|pause|hold):([^]*)$/.exec(s) || [];
    if (s.startsWith('media ')) return { media: s === 'media back' ? 'prev' : s.slice(6) };
    if (kind === 'text') return { text: rest };
    if (kind === 'hold') return { hold: engineKeys(rest).join('+') };
    if (kind) return { [kind]: +rest };
    return { keys: engineKeys(s).join('+') };
  };
  const fromStep = o => o.media ? 'media ' + (o.media === 'prev' ? 'back' : o.media) : o.keys ? pageKeys(o.keys)
    : o.hold ? 'hold:' + pageKeys(o.hold) : o.text != null ? 'text:' + o.text : o.wheel ? 'wheel:' + o.wheel : 'pause:' + o.pause;
  const steps = L => (L || []).map(toStep), back = L => (L || []).map(fromStep);

  // ---------- parts
  const KIND = { btn: 'key', bar: 'slider', hbar: 'slider', dial: 'slider', stick: 'stick', ball: 'turn', touch: 'stick', mb: 'turn', ring: 'ring', shift: 'shift', giz: 'handle', txt: 'label', num: 'label' };
  const LIES = { bar: 'tall', hbar: 'wide', dial: 'dial', touch: 'touch', mb: 'mouse', num: 'number' }, STANDS = { tall: 'bar', wide: 'hbar', dial: 'dial' };
  // Fields this page does not change yet: they are carried through as they came.
  const OTHER = ['icon', 'id'];
  const cased = c => ({ steps: steps(c.s), ...(c.l ? { label: c.l } : {}) });
  const near = n => Math.min(1, Math.max(0, +(+n).toFixed(4)));

  function toPart(p) {
    const o = { ...p.other, kind: p.held ? 'hold' : KIND[p.t], x: near(p.x), y: near(p.y), w: near(p.w), h: near(p.h), steps: steps(p.s) };
    if (p.l) o.label = p.l;
    if (p.tab != null) o.tab = p.tab;
    if (p.guess) o.guess = true;
    const look = p.look && Object.keys(p.look).length ? { ...p.look } : null;
    if (LIES[p.t]) o.look = look ? { ...look, shape: LIES[p.t] } : LIES[p.t]; else if (look) o.look = look;
    for (const [mine, theirs] of [['hold', 'onHold'], ['dbl', 'onDouble'], ['up', 'up'], ['down', 'down'], ['left', 'left'], ['right', 'right']]) {
      if (p[mine] && p[mine].length) o[theirs] = steps(p[mine]);
    }
    if (p.t === 'btn') {
      if (p.rep) o.repeat = p.rep > 1 ? p.rep : 8;
      if (p.latch) o.stays = true;
      const turns = (p.turns || []).filter(c => c.s.length), when = (p.when || []).filter(c => c.s.length && c.value);
      if (p.times > 1) { o.times = p.times; o.every = p.every || 100; }
      if (turns.length) { o.turns = turns.map(cased); if (p.back !== 0) o.turnsBack = true; }
      if (when.length) o.when = when.map(c => ({ is: c.is, value: c.value, ...cased(c) }));
      if (p.s2 && p.s2.length) o.shifted = { steps: steps(p.s2), ...(p.l2 ? { label: p.l2 } : {}) };
    }
    if (p.t === 'shift' && p.stay) o.stays = true;
    if (p.t === 'stick' && p.mouse || p.t === 'touch') o.mouse = true;
    if (p.t === 'ball' || p.t === 'mb') { o.button = p.button || (p.t === 'mb' ? 'left' : 'right'); if (p.keys) o.keys = p.keys; }
    if (p.t === 'ring') o.items = [0, 1, 2, 3, 4, 5].map(i => p.items && p.items[i] && p.items[i].length ? { steps: steps(p.items[i]) } : null);
    return o;
  }

  function fromPart(o) {
    const lies = typeof o.look === 'string' ? o.look : o.look && o.look.shape;
    const t = o.kind === 'slider' ? STANDS[lies] || (o.w > o.h ? 'hbar' : 'bar') : o.kind === 'hold' ? 'btn' : o.kind === 'stick' && lies === 'touch' ? 'touch' : o.kind === 'turn' && lies === 'mouse' ? 'mb' : o.kind === 'label' && lies === 'number' ? 'num' : Object.keys(KIND).find(k => KIND[k] === o.kind);
    if (!t) return null;
    const p = { t, x: o.x, y: o.y, w: o.w, h: o.h, s: back(o.steps) };
    if (o.kind === 'hold') p.held = 1;
    if (o.label) p.l = o.label;
    if (o.tab != null) p.tab = o.tab;
    if (o.guess) p.guess = 1;
    if (o.look && typeof o.look === 'object') { p.look = { ...o.look }; if (LIES[t]) delete p.look.shape; }
    for (const [mine, theirs] of [['hold', 'onHold'], ['dbl', 'onDouble'], ['up', 'up'], ['down', 'down'], ['left', 'left'], ['right', 'right']]) {
      if (o[theirs] && o[theirs].length) p[mine] = back(o[theirs]);
    }
    if (o.repeat) p.rep = o.repeat;
    if (o.times > 1) { p.times = o.times; p.every = o.every || 100; }
    if (o.turns && o.turns.length) { p.turns = o.turns.map(c => ({ s: back(c.steps), ...(c.label ? { l: c.label } : {}) })); p.back = o.turnsBack ? 1 : 0; }
    if (o.when && o.when.length) p.when = o.when.map(c => ({ is: c.is, value: c.value, s: back(c.steps), ...(c.label ? { l: c.label } : {}) }));
    if (o.stays) p[t === 'shift' ? 'stay' : 'latch'] = 1;
    if (o.mouse) p.mouse = 1;
    if (o.button) p.button = o.button;
    if (o.keys) p.keys = o.keys;
    if (o.items) p.items = o.items.map(i => i ? back(i.steps) : []);
    const other = {};
    for (const k of OTHER) if (o[k] != null) other[k] = o[k];
    // More than one switch: this page draws one, so a list of them is carried through as it came.
    if (Array.isArray(o.shifted)) other.shifted = o.shifted;
    else if (o.shifted) { p.s2 = back(o.shifted.steps); if (o.shifted.label) p.l2 = o.shifted.label; }
    if (Object.keys(other).length) p.other = other;
    for (const k of ['ask', 'allowed', 'tried', 'say']) if (o[k] != null) p[k] = o[k];
    return p;
  }

  const toPad = d => ({
    format: 2, ...(d.id ? { id: d.id, version: d.version } : {}), name: d.name,
    for: { programs: d.programs || [], sites: d.sites || [], title: d.title || [] }, parts: d.parts.map(toPart),
    ...(d.tabs && d.tabs.length ? { tabs: d.tabs } : {}), ...(d.look && Object.keys(d.look).length ? { look: d.look } : {})
  });

  // Null when this version cannot draw it: such a pad is left alone, never saved over.
  function fromPad(o) {
    const parts = (o.parts || []).map(fromPart), f = o.for || {};
    if (parts.includes(null)) return null;
    return { id: o.id, version: o.version, name: o.name, programs: f.programs || [], sites: f.sites || [], title: f.title || [], parts, tabs: o.tabs || null, look: { ...o.look } };
  }

  // ---------- which pad belongs to what is in front: a site before its browser, then the program
  const program = app => String(app || '').toLowerCase().replace(/^.*[\\/]/, '').replace(/\.exe$/, '');
  function match(list, app, title) {
    const prog = program(app), t = String(title || '').toLowerCase(), has = w => t.includes(String(w).toLowerCase());
    return list.find(d => d.sites.some(has)) || list.find(d => d.programs.some(p => program(p) === prog) && (!d.title.length || d.title.every(has))) || null;
  }

  // ---------- what a pad's program is doing on the computer. `bar`: its open windows, as told to the key bar: {windows, recent, titles};
  // null on a computer that does not tell them. `apps`: its open programs. Says {is, window}: 'front', 'behind', 'closed' or '' for not
  // known, and the window to bring forward, the one he used last. Of a website only the title of its window tells.
  function standing(d, front, bar, apps = []) {
    if (!d || !d.programs.length && !d.sites.length) return { is: '' };
    if (match([d], front.app, front.title)) return { is: 'front' };
    const mine = d.programs.map(program), low = d.sites.map(s => s.toLowerCase()), title = w => String(w.title || bar.titles && bar.titles[w.window] || '').toLowerCase();
    const open = bar ? bar.windows.filter(w => mine.includes(program(w.app)) || low.some(s => title(w).includes(s))) : [];
    if (open.length) {
      const last = (bar.recent || []).find(id => open.some(w => w.window === id)), w = open.find(w => w.window === last) || open[open.length - 1];
      return { is: 'behind', window: w.window, app: w.app };
    }
    if (!bar && apps.some(a => a.site ? low.includes(a.site.toLowerCase()) : mine.includes(program(a.id)))) return { is: 'behind' };
    return { is: mine.length && !low.length && (bar || apps.length) ? 'closed' : '' };
  }
  // Works while something else is in front: players that are known to, and pads with nothing but the keyboard's own sound keys.
  const PLAYERS = /^(vlc|spotify|foobar2000|itunes|applemusic|musicbee|winamp|aimp|wmplayer|microsoft\.media\.player|mpc-(hc|be)(64)?|media center( \d+)?|kodi|plex|plexamp|plex htpc)$/;
  function unseen(d) {
    if (d.programs.some(p => PLAYERS.test(program(p)))) return true;
    const steps = [];
    (function look(o) { if (Array.isArray(o)) o.forEach(look); else if (o && typeof o === 'object') { if ('media' in o || 'keys' in o || 'text' in o || 'wheel' in o || 'hold' in o) steps.push(o); Object.values(o).forEach(v => typeof v === 'object' && look(v)); } })(toPad(d).parts);
    return steps.length > 0 && steps.every(o => 'media' in o);
  }

  // ---------- the order in which he sees them, kept on this phone as a list of names. A pad that is new goes to the end. A ready
  // one that became his own (it gets an id at the first press) stays where it was. One that is gone keeps its place, for Undo.
  const keyOf = d => d.id || 'ready:' + d.ready;
  function settle(pads, order, aliasOf = () => '') {
    const out = order.slice(), keys = pads.map(keyOf);
    pads.forEach((d, i) => {
      if (out.includes(keys[i])) return;
      const was = d.id ? out.indexOf('ready:' + aliasOf(d)) : -1;
      if (was >= 0 && !keys.includes(out[was])) out[was] = keys[i]; else out.push(keys[i]);
    });
    while (out.length > 300) { const i = out.findIndex(k => !keys.includes(k)); if (i < 0) break; out.splice(i, 1); }
    return out;
  }
  const arrange = (pads, order) => pads.map((d, i) => [d, order.indexOf(keyOf(d)), i]).sort((a, b) => (a[1] < 0 ? 1e6 : a[1]) - (b[1] < 0 ? 1e6 : b[1]) || a[2] - b[2]).map(e => e[0]);
  // The pad `key` goes to place `to` among those he sees.
  function moved(order, seen, key, to) {
    const now = seen.filter(k => k !== key);
    now.splice(to, 0, key);
    const left = now.slice();
    return order.map(k => seen.includes(k) ? left.shift() : k);
  }

  // ---------- what a key press is called: [name, icon]
  const ALL = {
    'ctrl+z': ['Undo', 'undo'], 'ctrl+shift+z': ['Redo', 'redo'], 'ctrl+c': ['Copy', 'clip'], 'ctrl+v': ['Paste'], 'ctrl+s': ['Save'],
    'media play': ['Play', 'playpause'], 'media next': ['Next', 'next'], 'media back': ['Back', 'prev'], 'media mute': ['Mute', 'mute'], 'media louder': ['Louder'], 'media quieter': ['Quieter']
  };
  const BOOK = {
    krita: { b: ['Brush', 'brush'], e: ['Eraser', 'eraser'], p: ['Pick color', 'drop'], insert: ['New layer', 'layer'], t: ['Move', 'move'], '[': ['Smaller'], ']': ['Bigger'], i: ['Fainter'], o: ['Stronger'], 1: ['Full size', 'find'], m: ['Mirror', 'mirror'], f: ['Fill', 'fill'], g: ['Gradient', 'gradient'], c: ['Crop', 'crop'], 'ctrl+t': ['Transform', 'frame'], 'ctrl+r': ['Select', 'select'], 'ctrl+j': ['Copy layer', 'twin'], delete: ['Clear'] },
    photoshop: { b: ['Brush', 'brush'], e: ['Eraser', 'eraser'], i: ['Pick color', 'drop'], v: ['Move', 'move'], 'ctrl+alt+shift+n': ['New layer', 'layer'], 'ctrl+shift+n': ['Ask, then new layer', 'layer'], 'ctrl+t': ['Transform', 'frame'], '[': ['Smaller'], ']': ['Bigger'], 'ctrl+0': ['Fit', 'find'] },
    youtube: { k: ['Play', 'playpause'], j: ['10 s back', 'back10'], l: ['10 s on', 'on10'], f: ['Full screen', 'full'], c: ['Captions', 'captions'], m: ['Mute', 'mute'], 'shift+n': ['Next', 'next'], left: ['5 s back'], right: ['5 s on'], up: ['Louder'], down: ['Quieter'] },
    zbrush: { q: ['Draw', 'pen'], w: ['Move', 'move'], f: ['Focus', 'focus'], 'shift+f': ['Wires', 'cube'], '[': ['Smaller'], ']': ['Bigger'], 'ctrl+d': ['Divide', 'grid9'], d: ['Finer', 'finer'], 'shift+d': ['Coarser', 'coarser'], e: ['Scale', 'scale'], r: ['Rotate', 'turn'], x: ['Mirror', 'mirror'], l: ['Lazy mouse', 'lazy'], b: ['Brushes', 'brushes'], p: ['Perspective', 'cube'], 'shift+p': ['Floor', 'grid4'], tab: ['Clean screen', 'frame'], space: ['Quick menu', 'menu9'], c: ['Pick color', 'drop'], v: ['Swap colors', 'swap'] },
    blender: { tab: ['Edit mode', 'points'], g: ['Move', 'move'], r: ['Rotate', 'turn'], s: ['Scale', 'scale'], z: ['Shading', 'shade'], e: ['Extrude', 'extrude'], i: ['Inset', 'inset'], k: ['Knife', 'knife'], 'ctrl+b': ['Bevel', 'bevel'], 'ctrl+r': ['Loop cut', 'loop'], 'shift+a': ['Add', 'cubeplus'], 'shift+d': ['Duplicate', 'twin'], h: ['Hide', 'hide'], 'alt+h': ['Show all', 'eye'], numdot: ['Focus', 'focus'], num5: ['Flat view'], num1: ['Front'], num3: ['Side'], num7: ['Top', 'top'], a: ['All', 'all'], 1: ['Points', 'points'], 2: ['Edges', 'edges'], 3: ['Faces', 'faces'], ctrl: ['Other way', 'flip'], '[': ['Smaller'], ']': ['Bigger'] }
  };
  const NAMES = { touchpad: 'Touchpad', zbrush: 'ZBrush', photoshop: 'Photoshop', krita: 'Krita', youtube: 'YouTube', blender: 'Blender' };

  // ---------- the ready pads. No key here was checked in its program yet, so every part is marked until it was tried once.
  const P = (t, x, y, w, h, s = [], more) => ({ t, x, y, w, h, s, ...more }), two = (a, b, l) => ({ up: [a], down: [b], l });
  // Four round a round thing: they fill the corners it leaves empty.
  const AT4 = (x, y, w, h, L, more, W = .33, H = .15) => L.map((s, i) => s && P('btn', i % 2 ? x + w - W : x, i > 1 ? y + h - H : y, W, H, [s], { look: { shape: 'corner' }, ...(/z$/.test(s) ? { rep: 8 } : {}), ...more })).filter(Boolean);
  const PLAY = () => [P('btn', .02, .1, .28, .22, ['media back']), P('btn', .33, .07, .34, .28, ['media play']), P('btn', .7, .1, .28, .22, ['media next']), P('hbar', .02, .46, .96, .14, [], two('media louder', 'media quieter', 'Volume'))];
  // Keys of one family share a shape and a color, so that the eye finds the family before it reads a word.
  const KIN = (shape, color) => ({ look: { shape, color } }), GROW = KIN('soft', 'miami'), CUT = KIN('cut', 'sunset'), PICK = KIN('hex', 'ocean'), VIEW = KIN('pill', 'lagoon');
  const READY = {
    // A touchpad is a pad like any other, and the one for everything that has none of its own.
    touchpad: { programs: [], parts: [P('touch', .02, .02, .96, .8), P('mb', .02, .85, .37, .13, [], { button: 'left' }), P('mb', .41, .85, .18, .13, [], { button: 'middle' }), P('mb', .61, .85, .37, .13, [], { button: 'right' })] },
    krita: { parts: [P('dial', .02, .02, .46, .36, [], two(']', '[', 'Size')), P('bar', .53, .02, .17, .5, [], two('o', 'i', 'Strength')), P('btn', .76, .02, .22, .15, ['ctrl+z'], { rep: 8, s2: ['ctrl+s'] }), P('btn', .76, .19, .22, .15, ['ctrl+shift+z'], { rep: 8, s2: ['1'] }), P('btn', .76, .36, .22, .15, ['p'], { s2: ['m'], ...PICK }), P('btn', .02, .42, .22, .14, ['b'], GROW), P('btn', .27, .42, .22, .14, ['e'], { s2: ['delete'], ...CUT }), P('btn', .02, .6, .47, .14, ['insert', 'b'], { l: 'New ink layer', hold: ['ctrl+j'], ...GROW }), P('shift', .02, .82, .47, .15), P('ring', .55, .58, .43, .4, [], { l: 'Tools', items: [['t'], ['ctrl+t'], ['ctrl+r'], ['f'], ['g'], ['c']] })] },
    photoshop: { parts: [P('bar', .02, .02, .17, .74, [], two(']', '[', 'Size')), P('btn', .25, .02, .35, .23, ['b'], GROW), P('btn', .63, .02, .35, .23, ['e'], CUT), P('btn', .25, .275, .35, .23, ['i'], PICK), P('btn', .63, .275, .35, .23, ['v'], PICK), P('btn', .25, .53, .35, .23, ['ctrl+t'], CUT), P('btn', .63, .53, .35, .23, ['ctrl+alt+shift+n'], GROW), P('btn', .02, .82, .3, .16, ['ctrl+z'], { rep: 8 }), P('btn', .35, .82, .3, .16, ['ctrl+shift+z'], { rep: 8 }), P('btn', .68, .82, .3, .16, ['ctrl+0'], VIEW)] },
    youtube: { sites: ['YouTube'], programs: [], parts: [P('btn', .02, .06, .28, .24, ['j']), P('btn', .33, .02, .34, .32, ['k']), P('btn', .7, .06, .28, .24, ['l']), P('hbar', .02, .42, .96, .14, [], two('right', 'left', 'Along the video')), P('hbar', .02, .62, .96, .14, [], two('up', 'down', 'Volume')), P('btn', .02, .82, .3, .16, ['m']), P('btn', .35, .82, .3, .16, ['c']), P('btn', .68, .82, .3, .16, ['f'])] },
    zbrush: { tabs: ['Sculpt', 'Model', 'Materials'], parts: [P('ball', .02, .02, .96, .43), ...AT4(.02, .02, .96, .43, ['f', 'shift+f', 'ctrl+z', 'ctrl+shift+z']), P('hbar', .02, .86, .96, .13, [], two(']', '[', 'Size')),
      P('btn', .02, .48, .3, .16, ['q'], { tab: 0, s2: ['p'], ...GROW }), P('btn', .35, .48, .3, .16, ['x'], { tab: 0, s2: ['shift+p'], ...VIEW }), P('btn', .68, .48, .3, .16, ['l'], { tab: 0, s2: ['tab'], ...VIEW }), P('shift', .02, .67, .47, .16, [], { tab: 0, stay: 1, l: 'View' }), P('btn', .51, .67, .47, .16, ['b'], { tab: 0, ...GROW }),
      P('btn', .02, .48, .3, .16, ['w'], { tab: 1, ...GROW }), P('btn', .35, .48, .3, .16, ['e'], { tab: 1, ...GROW }), P('btn', .68, .48, .3, .16, ['r'], { tab: 1, ...GROW }), P('btn', .02, .67, .3, .16, ['shift+d'], { tab: 1, ...PICK }), P('btn', .35, .67, .3, .16, ['d'], { tab: 1, ...PICK }), P('btn', .68, .67, .3, .16, ['ctrl+d'], { tab: 1, ...PICK }),
      P('btn', .02, .48, .96, .16, ['space'], { tab: 2, ...GROW }), P('btn', .02, .67, .47, .16, ['c'], { tab: 2, ...CUT }), P('btn', .51, .67, .47, .16, ['v'], { tab: 2, ...CUT })] },
    // On the first tab the upper two corners are the handle's own (Snap, and what its arrows follow).
    blender: { tabs: ['Object', 'Edit', 'Sculpt'], parts: [P('giz', .02, .02, .96, .56, [], { tab: 0 }), ...AT4(.02, .02, .96, .56, [0, 0, 'ctrl+z', 'ctrl+shift+z'], { tab: 0 }),
      P('btn', .02, .585, .3, .12, ['shift+a'], { tab: 0, ...GROW }), P('btn', .35, .585, .3, .12, ['shift+d'], { tab: 0, ...GROW }), P('btn', .68, .585, .3, .12, ['h'], { tab: 0, hold: ['alt+h'], ...CUT }), P('ball', .02, .72, .45, .275, [], { button: 'middle', tab: 0 }), P('btn', .5, .73, .48, .12, ['numdot'], { tab: 0, ...VIEW }), P('btn', .5, .87, .48, .12, ['z'], { tab: 0, ...VIEW }),
      ...[1, 2].flatMap(tab => [P('ball', .02, .02, .96, .46, [], { button: 'middle', tab }), ...AT4(.02, .02, .96, .46, ['numdot', 'num7', 'ctrl+z', 'ctrl+shift+z'], { tab })]),
      P('btn', .02, .5, .3, .15, ['e'], { tab: 1, ...GROW }), P('btn', .35, .5, .3, .15, ['i'], { tab: 1, ...GROW }), P('btn', .68, .5, .3, .15, ['ctrl+b'], { tab: 1, ...GROW }), P('btn', .02, .67, .3, .15, ['ctrl+r'], { tab: 1, ...CUT }), P('btn', .35, .67, .3, .15, ['k'], { tab: 1, ...CUT }), P('btn', .68, .67, .3, .15, ['a'], { tab: 1, ...PICK }), P('btn', .02, .84, .3, .14, ['1'], { tab: 1, l: 'Points', ...PICK }), P('btn', .35, .84, .3, .14, ['2'], { tab: 1, l: 'Edges', ...PICK }), P('btn', .68, .84, .3, .14, ['3'], { tab: 1, l: 'Faces', ...PICK }),
      P('hbar', .02, .52, .96, .14, [], { ...two(']', '[', 'Brush size'), tab: 2 }), P('btn', .02, .7, .96, .15, ['ctrl'], { tab: 2, latch: 1, l: 'Carve the other way' })] }
  };
  // ---------- a real controller: what each of its parts is called, where it sits on one, and a shape that fits it.
  // Codes are by place, not by print: `a` is the lowest of the four, whatever its maker prints on it.
  // The engine keeps which button runs which part (`controller_map`); the set itself is a pad for no program at all.
  const HARDWARE = 'joyportal.controller';
  const HARD = {
    lt: ['LT', .07, .02, .17, .16, 'leaf'], rt: ['RT', .76, .02, .17, .16, 'leaf'], lb: ['LB', .06, .21, .2, .1, 'pill'], rb: ['RB', .74, .21, .2, .1, 'pill'],
    back: ['Back', .37, .36, .11, .1, 'pill'], start: ['Start', .52, .36, .11, .1, 'pill'], guide: ['Logo', .45, .2, .1, .13, 'squircle'],
    y: ['Y', .79, .34, .09, .13, 'squircle'], x: ['X', .7, .47, .09, .13, 'squircle'], b: ['B', .88, .47, .09, .13, 'squircle'], a: ['A', .79, .6, .09, .13, 'squircle'],
    ls: ['Left stick', .09, .42, .13, .19, 'pill'], rs: ['Right stick', .58, .7, .13, .19, 'pill'],
    up: ['\u2191', .32, .59, .08, .12, 'soft'], left: ['\u2190', .235, .72, .08, .12, 'soft'], right: ['\u2192', .405, .72, .08, .12, 'soft'], down: ['\u2193', .32, .85, .08, .12, 'soft']
  };
  const PRINT = {
    playstation: { a: '\u2715', b: '\u25cb', x: '\u25a1', y: '\u25b3', lb: 'L1', rb: 'R1', lt: 'L2', rt: 'R2', back: 'Share', start: 'Options', guide: 'PS' },
    switch: { a: 'B', b: 'A', x: 'Y', y: 'X', lb: 'L', rb: 'R', lt: 'ZL', rt: 'ZR', back: '\u2212', start: '+', guide: 'Home' }
  };
  const hardName = (kind, code) => (PRINT[kind] || {})[code] || (HARD[code] || [code])[0];
  // The part a press makes, at its place on a controller, or anywhere (then the page finds room).
  const hardPart = code => { const h = HARD[code] || [code, 0, 0, .1, .13, 'squircle']; return { t: 'btn', code, x: h[1], y: h[2], w: h[3], h: h[4], s: [], look: { shape: h[5] } }; };
  const copy = o => JSON.parse(JSON.stringify(o));
  // Held sideways a pad opens like a book: what is above goes under the left thumb, what is below under the right one, each as large as it can.
  // It is cut where no part lies across, as near to the middle as that goes; one that cannot be cut there stays whole (null).
  function sideways(parts) {
    let cut = 0;
    for (let i = 30; i <= 80; i++) { const y = i / 100; if (Math.abs(y - .5) < Math.abs(cut - .5) && !parts.some(p => p.y < y - .006 && p.y + p.h > y + .006)) cut = y; }
    const up = p => p.y + p.h / 2 < cut;
    if (!cut || parts.every(up) || !parts.some(up)) return null;
    const f = Math.min(.64, Math.max(.42, cut)), gap = .02;
    return p => up(p) ? { x: p.x * (f - gap), y: p.y / cut, w: p.w * (f - gap), h: p.h / cut }
      : { x: f + gap + p.x * (1 - f - gap), y: (p.y - cut) / (1 - cut), w: p.w * (1 - f - gap), h: p.h / (1 - cut) };
  }
  // A ready pad for a program or site, as a new one of his own.
  // Every ready pad there ever was, as a short print of its parts. A saved pad with one of these was never changed by him, only pressed,
  // so it takes the newest layout. Who changes a ready pad adds its new print here; a test asks for it.
  const MADE = { krita: '906dp4 19wjnoj', photoshop: 'ne1m0t l0b60r', youtube: 'kpjzpo', zbrush: '1rxbncm 7r8hm7', blender: 'p83vp7 cxbq0e 1crgdx8 1aw9btw 1m1j5nb', touchpad: 'x0viz4' };
  function print(d) {
    const sort = v => Array.isArray(v) ? v.map(sort) : v && typeof v === 'object' ? Object.fromEntries(Object.keys(v).sort().map(k => [k, sort(v[k])])) : typeof v === 'number' ? Math.round(v * 1000) / 1000 : v;
    const c = toPad(fromPad(JSON.parse(JSON.stringify(toPad(d))))), s = JSON.stringify(sort([c.parts.map(({ tried, allowed, ask, guess, id, ...p }) => p), c.tabs || 0, c.look || 0]));
    let h = 5381;
    for (let i = 0; i < s.length; i++) h = (h * 33 ^ s.charCodeAt(i)) >>> 0;
    return h.toString(36);
  }
  // The same pad with the newest layout, marked as not saved yet; or null when it is his own or up to date.
  function renew(d, key) {
    if (!d.id || !MADE[key]) return null;
    const p = print(d), n = ready(key);
    return MADE[key].split(' ').includes(p) && p !== print(n) ? { ...d, parts: n.parts, tabs: n.tabs || null, look: { ...n.look }, stale: 1 } : null;
  }

  function ready(key) {
    const r = READY[key];
    return r ? { name: NAMES[key], programs: r.programs || [key], sites: r.sites || [], title: [], tabs: r.tabs ? r.tabs.slice() : null, look: {}, ready: key, parts: copy(r.parts).map(p => p.s.length || p.up || p.items ? { ...p, guess: 1 } : p) } : null;
  }

  // The shapes a new pad starts from. A part without steps waits to be taught.
  const SHAPES = [
    ['Big buttons', () => [0, 1, 2, 3, 4, 5].map(i => P('btn', .02 + .49 * (i % 2), .02 + .265 * (i >> 1), .47, .245)).concat(P('btn', .02, .82, .47, .16, ['ctrl+z']), P('btn', .51, .82, .47, .16, ['ctrl+shift+z']))],
    ['Sliders and buttons', () => [P('bar', .02, .02, .17, .74), P('bar', .22, .02, .17, .74), ...[0, 1, 2, 3, 4, 5].map(i => P('btn', .45 + .27 * (i % 2), .02 + .25 * (i >> 1), .26, .235)), P('btn', .02, .82, .47, .16, ['ctrl+z']), P('btn', .51, .82, .47, .16, ['ctrl+shift+z'])]],
    ['Play and volume', () => PLAY().concat(P('btn', .02, .72, .47, .18), P('btn', .51, .72, .47, .18))],
    ['Turn and buttons', () => [P('ball', .1, .2, .8, .54), P('btn', .02, .02, .24, .15), P('btn', .74, .02, .24, .15), P('btn', .02, .82, .24, .16), P('btn', .74, .82, .24, .16), P('btn', .28, .82, .21, .16, ['ctrl+z']), P('btn', .51, .82, .21, .16, ['ctrl+shift+z'])]]
  ];

  // The keyboard, a group at a time, so that every key is big enough for a finger.
  const many = (a, b, f) => Array.from({ length: b - a + 1 }, (_, i) => f(a + i));
  const BOARD = {
    Letters: [[...'1234567890'], [...'qwertyuiop'], [...'asdfghjkl;'], [...'zxcvbnm,./'], ['-', '=', '[', ']', '\\', "'", '`'], ['tab', 'space', 'enter', 'backspace']],
    'F keys': [many(1, 4, i => 'f' + i), many(5, 8, i => 'f' + i), many(9, 12, i => 'f' + i), ['esc', 'tab', 'enter']],
    Arrows: [['insert', 'home', 'pageup'], ['delete', 'end', 'pagedown'], ['left', 'up', 'down', 'right']],
    Numbers: [['num7', 'num8', 'num9', 'numdivide'], ['num4', 'num5', 'num6', 'numtimes'], ['num1', 'num2', 'num3', 'numminus'], ['num0', 'numdot', 'numplus']],
    Media: [['media back', 'media play', 'media next'], ['media quieter', 'media mute', 'media louder']],
    Rare: [many(13, 18, i => 'f' + i), many(19, 24, i => 'f' + i), ['menu', 'pause', 'print'], ['capslock', 'numlock', 'scrolllock']]
  };
  const SIGN = {
    ctrl: 'Ctrl', shift: 'Shift', alt: 'Alt', win: 'Win', rctrl: 'Right Ctrl', rshift: 'Right Shift', ralt: 'Right Alt', rwin: 'Right Win', left: '\u2190', right: '\u2192', up: '\u2191', down: '\u2193', esc: 'Esc', tab: 'Tab', space: 'Space', enter: 'Enter',
    insert: 'Insert', delete: 'Delete', backspace: 'Backspace', home: 'Home', end: 'End', pageup: 'Page up', pagedown: 'Page down', numplus: 'Num +', numminus: 'Num \u2212', numtimes: 'Num \u00d7', numdivide: 'Num \u00f7', numdot: 'Num .',
    menu: 'Menu', pause: 'Pause', print: 'Print', capslock: 'Caps lock', numlock: 'Num lock', scrolllock: 'Scroll lock'
  };
  for (let i = 0; i < 10; i++) SIGN['num' + i] = 'Num ' + i;
  const MODS = ['ctrl', 'shift', 'alt', 'win', 'rctrl', 'rshift', 'ralt', 'rwin'];

  const known = (book, s) => (BOOK[book] || {})[s] || ALL[s] || null;
  const chord = s => s.split('+').map(k => SIGN[k] || k.toUpperCase()).join(' ');
  function keysOf(s) {
    const [, kind, rest] = /^(text|wheel|pause|hold):([^]*)$/.exec(s) || [];
    return s.startsWith('media ') ? 'Media key' : kind === 'text' ? 'Types' : kind === 'wheel' ? 'Wheel' : kind === 'pause' ? 'Waits' : kind === 'hold' ? 'Holds ' + chord(rest) : chord(s);
  }
  function nameOf(book, s) {
    const n = known(book, s), [, kind, rest] = /^(text|wheel|pause|hold):([^]*)$/.exec(s) || [];
    return n ? n[0] : kind === 'text' ? rest : kind === 'pause' ? rest + ' ms' : kind === 'wheel' ? (rest > 0 ? 'Up ' : 'Down ') + Math.abs(rest) : keysOf(s);
  }

  const api = { standing, unseen, keyOf, settle, arrange, moved, MADE, print, renew, sideways, toPad, fromPad, toStep, fromStep, engineKeys, pageKeys, match, program, ready, READY, NAMES, SHAPES, BOARD, SIGN, MODS, HARDWARE, hardName, hardPart, known, keysOf, nameOf };
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.PadBook = api;
})(typeof window === 'undefined' ? globalThis : window);
