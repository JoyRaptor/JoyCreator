# WC-COMPLETE: the Watercolour line brush, finished (JoyBrush roadmap L9 / WC-COMPLETE)

**Milestone:** M2  ·  **State:** 🟡 built and agent-checked; owner look and real S Pen owed  ·  **Owner:** "WC-COMPLETE" (Claude Opus 5.5, side session of the 12-04 orchestrator)  ·  **Checked:** 2026-12-05 on the Note 9 against `211a06884` and same-hour `joy-creator` `3a75d01c4`

## Why it matters (for the user)
The Watercolour line draws watercolour strokes that stay editable (move, turn, recolour, widen, reshape). It has to look
like the proof of concept the owner approved, start at once, survive save, reopen and a crash, and draw smoothly.

## Done when
- [x] The grainy preset looks like the approved proof (PC look check, same pooling, same paper and grain): painted ΔE 0.48-0.83, bar 1.0.
- [x] The first stroke after an install starts without a stall: warmed while idle in every drawing that opens; 18 ms with Ink in hand first (Note 9).
- [x] Save to a file, reopen, first edit, Undo/Redo: the same picture and line records (Note 9 drawing screen, plain and animation board).
- [x] Fade matrix: the fade at the lift interrupted by Undo and by a save (0 px); cold, warm and pen-up-to-finished timings, lines
      on and off, main and branch measured identically.
- [x] All 22 media brushes against a same-hour main on the Note 9 (window-change rule): no crash, no refusal, level within run noise.
- [x] STATE.md row, roadmap rows (L9, WC-COMPLETE).
- [ ] Owner's look and a real S Pen (not agent-provable).

## Where it stands
Review: [WC_COMPLETE_20261205.md](../joybrush/reviews/WC_COMPLETE_20261205.md). Evidence: `tasks/joybrush/evidence/wc-complete-20261205/`.
Found on the way and fixed: the first warm-up build held up strokes for up to 1.2 s right after an install (see the review).

## What is left
- [ ] Owner: draw with the S Pen and judge the softened wash (old drawings keep the old wash).
- [ ] Process killed mid-drawing with an unsaved new watercolour line (the working save) on an animation frame: UI check.
- [ ] Show `wcReopenProbe` failing on a deliberately broken build (break-test rule); not done.

## Specs, handoffs and evidence
- [brief](../joybrush/briefs/CODEX_WATERCOLOUR_LINE_LIVE_20261023.md), [11-14 acceptance](../joybrush/reviews/WC_LINES_ACCEPTANCE_20261114.md),
  [ATLAS-SOLID 11-16 section](ATLAS-SOLID_never_refuse.md) (lifecycle gate, stutter fix, first timings).
- Bench: `--es jb_bench wcReopenProbe --es jb_bench_brushes joybrush.watercolour --ei jb_bench_runs 1 [--es jb_bench_board animation]`.
  Matrix script and log summariser: `evidence/wc-complete-20261205/wcrun.ps1`, `summ.py`.

## Files and traps
- Line brush only: `shaders/lines/jb_wc_*`, `androidkit/gl/watercolour/*`, `brushes/watercolour`, `assets/watercolour/poc25`,
  `joybrush/tools/watercolour_check.js`. The wet sheet (`jb_wet_*`, `WetSheet`) is a different brush, held by Media speed.
- Keep full-resolution pooling (owner): the proof pools at half resolution; the check reports those rows, never gates them.
- Saved lines name their wash file in their frozen brush: never remove `backdrop.png` or change `WatercolourSpec`'s default.
- Cloud debug APKs downloaded by hand must be re-signed with this PC's debug key (`cloud-build.ps1` does it on fetch) or the
  install fails with a signature mismatch; never uninstall to get round it.
- A warm-up piece cannot be interrupted and the Note 9 has no background shader compile: keep pieces to one program.
