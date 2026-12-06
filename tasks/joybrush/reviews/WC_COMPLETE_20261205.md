# WC-COMPLETE review, 2026-12-05: the Watercolour line brush (JoyBrush roadmap L9 / WC-COMPLETE)

Branch `claude/wc-complete-48f2b6`, final code `211a06884` on base `d1ab71992`. Phone: Note 9 (Adreno 630), agent bench,
not a real S Pen. Compared against `joy-creator` at `3a75d01c4` built the same hour (both cloud debug builds, re-signed
with this PC's debug key so they install over the app). Evidence: [`../evidence/wc-complete-20261205/`](../evidence/wc-complete-20261205/).
Card: [WC-COMPLETE](../../jobs/WC-COMPLETE_watercolour_line_finish.md).

## What changed

| Area | Change | Files |
|---|---|---|
| Look | The grainy preset now uses the proof's own wash, drawn into a 512 px picture exactly as the approved proof builds it (`backdrop512.png`, derivation in the poc25 manifest). Old drawings keep the old wash: saved lines name their wash file. | `assets/watercolour/poc25/backdrop512.png`, `brushes/watercolour/brush.json`, `brushes/lines/watercolour.json` |
| Look check | The PC check now compares like with like: full-resolution pooling (the owner's rule), the proof's paper and grain. Half-resolution rows are reported, never gated. | `joybrush/tools/watercolour_check.js` |
| First stroke | The Watercolour line is warmed in every drawing that opens, whatever brush is in hand, one small piece per idle moment (one program a piece). With another brush in hand a piece starts only after the pen has been still for 1.5 s. The moved-wash finish still compiles at the first moved line, as on main. | `core/brush/WatercolourWarmup.kt`, `gl/watercolour/WatercolourPass.kt`, `GlPaintEngine.warmWatercolourStep`, `JbCanvasView.pumpWatercolourPrewarm` |
| Save and fade | New bench case `wcReopenProbe`: real save to a file with the app's archive, reopen on the drawing screen, first edit, Undo/Redo, the fade at the lift interrupted by Undo and by a save. | `joybrush-android/.../bench/WatercolourReopenBench.kt` |
| Tests | `WatercolourPresetLookTest` (presets name the 512 px wash, files match the manifest, the old default stays), `WatercolourWarmupTest` (which brush is warmed). Golden fixture names the 512 px wash. | core jvmTest |

## Results

| Check | Result | Proof |
|---|---|---|
| ✅ Grainy look vs the approved proof (PC, real shaders, 3 seeds) | painted ΔE 0.48 / 0.51 / 0.83, bar 1.0 (was 1.86 / 1.93 / 1.66 with the old wash) | `look/` |
| ✅ Save to a file, reopen, first edit, Undo, Redo (plain drawing) | 0 px different on every comparison; line records byte-identical | `3-branch-211a06884/7_reopen_plain.log` |
| ✅ The same on an animation board (layer, shared canvas, frame) | 0 px on all three planes | `8_reopen_board.log` |
| ✅ Fade interrupted by Undo 150 ms after the lift | the picture before the line exactly, nothing left running; Redo stays put | both reopen logs |
| ✅ Saved 150 ms after the lift, reopened | equals the line finished on screen, 0 px | both reopen logs |
| ✅ First stroke after an install, Ink in hand first | warm-up done while idle (one 1.05 s piece compiling the finish), Ink strokes unchanged (first frame 19 ms vs main 20), first watercolour frame 18 ms | `3-branch-211a06884/0a_switch_late.log` |
| ✅ Warm timings, lines on and off (3 strokes x 2 runs each) | level with main: busy p95 18-41 ms vs 24-28 (one 41 ms stroke), pen up to finished 1.19-1.31 s vs 1.15-1.31 | `summary-3.txt` |
| ✅ 22 media brushes (9 dry, 6 wet, 7 paste; a scribble and a fast flick each) vs same-hour main, run twice | no crash, no refusal; level within run noise. Six one-off differences (mostly flicks of 1-3 frames, where one frame decides) were re-run 4 times each: medians level (e.g. Fan blender flick 96 ms main, 44 branch) | `summary-1.txt`, `summary-3.txt`, `4-paste-recheck/` |
| ❌ not covered | process killed with an unsaved new line on an animation frame (UI check); real S Pen; graphics lost (the 11-16 gate covered it) | |

### Found and fixed on the way: the first warm-up could hold up a stroke

The first build (`9239f80e9`) warmed everything in two big pieces. After an install the Note 9 needed 1.15-1.37 s for the
piece compiling the programs and 1.1-1.3 s for the moved-wash finish; a stroke started during one waited (first frame
1.2 s, and 0.4-0.5 s on a later stroke when the moved-wash piece ran between strokes). Main never builds the moved-wash
finish until a line is moved, so that second wait was new. Fixed in `211a06884`: one program a piece, the moved-wash finish
left to the first moved line, a quiet pen before warming a brush not in hand. Evidence `1-branch-9239f80e9`, `2-cold-cache-*`.

### Honest limits

- Phone temperature (battery reading, every 30 s): 30.5-32.6 °C through the matrices, 35.3 °C by the last recheck; main and
  branch ran back to back at the same temperature each time. Throttling was not measured.

- The 1.37 s first-stroke wait on main (11-16) did not reproduce today: the Note 9 kept most compiled programs across
  installs (its driver cache), so main's first stroke was 0-18 ms in every run. Which programs survive varies (the finish
  program was evicted once). The branch's gain is in the case the cache misses: the compile happens while idle, not at the
  first stroke. Clearing the cache would mean clearing app data, which is not allowed.
- A stroke that starts during a warm-up piece still waits for that piece (at most one program, about 1 s, only after an
  install with an empty cache). The Note 9 has no background shader compile (no `KHR_parallel_shader_compile`).
- The reopen probe was written for this job and has not been shown to fail on a broken build.
