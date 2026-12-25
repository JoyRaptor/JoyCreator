import { STICKS as SET_STICKS } from './stick.js';
import { WET_BRUSHES as SET_WET } from './wet.js';
import { PASTE_BRUSHES as SET_PASTE } from './paste.js';
const SET_TOOLS = { dry: SET_STICKS, wet: SET_WET, paste: SET_PASTE };
// tests.js — fixed stroke sheets with exact pressure and tilt, so a look can be judged as an image on the
// PC and on the phone (adb swipes cannot vary pressure). Coordinates are doc px, y UP; angles in degrees;
// az = the direction the barrel leans, doc space, counter-clockwise from +x.

const D2R = Math.PI / 180;
// ?stick=<name> draws the Proko comparison sheets (prokoside, proto) with another pencil of the table.
const PENCIL = (typeof location !== 'undefined' && new URLSearchParams(location.search).get('stick')) || 'Proto';

// A stroke: path(u) → [x, y] for u in 0..1, plus per-u pressure/tilt/az; mm per second sets the timing.
function stroke(tool, lenMm, path, { p, tilt, az }, speedMm = 70, pxPerMm = 20) {
  const n = Math.max(2, Math.ceil(lenMm / (speedMm * 0.004)));   // 250 Hz pen
  const samples = [];
  for (let i = 0; i <= n; i++) {
    const u = i / n;
    const [x, y] = path(u);
    samples.push({ x, y, p: val(p, u), tilt: val(tilt, u) * D2R, az: val(az, u) * D2R, t: i * 4 });
  }
  return { tool, samples };
}
const val = (v, u) => (typeof v === 'function' ? v(u) : v);
const line = (x0, y0, x1, y1) => u => [x0 + (x1 - x0) * u, y0 + (y1 - y0) * u];
// Back-and-forth hatching over a box, as a hand shades.
function zigzag(x0, y0, w, h, passes) {
  return u => {
    const f = u * passes, k = Math.floor(Math.min(f, passes - 1e-6)), t = f - k;
    const x = k % 2 === 0 ? x0 + w * t : x0 + w * (1 - t);
    const y = y0 + h * (k + t) / passes;
    return [x, y];
  };
}
const ramp = (a, b) => u => a + (b - a) * u;
const hill = (a, b) => u => a + (b - a) * Math.sin(Math.PI * u);
const MM = 20;

const bez = (a, b, c, d) => u => {
  const v = 1 - u;
  return [v * v * v * a[0] + 3 * v * v * u * b[0] + 3 * v * u * u * c[0] + u * u * u * d[0],
          v * v * v * a[1] + 3 * v * v * u * b[1] + 3 * v * u * u * c[1] + u * u * u * d[1]];
};
const sstep = (a, b, x) => { const t = Math.min(1, Math.max(0, (x - a) / (b - a))); return t * t * (3 - 2 * t); };
// A hand's pressure through a stroke: lands, holds, eases off at the end.
const env = (peak, tail = 0.15) => u => peak * sstep(0, 0.12, u) * (1 - (1 - tail) * sstep(0.7, 1, u));
const zig = (x0, x1, y, amp, n) => u => {
  const x = x0 + (x1 - x0) * u, ph = u * n * 2;
  const k = Math.floor(ph), t = ph - k;
  return [x, y + amp * (k % 2 === 0 ? t : 1 - t) * 2 - amp];
};


// The owner's test stroke (2026-11-14, job BRUSH-UI), twin of core/brush/TestStroke.kt: the curve traced from his own
// drawing (tasks/joybrush/research/test_stroke_20261114), the three colour stripes it passes through, and the swatch and
// straight lines at the top left. The box is [x0, yTop] (doc px, y UP here) w wide and h tall. Tilt: the app's radians
// over the pen's reach (68 degrees) are the lab's 0..90; the lean is up and to the left, swinging round through the loop.
const TEST_PATH = [[0.0177, 0.8011, 0.02, 0.10], [0.0376, 0.8036, 0.02, 0.10], [0.0580, 0.8043, 0.02, 0.10], [0.0909, 0.8004, 0.02, 0.11], [0.1186, 0.7892, 0.03, 0.12], [0.1438, 0.7694, 0.04, 0.13], [0.1706, 0.7392, 0.05, 0.15], [0.1942, 0.7043, 0.07, 0.17], [0.2128, 0.6687, 0.09, 0.19], [0.2376, 0.6126, 0.12, 0.22], [0.2542, 0.5766, 0.16, 0.25], [0.2642, 0.5601, 0.17, 0.26], [0.2721, 0.5536, 0.19, 0.27], [0.2767, 0.5550, 0.20, 0.28], [0.2801, 0.5612, 0.20, 0.28], [0.2830, 0.5741, 0.21, 0.29], [0.2847, 0.5921, 0.22, 0.30], [0.2847, 0.6306, 0.24, 0.31], [0.2799, 0.7147, 0.28, 0.34], [0.2804, 0.7378, 0.29, 0.35], [0.2822, 0.7486, 0.30, 0.36], [0.2847, 0.7547, 0.31, 0.37], [0.2917, 0.7554, 0.32, 0.38], [0.2990, 0.7446, 0.33, 0.40], [0.3080, 0.7237, 0.34, 0.42], [0.3260, 0.6680, 0.34, 0.45], [0.3488, 0.5989, 0.34, 0.44], [0.3658, 0.5511, 0.35, 0.41], [0.3819, 0.5101, 0.36, 0.40], [0.4040, 0.4640, 0.38, 0.40], [0.4130, 0.4514, 0.38, 0.40], [0.4198, 0.4468, 0.38, 0.40], [0.4251, 0.4489, 0.38, 0.40], [0.4288, 0.4590, 0.39, 0.41], [0.4304, 0.4737, 0.39, 0.41], [0.4300, 0.4932, 0.39, 0.41], [0.4277, 0.5158, 0.39, 0.41], [0.4228, 0.5460, 0.40, 0.42], [0.3993, 0.6536, 0.42, 0.45], [0.3925, 0.6953, 0.42, 0.49], [0.3910, 0.7169, 0.42, 0.51], [0.3920, 0.7335, 0.42, 0.52], [0.3958, 0.7428, 0.42, 0.53], [0.4014, 0.7424, 0.42, 0.55], [0.4089, 0.7320, 0.42, 0.58], [0.4171, 0.7137, 0.42, 0.59], [0.4423, 0.6421, 0.42, 0.62], [0.4637, 0.5795, 0.43, 0.61], [0.4901, 0.5058, 0.46, 0.54], [0.5152, 0.4414, 0.48, 0.52], [0.5383, 0.3903, 0.49, 0.53], [0.5627, 0.3446, 0.50, 0.55], [0.5834, 0.3129, 0.51, 0.57], [0.6110, 0.2835, 0.53, 0.61], [0.6312, 0.2719, 0.55, 0.60], [0.6480, 0.2716, 0.57, 0.57], [0.6627, 0.2809, 0.58, 0.55], [0.6764, 0.3058, 0.59, 0.56], [0.6841, 0.3345, 0.60, 0.57], [0.6873, 0.3543, 0.60, 0.57], [0.6897, 0.3802, 0.61, 0.58], [0.6918, 0.4309, 0.61, 0.58], [0.6902, 0.4968, 0.62, 0.59], [0.6857, 0.5608, 0.63, 0.60], [0.6779, 0.6263, 0.65, 0.62], [0.6679, 0.6817, 0.66, 0.63], [0.6588, 0.7187, 0.67, 0.64], [0.6435, 0.7612, 0.68, 0.65], [0.6290, 0.7867, 0.69, 0.65], [0.6075, 0.8076, 0.70, 0.66], [0.5899, 0.8115, 0.71, 0.67], [0.5766, 0.8025, 0.72, 0.68], [0.5696, 0.7863, 0.73, 0.68], [0.5658, 0.7626, 0.73, 0.69], [0.5649, 0.7306, 0.74, 0.69], [0.5670, 0.6971, 0.75, 0.70], [0.5731, 0.6493, 0.77, 0.71], [0.5817, 0.6011, 0.79, 0.72], [0.5918, 0.5586, 0.81, 0.74], [0.6050, 0.5140, 0.82, 0.75], [0.6149, 0.4856, 0.83, 0.75], [0.6313, 0.4457, 0.85, 0.76], [0.6630, 0.3860, 0.88, 0.78], [0.6804, 0.3597, 0.89, 0.79], [0.7039, 0.3291, 0.90, 0.80], [0.7404, 0.2932, 0.93, 0.83], [0.7680, 0.2773, 0.96, 0.87], [0.7896, 0.2727, 0.97, 0.93], [0.8248, 0.2741, 1.00, 1.05], [0.8556, 0.2824, 1.00, 1.13], [0.8804, 0.2953, 1.00, 1.15], [0.9063, 0.3180, 1.00, 1.14], [0.9266, 0.3471, 1.00, 1.13], [0.9411, 0.3773, 1.00, 1.11], [0.9543, 0.4191, 0.99, 1.08], [0.9625, 0.4604, 0.98, 1.05], [0.9653, 0.4845, 0.97, 1.04], [0.9673, 0.5144, 0.97, 1.02], [0.9679, 0.5683, 0.95, 0.98], [0.9666, 0.5978, 0.94, 0.96], [0.9635, 0.6367, 0.93, 0.93], [0.9556, 0.6953, 0.91, 0.87], [0.9437, 0.7540, 0.89, 0.82], [0.9300, 0.7978, 0.87, 0.77], [0.9172, 0.8219, 0.85, 0.74], [0.9050, 0.8299, 0.84, 0.71], [0.8921, 0.8219, 0.83, 0.68], [0.8820, 0.8025, 0.82, 0.66], [0.8727, 0.7647, 0.74, 0.62], [0.8665, 0.7219, 0.64, 0.58], [0.8607, 0.6608, 0.46, 0.54], [0.8563, 0.5871, 0.12, 0.50]];
// [x at the top, x at the bottom, colour]: one slanted line a colour, running past the box (TestStroke.STRIPES, OVERSHOOT 0.25)
const TEST_STRIPES = [[0.40, 0.26, [0, 0.682, 0.937]], [0.50, 0.36, [0.925, 0, 0.549]], [0.60, 0.46, [1, 0.949, 0]], [0.70, 0.56, [0.137, 0.122, 0.125]], [0.80, 0.66, [1, 1, 1]]];  // cyan, magenta, yellow, black, white (BRUSH-UI K.5)
const testTilt = rad => Math.min(90, rad * 180 / Math.PI / 68 * 90) * D2R;
function testStroke(tool, x0, yTop, w, h, pitch = 3) {
  const cr = (a, b, c, d, t) => 0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
  const P = TEST_PATH, FINE = 12, fine = [];
  for (let i = 0; i < P.length - 1; i++) {
    const a = P[Math.max(0, i - 1)], b = P[i], c = P[i + 1], d = P[Math.min(P.length - 1, i + 2)], last = i === P.length - 2 ? FINE : FINE - 1;
    for (let k = 0; k <= last; k++) { const t = k / FINE; fine.push([x0 + w * cr(a[0], b[0], c[0], d[0], t), h * cr(a[1], b[1], c[1], d[1], t), b[2] + (c[2] - b[2]) * t, b[3] + (c[3] - b[3]) * t, (i + t) / (P.length - 1)]); }
  }
  const along = [0];
  for (let i = 1; i < fine.length; i++) along.push(along[i - 1] + Math.hypot(fine[i][0] - fine[i - 1][0], fine[i][1] - fine[i - 1][1]));
  const length = along[along.length - 1], n = Math.min(900, Math.max(48, Math.round(length / pitch))), samples = [];
  let j = 0;
  for (let i = 0; i < n; i++) {
    const s = length * i / (n - 1);
    while (j < fine.length - 2 && along[j + 1] < s) j++;
    const span = along[j + 1] - along[j], t = span > 0 ? Math.min(1, Math.max(0, (s - along[j]) / span)) : 0, a = fine[j], b = fine[j + 1], mix = k => a[k] + (b[k] - a[k]) * t;
    const swing = Math.min(1, Math.max(0, (mix(4) - 0.55) / 0.45));
    samples.push({ x: mix(0), y: yTop - mix(1), p: Math.min(1, Math.max(0, mix(2))), tilt: testTilt(mix(3)), az: (135 + 69 * swing) * D2R, t: s / 1.2 });
  }
  return { tool, samples };
}
// A stripe as strokes of the brush itself: three passes down the band, firm and plain.
function testStripe(tool, stripe, x0, yTop, w, h) {
  const n = 60, samples = [];
  for (let i = 0; i < n; i++) {
    const y = -0.25 + 1.5 * i / (n - 1);   // share of the box, 0 = top; y grows up in the lab
    samples.push({ x: x0 + w * (stripe[0] + (stripe[1] - stripe[0]) * y), y: yTop - h * y, p: 0.7, tilt: 26 * D2R, az: 135 * D2R, t: i * 6 });
  }
  return [{ tool, samples, color: stripe[2] }];
}
function testMarks(tool, x0, yTop, w, h) {
  const M = [[0.010, 0.34, 0.050, 0.09, 0.75, 0.85, 1.05], [0.058, 0.37, 0.126, 0.05, 0.55, 0.04, 0.60], [0.120, 0.37, 0.184, 0.05, 0.25, 0.02, 0.30], [0.176, 0.37, 0.250, 0.00, 0.10, 0.01, 0.10]];
  return M.map(m => { const n = 40, samples = []; for (let i = 0; i < n; i++) { const k = i / (n - 1); samples.push({ x: x0 + w * (m[0] + (m[2] - m[0]) * k), y: yTop - h * (m[1] + (m[3] - m[1]) * k), p: m[4] + (m[5] - m[4]) * k, tilt: testTilt(m[6]), az: 135 * D2R, t: i * 6 }); } return { tool, samples }; });
}

export const SHEETS = {
  // The test stroke, one cell a brush (?tools=a,b,c with ?medium=dry|wet|paste, default the pencils), each 1150 x 300 as
  // he drew it: the three colour stripes laid with the brush itself, the swatch and lines, then the curve in a dark ink.
  teststroke: {
    size: [1250, 2800],
    paper: 'drawing_tooth',
    strokes() {
      const q = new URLSearchParams(location.search), kind = q.get('medium') || 'dry', s = [];
      const names = (q.get('tools') || Object.keys(SET_TOOLS[kind]).join(',')).split(','), ch = 340;
      const H = names.length * ch, INK = [0.18, 0.2, 0.27];
      names.forEach((n, i) => {
        const x0 = 50, yTop = H - i * ch - 20, w = 1150, h = ch - 40;
        const as = st => (kind === 'dry' ? st : { ...st, kind, tool: n, wetness: 3, color: st.color || INK });
        // The stripes are paint already on the paper (BRUSH-UI K.5): watercolour under pencils and watercolour, oil under oils.
        for (const st of TEST_STRIPES) for (const pass of testStripe(n, st, x0, yTop, w, h))
          s.push(kind === 'paste' ? { ...pass, kind: 'paste', tool: 'Oil flat' } : { ...pass, kind: 'wet', tool: 'Round', wetness: 1 });
        if (kind !== 'paste') s.push({ wait: 6 });
        for (const m of testMarks(n, x0, yTop, w, h)) s.push(as(m));
        s.push(as(testStroke(n, x0, yTop, w, h)));
      });
      if (kind === 'wet') s.push({ wait: Number(q.get('dryS') || 15) });
      return s;
    },
  },
  // Wetness (owner, 2026-10-07: Expresii's drop and napkin): the all-round brush at dry, damp, wet, loaded and
  // runny, left to right; then the paper tilted toward the bottom for ?tiltS= seconds (runny paint should run).
  runny: {
    size: [1600, 1000],
    paper: 'cold_press',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, L = -45;
      const s = [];
      for (let i = 0; i < 5; i++) {
        const st = { ...stroke('All-round', 30, bez([(6 + i * 15) * MM, 44 * MM], [(12 + i * 15) * MM, 40 * MM], [(4 + i * 15) * MM, 30 * MM], [(10 + i * 15) * MM, 22 * MM]), { p: env(0.85, 0.5), tilt: 35, az: L }, 40), kind: 'wet', color: [0.62, 0.22, 0.18], wetness: i };
        s.push(st);
      }
      s.push({ tiltDeg: Number(q.get('tiltDeg') || 25), tiltDir: [0, -1] }, { wait: Number(q.get('tiltS') || 15) }, { tiltDeg: 0, tiltDir: [0, 0] }, { wait: 120 });
      return s;
    },
  },
  // A flood (live test, 2026-10-07): two overlapping runny passes of the all-round brush on smooth drawing paper,
  // then the paper tipped steeply. Real water breaks out in a few streams; it must not slide as one sheet with
  // ruler-straight sides (v9's first live try did).
  flood: {
    size: [1200, 1000],
    paper: 'drawing_tooth',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, L = -60, s = [];
      const wave = dy => u => [(8 + 40 * u) * MM, (36 + dy + 3 * Math.sin(u * 6.283)) * MM];
      for (const dy of [0, -1.2]) s.push({ ...stroke('All-round', 42, wave(dy), { p: 0.95, tilt: 30, az: L }, 45), kind: 'wet', color: [0.2, 0.32, 0.72], wetness: 4 });
      s.push({ tiltDeg: Number(q.get('tiltDeg') || 64), tiltDir: [0, -1] }, { wait: Number(q.get('tiltS') || 16) }, { tiltDeg: 0, tiltDir: [0, 0] }, { wait: 120 });
      return s;
    },
  },
  // The same flood as the live check: a short wave painted twice at full pressure, so the brush never runs dry.
  flood2: {
    size: [900, 900],
    paper: 'drawing_tooth',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, L = -60, s = [];
      const wave = dy => u => [(8 + 22 * u) * MM, (34 + dy + 2.5 * Math.sin(u * 6.283)) * MM];
      for (const dy of [0, -1.4]) s.push({ ...stroke('All-round', 24, wave(dy), { p: 0.95, tilt: 30, az: L }, 25), kind: 'wet', color: [0.2, 0.32, 0.72], wetness: 4 });
      s.push({ tiltDeg: Number(q.get('tiltDeg') || 64), tiltDir: [0, -1] }, { wait: Number(q.get('tiltS') || 16) }, { tiltDeg: 0, tiltDir: [0, 0] }, { wait: 120 });
      return s;
    },
  },
  // Knife v3 (owner, 2026-10-07). Top: Palette knife 2 on bare canvas, pen leaning NORTH (left three: upright,
  // half, flat) then WEST (right three), each stroked straight down: north = a gouge along the edge, west = a
  // band as wide as the edge in play, deepest at the point. Middle: a stroke east with the pen leaning north at
  // half tilt while pressure climbs from a feather to full (paint load: scrape-through → blob). Bottom: the
  // scraper over thick paint, leaning west, upright / half / flat, firm.
  knives: {
    size: [1600, 1500],
    paper: 'canvas_linen',
    strokes() {
      const s = [], MM = 20, RED = [0.75, 0.25, 0.22], BLUE = [0.22, 0.3, 0.7];
      const paste = (tool, color, st, extra = {}) => ({ ...st, kind: 'paste', tool, color, ...extra });
      const down = (x, y, len) => line(x * MM, y * MM, x * MM, (y - len) * MM);
      // Leaning north (the blade reaches up from the pen), stroked down: upright, half, flat.
      [0.08, 0.5, 0.95].forEach((t, i) => s.push(paste('Palette knife 2', RED, stroke('Palette knife 2', 6, down(5 + i * 8, 48, 6), { p: 0.6, tilt: t * 90, az: 90 }, 30))));
      // Leaning west (the blade reaches left from the pen), stroked down: upright, half, flat.
      [0.08, 0.5, 0.95].forEach((t, i) => s.push(paste('Palette knife 2', RED, stroke('Palette knife 2', 6, down([36, 52, 77][i], 66, 6), { p: 0.6, tilt: t * 90, az: 180 }, 30))));
      // Pressure light / medium / firm (paint load), moving east, leaning SOUTH at half tilt (the edge hangs below
      // the path), over bare canvas then over a strip of blue laid first: skimming and scraping through.
      s.push(paste('Palette knife 1', BLUE, stroke('Palette knife 1', 74, line(3 * MM, 29 * MM, 77 * MM, 29 * MM), { p: 0.35, tilt: 40, az: -60 }, 40)));
      [0.15, 0.5, 0.95].forEach((p, i) => s.push(paste('Palette knife 2', RED, stroke('Palette knife 2', 20, line((4 + i * 25) * MM, 37 * MM, (24 + i * 25) * MM, 37 * MM), { p, tilt: 45, az: -90 }, 30))));
      // Thick ground for the scraper, laid with the trowel knife.
      for (let k = 0; k < 3; k++) s.push(paste('Palette knife 1', [0.85, 0.65, 0.25], stroke('Palette knife 1', 74, line(3 * MM, (16 - k * 5) * MM, 77 * MM, (16 - k * 5) * MM), { p: 0.35, tilt: 40, az: -60 }, 40)));
      [0.08, 0.5, 0.95].forEach((t, i) => s.push(paste('Scraper', RED, stroke('Scraper', 11, down([20, 44, 74][i], 17, 11), { p: 0.75, tilt: t * 90, az: 180 }, 30))));
      return s;
    },
  },
  // Watery oil (owner, 2026-10-06/07): the All-round oil brush, neat → thinned → watery → runny, left to right, on
  // canvas; then the paper tipped toward the bottom for ?tiltS= seconds: thinned paint's medium runs and drips,
  // carrying its colour, round the impasto. The last stroke is a two-stage brush: paint first, then thinner.
  wateryoil: {
    size: [1600, 1100],
    paper: 'canvas_linen',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, L = -50, s = [];
      const paste = (tool, color, st, extra = {}) => ({ ...st, kind: 'paste', tool, color, ...extra });
      const COL = [[0.72, 0.2, 0.16], [0.18, 0.38, 0.62], [0.85, 0.6, 0.12], [0.2, 0.5, 0.3]];
      for (let i = 0; i < 4; i++) {
        const st = stroke('All-round', 32, bez([(6 + i * 16) * MM, 48 * MM], [(14 + i * 16) * MM, 44 * MM], [(4 + i * 16) * MM, 32 * MM], [(10 + i * 16) * MM, 24 * MM]), { p: env(0.9, 0.6), tilt: 35, az: L }, 40);
        s.push(paste('All-round', COL[i], st, { thin: i }));
      }
      s.push({ tiltDeg: Number(q.get('tiltDeg') || 45), tiltDir: [0, -1] }, { wait: Number(q.get('tiltS') || 8) }, { tiltDeg: 0, tiltDir: [0, 0] }, { wait: 120 });
      return s;
    },
  },
  // Dabs and stroke ends (owner, 2026-10-07): a light dab must be a dot, not straight lines squirting out;
  // tails only grow with travel; splayed hairs come in late; no straight-cut starts or ends. Each row: three
  // dabs (light, medium, firm, with a hand's jitter and no travel), then a short curved stroke, then a longer
  // stroke that lightens toward its end. Rows: Oil round, All-round, Oil flat, Fan blender.
  dabs: {
    size: [1600, 1200],
    paper: 'canvas_linen',
    strokes() {
      const s = [], MM = 20, L = -60;
      const paste = (tool, color, st) => ({ ...st, kind: 'paste', tool, color });
      const dab = (x, y, p) => {
        const n = 40, samples = [];
        for (let i = 0; i <= n; i++) {
          const u = i / n, j = 0.04 * MM;
          samples.push({ x: x + j * Math.sin(i * 2.7), y: y + j * Math.cos(i * 3.1), p: p * Math.sin(Math.PI * u), tilt: 25 * Math.PI / 180, az: L * Math.PI / 180, t: i * 6 });
        }
        return { tool: 'x', samples };
      };
      const rows = [['Oil round', [0.70, 0.18, 0.12]], ['All-round', [0.14, 0.30, 0.55]], ['Oil flat', [0.85, 0.62, 0.20]], ['Fan blender', [0.25, 0.45, 0.30]]];
      rows.forEach(([tool, c], r) => {
        const y = (52 - r * 13) * MM;
        [0.2, 0.45, 0.8].forEach((p, i) => s.push(paste(tool, c, dab((6 + i * 8) * MM, y, p))));
        s.push(paste(tool, c, stroke(tool, 10, bez([30 * MM, y - 3 * MM], [33 * MM, y + 4 * MM], [37 * MM, y + 4 * MM], [40 * MM, y - 2 * MM]), { p: env(0.4, 0.3), tilt: 25, az: L }, 50)));
        s.push(paste(tool, c, stroke(tool, 30, bez([46 * MM, y], [56 * MM, y + 5 * MM], [64 * MM, y - 5 * MM], [76 * MM, y]), { p: u => 0.85 * (1 - 0.8 * u) * Math.min(1, u * 8), tilt: 30, az: L }, 60)));
      });
      return s;
    },
  },
  // Oil starts and ends (owner, 2026-10-23: "they start and stop like a razor-cut perfect line"): every oil brush, one
  // column each, stroked straight down as a hand does: the pen presses in over 70 ms, holds, and lifts off over the last
  // 110 ms while still moving. ?p= the held pressure, ?speed= mm/s. The phone's bench case is "vert1" (StrokeReplay).
  oilends: {
    size: [1600, 1300],
    paper: 'canvas_linen',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, s = [];
      const P = Number(q.get('p') || 0.55), SPEED = Number(q.get('speed') || 50), LEN = 42;
      const ms = LEN / SPEED * 1000;
      const press = u => { const t = u * ms, a = Math.min(1, t / 70), b = Math.min(1, (ms - t) / 110); return 0.05 + (P - 0.05) * (1 - (1 - a) * (1 - a)) * b * b; };
      const tools = (q.get('tools') || 'Oil round,Oil flat,All-round,Palette knife 1,Palette knife 2,Fan blender').split(',');
      const col = q.get('color') ? q.get('color').split(',').map(Number) : [0.16, 0.55, 0.36];
      tools.forEach((tool, i) => s.push({ ...stroke(tool, LEN, line((10 + i * 13) * MM, 50 * MM, (10 + i * 13) * MM, 8 * MM), { p: press, tilt: 35, az: 90 }, SPEED), kind: 'paste', color: col }));
      return s;
    },
  },
  // New colour over old paint (owner, 2026-10-23: "painting a different oil colour on top takes many dabs"). ?tool= one
  // brush: a patch of blue (five overlapping strokes across, left to right), then yellow down across it, 1, 2 and 3 passes
  // over the same path at medium pressure, then 1 pass light. Each yellow stroke runs onto bare canvas below the patch, so
  // its colour there is the reference. Measure with __rgb on the patch part and the bare part of each column.
  oilover: {
    size: [1600, 1100],
    paper: 'canvas_linen',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, s = [];
      const tool = q.get('tool') || 'Oil round';
      const A = [0.15, 0.25, 0.65], B = [0.95, 0.78, 0.12];
      const env2 = (peak) => u => 0.05 + (peak - 0.05) * Math.min(1, u * 10) * Math.min(1, (1 - u) * 8);
      for (let k = 0; k < 5; k++) s.push({ ...stroke(tool, 65, line(5 * MM, (46 - k * 2.2) * MM, 70 * MM, (46 - k * 2.2) * MM), { p: env2(0.6), tilt: 35, az: 180 }, 50), kind: 'paste', color: A });
      [[15, 1, 0.55], [30, 2, 0.55], [45, 3, 0.55], [60, 1, 0.3]].forEach(([x, n, p]) => {
        for (let i = 0; i < n; i++) s.push({ ...stroke(tool, 36, line(x * MM, 50 * MM, x * MM, 14 * MM), { p: env2(p), tilt: 35, az: 90 }, 50), kind: 'paste', color: B });
      });
      // The reference: the same yellow stroke on bare canvas (its middle is the clean colour every score is against).
      s.push({ ...stroke(tool, 36, line(76 * MM, 50 * MM, 76 * MM, 14 * MM), { p: env2(0.55), tilt: 35, az: 90 }, 50), kind: 'paste', color: B });
      return s;
    },
  },
  // P034: oil dragged over what is not wet paint (ink, stamp paint, set paint: the layer's own pixels). ?tool= one brush:
  // stripes of black ink, blue, red and green, then pale strokes across them and on over bare canvas; the upper pair picks
  // no colour up (as before 12-09), the lower pair does.
  oilink: {
    size: [1600, 1100],
    paper: 'canvas_linen',
    ground(g, mm) {
      [['#111111', 14], ['#2643a6', 26], ['#c22020', 38], ['#1d7a48', 50]].forEach(([c, x]) => { g.fillStyle = c; g.fillRect(x * mm, 3 * mm, 5 * mm, 49 * mm); });
    },
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, tool = q.get('tool') || 'Oil round', s = [];
      const env2 = (peak) => u => 0.05 + (peak - 0.05) * Math.min(1, u * 10) * Math.min(1, (1 - u) * 8);
      [[47, 0.45, 0], [35, 0.8, 0], [21, 0.45, 1], [9, 0.8, 1]].forEach(([y, p, pick]) =>
        s.push({ ...stroke(tool, 70, line(6 * MM, y * MM, 76 * MM, y * MM), { p: env2(p), tilt: 35, az: 180 }, 50), kind: 'paste', color: [0.96, 0.9, 0.7], pick }));
      return s;
    },
  },
  // JB-2.11c: the paint a held shape's quick line stands in for. ?tool= one brush, ?kind= paste or dry, ?rgb=r,g,b (0..1),
  // ?tilt= degrees: one level line at each press 0.2 0.35 0.5 0.75 1, 10 mm apart. joybrush/tools/standin_measure.js reads it.
  // MED-e: big pencils. ?tool= ?grow= times its shipped size, ?drythin= marks laid together, as a share of their width (0: none).
  bigpencil: {
    size: [2400, 2000],
    paper: 'drawing_tooth',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, tool = q.get('tool') || '2B', k = Number(q.get('grow') || 6), st = SET_STICKS[tool];
      if (!st.grown) { for (const n of ['tipR', 'tipMax', 'side1', 'side2', 'face']) st[n] *= k; st.grown = true; }
      const at = { p: Number(q.get('p') || 0.5), tilt: Number(q.get('tilt') || 50), az: -60 };
      const wave = (y, a) => u => [(15 + 90 * u) * MM, (y + a * Math.sin(u * 14)) * MM];
      return [stroke(tool, 90, line(15 * MM, 85 * MM, 105 * MM, 85 * MM), { ...at, p: u => 0.1 + 0.9 * u }, 200),
        stroke(tool, 90, line(15 * MM, 60 * MM, 105 * MM, 60 * MM), at, 200),
        stroke(tool, 160, wave(25, 12), at, 300)].map(s => ({ ...s, color: (q.get('rgb') || '0,0,0').split(',').map(Number) }));
    },
  },
  heldline: {
    get size() { return [1000, (Number(new URLSearchParams(location.search).get('gap') || 10) * 5 + 10) * 20]; },
    paper: 'drawing_tooth',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, kind = q.get('kind') || 'dry', gap = Number(q.get('gap') || 10);
      return [0.2, 0.35, 0.5, 0.75, 1].map((p, i) => ({ ...stroke(q.get('tool') || 'Proto Pencil', 40, line(5 * MM, (gap * (5 - i) + 4) * MM, 45 * MM, (gap * (5 - i) + 4) * MM),
        { p, tilt: Number(q.get('tilt') || 0), az: -60 }, 60), ...(kind === 'dry' ? {} : { kind }), color: (q.get('rgb') || '0.69,0.165,0.118').split(',').map(Number) }));
    },
  },
  // P035: a brush that keeps its water. ?tool= one brush, ?wetness= its Water step: seven short strokes, top to bottom; on
  // the left each starts full (the way it is by default), on the right each starts with what the one before left.
  keepswater: {
    size: [1600, 1500],
    paper: 'cold_press',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, tool = q.get('tool') || 'Round', len = Number(q.get('len') || 28), s = [];
      for (const [x, keeps] of [[5, false], [43, true]]) for (let i = 0; i < 7; i++)
        s.push({ ...stroke(tool, len, line(x * MM, (68 - i * 10) * MM, (x + len) * MM, (68 - i * 10) * MM), { p: env(0.6, 0.6), tilt: 20, az: 200 }, 70),
          kind: 'wet', color: [0.12, 0.25, 0.6], wetness: Number(q.get('wetness') || 2), keeps });
      s.push({ wait: Number(q.get('dryS') || 4) });
      return s;
    },
  },
  // Thick paint heaped and squeezed (OIL-KNIFE ledger E2; the owner, 2026-11-11: "if thick the paint would be pulled as
  // something went across"). ?tool= one brush: a thick wet blue patch (seven overlapping strokes across, ?patch=, Oil flat),
  // then a yellow
  // stroke from bare canvas down into it that stops in the middle of the patch. tools/oil_heap_check.js measures the
  // patch's thickness beside the yellow stroke (squeezed up at its flanks) and just past where it stopped (heaped ahead).
  oilheap: {
    size: [1600, 1100],
    paper: 'canvas_linen',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, s = [];
      const tool = q.get('tool') || 'Oil round', patch = q.get('patch') || 'Oil flat';
      const A = [0.15, 0.25, 0.65], B = [0.95, 0.78, 0.12];
      const env2 = (peak) => u => 0.05 + (peak - 0.05) * Math.min(1, u * 10) * Math.min(1, (1 - u) * 8);
      for (let k = 0; k < 7; k++) s.push({ ...stroke(patch, 65, line(5 * MM, (40 - k * 2.2) * MM, 70 * MM, (40 - k * 2.2) * MM), { p: env2(0.45), tilt: 35, az: 180 }, 50), kind: 'paste', color: A });
      s.push({ ...stroke(tool, 32, line(38 * MM, 52 * MM, 38 * MM, 30 * MM), { p: env2(0.75), tilt: 35, az: 90 }, 50), kind: 'paste', color: B });
      return s;
    },
  },
  // The dirty brush (owner, 2026-10-23: a stroke through wet colours picks them up and carries them; colours swirl and
  // scrape together). ?tool= one brush: wet stripes of blue, red, yellow and blue, then white dragged across them left to
  // right at medium and firm pressure, and a wavy stroke, each running on over bare canvas past the stripes.
  oildirty: {
    size: [1600, 1100],
    paper: 'canvas_linen',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, s = [];
      const tool = q.get('tool') || 'Oil round';
      const env2 = (peak) => u => 0.05 + (peak - 0.05) * Math.min(1, u * 10) * Math.min(1, (1 - u) * 8);
      const cols = [[0.15, 0.25, 0.65], [0.78, 0.12, 0.12], [0.95, 0.8, 0.12], [0.1, 0.45, 0.3]];
      cols.forEach((c, i) => { for (const dx of [-1.6, 1.6]) s.push({ ...stroke(tool, 42, line((14 + i * 10 + dx) * MM, 50 * MM, (14 + i * 10 + dx) * MM, 8 * MM), { p: env2(0.6), tilt: 35, az: 90 }, 50), kind: 'paste', color: c }); });
      const W = [0.96, 0.95, 0.92];
      s.push({ ...stroke(tool, 70, line(6 * MM, 40 * MM, 76 * MM, 40 * MM), { p: env2(0.5), tilt: 35, az: 180 }, 50), kind: 'paste', color: W });
      s.push({ ...stroke(tool, 70, line(6 * MM, 29 * MM, 76 * MM, 29 * MM), { p: env2(0.85), tilt: 35, az: 180 }, 50), kind: 'paste', color: W });
      s.push({ ...stroke(tool, 80, u => [(6 + 70 * u) * MM, (17 + 4 * Math.sin(u * Math.PI * 4)) * MM], { p: env2(0.7), tilt: 35, az: 180 }, 50), kind: 'paste', color: W });
      return s;
    },
  },
  // Isolated side strokes for measuring the fade (2026-10-07): pressures 0.15 0.3 0.5 0.75 1.0, at tilt
  // ?t= (fraction of the pen range), 34 mm apart, barrel to the left so the tip edge is the right edge.
  sidepro: {
    size: [3600, 900],
    paper: 'drawing_tooth',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20, t = Number(q.get('t') || 0.85);
      return [0.15, 0.3, 0.5, 0.75, 1.0].map((p, i) =>
        stroke('Proto', 30, line((30 + i * 34) * MM, 38 * MM, (30 + i * 34) * MM, 8 * MM), { p, tilt: t * 90, az: 180 }, 80));
    },
  },
  // Holes check (owner, 2026-10-06: holes in the paint that ignore new strokes): lumpy knife paint with
  // dips, then a loaded round and the all-round brush painted over it in another colour. Nothing should
  // stay uncovered where a loaded brush passed. Then the all-round brush: hairline to full belly.
  holes: {
    size: [1400, 1000],
    paper: 'canvas_linen',
    strokes() {
      const s = [], MM = 20;
      const paste = (tool, color, len, path, o, speed = 60, dirty = false) => ({ ...stroke(tool, len, path, o, speed), kind: 'paste', color, dirty });
      for (let k = 0; k < 5; k++)
        s.push(paste('Palette knife 2', [0.9, 0.85, 0.75], 40, line(4 * MM, (46 - k * 7) * MM, 40 * MM, (44 - k * 7) * MM), { p: ramp(0.1, 0.5), tilt: 66, az: 90 }, 45));
      for (let k = 0; k < 4; k++)
        s.push(paste('Scraper', [0, 0, 0], 30, line((8 + k * 8) * MM, 46 * MM, (12 + k * 8) * MM, 14 * MM), { p: 0.6, tilt: 30, az: 0 }, 50));
      s.push(paste('Oil round', [0.75, 0.15, 0.12], 40, line(6 * MM, 38 * MM, 38 * MM, 30 * MM), { p: 0.8, tilt: 30, az: -60 }));
      s.push(paste('All-round', [0.12, 0.35, 0.6], 40, line(6 * MM, 24 * MM, 38 * MM, 18 * MM), { p: 0.9, tilt: 30, az: -60 }));
      // all-round: pressure ramps 0 → 1 → 0 along an S curve, then tilted
      s.push(paste('All-round', [0.15, 0.15, 0.18], 60, bez([44 * MM, 44 * MM], [70 * MM, 44 * MM], [44 * MM, 26 * MM], [68 * MM, 24 * MM]), { p: hill(0.02, 1.0), tilt: 15, az: -60 }, 70));
      s.push(paste('All-round', [0.15, 0.15, 0.18], 30, line(44 * MM, 12 * MM, 68 * MM, 12 * MM), { p: hill(0.02, 0.7), tilt: 60, az: -60 }, 70));
      [0.05, 0.15, 0.3].forEach((p, i) => s.push(paste('All-round', [0.15, 0.15, 0.18], 18, line((46 + i * 7) * MM, 7 * MM, (50 + i * 7) * MM, 2 * MM), { p, tilt: 15, az: -60 }, 60)));
      return s;
    },
  },
  // Blades (owner, 2026-10-06): a thick blue knife field, then the scraper: upright thin gouges at rising
  // pressure, a tilted angled scrape, a flat wide scrape, wavy scrapes, and light shaves of the peaks.
  blade: {
    size: [1400, 1100],
    paper: 'canvas_linen',
    strokes() {
      const s = [], MM = 20;
      const paste = (tool, color, len, path, o, speed = 60, dirty = false) => ({ ...stroke(tool, len, path, o, speed), kind: 'paste', color, dirty });
      const BL = [0.20, 0.32, 0.72];
      for (let k = 0; k < 7; k++)
        s.push(paste('Palette knife 2', BL, 60, line(4 * MM, (50 - k * 6.5) * MM, 66 * MM, (50 - k * 6.5) * MM), { p: 0.35, tilt: 62, az: 90 }, 45));
      // upright gouges: same path, pressure 0.2 → 1 (left to right)
      [0.2, 0.45, 0.7, 1.0].forEach((p, i) => s.push(paste('Scraper', BL, 20, line((8 + i * 6) * MM, 50 * MM, (11 + i * 6) * MM, 32 * MM), { p, tilt: 25, az: 0 }, 50)));
      // tilted, edge along the lean (az 90° = up), dragged sideways: an angled scrape, deeper at the point
      s.push(paste('Scraper', BL, 30, line(36 * MM, 40 * MM, 62 * MM, 40 * MM), { p: 1.0, tilt: 70, az: 90 }, 50));
      // flat: an even wide scrape
      s.push(paste('Scraper', BL, 30, line(36 * MM, 22 * MM, 62 * MM, 22 * MM), { p: 1.0, tilt: 86, az: 90 }, 50));
      // wavy scrape pushing paint
      s.push(paste('Scraper', BL, 40, u => [(6 + 26 * u) * MM, (16 + 4 * Math.sin(u * 9)) * MM], { p: 0.8, tilt: 72, az: 90 }, 50));
      // light shaves: only the tops of the peaks
      s.push(paste('Scraper', BL, 30, line(36 * MM, 8 * MM, 62 * MM, 8 * MM), { p: 0.25, tilt: 86, az: 90 }, 50));
      return s;
    },
  },
  // Back and forth (owner, 2026-10-06): light passes over the same patch build an even, soft dusting;
  // a firm pass piles dark graphite. Left: 1, 3 and 6 light passes; right: one firm pass, then one light.
  passes: {
    size: [1600, 700],
    paper: 'drawing_tooth',
    strokes() {
      const s = [], L = 200, MM = 20;
      const patch = (x0, n, p, tilt) => { for (let k = 0; k < n; k++) s.push(stroke('Proto', 90, zig(x0, x0 + 14 * MM, 350 + (k % 2) * 6, 120, 7), { p: env(p, 0.6), tilt, az: L }, 120)); };
      patch(60, 1, 0.22, 78); patch(420, 3, 0.22, 78); patch(780, 6, 0.22, 78);
      patch(1140, 1, 0.8, 74); patch(1140, 1, 0.2, 80);
      return s;
    },
  },
  // Tilt ladder (owner, 2026-10-06: test the slight angles too, not just flat): the same pressure from upright
  // to lying flat, vertical strokes, barrel leaning straight left so the side lies across the stroke.
  tiltladder: {
    size: [4400, 1300],
    paper: 'drawing_tooth',
    strokes() {
      const q = new URLSearchParams(location.search), MM = 20;
      const P = Number(q.get('p') || 0.5);
      const T = [30, 45, 55, 62, 68, 72, 76, 80, 84, 90];
      return T.map((t, i) => stroke('Proto', 50, line((6 + i * 21) * MM, 60 * MM, (6 + i * 21) * MM, 10 * MM), { p: P, tilt: t, az: 180 }, 80));
    },
  },
  // Like the owner's Proko close-up (2026-10-06, image 4): four tall side strokes drawn top to bottom with a
  // right-handed lean, then switchback scribbles. Same pencil throughout, only pressure and tilt change.
  prokoside: {
    size: [1000, 2000],
    paper: 'drawing_tooth',
    strokes() {
      const s = [], L = 200;   // barrel to the lower left of the hand: the tip edge is on the right
      const vert = (x, p, tilt, lenPx = 1100) => stroke(PENCIL, lenPx / 20, u => [x + 30 * Math.sin(u * 2.4), 1900 - u * lenPx], { p, tilt, az: L }, 90);
      s.push(vert(140, env(0.75, 0.6), 76));      // 3: firm, dark tip edge
      s.push(vert(390, env(0.45, 0.6), 80));      // 2: wide, softer
      s.push(vert(630, env(0.22, 0.6), 79));      // 1: light, soft
      s.push(vert(870, env(0.6, 0.5), 75));       // 4: curved, darker edge
      s.push(stroke(PENCIL, 120, zig(80, 700, 560, 140, 3.5), { p: env(0.55, 0.5), tilt: 74, az: L }, 110));
      s.push(stroke(PENCIL, 90, zig(60, 760, 240, 90, 6), { p: env(0.9, 0.5), tilt: 30, az: L }, 110));
      return s;
    },
  },
  // The owner's three Proko screenshots of 2026-11-13 (tasks/joybrush/research/proko_pencil_20261113), one sheet: six
  // pressure steps upright (1.jpg / 3.jpg), two upright S lines that fade, a tilted ribbon S and a tilted zigzag whose
  // dark edge swaps sides through the turns (3.jpg), three tall side strokes light / wide / firm (2.jpg), a firm upright
  // zigzag that thins to a hairline, a super light soft sweep, and two crossing side strokes (how passes build).
  proko: {
    size: [1000, 1700],
    paper: 'drawing_tooth',
    strokes() {
      const s = [], L = 200;
      [0.06, 0.14, 0.26, 0.42, 0.65, 1.0].forEach((p, i) =>
        s.push(stroke(PENCIL, 10, line(700, 1600 - i * 34, 900, 1560 - i * 34), { p: env(p, 0.5), tilt: 8, az: L }, 90)));
      s.push(stroke(PENCIL, 45, bez([180, 1620], [120, 1380], [420, 1700], [760, 1640]), { p: env(0.95, 0.05), tilt: 8, az: L }, 90));
      s.push(stroke(PENCIL, 50, bez([100, 1500], [80, 1220], [460, 1600], [640, 1360]), { p: env(0.85, 0.2), tilt: 10, az: L }, 90));
      s.push(stroke(PENCIL, 60, bez([60, 1180], [330, 980], [520, 1420], [800, 1080]), { p: env(0.55, 0.3), tilt: 58, az: L }, 80));
      s.push(stroke(PENCIL, 90, zig(80, 620, 900, 110, 3), { p: env(0.75, 0.4), tilt: 66, az: L }, 90));
      const vert = (x, p, tilt, lenPx = 560) => stroke(PENCIL, lenPx / 20, u => [x + 20 * Math.sin(u * 2.4), 680 - u * lenPx], { p, tilt, az: L }, 90);
      s.push(vert(110, env(0.2, 0.6), 79));
      s.push(vert(330, env(0.45, 0.6), 80));
      s.push(vert(540, env(0.8, 0.6), 76));
      s.push(stroke(PENCIL, 60, zig(640, 960, 620, 60, 5), { p: ramp(0.95, 0.03), tilt: 20, az: L }, 110));
      s.push(stroke(PENCIL, 40, bez([660, 520], [760, 470], [860, 480], [980, 380]), { p: ramp(0.3, 0.03), tilt: 70, az: L }, 70));
      s.push(stroke(PENCIL, 16, line(680, 330, 960, 110), { p: env(0.5, 0.5), tilt: 74, az: L }, 90));
      s.push(stroke(PENCIL, 16, line(680, 110, 960, 330), { p: env(0.5, 0.5), tilt: 74, az: L - 90 }, 90));
      s.push(stroke(PENCIL, 140, zig(700, 960, 800, 30, 9), { p: env(1.0, 0.6), tilt: 45, az: L }, 120));
      return s;
    },
  },
  // The pencil takes a colour (the owner, 2026-11-13). One pencil (?stick=): black graphite first, then red, blue,
  // yellow and green, each a firm upright line, a tilted side stroke and a light one; yellow and blue side strokes
  // crossing (they should read green where both lie); a mid grey and a white pencil over a dark graphite patch; red
  // over graphite and graphite over red.
  pencilcolour: {
    size: [1200, 1000],
    paper: 'drawing_tooth',
    strokes() {
      const s = [], L = 200;
      const COL = [null, [0.80, 0.12, 0.10], [0.12, 0.25, 0.75], [0.95, 0.80, 0.10], [0.10, 0.55, 0.25]];
      const dry = (st, color) => (color ? { ...st, color } : st);
      COL.forEach((c, i) => {
        const y = 940 - i * 110;
        s.push(dry(stroke(PENCIL, 16, line(40, y, 360, y - 30), { p: env(0.9, 0.3), tilt: 8, az: L }, 90), c));
        s.push(dry(stroke(PENCIL, 16, line(420, y, 740, y - 30), { p: env(0.7, 0.5), tilt: 74, az: L - 90 }, 90), c));
        s.push(dry(stroke(PENCIL, 16, line(820, y, 1140, y - 30), { p: env(0.25, 0.5), tilt: 74, az: L - 90 }, 90), c));
      });
      // Yellow then blue, crossing.
      s.push(dry(stroke(PENCIL, 18, line(60, 360, 400, 160), { p: 0.7, tilt: 74, az: L }, 90), COL[3]));
      s.push(dry(stroke(PENCIL, 18, line(60, 160, 400, 360), { p: 0.7, tilt: 74, az: L - 90 }, 90), COL[2]));
      // A dark graphite patch, then a mid grey and a white pencil across it.
      s.push(stroke(PENCIL, 200, zigzag(480, 150, 300, 220, 14), { p: 0.9, tilt: 70, az: L }, 120));
      s.push(dry(stroke(PENCIL, 20, line(440, 320, 820, 300), { p: 0.9, tilt: 20, az: L }, 90), [0.5, 0.5, 0.5]));
      s.push(dry(stroke(PENCIL, 20, line(440, 220, 820, 200), { p: 0.9, tilt: 20, az: L }, 90), [1, 1, 1]));
      // Red over graphite, graphite over red.
      s.push(stroke(PENCIL, 12, line(880, 360, 1140, 340), { p: 0.8, tilt: 72, az: L - 90 }, 90));
      s.push(dry(stroke(PENCIL, 10, line(1000, 400, 1020, 180), { p: 0.8, tilt: 72, az: L }, 90), COL[1]));
      s.push(dry(stroke(PENCIL, 12, line(880, 240, 1140, 220), { p: 0.8, tilt: 72, az: L - 90 }, 90), COL[1]));
      s.push(stroke(PENCIL, 5, line(920, 280, 940, 180), { p: 0.8, tilt: 72, az: L }, 90));
      return s;
    },
  },
  // The curated brush set's contact sheets (brush lane, 2026-11-13; tasks/joybrush/reviews/BRUSH_SET_20261113.png is
  // composed from these by tasks/joybrush/lead-scripts/brush_set_sheet.py, which adds the names). One cell a brush
  // (800 x 400 doc px, two across, table order, or ?tools=a,b,c), each the same marks: an S-curve whose pressure
  // lands, holds and lifts, and under it a line from a feather touch to full pressure. A brush that works on paint
  // already there (clear watercolour brushes, the fan blender, the scraper) gets a ground laid first.
  setwet: {
    size: [1600, 3600],
    paper: 'cold_press',
    strokes() {
      const q = new URLSearchParams(location.search), s = [], L = -45, cw = 800, ch = 600;
      const names = (q.get('tools') || Object.keys(SET_TOOLS.wet).join(',')).split(',');
      const H = Math.ceil(names.length / 2) * ch;
      const COL = [[0.16, 0.34, 0.72], [0.78, 0.22, 0.30], [0.10, 0.48, 0.45], [0.82, 0.55, 0.14]];
      const wet = (tool, color, st) => ({ ...st, kind: 'wet', tool, color, wetness: 3 });
      const scurve = (x0, yT) => bez([x0 + 120, yT - 190], [x0 + 320, yT - 60], [x0 + 460, yT - 330], [x0 + 680, yT - 170]);
      names.forEach((n, i) => {
        const x0 = (i % 2) * cw, yT = H - Math.floor(i / 2) * ch, c = COL[i % COL.length];
        if (SET_TOOLS.wet[n] && SET_TOOLS.wet[n].clear) {
          s.push(wet('Wash', c, stroke('Wash', 34, line(x0 + 140, yT - 200, x0 + 660, yT - 200), { p: 0.85, tilt: 30, az: L }, 60)));
          s.push(wet('Wash', c, stroke('Wash', 34, line(x0 + 660, yT - 320, x0 + 140, yT - 320), { p: 0.85, tilt: 30, az: L }, 60)));
          s.push({ wait: 5 });
          s.push(wet(n, c, stroke(n, 36, bez([x0 + 160, yT - 120], [x0 + 320, yT - 480], [x0 + 480, yT - 40], [x0 + 640, yT - 400]), { p: env(0.85, 0.4), tilt: 30, az: L }, 45)));
          return;
        }
        s.push(wet(n, c, stroke(n, 38, scurve(x0, yT), { p: env(0.9, 0.15), tilt: 30, az: L }, 45)));
        s.push(wet(n, c, stroke(n, 32, line(x0 + 120, yT - 450, x0 + 680, yT - 440), { p: ramp(0.06, 1.0), tilt: 25, az: L }, 45)));
      });
      s.push({ wait: Number(q.get('dryS') || 40) });
      return s;
    },
  },
  setoil: {
    size: [1600, 2800],
    paper: 'canvas_linen',
    strokes() {
      const q = new URLSearchParams(location.search), s = [], L = -60, cw = 800, ch = 400;
      const names = (q.get('tools') || Object.keys(SET_TOOLS.paste).join(',')).split(',');
      const H = Math.ceil(names.length / 2) * ch;
      const COL = [[0.78, 0.16, 0.12], [0.14, 0.24, 0.60], [0.85, 0.62, 0.16], [0.12, 0.44, 0.30]], WHITE = [0.93, 0.91, 0.86];
      const GROUND = { 'Fan blender': 1, 'Scraper': 1 };
      const paste = (tool, color, st) => ({ ...st, kind: 'paste', tool, color });
      const scurve = (x0, yT) => bez([x0 + 60, yT - 150], [x0 + 300, yT + 30], [x0 + 480, yT - 330], [x0 + 740, yT - 110]);
      names.forEach((n, i) => {
        const x0 = (i % 2) * cw, yT = H - Math.floor(i / 2) * ch, c = COL[i % COL.length];
        if (GROUND[n]) {
          // Two bands of wet paint, one above the other, for the brush to work across.
          s.push(paste('Oil flat', COL[(i + 1) % 4], stroke('Oil flat', 34, line(x0 + 70, yT - 120, x0 + 730, yT - 120), { p: 0.85, tilt: 30, az: L }, 60)));
          s.push(paste('Oil flat', COL[(i + 2) % 4], stroke('Oil flat', 34, line(x0 + 730, yT - 250, x0 + 70, yT - 250), { p: 0.85, tilt: 30, az: L }, 60)));
          s.push(paste(n, WHITE, stroke(n, 60, zig(x0 + 110, x0 + 690, yT - 185, 110, 3), { p: 0.9, tilt: 50, az: L }, 70)));
          return;
        }
        s.push(paste(n, c, stroke(n, 38, scurve(x0, yT), { p: env(0.9, 0.2), tilt: 35, az: L }, 50)));
        s.push(paste(n, COL[(i + 2) % 4], stroke(n, 32, line(x0 + 60, yT - 330, x0 + 740, yT - 315), { p: ramp(0.08, 1.0), tilt: 30, az: L }, 50)));
      });
      return s;
    },
  },
  setdry: {
    size: [1600, 2000],
    paper: 'drawing_tooth',
    strokes() {
      const q = new URLSearchParams(location.search), s = [], L = 200, cw = 800, ch = 400;
      const names = (q.get('tools') || Object.keys(SET_TOOLS.dry).join(',')).split(',');
      const H = Math.ceil(names.length / 2) * ch;
      const INK = [[0.75, 0.15, 0.12], [0.15, 0.3, 0.7], [0.1, 0.5, 0.3], [0.55, 0.3, 0.1]];
      names.forEach((n, i) => {
        const x0 = (i % 2) * cw, yT = H - Math.floor(i / 2) * ch;
        s.push(stroke(n, 38, bez([x0 + 60, yT - 120], [x0 + 300, yT + 10], [x0 + 480, yT - 250], [x0 + 740, yT - 90]), { p: env(0.9, 0.1), tilt: 8, az: L }, 90));
        s.push(stroke(n, 32, line(x0 + 60, yT - 215, x0 + 740, yT - 200), { p: ramp(0.05, 1.0), tilt: 10, az: L }, 90));
        s.push(stroke(n, 32, line(x0 + 80, yT - 285, x0 + 720, yT - 270), { p: env(0.6, 0.5), tilt: 76, az: L - 90 }, 90));
        s.push({ ...stroke(n, 32, line(x0 + 80, yT - 355, x0 + 720, yT - 340), { p: env(0.7, 0.5), tilt: 76, az: L - 90 }, 90), color: INK[i % 4] });
      });
      return s;
    },
  },
  // Pressure ladders for measuring (2026-10-06): upright lines and side strokes, vertical, 30 mm long.
  // Side strokes lean straight left (az 180°) so the side lies across the stroke: width = contact length.
  ladder: {
    size: [3200, 1500],
    strokes() {
      const s = [], MM = 20;
      const P = [0.03, 0.06, 0.1, 0.2, 0.35, 0.5, 0.7, 1.0];
      P.forEach((p, i) => s.push(stroke('Proto', 30, line((8 + i * 12) * MM, 70 * MM, (8 + i * 12) * MM, 40 * MM), { p, tilt: 6, az: 180 }, 70)));
      const PS = [0.05, 0.15, 0.35, 0.6, 1.0];
      const sideTilt = Number(new URLSearchParams(location.search).get('sidetilt') || 84);
      PS.forEach((p, i) => s.push(stroke('Proto', 30, line((30 + i * 30) * MM, 34 * MM, (30 + i * 30) * MM, 4 * MM), { p, tilt: sideTilt, az: 180 }, 70)));
      return s;
    },
  },
  // The owner's impasto references (2026-10-06): thick knife loads with colour variation and lumps, a
  // scraped-off area where the canvas takes over, scraper lines cut through, a flat brush pulled out of the
  // edge into broken bristle fingers, and paint piled where strokes lift.
  impasto: {
    size: [1400, 1100],
    paper: 'canvas_linen',
    strokes() {
      const s = [], L = -60, MM = 20;
      const paste = (tool, color, len, path, o, speed = 60, dirty = false) => ({ ...stroke(tool, len, path, o, speed), kind: 'paste', color, dirty });
      const BL = [0.20, 0.32, 0.72];
      for (let k = 0; k < 4; k++)
        s.push(paste('Palette knife 1', BL, 40, bez([(8 + k * 3) * MM, (48 - k * 7) * MM], [(22 + k * 2) * MM, (52 - k * 7) * MM], [(36 + k) * MM, (40 - k * 7) * MM], [(50 + k * 2) * MM, (44 - k * 7) * MM]), { p: 0.55, tilt: 50, az: L }, 45));
      // scrape a band off, hard: the canvas weave should come up through the thin paint
      s.push(paste('Palette knife 1', BL, 30, line(14 * MM, 24 * MM, 44 * MM, 27 * MM), { p: 1.0, tilt: 50, az: L }, 45, true));
      // scraper lines through the wet paint
      s.push(paste('Scraper', BL, 40, bez([12 * MM, 46 * MM], [24 * MM, 36 * MM], [34 * MM, 30 * MM], [48 * MM, 20 * MM]), { p: 0.8, tilt: 30, az: L }, 60));
      s.push(paste('Scraper', BL, 40, bez([20 * MM, 50 * MM], [30 * MM, 42 * MM], [42 * MM, 40 * MM], [54 * MM, 30 * MM]), { p: 0.8, tilt: 30, az: L }, 60));
      // a clean flat brush pulled out of the paint's edge to the right: broken bristle fingers
      for (let k = 0; k < 3; k++)
        s.push(paste('Oil flat', BL, 30, line(50 * MM, (40 - k * 6) * MM, 66 * MM, (38 - k * 6) * MM), { p: ramp(0.8, 0.2), tilt: 30, az: L }, 70, true));
      // colour: orange and yellow knife strokes pulled over each other while wet
      s.push(paste('Palette knife 1', [0.95, 0.55, 0.15], 30, line(8 * MM, 10 * MM, 34 * MM, 12 * MM), { p: 0.5, tilt: 50, az: L }, 45));
      s.push(paste('Palette knife 1', [0.98, 0.85, 0.20], 30, line(20 * MM, 6 * MM, 46 * MM, 9 * MM), { p: 0.5, tilt: 50, az: L }, 45));
      return s;
    },
  },
  roundtwo: {
    size: [800, 400], paper: 'canvas_linen',
    strokes() {
      const st = { ...stroke('Oil round', 30, line(100, 200, 700, 200), { p: 1.0, tilt: 30, az: -60 }, 60), kind: 'paste', color: [0.14, 0.2, 0.58], belly: [0.95, 0.88, 0.70] };
      const q = new URLSearchParams(location.search);
      if (q.get('cut')) st.samples = st.samples.slice(0, Number(q.get('cut')));
      return [st];
    },
  },
  // Oil and knife (2026-10-06): wet-in-wet strokes, a clean brush pulled across them (it picks the colours
  // up and streaks them on), the same brush pressed harder (its belly shows what wicked up), a knife smear,
  // a round stroke, and a fan blender softening an edge.
  oil: {
    size: [1400, 1000],
    paper: 'canvas_linen',
    strokes() {
      const s = [], L = -60, MM = 20;
      const paste = (tool, color, len, path, o, speed = 60, dirty = false) => ({ ...stroke(tool, len, path, o, speed), kind: 'paste', color, dirty });
      const OC = [0.80, 0.58, 0.22], RD = [0.78, 0.14, 0.10], UB = [0.14, 0.20, 0.58], WH = [0.95, 0.94, 0.90], GR = [0.10, 0.42, 0.32];
      [OC, RD, UB].forEach((c, i) =>
        s.push(paste('Oil flat', c, 40, line((6 + i * 7) * MM, 44 * MM, (6 + i * 7) * MM, 14 * MM), { p: 0.7, tilt: 30, az: L })));
      s.push(paste('Oil flat', WH, 40, line(3 * MM, 38 * MM, 30 * MM, 36 * MM), { p: 0.6, tilt: 30, az: L }));
      s.push(paste('Oil flat', WH, 40, line(3 * MM, 26 * MM, 30 * MM, 24 * MM), { p: 1.0, tilt: 45, az: L }, 60, true));
      s.push(paste('Palette knife 1', WH, 30, line(36 * MM, 40 * MM, 64 * MM, 34 * MM), { p: 0.8, tilt: 50, az: L }, 50));
      s.push(paste('Palette knife 1', GR, 26, line(40 * MM, 26 * MM, 62 * MM, 30 * MM), { p: 0.6, tilt: 50, az: L }, 50));
      s.push(paste('Oil round', RD, 40, bez([36 * MM, 18 * MM], [44 * MM, 6 * MM], [54 * MM, 22 * MM], [64 * MM, 8 * MM]), { p: env(1.0, 0.3), tilt: 25, az: L }));
      s.push(paste('Fan blender', WH, 30, zigzag(4 * MM, 10 * MM, 26 * MM, 3 * MM, 3), { p: 0.35, tilt: 40, az: L }, 80, false));
      // Two-colour load (tip red, belly cream): a light stroke shows the tip, pressing brings the belly in.
      const tw = paste('Oil flat', RD, 30, line(36 * MM, 47 * MM, 50 * MM, 47 * MM), { p: 0.7, tilt: 30, az: L });
      tw.belly = [0.95, 0.88, 0.70];
      const tr = paste('Oil round', UB, 30, line(52 * MM, 47 * MM, 67 * MM, 47 * MM), { p: ramp(0.1, 1.0), tilt: 30, az: L });
      tr.belly = [0.95, 0.88, 0.70];
      s.push(tw, tr);
      return s;
    },
  },
  // Tilt: three washes, then the paper tilted 20° (toward the bottom) for 12 s, then levelled to dry.
  tilt: {
    size: [1200, 900],
    paper: 'cold_press',
    strokes() {
      const s = [], L = -45, MM = 20;
      const wet = (tool, color, len, path, o, speed = 45) => ({ ...stroke(tool, len, path, o, speed), kind: 'wet', color });
      s.push(wet('Wash', [0.22, 0.38, 0.75], 60, zigzag(4 * MM, 26 * MM, 22 * MM, 12 * MM, 3), { p: 0.9, tilt: 30, az: L }, 60));
      s.push(wet('Wash', [0.85, 0.35, 0.45], 60, zigzag(30 * MM, 26 * MM, 22 * MM, 12 * MM, 3), { p: 0.9, tilt: 30, az: L }, 60));
      s.push({ tiltDeg: 20, tiltDir: [0, -1] }, { wait: 12 }, { tiltDeg: 0, tiltDir: [0, 0] }, { wait: 150 });
      return s;
    },
  },
  // The owner's wet behaviours (2026-10-06): wet meets wet softly, wet meets dry with a hard pooled edge,
  // doubling back over a wet stroke mingles, water dropped into a half-dry wash blooms.
  mingle: {
    size: [1400, 1100],
    paper: 'cold_press',
    strokes() {
      const s = [], L = -45, MM = 20;
      const wet = (tool, color, len, path, o, speed = 45) => ({ ...stroke(tool, len, path, o, speed), kind: 'wet', color });
      const UB = [0.22, 0.38, 0.75], RS = [0.85, 0.35, 0.45], YO = [0.90, 0.72, 0.25], TE = [0.12, 0.48, 0.52];
      // 1. wet into wet: blue wash, red touching it at once
      s.push(wet('Wash', UB, 60, zigzag(4 * MM, 40 * MM, 24 * MM, 12 * MM, 3), { p: 0.85, tilt: 30, az: L }, 60));
      s.push(wet('Wash', RS, 60, zigzag(26 * MM, 40 * MM, 22 * MM, 12 * MM, 3), { p: 0.85, tilt: 30, az: L }, 60));
      // 2. wet against dry: yellow wash, left to dry, then teal laid half over it
      s.push(wet('Wash', YO, 60, zigzag(4 * MM, 4 * MM, 24 * MM, 12 * MM, 3), { p: 0.85, tilt: 30, az: L }, 60));
      s.push({ wait: 120 });
      s.push(wet('Wash', TE, 60, zigzag(20 * MM, 8 * MM, 24 * MM, 12 * MM, 3), { p: 0.85, tilt: 30, az: L }, 60));
      // 3. doubled back over itself while wet
      s.push(wet('Round', RS, 80, zigzag(50 * MM, 4 * MM, 16 * MM, 16 * MM, 4), { p: 0.8, tilt: 30, az: L }, 60));
      // 4. bloom: a blue wash left to half-dry, then clear water touched into it
      s.push(wet('Wash', UB, 60, zigzag(50 * MM, 32 * MM, 16 * MM, 18 * MM, 3), { p: 0.85, tilt: 30, az: L }, 60));
      s.push({ wait: 25 });
      s.push(wet('Water', UB, 8, line(56 * MM, 42 * MM, 60 * MM, 41 * MM), { p: env(0.9, 0.6), tilt: 20, az: L }, 25));
      s.push({ wait: 160 });
      return s;
    },
  },
  // Like the owner's reference swatches (2026-10-06): one loaded brush per stroke, left to right, the hand
  // easing in and out; plus a long stroke that runs dry, and a stroke doubled back over itself.
  swatch: {
    size: [1400, 1500],
    paper: 'cold_press',
    strokes() {
      const s = [], L = -45, MM = 20;
      const wet = (tool, color, len, path, o, speed = 45) => ({ ...stroke(tool, len, path, o, speed), kind: 'wet', color });
      const cols = [[0.52, 0.66, 0.50], [0.76, 0.62, 0.32], [0.86, 0.62, 0.62], [0.78, 0.42, 0.30], [0.55, 0.57, 0.60]];
      cols.forEach((c, i) => {
        const y = (68 - i * 11) * MM;
        const wob = u => Math.sin(u * 7 + i) * 0.6 * MM;
        s.push(wet('Wash', c, 52, u => [(8 + 50 * u) * MM, y + wob(u)], { p: env(0.85, 0.5), tilt: 35, az: L }, 55));
      });
      // A long round stroke that runs out of water: dark pooled start, fading, breaking up at the end.
      s.push(wet('Round', [0.20, 0.42, 0.78], 110, u => [(66 + 0 * u) * MM, (68 - 60 * u) * MM], { p: env(0.9, 0.6), tilt: 30, az: L }, 45));
      // Doubled back: down, then back up beside and over the first pass while it is still wet.
      s.push(wet('Round', [0.10, 0.45, 0.50], 60, zigzag(8 * MM, 4 * MM, 50 * MM, 10 * MM, 2), { p: 0.8, tilt: 30, az: L }, 50));
      s.push({ wait: 150 });
      return s;
    },
  },
  // Fast flicks as a real pen reports them (few points per stroke). Left: points joined straight (the
  // faceting the owner saw). Right: the same points through the spline. Same samples, nothing smoothed.
  flick: {
    size: [1000, 600],
    strokes() {
      const s = [];
      const sparse = (cx, cy, r, n, spline) => {
        const st = stroke('Proto', 1, u => [cx + r * Math.cos(u * 5.6), cy + r * Math.sin(u * 5.6)], { p: env(0.9, 0.4), tilt: 8, az: -45 });
        st.samples = st.samples.filter((_, i) => i % Math.ceil(st.samples.length / n) === 0);
        st.spline = spline;
        return st;
      };
      const sCurve = (x0, spline) => {
        const st = stroke('Proto', 1, bez([x0, 120], [x0 + 260, 120], [x0 - 60, 520], [x0 + 260, 500]), { p: env(1, 0.3), tilt: 8, az: -45 });
        st.samples = st.samples.filter((_, i) => i % Math.ceil(st.samples.length / 10) === 0);
        st.spline = spline;
        return st;
      };
      s.push(sparse(250, 300, 150, 14, false), sparse(750, 300, 150, 14, true));
      s.push(sCurve(80, false), sCurve(580, true));
      return s;
    },
  },
  // One stroke left to dry for ?wait= seconds: the drying sequence frame by frame.
  drop: {
    size: [700, 400],
    paper: 'cold_press',
    strokes() {
      const q = new URLSearchParams(location.search), UB = [0.22, 0.30, 0.72];
      const wet = (tool, color, len, path, o, speed = 40) => ({ ...stroke(tool, len, path, o, speed), kind: 'wet', color });
      return [wet('Round', UB, 24, line(80, 200, 600, 220), { p: env(1.0, 0.5), tilt: 20, az: -45 }), { wait: Number(q.get('wait') || 0) }];
    },
  },
  // Watercolour (2026-10-06): the classic behaviours, each from the same engine with only brush/paint changed.
  wash: {
    size: [1400, 1000],
    paper: 'cold_press',
    strokes() {
      const s = [], L = -45, MM = 20;
      const UB = [0.22, 0.30, 0.72], SI = [0.62, 0.30, 0.16], YE = [0.96, 0.80, 0.18], AL = [0.72, 0.10, 0.22];
      const wet = (tool, color, len, path, o, speed = 40) => ({ ...stroke(tool, len, path, o, speed), kind: 'wet', color });
      // A: single round strokes, light to firm
      [0.3, 0.6, 1.0].forEach((p, i) =>
        s.push(wet('Round', UB, 18, line((4 + i * 22) * MM, 46 * MM, (20 + i * 22) * MM, 44 * MM), { p: env(p, 0.4), tilt: 20, az: L })));
      // B: a flat wash in overlapping bands
      for (let k = 0; k < 4; k++)
        s.push(wet('Wash', UB, 26, line(4 * MM, (38 - k * 2.6) * MM, 30 * MM, (38 - k * 2.6) * MM), { p: 0.8, tilt: 30, az: L }, 45));
      // C: wet-in-wet: clear water, then colour dropped in while it is wet
      s.push(wet('Water', UB, 160, zigzag(38 * MM, 28 * MM, 26 * MM, 12 * MM, 6), { p: 0.85, tilt: 30, az: L }, 70));
      s.push(wet('Round', AL, 14, bez([44 * MM, 34 * MM], [50 * MM, 38 * MM], [56 * MM, 30 * MM], [60 * MM, 35 * MM]), { p: env(0.9, 0.5), tilt: 20, az: L }));
      // D: glaze: yellow dries, then blue crosses it
      s.push(wet('Wash', YE, 60, zigzag(4 * MM, 14 * MM, 18 * MM, 8 * MM, 3), { p: 0.8, tilt: 30, az: L }, 45));
      s.push({ wait: 70 });
      s.push(wet('Round', UB, 26, line(2 * MM, 15 * MM, 26 * MM, 23 * MM), { p: env(1.0, 0.5), tilt: 25, az: L }));
      // E: dry brush: a nearly empty brush dragged fast over the tooth
      s.push(wet('Dry brush', SI, 30, line(30 * MM, 18 * MM, 64 * MM, 20 * MM), { p: 0.9, tilt: 45, az: L }, 120));
      // F: bloom: a blue wash, left to half-dry, then water touched in
      s.push(wet('Wash', UB, 60, zigzag(32 * MM, 3 * MM, 20 * MM, 9 * MM, 3), { p: 0.85, tilt: 30, az: L }, 45));
      s.push({ wait: 9 });
      s.push(wet('Water', UB, 6, line(40 * MM, 7 * MM, 44 * MM, 8 * MM), { p: env(0.9, 0.5), tilt: 20, az: L }, 30));
      s.push({ wait: 90 });
      return s;
    },
  },
  // The owner's scratch pad (2026-10-06): many overlapping scribbles in one patch, mixed pressure and tilt.
  // Layering must only ever darken toward the tooth's limit, never whiten or block up.
  scribble: {
    size: [700, 500],
    strokes() {
      const s = [], L = -45;
      for (let k = 0; k < 24; k++) {
        const y0 = 120 + (k % 6) * 30, tilt = [8, 30, 52, 64][k % 4], p = [0.35, 0.7, 1.0, 0.55][(k >> 2) % 4];
        s.push(stroke('Proto', 120, zig(120 + (k % 3) * 20, 580, y0 + 80, 70 + (k % 5) * 10, 5 + (k % 3)), { p: env(p, 0.4), tilt, az: L }, 120));
      }
      return s;
    },
  },
  // Laid out like the owner's Infinite Painter "Proto pencil" screenshot (2026-10-06): every mark is the
  // same pencil with no slider touched; only pressure, tilt and lean change.
  proto: {
    size: [1000, 1500],
    strokes() {
      const s = [], L = -45;   // right-handed lean: barrel toward lower right
      s.push(stroke(PENCIL, 45, bez([185, 1245], [150, 1370], [420, 1080], [720, 1330]), { p: env(0.95, 0.1), tilt: 8, az: L }, 90));
      s.push(stroke(PENCIL, 50, bez([125, 1085], [60, 880], [480, 1000], [800, 1160]), { p: env(1.0, 0.25), tilt: 6, az: L }, 90));
      s.push(stroke(PENCIL, 60, bez([60, 930], [330, 660], [520, 1120], [780, 760]), { p: env(0.5, 0.3), tilt: 52, az: L }, 80));
      s.push(stroke(PENCIL, 70, bez([40, 520], [420, 300], [200, 980], [680, 560]), { p: env(0.65, 0.4), tilt: 66, az: L }, 80));
      s.push(stroke(PENCIL, 70, zig(260, 760, 300, 120, 3.5), { p: env(0.75, 0.4), tilt: 67, az: L }, 90));
      s.push(stroke(PENCIL, 40, zig(740, 900, 170, 70, 4), { p: env(0.9, 0.5), tilt: 64, az: L }, 90));
      [0.05, 0.12, 0.25, 0.45, 0.7, 1.0].forEach((p, i) =>
        s.push(stroke(PENCIL, 12, line(750, 1010 - i * 34, 900 + i * 12, 960 - i * 40), { p: env(p, 0.4), tilt: 7, az: L }, 90)));
      s.push(stroke(PENCIL, 50, bez([60, 70], [160, 300], [300, 160], [440, 420]), { p: env(0.12, 0.6), tilt: 70, az: L }, 60));
      [0.15, 0.6, 0.9].forEach((p, i) =>
        s.push(stroke(PENCIL, 5, line(110, 470 - i * 30, 175, 430 - i * 30), { p: env(p, 0.3), tilt: 8, az: L }, 70)));
      // Soft shading: a tilted sweep that eases from firm to a feather touch fans out wide and faint.
      s.push(stroke(PENCIL, 45, bez([520, 1460], [640, 1400], [760, 1420], [960, 1300]), { p: ramp(0.55, 0.04), tilt: 68, az: L }, 70));
      return s;
    },
  },
  pencil: {
    size: [1800, 1500],
    rows: [
      'HB upright: pressure 0 → 1 (width grows a little, darkness and grain fill a lot)',
      'HB upright pressure ladder 0.1 · 0.25 · 0.4 · 0.6 · 0.8 · 1.0',
      'HB pressure 0.5, tilt upright → 75° → upright (angle sets size)',
      'HB side shading, tilt 72°: light (0.3) and firm (0.8)',
      'Woodless 8B, nearly flat (76°): light and firm',
      'Soft 6B lines, then a light woodless pass across them (subtle smudge)',
    ],
    strokes(pxPerMm = MM) {
      const s = [];
      const top = 1500 - 6 * MM;
      const row = i => top - i * 12 * MM;
      s.push(stroke('HB', 75, line(5 * MM, row(0), 85 * MM, row(0)), { p: ramp(0.02, 1), tilt: 4, az: -60 }));
      [0.1, 0.25, 0.4, 0.6, 0.8, 1.0].forEach((p, i) =>
        s.push(stroke('HB', 9, line((8 + i * 13) * MM, row(1) + 4 * MM, (12 + i * 13) * MM, row(1) - 5 * MM), { p, tilt: 4, az: -60 })));
      s.push(stroke('HB', 75, line(5 * MM, row(2), 85 * MM, row(2)), { p: 0.5, tilt: hill(2, 75), az: -70 }));
      s.push(stroke('HB', 400, zigzag(6 * MM, row(3) - 4 * MM, 34 * MM, 8 * MM, 14), { p: 0.3, tilt: 72, az: -65 }, 120));
      s.push(stroke('HB', 400, zigzag(48 * MM, row(3) - 4 * MM, 34 * MM, 8 * MM, 14), { p: 0.8, tilt: 72, az: -65 }, 120));
      s.push(stroke('Woodless 8B', 300, zigzag(6 * MM, row(4) - 3 * MM, 34 * MM, 6 * MM, 8), { p: 0.3, tilt: 76, az: -80 }, 120));
      s.push(stroke('Woodless 8B', 300, zigzag(48 * MM, row(4) - 3 * MM, 34 * MM, 6 * MM, 8), { p: 0.85, tilt: 76, az: -80 }, 120));
      for (let i = 0; i < 6; i++)
        s.push(stroke('6B', 9, line((10 + i * 12) * MM, row(5) + 4 * MM, (14 + i * 12) * MM, row(5) - 4 * MM), { p: 0.9, tilt: 5, az: -60 }));
      s.push(stroke('Woodless 8B', 75, line(5 * MM, row(5) + 1 * MM, 85 * MM, row(5) - 1 * MM), { p: 0.25, tilt: 72, az: -90 }, 60));
      return s;
    },
  },
};
