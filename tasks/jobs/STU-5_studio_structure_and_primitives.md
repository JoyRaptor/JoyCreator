# STU-5: Studio's structure and new primitives

**Milestone:** M1 (structure) / after launch (primitives)  ·  **State:** 🟡 time authority built for the export, agent phone A/B done; the rest planned  ·  **Owner:** open (Opus; one at a time, they touch the editor core)  ·  **Checked:** 2026-11-12

## Why it matters
Plans from the Studio lead and the owner that fell out of the 10-27 roadmap (rows in [`FUTURE_PLANS.md`](../FUTURE_PLANS.md) §1.2).
The structural ones make every later Studio fix cheaper and stop "fiddly" bugs; the primitives are the owner's asks.

## The pieces
| Piece | Source | State |
|---|---|---|
| **One authority for timeline time to source time** (four copies disagree; "the single most valuable structural fix left") | FUTURE_PLANS 1.2 S6 | **export half built 11-12**: `model/TimeMap` places sound lanes, picture-in-picture sound, the black tail, range cuts and a clip's own clock after a transition (code review 11-11 D5, D6, E2). Note 9 A/B done by an agent (numbers in [the code review](../audits/code_review_20261111.md) §A and STATE §2). Left: the editor side (seek at a cut D7, rounding D9, the playhead during a blend), E5 and the blend's missing fades, D2, D3, D8 (owner ruling), D10, D11 |
| **One snapping authority, app-wide** (owner: "fiddly"): the playhead snaps to keys, objects align to each other | 1.2 S7 | magnet built; the rest not |
| **Export speed**: the one-pass GPU stage, the owner's "one tap, fast" | 1.2 S17; old roadmap 1.9 | not built. 11-12: per-frame picture copies removed from four passes (code review E17); a 9 min 20 s export measured on the Note 9 at an even 1.2x real time, no slowdown. Next speed lead from its profile: Canvas blits and GL draws dominate, copies were about 1% |
| **Primitives**: a Path object, text on a path, per-letter channels, paths as masks and motion paths | 1.2 S8, owner 09-24 | not built |

## Done when
- [ ] Each piece is phone-proven with a STATE row, or parked by the owner.

## 12-11: STU-5o LANDED (stu7-trails), a paused ping-pong repeat shows the backward frame
- An opened project now bakes its ping-pong clips' reversed copies (`initPlayer` kicks `kickReverseBakeIfNeeded` per clip; each landing bake rebuilds the playlist, homed on the paused playhead, instead of bumping the generation that discarded sibling bakes).
- Three faults the Note 9 turned up on the way: the FX preview surface was handed to the new player while the old one held it ("Detaching surface timed out", recovery then poisoned the bake; `FxLivePreviewController.route` now takes it back first); the Note 9's HEVC encoder pads a 640x360 copy (coded 384, shown 376), so `ReversedSegmentCache.cropToSource` crops it back with `hevc_metadata` (the crop counts from the coded picture: grown by what is left, twice at most); a stream copy writes the MP4 header one rewrite behind, so a last plain copy refreshes it (the export sizes by the header and squeezed the leg). Cache key v3 drops old padded copies.
- Landed `5382cb941`. Proof (phone only: the x86 emulators run the arm64 ffmpeg through translation and die with SIGILL in a bake, run 48720743196): `MotionOrderParityTest.aPingPongRepeatOpenedPausedDrawsTheBackwardFrame` at 3.4 s failed first on test-only `claude/stu5o-first2-20261211` (Note 9 queue entry 130: 6.23%, the last frame); passes on the Note 9 (entries 170 and 180: preview vs export 0.0%; backward vs forward repeat 1.46%, the film's one moving part). PC: `run-reversebake.py` 12/0. Owner has not looked.

## 12-10: STU-5o found (stu7-trails): a ping-pong repeat paused in the editor shows the wrong frame
- Inside a ping-pong loop's repeat the export plays the clip backwards; the paused editor shows its last frame (8.54% off at 2.9 s, emulator run 48690048089, in either layer order). The editor's backward repeat comes from a reversed copy baked in the background (`FaditorEditorActivity.kickReverseBakeIfNeeded`, kicked by loop edits, not on open), so a freshly opened project has none. Ping-pong keeps the old layer order until this matches (STU-7n).

## 12-10: STU-5n LANDED (stu7-trails, with STU-7g visualizers)
- A visualizer on a clip with no sound data (a silent recording) is silence for every look. The export left a classic look out (`ExportManager.buildWaveformSlots` skipped a slot with no cached data; only VisLab looks got silence) while the editor kept its loading bars up for good (its analysis fails with "no audio track" and stored nothing). Now the export builds a silent slot for any look and the editor stores silence on a failed analysis: both draw the look's silent frame (nothing, for bar styles).
- Proof: emulator `MotionOrderParityTest.aClassicVisualizerOnSilenceMatches` (bar `off < 0.5%`): failed first on test-only `claude/stu5n-first-20261210` (run 48673819631: 4.88%), passes on run 48679796131. Details in [STU-7](STU-7_motion_blur.md). No Note 9 look (owed after the rush, STU-7m).

## 12-09: paused-preview parity, STU-5i and STU-5j LANDED (worker stu7-next)
- **STU-5j (paused PiP):** a paused PiP showed the nearest keyframe (`CLOSEST_SYNC`), up to a second early. `OverlayVideoPreviewView.syncPlayerTo` now seeks EXACT while paused and keeps keyframe seeks while playing. Emulator `MotionOrderParityTest` sped-PiP box: 18.31% off before, 1.69% after.
- **STU-5i (paused dissolve):** once the GL chain owned the picture (any adjustment layer), the dissolve's player alpha landed on nothing and the incoming clip was painted RAW over the layers. The chain now mixes it in itself (`FxPreviewTextureView.setDissolveIncoming`, pass 2d, before the layers above: the export's order), fed a private copy by `FxLivePreviewController.syncDissolve`; a paused dissolve decodes exact frames. Whole blend frame: 64.55% off before, 1.24% after (emulator). Shader transitions (GL glTransitionPreviewView) still paint raw over the chain: not covered here.
- Proof: fail-first runs 48345702721 / 48348992597 fail on the old code; fixes 48345723542 / 48349006422 pass 4/4; Studio CI 184/184; Note 9 MotionOrderParityTest 4/4 (dissolve whole frame 60.65% -> 1.22%, PiP box 2.2%).

## Files and traps
- `FaditorEditorActivity` is 45,000+ lines: new code goes in small classes (owner rule), legacy kept until the new is better.

## One snapping authority: written up for an Opus session (2026-11-24, Sonnet lane, queue row 25)
Not a contained change, so not started. Facts a builder needs, from the code today:
- **Where snapping lives now:** `FaditorEditorActivity` (540 mentions), `timeline/EditorTimelineView` (50), `overlay/TextOverlayLayer` (30), `model/Clip` (24), `overlay/PreviewHandlesOverlay` (18, a private `snapRotation`), `crop/CropOverlayView` (16), `puppet/PuppetDrawerTabs` (3), word sync and onset code (`transcript/WordSyncMode`, `WordSyncOnsets`, `waveform/OnsetDetector.snapToleranceMs`), and a private pivot snap in `TextOverlayItem.snapPivotAxis`. The magnet panel (`SnapSettingsSheet`, `tools/SnapSettings`, `Kind.BEATS` and the rest) already holds the person's switches and strengths.
- **What "one authority" means here:** every drag that can snap (playhead, clip edges, objects on the canvas, rotation, crop, tape ends) asks ONE pure class for "given this position, these candidate points, this tolerance and these switches, where do I land and what did I snap to", and the magnet indicator reads what it answered. Today each caller keeps its own candidates and tolerance, which is why the same drag can snap in one place and not another.
- **Why not now:** it touches the editor core and the timeline's touch code that the timeline-clock work (`TimeMap`, STU-5's other row) also touches; the feel (tolerance in pixels, strength) can only be judged by hand on a phone. Do it after the clock work, one editor session at a time, with a pure `SnapAuthority` class and tests that pin today's tolerances first.

## One snapping authority: BUILT 2026-11-24 (Opus, queue row 26)
`studiokit/.../tools/SnapAuthority.java` is now the one place that decides which candidate a snap lands on, for the timeline, the canvas and the handles. Each surface still chooses its own candidates and reach (its feel and its switch in `SnapSettings`); the authority picks the winner.
- **Routed through it:** beats (`BeatDetector.snap`), word onsets (`OnsetDetector.snap`) and the word-sync magnet (it used its own copy of the search; now it asks the same question, so it lights exactly when the snap happens), the timeline's butt, align and fade-knob magnets (`LayerGestureController`), canvas boxes against the frame and other objects (`TransformOverlayView.snapAxis` / `snapAxisTo`), rotation steps (`TransformOverlayView.snapRotation`) and cardinals (`PreviewHandlesOverlay.snapRotation`), text-overlay and sprite centres and drop times, opacity keyframes (`Clip.opacityKeyframeIndexAt`).
- **Nothing a person relies on moved:** `tools/jvm-harness/SnapAuthorityTest.java` (`run-snap.sh`, in the cloud Studio run) holds a frozen copy of each surface's old code and compares it with the authority on 40,000 random inputs each, including exact ties and the exact edge of the reach, plus hand-worked pins and a check that every surface still routes through it (39 checks). The old beat, onset, gesture-angle and scale-snap suites still pass.
- **The one deliberate change:** a TEXT overlay's drop-time snap now takes the nearest edge within 250 ms. It used to keep the last edge within reach (its helper updated a copy of the best distance), while the sprite layer's identical snap always took the nearest. Not made selectable: it is a bug, and the two layers now agree.
- **Not routed yet (each keeps its own arithmetic, listed so the next step knows):** the timeline's home-snap and trim-home comparisons (`LayerGestureController`, a single target each), PiP and puppet key-time snaps in `FaditorEditorActivity` (`snapPipKeyTime` takes the FIRST key within 66 ms, `puppetKeyTimeNow` the nearest: moving them would change which key a press lands on, so that wants the owner's feel-check first, with the old rule kept selectable), crop's centre snap (raw 36 px, its own toggle), the scale-detent and gradient-stop and split-height detents, and the 90-degree cardinal detent with hysteresis (`TransformQuad`).
- **Feel changes are for later and must stay selectable:** making every canvas surface use the panel's Gentle / Normal / Strong (today the text and sprite centres ignore it) would change how a drag feels; do it behind the panel with the old reach kept as an option.
- **Owed (phone, hover lane):** a feel-check on the Note 9 that snapping feels the same as before on the timeline (move a clip against a neighbour and across lanes, drag a fade knob, beat snap on), on the canvas (drag a picture to the centre and against another object, rotate past 45 and level), and a text overlay dropped near two edges lands on the nearer one.

## One time authority, the PREVIEW half: built 2026-11-24 (Opus, queue row 27)
`model/PreviewClock.java` (pure) answers the live preview's questions with the export's own numbers (`TimeMap`): a player position to the editor clock and back, the seam's transition, and the blend's length and start in the clip's media time. The export was not touched.
- **Routed (FaditorEditorActivity):** `getAbsolutePlayheadMs` and `segmentRelativeForAbsolute` (the playhead clock, overlays and captions timing, seeks), the playhead during a blend (`getOutputPositionForCurrentPlayback`), `getTransitionAtSeam`, the playback poll's blend window and the scrub preview's.
- **Nothing moved where the preview was already right:** `tools/jvm-harness/PreviewClockTest.java` (`run-previewclock.sh`, in the cloud Studio run) compares frozen copies of the old preview code with PreviewClock on 4,000 random timelines at normal speed with no loops and one in-budget transition: identical.
- **What now changes, each to the export's answer (pinned by hand-worked cases):**
  1. A clip that is not at normal speed: the blend opened at the wrong moment (at 2x about a second early, at 0.5x not at all). It now opens where the export overlaps the clips.
  2. A transition longer than the clip after it blends for the export's clamped length (500 ms into a 500 ms clip, not 800).
  3. Two transitions on one seam: the preview plays the one the export plays (the first; it played the last).
  4. After a clip with a loop extension, the playhead, captions and overlays used the clip start without the loop, so they ran early by the loop's length; they now use the timeline's own start.
  5. The playhead during a blend shows the editor clock; it used to drop back by the earlier transitions (and by double the speed division) and jump forward at the blend's end.
- **Still open (each named in the 11-24 scout map; display or edge cases):** the seam owner when dragging the playhead by pixel (the earlier clip; a tap gives the later), rounding (cast vs round, D9), the gapless engine clamping a seek with a timeline length in media units (D10: a tap in the second half of a 2x clip on a gapless project lands at the middle; **fixed by cloud job 20 run 47243246418**, `GaplessSeekMap`, phone check owed), the export clamping a clip to its real source length while the preview does not (D11), B's start offset after a live blend, cuts not shortening the timeline span, E5 (no volume curve or fades during the blend, preview and export alike), D2 (owner ruling), D3.
- **Owed on the Note 9 (phone lane):** a project with a clip at 2x, a 600 ms transition, then a normal clip: play through the seam and confirm the blend starts about 0.6 s before the cut (not a second early), the playhead does not jump at the blend's end, and an export of the same project shows the blend at the same moment. Then a 0.5x clip before a transition (the blend must happen), and a looped clip followed by a clip with a caption (the caption must appear on its word, not early).

## Export speed, checked 2026-11-24 (Opus, queue row 28): fine for launch; the next lead needs the phone
- **Can it be measured off the phone?** No. The export is Media3 Transformer driving the phone's own video encoder and GPU; the cloud runners and this PC have neither, so a host or cloud benchmark would measure the wrong machine.
- **What is already measured:** after the per-frame picture copies came out of four passes (E17, 11-12), a 9 min 20 s export ran on the Note 9 at an even 1.2x real time with no slowdown over its length; the profile put Canvas blits and GL draws on top and copies at about 1 percent. A phone that exports a minute of film in under a minute meets the owner's "one tap, fast" for launch.
- **The next lead, for the phone lane:** the one-pass GPU stage (draw the overlays in the same GL pass instead of a Canvas blit per layer). Measure first on the Note 9: export the same 1 min project with 0, 3 and 6 text and picture layers, note seconds and frame time (`dumpsys gfxinfo` is not enough: use the export's own per-part timing in its log) and the battery temperature; if the time grows with layers, the Canvas blits are the cost and the one-pass stage is worth building; if not, leave it.

## Export speed, measured 2026-12-10 (Note 9 queue 30) and the first win built (branch claude/stu5e-onepass)
- **Where the time goes** (1080p 30 fps 60 s TEST clip, phone at 75 C; logcat epochs, export traces): 0 layers = 12.6 s mux + 5.8 s copy into the Joy Creator folder (18.3 s); 3 layers = 27.7 s encode + 2.9 s copy (30.6 s); 6 layers = 29.1 s + 2.9 s (32.0 s). App start-up (debug activity to "Export started") is 0.14 s.
- **The 0-layer export never encodes video:** the near-lossless trim path copies the samples (no video DECODER_PICK, file 92 MB = the source). So 0 vs 3 layers is "copy the video" vs "decode, draw, encode", not "the first layer costs 67 %". 3 to 6 layers adds 1.4 s per minute (about 0.8 ms per frame): the layers are cheap.
- **Per frame:** pictures and still titles are already uploaded once (GL_SAMPLE upload 0 %, imageDecode 0 %). The GL thread is never idle waiting for decoded frames (idleWaiting 1 %); it blocks on the encoder's surface (glClear before the final draw 52 % at 3 layers; eglSwap/draw into the output 54 % at 6). The encoder sets the pace (about 65 fps here), so a one-pass GPU stage would save at most the 3-to-6 difference. Not built.
- **The 68 s "start-up" of the 6-layer wall time was the queue script,** not the app: about 17 s for the am start through the queue, then a wait of up to 60 s for the debug screen to close before it looked for the end.
- **Built (the real win, output unchanged):** an export into the Joy Creator folder is muxed straight there (media3's own FrameworkMuxer on a document in `.joycreator/Writing`) and moved into place, so the copy after the encode goes (`DirectFolderOutput`, `JoyFolder.beginWrite/finishWrite/dropWrite`). A loudness pass, another destination or any failure on the first muxer request keeps the old staging + copy route. Expected saving: the 2.9-5.8 s copy, less a final flush. Proof so far: `run-exportinplace.sh` (fails without the change: no such methods), emulator old-vs-new equality run 48604682789 (same 116 decoded frames, same audio packets, same size, Writing empty); Note 9 before/after on one build is a queue script (`copy_after` debug extra = the old route).
- **12-11 encoder hint landed:** the export encoder asks for operating rate 240 at realtime priority (`ExportManager.EXPORT_ENC_PERF`; media3 asked rate MAX, priority 1). Note 9, 3 layers, 60 s 1080p: A/B 1013 22.0 s vs 29-33 s; confirm 1016 alternating new/old 28.6 / 29.7 / 21.8 / 29.6 s, 64.2 vs 64.1 MB, SSIM 0.9961.
- **Left of STU-5e:** the same A/B on a second phone's encoder (the fold); decoder operating rate untried.
- **12-11 closed:** Fold A/B 1030 no harm (its encoder ignores the hint); Note 9 decoder A/B 1037 (b9da80bb4, alternating off/on): off 23.0/22.2 s, on 23.0/22.7 s after a 28.9 s warm-up: no gain, `EXPORT_DEC_OPERATING_RATE` stays false.

## Primitives, step 1: the path itself, built 2026-11-24 (Opus, queue row 28)
`model/path/StudioPath.java` (pure): nodes joined by cubic curves with in and out handles, open or closed; presets line, rectangle, circle (or ellipse) and arc (true slices of the circle); freehand simplified on release with the same reducer as the puppet outline (`AlphaContour.simplify`) and smoothed through the kept points; measured by distance so "halfway along" is half the length and text or a moving object goes at an even pace (`pointAt` gives the point and the direction); saved as a plain number list. `run-studiopath.sh` 24 checks (lengths, a circle within 0.05 percent, arcs, wrap-round, freehand reduction, save and load). Nothing on screen yet.
- **Owed before the next step (the owner's):** how a path looks and is made in Studio (its own timeline object, the pen and shape tools, where text-on-a-path is switched on). Per the house way, an options page first, then the build: text on a path, then per-letter channels, then paths as masks and motion paths.

## The held frame at a cut (phone lane, 11-24): older than PreviewClock, a design call
At the end of a non-live blend the preview holds clip B at the blend's length (B's head was drawn during the blend) and then starts B from its beginning, so the first frame after the cut shows B about one blend-length ahead and B's first second plays twice. Not caused by the PreviewClock commits (no line of the hand-off changed; the blend window is pinned unchanged at normal speed). The fix is the structural one already listed: the editor's timeline does not overlap the clips at a transition while the export does. Choosing between "the timeline shortens at a transition, as the file does" and "the blend shows only A's tail, B starts clean" is the owner's call; see the STU-1 note of 11-24 for the evidence.

## Paths, step 2 (2026-11-24, Opus, queue row 29): the owner's options page and the hidden plumbing
- **Options page for the owner:** `tasks/design/UI-Path-options.html`, published privately at https://claude.ai/artifact/8vCh3qhfjUGxqyjdfDkd2h (shared by the lead). Five rows, a copy-picks line: A making one (shape row / draw and hold to tidy / both), B shaping it (dots and arms from the gradient curve / plus Smooth-Corner), C its look (line / line and fill / plus JoyBrush taper and dash), D text along it (from the text drawer / from the path), E its lane (own Shapes lane / with the pictures). Each option names what it reuses.
- **What Studio already has, checked first (11-24 inventory):** no shape item exists; masks are rounded rectangles edited with sliders only (no on-canvas mask editing); the closest on-canvas bezier editor is the gradient curve's dots and tethered arms (`PreviewHandlesOverlay.PointHandles`); text has no along-a-path layout anywhere (FadRec does not have it either; the FUTURE_PLANS note was wrong); JoyBrush has a shape recogniser and a curve fit but Studio imports boards only as pictures. The adjustment layer is the model for adding the item (self-serializing, written only when present).
- **Plumbing built, hidden:** `model/path/PathItem` (span, the StudioPath, line width as a share of frame height, line and fill colour, name; `ENABLED = false`, nothing reads it), `Timeline.getPathItems / addPathItem / removePathItem`, and `ProjectStorage` writing `pathItems` only when there is one and reading it tolerantly. Proof: `run-itemname.sh` 36 (a project with no paths writes no key; a path survives save and load; the switch is off), `run-workloss.sh` still 49.
- **Before the switch can go on (after his picks):** the drawing, one routine shared by preview and export with a parity test; the add tool and on-canvas editing (reuse the gradient dots); undo and duplicate; a TrackKind and lane; then text along a path in the one text renderer.

## Paths, step 3 (2026-11-24, Opus, queue row 30): one drawing for preview and export, hidden
- `model/path/PathPlan` (pure) works out, once per frame size, everything that decides a path's look: the outline in pixels (`StudioPath.polyline`, 48 points a curve), the line width as a share of the frame HEIGHT (so a 720p preview and a 4K export draw the same thing), the colours, and the rule that only a closed path is filled. `overlay/PathDraw` is the one routine that turns that plan into Canvas calls (fill, then a round-ended line), for both surfaces.
- Parity test: `run-pathplan.sh` 12 (the export's outline is the preview's scaled point for point; line width follows height; same colours; open paths never filled; empty paths draw nothing; the draw routine reads only the plan; the switch is off).
- **Not wired into the preview or the export yet, on purpose:** where a path sits among the layers (its z order, and so which preview view and which export pass draws it) is the owner's pick E on the options page (its own Shapes lane, or with the pictures). Wiring is one call in the chosen preview layer and one in `CompositeExportOverlay` (plus its "nothing to draw" check), both through `PathDraw.draw`.

## Owner ruling 11-27: transitions overlap (choice A), with a ripple check
Clips overlap at a transition, so the project gets shorter by the transition, the way the export already works. That is
safe only with a check. When adding, lengthening or removing a transition would change the project's length and there
are layers above it (images, sprites, text, audio) placed after that point, show a light, unintrusive check. It says
what will happen ("this makes the project 1 s shorter; 6 layers start after this point") and offers, right there:
move those layers with their clips, or leave them where they are. A "don't ask again" switch for people who know what
they're doing, and the whole change is one undo step. Owner's options page first (wording, placement, default), then
the build. This also fixes the odd frame at the cut (preview shows the second clip's head twice).

**11-28, the hidden plumbing (no screen):** `model/RippleCheck.java`, behind `RippleCheck.ENABLED` (off).
- **Found first:** the moving already exists. The timeline's structural step (`beginStructural` / `endStructural`,
  `applyAnchorShift`) moves everything after an edit's point in "ripple" mode (floating layers included) and nothing
  in "gap" mode, and reports what moved for ONE undo step. A second model would have been a copy of it, so none was
  built. RippleCheck adds only what the check needs: `summarize` (the clips' track got N ms shorter or longer; M layers
  start at or after the point: text and pictures, sprites, sound, PiPs, adjustment layers, visualisers) and
  `finish(timeline, before, choice)` (MOVE ripples, LEAVE leaves, ASK keeps the project's setting; the project's
  setting is put back, so the answer is for that edit). `Choice` is the stored "don't ask again" answer.
- **Also found:** today a transition does NOT change the editor's length (clips stay end to end; only the export
  overlaps them), so there is no edit for the check to follow until choice A itself is built. That build calls
  `beginStructural`, makes the overlap, then `summarize` (show the check, or use the stored answer) and `finish`.
- **Tests:** `RippleCheckTest` (harness, real Timeline): a 1 s shorter clip with a text and a song after the point:
  the check says 1 s shorter, 2 layers; Move moves both, Leave leaves both and the project stays ripple, Move in a gap
  project moves them and it stays gap, Ask keeps today's behaviour, nothing after the point is nothing to ask.

**11-28, the owner's options page (ONE page, merged):** [tasks/design/STU-5-ripple-check-options.html](../design/STU-5-ripple-check-options.html),
published https://claude.ai/artifact/A1HgBPYo5BPxCn9XD8GvzK. It replaces "Transition Length Picks"
(https://claude.ai/artifact/EuHzwwqmrFq4CyCdAEUs6g, 11-27, now points to it) and covers every edit that changes the
length (transition, trim, speed, loop, delete or insert a clip). Rows: A where the check appears (A1 strip over the
timeline, A2 inside the edit's own sheet, A3 card at the cut, A4 flag at the cut, A5 do the default with a one-tap way
back), B wording, C default, D don't ask again, E what you see once it stops asking, F the layers glow. A true-size
Studio strip plays every pick live. His copied line ("Length-change picks: …") decides the build.

**11-28, the hook (landed 01648ad5e, still off):** every length edit closes through the editor's one
`endStructuralEdit`. With `RippleCheck.ENABLED` on, it works out what the edit did (`summarize`) and where
(`pointOf`: the earliest old start of a clip that moved or went, else the old end of the clips), then applies the
stored "don't ask again" answer (`SharedPreferencesManager.getStudioRippleCheckChoice`). It asks only after the
person's own length edits (`asksAfter`: trim, speed, loop, delete, silence cuts), never after Undo, Redo or the app's
own corrections. Left for the picks: the screen for ASK at that spot, and the transition overlap (choice A) joining
`asksAfter`. Tests: RippleCheckTest 37/37; cloud Studio 107/0.

**12-05, the check is ON ("Studio solid" session, branch `claude/angry-fermi-378d67`).** The owner's picks are still
owed, so it ships as his A5 row ("do it, keep the way back") placed over the timeline, with today's behaviour as the
default (unsure calls become settings):
- The edit closes the project's own way (the ripple button), exactly as before. `model/RippleAnswer` then works out
  where every layer would be under the other answer, without leaving it applied.
- `tools/RippleAnswerLine` shows one line: "Moved 3 layers with the clips · 1.0 s shorter" with **Leave them** (or
  "Left ... at their time" with **Move them**). The tap is folded into the edit's own undo step: one Undo takes all back.
- Studio settings, row "Layers after a length change": follow the ripple button and offer the other (default),
  always move them, always leave them. A standing answer is applied the same way (a fold) and the line still offers back.
- **Found on the way:** the hidden route (`RippleCheck.finish`, closing the edit the other way) would have moved the
  layers a second time on Undo, because the editor's Undo of a trim re-runs the structural step in the project's mode.
  `RippleAnswerTest` (run-rippleanswer.sh, in run-studio-all) pins that and the fold, Undo and Redo, gap projects,
  nested brackets, and the re-homed-anchor case.
- Not yet: transitions joining `asksAfter` (needs choice A, the overlap itself); the owner's own picks (placement,
  words, default, glow) can replace the line later.
- Proof: cloud Studio 142/0 (687075533); emulator `ripple_check` run 47503689980: line shown, "Leave them" tapped, title
  back at 8 s with the picture showing, one Undo restores all. Shots: `tasks/screens/stu5-ripple-line-20261205/`.
- **Picture-only project, built 12-05:** a blank audio project holding one picture read 00:00 with no ruler (no clip, so
  no automatic black). The tail rule moved out of the editor into `model/SpineTail`: with no real clip, a layer that shows
  something of its own (picture, title, sprite, visualizer) with an end gets black under it; sound alone, a grade alone or
  an open-ended layer do not. `SpineTailTest` 16 (failed 7 first), cloud Studio 145/0, emulator `picture_only` run
  47527477527: 00:05 and the ruler, Undo empty, Redo back. Owed: Play over it and an export, on a phone.


## Choice A (transitions overlap): build plan, 12-05 ("Studio solid" session; steps 1-7 built behind the flag, see below)
**Why not one change:** a read-only scout found clip starts summed in about 30 places, not one (inventory with names:
the 12-04 orchestrator's notes folder, `stu5-overlap-inventory-20261205.md`; summary here). Today the editor lays clips
end to end and the export overlaps them by `TimeMap.effectiveTransitionMs`. Moving only `Timeline.segmentStartMs` would
move part of the editor and shift overlays twice in the export. Build it behind a per-project flag, in this order:
1. **One overlap rule.** A small pure class gives every clip start and the track length from the export's own number
   (`TimeMap.effectiveTransitionMs`). `Timeline.segmentStartMs`, `getTotalDurationMs`, `getVideoTrackDurationMs`,
   `clipSpanMs` and `SpineTail` read it; with the flag on, `TimeMap.editorToFileMs` is the identity. Test: flag off is
   identical to today on random timelines (frozen copies, as PreviewClockTest did); flag on, editor time = file time.
2. **Export in the same change.** `ExportManager.editorTimeOffsetFor` and its editor cursors (master audio,
   frame-directive cursor, chunk planning, waveform window, sound lanes, PiP sound, black tail) take the new starts;
   users of `TimeMap.clipEditorStartMs/headMs/seamMs` (FxLivePreviewController, FootageSpans, MotionTimelineBreaks,
   RecordedAvatarMotion) too. Keep the head-trim. Parity test: an overlay at t shows at t in the file.
3. **Preview.** `advanceToSegment` starts the next clip at in + `PreviewClock.blendMediaMs` (today at its in-point,
   which is why B's head plays twice); FxLivePreviewController and MasterPlaybackEngine sums; CutJumps' own starts.
4. **Timeline drawing.** `EditorTimelineView` lays clips side by side in about ten places (`computeRects`,
   `timeToX`/`xToTime`, seams, minimaps, ruler, playhead cap): B's block starts T earlier and the overlap is the
   transition chip; a tap in the overlap picks the transition. Fix the drag clamp (off by one seam, and its own limit
   instead of the export's). Owner look needed for the overlap (one screenshot pick).
5. **Transition edits become length edits.** Add, delete, duration and type pickers, the timeline drag (no undo step
   today) and the AI add/remove close through `beginStructuralEdit`/`endStructuralEdit`; add "transition" to
   `RippleCheck.asksAfter` so the ripple line offers Leave/Move (already built). Trims, speed and loops that change the
   clamped overlap are already structural edits.
6. **Old projects keep their picture.** No usable version field (schemaVersion is rewritten on load): a written-once
   per-project flag (the `fxMigrated` pattern). On open, a project with transitions and no flag shifts its layers,
   sounds and markers once by the old `TimeMap` offset, then writes the flag; persisted undo snapshots get the same
   idempotent shift. Projects without transitions need nothing. New projects start with the flag on.
7. **Old behaviour selectable** (house rule): a project setting "Clips overlap at transitions" (default on) that runs
   step 6 backwards when switched off.
**Decided 12-16 by the orchestrator (owner can change), STU-5g:** captions of the outgoing clip fade out across the blend
and end with its clip; the transitions drawer has the setting, "End at the cut" being the other choice (`Timeline.captionsEndAtCut`,
saved only when true; `TransitionCaptionFade` is the one rule for the GL preview, the Canvas preview and the export). Tests that change on purpose: TimeMapTest, PreviewClockTest, CutJumpsTest, FootageSpansTest,
MotionTimelineBreaksTest, RippleCheckTest, RippleAnswerTest, AnchorShiftTest.
**Who:** one Opus session from a fresh context, steps 1-3 as one landing (flag off for users until step 6), then 4-7;
emulator script per step (two clips, a 1 s transition, a title after the seam: length 1 s shorter, title on its frame in
preview and export).

### Choice A: built so far (12-05, on `joy-creator`, flag OFF: nobody sees a change yet)
The switch is `OverlapMigration.ENABLED` (false). With it off every project keeps the older clock exactly; the
tests below pin that too (4000 random timelines, flag off = unchanged).
- [x] 1. One rule: `Timeline.overlapBeforeClipMs` (the export's own clamped blend), read by `segmentStartMs`, track
  and total length, `TimeMap` (identity when on) and `SpineTail`. bf4d285b6.
- [x] 2. Export takes every editor clip start from `TimeMap` (master sound, frame cursor, part spans, visualizer
  window); `TimeMap.clipEditorEndMs`. 3008429dd.
- [x] 3. Preview hands over after a blend a blend's length into the next clip (`continueAfterBlend`,
  `PreviewClock.headMediaMs`). 3008429dd.
- [x] 4. Timeline drawing: each block at its own start (`SegmentData.startMs`), linear time axis, transition chip at
  the middle of its blend, drag clamp fixed; the editor's total length and loop playheads read the timeline. 9e334ef65.
- [x] 5. Transition add, delete, pickers, timeline drag (now with an undo step) and Joybot's add/remove are length
  edits (`transitionLengthEdit`, "transition" in `RippleCheck.asksAfter`). 2a1ae7c16.
- [x] 6. Saved per project (`clipsOverlapAtTransitions`, v16); `OverlapMigration` moves an older project once with
  the ripple rule so every layer keeps its footage. 29fc7e60c.
- [x] 7. Settings tick box "Clips overlap at transitions" (project-only, one snapshot undo step); off is saved as
  false once the new clock is the default, so it stays off. Shown once `ENABLED`. 097f262e3, 301dc956f.
- **Proof:** `OverlapClockTest` 78/0 (fails before each step's change: source checks per step), `WorkLossStorageTest`
  59, `RippleCheck` 38, `TimeMapTest` 826, `PreviewClockTest` 25, `CutJumpsTest` 1233, `FootageSpansTest` 52,
  `MotionLayerTest` 35, anchor 24; cloud Studio 149/0 and APK build on steps 1-4.
- **Left before `ENABLED = true`** (the flip, one session): the remaining independent clip-start sums from the
  inventory: `FxLivePreviewController.clipAt`/`clipStartMs` (~2091), `MasterPlaybackEngine.getCurrentTimelineMs`,
  `CutJumps`' own starts, and the AI readers (SourcesActions, AIToolExecutor, JoybotAgent, ProjectFactsReader);
  then flip, update the tests that change on purpose (TimeMapTest, PreviewClockTest, CutJumpsTest, FootageSpansTest,
  MotionTimelineBreaksTest, AnchorShiftTest), and an emulator script: two clips, a 1 s transition, a title after the
  seam: length 1 s shorter, title on its frame in preview and export. Owner look: one screenshot of the overlap
  on the timeline. Outgoing captions: decided 12-16 (STU-5g, fade across the blend, a drawer setting).
### Choice A: the flip (12-08, STU-4 fixes session), branch `claude/stu5-overlap-flip-20261208`, LANDED 12-08 (Note 9 passed)
Waits for the Note 9 (unreachable 12-08: no USB device, Wi-Fi times out). Phone pass first, then land.
- [x] 8a. The last own sums read the one rule: `FxLivePreviewController.clipAt/clipStartMs` (`TimeMap`; inside a
  blend the outgoing clip's captions run to its own end, as the export draws them, until the owner decides),
  `MasterPlaybackEngine.getCurrentTimelineMs` (`getClipStartMs`), `CutJumps` (overlapped starts; the blocked
  stretch is the blend itself, `[P, P + T)`), Joybot's readers (`SourcesActions`, `AIToolExecutor` x2,
  `JoybotAgent`, `ProjectFactsReader`).
- [x] 8b. `OverlapMigration.ENABLED = true`: new projects start overlapped, older ones move once on open, the
  Settings tick box keeps the older clock (saved as false, stays off).
- **Tests:** `OverlapClockTest` step 8 failed 8 of 90 first, now 89/0; `WorkLossStorageTest` 61/0 (the two rows that
  changed on purpose: off is written as false, the order's v15 stamp is measured on an older-clock project);
  TimeMapTest 826, PreviewClockTest 25, CutJumpsTest 1233, FootageSpansTest 52, anchor 24, RippleCheck 38,
  RippleAnswer 29, all unchanged (they build `new Timeline()`, which stays on the older clock). The STU-7 emulator
  test `MotionFootageTransitionTest` now reads the blend at [1500, 1900) ms. Emulator script `overlap_switch.sh`:
  an older project (two 6 s pictures, 1 s dissolve, title at 8-10 s) opens 1 s shorter with the title at 7-9 s,
  Close & Save writes the flag, Settings shows the tick box.
- **Proven 12-08:** cloud Studio suite 181/181 on ba416fe83 (one more on-purpose change: `TitleStyleSaveTest` measures
  title stamps on an older-clock project). Cloud emulator run 48111153847 (`overlap_switch`, phone profile): the older
  project opens reading 00:11 (was 12 s), saved `clipsOverlapAtTransitions` true at schema 16, title 7000-9000 ms,
  Settings shows "Clips overlap at transitions" ticked. Pictures: `build/cloud/emulator-48111153847/` (local).
- **Resume:** Note 9 owed before landing: open a two-clip project with a transition (length 1 blend shorter, the
  overlap drawn on the timeline, a title after the seam on its frame in preview and in a one-frame export), untick
  the Settings box (length back, title back), Undo. Then fast-forward `joy-creator` to the branch.
- **Note 9 12-08 (landed):** an older two-picture project (1 s dissolve, title at 8-10 s) opens reading 00:11, clip 2 drawn from 5 s with the
  dissolve over 5-6 s, LATE TITLE in the preview at 7.98 s, saved schema 16 with `clipsOverlapAtTransitions` true and the title at 7000-9000.
  Unticking Settings moved clip 2 back to 6 s and the title to 8-10 s, but the total still read 00:11: the switch did not refresh
  the length. Fixed dd398595d (`refreshTotalTimeDisplay`; `OverlapClockTest` failed 1 of 90 first, now 90/0). Undo puts the overlap back
  in one step ("Undid: Clips overlap at transitions"). Landed with the transcript fix by merge onto `joy-creator`. Not run on
  the phone: the one-frame export of the title (emulator and cloud only).
- **Not covered:** markers (their own store, absolute editor times) do not move with the migration: a marker after
  a transition in an older project lands up to the blend's length late. Owner look: one screenshot of the overlap
  on the timeline. Outgoing captions: decided 12-16 (STU-5g).

## 12-09: STU-5h marks follow the overlap migration (stu4-phonecheck)

- [x] The migration records the clip starts it changed (`Timeline.noteClockChange`, never saved); `markers/MarkerClockShift`
  moves each mark by the delta an unanchored layer at that time gets (`Timeline.unanchoredDeltaAt`), a region's ends
  separately. Applied once when a migrated project opens (marks, legacy bookmarks and the project saved together, so the
  next open moves nothing) and inside the Settings switch's snapshot step (one Undo puts marks and clips back).
  `MarkerClockShiftTest` 21/0, cloud Studio 191/0. Landed 8d80c56cf. **Owed after the rush:** Note 9 look on an older
  project with a mark after a transition.
- **STU-5a, owed after the rush:** Tab S8, the moved text block redraws at once after a drag trim (1f53ecd19).

## 12-09 night: STU-5k LANDED (transitions under an adjustment layer)

- While the GL chain owns the picture (an adjustment layer is on), a wipe, push, radial, mirror... is painted by the editor's own transition painter (`TransitionPreviewOverlayView`, which matches the export) into a layer the chain composites over the picture, before the layers above (`FxPreviewTextureView` uOver). Shader transitions run the export's own shader and parameters inside the chain; colour fades keep their veil; a dissolve still mixes in.
- Proof: emulator `MotionOrderParityTest.otherTransitionsUnderALayerDrawTheExportsBlend` with a no-layer control: wipe under a layer 1.25% from the export, the same as with no layer (was 14.4%). Studio CI 190/190.
- Left: shader transitions (DefocusBlur) are far from the export even with no layer, now STU-5l. Owed after the rush: Note 9 look at a wipe under a layer.

- 12-11 (stu4-phonecheck): STU-5a preview-timing phone check built (debug Stu5aSeed `seed_kind`, `PreviewTiming` trace; queue script C:\Temp\jc-stu5a-queue\stu5a_check.ps1, emulator tools/cloud/emulator/scripts/stu5a_check.sh). It found and fixed: wrong clip's length after a blend + overlap playhead jump (ce9f93791, suite durationcorrection), blend into a 0.5x clip replayed its head (271606fe2, blendhandover), debug door reused a stale editor task (c684dc32f, doorfreshtask). Emulator 13/13; Note 9 run 48-r2 queued.

## 12-11: paused blends out of a picture (STU-5l/5m, tablet queue 1035)
- Tablet 1035: Wipe Left and Defocus between two pictures export correctly (one-frame and video agree), but the paused editor showed the bare outgoing picture at 00:02 (mid-blend). Cause: the paused seek (`onPlayheadSeeked`) called `updateScrubTransitionPreview` only for film and slide clips; pictures also sit above the transition layers in the layout.
- Fix: the picture branch calls it, and the transition layers are lifted above `image_preview` as for a slide. Test `MotionOrderParityTest.aPausedBlendOutOfAPictureDrawsTheExportsTransition` (pictures-only project, read from `image_preview`'s box): without the fix 48898852362 dissolve/wipe/Defocus 100/50.31/100% off; with it 48898852617 0.07/0.69/4.65%. Shader limit 6% in the test; the Defocus residual is open in STU-5l.
- Not done (wind-down): a phone look of the paused picture blend. STU-5q (playing through a picture blend) was built
  and landed 12-15 by the Studio pattern review (`5ec158827`, `d6d6074a5`; see STU-8's review, section 11).
