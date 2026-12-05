/* ART-1: the redraw bucket from ICON-1 section K (the owner's notes are the brief).
   Same rules as the built set: one colour, bold cut-out shapes, a 24 x 24 grid with the longer side about 20.
   A drawing is a list of parts painted in order:
     { d, f: 1 }            filled             { d, s: width }         stroked (round ends)
     { d, c: width }        cuts a gap through everything painted before it (stroke)
     { d, cf: 1 }           cuts a hole through everything painted before it (fill)
     eo: even-odd holes, dash: dash pattern, cap: 'butt'
   The icons lane's converter flattens strokes, dashes and cuts into one path with real holes. */
(function (root) {
  'use strict';
  const A = root.ART1 || (typeof require === 'function' ? require('./art.js') : null);
  const R = A.R, tp = A.tp, circ = A.circ;

  /* place: rotate by deg and scale by s about (cx, cy), then move by (dx, dy) */
  function about(cx, cy, deg, s, dx, dy) {
    const a = deg * Math.PI / 180, c = Math.cos(a), n = Math.sin(a); s = s || 1; dx = dx || 0; dy = dy || 0;
    const f = (x, y) => [R(cx + dx + s * ((x - cx) * c - (y - cy) * n)), R(cy + dy + s * ((x - cx) * n + (y - cy) * c))];
    f.deg = deg; f.s = s; return f;
  }
  const ID = about(0, 0, 0, 1);
  const F = (d, f) => ({ d: tp(d, f || ID), f: 1 });
  const E = (d, f) => ({ d: tp(d, f || ID), f: 1, eo: 1 });
  const S = (d, w, f, x) => Object.assign({ d: tp(d, f || ID), s: w }, x || {});
  const C = (d, w, f, x) => Object.assign({ d: tp(d, f || ID), c: w }, x || {});
  const CF = (d, f) => ({ d: tp(d, f || ID), cf: 1 });
  const rr = (x, y, w, h, r) => `M ${R(x + r)} ${R(y)} L ${R(x + w - r)} ${R(y)} Q ${R(x + w)} ${R(y)} ${R(x + w)} ${R(y + r)} L ${R(x + w)} ${R(y + h - r)} Q ${R(x + w)} ${R(y + h)} ${R(x + w - r)} ${R(y + h)} L ${R(x + r)} ${R(y + h)} Q ${R(x)} ${R(y + h)} ${R(x)} ${R(y + h - r)} L ${R(x)} ${R(y + r)} Q ${R(x)} ${R(y)} ${R(x + r)} ${R(y)} Z`;
  const ell = (x, y, rx, ry) => `M ${R(x - rx)} ${R(y)} A ${rx} ${ry} 0 1 0 ${R(x + rx)} ${R(y)} A ${rx} ${ry} 0 1 0 ${R(x - rx)} ${R(y)} Z`;

  /* ---- the mini Joybot, in the proportions of the owner's own flat face (joybot_neutral in the app):
     egg body, ear pods behind it, ring eyes, a small open smile, the belly port, clamp hands, two hover rings and a dot.
     Drawn on a grid with x centred on 0 (body from y 4 to 42.4, the dot at 54), placed by f = about(0, 0, deg, scale, x, y).
     o.eyes 'ring' | 'glad' | 'wink' | 'wow' | 'dot';  o.mouth 'smile' | 'o' | 'none';  o.port 0|1;  o.arms 'rest' | 0;
     o.rings 0..3 (3 adds the dot);  o.ears 0 to leave them off.
     Thin details never drop under half a dp: they are widened, not lost. */
  const JB_BODY = 'M 0 4 C -9.2 4 -14 10.5 -14 19 C -14 29.5 -8.2 42.4 0 42.4 C 8.2 42.4 14 29.5 14 19 C 14 10.5 9.2 4 0 4 Z';
  function jbFace(f, o) {
    const k = f.s, p = [], thin = v => Math.max(o.min || 0.62, v * k);
    const ring = (x, r) => { const t = thin(1.05); p.push(C(circ(x, 16.4, Math.max(r - t / k / 2, 1.2)), t, f)); };
    const glad = x => p.push(CF(`M ${x - 4.7} 18.6 Q ${x} 8.2 ${x + 4.7} 18.6 Q ${x} 14.4 ${x - 4.7} 18.6 Z`, f));
    const e = o.eyes || 'ring';
    if (e === 'dot') p.push(CF(circ(-8.1, 16.6, 2.5) + ' ' + circ(8.1, 16.6, 2.5), f));
    else if (e === 'glad') { glad(-8.1); glad(8.1); }
    else if (e === 'wink') { ring(-8.35, 4.5); glad(8.1); }
    else { ring(-8.35, e === 'wow' ? 5 : 4.5); ring(8.35, e === 'wow' ? 5 : 4.5); }
    const m = o.mouth || 'smile';
    if (m === 'smile') p.push(CF('M -3.3 20 Q 0 21 3.3 20 Q 3.3 25 0 25 Q -3.3 25 -3.3 20 Z', f));
    if (m === 'o') p.push(CF(ell(0, 23, 2.3, 2.9), f));
    if (o.port) { const t = thin(1.05); p.push(C(ell(0, 34.3, 4.3, 5.5), t, f)); }
    return p;
  }
  function joybot(f, o) {
    o = o || {};
    const k = f.s, p = [], rings = o.rings == null ? 3 : o.rings;
    if (o.ears !== 0) p.push(F(ell(-15.3, 18.2, 4.1, 6.3) + ' ' + ell(15.3, 18.2, 4.1, 6.3), f));
    if (o.arms === 'rest') {
      const w = Math.max(0.9, 1.9 * k);
      p.push(S('M -12.6 30 Q -15.6 30.6 -16.6 33.4 M 12.6 30 Q 15.6 30.6 16.6 33.4', w, f));
      p.push(S('M -14.6 38.6 A 3 3 0 1 1 -18.4 38.9 M 14.6 38.6 A 3 3 0 1 0 18.4 38.9', w, f));
    }
    p.push(C(JB_BODY, Math.max(0.9, 1.5 * k) + 0.02, f), F(JB_BODY, f), ...jbFace(f, o));
    if (rings >= 1) p.push(k >= 0.3 ? E(ell(0, 45.6, 9.3, 2.7) + ' ' + ell(0, 45.6, 6, 0.95), f) : F(ell(0, 45.4, 8.6, 2.1), f));
    if (rings >= 2) p.push(F(ell(0, 50.6, 4.8, 1.5), f));
    if (rings >= 3) p.push(F(circ(0, 54.2, 1.15), f));
    return p;
  }
  /* an expression on a solid tile: eyes and mouth cut out of it, no body round them */
  const tile = (x, y, w, h, kind) => {
    const k = Math.min(w / 30, h / 20), f = about(0, 0, 0, k, x + w / 2, y + h / 2 - 19.6 * k);
    return [F(rr(x, y, w, h, Math.min(w, h) * 0.24)), ...jbFace(f, { eyes: kind, mouth: kind === 'wow' ? 'o' : 'smile', min: 0.7 })];
  };

  /* ---- shared pieces ---- */
  const PALETTE = 'M 12 3 C 6.5 3 2.5 6.8 2.5 11.5 C 2.5 16.2 6.3 21 10.5 21 C 12.1 21 12.7 20 12.7 18.8 C 12.7 17.4 11.4 17 11.4 15.6 C 11.4 14.3 12.4 13.5 13.8 13.5 L 17 13.5 C 19.8 13.5 21.5 11.5 21.5 8.7 C 21.5 5.5 17.3 3 12 3 Z';
  const WELLS = [[7.4, 9.6], [11.6, 6.9], [16.1, 8], [6.9, 14.4]];
  /* the brush he picked (Claude C), as two solids: handle and tuft */
  const HANDLE = 'M 19.8 2.8 A 1.6 1.6 0 0 1 21.2 4.2 L 15 12.5 L 11.5 9 Z';
  const TUFT = 'M 10.5 10 L 14 13.5 C 13.6 17.1 11 20.1 5.5 21 C 4.5 21.2 3.2 20.8 3 20.1 C 5.4 18.9 5.6 16.9 6 14.5 C 6.4 12.2 8.2 10.3 10.5 10 Z';
  const brush = f => [F(TUFT, f), F(HANDLE, f), S(HANDLE, 0.5 * f.s, f)];

  const RD = {};

  /* 1. JoyBrush room: palette (his Claude B) and brush (his Claude C) in one */
  RD.ic_room_joybrush = {
    label: 'JoyBrush', note: 'Palette and brush combined.',
    takes: {
      a: { name: 'Loading the brush', parts: (() => {
        const pf = about(12, 12, 0, 0.9, -1.1, -1.1), bf = about(12, 12, 90, 0.7, 5.5, 5.2);
        return [F(PALETTE, pf), ...WELLS.map(w => CF(circ(w[0], w[1], 1.5), pf)), C(TUFT, 2.3, bf), ...brush(bf)];
      })() },
      b: { name: 'Palette in front', parts: (() => {
        const pf = about(12, 12, -8, 0.66, 1.1, -0.5), bf = about(12, 12, 0, 1.03, -0.5, 0.5);
        return [...brush(bf), C(PALETTE, 2.4, pf), F(PALETTE, pf), ...WELLS.map(w => CF(circ(w[0], w[1], 1.6), pf))];
      })() },
      c: { name: 'Brush first, small palette', parts: (() => {
        const pf = about(12, 12, 0, 0.56, 4.7, 4.2), bf = about(12, 12, 0, 0.97, -0.9, -0.5);
        return [F(PALETTE, pf), ...WELLS.map(w => CF(circ(w[0], w[1], 1.7), pf)), C(TUFT + ' ' + HANDLE, 2.5, bf), ...brush(bf)];
      })() },
    },
  };

  /* 2. VisLab: the eye he loves, with a quarter-note stem */
  const EYE = 'M 2.5 12 C 5.1 7.6 8.5 5.5 12 5.5 C 15.5 5.5 18.9 7.6 21.5 12 C 18.9 16.4 15.5 18.5 12 18.5 C 8.5 18.5 5.1 16.4 2.5 12 Z';
  const BARS = 'M 10.2 10.7 L 10.2 13.3 M 12 9.5 L 12 14.5 M 13.8 11 L 13.8 13';
  const eye = (f, lid) => [S(EYE, lid, f), F(circ(12, 12, 4.3), f), C(BARS, 1.4 * f.s, f)];
  RD.ic_room_vislab = {
    label: 'VisLab', note: 'The eye, with a quarter-note stem.',
    takes: {
      a: { name: 'Stem from the iris', parts: (() => {
        const f = about(12, 12, 0, 0.95, -0.8, 2.6), x = 14.35;
        return [...eye(f, 1.7), S(`M ${x} 3.1 L ${x} 14.6`, 1.9)];
      })() },
      b: { name: 'The eye as the note', parts: (() => {
        const f = about(12, 12, -18, 0.86, -1.6, 3.3);
        return [...eye(f, 1.7), S('M 19.3 12.6 L 19.3 3', 1.9)];
      })() },
      c: { name: 'Short stem', parts: (() => {
        const f = about(12, 12, 0, 1, 0, 1.4), x = 15.35;
        return [...eye(f, 1.75), S(`M ${x} 5.2 L ${x} 13.4`, 1.9)];
      })() },
    },
  };

  /* 3. Studio: his Claude B film frame, the top sprocket row turned into a clapper */
  function studio(open, holes) {
    const top = open ? 9.6 : 7.7, h = open ? 11.9 : 12.9, p = [];
    p.push(F(rr(2, top, 20, h, 2.1)));
    [4.3, 8.7, 13.1, 17.5].forEach(x => p.push(CF(rr(x, top + h - 3.3, 2.2, 1.65, 0.4))));
    const cy = top + (h - 3.3) / 2 + 0.5;
    p.push(CF(`M 10.1 ${R(cy - 2.4)} L 10.1 ${R(cy + 2.4)} L 14.4 ${cy} Z`));
    /* the clapper bar: 20 x 3.1, hinged at its left end */
    const bh = 3.1, by = top - 1.05, f = about(2, by, open ? -10.5 : 0, 1);
    p.push(F(rr(2, by - bh, 20, bh, 0.8), f));
    if (holes) [4.3, 8.7, 13.1, 17.5].forEach(x => p.push(CF(`M ${x + 0.5} ${by - 2.35} L ${x + 2.7} ${by - 2.35} L ${x + 2.1} ${by - 0.75} L ${x - 0.1} ${by - 0.75} Z`, f)));
    else [4.6, 9.6, 14.6].forEach(x => p.push(CF(`M ${x + 1.5} ${by - bh - 0.2} L ${x + 3.7} ${by - bh - 0.2} L ${x + 2.2} ${by + 0.2} L ${x} ${by + 0.2} Z`, f)));
    return p;
  }
  RD.ic_room_studio = {
    label: 'Studio', note: 'Film and clapper in one: the top sprocket row is the clapper.',
    takes: {
      a: { name: 'Clapper open', parts: studio(true, false) },
      b: { name: 'Clapper shut', parts: studio(false, false) },
      c: { name: 'Open, sprocket holes on the bar', parts: studio(true, true) },
    },
  };

  /* 4. Sprite board: hero and expressions, simplified until it survives 24 dp */
  RD.ic_board_sprite = {
    label: 'Sprite board', note: 'Hero plus expressions, readable small.',
    takes: {
      a: { name: 'Hero beside his tiles', parts: (() => {
        const f = about(0, 0, 0, 0.33, 8.1, 2.3);
        return [...joybot(f, { rings: 3, port: 1 }), ...tile(15.6, 2.4, 6.6, 5.6, 'glad'), ...tile(15.6, 9.2, 6.6, 5.6, 'wow'), ...tile(15.6, 16, 6.6, 5.6, 'wink')];
      })() },
      b: { name: 'Hero in his frame', parts: (() => {
        const f = about(0, 0, 0, 0.27, 7.7, 4.4);
        return [S(rr(2.3, 2.9, 10.8, 18.2, 2), 1.5), ...joybot(f, { rings: 2 }), ...tile(14.9, 2.2, 7.2, 5.8, 'glad'), ...tile(14.9, 9.1, 7.2, 5.8, 'wow'), ...tile(14.9, 16, 7.2, 5.8, 'wink')];
      })() },
      c: { name: 'One sheet', parts: (() => {
        const f = about(0, 0, 0, 0.27, 8.35, 4.3);
        return [S(rr(2.3, 2.8, 19.4, 18.4, 2.2), 1.6), S('M 14.6 2.8 L 14.6 21.2 M 14.6 8.95 L 21.7 8.95 M 14.6 15.05 L 21.7 15.05', 1.3, ID, { cap: 'butt' }),
          ...joybot(f, { rings: 2 }),
          ...[5.9, 12, 18.1].map((y, i) => { const g = about(0, 0, 0, 0.17, 18.15, y - 0.17 * 19.6), kind = ['glad', 'wow', 'wink'][i];
            return jbFace(g, { eyes: kind, mouth: kind === 'wow' ? 'o' : 'smile', min: 0.7 }).map(q => q.c ? { d: q.d, s: q.c } : { d: q.d, f: 1 }); }).flat()];
      })() },
    },
  };

  /* 5. Drawing or painting: Joybot with a brush; the brush head gets room of its own */
  const TUFT_UP = 'M -1.9 0 L 1.9 0 C 2.6 -2.2 1.6 -4.4 0.5 -6.4 C -0.9 -5 -2.9 -2.6 -1.9 0 Z';   /* ferrule at 0, tip up */
  function paintBrush(x0, y0, x1, y1, tuft, w) {
    /* handle from the butt (x0, y0) to the ferrule (x1, y1), tuft beyond it */
    const L = Math.hypot(x1 - x0, y1 - y0), ux = (x1 - x0) / L, uy = (y1 - y0) / L, deg = Math.atan2(uy, ux) * 180 / Math.PI + 90;
    const f = about(0, 0, deg, tuft, x1 + ux * 0.35, y1 + uy * 0.35);
    return [S(`M ${x0} ${y0} L ${R(x1 - ux * 1.3)} ${R(y1 - uy * 1.3)}`, w), F(TUFT_UP, f), S(TUFT_UP, 0.4, f)];
  }
  RD.ic_make_paint = {
    label: 'Drawing or painting', note: 'Joybot, brush in hand. The brush head has room.',
    takes: {
      a: { name: 'Brush held high', parts: (() => {
        const f = about(0, 0, 0, 0.3, 7.9, 4.6);
        return [...joybot(f, { rings: 3, port: 1 }),
          S('M 4.1 13.6 Q 3 14 2.8 15.2', 1.1), S('M 4 17.3 A 1 1 0 1 1 2.5 17.5', 1.1),
          S('M 11.8 13.4 Q 14 14.6 15.6 13.6', 1.25),
          ...paintBrush(14.3, 18.6, 18.6, 8.6, 1.05, 1.7), F(circ(16.2, 14.1, 1.5))];
      })() },
      b: { name: 'Peeking, big brush', parts: (() => {
        const f = about(0, 0, 0, 0.46, 8.7, 6.6);
        return [...joybot(f, { rings: 0 }), CF('M 0 21.6 L 24 21.6 L 24 24 L 0 24 Z M 0 0 L 2 0 L 2 24 L 0 24 Z'),
          S('M 15.2 18.2 Q 16.6 17.6 17.6 16.4', 1.4),
          ...paintBrush(16.9, 20.6, 20, 9.4, 1.2, 1.9), F(circ(18.25, 15.7, 1.7))];
      })() },
      c: { name: 'Painting a stroke', parts: (() => {
        const f = about(0, 0, 0, 0.29, 7.4, 0.9);
        return [...joybot(f, { rings: 2, port: 1 }),
          S('M 11.2 9.4 Q 12.8 9.4 13.8 10.6', 1.2),
          ...paintBrush(13, 9.6, 17.6, 15.2, 0.95, 1.65), F(circ(14.05, 10.9, 1.45)),
          F('M 3 20.6 C 8 22.5 15 22.4 21.4 19.2 C 21.9 18.9 21.6 18.2 21 18.4 C 15 20.2 9 20.4 3.4 19.4 C 2.6 19.3 2.3 20.3 3 20.6 Z')];
      })() },
    },
  };

  /* 6. Video: his Claude B camera on Claude C's three legs */
  function camera(plate, tilt) {
    const p = [], ff = about(9, 15.6, tilt || 0, 1, 0, plate ? -0.9 : 0);
    p.push(E(circ(6.5, 5.15, 2.95) + ' ' + circ(6.5, 5.15, 0.95) + ' ' + circ(12.5, 5.15, 2.95) + ' ' + circ(12.5, 5.15, 0.95), ff));
    p.push(F(rr(2.5, 8.7, 13, 7.3, 1.8), ff), CF(rr(4.9, 10.8, 4.6, 1.5, 0.75), ff));
    p.push(F('M 16.4 11 L 21.5 8.7 L 21.5 16 L 16.4 13.7 Z', ff), S('M 16.4 11 L 21.5 8.7 L 21.5 16 L 16.4 13.7 Z', 0.5, ff));
    if (plate) p.push(F(rr(6, 16.15, 6, 1.25, 0.6)), S('M 9 17.2 L 5.3 21.9 M 9 17.2 L 9 21.9 M 9 17.2 L 12.7 21.9', 1.65));
    else p.push(S('M 9 15.6 L 5.4 21.9 M 9 15.6 L 9 21.9 M 9 15.6 L 12.6 21.9', 1.7));
    return p;
  }
  RD.ic_make_video = {
    label: 'Video', note: 'The solid camera on three legs.',
    takes: {
      a: { name: 'On three legs', parts: camera(false, 0) },
      b: { name: 'With a tripod head', parts: camera(true, 0) },
      c: { name: 'Tilted up', parts: camera(false, -9) },
    },
  };

  /* 7. Animation board: the cel stack, every frame and the peg line at one angle */
  RD.ic_board_animation = {
    label: 'Animation board', note: 'Cel stack: every frame at one angle, the peg line too.',
    takes: {
      a: { name: 'Cel stack, squared up', parts: (() => {
        const k = -0.26, p = [];
        for (let i = 3; i >= 1; i--) { const x = 8.4 - 2.05 * i, y = 9.4 - 1.05 * i; p.push(S(`M ${R(x)} ${R(y + 9.6)} L ${R(x)} ${R(y)} L ${R(x + 11.6)} ${R(y + 11.6 * k)}`, 1.2)); }
        const x = 8.4, y = 9.4, w = 13.3, h = 12;
        p.push(S(`M ${x} ${y} L ${x + w} ${R(y + w * k)} L ${x + w} ${R(y + w * k + h)} L ${x} ${y + h} Z`, 1.5));
        p.push(S(`M ${x + 2.2} ${R(y + 1.95 + 2.2 * k)} L ${x + w - 2} ${R(y + 1.95 + (w - 2) * k)}`, 1, ID, { dash: '1.5 1.75' }));
        const f = about(0, 0, Math.atan(k) * 180 / Math.PI, 0.185, 14.3, 9.75);
        return [...p, ...joybot(f, { rings: 1, eyes: 'dot' })];
      })() },
      b: { name: 'Cels on the pegs, flat', parts: (() => {
        const p = [];
        for (let i = 2; i >= 1; i--) { const x = 6.2 - 2.1 * i, y = 6.6 - 2.1 * i; p.push(S(`M ${R(x)} ${R(y + 11.5)} L ${R(x)} ${R(y + 1.6)} Q ${R(x)} ${R(y)} ${R(x + 1.6)} ${R(y)} L ${R(x + 12.6)} ${R(y)}`, 1.25)); }
        p.push(S(rr(6.2, 6.6, 15.6, 15.2, 1.9), 1.55));
        p.push(F(circ(10.2, 9.3, 0.75) + ' ' + rr(12.6, 8.65, 2.8, 1.3, 0.65) + ' ' + circ(17.8, 9.3, 0.75)));
        const f = about(0, 0, 0, 0.2, 14, 9.9);
        return [...p, ...joybot(f, { rings: 1, eyes: 'dot' })];
      })() },
    },
  };

  /* 8. Radial symmetry: his flower, petal shapes untouched */
  const PETAL = 'M 0 -1.36 C -2.95 -3.64 -2.27 -7.05 0 -8.41 C 2.27 -7.05 2.95 -3.64 0 -1.36 Z';
  /* each petal moved out from the centre by `out`, so the gaps between petals stay open without the line */
  const pf = (a, s, out) => { const t = a * Math.PI / 180; return about(0, 0, a, s, 12 + Math.sin(t) * out, 12 - Math.cos(t) * out); };
  const petals = (s, out, skip) => [30, 90, 150, 210, 270, 330].filter(a => a !== skip).map(a => F(PETAL, pf(a, s, out)));
  RD.ic_tool_radial = {
    label: 'Radial symmetry', note: 'Fewer lines between the petals; one petal hollow; a dotted ring.',
    takes: {
      a: { name: 'Line only top and bottom', parts: [...petals(1, 0.45), S('M 12 2 L 12 4.2 M 12 19.8 L 12 22', 1.2)] },
      b: { name: 'Hollow petal, dotted ring', parts: [...petals(0.84, 0.4, 30), S(PETAL, 1.1, pf(30, 0.84 * 0.85, 0.4 + 0.66)),
        S(circ(12, 12, 9.35), 1.3, ID, { dash: '0 2.937' })] },
      c: { name: 'One petal dotted', parts: [...petals(1.12, 0.5, 30), S(PETAL, 1.05, pf(30, 1.12 * 0.9, 0.5 + 0.5), { dash: '0 1.5' })] },
    },
  };

  /* ---- JoyBrush's Select tool (owner, 12-05: "try your hand at the selection tool as well, see if you can do better").
     Today's is JbIcon.SELECT: an arrow trailing four dots. The tool: a tap picks a line, a drag draws a loop. ---- */
  const ARROW = 'M 0 0 L 0 15.1 L 4.1 11.3 L 6.8 17.5 L 9.6 16.3 L 6.9 10.2 L 12.4 10.2 Z';
  const ARROW_PTS = [[0, 0], [0, 15.1], [4.1, 11.3], [6.8, 17.5], [9.6, 16.3], [6.9, 10.2], [12.4, 10.2]];
  const pointer = (x, y, s) => { const f = about(0, 0, 0, s, x, y); return [F(ARROW, f), S(ARROW, 0.5, f)]; };
  /* how far a point is from the placed arrow (0 inside it) */
  function arrowGap(px, py, x, y, s) {
    const P = ARROW_PTS.map(q => [x + q[0] * s, y + q[1] * s]); let inside = false, best = 1e9;
    for (let i = 0, j = P.length - 1; i < P.length; j = i++) {
      const a = P[i], b = P[j];
      if ((a[1] > py) !== (b[1] > py) && px < (b[0] - a[0]) * (py - a[1]) / (b[1] - a[1]) + a[0]) inside = !inside;
      const dx = b[0] - a[0], dy = b[1] - a[1], t = Math.max(0, Math.min(1, ((px - a[0]) * dx + (py - a[1]) * dy) / (dx * dx + dy * dy)));
      best = Math.min(best, Math.hypot(px - a[0] - t * dx, py - a[1] - t * dy));
    }
    return inside ? 0 : best;
  }
  /* n dots of radius r, evenly spaced along a tilted ellipse; keep(x, y) false leaves one out */
  function ringDots(cx, cy, rx, ry, deg, n, r, keep) {
    const a = deg * Math.PI / 180, c = Math.cos(a), sn = Math.sin(a), N = 720, pts = [], len = [0];
    for (let i = 0; i <= N; i++) { const t = i / N * 2 * Math.PI, x = rx * Math.cos(t), y = ry * Math.sin(t); pts.push([cx + x * c - y * sn, cy + x * sn + y * c]); if (i) len.push(len[i - 1] + Math.hypot(pts[i][0] - pts[i - 1][0], pts[i][1] - pts[i - 1][1])); }
    let d = '', j = 0;
    for (let k = 0; k < n; k++) { const want = len[N] * k / n; while (len[j] < want) j++; const q = pts[j]; if (!keep || keep(q[0], q[1])) d += circ(R(q[0]), R(q[1]), r) + ' '; }
    return d.trim();
  }
  RD.ic_jb_tool_select = {
    label: 'Select tool', note: 'JoyBrush strip. A tap picks a line, a drag draws a loop.',
    takes: {
      a: { name: 'Arrow in a dotted loop', parts: [F(ringDots(10, 9.2, 8.3, 6.5, -14, 15, 1.02, (x, y) => arrowGap(x, y, 11.3, 8.3, 0.82) > 1.9)), ...pointer(11.3, 8.3, 0.82)] },
      b: { name: 'Arrow at the marquee', parts: [S(rr(2.6, 2.6, 15, 12.4, 3), 1.8, ID, { dash: '1.6 2.914' }), C(ARROW, 2.6, about(0, 0, 0, 0.82, 11.4, 8.8)), ...pointer(11.4, 8.8, 0.82)] },
      c: { name: 'The lasso', parts: [S(ell(11.8, 8.6, 8.6, 5.5), 2.1, about(11.8, 8.6, -10, 1)), S('M 7 13 C 5.4 15.6 6.4 18.4 9.4 18.6 C 11.8 18.8 12.6 20.4 11.4 22', 2.1),
        CF(circ(7.1, 13.1, 3)), F(circ(7.1, 13.1, 1.9))] },
      d: { name: 'A stroke in its loop', parts: [F(ringDots(12, 12, 9.4, 8.2, -12, 18, 0.95)),
        S('M 7.2 14.8 C 8.6 9.2 11.4 9.2 12.1 12 C 12.8 14.8 15.4 14.8 16.8 9.4', 2.7)] },
    },
  };

  /* The lasso (take c, the owner's pick 12-05) with no cut: the rope simply stops 3 units short of the knot, so it can be an
     Android vector as it is (strokes and one dot), without the flattening converter. Same drawing as takes.c. */
  RD.ic_jb_tool_select.flat = (() => {
    const K = [7.1, 13.1], far = q => Math.hypot(q[0] - K[0], q[1] - K[1]) >= 3, a = -10 * Math.PI / 180, c = Math.cos(a), n = Math.sin(a);
    const runs = pts => { const out = []; let cur = []; for (const q of pts) { if (far(q)) cur.push(q); else if (cur.length) { out.push(cur); cur = []; } } if (cur.length) out.push(cur); return out; };
    const loop = []; for (let i = 0; i <= 240; i++) { const t = (i / 240) * 2 * Math.PI + 2.2, x = 8.6 * Math.cos(t), y = 5.5 * Math.sin(t); loop.push([11.8 + x * c - y * n, 8.6 + x * n + y * c]); }
    const cub = (p0, p1, p2, p3, N) => { const o = []; for (let i = 0; i <= N; i++) { const t = i / N, u = 1 - t; o.push([u * u * u * p0[0] + 3 * u * u * t * p1[0] + 3 * u * t * t * p2[0] + t * t * t * p3[0], u * u * u * p0[1] + 3 * u * u * t * p1[1] + 3 * u * t * t * p2[1] + t * t * t * p3[1]]); } return o; };
    const tail = cub([7, 13], [5.4, 15.6], [6.4, 18.4], [9.4, 18.6], 40).concat(cub([9.4, 18.6], [11.8, 18.8], [12.6, 20.4], [11.4, 22], 40).slice(1));
    const d = runs(loop).concat(runs(tail)).map(r => 'M ' + r.map(q => R(q[0]) + ' ' + R(q[1])).join(' L ')).join(' ');
    return [{ d, s: 2.1 }, { d: circ(7.1, 13.1, 1.9), f: 1 }];
  })();

  /* ---- drawing ---- */
  let uid = 0;
  function shape(p, ink) {
    if (p.s || p.c) return `<path d="${p.d}" fill="none" stroke="${ink}" stroke-width="${R(p.s || p.c)}" stroke-linecap="${p.cap || 'round'}" stroke-linejoin="round"${p.dash ? ` stroke-dasharray="${p.dash}"` : ''}/>`;
    return `<path d="${p.d}" fill="${ink}"${p.eo ? ' fill-rule="evenodd"' : ''}/>`;
  }
  function inner(parts) {
    let acc = '', defs = '';
    for (const p of parts) {
      if (p.c || p.cf) {
        const id = 'rd' + (uid++) + 'm';
        defs += `<mask id="${id}" maskUnits="userSpaceOnUse" x="0" y="0" width="24" height="24"><rect width="24" height="24" fill="#fff"/>${shape(p, '#000')}</mask>`;
        acc = `<g mask="url(#${id})">${acc}</g>`;
      } else acc += shape(p, 'currentColor');
    }
    return (defs ? `<defs>${defs}</defs>` : '') + acc;
  }
  const svg = (parts, size) => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="${size || 24}" height="${size || 24}" aria-hidden="true">${inner(parts)}</svg>`;

  const api = { RD, svg, inner, joybot, about, ORDER: ['ic_jb_tool_select', 'ic_room_joybrush', 'ic_room_studio', 'ic_room_vislab', 'ic_make_paint', 'ic_make_video', 'ic_board_sprite', 'ic_board_animation', 'ic_tool_radial'] };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  root.ART1R = api;
})(typeof window !== 'undefined' ? window : globalThis);
