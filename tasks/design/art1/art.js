/* ART-1: JoyBrush's art, one source for the options page and for the export to SVG masters and Android drawables.
   Every icon is a list of parts on a 24 x 24 grid: { d: path, f: 1 (filled) | s: stroke width, eo: even-odd holes,
   r: corner softening (a thin same-colour stroke round a filled part) }.
   One colour only (currentColor). No greys, no gradients, so each icon inverts cleanly. */
(function (root) {
  'use strict';
  const R = n => +(+n).toFixed(2);

  /* ---- geometry: a tool is drawn upright with its tip at 0,0 (handle towards -y), then placed and tilted ---- */
  function xf(tx, ty, deg, sc) {
    const s = sc || 1, a = deg * Math.PI / 180, c = Math.cos(a), n = Math.sin(a);
    const f = (x, y) => [R(tx + s * (x * c - y * n)), R(ty + s * (x * n + y * c))];
    f.deg = deg; f.s = s;
    return f;
  }
  /* transform an absolute path (M L C Q A Z only) */
  function tp(d, f) {
    const tk = d.match(/[MLCQAZ]|-?\d*\.?\d+/g);
    let o = '', i = 0, cmd = '';
    while (i < tk.length) {
      if (/[MLCQAZ]/.test(tk[i])) { cmd = tk[i++]; if (cmd === 'Z') { o += 'Z'; continue; } }
      if (cmd === 'A') {
        const p = f(+tk[i + 5], +tk[i + 6]);
        o += `A${R(+tk[i] * f.s)} ${R(+tk[i + 1] * f.s)} ${R(+tk[i + 2] + f.deg)} ${tk[i + 3]} ${tk[i + 4]} ${p[0]} ${p[1]}`;
        i += 7;
      } else {
        const n = { M: 1, L: 1, Q: 2, C: 3 }[cmd];
        let s = cmd;
        for (let k = 0; k < n; k++) { const p = f(+tk[i], +tk[i + 1]); s += (k ? ' ' : '') + p[0] + ' ' + p[1]; i += 2; }
        o += s;
      }
    }
    return o;
  }
  const ID = xf(0, 0, 0);
  const SOFT = 0.5;          // filled parts get their corners eased by this much
  const F = (d, f) => ({ d: tp(d, f || ID), f: 1, r: SOFT });
  const E = (d, f) => ({ d: tp(d, f || ID), f: 1, eo: 1, r: SOFT });
  const Fx = (d, f) => ({ d: tp(d, f || ID), f: 1 });          // filled, corners left sharp (hairline ends)
  const S = (d, w, f) => ({ d: tp(d, f || ID), s: w });
  const circ = (x, y, r) => `M ${R(x - r)} ${R(y)} A ${r} ${r} 0 1 0 ${R(x + r)} ${R(y)} A ${r} ${r} 0 1 0 ${R(x - r)} ${R(y)} Z`;
  const W = 1.5, T = 1.15;   // the pen: main line and detail line

  /* ---- the stroke spine: one gesture every mark follows, so the set reads as one hand ---- */
  function bez(x0, y0, x1, y1, x2, y2, x3, y3) {
    return t => {
      const u = 1 - t;
      const x = u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3;
      const y = u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y3;
      const dx = 3 * u * u * (x1 - x0) + 6 * u * t * (x2 - x1) + 3 * t * t * (x3 - x2);
      const dy = 3 * u * u * (y1 - y0) + 6 * u * t * (y2 - y1) + 3 * t * t * (y3 - y2);
      const L = Math.hypot(dx, dy) || 1;
      return { x, y, tx: dx / L, ty: dy / L, nx: dy / L, ny: -dx / L };
    };
  }
  const at = (sp, t, o) => { const p = sp(t); return [p.x + p.nx * (o || 0), p.y + p.ny * (o || 0)]; };
  /* smooth curve through points (Catmull-Rom as cubic segments); returns the commands after the first point */
  function cr(p) {
    let s = '';
    for (let i = 0; i < p.length - 1; i++) {
      const a = p[Math.max(0, i - 1)], b = p[i], c = p[i + 1], d = p[Math.min(p.length - 1, i + 2)];
      s += ` C ${R(b[0] + (c[0] - a[0]) / 6)} ${R(b[1] + (c[1] - a[1]) / 6)} ${R(c[0] - (d[0] - b[0]) / 6)} ${R(c[1] - (d[1] - b[1]) / 6)} ${R(c[0])} ${R(c[1])}`;
    }
    return s;
  }
  const mv = p => `M ${R(p[0])} ${R(p[1])}`, ln = p => ` L ${R(p[0])} ${R(p[1])}`;
  /* a ribbon along the spine. w: width or t => width. caps: 'flat' | 'round'. slant shifts the top edge along the stroke. */
  function ribbon(sp, w, t0, t1, o) {
    o = o || {};
    const n = o.n || 10, wf = typeof w === 'function' ? w : () => w, sl = o.slant || 0, top = [], bot = [];
    for (let i = 0; i <= n; i++) {
      const k = i / n, tt = t0 + sl + (t1 - t0 - sl) * k, tb = t0 + (t1 - t0 - sl) * k;
      top.push(at(sp, tt, wf(t0 + (t1 - t0) * k) / 2));
      bot.push(at(sp, tb, -wf(t0 + (t1 - t0) * k) / 2));
    }
    bot.reverse();
    let d = mv(top[0]) + cr(top);
    const r1 = wf(t1) / 2, r0 = wf(t0) / 2;
    d += o.cap1 === 'round' ? ` A ${R(r1)} ${R(r1)} 0 0 1 ${R(bot[0][0])} ${R(bot[0][1])}` : ln(bot[0]);
    d += cr(bot);
    d += o.cap0 === 'round' ? ` A ${R(r0)} ${R(r0)} 0 0 1 ${R(top[0][0])} ${R(top[0][1])}` : '';
    return d + ' Z';
  }
  /* tiny seeded random, so the spray and the swashes come out the same every build */
  function rng(seed) { let a = seed >>> 0; return () => { a |= 0; a = a + 0x6D2B79F5 | 0; let t = Math.imul(a ^ a >>> 15, 1 | a); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; }; }

  /* =====================================================================================================
     TOOLS. Each gives the same tool three ways: line (all outline), solid (cut-out pieces with gaps),
     duo (holder outlined, the business end solid). Z is where the handle is cut off.
     ===================================================================================================== */
  const TOOLS = {
    pencil: {
      line: (f, Z) => [S(`M -2.6 ${Z} L -2.6 -6.8 L 0 -0.2 L 2.6 -6.8 L 2.6 ${Z} Z`, W, f), S('M -2.6 -6.8 L 2.6 -6.8', W, f), F('M 0 0.4 L -1.2 -2.9 L 1.2 -2.9 Z', f)],
      solid: (f, Z) => [F(`M -3.1 ${Z} L 0.3 ${Z} L 0.3 -8 L -3.1 -8 Z`, f), F(`M 1.7 ${Z} L 3.1 ${Z} L 3.1 -8 L 1.7 -8 Z`, f),
        F('M -2.7 -6.6 L 2.7 -6.6 L 1.55 -3.7 L -1.55 -3.7 Z', f), F('M -1 -2.3 L 1 -2.3 L 0 0.3 Z', f)],
      duo: (f, Z) => [S(`M -2.6 ${Z} L -2.6 -7.2 L 2.6 -7.2 L 2.6 ${Z} Z`, W, f), F('M -3.1 -7.2 L 3.1 -7.2 L 1.65 -3.6 L -1.65 -3.6 Z', f), F('M -1.05 -2.2 L 1.05 -2.2 L 0 0.3 Z', f)],
    },
    inks: {
      line: (f, Z) => [S('M 0 0.3 C 0.5 -1.6 2.8 -3.4 2.8 -5.6 L 2.2 -8.6 L -2.2 -8.6 L -2.8 -5.6 C -2.8 -3.4 -0.5 -1.6 0 0.3 Z', W, f),
        S('M 0 -2 L 0 -4.4', T, f), F(circ(0, -5.9, 0.6), f),
        S(`M -2.2 -8.6 L -2.6 -10.4 L -2.6 ${Z} L 2.6 ${Z} L 2.6 -10.4 L 2.2 -8.6`, W, f)],
      solid: (f, Z) => [E('M 0 0.4 C 0.6 -1.6 3.2 -3.4 3.2 -5.8 L 2.5 -8.7 L -2.5 -8.7 L -3.2 -5.8 C -3.2 -3.4 -0.6 -1.6 0 0.4 Z M -0.55 -2.4 L 0.55 -2.4 L 0.55 -4.9 A 1.3 1.3 0 1 0 -0.55 -4.9 Z', f),
        F(`M -2.5 -10.1 L 2.5 -10.1 L 3.1 -11.8 L 3.1 ${Z} L -3.1 ${Z} L -3.1 -11.8 Z`, f)],
      duo: (f, Z) => [E('M 0 0.4 C 0.6 -1.6 3.2 -3.4 3.2 -5.8 L 2.5 -8.9 L -2.5 -8.9 L -3.2 -5.8 C -3.2 -3.4 -0.6 -1.6 0 0.4 Z M -0.55 -2.4 L 0.55 -2.4 L 0.55 -4.9 A 1.3 1.3 0 1 0 -0.55 -4.9 Z', f),
        S(`M -2.2 -8.9 L -2.6 -10.8 L -2.6 ${Z} L 2.6 ${Z} L 2.6 -10.8 L 2.2 -8.9`, W, f)],
    },
    markers: {
      line: (f, Z) => [S('M -1.7 0.2 L 1.7 -2.65 L 1.7 -5.4 L -1.7 -5.4 Z', W, f), S(`M -1.7 -5.4 L 1.7 -5.4 L 2.8 -8 L 2.8 ${Z} L -2.8 ${Z} L -2.8 -8 Z`, W, f), S('M -2.8 -8 L 2.8 -8', W, f)],
      solid: (f, Z) => [F('M -1.9 0.3 L 1.9 -2.9 L 1.9 -4.7 L -1.9 -4.7 Z', f), F('M -2.1 -6.1 L 2.1 -6.1 L 3.1 -8.4 L -3.1 -8.4 Z', f), F(`M -3.1 -9.8 L 3.1 -9.8 L 3.1 ${Z} L -3.1 ${Z} Z`, f)],
      duo: (f, Z) => [F('M -1.9 0.3 L 1.9 -2.9 L 1.9 -5.4 L -1.9 -5.4 Z', f), S(`M -1.7 -5.4 L 1.7 -5.4 L 2.8 -8 L 2.8 ${Z} L -2.8 ${Z} L -2.8 -8 Z`, W, f), S('M -2.8 -8 L 2.8 -8', W, f)],
    },
    paint: {
      line: (f, Z) => [S('M -2.5 -6.6 L -2.9 -0.6 L 2.9 0.2 L 2.5 -6.6 Z', W, f),
        S('M -2.5 -6.6 L 2.5 -6.6 L 1.8 -11 L -1.8 -11 Z', W, f), S(`M -1.8 -11 L -1.6 ${Z} L 1.6 ${Z} L 1.8 -11`, W, f)],
      solid: (f, Z) => [F('M -2.8 -6.2 L 2.8 -6.2 L 3.2 0.5 L 1.6 0.3 L 1.4 -2 L 0.5 -2 L 0.6 0.1 L -0.9 -0.1 L -0.8 -2 L -1.7 -2 L -1.8 -0.3 L -3.2 -0.5 Z', f),
        F('M -2.8 -7.6 L 2.8 -7.6 L 2.1 -11 L -2.1 -11 Z', f), F(`M -2 -12.4 L 2 -12.4 L 1.8 ${Z} L -1.8 ${Z} Z`, f)],
      duo: (f, Z) => [F('M -2.8 -6.6 L 2.8 -6.6 L 3.2 0.5 L 1.6 0.3 L 1.4 -2 L 0.5 -2 L 0.6 0.1 L -0.9 -0.1 L -0.8 -2 L -1.7 -2 L -1.8 -0.3 L -3.2 -0.5 Z', f),
        S('M -2.5 -6.6 L 2.5 -6.6 L 1.8 -11 L -1.8 -11 Z', W, f), S(`M -1.8 -11 L -1.6 ${Z} L 1.6 ${Z} L 1.8 -11`, W, f)],
    },
    watercolour: {
      line: (f, Z) => [S('M -1.9 -7 C -4 -5.4 -1.3 -2.2 0 0.3 C 1.3 -2.2 4 -5.4 1.9 -7 Z', W, f), S('M -1.9 -7 L 1.9 -7 L 1.7 -10 L -1.7 -10 Z', W, f),
        S(`M -1.7 -10 L -1.5 ${Z} L 1.5 ${Z} L 1.7 -10`, W, f)],
      solid: (f, Z) => [F('M -2 -6.7 C -4.4 -5 -1.5 -2 0 0.5 C 1.5 -2 4.4 -5 2 -6.7 Z', f), F('M -2.2 -8.1 L 2.2 -8.1 L 2 -10.3 L -2 -10.3 Z', f),
        F(`M -1.9 -11.7 L 1.9 -11.7 L 1.7 ${Z} L -1.7 ${Z} Z`, f)],
      duo: (f, Z) => [F('M -2 -7 C -4.4 -5 -1.5 -2 0 0.5 C 1.5 -2 4.4 -5 2 -7 Z', f), S('M -1.9 -7 L 1.9 -7 L 1.7 -10 L -1.7 -10 Z', W, f),
        S(`M -1.7 -10 L -1.5 ${Z} L 1.5 ${Z} L 1.7 -10`, W, f)],
    },
    oils: {
      line: (f, Z) => [S('M 0 0.2 C 1.5 -1 3 -3.4 2.9 -5.6 C 2.8 -7.6 1.3 -9.6 0.4 -10.8 L -0.4 -10.8 C -1.3 -9.6 -2.8 -7.6 -2.9 -5.6 C -3 -3.4 -1.5 -1 0 0.2 Z', W, f),
        S('M 0 -10.8 L 0 -12.6', W, f), S(`M -2.1 ${Z} L -2.1 -12.6 L 2.1 -12.6 L 2.1 ${Z} Z`, W, f)],
      solid: (f, Z) => [F('M 0 0.4 C 1.8 -0.8 3.5 -3.4 3.4 -5.8 C 3.3 -7.8 1.8 -9.6 0.7 -11 L 0.7 -12 L -0.7 -12 L -0.7 -11 C -1.8 -9.6 -3.3 -7.8 -3.4 -5.8 C -3.5 -3.4 -1.8 -0.8 0 0.4 Z', f),
        F(`M -2.5 -13.4 L 2.5 -13.4 L 2.5 ${Z} L -2.5 ${Z} Z`, f)],
      duo: (f, Z) => [F('M 0 0.4 C 1.8 -0.8 3.5 -3.4 3.4 -5.8 C 3.3 -7.8 1.8 -9.6 0.7 -11 L 0.7 -12.6 L -0.7 -12.6 L -0.7 -11 C -1.8 -9.6 -3.3 -7.8 -3.4 -5.8 C -3.5 -3.4 -1.8 -0.8 0 0.4 Z', f),
        S(`M -2.1 ${Z} L -2.1 -12.6 L 2.1 -12.6 L 2.1 ${Z} Z`, W, f)],
    },
    airbrush: {
      line: (f, Z) => [S('M -1 -0.6 L 1 -0.6 L 2.5 -5 L -2.5 -5 Z', W, f), S(`M -3.2 -5 L 3.2 -5 L 3.2 -7.6 L -3.2 -7.6 Z`, W, f), S(`M -2.4 -7.6 L -2.4 ${Z} L 2.4 ${Z} L 2.4 -7.6`, W, f)],
      solid: (f, Z) => [F('M -1.1 -0.3 L 1.1 -0.3 L 2.4 -4.2 L -2.4 -4.2 Z', f), F('M -3.6 -5.6 L 3.6 -5.6 L 3.6 -7.8 L -3.6 -7.8 Z', f), F(`M -2.8 -9.2 L 2.8 -9.2 L 2.8 ${Z} L -2.8 ${Z} Z`, f)],
      duo: (f, Z) => [F('M -1.1 -0.3 L 1.1 -0.3 L 2.6 -5 L -2.6 -5 Z', f), S(`M -3.2 -5 L 3.2 -5 L 3.2 -7.6 L -3.2 -7.6 Z`, W, f), S(`M -2.4 -7.6 L -2.4 ${Z} L 2.4 ${Z} L 2.4 -7.6`, W, f)],
    },
    smudge: {
      line: (f, Z) => [S(`M -3 ${Z} L -3 -3.2 C -3 -1.2 -1.7 0.3 0 0.3 C 1.7 0.3 3 -1.2 3 -3.2 L 3 ${Z} Z`, W, f), S('M -3 -5.8 C -1.2 -5.6 -0.6 -3.6 -1.5 -1.5', T, f),
        S('M 3 -9.6 L 1 -9.9', T, f)],
      solid: (f, Z) => [E(`M -3.5 ${Z} L -3.5 -3.2 C -3.5 -1 -1.9 0.5 0 0.5 C 1.9 0.5 3.5 -1 3.5 -3.2 L 3.5 ${Z} Z M -3.5 -6.6 C -1.2 -6.4 0 -3.6 -1.3 -0.9 L -2.2 -1.5 C -1.3 -3.4 -2 -5.3 -3.5 -5.5 Z M 3.5 -10.2 L 1 -10.6 L 1 -9.5 L 3.5 -9.1 Z`, f)],
      duo: (f, Z) => [E('M -3.5 -8.4 L -3.5 -3.2 C -3.5 -1 -1.9 0.5 0 0.5 C 1.9 0.5 3.5 -1 3.5 -3.2 L 3.5 -8.4 Z M -3.5 -6.6 C -1.2 -6.4 0 -3.6 -1.3 -0.9 L -2.2 -1.5 C -1.3 -3.4 -2 -5.3 -3.5 -5.5 Z', f),
        S(`M -3 -8.4 L -3 ${Z} L 3 ${Z} L 3 -8.4`, W, f)],
    },
    erasers: {
      line: (f, Z) => [S(`M -3.1 ${Z} L -3.1 -1.6 C -3.1 -0.4 -2.3 0.3 -1.3 0.3 L 1.3 0.3 C 2.3 0.3 3.1 -0.4 3.1 -1.6 L 3.1 ${Z} Z`, W, f), S('M -3.1 -5.8 L 3.1 -5.8', W, f),
        S('M -3.1 -9 L 3.1 -9', T, f)],
      solid: (f, Z) => [F('M -3.6 -4.7 L -3.6 -1.6 C -3.6 -0.3 -2.7 0.5 -1.5 0.5 L 1.5 0.5 C 2.7 0.5 3.6 -0.3 3.6 -1.6 L 3.6 -4.7 Z', f), F('M -3.6 -6.1 L 3.6 -6.1 L 3.6 -8.4 L -3.6 -8.4 Z', f),
        F(`M -3.6 -9.8 L 3.6 -9.8 L 3.6 ${Z} L -3.6 ${Z} Z`, f)],
      duo: (f, Z) => [F('M -3.6 -5.8 L -3.6 -1.6 C -3.6 -0.3 -2.7 0.5 -1.5 0.5 L 1.5 0.5 C 2.7 0.5 3.6 -0.3 3.6 -1.6 L 3.6 -5.8 Z', f),
        S(`M -3.1 -5.8 L -3.1 ${Z} L 3.1 ${Z} L 3.1 -5.8`, W, f), S('M -3.1 -9.2 L 3.1 -9.2', T, f)],
    },
    unibrush: {
      line: (f, Z) => [S(`M -2.6 ${Z} L -2.6 -5.4 C -2.6 -3.2 -1.1 -1.1 0 0.3 C 1.1 -1.1 2.6 -3.2 2.6 -5.4 L 2.6 ${Z} Z`, W, f), S('M -2.6 -7.6 L 2.6 -7.6', W, f), S('M -2.6 -10.4 L 2.6 -10.4', T, f)],
      solid: (f, Z) => [F('M -3.1 -6.2 C -2.9 -3.6 -1.2 -1 0 0.5 C 1.2 -1 2.9 -3.6 3.1 -6.2 Z', f), F('M -3.1 -7.6 L 3.1 -7.6 L 3.1 -9.2 L -3.1 -9.2 Z', f), F(`M -3.1 -10.6 L 3.1 -10.6 L 3.1 ${Z} L -3.1 ${Z} Z`, f)],
      duo: (f, Z) => [F('M -3.1 -7.4 C -3.1 -4 -1.2 -1 0 0.5 C 1.2 -1 3.1 -4 3.1 -7.4 Z', f), S(`M -2.6 -7.4 L -2.6 ${Z} L 2.6 ${Z} L 2.6 -7.4`, W, f), S('M -2.6 -10.6 L 2.6 -10.6', T, f)],
    },
  };

  /* =====================================================================================================
     MARKS: what each tool leaves. All follow one spine (a stroke that dips and rises under the tool).
     'l' in the line direction, 's' in the filled directions. k scales the widths (close-up direction).
     ===================================================================================================== */
  const star = (x, y, r) => { const q = r * 0.16; return `M ${R(x)} ${R(y - r)} Q ${R(x + q)} ${R(y - q)} ${R(x + r)} ${R(y)} Q ${R(x + q)} ${R(y + q)} ${R(x)} ${R(y + r)} Q ${R(x - q)} ${R(y + q)} ${R(x - r)} ${R(y)} Q ${R(x - q)} ${R(y - q)} ${R(x)} ${R(y - r)} Z`; };
  const diamond = (x, y, r) => `M ${R(x)} ${R(y - r)} L ${R(x + r)} ${R(y)} L ${R(x)} ${R(y + r)} L ${R(x - r)} ${R(y)} Z`;
  const MARKS = {
    pencil: (sp, st, k) => {
      const n = 11, a = 2 * k, p = [];
      for (let i = 0; i <= n; i++) p.push(at(sp, 0.02 + 0.96 * i / n, (i % 2 ? a : -a) * (0.75 + 0.25 * i / n)));
      return [S(mv(p[0]) + p.slice(1).map(ln).join(''), st === 'line' ? T : 1.3)];
    },
    inks: (sp, st, k) => [Fx(ribbon(sp, t => (0.3 + 3.1 * Math.pow(Math.sin(Math.PI * Math.min(1, t * 1.08)), 1.5)) * k, 0, 1, { n: 14 }))],
    markers: (sp, st, k) => st === 'line' ? [S(ribbon(sp, 3 * k, 0.03, 0.97, { slant: 0.07 }), W)] : [F(ribbon(sp, 3.5 * k, 0.02, 0.98, { slant: 0.08 }))],
    paint: (sp, st, k) => {
      const w = 3.8 * k, h = w / 2, a = (t, o) => at(sp, t, o);
      const top = [0.06, 0.2, 0.36, 0.52, 0.66].map(t => a(t, h)), bot = [0.66, 0.52, 0.36, 0.2, 0.06].map(t => a(t, -h));
      const d = mv(top[0]) + cr(top) + ln(a(1, h * 0.95)) + ln(a(0.76, h * 0.42)) + ln(a(0.9, h * 0.08)) + ln(a(0.75, -h * 0.4)) + ln(a(0.97, -h * 0.98)) + ln(bot[0]) + cr(bot) + ` A ${R(h)} ${R(h)} 0 0 1 ${R(top[0][0])} ${R(top[0][1])} Z`;
      return st === 'line' ? [S(d, T)] : [F(d)];
    },
    watercolour: (sp, st, k) => {
      const w = t => (3.3 + 0.75 * Math.sin(t * 8.2 + 0.9)) * k;
      const drop = at(sp, 1.0, 0.4);
      return [S(ribbon(sp, w, 0.08, 0.8, { cap0: 'round', cap1: 'round', n: 8 }), st === 'line' ? T : 1.35), F(circ(R(drop[0]), R(drop[1]), R(0.75 * k)))];
    },
    oils: (sp, st, k) => {
      const w = 4 * k;
      if (st === 'line') return [S(ribbon(sp, w - 0.6, 0.03, 0.9), T), S(mv(at(sp, 0.14, 0.2)) + cr([0.14, 0.3, 0.46, 0.62, 0.76].map(t => at(sp, t, 0.2))), T)];
      const slit = ribbon(sp, 0.75 * k, 0.13, 0.74, { n: 6 });
      return [E(ribbon(sp, w, 0.02, 0.86) + ' ' + slit.replace(/^M/, 'M')), F(ribbon(sp, t => w * (0.9 - (t - 0.9) * 3), 0.915, 0.985, { n: 2 }))];
    },
    airbrush: (sp, st, k) => {
      const r = rng(7), o = [];
      [[0.5, 0, 1.25], [0.34, 0.5, 0.85], [0.66, -0.4, 0.85], [0.42, -1.3, 0.6], [0.58, 1.4, 0.6], [0.2, -0.3, 0.6], [0.8, 0.3, 0.6], [0.27, 1.6, 0.45], [0.73, -1.7, 0.45],
        [0.08, 0.5, 0.42], [0.92, -0.5, 0.42], [0.14, -1.6, 0.34], [0.87, 1.5, 0.34], [0.5, 2.5, 0.36], [0.47, -2.6, 0.36], [0.0, -0.6, 0.3], [1.0, 0.6, 0.3]]
        .forEach(p => { const q = at(sp, 0.04 + 0.92 * p[0], p[1] * k * 1.1); o.push(Fx(circ(R(q[0]), R(q[1]), R(Math.max(0.42, p[2] * k * 1.3))))); });
      return o;
    },
    smudge: (sp, st, k) => {
      const c = at(sp, 0.1, 0), lines = [[0.3, 1.0, 0], [0.3, 0.72, 1.35], [0.3, 0.86, -1.35]].map(q => S(mv(at(sp, q[0], q[2] * k)) + cr([0, 0.25, 0.5, 0.75, 1].map(u => at(sp, q[0] + (q[1] - q[0]) * u, q[2] * k))), st === 'line' ? T : 1.25));
      return [st === 'line' ? S(circ(R(c[0]), R(c[1]), R(1.7 * k)), T) : F(circ(R(c[0]), R(c[1]), R(1.95 * k)))].concat(lines);
    },
    erasers: (sp, st, k) => {
      const w = 2.9 * k, cr1 = at(sp, 0.36, -0.7 * k), cr2 = at(sp, 0.48, -1.5 * k), cr3 = at(sp, 0.6, -0.5 * k);
      const a = ribbon(sp, w, 0.03, 0.22, { cap0: 'round', n: 4 }), b = ribbon(sp, w, 0.72, 0.97, { cap1: 'round', n: 4 });
      const bits = [Fx(circ(R(cr1[0]), R(cr1[1]), 0.55)), Fx(circ(R(cr2[0]), R(cr2[1]), 0.45)), Fx(circ(R(cr3[0]), R(cr3[1]), 0.4))];
      return (st === 'line' ? [S(a, T), S(b, T)] : [F(a), F(b)]).concat(bits);
    },
    unibrush: (sp, st, k) => {
      const a = at(sp, 0.1, 0), b = at(sp, 0.5, 0), c = at(sp, 0.93, 0);
      return st === 'line' ? [S(circ(R(a[0]), R(a[1]), R(1.45 * k)), T), S(diamond(b[0], b[1], 2 * k), T), Fx(star(c[0], c[1], 2.7 * k))]
        : [F(circ(R(a[0]), R(a[1]), R(1.7 * k))), F(diamond(b[0], b[1], 2.1 * k)), Fx(star(c[0], c[1], 2.9 * k))];
    },
  };

  /* the gesture: under the tool, dipping and rising to the right */
  const SPINE = bez(3.2, 17.3, 6.2, 22.1, 15, 22.1, 20.8, 14.2);
  const SPINE_D = bez(8, 19.2, 10.5, 22.6, 17, 22.8, 21.6, 15.4);   // the close-up's short mark
  /* where each tool's tip sits and how far it leans: x, y, degrees */
  const POSE = { default: [8.2, 14.2, 40], oils: [7.8, 14.4, 44], erasers: [10.6, 15.2, 34], smudge: [8, 14, 40], airbrush: [8.8, 13.6, 40], paint: [8.2, 13.8, 40] };
  const ZEND = -15.2;

  function tipOver(kind, style) {
    const p = POSE[kind] || POSE.default, f = xf(p[0], p[1], p[2]);
    return TOOLS[kind][style](f, ZEND).concat(MARKS[kind](SPINE, style, 1));
  }
  function closeUp(kind) {
    const f = xf(5.4, 15.6, 40, 1.4);
    return TOOLS[kind].duo(f, -11.4).concat(MARKS[kind](SPINE_D, 'duo', 0.8));
  }

  const CATS = ['mine', 'all', 'pencils', 'inks', 'markers', 'paint', 'watercolour', 'oils', 'airbrush', 'smudge', 'fill', 'erasers', 'imported', 'unibrush', 'import', 'new'];
  const CAT_NAMES = { mine: 'Mine', all: 'All', pencils: 'Pencils', inks: 'Inks', markers: 'Markers', paint: 'Paint', watercolour: 'Watercolour', oils: 'Oils', airbrush: 'Airbrush', smudge: 'Smudge', fill: 'Fill', erasers: 'Erasers', imported: 'Imported', unibrush: 'Unibrush', import: 'Import', new: 'New' };
  const TOOL_OF = { pencils: 'pencil', inks: 'inks', markers: 'markers', paint: 'paint', watercolour: 'watercolour', oils: 'oils', airbrush: 'airbrush', smudge: 'smudge', erasers: 'erasers', unibrush: 'unibrush' };

  const cat = { line: {}, solid: {}, duo: {}, close: {} };
  Object.keys(TOOL_OF).forEach(k => {
    ['line', 'solid', 'duo'].forEach(st => { cat[st][k] = tipOver(TOOL_OF[k], st); });
    cat.close[k] = closeUp(TOOL_OF[k]);
  });

  /* ---- the five shelf rows that are not a tool over its mark ---- */
  const HEART = 'M 12 21 C 5.5 16.4 2.6 12.6 2.6 8.9 C 2.6 5.9 4.9 3.8 7.6 3.8 C 9.5 3.8 11.1 4.8 12 6.4 C 12.9 4.8 14.5 3.8 16.4 3.8 C 19.1 3.8 21.4 5.9 21.4 8.9 C 21.4 12.6 18.5 16.4 12 21 Z';
  const HEART_IN = 'M 12 20 C 6.2 15.8 3.5 12.4 3.5 9.1 C 3.5 6.5 5.4 4.7 7.7 4.7 C 9.6 4.7 11.2 5.9 12 7.6 C 12.8 5.9 14.4 4.7 16.3 4.7 C 18.6 4.7 20.5 6.5 20.5 9.1 C 20.5 12.4 17.8 15.8 12 20 Z';
  const heartAt = (x, y, s) => tp(HEART, xf(x - 12 * s, y - 12.4 * s, 0, s));
  /* a heart painted in two strokes, thick in the lobes and thin where the brush lands and lifts */
  function paintedHeart() {
    const l = bez(12.3, 20.6, -1.4, 12, 4.6, -0.6, 12, 8.2), r = bez(12, 8.2, 19.2, -0.8, 25.4, 11.6, 10.6, 21.6);
    return [Fx(ribbon(l, t => 0.5 + 2.7 * Math.pow(Math.sin(Math.PI * t), 0.9), 0, 1, { n: 14 })),
      Fx(ribbon(r, t => 0.35 + 3 * Math.pow(Math.sin(Math.PI * Math.min(1, t * 1.04)), 0.9), 0, 1, { n: 14 }))];
  }
  cat.line.mine = [S(HEART_IN, W)];
  cat.solid.mine = [E(HEART + ' M 6 9 C 6 7.4 7 6.3 8.3 6.2 L 8.3 7.4 C 7.7 7.5 7.2 8.1 7.2 9 Z')];
  cat.duo.mine = paintedHeart();
  cat.close.mine = TOOLS.watercolour.duo(xf(5.4, 15.2, 40, 1.4), -11.4).concat([F(heartAt(16.4, 18.9, 0.34))]);

  /* all: the whole kit standing tip-up in its pot (pencil, brush, marker), the shelf's first row */
  function allKit(st) {
    const s = 0.66, foot = 15.3, up = (k, x, tip) => TOOLS[k][st](xf(x, tip, 180, s), -R((foot - tip) / s));
    const POT = 'M 4.6 16.5 L 19.4 16.5 L 18.3 20.4 C 18.1 21.1 17.5 21.5 16.8 21.5 L 7.2 21.5 C 6.5 21.5 5.9 21.1 5.7 20.4 Z';
    const tools = up('pencil', 6.15, 4.4).concat(up('watercolour', 12, 2.2), up('markers', 17.85, 5.4));
    return tools.concat(st === 'line' ? [S(POT, W)] : [F(POT)]);
  }
  ['line', 'solid', 'duo'].forEach(st => { cat[st].all = allKit(st); });
  cat.close.all = allKit('duo');

  /* fill: a tipped pot, and the paint pooling along the same gesture */
  function fill(style) {
    const f = xf(14.6, 8, -118);
    const pot = 'M -4.2 -3.6 L 4.2 -3.6 L 3.4 3.4 C 3.3 4.1 2.7 4.5 2 4.5 L -2 4.5 C -2.7 4.5 -3.3 4.1 -3.4 3.4 Z';
    const stream = 'M 10.5 11 L 12.3 14.3 C 10.8 15.6 9.9 16.8 9.4 18.6 L 5.6 18.4 C 6.4 15.6 8.3 13.2 10.5 11 Z';
    const pool = ribbon(SPINE, 3.7, 0.08, 0.84, { cap0: 'round', cap1: 'round', n: 8 });
    if (style === 'line') return [S(pot, W, f), S('M -3.9 -1.3 L 3.9 -1.3', T, f), S('M 11.4 12.6 C 9.8 14 8.6 15.4 8 17', W), S(ribbon(SPINE, 3.1, 0.08, 0.84, { cap0: 'round', cap1: 'round', n: 8 }), T)];
    const body = style === 'solid'
      ? [F('M -4.2 -3.6 L 4.2 -3.6 L 3.95 -1.6 L -3.95 -1.6 Z', f), F('M -3.8 -0.2 L 3.8 -0.2 L 3.4 3.4 C 3.3 4.1 2.7 4.5 2 4.5 L -2 4.5 C -2.7 4.5 -3.3 4.1 -3.4 3.4 Z', f)]
      : [S(pot, W, f), S('M -3.9 -1.3 L 3.9 -1.3', T, f)];
    return body.concat([F(stream), F(pool)]);
  }
  cat.line.fill = fill('line'); cat.solid.fill = fill('solid'); cat.duo.fill = fill('duo');
  cat.close.fill = (() => { const f = xf(13.6, 8.6, -118, 1.25); return [S('M -4.2 -3.6 L 4.2 -3.6 L 3.4 3.4 C 3.3 4.1 2.7 4.5 2 4.5 L -2 4.5 C -2.7 4.5 -3.3 4.1 -3.4 3.4 Z', W, f), S('M -3.9 -1.3 L 3.9 -1.3', T, f), F('M 8.4 12.2 L 10.6 16.2 C 9.6 17 9 17.9 8.7 19.2 L 5 19 C 5.4 16.4 6.6 14.2 8.4 12.2 Z'), F(ribbon(bez(3.4, 18.6, 6, 22.6, 15, 22.8, 21, 17.2), 3.2, 0.08, 0.9, { cap0: 'round', cap1: 'round', n: 8 }))]; })();

  /* import (bring one in), imported (the shelf of the ones that came in), new */
  const TRAY = 'M 3.7 14.8 L 3.7 19 C 3.7 20.3 4.7 21.3 6 21.3 L 18 21.3 C 19.3 21.3 20.3 20.3 20.3 19 L 20.3 14.8';
  const ARROW = 'M 10.5 2.6 L 13.5 2.6 L 13.5 9.4 L 17.2 9.4 L 12 16 L 6.8 9.4 L 10.5 9.4 Z';
  cat.line.import = [S(TRAY, W), S('M 12 2.8 L 12 15 M 7.6 10.6 L 12 15.2 L 16.4 10.6', W)];
  cat.solid.import = [S(TRAY, 2.1), F(ARROW)];
  cat.duo.import = [S(TRAY, W), F(ARROW)];
  cat.close.import = [S('M 3.4 16 L 3.4 19 C 3.4 20.5 4.5 21.6 6 21.6 L 18 21.6 C 19.5 21.6 20.6 20.5 20.6 19 L 20.6 16', W), F(ribbon(bez(12, 1.8, 13.2, 6, 10.8, 10, 12, 14.6), t => 3.4 - 1.6 * t, 0, 1, { n: 6 })), F('M 6.2 10.8 L 17.8 10.8 L 12 17.6 Z')];
  const inTray = st => TOOLS.watercolour[st](xf(10.4, 17.6, 34), -15.6).concat([S(TRAY, st === 'solid' ? 2.1 : W)]);
  cat.line.imported = inTray('line'); cat.solid.imported = inTray('solid'); cat.duo.imported = inTray('duo');
  cat.close.imported = TOOLS.watercolour.duo(xf(8.6, 17.4, 36, 1.35), -11.6).concat([S('M 3.4 16 L 3.4 19 C 3.4 20.5 4.5 21.6 6 21.6 L 18 21.6 C 19.5 21.6 20.6 20.5 20.6 19 L 20.6 16', W)]);
  const plus = (x, y, a, w) => S(`M ${x - a} ${y} L ${x + a} ${y} M ${x} ${y - a} L ${x} ${y + a}`, w);
  const fresh = st => TOOLS.watercolour[st](xf(7.4, 16.4, 40), -15.2).concat([plus(17.2, 18, 3.3, st === 'line' ? W : 2.1)]);
  cat.line.new = fresh('line'); cat.solid.new = fresh('solid'); cat.duo.new = fresh('duo');
  cat.close.new = TOOLS.watercolour.duo(xf(5.4, 17.4, 40, 1.4), -11.4).concat([plus(17.6, 18.6, 3, 2.1)]);
  /* keep the shelf's own order */
  Object.keys(cat).forEach(st => { const o = {}; CATS.forEach(k => { if (cat[st][k]) o[k] = cat[st][k]; }); cat[st] = o; });

  /* =====================================================================================================
     MENU GROUPS: Joybot's eight tiles. Same pen, same three finishes.
     ===================================================================================================== */
  const GROUPS = ['brush', 'pen', 'tilt', 'paint', 'files', 'layers', 'screen', 'look'];
  const GROUP_NAMES = { brush: 'Brush', pen: 'Pen', tilt: 'Tilt', paint: 'Paint physics', files: 'Files', layers: 'Layers', screen: 'Screen', look: 'Look' };
  const group = { line: {}, solid: {}, duo: {} };
  const DROP = (x, y, r) => `M ${x} ${R(y - r * 2.1)} C ${R(x + r * 0.5)} ${R(y - r * 1.3)} ${R(x + r)} ${R(y - r * 0.75)} ${R(x + r)} ${y} A ${r} ${r} 0 1 1 ${R(x - r)} ${y} C ${R(x - r)} ${R(y - r * 0.75)} ${R(x - r * 0.5)} ${R(y - r * 1.3)} ${x} ${R(y - r * 2.1)} Z`;
  const WAVE = 'M 2.8 19.4 C 4 16 5.4 22.6 7 19.4 C 8.4 16.8 9.8 21.6 11.4 19.5 C 12.8 18 14.2 20.3 15.8 19.5 C 17.6 18.8 19.4 19.2 21.2 19.2';
  const SWIRL = 'M 4 17.4 C 4 14.6 8 13.5 12 13.5 C 17 13.5 20.4 15.3 20.4 17.6 C 20.4 20.1 17 21.4 12.6 21.4 C 9.6 21.4 7.6 20.3 7.6 18.8 C 7.6 17.5 9.5 16.7 12 16.7 C 13.9 16.7 15.2 17.3 15.2 18.2';
  const FOLDER = 'M 3 6.4 C 3 5.5 3.7 4.8 4.6 4.8 L 9.2 4.8 C 9.7 4.8 10.1 5 10.4 5.4 L 11.6 7 L 19.4 7 C 20.3 7 21 7.7 21 8.6 L 21 17.6 C 21 18.5 20.3 19.2 19.4 19.2 L 4.6 19.2 C 3.7 19.2 3 18.5 3 17.6 Z';
  const SHEET = 'M -7.6 -4.7 L 7.6 -4.7 L 7.6 4.7 L -7.6 4.7 Z', SH = xf(12.8, 9.6, -18);
  const LOOK_HALF = 'M 12 3.4 A 8.6 8.6 0 0 0 12 20.6 C 8.4 17.4 15.6 13.6 12 10 C 10 8 10.6 5.4 12 3.4 Z';
  ['line', 'solid', 'duo'].forEach(st => {
    const g = group[st], L = st === 'line', So = st === 'solid', hv = So ? 2 : W;
    g.brush = TOOLS.watercolour[st](xf(4.4, 19.8, 45, 1.28), -15.6);
    g.pen = TOOLS.inks[st](xf(9.4, 13.4, 40, 1.05), -13.4).concat([S(WAVE, hv)]);
    g.tilt = (L ? [S(SHEET, W, SH), S('M 3.4 -1.6 L -3.6 1.7', T, SH)] : So ? [E(SHEET + ' M 4 -2.5 L 4.3 -1.4 L -4 2.5 L -4.3 1.4 Z', SH)] : [S(SHEET, W, SH), S('M 3.4 -1.6 L -3.6 1.7', T, SH)])
      .concat([L ? S(DROP(6.4, 20.6, 1.6), T) : F(DROP(6.4, 20.6, 1.7))]);
    g.paint = [L ? S(DROP(12, 8.4, 2.6), W) : F(DROP(12, 8.2, 2.9)), S(SWIRL, hv)];
    g.files = L ? [S(FOLDER, W)] : So ? [E(FOLDER + ' M 3 9.9 L 21 9.9 L 21 11.1 L 3 11.1 Z')] : [S(FOLDER, W), F('M 3.4 11 L 20.6 11 L 20.6 17.6 C 20.6 18.3 20.1 18.8 19.4 18.8 L 4.6 18.8 C 3.9 18.8 3.4 18.3 3.4 17.6 Z')];
    g.layers = [L ? S('M 12 3.2 L 20.8 8 L 12 12.8 L 3.2 8 Z', W) : F('M 12 3 L 21 8 L 12 13 L 3 8 Z'), S('M 3.4 12.3 L 12 17 L 20.6 12.3', hv), S('M 3.4 16.3 L 12 21 L 20.6 16.3', hv)];
    const FRAME = 'M 3 7 C 3 5.9 3.9 5 5 5 L 19 5 C 20.1 5 21 5.9 21 7 L 21 17 C 21 18.1 20.1 19 19 19 L 5 19 C 3.9 19 3 18.1 3 17 Z';
    g.screen = L ? [S(FRAME, W), S('M 7.8 5 L 7.8 19 M 7.8 14.2 L 21 14.2', W)]
      : So ? [F('M 3 7 C 3 5.9 3.9 5 5 5 L 6.6 5 L 6.6 19 L 5 19 C 3.9 19 3 18.1 3 17 Z'), F('M 8.6 5 L 19 5 C 20.1 5 21 5.9 21 7 L 21 12.6 L 8.6 12.6 Z'), F('M 8.6 14.6 L 21 14.6 L 21 17 C 21 18.1 20.1 19 19 19 L 8.6 19 Z')]
        : [S(FRAME, W), F('M 3.4 7 C 3.4 6.1 4.1 5.4 5 5.4 L 7.6 5.4 L 7.6 18.6 L 5 18.6 C 4.1 18.6 3.4 17.9 3.4 17 Z'), F('M 9.4 14.4 L 20.6 14.4 L 20.6 17 C 20.6 17.9 19.9 18.6 19 18.6 L 9.4 18.6 Z')];
    g.look = L ? [S(circ(12, 12, 8.6), W), S('M 12 3.4 C 10.6 5.4 10 8 12 10 C 15.6 13.6 8.4 17.4 12 20.6', W)] : [S(circ(12, 12, 8.6), So ? 1.8 : W), F(LOOK_HALF)];
  });

  /* =====================================================================================================
     STRIP SHAPES: the palette colour button, the water drop, the size wedge. Each has directions a..d.
     A shape here is { fill: silhouette that takes the colour or the water, line: outline drawn over it }.
     ===================================================================================================== */
  const palette = {
    a: { name: 'Kidney', fill: 'M 12 3 C 6.6 3 2.6 6.9 2.6 11.8 C 2.6 16.9 6.6 21 11.4 21 C 13 21 13.9 20 13.9 18.8 C 13.9 18.1 13.6 17.6 13.3 17.1 C 12.9 16.5 12.7 16 12.7 15.4 C 12.7 14.2 13.7 13.4 15 13.4 L 17 13.4 C 19.6 13.4 21.4 11.6 21.4 9.4 C 21.4 5.8 17.2 3 12 3 Z ' + circ(7.4, 13.6, 1.75) },
    b: { name: 'Round with a bite', fill: 'M 12 2.8 C 6.9 2.8 2.8 6.9 2.8 12 C 2.8 17.1 6.9 21.2 12 21.2 C 15 21.2 17.7 19.8 19.4 17.5 C 17 17.8 14.8 16 14.8 13.6 C 14.8 11.4 16.6 9.6 18.8 9.6 C 19.6 9.6 20.3 9.8 20.9 10.2 C 20.1 6 16.4 2.8 12 2.8 Z ' + circ(8.6, 14.6, 1.8) },
    c: { name: 'A dab of paint', fill: 'M 11.6 2.8 C 15.8 2.2 20.6 4.6 21.2 9 C 21.6 11.6 20.2 13.2 18.2 13.6 C 16.4 14 15.4 15 15.6 16.8 C 15.9 19.4 14 21.2 11.2 21.3 C 6.6 21.4 2.8 17.8 2.7 12.8 C 2.6 7.6 6.4 3.5 11.6 2.8 Z ' + 'M 5.64 16.02 A 3 2.3 -35 1 0 10.56 12.58 A 3 2.3 -35 1 0 5.64 16.02 Z' },   // the thumb hole: big and tilted, so it reads as a hole (owner, 12-05)
    d: { name: 'Painter’s board', fill: tp('M -8.6 -5.2 C -8.6 -6.2 -7.8 -7 -6.8 -7 L 6.8 -7 C 7.8 -7 8.6 -6.2 8.6 -5.2 L 8.6 0.4 C 6.8 0.2 5.4 1.4 5.4 3 C 5.4 4.6 6.8 5.8 8.6 5.6 C 8.4 6.4 7.7 7 6.8 7 L -6.8 7 C -7.8 7 -8.6 6.2 -8.6 5.2 Z ' + circ(-4.4, 2.6, 1.7), xf(12, 12, -24)) },
  };
  const drop = {
    a: { name: 'Classic', fill: 'M 12 2.4 C 14.6 6.4 18.4 9.8 18.4 14.6 C 18.4 18.4 15.6 21.4 12 21.4 C 8.4 21.4 5.6 18.4 5.6 14.6 C 5.6 9.8 9.4 6.4 12 2.4 Z' },
    b: { name: 'Full-bodied', fill: 'M 12 2.4 C 13.2 5.4 20 8.6 20 14.2 C 20 18.4 16.6 21.4 12 21.4 C 7.4 21.4 4 18.4 4 14.2 C 4 8.6 10.8 5.4 12 2.4 Z' },
    c: { name: 'Leaning, mid-fall', fill: 'M 15.6 2.4 C 15.6 6.8 19.6 10.4 18.6 15.2 C 17.8 19 14.4 21.6 10.6 21.2 C 6.6 20.8 4 17.4 4.6 13.6 C 5.4 8.6 12 7.2 15.6 2.4 Z' },
    d: { name: 'Stepped, five levels', fill: 'M 12 2.4 C 13.2 5.4 20 8.6 20 14.2 C 20 18.4 16.6 21.4 12 21.4 C 7.4 21.4 4 18.4 4 14.2 C 4 8.6 10.8 5.4 12 2.4 Z', ticks: [6.2, 10, 13.8, 17.6] },
  };
  const wedge = {
    a: { name: 'Straight wedge', fill: 'M 1.5 13.5 L 22.5 13.5 L 22.5 1.5 Z', vb: '0 0 24 15' },
    b: { name: 'Horn', fill: 'M 1.5 13.5 L 22.5 13.5 L 22.5 1.5 C 17 9.6 9.6 12.6 1.5 13.5 Z', vb: '0 0 24 15' },
    c: { name: 'Brushed taper', fill: ribbon(bez(1.8, 11.2, 8, 12.6, 15, 9.6, 18.4, 7.4), t => 0.5 + 8.6 * t * t, 0, 1, { n: 10, cap1: 'round' }), vb: '0 0 24 15' },
    d: { name: 'Growing dots', fill: [[2.5, 1], [6.3, 1.5], [11, 2.2], [16.9, 3.1]].map(q => circ(q[0], R(13.6 - q[1]), q[1])).join(' ') + ' ' + circ(21.4, 9.2, 2.2), vb: '0 0 24 15' },
    /* the owner's pick, 12-05: the upright wedge from the first design round (JOYBRUSH-UI-options.html), shape unchanged; it fills from the bottom */
    e: { name: 'Upright wedge', fill: 'M 10.4 20.8 L 13.6 20.8 L 18.4 3.2 L 5.6 3.2 Z', vb: '0 0 24 24', up: 1 },
  };

  /* =====================================================================================================
     SWASHES AND DABS: the painted mark behind whatever is chosen. Masks: the app fills them with the
     JoyBrush gradient. Built from bristle bands, the way a flat brush lays paint, with seeded variety.
     ===================================================================================================== */
  const r1 = n => +(+n).toFixed(1);
  /* one bristle band from x0 to x1 at height y, h thick; the ends taper by tl and tr; g bends the whole stroke */
  function band(x0, x1, y, h, tl, tr, g) {
    const a = h / 2, P = (x, yy) => `${r1(x)} ${r1(yy + g(x))}`;
    return `M ${P(x0 + tl, y - a)} L ${P(x1 - tr, y - a)} Q ${P(x1 - tr * 0.35, y - a)} ${P(x1, y)} Q ${P(x1 - tr * 0.35, y + a)} ${P(x1 - tr, y + a)} L ${P(x0 + tl, y + a)} Q ${P(x0 + tl * 0.35, y + a)} ${P(x0, y)} Q ${P(x0 + tl * 0.35, y - a)} ${P(x0 + tl, y - a)} Z`;
  }
  function crClosed(p) {
    const n = p.length; let s = mv(p[0]);
    for (let i = 0; i < n; i++) {
      const a = p[(i - 1 + n) % n], b = p[i], c = p[(i + 1) % n], d = p[(i + 2) % n];
      s += ` C ${r1(b[0] + (c[0] - a[0]) / 6)} ${r1(b[1] + (c[1] - a[1]) / 6)} ${r1(c[0] - (d[0] - b[0]) / 6)} ${r1(c[1] - (d[1] - b[1]) / 6)} ${r1(c[0])} ${r1(c[1])}`;
    }
    return s + ' Z';
  }
  const SW_W = 160, SW_H = 32, DAB = 36;
  const SWASH_KINDS = { dry: 'Dry brush', loaded: 'Loaded brush', slant: 'Slanted pass', scrape: 'Knife scrape' };
  function swash(kind, seed) {
    const rnd = rng(seed * 7919 + kind.length * 31), W_ = SW_W, H = SW_H, ph = rnd() * 6.3;
    const g = x => 0.9 * Math.sin(x / W_ * 4.2 + ph);
    let d = '';
    if (kind === 'loaded') {
      const top = [], bot = [], n = 9, bel = 0.25 + rnd() * 0.3;
      for (let i = 0; i <= n; i++) {
        const u = i / n, x = 5 + u * 141, sw = Math.pow(Math.sin(Math.PI * Math.min(1, 0.14 + u * 0.8)), 0.3), bulge = 1 + 0.07 * Math.sin((u - bel) * 5);
        const hh = 13 * sw * bulge * (1 - 0.45 * Math.pow(u, 8));
        top.push([x, 16 - hh + g(x) + (rnd() - 0.5) * 0.9]); bot.push([x, 16 + hh * 0.96 + g(x) + (rnd() - 0.5) * 0.9]);
      }
      const tipx = 153 + rnd() * 4, tipy = 14 + rnd() * 4;
      const ring = top.concat([[tipx, tipy]], bot.reverse(), [[2.4, 16.5 + g(3)]]);
      d = crClosed(ring);
      for (let k = 0; k < 3; k++) { const y = 6 + k * 9 + rnd() * 3, x0 = 136 + rnd() * 6; d += ' ' + band(x0, 152 + rnd() * 7, y, 1.4 + rnd() * 1.1, 4, 7 + rnd() * 5, g); }
      return d;
    }
    const N = 13, bh = 2.9, step = (H - 4 - bh) / (N - 1);
    for (let i = 0; i < N; i++) {
      const y = 2 + bh / 2 + i * step, e = Math.abs(i - (N - 1) / 2) / ((N - 1) / 2), outer = e > 0.8;
      let x0, x1, tl, tr;
      if (kind === 'dry') {
        x0 = 2 + e * e * 5 + rnd() * 3.5; x1 = W_ - 2 - e * e * 5 - rnd() * 8; tl = 1.2 + rnd() * 2.2; tr = 4 + rnd() * 7;
      } else if (kind === 'slant') {
        const lean = (1 - i / (N - 1)) * 11; x0 = 3 + lean + rnd() * 2.2; x1 = W_ - 15 + lean + (rnd() - 0.3) * 3.2; tl = 0.9; tr = 1.2 + rnd() * 1.6;
      } else {
        x0 = 3 + rnd() * 2 + (outer ? rnd() * 4 : 0); x1 = W_ - 3 - rnd() * 6 - (outer ? rnd() * 8 : 0); tl = 0.7; tr = 0.9;
      }
      /* dry gaps: breaks only near the tail, never under the words */
      const breaks = kind === 'dry' ? (rnd() < 0.5 ? 1 : 0) : kind === 'scrape' ? (rnd() < 0.75 ? 1 + (rnd() < 0.4 ? 1 : 0) : 0) : 0;
      let xa = x0;
      const from = kind === 'scrape' ? 0.82 : 0.87;
      for (let b = 0; b < breaks; b++) {
        const gx = W_ * (from + rnd() * (0.93 - from)), gw = kind === 'scrape' ? 2.5 + rnd() * 5 : 3 + rnd() * 5;
        if (gx > xa + 20 && gx + gw < x1 - 3) { d += band(xa, gx, y, bh + 0.7, xa === x0 ? tl : (kind === 'scrape' ? 0.8 : 3), kind === 'scrape' ? 0.8 : 5 + rnd() * 5, g) + ' '; xa = gx + gw; }
      }
      d += band(xa, x1, y, bh + 0.7, xa === x0 ? tl : (kind === 'scrape' ? 0.8 : 3), tr, g) + ' ';
      /* a loose bristle or two beyond the tail */
      if (kind === 'dry' && rnd() < 0.3) d += band(x1 + 3 + rnd() * 3, Math.min(W_ - 1, x1 + 12 + rnd() * 12), y + (rnd() - 0.5), 1.4, 2.5, 5, g) + ' ';
      if (kind === 'scrape' && rnd() < 0.3) d += band(x1 + 2.5, Math.min(W_ - 1, x1 + 6 + rnd() * 8), y, bh + 0.2, 0.7, 0.9, g) + ' ';
    }
    return d.trim();
  }
  function dab(kind, seed) {
    const rnd = rng(seed * 6007 + kind.length * 17), c = DAB / 2, rad = c - 1.4, ph = rnd() * 6.3, ph2 = rnd() * 6.3;
    const wob = a => rad * (0.96 + 0.035 * Math.sin(a * 2 + ph) + 0.02 * Math.sin(a * 3 + ph2));
    if (kind === 'loaded') {
      const n = 10, pts = [], tail = Math.floor(rnd() * n);
      for (let i = 0; i < n; i++) { const a = i / n * Math.PI * 2, rr = wob(a) + (rnd() - 0.5) * 0.7 + (i === tail ? 1.4 : 0); pts.push([c + Math.cos(a) * rr, c + Math.sin(a) * rr]); }
      return crClosed(pts);
    }
    if (kind === 'slant') {
      /* the house slant: a soft-cornered block leaning like "/" */
      const k = 0.2, rr = 8.5, x0 = 3.2 + rnd() * 0.8, x1 = DAB - 3.2 - rnd() * 0.8, y0 = 2.4 + rnd() * 0.8, y1 = DAB - 2.4 - rnd() * 0.8;
      const P = (x, y) => `${r1(x - (y - c) * k)} ${r1(y)}`;
      return `M ${P(x0 + rr, y0)} L ${P(x1 - rr, y0)} Q ${P(x1, y0)} ${P(x1, y0 + rr)} L ${P(x1, y1 - rr)} Q ${P(x1, y1)} ${P(x1 - rr, y1)} L ${P(x0 + rr, y1)} Q ${P(x0, y1)} ${P(x0, y1 - rr)} L ${P(x0, y0 + rr)} Q ${P(x0, y0)} ${P(x0 + rr, y0)} Z`;
    }
    /* dry and scrape: a round dab whose trailing edge breaks into bristle slits */
    const slits = [], ns = kind === 'dry' ? 4 : 3;
    for (let i = 0; i < ns; i++) slits.push({ a: (-58 + (116 / ns) * (i + 0.2 + rnd() * 0.6)) * Math.PI / 180, h: kind === 'dry' ? 0.07 + rnd() * 0.03 : 0.05, d: kind === 'dry' ? 3.5 + rnd() * 5.5 : 5 + rnd() * 7 });
    const pt = (a, pull) => { const rr = wob(a); return [c + Math.cos(a) * rr - (pull || 0), c + Math.sin(a) * rr]; };
    const pts = [];
    let a = -Math.PI / 2, si = 0;
    const end = Math.PI / 2, st = 9 * Math.PI / 180;
    while (a < end) {
      const sl = slits[si];
      if (sl && a + st > sl.a - sl.h) {
        pts.push(pt(sl.a - sl.h));
        if (kind === 'dry') pts.push(pt(sl.a, sl.d)); else { pts.push(pt(sl.a - sl.h, sl.d)); pts.push(pt(sl.a + sl.h, sl.d)); }
        pts.push(pt(sl.a + sl.h));
        a = sl.a + sl.h + 0.02; si++;
      } else { pts.push(pt(a)); a += st; }
    }
    for (a = end; a < Math.PI * 1.5 - 0.01; a += st) pts.push(pt(a));
    return mv(pts[0]) + pts.slice(1).map(q => ` L ${r1(q[0])} ${r1(q[1])}`).join('') + ' Z';
  }
  /* brush-underline headings: a short stroke under a heading's words, 96 x 6 */
  const UL_W = 96, UL_H = 6;
  const underline = {
    a: { name: 'Tapered flick', d: ribbon(bez(1, 3.4, 30, 1.6, 62, 4.6, 95, 2.4), t => 0.5 + 3.4 * Math.pow(Math.sin(Math.PI * Math.min(1, 0.1 + t * 0.9)), 0.8) * (1 - 0.55 * t), 0, 1, { n: 12 }) },
    b: { name: 'Dry brush', d: (() => { const rnd = rng(42), g = x => 0.5 * Math.sin(x / 30); let d = ''; for (let i = 0; i < 3; i++) { const y = 1.7 + i * 1.3, x1 = 70 + rnd() * 24; d += band(1 + rnd() * 3, x1, y, 1.7, 1.5, 6 + rnd() * 8, g) + ' '; if (i !== 1) d += band(x1 - 22 - rnd() * 8, x1 - 16, y, 0.1, 1, 1, g) + ' '; } return d.trim(); })() },
    c: { name: 'Two pencil lines', stroke: 1, d: 'M 1.5 2.4 C 24 1.2 60 3 94 1.8 M 4 4.6 C 30 3.6 58 5.2 86 4.2' },
  };

  /* ---- to SVG ---- */
  function part(p) {
    if (p.s) return `<path d="${p.d}" fill="none" stroke="currentColor" stroke-width="${p.s}" stroke-linecap="${p.cap || 'round'}" stroke-linejoin="round"/>`;
    return `<path d="${p.d}" fill="currentColor"${p.eo ? ' fill-rule="evenodd"' : ''}${p.r ? ` stroke="currentColor" stroke-width="${p.r}" stroke-linejoin="round"` : ''}/>`;
  }
  const inner = parts => parts.map(part).join('');
  const svg = (parts, size, vb) => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="${vb || '0 0 24 24'}" width="${size || 24}" height="${size || 24}" aria-hidden="true">${inner(parts)}</svg>`;

  const maskSvg = (d, w, h) => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${w} ${h}" preserveAspectRatio="none"><path d="${d}"/></svg>`;
  const api = { xf, tp, F, E, Fx, S, circ, star, diamond, bez, at, cr, ribbon, rng, mv, ln, TOOLS, MARKS, POSE, SPINE, CATS, CAT_NAMES, cat, GROUPS, GROUP_NAMES, group,
    palette, drop, wedge, underline, swash, dab, SWASH_KINDS, SW_W, SW_H, DAB, UL_W, UL_H, maskSvg, inner, svg, part, W, T, R };
  if (typeof module !== 'undefined' && module.exports) module.exports = api; else root.ART1 = api;
})(typeof window !== 'undefined' ? window : globalThis);
