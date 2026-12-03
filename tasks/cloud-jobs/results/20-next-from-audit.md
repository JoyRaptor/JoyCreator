Picked: Bulk Name "from clips" and "copy to other sheets" (SpriteLab, audit table row 12)

Queue 36, slot 6. Items above were built, taken by open `cloud-job/20-*` branches (scrubber, routing, before/after, symmetry undo, zoom readout, FadCam rows, loud moments), or need his pick.

## What was wrong
Naming sprite cells was one at a time ("Name many" steps through each cell). With clips already saved there was no way to
name the cells after them, and no way to carry names to another sheet in the project.

## What changed
- `app/.../sprite/CellNaming.java` (new, plain Java): the naming rules.
  - From clips: a clip "walk" over cells 4,5,6 gives "walk 1/2/3"; a one-frame clip is just "walk"; a cell in several clips takes the first; a ping-pong repeat names once.
  - Copy: same cell number, same name; cells past the target's end are dropped.
  - Both only fill UNNAMED cells, so a name he typed is never lost.
- `SpriteSheetEditorActivity.java`: "Name from clips" chip beside "Name many" (one Undo step, hover label); in "Sheets in this project", picking another sheet shows "Names from it" (onto the open sheet, one Undo step) and "Names to it" (onto the picked sheet, saved; fills unnamed cells only so it cannot lose work).
- `tools/jvm-harness/CellNamingTest.java`, `run-cellnaming.sh`; STATE row; audit row marked.

## Tests
- Failing first: with `CellNaming` absent the test would not build (`20-cellnaming-fail-first.txt`).
- Passing: `CellNamingTest: all passed` (11 checks; `20-cellnaming-pass.txt`). Neighbours `run-sprite-keys.sh` and `run-spritelab-audit.sh` still pass (26/26).
- App compile: `:app:compileDefaultDebugJavaWithJavac` passed (exit 0).

## Needs the real phone (Note 9)
Look and tap of the new chips in the Slice and Out sections, the Undo step after "Name from clips", and that "Names to it" shows on the other sheet after reopening.

## Not done
"Names to it" is not an editor Undo step (Undo only tracks the open sheet); it is fill-only for that reason. No cross-project sheet library (separate audit row 6).
