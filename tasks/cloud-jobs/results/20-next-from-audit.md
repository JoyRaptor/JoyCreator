Picked: Moving the symmetry line is one Undo step (JoyBrush, audit table 3 row 7, JBX-04)

# Job 20 result (run 47167592379, queue position 26, slot 6)

Why this item: the ranked list's open items were taken by other runs (scrubber, model routing, before/after cards, auto-markers) or
need the owner's picks; this was open, small, phone-free to prove and listed as "not started" on the JoyBrush roadmap.

## What was wrong
Dragging the symmetry line (or turning it with two fingers) could not be undone. The guides live outside the drawing's own
undo log, so Undo only ever rolled back strokes and the line stayed where it was dragged.

## What changed
- `joybrush/core/.../guide/GuideHistory.kt` (new): a small tested class holding the guide moves. Each move is pinned to the
  drawing's newest undo step when it was made, so Undo and Redo interleave moves and strokes in the order they happened, one
  step per drag. A stroke drawn after an Undo can never let an old move jump the queue. Keeps the last 50.
- `joybrush/androidkit/.../JbCanvasView.kt`: `recordGuideMove`, `onGuideHistory`; `undo()`/`redo()` use the guide step when it is
  next; the Undo/Redo buttons light up for a guide move too (also the two-finger tap).
- `JoyBrushActivity.kt`: remembers where a drag began, records it once when the finger lifts, and puts the guides back on Undo/Redo
  (the line is redrawn, copies follow, and the setting is saved).
- `GuideOverlayView.kt`: a cancelled drag now closes as a finished move instead of leaving the line moved but unrecorded.
- Docs: audit row 7 and JoyBrush roadmap L5 updated.
- One undo step per drag; no off switch (landed visible). The same history also covers moving the ruler, tracers and perspective
  handles, since they use the same drag path.

## Tests
- Failing first: `GuideHistoryTest` did not compile on today's code (`20-fail-first-guidehistory.txt`); the new
  `aCancelledDragClosesAsOneFinishedMove` in `GuideOverlayPenTouchTest` failed with the old overlay (`20-fail-first-cancel.txt`).
- Then passing: `GuideHistoryTest` (9 checks), `GuideOverlayPenTouchTest` (4).
- Neighbours: `:core:jvmTest`, `:core:jvmJar`, `:joybrush-android:testDebugUnitTest` all green; `:app:compileDefaultDebugJavaWithJavac` compiles.

## Still needs the real phone (Note 9)
Drag the line, press Undo (line returns, one press per drag), Redo; draw a stroke after a drag and check Undo takes the stroke
first, then the line; two-finger-tap undo; the Undo button state with only a line move.

## Not done
- Changing the number of copies on the symmetry widget is not recorded as an Undo step (only line drags are).
- The history is not saved with the file: closing the drawing forgets the line-move steps.
