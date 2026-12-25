// The real paint beside the quick line that stands in for it while a held shape is dragged (JB-2.11c, ShapeDraft.kt).
//   EVAL=joybrush/tools/standin_measure.js node joybrush/tools/media_render.js out.png "test=heldline&tool=2B&kind=dry&rgb=0,0,0"
// &gap=25 sets the lines 25 mm apart instead of 10, for a wide brush.
// Per press: the paint's width in document px (where it is half as strong as its own middle), its mean colour across the
// middle half of that width, and how much of the paper it hides there (1 = all), judged from the paint's full colour.
const { STICKS, stickContact, stickInk } = await import('./js/stick.js');
const { opaquePaint } = await import('./js/paste.js');
const q = new URLSearchParams(location.search), MM = 20, tool = q.get('tool') || 'Proto Pencil', kind = q.get('kind') || 'dry';
const rgb = (q.get('rgb') || '0.69,0.165,0.118').split(',').map(Number);
const srgb = v => (v <= 0.0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1 / 2.4) - 0.055);
let full;
if (kind === 'dry') { const ink = stickInk(rgb, STICKS[tool].rInf); full = ink.tint ? rgb : [ink.flakeR, ink.flakeR, ink.flakeR].map(srgb); }
else { const o = opaquePaint(rgb); full = o.K.map((k, i) => { const r = k / (Array.isArray(o.S) ? o.S[i] : o.S); return srgb(1 + r - Math.sqrt(r * r + 2 * r)); }); }
full = full.map(v => Math.round(v * 255));
const GAP = Number(q.get('gap') || 10), reach = GAP * 9;
const paper = window.__rgb(4, 4, 60, 24), far = c => Math.hypot(...c.map((v, i) => v - paper[i]));
const out = { tool, tilt: Number(q.get('tilt') || 0), paper: paper.map(Math.round), full, at: [] };
[0.2, 0.35, 0.5, 0.75, 1].forEach((p, i) => {
  const y = (GAP * (5 - i) + 4) * MM, row = [];
  for (let d = -reach; d < reach; d++) row.push(far(window.__rgb(15 * MM, y + d, 35 * MM, y + d + 1)));
  const top = [...row].sort((a, b) => b - a).slice(0, 5)[4];
  let a = row.findIndex(v => v > top / 2), b = row.length - 1 - [...row].reverse().findIndex(v => v > top / 2);
  const w = b - a + 1, mid = y - reach + (a + b + 1) / 2;
  const c = window.__rgb(15 * MM, mid - w / 4, 35 * MM, mid + w / 4);
  const e = { p, wide: w, rgb: c.map(Math.round), hides: +(far(c) / far(full)).toFixed(2) };
  if (kind === 'dry') { const s = stickContact(STICKS[tool], out.tilt * Math.PI / 180, p, { toothMm: 0.05 }) || {}; e.line = Math.round(Math.min(Math.max(2 * s.R0, s.xMax - s.R0), 2 * s.H) * MM); }
  out.at.push(e);
});
return out;
