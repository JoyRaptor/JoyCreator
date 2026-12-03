Picked: Preview zoom and a Fit-preview button (SpriteLab, audit table 4 row 10; queue position 39, slot 9)

The ranked list's items 1-10 already have result notes, 11 and 15 are taken by open branches, 12 and 14 are partly built and 13 waits on the owner. So I took the next untaken small row in the tables.

## What was wrong
The Sprite Lab preview (the box that plays the cell cycle and where you drag the art) had no way to look closer. Pinch there scales the *art*, not the view, so you could not inspect a pixel edge without changing the sheet.

## What changed
- `app/src/main/java/com/fadcam/ui/faditor/sprite/PreviewZoom.java` (new, pure Java): zoom 100%-800%, step in/out, exact return to Fit, scale-about-centre maths.
- `SpriteSheetEditorActivity.java` (`CellCyclePreview`): three small buttons in the preview's top-right corner: `-`, a readout that says "Fit" at rest or the percent (tap it to return to Fit), and `+`. The cell, the onion ghosts and the difference view all zoom together about the box centre. A finger that presses a zoom button does not nudge the art. Dragging the art while zoomed still moves it by the right amount, because the drag maths follows the zoomed picture. Zoom is look-only: nothing saved changes, so there is no undo step to add. Always visible, no off switch.
- `tools/jvm-harness/PreviewZoomTest.java` and `run-preview-zoom.sh` (13 checks).
- Audit row 10 marked "built by cloud job 47171295620, phone check owed".

## Tests
- Failed first: `results/20-preview-zoom-fail-first.txt` (the class did not exist, so the test would not even compile).
- Then passed: `results/20-preview-zoom-pass.txt` (13 of 13).
- App compile: see the end of this note.

## Still needs the Note 9
Look at the buttons' size and position on the real preview, with a real sheet, in the Play section on a small screen and in landscape; check that zoomed ghosts and the difference view look right, and that pinch/twist/drag still feel normal when zoomed.

## Not done
- No pan: the view zooms about the centre only. If the art is nudged far off centre, Fit brings it back, but you cannot slide the zoomed view. Two fingers are already used for scale and twist of the art, so panning needs the owner's pick of a gesture.
- No hover label on the three buttons (they are drawn inside the view, not separate views).

App compile: `:app:compileDefaultDebugJavaWithJavac` passed. Neighbour suites run-sprite-keys, run-spritesplit, run-spritekfwrite passed.
