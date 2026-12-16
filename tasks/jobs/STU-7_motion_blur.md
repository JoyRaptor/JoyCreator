# STU-7: Motion blur in Studio (items, puppets, effect layers, filmed video)

**Milestone:** after launch (FUTURE_PLANS S14), started early on the owner's word 2026-11-22  ·  **State:** 🔨  ·  **Owner:** Codex builds, Claude (Opus 5.5) manages and reviews  ·  **Checked:** 2026-11-22 against `37debfa0e`

> **Owner, 2026-12-06:** the "Avatar only until 12-11" pause is **lifted** (new account, full speed on all of Joy Creator). Any "after 11 Dec" / "after 12-11" in this card or in its side branch's resume note no longer applies: resume now. The session that held this job is gone and its BOARD claim was released; claim it afresh. Where it stopped: [move triage](../audits/MOVE_TRIAGE_20261206.md).





## 12-11: STU-7c blind A/B corpus built, audit passes; owner review next (agent; owner has not looked)
- **Corpus: 32 shots, every required tag** (`blind_review.py audit` passed: 26 authored, 6 footage). All captured on the Note 9 from test-only code (no app change):
  - `MotionBlindCorpusTest` (20 authored): still, slides (slow, fast, diagonal, vertical), zoom in/out, spoked wheel, crossing, curved arm, highlight dot, alpha edges on black and on white, step key, alternate drawing and 8 fps flipbook hold (sprites), fence pan, dolly-zoom look, flash, low light. Reference: 17 sharp export frames with every key shifted -8..+8 ms (180 degrees centred at 30 fps), averaged in linear light. The export renders a frame time on its 30 fps grid (1017 ms comes out as the 1033.3 ms frame), so the samples shift the animation, not the render time. Queue entry 390.
  - `MotionBlindClipTest` (6 clip timings): 2x retime, hard cut, dissolve, freeze (still loop), loop, ping-pong backward leg (also the `reverse` tag). Studio edits a 30 fps test film; the reference is the same edit on its 240 fps master with each clip's source window moved across the shutter. Entry 360.
  - `MotionBlindFootageTest` (6 footage shots): the owner's high-speed clips from 11-27, pushed to the app's own folder for the run and deleted after; references are the existing 240/480 fps exposures. Entry 320.
- **Packet:** private, outside the repo, at `C:\Temp\stu7c-blind-20261211\c7-blind\review\index.html` (64 pictures, 4.4 MB; contains owner footage, so share only with the owner). Key and corpus beside it. Score with `blind_review.py score` on the returned ratings.
- **Speed ramp:** Studio has no clip speed-ramp control, so `speed-ramp` is accepted but no longer required (orchestrator, 12-11). **A speed-ramp feature, if built, must add that shot back** (move the tag into `REQUIRED_CORPUS_TAGS`).
- **What the pairs show (for the owner to judge, not verdicts):** authored slides, zooms, wheel and alpha edges sit within 0.0-2.5% of their references. The step key, alternate drawing and flash differ by design: Studio blurs motion only, so a jump, a drawing swap or a flash inside the shutter shows once, where the reference double-exposes it. On the clip film Studio blurs plain playback, 2x and loops more weakly than the reference (0.7% vs 2.4-3.0% of the frame off sharp). It does not blur a dissolve's frames (documented: frames in a transition stay sharp), the first frame after a cut (the cut fence) or a ping-pong backward leg (new row STU-7o).
- **Checked on the way (orchestrator ask):** paused at 1017 ms the preview shows the same frame as the export's still (both round to the nearest 30 fps frame, 1033.3 ms: 0.24% apart, 3.09% from the 1000 ms frame). No timing bug. Test `MotionOrderParityTest.aPausedPlayheadBetweenFramesShowsTheExportsStill`, entry 310.
- **Learned:** a video clip exports at its source frame rate (only stills and fillers are pinned to 30 fps), so a 240 fps clip makes a 240 fps file whose 180 degree smear is 2 ms. A repeating pattern moving a period a frame defeats the footage blur's motion estimate (checker test film, entry 350), so the clip film uses random cells.

## 12-11: STU-7k, STU-7l, STU-7m Note 9 checks done (agent; owner has not looked)
- STU-7l + STU-7m look: the whole `MotionOrderParityTest` (16 cases) on the Note 9, joy-creator `45b0f8959` (queue entry 190), every picture pulled and looked at. Two PiPs, normal, still and ping-pong loops, styled and letter-animated titles, preset sprites, visualizers and a transition all draw as the true-order export does (preview vs export 0.0-1.87%; the plain frame reads 0.53% there, the phone's decoder floor). Still loop repeat 2.4%: the paused editor's background a shade darker than the export's, layer order and placement the same. The silent classic visualizer read 0.53% against an emulator-set 0.5% bar: both pictures show the same nothing, so its bar is now 1% (the bug it guards was 1.2%).
- STU-7k timing: new phone-only `MotionPlayingTimingTest` plays a blurred 1920x1080 clip in the real editor at full speed and reads the debug frame log (`studio_debug_motion_preview_timing`). Note 9 (entry 220): 87 frames from 1 s on, median 3.65 ms, p95 11.30 ms, max 259 ms (a program build), 1% over 33.3 ms (entry 210, read by hand: 80 frames, 2.23 / 7.57 ms). The whole frame is far inside the film's 33.3 ms. Not measured: the added cost over a sharp PLAYING clip (a sharp clip never engages the GL chain); MotionTimingTest's interleaved 720p figure stands for the §8 gate (16 taps +3.1-3.8 ms).
- Landed `2735b992f` (tests only: the timing test, the film helper's 1080p size, the silent visualizer's bar).

## 12-16: STU-7o LANDED, ping-pong backward legs blur
- `FootageSpans.eligible` lets a ping-pong loop blur; `loopPass(..., reversedReady)` gives each leg `PingPongLeg`'s window, a backward leg's span in the reversed copy's own time (`Span.reversed`). The export puts the High gather on the reversed copy; the preview reads the leg's file from the playlist (`FxLivePreviewController.playsReversedCopy`).
- Proof: `FootageSpansTest` 68 (planted `--old-pingpong-rule` fails 4); Note 9 `MotionFootageTrailTest#aPingPongBackwardLegTrailMatchesItsExport` queue 1112 passed (backward leg one frame vs sharp 2.57%, trail vs one frame 8.12%, playing preview vs trail export 0.0%), control 1113 (test only on joy-creator) failed it (0.0%). The NORMAL loop case beside it passed on both.

## 12-11: STU-7n LANDED, ping-pong loops in true order too
- `LaneRoute.pieceFallback` no longer sends a ping-pong loop to the old order, now that the paused preview shows its backward repeat (STU-5o, same landing). Only a transition's blend, cuts and removed spans keep the time-mapped route.
- Landed `5382cb941`. Proof (phone only, see STU-5o): `MotionOrderParityTest.aPingPongLoopDrawsTrueOrderInItsRepeat` at 3.4 s failed first on test-only `claude/stu7n-pp-first-20261211` (Note 9 entries 120-150: true and old export 0.0% apart); passes on the Note 9 (entries 170 and 180: 9.0% apart, preview 0.0% off the true export). PC lane harness 58 assertions, negative control `--refuse-other-loops` rejected. STU-7m's Note 9 look now covers a ping-pong repeat.

## 12-10: STU-7n part LANDED, still loops in true order; ping-pong waits on its preview (STU-5o)
- A clip with a STILL loop (holds its last frame for the repeat) no longer drops the project to the old order (`LaneRoute.pieceFallback`). The lanes stay on editor time while the repeat holds the frame, as for a normal loop (STU-7f).
- A PING-PONG loop keeps the old order on purpose: the paused preview shows the clip's last frame where the export plays the repeat backwards, 8.54% off in either order (run 48690048089). The preview's backward repeat needs the reversed bake (`FaditorEditorActivity.kickReverseBakeIfNeeded`), which a freshly opened project has not made. New row STU-5o; STU-7n's ping-pong half waits on it.
- Landed `26087682b`. Proof: emulator `MotionOrderParityTest.aStillLoopDrawsTrueOrderInItsRepeat` (at 2.9 s, inside the repeat): failed first on test-only `claude/stu7n-first-20261210` (run 48690048089: true and old export 0.0% apart); passes on run 48695883802 (9.0% apart, preview 0.78% off the true-order export; all 14 order cases pass). PC lane: `loopsAreOrderedInBoth` (normal and still ordered, ping-pong pinned to the old order) + negative control `--refuse-other-loops`. No Note 9 look (owed after the rush, STU-7m).

## 12-10: STU-7g LANDED (last part), visualizers in true order; STU-5n with it
- Visualizers no longer drop the project to the old order. Their rows sit at the bottom of the lane plan (under every lane, where the timeline shows them), so an effect layer above now changes a visualizer below it, as it changes a picture. **Look change for the owner:** before, visualizers drew over the effect layers. Export: each visualizer gets the plain route's own pass inside the lane composite (`ExportManager.laneVisualizers`: blended -> `VisualizerBlendGlEffect`, unblended VisLab look -> `VisLookGlEffect`, classic -> the blend pass at Normal). Preview: a rung from the visualizer view's frame (`FxLivePreviewController.buildOrderedPreviewRungs`, `WaveformOverlayView` keeps the frame instead of painting it). Rule: `LaneRoute` no longer refuses "waveforms". Landed `98b4fcdd8`.
- Two preview bugs found on the way, both fixed: ownership flipped every tick (the R11 path cleared what the ordered rungs claimed, so a paused editor never settled: the test hung to the job timeout), and the visualizer's picture was mixed by alpha twice (STU-1g's premultiplied trap; a VisLab glow came out ~25% fainter; this also fixes the older blended-visualizer preview).
- STU-5n: a clip with no sound data is silence for every look. The export used to leave a classic visualizer out and the editor kept its loading bars up for good; both now draw its silent frame (nothing, for bar styles).
- Proof: emulator `MotionOrderParityTest.aVisualizerDrawsInTrueOrder` (VisLab look "hypno", 0.9 x 0.6 of the frame, under the Invert layer, at 1000 ms): failed first on test-only `claude/stu7g-viz-first-20261210` (run 48623779117: true and old export 0.0% apart); passes on run 48679796131 (35.98% apart; preview 2.81% off the export at quarter size, 6.89% full size: the editor draws a VisLab look at its preview size, so its moving rings speckle; the bar is 6% at quarter size, where the faint-alpha bug measured ~26%). `aClassicVisualizerOnSilenceMatches`: failed first (run 48673819631, 4.88%), passes on 48679796131. PC lane: `visualizerIsOrderedInBoth` + negative control `--refuse-waveforms`. Studio CI 340/0. No Note 9 look (owed after the rush, STU-7m).
- Still on the old order: the blend of a transition, ping-pong and still loops.

## 12-10: STU-7g part LANDED, sprites playing a frame preset in true order
- A sprite whose frame track plays a preset (a named loop of cells at its own fps) no longer drops the project to the old order. The export already resolved the preset's cell (`SpriteFrameResolver.resolveCellAt`); the preview could not find how long that cell holds (`MotionTimelineBreaks.directCellWindow` answered null for preset keys). It now walks the same resolver from the playhead, inside the sprite and at most 4 s each way (`presetCellWindow`). Rule: `LanePlan.supportsOrderedSprite` no longer refuses presets. Landed `d4b1f8f47`.
- Proof: emulator `MotionOrderParityTest.aPresetSpriteDrawsInTrueOrder` (a two-cell sheet, white then yellow, a 1 fps loop under the Invert layer, at 1000 ms on the yellow cell; the paused preview opened on the white one): failed first on test-only branch `claude/stu7g-preset-first-20261210` (run 48610041989: true and old export 0.0% apart), passes with the fix (run 48610049741: 14.06% apart, preview 0.0% off the true-order export). PC lane: `presetSpriteIsOrderedInBoth` + negative control `--refuse-preset-sprites`. No Note 9 look (owed after the rush, STU-7m).
- Visualizers are next (fix on `claude/stu7g-waveforms-20261210`: their rows become the bottom of the lane plan, so effect layers above change them). Found on the way: a classic visualizer on a clip with no sound shows in the editor and not in the export (STU-5n).

## 12-10: STU-7g part LANDED, letter-animated titles in true order
- Titles with a letter animation (Text anim presets: typewriter, fade, rise, ghost, beam, matrix, unscramble, mask wipe, odometer, neon flicker; any granularity) now draw in True layer order; they dropped the whole project back to the old order. Both hosts redraw the title's raster whenever the letters move (`RigidTitleRaster.letterFrame`: the time inside the in/out zones, one fixed value between them) and the raster leaves room for the letters' travel (`letterReachPx`). The export (`GlImageOverlayEffect.drawOrderedTitle`) re-uploads on a new letter frame; the preview's raster cache key carries it. A letter-animated title draws sharp under motion blur in both hosts (its shutter needs one tile, as before). Rule: `RigidTitleRaster.supportsOrdered` (LaneRoute, LaneCompositeGlEffect, FxLivePreviewController); `supportsPlain` stays the motion blur's.
- Proof: emulator `MotionOrderParityTest.aLetterAnimatedTitleDrawsInTrueOrder` ("HELLO", UNSCRAMBLE per letter, at 400 ms mid-scatter; the paused preview opened at 0 ms where no letter shows): failed first on test-only branch `claude/stu7g-failfirst-20261209` (run 48523438278: true and old export 0.0% apart), passes with the fix (run 48527389127, class 9/9: orders differ over 3%, preview within 3% of the true-order export). PC lane: `letterTitleIsOrderedInBoth` + negative control `--refuse-letter-titles`; the non-plain title fixture is now a fading title. No Note 9 look (owed after the rush, STU-7m).
- Still on the old order (rest of STU-7g): waveforms (`LaneRoute.pieceFallback` "waveforms": the lane plan has no visualizer binding in either host) and sprites whose frame track uses presets (`LanePlan.supportsOrderedSprite`).

## 12-09 night: STU-7g part LANDED, styled titles in true order
- Titles with an outline, glow or shadow now draw in True layer order (they dropped the project back to the old order). The title raster leaves room for the decoration (`RigidTitleRaster.decorReachPx`). Still on the old order: per-letter animated titles, waveforms, sprites with presets (rest of STU-7g).
- Proof: emulator `MotionOrderParityTest` styled-title case (failed first on a test-only branch), PC `lane`, Studio CI. Owed after the rush: Note 9 look.

## 12-09 night: STU-7f LANDED, two PiPs and loops in true order
- Two or more picture-in-pictures now draw in True layer order (the second one used to drop the whole project back to the old order). The export already bound one blend per PiP; the preview one rung per visible PiP; only the shared rule refused. Code: `compositor/lane/LaneRoute.planFallback`.
- A clip with a NORMAL loop draws in true order in its repeats too. Ping-pong and still loops keep the old order until they have their own proof.
- Proof: emulator `MotionOrderParityTest` two-PiP and loop cases (each failed first on a test-only branch), PC `lane` (negative control `--refuse-two-pips`), Studio CI 191/191. Owed after the rush: Note 9 look.

## 12-09 night: STU-7j LANDED, a playing blurred frame works at 720p
- While a motion-blurred clip PLAYS, the editor's effects chain works at the plan's gate size (long side 1280) instead of the source's 1080p; the finished frame is smaller than both on a phone screen. Effects that reach by pixels keep their reach (`uTexel` stays one source pixel). Paused frames, scrubbing and test readbacks stay full size, so the picture you stop on is exact. Code: `FxPreviewTextureView.PLAYING_BLUR_LONG_SIDE`, `setMotionPlaying`.
- Proof: emulator motion suite (all), Studio CI 190/190. Owed after the rush: Note 9 playing timing on a 1080p phone clip.

## 12-09 evening: STU-7i LANDED, live preview under the 5 ms gate
- The live preview's smooth blur now runs its own 16-tap program (`RigidTextureShutterPass.PREVIEW_TAPS` 16, `RigidShutterPlan.TAP_PROGRAMS` gains 16; export unchanged). Note 9, `MotionTimingTest`, variants timed interleaved at 720p (the §8 gate's size): the 24-tap program added 5.4-6.9 ms over a sharp frame; 16 taps add 3.1-3.8 ms, picture within 4-7 levels of 255 of the 24-tap one; 12 taps 1.6-2.1 ms but 9-20 levels (the stepped look).
- Tried and dropped: gamma-2 light curves (fast, but up to 12 levels off the export's exact curve) and a linear-light source copy (no gain). Back-to-back timings were misleading: the GPU clock moved during the run, so variants are now interleaved.
- Note: the editor's GL chain renders at the source's size (1080p for phone video), not the gate's 720p; at 1080p the 16-tap program adds 4.8-8.1 ms. Lowering the chain's resolution under load is the plan's next step (§8 "under load").
- Proof: emulator motion suite (all) passes, Studio CI 186/186; final-build Note 9 timing queued (phone-queue 30-stu7-timing-final).

## 12-09 later: sped PiP LANDED; Note 9 re-time done (preview misses the gate)

- **Landed 12-09:** Note 9: the 2x PiP at 0.5 s shows the film's 1 s frame (0.0% off the 1x PiP at 1 s, true and old order); MotionOrderParityTest 4/4 (overnight phone queue, 12-09). The paused preview in the PiP box was 2.2% off on the phone (18.3% on the emulator): keyframe seek, row STU-5j.
- **STU-7b re-time:** Note 9 re-time 12-09 (MotionTimingTest, 1080x1920, 600 px picture): the live preview's 24-tap program takes 15.1-19.9 ms median (Heavy spin 19.9, Streak 15.3, 32 frames 15.1, Both 15.4), no blur 1.9 ms, camera 6-tap 4.3 ms. That misses the 5 ms added-cost gate; on 11-27 the 11-tap preview measured 4.6-6.0 ms, so the 24-tap cap made it about 3x slower. Export programs 9.7-72 ms (export only). New row STU-7i.
- **Next:** STU-7i (bring the live preview under the gate, e.g. back to the measured 11-tap cap or a two-pass smear), then two PiPs and loops in true order (STU-7f).

### Branch history (sped PiP)

- **Bug found and fixed:** a picture-in-picture with a speed change played its SOUND at that speed but its PICTURE at 1x (every PiP picture path added the time at 1x: both export frame readers and the preview's players and stills), so a 2x PiP showed half-speed pictures and stopped halfway through its film. One mapping now, `Clip.overlaySourceMsAt`; the preview's PiP players play at the PiP's speed; `LaneRoute` no longer refuses a sped PiP (part of STU-7f).
- **Proof so far:** emulator `MotionOrderParityTest` sped-PiP case failed first (run 48293367605: the 2x PiP's box 23.61% off the 1x PiP at 1 s, both orders) and passes on the fix (48293372377: 0.0% in both orders; the other three cases still pass); PC `lane` (mapping, source pins, planted 1x clock fails); Studio CI 183/183 (on `0b1e82d9b`, same app code).
- **Found (new POINTS row STU-5j when it lands):** a PAUSED PiP in the preview shows the nearest keyframe (`CLOSEST_SYNC`), not the exact frame, at any speed (18.31% off the export in the PiP box on the emulator). Logged by the test, not judged.
- **Resume (next session):** read `C:/Temp/phone-queue/results/10-stu7-sped-pip-and-retime/result.txt`. If `PASS MotionOrderParityTest 4/4`: rebase `claude/stu7-next-20261208` on joy-creator, push to joy-creator, docs (STATE row "Studio rigid motion blur", ROADMAP STU-7 step 2 row, this card, POINTS: add STU-5j +2; STU-7f stays open for two PiPs and loops), BOARD row removed. Read `timing.txt` against the 5 ms added-cost gate for STU-7b (subtract STU-7b -2 only if every preview program is under it). APKs for the queue: `C:/Temp/stu7-apk-e1b7a4e27/`.

## 12-09: transitions per piece and character blur parity LANDED

- **Step 2, transitions per piece:** a project with a transition draws in True layer order everywhere except the blend itself (the export's transition piece, the outgoing clip's last T ms; `TimeMap.inTransitionPiece`, which holds on both clocks). It used to fall back to the old order for the whole project. The preview asks the same window (`LaneRoute.Piece.preview(clip, inTransitionPiece)`). Emulator `MotionOrderParityTest` dissolve case: failed first (run 48226658292, true export = old export at 3 s), passes on the fix end to end (48231495294) and on the overlapped clock now that STU-5b is on (48281120553): preview 0.0% off the true-order export past the blend, orders differ 9%; inside the blend both draw the old order (pictures 0.0% apart). Planted old-order preview fails all three cases (48226948849). PC `lane`: piece cases, both clocks, planted whole-project preview fails. Studio CI 183/183. **Note 9:** past the blend the preview is 0.12% off the true-order export (old order 9.12%), inside it the pictures match (0.0%); on the old app build the same test fails (true = old export).
- **Found, not fixed (new POINTS row STU-5i):** paused inside a dissolve, the preview's whole frame differs from the export's blend frame (emulator 64.55%, Note 9 60.65%); the pictures' order agrees. Same route before this change.
- **Puppets/avatars, phone parity (STU-7a):** `MotionCharacterBlurTest` on the Note 9 passes (Natural 2.9%, Heavy 3.7%, Streak 12.2% off sharp) and its four pictures match the emulator look book pixel for pixel (0.00%).
- **Next:** STU-7b Note 9 re-time (`MotionTimingTest` against the §8 gates); then two PiPs, loops and sped PiP in true order (STU-7f).

## 12-08: video trails LANDED on joy-creator

- **Note 9 (real GPU, full speed), 12-08:** `MotionFootageTrailTest` plain 0.07%, crop 0.38%, loop 0.07% off the trail export (8.28-8.59% off one frame); `MotionFootageTransitionTest` passes. Phone 26.6 -> 28.1 C. Owner look owed.
- **Step 2, speed LANDED 12-08:** `LaneRoute.pieceFallback` no longer refuses a sped spine clip (a sped PiP still falls back). Emulator `MotionOrderParityTest` 2x case: failed first (run 48109805735, true = old export), passes on the fix (48117475366: preview 0.0%, orders differ 9%, 2x@0.5 s = 1x@1 s), planted old-order fails (48117483196); PC `lane` failed first; Studio CI 181/181; **Note 9: preview 0.53% off the true-order export, old order 9.53%.**
- **Next:** puppet/avatar trail parity on the phone; per-piece transitions, two PiPs, loops and sped PiP in true order. The Note 9 has the speed branch build (no trails) installed; install current joy-creator before the next check.

## 12-07: preview/export mismatch fixed (branch `claude/stu7-trails-fix-20261207`)

- **Cause:** one playing frame got an empty trail plan, `FootageTrailRings` threw "Empty trail", and the preview's indexed footage route switched itself off for the session, so the playing preview drew the one-frame blur. Also fixed: the preview dropped its trail whenever the flow was late or frames were far apart (one rule now, `FootageTrailPlan.keeps`, used by both hosts); skipped preview frames are weighed by the time they cover (`smearPeriodUs`, max 100 ms); a paused frame keeps the trail it just played instead of the one-frame blur.
- **Proof:** PC `footagetrail` 70 checks, 9 planted faults (incl. the old empty rule); `motionlayer` 36/36; Studio CI 175/175; cloud emulator all 15/15 (run 47982161223), foottrail preview 2.17% off the trail export vs 8.15% off one frame (47982185013), planted fault fails 8.58% (47983851789). **Note 9, full speed, real GPU: preview 0.07% off the trail export, 8.28% off one frame.** (Emulator test plays at 1/40 speed: its software GPU draws ~1 frame a second.)
- **12-08: loop and crop now tested (`MotionFootageTrailTest`, 3 cases).** Emulator run 48102845318 on `8e6636fcc`: plain trail preview 0.0% off the trail export (8.23% off one frame), 4:3 crop 0.31% (8.55%), NORMAL loop 1.2 s into its second pass 0.0% (8.23%); all three draw the full 8-frame trail. The emulator test now plays at 1/80 speed and compares frames as shown on black (the preview's crop bars are transparent in its own buffer). Avatar emulator fails one test, `hisFaceTakeDrivesToppsInTheRoom`, the same as joy-creator since 12-06: not this branch.

## 12-06 evening: Note 9 check (owed-checks session)

- ❌ Not landed. The trails branch's full cloud emulator run (47708045454, `claude/land-stu7-trails-20261206`) fails 1 of 15: "the playing preview draws the trail the export draws: footage-trail preview vs trail export 8.85%, vs one-frame export 2.18%" with no planted fault. The preview does not show the long trail the export draws, so no phone check was spent on it. Next: make the preview draw the trail, re-run `stu7-motion-emulator` all.

## Why it matters (for the user)
Fast moves should look filmed, not stuttery: a zooming title, a swinging puppet arm or a whip pan gets
the smear a real camera would give it. It must run on the Note 9 and look as good as ReelSmart.

## The plan
**[tasks/motionblur/MOTION_BLUR_PLAN_merged_20261122.md](../motionblur/MOTION_BLUR_PLAN_merged_20261122.md)
is the spec.** The two source plans sit beside it, for reasons only. Section numbers below (§) are the
merged plan's.

## Resume here

- **Owner of the job:** Claude (Opus 5.5) since 2026-11-27. Codex is gone; its branches were checked and nothing is owed ([register](../motionblur/BRANCHES.md#claude-takeover-check-2026-11-28)).
- **Shown (owner 11-28, `3271fbb5d`):** "there is no public… I need to be able to see these things". Motion Blur is off the hide list. Item blur (pictures, titles, sprites, PiP, keyframed clips, characters) and filmed video (one frame max) are all visible.
- **Owner 11-28: thumbs up on the item blur from the samples.** His phone test found the three gaps below. He wants them all to work.

### 12-06 PAUSED (owner's call: budget to Avatar until 12-11). Video trails built, NOT landed
- **Branch `claude/stu7-trails` at `c39261d4c`** (pushed; on top of joy-creator `af9130ff7`). All three parts built: `motion/flow/FootageTrailRings` + `trail-accum.frag` (GPU frame keeper and mixer), wired into `HighFootageExportEffect` and `FxPreviewTextureView.drawHighFootage`, the 360 cap lifted in `FootageSpans`/`MotionLayers`. Strings reworded.
- **Proof so far:** tests failed first on `319cb399c` (emulator run 47548464243: trail changes 0 rows; PC `footagetrail` and `motionlayer` failed). On the code: `footagetrail` 49 checks, 6 faults; `motionlayer` 36/36, 8 faults; planted `trail-preview` fault run 47548809239 failed as it should (preview 8.8% off the trail export) and its export checks passed.
- **Next exact action on resume:** read the honest `foottrail` emulator run (workflow `stu7-motion-emulator.yml`, tests=foottrail, fault=none, branch `claude/stu7-trails`) and the full `all` run on `c39261d4c`; if they fail, re-dispatch. Need preview <3% off the trail export and nearer it than the one-frame export. Then Note 9 (phone lock, `MotionFootageTrailTest` via `am instrument`), Studio CI, then rebase on joy-creator, check `git status` shows no rebase, push to joy-creator, docs (STATE, ROADMAP, this card), remove temp worktree `C:/Temp/stu7-ff`.

### 12-05 later (Claude, branch `claude/stu7-final-c3da8d`; hand-over note `stu7-final-handover-20261205.md` in the orchestrator's notes folder)
- **S8 done.** `MotionOrderParityTest` (emulator): the real editor, paused, against the export's frame, in true order. Its first run showed the bug was in export, not the test: a single-frame export (Save frame, Joybot's eyes) never asked for the project's layer order. Fixed in the `ExportManager` constructor. Now the paused preview is 0.0% off the true-order export where the old order changes 9% (emulator 14/14, run 47527892824); the planted old-order preview fails (run 47526671668). Studio CI 147/147. **Note 9:** the same test on the phone's own GPU passes (preview 0.53% off the true-order export, old order 9.5% off), and a project made from the lobby saves `"layerOrder": "true"`.
- **S9 done.** New projects start in true order: every creation path goes through `StudioLayerOrder.newProject` (the lobby's New project and the demo did not), pinned by a source scan in `LaneShipTest`. A recorded character keeps its blur in true order (it is always drawn the old way there; `LaneOrderPinsTest`). The "Old layer order here" line shows only where the old order would look different. Old projects keep their order. Both pins failed first on the old code.
- **Video trails, step 1:** `motion/FootageTrailPlan` (suite `footagetrail`, 44 checks, 6 planted faults): smear from each frame's own one-frame smear, copies from real frames, fade, mix, fences, seeks, a 96 MB budget. **Next exact action:** write `motion/flow/FootageTrailRings` (two rings + one small accumulate shader) and call it from `HighFootageExportEffect.Program.renderHigh`, then `FxPreviewTextureView.drawHighFootage`; at rest the exact export frame already covers long trails (`liveDrawsAtRest`). Then lift the 360° cap in `FootageSpans.eligible` and `MotionLayers`.

### 12-05 progress (Claude, branch `claude/stu7-layer-blur-20261205`)
- **Done: the effect-layer Motion Blur card (plan step 3).** An effect layer's Add effect offers Motion Blur with the same card. Each moving thing beneath the layer (pictures, titles, sprites, PiP, characters, keyframed clips, filmed video) blurs with its own motion, drawn by the producer that already blurs it, so preview and export agree in both layer orders. Its own card wins, even when Off. The layer's time window, Export only and Off all apply. Filmed video takes at most one frame, and the card says so. Engine: `motion/MotionLayers` (works out who borrows, in lane order), `MotionBorrow`, `ShutterKeys.windowed`. No new compositor was needed (step 2 stays as built).
  - Proof: PC suite `motionlayer` 35 checks, 8 planted faults rejected; Studio CI 142/142; emulator 13/13 (run 47506978994) including `MotionLayerBlurTest` (real export: layer blur equals each object's own blur, and differs from sharp).
  - The emulator test caught one real bug first: the export drew pictures under a blurring layer sharp, because one export check asked the picture's own card. Fixed; a PC check now fails if drawing code ever asks an object's own card alone.
- **Done: S5 and S6.** The preview asks `LaneRoute` (the export's rule) whether a frame can draw in true order. Where it cannot, it draws the old order and a small line on the preview says why (for example "Old layer order here, in the file too: a transition"). Export does the same.
- **S7 checked in code:** the true-order tick is one undo step, refreshes the preview and saves; undo and redo refresh and save too. No phone check yet.
- **Note 9 blocked 12-05:** not on Wi-Fi and not plugged in; it needs a USB plug-in once before the timing re-run.
- **Still open from the 12-05 list:** S8 (preview-matches-export emulator test), the Note 9 gate and S9 (new projects default to true order), per-piece transitions and two PiPs in true order, video trails longer than one frame, and the Note 9 re-time (`MotionTimingTest`, frame at rest, hold to peek).

### Plan (owner 11-28): make everything he tried work
1. **Video blur reaches more footage.** Today a filmed clip blurs only up to one frame. It also stays sharp whenever the project has any transition, the clip loops, has a cut inside it, or is cropped, meshed, corner-pinned or has an armed transform. Do these, in order:
   1. Lift the project-wide "no transitions anywhere" rule to per-clip: only the frames inside a transition stay sharp.
   2. Support crop, loops and armed transforms.
   3. Longer shutters on video: a trail built from the real earlier decoded frames (the same Fade and Look controls), instead of refusing.
   - Proof: emulator plus the Note 9; preview matches export.
2. **True layer order ships.** Today it is debug-only. It becomes a release Canvas setting, and new projects start with it on. Old projects keep the legacy order until switched, with one undo. Where the preview cannot yet draw something in true order (a second PiP, transitions, loops), it says so in one plain line, never a wrong picture.
   - Gates: the C4 §6 corpus, export not slower, latch, memory.
   - Remaining C4b items: a corpus with titles, sprites and PiPs, and loop fallback.
   - **Step 2 breakdown (planner, 11-28):**
     - **Found:** preview and export use different rules for "can this draw in true order". Preview accepts any title, but export needs a plain raster. Export accepts several PiPs, preview only one plain PiP. Fix that first.
     - **S1:** a shared rule, `compositor/lane/LaneRoute`; `LanePlan` calls it.
     - **S2:** export calls `LaneRoute`.
     - **S3:** pin the avatar and adjustment-flag behaviour with tests.
     - **S4:** ordered export in release builds. No hide key (owner rule); the Canvas tick is reachable in release. New projects stay legacy until S9.
     - **S5–S8** wait for K.3:
       - S5: preview calls `LaneRoute` and decides transitions per piece.
       - S6: a "Legacy order here: why" chip, plus the exact frame at rest on fallback.
       - S7: the switch checks; undo refreshes the preview and saves.
       - S8: an emulator test that the preview matches the export.
     - **Then** the Note 9 gate run, and **S9**: new projects default to true order.
     - **Widen** in this order: transitions per piece, two PiPs, time mapping (loops, cuts, speed), waveforms.
3. **Effect-layer Motion Blur card.** Motion Blur appears in an effect layer's Add effect, with the same card. It blurs each moving thing beneath the layer with that thing's own motion (spec §7, C4 design: per-producer). Things that already carry their own blur keep theirs. Order of support:
   1. Pictures and titles (export path exists: `lane_motion_blur`).
   2. Sprites, PiP and characters.
   3. Footage (from step 1).
   4. Preview and export both, with a test that fails first.
- **Order:** 1, then 2, then 3. Step 3 needs 2. Step 1 is independent and gives him video now.
- **Re-time** the 24-tap live preview on the Note 9 (`MotionTimingTest`) at the next install.
- **Later:** C5 physical parity; C7 replay on the release candidate; live puppet blur only if cheap.
- [Branch register](../motionblur/BRANCHES.md) · [Channel](../motionblur/CHANNEL.md).

### No-loss rules (binding while Codex runs the job)
1. **Landmark = commit + push + a channel entry + this block updated**, in that order, every time.
   A landmark is any of these:
   - a sub-step done (C2 landed, C3 pictures, C3 sprites, C4b, …);
   - a proof run (cloud CI, a Note 9 check);
   - a design decision;
   - a blocker.
2. **Push work in progress at least every 45 minutes of work**, even unfinished
   (`WIP: <what>, builds/does not build`), so nothing lives only on this PC.
3. **This block names one exact next action.** "Continue C4" is not an action; "write
   `LaneCompositor.drawEntry` for TEXT using `TextRasterCache`, then run `run-lane`" is.
4. **Before any long or risky step** (a large refactor, a phone session, a full export
   corpus), post a channel entry saying what you are about to do and what state you leave if cut
   off.
5. **Evidence:** receipts in `tasks/motionblur/*_REPORT.md`; raw media outside the repo (D: when
   plugged in, otherwise `C:/Temp/motionblur-evidence-*`), with the path in the report.
6. **Owner looks** (§9 steps 2 and 6): build the comparison page, post the ask in the channel and
   in this block's "Open owner asks", and continue with the next step that does not depend on his
   answer. Never sit waiting.
7. **Decisions:** the spec, the C4 design and the C6 GPU plan are approved. Where code disagrees
   with them, decide, record "decided: … because …" in the channel, and carry on. Claude reviews
   afterwards.

## How Claude and Codex share this job
- **Talk in [tasks/motionblur/CHANNEL.md](../motionblur/CHANNEL.md)**, and nowhere else. Read the
  whole thing before starting a session. Append an entry at every checkpoint, question or stop.
- **"Where it stands" below is the pick-up point.** Whoever stops last leaves it true, so the other
  can carry on without asking.
- **Code:** Codex works on `codex/motionblur-20261122` (worktree `C:/Temp/codex-motionblur-20261122`).
- **Channel, this card and the roadmap row** go to `joy-creator` straight away as docs-only commits
  (see the channel's "How to post"), so both sides always read the same page.
- **Landing on `joy-creator`.** Codex may land its own work when all of these hold:
  1. Motion blur is behind its switch and **off by default**, so the app looks and behaves exactly
     as before.
  2. The cloud tests are green: `studio` plus the new motion suites.
  3. Each new test was shown failing on the wrong behaviour first.
  4. A channel entry lists the commits and the proof.

  Anything that changes behaviour **with the switch off** waits for Claude's "go" in the channel. That
  includes the effect-layer render-order fix, `TimeMap` changes used elsewhere, and export routing.
  If Claude has not answered, Codex keeps building the next step on its branch and does not land the
  change.

## Done when
- [ ] Steps 0–6 of §9 landed, each with the proof §8 asks for.
- [ ] Android performance gates (§8 table) passed on the available physical Snapdragon Note 9.
      Record coverage by model and OS. The owner removed the unavailable SM-N960F requirement on 11-27.
- [ ] 20-shot blind A/B ≥ 80 % comparable or better; zero severe cut or alpha failures.
- [ ] The owner has looked twice (§9 steps 2 and 6) and approved the defaults.
- [x] STATE.md row (proof level, entry point, help topic), help topic and Joybot tip written. 12-09 checked: help topic `studio_motion_blur` (HelpBook ~60) and tip `studio_motion_blur` (TipBook ~52) are live; their LaunchList gate is a no-op because `assets/launch/hidden_features.json` hides nothing; STATE row "Studio rigid motion blur". Left of C7: the 20-shot blind A/B (a person judges) and owner look #2.

## Where it stands
- 2026-11-22: C1 landed at `1205b80ce` with 62/62 GitHub Studio suites, a Snapdragon
  Note 9 seek and export proof, and the GPU calibration. [C1 evidence](../motionblur/C1_ROUTE_REPORT.md).
  Keep the observed paused-preview PiP gap as a C3/C4 parity case.
- 2026-11-22: C2 started on `codex/motionblur-20261122` at `d6be0294c`. Inverse sampling
  math and scissor coverage tests pass.
- 2026-11-22: The C2 branch has opt-in SDR main-clip placement blur and a single-clip
  trim-path and linear-light controls verified on Snapdragon Note 9. See [C2 spine checkpoint](../motionblur/C2_SPINE_EXPORT_REPORT.md).
- 2026-11-22: Plain picture overlay blur is verified on the Snapdragon Note 9 at `9abf49e33`.
  [Picture export evidence](../motionblur/C2_PICTURE_EXPORT_REPORT.md).
- 2026-11-22: Sprite cells and plain titles verified in SDR export.
  [Sprite/title evidence](../motionblur/C2_SPRITE_TITLE_EXPORT_REPORT.md).
- 2026-11-22: Ordinary PiP placement blur verified on the Snapdragon Note 9 at `8d94fc4ac`.
  [PiP export evidence](../motionblur/C2_PIP_EXPORT_REPORT.md).
- 2026-11-22: Verified the 60 fps shutter after a 2× retime and rechecked all five export routes.
  [Cadence evidence](../motionblur/C2_CADENCE_EXPORT_REPORT.md).
- 2026-11-22: Verified saved shutter settings, Trailing and Mix in export, and per-item controls with Undo and Redo on the Note 9.
  [Shutter settings and controls evidence](../motionblur/C2_SHUTTER_CONTROLS_REPORT.md).
- 2026-11-22: The switch and Inspect Frame are verified on the Snapdragon Note 9.
  C2 is implemented and tested on `codex/motionblur-20261122` at `7f34e7737`.
  Landed as `665409126` after the tool was hidden and the gate was verified on the Note 9.
- 2026-11-22: Claude reviewed C2: hide the tool behind LaunchGate `studio_motion_blur` until C3 parity, then Codex lands it (channel).
- 2026-11-22: Claude wrote the [C4 design](../motionblur/C4_COMPOSITOR_DESIGN.md) (Claude's go for C4, with gates).
  Claude also landed the C6 flow core at `a7d01ad7f` (pure Java, not called by the app yet; `run-motionflow`, 63/63 Studio CI,
  APK build green), plus the [GPU port plan](../motionblur/C6_FLOW_GPU_PLAN.md).
- 2026-11-22: Claude landed C4a `LanePlan` and the footage reference tool `tools/motionref` at `f4e80974e`
  (64/64 Studio CI). C4 design revised: old projects keep the old route unless `legacyLooksTheSame()`.
- 2026-11-26: [C4 Snapdragon acceptance report](../motionblur/C4_SNAPDRAGON_ACCEPTANCE_REPORT.md).
  Ordering, compatibility, legacy JSON stability and blur-off latch were exercised. PiP and seek memory remain open.
- 2026-11-26: [C6 Snapdragon export report](../motionblur/C6_SNAPDRAGON_EXPORT_REPORT.md).
  Bundled repeats, sharp and cut controls, the private normal/slow recording and Inspect Frame were exercised. Release quality and performance remain open.

## What is left (the queue; Codex works down it unless the channel says otherwise)
- [x] **C1 = §9 step 0: route proof, bench and shutter core.** Brief: [tasks/motionblur/CODEX_C1_brief.md](../motionblur/CODEX_C1_brief.md).
- [x] **C2 = §9 step 1:** rigid items (sprite, picture, text, PiP, spine clip) blurred exactly in
      export. Includes the per-item tick box and the switch, the shutter sheet with presets, and the
      accumulation reference. Brief written by Claude after C1's review; if Claude is unavailable,
      Codex drafts it in the channel from §5 and §9.
- [x] **C3 = §9 step 2:** rigid preview landed gated at `add742305`. [Snapdragon timings](../motionblur/C3_TIMING_REPORT.md).
- **C3 and C4 finish the stalled "everything on the GPU" work. Do not build a motion-only shortcut.**
  - **What is stalled:** the 09-23 export-speed roadmap's stage 2 was "one GPU pass per frame, a
    single compositor like the preview's" (`archive/ROADMAP_20261015.md:79`). Stage 2a is built
    (`db486113`) but its device test is owed. STU-5 lists it as "not built"; its 11-12 profile says
    Canvas blits and GL draws dominate export.
  - **Today:** sprites, text and avatars are still drawn on a Canvas and uploaded as pictures, in
    export (`CompositeExportOverlay`, `SpriteBlendGlEffect`). In the preview they are Android Views
    above the GL surface.
  - **The job:** motion blur needs those items drawn by GL in lane order, in preview and export
    alike. So C3/C4 build that one shared item compositor. It is also the export-speed stage 2 and
    the adjustment-layer render-order fix.
  - **Gate:** Claude's go is needed before landing, because it changes behaviour with the switch
    off. C1's route report must say what 2a already built.
  - **Before exposing the Motion Blur tool:** demonstrate preview/export parity, explain unsupported items
    in the sheet instead of showing a silent tick box, and apply the house tick-box and hover-label rules.
- [ ] **Owner look #1:** a mix-and-match page (presets, Mix, exposure shapes) plus a phone session.
      Claude, or Codex if Claude is out.
  - [x] 2026-11-27 card design locked: A1 B3 C1 D1 E1 F1 + frame labels + long trails folded into the strip, Streak preset, Fade/Look in More (spec §K, `tasks/design/UI-Motion-blur-card-options.html`). Card build and long trails are owed; Claude builds them after Codex's handoff (owner, 11-27).
  - [x] 2026-11-28 spec §K.3 built (icon on/off, hold to peek, Export only, exact frame at rest) on `claude/stu7-display-modes-20261128`; owed: land, Note 9 look (render time at rest, the frame's fit over Canvas items), owner verdict.
- [x] **C4 = §9 step 3:** gated shared compositor landed at `3c0179278`. See the [Snapdragon acceptance report](../motionblur/C4_SNAPDRAGON_ACCEPTANCE_REPORT.md) and [C4 design](../motionblur/C4_COMPOSITOR_DESIGN.md). True Layer Order remains behind its internal switch.
- [ ] **C5 = §9 step 4:** puppets and avatars.
- [ ] **C6 = §9 step 5:** filmed video. **Done:** the Java oracle (`FlowField`, `LumaImage`, `PyramidFlowEstimator`,
      `FlowConfidence`, `GlobalMotionFit`, `SourceFrameRing`). **Left:** the GPU port per
      [C6_FLOW_GPU_PLAN.md](../motionblur/C6_FLOW_GPU_PLAN.md), the high-speed reference shoot, the OpenCV DIS bake-off,
      the live and export wiring, the analyser and the cache.
- [ ] **C7 = §9 step 6:** finish, A/B, help, Joybot, STATE. **Owner look #2.**

## Files and traps
- Main areas: new `studiokit/.../motion/**` and `app/.../motion/**`, plus hooks in `FxEffectDef`,
  `FxCompiler`, `FxPanel`, `TimeMap`, `KeyframeTrack`, `FxPreviewTextureView`,
  `FxLivePreviewController`, `ExportManager`, `AdjustmentLayerGlEffect`, `SpriteFrameResolver`,
  `PuppetPoseResolver`. Check the BOARD before touching a hook file; on 11-22 nobody held them.
- The preview context is ES 2 and shaders are `#version 100`. Note 9 rule: small programs, never one
  big program with uniform switches.
- Preview and export must agree (AGENT_START rule 5).
- C: had 26 GB free on 11-22; put big evidence on D:.
