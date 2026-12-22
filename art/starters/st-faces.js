/* Starter faces: how a head is put together, and the six faces.
 *
 * A head is six drawings of the same face (Front, Left, Up, Down, Up Left, Down Left; the rig mirrors the left ones for the right),
 * each one a small stack of layers with the names the app's automatic rig reads:
 *   Nose · Mouth (eleven shapes) · Left/Right Eyebrow · Left/Right Eye (Rim, Blink, Pupil, Eyeball) · Cheeks · Face
 * plus whatever the face adds (hair, ears, a hat, glasses, horns). The eyelids are made by the rig, in the face's own skin colour.
 * Everything is drawn round the middle of the head; the neck point (where it turns, and where it sits on any body) is ST.NECK below.
 */
(function (root) {
  'use strict';
  var ST = root.ST, DARK = '#170d20', WHITE = '#fffdf8';
  ST.NECK = 84;
  ST.faces = []; ST.face = {};
  function add(F) { ST.faces.push(F); ST.face[F.id] = F; }

  /** A head outline: round on top, with a cheek and a chin that each face sets. */
  ST.headPath = function (g, cx, cy, rx, ry, cheek, chin) {
    g.beginPath(); g.moveTo(cx, cy - ry);
    g.bezierCurveTo(cx + rx * 0.6, cy - ry, cx + rx, cy - ry * 0.62, cx + rx, cy - ry * 0.02);
    g.bezierCurveTo(cx + rx, cy + ry * cheek, cx + rx * chin, cy + ry, cx, cy + ry);
    g.bezierCurveTo(cx - rx * chin, cy + ry, cx - rx, cy + ry * cheek, cx - rx, cy - ry * 0.02);
    g.bezierCurveTo(cx - rx, cy - ry * 0.62, cx - rx * 0.6, cy - ry, cx, cy - ry);
    g.closePath();
  };
  /** A cloud: bumps round a middle, lined on the outside only. */
  function cloud(g, x, y, r, bump, n, fill, line, lw) {
    var i, a;
    for (i = 0; i < n; i++) { a = i / n * Math.PI * 2; g.beginPath(); g.arc(x + Math.cos(a) * r, y + Math.sin(a) * r, bump, 0, 7); g.strokeStyle = line; g.lineWidth = (lw || ST.LW) * 2; g.stroke(); }
    g.fillStyle = fill; for (i = 0; i < n; i++) { a = i / n * Math.PI * 2; g.beginPath(); g.arc(x + Math.cos(a) * r, y + Math.sin(a) * r, bump, 0, 7); g.fill(); }
    g.beginPath(); g.arc(x, y, r, 0, 7); g.fill();
  }
  function ear(V, s, skin, dx, dy, rx, ry) {
    return { name: s > 0 ? 'Left Ear' : 'Right Ear', z: 'back', keep: true, draw: function (g, V) {
      var x = V.cx + s * dx - V.yaw * 12, y = V.cy + dy - V.pitch * 6;
      ST.ell(g, x, y, rx, ry, skin, ST.line(skin));
      ST.stroke(g, [x - s * 2, y - ry * 0.45, x + s * rx * 0.5, y, x - s * 2, y + ry * 0.4], ST.line(skin, 0.32), 2.4);
    } };
  }

  /* ── one drawing of the head, at one angle ── */
  function view(F, name, yaw, pitch, oy) {
    var cx = 256, cy = 180 + oy;
    var V = { F: F, yaw: yaw, pitch: pitch, cx: cx, cy: cy, fx: cx + yaw * (F.turn || 34), fy: cy + pitch * (F.nod || 22), q: 1 - Math.abs(yaw) * 0.2, box: [cx - 160, cy - 170, cx + 160, cy + 200] };
    function parts(z) { return (F.parts || []).filter(function (p) { return p.z === z; }).map(function (p) { return ST.layer(p.name, p.box ? p.box(V) : V.box, function (g) { p.draw(g, V); }); }); }
    var kids = parts('top'), E = F.eye, B = F.brow;
    if (F.nose) kids.push(ST.layer('Nose', [V.fx - 34, V.fy - 10, V.fx + 34, V.fy + 44], function (g) { F.nose(g, V); }));
    kids.push(ST.mouths(F, V.fx + yaw * 4, V.fy + F.mouth.y + pitch * 2, V.q));
    [1, -1].forEach(function (s) {
      var far = s * yaw > 0 ? 1 - 0.34 * Math.abs(yaw) : 1, ex = V.fx + s * E.dx * V.q, ey = V.fy + E.dy, rw = E.rw * V.q * far, rh = E.rh, side = s > 0 ? 'Left' : 'Right';
      var ebox = [ex - rw - 16, ey - rh - 16, ex + rw + 16, ey + rh + 16];
      if (B) {
        var by = ey - rh - B.gap, hw = (rw + 1) * (B.len || 1);
        kids.push(ST.layer(side + ' Eyebrow', [ex - hw - 10, by - 20, ex + hw + 10, by + 14], function (g) {
          ST.stroke(g, [ex - s * hw, by + (B.slope == null ? -1 : B.slope), ex, by - (B.arch == null ? 8 : B.arch), ex + s * hw, by - (B.slope == null ? -1 : B.slope) + (B.drop || 0)], B.c, B.w);
        }));
      }
      var px = ex + yaw * 3, py = ey + 1 + pitch * 2, eye = [];
      if (E.kind === 'led') {
        eye.push(ST.layer(side + ' Blink', ebox, function (g) { g.shadowColor = E.iris; g.shadowBlur = 5; ST.stroke(g, [ex - rw - 2, ey + 2, ex, ey + 2, ex + rw + 2, ey + 2], E.iris, 4); }, false));
        eye.push(ST.layer(side + ' Pupil', ebox, function (g) { g.shadowColor = E.iris; g.shadowBlur = 7; ST.rr(g, ex - rw, ey - rh, rw * 2, rh * 2, Math.min(rw, 6)); g.fillStyle = E.iris; g.fill(); g.shadowBlur = 0; ST.rr(g, ex - rw + 2.5, ey - rh + 2.5, Math.max(1, rw - 3), Math.max(1, rh * 0.7), 2); g.fillStyle = ST.rgba('#ffffff', 0.55); g.fill(); }));
      } else if (E.kind === 'dot') {
        eye.push(ST.layer(side + ' Blink', ebox, function (g) { ST.stroke(g, [ex - E.pr - 3, ey, ex, ey + 6, ex + E.pr + 3, ey], E.line, 3.6); }, false));
        eye.push(ST.layer(side + ' Pupil', ebox, function (g) { ST.ell(g, ex, ey, E.pr * (0.6 + 0.4 * far), E.pr, E.line); ST.ell(g, ex - E.pr * 0.3, ey - E.pr * 0.34, E.pr * 0.3, E.pr * 0.3, WHITE); }));
      } else {
        eye.push(ST.layer(side + ' Blink', ebox, function (g) {
          ST.stroke(g, [ex - rw, ey + 1, ex, ey + rh * 0.62, ex + rw, ey + 1], E.line, 4.4);
          if (E.lash) { ST.stroke(g, [ex + s * rw, ey + 1, ex + s * (rw + 3), ey + 3, ex + s * (rw + 6), ey + 6], E.line, 3); }
        }, false));
        eye.push(ST.layer(side + ' Pupil', ebox, function (g) {
          var pr = E.pr * Math.min(1, rw / (E.rw * 0.8));
          ST.ell(g, px, py, pr, pr * 1.06, E.iris); ST.ell(g, px, py + 0.5, pr * 0.56, pr * 0.6, DARK);
          ST.ell(g, px - pr * 0.36, py - pr * 0.4, pr * 0.3, pr * 0.3, WHITE); ST.ell(g, px + pr * 0.34, py + pr * 0.36, pr * 0.13, pr * 0.13, ST.rgba('#ffffff', 0.7));
        }));
        eye.push(ST.layer(side + ' Eyeball', ebox, function (g) { ST.ell(g, ex, ey, rw, rh, WHITE); }));
        eye.unshift(ST.layer(side + ' Rim', ebox, function (g) {                  // the eye's outline, over the lids: a lid slides inside it and never rubs it out
          g.beginPath(); g.ellipse(ex, ey, rw, rh, 0, 0, 7); g.strokeStyle = E.line; g.lineWidth = 3.2; g.stroke();
          if (E.lash) {                                            // a heavier upper lash line, and a flick at the outer corner
            g.beginPath(); g.ellipse(ex, ey, rw, rh, 0, Math.PI * 1.04, Math.PI * 1.96); g.strokeStyle = E.line; g.lineWidth = 5.2; g.stroke();
            ST.stroke(g, [ex + s * rw * 0.96, ey - rh * 0.2, ex + s * (rw + 4), ey - rh * 0.5, ex + s * (rw + 7), ey - rh * 0.86], E.line, 3);
          }
        }));
      }
      kids.push(ST.group(side + ' Eye', eye));
    });
    kids = kids.concat(parts('front'));
    if (F.cheeks) kids.push(ST.layer('Cheeks', V.box, function (g) { g.save(); (F.clip || F.outline)(g, V); g.clip(); F.cheeks(g, V); g.restore(); }));
    kids.push(ST.layer('Face', V.box, function (g) { F.face(g, V); }));
    return ST.group(name, kids.concat(parts('back')));
  }
  /** The whole head, drawn so its neck point lands on a body whose neck is at y. */
  ST.head = function (F, neckY) {
    var oy = neckY - (180 + ST.NECK);
    return ST.group('Head', [view(F, 'Front', 0, 0, oy), view(F, 'Left', -1, 0, oy), view(F, 'Up', 0, -1, oy), view(F, 'Down', 0, 1, oy), view(F, 'Up Left', -1, -1, oy), view(F, 'Down Left', -1, 1, oy)]);
  };
  function blush(g, V, colour, a, dx, dy, rx, ry) { g.globalAlpha = a; [1, -1].forEach(function (s) { ST.ell(g, V.fx + s * dx * V.q, V.fy + dy, rx * V.q, ry, colour); }); g.globalAlpha = 1; }
  function skinFace(F) { return function (g, V) { ST.cel(g, function (q) { F.outline(q, V); }, F.skin, -6, -7, 0.13); F.outline(g, V); g.strokeStyle = ST.line(F.skin); g.lineWidth = ST.LW; g.stroke(); }; }
  /** The top of a head of hair: over the crown from temple to temple (a little outside the head), then back along the hairline. */
  function crown(g, V, rx, ry, grow, drop) {
    var RX = rx + grow, RY = ry + grow, cx = V.cx, cy = V.cy;
    g.beginPath(); g.moveTo(cx - RX, cy + drop);
    g.bezierCurveTo(cx - RX, cy - RY * 0.62, cx - RX * 0.6, cy - RY, cx, cy - RY);
    g.bezierCurveTo(cx + RX * 0.6, cy - RY, cx + RX, cy - RY * 0.62, cx + RX, cy + drop);
  }

  /* ── 1. Juno: a child, deep brown skin, two puffs, a gap in her grin ── */
  (function () {
    var skin = '#8f5a3c', hair = '#2c1b28', rx = 86, ry = 80;
    var F = { id: 'juno', name: 'Juno', line1: 'A kid with two big puffs and a gap-toothed grin.', skin: skin, home: 'puddle', hair: { colour: hair, parts: /Hair |Eyebrow$/ },
      eye: { kind: 'white', dx: 30, dy: -4, rw: 15, rh: 17, pr: 9.5, iris: '#4a2a17', line: hair },
      brow: { c: hair, w: 5, gap: 8, len: 0.9 },
      mouth: { y: 40, w: 1, line: '#3a1a1c', inside: '#4a1626', tongue: '#ee6a80', teeth: '#fffaf0', gap: true },
      outline: function (g, V) { ST.headPath(g, V.cx, V.cy + 2, rx * (1 - Math.abs(V.yaw) * 0.03), ry, 0.58, 0.66); },
      nose: function (g, V) { var x = V.fx + V.yaw * 6, y = V.fy + 17; ST.stroke(g, [x - 6, y, x, y + 7, x + 6, y], ST.line(skin, 0.4), 3.6); },
      cheeks: function (g, V) { blush(g, V, '#e2553a', 0.36, 52, 26, 14, 9); } };
    F.face = skinFace(F);
    function puff(s) {
      return { name: 'Hair puff ' + (s > 0 ? 'left' : 'right'), z: 'back', rig: { wobble: true }, draw: function (g, V) {
        var x = V.cx + s * 82 - V.yaw * 14, y = V.cy - 60 + V.pitch * 6, tx = x - s * 27, ty = y + 22;
        cloud(g, x, y, 25, 13, 10, hair, ST.line(hair, 0.5));
        g.globalAlpha = 0.5; [[-8, -10], [9, -4], [-2, 9]].forEach(function (p) { ST.stroke(g, [x + p[0] - 5, y + p[1], x + p[0], y + p[1] - 6, x + p[0] + 5, y + p[1]], ST.tint(hair, 0.22), 2.6); }); g.globalAlpha = 1;
        ST.ell(g, tx, ty, 6, 11, '#ffc531', ST.line('#ffc531'), 3, s * 0.9);
      } };
    }
    F.parts = [
      { name: 'Hair top', z: 'front', rig: { still: true }, draw: function (g, V) {
        var hx0 = V.cx + V.yaw * 20, hy = V.cy + V.pitch * 12, n = 6, i, x0, x1, R = rx + 3;
        crown(g, V, rx, ry, 3, 8);
        for (i = 0; i < n; i++) {                                  // the hairline, in little curls, from one temple to the other
          x0 = R - (2 * R) * i / n; x1 = R - (2 * R) * (i + 1) / n;
          var y1 = hy - 50 + 34 * Math.pow(Math.abs(x1 + (V.cx - hx0)) / R, 2.2), ym = hy - 50 + 34 * Math.pow(Math.abs((x0 + x1) / 2 + (V.cx - hx0)) / R, 2.2);
          if (i === n - 1) y1 = V.cy + 8;
          g.quadraticCurveTo(V.cx + (x0 + x1) / 2, ym + 12, V.cx + x1, y1);
        }
        g.closePath(); ST.fs(g, hair, ST.line(hair, 0.5));
        g.globalAlpha = 0.5; [[-34, -62], [6, -70], [40, -58], [-12, -52]].forEach(function (p) { ST.stroke(g, [V.cx + p[0] - 6, V.cy + p[1], V.cx + p[0], V.cy + p[1] - 7, V.cx + p[0] + 6, V.cy + p[1]], ST.tint(hair, 0.22), 2.6); }); g.globalAlpha = 1;
      } },
      puff(1), puff(-1), ear(null, 1, skin, 84, 12, 11, 14), ear(null, -1, skin, 84, 12, 11, 14)
    ];
    add(F);
  })();

  /* ── 2. Mae: a grown-up, warm tan skin, a long braid that swings, gold hoops ── */
  (function () {
    var skin = '#c98c62', hair = '#211d33', gold = '#f5c542', rx = 80, ry = 86;
    var F = { id: 'mae', name: 'Mae', line1: 'A grown-up with a centre parting, gold hoops and a braid that swings.', skin: skin, home: 'stripes', hair: { colour: hair, parts: /Hair |Braid|Eyebrow$/ },
      eye: { kind: 'white', dx: 29, dy: -6, rw: 15, rh: 12.5, pr: 8.6, iris: '#5a3420', line: hair, lash: true },
      brow: { c: hair, w: 3.6, gap: 10, arch: 9, slope: -1 },
      mouth: { y: 42, w: 0.95, lw: 4.4, line: '#8f2740', inside: '#4f1428', tongue: '#f07a8c', teeth: '#fffaf0' },
      outline: function (g, V) { ST.headPath(g, V.cx, V.cy, rx * (1 - Math.abs(V.yaw) * 0.03), ry, 0.5, 0.52); },
      nose: function (g, V) { var x = V.fx + V.yaw * 7, y = V.fy + 14; ST.stroke(g, [x - 4, y + 3, x + 1, y + 8, x + 5, y + 2], ST.line(skin, 0.4), 3.2); },
      cheeks: function (g, V) { blush(g, V, '#e0606a', 0.3, 50, 24, 13, 8); } };
    F.face = skinFace(F);
    function hoop(s) {
      return { name: (s > 0 ? 'Left' : 'Right') + ' Earring', z: 'front', rig: { alone: true }, box: function (V) { return [V.cx + s * 76 - 30, V.cy + 20, V.cx + s * 76 + 30, V.cy + 80]; }, draw: function (g, V) {
        if (s * V.yaw > 0.5) return;                                 // the far one is behind the face when the head is turned
        var x = V.cx + s * (rx - 5) - V.yaw * 10, y = V.cy + 52;
        g.beginPath(); g.arc(x, y, 8, 0, 7); g.strokeStyle = ST.line(gold, 0.5); g.lineWidth = 6; g.stroke(); g.strokeStyle = gold; g.lineWidth = 3; g.stroke();
      } };
    }
    F.parts = [
      { name: 'Hair top', z: 'front', rig: { still: true }, draw: function (g, V) {
        var px = V.cx + V.yaw * 14, top = V.cy - ry - 7, hy = V.pitch * 8;
        [1, -1].forEach(function (s) {
          var inn = V.yaw * 10;
          g.beginPath(); g.moveTo(px, top);
          g.bezierCurveTo(px + s * 42, top - 5, V.cx + s * (rx + 11), V.cy - ry * 0.55, V.cx + s * (rx + 9), V.cy - 4);
          g.bezierCurveTo(V.cx + s * (rx + 11), V.cy + 22, V.cx + s * (rx + 7), V.cy + 42, V.cx + s * (rx - 3), V.cy + 54);
          g.bezierCurveTo(V.cx + s * (rx - 13) + inn, V.cy + 30, V.cx + s * (rx - 17) + inn, V.cy - 8 + hy, px + s * 34 + inn * 0.5, V.cy - ry + 40 + hy);
          g.quadraticCurveTo(px + s * 14, V.cy - ry + 24 + hy, px, top);
          g.closePath(); ST.fs(g, hair, ST.line(hair, 0.5));
          ST.stroke(g, [px + s * 20, top + 10, V.cx + s * (rx - 2), V.cy - ry * 0.5, V.cx + s * (rx + 1), V.cy + 4], ST.rgba(ST.tint(hair, 0.3), 0.55), 3);
        });
      } },
      hoop(1), hoop(-1),
      { name: 'Hair back', z: 'back', rig: { still: true }, draw: function (g, V) {
        var RX = rx + 15, RY = ry + 12, cx = V.cx - V.yaw * 5, cy = V.cy;
        g.beginPath(); g.moveTo(cx, cy - RY);
        g.bezierCurveTo(cx + RX * 0.62, cy - RY, cx + RX, cy - RY * 0.5, cx + RX, cy + 6);
        g.bezierCurveTo(cx + RX + 2, cy + 46, cx + RX - 8, cy + 72, cx + rx - 26, cy + 66);
        g.lineTo(cx - rx + 26, cy + 66);
        g.bezierCurveTo(cx - RX + 8, cy + 72, cx - RX - 2, cy + 46, cx - RX, cy + 6);
        g.bezierCurveTo(cx - RX, cy - RY * 0.5, cx - RX * 0.62, cy - RY, cx, cy - RY);
        g.closePath(); ST.fs(g, hair, ST.line(hair, 0.5));
      } },
      { name: 'Braid', z: 'back', rig: {}, draw: function (g, V) {
        var bx = V.cx + rx + 2 - V.yaw * 10, by = V.cy + 52, i, n = 5;
        ST.ell(g, bx + 1, by + 16 + n * 17 + 8, 6, 13, hair, ST.line(hair, 0.5));                                   // the loose end
        for (i = n - 1; i >= 0; i--) ST.ell(g, bx + (i % 2 ? 3 : -3), by + 12 + i * 17, 12 - i * 0.9, 12.5, hair, ST.line(hair, 0.5), ST.LW, (i % 2 ? -1 : 1) * 0.42);
        ST.rr(g, bx - 8, by + 12 + n * 17 - 8, 17, 8, 3); ST.fs(g, '#ff6b5e', ST.line('#ff6b5e'), 2.6);
      } }
    ];
    add(F);
  })();

  /* ── 3. Otis: a grown-up, light freckled skin, a ginger beard, a knitted hat with a bobble ── */
  (function () {
    var skin = '#f2be97', beard = '#dc6c2c', hat = '#18a6a2', rx = 88, ry = 82;
    var F = { id: 'otis', name: 'Otis', line1: 'A grown-up with freckles, a ginger beard and a bobble hat.', skin: skin, home: 'stripes', hair: { colour: beard, parts: /Beard|Moustache|Eyebrow$/ },
      eye: { kind: 'white', dx: 28, dy: 2, rw: 11, rh: 12, pr: 7.4, iris: '#4f7f99', line: '#4a2416' },
      brow: { c: ST.shade(beard, 0.2), w: 6, gap: 7, arch: 6, len: 1.15 },
      mouth: { y: 45, w: 0.9, line: '#5a2414', inside: '#4f1622', tongue: '#f07a8c', teeth: '#fffaf0' },
      outline: function (g, V) { ST.headPath(g, V.cx, V.cy, rx * (1 - Math.abs(V.yaw) * 0.03), ry, 0.72, 0.78); },
      nose: function (g, V) { var x = V.fx + V.yaw * 9, y = V.fy + 17; ST.ell(g, x, y, 10, 8, ST.mix(skin, '#ee8a66', 0.55), ST.line(skin, 0.45), 3.2); ST.ell(g, x - 3, y - 3, 3, 2, ST.rgba('#ffffff', 0.5)); },
      cheeks: function (g, V) {
        blush(g, V, '#f0805e', 0.3, 56, 16, 13, 8);
        [1, -1].forEach(function (s) { [[44, 8], [52, 13], [60, 7], [50, 4]].forEach(function (p) { ST.ell(g, V.fx + s * p[0] * V.q, V.fy + p[1], 1.7, 1.7, ST.mix(skin, '#b0562c', 0.7)); }); });
      } };
    F.face = skinFace(F);
    F.parts = [
      { name: 'Moustache', z: 'top', rig: { depth: 0.8 }, box: function (V) { return [V.fx - 44, V.fy + 14, V.fx + 44, V.fy + 52]; }, draw: function (g, V) {
        var x = V.fx + V.yaw * 4, y = V.fy, q = V.q, c = ST.shade(beard, 0.12);
        g.beginPath(); g.moveTo(x, y + 27);
        g.bezierCurveTo(x + 10 * q, y + 23, x + 25 * q, y + 27, x + 29 * q, y + 39);
        g.bezierCurveTo(x + 18 * q, y + 40, x + 8 * q, y + 39, x, y + 34);
        g.bezierCurveTo(x - 8 * q, y + 39, x - 18 * q, y + 40, x - 29 * q, y + 39);
        g.bezierCurveTo(x - 25 * q, y + 27, x - 10 * q, y + 23, x, y + 27);
        g.closePath(); ST.fs(g, c, ST.line(c, 0.5), 3);
      } },
      { name: 'Hat', z: 'front', draw: function (g, V) {
        var by = V.cy - 40 + V.pitch * 8, x = V.cx - V.yaw * 6, top = V.cy - ry - 22, i;
        function dome() { g.beginPath(); g.moveTo(V.cx - rx - 5, by - 6); g.bezierCurveTo(V.cx - rx - 8, V.cy - ry - 8, x - 44, top, x, top); g.bezierCurveTo(x + 44, top, V.cx + rx + 8, V.cy - ry - 8, V.cx + rx + 5, by - 6); g.closePath(); }
        ST.cel(g, dome, hat, -7, -6, 0.16);
        g.save(); dome(); g.clip(); g.globalAlpha = 0.28;
        for (i = -3; i <= 3; i++) ST.stroke(g, [x + i * 24, by - 20, x + i * 21, V.cy - ry + 4, x + i * 9, top + 4], ST.tint(hat, 0.5), 2.4);
        g.restore(); dome(); g.strokeStyle = ST.line(hat); g.lineWidth = ST.LW; g.stroke();
        function brim() { g.beginPath(); g.moveTo(V.cx - rx - 9, by - 24); g.quadraticCurveTo(V.cx, by - 31, V.cx + rx + 9, by - 24); g.lineTo(V.cx + rx + 9, by - 3); g.quadraticCurveTo(V.cx, by + 7, V.cx - rx - 9, by - 3); g.closePath(); }
        var bc = ST.tint(hat, 0.22); brim(); g.lineJoin = 'round'; ST.fs(g, bc, ST.line(hat));
        g.save(); brim(); g.clip(); g.globalAlpha = 0.5; for (i = -8; i <= 8; i++) ST.stroke(g, [V.cx + i * 12, by - 32, V.cx + i * 12, by - 10, V.cx + i * 12, by + 10], ST.line(hat, 0.3), 1.8); g.restore();
      } },
      { name: 'Beard', z: 'front', draw: function (g, V) {
        var cx = V.cx, cy = V.cy, q = V.q, fx = V.fx, fy = V.fy;
        g.beginPath(); g.moveTo(cx - rx - 1, cy - 12);
        g.bezierCurveTo(cx - rx - 7, cy + 44, cx - rx * 0.7, cy + ry + 13, cx, cy + ry + 14);
        g.bezierCurveTo(cx + rx * 0.7, cy + ry + 13, cx + rx + 7, cy + 44, cx + rx + 1, cy - 12);
        g.lineTo(cx + rx - 13, cy - 12);
        g.bezierCurveTo(cx + rx - 15, cy + 16, fx + 56 * q, fy + 20, fx + 34 * q, fy + 24);
        g.quadraticCurveTo(fx, fy + 27, fx - 34 * q, fy + 24);
        g.bezierCurveTo(fx - 56 * q, fy + 20, cx - rx + 15, cy + 16, cx - rx + 13, cy - 12);
        g.closePath(); ST.fs(g, beard, ST.line(beard));
        g.globalAlpha = 0.5; [[-40, 62], [0, 70], [40, 62], [-22, 74], [22, 74]].forEach(function (p) { ST.stroke(g, [cx + p[0] - 5, cy + p[1] - 6, cx + p[0], cy + p[1] + 2, cx + p[0] + 5, cy + p[1] - 6], ST.tint(beard, 0.3), 2.6); }); g.globalAlpha = 1;
      } },
      { name: 'Hat tassel', z: 'back', rig: { wobble: true }, draw: function (g, V) { cloud(g, V.cx - V.yaw * 6, V.cy - ry - 32 + V.pitch * 6, 10, 7, 8, '#fff1dc', ST.line('#fff1dc', 0.4)); } },
      ear(null, 1, skin, 86, 8, 11, 14), ear(null, -1, skin, 86, 8, 11, 14)
    ];
    add(F);
  })();

  /* ── 4. Nan: a grandparent, golden-olive skin, silver hair in a bun, round glasses ── */
  (function () {
    var skin = '#dba56e', hair = '#ece9f4', frame = '#f0564a', rx = 84, ry = 80, hl = ST.mix(hair, '#6d5a9a', 0.5);
    var F = { id: 'nan', name: 'Nan', line1: 'A grandparent with a silver bun, round glasses and smile lines.', skin: skin, home: 'puddle', hair: { colour: hair, parts: /Hair |Eyebrow$/ },
      eye: { kind: 'dot', dx: 30, dy: -4, rw: 6, rh: 6, pr: 6, line: '#3a2330' },
      brow: { c: ST.mix(hair, '#6d5a9a', 0.42), w: 3.6, gap: 20, arch: 6, len: 2 },
      mouth: { y: 40, w: 0.95, line: '#8a3640', inside: '#4f1622', tongue: '#f07a8c', teeth: '#fffaf0' },
      outline: function (g, V) { ST.headPath(g, V.cx, V.cy, rx * (1 - Math.abs(V.yaw) * 0.03), ry, 0.68, 0.6); },
      nose: function (g, V) { var x = V.fx + V.yaw * 7, y = V.fy + 16; ST.stroke(g, [x - 5, y, x, y + 6, x + 5, y], ST.line(skin, 0.4), 3.2); },
      cheeks: function (g, V) {
        blush(g, V, '#ec6f5c', 0.4, 52, 24, 14, 9);
        var c = ST.rgba(ST.line(skin, 0.4), 0.7);
        [1, -1].forEach(function (s) {
          ST.stroke(g, [V.fx + s * 26 * V.q, V.fy + 34, V.fx + s * 31 * V.q, V.fy + 42, V.fx + s * 27 * V.q, V.fy + 50], c, 2.2);           // smile lines
          ST.stroke(g, [V.fx + s * 54 * V.q, V.fy - 8, V.fx + s * 59 * V.q, V.fy - 9, V.fx + s * 63 * V.q, V.fy - 12], c, 2);                // laughter lines by the eyes
          ST.stroke(g, [V.fx + s * 54 * V.q, V.fy - 3, V.fx + s * 59 * V.q, V.fy - 2, V.fx + s * 63 * V.q, V.fy + 1], c, 2);
        });
      } };
    F.face = skinFace(F);
    F.parts = [
      { name: 'Glasses', z: 'top', rig: { depth: 0.6 }, box: function (V) { return [V.cx - 110, V.fy - 36, V.cx + 110, V.fy + 28]; }, draw: function (g, V) {
        var ey = V.fy - 4, r = 20, xs = [1, -1].map(function (s) { return V.fx + s * 30 * V.q; }), far = [1, -1].map(function (s) { return s * V.yaw > 0 ? 1 - 0.3 * Math.abs(V.yaw) : 1; });
        ST.stroke(g, [xs[1] + r * V.q * far[1] - 1, ey - 3, (xs[0] + xs[1]) / 2, ey - 9, xs[0] - r * V.q * far[0] + 1, ey - 3], frame, 3.6);
        [0, 1].forEach(function (i) {
          var s = i ? -1 : 1, rw = r * V.q * far[i];
          ST.stroke(g, [xs[i] + s * rw, ey - 4, xs[i] + s * (rw + 8), ey - 6, V.cx + s * (rx - 3), ey - 5], frame, 3.2);
          g.beginPath(); g.ellipse(xs[i], ey, rw, r, 0, 0, 7); g.fillStyle = ST.rgba('#ffffff', 0.1); g.fill();
          g.strokeStyle = ST.line(frame, 0.45); g.lineWidth = 6.4; g.stroke(); g.strokeStyle = frame; g.lineWidth = 3.6; g.stroke();
          ST.stroke(g, [xs[i] - rw * 0.55, ey - r * 0.5, xs[i] - rw * 0.3, ey - r * 0.68, xs[i] - rw * 0.02, ey - r * 0.7], ST.rgba('#ffffff', 0.6), 2.2);
        });
      } },
      { name: 'Hair top', z: 'front', rig: { still: true }, draw: function (g, V) {
        var hx0 = V.cx + V.yaw * 18, hy = V.pitch * 10, cx = V.cx, cy = V.cy;
        crown(g, V, rx, ry, 5, 4);
        g.lineTo(cx + rx - 9, cy - 12 + hy * 0.4);
        g.bezierCurveTo(hx0 + 44, cy - 30 + hy, hx0 + 8, cy - ry + 46 + hy, hx0 - 24, cy - ry + 21 + hy);
        g.quadraticCurveTo(hx0 - 54, cy - ry + 36 + hy, cx - rx + 9, cy - 10 + hy * 0.4);
        g.closePath(); ST.fs(g, hair, ST.line(hair, 0.42));
        ST.stroke(g, [hx0 - 22, cy - ry + 8, hx0 + 22, cy - ry + 10, cx + rx - 14, cy - 34], ST.rgba(hl, 0.55), 2.6);
        ST.stroke(g, [hx0 - 30, cy - ry + 10, hx0 - 58, cy - ry + 18, cx - rx + 8, cy - 30], ST.rgba(hl, 0.55), 2.6);
      } },
      { name: 'Hair back', z: 'back', rig: { still: true }, draw: function (g, V) { crown(g, V, rx, ry, 9, 22); g.closePath(); ST.fs(g, ST.shade(hair, 0.08), ST.line(hair, 0.42)); } },
      { name: 'Hair bun', z: 'back', rig: { still: true }, draw: function (g, V) {
        var x = V.cx + 4 - V.yaw * 10, y = V.cy - ry - 14 + V.pitch * 8;
        ST.ell(g, x, y, 27, 24, hair, ST.line(hair, 0.42));
        ST.stroke(g, [x - 14, y + 2, x - 6, y - 14, x + 8, y - 10], ST.rgba(hl, 0.6), 2.6); ST.stroke(g, [x + 8, y - 10, x + 16, y - 2, x + 6, y + 8], ST.rgba(hl, 0.6), 2.6);
      } },
      ear(null, 1, skin, 82, 10, 11, 14), ear(null, -1, skin, 82, 10, 11, 14)
    ];
    add(F);
  })();

  /* ── 5. Pixel: a robot, a cream shell, a dark screen with lit eyes, a wobbling antenna ── */
  (function () {
    var shell = '#f3eee4', screen = '#131c2b', led = '#3fe0f5', mint = '#35cdb0', coral = '#ff6b5e', hw = 88;
    function visor(g, V) { ST.rr(g, V.cx + V.yaw * 15 - 70, V.cy + 2 + V.pitch * 9 - 47, 140, 94, 30); }
    var F = { id: 'pixel', name: 'Pixel', line1: 'A robot: a cream shell, eyes made of light and an antenna that wobbles.', skin: shell, home: 'bolt', turn: 30, nod: 13, everythingTurns: true,
      eye: { kind: 'led', dx: 27, dy: -8, rw: 8, rh: 11, iris: led, line: led },
      brow: { c: '#2bb8d4', w: 4, gap: 9, arch: 1, slope: -2, len: 1.1 },
      mouth: { y: 22, w: 0.95, lw: 3.6, led: true, line: led, inside: '#0d4a63', tongue: null, teeth: null },
      outline: function (g, V) { var w = hw * (1 - Math.abs(V.yaw) * 0.03); ST.rr(g, V.cx - w, V.cy - 70, w * 2, 152, 42); },
      clip: visor,
      cheeks: function (g, V) { g.globalAlpha = 0.85; [1, -1].forEach(function (s) { [0, 1, 2].forEach(function (i) { ST.ell(g, V.fx + s * (42 + i * 6) * V.q, V.fy + 14 + (i % 2) * 5, 2, 2, '#ff6fa3'); }); }); g.globalAlpha = 1; },
      face: function (g, V) {
        ST.cel(g, function (q) { F.outline(q, V); }, shell, -7, -8, 0.15);
        F.outline(g, V); g.strokeStyle = ST.line(shell, 0.5); g.lineWidth = ST.LW; g.stroke();
        [1, -1].forEach(function (s) { ST.ell(g, V.cx + s * 68, V.cy - 56, 3.4, 3.4, ST.shade(shell, 0.3)); });                       // two rivets
        visor(g, V); ST.fs(g, screen, ST.line(shell, 0.62), 3.4);
        g.save(); visor(g, V); g.clip();
        g.beginPath(); g.moveTo(V.cx - 20, V.cy - 60); g.lineTo(V.cx + 14, V.cy - 60); g.lineTo(V.cx - 34, V.cy + 60); g.lineTo(V.cx - 68, V.cy + 60); g.closePath(); g.fillStyle = ST.rgba('#ffffff', 0.05); g.fill();
        g.restore();
        visor(g, V); g.strokeStyle = ST.rgba(led, 0.22); g.lineWidth = 1.6; g.stroke();
      } };
    function bolt(s) {
      return { name: s > 0 ? 'Left Ear' : 'Right Ear', z: 'back', draw: function (g, V) {
        var x = V.cx + s * (hw + 4) - V.yaw * 10, y = V.cy + 4;
        ST.rr(g, x - 9, y - 19, 18, 38, 7); ST.fs(g, mint, ST.line(mint)); ST.ell(g, x + s * 2, y, 3, 3, ST.line(mint, 0.3));
      } };
    }
    F.parts = [
      { name: 'Antenna', z: 'back', rig: { wobble: true }, draw: function (g, V) {
        var x = V.cx - V.yaw * 8, y0 = V.cy - 66, y1 = V.cy - 104 + V.pitch * 6, steel = '#aeb9c9';
        ST.limb(g, x, y0, x, y1 + 6, 5, steel, ST.line(steel), 3);
        ST.ell(g, x, y1, 9.5, 9.5, coral, ST.line(coral)); ST.ell(g, x - 3, y1 - 3, 2.6, 2.6, ST.rgba('#ffffff', 0.6));
        ST.rr(g, x - 13, y0 - 6, 26, 10, 4); ST.fs(g, steel, ST.line(steel), 3);
      } },
      bolt(1), bolt(-1)
    ];
    add(F);
  })();

  /* ── 6. Bramble: a monster, purple fur, two striped horns, one fang ── */
  (function () {
    var fur = '#8f60e8', pale = '#d9c7ff', horn = '#ffe7b0', dark = '#3b1d6b', rx = 94, ry = 80;
    var F = { id: 'bramble', name: 'Bramble', line1: 'A soft monster: purple fur, striped horns, lime eyes and one fang.', skin: fur, home: 'bramble', everythingTurns: true,
      eye: { kind: 'white', dx: 23, dy: -10, rw: 18, rh: 21, pr: 9, iris: '#b4ee45', line: dark },
      brow: { c: dark, w: 6.5, gap: 6, arch: 7, len: 0.72, slope: -1.5 },
      mouth: { y: 40, w: 1.22, line: dark, inside: '#4a1650', tongue: '#ff7eb6', teeth: '#fff6dc', fang: true },
      outline: function (g, V) { ST.headPath(g, V.cx, V.cy + 2, rx * (1 - Math.abs(V.yaw) * 0.03), ry, 0.78, 0.8); },
      nose: function (g, V) { var x = V.fx + V.yaw * 6, y = V.fy + 15; g.beginPath(); g.moveTo(x - 6, y); g.quadraticCurveTo(x, y - 3, x + 6, y); g.quadraticCurveTo(x + 2, y + 7, x, y + 7); g.quadraticCurveTo(x - 2, y + 7, x - 6, y); g.closePath(); ST.fs(g, dark, dark, 2); },
      cheeks: function (g, V) { blush(g, V, '#ff7eb6', 0.42, 64, 24, 13, 8); },
      face: function (g, V) {
        var cx = V.cx, cy = V.cy, ln = ST.line(fur), tx = cx - V.yaw * 8;
        g.lineJoin = 'round';
        [1, -1].forEach(function (s) { [[14, 0], [30, 5], [46, 0]].forEach(function (p, i) {                                        // fur at the cheeks
          var x = cx + s * (rx - 6 - i * 3), y = cy + p[0]; g.beginPath(); g.moveTo(x, y - 9); g.lineTo(x + s * (17 - p[1]), y + 4); g.lineTo(x, y + 9); g.closePath(); ST.fs(g, fur, ln);
        }); });
        [[-13, -15], [0, -24], [13, -15]].forEach(function (p) { g.beginPath(); g.moveTo(tx + p[0] - 9, cy - ry + 10); g.lineTo(tx + p[0] * 1.5, cy - ry + p[1]); g.lineTo(tx + p[0] + 9, cy - ry + 10); g.closePath(); ST.fs(g, fur, ln); });   // and on top
        ST.cel(g, function (q) { F.outline(q, V); }, fur, -7, -8, 0.15);
        g.save(); F.outline(g, V); g.clip(); g.globalAlpha = 0.5;
        [[-52, -44, 7], [-34, -56, 4.5], [50, -50, 6], [62, -34, 4]].forEach(function (p) { ST.ell(g, cx + p[0] - V.yaw * 8, cy + p[1], p[2], p[2] * 0.85, ST.shade(fur, 0.3)); });
        g.restore();
        F.outline(g, V); g.strokeStyle = ln; g.lineWidth = ST.LW; g.stroke();
      } };
    function hornPart(s) {
      return { name: (s > 0 ? 'Left' : 'Right') + ' Horn', z: 'back', draw: function (g, V) {
        var bx = V.cx + s * 54 - V.yaw * 12, by = V.cy - ry + 20 + V.pitch * 6;
        function path() { g.beginPath(); g.moveTo(bx - s * 13, by); g.quadraticCurveTo(bx - s * 6, by - 30, bx + s * 20, by - 46); g.quadraticCurveTo(bx + s * 18, by - 18, bx + s * 13, by + 4); g.closePath(); }
        path(); ST.fs(g, horn, ST.line(horn, 0.5));
        g.save(); path(); g.clip(); [[-18, 0.9], [-30, 0.6]].forEach(function (p) { ST.stroke(g, [bx - s * 16, by + p[0], bx + s * 2, by + p[0] - 5, bx + s * 22, by + p[0] + 3], ST.rgba(ST.line(horn, 0.5), 0.7), 2.6); }); g.restore();
      } };
    }
    F.parts = [
      { name: 'Chops', z: 'front', rig: { depth: 0.8 }, draw: function (g, V) { g.save(); F.outline(g, V); g.clip(); ST.ell(g, V.fx + V.yaw * 3, V.fy + 40, 52 * V.q, 31, pale); g.restore(); } },
      hornPart(1), hornPart(-1)
    ];
    add(F);
  })();
})(typeof self !== 'undefined' ? self : this);
