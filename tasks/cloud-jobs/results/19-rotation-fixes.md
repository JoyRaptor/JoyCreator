# Job 19 result: rotation fixes (PARTIAL; the real cause is not confirmed)

## Plain summary
- Job 18's sweep report does not exist (the emulator run never happened), so there was no list of broken screens. I worked only
  on the owner's Capture-room report, from the code. **I did not find or prove the root cause**, and I did not run the emulator
  (this job cannot push, and `emulator.yml` needs a pushed branch).
- Best reading of the symptom: black bars at the sides when sideways and a thin layout when back upright means side padding from the
  window bars is stale. The main screen sets that padding only inside one insets listener (`MainActivity.enableEdgeToEdge`), and
  `onConfigurationChanged` re-created the fragments but never asked for fresh insets.

## What changed
- `MainActivity.onConfigurationChanged`: after re-attaching fragments, asks for a new insets pass (now, and again after layout).
- `app/src/main/java/com/fadcam/ui/window/BarPadding.java` (new): the padding for the fragment and overlay containers, computed
  only from the current insets. `MainActivity` uses it for both containers (same numbers as before).
- `tools/jvm-harness/BarPaddingTest.java` + `run-barpadding.sh`: upright, sideways, upright again gives the same padding; TV has none.

## Test
- Failing first: with `BarPadding` absent the test does not compile (13 errors). With it, all 5 checks pass.
- Honest limit: this test only proves the arithmetic cannot accumulate. It does **not** reproduce the owner's bug, so it was never a
  true failing-then-passing proof of the fix.
- App compile: see the line at the bottom.

## Needs the real phone (Note 9) / emulator
- Capture room: turn sideways, back upright; check width and no black bars. If it is still wrong, the fault is elsewhere in
  `HomeFragment` (it caches texture-view sizes) or a Capture settings panel with a fixed width.
- Run job 18's `rotate_sweep.sh` via `emulator.yml` first; it gives the list job 19 needs. No before/after pictures exist.

## Not done
- Every other screen; the emulator before/after; the roadmap/STATE rows.

- App compile (`:app:compileDefaultDebugJavaWithJavac`): passed, exit 0.
