# MEDIA-SPEED: large oil and water brushes

> **Owner, 2026-12-06: no coarser, blockier watercolour grid** (declined again after 11-11: "edges are the place people see the most"). Big-brush speed has to come without changing the look (tail copy as a swap, fewer steps where nothing moves, cheaper flush, etc.).

Owner, 2026-10-31: larger brushes felt far too slow, wants 10-20x. He was on Palette knife 1 and large watercolour, Note 9.

## 12-16: where each speed row stands (jb-paint session)

- **MED-a (large water 10-20x, same look): needs the owner's ruling, sent to the orchestrator 12-16.** Three measurements
  agree (WATER_SPEED_20261110, the 12-05 tables below): the fine wet sheet is limited by moving four 32-bit planes per cell.
  Removing every sum bought 1.3-1.4x; two bit-exact read cuts bought nothing. The levers that keep the look exactly (tail
  copy as a swap ~7 %, fewer copies) add up to about 1.1-1.5x. The choices put to him: (A) 4 x 4 water cells only while
  tilted water runs, back to full detail when it settles (WATER_SPEED road step 2); (B) 16-bit water planes (half the
  bytes, a small look change judged side by side); (C) keep the look and cut the row down to the lossless parts.
- **MED-a closed 12-16 by the owner's ruling**: 10x is not needed before ship; every bit counts if he cannot see it; A
  (coarse while running) is parked, not refused: he wants to see it live first (POINTS W1-MEDa, 5). The 1.1-1.5x above
  was a stacked estimate; the only measured lever is the tail copy as a swap (4-5 ms of a one-step frame). On reading
  `MediaLayerEngine.endJob` it is not a cheap swap: the copy covers only the parts the job drew, and the two paint halves
  differ everywhere else (the ring copy fills only around the rectangle), so a swap needs stale-area tracking for both
  halves behind ~70 `state[0]` uses. Moved to POINTS Deferred. B (16-bit) is visible side by side (shorter runs).
- **Pigment blow-up on steep drips (WC-f, fixed 12-16, 27617a5e2)**: see ATLAS-SOLID / the shader comment in
  `jb_wet_update.frag`; [before/after](../screens/wet-overflow-fix-20261216/before_after.jpg).
- **MED-b (512 px oil): landed 12-18** (section "12-18: MED-b/c landed" below): the dab's edge strips in one draw
  (same pixels, big oil 5-8 % quicker) and the trial ⋯ menu row "Paint detail: Fast" (16-bit paint planes, a step about
  a quarter quicker; off by default). Owner: try Fast, say whether it becomes the default.
- **MED-c (knives): one draw a knife step, landed 12-18** (same pixels, Palette knife 2 at 110 px 18 % quicker); with Fast,
  knives 25-45 % quicker. Left: paired steps with bands; a fast Scraper scribble is still thousands of steps.
- **MED-e:** the Note 20 is the owner's own phone; agents do not run on it.
  **Next (paused 12-25):** built, not landed, on the same commit as JB-2.11c (`claude/jb-paint-shape-land`, `29ba5104e4`): a pencil's marks lay 2.5 px apart at any size, so twice the size was four times the pixels, with no relief when it fell behind; now the middle marks of a full frame are laid together, ends untouched (`DryThin`). Time old against new on the Note 9 at 400 px (`jb_dry_thin` 0 and 0.04), then land. Oil already spaces its steps out when behind.

## 12-18: MED-b/c landed (jb-paint; branch `claude/jb-paint-medbc-20261218`)

**What changed.** (1) The paste dab takes its tile's 3x3 neighbour slots per instance (`JB_ATLAS_NBR_INST`,
`jb_media_atlas.glsl` / `jb_media_quad.vert` attributes 3-7, `MediaAtlasGl.drawInst`), not from a uniform set before each
draw. A pass whose insides cover under 64 K px (a knife step) draws every piece in one draw; a bigger one (512 px oil)
draws all its edge strips in one draw and keeps the OWN build for the insides (`drawSplit`). The OWN twin is built without
the instance inputs. Same texels, so same pixels. (2) "Paint detail: Fast (trial)", ⋯ menu beside Water detail
(`PREF_FAST_PAINT`, `JbCanvasView.setMediaFastPaint`, `MediaLayerEngine.fastPaint`/`fastPaintDefault`, bench
`jb_fast_paint`): the paint planes p0/p1 in RGBA16F; pp stays 32-bit. Off by default.

**Proof, Note 9** (queues 1000-1003, results under `C:\Temp\phone-queue\results\100x-jbpaint-*`):
- atlas probe 0 px (atlas, scrambled, pairs, banded) for Oil round, Palette knife 2, Impasto flat; knife undo and failure
  probes; every media brush (48 strokes, 0 refused), with Fast off and on.
- With Fast on, the probe's catch-up comparison differs in under 0.5 % of pixels (the half planes round at a different
  point on that path), so its strict check reports false; atlas, pairs and banded stay 0 px. Expected for a trial look.
- Per step, ms, final build vs control (joy-creator), interleaved twice (queue 1003, phone warm: absolute times higher
  than queue 1002):

| Brush | size | control | landed | Fast on (queue 1002; Full in the same run) |
|---|---|---|---|---|
| Oil round | 512 | 31.8 | 29.1 | 15.3 (Full 21.4) |
| Impasto flat | 512 | 17.0 | 16.1 | 8.1 (Full 11.3) |
| Palette knife 2 | 110 | 2.21 | 1.81 | 1.34 (Full 1.82) |
| Scraper | 110 | 1.10 | 1.06 | 0.83 (Full 0.96) |
| Palette knife 2 | 440 | 2.84 | 3.05 (noise: 2.7-3.4) | 2.12 (Full 3.18) |
| Scraper | 440 | 3.01 | 2.94 | 1.81 (Full 3.04) |

- First try (all pieces in one draw for big passes too, e20e11b1b) made 512 px oil 3-9 % slower: the quadrant address
  costs in the insides. Hence the split.

**The look, side by side** ([picture](../screens/med-b-fast-paint-20261218/side_by_side.jpg); full size in the
orchestrator's notes folder, `medb-fast-paint-side-by-side-512.png`): the same scripted strokes, Full, Full again, Fast.
The bench's strokes do not repeat exactly: Full vs Full again differ visibly in 10.7 % (oil + knife) and 20.7 % (impasto +
Scraper) of the screen, Full vs Fast in 11.1 % and 18.4 %. So Fast's change is inside the run-to-run variation by this
measure; the owner's eye decides.

## 12-18: MED-b, where a 512 px oil step goes (jb-paint; probe branch `claude/jb-paint-medb-probe-20261217`, never lands)

Five Note 9 queues (1000-jbpaint-medb-probe .. probe5), Oil round scribble, 2 runs a variant, `jb_paste_detail` (passes timed
with glFinish) unless "plain". Probe knobs: `jb_paste_stop` (dab shader returns after stage N; -1 discards, -2 skips the
draw), `jb_atlas_rows` 3 (a render pass a slot), `jb_band_worth` (bands for round brushes), `jb_qcom_direct`
(GL_QCOM_binning_control), `jb_own_reach` (the OWN/edge split).

| What | 512 px Oil round, a step |
|---|---|
| Shipped (detail / plain) | 27-30 ms (dab 22-25, copy 1-1.7, strip 1.5-2.4, brush 0.5-0.7) / 21.5-22 ms |
| Box shaded | ~700 kpx a step (256 px: ~210 kpx), 58 draws (256 px: 23) |
| Dab draw skipped (-2) | 3.7-4.5 ms: the dab is ~85 % of a step |
| Dab discards at once (-1) | dab 10-14 ms; returns after its two reads (0): 14-16; full: 22-25 (maths ~10 ms) |
| Bands for round brushes | 28 % fewer pixels, dab unchanged, copy up (bands are never paired): no gain |
| A render pass a slot (rows 3) / one pass (rows 0) | dab +5 ms / unchanged |
| GL_QCOM_binning_control (direct to memory) | not on the Note 9 (`binning_control=false`; the hint is silently ignored) |
| One draw a step (wrong edges, a bound) | plain 20.1-21.1 ms (-5 %); knives 110 px plain: Scraper 1.08 -> 0.97, Knife 2 2.2-2.35 -> 1.8-2.0 |

Reading: half the dab is the paint maths, half is a cost that follows neither pixels, draws nor render passes (most
likely the tiled GPU loading and storing the two RGBA32F planes over the step's box). The levers left change the look:
16-bit paint planes (half the bytes; MED-a's option B), fewer steps at big sizes, or a size cap. Also seen: at 512 px
the brush pass logs "a paste step wider than 5 tiles: its brush reads past what it is handed" (known, see the 11-13 note).

## 12-09: the first wash no longer waits for the wet sheet's programs (MED-d; branch `claude/jb-sheet-prewarm-20261209`, c8902d2c2)

The first watercolour stroke of a session made the wet sheet and compiled all its programs before painting: "sheet made
... in 1257 ms" on the Note 9 (queue 67). The idle prewarm that already compiled the atlas's programs one per idle moment
(`MediaCanvas.prewarmStep`) now goes on to the wet sheet's (`WetSheet.prewarmStep`, an engine with programs only, no
textures, taken over by the first sheet). Note 9, cold app, first oil stroke then first wash (queue 102): the sheet is made
in **17 ms** when the stroke starts 6 s after the drawing opens (was 71), **23 ms** at 20 s (was 86), and **922 ms** at
1.5 s (was 1257): in that case the first oil stroke starts before the prewarm is done. All strokes painted, 0 refused.
Left in MED-d: a wash within the first 1.5 s still waits most of a second.

## 12-11: big knives, fewer bytes and fewer passes a step (MED-c; branch `claude/jb-medc-20261210`)

- **Where the time is (Note 9 = SM-N960U, Adreno 630):** a blade steps every 0.126 mm at any size (`Paste.kt`, guarded by
  `aBladeNeverHopsPastItsThinEdgeEvenGrownAndBehind`), so a Scraper scribble is ~3,600 steps. Each step was 1.0-1.2 ms at
  110 px and 2.0-2.3 ms at 440 px: at 110 px dab ~4.1, copy ~1.1, brush ~1.1 ms per step with glFinish per part (queue 291).
- **Paint-pair copy** (19ad522c2, `jb_media_copy.frag` `JB_COPY_TWO`, `MediaLayerEngine.copyTwo`, bench `jb_copy_two`): the
  paste targets hold only p0/p1, so their copy-backs no longer fetch the paper plane. Queue 293: Scraper 1.02 -> 0.80 ms a
  step at 110 px, Knife 2 ~1.15 -> 1.05; at 440 px no change.
- **Bands in one pass** (66719f8d7 + f7862260a, `MediaAtlasDraw.appendRects`, `MediaAtlasGl.drawRectList`,
  `MediaLayerEngine.bandBatch`, bench `jb_band_batch`): a step's up-to-8 bands were 8 draws with their own set-up each; now
  their tile instances go in one draw for the dab and one for the copy. Queue 294, 2 pairs: at 440 px Knife 2 2.20-2.32 ->
  1.44-1.51 ms a step, Scraper 2.15-2.29 -> 1.37-1.47 (about a third less); at 110 px the same (0.8-1.0).
- **Proof:** both queues: `mediaAtlasProbe` atlas, scrambled, paste pairs and banded 0 px vs the window, 50 banded steps;
  knife undo and failure probes PASS; all 24 media brushes 48 strokes, 0 refused, no failed frame; core test
  `appendedRectsAreEachRectsOwnInstancesInOrder`; cloud jb-core, jb-androidkit, jb-android.
- **Left (MED-c 2):** the step count. Next: pairs with bands (a banded step is never paired today, so each pays a full
  copy), then the brush pass's fixed ~0.65-1 ms.

## 12-09: big knives, paste steps in bands (JB paint engine session; branch `claude/jb-knife-bands-20261209`)

- **What:** a turned knife edge's paste step drew and copied its whole axis-aligned box, mostly empty corners. In the
  atlas's free placement it now draws and copies only bands along the blade (`PasteFootprint.bands`, at most 8,
  `MediaLayerEngine.pasteBands`; bench `jb_paste_bands`, 1 = the old whole box). Outside the brush the dab pass passes its
  input through, so the pixels are the same bit for bit.
- **Proof:** core test (every changed pixel inside a band; a control cut 3 px short loses samples); Note 9 `mediaAtlasProbe`
  with Palette knife 2 + Scraper strokes: atlas, scrambled, paste pairs and banded engines 0 px different from the window,
  50 banded steps; `mediaUndoProbe` and `mediaFailureProbe` with Palette knife 2 PASS; all 17 media brushes, 34 strokes,
  0 refused, no failed frame. Temperatures: battery 31-32.6 C, CPU up to 62 C.
- **Speed: small.** Palette knife 2, 3 and Scraper at 440 px, bands 1 vs 8, 2 pairs each: scribble work 9100 -> 8737,
  4214 -> 3967, 5208 -> 4766 ms (4-9 % less). The dab pass is not where a big knife's time goes. MED-c stays open: the
  next place to look is the brush pass and the look render per step.
- **Found:** `mediaAtlasProbe`'s catchUp engine (pen-up water in 2-step jobs) differs from the window by 1.3-1.9 M px on
  main 5f9f17533 too (it was 0 on 10-30): POINTS row ATL-i.

## 12-06 evening: media speed 3 on the Note 9 (owed-checks session): NOT landed, and a seam found

- **Paint-only copy (`claude/media-speed-3`, 0238cd04a) vs base (`claude/media-speed-3-base`, ddb6b72):** alternating installs
  base, new, base, new; Wash, Round, Mop, Granulating wash at 256 px tilted (0.2, 0.35), scribble + fastC, 3 runs each; Oil round
  and Palette knife 1 at 256 px, 2 runs. 0 refusals anywhere. Second pair (busy p50 base -> new): Granulating 65.0 -> 55.9,
  Mop 65.4 -> 61.2, Round 64.8 -> 68.8, Wash 67.4 -> 87.1 ms (slower). Oil and knife swing by 2-3x between runs of the same
  build. The first base run logged no strokes. Run-to-run noise (about 5-20 ms) swamps the expected 1 ms: **no real gain shown, not
  landed.** The probe build was not run.
- **BUG: a straight horizontal seam in watercolour washes** (owner saw it from across the room, 12-06 about 19:05; caught at
  19:07-19:08 in the bench, symmetry on, wet brushes at 256 px tilted). A pale wash stops dead on a straight horizontal line at
  about y = 1536 px on the 1080x2220 screen (3 x 512), and in the next frame another pale wash starts on the same line.
  Pictures: [`screens/watercolour-seam-20261206/`](../screens/watercolour-seam-20261206/) (`s04_seam_zoom.jpg`, `s05_seam_zoom.jpg`).
  Caught on the unlanded media-speed-3 build; the owner's sighting was around the base (ddb6b72) run, so it is probably on main
  too, but that is not proven. Next: repeat the bench on a current main build and watch y = 1536; look at the wet-sheet window
  or tile edge at 3 x 512.

## 12-07: the seam's cause and fix (branch `claude/wash-seam-fix`)
- **Cause:** the wet sheet only works the water out in the blocks that held water at the last measurement plus a ring one
  block (16 cells) wide (`WaterCull`, `cullWater`). Measurements come about every 8 frames, each frame runs several steps, and a
  thin film moves a cell a step, so it crossed the ring into blocks that were not worked out and stopped dead there, on the
  straight edge of the drawn squares. Coming back into the set, those blocks woke with stale water: the "next wash starts on
  the same line".
- **Fix:** the ring grows by one cell for every step run since the measurement was asked for (`WaterCull.parts(reach)`;
  `MediaLayerEngine` keeps the step count of each measurement and drops a measurement asked for before a reset). Same cells,
  same look; only more of the dry edge is worked out while water spreads. JVM test `theRingGrowsWithTheStepsSinceTheMeasurement`.
- Needs: Note 9 repeat of the bench (wet brushes 256 px tilted, symmetry on), watch y = 1536 px; frame times vs before.
- **12-07 Note 9 result: the seam is gone.** Cloud debug build of 30d11bb9e (compiled cleanly, no fix needed). The 12-06
  evening bench repeated: Wash, Round, Mop, Granulating wash at 256 px, tilt (0.2, 0.35), scribble + fastC, 2-way symmetry,
  wet sheet on; once with 3 runs each, once with a 20 s settle after each stroke so the water spreads and dries on screen.
  Screenshots every 3 s (100 frames). A straight-edge scan (row step averaged over the width, sign agreeing across 60 px
  segments) scores the 12-06 seam pictures 4.7-6.8 at y = 1535; every frame today scores 0.4-0.9 in y = 1500-1570, and the
  highest anywhere (2.4-3.2) are the curved tops of the strokes, not straight lines. By eye the pale washes cross y = 1536
  with soft irregular edges. Pictures: [`screens/watercolour-seam-20261207/`](../screens/watercolour-seam-20261207/)
  (`wash_dry_zoom.jpg`, `granulating_dry_zoom.jpg`, `round_wet_zoom.jpg`: y = 1350-1750; `wash_dry_full.jpg`).
  Busy p50 (ms, scribble runs 1-3 / fastC runs 1-3): Wash 69.9 57.2 61.1 / 54.2 71.8 108.0; Round 73.1 55.3 60.6 / 54.6
  18.4 68.0; Mop 68.4 54.6 55.1 / 61.3 67.5 61.3; Granulating 71.5 56.9 50.2 / 61.4 46.8 23.5. Same range as 12-06
  (55-87 ms, run-to-run noise as before); 0 refusals. Phone 28.4 -> 32.2 C over the session, no throttling seen.
  Not checked: the owner's own painting by pen. Landed on `joy-creator` 12-07 (840bc8991).
- **12-08 Note 9, 22 media brushes, pre-fix (88f320f3d) vs today's main (840bc8991), cloud builds** (wash seam check session):
  cloud tests on 840bc8991 pass (jb-core 3140, jb-androidkit 1487, jb-android 755). One pass of all 22 brushes (scribble +
  fastC) on each build: no crash, no refusal, level within run noise (paste and dry brushes swing both ways; Knife 2 and
  Scraper flicks one-frame strokes in both). Wet scribbles looked 10-15 ms worse at p95 on main in the first pair, so a
  wet-only re-run in the other order (main twice, then pre-fix twice): medians of 3 runs, busy p50 main / pre-fix (ms):
  All-round 50.2/66.7, Round 50.4/50.7, Wash 58.1/53.3, Dry brush 52.5/51.1, Water 48.2/49.8, Thirsty 49.9/51.3; p95 Wash
  76.5/65.3, Water 73.6/63.2, Round 76.8/67.4, the rest level. A single build's own p95 spans 15-20 ms (Wash pre-fix 61-81),
  so this is level; at most a few ms of extra water work in the slowest frames of a spreading wash. Phone 30.7 -> 33.7 C.
- **Seam repro on a plain pre-fix main: NOT reproduced** (12-08, Wash + Round 256 px, tilt 0.2/0.35, 2-way symmetry, wet
  sheet, 20 s settle, 2 runs, a shot every 3 s; same on main). A straight-line scorer (tool strip left out) gives the 12-06
  seam shots 5.1 and 7.6 at y = 1535 and 0.8 for the 12-07 fix shot; both builds today stay at 1.0-1.6 near y = 1536 and no
  straight line anywhere. The strokes were dark and reached past y = 1536, so the thin pale film that showed it on 12-06 did
  not form there. So the seam has only ever been seen on the media-speed-3 builds (12-06), never proven on main; the fix's
  cause is sound (the ring is the same code on main) and the 12-07 bench shows it gone. Next if wanted: pale colour
  (`jb_bench_colors`), strokes ending above y = 1536.

## Found
- Oil stepped every 0.3 mm at any size. A size-scaled step is on `engine/media-speed` (`PasteBrush.stepScale`).
- Oil collapses once behind: a whole stroke can land in 3 frames. A per-frame budget is on the branch (`PasteSpacing.behind`).
- Each oil step still costs about 12 ms at 256 px. This is now the limit; cause not yet measured.
- Water at 256 px spends about 64 ms a frame in flush (look render, tile copies).
- Size limit: oil at 380 px and 512 px is REFUSED ("reaches further than this phone can hold"), 100 areas of 62.

## Results, Note 9, fast bench scribble (evidence: joybrush/evidence/media-speed-20261031)
| Brush | Before, media frames | After |
|---|---|---|
| Palette knife 1, 256 px | 6 | 21 |
| Oil round, 90 px | 3 | 13 |
| Oil round, 256 px | 4 | 5 |

## Plan
1. [x] Step with size; budget per frame.
2. [ ] Owner feel test of the branch: wide hops may show as scallops in a burst.
3. [ ] Measure one oil step's parts: does each framebuffer switch reload the whole atlas? Try invalidate or a smaller target.
4. [ ] Simulate large brushes at half resolution (4x fewer pixels), if the look survives.
5. [ ] Water: cut flush; same half-resolution question.
6. [x] Lift the 380 px refusal. (Done 10-31, 75e055f8d: oil asks the atlas for the box it paints; 380 and 512 px are not refused. Checked 11-13.)

Target: 10-20x. Not reached.

## Result 2026-10-31 (Note 9, landed on `joy-creator` the same day; the owner has looked at speed, not at sharp turns)

Measured first: 84 % of an oil step was the pixel shader, framebuffer switches about 10 %. Telling the driver a pass overwrites its box did nothing and was dropped.

- A bilinear read on a texel centre is one read (`jb_bilinearLS`): no pixel changes. Look reads about 64 to 16.
- Pixels past the brush leave before the noise.
- Stroke noise is one texture read (`MediaPasteNoise`), not four hashes: same kind of noise, not the same bytes.
- Oil asks the atlas for the box it paints, so 380 and 512 px are no longer refused.
- Steps grow with the root of size, bursts stretch to 12 % of width. Blades: 12 % of the 1.2 mm edge, ease over 2.5 mm (`bladeEaseMm`, 0 = old), paint creeps along lanes and thins out.

| Second stroke, scribble | Start of day | Now |
|---|---|---|
| Oil round 256 px | 578 ms, 5 media frames | 74 ms, 45 |
| Oil round 90 px | 734 ms, 3 | 33 ms, 87 |
| Knife 1 256 px | 6 media frames | 36+ |
| Water 256 px | about 100 ms | 75 ms, look 43 to 26 ms |

Every media brush at its own size and paste brushes at 256 px: 26 runs, no crash, no refusal (`evidence/media-speed-20261031/all-brushes`). `mediaAtlasLedgerProbe` and `mediaAtlasProbe` pass; suites 0 failures.

Open: oil at 512 px (about 500-900 ms); water under 50 ms; the first stroke after opening (over 1 s on the bench, which paints before idle prewarm finishes; not measured in real use); a step wider than 5 tiles logs that its brush reads past its tiles (about 512 px).

## Found by the owner on this build, 2026-10-31

**The razor-cut eraser.** A pink knife line, then lines across it, cut boxes out of the first. Those boxes were the crossing steps' own rectangles. A media frame failed near the end of the first line (14:43:28, a short toast; the exception was not logged, so its cause is still open), and the catch released the engine without writing it back. The look is written every frame and the stores only at a stroke's end, so the stores stayed blank while the look showed the line, and they still counted as agreeing. The next stroke loaded the blank stores and redrew its boxes from them.

Fixed: a failed frame ends the stroke through the same flush as a refused one, the engine writes back before it goes, and if that fails too the looks are distrusted so the stores are dropped on load (flat paint, never a hole). `a media frame failed` now goes to logcat under `JoyBrushMedia` with its stack. `mediaFailureProbe` (Palette knife 1): 37,488 of 185,375 laid pixels lost the old way, 0 of 193,853 now.

**The cul-de-sac.** At a sharp turn the whole body swung round the pen point, sweeping the outside of the corner. `PasteTrail` keeps the pen's path; a hair brush or trowel lies from the pen to the point one body-length back along it, so the tail stays on the path. Round a corner the body cuts the inside; doubling back the ends meet and it turns about its middle, shortening as it goes. `FOLLOW_SLACK` 1.1 stops a hand's wobble making it breathe. Blades keep their own steering. `Sharp turns` in a brush's settings keeps the old swing (`PasteBrush.turns`, bench `jb_paste_turns`). Note 9 `turns` stroke, before and after: `evidence/media-speed-20261031/turns-swing-vs-fold.jpg`. The fan is wider than long, so it has no body to swing and gains little.

After both: 14 scribble runs, no failed frame; Oil round 256 px second stroke 43 ms, 60 media frames (was 74 ms, 45). `mediaAtlasProbe`, `mediaUndoProbe`, `mediaFailureProbe` pass.

## Second session of the owner's testing, 2026-10-31 evening

The turns look right to him. A long stroke then dropped a square. The log held two faults:

- 16:29:40 `Board tile copy failed`, from `reserveStores` through `writableMediaTiles`, copying a tile on first touch. The failed-frame path kept the paint, so the stroke ended but nothing was lost. The real cause is still open: the old check could not tell a lost source tile from an error another pass left behind. The copy now clears and logs an earlier error, names the source and target status when it does fail, and a lost source tile starts blank (`JoyBrushTiles`). A tile retired twice is refused and logged with its stack, and texture 0 no longer enters a pool. Those were the suspects for the lost tiles: two tiles sharing one texture.
- 16:30:48 the drawing's 315 MB room ran out and strokes were refused. `writeStores` dropped everything when one new tile did not fit, which left the same stale stores as the failed frame, and the next stroke cut boxes. Tiles that have stores now get their paint, a new tile keeps its look as plain pixels, and the refusal is still said. `mediaFailureProbe` room run: 0 of 172,898 pixels lost.

Room: raised to 1 GB on a 6 GB phone, then put back to 256 MB (315 MB on the Note 9) before landing. A save holds every store in the 512 MB heap at once, so a bigger room would make saves run out of memory. The figure is about 7 by 7 cm of oil: raising it needs saves that stream to disk.

Oil flat and Fan blender ship with Leans at 0.7 (it was 0 on every brush, so which way the pen leaned did nothing). Round is unchanged. A burst's stretch is now measured from the smaller of a hair brush's width and twice its length: the fan's corners showed as fins in fast strokes at 280 px.

## Codex review of the 10-30/31 work, 2026-11-01

Six findings, all checked against the source and fixed:

1. Symmetry lanes used the old smoother while their recordings kept the chosen stabilizer: lanes now use the same one (`SymmetryStabilizerTest`).
2. Tapered or dashed symmetry strokes replayed shaped although they were not drawn shaped: such a stroke now stays plain paint. Shaping every lane is still owed.
3. The first paste step could overwrite a bound texture by making the noise late: it is made before the passes bind.
4. A hop shrinking after a backlog could land a step behind the last sample, off the path at a corner: the leftover is clamped (`aHopShrinkingAtACornerNeverLandsOffThePath`).
5. Shared folder repair stopped at the first failed copy: each drawing now fails alone and is retried by `backfillFolderCopies`. Partly covered already by that backfill.
6. A failed write during recovery cleared its pending work and skipped the fallback: any tile not written is now distrusted (`mediaFailureProbe` writeFailed: 0 of 163,268 pixels lost).

Not proved on the phone: 1 and 2. `lineParity` reports "refused at pen-down" on the build before these fixes and after, so editable-line replay was not exercised there.

## Second review: open engine items, 2026-11-01

Full text: [CODEX_REVIEW_WAVE2_20261101.md](../joybrush/reviews/CODEX_REVIEW_WAVE2_20261101.md). Checked against the source so far:

- E1 reopen races its outgoing save: `restoreWorkingFile` reads at once; plausible, timing not proved.
- E2 export can run out of memory: the writer catches `Exception` only. Confirmed.
- E3 atlas memory admission: not checked yet.
- E4 saves hold everything in the heap: confirmed (`readContents`). This is what holds the paint room at 315 MB.
- E5 masked stroke previews: not checked yet.
- E6 a stationary hold paints nothing: confirmed (`MediaSpline.add`).
- E7 distant tiles fail the atlas table: confirmed; it throws, so it takes the failed-frame path.
- E8 Library thumbnails fail on line drawings: confirmed in the Note 9 log; fixed 11-12 (`thumbnailOf` draws `ExportPicture.asShown`). `ThumbnailLinesTest` fails on the old code with the phone's own error and passes now; not installed on the Note 9 (another session's 19:56 build was there).

## Third review: engine and atlas, 2026-11-01

Full text: [CODEX_REVIEW_WAVE3_20261101.md](../joybrush/reviews/CODEX_REVIEW_WAVE3_20261101.md). All ten read true against the source.

| # | Finding | Result |
|---|---|---|
| T1 | A sleeping engine's freed names deleted again at release | Fixed from the source; `mediaFailureProbe` sleepThenRelease passed but did not exercise it: the Note 9 reused none of the 32 names |
| T2 | Water steps that ran in the park never reached the stores | Fixed from the source (`publishParked`); no test can prove it yet |
| T3 | A full park lost a step already run | Fixed from the source (`keepNextInStores`); not exercised |
| T4 | Failed park storage or copy counted as kept | Fixed (`MediaTex.make` refuses, `copyFailed`, a chunk is all or nothing); failure not injected |
| T5 | A tile whose storage failed was used anyway | Fixed (`refuseFailedStorage`); failure not injected |
| T6 | Cleanup could throw before the stroke's undo step | Fixed: cleanup follows the undo step |
| T7 | The look read a half being overwritten in odd water steps | Fixed: it reads `finishedPaint()` |
| T8 | Oversized frames never split | Fixed; the two halves share the frame's water steps |
| T9 | A dry measurement taken before new water marked it dry | Fixed (`wetSinceQuery`) |
| T10 | Any noisy control excused every difference | Fixed: only the tiles the control differs on are excused, and a noisy control reports `inconclusive` |

T1 is a possible cause of the four black tiles of 10-31, not a shown one. A deleted name that is bound again comes back with no storage, which is what jdb found on them, but it needs the driver to reuse the name, and the Note 9 did not in the probe. Both tile failures stay unexplained.

`mediaAtlasLedgerProbe` with watercolour: 87 tiles differ between two roomy runs, so water has no exact answer and the probe is inconclusive. 18 tiles differ beyond those, before and after the park fix. Oil is exact: 0 tiles differ. Water parity needs a run with a fixed clock before T2 and T3 can be proved.

- Status 11-28: E1 fixed on `joy-creator` (the reopen waits for the outgoing save, WorkingSaveBarrier; closed in [the live-save handoff](../joybrush/reviews/LIVE_SAVE_HANDOFF_20261104.md)).
- Status 11-12: E1 is Codex's (JB-LIVE-SAVE), E2 fixed (export catches running out of memory), E3 on [ATLAS-SOLID](ATLAS-SOLID_never_refuse.md), E4 belongs to the save lane, E6 and E7 fixed, E5 handed to Codex on the board.

## 2026-12-05: water at 256 px, tilted, measured on the Note 9 (JoyBrush solid session)
- Today's main (b712ed389), four wet brushes at 256 px, phone tilted (0.2, 0.35), scribble + fast curve, 3 runs, from CPU 36 C:
  a frame takes 53-66 ms (Wash 65, Mop 63, Granulating wash 59, Round 53); the wet sheet is 55-65 ms of it on a scribble,
  water runs at 0.2-0.7 x real time. 0 refused, no errors.
- Tried: the tilted flow pass reading the bead and its slope from 12 shared texels instead of 20 (`jb_wet_flux.frag`
  `beadHere`, branch `claude/jb-water-bead-share` 2a6ba4bc2). Bit-exact in the PC lab (`media_atlas_parity_check.js --base HEAD`:
  0 differing values in 10 scenarios; a broken copy shows 519k-729k on the tilted ones); cloud core 3075, androidkit 1469,
  android 690 pass. **Same speed on the Note 9** (each brush within +-5 %, both runs from cool). Those reads are not the limit,
  so it is NOT landed (no speed bought). Next lever to measure, per pass with `JoyBrushWaterProf` (unset it after): the
  sheet's update pass and look, then WATER_SPEED road steps 2-3.
- Big knives (Knife 2/3, Scraper, 440-480 px): 150-1000 ms a frame on main (12-04 22:48 log), nearly all paste steps: blade
  steps never grow with size (`Paste.kt` line 339, `baseMm` for blades). Paste code belongs to the oil heap session until it lands.

## 2026-12-05 evening: where big watercolour's time goes, measured on the Note 9 (Media speed 2 session)
Wash, Round, Mop, Granulating wash at 256 px, phone tilted (0.2, 0.35), scribble + fast curve, about 600 thousand wet cells.
A scribble frame is 62-71 ms; the wet sheet is 52-60 ms of it: update pass 18-21, flow pass 11-13, bead 4-6, tail copy 4-5,
look 4-5, painting the canvas 9-10.

Tried, both bit-exact (PC lab `media_atlas_parity_check.js --base HEAD`: 0 of 258 M values differ, broken copy caught;
failing-first test `WetPassBytesTest`, cloud jb-androidkit 1471 and jb-core 3110 pass), branch `claude/media-speed-2`
(08507cffa, 288e12bd4):
- the update pass reads each neighbour's water once instead of three times;
- the bead field is one half-float channel instead of four (only `.r` is used).

**No speed on the Note 9, so NOT landed** (same lesson as the bead-share try above). Same build, old against new update
shader, alternating four runs: 33.5 against 33.4 ms of update per million cells. Main (a667d9d87) against the branch: same
frame times; the bead pass about 0.3 ms quicker, within noise. Every media brush (33) flat plus six wet brushes tilted on
both builds in the same hour: 0 failed frames, 0 refusals.

The ceiling, measured with do-nothing test shaders (never shipped) that keep each pass's reads and writes:
| | Real | Update maths removed | Flow and update maths removed |
|---|---|---|---|
| Update pass, scribble | 17-20 ms | about 9 ms | about 7-8 ms |
| Whole frame, Round scribble | 69 ms | 58 ms | 49 ms |
| Whole frame, Wash scribble | 62-63 ms | 61 ms | 50 ms |
| Water speed | 0.39 x real time | | 0.55 x |

So even deleting all the sums buys about 1.3-1.4x. The rest is moving bytes: four RGBA32F planes per cell, read and written
every step. 10-20x needs fewer cells, lighter numbers or fewer steps, and each one changes the look:
- A coarser wet-sheet grid. "Water detail: Fast" does NOT reach the wet sheet: the owner chose the finer grid on 11-11 ("I'd
  rather have it flow just a little bit slower and be less pixelated", `JbCanvasView.setMediaFastWater`), so Fast only
  speeds the old in-the-layer water (bench `jb_coarse_water` changed nothing on the sheet, 12-05). What coarser grids
  would buy (bench `jb_sheet_long`, same four brushes, scribble, 18:52-18:55, one build, CPU 57-65 C):

  | Cells along the screen | Wet cells | Frame | Water speed |
  |---|---|---|---|
  | 1280 (today, the owner's pick) | about 600 thousand | 54-74 ms | 22 steps/s, 0.34 x real time |
  | 896 (the old Fast) | about 330 thousand | 48-64 ms | 31 steps/s, 0.60 x |
  | 640 | about 190 thousand | 41-52 ms | 41 steps/s, 0.71 x |

  At 640 the two water passes halve (update 17 to 8-10 ms, flow 11-12 to 7) but painting the canvas (10-14 ms), the look
  and the copies stay at full resolution. So a coarser grid doubles how fast the water runs, not how fast frames come.
  0 refusals, no errors in any run.
- 16-bit water planes would halve the bytes but change the result; needs a look check.
- The tail copy (4-5 ms on every frame with one water step) could become a swap of the paint halves; about 70 uses of
  `state[0]` in `MediaLayerEngine` would follow it. Worth up to about 7 %.
Bench scripts and logs: the orchestrator's notes folder, `media-speed-bench/` and `media-speed-2-20261205.md`.

## 2026-12-10 MED-d: the 1.3 s first wash happens on the first two starts after an install (Note 9 queue 118)
Cold starts (force-stop, no reinstall between), Wash 256 px at 1.5 s: after install **1314 ms**, again **1286 ms**, third
**100 ms**; Oil then Wash **72 ms**, again **34 ms**. So the leftover wait is the shader compile before the phone's own shader
cache holds the sheet's programs (it took two starts to fill), not every session. Left in MED-d: those first starts after each
update (an app-owned program-binary cache, or compiling the sheet's programs on a second GL context).

## 2026-12-11 MED-d done: shader programs saved as the driver's binaries (branch `claude/jb-medc-20261210`, f63b5d298)
Every JoyBrush program (`GlProgram`, through `GlProgramConstruction`) is now looked up first in the app's own folder
(`noBackupFilesDir/gl-program-binaries`, which an update keeps; the phone's shader cache does not survive an install). Key:
SHA-256 of the driver (vendor, renderer, version, build fingerprint) and both shader sources, so an edited shader or a new
driver compiles afresh; a binary the driver refuses is deleted and compiled again. 24 MB cap, oldest-used dropped first
(`FileProgramBinaryStore`). Bench `jb_gl_binaries` (shipped true). Tests: `GlProgramBinariesTest` (cloud jb-androidkit 1551 and
jb-core 3246 PASS). Note 9 queue 342, Wash 256 px 1.5 s after a cold start: after the install **1452 ms** (fills the folder,
29 programs compiled), after a reinstall **88 ms** (40 loaded, 3 compiled), reinstall with `jb_gl_binaries` off **1335 ms**,
reinstall then Oil and Wash **48 ms** (53 loaded, 0 compiled). Queue 343: probes and every media brush on loaded programs
PASS: atlas probe 0 px against the window (50 banded steps), undo and failure probes with Palette knife 2, all 24 media brushes 48 strokes, 0 refused. Left: the very first start after a fresh install still compiles once.

## 2026-12-11 MED-c: wider blade hops while behind did not cut the steps (tried and reverted, 971797dea / 5d0203d27)
Tried: a blade that falls behind may stretch its hops to a fifth of its 1.2 mm edge (0.24 mm, the bound
`aBladeNeverHopsPastItsThinEdgeEvenGrownAndBehind` holds) instead of 12 % (0.144 mm). The unit test showed the stretch
(jb-core 3248 PASS), but Note 9 queue 344 (Knife 2 + Scraper at 110 and 440 px, 0.2 vs 0.12 alternating, 2 runs each)
showed no fewer steps a scribble: the bench's replay rarely has more than [PasteSpacing.FRAME_STEPS] steps waiting when a
sample is added, so `PasteSpacing.behind` seldom applies; the work is per frame, not per backlog. Knife 2 pictures looked
alike; all media brushes passed. Reverted rather than ship an unproven look change. Still open in MED-c: per-step fixed
cost (~0.8 ms at 110 px: three passes and FBO switches) and pairing banded steps (needs a proof that the brush pass reads
only inside the grown bands, else grown rect strips cost as much as they save).

## 2026-12-22 MED-c 2 and W1-MEDa (jb-paint)

- **MED-c 2, landed off** (`MediaLayerEngine.PAIR_BANDS_SHIPPED = false`): banded knife steps pair as boxes do, one copy-back per two
  steps and thin strips for the rest (`PasteRegions`, host-tested). To switch on: `mediaAtlasProbe` with `jb_pair_bands` true, 0 px
  differing and `pastePairedBandSteps` > 0, then the speed at 110 and 440 px. Note 9 entries `1261-jbpaint-knifeproof` and `-knife`.
  The first try lost the phone (off the network after 7 min); its log is empty from the start, so the bench never reached the knife.
- **W1-MEDa, landed as a trial, off** (⋯ Drip detail; bench `jb_coarse_run`): with the pen up on a tilted page, running water moves to an
  engine of 2 x 2 cells and comes back to full detail when it settles, the page goes flat or the brush touches (`CoarseRun`).
  Note 9 `1261-jbpaint-coarse`, tilted Wash, four runs of one stroke: off 70-99 ms a frame (mean 88), on 56-68 (mean 62). In that build the wash went coarse and back 26 times in
  a hold: outflow is per cell, so the same drip reads half as fast on cells twice as wide. Fixed (flow in full-detail units, back only
  under 0.5 mm/s); the rerun with pictures is `1262-jbpaint-coarse`.
- A bench could paint with the wrong brush: brushes that load late put the screen's own brush back. Fixed (`applyLateTool`), and seen working on the Note 9.

### Results on the Note 9, later on 12-22 (these replace the "owed" notes above)

- **MED-c 2:** no gain from banded pairs (queue 1273); stays off. The Scraper at 110 px is still about 100 ms a frame.
- **W1-MEDa:** proved in queues 1290 (off/on pictures at four tilts) and 1291 (speed): about 88 -> 65 ms a frame, one move each way.
  The first pictures showed a grey ghost of the drip, half as far from the corner and half the size: the sheet's lean look shader
  (`JB_LOOK_SHEET`) was built without the coarse switch (`JB_WET_COARSE`), so it drew the half-size water at full-detail addresses.
  The water itself was right. Settled water goes coarse again only above 10 mm/s (`CoarseRun.AGAIN_FLOW`), which ended the flicker.

## 2026-12-23 MED-c closed: a blade's steps painted many at a time (jb-paint)

- **Where the time went** (queue 1355, parts left out one at a time): not the blade's rules. With the blade moved off the canvas a
  step cost the same 1.1 ms; with the canvas pass not drawn, 0.43; an empty step, 0.07. The phone loads and stores the pass's
  tiles for every step (about 100 000 px of boxes at 110 px), 70 to 90 steps a frame.
- **The other route** (`MediaLayerEngine.pasteStepsAtOnce`, `PasteBatch`, `PasteBladeGl`, `jb_paste_blade.comp`): up to 64 steps in one
  compute dispatch over a copy of the canvas round them: load once, every step in order, store once. The blade's rules are one text
  both ways include (`jb_paste_blade.glsl`).
- **Same picture:** `mediaAtlasProbe` `atOnceVsWindowPixels` 0 on all eight strokes, 99 steps run that way (1356, again as shipped in
  1359). The probe's `pass` now asks for it.
- **Speed, ms a frame p50, both ways in one run on the Note 9** (off -> on):

| Blade | 24 or 30 px | 110 px | 440 px |
|---|---|---|---|
| Scraper | 87-275 -> 16-22 | 97-317 -> 26-38 | 43-51 -> 45-68 |
| Palette knife 2 | | 33-43 -> 24-35 | |
| Palette knife 3 | 41-60 -> 19-23 | 40-55 -> 24-35 | 42-51 -> 36-61 |

- At 440 px a step was 5 to 15 % dearer, so a frame whose steps look at more than 4500 cells each goes by the passes as before
  (`PasteBatch.QUICK_CELLS`, break-even about 5500). That rule came after 1359 and is host-tested, not timed again.
- Falls back to the passes: OpenGL ES 3.0, no compute, a selection clip, a window engine, no memory. Programs are built in idle time
  after a drawing opens. Bench: `jb_steps_at_once`, `jb_paste_without`, `jb_step_cost`.

## 2026-12-23 Half an hour of painting: what it found (jb-paint)

Bench `mediaSoak` (`--ef jb_soak_minutes`): eight brushes of all three media, three layers, five views, undo and redo as a hand does;
every ninth stroke the whole drawing is read around the stroke, its undo and its redo, and after only looking.

- **Paint:** 88 checks in 799 strokes (queues 1363, 23 min; 1367, 18 min), no difference that should not be there. A redone wash that is
  still wet is compared on the other layers only. **Memory** 164-230 MB, level. **Battery** 38.5 C at most. No stroke refused.
- **Fixed, a wash beside another brush:** the wet sheet ran in every frame of a pencil or oil stroke on another layer, though damp
  water needs a few frames a second. It now gives way (`WetSheetMath.besideWaitMs`): damp always, running water only where its frames
  come round slowly (its clock then runs slower during the stroke). A phone that keeps up runs it as before.
- **Fixed, the first stroke after picking a layer (EVD-l3):** the atlas moved to the new layer inside that stroke's first frame. It
  moves 80 ms after the pick now, between strokes (`JbCanvasView.layerPicked`, `MediaCanvas.warm`), and is woken for it if it sleeps.

Old and new in one run (1367, Note 9, ms):

| Case | Brush | Frame p50 old -> new | Longest gap old -> new |
|---|---|---|---|
| Wash running | 2B | 62 -> 31-45 | 98-159 -> 62-97 |
| Wash damp | 2B | 77-88 -> 41-43 | 125-292 -> 96 |
| Wash damp | Oil round | 196-333 -> 119-135 | 200-336 -> 132-151 |
| Layer change | 2B | 30-39 -> 36 | 240-279 -> 69-95 |
| Layer change | Oil round | 278-305 -> 111-134 | 280-307 -> 155-160 |
| Layer change | Palette knife 2 | 27-32 -> 32-33 | 244-291 -> 58-106 |

Oil round beside a wash still running did not gain clearly (105-156 -> 119). In the painting itself, 1363 -> 1367 (two runs, so only
roughly): Oil round 246 -> 80 ms a frame, Scraper 276 -> 84, 2B 60 -> 36.

- **Left (MED-f):** big quick oil strokes while zoomed out: 130-200 oil steps, or 1200-1900 of the Scraper's, in one frame, 0.3-0.55 s.

## 2026-12-23 Big quick oil strokes zoomed out (MED-f closed, jb-paint)

**Where the time went (queue 1368):** a step of oil took 4-5 ms, and about 4 ms of that was the drawing pass around the paint: three
framebuffer switches and some 600,000 pixels loaded and stored for about 20,000 painted. The paint rules themselves were cheap.

**The new way:** the canvas under a run of steps is loaded into buffers once, every step is its own compute jobs on it, and it is stored
once. Oil brushes: `jb_paste_hair.comp` (`PasteHairGl`, `HairBatch`). Blades: `jb_paste_blade.comp` (`PasteBladeGl.paintWide`). Both ways
include the same rule text. Bench switches `jb_hair_at_once` and `jb_blade_wide` paint the old way.

- **Same picture:** 0 pixels different, old against new, on the Note 9 (1369, 1370, 1374, 1391, 1417).
- **Very big oil brushes keep the old way** (mean box over 100,000 cells, `HairBatch.QUICK_CELLS`): at 440 px the new one was slower.
- **A stroke before the programs are built:** normally they are built while the app idles. A blade builds its own a little a frame inside
  the stroke. An oil brush paints that one stroke the old way and builds at pen-up.

Old and new in one run, quick 0.6 s strokes, longest wait in ms (lowest and highest of 1391 and 1417; the phone ran slower in 1417,
old and new alike):

| Brush | 60 % zoom old -> new | 1:1 old -> new |
|---|---|---|
| Impasto flat 160 px | 351-555 -> 75-197 | 82-244 -> 46-62 |
| Oil round | 213-386 -> 74-168 | 87-228 -> 35-74 |
| Palette knife 1 | 207-338 -> 83-167 | 112-218 -> 54-110 |
| Scraper 110 px | 189-227 -> 29-168 | 94-304 -> 24-35 |
| Palette knife 2, small | 48-139 -> 33-63 | 32-82 -> 25-34 |
| Palette knife 2, normal | 162-332 -> 52-184 | 187-234 -> 30-100 |

The first launch of the 1417 soak is left out: its log reader dropped out and the script started it again.

- **Checks:** soaks of 3 to 8 minutes, no paint changed that should not. Cloud suites on 7eb2eae4fd: core 3418, androidkit 1707,
  android 1044, none failed. After the rebase: the media tests and the app compile.
- **Left:** a very fast zoomed-out stroke can still wait 0.1 to 0.2 s, and so can the very first stroke of a freshly opened app (111 to
  196 ms once, 1417; its other strokes stay under 85). The owner's feel is owed.
