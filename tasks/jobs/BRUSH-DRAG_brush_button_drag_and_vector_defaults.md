# BRUSH-DRAG: drag the brush button for size or colour; Unibrush brushes make editable lines by default

**Milestone:** M1  ·  **State:** 🔨  ·  **Owner:** "Brush drag + vector defaults" (Claude Opus 5.5, side session of the 12-04 orchestrator)  ·  **Checked:** 2026-12-05 against `6f2b68dd4`+

## Why it matters (for the user)
Owner, 12-04, from his Note 20: (1) the Fill brush and every Unibrush brush should make editable lines by default
("any problem with that?"); (2) one thumb on the brush button should change its size (drag up/down) or pick a colour
(drag sideways onto the drawing), without opening anything.

## Done when
- [x] Every Unibrush brush (22 built-in modes and his own Unibrush copies) starts as editable lines; a switch he
      already touched keeps his choice (`BrushLinePreferences`, test `everyUnibrushBrushStartsAsLinesAndHisOwnSwitchStillWins`).
- [ ] Fill pen as lines: **cannot yet** (engine work, below). Stays pixels with no switch, as today.
- [x] Brush button: drag up/down = size, live, with the size readout (ring + px) and a hint line; sideways past 48 dp =
      the size snaps back and the drag is the eyedropper (its ring shows old/new colour; lift on the drawing takes it);
      back inside 36 dp = the pick is dropped and it is the size scrubber again from the original size. Tap and hold
      unchanged. Hover label names both drags. Off while lines are selected (the button re-brushes them then; the size
      button beside it already reweights them).
- [ ] Failing-first tests, cloud tests green, cloud emulator check of the drag, Note 9 check (line parity for the
      Unibrush modes; the drag with synthetic input).
- [ ] STATE.md row, roadmap row, landed on `joy-creator`.

## Where it stands
- Gesture: `core/tool/BrushButtonDrag.kt` (pure mode decisions, reuses `SizeOpacityDrag`), `ToolStripView.BrushTouch`,
  `JoyBrushActivity.stripHost.brush*` (reuses the swatch's eyedropper `dragEyedropMove/End`), `ValueHud` hint line.
  Tests: `BrushButtonDragTest` (core), `ToolStripBrushDragTest` (Robolectric). Emulator script `brush_drag.sh`.
- Defaults: `BrushLinePreferences.isUnibrush`. Fail-first probe branch `claude/brush-drag-failfirst-20261205` (the new
  test on the old defaults; never to be merged).

## The audit: what lines mode costs per brush (12-05)
- Every Unibrush mode is a stamp brush with built-in tips, so the line engine redraws it from the stroke's record
  (random seed, pen samples, tip pictures and second colour are kept). Phone-proven pixel-identical on the Note 9
  10-30 (`LineParityBench`): Soft, Round, Calligraphy, Chisel, Texture. The other 17 are proven dab-for-dab on the
  computer only.
- Costs, the same for every line: paper grain stays with the paper when a line is moved (right physically, not a pixel
  shift); a line drawn over paint keeps a copy of the tiles it crosses (memory not budgeted); smudge over a line paints
  pixels on top (K25's split-and-bake is not built), so moving the line later leaves the smear; tiled boards keep
  pixels silently; pencil/watercolour/oil on a layer with lines turns those lines into paint (with Undo and a notice).
- Speed: editing or moving a line redraws all of its dabs. Soft (huge dabs) and Airbrush (very dense dabs) were never
  timed as lines; measured on the Note 9 here (see below).
- **Fill pen:** the line engine's redraw only knows dab brushes (`GlPaintEngine.prepareRecordedLine`), and a line's
  footprint follows its path, not the inside of a filled shape. Needed: a fill branch in the redraw, a footprint for
  the shape's area, tap-inside to select it, then lift the refusal in `LineAdmission`. Engine files, held by the
  engine lanes: a job of its own.

## What is left
- [ ] Cloud tests, emulator, Note 9 (this session).
- [ ] Fill pen as editable lines: engine job (proposed as its own session).
- [ ] K25 smudge split (touched piece becomes pixels, rest stays lines): Select / engine.

## Specs, handoffs and evidence
- Select spec K25 (per-brush lines switch): `tasks/joybrush/specs/JB-5.20e_select_ui.md` (line 752).
- Fill tools audit: `tasks/joybrush/reviews/FILL_TOOLS_AUDIT_20261124.md`.

## Files and traps
- `ToolStripView` brush button only; the dialog kit session is routing JoyBrush toasts through the activity, so keep
  activity edits inside `stripHost`.
- The eyedropper samples the screen; on the emulator's software GPU the drawing is blank, so the colour taken there is
  the paper's.
