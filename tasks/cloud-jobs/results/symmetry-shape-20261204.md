# JBX-22: every symmetry copy shaped; tuft and fill under symmetry (12-04)

Branch `claude/symmetry-shape-20261204`, off `origin/joy-creator` at `86b0f1802`. Not merged.

**The gap.** With a symmetry guide on, a brush that tapers or dashes the whole stroke (Unibrush U6, shaped at the lift)
stayed plain paint in every copy: `JbCanvasView.startStroke` switched `shapeAtLift` off whenever symmetry lanes existed,
and dropped its editable lines too. The tuft (sable) brush and the fill pen were refused outright: "Symmetry is not
available for this brush."

**Tests, failing first** (commit `8d453f30b`, tests only; cloud run 47358552528):
- jb-core: 3074 tests, 1 failed: `SymmetryLaneTest.aFamilyThatIsNotADabPathIsRefusedInWords` now expects only the
  legacy watercolour engine to be refused ("expected null, but was: Symmetry is not available for this brush.").
- jb-androidkit: did not compile (the new `SymmetryLiftShape`, `SymmetryTuft`, `SymmetryFill` did not exist).
  New suites in `joybrush/androidkit/src/test/kotlin/cc/joycreator/joybrush/androidkit/symmetry/`:
  - `SymmetryLiftShapeTest`: a tapered, a dashed and a scattered brush under a mirror; every copy's shaped dabs are the
    mirror image of the original's (position, thickness), each copy sits where its live lane drew it with its tip slant
    mirrored (the copy's frame is kept), the fan-out is one list with the original's stroke numbers, one lane past its
    allowances keeps the whole set plain, and a stroke without symmetry is exactly the old lift redraw.
  - `SymmetryTuftTest`: no guide = exactly the old tuft stroke; under a mirror the original is unchanged and the copy is
    the tuft drawn on the mirrored path; pressing in place grows every copy; a kaleidoscope draws all 12 lanes.
  - `SymmetryFillTest`: no guide = exactly the old fill shape; a mirror fills both places; overlapping copies are one
    shape; a four-way turn fills all four places.

**The fix** (commit `c0e17e285`):
- Core: `ShapedReplay`, `InkReplay.replay` and `LiftShape` take an optional `AngleFrame` and scatter handedness
  (defaults unchanged), so a copy's recording is redrawn as its live lane drew it. `SymmetryLane.flipAcross` is public.
  `SymmetryLanes.refusalFor` refuses only the legacy watercolour engine.
- androidkit, new package `symmetry/`: `SymmetryLiftShape` (one recording per lane, shaped in its own frame, joined into
  one dab list; all or nothing), `SymmetryTuft` (one `TuftStroke` per copy on the moved path), `SymmetryFill` (the fill
  shape and every copy joined by coverage into one mask).
- `JbCanvasView`: symmetry path only. Lanes record for the lift when no line is kept; the lift redraw goes through
  `SymmetryLiftShape` (the single stroke uses it too, unchanged); symmetry lines are kept again; tuft and fill freeze the
  guide at pen-down.
- One undo step: the shaped fan-out is one `cancelStroke` / `beginStroke` / `addDabs` / `endStroke`; the tuft fan-out is
  one engine stroke; the fill is one `replaceTiles`. `UndoLog.Step` untouched.

**Passing**: jb-core 3074 tests, 0 failed (run 47359790072, at `c0e17e285`); jb-androidkit 1465 tests, 0 failed (run
47361483217, at `fb97b1c37`); jb-android 661 tests, 0 failed (run 47362556704). In run 47359790072 one new test,
`SymmetryTuftTest.pressingInPlacePressesEveryCopy`, failed on its own oracle (it expected the two sides to press out
the same number of blots). It now compares each side with its own tuft stroke pressed in place (`fb97b1c37`). jb-android's
"Error while reading task graph" in the first two runs was the build machine; it passed when run alone.

**Still needs a Note 9 check** (nothing here was tried on a phone):
- A tapered and a dashed brush under a mirror and a kaleidoscope: every copy shaped at the lift, one Undo takes all.
- Tuft brush under symmetry: the copies look like the original (random side wobble is not mirrored, only the path is).
- Fill pen under symmetry: every copy fills; the live preview while drawing shows only the original's outline.
- Speed: the lift redraws every lane (up to 60) on the GL thread.

**Known limits, not changed here.** A symmetry copy kept as an editable line replays later without its lane's frame
(true before this change too); a mirrored copy of a brush with a fixed tip slant could redraw unmirrored after a line
edit. A dual-tip brush under symmetry draws only the original (existing). Legacy watercolour is still refused.
