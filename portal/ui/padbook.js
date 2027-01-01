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
  // Since format 3. The engine knows what these do by their kind; what they are on the page stands in `form`.
  const FORMS = { loop: 'slider', half: 'slider', vol: 'slider', word: 'slider', scr: 'key', mod: 'hold', ribbon: 'ring', tips: 'ring', brushes: 'key', pile: 'stick', cross: 'stick' };
  // What only the page reads: which way a half circle opens, the tool a button stands for, what it is there for, and so on.
  const OWN = ['side', 'thin', 'mid', 'mode', 'opens', 'role', 'during', 'needs', 'sub', 'lit', 'bare', 'per', 'plug', 'sec', 'does', 'abs', 'fit', 'fitw',
    // How a slider, a half circle or a ball is made. `len` and `turn` are drawn; the others are kept for a later version: notches, thickness,
    // taper, clicks, and which ball or handle.
    'n', 'tk', 'tp', 'len', 'turn', 'sn', 'kind',
    // ZBrush's brushes: `new` stands there when its computer tells them, `old` when not, and the `key` wears the one he has.
    'brush',
    // A joystick that taps its key again and again, the further it leans the faster; `s` is a tap on it at rest.
    'rush'];
  const LIES = { bar: 'tall', hbar: 'wide', dial: 'dial', touch: 'touch', mb: 'mouse', num: 'number' }, STANDS = { tall: 'bar', wide: 'hbar', dial: 'dial' };
  // Fields this page does not change yet: they are carried through as they came.
  const OTHER = ['id'];
  const cased = c => ({ steps: steps(c.s), ...(c.l ? { label: c.l } : {}) });
  const near = n => Math.min(1, Math.max(0, +(+n).toFixed(4)));

  function toPart(p) {
    const o = { ...p.other, kind: p.held ? 'hold' : KIND[p.t] || FORMS[p.t], x: near(p.x), y: near(p.y), w: near(p.w), h: near(p.h), steps: steps(p.s) };
    if (p.l) o.label = p.l;
    if (p.ic) o.icon = p.ic;
    if (FORMS[p.t]) o.form = p.t;
    if (p.job) o.job = p.job;
    if (p.only) o.only = p.only;
    if (p.wide) o.wide = { x: near(p.wide.x), y: near(p.wide.y), w: near(p.wide.w), h: near(p.wide.h) };
    const its = OWN.filter(k => p[k] != null);
    // What a newer version keeps there is not known here, and goes back as it came.
    if (its.length || p.rest) o.own = { ...p.rest, ...Object.fromEntries(its.map(k => [k, p[k]])) };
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
    else if (p.button || p.keys) { if (p.button) o.button = p.button; if (p.keys) o.keys = p.keys; }
    if (p.t === 'mod' && p.s.length) o.stays = true;
    if (p.more) o.items = p.more.map(i => ({ steps: steps(i.s), ...(i.l ? { label: i.l } : {}), ...(i.ic ? { icon: i.ic } : {}), ...(i.opens || i.at != null ? { own: { ...(i.opens ? { opens: 1 } : {}), ...(i.at != null ? { at: i.at } : {}) } } : {}) }));
    if (p.t === 'ring') o.items = [0, 1, 2, 3, 4, 5].map(i => p.items && p.items[i] && p.items[i].length ? { steps: steps(p.items[i]) } : null);
    return o;
  }

  function fromPart(o) {
    const lies = typeof o.look === 'string' ? o.look : o.look && o.look.shape;
    const t = o.form ? (FORMS[o.form] ? o.form : '') : o.kind === 'slider' ? STANDS[lies] || (o.w > o.h ? 'hbar' : 'bar') : o.kind === 'hold' ? 'btn' : o.kind === 'stick' && lies === 'touch' ? 'touch' : o.kind === 'turn' && lies === 'mouse' ? 'mb' : o.kind === 'label' && lies === 'number' ? 'num' : Object.keys(KIND).find(k => KIND[k] === o.kind);
    if (!t) return null;
    const p = { t, x: o.x, y: o.y, w: o.w, h: o.h, s: back(o.steps) };
    if (o.kind === 'hold' && !o.form) p.held = 1;
    if (o.label) p.l = o.label;
    if (o.icon) p.ic = o.icon;
    if (o.job) p.job = o.job;
    if (o.only) p.only = o.only;
    if (o.wide) p.wide = { ...o.wide };
    for (const k in o.own || {}) if (OWN.includes(k)) p[k] = o.own[k]; else (p.rest = p.rest || {})[k] = o.own[k];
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
    if (o.stays && t !== 'mod') p[t === 'shift' ? 'stay' : 'latch'] = 1;
    if (o.mouse) p.mouse = 1;
    if (o.button) p.button = o.button;
    if (o.keys) p.keys = o.keys;
    if (o.items && t !== 'ring') p.more = o.items.map(i => i ? { s: back(i.steps), ...(i.label ? { l: i.label } : {}), ...(i.icon ? { ic: i.icon } : {}), ...i.own } : { s: [] });
    else if (o.items) p.items = o.items.map(i => i ? back(i.steps) : []);
    const other = {};
    for (const k of OTHER) if (o[k] != null) other[k] = o[k];
    // More than one switch: this page draws one, so a list of them is carried through as it came.
    if (Array.isArray(o.shifted)) other.shifted = o.shifted;
    else if (o.shifted) { p.s2 = back(o.shifted.steps); if (o.shifted.label) p.l2 = o.shifted.label; }
    if (Object.keys(other).length) p.other = other;
    for (const k of ['ask', 'allowed', 'tried', 'say']) if (o[k] != null) p[k] = o[k];
    return p;
  }

  // Format 3 only when something needs it: an older device keeps the version it has of such a pad.
  const newer = (d, L) => L.length > 48 || !!d.own && Object.keys(d.own).length > 0 || !!d.look && !!d.look.corner || L.some(o => o.form || o.own || o.wide || o.only || o.job || o.look && o.look.corner || o.items && o.items.some(i => i && (i.icon || i.own)));
  const toPad = (d, L = d.parts.map(toPart)) => ({
    format: newer(d, L) ? 3 : 2, ...(d.id ? { id: d.id, version: d.version } : {}), name: d.name,
    for: { programs: d.programs || [], sites: d.sites || [], title: d.title || [] }, parts: L, ...(d.own && Object.keys(d.own).length ? { own: d.own } : {}),
    ...(d.tabs && d.tabs.length ? { tabs: d.tabs } : {}), ...(d.look && Object.keys(d.look).length ? { look: d.look } : {})
  });

  // Null when this version cannot draw it: such a pad is left alone, never saved over.
  function fromPad(o) {
    const parts = (o.parts || []).map(fromPart), f = o.for || {};
    if (parts.includes(null)) return null;
    return { id: o.id, version: o.version, name: o.name, programs: f.programs || [], sites: f.sites || [], title: f.title || [], parts, tabs: o.tabs || null, look: { ...o.look }, ...(o.own ? { own: { ...o.own } } : {}) };
  }

  // ---------- which pad belongs to what is in front: a site before its browser, then the program
  const program = app => String(app || '').toLowerCase().replace(/^.*[\\/]/, '').replace(/\.exe$/, '').replace(/^(media center) \d+$/, '$1');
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

  // What a computer said of a pad's programs: the first one that is there, '' when none is, null when it did not say (yet).
  // `told`: [{app, name}], name '' for one that is not installed.
  function installed(d, told) {
    const of = d.programs.map(p => (told || []).find(t => program(t.app) === program(p))), there = of.find(t => t && t.name);
    return there ? program(there.app) : of.length && of.every(Boolean) ? '' : null;
  }
  // Puts a program's picture on the shelf of its computer. The shelf holds 40 for each of 4 computers, and little enough for the phone's
  // store; the oldest go first. False: nothing is new.
  function shelve(shelf, from, k, png) {
    if (!k || !png || png.length > 60000 || (shelf[from] || {})[k] === png) return false;
    const mine = { ...shelf[from] };
    delete mine[k]; mine[k] = png;
    delete shelf[from]; shelf[from] = mine;
    for (const l = Object.keys(mine); l.length > 40;) delete mine[l.shift()];
    for (const l = Object.keys(shelf); l.length > 4;) delete shelf[l.shift()];
    const size = () => JSON.stringify(shelf).length;
    while (size() > 1500000) { const c = Object.keys(shelf)[0], p = Object.keys(shelf[c])[0]; delete shelf[c][p]; if (!Object.keys(shelf[c]).length) delete shelf[c]; }
    return true;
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
    'media center': { 'ctrl+r': ['Shuffle', 'swap'], 'ctrl+s': ['Stop', 'stop'], f11: ['Full screen', 'full'], 'ctrl+n': ['Next', 'next'], 'ctrl+l': ['Back', 'prev'], 'ctrl+p': ['Play', 'playpause'], 'ctrl+right': ['On'], 'ctrl+left': ['Back'] },
    vlc: { 'alt+left': ['10 s back', 'back10'], 'alt+right': ['10 s on', 'on10'], e: ['Frame', 'step'], 'shift+s': ['Snapshot', 'camera'], f: ['Full screen', 'full'], m: ['Mute', 'mute'], ']': ['Faster'], '[': ['Slower'], 'media back': ['Last', 'prev'] },
    afterfx: { j: ['Key before', 'prev'], k: ['Next key', 'next'], space: ['Play', 'playpause'], num0: ['Preview', 'eye'], f9: ['Ease', 'lazy'], 'ctrl+shift+d': ['Cut', 'knife'], p: ['Move', 'move'], s: ['Scale', 'scale'], r: ['Rotate', 'turn'], 'alt+[': ['Trim start', 'trimin'], 'alt+]': ['Trim end', 'trimout'], 'alt+shift+p': ['Key', 'key'] },
    krita: { b: ['Brush', 'brush'], e: ['Eraser', 'eraser'], p: ['Pick color', 'drop'], insert: ['New layer', 'layer'], t: ['Move', 'move'], '[': ['Smaller'], ']': ['Bigger'], i: ['Fainter'], o: ['Stronger'], 1: ['Full size', 'find'], m: ['Mirror', 'mirror'], f: ['Fill', 'fill'], g: ['Gradient', 'gradient'], c: ['Crop', 'crop'], 'ctrl+t': ['Transform', 'frame'], 'ctrl+r': ['Select', 'select'], 'ctrl+j': ['Copy layer', 'twin'], delete: ['Clear'] },
    photoshop: { b: ['Brush', 'brush'], e: ['Eraser', 'eraser'], i: ['Pick color', 'drop'], v: ['Move', 'move'], 'ctrl+alt+shift+n': ['New', 'layer'], 'ctrl+shift+n': ['Ask, then new layer', 'layer'], 'ctrl+t': ['Transform', 'handles'], '[': ['Smaller'], ']': ['Bigger'], 'ctrl+0': ['Fit', 'fit'],
      g: ['Gradient', 'gradient'], s: ['Clone', 'stamp'], o: ['Dodge', 'dodge'], x: ['Swap', 'colors'], m: ['Marquee', 'marquee'], l: ['Lasso', 'lasso'], w: ['Wand', 'wand'], c: ['Crop', 'crop'], t: ['Type', 'text'], 'ctrl+a': ['All', 'all'], 'ctrl+d': ['Deselect', 'deselect'], 'ctrl+shift+i': ['Inverse', 'inverse'], 'ctrl+j': ['To layer', 'lift'], 'alt+backspace': ['Fill', 'fill'], delete: ['Clear', 'bin'],
      'ctrl+g': ['Group', 'folder'], 'ctrl+alt+g': ['Clip', 'clip2'], 'ctrl+/': ['Lock', 'lock2'], 'ctrl+,': ['Hide', 'eye'], 'ctrl+e': ['Merge', 'merge'], 'ctrl+l': ['Levels', 'levels'], 'ctrl+m': ['Curves', 'curves'], 'ctrl+u': ['Hue', 'hue'], 'ctrl+b': ['Balance', 'balance'], 'ctrl+shift+x': ['Liquify', 'liquify'], 'ctrl+i': ['Invert', 'invert'], 'ctrl+shift+u': ['Gray', 'bw'], 'ctrl+shift+l': ['Auto', 'wand'], 'ctrl+alt+f': ['Last filter', 'again'], tab: ['Panels', 'panels'],
      'ctrl+1': ['100%', 'one'], f: ['Full', 'full'], 'ctrl+r': ['Rulers', 'rulers'], 'ctrl+;': ['Guides', 'guides'], "ctrl+'": ['Grid', 'grid'], 'ctrl+tab': ['Next file', 'docs'], 'ctrl+s': ['Save', 'save'], enter: ['Done', 'check'], esc: ['Cancel', 'close'] },
    youtube: { k: ['Play', 'playpause'], j: ['10 s back', 'back10'], l: ['10 s on', 'on10'], f: ['Full screen', 'full'], c: ['Captions', 'captions'], m: ['Mute', 'mute'], 'shift+n': ['Next', 'next'], 'shift+.': ['Faster'], 'shift+,': ['Slower'], left: ['5 s back'], right: ['5 s on'], up: ['Louder'], down: ['Quieter'] },
    jellyfin: { enter: ['OK'], backspace: ['Back', 'back'], h: ['Home', 'home'], pageup: ['Jump back', 'undo'], pagedown: ['Jump on', 'redo'], space: ['Play', 'playpause'], x: ['Stop', 'stop'], l: ['Subtitles', 'captions'], a: ['Sound', 'note'], f11: ['Full screen', 'full'], 'ctrl+f': ['Search', 'find'], w: ['Watched', 'eye'] },
    kodi: { enter: ['OK'], backspace: ['Back', 'back'], esc: ['Home', 'home'], i: ['Info', 'info'], c: ['Options', 'more'], space: ['Play', 'playpause'], x: ['Stop', 'stop'], tab: ['To the film', 'full'], t: ['Subtitles', 'captions'], 'ctrl+e': ['Movies', 'film'], 'ctrl+m': ['Music', 'note'], s: ['Power', 'power'], up: ['Up'], down: ['Down'], left: ['Left'], right: ['Right'] },
    zbrush: { q: ['Draw', 'pen'], w: ['Move', 'move'], f: ['Focus', 'focus'], 'shift+f': ['Wires', 'cube'], '[': ['Smaller'], ']': ['Bigger'], 'ctrl+d': ['Divide', 'grid9'], d: ['Finer', 'finer'], 'shift+d': ['Coarser', 'coarser'], e: ['Scale', 'scale'], r: ['Rotate', 'turn'], x: ['Mirror', 'mirror'], l: ['Lazy mouse', 'lazy'], b: ['Brushes', 'brushes'], p: ['Perspective', 'cube'], 'shift+p': ['Floor', 'grid4'], tab: ['Clean screen', 'frame'], space: ['Quick menu', 'menu9'], c: ['Pick color', 'drop'], v: ['Swap colors', 'swap'] },
    blender: { tab: ['Edit mode', 'points'], g: ['Move', 'move'], r: ['Rotate', 'turn'], s: ['Scale', 'scale'], z: ['Shading', 'shade'], e: ['Extrude', 'extrude'], i: ['Inset', 'inset'], k: ['Knife', 'knife'], 'ctrl+b': ['Bevel', 'bevel'], 'ctrl+r': ['Loop cut', 'loop'], 'shift+a': ['Add', 'cubeplus'], 'shift+d': ['Duplicate', 'twin'], h: ['Hide', 'hide'], 'alt+h': ['Show all', 'eye'], numdot: ['Focus', 'focus'], num5: ['Flat view'], num1: ['Front'], num3: ['Side'], num7: ['Top', 'top'], a: ['All', 'all'], 1: ['Points', 'points'], 2: ['Edges', 'edges'], 3: ['Faces', 'faces'], ctrl: ['Other way', 'flip'], '[': ['Smaller'], ']': ['Bigger'] }
  };
  // Said shorter where a pad lies small and the whole word does not fit on its key.
  const BRIEF = { 'To the film': 'Watch', Movies: 'Films', 'New ink layer': 'Ink', 'Full screen': 'Full', Snapshot: 'Snap', 'Repeat A\u2013B': 'A\u2013B', 'Pick color': 'Color', '10 s back': '\u221210 s', '10 s on': '+10 s', Captions: 'CC', 'Last filter': 'Again', Duplicate: 'Dupe', 'Loop cut': 'Loop', 'Next file': 'Files', 'Letter size': 'Size', 'Next key': 'Next', Shading: 'Shade', Subtitles: '', Sound: '' };
  const NAMES = { touchpad: 'Touchpad', vlc: 'VLC', kodi: 'Kodi', jellyfin: 'Jellyfin', 'media center': 'Media Center', afterfx: 'After Effects', zbrush: 'ZBrush', photoshop: 'Photoshop', krita: 'Krita', youtube: 'YouTube', blender: 'Blender' };

  // ---------- the ready pads. No key here was checked in its program yet, so every part is marked until it was tried once.
  const P = (t, x, y, w, h, s = [], more) => ({ t, x, y, w, h, s, ...more }), two = (a, b, l) => ({ up: [a], down: [b], l });
  // Four round a round thing: they fill the corners it leaves empty.
  const AT4 = (x, y, w, h, L, more, W = .33, H = .15) => L.map((s, i) => s && P('btn', i % 2 ? x + w - W : x, i > 1 ? y + h - H : y, W, H, [s], { look: { shape: 'corner' }, ...(/z$/.test(s) ? { rep: 8 } : {}), ...more })).filter(Boolean);
  const PLAY = () => [P('btn', .04, .13, .32, .17, ['media back'], { look: { shape: 'prev' } }), P('btn', .31, .05, .38, .33, ['media play'], { lit: 1, look: { shape: 'round' } }), P('btn', .64, .13, .32, .17, ['media next'], { look: { shape: 'next' } }), P('hbar', .02, .46, .96, .14, [], two('media louder', 'media quieter', 'Volume'))];
  // Keys of one family share a shape and a color, so that the eye finds the family before it reads a word.
  const KIN = (shape, color) => ({ look: { shape, color } }), GROW = KIN('soft', 'miami'), CUT = KIN('cut', 'sunset'), PICK = KIN('hex', 'ocean'), VIEW = KIN('pill', 'lagoon');
  // ---------- the same parts for both ways a pad lies: a part is one part, with a place in the tall layout and one in the wide.
  // What stands in only one of them says so.
  const alike = p => { const { x, y, w, h, look, wide, only, ...o } = p; return JSON.stringify(Object.fromEntries(Object.keys(o).sort().map(k => [k, o[k]]))); };
  const spot = p => ({ x: p.x, y: p.y, w: p.w, h: p.h });
  function join(tall, wide) {
    const left = wide.slice(), out = tall.map(p => { const i = left.findIndex(q => alike(q) === alike(p)); return i < 0 ? { ...p, only: 'tall' } : { ...p, wide: spot(left.splice(i, 1)[0]) }; });
    return out.concat(left.map(p => ({ ...p, wide: spot(p), only: 'wide' })));
  }
  const none = (x, y, w, h, l, ic, more) => P('btn', x, y, w, h, [], { l, ic, needs: 1, ...more }), mod = (x, y, w, h, l, more) => P('mod', x, y, w, h, [], { l, keys: l.toLowerCase(), ...more });
  const scrub = (x, y, w, h, s, job, more) => P('scr', x, y, w, h, s, { job, ...more }), tint = (color, shape = 'squircle') => ({ look: { shape, color } });
  const SEA = tint('ocean'), LAG = tint('lagoon'), MIA = tint('miami'), SUN = tint('sunset'), DOTS = { look: { style: 'dots' } }, SOUND = { ...two('media louder', 'media quieter', 'Volume'), s: ['media mute'] };
  // Four keys that hug a round thing, each a part of its own.
  // What a player's keys look like: each kind its own, the same on every player (padparts.js draws them).
  const KEY_ = (shape, color) => ({ look: { shape, ...(color ? { color } : {}) } }), PREV = KEY_('prev'), NEXT = KEY_('next'), GO = { lit: 1, ...KEY_('round') }, STOP = KEY_('octo', 'sunset'), FULL = KEY_('frame', 'ocean'), TALK = KEY_('bubble', 'lagoon'), SHELF = KEY_('ticket', 'miami'), MODE = KEY_('leaf', 'lagoon'), FIND = KEY_('field', 'miami');
  const HUG = (x, y, w, h, L, more) => L.map((s, i) => P('btn', i % 2 ? x + w - .12 : x, i > 1 ? y + h - .12 : y, .12, .12, [s], { look: { shape: 'corner' }, ...(/z$/.test(s) ? { rep: 8 } : {}), ...more }));
  const at = (p, x, y, w, h) => ({ ...p, x, y, w, h });
  // A player: the way along the song lies, the volume stands. More keys come from the player itself.
  // `find`: one wide key more, the lowest of all, next to the keyboard it opens.
  function player(way, along, three, sound, keys, find) {
    const b = s => P('btn', 0, 0, 0, 0, s), [l, m, n] = three.map((s, i) => ({ ...b(s), ...[PREV, GO, NEXT][i] })), W = P('hbar', 0, 0, 0, 0, [], { job: 'Time', ...along, l: way }), V_ = P('vol', 0, 0, 0, 0, sound.s, { up: sound.up, down: sound.down, l: sound.l });
    const low = find ? [.57, .15, .138] : [.61, .2, .18];
    return join([at(l, 0, .085, .273, .15), at(m, .225, 0, .34, .32), at(n, .517, .085, .273, .15), at(V_, .83, 0, .17, .56), at(W, 0, .4, .79, .13), ...keys.map((k, i) => at(k, i % 2 ? .51 : 0, low[0] + low[1] * (i >> 1), .49, low[2]))].concat(find ? [at(find, 0, .875, 1, .125)] : []),
      [at(l, 0, .11, .175, .35), at(m, .145, .01, .21, .55), at(n, .325, .11, .175, .35), at(W, 0, .66, .5, .32), at(V_, .53, 0, .11, 1), ...(find ? [...keys.map((k, i) => at(k, i % 2 ? .84 : .67, i > 1 ? .345 : 0, .16, .32)), at(find, .67, .69, .33, .31)] : keys.map((k, i) => at(k, i % 2 ? .84 : .67, i > 1 ? .515 : 0, .16, .485)))]);
  }
  const VLC = (() => {
    const jog = (x, y, w, h) => [P('half', x, y, w, h, [], { side: 'o', l: 'Time', job: 'Time', sec: 3, look: { style: 'glow' }, ...two('shift+right', 'shift+left', 'Time') }), P('btn', x + w * .22, y + h * .22, w * .56, h * .56, ['media play'], { lit: 1, look: { shape: 'round' } }), ...HUG(x, y, w, h, ['media back', 'media next', 'alt+left', 'alt+right'])];
    const vol = (x, y, w, h) => P('vol', x, y, w, h, SOUND.s, { up: SOUND.up, down: SOUND.down, l: SOUND.l }), speed = (x, y, w, h) => P('hbar', x, y, w, h, [], { ...two(']', '[', 'Speed'), look: { style: 'ticks' } });
    const L = [['e'], 0, ['shift+s'], 1, 2, ['f']], key = (i, x, y, w, h) => i === 1 ? none(x, y, w, h, 'Repeat A\u2013B', 'ab', MODE) : i === 3 ? scrub(x, y, w, h, [], 'Any shortcut', { ic: 'captions', sec: .05, ...TALK, ...two('h', 'g', 'Subtitles') }) : i === 4 ? scrub(x, y, w, h, [], 'Any shortcut', { ic: 'note', sec: .05, ...VIEW, ...two('k', 'j', 'Sound') }) : P('btn', x, y, w, h, L[i], i === 0 ? PICK : i === 2 ? GROW : FULL);
    return join([...jog(0, 0, .8, .47), vol(.83, .01, .17, .45), speed(0, .5, 1, .12), ...[0, 1, 2, 3, 4, 5].map(i => key(i, .34 * (i % 3), i > 2 ? .835 : .655, .32, .16))],
      [...jog(0, 0, .52, 1), vol(.535, 0, .1, 1), ...[0, 1, 2, 3, 4, 5].map(i => key(i, .65 + .119 * (i % 3), i > 2 ? .34 : 0, .112, .32)), speed(.65, .7, .35, .3)]);
  })();
  const AFTER = (() => {
    const time = (x, y, w, h) => [P('loop', x, y, w, h, [], { mid: 1, job: 'Time', look: { style: 'dial' }, ...two('pagedown', 'pageup', 'Time') }), ...HUG(x, y, w, h, ['j', 'k', 'ctrl+z', 'ctrl+shift+z'])], KEYS = { more: [{ l: 'Move', ic: 'move', s: ['alt+shift+p'] }, { l: 'Scale', ic: 'scale', s: ['alt+shift+s'] }, { l: 'Rotate', ic: 'turn', s: ['alt+shift+r'] }] };
    const L = [['alt+shift+p', { ...GROW, ...KEYS }], ['f9', GROW], ['ctrl+shift+d', CUT], ['p', PICK], ['s', PICK], ['r', PICK]];
    return join([...time(0, 0, .66, .39), P('btn', .69, .01, .31, .18, ['space'], VIEW), P('btn', .69, .205, .31, .18, ['num0'], VIEW), ...L.map(([s, m], i) => P('btn', .34 * (i % 3), i > 2 ? .62 : .43, .32, .165, [s], m)), P('btn', 0, .815, .49, .165, ['alt+['], CUT), P('btn', .51, .815, .49, .165, ['alt+]'], CUT)],
      [...time(0, 0, .48, 1), P('btn', .49, 0, .14, .485, ['space'], VIEW), P('btn', .49, .515, .14, .485, ['num0'], VIEW), ...L.map(([s, m], i) => P('btn', .64 + .1215 * (i % 3), i > 2 ? .515 : 0, .117, .485, [s], m))]);
  })();
  // ZBrush: the ball in the middle with an arc on both sides. One hand holds keys at the left, the other scrubs at the right. Shift,
  // Ctrl and Alt stand in this order so that one thumb between two of them holds both.
  const ZBRUSH = (() => {
    const drag = (button, keys) => ({ button, ...(keys ? { keys } : {}) });
    const orbit = (x, y, w, h, more) => [P('half', x, y, w, h, [], { side: 'l', l: 'Zoom', job: 'Zoom', ...drag('right', 'ctrl'), ...DOTS, ...more }), P('half', x, y, w, h, [], { side: 'r', job: 'Undo steps', ...two('ctrl+shift+z', 'ctrl+z', 'Undo steps'), ...DOTS, ...more }),
      P('loop', x, y, w, h, [], { l: 'Rotate', job: 'Turn view', ...drag('right'), look: { style: 'ticks' }, ...more }), P('ball', x, y, w, h, [], { job: 'Turn view', button: 'right', ...more }), ...HUG(x, y, w, h, ['f', 'shift+f', 'ctrl+z', 'ctrl+shift+z'], more)];
    const mods = (x, y, w, h, gx, gy) => [['Shift', 'Smooth'], ['Ctrl', 'Mask'], ['Alt', 'Carve']].map(([l, sub], i) => mod(x + i * gx, y + i * gy, w, h, l, { sub, tab: 0, look: { shape: 'squircle' } }));
    const tools = (x, y, w, h, gx, gy, brush) => [P('btn', x, y, w, h, ['q'], { mode: 'q', tab: 0, ...MIA, ...(brush ? { brush } : {}) }), ...[['w', 'Move', 'move', drag('right', 'alt')], ['e', 'Scale', 'scale', drag('right', 'ctrl')], ['r', 'Turn view', 'turn', drag('right')]].map(([k, job, ic, d], i) => scrub(x + (i + 1) * gx, y + (i + 1) * gy, w, h, [k], job, { l: ['Move', 'Scale', 'Rotate'][i], ic, mode: k, tab: 0, ...d, ...SEA }))];
    const OLD = p => ({ ...p, brush: 'old' });
    const size = (t, x, y, w, h, more) => P(t, x, y, w, h, [], { ...two(']', '[', 'Size'), tab: 0, ...more }), power = (t, x, y, w, h) => P(t, x, y, w, h, [], { l: 'Power', needs: 1, tab: 0 });
    // Its computer tells the brushes: they are a row under the tools, and the keys for Draw and Brushes are not needed.
    const seen = [...tools(-.203, .525, .188, .125, .203, 0).slice(1), P('btn', .609, .525, .188, .125, ['x'], { tab: 0, ...LAG }), P('btn', .812, .525, .188, .125, ['l'], { tab: 0, l: 'Lazy', ...LAG }), P('brushes', 0, .665, 1, .105, ['q'], { l: 'Brushes', mode: 'q', tab: 0 })].map(p => ({ ...p, brush: 'new', only: 'tall' }));
    return { tabs: ['Sculpt', 'Model', 'Materials'], own: { 'both.CtrlShift': 'Select', 'both.AltCtrl': 'Unmask' }, parts: [
      ...join([...orbit(.03, 0, .94, .5, { tab: 0 }), ...tools(0, .525, .235, .125, .255, 0).map(OLD), P('btn', 0, .67, .32, .1, ['b'], { tab: 0, brush: 'old', ...GROW }), P('btn', .34, .67, .32, .1, ['x'], { tab: 0, brush: 'old', ...VIEW }), P('btn', .68, .67, .32, .1, ['l'], { tab: 0, brush: 'old', l: 'Lazy', ...VIEW }), size('hbar', 0, .785, .49, .09, DOTS), power('hbar', .51, .785, .49, .09), ...mods(0, .885, .32, .115, .34, 0)],
        [...mods(0, 0, .142, .323, 0, .3385), size('bar', .15, 0, .09, 1), ...orbit(.245, 0, .51, 1, { tab: 0 }), power('bar', .77, 0, .1, 1), ...tools(.88, 0, .12, .235, 0, .255, 'key')]),
      ...seen,
      // The other pages have the ball too, as before.
      ...[1, 2].flatMap(tab => join([...orbit(.03, 0, .94, .5, { tab }), size('hbar', 0, .89, 1, .11, { ...DOTS, tab })], [...orbit(0, 0, .5, 1, { tab }), size('hbar', .53, .72, .47, .28, { ...DOTS, tab })])),
      ...[['w', GROW], ['e', GROW], ['r', GROW], ['shift+d', PICK], ['d', PICK], ['ctrl+d', PICK]].map(([s, m], i) => P('btn', .34 * (i % 3), i > 2 ? .71 : .53, .32, .155, [s], { tab: 1, ...m, wide: { x: .53 + .16 * (i % 3), y: i > 2 ? .355 : 0, w: .15, h: .33 } })),
      P('btn', 0, .53, 1, .155, ['space'], { tab: 2, ...GROW, wide: { x: .53, y: 0, w: .47, h: .33 } }), P('btn', 0, .71, .49, .155, ['c'], { tab: 2, ...CUT, wide: { x: .53, y: .355, w: .23, h: .33 } }), P('btn', .51, .71, .49, .155, ['v'], { tab: 2, ...CUT, wide: { x: .77, y: .355, w: .23, h: .33 } })] };
  })();
  const BLENDER = (() => {
    const giz = (x, y, w, h) => [P('loop', x, y, w, h, [], { l: 'Rotate', thin: 1, plug: 'v', tab: 0 }), P('giz', x, y, w, h, [], { bare: 1, tab: 0 }), ...[['snap', 'Snap', 'magnet'], ['axes', 'Axes', 'axes']].map(([does, l, ic], i) => P('btn', i ? x + w - .12 : x, y, .12, .12, [], { does, l, ic, tab: 0, look: { shape: 'corner' } })), ...HUG(x, y, w, h, ['f', 'f', 'ctrl+z', 'ctrl+shift+z'], { tab: 0 }).slice(2)];
    const keys = L => L.map(([s, x, y, w, h, m]) => P('btn', x, y, w, h, [s], { tab: 0, ...m })), ball = (x, y, w, h, tab) => P('ball', x, y, w, h, [], { button: 'middle', job: 'Turn view', tab });
    return { tabs: ['Object', 'Edit', 'Sculpt'], parts: [
      ...join([...giz(.02, .02, .96, .56), ...keys([['shift+a', .02, .585, .3, .12, GROW], ['shift+d', .35, .585, .3, .12, GROW], ['h', .68, .585, .3, .12, { hold: ['alt+h'], ...CUT }], ['numdot', .5, .73, .48, .12, VIEW], ['z', .5, .87, .48, .12, VIEW]]), ball(.02, .72, .45, .275, 0)],
        [...giz(0, 0, .52, 1), ...keys([['shift+a', .55, 0, .115, .31, GROW], ['shift+d', .55, .345, .115, .31, GROW], ['h', .55, .69, .115, .31, { hold: ['alt+h'], ...CUT }], ['numdot', .8, 0, .2, .31, VIEW], ['z', .675, 0, .115, .31, VIEW]]), ball(.675, .345, .325, .655, 0)]),
      ...[1, 2].flatMap(tab => [ball(.02, .02, .96, .46, tab), ...HUG(.02, .02, .96, .46, ['numdot', 'num7', 'ctrl+z', 'ctrl+shift+z'], { tab })]),
      ...[['e', GROW], ['i', GROW], ['ctrl+b', GROW], ['ctrl+r', CUT], ['k', CUT], ['a', PICK], ['1', { l: 'Points', ...PICK }], ['2', { l: 'Edges', ...PICK }], ['3', { l: 'Faces', ...PICK }]].map(([s, m], i) => P('btn', .02 + .33 * (i % 3), [.5, .67, .84][Math.floor(i / 3)], .3, i > 5 ? .14 : .15, [s], { tab: 1, ...m })),
      P('hbar', .02, .52, .96, .14, [], { ...two(']', '[', 'Brush size'), tab: 2, ...DOTS }), P('btn', .02, .7, .96, .15, ['ctrl'], { tab: 2, latch: 1, l: 'Carve the other way' })] };
  })();
  // Photoshop, six pages. The hold keys and Undo stand in the same place on each of them, and a hold key says what it does just now. While
  // Transform or a window is open, Undo and Redo are Cancel and Done. Which of its keys are Adobe's own word: portal/PADS.md.
  const PHOTOSHOP = (() => {
    const F = (...L) => ({ more: L.map(([l, ic, s, opens]) => ({ l, ic, s: [s], ...(opens ? { opens: 1 } : {}) })) }), tool = (k, l, ic, ...rest) => ({ mode: k, more: [{ l, ic, s: [k] }, ...rest, { l: 'Next kind', ic: 'again', s: ['shift+' + k] }] }), home = { left: ['b'] }, OPEN = l => ({ opens: l });
    const TRANS = { ...OPEN('Transform'), ...F(['Transform', 'handles', 'ctrl+t', 1], ['Again', 'again', 'ctrl+shift+t'], ['On a copy', 'copies', 'ctrl+alt+t', 1]) }, ERASE = { ...tool('e', 'Eraser', 'eraser'), ...home };
    const FRESH = F(['New', 'layer', 'ctrl+alt+shift+n'], ['Group', 'folder', 'ctrl+g'], ['Cut out', 'lift', 'ctrl+shift+j']), GROUP = F(['Group', 'folder', 'ctrl+g'], ['Ungroup', 'frame', 'ctrl+shift+g']), MERGE = F(['Down', 'merge', 'ctrl+e'], ['Visible', 'eye', 'ctrl+shift+e'], ['Stamp all', 'stamp', 'ctrl+alt+shift+e'], ['Delete', 'bin', 'delete']);
    const FILL = F(['Front', 'fill', 'alt+backspace'], ['Back', 'colors', 'ctrl+backspace'], ['Choose', 'menu9', 'shift+f5', 1]), UN = F(['Deselect', 'deselect', 'ctrl+d'], ['Reselect', 'marquee', 'ctrl+shift+d']), SAVE = F(['Save', 'save', 'ctrl+s'], ['Save as', 'docs', 'ctrl+shift+s', 1], ['For web', 'link', 'ctrl+alt+shift+s', 1]);
    const LEVELS = F(['Levels', 'levels', 'ctrl+l', 1], ['Auto', 'wand', 'ctrl+shift+l'], ['As last', 'again', 'ctrl+alt+l', 1]), CURVES = F(['Curves', 'curves', 'ctrl+m', 1], ['As last', 'again', 'ctrl+alt+m', 1]), HUE = F(['Hue', 'hue', 'ctrl+u', 1], ['Gray', 'bw', 'ctrl+shift+u'], ['As last', 'again', 'ctrl+alt+u', 1]);
    // Every way two layers can mix, in the five groups of Photoshop's own list. A few have no key.
    const BLEND = [['Normal', 'n'], ['Dissolve', 'i'], ['Hue', 'u', 3], ['Saturation', 't'], ['Color', 'c'], ['Luminosity', 'y'], ['Darken', 'k', 7], ['Multiply', 'm'], ['Color burn', 'b'], ['Linear burn', 'a'], ['Darker color', ''], ['Lighten', 'g', 14], ['Screen', 's'], ['Color dodge', 'd'], ['Add', 'w'], ['Lighter color', ''], ['Overlay', 'o', 21], ['Soft light', 'f'], ['Hard light', 'h'], ['Vivid light', 'v'], ['Linear light', 'j'], ['Pin light', 'z'], ['Hard mix', 'l'], ['Difference', 'e', 28], ['Exclusion', 'x'], ['Subtract', ''], ['Divide', '']];
    let place = 0;
    const WAYS = { l: 'Blending', more: BLEND.map(([l, k, to]) => { place = to != null ? to : place; return { l, s: k ? ['shift+alt+' + k] : [], at: place++ }; }) }, TENTHS = { abs: 1, more: [1, 2, 3, 4, 5, 6, 7, 8, 9, 0].map(n => ({ s: [String(n)] })) };
    const row = (tab, x, y, w, h, g, L) => L.map(([s, m], i) => typeof s === 'function' ? { ...s(x + i * (w + g), y, w, h), tab } : P('btn', x + i * (w + g), y, w, h, [s], { tab, ...m }));
    const zoom = (x, y, w, h) => scrub(x, y, w, h, [], 'Zoom', { ic: 'find', per: 40, ...two('ctrl+=', 'ctrl+-', 'Zoom'), ...SEA }), turn = (x, y, w, h) => scrub(x, y, w, h, [], 'Turn view', { ic: 'turn', l: 'Rotate', button: 'left', left: ['r'], ...SEA });
    const slide = (l, ic, up, down, m) => (x, y, w, h) => scrub(x, y, w, h, [], 'Any shortcut', { ic, ...two(up, down, l), ...m }), lack = (l, ic, m) => (x, y, w, h) => none(x, y, w, h, l, ic, m);
    const LETTER = slide('Letter size', 'caps', 'ctrl+shift+.', 'ctrl+shift+,', MIA), TYPE = [slide('Tracking', 'kern', 'alt+right', 'alt+left', SUN), slide('Leading', 'lead', 'alt+down', 'alt+up', SUN), slide('Baseline', 'lineup', 'alt+shift+up', 'alt+shift+down', SUN)];
    const FACES = [['ctrl+shift+b', { l: 'Bold', ic: 'bold', ...SEA }], ['ctrl+shift+i', { l: 'Italic', ic: 'italic', ...SEA }], ['ctrl+shift+u', { l: 'Under', ic: 'under', ...SEA }], ['ctrl+shift+k', { l: 'Caps', ic: 'caps', ...SEA }]], LINES = [['ctrl+shift+l', { l: 'Left', ic: 'left', ...LAG }], ['ctrl+shift+c', { l: 'Center', ic: 'center', ...LAG }], ['ctrl+shift+r', { l: 'Right', ic: 'right', ...LAG }]];
    const SELECT = [['m', { ...tool('m', 'Marquee', 'marquee'), ...MIA }], ['l', { ...tool('l', 'Lasso', 'lasso'), ...MIA }], ['w', { ...tool('w', 'Wand', 'wand'), ...MIA }], ['c', { mode: 'c', ...MIA }]], MARK = [['ctrl+a', SEA], ['ctrl+d', { ...UN, ...SEA }], ['ctrl+shift+i', SEA]], CUTS = [['ctrl+j', GROW], ['alt+backspace', { ...FILL, ...GROW }], ['delete', CUT]];
    const SEE = [['ctrl+0', SEA], ['ctrl+1', SEA], ['f', SEA]], HELP = [['ctrl+r', LAG], ['ctrl+;', LAG], ["ctrl+'", LAG], [lack('Snap', 'snap', LAG)]], FILES = [['tab', MIA], ['ctrl+tab', MIA], ['ctrl+s', { ...SAVE, ...MIA }]], ADJUST = [['ctrl+l', { ...LEVELS, ...OPEN('Levels'), ...SUN }], ['ctrl+m', { ...CURVES, ...OPEN('Curves'), ...SUN }], ['ctrl+u', { ...HUE, ...OPEN('Hue'), ...SUN }], ['ctrl+b', { ...OPEN('Balance'), ...SUN }], ['ctrl+shift+x', { ...OPEN('Liquify'), ...MIA }]];
    const tips = (x, y, w, h) => P('tips', x, y, w, h, [], { tab: 0, l: 'Brushes', needs: 1, more: [1, 2, 3, 4, 5].map(n => ({ l: 'Brush ' + n, s: [] })) }), size = (x, y, w, h) => P('hbar', x, y, w, h, [], { tab: 0, ...two(']', '[', 'Size'), ...DOTS }), clear = (tab, sub, x, y, w, h) => P('hbar', x, y, w, h, [], { tab, l: 'Opacity', sub, ...TENTHS }), soft = (x, y, w, h) => P('word', x, y, w, h, [], { tab: 0, per: .25, ...two('shift+[', 'shift+]', 'Soft') });
    const pile = (x, y, w, h) => P('pile', x, y, w, h, [], { tab: 2, up: ['alt+]'], down: ['alt+['], right: [']'], left: ['['], l: 'Layer', sub: 'Move layer' }), ribbon = (x, y, w, h) => P('ribbon', x, y, w, h, [], { tab: 2, ...WAYS });
    const HOLDS = ['Space', 'Shift', 'Ctrl', 'Alt'], hold = (l, x, y, w, h) => mod(x, y, w, h, l, { look: { shape: 'squircle', ...(l === 'Alt' ? { color: 'miami' } : {}) } }), undo = (s, x, y, w, h, more) => P('btn', x, y, w, h, [s], { rep: 8, look: { shape: 'squircle' }, ...more }), end = (yes, x, y, w, h) => P('btn', x, y, w, h, [yes ? 'enter' : 'esc'], { during: 'busy', role: yes ? 1 : -1, look: { shape: 'squircle' } });
    const LAYER = { new: ['ctrl+alt+shift+n', { ...FRESH, ...GROW }], copy: ['ctrl+j', { l: 'Duplicate', ic: 'copies', ...GROW }], mask: lack('Mask', 'mask', GROW), merge: ['ctrl+e', { ...MERGE, ...CUT }] };
    const tall = [
      ...row(0, 0, 0, .235, .135, .02, [['b', { ...tool('b', 'Brush', 'brush'), ...MIA }], ['e', { ...ERASE, ...MIA }], ['g', { ...tool('g', 'Gradient', 'gradient'), ...home, ...MIA }], ['s', { mode: 's', ...home, ...F(['Clone', 'stamp', 's'], ['Heal', 'heal', 'j'], ['Next kind', 'again', 'shift+s']), ...MIA }]]),
      ...row(0, 0, .155, .235, .135, .02, [['o', { ...tool('o', 'Dodge', 'dodge'), ...home, ...MIA }], ['x', { ...F(['Swap', 'colors', 'x'], ['Black, white', 'bw', 'd']), ...SUN }], ['ctrl+t', { ...TRANS, ...SEA }], [zoom]]), tips(0, .322, 1, .115), size(0, .458, 1, .115), clear(0, 'Flow', 0, .59, .6, .115), soft(.64, .59, .36, .115),
      ...row(1, 0, 0, .235, .155, .02, SELECT), ...row(1, 0, .175, .32, .12, .02, MARK), ...row(1, 0, .312, .32, .12, .02, CUTS), P('cross', 0, .455, .4, .245, [], { tab: 1, up: ['up'], down: ['down'], left: ['left'], right: ['right'], l: 'Nudge' }), P('btn', .44, .455, .56, .115, ['ctrl+t'], { tab: 1, ...TRANS, ...PICK }), { ...zoom(.44, .585, .56, .115), tab: 1 },
      pile(0, 0, .29, .45), ...[LAYER.new, LAYER.copy, ['ctrl+g', { ...GROUP, ...SEA }], [LAYER.mask], ['ctrl+alt+g', SEA], ['ctrl+/', SEA], ['ctrl+,', SEA], LAYER.merge, ['ctrl+t', { ...TRANS, ...SEA }]].flatMap((k, i) => row(2, .32 + .23 * (i % 3), .155 * Math.floor(i / 3), .22, .14, 0, [k])), ribbon(0, .485, 1, .095), clear(2, 'Fill', 0, .59, 1, .11),
      ...ADJUST.concat([['ctrl+i', SEA], ['ctrl+shift+u', SEA], ['ctrl+shift+l', SEA], ['ctrl+alt+f', MIA]]).flatMap((k, i) => row(3, .34 * (i % 3), .18 * Math.floor(i / 3), .32, .16, 0, [k])), { ...zoom(0, .555, .32, .135), tab: 3 }, { ...turn(.34, .555, .32, .135), tab: 3 }, P('btn', .68, .555, .32, .135, ['tab'], { tab: 3, ...LAG }),
      P('btn', 0, 0, .32, .145, ['t'], { tab: 4, mode: 't', ...MIA }), { ...LETTER(.34, 0, .66, .145), tab: 4 }, ...row(4, 0, .165, .235, .125, .02, FACES), ...row(4, 0, .31, .32, .12, .02, LINES), ...row(4, 0, .45, .32, .24, .02, TYPE.map(t => [t])),
      { ...zoom(0, 0, .49, .2), tab: 5 }, { ...turn(.51, 0, .49, .2), tab: 5 }, ...row(5, 0, .22, .235, .14, .02, SEE.concat([[lack('Flip', 'flip', SEA)]])), ...row(5, 0, .38, .235, .14, .02, HELP), ...row(5, 0, .54, .32, .15, .02, FILES)];
    // The right side of the wide layout, the same on every page but for its first key.
    const side = (tab, first) => [...row(tab, .81, 0, .19, .235, 0, [first]), P('btn', .81, .255, .19, .235, ['ctrl+t'], { tab, during: 'idle', ...TRANS, ...SEA })], Z = [zoom], g = .0117;
    const wide = [
      tips(.17, 0, .62, .3), size(.17, .33, .62, .32), clear(0, 'Flow', .17, .68, .37, .32), soft(.56, .68, .23, .32), ...side(0, ['e', { ...ERASE, ...MIA }]),
      ...row(1, .17, 0, .146, .323, g, SELECT), ...row(1, .17, .3385, .199, .323, g, MARK), ...row(1, .17, .677, .199, .323, g, CUTS), ...side(1, Z),
      pile(.165, 0, .2, 1), ...row(2, .375, 0, .13, .323, .01, [LAYER.new, LAYER.copy, [LAYER.mask]]), ribbon(.375, .345, .415, .3), clear(2, 'Fill', .375, .68, .415, .32), ...side(2, LAYER.merge),
      ...row(3, .17, 0, .146, .485, g, ADJUST.slice(0, 4)), ...row(3, .17, .515, .146, .485, g, [['ctrl+i', SEA], ['ctrl+shift+u', SEA], ADJUST[4], ['ctrl+alt+f', MIA]]), ...side(3, Z),
      ...row(4, .17, 0, .146, .323, g, FACES), ...row(4, .17, .3385, .199, .323, g, LINES), ...row(4, .17, .677, .146, .323, g, [LETTER, ...TYPE].map(t => [t])), ...side(4, ['t', { mode: 't', ...MIA }]),
      ...row(5, .17, 0, .146, .323, g, SEE.concat([[turn]])), ...row(5, .17, .3385, .146, .323, g, HELP), ...row(5, .17, .677, .199, .323, g, FILES), ...side(5, Z)];
    const every = join([undo('ctrl+z', 0, .72, .49, .115, { during: 'idle' }), undo('ctrl+shift+z', .51, .72, .49, .115, { during: 'idle' }), undo('ctrl+z', 0, .72, .32, .115, { during: 'busy' }), end(0, .34, .72, .32, .115), end(1, .68, .72, .32, .115), ...HOLDS.map((l, i) => hold(l, .255 * i, .855, .235, .145))],
      [...HOLDS.map((l, i) => hold(l, 0, .255 * i, .15, .235)), undo('ctrl+z', .81, .51, .19, .235, { during: 'idle' }), undo('ctrl+z', .81, .51, .19, .235, { during: 'busy' }), undo('ctrl+shift+z', .81, .765, .19, .235, { during: 'idle' }), end(0, .81, .765, .19, .235), end(1, .81, .255, .19, .235)]);
    const say = { 0: 'Shift Line,Ctrl Move,Alt pipette,Space Pan', 1: 'Shift Add,Ctrl Move,Alt Subtract,AltShift Intersect,Space Pan', 2: 'Shift Several,Ctrl Pick it,Alt Copy,Space Pan', 3: 'Shift Line,Ctrl Move,Alt Reset,Space Pan', 4: 'Shift Select,Ctrl Move,Alt Fine,Space Pan', 5: 'Shift Line,Ctrl Move,Alt Out,Space Pan', Transform: 'Shift Stretch,Ctrl Distort,Alt Center,AltShift Both,AltCtrlShift Perspective,Space Pan' };
    return { tabs: ['Paint', 'Select', 'Layers', 'Adjust', 'Type', 'View'], parts: join(tall, wide).concat(every), own: { ...Object.fromEntries(['brush', 'marquee', 'layer', 'hue', 'text', 'eye'].map((ic, i) => ['tab.' + i, ic])), ...Object.fromEntries(Object.entries(say).flatMap(([t, l]) => l.split(',').map(q => [t + '.' + q.split(' ')[0], q.split(' ').slice(1).join(' ')]))) } };
  })();
  // The remote of a home theater: a joystick whose tap is OK, what a thumb wants next at its corners, then the film, then the places.
  // Corners, from the upper left: [about it, its options, back, home]. Back and Home lie under the thumb.
  const theater = (corners, keys, one) => {
    const ring = (x, y, w, h) => [P('stick', x, y, w, h, ['enter'], { rush: 1, up: ['up'], down: ['down'], left: ['left'], right: ['right'] }), ...HUG(x, y, w, h, corners)];
    const vol = (x, y, w, h) => P('vol', x, y, w, h, SOUND.s, { up: SOUND.up, down: SOUND.down, l: SOUND.l }), B_ = (q, x, y, w, h) => P('btn', x, y, w, h, [q[0]], q[1]);
    const go = (c, y, r, w, h, a, b) => [P('btn', a, y + (r - h) / 2, w, h, ['media back'], PREV), P('btn', c - .17, y, .34, r, ['space'], GO), P('btn', b - w, y + (r - h) / 2, w, h, ['media next'], NEXT)];
    const six = (x, y, w, h, kw, kh) => keys.map((q, i) => B_(q, x + (w - kw) / 2 * (i % 3), y + (h - kh) * Math.floor(i / 3), kw, kh));
    const small = [P('btn', .607, .065, .133, .28, ['media back'], PREV), P('btn', .7135, .01, .175, .39, ['space'], GO), P('btn', .863, .065, .133, .28, ['media next'], NEXT)];
    return join([...ring(0, 0, .8, .5), vol(.83, .01, .17, .48), ...go(.5, .525, .19, .3, .13, .055, .945), ...six(0, .735, 1, .26, .32, .125)], [...ring(0, 0, .48, 1), vol(.495, 0, .09, 1), ...small, ...six(.607, .435, .389, .565, .122, .27)]);
  };
  const OFF = KEY_('round', 'sunset');
  const KODI = theater(['i', 'c', 'backspace', 'esc'], [['x', STOP], ['t', TALK], ['tab', FULL], ['ctrl+e', SHELF], ['ctrl+m', SHELF], ['s', OFF]]);
  // The same remote for Jellyfin's own program on the computer, by the keys it says it has (resources/inputmaps/keyboard.json).
  const JELLY = theater(['pageup', 'pagedown', 'backspace', 'h'], [['x', STOP], ['l', TALK], ['a', KEY_('pill', 'lagoon')], ['f11', FULL], ['ctrl+f', FIND], ['w', SHELF]]);
  const READY = {
    // A touchpad is a pad like any other, and the one for everything that has none of its own.
    touchpad: { programs: [], parts: [P('touch', .02, .02, .96, .8), P('mb', .02, .85, .37, .13, [], { button: 'left' }), P('mb', .41, .85, .18, .13, [], { button: 'middle' }), P('mb', .61, .85, .37, .13, [], { button: 'right' })] },
    krita: { parts: [P('dial', .02, .02, .46, .36, [], two(']', '[', 'Size')), P('bar', .53, .02, .17, .5, [], two('o', 'i', 'Strength')), P('btn', .76, .02, .22, .15, ['ctrl+z'], { rep: 8, s2: ['ctrl+s'] }), P('btn', .76, .19, .22, .15, ['ctrl+shift+z'], { rep: 8, s2: ['1'] }), P('btn', .76, .36, .22, .15, ['p'], { s2: ['m'], ...PICK }), P('btn', .02, .42, .22, .14, ['b'], GROW), P('btn', .27, .42, .22, .14, ['e'], { s2: ['delete'], ...CUT }), P('btn', .02, .6, .47, .14, ['insert', 'b'], { l: 'New ink layer', ic: 'layerplus', hold: ['ctrl+j'], ...GROW }), P('shift', .02, .82, .47, .15), P('ring', .55, .58, .43, .4, [], { l: 'Tools', items: [['t'], ['ctrl+t'], ['ctrl+r'], ['f'], ['g'], ['c']] })].map((p, i) => { const [x, y, w, h] = [[0, 0, .27, .68], [.29, 0, .09, 1], [.765, 0, .11, .31], [.765, .345, .11, .31], [.765, .69, .11, .31], [0, .72, .125, .28], [.14, .72, .125, .28], [.89, 0, .11, .48], [.89, .52, .11, .48], [.4, .02, .34, .98]][i]; return { ...p, wide: { x, y, w, h } }; }) },
    photoshop: PHOTOSHOP,
    youtube: { sites: ['YouTube'], programs: [], parts: player('Along the video', { ...two('right', 'left'), sec: 5 }, [['j'], ['k'], ['l']], { ...two('up', 'down', 'Volume'), s: ['m'] }, [P('btn', 0, 0, 0, 0, ['shift+n'], SHELF), scrub(0, 0, 0, 0, [], 'Speed', { ...KEY_('hex', 'ocean'), ic: 'clock', l: 'Speed', ...two('shift+.', 'shift+,', 'Speed') }), P('btn', 0, 0, 0, 0, ['c'], TALK), P('btn', 0, 0, 0, 0, ['f'], FULL)], P('btn', 0, 0, 0, 0, [], { ...FIND, does: 'search', l: 'Search', ic: 'find' })) },
    'media center': { parts: player('Along the song', two('ctrl+right', 'ctrl+left'), [['media back'], ['media play'], ['media next']], SOUND, [P('btn', 0, 0, 0, 0, ['ctrl+r'], MODE), none(0, 0, 0, 0, 'Repeat', 'again', MODE), P('btn', 0, 0, 0, 0, ['ctrl+s'], STOP), P('btn', 0, 0, 0, 0, ['f11'], FULL)]) },
    vlc: { parts: VLC },
    kodi: { parts: KODI },
    jellyfin: { programs: ['jellyfin media player', 'jellyfinmediaplayer', 'jellyfin desktop', 'jellyfin-desktop', 'jellyfin'], parts: JELLY },
    afterfx: { parts: AFTER },
    zbrush: ZBRUSH,
    blender: BLENDER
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
  const MADE = {jellyfin: 'wx6age', krita: '906dp4 19wjnoj xi5rj0 1v0x6u0', photoshop: 'ne1m0t l0b60r 127kba7 1ic9w25', youtube: 'kpjzpo hv6q28 pv7g94 9mh89p 1bs3v0g', zbrush: '1rxbncm 7r8hm7 gfm5vd 1vot4ef', blender: 'p83vp7 cxbq0e 1crgdx8 1aw9btw 1m1j5nb t9ovzl', touchpad: 'x0viz4', 'media center': 'r896xi 1mq8mmq cd61x0', vlc: '1pdr8js ixeyro', kodi: '12gy38s gkmmw9', afterfx: '2iw0pl 621m3d'};
  // A pad made from a ready one that was saved without its places being written down (another device, an older version): its round things
  // still stand exactly where the ready pad has them, all in one place, and are laid out as there. bake() moves every one of them or says `fit`.
  function unlaid(d, key) {
    if (!d.parts.some(p => p.wide || p.only) || d.parts.some(p => p.fit || p.fitw)) return false;
    const round = d => d.parts.filter(p => /^(loop|half|ball)$/.test(p.t)), its = round(ready(key)), same = (p, q) => q.t === p.t && q.tab == p.tab && ['x', 'y', 'w', 'h'].every(k => Math.abs(p[k] - q[k]) < .0006);
    return round(d).some(p => its.some(q => same(p, q)));
  }
  // Whether what the computer plays is the player of this pad: it is in front, and its window carries the title of what is heard.
  const playsHere = (d, front, heard) => { const t = String(heard && heard.title || '').trim().toLowerCase(); return !!front && t.length > 2 && heard.length > 0 && String(front.title || '').toLowerCase().includes(t) && match([d], front.app, front.title) === d; };
  function print(d) {
    const sort = v => Array.isArray(v) ? v.map(sort) : v && typeof v === 'object' ? Object.fromEntries(Object.keys(v).sort().map(k => [k, sort(v[k])])) : typeof v === 'number' ? Math.round(v * 1000) / 1000 : v;
    const c = toPad(fromPad(JSON.parse(JSON.stringify(toPad(d))))), s = JSON.stringify(sort([c.parts.map(({ tried, allowed, ask, guess, id, ...p }) => p), c.tabs || 0, c.look || 0].concat(c.own || [])));
    let h = 5381;
    for (let i = 0; i < s.length; i++) h = (h * 33 ^ s.charCodeAt(i)) >>> 0;
    return h.toString(36);
  }
  // The id a ready pad gets when it becomes his: always the same one, on every device, so that saving it twice makes no second pad.
  // `n`: he deleted the ones before.
  function readyId(key, n = 0) {
    let out = '';
    for (let k = 0; k < 4; k++) { let h = 0x811c9dc5 ^ k; for (const c of `joyportal ready pad ${key} ${n} ${k}`) h = Math.imul(h ^ c.charCodeAt(0), 0x01000193) >>> 0; h ^= h >>> 15; h = Math.imul(h, 0x85ebca6b) >>> 0; h ^= h >>> 13; out += (h >>> 0).toString(16).padStart(8, '0'); }
    return out;
  }
  // The pads in `list` that stand for this ready one: with any of them it is not shown any more.
  const isPlain = d => !d.programs.length && !d.sites.length && !d.controller && d.parts.some(p => p.t === 'touch');
  const standsFor = (list, r) => list.filter(d => r.programs.length || r.sites.length ? d.programs.slice(0, 1).some(p => r.programs.some(q => program(q) === program(p))) || d.sites.some(s => r.sites.includes(s)) : isPlain(d));
  // Saves a ready pad under its own id. A deleted one keeps its id for Undo, so the next number is taken.
  async function saveReady(d, save) {
    for (let n = 0; n < 30; n++) {
      try { return await save({ ...toPad(d), id: readyId(d.ready, n) }); } catch (x) { if (x.pad || !/^This pad was changed on /.test(x.message)) throw x; }
    }
    return save(toPad(d));
  }
  // The same pad with the newest layout, marked as not saved yet; or null when it is his own or up to date.
  function renew(d, key) {
    if (!d.id || !MADE[key]) return null;
    const p = print(d), n = ready(key);
    return MADE[key].split(' ').includes(p) && p !== print(n) ? { ...d, parts: n.parts, tabs: n.tabs || null, look: { ...n.look }, ...(n.own ? { own: n.own } : {}), stale: 1 } : null;
  }

  function ready(key) {
    const r = READY[key];
    return r ? { name: NAMES[key], programs: r.programs || [key], sites: r.sites || [], title: [], tabs: r.tabs ? r.tabs.slice() : null, look: {}, ...(r.own ? { own: { ...r.own } } : {}), ready: key, parts: copy(r.parts).map(p => p.s.length || p.up || p.items || p.more ? { ...p, guess: 1 } : p) } : null;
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
  // What a button can be given in a program, and what every one of them knows: [step, name, icon]. `all`: those without a picture too.
  const jobsOf = (book, all) => { const own = Object.entries(BOOK[book] || {}), seen = new Set(own.map(e => e[1][0])); return own.concat(Object.entries(ALL).filter(([s, n]) => !seen.has(n[0]) && !(BOOK[book] || {})[s])).filter(e => all || e[1][1]).map(([s, [n, i]]) => [s, n, i || '']); };
  const chord = s => s.split('+').map(k => SIGN[k] || k.toUpperCase()).join(' ');
  function keysOf(s) {
    const [, kind, rest] = /^(text|wheel|pause|hold):([^]*)$/.exec(s) || [];
    return s.startsWith('media ') ? 'Media key' : kind === 'text' ? 'Types' : kind === 'wheel' ? 'Wheel' : kind === 'pause' ? 'Waits' : kind === 'hold' ? 'Holds ' + chord(rest) : chord(s);
  }
  function nameOf(book, s) {
    const n = known(book, s), [, kind, rest] = /^(text|wheel|pause|hold):([^]*)$/.exec(s) || [];
    return n ? n[0] : kind === 'text' ? rest : kind === 'pause' ? rest + ' ms' : kind === 'wheel' ? (rest > 0 ? 'Up ' : 'Down ') + Math.abs(rest) : keysOf(s);
  }

  // The words of a search as they go over: at most 400 bytes, cut between letters.
  const short = t => { let s = String(t).trim(); while (new TextEncoder().encode(s).length > 400) s = [...s].slice(0, -1).join(''); return s.trim(); };
  // Whether all that this part presses is what a ready pad of ours presses in that program: then nobody has to be asked. What Joybot,
  // a friend or a file brings along is asked about as before.
  const stepLists = (v, out = []) => {
    if (Array.isArray(v)) { if (v.length && v.every(s => typeof s === 'string')) out.push(v.join('\n')); else v.forEach(q => stepLists(q, out)); }
    else if (v && typeof v === 'object') for (const k in v) if (k !== 'say') stepLists(v[k], out);
    return out;
  };
  const oursOf = {};
  const ours = (k, p) => { if (!READY[k]) return false; const L = oursOf[k] || (oursOf[k] = new Set(stepLists(READY[k].parts))); return stepLists(p).every(l => L.has(l)); };
  const api = { ours, short, standing, unseen, keyOf, settle, arrange, moved, MADE, print, unlaid, playsHere, BRIEF, renew, readyId, isPlain, standsFor, saveReady, installed, shelve, sideways, toPad, fromPad, toStep, fromStep, engineKeys, pageKeys, match, program, join, spot, ready, READY, NAMES, SHAPES, BOARD, SIGN, MODS, HARDWARE, hardName, hardPart, known, jobsOf, keysOf, nameOf };
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.PadBook = api;
})(typeof window === 'undefined' ? globalThis : window);
