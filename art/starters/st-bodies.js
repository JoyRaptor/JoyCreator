/* Starter bodies: the four bodies.
 *
 * A body is: Left Arm and Right Arm (ONE straight drawing each, shoulder to hand: the rig bends it at the elbow), a Body folder with
 * the Torso, Left Leg and Right Leg (one straight drawing each, hip to foot) and anything that dangles (a scarf end, a tail).
 * No body shows any skin: hands are mittens, gloves, claws or paws, so every face (any skin, any creature) sits on every body.
 *
 * Joints. A shoulder's round end has no line and sits wholly INSIDE the torso, in the torso's colour, so at any angle the arm seems
 * to grow out of the body. A hip's round end is behind the torso. The pins (where each limb turns) are written down here, exactly,
 * in body.pins, instead of being guessed from the pixels.
 */
(function (root) {
  'use strict';
  var ST = root.ST, DEG = ST.DEG, CX = 256;
  ST.bodies = []; ST.body = {};
  function add(B) { ST.bodies.push(B); ST.body[B.id] = B; }
  ST.GROUND = 468;

  /** One arm. A = { sx, sy (the shoulder), len, w, rest (degrees out from straight down), draw(g, S, W, ux, uy, side) }. */
  function arm(B, side) {
    var A = B.arm, S = { x: CX + side * A.sx, y: A.sy }, th = A.rest * DEG, ux = side * Math.sin(th), uy = Math.cos(th), W = { x: S.x + ux * A.len, y: S.y + uy * A.len };
    B.pins[side > 0 ? 'armL' : 'armR'] = { a: S, b: { x: S.x + ux * A.len * 0.5, y: S.y + uy * A.len * 0.5 }, c: W };
    return ST.group(side > 0 ? 'Left Arm' : 'Right Arm', [ST.layer('01', [S.x - 60, S.y - 40, S.x + 60, S.y + A.len + 50], function (g) { A.draw(g, S, W, ux, uy, side); })]);
  }
  /** One leg. L = { hx, hy (the hip), ay (the ankle), draw(g, H, K, side) }. */
  function leg(B, side) {
    var L = B.leg, H = { x: CX + side * L.hx, y: L.hy }, K = { x: H.x, y: L.ay };
    B.pins[side > 0 ? 'legL' : 'legR'] = { a: H, b: { x: H.x, y: (H.y + K.y) / 2 }, c: K };
    return ST.layer(side > 0 ? 'Left Leg' : 'Right Leg', [H.x - 60, H.y - 30, H.x + 60, ST.GROUND + 8], function (g) { L.draw(g, H, K, side); });
  }
  ST.bodyDoc = function (B) { B.pins = {}; return { armL: arm(B, 1), armR: arm(B, -1), body: ST.group('Body', (B.over ? B.over() : []).concat([ST.layer('Torso', [CX - 130, B.neck.y - 30, CX + 130, ST.GROUND], B.torso), leg(B, 1), leg(B, -1)], B.under ? B.under() : [])) }; };

  /** a mitten: a round hand with a thumb on the body's side */
  function mitten(g, W, ux, uy, side, r, fill) {
    var hx = W.x + ux * (r * 0.72), hy = W.y + uy * (r * 0.72), nx = -side * uy, ny = side * ux, ln = ST.line(fill);
    ST.ell(g, hx + nx * r * 0.86 - ux * 2, hy + ny * r * 0.86 - uy * 2, r * 0.46, r * 0.46, fill, ln);
    ST.ell(g, hx, hy, r, r, fill, ln);
  }
  /** a foot seen from the front: a rounded shoe, a little longer on the outside, flat on the ground */
  function shoe(g, x, top, side, w, fill, sole) {
    var y0 = top, y1 = ST.GROUND, x0 = x - w * 0.5 - (side < 0 ? 9 : 0), x1 = x + w * 0.5 + (side > 0 ? 9 : 0), r = Math.min(13, (y1 - y0) * 0.6);
    function path() { g.beginPath(); g.moveTo(x0 + r, y0); g.lineTo(x1 - r, y0); g.quadraticCurveTo(x1, y0, x1, y0 + r); g.lineTo(x1, y1 - 4); g.quadraticCurveTo(x1, y1, x1 - 4, y1); g.lineTo(x0 + 4, y1); g.quadraticCurveTo(x0, y1, x0, y1 - 4); g.lineTo(x0, y0 + r); g.quadraticCurveTo(x0, y0, x0 + r, y0); g.closePath(); }
    path(); ST.fs(g, fill, ST.line(fill));
    if (sole) { g.save(); path(); g.clip(); g.fillStyle = sole; g.fillRect(x0 - 4, y1 - 6, x1 - x0 + 8, 10); g.restore(); path(); g.strokeStyle = ST.line(fill); g.lineWidth = ST.LW; g.stroke(); }
  }

  /* ── 1. Puddle: small, bell-shaped, a yellow raincoat and red boots ── */
  (function () {
    var coat = '#ffc531', red = '#ff5a4f', tights = '#3d4f99';
    function bell(g) {
      g.beginPath(); g.moveTo(CX - 30, 291); g.quadraticCurveTo(CX - 51, 291, CX - 57, 313); g.lineTo(CX - 81, 391);
      g.quadraticCurveTo(CX - 86, 410, CX - 65, 412); g.quadraticCurveTo(CX, 420, CX + 65, 412); g.quadraticCurveTo(CX + 86, 410, CX + 81, 391);
      g.lineTo(CX + 57, 313); g.quadraticCurveTo(CX + 51, 291, CX + 30, 291); g.closePath();
    }
    add({ id: 'puddle', name: 'Puddle', line1: 'Small and bell-shaped: a yellow raincoat, mittens and red boots.', face: 'juno', neck: { x: CX, y: 300 },
      arm: { sx: 40, sy: 317, len: 76, w: 25, rest: 9, draw: function (g, S, W, ux, uy, side) {
        ST.limb(g, S.x, S.y, W.x, W.y, 25, coat, ST.line(coat), ST.LW, 14);
        ST.band(g, S.x, S.y, W.x, W.y, 25, 68, 74, ST.shade(coat, 0.2));
        mitten(g, W, ux, uy, side, 14, red);
      } },
      leg: { hx: 25, hy: 398, ay: 446, draw: function (g, H, K, side) {
        ST.limb(g, H.x, H.y, K.x, K.y - 4, 19, tights, ST.line(tights));
        ST.rr(g, K.x - 14, K.y - 20, 28, 28, 6); ST.fs(g, red, ST.line(red));
        shoe(g, K.x, K.y, side, 30, red, ST.shade(red, 0.3));
        ST.band(g, K.x - 14, K.y - 16, K.x + 14, K.y - 16, 4, 2, 26, ST.tint(red, 0.35));
      } },
      torso: function (g) {
        ST.cel(g, bell, coat, -8, -9, 0.15);
        g.save(); bell(g); g.clip();
        ST.stroke(g, [CX, 290, CX, 350, CX, 420], ST.line(coat, 0.3), 3);                                                         // the front edge
        [1, -1].forEach(function (s) { ST.rr(g, CX + s * 43 - 16, 370, 32, 9, 4.5); ST.fs(g, ST.shade(coat, 0.1), ST.line(coat, 0.3), 2.6); });                         // pocket flaps
        g.restore();
        bell(g); g.strokeStyle = ST.line(coat); g.lineWidth = ST.LW; g.stroke();
        [318, 346, 374].forEach(function (y) { ST.rr(g, CX - 9, y - 4, 18, 8, 4); ST.fs(g, red, ST.line(red), 2.6); });           // toggles
        [1, -1].forEach(function (s) { g.beginPath(); g.moveTo(CX + s * 3, 296); g.lineTo(CX + s * 30, 293); g.quadraticCurveTo(CX + s * 30, 310, CX + s * 14, 314); g.closePath(); ST.fs(g, ST.tint(coat, 0.25), ST.line(coat), 3); });   // collar
      } });
  })();

  /* ── 2. Stripes: tall and straight, a striped jumper, a scarf whose end swings ── */
  (function () {
    var wool = '#1fb5a8', cream = '#fff1dc', trouser = '#43356e', scarf = '#ff6b5e', boot = '#e9a24d';
    function shape(g) {
      g.beginPath(); g.moveTo(CX - 24, 249); g.quadraticCurveTo(CX - 54, 251, CX - 57, 276); g.lineTo(CX - 51, 356);
      g.quadraticCurveTo(CX - 51, 384, CX - 30, 386); g.lineTo(CX + 30, 386); g.quadraticCurveTo(CX + 51, 384, CX + 51, 356);
      g.lineTo(CX + 57, 276); g.quadraticCurveTo(CX + 54, 251, CX + 24, 249); g.closePath();
    }
    add({ id: 'stripes', name: 'Stripes', line1: 'Tall and straight: a striped jumper, gloves, long legs and a scarf that swings.', face: 'mae', neck: { x: CX, y: 248 },
      arm: { sx: 43, sy: 276, len: 100, w: 23, rest: 7, draw: function (g, S, W, ux, uy, side) {
        ST.limb(g, S.x, S.y, W.x, W.y, 23, wool, ST.line(wool), ST.LW, 13);
        ST.band(g, S.x, S.y, W.x, W.y, 23, 78, 84, cream); ST.band(g, S.x, S.y, W.x, W.y, 23, 90, 96, cream);
        mitten(g, W, ux, uy, side, 13.5, cream);
      } },
      leg: { hx: 23, hy: 372, ay: 446, draw: function (g, H, K, side) {
        ST.limb(g, H.x, H.y, K.x, K.y - 2, 22, trouser, ST.line(trouser));
        shoe(g, K.x, K.y - 2, side, 30, boot, ST.shade(boot, 0.35));
        ST.band(g, K.x - 13, K.y - 3, K.x + 13, K.y - 3, 7, 0, 26, ST.tint(trouser, 0.18));
      } },
      over: function () { return [ST.layer('Scarf end', [CX - 60, 250, CX + 20, 350], function (g) {
        var x = CX - 19, y0 = 268, y1 = 326, i;
        ST.rr(g, x - 10, y0, 20, y1 - y0, 5); ST.fs(g, scarf, ST.line(scarf));
        for (i = 0; i < 4; i++) ST.stroke(g, [x - 7.5 + i * 5, y1 - 1, x - 7.5 + i * 5, y1 + 4, x - 7.5 + i * 5, y1 + 8], ST.line(scarf, 0.25), 3);
        ST.band(g, x - 10, y1 - 14, x + 10, y1 - 14, 5, 2, 18, ST.tint(scarf, 0.4));
      })]; },
      torso: function (g) {
        ST.cel(g, shape, wool, -7, -8, 0.15);
        g.save(); shape(g); g.clip();
        g.fillStyle = cream; g.fillRect(CX - 70, 304, 140, 10); g.fillRect(CX - 70, 326, 140, 10);
        g.fillStyle = ST.shade(wool, 0.2); g.fillRect(CX - 70, 348, 140, 8);
        g.fillStyle = trouser; g.fillRect(CX - 70, 356, 140, 40);
        g.restore();
        shape(g); g.strokeStyle = ST.line(wool); g.lineWidth = ST.LW; g.stroke();
        g.save(); g.beginPath(); g.rect(CX - 70, 357, 140, 40); g.clip(); shape(g); g.strokeStyle = ST.line(trouser); g.lineWidth = ST.LW; g.stroke(); g.restore();
        g.beginPath(); g.moveTo(CX - 40, 252); g.quadraticCurveTo(CX, 262, CX + 40, 252); g.quadraticCurveTo(CX + 46, 262, CX + 38, 270); g.quadraticCurveTo(CX, 284, CX - 38, 270); g.quadraticCurveTo(CX - 46, 262, CX - 40, 252); g.closePath(); ST.fs(g, scarf, ST.line(scarf));   // the scarf round the neck
        ST.ell(g, CX - 19, 271, 11, 8, scarf, ST.line(scarf));                                                                                                                                                                                                    // its knot
      } });
  })();

  /* ── 3. Bolt: a boxy tin robot, a gauge and a heart light, hose arms with claws ── */
  (function () {
    var tin = '#35cdb0', hose = '#aeb9c9', steel = '#5f6d86', cream = '#f3eee4', coral = '#ff6b5e';
    function box(g) { ST.rr(g, CX - 62, 272, 124, 100, 22); }
    function ribs(g, ax, ay, bx, by, w, from, to) { for (var d = from; d <= to; d += 9) ST.band(g, ax, ay, bx, by, w, d, d + 2.4, ST.line(hose, 0.3)); }
    add({ id: 'bolt', name: 'Bolt', line1: 'A boxy tin robot: a dial, a heart light, hose arms and claws.', face: 'pixel', neck: { x: CX, y: 282 },
      arm: { sx: 63, sy: 300, len: 82, w: 16, rest: 10, draw: function (g, S, W, ux, uy, side) {
        ST.limb(g, S.x, S.y, W.x, W.y, 16, hose, ST.line(hose));
        ribs(g, S.x, S.y, W.x, W.y, 16, 18, 70);
        var hx = W.x + ux * 12, hy = W.y + uy * 12, a = Math.atan2(uy, ux);
        g.beginPath(); g.arc(hx, hy, 15, a + 0.62, a - 0.62 + Math.PI * 2); g.lineTo(hx + ux * 3, hy + uy * 3); g.closePath(); g.lineJoin = 'round'; ST.fs(g, tin, ST.line(tin));        // the claw
        ST.ell(g, W.x, W.y, 10.5, 10.5, steel, ST.line(steel), 3);                                                                                                                         // the wrist
        ST.ell(g, S.x, S.y, 13.5, 13.5, steel, ST.line(steel)); ST.ell(g, S.x, S.y, 4.5, 4.5, ST.tint(steel, 0.35));                                                                       // the shoulder: a ball the arm turns on
      } },
      leg: { hx: 27, hy: 366, ay: 444, draw: function (g, H, K, side) {
        ST.limb(g, H.x, H.y, K.x, K.y - 2, 17, hose, ST.line(hose));
        ribs(g, H.x, H.y, K.x, K.y, 17, 14, 64);
        shoe(g, K.x, K.y - 4, side, 36, tin, ST.shade(tin, 0.4));
      } },
      torso: function (g) {
        ST.rr(g, CX - 26, 266, 52, 14, 6); ST.fs(g, steel, ST.line(steel));                                                         // the collar the head sits in
        ST.cel(g, box, tin, -8, -9, 0.16);
        g.save(); box(g); g.clip(); g.fillStyle = ST.shade(tin, 0.24); g.fillRect(CX - 70, 358, 140, 20); g.restore();
        box(g); g.strokeStyle = ST.line(tin); g.lineWidth = ST.LW; g.stroke();
        ST.rr(g, CX - 42, 290, 84, 58, 12); ST.fs(g, cream, ST.line(tin, 0.5), 3);                                                 // the front panel
        ST.ell(g, CX - 17, 318, 17, 17, '#ffffff', ST.line(steel, 0.3), 3);                                                         // the dial
        for (var i = -2; i <= 2; i++) { var a = -Math.PI / 2 + i * 0.5; ST.stroke(g, [CX - 17 + Math.cos(a) * 11, 318 + Math.sin(a) * 11, CX - 17 + Math.cos(a) * 12.5, 318 + Math.sin(a) * 12.5, CX - 17 + Math.cos(a) * 14, 318 + Math.sin(a) * 14], steel, 2); }
        ST.stroke(g, [CX - 17, 318, CX - 13, 312, CX - 9, 307], coral, 3); ST.ell(g, CX - 17, 318, 3, 3, steel);
        g.beginPath(); g.moveTo(CX + 22, 322); g.bezierCurveTo(CX + 6, 312, CX + 12, 298, CX + 22, 306); g.bezierCurveTo(CX + 32, 298, CX + 38, 312, CX + 22, 322); g.closePath(); ST.fs(g, coral, ST.line(coral), 3);   // the heart light
        [['#ffc531', -4], ['#3fe0f5', 9], ['#ff6fa3', 22]].forEach(function (b) { ST.ell(g, CX + 6 + b[1], 337, 4.2, 4.2, b[0], ST.line(b[0], 0.4), 2); });
        [[-52, 282], [52, 282], [-52, 350], [52, 350]].forEach(function (p) { ST.ell(g, CX + p[0], p[1], 3, 3, ST.line(tin, 0.35)); });
      } });
  })();

  /* ── 4. Bramble: round and pear-shaped, purple fur, a pale tummy, paws and a striped tail ── */
  (function () {
    var fur = '#8f60e8', pale = '#d9c7ff', claw = '#ffe7b0';
    function pear(g) {
      g.beginPath(); g.moveTo(CX - 28, 290); g.quadraticCurveTo(CX - 49, 292, CX - 53, 316);
      g.bezierCurveTo(CX - 59, 342, CX - 86, 372, CX - 79, 406); g.bezierCurveTo(CX - 74, 438, CX - 30, 442, CX, 442);
      g.bezierCurveTo(CX + 30, 442, CX + 74, 438, CX + 79, 406); g.bezierCurveTo(CX + 86, 372, CX + 59, 342, CX + 53, 316);
      g.quadraticCurveTo(CX + 49, 292, CX + 28, 290); g.closePath();
    }
    function claws(g, x, y, ux, uy, n, spread, r) { var nx = -uy, ny = ux; for (var i = 0; i < n; i++) { var k = (i - (n - 1) / 2) * spread; ST.ell(g, x + nx * k, y + ny * k, r * 0.8, r, claw, ST.line(claw, 0.5), 2.4, Math.atan2(uy, ux) + Math.PI / 2); } }
    add({ id: 'bramble', name: 'Bramble', line1: 'Round and pear-shaped: purple fur, a pale tummy, clawed paws and a tail that swings.', face: 'bramble', neck: { x: CX, y: 294 },
      arm: { sx: 38, sy: 319, len: 92, w: 23, rest: 12, draw: function (g, S, W, ux, uy, side) {
        ST.limb(g, S.x, S.y, W.x, W.y, 23, fur, ST.line(fur), ST.LW, 13);
        var hx = W.x + ux * 9, hy = W.y + uy * 9;
        claws(g, hx + ux * 13, hy + uy * 13, ux, uy, 3, 9, 6);
        ST.ell(g, hx, hy, 16, 16, fur, ST.line(fur));
      } },
      leg: { hx: 31, hy: 402, ay: 450, draw: function (g, H, K, side) {
        ST.limb(g, H.x, H.y, K.x, K.y, 24, fur, ST.line(fur));
        var x = K.x + side * 7, y = K.y + 6;
        claws(g, x + side * 2, ST.GROUND - 6, 0, 1, 3, 12, 5.5);
        ST.ell(g, x, y, 28, 13, fur, ST.line(fur));
      } },
      under: function () { return [ST.layer('Tail', [CX + 40, 320, CX + 200, 460], function (g) {
        var pts = [[CX + 60, 420], [CX + 96, 440], [CX + 136, 428], [CX + 160, 386]], i, t, P = [];
        for (i = 0; i <= 24; i++) { t = i / 24; var a = 1 - t; P.push([a * a * a * pts[0][0] + 3 * a * a * t * pts[1][0] + 3 * a * t * t * pts[2][0] + t * t * t * pts[3][0], a * a * a * pts[0][1] + 3 * a * a * t * pts[1][1] + 3 * a * t * t * pts[2][1] + t * t * t * pts[3][1]]); }
        function body() { g.beginPath(); var L = [], R = []; for (i = 0; i <= 24; i++) { var p = P[i], q = P[Math.min(24, i + 1)], o = P[Math.max(0, i - 1)], dx = q[0] - o[0], dy = q[1] - o[1], d = Math.hypot(dx, dy) || 1, w = 15 - 11 * (i / 24); L.push([p[0] - dy / d * w, p[1] + dx / d * w]); R.push([p[0] + dy / d * w, p[1] - dx / d * w]); } g.moveTo(L[0][0], L[0][1]); L.forEach(function (p) { g.lineTo(p[0], p[1]); }); g.lineTo(P[24][0] + 3, P[24][1] - 7); R.reverse().forEach(function (p) { g.lineTo(p[0], p[1]); }); g.closePath(); }
        g.lineJoin = 'round'; body(); ST.fs(g, fur, ST.line(fur));
        g.save(); body(); g.clip(); [9, 14, 19].forEach(function (k) { var p = P[k], q = P[k + 1], dx = q[0] - p[0], dy = q[1] - p[1], d = Math.hypot(dx, dy) || 1; ST.stroke(g, [p[0] - dy / d * 18, p[1] + dx / d * 18, p[0] + dx / d * 4, p[1] + dy / d * 4, p[0] + dy / d * 18, p[1] - dx / d * 18], pale, 5); }); g.restore();
        body(); g.strokeStyle = ST.line(fur); g.lineWidth = ST.LW; g.stroke();
      })]; },
      torso: function (g) {
        var ln = ST.line(fur); g.lineJoin = 'round';
        [1, -1].forEach(function (s) { [[386, 80], [402, 80], [418, 75]].forEach(function (p) { g.beginPath(); g.moveTo(CX + s * (p[1] - 6), p[0] - 8); g.lineTo(CX + s * (p[1] + 11), p[0] + 5); g.lineTo(CX + s * (p[1] - 6), p[0] + 8); g.closePath(); ST.fs(g, fur, ln); }); });   // fur at the hips
        ST.cel(g, pear, fur, -8, -9, 0.15);
        g.save(); pear(g); g.clip();
        ST.ell(g, CX, 392, 47, 43, pale);
        g.globalAlpha = 0.5; [[-62, 364, 6], [-68, 384, 4], [64, 370, 5.5], [58, 350, 3.6]].forEach(function (p) { ST.ell(g, CX + p[0], p[1], p[2], p[2] * 0.85, ST.shade(fur, 0.3)); });
        g.restore();
        pear(g); g.strokeStyle = ln; g.lineWidth = ST.LW; g.stroke();
      } });
  })();
})(typeof self !== 'undefined' ? self : this);
