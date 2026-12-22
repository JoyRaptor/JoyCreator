/* The starters review page: the walk-through's picker at phone size, the poses, the marks, the pose sheet.
 * Every picture of a character on this page comes out of the pilot's own solver (AL.Inputs -> AL.Solver -> AL.GL): the page only
 * says "hand here", "walk there", "this mood", exactly as a finger or a take would.
 */
(function () {
  'use strict';
  var AL = window.AL, ST = window.ST, KEY = 'ava-i2-starter-picks-v1';
  function $(id) { return document.getElementById(id); }
  function el(tag, cls, text) { var e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; }
  var HUES = [['as-drawn', 'As drawn', 0], ['sunny', 'Sunny', 40], ['moss', 'Moss', 100], ['sea', 'Sea', 180], ['plum', 'Plum', 260]];
  var POSES = [['idle', 'Idle'], ['wave', 'Wave'], ['walk', 'Walk'], ['up', 'Arms up'], ['blink', 'Blink'], ['happy', 'Happy'], ['sad', 'Sad'], ['talk', 'Talking']];
  var ASK = ['First, a body. Which one?', 'Now a face for it.', 'Last, its colours.', 'Done. It already moves: play with it, or change anything in Set up.'];
  var MARKS = [['keep', 'Keep'], ['change', 'Change'], ['drop', 'Drop']];
  var state = { body: 'puddle', face: null, hue: 0, step: 0, pose: 'idle', marks: {}, notes: {} };
  var thumbs = {}, UP = 2.3;                       // arms up: a wide V, hands beside the head, not over the face

  /* ── one character being performed ── */
  function Actor(ch) { this.ch = ch; this.app = { ch: ch, mode: 'stage' }; this.inp = new AL.Inputs(this.app); this.app.inp = this.inp; this.solver = new AL.Solver(ch); this.t = 0; this.dir = 1; this.blinkAt = 0; }
  Actor.prototype.step = function (dt, pre, post) { this.t += dt; if (pre) pre(this); var S = this.S = this.inp.step(dt); if (post) post(S, this); return (this.out = this.solver.eval(S, { live: true, dt: dt })); };
  function limbOf(ch, role) { var set = AL.firstRole(ch.root, role), k = set && set.kids && set.kids[0]; return k && k.limb; }
  /** where a hand should be, for an arm held at this angle (0 = straight down, PI = straight up, always out to its own side) */
  function reach(a, role, ang, k) {
    var l = limbOf(a.ch, role); if (!l) return null;
    var len = Math.hypot(l.c.x - l.a.x, l.c.y - l.a.y) * (k || 1), sg = l.a.x >= 256 ? 1 : -1, r = a.inp.S.root || { x: 0, y: 0 };
    return { x: l.a.x + sg * Math.sin(ang) * len + r.x, y: l.a.y + Math.cos(ang) * len + r.y };
  }
  function trig(ch, name) { var t = (ch.triggers || []).filter(function (q) { return q.name === name; })[0]; return t ? t.id : null; }
  /** start a pose: everything back to rest, then whatever the pose switches on once */
  function enter(a, pose) {
    var inp = a.inp; inp.resetPose(); inp.talking = false; inp.setMood('Neutral'); a.dir = 1;
    if (pose === 'happy') { inp.setMood('Cheery'); if (trig(a.ch, 'Smile')) inp.setTrig(trig(a.ch, 'Smile'), true); }
    if (pose === 'sad') { inp.setMood('Sad'); if (trig(a.ch, 'Frown')) inp.setTrig(trig(a.ch, 'Frown'), true); }
    if (pose === 'talk') inp.talking = true;
  }
  /** what a pose asks for on every frame */
  function drive(a, pose) {
    var p = a.inp.pose, w = a.inp.walker;
    if (pose !== 'walk') w.tx = 0;                                   // any other pose is done standing in the middle
    if (pose === 'wave') p.handL = reach(a, 'armL', 2.45 + 0.3 * Math.sin(a.t * 9));
    else if (pose === 'up') { p.handL = reach(a, 'armL', UP + 0.07 * Math.sin(a.t * 3)); p.handR = reach(a, 'armR', UP + 0.07 * Math.sin(a.t * 3 + 1)); }
    else if (pose === 'walk') { w.tx = a.dir * 84; if (Math.abs(w.x - w.tx) < 5) a.dir = -a.dir; }
    else if (pose === 'blink' && a.t - a.blinkAt > 0.85) { a.blinkAt = a.t; a.inp.blinkNow(); }
  }

  /* ── the stage ── */
  var stage = { c: null, G: null, actor: null, s: 1, ox: 0, oy: 0, dpr: 1, seen: true, last: 0 };
  function fitStage() {
    var r = $('stage').getBoundingClientRect(); if (!r.width) return;
    stage.dpr = Math.min(3, window.devicePixelRatio || 1); stage.c.width = Math.round(r.width * stage.dpr); stage.c.height = Math.round(r.height * stage.dpr);
    stage.s = (r.height - 54 - 8) / ST.GROUND; stage.oy = 8; stage.ox = r.width / 2 - 256 * stage.s;
    $('ground').style.top = (stage.oy + ST.GROUND * stage.s) + 'px';
  }
  function frame(now) {
    requestAnimationFrame(frame);
    var dt = Math.min(0.05, Math.max(0.001, (now - stage.last) / 1000)); stage.last = now;
    if (!stage.actor || document.hidden || !stage.seen) return;
    var out = stage.actor.step(dt, function (a) { drive(a, state.pose); });
    stage.G.draw(out.items, { s: stage.s * stage.dpr, ox: stage.ox * stage.dpr, oy: stage.oy * stage.dpr }, null, out.colour);
  }
  function faceOf() { return state.face || ST.body[state.body].face; }
  function setChar() {
    var ch = ST.make(state.body, state.face); ST.recolour(ch, state.hue);
    stage.actor = new Actor(ch); enter(stage.actor, state.pose);
    var B = ST.body[state.body], F = ST.face[faceOf()], hue = HUES.filter(function (h) { return h[2] === state.hue; })[0];
    $('wears').innerHTML = ''; $('wears').appendChild(document.createTextNode(B.name + ' body, ' + F.name + '\u2019s face')); $('wears').appendChild(el('small', '', 'Colours: ' + hue[1]));
    save(); paintLine();
  }
  function paintPoses() {
    var box = $('poses'); box.innerHTML = '';
    POSES.forEach(function (p) {
      var b = el('button', 'chip' + (state.pose === p[0] ? ' on' : ''), p[1]); b.type = 'button'; b.title = p[1] + ': pose it with the app\u2019s rig'; b.setAttribute('aria-pressed', state.pose === p[0]);
      b.onclick = function () { state.pose = p[0]; if (stage.actor) enter(stage.actor, p[0]); paintPoses(); };
      box.appendChild(b);
    });
  }

  /* ── Joybot's bubble: the three questions ── */
  function hueOf(hex, deg) { var c = document.createElement('canvas'); c.width = c.height = 1; var g = c.getContext('2d'); g.fillStyle = hex; g.fillRect(0, 0, 1, 1); var im = AL.img.get('sw' + deg); if (!im) { AL.img.put('sw0', c, 'swatch'); } return deg ? swatchTurn(hex, deg) : hex; }
  function swatchTurn(hex, deg) {                                   // the same hue turn the app uses, on the swatch's one colour
    var r = parseInt(hex.substr(1, 2), 16), g = parseInt(hex.substr(3, 2), 16), b = parseInt(hex.substr(5, 2), 16), max = Math.max(r, g, b), min = Math.min(r, g, b), h, v = max / 255, s = (max - min) / max;
    if (max === r) h = 60 * (((g - b) / (max - min)) % 6); else if (max === g) h = 60 * ((b - r) / (max - min) + 2); else h = 60 * ((r - g) / (max - min) + 4);
    h = ((h + deg) % 360 + 360) % 360; var c = v * s, x = c * (1 - Math.abs((h / 60) % 2 - 1)), m = v - c, q = h < 60 ? [c, x, 0] : h < 120 ? [x, c, 0] : h < 180 ? [0, c, x] : h < 240 ? [0, x, c] : h < 300 ? [x, 0, c] : [c, 0, x];
    return 'rgb(' + q.map(function (k) { return Math.round((k + m) * 255); }).join(',') + ')';
  }
  function card(name, on, pic, hover, tap) {
    var b = el('button', 'card' + (on ? ' on' : '')); b.type = 'button'; b.title = hover; b.setAttribute('aria-label', hover); b.setAttribute('aria-pressed', !!on);
    var p = el('span', 'pic'); p.appendChild(pic); b.appendChild(p); b.appendChild(el('span', 'nm', name)); b.onclick = tap; return b;
  }
  function pic(key) { var i = new Image(); i.alt = ''; if (thumbs[key]) i.src = thumbs[key]; return i; }
  function paintBubble() {
    var bub = $('bubble'), at = state.step; bub.innerHTML = '';
    var steps = el('div', 'steps');
    ['Body', 'Face', 'Colours'].forEach(function (n, i) { var c = el('button', 'chip' + (at === i ? ' on' : ''), n); c.type = 'button'; c.title = 'The walk-through: body, then face, then colours'; c.onclick = function () { state.step = i; paintBubble(); }; steps.appendChild(c); });
    bub.appendChild(steps); bub.appendChild(el('div', 'ask', ASK[at]));
    var foot = el('div', 'foot');
    function chip(text, hover, tap) { var c = el('button', 'chip', text); c.type = 'button'; c.title = hover; c.onclick = tap; foot.appendChild(c); }
    if (at === 3) { chip('Start again', 'Start the walk-through again from the body', function () { state.step = 0; paintBubble(); }); bub.appendChild(foot); return; }
    var cards = el('div', 'cards');
    if (at === 0) ST.bodies.forEach(function (B) { cards.appendChild(card(B.name, state.body === B.id, pic('b:' + B.id), B.name + ': use this one', function () { state.body = B.id; state.face = null; state.hue = 0; state.step = 1; setChar(); paintBubble(); })); });
    if (at === 1) ST.faces.forEach(function (F) { cards.appendChild(card(F.name, faceOf() === F.id, pic('f:' + F.id), F.name + '\u2019s face: use this one', function () { state.face = F.id; state.step = 2; setChar(); paintBubble(); })); });
    if (at === 2) HUES.forEach(function (h) { var sw = el('span', 'sw'); sw.style.background = swatchTurn('#f0805e', h[2]) || '#f0805e'; if (!h[2]) sw.style.background = '#f0805e'; cards.appendChild(card(h[1], state.hue === h[2], sw, h[1] + ': use this one', function () { state.hue = h[2]; state.step = 3; setChar(); paintBubble(); })); });
    bub.appendChild(cards); bub.appendChild(el('div', 'note', 'One Undo takes each pick back.'));
    chip('Keep this one', 'Keep this one: on to the next question with no change', function () { state.step = at + 1; paintBubble(); });
    chip('Stop here', 'Stop here: your character stays as it is now, and it moves', function () { state.step = 3; paintBubble(); });
    bub.appendChild(foot);
  }

  /* ── still pictures: the same solver, a few frames, then a snapshot ── */
  var T = null;
  function shot(ch, o) {
    if (!T) { T = { c: document.createElement('canvas') }; T.G = new AL.GL(T.c); }
    var k = o.k || 2, w = o.w, h = o.h, a = new Actor(ch), out, i, n = o.frames || 10;
    if (T.c.width !== w * k || T.c.height !== h * k) { T.c.width = w * k; T.c.height = h * k; }
    if (o.enter) enter(a, o.enter);
    for (i = 0; i < n; i++) {
      out = a.step(1 / 30, function (q) { if (o.pose) drive(q, o.pose); if (o.pre) o.pre(q, i); }, function (S, q) { if (o.blink) S.blinkL = S.blinkR = 1; else S.blinkL = S.blinkR = 0; if (o.post) o.post(S, q, i); });
      if (o.until && o.until(a, i)) break;
    }
    var items = out.items; if (o.only) items = items.filter(function (it) { return o.only[it.id]; });
    var b = o.box, s = Math.min(w / (b[2] - b[0]), h / (b[3] - b[1])), rx = o.follow ? a.S.root.x : 0, ry = o.follow ? a.S.root.y * 0 : 0;
    T.G.draw(items, { s: s * k, ox: (w / 2 - ((b[0] + b[2]) / 2 + rx) * s) * k, oy: (h / 2 - ((b[1] + b[3]) / 2 + ry) * s) * k }, null, out.colour);
    var c = document.createElement('canvas'); c.width = w * k; c.height = h * k; c.getContext('2d').drawImage(T.c, 0, 0); return c;
  }
  var FULL = [90, 16, 422, 484];
  function headIds(ch) { var ids = {}; AL.walk(AL.firstRole(ch.root, 'head'), function (n) { ids[n.id] = 1; }); return ids; }
  function headBox(ch, pad) { var hd = AL.firstRole(ch.root, 'head'), b = AL.boundsOf(AL.node(ch, hd.pick.rest) || hd); return [b.x0 - pad, b.y0 - pad, b.x1 + pad, b.y1 + pad]; }
  function portrait(ch) { var y = AL.firstRole(ch.root, 'head').pivot.y; return [256 - 124, y - 204, 256 + 124, y + 44]; }
  function makeThumbs() {
    ST.bodies.forEach(function (B) { var ch = ST.bodySource(B.id), b = AL.boundsOf(ch.root); thumbs['b:' + B.id] = shot(ch, { w: 72, h: 72, k: 3, box: [b.x0 - 4, b.y0 - 4, b.x1 + 4, b.y1 + 4], frames: 6 }).toDataURL('image/png'); });
    ST.faces.forEach(function (F) { var ch = ST.faceSource(F.id); thumbs['f:' + F.id] = shot(ch, { w: 72, h: 72, k: 3, box: headBox(ch, 4), only: headIds(ch), frames: 6 }).toDataURL('image/png'); });
  }
  function fig(canvas, cap) { var f = el('figure'); f.appendChild(canvas); f.appendChild(el('figcaption', '', cap)); return f; }
  function midStride(a, i) { if (i < 16) return false; var F = a.inp.walker.feet || {}, k; for (k in F) if (F[k].step && F[k].step.t > 0.38 && F[k].step.t < 0.62) return true; return false; }
  /** the jobs for the pose sheet and the mix grid, one picture each, so the page stays alive while they are drawn */
  function sheetJobs() {
    var jobs = [], sheet = $('sheet'), grid = $('grid');
    sheet.innerHTML = ''; grid.innerHTML = '';
    ST.bodies.forEach(function (B) {
      var st = el('div', 'strip'), tiles = el('div', 'tiles b'); st.appendChild(el('h3', '', B.name + ' (body)')); st.appendChild(tiles); sheet.appendChild(st);
      function add(cap, o) { jobs.push(function () { o.w = 120; o.h = 180; o.k = 3; o.box = FULL; tiles.appendChild(fig(shot(ST.bodySource(B.id), o), cap)); }); }
      add('Standing', { frames: 8 });
      add('Wave', { frames: 26, pre: function (q) { q.inp.pose.handL = reach(q, 'armL', 2.5); } });
      add('Walk', { frames: 70, follow: true, pre: function (q) { q.inp.walker.tx = 400; }, until: midStride });
      add('Arms up', { frames: 26, pose: 'up' });
    });
    ST.faces.forEach(function (F) {
      var st = el('div', 'strip'), tiles = el('div', 'tiles f'); st.appendChild(el('h3', '', F.name + ' (face)')); st.appendChild(tiles); sheet.appendChild(st);
      function add(cap, o) { jobs.push(function () { var ch = ST.faceSource(F.id); o.w = 124; o.h = 124; o.k = 3; o.box = portrait(ch); tiles.appendChild(fig(shot(ch, o), cap)); }); }
      add('Resting', { frames: 8 });
      add('Blink', { frames: 8, blink: true });
      add('Happy', { frames: 30, enter: 'happy' });
      add('Sad', { frames: 30, enter: 'sad' });
      add('Talking', { frames: 14, post: function (S) { S.viseme = 'Aa'; S.mouth = 0.9; } });
      add('Turned', { frames: 40, pre: function (q) { q.inp.pose.turnX = -0.95; q.inp.pose.turnY = -0.2; q.inp.held.head = true; } });
    });
    ST.bodies.forEach(function (B) { ST.faces.forEach(function (F) { jobs.push(function () { grid.appendChild(fig(shot(ST.make(B.id, F.id), { w: 80, h: 120, box: FULL, frames: 6 }), B.name + ' + ' + F.name)); }); }); });
    return jobs;
  }

  /* ── marks ── */
  function all() { return ST.bodies.map(function (B) { return { key: 'b:' + B.id, kind: 'Body', o: B }; }).concat(ST.faces.map(function (F) { return { key: 'f:' + F.id, kind: 'Face', o: F }; })); }
  function paintRows() {
    var box = $('rows'); box.innerHTML = '';
    all().forEach(function (it, i) {
      if (i === 0 || i === ST.bodies.length) box.appendChild(el('div', 'group', it.kind === 'Body' ? 'Bodies' : 'Faces'));
      var row = el('div', 'row'), th = el('button', 'th'), txt = el('div'), seg = el('div', 'seg'), note = el('input');
      th.type = 'button'; th.title = 'Show ' + it.o.name + ' on the stage'; th.setAttribute('aria-label', th.title); th.appendChild(pic(it.key));
      th.onclick = function () { if (it.kind === 'Body') { state.body = it.o.id; state.face = null; state.hue = 0; } else state.face = it.o.id; setChar(); paintBubble(); $('room').scrollIntoView({ behavior: 'smooth', block: 'start' }); };
      txt.appendChild(el('div', 't', it.o.name)).appendChild(el('span', '', it.kind)); txt.appendChild(el('div', 'd', it.o.line1));
      MARKS.forEach(function (m) {
        var b = el('button', 'chip' + (state.marks[it.key] === m[0] ? ' on' : ''), m[1]); b.type = 'button'; b.title = m[1] + ' ' + it.o.name; b.setAttribute('aria-pressed', state.marks[it.key] === m[0]);
        b.onclick = function () { state.marks[it.key] = state.marks[it.key] === m[0] ? null : m[0]; save(); paintRows(); paintLine(); }; seg.appendChild(b);
      });
      txt.appendChild(seg);
      note.id = 'note-' + it.key.replace(':', '-'); note.type = 'text'; note.placeholder = 'What should change?'; note.setAttribute('aria-label', 'What should change about ' + it.o.name); note.value = state.notes[it.key] || ''; note.hidden = state.marks[it.key] !== 'change';
      note.oninput = function () { state.notes[it.key] = note.value; save(); paintLine(); };
      row.appendChild(th); row.appendChild(txt); row.appendChild(note); box.appendChild(row);
    });
  }
  function paintLine() {
    function part(kind) { return all().filter(function (it) { return it.kind === kind; }).map(function (it) { var m = state.marks[it.key], n = (state.notes[it.key] || '').trim(); return it.o.name + ' ' + (m || 'not marked') + (m === 'change' && n ? ' (' + n + ')' : ''); }).join(', '); }
    var hue = HUES.filter(function (h) { return h[2] === state.hue; })[0];
    $('line').value = 'AVA-i2 starter picks. Bodies: ' + part('Body') + '. Faces: ' + part('Face') + '. On the stage when copied: ' + ST.body[state.body].name + ' + ' + ST.face[faceOf()].name + ', ' + hue[1] + '.';
  }
  function save() {
    try { localStorage.setItem(KEY, JSON.stringify({ marks: state.marks, notes: state.notes, body: state.body, face: state.face, hue: state.hue })); } catch (e) { }
  }
  function load(d) {
    var o = d && (d.marks || d.body) ? d : null;
    if (!o) { try { o = JSON.parse(localStorage.getItem(KEY) || 'null'); } catch (e) { o = null; } }
    if (!o) return;
    if (o.marks) state.marks = o.marks; if (o.notes) state.notes = o.notes;
    if (ST.body[o.body]) state.body = o.body; if (o.face && ST.face[o.face]) state.face = o.face; if (HUES.some(function (h) { return h[2] === o.hue; })) state.hue = o.hue;
  }

  /* ── go ── */
  function start(d) {
    load(d);
    if (window.JOYBOT) $('bot').style.backgroundImage = 'url(' + window.JOYBOT + ')';
    stage.c = $('gl'); stage.G = new AL.GL(stage.c); fitStage(); paintPoses(); paintBubble(); paintRows(); paintLine();
    window.addEventListener('resize', fitStage);
    if ('IntersectionObserver' in window) new IntersectionObserver(function (es) { stage.seen = es[0].isIntersecting; }).observe($('stage'));
    $('copybtn').onclick = function () {
      var t = $('line'), done = function (ok) { $('copied').textContent = ok ? 'Copied. Paste it to me in the chat.' : 'Could not copy by itself: hold the text above and copy it.'; };
      t.focus(); t.select();
      try { navigator.clipboard.writeText(t.value).then(function () { done(true); }, function () { done(false); }); } catch (e) { done(false); }
    };
    /* draw the starters a few at a time, so the page is never frozen for long */
    var first = [function () { ST.bodySource(state.body); }, function () { if (state.face) ST.faceSource(state.face); }, function () { setChar(); $('busy').hidden = true; requestAnimationFrame(frame); }];
    ST.bodies.forEach(function (B) { first.push(function () { ST.bodySource(B.id); }); });
    ST.faces.forEach(function (F) { first.push(function () { ST.faceSource(F.id); }); });
    first.push(function () { makeThumbs(); paintBubble(); paintRows(); });
    var jobs = first.concat(sheetJobs()), at = 0;
    (function next() {
      if (at >= jobs.length) { window.startersReady = true; return; }
      try { jobs[at++](); } catch (e) { console.error('starters: job ' + (at - 1) + ' failed', e); }
      setTimeout(next, 0);
    })();
  }
  window.startersState = state; window.startersStage = stage;
  if (window.claude && window.claude.hot && window.claude.hot.ready) { window.claude.hot.snapshot(function () { return { marks: state.marks, notes: state.notes, body: state.body, face: state.face, hue: state.hue }; }); window.claude.hot.ready(start); }
  else start(null);
})();
