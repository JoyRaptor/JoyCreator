# Oil: thick paint heaped ahead and squeezed at the sides (OIL-KNIFE ledger E2), 2026-12-04

Branch `claude/oil-heap-e2`, from `joy-creator` e8b5609c4.

## What was missing
When a hair brush (Oil round, Oil flat, All-round...) crossed thick wet paint, it only picked the paint up into the brush
and, since 11-13, pulled its colour along. The paint's body never moved, so no heap built up ahead of the brush and no ridge
stood at its sides. The owner on 11-11: "if thick the paint would be pulled as something went across".

## What changed
- `joybrush/shaders/media/jb_paste_dab.frag`: a new term, `u_heap`. Wet paint standing above the brush's underside is pushed.
  Each step a share of it moves ahead by the brush's step. On average that is half the brush's speed (as in the IMPaSTo
  paper), and what the front pushes keeps being pushed, so it gathers into a bow wave that stays where the brush stops.
  Near the sides it is squeezed outward into a ridge. Colour moves with the thickness. Each pixel gives by its own place
  and its own paint, and the pixel it goes to reads exactly that, so paint is not created. The brush's own cells are not
  touched, which keeps the patent guards. Thin paint, and strokes on bare canvas, are unchanged.
- `Paste.kt`: `PasteBrush.heap` / `heapNow`. It is 1 on the six brushes that pull (All-round, Oil flat, Oil round, Impasto
  flat, Filbert, Oil liner). It is never on a blade, the trowel (Palette knife 1) or the Fan blender.
- Brush settings: **Thick paint: Heaped up / Picked up flat**. The old behaviour is one tap away.
- `PasteFootprint`: a heaping brush's rectangle reaches a step ahead and 15 % of its half-width past its sides, so pushed
  paint is not cut off in squares. Every other brush's rectangle is unchanged, to the bit. The GPU rectangle checker's copy
  (`tools/media_paste_rect_parity_check.js`) follows. Its brush parser had failed on fields added since 10-31 (pull, vary);
  it now skips fields that do not move the footprint.
- The lab (`lab/media/js/engine.js`, `paste.js`) carries the same uniform and table, and the golden file is regenerated.
- Bench extra `jb_paste_heap` (0..1), for the phone A/B.

## The test that failed first
Lab sheet `oilheap`: a thick wet blue patch, then a yellow stroke from bare canvas into it that stops in the middle.
`node joybrush/tools/oil_heap_check.js "<brush>"` reads the paint's thickness. It compares the band just outside the
stroke's sides and the band just past where it stopped with the same bands drawn with the heap off. It passes at 15 %
thicker.

Before (old code; the first version of the check compared against the untouched patch):
```
Oil round  flankRatio 0.99  aheadRatio 1.055  pass false
Oil flat   flankRatio 0.869 aheadRatio 1.03   pass false
All-round  flankRatio 0.983 aheadRatio 0.994  pass false
```
After (on against off, same sheet):
```
Oil round   flankRatio 1.302 aheadRatio 1.273 pass true
Oil flat    flankRatio 1.17  aheadRatio 1.263 pass true
All-round   flankRatio 1.444 aheadRatio 1.492 pass true
Filbert     flankRatio 1.158 aheadRatio 1.41  pass true
Impasto flat flankRatio 1.436 aheadRatio 1.014 (lays its own paint thicker than this patch, so it rides over it: no heap ahead)
```
Picture (lab, heap off on the left, on on the right):
[oilheap_off_on_lab.jpg](../../joybrush/evidence/oil-heap-20261204/oilheap_off_on_lab.jpg). The stroke's end now has a
rounded rim of pushed blue, with ridges along its sides. The `oilover` sheet (thinner paint) looks the same as before.

Host tests: `PasteFootprintTest.aHeapingBrushReachesWhereItPushesPaint` (new), the two pinned rectangles updated,
`MediaUniformsParityTest` carries `u_heap`.

## Still owed
- Note 9: all media brushes against a same-hour `joy-creator` (house rule for media changes), with the cost per step. Big
  oil brushes do about three more texture reads a pixel with the heap on.
- The owner's look. The rim shows faint step lines in the lab. If he finds the heap too strong or too weak, the knobs are
  `JB_HEAP_AHEAD` (0.85) and `JB_HEAP_SIDE` (0.4) in `jb_paste_dab.frag`.
- Palette knife 1 (ledger E1) is a separate item and still open.
