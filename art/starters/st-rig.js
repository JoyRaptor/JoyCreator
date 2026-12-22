/* Starters: from layered drawing to a character that moves, and the walk-through's two picks.
 *
 * A starter goes through the pilot's own automatic rig (AL.autoRig, the same pass a PSD gets), then the few things an artist would
 * set by hand are written in exactly, because here they are known: the limb pins, the foot bars, the neck point, which parts hold
 * still, which parts keep their colour when the walk-through turns the colours (skin), and the eyelid colour.
 *
 * useBody and useFace are the phone's StarterOps.useBody / useFace line for line (a body is a whole character; a face is that
 * character's head set, moved so its neck point lands on the old one), so mixing here is mixing as the app will do it.
 */
(function (root) {
  'use strict';
  var AL = root.AL, ST = root.ST;

  /** an eyelid, as the automatic rig draws one (al-autorig.js lidPicture), at 2x and in a colour we choose */
  function lidCanvas(w, h, upper, fill, line) {
    var K = ST.K, c = document.createElement('canvas'); c.width = w * K; c.height = h * K;
    var g = c.getContext('2d'), sag = h * 0.22; g.scale(K, K);
    g.beginPath();
    if (upper) { g.moveTo(0, 0); g.lineTo(w, 0); g.lineTo(w, h - sag); g.quadraticCurveTo(w / 2, h + sag * 0.9, 0, h - sag); }
    else { g.moveTo(0, h); g.lineTo(w, h); g.lineTo(w, sag); g.quadraticCurveTo(w / 2, -sag * 0.9, 0, sag); }
    g.closePath(); g.fillStyle = fill; g.fill();
    g.beginPath();
    if (upper) { g.moveTo(0, h - sag); g.quadraticCurveTo(w / 2, h + sag * 0.9, w, h - sag); } else { g.moveTo(0, sag); g.quadraticCurveTo(w / 2, -sag * 0.9, w, sag); }
    g.strokeStyle = line; g.lineWidth = Math.max(1.6, h * 0.05); g.stroke();
    return c;
  }

  /** One starter character: this body wearing this face (the body's own face when none is named). */
  ST.rig = function (bodyId, faceId) {
    var B = ST.body[bodyId], F = ST.face[faceId || B.face], parts = ST.bodyDoc(B);
    var doc = { name: B.name, w: 512, h: 512, kids: [ST.group(B.name, [parts.armL, parts.armR, ST.head(F, B.neck.y), parts.body])] };
    var ch = AL.autoRig(doc);
    ch.name = B.name; ch.root.name = B.name; ch.settings.facing = 'front'; ch.settings.axisX = 256;
    var torso = AL.firstRole(ch.root, 'torso'), head = AL.firstRole(ch.root, 'head'), bodyG = AL.firstRole(ch.root, 'body');

    /* limbs: the pins as drawn; feet stay flat on the ground */
    ['armL', 'armR', 'legL', 'legR'].forEach(function (role) {
      var set = AL.firstRole(ch.root, role), kid = set && set.kids[0], p = B.pins[role]; if (!kid) return;
      kid.limb = { a: { x: p.a.x, y: p.a.y }, b: { x: p.b.x, y: p.b.y }, c: { x: p.c.x, y: p.c.y } };
      if (/^leg/.test(role)) { kid.limb.soft = 0.45; kid.limb.foot = AL.guessFoot(ch, kid); }
      set.pick.rest = kid.id;
    });
    /* the head turns about its neck point, which is also where it lands on another body */
    head.pivot = { x: B.neck.x, y: B.neck.y }; head.axisX = B.neck.x;
    /* whatever dangles from the body rides the torso */
    AL.walk(bodyG, function (n) { if (!n.swing) return; if (!n.attach && torso) n.attach = torso.id; n.swing.stiff = 0.55; n.swing.limit = 34; n.swing.wind = 0.4; });      // (and swings like cloth or a tail, not like string)
    /* what each face says about its own parts */
    var say = {}; (F.parts || []).forEach(function (p) { say[p.name] = p; });
    AL.walk(head, function (n) {
      var p = say[n.name], r = p && p.rig;
      if (r) {
        if (r.still) delete n.swing;
        if (r.depth != null) n.depth = r.depth;
        if (r.alone) delete n.attach;
        if (!r.wobble && n.swing && n.swing.kind === 'bendy') { n.swing.limit = 44; n.swing.wind = 0.5; }
        if (r.wobble && n.swing) { n.swing.stiff = 0.62; n.swing.damp = 0.42; n.swing.limit = 26; n.swing.wind = 0.3; n.swing.segs = 2; }
      }
      /* skin keeps its colour when the walk-through turns the colours (a creature or a robot turns all over) */
      if (!F.everythingTurns && (n.name === 'Face' || n.name === 'Nose' || n.name === 'Cheeks' || n.role === 'mouth' || n.role === 'eyeL' || n.role === 'eyeR' || (p && p.keep))) n.noTone = true;
      /* hair, beards and brows stay natural when the clothes turn, and take their own colour: the mark is the colour they were painted in */
      if (F.hair && n.type === 'art' && F.hair.parts.test(n.name)) n.hair = F.hair.colour;
      if ((n.role === 'eyeL' || n.role === 'eyeR') && n.kids) n.kids.sort(function (a, b) { return (/ Rim$/.test(b.name) ? 1 : 0) - (/ Rim$/.test(a.name) ? 1 : 0); });      // the eye's outline goes over its lids
      if ((n.role === 'lidU' || n.role === 'lidL') && n.made && !n.maskOnly) { var im = AL.img.get(n.img); AL.img.putFine(n.img, lidCanvas(im.w, im.h, n.role === 'lidU', ST.shade(F.skin, 0.07), ST.line(F.skin, 0.5)), im.w, im.h, n.name); }
    });
    /* the buttons a face brings have the same ids on every starter, so swapping faces never leaves a second "Smile" behind */
    var ren = {}; (ch.triggers || []).forEach(function (t) { var id = 'st-' + t.name.toLowerCase().replace(/[^a-z0-9]+/g, '-'); ren[t.id] = id; t.id = id; });
    AL.walk(ch.root, function (n) { if (n.trig && ren[n.trig]) n.trig = ren[n.trig]; });
    AL.reindex(ch); AL.limbPrefs(ch);
    var wd = AL.walkDefaults(ch); if (wd) { wd.groundY = ST.GROUND; ch.settings.walk = wd; }
    ch.starter = { body: bodyId, face: F.id };
    return ch;
  };

  /* ── the files the app would ship: one character per body, plus one for each face that is no body's own ── */
  var SRC = {};
  ST.bodySource = function (bodyId) { return SRC['b:' + bodyId] || (SRC['b:' + bodyId] = ST.rig(bodyId)); };
  ST.faceSource = function (faceId) {
    var own = ST.bodies.filter(function (b) { return b.face === faceId; })[0];
    if (own) return ST.bodySource(own.id);
    return SRC['f:' + faceId] || (SRC['f:' + faceId] = ST.rig(ST.face[faceId].home, faceId));
  };

  function copy(o) { return JSON.parse(JSON.stringify(o)); }
  /** StarterOps.useBody: the character becomes the starter body (a copy; the starter is not changed). */
  ST.useBody = function (src, bodyId) { var ch = copy(src); ch.starter = { body: bodyId }; AL.reindex(ch); return ch; };
  /** StarterOps.shift: every point in the subtree moves, and the turn axis. */
  function shift(o, dx, dy) {
    if (Array.isArray(o)) { o.forEach(function (v) { if (v && typeof v === 'object') shift(v, dx, dy); }); return; }
    if (typeof o.x === 'number' && typeof o.y === 'number') { o.x += dx; o.y += dy; }
    if (typeof o.axisX === 'number') o.axisX += dx;
    Object.keys(o).forEach(function (k) { var v = o[k]; if (v && typeof v === 'object') shift(v, dx, dy); });
  }
  /** StarterOps.useFace: the head set of src replaces this character's head, its pivot on the old pivot. */
  ST.useFace = function (ch, src, faceId) {
    var head = AL.firstRole(ch.root, 'head'), srcHead = AL.firstRole(src.root, 'head'), parent = AL.parentOf(ch, head.id);
    var made = copy(srcHead), dx = head.pivot.x - srcHead.pivot.x, dy = head.pivot.y - srcHead.pivot.y;
    shift(made, dx, dy);
    made.id = head.id; if (head.attach) made.attach = head.attach; else delete made.attach;
    parent.kids[parent.kids.indexOf(head)] = made;
    var known = {}; (ch.triggers || []).forEach(function (t) { known[t.id] = 1; });
    var want = {}; AL.walk(made, function (n) { if (n.trig) want[n.trig] = 1; });
    (src.triggers || []).forEach(function (t) { if (want[t.id] && !known[t.id]) (ch.triggers || (ch.triggers = [])).push(copy(t)); });
    ch.starter.face = faceId; AL.reindex(ch);
    return ch;
  };
  /** The character after the walk-through's picks: a body, then (maybe) another face. */
  ST.make = function (bodyId, faceId) {
    var ch = ST.useBody(ST.bodySource(bodyId), bodyId), own = ST.body[bodyId].face;
    if (faceId && faceId !== own) ST.useFace(ch, ST.faceSource(faceId), faceId); else ch.starter.face = own;
    return ch;
  };

  /* ── colours: StarterOps.hueShift, the same arithmetic, on the same drawings (those that do not keep their colour) ── */
  function turn(src, deg) {
    var c = document.createElement('canvas'); c.width = src.width; c.height = src.height;
    var g = c.getContext('2d'); g.drawImage(src, 0, 0);
    var id = g.getImageData(0, 0, c.width, c.height), d = id.data, i, r, gg, b, max, min, h, s, v, cc, x, m, rr, g2, bb;
    for (i = 0; i < d.length; i += 4) {
      if (!d[i + 3]) continue; r = d[i]; gg = d[i + 1]; b = d[i + 2]; max = Math.max(r, gg, b); min = Math.min(r, gg, b); if (max - min < 3) continue;
      v = max / 255; s = (max - min) / max;
      if (max === r) h = 60 * (((gg - b) / (max - min)) % 6); else if (max === gg) h = 60 * ((b - r) / (max - min) + 2); else h = 60 * ((r - gg) / (max - min) + 4);
      h = ((h + deg) % 360 + 360) % 360; cc = v * s; x = cc * (1 - Math.abs((h / 60) % 2 - 1)); m = v - cc;
      if (h < 60) { rr = cc; g2 = x; bb = 0; } else if (h < 120) { rr = x; g2 = cc; bb = 0; } else if (h < 180) { rr = 0; g2 = cc; bb = x; } else if (h < 240) { rr = 0; g2 = x; bb = cc; } else if (h < 300) { rr = x; g2 = 0; bb = cc; } else { rr = cc; g2 = 0; bb = x; }
      d[i] = Math.round((rr + m) * 255); d[i + 1] = Math.round((g2 + m) * 255); d[i + 2] = Math.round((bb + m) * 255);
    }
    g.putImageData(id, 0, 0); return c;
  }
  /** Every drawing that turns shows a hue-turned copy of its picture, always made from the drawing as drawn; 0 is as drawn. */
  ST.recolour = function (ch, deg) {
    (function walk(n, keeps) {
      var k = keeps || !!n.noTone;
      if (n.type === 'art' && n.img) {
        var base = n.img0 || n.img; n.img0 = base;
        if (k || n.hair || !deg) n.img = base;
        else { var id = base + '_h' + deg; if (!AL.img.get(id)) { var im = AL.img.get(base); if (im) AL.img.putFine(id, turn(im.hi || im.canvas, deg), im.w, im.h, im.name); } n.img = id; }
      }
      (n.kids || []).forEach(function (q) { walk(q, k); });
    })(ch.root, false);
    ch.starter.hue = deg;
  };
})(typeof self !== 'undefined' ? self : this);
