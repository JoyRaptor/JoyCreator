/* Starter bodies and faces (POINTS AVA-i2): the drawing kit.
 * Every starter is drawn here in code, as an ordinary LAYERED file (folders and layer names, the way an artist would hand one
 * over), exactly as Pip is in tools/avatarlab/al-demo.js. Vector in, transparent layers out: nothing is a photo, nothing is traced.
 * The art is painted at twice the character's size (the pilot's "finer art"), so it stays sharp on a phone.
 *
 * The look: flat colour, a darker line of the part's OWN colour (never black), one soft shade inside the part that turns with it.
 * No shadow is ever cast from one part onto another, so nothing breaks when a limb turns.
 */
(function (root) {
  'use strict';
  var AL = root.AL, ST = root.ST = root.ST || {};
  ST.K = 2;                          // painted at 2x
  ST.INK = '#22112e';                // lines lean toward this plum, so they sit on the old-black stage
  ST.LW = 4;                         // line width, in character pixels
  ST.DEG = Math.PI / 180;

  function hx(c) { c = c.replace('#', ''); return [parseInt(c.substr(0, 2), 16), parseInt(c.substr(2, 2), 16), parseInt(c.substr(4, 2), 16)]; }
  function h2(v) { v = Math.max(0, Math.min(255, Math.round(v))).toString(16); return v.length < 2 ? '0' + v : v; }
  /** a colour between two colours, as #rrggbb */
  ST.mix = function (a, b, t) { var A = hx(a), B = hx(b); return '#' + h2(A[0] + (B[0] - A[0]) * t) + h2(A[1] + (B[1] - A[1]) * t) + h2(A[2] + (B[2] - A[2]) * t); };
  /** the line that goes round a fill: the fill's own colour, darker */
  ST.line = function (fill, k) { return ST.mix(fill, ST.INK, k == null ? 0.56 : k); };
  ST.shade = function (fill, k) { return ST.mix(fill, ST.INK, k == null ? 0.16 : k); };
  ST.tint = function (fill, k) { return ST.mix(fill, '#ffffff', k == null ? 0.3 : k); };
  ST.rgba = function (c, a) { var A = hx(c); return 'rgba(' + A[0] + ',' + A[1] + ',' + A[2] + ',' + a + ')'; };

  /** One layer: painted into its box, trimmed to what was painted, kept at 2x. */
  ST.layer = function (name, box, fn, vis) {
    var K = ST.K, bw = Math.ceil(box[2] - box[0]), bh = Math.ceil(box[3] - box[1]);
    var c = document.createElement('canvas'); c.width = bw * K; c.height = bh * K;
    var g = c.getContext('2d', { willReadFrequently: true }); g.scale(K, K); g.translate(-box[0], -box[1]); g.lineJoin = 'round'; g.lineCap = 'round'; fn(g);
    var d = g.getImageData(0, 0, c.width, c.height).data, W = c.width, Hh = c.height, x0 = W, y0 = Hh, x1 = -1, y1 = -1, x, y, row;
    for (y = 0; y < Hh; y++) { row = y * W * 4 + 3; for (x = 0; x < W; x++) if (d[row + x * 4] > 6) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y; } }
    if (x1 < 0) return null;
    var lx0 = Math.floor(x0 / K), ly0 = Math.floor(y0 / K), lx1 = Math.ceil((x1 + 1) / K), ly1 = Math.ceil((y1 + 1) / K), lw = lx1 - lx0, lh = ly1 - ly0;
    var t = document.createElement('canvas'); t.width = lw * K; t.height = lh * K; t.getContext('2d').drawImage(c, -lx0 * K, -ly0 * K);
    var id = AL.id('i'); AL.img.putFine(id, t, lw, lh, name);
    return { name: name, kind: 'layer', visible: vis !== false, opacity: 1, img: id, x: box[0] + lx0, y: box[1] + ly0 };
  };
  ST.group = function (name, kids, vis) { return { name: name, kind: 'group', visible: vis !== false, opacity: 1, kids: kids.filter(Boolean) }; };

  /** fill, then line, the path that is open now */
  ST.fs = function (g, fill, line, lw) { if (fill) { g.fillStyle = fill; g.fill(); } if (line) { g.strokeStyle = line; g.lineWidth = lw == null ? ST.LW : lw; g.stroke(); } };
  ST.ell = function (g, x, y, rx, ry, fill, line, lw, rot) { g.beginPath(); g.ellipse(x, y, Math.max(0.4, rx), Math.max(0.4, ry), rot || 0, 0, 7); ST.fs(g, fill, line, lw); };
  ST.rr = function (g, x, y, w, h, r) { g.beginPath(); g.roundRect(x, y, w, h, r); };
  /** a curve drawn as a line */
  ST.stroke = function (g, pts, colour, lw) { g.beginPath(); g.moveTo(pts[0], pts[1]); for (var i = 2; i < pts.length; i += 4) g.quadraticCurveTo(pts[i], pts[i + 1], pts[i + 2], pts[i + 3]); g.strokeStyle = colour; g.lineWidth = lw; g.stroke(); };

  /** One soft shade inside a shape: the shape again in a darker tone, then the fill laid back over it a little up and to the left. */
  ST.cel = function (g, path, fill, dx, dy, k) {
    g.save(); path(g); g.clip();
    g.fillStyle = ST.shade(fill, k); g.fillRect(-9999, -9999, 19999, 19999);
    g.translate(dx == null ? -7 : dx, dy == null ? -8 : dy); path(g); g.fillStyle = fill; g.fill();
    g.restore();
  };

  /**
   * A limb: one straight sausage from a joint to its far end, round at both ends.
   * fade: where its line begins, measured from the joint. The round end at the joint has NO line: it sits inside the body in the
   * body's own colour, so the joint is hidden at every angle and the limb seems to grow out of the body.
   */
  ST.limb = function (g, ax, ay, bx, by, w, fill, line, lw, fade) {
    var d = Math.hypot(bx - ax, by - ay) || 1, ux = (bx - ax) / d, uy = (by - ay) / d, ink = line;
    if (fade != null) {
      ink = g.createLinearGradient(ax + ux * fade, ay + uy * fade, ax + ux * (fade + 12), ay + uy * (fade + 12));
      ink.addColorStop(0, ST.rgba(line, 0)); ink.addColorStop(1, ST.rgba(line, 1));
    }
    g.lineCap = 'round'; g.beginPath(); g.moveTo(ax, ay); g.lineTo(bx, by);
    g.strokeStyle = ink; g.lineWidth = w + (lw == null ? ST.LW : lw) * 2; g.stroke();
    g.strokeStyle = fill; g.lineWidth = w; g.stroke();
  };
  /** bands across a limb (a cuff, a stripe, a rib), between two distances from the joint */
  ST.band = function (g, ax, ay, bx, by, w, from, to, colour) {
    var d = Math.hypot(bx - ax, by - ay) || 1, ux = (bx - ax) / d, uy = (by - ay) / d;
    g.save(); g.lineCap = 'butt'; g.beginPath(); g.moveTo(ax + ux * from, ay + uy * from); g.lineTo(ax + ux * to, ay + uy * to); g.strokeStyle = colour; g.lineWidth = w; g.stroke(); g.restore();
  };
})(typeof self !== 'undefined' ? self : this);
