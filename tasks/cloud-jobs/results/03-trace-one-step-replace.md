# Job 03 result: "Make editable lines" replaces the paint in one undo step

**What was wrong:** In JoyBrush, Select some paint, then More → Make editable lines, traced the paint into lines but left the
paint underneath. The engine had no way to erase pixels and add lines in the same undo step: each kind of change pushed its own
step.

**What changed:**
- `joybrush/androidkit/.../lines/LineTypes.kt`: `LineEdit.Add` has a new optional `erase` mask. Null means the paint stays,
  as before.
- `joybrush/androidkit/.../gl/GlPaintEngine.kt`: `editLines` sends an Add with a mask to a new `replacePaintWithLines`. It
  works out the erase first, the same way the fill pen does in erase mode, so a selection that is too big is refused before
  anything changes. It erases the paint (tiles, plus an erase slab where the layer already holds lines), then adds the lines
  over the erased area.
- `joybrush/androidkit/.../lines/PaintToLines.kt` (new): joins the erase step and the lines step into ONE step with the undo
  log's existing `mergeNewest`. Clear layer already uses it, and it keeps every texture owned once. `UndoLog.Step`'s checks
  are not changed. If adding the lines is refused, the erase is taken back.
- `SelectionHost.kt`, `SelectTool.kt`, `CanvasSelectionHost.kt`: a new `addLinesReplacingPaint` /
  `replacePaintAndSelect` call next to the old `addLines` / `addAndSelect`.
- `SelectController.kt`: the More-menu action now replaces the paint. The old "lines on top" behaviour is still there as
  `makeEditableLines(keepPaint = true)`. The menu hint now reads "they replace the paint; one Undo brings it back".
- Docs: the 12-03 section of `tasks/joybrush/reviews/CONCEPTS_LINE_PARITY_20261127.md`, the CONCEPTS-PARITY row in
  `tasks/joybrush/ROADMAP.md`, and the Select row in `tasks/STATE.md`.

**Tests: failed first, then passed:**
- `PaintToLinesTest` (androidkit), 3 tests:
  - erase plus lines become one step; one undo gives back the exact paint tile and removes both lines; redo repeats it; the
    erased in-between tile is released exactly once;
  - when adding the lines is refused, the paint comes back;
  - with nothing to erase, the lines are a step of their own.
- `CanvasSelectionHostTest.tracedLinesReplaceThePaintUnderTheSelectionInOneEdit` (jb-android): one edit carrying the
  erase mask, and the plain add still carries none.
- On today's code both fail to compile, because the pieces don't exist yet:
  ```
  PaintToLinesTest.kt:55:9 Unresolved reference 'PaintToLines'.
  CanvasSelectionHostTest.kt:175:29 Unresolved reference 'addLinesReplacingPaint'.
  CanvasSelectionHostTest.kt:177:62 No parameter with name 'erase' found.
  ```
- After the fix, everything passes:
  - jb-core: 3057 tests, 0 failed;
  - jb-androidkit: 1417, 0 failed (PaintToLinesTest 3/3);
  - jb-android: 646, 0 failed;
  - `:app:compileDefaultDebugJavaWithJavac`: BUILD SUCCESSFUL.
- Runner note: running two Gradle builds one after another hit a configuration-cache error ("Could not load the value of
  field `__buildFusService__`") before any test ran. Running jb-android again with `--no-configuration-cache` worked.

**Needs the real phone (Note 9):**
- Lasso some paint → More → Make editable lines. The paint should be gone and the lines there.
- One Undo should bring the paint back exactly, with no lines left. Redo should bring the lines back and the paint gone again.
- Also try a layer that already has editable lines (the erase then becomes an erase slab) and an animation frame.
- The real tile and GL work can't run on the JVM, so only the step logic and the wiring are proven here.

**Not done / limits:**
- If the lines are refused after the erase (for example not enough memory), the erase is undone and you get the error, but
  the undone erase stays on the Redo stack until your next change. The undo log has no "drop the last redo" call. I didn't add
  one, to keep `UndoLog` untouched.
- The design note proposed a new `LineEdit.Trace` edit type. I used an optional mask on `LineEdit.Add` instead, so no other
  code that handles edits had to change.
- The "lines on top" fallback is in the code but has no button. Exposing it is the owner's call.
- No help topic changed.
