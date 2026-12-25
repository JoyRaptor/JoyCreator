// stick.js — dry media (graphite, charcoal, pastel): where the stick touches the paper and how hard, and
// the stroke → dab builder. CPU half of shaders/media/jb_stick.glsl (jb_stickSqueeze) — keep them in step.
//
// The contact is three overlapping zones, ALL anchored at the pen tip (the owner, 2026-10-07, from
// Infinite Painter's Proko pencil and from how a real pencil wears):
//   point  — the rounded tip, 0.5 → 2 mm across with pressure; always there, the hardest edge;
//   side 1 — the worn "most used" part of the side, 4–6 mm, a strong gradient from the tip; it comes in
//            at middle tilts;
//   side 2 — the whole side of the stick, about half an inch (an inch woodless), for feathering; it comes
//            in near flat.
// Each zone carries part of the squeeze at the tip and fades toward the barrel on its own curve, so a side
// stroke has several stacked grades: darkest at the tip edge, softer and softer toward the far edge. Only
// the flattest, lightest angle evens it out. Pressure sets the squeeze (darkness, how far the grain fills);
// tilt sets which zones are down (size and gradient). Nothing is ever placed away from the pen tip.
// (Version 7 modelled worn flats geometrically; they lifted the tip region, flipped the gradient and made
// the mark jump away from the pen. Replaced 2026-10-07.)

const D2R = Math.PI / 180;

// Grades. soft 0 (9H) .. 1 (9B). rInf: how dark its flakes are. Zone sizes in mm:
//   tipR → tipMax: the point's radius from a feather touch to full pressure
//   side1: the worn usage face's length; side2: the whole side that can touch; face: the face's half-width
export const STICKS = {
  // Proto Pencil, the flagship (the owner, 2026-10-15: "pretty dialed in now - lets make it the flagship"): his own
  // settings from the pencil tuner. Its tuning carries every number the tuner moved; a stick without one uses the
  // shared tables below (PRESS, ZONES, SHAPE, stickMaterial), exactly as before.
  'Proto Pencil': { tipR: 0.15, tipMax: 0.55, side1: 3.5, side2: 9.2, face: 1.1, soft: 0.53, rInf: 0.01243, blend: 1, build: 0.36,
    tuning: {
      pressDepth: 1.4, pressGamma: 1.68, sideEase: 0.73, toothStiffness: 9.2, padSoft: 0.9,
      side1From: 0.57, side1Full: 0.82, side2From: 0.74, side2Full: 0.95, evenFrom: 0.98, grad1: 1.2, grad2: 2,
      bell: 4.45, bellReach: 0.6, acrossSoft: 1.6, tipYield: 0.5, tail: 3.6,
      capMm: 0.0055, transferExp: 2.2, plateau: 2.05, crushStart: 0.58, crushMax: 0.45, clump: 0.46, pileLo: 0.11, pileHi: 0.44,
      dirStrength: 1.31, conform: 0.8,
      abrasionX: 1.39, leadSoftX: 1.98, dustRateX: 2, smearX: 1.5, smearMmX: 2, crushRateX: 0.56, sheenX: 1.12,
      sizeCurve: [0.327214, 0.1815, 0.776646, 0.608461], darkCurve: [0.16948, 0.639946, 0.695278, 0.473668],
      sideCurve: [0.340697, 0.377986, 0.682266, 0.607197], pointCurve: [0.533494, 0.112884, 0.470578, 0.890346],
      tiltReachDeg: 61,
    } },
  // Proto Pencil 2 (brush lane, 2026-11-13, against the owner's Proko screenshots of that day,
  // tasks/joybrush/research/proko_pencil_20261113): the flagship retuned on four papers so that one pencil at one size
  // gives what his samples show. The point presses deep and the side barely (pressDepth, sideEase): an upright line
  // stays whole at every pressure on any paper, the side shades. Graphite goes down in thin, even films (build,
  // transferExp, leadSoftX, plateau): tone with a fine speckle that builds over passes, not black specks. The sheet
  // bends fully onto the lead (conform 1), so only the fine tooth breaks a mark. A longer, wider side (side2, face).
  // The flagship stays beside it to compare.
  'Proto Pencil 2': { tipR: 0.15, tipMax: 0.38, side1: 3.5, side2: 14, face: 1.6, soft: 0.53, rInf: 0.01243, blend: 1, build: 0.2,
    tuning: {
      pressDepth: 2.0, pressGamma: 1.68, sideEase: 2.0, toothStiffness: 9.2, padSoft: 0.9,
      side1From: 0.57, side1Full: 0.82, side2From: 0.74, side2Full: 0.95, evenFrom: 0.98, grad1: 1.2, grad2: 2,
      bell: 4.45, bellReach: 0.6, acrossSoft: 1.6, tipYield: 0.5, tail: 3.6,
      capMm: 0.0055, transferExp: 2.0, plateau: 2.8, crushStart: 0.58, crushMax: 0.45, clump: 0.1, pileLo: 0.11, pileHi: 0.44,
      dirStrength: 1.31, conform: 1,
      abrasionX: 0.973, leadSoftX: 3.5, dustRateX: 1.54, smearX: 0.4, smearMmX: 2, crushRateX: 0.56, sheenX: 1.12,
      sizeCurve: [0.33, 0.1, 0.8, 0.4], darkCurve: [0.4, 0.22, 0.8, 0.5],
      sideCurve: [0.340697, 0.377986, 0.682266, 0.607197], pointCurve: [0.533494, 0.112884, 0.470578, 0.890346],
      tiltReachDeg: 61,
    } },
  // Proto Mix (the owner, 2026-10-15: "average the values of the proto proto2 and proto pencil"): every number the
  // mean of the three; where only Proto Pencil has a number, the other two count with the shared value.
  'Proto Mix': { tipR: 0.183333, tipMax: 0.7, side1: 4.166667, side2: 11.733333, face: 1.266667, soft: 0.676667,
    rInf: 0.008143, blend: 0.666667, build: 0.653333,
    tuning: { pressDepth: 1.733333, pressGamma: 1.56, sideEase: 0.543333, toothStiffness: 9.066667, padSoft: 0.966667, side1From: 0.523333, side1Full: 0.793333, side2From: 0.713333, side2Full: 0.97, evenFrom: 0.913333, grad1: 1.2, grad2: 1.266667, bell: 2.95, bellReach: 0.6, acrossSoft: 1.6, tipYield: 0.5, tail: 2.866667, capMm: 0.0045, transferExp: 2.2, plateau: 2.15, crushStart: 0.493333, crushMax: 0.55, clump: 0.386667, pileLo: 0.116667, pileHi: 0.646667, dirStrength: 1.036667, conform: 0.8, abrasionX: 1.13, leadSoftX: 1.326667, dustRateX: 1.333333, smearX: 1.166667, smearMmX: 1.333333, crushRateX: 0.853333, sheenX: 1.04, sizeCurve: [0.331294, 0.282722, 0.703326, 0.647265], darkCurve: [0.278716, 0.435538, 0.676204, 0.602334], sideCurve: [0.335788, 0.348218, 0.671866, 0.646843], pointCurve: [0.400054, 0.25985, 0.601304, 0.741226], tiltReachDeg: 65.666667 } },
  // Proto: a soft woodless stick, the owner's Infinite Painter "Proko" reference.
  'Proto': { tipR: 0.25, tipMax: 1.0, side1: 5.5, side2: 16, face: 1.6, soft: 0.75, rInf: 0.006 },
  // Proto 2 (the owner, 2026-10-14): finer point, smaller side, one blended footprint, black that builds slower.
  'Proto 2': { tipR: 0.15, tipMax: 0.55, side1: 3.5, side2: 10, face: 1.1, soft: 0.75, rInf: 0.006, blend: 1, build: 0.6 },
  '2H': { tipR: 0.12, tipMax: 0.35, side1: 2.2, side2: 5, face: 0.6, soft: 0.15, rInf: 0.22 },
  'HB': { tipR: 0.14, tipMax: 0.45, side1: 2.6, side2: 5.5, face: 0.7, soft: 0.35, rInf: 0.12 },
  '2B': { tipR: 0.17, tipMax: 0.6, side1: 3.0, side2: 6, face: 0.8, soft: 0.5, rInf: 0.07 },
  '6B': { tipR: 0.2, tipMax: 0.7, side1: 3.5, side2: 7, face: 0.9, soft: 0.8, rInf: 0.03 },
  'Woodless 8B': { tipR: 0.3, tipMax: 1.2, side1: 6, side2: 24, face: 2.0, soft: 0.95, rInf: 0.006 },
  // The owner's wish list (P033, 12-09): soft, very dark charcoal in a pencil; tilt it for broad edge shading.
  'Charcoal pencil': { tipR: 0.28, tipMax: 0.9, side1: 4.5, side2: 14, face: 1.4, soft: 0.92, rInf: 0.003, blend: 1, build: 1.4 },
  'Charcoal pencil thin': { tipR: 0.14, tipMax: 0.45, side1: 3.0, side2: 9, face: 0.9, soft: 0.9, rInf: 0.004, blend: 1, build: 1.2 },
  // A broad soft shading pencil (P033 12-10).
  'Shaded': { tipR: 0.35, tipMax: 1.2, side1: 6.0, side2: 18, face: 1.8, soft: 0.85, rInf: 0.003, blend: 0.8, build: 1.0 },
};

// When each zone comes in, as a fraction t of the pen tilt range (0 upright … 1 the flattest the device
// reports). Below side1From the pencil draws with its point only: people rarely hold a pen exactly upright,
// and a slightly leaning pencil still draws a crisp line. Tunable here and (lab) with ?zones=.
export const ZONES = {
  side1From: 0.5, side1Full: 0.78,
  side2From: 0.7, side2Full: 0.98,
  evenFrom: 0.88,        // from here to flat, a light touch lays the side down evenly
  grad1: 1.2,            // fade curve of side 1 (higher = darker near the tip, quicker fade)
  grad2: 0.9,            // fade curve of side 2 when not lying flat
};

// A stick's own tuning (the flagship's): every number the tuner moved, laid over the shared tables. Twin of core
// Stick.kt StickTuning.
export function pressFor(stick, press = PRESS) {
  const tu = stick.tuning;
  return tu ? { ...press, depth: tu.pressDepth, gamma: tu.pressGamma, sideEase: tu.sideEase, toothStiffness: tu.toothStiffness, padSoft: tu.padSoft } : press;
}
export function zonesFor(stick, zones = ZONES) {
  const tu = stick.tuning;
  return tu ? { ...zones, side1From: tu.side1From, side1Full: tu.side1Full, side2From: tu.side2From, side2Full: tu.side2Full,
    evenFrom: tu.evenFrom, grad1: tu.grad1, grad2: tu.grad2 } : zones;
}
function tunedMaterial(stick, tu) {
  const base = stickMaterial({ ...stick, tuning: undefined });
  return {
    ...base,
    capMm: tu.capMm, transferExp: tu.transferExp, plateau: tu.plateau, crushStart: tu.crushStart, crushMax: tu.crushMax,
    clump: tu.clump, pileRange: [tu.pileLo, tu.pileHi], dirStrength: tu.dirStrength, conform: tu.conform,
    abrasion: base.abrasion * tu.abrasionX, leadSoft: base.leadSoft * tu.leadSoftX, dustRate: base.dustRate * tu.dustRateX,
    smear: base.smear * tu.smearX, smearMm: base.smearMm * tu.smearMmX, crushRate: base.crushRate * tu.crushRateX, sheen: base.sheen * tu.sheenX,
    stickShape: [tu.bell, tu.acrossSoft, tu.tipYield, tu.tail],
    zoneGrad: [tu.grad1, tu.grad2],
  };
}

// The colour a dry stick lays (twin of core/media/StickInk.kt; the owner, 2026-11-13: the pencil takes the chosen
// colour). Graphite is grey flakes with one brightness number; a colour goes down as a pigment film in the paint
// planes, in the same grain, and counts as tinted (jb_media_apply.frag u_inkK / u_inkS / u_inkTint). Black is the
// stick's own graphite.
export const STICK_GREY_CHROMA = 0.02;
export const STICK_INK_S_PER_MM = 1.2 / (0.18 * 0.004);
const srgbLinear = c => (c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4);
export function stickInk(rgb, stickFlakeR) {
  const hi = Math.max(...rgb), lo = Math.min(...rgb);
  if (hi - lo < STICK_GREY_CHROMA) return { flakeR: stickFlakeR + (1 - stickFlakeR) * srgbLinear((rgb[0] + rgb[1] + rgb[2]) / 3), k: [0, 0, 0], s: [0, 0, 0], tint: 0 };
  const s = STICK_INK_S_PER_MM;
  const k = rgb.map(c => { const r = Math.min(0.95, Math.max(0.02, srgbLinear(c))); return s * (1 - r) * (1 - r) / (2 * r); });
  return { flakeR: stickFlakeR, k, s: [s, s, s], tint: 1 };
}
export function inked(mat, rgb) { const ink = stickInk(rgb, mat.flakeR); return { ...mat, flakeR: ink.flakeR, ink }; }

// Tuning hook (lab only): numbers set here override the derived material (see main.js ?mat=).
export const MAT_OVERRIDE = {};

// Engine numbers derived from a stick. Everything the shaders need per stroke.
export function stickMaterial(stick) {
  const s = stick.soft, tu = stick.tuning;
  if (tu) return tunedMaterial(stick, tu);
  const capMm = 0.004;                     // deposit volume the tooth holds (mm)
  // Optics: graphite is opaque grey FLAKES covering the paper by area, not a see-through film (a film model
  // went near-black from a trace of graphite: the owner's "100% black dots", 2026-10-06).
  return {
    capMm,
    flakeR: stick.rInf,
    abrasion: 400 * (0.25 + 0.75 * s * s) * (stick.build ?? 1),  // 1/mm²: how readily the stick sheds onto the tooth
    // Graphite shears off a tooth tip steeply with how hard that tip is pressed: a feather touch leaves a
    // thin film (soft grey grain that builds over passes), a firm one a thick one. Work ∝ (δ/T)^n · T.
    transferExp: 2.2,
    // A soft lead gives a little where it meets a tip, so contact spreads gradually over neighbouring
    // heights instead of switching on (× tooth depth): soft, not pin-sharp, grain.
    leadSoft: 0.08 + 0.22 * s,
    plateau: 2.2,                          // depth below the tooth top = (1 − h)^plateau (see jb_dry_dab.frag)
    crushRate: 26 * (1.15 - s),            // hard leads dent and burnish the tooth more
    crushStart: 0.45,                      // × tooth depth
    crushMax: 0.6,
    // Going back over graphite drags it along and softens it into its neighbours: a soft dusting rather
    // than dots (the owner asked for more, 2026-10-07).
    smear: 0.18 + 0.6 * s * s,
    smearMm: 0.15 + 0.3 * s,
    dustRate: (0.0006 + 0.0024 * s) * (stick.build ?? 1),  // dusting: mm of graphite per mm slid at full contact (soft grades shed more)
    clump: 0.35,                           // pressed graphite piles on the tooth's small hills
    // A light touch only dusts (soft, even, low-contrast grey); piling (dark, clumped, contrasty) comes in
    // with pressure. Proko's light strokes are a grey dusting, its firm ones dark grain (2026-10-07).
    pileRange: [0.12, 0.75],
    dirStrength: 0.9,
    conform: 0.8,                          // the sheet bends onto a broad stick: big hills don't decide contact
    sheen: 0.03 + 0.10 * s,
    // 0 = the three zones as they were; 1 = one footprint: a soft point that melts into a soft-edged side
    // (the owner, 2026-10-14: "looks like two brushes overlaid"). See jb_stickSqueeze.
    blend: stick.blend ?? 0,
    stickShape: [SHAPE.bell, SHAPE.acrossSoft, SHAPE.tipYield, SHAPE.tail],
    zoneGrad: [ZONES.grad1, ZONES.grad2],
    ...MAT_OVERRIDE,
  };
}

function smoothstep(a, b, x) { const t = Math.min(1, Math.max(0, (x - a) / (b - a))); return t * t * (3 - 2 * t); }

// The app's response curve (core ResponseSpec / ResponseCurve): a cubic Bezier from (0, 0) to (1, 1) through two handles
// [x1, y1, x2, y2]. A missing curve is the straight line: the pencil as it was.
export const LINEAR_CURVE = [1 / 3, 1 / 3, 2 / 3, 2 / 3];
export function curveEval(h, x) {
  // The straight line is exactly the identity (a solved Bezier is only within 1e-7 of it).
  if (!h || h.length !== 4 || h.every((v, i) => Math.abs(v - LINEAR_CURVE[i]) < 1e-9)) return x;
  const x1 = Math.min(1, Math.max(0, h[0])), y1 = h[1], x2 = Math.min(1, Math.max(0, h[2])), y2 = h[3];
  const bez = (a, b, t) => { const u = 1 - t; return 3 * u * u * t * a + 3 * u * t * t * b + t * t * t; };
  const target = Math.min(1, Math.max(0, x));
  let lo = 0, hi = 1;
  for (let i = 0; i < 24; i++) { const mid = (lo + hi) / 2; if (bez(x1, x2, mid) < target) lo = mid; else hi = mid; }
  return Math.min(1, Math.max(0, bez(y1, y2, (lo + hi) / 2)));
}

// The contact for one pen sample: how hard at the tip (D, mm of squeeze), the zone sizes (mm) and how much
// of the squeeze each zone carries (weights sum to 1), plus the extents of the footprint.
//
// Four shaping curves (the owner, 2026-10-15), each the straight line unless the stick says otherwise:
//   sizeCurve  — pressure → how far the point has grown (upright size);
//   darkCurve  — pressure → how hard it presses into the tooth (upright darkness). A sharp point cuts in and
//                darkens early while it stays small: the two need not rise together;
//   sideCurve  — tilt → how far the side has come down;
//   pointCurve — tilt → how far the hard point has given way. Bent below the line, the point holds on while the
//                side comes in: more overlap, a longer ramp into the tilt.
export function stickContact(stick, tilt, pressure, paper, press = PRESS, zones = ZONES) {
  const P = Math.max(0, Math.min(1, pressure));
  if (P <= 0) return null;
  const tu = stick.tuning;
  if (tu) { press = pressFor(stick, press); zones = zonesFor(stick, zones); }
  const curve = k => stick[k] ?? (tu && tu[k]);
  const t = Math.max(0, Math.min(1, tilt / (Math.PI / 2)));
  const ts = curveEval(curve('sideCurve'), t), tp = curveEval(curve('pointCurve'), t);
  // The zones at a tilt: how far each side is down, and the near-flat evening (light and flat: no hard tip edge,
  // "if it is an even pressure or the tilt is close to flat, then you won't have the hard edge at the tip").
  const zonesAt = u => {
    const a = smoothstep(zones.side1From, zones.side1Full, u), b = smoothstep(zones.side2From, zones.side2Full, u);
    const ev = smoothstep(zones.evenFrom, 1.0, u) * (1 - 0.6 * P);
    return { s1: a, s2: b, even: ev, w0: 1 - 0.8 * ev, w1: 0.9 * a * (1 - 0.35 * b), w2: 0.8 * b };
  };
  const side = zonesAt(ts), pt = ts === tp ? side : zonesAt(tp);
  const { s1, s2, even } = side;
  const R0 = stick.tipR + (stick.tipMax - stick.tipR) * Math.pow(curveEval(curve('sizeCurve'), P), 0.8);
  const L1 = R0 + (stick.side1 - R0) * s1;
  const L2 = L1 + (stick.side2 - L1) * s2;
  // The point's share comes from the point's tilt, the side's split of the rest from the side's: with both curves
  // straight this is exactly w / Σw. A point cannot give way where no side is down to take the pressure.
  const share0 = pt.w0 / (pt.w0 + pt.w1 + pt.w2), sideSum = side.w1 + side.w2;
  let w0 = 1, w1 = 0, w2 = 0;
  if (sideSum > 1e-9) { w0 = share0; w1 = (1 - share0) * side.w1 / sideSum; w2 = (1 - share0) * side.w2 / sideSum; }
  else if (side.w0 > 0) w0 = 1;
  const D = paper.toothMm * press.depth * Math.pow(curveEval(curve('darkCurve'), P), press.gamma) / (1 + press.sideEase * (0.4 * s1 + s2));
  const sideOn = w1 + w2 > 0.005;
  // A blended point is a soft bell that reaches a little past R0: the footprint grows to hold it.
  const blend = stick.blend ?? 0, reach = R0 * (1 + (tu ? tu.bellReach : SHAPE.bellReach) * blend);
  return {
    D, R0, L1, L2, H: sideOn ? stick.face : R0, w0, w1, w2, even, blend,
    xMin: -reach, xMax: sideOn ? Math.max(reach, w2 > 0.005 ? L2 : L1) : reach, yMax: sideOn ? Math.max(reach, stick.face) : reach,
  };
}

// Twin of jb_stickSqueeze (for tests and tools): the squeeze (mm) at a stick-frame point (x toward the
// barrel, y across).
export function stickSqueeze(x, y, c, zones = ZONES, shape = SHAPE) {
  const b = c.blend ?? 0, R2 = c.R0 * c.R0;
  // Blended, the point's darkness runs on toward the barrel and fades into the side (a tail TAIL·R0 long) instead of
  // stopping at the rim: one continuous gradient from the dark edge into the shading (the owner, 2026-10-14, linen).
  const sideDown = Math.min(1, (c.w1 + c.w2) * 2);
  const along = x < 0 ? Math.exp(-shape.bell * x * x / R2) : mix(Math.exp(-shape.bell * x * x / R2), Math.exp(-x / (shape.tail * c.R0)), sideDown);
  const point = mix(Math.max(0, 1 - (x * x + y * y) / R2), Math.exp(-shape.bell * y * y / R2) * along, b);
  const front = x < 0 ? mix(Math.max(0, 1 - (x * x) / R2), Math.exp(-shape.bell * x * x / R2), b) : 1;
  const ramp = (L, g, ev) => {
    if (x < 0) return 1;
    const u = x / Math.max(L, 1e-3);
    if (u >= 1) return 0;
    return (1 - ev) * Math.pow(1 - u, g) + ev * (1 - smoothstep(0.45, 1, u));
  };
  const across = L => {
    const Hw = c.R0 + (c.H - c.R0) * smoothstep(0, 0.3 * L, Math.max(x, 0));
    const e = Math.max(0, 1 - (y * y) / (Hw * Hw));
    return mix(Math.sqrt(e), Math.pow(e, shape.acrossSoft), b);
  };
  const g2 = zones.grad2 + (0.55 - zones.grad2) * c.even;
  const side = (c.w1 * ramp(c.L1, zones.grad1, 0) * across(c.L1) + c.w2 * ramp(c.L2, g2, c.even) * across(c.L2)) * front;
  // Blended, the point stops sitting on top of the side as a second mark: where the side is down it takes the
  // point's share, so the tip edge is the dark end of one gradient.
  const pointShare = c.w0 * (1 - shape.tipYield * b * sideDown);
  return c.D * (pointShare * point + side);
}

// The blended footprint (stick.blend = 1): the point is a bell exp(−bell·r²/R0²) reaching bellReach·R0 past R0,
// the side's edge falls as (1 − y²/H²)^acrossSoft, and where the side is down the point yields tipYield of its
// share and runs on as a tail tail·R0 long toward the barrel. Mutable (the pencil tuner moves them live); the
// shader reads them as u_stickShape through stickMaterial, the app from core Stick.kt's STICK_* defaults.
export const SHAPE = { bell: 2.2, bellReach: 0.6, acrossSoft: 1.6, tipYield: 0.5, tail: 2.5 };
function mix(a, b, t) { return a + (b - a) * t; }

export function makePsiTable(paper) {
  if (paper.psi) return paper.psi;
  const phi = paper.phi;   // only for meanU; rebuild from the histogram-free route: sample Φ' numerically
  const N = 256, t = new Float64Array(N + 1);
  // d/da Φ(a) = P(u < a) = CDF of u. Recover the CDF from Φ by finite differences, then integrate.
  const cdf = new Float64Array(N + 1);
  for (let i = 0; i <= N; i++) {
    const a0 = Math.max(0, i - 0.5) / N, a1 = Math.min(N, i + 0.5) / N;
    cdf[i] = Math.min(1, Math.max(0, (phiLin(phi, a1) - phiLin(phi, a0)) / Math.max(a1 - a0, 1e-9)));
  }
  for (let i = 0; i <= N; i++) {
    const a = i / N;
    let e = 0;
    // E[(a-u)^1.5 ; u<a] = ∫_0^a 1.5 (a-v)^0.5 CDF(v) dv
    const steps = Math.max(1, i);
    for (let k = 0; k < steps; k++) {
      const v = (k + 0.5) / steps * a;
      e += 1.5 * Math.sqrt(a - v) * cdf[Math.min(N, Math.round(v * N))] * (a / steps);
    }
    t[i] = e;
  }
  paper.psi = t;
  return t;
}
function phiLin(table, a) {
  const N = table.length - 1;
  if (a <= 0) return 0;
  if (a >= 1) return table[N] + (a - 1);
  const f = a * N, i = Math.floor(f), w = f - i;
  return table[i] * (1 - w) + table[i + 1] * w;
}
function psiAt(t, a) {
  const N = t.length - 1;
  if (a <= 0) return 0;
  if (a >= 1) { // beyond the deepest pit every point is in contact: (a-u)^1.5 ≈ grows like a^1.5
    return t[N] * Math.pow(a, 1.5);
  }
  const f = a * N, i = Math.floor(f), w = f - i;
  return t[i] * (1 - w) + t[i + 1] * w;
}

export const PRESS = {
  depth: 1.9,           // squeeze at the tip at full pressure, in tooth depths (fills the grain)
  gamma: 1.5,           // pressure curve: a long, gentle light end (owner: "slowly build up value")
  sideEase: 0.45,       // the same hand force spread along the side squeezes less: tip depth / (1 + this·side)
  toothStiffness: 9,    // tooth vs pad stiffness: higher = the tooth resists, so light strokes stay grainy
  padSoft: 1,           // how soft the pad under the sheet is (× paper compliance)
  lutMaxMm: 2.0,        // deepest squeeze tabulated
};

// ---- Two-layer paper: a stiff, rough tooth on a soft pad (springs in series) ----
// c = how far the stick has pushed the paper down at a point (mm below the undeformed tooth tops).
// The tooth takes c_t of it and the pad the rest; both carry the same pressure:
//   pad:   p = (c − c_t) / compliance          (a Winkler foundation: the sheet over its backing)
//   tooth: p = k · T · Ψ(c_t / T)               (Hertzian asperities; Ψ from the paper's own heights)
// A feather touch only squeezes the tooth tips. Firm pressure flattens the tooth and sinks the pad, so the
// sheet wraps the stick and the mark widens (the owner's "pillowy paper"). Along a tilted lead c falls
// from the tip to zero: a hard edge at the tip and a grainy fade along the side, with no special case.
export const LUT_N = 255;
export function contactLut(paper, press = PRESS) {
  const key = press.toothStiffness + ':' + press.lutMaxMm + ':' + paper.compliance + ':' + press.padSoft;
  if (paper.lut && paper.lutKey === key) return paper.lut;
  const T = paper.toothMm, psi = makePsiTable(paper);
  const kPad = 1 / Math.max(0.05, paper.compliance * press.padSoft);
  const a = new Float32Array(LUT_N + 1), p = new Float64Array(LUT_N + 1);
  // Square-root spacing: entry i is at c = (i/N)² · max, so light contacts (thousandths of a mm) get as
  // many steps as heavy ones; a uniform table put a whole light side stroke inside one or two steps.
  for (let i = 0; i <= LUT_N; i++) {
    const c = (i / LUT_N) * (i / LUT_N) * press.lutMaxMm;
    let lo = 0, hi = c;                       // pad pressure falls, tooth pressure rises with c_t
    for (let k = 0; k < 40; k++) {
      const ct = 0.5 * (lo + hi);
      if (kPad * (c - ct) > press.toothStiffness * T * psiAt(psi, ct / T)) lo = ct; else hi = ct;
    }
    const ct = 0.5 * (lo + hi);
    a[i] = ct / T;
    p[i] = kPad * (c - ct);
  }
  paper.lut = { a, p, maxMm: press.lutMaxMm };
  paper.lutKey = key;
  return paper.lut;
}
function lutAt(arr, maxMm, c) {
  if (c <= 0) return 0;
  const f = Math.min(LUT_N, Math.sqrt(c / maxMm) * LUT_N), i = Math.min(LUT_N - 1, Math.floor(f)), w = f - i;
  return arr[i] * (1 - w) + arr[i + 1] * w;
}

// One stroke of a dry stick. Samples in → instanced dabs out (20 floats each, see jb_dry_dab.vert).
/** Twin of core DryThin.kt (MED-e): a wide pencil's marks waiting for one frame, the middle ones laid together. ?drythin=0: all. */
export const DRY_THIN = { share: Number((globalThis.location && new URLSearchParams(location.search).get('drythin')) ?? 0.04), ends: 8 };
function thinMarks(p, pxPerMm) {
  const { share, ends } = DRY_THIN;
  if (!(share > 0) || p.length <= 2 * ends + 1) return p;
  const wide = p.reduce((w, d) => Math.min(w, Math.min(d[5] - d[4], 2 * d[6]) * pxPerMm), Infinity), together = Math.floor(share * wide / 2.5);
  if (together < 2) return p;
  const out = [];
  for (let i = 0; i < p.length;) {
    const k = i < ends || i >= p.length - ends ? 1 : Math.min(together, p.length - ends - i), d = p[i + (k >> 1)].slice();
    d[15] = 0;
    for (let j = i; j < i + k; j++) d[15] += p[j][15];
    out.push(d);
    i += k;
  }
  return out;
}

export class DryStroke {
  constructor(stick, paper, pxPerMm, press = PRESS) {
    this.stick = stick;
    this.paper = paper;
    this.pxPerMm = pxPerMm;
    this.press = pressFor(stick, press);
    press = this.press;
    this.mat = stickMaterial(stick);
    contactLut(paper, press);
    this.last = null;
    this.pending = [];
    this.dirty = null;
    this.travel = [1, 0];
    this.carry = 0;           // distance (px) since the last dab
  }

  solve(s) {
    return { s, c: stickContact(this.stick, s.tilt, s.p, this.paper, this.press), lean: [Math.cos(s.az), Math.sin(s.az)] };
  }

  add(sample) {
    const cur = this.solve(sample);
    const prev = this.last;
    this.last = cur;
    if (!prev) return;
    const dx = cur.s.x - prev.s.x, dy = cur.s.y - prev.s.y;
    const len = Math.hypot(dx, dy);
    if (len > 1e-6) {
      const k = 0.35;   // light low-pass on the travel direction (pointer jitter)
      const tx = this.travel[0] * (1 - k) + dx / len * k, ty = this.travel[1] * (1 - k) + dy / len * k;
      const tl = Math.hypot(tx, ty) || 1;
      this.travel = [tx / tl, ty / tl];
    }
    if (!prev.c && !cur.c) return;
    // Spacing: a fraction of the narrowest contact so the slide integral is smooth.
    const width = c => (c ? Math.max(0.05, Math.min(c.xMax - c.xMin, 2 * c.yMax)) : 0.05);
    const spacingPx = Math.min(2.5, Math.max(0.35, 0.18 * Math.min(width(prev.c), width(cur.c)) * this.pxPerMm));
    const dwellMm = Math.max(0, (cur.s.t - prev.s.t)) * 0.00012;   // a held pencil still leaves a trace
    let pos = spacingPx - this.carry;
    if (len < 1e-6) {
      this.emit(cur, cur, 1, dwellMm);
      return;
    }
    while (pos <= len) {
      const w = pos / len;
      this.emit(prev, cur, w, spacingPx / this.pxPerMm + dwellMm * spacingPx / len);
      pos += spacingPx;
    }
    this.carry = len - (pos - spacingPx);
  }

  emit(a, b, w, slideMm) {
    const ca = a.c, cb = b.c;
    if (!ca && !cb) return;
    const L = (x, y) => x + (y - x) * w;
    const some = ca || cb;
    const zero = { D: 0, R0: some.R0, L1: some.L1, L2: some.L2, H: some.H, w0: 1, w1: 0, w2: 0, even: 0, xMin: 0, xMax: 0, yMax: 0 };
    const A = ca || zero, B = cb || zero;
    const pick = k => L(A[k], B[k]);
    let lx = L(a.lean[0], b.lean[0]), ly = L(a.lean[1], b.lean[1]);
    const ll = Math.hypot(lx, ly) || 1; lx /= ll; ly /= ll;
    const cx = L(a.s.x, b.s.x), cy = L(a.s.y, b.s.y);
    const inst = [
      cx, cy, lx, ly,
      Math.min(A.xMin, B.xMin), Math.max(A.xMax, B.xMax), Math.max(A.yMax, B.yMax), pick('D'),
      pick('R0'), pick('L1'), pick('L2'), pick('H'),
      pick('w0'), pick('w1'), pick('w2'), slideMm,
      this.travel[0], this.travel[1], pick('even'), L(a.s.p, b.s.p),
    ];
    this.pending.push(inst);
    const r = Math.max(Math.abs(inst[4]), Math.abs(inst[5]), inst[6]) + 0.06;
    const rp = r * this.pxPerMm + 2;
    const box = [cx - rp, cy - rp, cx + rp, cy + rp];
    this.dirty = this.dirty ? [Math.min(this.dirty[0], box[0]), Math.min(this.dirty[1], box[1]),
      Math.max(this.dirty[2], box[2]), Math.max(this.dirty[3], box[3])] : box;
  }

  take() {
    const marks = thinMarks(this.pending, this.pxPerMm);
    const out = { dabs: new Float32Array(marks.flat()), count: marks.length, dirty: this.dirty, travel: this.travel };
    this.pending = [];
    this.dirty = null;
    return out;
  }
}
