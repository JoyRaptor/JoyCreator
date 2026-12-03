Picked: Moving the symmetry line should be one Undo step, JBX-04 (JoyBrush, audit table row 7; roadmap L5)

# Job 20 result (run 47168059363, queue position 27, slot 7)

## Why this pick
Items ranked 1-15 were landed, had result notes, or were taken by open `cloud-job/20-*` branches (time scrubber, model routing, before/after, FadCam leftovers, Capture tablet, auto-markers, zoom readout, per-item done). JBX-04 was open, small, phone-free to build, and on nobody's branch.

## What was wrong
Dragging the symmetry line (or changing any guide) was not in Undo at all: the drawing's history holds tiles, lines and layers, not guides. The only way back was turning Symmetry off and on.

## What changed
- `joybrush-android/.../chrome/GuideHistory.kt` (new): a small ordered log of "what was done" (guide edits, with the drawing's own steps as markers). Undo/Redo walk both in the order the person did them. One finger-down to finger-up drag is one step; unchanged edits are not steps; the log is bounded (100); a new step after an undo clears redo.
- `JbCanvasView.kt` (androidkit): `undoInterceptor` / `redoInterceptor`, asked first by `undo()`/`redo()`, so the buttons and the two/three-finger taps all behave the same. Nothing changes if unset.
- `JoyBrushActivity.kt`: records each finished guide edit in `guidesChanged()`; applies a guide undo/redo; counts canvas steps from the history callback; Undo/Redo buttons stay enabled when only a guide step is available; the log is cleared when a drawing is opened.
- Docs: roadmap L5, STATE symmetry row, audit row 7 marked "built by cloud job 20, phone check owed".

## Test
`GuideHistoryTest` (8 tests: one drag = one step and redo; order with strokes; redo cleared by a new step; no-op edit; on/off steps; empty log defers to canvas; bound; clear).
- Failing first: `./gradlew :joybrush-android:testDebugUnitTest --tests '*GuideHistoryTest*'` on today's code: BUILD FAILED, `compileDebugUnitTestKotlin` (GuideHistory does not exist).
- After: GuideHistoryTest 8/8 pass; all `chrome` tests (incl. GuideOverlayPenTouchTest) pass; the activity and androidkit compile (the module test build compiles both).
- `tools/check_joybrush_docs.py`: links OK.
- Not run: `:app:compileDefaultDebugJavaWithJavac`, the JoyBrush core tests (core untouched; androidkit change is two additive lines).

## Needs the Note 9
Drag the symmetry line, draw a stroke, drag again; press Undo three times and Redo three times (order should match). Also two-finger-tap undo, and that opening a drawing starts a fresh history.

## Not done / limits
The ordering relies on counting the canvas's history reports (each undo/redo handed to the canvas reports once; anything else counts as a new step). If a canvas edit ever skipped the report, the order could drift by one step; it cannot lose drawing work. Guide edits made by sliders (grid size, copy count) are steps too, by design. Guide steps are not saved in the file, so they do not survive closing the drawing.
