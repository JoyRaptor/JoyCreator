Picked: Preview zoom and a Fit-preview button (SpriteLab, audit table 4 row 10)

Slot 5 (queue 35). The ranked items for that slot and the earlier small rows were already built or named by open branches, so I took the next untaken phone-free-to-build small row.

## What was missing
The sprite editor's Play preview was always drawn "fit": no way to look closer at a frame to line it up, and no way back.

## What changed
- `ui/faditor/sprite/PreviewZoom.java` (new): the zoom and pan maths, tested off the phone. 1x = Fit, up to 8x, stepped 1, 1.5, 2, 3, 4, 6, 8; pan is clamped so the picture cannot be lost; pinch keeps the point under the fingers still.
- `SpriteSheetEditorActivity.java`: a row under the preview: **−**, a readout ("Fit" / "250%", tap = Fit), **+**, and a **Move** chip. In Move mode one finger pans and two fingers pinch-zoom; otherwise one finger still nudges the art and two fingers scale and rotate it, as before. Zoom only changes how the preview is looked at: ground and the frame-info label stay put, and the art, alignment numbers and export are untouched. Drag-nudge is divided by the zoom so a drag still moves the art by the same amount under the finger. Every button has a hover label. No off switch.
- `tools/jvm-harness/PreviewZoomTest.java`, `run-preview-zoom.sh`; STATE row and audit row updated ("built by cloud job 47170314598, phone check owed").

## Test
- First (before the class existed): `results/20-preview-zoom-fail-first.txt` (compile fails: no `PreviewZoom`).
- After: `results/20-preview-zoom-pass.txt`: "PreviewZoomTest: all passed" (steps, limits, pan clamp, Fit reset, pinch focus point, re-clamp, drag scale).
- `run-sprite-keys.sh` still passes; `:app:compileDefaultDebugJavaWithJavac` succeeds.

## Needs the real phone (Note 9)
Whether the Move chip feels right one-handed; the row fits beside the onion controls on a narrow screen (it wraps); drawing under zoom with onion skin and the difference view; zoom stays through frame changes (by design).

## Not done
Zoom is not saved with the project (a view setting only). The onion/diff drawing was not looked at on a device; no pointer-wheel zoom. Not one undo step because nothing in the project changes.
