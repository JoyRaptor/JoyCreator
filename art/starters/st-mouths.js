/* Starter faces: the mouth shapes.
 * Every face gets the same eleven drawings, by the names the app's lip-sync asks for (AL.SHAPES): Neutral, Aa, Ee, Oh, W-Oo, M, F,
 * L for talking; Smile and Surprised, which the rig also turns into buttons; and Frown, a button of its own (any mouth drawing whose
 * name is not a sound becomes one). A face says how its mouth is made (colours, width, a fang, a gap, lights) in face.mouth.
 */
(function (root) {
  'use strict';
  var ST = root.ST;

  ST.MOUTHS = ['Neutral', 'Aa', 'Ee', 'Oh', 'W-Oo', 'M', 'F', 'L', 'Smile', 'Surprised', 'Frown'];

  /** mx, my: the middle of the closed mouth; q: how much narrower it is drawn at this angle. */
  ST.mouths = function (F, mx, my, q) {
    var m = F.mouth, s = (m.w || 1) * q, lw = m.lw || 4, box = [mx - 44, my - 26, mx + 44, my + 38], led = !!m.led;
    function L(name, fn, vis) { return ST.layer(name, box, function (g) { if (led) { g.shadowColor = m.line; g.shadowBlur = 5; } fn(g); }, vis); }
    function fang(g, y) { if (!m.fang) return; g.save(); g.shadowBlur = 0; g.beginPath(); g.moveTo(mx + 2.5 * s, y); g.quadraticCurveTo(mx + 3.5 * s, y - 11, mx + 7.5 * s, y - 11.5); g.quadraticCurveTo(mx + 11.5 * s, y - 11, mx + 12.5 * s, y); g.closePath(); ST.fs(g, m.teeth, ST.line(m.teeth, 0.5), 2.2); g.restore(); }
    function curve(g, w, bend, dy) { ST.stroke(g, [mx - w * s, my + (dy || 0), mx, my + (dy || 0) + bend, mx + w * s, my + (dy || 0)], m.line, lw); }
    /** an open mouth: flat (or smiling) on top, round underneath */
    function open(g, w, h, teeth, tongue, lift, tongueUp) {
      var a = w * s, top = my - 3 - (lift || 0);
      function path() { g.beginPath(); g.moveTo(mx - a, top); g.quadraticCurveTo(mx, my - 3 + (lift || 0) * 0.9, mx + a, top); g.bezierCurveTo(mx + a, my + h * 0.92, mx + a * 0.56, my + h, mx, my + h); g.bezierCurveTo(mx - a * 0.56, my + h, mx - a, my + h * 0.92, mx - a, top); g.closePath(); }
      path(); g.fillStyle = m.inside; g.fill();
      g.save(); path(); g.clip(); g.shadowBlur = 0;
      if (tongue && m.tongue) ST.ell(g, mx, tongueUp ? my + 2 : my + h - 2, a * 0.62, h * (tongueUp ? 0.34 : 0.42), m.tongue);
      if (teeth && m.teeth) { g.fillStyle = m.teeth; g.fillRect(mx - a - 2, top - 6, a * 2 + 4, 6 + (lift || 0) + 7.5); if (m.gap) { g.fillStyle = m.inside; g.fillRect(mx - 1.4, top - 4, 2.8, 16); } }
      if (m.fang) fang(g, my + h + 1);
      g.restore();
      path(); g.strokeStyle = m.line; g.lineWidth = lw; g.stroke();
    }
    function oval(g, rx, ry, dy) { ST.ell(g, mx, my + dy, rx * s, ry, m.inside, m.line, lw); }
    return ST.group('Mouth', [
      L('Neutral', function (g) { curve(g, 13, 8); fang(g, my + 4.5); }),
      L('Aa', function (g) { open(g, 13, 20, false, true); }, false),
      L('Ee', function (g) {
        ST.rr(g, mx - 16 * s, my - 5, 32 * s, 13, 6.5); ST.fs(g, m.teeth || m.inside, m.line, lw);
        g.save(); g.shadowBlur = 0; g.beginPath(); g.moveTo(mx - 13 * s, my + 1.5); g.lineTo(mx + 13 * s, my + 1.5); g.strokeStyle = ST.rgba(m.line, 0.55); g.lineWidth = 1.6; g.stroke();
        if (m.gap) { g.beginPath(); g.moveTo(mx, my - 4); g.lineTo(mx, my + 1); g.strokeStyle = m.inside; g.lineWidth = 2.6; g.stroke(); }
        g.restore();
      }, false),
      L('Oh', function (g) { oval(g, 9, 12, 5); }, false),
      L('W-Oo', function (g) { oval(g, 5.5, 6.5, 3); }, false),
      L('M', function (g) { curve(g, 10, 1); fang(g, my + 1.5); }, false),
      L('F', function (g) {
        curve(g, 11, 2);
        if (m.teeth) { g.save(); g.shadowBlur = 0; ST.rr(g, mx - 7 * s, my - 1, 14 * s, 6.5, 2.2); ST.fs(g, m.teeth, ST.rgba(m.line, 0.8), 2.2); g.restore(); }
      }, false),
      L('L', function (g) { open(g, 11, 14, false, true, 0, true); }, false),
      L('Smile', function (g) { open(g, 19, 16, true, true, 3); }, false),
      L('Surprised', function (g) { oval(g, 8, 13, 6); }, false),
      L('Frown', function (g) { curve(g, 12, -8, 7); fang(g, my + 4); }, false)
    ]);
  };
})(typeof self !== 'undefined' ? self : this);
