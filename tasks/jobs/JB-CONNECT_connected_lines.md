# JB-CONNECT: connected-line brushes (Webs, Chrome)

**Milestone:** wish list (W1-P033's last item)  ·  **State:** 🟡  ·  **Owner:** JB paint engine session  ·  **Checked:** 2026-12-10 against `33ddbc223`

## Why it matters (for the user)
The owner asked for Krita's "Elemental webs" and "sketching chrome": as you draw, faint threads link the pen to nearby
earlier points of the same stroke, so going back over a stroke builds webby, chrome-like shading.

## Done when
- [x] An opt-in brush setting (`connect` in the brush file, brush version 19) that only a brush asking for it uses:
      every other brush places exactly the dabs it placed before (identity test over all 31 Unibrush modes + hand-made brushes).
- [x] Unibrush **Webs** and **Chrome** on top (modes 30 and 31).
- [x] Links replay identically in editable lines and symmetry copies (same seed, any sample batching: tested).
- [x] Cloud jb-core / jb-androidkit / jb-android green; Note 9 check draws Webs and Chrome with no failed frame.
- [ ] Owner's look on his phone, and the speed of a long back-and-forth stroke.
- [x] STATE.md row.

## Where it stands
- Branch `claude/jb-connect-20261210`: `31405c246` (spec, linker, modes, tests) and `4c4b94499` (a link is drawn whole or
  left out, never cut off half way by the per-point dab budget; fail-first test).
- How it works: `DabPlacer` takes an optional `DabLinker`; `BrushDabber.placer()` passes one only for a stamp brush with
  `connect` and no `line` section. After each main dab (sources every `everyPx` along the stroke) it scans up to 512 earlier
  points, picks those within `reach` brush widths with its own random stream (seeded from the stroke seed, so the
  brush's own draws are untouched), skips links that only retrace a straight run, and lays thin dabs along each link.
- Settings: reach (brush widths), width (fraction of the brush radius, 0.75 px floor), flow, density (chance per pair),
  inset (trims both ends, chrome), maxLinks per point (32 link dabs per point in all), everyPx.
- Webs: reach 16, width .4, flow .85, density .5, maxLinks 3, everyPx 5. Chrome: reach 10, width .4, flow .9, density .7, inset .2, maxLinks 4, everyPx 4.
- Note 9 queue 117 (33ddbc223, symmetry off, topScribble): Webs dab frames p95 11-13 ms at 3 and 8 px against Sketchy's 8.5-10
  (were 250 ms - 3.3 s); Chrome 10-13 ms; nothing refused. Threads were still unseen (~6 % grey at flow .35-.45), so the
  flows were raised to .85 / .9 (width .4) before landing; their look on a stroke that doubles back is the next phone check.
- Speed (Note 9 queue 116, the first tuning): a dense back-and-forth took dab frames of 250 ms (3 px) up to 3.3 s (8 px)
  when each link could spend 64 dabs. `33ddbc223`: one source point spends at most 32 link dabs in all, whatever the
  brush asks (fail-first test), and a thread's dabs touch instead of overlapping. Re-check: queue 117.
- Phone: queue 115 PASS (Webs, Chrome, Sketchy, Pen; nothing refused); its pictures showed the threads only faintly at
  corners because the test stroke never came back near itself (117 uses a dense back-and-forth).
- SVG export skips connected-line strokes (one outline cannot hold the threads).

## What is left
- [x] Phone queue checks 115 and 117 (draws, nothing refused, speed like Sketchy).
- [ ] Owner look: thread density and reach; tune the two modes' numbers.
- [x] Speed: at most 32 link dabs per source point; queue 117 on par with Sketchy.
- [x] Threads visible on a stroke that doubles back: Note 9 queue 119 (092cfca15, turns and topScribble, 3 and 8 px) PASS, 8 runs, nothing refused, dab frames p95 10-13 ms (one 122 ms first frame). Threads show, faint, where the stroke turns and comes back near itself; longer and clearer at 3 px. Corners: `tasks/screens/jb-connect-20261210/turns-corners-webs8-chrome8-webs3-chrome3.jpg`. Strength beyond this is the owner's call.

## Files and traps
- `core/paint/DabLinker.kt`, `core/brush/ConnectSpec.kt`, `DabPlacer.kt`, `BrushDabber.placer()`, call sites in
  Footprint, SampleStroke, SymmetryLane, InkReplay, ShapedReplay, JbCanvasView, StampPreview.
- Brushes built in code now save as version 19: older builds cannot open user copies saved after this lands (as with v18).
- The simple-tip placers (JbCanvasView:2692, SymmetryLane:273) are not BrushDabber brushes and are left alone.
