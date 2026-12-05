# SEL-PAINT: select paint, then move, copy and paste it (Concepts parity)

**Milestone:** JoyBrush Select  ·  **State:** 🟡  ·  **Owner:** Select parity session (12-05)  ·  **Checked:** 2026-12-05 against `a12a27836`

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
- [ ] Note 9 SelectPaintBench + SelectBench with screenshots. **Blocked 12-05 03:55**: the Note 9 dropped off adb mid-claim and came back on USB as "unauthorized" (it wants "Allow USB debugging" tapped on its screen; Wi-Fi reconnect could not reach it). Rerun with `note9_selectpaint` steps: Home, install the `a12a27836` APK, `am start -n com.fadcam.beta/com.fadcam.joybrush.JoyBrushBenchActivity --es jb_bench selectPaint --es jb_select_run_id <32 hex>`.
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
- [ ] Phone proof (Note 9 bench + screenshots, blocked on the USB debugging tap); owner's own try on the Note 20 (real pen, real pressure: the benches use a synthetic pen).
- [ ] Paint on a layer that also holds editable lines crossing the same tiles: refused in words ("Move the lines on their own, or Rasterize them first").
- [ ] Mask layers: refused in words. Animation-frame and board layers: the move works, but the preview draws the float over the unmoved paint until release.
- [ ] Paint clip (a brush paints only inside a paint selection, H4), dim the rest (G7), Bend on the ring (G12), resting thumb count (G15).
- [ ] Copy to other apps (system clipboard PNG).

## Specs, handoffs and evidence
- Gap list: [SELECT_LINES_GAPS_20261023](../joybrush/reviews/SELECT_LINES_GAPS_20261023.md); spec [JB-5.20e](../joybrush/specs/JB-5.20e_select_ui.md); [pixels design](../joybrush/specs/SELECT_PIXELS_20261114.md).
- Bench: `joybrush-android/.../bench/SelectPaintBench.kt`, emulator script `tools/cloud/emulator/scripts/select_paint.sh`.

## Files and traps
- `select/**` (Select's own), `core/select/PaintFloat.kt`, small hunks in `GlPaintEngine.kt` and `JbCanvasView.kt`.
- Trap: the cloud emulator script argument must be one script per run from PowerShell (a comma list arrives as one name with a space).
- Trap: a bench measuring by pen travel misses thin strokes; measure by where the box went (touch slop).
- Trap: the media tool's window holds tiles after a pencil/oil stroke; Select makes it write back and let go first (`JbCanvasView.paintLiftGl.onGl`), else the move was refused as "wet".
- Seen in passing: SelectBench `wholeLinesEraser` failed once on `joy-creator` (47490539387) and passed on this branch; not investigated.
