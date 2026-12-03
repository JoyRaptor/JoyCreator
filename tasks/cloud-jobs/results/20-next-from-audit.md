Picked: Zoom readout while pinching, with a way back to 100% (JoyBrush, audit table row 8, JBX-07)

# Job 20 result (run 47165768996, queue position 19)

Why this one: every ranked item (1 to 15) already has a result note, a taken branch, or waits on the owner, so I took the open
JoyBrush row nobody had named. No other open `cloud-job/20-*` branch names it.

## What was wrong
Pinching the page gave no sign of how far in you were, and no quick way back to 100%.

## What changed
- `joybrush/core/.../view/ZoomReadout.kt` (new): the "250%" text and "is this 100%?" rule (within 1%).
- `joybrush/core/.../view/ViewTransform.kt`: `setZoomAbout(cx, cy, z)` sets a zoom and keeps the point under (cx, cy) in place; the turn is untouched; bad numbers ignored.
- `joybrush-android/.../chrome/ZoomReadoutView.kt` (new): a small pill, bottom middle. It appears when the zoom changes (not on panning, not when a drawing just opens at 100%), fades after about a second. Away from 100% it has an outline and tapping it returns to 100% about the screen middle. Hover label and screen-reader text: "Zoom. Tap to go back to 100%". It takes no touches while hidden, so it never blocks drawing.
- `JoyBrushActivity.kt`: adds the pill and feeds it from the existing view-moved hook. Landed visible, no off switch.
- Audit row 8 marked built; `tasks/STATE.md` row added (🟡 BUILT).

## Test: failed first, then passed
`ZoomReadoutTest` (5 cases) written first; on today's code it failed to compile: `Unresolved reference 'ZoomReadout'` (and `setZoomAbout`).
After the change `./gradlew -p joybrush :core:jvmTest` passes in full, including the new test and the existing `ViewTransformTest`.
`./gradlew :app:compileDefaultDebugJavaWithJavac --no-configuration-cache` compiles.

## Needs the real phone (Note 9)
Pill position (bottom middle, 96 dp up) against the strip and drawers; fade timing; tap-to-100% feel; that it never eats a pen stroke.

## Not done
- A gentle snap ("detent") at 100% while pinching: left out, as it changes how the pinch feels and needs a phone to tune.
- Joybot help-topic link for the readout (marked pending in STATE).
- The sibling row 7 (symmetry line move as one undo step) was not touched.
