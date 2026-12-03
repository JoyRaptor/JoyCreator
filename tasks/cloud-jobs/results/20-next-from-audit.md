Picked: Bulk Name "from clips" and "copy to other sheets" (SpriteLab, audit table row 12, SPRITELAB_PARITY)

Slot 2 (queue 22). Every ranked item above it was landed or taken by another branch (capture, export range, bookmarks, Library,
scrubber, routing, before/after, loud moments, AI launchers, zoom readout, symmetry undo, sprite keys, FadCam slices), so I took
the next open, owner-free, small SpriteLab item. The earlier sprite-keys note is kept as `20-sprite-keys.md`.

**What was wrong:** naming sprite cells was by hand or "base + number" only. Clips you had already saved ("walk", "jump") could not
name their frames, and a sheet's names could not be given to the other sheets in the project.

**What changed:**
- `ui/faditor/sprite/CellNamer.java` (new, pure): `fromClips` names each cell after the first clip that plays it ("walk 1", "walk 2";
  a one-frame clip is just "idle"); `copy` gives names to another sheet's existing cells only. Both return only new names, and keep
  names already typed unless you choose Replace.
- `SpriteSheetEditorActivity.java`: two chips beside "Name many…" in the Slice section: **Name from clips** and **Copy names to…**
  (sheet tick-list). Each has a hover label and a Fill blanks / Replace choice. Name from clips is one Undo step on this sheet.
- `tools/jvm-harness/CellNamerTest.java`, `run-cell-namer.sh`; STATE row; audit row marked built.

**Test:** failing first: `results/20-cell-namer-fail-first.txt` (the class did not exist, nothing compiled). Then
`20-cell-namer-pass.txt`: "CellNamerTest: all passed". `run-sprite-keys.sh` still passes. `:app:compileDefaultDebugJavaWithJavac` passed.

**Needs the phone (Note 9):** look at the two new chips in the Slice section (the row may need to wrap or scroll on a narrow
phone); try both dialogs on a sheet with saved clips and a project with two sheets.

**Not done / limits:** "Copy names to other sheets" changes the other sheets, so this sheet's Undo does not reverse it (the toast
says so); only Fill blanks is safe to repeat. The pure tests don't run the dialogs. Help topic is pending.
