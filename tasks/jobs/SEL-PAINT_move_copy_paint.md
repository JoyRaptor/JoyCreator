# SEL-PAINT: select paint, then move, copy and paste it (Concepts parity)

**Milestone:** JoyBrush Select  ·  **State:** 🟡  ·  **Owner:** Select parity session (12-05)  ·  **Checked:** 2026-12-05 against `4a72e34bb` (Note 9)

## Why it matters (for the user)
Owner report 12-04 (Note 20): "I drew, selected, and could not move or copy the selection." Most brushes (pencil, paint,
airbrush, every realistic brush) make paint, not editable lines, and Select could only move lines. Now a lasso or box
round paint picks it up, and it moves, flips, scales, turns, duplicates, copies, cuts, pastes, fills and deletes, each as
one undo step.

## Done when
- [x] Failing-first test for the report (546ab4f2c: 2 failures, 690 pass), then green (`SelectPaintMoveTest`, `PaintFloatTest`).
- [x] Paint move / Duplicate / Flip / Copy / Cut / Paste paint / Delete / Fill, each ONE undo step (72992280a).
- [x] Rectangle (Box) select beside the lasso, Select settings "A drag selects with: Lasso | Box", remembered (20b5e377a).
- [x] Cloud tests: jb-core 3089/0, jb-androidkit 1469/0, jb-android 698/0.
- [x] Emulator SelectPaintBench 11/11 (run 47495060213 on `a12a27836`: drag, Duplicate, Flip, Copy + Paste paint, Delete, Undo, realistic pencil drag); SelectBench (lines) 26/26 (run 47493489111).
- [x] Note 9 (real GPU, synthetic pen) on a fresh build of `joy-creator` `4a72e34bb`, 12-05 10:16: SelectPaintBench 11/11 (drag, Duplicate, Flip, Copy + Paste paint, Delete, Undo, dry pencil drag, alpha 215 kept), SelectBench 26/26 (incl. `wholeLinesEraser`); battery 28.4-28.8 C, no heat. Shots, rows, temperatures: [evidence](../joybrush/evidence/select-paint-note9-20261205/). Box select is covered by host tests only (no bench step).
- [ ] Owner tries it on the Note 20 with his own strokes.
- [x] STATE.md row `joybrush.select-paint`.

## Where it stands
- Root cause of the report: the strokes were paint; `CanvasSelectionHost.liftPixels` answered null, so the box could not
  move, Duplicate/Copy did nothing and the toast said "Paint can't be moved or edited yet" (gap G9). Line move/copy was
  fine (emulator SelectBench 25/26 on `joy-creator` 47490539387; 26/26 on this branch 47493489111).
- Built: `core/select/PaintFloat.kt` (lift by mask, every placement resampled from the original so repeated moves never
  blur, moving over paint and away leaves it as it was, soft edges kept, refusals in words past 64 source / 128
  destination tiles), `androidkit/select/PaintLift.kt` (the GL-side handle), `GlPaintEngine.beginPaintLift /
  writePaintMove / paintMoveRefusal`, `JbCanvasView.liftPaint / pastePaint`, `android/select/PaintClipboard.kt` (Joy
  Brush's own clipboard, session-long, carries to another drawing), More > Cut / Copy / Paste paint, row Duplicate.
- Realistic paint (pencil, watercolour, oil) moved by Select keeps its look and is dry from then on (its wet state is let
  go on the tiles written, in the same undo step, as the paint room sets old paint).
- Differs from the 11-14 design ([spec](../joybrush/specs/SELECT_PIXELS_20261114.md)): the paint is read when the
  selection is made, not at the first move (CPU read of the tiles only; a wet wash is not dried by selecting); the
  paint-engine session's §R review was never answered, so this was built to the owner's 12-04 report instead.

## What is left
- [ ] Owner's own try on the Note 20 (real pen, real pressure: the benches use a synthetic pen).
- [x] Paint on a layer that also holds editable lines crossing the same tiles moves; the lines stay (SEL-b, 12-17: `PaintItemsMove`, Note 9 queue 1195 `paintUnderLine` PASS). Frame and board layers keep the refusal in words.
- [x] Mask layers: refused in words. Animation-frame and board layers: the paint leaves its place while it floats (SEL-g, 12-09: `paintLiftRegionProbe` PASS on the Note 9, queue 72).
- [x] Dim the rest (SEL-d, G7 / SEL-C3, 12-11): while a selection is up (lines or paint) the screen outside it fades toward the
  drawing's paper (0.66, Select settings "Dim the rest", on by default; the tick takes effect at once). Display only:
  `jb_dim.frag` + `GlPaintEngine.drawDim` draw on screen after the finished picture and before the lift overlay, never into a
  layer, export or thumbnail, so no layer's alpha or blend mode changes. A paint selection keeps its own region (its mask as
  one R8 texture read through the inverse of the live drag, `DimMath`), lifted lines draw on top. Proof: `DimMathTest` +
  `DimRestTest` red first (c9d66cc48) then green; Fold portable run 120 `selectPaint` 14/14 (`dimRest`: paint outside 78 ->
  195, inside 78 = 78, paper 255 = 255, read from the canvas's own screen pixels). Landed 3b39a7f7e.
- [x] Paint clip (SEL-c, H4, 12-11): a brush stroke whose pen lands inside a paint selection paints only inside it (soft
  edges clip softly; `jb_commit.frag` u_select, `GlPaintEngine.paintClip`, `PaintClipRule`); landing outside paints as usual;
  the selection stays through the stroke and picks its paint up again after it (`SelectTool.putDownPaint/reliftPaint`), so it
  still moves it as one step. A line-making stroke kept inside stays paint (said once). Pencil/watercolour/oil inside a
  selection were refused in words until SEL-i (below). Proof: `PaintClipTest` red first (run 48820900007) then green;
  Note 9 `selectPaint` 13/13 incl. clipPaint (run 118, `2b1bbe98a`: 255 inside, 0 past the edge, free stroke both sides, pencil
  refused in words with no step, the paint moves with the box). Runs 114-117 found the bench's own faults (Select still in the
  hand; a pen near the box edge took the edge handle and resized the box) and one real one (a stroke over a showing lift
  would be thrown away when the lift is let go; now put down first).
- [x] Realistic paint inside a selection (SEL-i, 12-11, JB paint engine): pencil, watercolour and oil (and the media eraser)
  keep to a paint selection. Each media pass that writes paint, water or the look has a `JB_CLIP` build
  (`shaders/media/jb_media_clip.glsl`, made only for clipped strokes): every texel is mix(what it held, the result,
  coverage), exactly what it held where the selection covers nothing; the atlas carries the coverage per slot (R8,
  `MediaAtlasGl.selectTex`) and writes back no tile the selection misses. The wet sheet shows and prints through the
  selection tile by tile (`GlPaintEngine.drawOverlay/printOverlay`). Running water from a stroke under another selection
  dries where it lies first; the selection is let go when the water stops (`onMediaClipReleased`), and only then is the
  selection's paint lifted again. The old window engine (the ⋯ menu) refuses in words. `PaintClipRule`: realistic paint
  inside is Inside. Limits: water reaching the edge is lost there; the oil/knife pickup may carry paint from outside in
  (outside pixels never change); wet water left outside from before the selection still dries on its own. Proof: on-device
  `MediaClipProbe` (bench `mediaClipProbe`: stroke across a soft disc, compare look + every payload store, then one undo)
  FAILED first on the old code (Note 9 queue 350: 1.85-2.5 M px changed outside for pencil/oil/knife 2), then on
  4369fc922/f996ccdf0 queue 352 (pencil, oil, knife 2), 353b (wash on the wet sheet), 354b (wash in the layer):
  0 px outside, paint inside, one undo leaves 0 differing tiles, on the phone grid and on a 6x4 grid (the 6x4 wash in
  the layer was refused as too big for 22 slots, not a clip result). jb-androidkit 1571 + jb-android 848 green.
- [x] Bend on the ring (G12, SEL-e, 12-11): long-press a box corner, Bend: the Studio's 3x3 net over the box; dragging a dot
  bends the selected lines through it (core `LineBend`, the Studio's Catmull-Rom grid warp ported; lines densified so straight
  stretches curve; time/pressure/tilt kept, lean turns), ONE undo step per drag. Paint: the slot is grey and says why.
  Proof: `LineBendTest` + `SelectBendTest` red first (cc1c1f365), green; tablet run 126 `bendRing` PASS. Landed 47c08863c.
- [x] Resting thumb count (G15) on a phone: Note 9 12-17 adds (1190/1195 PASS; control build 1191 swapped as tablet run 126 did). Dim the rest (G7) done 12-11 (SEL-d, above). Resting thumb count (G15) built 12-09 (`RestingFingers`, host tests); phone touch owed after the rush.
- [x] Copy to other apps (system clipboard PNG) (SEL-f, 12-09, Note 9). Box select moves paint as one step (SEL-h, queue 72: `selectPaint` 12/12).

## Specs, handoffs and evidence
- Gap list: [SELECT_LINES_GAPS_20261023](../joybrush/reviews/SELECT_LINES_GAPS_20261023.md); spec [JB-5.20e](../joybrush/specs/JB-5.20e_select_ui.md); [pixels design](../joybrush/specs/SELECT_PIXELS_20261114.md).
- Bench: `joybrush-android/.../bench/SelectPaintBench.kt`, emulator script `tools/cloud/emulator/scripts/select_paint.sh`.

## Files and traps
- `select/**` (Select's own), `core/select/PaintFloat.kt`, small hunks in `GlPaintEngine.kt` and `JbCanvasView.kt`.
- Trap: the cloud emulator script argument must be one script per run from PowerShell (a comma list arrives as one name with a space).
- Trap: a bench measuring by pen travel misses thin strokes; measure by where the box went (touch slop).
- Trap: the media tool's window holds tiles after a pencil/oil stroke; Select makes it write back and let go first (`JbCanvasView.paintLiftGl.onGl`), else the move was refused as "wet".
- Seen in passing: SelectBench `wholeLinesEraser` failed once on `joy-creator` (47490539387) and passed on this branch; not investigated.
