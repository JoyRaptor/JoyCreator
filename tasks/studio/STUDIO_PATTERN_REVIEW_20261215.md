# Studio pattern review, 2026-12-15

Lead: Studio pattern review session (branch `claude/studio-patterns-9bd7ed`). Source: the owner's list in
[../OWNER_GRIPES_20261215.md](../OWNER_GRIPES_20261215.md). Job card: [STU-8](../jobs/STU-8_studio_pattern_fixes.md).
Checked against `joy-creator` at `9b79d0cbb`.

How this was done: four read-only passes over the code, one per suspected family, each reporting file and line; the
lead then re-read the lines behind every bug marked **read by lead** below. Nothing in this document was proven on a
phone. "Built" means the code is on `joy-creator`; it does not mean the owner has it on his Note 20.

## The short version

The editor is one 56,000-line screen class (`FaditorEditorActivity.java`). Over time each feature added its own copy
of four things that should exist once:

| # | The thing that should exist once | What exists instead | Owner's symptom |
|---|---|---|---|
| A | A "something changed, redraw" signal | 220 hand-placed refresh calls; only the playhead tick refreshes everything | Stale speed/mute on a new object; a mask that shows only after the next move |
| B | A play/pause owner and a "show this frame" routine | "Playing" is whatever one player reports that instant; four different "show frame at T" paths | Pause ignored; audio skipping; frames you cannot find; preview jumping after a cancelled frame export |
| C | Cut / trim / move maths for "a thing on the timeline" | One copy per kind of object (film clip, picture-in-picture, sound, text, sprite), 296 hand-written undo steps | PiP cut loses a side; left trim eats the end; sound trim does not hold; a lane move onto another object; insert + undo misaligning layers |
| D | "Which route draws this frame, and what if it cannot" | Five drawing routes; a route that cannot draw a layer skips it quietly | Lyric Flight thin in preview and missing in export; TextLab flashing plain text; the unexplained export failure |

Audio "feeling second class" (E) is not a fifth cause: sound objects are a separate class that every one of A to D was
written for *after* video, so they collect the bugs of all four.

The 12-13 fixes (pause, stale Volume/Speed, mask refresh, audio skipping, insert/undo) each repaired one caller of
these patterns. They are real fixes and stay; the patterns they came from are still there, which is why the same kind
of bug keeps coming back somewhere else.

## 1. Status of every Studio item on the list

Status words: **open**; **built** (on `joy-creator`, no phone proof yet); **partly** (one case fixed, the family not).

| # | Date | Owner's item | Status | Evidence | Family |
|---|---|---|---|---|---|
| 1 | 12-05 | Audio clean-up filter "did nothing" on a reverb video | built, re-check | Studio Voice clean-up was broken on phones until `854657c41` (12-08, Note 9 proven); sound drawer `82fc5709d` (12-10). No de-reverb filter as such exists | E |
| 2 | 12-12 | Top-left level bar does not react | built | `d679bb6cc` (reads the real signal, clip flash) | E |
| 3 | 12-12 | Drawer meters with colour zones, L/R, upright pan | built | `d679bb6cc` (`tools/sound/LevelMeterView`, `VerticalPanSlider`) | E |
| 4 | 12-12 | Pinch zooms the picture unless an object is selected | built | `9409e5aa0` | one-off |
| 5 | 12-12 | Muted tapes greyscale | built | `7c8da1e4e` | E |
| 6 | 12-12 | Volume key timing adjustable on the tape | built | `7c8da1e4e` | E |
| 7 | 12-12 | Sound clip skips when the main clip is 1.5x | built: the skipping is gone (`7fe489a95`, Note 9 queue 1069, section 12) and a sound clip has its own speed, so it sounds faster and gets shorter (STU-8p, section 13). Left: a phone listen | B, E |
| 8 | 12-12 | Export sits at 100% with nothing said | built 12-15 (section 6) | `export/ExportManager.java:3332-3382`, `ExportService.java:724-761` | D |
| 9 | 12-12 | Speed / mute readouts show the previous object | built 12-15 (section 7): the seven tiles and the open drawer follow the selection | `74be638c6` covers the Volume and Speed tiles. Nine other stale paths remain (section A) | A |
| 10 | 12-12 | Mask does nothing until the PiP is moved | built 12-15 (sections 6 and 7): the picture, the tiles and the open drawer's numbers are in the edit pulse | `d637db279` covers the PiP drawer's mask/key/blend. Eight other edit paths never refresh the GL picture (section A) | A |
| 11 | 12-12 | Pause ignored on sped-up video | partly: step 1 of the play/pause owner (section 8) and a pause inside a transition (section 10) built 12-15; the engine switch and the buffering blip are open | `397360013`. Five other ways to keep playing remain (section B) | B |
| 12 | 12-12 | VisLab layers above or behind anything | built 12-15: a visualiser's row moves like any lane, same order in preview and export (section 12); the export also says when it leaves one out (section 7) | fixed place by construction (`compositor/lane/LanePlan.java:73-81`, `ExportManager.java:8075-8082`) | D |
| 13 | 12-12 | Export failed: "could not read your project" | built 12-15 (section 6) | `export/ExportService.java:545-558`; real error thrown away | D |
| 14 | 12-12 | Double tap opens the sound drawer; PiP imports muted | built | `ab7e3e003` | one-off |
| 15 | 12-12 | Clip added at the start landed after clip 1, layers shifted, undo did not restore | built | `d385fa768` + `ClipInsertUndoTest`. The protection is opt-in per caller; six length-changing edits still skip it (section C) | C |
| 16 | 12-12 | Playhead line stops short of the toolbox | built | `7c8da1e4e` | one-off |
| 17 | 12-13 | Dotted cut line does not mark the PiP | built 12-15 (section 6) | `timeline/EditorTimelineView.java:6514-6532` | one-off |
| 18 | 12-13 | Cutting a PiP throws away everything after the playhead | built 12-15 (section 6) | `FaditorEditorActivity.java:35353-35359` | C |
| 19 | 12-13 | Left trim of a PiP eats the end | built 12-15 (section 6) | `layers/LayerGestureController.java:2533-2544` | C |
| 20 | 12-13 | A sound object's trim does not hold | built 12-15 (section 6) | `layers/LayerGestureController.java:2492-2509` | C |
| 21 | 12-13 | Video plays on after pause | partly: step 1 of the play/pause owner (section 8), a paused picture-in-picture follows small moves (section 7) and a pause inside a transition holds (section 10), built 12-15; the engine switch and the buffering blip are open | same as 11 | B |
| 22 | 12-13 | Preview not exact on scrub; single frames cannot be found | built: a paused film rests on the frame on screen and a one-frame export takes it (section 9), a scrubbing finger is shown the exact frame (section 11), and zoomed in far enough the timeline shows single frames and the playhead lands on them (section 14; the owner chose this over frame-step buttons, 12-15). Left: a phone look | `timeline/FrameGrid.java`, `FrameTimes`, `FrameThumbs` | B |
| 23 | 12-13 | Audio is a second-class citizen | partly: a sound clip takes the Speed tool, cuts and trims at speed (STU-8p, section 13); the sound lane keeps step with a sped-up film (item 7). Left: the rest of sections C and B | E |
| 24 | 12-13 | Mark the last-touched lane; new objects go there first | built 12-15 (section 7) | new behaviour | one-off |
| 25 | 12-13 | Lane move onto another object was allowed | built 12-15 (sections 6 and 7: the Lanes tab's chips are faint when blocked) | `FaditorEditorActivity.java:38108-38127` | C |
| 26 | 12-13 | Move and Lanes drawers merged, with up/down/new-lane, trim-front/extend, align start/end/centre | open | new design | one-off (design) |
| 27 | 12-13 | Objects cannot be named | built 12-15 (section 7): pencil and "Name this" on the header, the name on the tape | Naming exists: every object drawer's header is a name box (`FaditorEditorActivity.java:7330`, called from 12 drawers), and Joybot has `rename_item`. It is not findable. Fix is visibility | one-off |
| 28 | 12-13 | Lyric Flight: good on scrub, thin playing, missing in export | partly: an export that leaves the look out says so (section 7); thin while playing is open (section D) | section D | D |
| 29 | 12-13 | TextLab text flashes a plain version | partly, built 12-15 (section 6) | `overlay/TextBoxView.java:280-287, 328` | D |
| 30 | 12-13 | After a cancelled one-frame export the preview shows frame 1 | built 12-15 (section 7): back on the playhead's frame; a cancelled export not tried | `player/FaditorPlayerManager.java:530, 742, 1231-1234, 1321` | B |
| 31 | 12-13 | Reorder window shows the same picture for every piece | built 12-15 (section 6) | `timeline/EditorTimelineView.java:7889, 9307` | one-off |

Count: 31 Studio items. 9 built and waiting only for a phone look, 6 partly fixed, 16 open.

After the 12-15 build (section 6): 18 built and waiting for a phone look, 6 partly fixed, 7 open.

## 2. The families

### A. Nothing tells the screen that something changed (items 9, 10; feeds 11, 22)

**Root cause.** There is no "selection changed" event and no "the project was edited" event. Each tile, drawer and
preview tier is refreshed by hand at each call site. The playhead tick (`updateCurrentTimeDisplay`,
`FaditorEditorActivity.java:13377`) is the only thing that refreshes everything, which is why scrubbing or nudging
something "heals" the screen.

Evidence:
- Selection lives in two unrelated places: `selectedClipIndex` for the film (`:751`, a dozen raw writes plus 38
  `selectSegment()` calls) and `LayerGestureController.selectedItemId` for everything else
  (`layers/LayerGestureController.java:297`), each with its own handler (`:1682` and `:21050`). The film handler
  refreshes seven tiles and no drawers; the layer handler refreshes drawers and, since 12-13, two tiles. The
  seven-tile block is copy-pasted six times (`:1724, 4146, 7618, 8810, 15713, 17843`).
- Each tool resolves "what am I acting on" its own way (`:1010, 1026, 1044`): Volume picks sound > PiP > film; Speed
  and Filter pick PiP > film; Opacity, Rotate, Flip and Loop always pick the film, even with a PiP selected.
- The picture has two tiers. The View tier is re-fed by `syncTimelineOverlays()` (`:18191`, 220 call sites). The GL
  tier only rebuilds when `requestGlPreviewResync()` (`:32452`, 12 call sites) or `syncAdjustmentPreview` is called.
  By a script count, 187 of the 220 edit sites never ask the GL tier to redraw.

Still stale today:

| What stays stale | Where |
|---|---|
| Open drawer stays on the previous PiP or sound when a film clip is tapped, or on deselect | `:21158` (only retargets when an item is selected); `:1682-1850` has no drawer code |
| Film clip's Effects/Sound drawer (and its mute) stays on clip A after clip B is tapped or played into | `:34593`; no retarget in `:1682` or `:7594-7626` |
| Filter, Opacity, Rotate, Flip tiles on a layer selection | `:10670` only does Volume and Speed |
| Every tile on deselect | `:1689-1693` returns before any refresh |
| Loop and Opacity drawers keep the object they opened on, but write to the current selection | `:9777, 8971, 9886` |
| After a whole-project undo or a Joybot edit, open drawers hold objects of the replaced project | `:3194`, `:17779` (only the sound drawer rebinds) |
| GL picture after: sprite or text Transform sliders, a timeline drag or trim of a PiP/picture/text/sprite, film opacity, PiP speed, lane eye, PiP delete, lane change | `:33471, 42813, 20896, 8970, 10551, 19446, 21813, 23464` |

**The fix (two parts, one file).**
1. **A-1, one "edited" pulse.** `scheduleAutoSave()` (`:52499`) is already called by 374 edit sites and already
   carries two edit-wide invalidations. It gains one more: a coalesced, once-per-frame "paused tick" that re-runs the
   overlay playheads, the GL plan, the open drawer's rows and the tool tiles. `saveProjectNow()` callers (88) get the
   same pulse. This cures every row of the GL list above and makes the 12 + 27 spot calls redundant.
2. **A-2, one selection funnel.** A single `onSelectionChanged()` called from both real funnels (`:1682`/`:7661` and
   `:21050`) runs one `refreshToolRow()` (replacing the six copies), with one target rule per tool in a small pure
   class (`ToolTargets`), and retargets or closes the open drawer for film and for "nothing" as well.

**Risk.** Medium-low. The pulse does the same work a playback tick already does, once per frame at most. The danger is
a refresh that itself calls `scheduleAutoSave()` (a loop); the pulse is guarded by a re-entry flag and the GL sync body
(`:34228-34560`) does not save.

**Proof.** JVM: `ToolTargetsTest` (which object each tool acts on, for every selection) and `EditPulseTest` (many
edits in a frame give one refresh; a refresh that edits does not loop), both fail-first. A source lint
(`check_edit_pulse.py`): no new direct `syncAdjustmentPreview` call outside the pulse. Emulator: select a 1.3x muted
PiP then a plain one and read the tiles from the screen dump; add a mask while paused and compare two screenshots with
no move in between. Phone: the owner's two reports, repeated.

### B. Nobody is in charge of play, pause and "show this frame" (items 7, 11, 21, 22, 30)

**Root cause.** Studio has no transport. "Is it playing" is asked of whichever player is at hand (29 `isPlaying()`
and 10 `getPlayWhenReady()` reads, four different expressions: `:994, 1549, 8536, 12374`), and `isPlaying()` is false
during every buffering blip. There are up to seven kinds of clock running (main player or gapless playlist, the
transition's second player plus a wall-clock animator, PiP players, PiP sound, one player per sound clip, and
wall-clock timers for pictures and loops). `play()` is called from 7 places and `pause()` from 35. "Show the frame at
T" has four implementations.

Still wrong today (after `397360013` and `7fe489a95`):

| Symptom | Path | Where |
|---|---|---|
| Pause | During a GL transition the second player and the blend animator are never paused | `:15255, 15088`; pause branch `:8539-8546` |
| Pause | A loop wrap restarts a paused player on the tick already queued | `:14202, 14269` |
| Pause | Play is armed up to 400 ms behind the sound lanes; a tap in that window takes the play branch again | `:8639`; `audio/AudioLayerSync.java:143-213` |
| Pause | Project turns gapless while the old player plays: pause reaches only the new one | `player/FaditorPlayerManager.java:461-488, 710-714` |
| Skipping sound | Every buffering blip of the picture pauses and parks all sound lanes, and every resume hard re-seeks them | `:7491-7495, 12329-12366, 12410-12423` |
| Skipping sound | PiP picture and sound re-seek on a fixed 150 ms of *source* drift, which is 100 ms at 1.5x | `compositor/OverlayVideoPreviewView.java:81, 908-912`; `compositor/PipSoundTier.java:106-111` |
| Frames | While dragging, the player seeks to keyframes only (about 1 s apart); the exact frame comes only on lift, by a different formula, and only if a flag is still set | `:3979-3992, 4076, 4162-4178` |
| Frames | A paused PiP ignores moves under 40 ms: more than one frame at 30 fps | `OverlayVideoPreviewView.java:83, 924` |
| Frames | No frame snapping and no frame-step button for video; at full zoom a frame is 13 dp wide | `timeline/EditorTimelineView.java:62, 66` |
| Export return | The player is prepared twice; the second prepare overwrites the saved position with the clip's start, and nothing re-seeks to the playhead | `FaditorPlayerManager.java:530, 742, 1231-1234, 1321` |
| Units | About 45 hand-written speed multiplications or divisions in the editor, 28 files in all; `PreviewClock` and `TimeMap` exist but are used by 11 call sites | `:4133, 4174, 7111, 8627, 18028`; `compositor/MasterPlaybackEngine.java:856-861` |

**The fix (three steps, in this order).**
1. **B-2 first, one `showFrameAt(timelineMs)`.** Fast keyframe seeks while the finger moves fast, exact seeks when it
   moves slowly or the timeline is zoomed in, and always an exact seek on the last position. PiPs and sound follow from
   the same call. The return from export calls it too. The PiP dead band shrinks to under a frame when paused. Adds
   frame snapping at high zoom and previous/next-frame buttons so a single frame is always reachable.
2. **B-1, a transport.** A small pure class holds the user's intent (paused, arming, playing, scrubbing, held for
   export) and the playhead. It is the only thing allowed to start a player; every other path asks it. Buffering
   becomes a "stall": the clock holds and followers wait, nobody parks and re-seeks.
3. **B-3, units.** Route the remaining hand speed maths through `PreviewClock`; a lint refuses new hand maths and new
   direct `play()` calls.

**Risk.** B-2 medium (touches the scrub path everyone uses; old behaviour stays selectable behind a debug switch for
an A/B). B-1 high: about 70 call sites, cannot run on the JVM as a whole; staged so that step 1 only *adds* the intent
check to the seven `play()` sites and the listeners that restart, before any follower is rewired.

**Proof.** JVM with fake players: pause during arming, during a transition, during a stall, and at a loop wrap all end
paused; export hold returns to T; the last scrub position ends exact. Emulator: play a 1.5x clip, tap pause at five
moments, the clock text must not change afterwards. Phone (Note 9 floor): pause on sped-up clips; a 1.5x clip with a
sound lane for skipping; finding one flash frame.

### C. Every kind of object has its own cut, trim and move maths (items 15, 18, 19, 20, 25)

**Root cause.** There is no single operation set for "a thing with a start, a length and a window into its source",
and no single place an edit passes through. `layers/TimedItem.java` wraps all kinds but has no operations, so each
handler re-derives the maths per kind and writes its own undo (296 `recordAction` sites, 229 of them hand-written
pairs of "do" and "undo" closures). The correct version of each broken sum exists elsewhere in the same file.

The bugs, read line by line:
- **PiP cut loses the right half** (`FaditorEditorActivity.java:35353-35359`): the left half's end is cut *first*, and
  the right half is then copied from the already-cut clip, so its end equals its start and it collapses to 1 ms. The
  film (`model/Timeline.java:507-511`), sound (`:55666-55671`) and linked-pair (`:55596-55600`) cuts all copy first.
  The right half also restarts the PiP's motion keys instead of carrying on (text and sprite cuts rebase them).
- **PiP left trim eats the end** (`layers/LayerGestureController.java:2533-2544`): the start moves, the in-point never
  does, and the length is taken off the out-point. Speed is ignored.
- **Sound trim** (`LayerGestureController.java:2492-2509`): the finger's distance into the clip is stored as an
  absolute source position and the clip's start never moves. Correct only while the in-point is 0: a first left trim
  retracts the *end* and slides the sound earlier; a second touch of either handle on an already-trimmed clip jumps.
  The right formula is in the "Start here / End here" buttons (`FaditorEditorActivity.java:33867-33900`).
- **Lane move onto another object** (`:38108-38127`): no occupancy test at all. The overlap rule exists five times
  (`LayerGestureController.java:2031`, `move/ObjectTimeMover.java:114`, `:28685`, `:28863`, `model/Timeline.java:1208`)
  and the buttons use none of them.
- **Insert and undo** (fixed for the reported case by `d385fa768`): the protection (`beginStructuralEdit` /
  `endStructuralEdit`, `:8056/8124`) is something each caller must remember. Still unprotected: replace source
  (`:6007`), slide re-render (`:54886`), word-strike and silence cuts (`:51314, 52137, 52163, 52192`).

**The fix.**
1. **C-1, `model/ItemOps`** (pure Java): `trimLeftTo`, `trimRightTo`, `splitAt` over one small timing record (start,
   in, out, speed, source length), with adapters for PiP clips and sound clips first. The gesture, the buttons and the
   cut all call it. Motion keys carry on across a PiP cut.
2. **C-2, `model/LaneRules.canOccupy`**: one overlap rule; the lane buttons refuse (and grey out) a move that would
   overlap, and offer the new-lane move instead.
3. **C-3, one edit bracket**: capture every item's timing before an edit and after it, derive the undo step from the
   difference, check the invariants (no overlap in a lane, no zero-length item), then refresh and save. New timing
   edits need no hand-written undo; a lint refuses a spine length change outside the bracket.

**Risk.** C-1 and C-2 low-medium: pure classes with exhaustive tests, swapped in at five call sites. C-3 medium-high
(undo is where work gets lost): additive, migrated one edit kind at a time, each with a round-trip test.

**Proof.** JVM, fail-first against today's code: `ItemOpsTest` (cut keeps both halves at any speed, halves add up,
left trim keeps the end and advances the source, a second trim of a trimmed clip does not jump, 20,000 random cases
against the invariants) and `LaneRulesTest`. Emulator: cut a PiP at the playhead, two tapes remain. Phone: the owner's
three reports.

### D. Five drawing routes, and a route that cannot draw says nothing (items 8, 12, 13, 28, 29)

**Root cause.** The drawing code itself is mostly shared already. What differs is *which route* draws a frame (a View
tier, two GL preview orders chosen per frame, two export orders chosen per piece), *how a route waits* for a picture
that is made in the background (preview takes the newest it has; export blocks), and *what it does when it cannot
draw* (skips, logs once, or draws a plain stand-in).

- **Lyric Flight** (item 28): the look is not a function of time. Its particles advance at most 6 steps per *drawn*
  frame and its trails fade per drawn frame (`vislab/gl/VisRenderer.java:617-667`), so scrub (many frames piled up),
  playing (fewer frames) and export (a fresh, empty renderer: `vislab/studio/StudioVis.java:205, 468`) each look
  different. Export also draws a visualiser only on the film clip that is its sound source
  (`ExportManager.java:7385-7393`) while preview draws it across its whole range, and three export paths skip it with
  only a log line (`ExportManager.java:6163-6168`, `export/CompositeExportOverlay.java:1214-1228, 1256-1262`).
- **TextLab flash** (item 29): `overlay/TextBoxView.java:328` draws plain words whenever the look picture is not
  ready or its size differs from the last by a hair (`:280-287`).
- **VisLab order** (item 12): visualisers are not in the lane list (`model/Timeline.java:2455`); their place is
  hard-wired in both hosts.
- **After 100%** (item 8): "Finalizing…" replaces the percent, then loudness or clean-up (three passes), the copy into
  the folder and cache clean-up all run unnamed, and "done" is sent only after the clean-up
  (`ExportManager.java:3332-3382`, `ExportService.java:724-761`).
- **"Could not read your project"** (item 13): raised at `ExportService.java:553-558` when the snapshot file is
  missing, unreadable or fails to parse. The real error is only logged, the snapshot is deleted, and the cause is
  sent as UNKNOWN, which hides Retry while the text says "try again".

**The fix.** No single change cures this family; three rules and three repairs do.
1. **D-1, no silent skip in export.** Every fallback and skip is collected and shown in the finished report; a
   missing visualiser fails loudly.
2. **D-2, the snapshot failure tells the truth**: carry the real error into the report, keep the file, offer Retry,
   and read the snapshot back in the editor before the export starts.
3. **D-3, name the finishing steps** ("Evening out the loudness", "Saving to your folder") and send "done" before
   clean-up.
4. **D-4, TextLab**: draw the last look picture scaled instead of plain words.
5. **D-5, VisLab looks made repeatable**: pre-roll the simulation after a jump and at export start, step trails on a
   fixed time grid, and draw a visualiser over its whole time range in export.
6. **D-6, a visualiser is an ordinary lane** (old projects stay where they are).
7. **D-7, widen the parity test** (`MotionOrderParityTest`, 18 paused cases today) with playing and seek sequences, a
   TextLab title, a lyric look, a visualiser over two clips and one under a PiP.

**Risk.** D-1 to D-4 low. D-5 medium (changes how every simulated look steps). D-6 medium-high (save format).

**Proof.** JVM: export-report and snapshot tests, fail-first. Emulator: a one-frame export against a paused preview
for the new parity cases. Phone: a Lyric Flight export looked at; a TextLab title scrubbed.

### E. Audio as a second-class citizen (items 1-3, 5-7, 20, 23)

Not a separate cause. A sound object is its own class (`model/AudioClip.java`) with its own player per clip, slaved to
the playhead by re-seeking, and each of A to D was written for video first: its trim maths is the wrong copy (C), it
is parked on every picture stall (B), its tiles were the stale ones (A). C-1 and B-1 make sound objects use the same
operations and the same transport as pictures. One thing is genuinely missing:

- **E-1, a sound clip has no speed.** With a sound clip selected the Speed tool falls through to the film clip
  (`FaditorEditorActivity.java:1026-1036`). The owner sped up "the main clip and an audio clip with it" and the audio
  could not follow. Needs a speed on `AudioClip`, pitch-kept playback in preview and the same rate in export.

## 3. One-off items (no shared cause)

| ID | Item | Where | Size |
|---|---|---|---|
| O-1 | Dotted cut line marks the object that will be cut (PiP, sound, text), in the same order the cut itself uses | `EditorTimelineView.java:6514-6532` vs `FaditorEditorActivity.java:55470-55486` | small |
| O-2 | Reorder window and the carried-clip card show each piece's own first frame | `EditorTimelineView.java:7889, 9307` | small |
| O-3 | Names are findable: the drawer header reads as a name box (pencil, "Name this" hint) and the name shows on the tape | `FaditorEditorActivity.java:7330`, `tools/ObjectDrawer` | small |
| O-4 | Last-touched lane is marked, and a new object goes there first if it fits, else a lane above | new | medium |
| O-5 | One Move drawer: lane up/down (greyed when blocked), up/down into a new lane, trim front here, extend to full, align start/end/centre to another object | design pick first (mix-and-match page), then build on C-1/C-2 | large |
| O-6 | Phone look at the nine "built" rows of section 1 (items 2-6, 14-16 and item 1's re-check) | phone queue + owner | check |

## 4. Build order and who builds it

Big fixes are the lead's, one family at a time, each landed only with a fail-first test and green Studio suites:
C-1 → C-2 → A-1 → A-2 → B-2 → B-1 (staged) → D-1/D-2. C goes first because it is where work is lost.

Small, separate items go to cheaper helpers with a brief each and a diff review before landing: O-1 + O-2 (one helper,
same file), O-3, D-3, D-4.

Waiting on the owner: O-5's layout pick. (E-1 needs no pick: a sound clip at speed sounds as the film clip's own sound does at speed.)

## 5. Not Studio: pointers for other lanes (not built here)

| Owner's item | Lane |
|---|---|
| 12-03 Joybot's sprite suggestion button errored and did nothing (`author_sprite_animation` refused a four-cell list; no tool to place a sheet on the timeline) | Joybot |
| 12-05 Joybot finds files in plain words (recent work, "a 50-minute video about security"), shows thumbnails, takes you there | Joybot + Library |
| 12-05 Joybot pipelines across rooms (draw parts → puppet → sprites → music video); cut out a person and decorate; draw a vector logo; assess and rig art in plain words; a talking mouth from a 4x4 sheet | Joybot (with Avatar, JoyBrush) |
| 12-04 Fill brush and all unibrushes are vector by default | JoyBrush |
| 12-04 Drag up/down on the brush button scrubs size; past a sideways threshold it becomes the colour picker; long press opens settings | JoyBrush |
| 12-04 Selection move/copy and the rest of Concepts parity on his Note 20 | JoyBrush (Select) |
| 12-05 Library long-press: "Clean audio" on a video in the background, compare, then export, overwrite or keep a copy | Library + Studio Voice |
| 12-05 UVR (Ultimate Vocal Remover) research: what it does that we cannot, and whether it can run cheaply on Android | research |

## 6. Built on 12-15 (first batch)

"Built" here means: on `joy-creator`, compiled on the cloud, its own test written to fail on the old code first.
The whole Studio suite ran green on the cloud with all of it in (372 passed, 0 failed, run 49547986620).
**None of it has been seen on a phone.** The phone looks are listed in the last column and in POINTS.

| Fix | Owner's items | What changed | Proof | Still owed |
|---|---|---|---|---|
| **C-1** one cut-and-trim rule (STU-8f) `36e061a90` | 18, 19, 20 | `model/ItemOps` (the maths) and `model/ItemOpsBind` (reads and writes a real clip). Cutting a picture-in-picture keeps both pieces; its front handle takes from the front; a sound clip's front handle holds; Start here / End here and the sound cut use the same rule. Volume, opacity and pan keys travel with the piece they belong to. Every trim and cut undoes to the exact state before, in one press | `run-itemops.sh` 51 checks (the three old bugs reproduced as controls, 20,000 random cases); `run-itemopsbind.sh` 23 checks on the real clip classes; three planted faults each turn the suite red. Cloud emulator `stu8_pip_cut` (a real cut of a 40 s picture-in-picture, the saved project read back, one Undo): 9 of 9 on the fixed build (run 49549794419); on the build before the fix the same check fails 3 lines, the right piece 1 ms long (run 49549938648) | A phone look at each of the three; text, picture and sprite objects still use their own trim code (same maths, not yet the same call) |
| **C-2** one overlap rule (STU-8g) `dda86f259` | 25 | `model/LaneRules`: the lane up/down buttons (the drawer's and the timeline's arrows) refuse a move onto another object, for every kind of object (the timeline's arrows only checked titles) | `run-lanerules.sh` 16 checks | The buttons say so in a toast; they are not greyed out yet. Phone look |
| **A-1** one "edited" pulse (STU-8a) `77b91369e` | 10 (and every other "nothing happened until I moved the playhead") | Every edit already ends in one of two calls (`scheduleAutoSave`, 374 sites; `saveProjectNow`, 88). Both now ask for one redraw of the picture for the coming frame. `model/EditPulse` is the gate: many edits in a frame give one redraw; a redraw that edits cannot loop. This replaces the plan to visit 220 sites, and it needs no lint: an edit that saves, redraws | `run-editpulse.sh` 10 checks (the loop reproduced as the control) | The open drawer's rows and the tool tiles are not in the pulse yet (they go in with A-2). Emulator or phone: add a mask while paused |
| O-1 cut line (STU-8q) `ea7de468c` | 17 | The dotted cut line marks the object the cut will hit, chosen in the same order the cut uses (`timeline/SliceTarget`) | `run-slicetarget.sh` 6 checks | Phone look |
| O-2 reorder tiles (STU-8r) `ea7de468c` | 31 | The reorder window and the carried-clip card show each piece's own first frame (`timeline/ThumbPick`) | `run-thumbpick.sh` 9 checks | Phone look |
| D-2 "could not read your project" (STU-8j) `1cde2da5d`, `7b8b0acac` | 13 | The real cause reaches the report (unreadable, or interrupted), the project snapshot is kept instead of deleted, and Retry is offered (`export/SnapshotFailurePolicy`) | `run-snapshotfail.sh` 33 checks | The editor does not yet read the snapshot back before the export starts. Phone look |
| D-3 after 100% (STU-8k) `7b8b0acac` | 8 | The finishing steps are named on the export screen (joining, loudness, cleaning up, saving to your folder) and "done" is sent before the cache clean-up (`export/FinishingSteps`) | `run-finishsteps.sh` 8 checks | The chunked export still cleans up before it says done; "Saving to your folder" has no percentage. Phone look |
| D-4 TextLab flash (STU-8l) `d2bd0f5ce` | 29 (partly) | While a title's look is re-rendered at a new size, the last look picture is drawn scaled instead of plain words (`overlay/LookStandIn`) | `run-lookstandin.sh` 9 checks | A title shown for the very first time still has no picture to stand in, so it can flash once. Phone look |

Built by the lead: C-1, C-2, A-1. Built by cheaper helpers from a brief each, diff read and re-tested by the lead before
landing: O-1, O-2, D-2, D-3, D-4.

## 7. Built on 12-15 (second landing)

Same meaning of "built" as section 6. Cloud: the Studio suites passed at `910ec672c` (run 49563852947, 377 passed, 0 failed) and that build ran on the emulator (run 49563624054).
**None of it has been seen on a phone.**

| Fix | Owner's items | What changed | Proof | Still owed |
|---|---|---|---|---|
| **A-2** tiles follow the selection (STU-8b) `bc629bd03` | 9 | One `refreshToolRow()` re-reads all seven tiles from both selection handlers and from the edit pulse; the tile row owns its colours and a tile only states an exception. Rotate and Flip no longer crash with nothing selected | Emulator: the Speed tile wears the selected object's colour like its neighbours (run 49553839478; it was grey in 49549794419) | Phone look |
| **A-2** the drawer follows the selection (STU-8b) `6c475f466` | 9, "the drawer was still the last thing's" | `tools/DrawerOwner`: every drawer knows whose it is. Decided once, after the selection has settled: tap a film clip and the drawer shows that clip; tap, scrub onto or play into the next film clip and it moves on (not while a finger holds one of its controls); tap empty lane space and it closes; after a whole-project undo or a Joybot change it is aimed at the object the project holds now. A cut or an undo that swaps the selected object keeps the drawer; captions and the word list are left alone | `run-drawerowner.sh` 29 checks, the old rule ("it stays") as control. emulator `stu8_drawer_follow` 6 of 6 on the new build (run 49566616366); the three follow checks fail on the app from before the fix (run 49566683657) | The small Loop and Opacity drawers. The after-undo case is rule-tested only. Phone look |
| **A-1** the rest (STU-8a) `2ade1213a` | 10 | The open drawer's numbers, slider thumbs and key diamonds are re-read in the edit pulse (they waited for a playhead tick) | Compiled; same call the playhead tick already makes | Phone look |
| **B-2** paused PiP (STU-8c) `e5909b7ce` | 21 (partly) | A paused picture-in-picture follows a move of any size (it ignored moves under 40 ms, more than a frame) | `run-pausedseek.sh` 18 checks | Phone look |
| **B-2** after an export (STU-8c) `372b9333f` | 30 | The preview comes back on the playhead after an export. It reloaded the clip at its start | emulator `stu8_export_return` 7 of 7 (run 49566760685): the film writes its own frame number, and after a one-frame export the preview showed frame 133, the playhead's own frame; it showed the first frame before the fix (run 49553234182) | Found on the way: a paused picture can be BEHIND the playhead when the decoder is slow (10 to 13 frames on the emulator); the one-frame export and this return both go by the playhead, so what was on screen at the pause is not what is exported. On pause the picture must be re-shown at the playhead (open, STU-8c). A cancelled one-frame export was not tried |
| **D-1** export says what it left out (STU-8i) `53a26541e`, `b2ac36429` | 12, 28 | `export/ExportNotes`: a layer the export could not add, or drew more simply, is listed on the finished screen in plain words, and again when a minimised export finishes | `run-exportnotes.sh` 17 checks; both export routes still make the same film (run 49556651889, 7 of 7) | A missing visualiser is listed, it does not stop the export. A one-frame export carries no list. Nobody has seen the line |
| O-3 names (STU-8s) `673f42093` | 27 | A pencil and a faint "Name this" on the drawer header; the object's own name on its tape, cut to fit (`timeline/TapeLabel`) | `run-tapelabel.sh` 21 checks; the header is on screen in the drawer check's pictures | Phone look |
| O-4 the touched lane (STU-8t) `bbf75f011` | 24 | A new object goes into the lane touched last when it fits, else the nearest free lane above, else a new one (`model/LanePick`); that lane wears a thin accent bar | `run-lanepick.sh` 18 checks. the bar is on screen in the cut check's picture (emulator `stu8_pip_cut` 9 of 9, run 49566843057) | The toast still says "added as new layer" when a lane was reused. Phone look |
| C-2 the rest (STU-8g) `e450cbc46`, `910ec672c` | 25 | The Lanes tab's Up / Down a lane chips are faint when the move would be refused, still say why when tapped, and are re-read after every edit | `run-lanerules.sh` 23 checks | The object-menu rows and the toolbar's lane buttons have no faint look. Phone look |

Built by the lead: A-2 (both halves), A-1 rest, B-2. Built by cheaper helpers from a brief each, diff read, corrected and
re-tested by the lead before landing: D-1, O-3, O-4, C-2 rest.

Checks that were themselves wrong on the way and were corrected, not the app. The export check pressed the tick on
the finished screen (it saves and leaves the editor; the arrow goes back); it judged "the same frame" by an average of
colours (its film now writes its own frame number on every frame and the check reads the number back); and it
compared with the paused picture, which lags on the emulator (it compares with the playhead's frame now, and prints
the lag). The drawer check had a step "tap the selected film clip off": that tap also moves the playhead into the
clip and the editor selects the clip under the playhead again, so there is no such state to test; the step is gone
and the "nothing selected" case is a tap on empty lane space.

Next, in order: B-1 step 1 (the play/pause owner: a pause tap while play is still being armed, the loop wrap, the clip
advance, the blend's second player and the engine switch all ask one intent before they start anything), the rest of
B-2 (exact scrub landing, frame step), then C-3, D-5 to D-7, E-1.

## 8. Built on 12-15 (third landing): the play/pause owner, step 1

**B-1 step 1 (STU-8d)** `e8017713b`, `9129ad306`. Owner's items 11 and 21 ("pause does not pause").

The editor had no record of what the user last asked for. "Is it playing" was asked of whichever player was at hand,
and a player says "no" while it is still starting. `player/PlayIntent` is that record, and three places ask it:

| Where | Before | Now |
|---|---|---|
| The play/pause button | Play waits up to 400 ms for the sound lanes. A second tap inside that wait found nothing rolling, was read as another "play", and the film ran on | A tap while play is still starting is a pause, and calls the start off |
| The loop coming round, the step to the next clip, the start that was being armed | Ran on a tick that could already be queued at the moment of the pause tap, and called play unasked | Ask first; after the user's pause they do not start anything |
| After an export | `releaseForExport` set "not playing", then `releasePlayer()` overwrote it with what the player said: a film exported while it played started by itself afterwards | An export never comes back playing |

Proof: `run-playintent.sh` 23 checks with the old rule as control (three of six quick taps did the opposite). Emulator: that build compiles and runs; `stu8_pause_holds` 4 of 4 (runs 49577877372 and 49587508506: play, pause, and three quick play-pause pairs hold) and `stu8_export_return` 7 of 7 on the same build (run 49582524637). The tap inside the starting wait could not be staged on an emulator (two taps from a shell arrive a second apart, or merge into one), so that case rests on the rule test.
Cloud: the Studio suites passed at `9129ad306` (run 49577967784, 378 passed, 0 failed). **Not seen on a phone, and the tap inside the starting wait has not been made by a finger.**

Not in step 1: a pause in the middle of a blend lets the blend run to its end (its animator and second player are not
paused; the film stays paused after it); the switch between the two playback engines; pauses that are not the button
(a dialog, a scrub, the app going to the background); a buffering blip still parks every sound lane.

## 9. Built on 12-15 (fourth landing): the paused frame

**B-2, the paused frame (STU-8c)** `18fd14d7d`. Owner's item 22 ("single frames cannot be found"), and the frame a
one-frame export gives.

After a pause three things each had their own idea of "the frame": the picture was the last frame the decoder had
drawn, the playhead was the player's clock, and the one-frame export took the playhead cut to tenths of a second and
then the frame NEAREST that time. On a decoder that keeps up they were a frame apart; on a slow one much more
(frames 151, 168 and 165 in emulator run 49582524637).

| Where | Before | Now |
|---|---|---|
| The pause button | The player stayed on its clock; the picture stayed on the last drawn frame | The player is moved, with an exact seek, onto the drawn frame's own time (`player/PausedFrame`, `player/DrawnFrame`), and the playhead follows the player |
| The one frame listener a player has | Motion blur's decoder clock took it for itself | `DrawnFrame` holds it, remembers the newest frame and passes every frame on to the decoder clock |
| One-frame export | Its time field was filled with the playhead cut to tenths, and that text was read back | Left as filled in, it takes the playhead to the millisecond; typed over, it takes what was typed |

A frame's own time is the one place where "the first frame at or after" (the player's exact seek) and "the nearest
frame" (the export) are the same frame, so the three now agree.

Proof: `run-pausedframe.sh` 33 checks at 30, 29.97 and 60 frames a second, a clipped clip and uneven frames, with
the old rule as control; `run-frame-time.sh` with nine new cases for the time field. Emulator `stu8_export_return` 10 of 10 on the new build (run 49611581444): the paused picture, the picture after the export and the exported image were all frame 164 (the player's clock was 20 frames further on); on the app from before (run 49611561421) they were frames 215, 230 and 225, and the two new checks failed there.
Cloud: the Studio suites passed at `18fd14d7d` (run 49611575481, 379 passed, 0 failed). **Not seen on a phone.**

Not in this landing: the playhead after a paused seek or scrub (it still stands on the asked time, not on the frame
drawn); pauses that are not the button; a pause inside a blend (section 10 when it lands); previous/next-frame buttons.

## 10. Built on 12-15 (fifth landing): a pause inside a transition

**B-1, a pause inside a transition (STU-8d)** `65aa5d828`, `7b7040c9d`. Owner's items 11 and 21 ("pause does not pause", "video
plays on after pause"), the part that happened inside transitions.

A shader transition (Defocus, the zooms, every one from the transition shelf that is not a plain dissolve, wipe or
fade) did not belong to the film while it played. It was a separate animation with its own stopwatch, over a second
player for the incoming clip, and neither was told about a pause.

| Where | Before | Now |
|---|---|---|
| A shader transition while it plays | Ran for its length by a wall-clock animation | Drawn on every display frame at the film's own clock (`player/FramePump`, `player/BlendRest.frame`): it cannot run ahead of the film or fall behind it |
| A phone with animations switched off ("Remove animations", battery savers) | That animation was over at its first frame: the transition was never seen and the film jumped the transition's length ahead | Nothing in it depends on the animation setting |
| Pause inside a shader transition | The picture finished the transition and landed on the next clip; the playhead stood still | The transition stops on the moment that was on screen and is redrawn there from the exact frames, as the export blends them (`restInsideBlend`) |
| Anything else that stops the film inside a transition (a sheet, the app going to the back) | The same run-on | The transition's next frame finds the film stopped and rests the same way |
| Play after that pause | The transition started over from its first frame | It goes on from where it rested (`BlendRest.startProgress`) |
| The clock text inside any transition | Ran ahead by the clip's own start (6 s in the check), and by half the time on a clip at 2x; titles and captions timed to it ran ahead with it | The playhead's time |

Proof: `run-blendrest.sh` 35 checks with the old rules as control (animations off, a film that waits for data, double
speed, the edges of the transition). Emulator `stu8_blend_pause` (the phone's animations off) and `stu8_blend_pause_anim` (animations on) on the new build, run 49648485350: 14 of 14 each. Paused inside an 8 s shader transition the picture stood part-way (0.38 and 0.42 of the way) and was the same ten seconds later, the clock stood still on the moment the picture showed, and play went on from there; the same inside an ordinary dissolve, where the clock text now stays with the playhead (it ran 6 s ahead). On the app from before, run 49648548681: with animations off the transition was never drawn and the film jumped its whole length ahead (8 passed, 6 failed); with animations on the picture was part-way at the pause (0.59) and had run on to the next clip two seconds later (7 passed, 7 failed).
Cloud: the Studio suites passed at `0fd96049c` (run 49655558660, 380 passed, 0 failed). **Not seen on a phone.**

Found by the same check and booked as new rows, not fixed here:
- **STU-8y** a plain dissolve is drawn too dark while it plays (`renderTransitionPreview`, the cross-dissolve branch:
  the outgoing clip is faded out AND the incoming frame is faded in over it). Paused it is right.
- **STU-8z** at a pause inside a shader transition the preview can be blank for a moment (one of two pictures taken at
  the pause itself was all blank), and on Android before 12 the window has a hole around the picture while a shader
  transition shows (the transition's drawing surface cuts its window hole as large as the whole preview: the backdrop
  is gone and a picture of the screen is see-through there), on the app from before too.

Still open in B-1: a project turning gapless while it plays (the engine switch) and the buffering blip that parks
every sound lane.

## 11. Built on 12-15 (sixth landing): exact scrubbing, the playing dissolve, the window, pictures in blends

**B-2, a scrubbing finger is shown the exact frame (STU-8c)** `855ae5fb7`, `c77b5bdd1`. Owner's item 22 ("preview not
exact on scrub; single frames cannot be found"), the scrubbing half.

| Where | Before | Now |
|---|---|---|
| A finger dragging the timeline slowly, or on a timeline zoomed in to aim at a frame | The player only ever jumped to keyframes, about a second apart | Exact frames, one seek at a time so the picture is never starved (`player/ScrubSeek`); a fast finger still gets the quick keyframe seeks |
| A finger that rests | The exact frame came only on lifting, and only if a flag had survived the drag | The exact frame while it rests; the drag's last position is always exact, by the drag's own moves |
| A finger that pauses on the film before it drags (how a finger aims) | Scrubbed nothing: the timeline's gesture detector stopped reporting moves after 0.4 s without movement | Scrubs; the holds that mean something (reorder, the film row's menu, the sound shelf) keep their own timers |

Proof: `run-scrubseek.sh` 37 checks with the old rule as control. Emulator `stu8_scrub_frame` reads the film's own
frame number: 9 of 9 on the new build (run 49656478577), 5 of 9 on the app from before (run 49654096637).

**STU-8y, a playing dissolve as bright as the export** `9c3bbbef1`. The outgoing clip was faded out AND the incoming one
faded in over it, so part-way the picture was darker than the export's mix (green + blue 240 (1 - p + p^2) at p of the
way). Now the incoming frame goes over the outgoing clip at the blend's strength, on the canvas's own shape. Emulator
(run 49668759668): 241 of 240 playing; the app from before (run 49668843407): 183 and 184. Note 9: 248.

**STU-8z, the window around a shader transition** `9c3bbbef1`, `1ccec131e`. Before Android 12 the transition's drawing
surface cut its window hole as large as the whole preview: the backdrop was gone around the picture. The view keeps
the hole to its own rectangle, and the surface stays up through a pause inside the transition (it was taken down and
put up again: a blank moment). Emulator: solid (255) beside the playing transition, a hole (0) on the app from before.
Note 9: solid throughout, the surface up once. The blank moment, with the check's pictures taken on the emulator so
the pause lands inside the transition: on the new build the picture at the moment of the pause is part-way and the
surface went up once (run 49674520827); on the app from before it is blank or the outgoing clip alone, the window a
hole, and the surface went up twice (runs 49674605316, 49676545935).

**STU-5q, pictures blend while they play** `5ec158827`, `d6d6074a5`. A picture clip plays on a timer of its own, and
that timer had no blend step: playing through a transition between two pictures showed no transition, the next
picture started at its first moment (the playhead stepped back by the transition's length) and the film ran that
much longer than the export. The timer now plays through the blend (`player/PictureBlend`), the next picture goes on
from the moment the blend showed, and a pause inside it rests the way a film's does (section 10).

| Where | Before | Now |
|---|---|---|
| Playing through a shader transition or a dissolve between two pictures | The outgoing picture alone, then a jump to the next | The transition, at the film's clock |
| The playhead and the film's length | Stepped back by each transition's length; the film ran 16 s long in the check | Never steps back; the film is its length |
| A pause inside such a transition | The outgoing picture alone | Rests part-way; play goes on from there |

Proof: `run-pictureblend.sh` 30 checks with the old timer as control. Emulator `stu5q_picture_blend`: 16 of 16 on the
new build (run 49669827308), 4 of 16 on the app from before (run 49668932861). Cloud: the Studio suites passed at `faa1f59a4` (run 49673737610, 382 passed, 0 failed).
**Not seen on a phone** (scrubbing, pictures); the dissolve and the window are on the Note 9.

Still open in B-1: a project turning gapless while it plays (the engine switch) and the buffering blip that parks
every sound lane (built on the work branch, not landed). In B-2: pauses that are not the button, frame snapping and
frame-step buttons.

**Found 12-15: four pieces of the 12-13 cloud session that never landed** (in no doc until now). The session's other
seven branches are in `joy-creator`, and section 1's evidence column cites them (`9409e5aa0`, `397360013`,
`7fe489a95`, `d385fa768`, the sound meters and tapes): built on, not redone. To recover, not rebuild:
- `581ef2819` (`claude/vislab-stacking-20261213`): VisLab visualisers in front of or behind other layers, with
  tests. Applies cleanly. Item 12, STU-8n.
- `8aa972aaf` (`claude/mask-blend-order-20261213`): masked and blended picture-in-pictures in true layer order, and
  the picture-in-picture coming back when the GL preview lets go while paused, with tests. Applies cleanly.
- `ccbe43951` (`claude/audio-clip-speed-wip-20261213`): a sound clip's own speed, marked unfinished. No longer
  applies (the editor moved). Item 23, STU-8p.
- `a345aca99` (`claude/text-edit-20261213`): an emulator check that a title box takes a caret and the keyboard.

Found by the transition check and booked as a new row, not fixed here: **STU-8aa** a shader transition starts drawing
late. Until its second player has decoded a frame the preview shows the outgoing clip alone, then jumps to where the
film is (on the emulator it was first drawn 1.6 s into an 8 s transition); the export blends from the first moment.

## 12. Built on 12-15 (seventh landing): the cloud session's two recovered fixes

Recovered from the 12-13 cloud session (section 11), not rebuilt: cherry-picked, rebased, tested again.

**STU-8n, a VisLab visualiser is an ordinary lane** `b6f5f1731` (from `581ef2819`). Owner's item 12.

| Where | Before | Now |
|---|---|---|
| Move up / Move down on a visualiser's row | "Already at the top", nothing moved: the move searched only the lanes | The row moves like any lane, one undo step |
| The draw list both the preview and the export walk | Every visualiser at the very bottom, whatever its row said | Its row's place: in front of or behind anything |
| Saving the project | A visualiser row's place was never saved | Saved and read back; a row never moved keeps the old place at the bottom, so old projects look the same |

**Masked and blended picture-in-pictures in true layer order** `917268dd9` (from `8aa972aaf`). A PiP with a mask or a
blend mode fell back to the old order (the "drawn in the old order" line showed for it); both previews already draw
them, so they now take their place in the stack. When the GL preview lets go while paused, the PiP and the film come
back with their frame (they stayed empty until play). Key, matte, PiP effects, loops and cuts still fall back.

Proof: `run-lane.sh` (`LanePlanTest` with `--viz-always-bottom` as control, `LaneOrderPinsTest` save and load,
`LaneRouteTest` with `--refuse-masked-pips` as control). Emulator `MotionOrderParityTest` 19 of 20 (run 49690169079): the new
case moves a visualiser above the Invert layer and asks that the export differ from the row at the bottom and that
the paused preview match the export; the masked and blended PiPs match too. On `joy-creator` with only the new case
17 of 19 (run 49690246844). Cloud: the Studio suites passed at `5df664c2a` (run 49692355224, 382 passed, 0 failed). **Not seen on a phone.**

Found while proving it and booked, not fixed here: **STU-8ab** a still loop's paused hold. The one case failing in both
runs is older than this work (on the 12-11 hand-over's flaky list): paused inside the hold of a clip that freezes on
its last frame, the preview shows the clip's first frame while the export holds the last, and the export's held frame
is lighter than the clip. The preview is routed to the player and is never redrawn after the seek to the clip's end.

**Item 7, the sound clip skipping at 1.5x, measured.** On the Note 9 (queue 1069) a 1080p 60 film under a steady tone
on a sound lane, at 1.5x and at 1x: the playhead ran through, the lane was calibrated once and only trimmed (errors
within 8 ms), no re-park, no stall. The skipping the owner heard was the playhead flapping between clips on a sped-up
film, fixed by the 12-13 cloud session's `7fe489a95`. The buffering blip is not a fault either: the emulator made
real stalls (`stu8_sound_stall`, three clips at 1.5x): today's app re-seeks the lanes and measures them afresh, no
re-park (run 49675701105); a version that held them instead re-parked one 0.9 s later (run 49684226204), and was
reverted. What is left of item 7 is the other half of the owner's words, the sound sounding faster and getting
shorter: STU-8p, a sound clip's own speed.

Checks landed with this: `stu8_sound_stall` (re-parks around stalls), `stu8_blend_pause` (pictures taken on the
device, the playing blend judged after the resume), the Note 9 entries `stu8-sound-lane-note9.ps1` and the finger
command probe, and `tools/cloud-build.ps1 motion-emu` and `logs`.
## 13. Built on 12-15 (eighth landing): a sound clip's own speed

**STU-8p** (owner's items 7 and 23: "the audio clip would not sound faster and appear same length"). Recovered from
the 12-13 cloud session's unfinished `ccbe43951` (the model's speed and clocks), then finished.

| Where | Before | Now |
|---|---|---|
| Speed tool, a sound clip selected | changed the film clip under it | changes the sound clip; its length follows (span / speed); slowing stops where the next clip on its lane starts, with a toast; one undo step; no pitch switch (a sound clip keeps its pitch) |
| Preview | the lane played at 1x | the lane player plays at the clip's speed times the drift trim; its fades and volume curve stay on the timeline clock |
| Export | lane pieces at 1x | each piece is cut from the source at the clip's speed and stretched to its timeline span |
| Cut, trim, undo | the shared window rule was handed 1x | handed the clip's speed (`ItemOpsBind.of`) |
| Ducking, voice-follow, captions, word seek, beats, cut marks, waveform, visualiser source, AI tools, Joybot | read the clip at 1x | read it at its speed; clap-align asks for equal speeds |

Tests: `SoundSpeedTest` 20 of 20 (fails 5 with the old 1x cut rule); Studio suites 382 of 383 at 4a583c6ad (run in bqhlxzbv7's log; the one, pipfade, was a source-text check of the moved fade clock, fixed and passing); emulator SoundSpeedExportTest passed (run 49700405085: clicks at 1.5x 2039/3039 ms, at 1x 3039/4539 ms, the same 39 ms encoder lead-in). Left alone (other
wings): Avatar `ActingRun`, VisLab `StudioEars` still read a sound clip at 1x. Found, not fixed: the cloud emulator's
x86 build has no FFmpeg and a ping-pong reverse bake crashes the app there (`ReversedSegmentCache.bakeSync` catches
Exception, not Error); phones have FFmpeg.
## 14. Built on 12-15 (ninth landing): frames by deep zoom

**STU-8c, the last part** (owner's item 22). The owner, 12-15: no frame-step buttons, the portrait screen is crowded;
"would be just as useful if zoom could zoom into the timeline so that you could see individual frames and that they
would be frame accurate at that zoom". The film strip already reads as frames; now it is honest.

| Where | Before | Now |
|---|---|---|
| Zoom | stopped at 8 (400 dp a second: a 60 fps frame 6.7 dp) | goes to 60 (3000 dp a second: a 60 fps frame 50 dp, a 30 fps frame 100 dp) |
| Film strip, zoomed in | the same few pictures repeated | a line at each of the film's real frames (read from the file, not a guessed rate); once a frame is 24 dp wide, each frame's own picture |
| Scrubbing there | the playhead stopped anywhere | it lands on the start of the frame on screen, through the editor's own seek sum; a slow drag walks frame by frame |

Frame times come from the file's index, read once in the background (`FrameTimes`); phone films change rate as they
record. Pictures are taken at each frame's exact time (`FrameThumbs`, the strip's own exact sweep) only in files that
can be jumped into, so a long fragmented recording is never decoded from its start for them; the lines still show
there. Looped clips and pictures keep the old strip. Tests: `run-framegrid.sh` 17 (fails 2 with the old zoom ceiling); Studio suites 384 passed, 0 failed at c55ef1747; emulator `StudioFrameZoomTest` OK (motion-emu framezoom, e4552e258): a slow drag zoomed all the way in stopped at 600, 634, 667, 700 ms, each a real frame start read from the file, and the paused preview was the export's frame (0.0% apart; the frame before differs 2.9%).

## 15. Built on 12-16 (tenth landing): one edit bracket

**STU-8h (C-3).** Every edit that changes a clip's length now goes through one bracket. The bracket notes the
timing before the edit and checks it after: every clip still has a length, every anchored text sits at its
clip's start plus its offset, and every other layer has moved exactly as the ripple rule says (with ripple off,
it hasn't moved at all). A broken rule is logged as an `EDITBRACKET[where] ... problems=N` line. For an edit
with no undo step of its own, the undo step is worked out from the difference: one press, one step.

What the review's "six edits" turned out to be, read against the code:

| Edit | Before | Now |
|---|---|---|
| Replace a clip's file (`applyRelink`) | the clip's length changed and every layer after it stayed put, off its footage | bracketed: the layers move with their footage; undo and redo put them back exactly |
| Re-render a slide (`applySlideCodeEdit`) | the same | bracketed the same way |
| Strike words, Clean, edit a word | **not a desync.** Since STU-B3 (owner, 11-15) a removed span is a jump: clip starts never change, and playback and export jump the cut together | bracketed anyway (`wordCut`), so the check covers them |
| Tap a silence to cut or keep it | not a desync, for the same reason | bracketed, and its undo is now worked out from the difference (`SilenceTap`, `timingEdit`) |
| Remove detected silences | already bracketed | unchanged; now checked |
| Insert (black, colour, still) | already bracketed (d385fa768) | unchanged; now checked, and it offers the one-tap ripple line like every other length change |

A lint (`bracket_lint.py`) refuses any new editor method that adds or removes clips outside the bracket. Eight
existing callers are allowed with a reason (project start, building linked pairs, a gap delete that keeps
lengths); on the editor from before this change it refuses exactly `applyRelink` and `applySlideCodeEdit`.

Built on `EditBracket` (timing snapshot, check, derived undo step), `SilenceTap`, and the existing
`Timeline.beginStructural` / `applyAnchorShift` / `RiderPositions`.

Tests: `run-editbracket.sh` 5040 passed (real `Timeline`, `UndoManager`, `RiderPositions`; 3,000 random presses
in ripple and gap). Four planted faults each turn it red: a check blind to the ripple rule (926 fail), a derived
undo that puts back the after state (2), a Timeline that skips the ripple (466), a check that ignores anchors (2).
`run-bracket-lint.sh` passes (with its own self-test). Studio suites 385 passed, 0 failed at d839ce78f
(run 49737085397). Emulator `StudioEditBracketTest` (motion-emu editbracket): `StudioEditBracketTest` (motion-emu editbracket) OK 3 of 3 at 128e98205 (run 49748259621): replacing the first clip's file with a 1.5 s one moved the three layers over the second clip from 4000/3500/4500 to 2600/2100/3100 ms, Undo put them back exactly and Redo moved them again; insert + Undo and the silence tap and silence removal + Undo kept them on their footage; all 11 `EDITBRACKET` lines problems=0. Against the app from before (3b0082772, run 49748259440) the relink check fails with the layers left at 4000/3500/4500; insert and silence pass there too (they were already right).

Not covered: a slide re-render on the emulator (the ffmpeg renderer dies under ARM translation; JVM only). Note 9 (queue 1090, 12-16 01:51): Add a black clip moved the text 8000 -> 13000 ms with its clip (read from the saved project), one Undo put it back at 8000 exactly, both EDITBRACKET lines problems=0, no crash; its screenshots do not frame the text lane (only the overview bar's mark), so the owner's eye is still owed. Follow-up: a near-contiguous heal (`healAtPlayhead`) changes length
by up to `HEAL_NEAR_MS` outside the bracket.

## 16. Built on 12-16 (eleventh landing): VisLab looks repeatable

**STU-8m (D-5).** The owner's report: Lyric Flight looked great while scrubbing, thin while playing, and was
missing from the exported film. Three causes, read against the code:

| Cause | Before | Now |
|---|---|---|
| Looks stepped per drawn frame | particles moved up to 6 steps a frame and the echo trail faded and stamped once per drawn frame, so a paused preview that redrew piled the trail up brighter and brighter (the "great while scrubbing"), playing at 15 fps laid half the trail of 60 fps, and a fresh export renderer showed 1 tick of stars | everything that remembers (particles, slime, reaction-diffusion, the echo) steps on one absolute 60 Hz grid of the look's clock (`TickPlan`): a frame runs every tick since the last, so a slow device shows what 60 fps would; a frame on the same tick runs none; the trail is laid from its own last ticks (older has faded under 2%), so no frame costs more than 20 trail passes |
| No pre-roll | the first frame after a seek or an export's start was an empty sky | a jump (first frame, step back) forgets and pre-rolls each layer only as far as it needs: particles their life (capped at 6 s), slime and RD 0.2 s, the echo until 2% is left (capped at 20 ticks). A gap forward no longer than the pre-roll catches up (costs no more); a longer one is a jump. A long pre-roll hands its work to the GPU every 30 ticks (one queue of 290 ticks was the emulator's last act before it died) |
| Export skipped the visualiser | export drew a visualiser only on pieces of the clip whose id was its sound source, so one that hears a sound clip, or covers a second clip, was never drawn | `VisualizerSpan` covers the visualiser's whole time range on every piece; one export cannot draw goes in the export notes (LEFT_OUT), never silently |

Also: the export's GPU route deletes its fences only on a thread with a GL context (`LookTextures.deleteSync`);
the renderer logs jumps and slow seconds (`VisTick`). 31 of the 44 built-in looks are simulated and all go
through the grid.

**STU-8o (D-7).** `MotionOrderParityTest` gained four cases: Lyric Flight after a seek, Lyric Flight after play
(both on a black 16:9 picture with a steady tone, the lyric transcript on the sound clip), a visualiser over two
clips, and one under a PiP. A TextLab title case is not added.

Tests:
- JVM `run-tickplan.sh` ALL PASS: scrub back and rest, play at 60 and 30 fps, a film export and a one-frame
  export give the same sky and trail at 2.5 s; the rule from before fails the same checks; two look frames a
  second, then pausing, gives the same sky and trail too (it failed first under a "last 20 ticks" shortcut tried
  on the way: trail 1.187 against 3.846). Studio suites 387 passed, 0 failed (the cloud test run at 0549e63c6;
  its only red suite is `joybot-language`, three JoyBrush help topics untranslated, from 07aa4fd04, not this).
- Fail first, motion-emu vislook on the app from before (run 49737796706): 3 of 4 fail (export 0.0% where the
  preview shows 2.6% and 4.65%; the second clip 0.0%); under a PiP passed.
- On the fix: seek, two clips and under a PiP pass (runs 49740684331 and 49763370262: export 3.42% vs preview
  4.9%; two clips 33.25%; under a PiP 30.81%). Play passed at f69718be7 (export 13.62%, paused preview 11.63%) and
  failed at 0549e63c6 (paused preview 0.0% against 3.36%), which found the "last 20 ticks" shortcut, replaced by
  catching up (f1b42898d). At f1b42898d the emulator died in the first case (STU-8ac), so the play case has not
  passed on the emulator at the final code; the Note 9 below covers it.
- Film export, `stu8_vislook_export` emulator: on the app from before 0.00% in every frame (run 49735337114);
  on the fix all five checks pass (run 49766752855 at f1b42898d: first frame 22.00% lit against 20.52% at 1 s;
  second clip 20.36% and 20.55%).
- Note 9, queue 1081, 1095 and 1097 (12 s film over two clips, the song from 2 s in): no crash, the look drew,
  every exported frame lit (1097 at f1b42898d: 20.7, 21.3, 21.1, 21.6, 21.8% at 0.05, 1, 5.9, 6.5, 11.8 s); a
  resting preview stays the same (seek_rest and seek_rest_2 pixel-identical). Playing is as full as resting:
  10.0 to 11.1% of the picture lit while playing against 10.2 to 11.7% at rest (1095, before catching up: about
  80%). About 14 look frames a second while playing, 22 to 30 ms of stepping each; the export took 27 s.

Not covered: the owner's look on his phone. The emulator's GL dies in some full `vislook` runs on the fix,
always in a one-frame export right after the first GPU frame (STU-8ac; never on the Note 9). The TextLab title
parity case. A chunked export's part boundary pre-rolls again. The web pilot's `vislab-engine.js` keeps the old
stepping.

Landed as `8ebe34982` (the parity cases) to `a91216032`; the test runs above name the branch builds they ran
(`claude/vislab-repeatable-70d7fb`, `claude/vislab-repeatable-rebased-1216`).

## 17. Built on 12-16 (twelfth landing): export-side rows

**STU-8k (D-3), the chunked route.** A timeline of 12 minutes or more exports in parts (`finishChunked`). It
pruned its render cache before handing the film to the finishing thread, so "done" waited on the clean-up. Now
the prune runs after `listener.onExportCompleted` on the finishing thread (`finalizeExportAsync(..., afterDone)`),
and it deletes only files no newer than the moment the export finished (`CachePrune`), so a next export started
from the done screen keeps what it has written since. A failed clean-up is logged, never reported as a failed
export.

**STU-8l (D-4), first showing.** The stand-in from 12-15 covered a resize; a title shown for the first time had no
look picture yet and drew its plain words for a frame or more. Now it draws nothing until its first look picture
arrives, then that picture at its own size (`LookStandIn.DRAW_FIRST`); if none comes in 1.5 s it falls back to the
plain words so a title can never go missing. A recycled picture draws nothing for that frame.

**STU-8n (D-6), phone proof.** A Note 9 entry (`stu8n-viz-lane-note9.ps1`) builds two projects with a black film, a
green picture-in-picture and a hypno visualiser inside the PiP's box: A with the visualiser's row moved above the
PiP, B with no row order saved (an old project).

Tests:
- JVM `run-finishsteps.sh` 13 passed (the two order checks failed first on the old `finishChunked`; three
  `CachePrune` checks on temp files). `run-lookstandin.sh` 13 passed (the new cases failed first: they did not
  compile against the old class).
- Studio suites on `claude/studio-export-rows-1216` (run 49771077148): studio 388 passed, 0 failed; the only red
  suite is `joybot-language` (untranslated JoyBrush help topics, not this work).
- Note 9 queue 1104 (`stu8k-chunked-done-note9.ps1`, APK e60123034): a 750 s film took the chunked route; the
  log's "Export completed" came at 05:44:53.778 and "RENDER_CACHE kept" at 05:44:53.903; the film is 750 s.
- Note 9 queue 1106 (`stu8n-viz-lane-note9.ps1`, same APK): both exports through the lane compositor. Exported
  green share A 10.85% against B 12.25% (B's picture-in-picture plain green, the visualiser hidden under it);
  preview A 4.77% against B 5.2% of the screenshot, and the pictures show the look over the green in A and none in
  B. Runs 1101, 1103 and 1105 failed in the entry itself (a PowerShell name clash, a dump failure that stopped the
  case, and the debug export door not asking for the project's layer order, so both exports took the old route).

Not covered: a look at the named finishing steps on screen; the first-time title on a phone (a one-frame flash
cannot be screenshot-tested; the decision is JVM-tested). The owner's look at all three.

Built as `10ad7d3f3` (STU-8k), `e60123034` (STU-8l) and the Note 9 entries on `claude/studio-export-rows-1216`.
