// paste.js — paste media (oil, acrylic, palette knife): brushes, opaque paint, and the stroke → step
// builder. The paint exchange runs on the GPU (jb_paste_dab.frag on the canvas, jb_paste_brush.frag on
// the brush's 32×8 cells), from the same rules on both sides.

export const PASTE_LANES = 32;
export const PASTE_DEPTH = 8;

// shape: 0 round, 1 flat, 2 knife. Lengths in mm. thick = layer a full brush leaves. loadLen = how far a
// full load lays a full layer before the brush starts to run dry. wick = paint creep between cells per step.
export const PASTE_BRUSHES = {
  // The all-rounder (owner, 2026-10-06): one round that goes from a hairline tip to a full belly on pressure
  // and tilt, like the pencil; thin paint for detail, thick for impasto.
  'All-round': { shape: 0, allround: true, tipHalfMm: 0.08, widthMm: 6, lenMm: 8, thickMm: 0.45, thinMm: 0.04, scrape: 0.4, hairDepth: 0.2, ridge: 0.25, rate: 2.4, mix: 0.12, swap: 0.5, loadLenMm: 160, wick: 0.003, bow: 0.35, lump: 0.08, rigid: 0, fingers: 0, rag: 0.35, vary: 1, pull: 0.7, heap: 1 },
  'Oil flat': { shape: 1, widthMm: 7, lenMm: 6, thickMm: 0.6, scrape: 0.5, hairDepth: 0.4, ridge: 0.5, rate: 2.5, mix: 0.12, swap: 0.7, loadLenMm: 140, wick: 0.003, bow: 0.6, lump: 0.2, rigid: 0, fingers: 1, vary: 1, pull: 0.7, heap: 1 },
  'Oil round': { shape: 0, widthMm: 4.5, lenMm: 7, thickMm: 0.5, scrape: 0.5, hairDepth: 0.35, ridge: 0.35, rate: 2.2, mix: 0.12, swap: 0.6, loadLenMm: 120, wick: 0.003, bow: 0.5, lump: 0.12, rigid: 0, fingers: 0.4, vary: 1, pull: 0.7, heap: 1 },
  // A fan: hair tips on an arc, spread apart; it feathers and blends rather than lays paint.
  'Fan blender': { shape: 1, widthMm: 14, lenMm: 2.5, thickMm: 0.1, scrape: 0.3, hairDepth: 0.95, ridge: 0.0, rate: 1.2, mix: 0.45, swap: 0.3, loadLenMm: 60, wick: 0.002, bow: 0.1, lump: 0.0, rigid: 0, fingers: 0.5, arc: 0.55, sparse: 0.6, vary: 1 },
  // The trowel knife of v6/v7, back by the owner's request (2026-10-07: "the old one had excellent texture" and
  // was easier to control). It follows the stroke, skates over the dips (fillDips 0) and keeps its own geometry.
  'Palette knife 1': { shape: 2, trowel: true, widthMm: 9, lenMm: 13, thickMm: 1.1, scrape: 0.99, hairDepth: 0.0, ridge: 1.0, rate: 4.0, mix: 0.2, swap: 0.5, loadLenMm: 70, wick: 0.0, bow: 0.9, lump: 0.25, rigid: 1, fillDips: 1 },
  // Rigid blades, held like the pen: the edge lies along the pen's lean. Pressure lowers the blade (light
  // shaves the peaks, full reaches the canvas); tilt lays more of the edge down (upright = the point).
  'Palette knife 2': { shape: 2, blade: 1, orient: 'pen', press: 'load', face: 'edge', edgeHalfMm: 0.6, edgeMinMm: 3, acrossMaxMm: 16, riseMaxMm: 0.9, bladeLenMm: 22, bladeHalfMm: 4.5, bladeHmax: 0.9, bead: 0.35, bladeCap: 20, thickMm: 1.1, rate: 4.0, loadLenMm: 70, mix: 0.2, swap: 0, scrape: 0, hairDepth: 0, ridge: 0, wick: 0, bow: 0, lump: 0.25, rigid: 1, soft: 1 },
  // Knife 3 (owner, 2026-11-11): held like a real knife (hand): tilt picks tip / edge / face, pressure is bearing,
  // pushed point first it scrapes. The app's PasteBrushes entry, number for number.
  'Palette knife 3': { shape: 2, blade: 1, hand: 1, orient: 'pen', press: 'load', face: 'edge', edgeHalfMm: 0.4, edgeMinMm: 1.5, acrossMaxMm: 16, riseMaxMm: 0.9, bladeLenMm: 24, bladeHalfMm: 6, bladeHmax: 0.9, bead: 0.35, bladeCap: 20,
    thickMm: 1.1, rate: 4.0, loadLenMm: 70, mix: 0.2, swap: 0, scrape: 0, hairDepth: 0, ridge: 0, wick: 0, bow: 0, lump: 0.25, rigid: 1, soft: 1, rollLump: 0.8 },
  // An empty knife with a thin edge (owner, 2026-10-07: "the scraper is just an empty knife"): the same edge rules
  // as Palette knife 2, but it scrapes paint OFF, and pressure is how deep.
  'Scraper': { shape: 3, blade: 1, orient: 'pen', press: 'depth', edgeMinMm: 2, acrossMaxMm: 10, riseMaxMm: 0.6, bladeLenMm: 14, bladeHalfMm: 0.35, bladeHmax: 0.6, bead: 0.5, bladeCap: 3, film: 0.002, thickMm: 0, rate: 5.0, loadLenMm: 40, mix: 0, swap: 0, scrape: 0, hairDepth: 0, ridge: 0, wick: 0, bow: 0, lump: 0, rigid: 1, clean: true, soft: 1 },
  // The curated set (brush lane, 2026-11-13): hair brushes made from the existing knobs only (app: PasteBrushes).
  // A heavily loaded flat: thick ridged paint that stands up and covers what is under it.
  'Impasto flat': { shape: 1, widthMm: 8, lenMm: 6, thickMm: 1.1, scrape: 0.25, hairDepth: 0.35, ridge: 0.9, rate: 3.2, mix: 0.06, swap: 0.3, loadLenMm: 220, wick: 0.003, bow: 0.7, lump: 0.45, rigid: 0, fingers: 0.6, force: 0.7, vary: 1, cover: 1, pull: 0.7, heap: 1 },
  // The rounded flat: soft-cornered strokes between a round and a flat, for petals, faces and blending edges.
  'Filbert': { shape: 0, widthMm: 7, lenMm: 5, thickMm: 0.5, scrape: 0.5, hairDepth: 0.4, ridge: 0.3, rate: 2.3, mix: 0.16, swap: 0.6, loadLenMm: 130, wick: 0.003, bow: 0.75, lump: 0.1, rigid: 0, fingers: 0.5, force: 0.5, vary: 1, pull: 0.7, heap: 1 },
  // A long thin round with fluid paint: stems, whiskers, highlights and signatures over wet paint.
  'Oil liner': { shape: 0, allround: true, tipHalfMm: 0.05, widthMm: 1.6, lenMm: 11, thickMm: 0.22, thinMm: 0.05, scrape: 0.2, hairDepth: 0.15, ridge: 0.15, rate: 2.6, mix: 0.05, swap: 0.25, loadLenMm: 300, wick: 0.003, bow: 0.2, lump: 0, rigid: 0, fingers: 0, rag: 0.2, vary: 0, cover: 0.8, pull: 0.7, heap: 1 },
  // The owner's wish list (P033, 12-09). A worn stiff flat with little paint: broken, scumbled strokes.
  'Old oil': { shape: 1, widthMm: 6, lenMm: 4, thickMm: 0.35, scrape: 0.7, hairDepth: 0.7, ridge: 0.4, rate: 1.6, mix: 0.1, swap: 0.4, loadLenMm: 70, wick: 0.002, bow: 0.4, lump: 0.3, rigid: 0, fingers: 1, sparse: 0.35, force: 0.7, vary: 1, pull: 0.5, heap: 1 },
  // A palette roller: a broad stiff band that rolls paint onto the paper's tops and skips its dips.
  'Palette roller': { shape: 1, widthMm: 16, lenMm: 3, thickMm: 0.6, scrape: 0.9, hairDepth: 0, ridge: 0.6, rate: 3, mix: 0.15, swap: 0.4, loadLenMm: 120, wick: 0, bow: 0, lump: 0.35, rigid: 1, fingers: 0 },
  // Long soft wet bristles that pick up and drag the wet paint under them.
  'Wet bristles': { shape: 0, widthMm: 6, lenMm: 9, thickMm: 0.4, scrape: 0.3, hairDepth: 0.5, ridge: 0.2, rate: 2, mix: 0.4, swap: 0.7, loadLenMm: 150, wick: 0.004, bow: 0.5, lump: 0.05, rigid: 0, fingers: 0.8, force: 0.5, vary: 1, pull: 0.9, heap: 1 },
  // Wish list batch 3 (P033, 12-10).
  // A heavily loaded thick paint (Krita's thickpaint): it covers, stands up and drags the colour under it along (P034).
  'Thick paint': { shape: 1, widthMm: 7, lenMm: 6, thickMm: 1, scrape: 0.3, hairDepth: 0.4, ridge: 0.7, rate: 2.8, mix: 0.3, swap: 0.6, loadLenMm: 200, wick: 0.003, bow: 0.6, lump: 0.35, rigid: 0, fingers: 0.6, force: 0.6, vary: 1, cover: 0.5, pull: 0.8, heap: 1 },
  // Thick, stiff, nearly dry paint (Krita's thick-dry): broken ridged strokes that skip over the paper's dips.
  'Thick dry': { shape: 1, widthMm: 7, lenMm: 4, thickMm: 0.8, scrape: 0.6, hairDepth: 0.6, ridge: 0.8, rate: 1.2, mix: 0.05, swap: 0.2, loadLenMm: 60, wick: 0, bow: 0.5, lump: 0.5, rigid: 0, fingers: 1, sparse: 0.5, force: 0.8, vary: 1, pull: 0.2, heap: 1 },
  // Wet bristles with splayed, uneven hairs: it blends the wet paint under it and leaves a rough edge.
  'Wet bristles rough': { shape: 0, widthMm: 7, lenMm: 8, thickMm: 0.45, scrape: 0.5, hairDepth: 0.7, ridge: 0.35, rate: 2, mix: 0.35, swap: 0.6, loadLenMm: 120, wick: 0.003, bow: 0.4, lump: 0.2, rigid: 0, fingers: 1, sparse: 0.3, force: 0.7, vary: 1, pull: 0.8, heap: 1 },
  // Lots of fluid paint on soft hair (Krita's wet paint plus): long smooth strokes that melt into the wet paint around them.
  'Wet paint plus': { shape: 0, widthMm: 8, lenMm: 10, thickMm: 0.6, scrape: 0.2, hairDepth: 0.3, ridge: 0.25, rate: 2.4, mix: 0.5, swap: 0.8, loadLenMm: 250, wick: 0.005, bow: 0.6, lump: 0.05, rigid: 0, fingers: 0.6, force: 0.5, vary: 0.6, cover: 0.4, pull: 1, heap: 1 },
  // A stiff lumpy daub (Krita's rock): craggy, ragged patches of paint for stone, bark and rough ground.
  'Rock': { shape: 1, widthMm: 9, lenMm: 3, thickMm: 0.9, scrape: 0.8, hairDepth: 0.2, ridge: 1, rate: 2, mix: 0.1, swap: 0.3, loadLenMm: 90, wick: 0, bow: 0.2, lump: 0.8, rigid: 0.6, fingers: 0.3, rag: 0.6, sparse: 0.25, force: 0.8, vary: 1, heap: 1 },
  // Short loaded dabs that run out quickly (Krita's texture impressionism): broken touches of colour side by side.
  'Impressionism': { shape: 1, widthMm: 5, lenMm: 4, thickMm: 0.7, scrape: 0.4, hairDepth: 0.5, ridge: 0.6, rate: 2.5, mix: 0.12, swap: 0.4, loadLenMm: 40, wick: 0.002, bow: 0.6, lump: 0.3, rigid: 0, fingers: 0.7, force: 0.6, vary: 1, cover: 0.8, pull: 0.4, heap: 1 },
};

// Opaque paint: the colour it covers with when thick. Strong scattering; K from the KM masstone.
export function opaquePaint(rgb) {
  const lin = rgb.map(c => (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4)));
  const S = 30;                                      // per mm: 0.1 mm of paint already hides most of what is under it
  // Real paints never reflect under ~6% in any channel; lower makes tinting strength absurd.
  const K = lin.map(r => { r = Math.min(0.95, Math.max(0.06, r)); return S * (1 - r) * (1 - r) / (2 * r); });
  return { K, S };
}

// Thick paint heaped ahead and squeezed at the flanks (OIL-KNIFE ledger E2; jb_paste_dab.frag u_heap): hair brushes whose
// hairs are long enough to pull (PasteBrush.heapNow), never a blade, the trowel or the Fan blender.
export const PULL_MIN_LEN_MM = 4;
export function heapNow(brush) { return brush.blade || brush.trowel || (brush.lenMm ?? 0) < PULL_MIN_LEN_MM ? 0 : (brush.heap ?? 0); }
// Which steps draw the heap (PasteHeap.kt): one in PASTE_HEAP.every, standing for the steps since the last
// (step.heapSteps, step.heapSlideMm), sooner once those slid PASTE_HEAP.maxAheadMm, and every step while the pen eases off
// (lift >= liftEveryStep). Every other step draws the dab without it.
export const PASTE_HEAP = { every: 5, maxAheadMm: 2.0, sideReach: 0.15, liftEveryStep: 0.2 };
export function heapCadence() {
  let steps = 0, slide = 0;
  return (slideMm, lift = 0) => {
    steps++; slide += slideMm;
    if (steps < Math.max(1, PASTE_HEAP.every) && slide < PASTE_HEAP.maxAheadMm && lift < PASTE_HEAP.liftEveryStep) return null;
    const out = { heapSteps: steps, heapSlideMm: slide };
    steps = 0; slide = 0;
    return out;
  };
}
// PasteFootprint.heaps / heapAheadMm / heapSideMm: how far past its outline (mm) a heap step pushes paint, ahead (as far as
// its steps slid) and at the sides (PasteHeap.sideMm), plus two layer pixels (the pushes are whole pixels). 0 on other steps.
export function heaps(st, brush) { return heapNow(brush) > 0 && (st.heapSteps ?? 0) > 0; }
export function heapSideMm(st) { return Math.max(st.slideMm, PASTE_HEAP.sideReach * st.halfW); }
export function heapReachMm(st, brush, pxMm) { return heaps(st, brush) ? Math.max(st.heapSlideMm, heapSideMm(st)) + 2 * pxMm : 0; }

export function cellCap(brush) {
  if (brush.blade) return brush.bladeCap;
  return brush.thickMm * brush.rate * brush.loadLenMm / brush.lenMm;
}

// The share of a full cell the loading tray puts in depth row j: the belly a little fuller than the tip; with `carry`
// (jb_paste.glsl jb_pasteProf) the hairs hold 0.06 and the belly near the ferrule most of the load, which then feeds them.
export function pasteRowShare(j, carry = 0) {
  const base = 0.8 + 0.4 * j / (PASTE_DEPTH - 1);
  if (!carry) return base;
  const d = (j + 0.5) / PASTE_DEPTH, t = Math.min(1, Math.max(0, (d - 0.7) / 0.3));
  return base + ((0.06 + 5.6 * t * t * (3 - 2 * t)) - base) * carry;
}

// Blade angle to the paper from the pen's tilt fraction t (same S-curve idea as the pencil): near upright
// only the point reaches the paint; the edge lies down over the last part of the tilt range.
// How a blade's edge lies, tapped through on the canvas bar (owner, 2026-10-07):
//   pen     along the pen's lean, whatever the stroke does (v8/v9.1); tilt lays the edge down from the point
//   across  a squeegee: across the stroke, turning with it, centred on the pen; lean widens it
//   along   along the stroke, trailing the pen point: a groove that follows the line
export const EDGE_MODES = ['pen', 'across', 'along'];
export const EDGE_LABELS = { pen: 'pen angle', across: 'across stroke', along: 'along stroke' };
// What pressure means for a loaded blade (owner, 2026-10-07: "is pressure talking about loading, or is pressure
// talking about scraping?"): load = the harder you press, the more paint comes off (light skims and scrapes
// through, firm leaves a blob); depth = the harder you press, the deeper it digs (v8/v9). The scraper is depth.
export const PRESS_MODES = ['load', 'depth'];
// What part of a loaded knife touches: its edge (a knife: a gouge along the edge, a band across it) or its flat
// face (a trowel underside: wide in every direction; the blob the owner liked in v9). The scraper is an edge.
export const FACE_MODES = ['edge', 'flat'];

export function bladeTan(t) { return Math.tan(75 * Math.PI / 180 * Math.pow(1 - Math.min(1, Math.max(0, t)), 3)); }

export class PasteStroke {
  // layerScale: layer px per doc px of the layer this stroke paints into (a zoomed vector view is > 1);
  // steps stay finer than one LAYER pixel's worth of paint so no step shows as an edge at any zoom.
  constructor(brush, pxPerMm, layerScale = 1, opts = {}) {
    this.brush = brush;
    this.edge = opts.edge || brush.orient || 'pen';
    this.press = brush.clean ? 'depth' : (opts.press || brush.press || 'load');
    this.face = brush.edgeHalfMm ? (opts.face || brush.face || 'edge') : 'flat';
    this.body = opts.body ?? 1;              // thinned paint lays a thinner body (THINNER in wet.js)
    this.half = this.face === 'edge' && brush.edgeHalfMm ? brush.edgeHalfMm : brush.bladeHalfMm;
    this.pxPerMm = pxPerMm;
    this.layerScale = layerScale;
    this.steps = [];
    this.last = null;
    this.dir = null;
    this.carry = 0;
    this.travelled = 0;       // mm since touchdown: the hairs can only trail over the path already drawn
    this.lastStepT = null;
    this.peak = 0;            // the pressure the brush was last pressed to (relaxing over ~12 mm): lifting off is easing below it
    this.heap = heapNow(brush) > 0 ? heapCadence() : null;   // which steps draw the heap (PASTE_HEAP)
  }

  add(s) {
    const prev = this.last;
    this.last = s;
    const b = this.brush;
    if (!prev) { this.lastStepT = s.t ?? 0; return; }
    const dx = s.x - prev.x, dy = s.y - prev.y, len = Math.hypot(dx, dy);
    if (b.trowel) {
      // The trowel knife steers as it did in v6/v7: it turns with each report and only lays paint as it moves.
      if (len < 1e-6) return;
      const t = [dx / len, dy / len];
      this.dir = this.dir ? norm2([this.dir[0] * 0.6 + t[0] * 0.4, this.dir[1] * 0.6 + t[1] * 0.4]) : t;
    } else if (len > 1e-6) {
      // The hairs swing round to follow the drag over about a millimetre and a half of travel, not per pen
      // report: a dab with a little jitter no longer spins the footprint into several straight lines.
      const t = [dx / len, dy / len];
      const k = this.dir ? 1 - Math.exp(-(len / this.pxPerMm) / 1.5) : 1;
      this.dir = this.dir ? norm2([this.dir[0] * (1 - k) + t[0] * k, this.dir[1] * (1 - k) + t[1] * k]) : t;
    }
    // Small hops: a paste brush is a continuous sweep, so no step may show as an edge. A thin blade edge
    // crossing its own width needs hops finer than that width (else it leaves a zip of ribs).
    // ?hop=N (test sheets): hair brushes hop N times as far, as the app does in a burst (PasteSpacing.behind stretches a
    // hop to 12 % of the brush's width when a frame's steps pile up); 1 here, so the golden numbers are the shipped hops.
    const stepMm = b.blade ? Math.min(0.3, 0.6 * this.half * 0.35) : 0.3 * (globalThis.__PASTE_HOP || 1);
    const stepPx = Math.max(1 / this.layerScale, stepMm * this.pxPerMm / this.layerScale);
    const interp = w => ({ x: prev.x + dx * w, y: prev.y + dy * w, p: prev.p + (s.p - prev.p) * w, tilt: prev.tilt + (s.tilt - prev.tilt) * w,
      az: (prev.az ?? 0) + angleDelta(prev.az ?? 0, s.az ?? 0) * w, t: (prev.t ?? 0) + ((s.t ?? 0) - (prev.t ?? 0)) * w });
    let pos = stepPx - this.carry;
    let stepped = false;
    while (pos <= len) {
      const w = pos / len;
      this.travelled += stepPx / this.pxPerMm;
      this.push(interp(w), stepPx / this.pxPerMm);
      stepped = true;
      pos += stepPx;
    }
    this.carry = len - (pos - stepPx);
    // A brush held still (a dab, or the start of a stroke) keeps laying paint where it is.
    const now = s.t ?? 0;
    if (!stepped && !b.trowel && now - this.lastStepT >= 16) {
      this.push({ ...s }, 0.04 * Math.min(4, (now - this.lastStepT) / 16));
    }
    if (stepped || now - this.lastStepT >= 16) this.lastStepT = now;
  }

  push(s, slideMm) {
    const b = this.brush;
    const P = Math.max(0, Math.min(1, s.p));
    const tiltFrac = Math.min(1, s.tilt / (60 * Math.PI / 180));
    // Before the brush has moved it has no direction: lean it along the pen's lean until the drag takes over.
    const lean = [-Math.cos(s.az ?? 0), -Math.sin(s.az ?? 0)];
    const dir = this.dir || lean;
    const lDir = [-dir[0], -dir[1]];          // the tips trail the handle
    const wDir = [-lDir[1], lDir[0]];
    const tr = this.travelled;
    // The stroke's ends (jb_paste.glsl u_ends): landing = the first stretch of travel, about the brush's width; lift = how
    // far the pen has eased off the press it last held (a 10 % wobble is nothing, half the pressure is half lifted).
    this.peak = Math.max(P, P + (this.peak - P) * Math.exp(-slideMm / 12));
    const lift = smooth(0.03, 0.95, 1 - P / Math.max(this.peak, 1e-3));
    const land = 1 - smooth(0, 0.6 * (b.widthMm || 1), tr);
    if (b.trowel) {
      // v6/v7 trowel geometry: width barely changes with pressure, length grows with it; tilt does nothing.
      const halfW = b.widthMm / 2 * (0.9 + 0.1 * P), len = b.lenMm * (0.6 + 0.4 * P);
      this.steps.push({ x: s.x, y: s.y, wDir, lDir, halfW, len, lenMax: b.lenMm * 1.4, pressure: P, slideMm, fingers: 0, lift, land });
      return;
    }
    if (b.blade) {
      // All linear (owner, 2026-10-07: the curves felt like jumps; the app dials them in).
      //   tilt t (0 upright … 1 laid flat): how much of the edge is in play (short and thin near upright, the whole
      //     blade when flat) and how steeply the edge rises from the point (a gouge deepest at the point, tapering
      //     along the edge; flat = an even scrape);
      //   pressure: 'load' raises the underside (more paint stays: light scrapes through, firm leaves a blob);
      //     'depth' lowers it (and firm presses into the weave).
      const t = Math.min(1, Math.max(0, s.tilt / (Math.PI / 2)));
      if (b.hand) {
        // Held like a real knife (the app's PasteStroke, number for number).
        const edgeHalf = b.edgeHalfMm ?? 0.6;
        const L = b.edgeMinMm + (b.bladeLenMm - b.edgeMinMm) * t;
        const halfNow = edgeHalf;
        const h0 = b.bladeHmax * (1 - 0.75 * P);
        const pressK = Math.max(0, (P - 0.6) / 0.4);
        const rise = (b.riseMaxMm ?? 0.8) * (1 - t) / Math.max(L, 0.5);
        const bladeDir = [Math.cos(s.az ?? 0), Math.sin(s.az ?? 0)];
        const lay = 1 - Math.min(1, Math.max(0, (-(dir[0] * bladeDir[0] + dir[1] * bladeDir[1]) - 0.3) / 0.5));
        this.steps.push({
          x: s.x, y: s.y, wDir, lDir, halfW: halfNow, len: L, lenMax: L, pressure: P, slideMm,
          bladeDir, bladeLen: L, bladeHalf: halfNow, travel: [...dir], bladeH0: h0, bladeTan: rise, pressK, loadMode: true, lay, drag: 0.25 + 0.7 * P,
        });
        return;
      }
      const load = this.press === 'load';
      const h0 = b.bladeHmax * (load ? P : 1 - P);
      const pressK = load ? 0 : P;
      if (this.edge === 'across') {
        // Squeegee: the edge lies across the travel, centred on the pen; lean lays more of it down.
        const L = b.edgeMinMm + (b.acrossMaxMm - b.edgeMinMm) * t;
        const across = [-dir[1], dir[0]];
        const k = 0.5 * L * this.pxPerMm;
        this.steps.push({
          x: s.x - across[0] * k, y: s.y - across[1] * k, wDir, lDir, halfW: this.half, len: L, lenMax: L, pressure: P, slideMm,
          bladeDir: across, bladeLen: L, bladeHalf: this.half, travel: [...dir], bladeH0: h0, bladeTan: 0, pressK, loadMode: load,
        });
        return;
      }
      // From the pen point: the edge lies along the pen's lean ('pen'), or trails along the path ('along': a groove
      // that follows the line; before the first move it leans with the pen).
      const L = b.edgeMinMm + (b.bladeLenMm - b.edgeMinMm) * t;
      // The gouge tapers over the WHOLE edge in play: deepest at the point, rising by riseMax·(1 − t) at the far end
      // (an angle that made only the first millimetre bite left hairlines at half tilt).
      const rise = (b.riseMaxMm ?? 0.8) * (1 - t) / Math.max(L, 0.5);
      const bladeDir = this.edge === 'along' ? [-dir[0], -dir[1]] : [Math.cos(s.az ?? 0), Math.sin(s.az ?? 0)];
      this.steps.push({
        x: s.x, y: s.y, wDir, lDir, halfW: this.half, len: L, lenMax: L, pressure: P, slideMm,
        bladeDir, bladeLen: L, bladeHalf: this.half, travel: [...dir], bladeH0: h0, bladeTan: rise, pressK, loadMode: load,
      });
      return;
    }
    // Splayed hairs come in only after the brush has travelled a little (they are further out: owner,
    // 2026-10-07), never on touchdown.
    const fingers = (b.fingers ?? 1) * smooth(2, 6, tr);
    let halfW, lenFull, thick;
    if (b.allround) {
      // From a hairline tip to the full belly: pressure gathers the hairs down, tilt lays the belly over.
      const k = Math.pow(P, 1.6);
      halfW = (b.tipHalfMm + (b.widthMm / 2 - b.tipHalfMm) * k) * (1 + 0.35 * tiltFrac);
      lenFull = (0.35 + (b.lenMm - 0.35) * k) * (1 + 0.4 * tiltFrac);
      thick = b.thinMm + (b.thickMm - b.thinMm) * k;
    } else {
      // A flat leaned sideways to its travel rolls onto its corner: up to half as wide (vary; the app's PasteStroke).
      const onCorner = b.shape === 1 && (b.vary ?? 0) > 0 ? 1 - 0.5 * b.vary * Math.abs(Math.cos(s.az ?? 0) * wDir[0] + Math.sin(s.az ?? 0) * wDir[1]) * tiltFrac : 1;
      halfW = b.widthMm / 2 * (b.shape === 0 ? 0.55 + 0.45 * Math.sqrt(P) : 0.9 + 0.1 * P) * (1 + 0.2 * tiltFrac) * onCorner;
      lenFull = b.lenMm * (0.25 + 0.75 * Math.pow(P, 0.8)) * (1 + 0.4 * tiltFrac);
    }
    // Taper (the app's PasteBrush.taper, 2026-11-14): narrower and thinner at the start and wherever the pen eases off.
    if ((b.taper ?? 0) > 0) {
      const t = Math.min(1, Math.max(0, b.taper)), start = smooth(0, t * 2.5 * Math.max(b.widthMm, 1), tr);
      const k = (1 - 0.85 * t * (1 - start)) * (1 - 0.85 * t * lift);
      halfW *= k;
      thick = (thick ?? b.thickMm) * k;
    }
    // On touchdown a round is a dot and a flat its pressed chisel; the hairs trail out behind only as far as
    // the brush has actually travelled.
    const minLen = b.shape === 0 ? 2 * halfW : 0.5 * halfW;
    const lenMax = Math.max(minLen, b.lenMm * 1.4);
    const len = Math.min(lenMax, Math.max(minLen, Math.min(lenFull, minLen + 0.8 * tr)));
    const th = (thick ?? b.thickMm) * this.body;
    const heap = this.heap ? this.heap(slideMm, lift) : null;
    this.steps.push({ x: s.x, y: s.y, wDir, lDir, halfW, len, lenMax, pressure: P, slideMm, fingers, lift, land, ...(thick !== undefined || this.body !== 1 ? { thick: th } : {}), ...(heap || {}) });
  }

  take() { const out = this.steps; this.steps = []; return out; }
}

const smooth = (a, b, x) => { const t = Math.min(1, Math.max(0, (x - a) / (b - a))); return t * t * (3 - 2 * t); };

const norm2 = v => { const l = Math.hypot(v[0], v[1]) || 1; return [v[0] / l, v[1] / l]; };
function angleDelta(a, b) { let d = b - a; while (d > Math.PI) d -= 2 * Math.PI; while (d < -Math.PI) d += 2 * Math.PI; return d; }
