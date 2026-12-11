# STU-4: Studio sweep leftovers

**Milestone:** M1  ·  **State:** 🟡 11-10: the 10-28 red items fixed and built, partly phone-checked (see "Fixed 11-10"); was 🔨 re-checked 10-28 (code scout + Note 9 agent pass 4): most items already fixed; three new bugs found  ·  **Owner:** lead  ·  **Checked:** 2026-12-07

## 12-08: transcript search squeezed sideways: fixed and LANDED 12-08 (Note 9 passed)
Emulator run 48121123442 (`transcript_side.sh`, phone sideways, keyboard closed): `transcript_panel` measures 85 x 219 dp,
exactly `player_container` (px 1958,184-2125,616). Cause: the panel is a child of `player_container` (layout
`activity_faditor_editor.xml` ~727, `match_parent` height, width set in `showTranscriptPanel` to 60% of the screen),
so it is clipped to the preview box, and the sideways layout makes that box a narrow strip at the right edge.
Next: let the panel take the editor's own width/height sideways (or clip it to the window, not the preview), keep
the upright drawer unchanged; the script's upright half failed to find `tool_transcript` (tool bar swipe), fix that
too. Then studio suite, re-run `transcript_side`, Note 9 pass before landing.
**Fixed (d00451801):** sideways the preview pops out into its floating window (`PreviewPipController`, slot under
110 dp) and took the drawer with it. `transcript/TranscriptPanelHome` lifts the drawer into the root frame while the
preview is popped out (full height on the right, the user's width kept, above the floating window: 12 dp vs 8 dp) and
puts it back in its own place among the overlays when inline; the editor places it on open, after close and on every
pop-out or return. `run-transcripthome` failed 7/7 first; cloud studio 182/182. Emulator run 48162118450
(`transcript_side`): sideways 212 x 549 dp, search box 106 dp; upright unchanged 260 x 553 dp; turned while open
212 x 549 dp. The floating preview shows through the drawer (drawers are see-through by design).
**Note 9 12-08 (landed):** rotation is never changed, so `wm size 2220x1080` and back to the phone's own 1080x2220. "Restore video test"
(many tracks, so the preview pops out): transcript opened upright, then the screen went wide with it open: the drawer stands on the
right at 512 x 1050 px (about 195 x 400 dp, was 85 x 219 dp), words readable; search typed "cat" found 1/4 with all four highlighted,
arrows and close in reach. Found in passing (not this fix): in the wide shape with that many tracks the timeline fills the window and
the tool row is pushed off the bottom; and an installed app switcher asks for its overlay permission after each size change (left for
the owner).

## 12-07/08 night: second Note 9 pass (scrub landed, text effect fixed, 12-04 checks)
Build: local `assembleDefaultDebug` of this branch, installed on the Note 9. Every row was checked on the phone.

| Item | Result | How proven |
|---|---|---|
| Sound-only scrub moves the clock and the sound | ✅ fixed, landed bac3a862b | `run-soundscrub` failed first; cloud studio 180/180; Note 9: scrub to 2.708 s shows 00:02, Play runs from there to the end and stops (AudioTrack frame count), scrub while playing stops playback |
| 11-28 text effect in the preview (STU-C6) | 🔴 was not working on the phone → ✅ fixed (1bd55aba5 + f61d78f3d) | "Untitled 8" (white text, Exposure -3): before, the preview showed the words white (brightest grey 255) paused, playing and on open, while the export is 32. Cause: nothing called `textFxPipFor`; the live composite switched on only for clip and sprite effects, and its plan asked only `wantsGlExport` items (image-only by design). Then the text drawer's slider did not re-run the composite while paused. Fix: `TextOverlayItem.wantsGlPreviewTextFx` turns the composite on and lets the text into the plan; the text FX tab calls `requestGlPreviewResync`. `run-textfxroute` failed 3/4, then the resync rule 1/5, before. Note 9 after: opens at 32 (= export); paused slider to 0 or +3 gives 255, back to -3 gives 32 at once; cloud studio 181/181 |
| Envelope Clear (12-04) | ✅ | "Restore video test" audio drawer: Clear → row "Flat gain", log `Recorded: Clear envelope`; Undo → "10 pts"; Redo → "Flat gain"; envelope restored after |
| Fine-gesture fade undo (12-04) | ✅ | one drag of the audio In slider = one `Recorded: Fade in`; Undo reverts it |
| Caption eye is one undo step (12-04) | ✅ | one tap = one `Recorded: Show or hide caption track`; the eye icon flips; Undo flips it back |
| Two-line caption motion (12-04: summary no longer cut off) | ✅ | text drawer motion row reads in full: "Type · 25% in / 0% out of this box" (fits on one line in the scrolling row); the motion change was undone |
| Corner pin | ⬜ not proven | dragging a corner square of the Starguy sprite scaled the whole box (stayed rectangular) and recorded "Distort sprite"; the Free-corner mode was not found in the time. Undone. Needs the corner set to Free first |
| Transition types, hearing ducking | ⬜ not run this pass | |

**Resume (12-08 afternoon):** the Note 9 was unreachable all session (no USB device on adb; its Wi-Fi address
times out), so corner pin, ducking, transition types and the STU-5 phone checks were not run. Found for corner pin:
long-press a corner square to open the ring, then the right-hand card (Free) makes that corner move alone (the plain
drag only scales). The overlap switch (STU-5 choice A) is built and green on cloud + emulator on
`claude/stu5-overlap-flip-20261208`, waiting for its Note 9 pass (STU-5 card). `joy-creator` unchanged by this pass.

**Resume (12-08 00:20):** `joy-creator` = `claude/stu4-fixes-20261207` = 0da42f09e, pushed and checked; phone lock released; nothing dirty. Next, all agent-provable, phone pass before landing:
1. Corner pin (STU-1): find how a sprite corner is set to Free (the corner square drag only scales; read `SpriteGlPose` / the flipped-handles code), then compare preview against a one-frame export on a rotated, off-centre sprite with and without an effect.
2. Hear ducking: audio-only export of "Restore video test" with and without its 17-key envelope; the ratio of their levels over time is the envelope, so dips should sit under the voice.
3. Transition types: two different clips (Browse Device, a video, Duplicate, Transitions); each type drawn in the preview, a frame at the blend in export.
4. STU-5 phone checks (PreviewClock 2x clip plus transition, 0.5x clip, loop then caption, picture-only project, ripple line, D10 gapless seek).
Agent test projects used: "Untitled 8" (left at Exposure -3, as found), "Restore video test" (envelope restored, every change undone).

## 12-07 night: Note 9 pass of the 12-07 fixes (phone pass now comes before landing)
A local debug build of 421a9d35d (`./gradlew --offline assembleDefaultDebug` in the worktree) went onto the Note 9 at 22:42. Agent test projects only ("Untitled audio 10", "Untitled 14", "QA 1028 audio").

| Check | Result | Proof |
|---|---|---|
| Sound-only clip draws | ✅ proven | blank audio project, add a 15 s sound: clip and waveform drawn at once; still drawn after Close & Save and reopen |
| F1 tap on a cut handle | ✅ proven | "Untitled 14": split at 5.288 s (pieces 5.2 s / 0.7 s), select the left piece, playhead on the cut, tap its right handle: clock stays 00:05, pill 00:05.180, preview unchanged, undo count stays 6 |
| Single frame from the busy project | ✅ proven | frame at 10 s (past the first item): 640x360 (was 96x96 before 7151ff74f), "Untitled 14 16.png". Frame at 1 s (picture, puppet, sprite, mesh, sound): 640x360, full width, no black sides, "Untitled 14 17.png" |
| Share-in progress line | ✅ proven | 3.1 GB file shared in: "This is a large file" choice, then "Saving... 213 MB of 3.1 GB" counting up to 1.5 GB in 4 s of screenshots, then "Saved in your Joy Creator folder". Test file deleted after |
| No-film 9:16 preview | ✅ proven | "QA 1028 audio" (black spacer + sound): preview frame 500x883 px (0.566 = 9:16); single frame from it 1080x1920 (0.5625): preview and file agree |

Found on the phone:
- 🟡 **sound-only ruler off at rest**: the ruler's 0 s sat at the left edge while the playhead in the middle read 00:00.000 (ruler under it said about 5 s); right after a scrub. Cause: `centerPlayhead()` never ran with no spine clip (`onSizeChanged` checked `!segments.isEmpty()`, `setAudioClips` did not centre). Fixed with `run-soundcenter` (failed first); Note 9 23:09 with the fix build: "Untitled audio 10" opens with 0 s under the playhead (2 s mark 187 px right of it, as in a picture project).
- ✅ **sound-only scrub fixed and Note 9 proven (bac3a862b, landed)**: dragging the timeline moved the ruler and pill but not the clock or the sound (`updatePlayheadFromX` told the editor only with a spine clip). Now `onSoundOnlyPlayheadScrubbed(ms)` stops sound-only playback, moves the clock and seeks the sound players. `run-soundscrub` failed first; cloud studio suite 180/180. Note 9: scrub to 2.708 s shows 00:02; Play then runs from there (AudioTrack 537034 frames, about 12.2 s, to the 15 s end) and stops; scrubbing while playing stops playback and the clock follows.

## 12-07 STU-4 fixes session (branch `claude/stu4-fixes-20261207`, landed on `joy-creator`): resume here
| Bug | Fixed? | How proven |
|---|---|---|
| Sound-only project: the clip is not drawn until a picture is added (also F3: an added sound drawn as an empty row) | ✅ fixed (945eca2d2): every add-sound path rebuilds the sound rows (`showAddedAudio`) | `run-audiorows` failed on 5 paths before; cloud emulator run 47974706959: the sound clip and waveform drawn at once in a blank audio project (pre-fix run 47966084024: empty row). Note 9 repro of the empty row before the fix; Note 9 check with the fix owed (APK download too slow on 12-07) |
| A single frame saved past the first item came out 96x96 (found 12-07) | ✅ fixed (7151ff74f): the lead filler carries a canvas-size Presentation | `run-leadfiller` failed before; Note 9 before: 96x96 at T=10 s. After: device check owed (emulator export step did not run) |
| F1 tap on a cut's trim handle: clock double, preview to frame 0 | ✅ fixed (274c9b45a): a tap returns before rebuilding the player; the clock counts from the clip under the playhead | `run-trimtap` failed before; cloud emulator run 47976777909: split at 2.564, tap the left piece's right handle: clock stays 00:02, undo count unchanged |
| Black sides on a one-frame export (12-05) | ❓ not reproduced on today's build | Note 9, "Untitled 14" (agent test project), each 12-05 ingredient added and a frame saved at 1 s, 640x360, full width every time: Hip + Head + lone Dangle pins, a keyed mesh warp on the picture (export route `Presentation, SpriteBlendGlEffect, ImageBlendGlEffect`), a flipped corner-pinned sprite, the 7:33 sound, the black clip. The 12-05 frames show the figure tipped the way the lone-Dangle bake did, fixed 12-06 (5a99af60e); that may be the cause, not proven. Not tried: follow-voice keys made through the Puppet drawer, Invert. Edit the internal copy (`files/faditor/projects/<id>/project.json` via run-as), the folder file is overwritten |
| Lobby resize crash | ✅ emulator 47974706959: four window sizes, no crash, app still running | |
| FILE-1 big share-in progress line | ❓ not caught: the emulator copies 1+ GB in under a second; needs a Note 9 look with a big file | |
| No-film 9:16 preview | ⬜ emulator seed step failed; 12-06 Note 9 already saw the tall frame | |
| Envelope Clear, two-line caption motion, sideways Lanes pills | ⬜ not run (phone time went to black sides; Lanes needs rotation, owner only) | |

Tests: cloud `studio` suite 178 passed, 0 failed @ 5a9fdcaef. Emulator scripts: `stu4_fixes` (F1 + single frame), `studio_bugs` (now answers the waveform question and uses a bigger share file). Phone lock released.

## 12-06 evening: Note 9 check (owed-checks session)

- 🟡 `claude/studio-fixes-20261206` landed on `joy-creator` (all cloud suites green). Note 9: a sound-only project now draws its ruler and playhead, but **the sound clip itself is still not drawn** (no waveform, nothing to tap) until a picture is added; then it shows. The no-film preview is the tall 9:16 frame. Not tried on the phone: lobby resize (needs a window resize) and the big share-in progress line.

## Why it matters
Small rough edges the device sweeps found. Each one is the kind of thing that makes an app feel unfinished.

## Done when
- [ ] Each item re-checked on the phone: fixed already (write the commit) or fixed now, or written up as a
      defect in STATE §9.

## Re-check 10-28 (screens in `C:/Temp/qa-sweep-20261028/`)
- ✅ Caption/text motion: Type → Fade → back changes the label, the tile and the preview (not stuck). The label is cut off ("Type · 25% in / 0% out …").
- ✅ Hide eye hides the text; the Outline swatch opens the picker and the outline shows (tested on a Text overlay; a caption not tried).
- ✅ Invert on a picture shows in the preview (it acts as an adjustment layer: everything beneath inverts).
- ✅ `OverlayNavUtil` child-overlay close (7ffd27e4b, 10-16).
- ✅ Sprite bend net sits on the sprite.
- ✅ Colour picker hex is one line (d1655f38a); "#FF000B" touched the column edge: 11-15 (d1e53617b, STU-D6) it keeps 5dp of air and steps down a size instead. Not yet device-seen.
- ❓ Not reachable by the agent: puppet RECORDING tab (no Puppet tab found from Studio drawers), sprite Lanes tab, audio envelope (see the audio bug).
- ✅ Add → Audio with a real song (`vislab_demo.m4a`) works (the WAV failure was that test file). **Found on the way and fixed 10-28:** Fix audio never baked on a phone (file name from the raw URI, then no output format); now passes.
- ✅ Undo of a sprite Bend leaves it crisp again (fabedb713, agent-checked 10-28).
- ✅ (fixed 11-10, below) ~~**Open:**~~ after a Fix audio cache hit the waveform keeps the unfixed look; Clean acts on the video clip because selecting an audio clip leaves the video clip selected too; the editor title's tap does not open Rename (hold does).
- ✅ (fixed 11-10, below) ~~**New:**~~ the toolbar's last button "Edit" toggles to "Done" with no visible effect; after closing a text drawer, tapping the clip or preview doesn't reopen it (hold does, since 10-28).

## 12-05 Note 9 ("Phone sweep" session): FAIL, a blank audio project shows no timeline at all (F3, worse)
Build: cloud debug APK of `c5048bb75`. **Repro:** Lobby > Project > Blank audio project > Add > Audio > pick a 15 s
WAV from Downloads.
- Length reads 00:15 and Play makes sound, but the timeline is completely blank: no ruler, no playhead, no clip
  (`tasks/screens/phone-sweep-20261205/04_FAIL_audio_only_timeline_blank_while_playing.png`).
- Dragging the pane's height, scrubbing, Close & Save and reopening from the Library: still blank.
- Adding a 5 s black clip (Add > Black clip > OK) makes the whole timeline appear, the sound's waveform included
  (`05_same_project_after_black_clip.png`).
- So on this phone a sound-only project cannot be edited without adding a picture first. Related: F3 (Fold and
  tablet, 11-15) and the 12-04 note below about a blank audio project with only a picture layer reading 00:00.

**Also 12-05, a video project:** Add > Audio (a 43 MB WAV) on a project with one video clip: the length grows to
07:33 and an audio row appears, but it is drawn empty (`18_FAIL_video_project_added_audio_lane_empty.png`, a few
seconds after adding). This is F3 on the Note 9. Later the same day, after that project had been closed and reopened,
the audio row drew with its waveform (`35_`), so on a video project it is the first drawing that is missed.

## 12-05 Note 9 ("Phone sweep" session), afternoon: puppet tab and Invert pass; 🔴 a frame export with black sides; F1 still there
Build: a debug build another session installed at 16:03 (APK sha256 starts `405a04715c8bdb4d`). Screens in
`tasks/screens/phone-sweep-20261205/`.

| Check | Result |
|---|---|
| Puppet RECORDING tab: tool column against the drawer | PASS: it stays on the right and the slider values show (`57_`) |
| Invert on a picture, preview and a one-frame export | PASS: the picture itself matches |
| One-frame export of a busy project | 🔴 **FAIL**, below (`58_`) |
| F1, tap the trim handle at a cut | 🔴 **FAIL, still there**: split the clip at about 2.6 s, tap the left piece's right handle: the clock reads 00:05, the preview jumps to the first frame, the playhead label stays at 2.584 (`65a_` before, `65_` after). A swipe recovers. Once, one try |
| Audio added to a video project | Drawn as an empty row again; drawn properly after close and reopen (same fault as above) |

**Black sides.** Project: a 6 s video, a 7:33 sound with a black clip filling the gap, a stick-figure picture with Hip,
Head and a lone Dangle pin plus follow-voice keys, and a flipped sprite with pulled corners. Export > single frame
(640x360): the blue video appears only in a middle column (about x 219 to 421) with black either side, while the preview
is blue edge to edge. The same with and without Invert.
- Narrowing, on a fresh project: video only exports full width; plus a plain picture matches the preview; plus one
  puppet pin still matches (`59_`).
- **Cause not isolated.** Not yet tried one at a time: more pins with the Dangle and follow voice, the flipped
  corner-pinned sprite, the long sound. A full video export of the failing state was not checked.
- The failing project is "Untitled 14" on the Note 9, left there for whoever fixes it (it may need Invert removed).

**Not tried:** envelope Clear / Undo / Redo (the phone dropped off Wi-Fi first), two-line caption motion, the Clean tab
line after Revert then Undo, caption-style chip undo, Lanes pills sideways (needs rotation, which agents must not change).

## HANDOFF 11-14 (Studio lane session, cleared after this): read this first
**Landed on `joy-creator`:** every STU-4 item, the Clean tab, look sliders (TX-01), double-tap closes a drawer (S12),
caption-style undo, D7 seek on a cut, relinked clip keeps fades, strings + TalkBack names (D2/D3), hover labels
(`util/HoverLabels`), `run-studio-all.sh` (H1), row open/close no undo step, Clean tab redraw after Revert+Undo.
The old branch `claude/studio-bugs-20261110-f15370` is fully superseded (its 3 commits landed as 0bdee8191,
708be234c, 1548aa873); `claude/studio-lane-20261113` and `-20261114` are landed too.

**Tests:** all 52 Studio suites pass (`bash tools/jvm-harness/run-studio-all.sh`). The 9 that had failed on clean
joy-creator (caption, fx, mesh, motionrange, preview-parity, puppet, specq, specr, spect) were fixed 11-13 evening
(1c6dc0ea2). Never wrap a lock-holding build in `timeout` (lessons 11-13).

**Device checks owed** (each with the device it must run on):
- Note 9: Clean tab status line after Revert then Undo (fix 5bd110c2e built, not seen); caption-style chip undo on a
  clip with captions; a tap exactly on a cut (D7); Text Fit (width chip to "Fit to width"); old pre-11-10 Fix audio
  file re-timed on open (needs such a project); audio-only project shows its clip and length on reopen.
- Tablet (landscape): look sliders sheet opens fully (fix built, not seen); hover labels with a stylus or mouse.
- Joybot `add_marker` then one Undo: needs the computer bridge, never tried.

**Open, not done:**
- STU-B3: owner ruled 11-15 (jump over cuts, keep them restorable, black marks); built 11-15, see "STU-B3 cut jumps" below.
- STU-B5 (diagnosed above, save side): chat's Step.before lacks marks; multi-step add_marker undo limit.
- Hover labels: controls with no spoken name at all still need one each (recount owed); dialogs not covered.
- Tablet layout (TAB-1): bottom sheets open peeking, floating pencil covers the first tool, text drawer covers the
  preview's top third. Not built; TAB-1 owns the design.
- Audit rows not started: STU-C1..C3 phone backlog, E2 (D9 rounding, D10/D11), E3/E4, F2..F8, G*.

## STU-B3 cut jumps (11-15, "Studio cuts" session, branch `claude/studio-cuts-20261115-c5a8f6`)
**The owner's ruling, 11-15:** struck words stay restorable exactly as today (tap the word to bring it back).
Playback and export **jump over** every cut span. On the timeline each jump shows as **a small black mark**
where it happens. No cutting the clip into pieces.

**Built (commits c93fd7d29, b479f6f28, 415bea929, fe0be7e58 on `joy-creator`):**
- [x] One list of jumps on the editor's clock, `model/CutJumps`: every film clip's spans (inside its main pass,
      at its speed) and every sound clip's spans, merged; never under a transition. A struck word on a sound
      clip jumps the whole program too (picture included), so nothing drifts.
- [x] `model/TimeMap` subtracts the jumps: the file is the timeline less transitions less jumps, and anything
      placed on the editor's clock lands after each jump where its picture is. The export dialog's length uses it.
- [x] Export: a clip's main body is built as its kept pieces, each starting its own clip clock where its source
      starts, so titles, stickers, captions, fades and volume curves read the editor's clock after each jump
      (`pieceCutShiftMs` rides every overlay clock beside `chunkBaseMs`). Sound lanes, picture-in-picture sound,
      the master sound (audio-only export and the long-export sound pass) and the black tail are laid as the
      same pieces. A single-frame export still shows the uncut moment it was asked for.
- [x] Preview: the playback tick jumps the film over a cut (a cut running to the clip's end now goes on to the
      next clip; it used to pause there), the audio-only and audio-tail clock jumps, and the sound lanes are
      seeked to the landing point. Seek-on-tick (50 ms), as before, so a jump may show a short hitch.
- [x] Timeline: a small black mark (stem + tab, faint zinc edge) at each jump on the film track and the sound
      rows (`timeline/CutMarkPainter`); hovering a film-track mark shows "Cut: 0.8 s skipped, tap the word to
      restore" (`hover_studio_cut_mark`).
- [x] Un-striking a word: the jump list is rebuilt every tick and at every export, so the word plays again at
      once. Undo is unchanged (the span edits were already one press, one step).
- [x] Tests: `CutJumpsTest` (run-cutjumps.sh, in run-studio-all, 1233 checks) and the whole Studio run (53/53).
- [x] Cloud build; Note 9 (agent, 11-15): a test clip of ten spoken words with the source time burned into
      the picture (`stu-b3-talk.mp4`, left in the Note 9's Downloads); Clean, then "two", "four", "nine" struck;
      exported. Expected 4078 ms (the kept pieces, 5375 ms, less the struck words, 1297 ms); the file's picture
      runs 4081 ms (one frame of rounding), its sound 4139 ms (normal AAC padding). Frames: 2.43 s of source,
      then straight to 4.10 s (the struck "two" skipped); the piece holding only "four" is gone; seven word
      bursts in the sound, the struck three absent. Preview: the playhead jumped at each cut (logged).
- [x] Found on the phone and fixed: striking a word wiped every silence gap cut on that clip
      (`syncRemovedSpansFromTranscript` rebuilt the whole list; `model/CutSpanMerge` keeps the gaps). Re-checked
      on the Note 9: gap cut, "three" struck, both cut; "three" restored, the gap stays.
- [x] Found on the phone and fixed: a clip's tick read a position a few ms past its end as inside the next,
      fully cut clip and seeked back, holding the picture ~0.7 s (fe0be7e58). Re-checked on the final build
      (63a835afb: the same code, built from the branch before it landed): the same project plays through in ~4.3 s for 4.08 s of kept
      material, no back-seeks; a clip that is entirely cut still costs a ~0.15 s pause while the player seeks past it.

**Also seen, not fixed (other jobs):** right after transcribing, the transcript panel stayed blank until the
Transcript tool was closed and opened again; Clean's second tap applies the cut at once (Clean on a film clip
makes pieces, as built), it does not reopen the dialog.

**Limits:** the hover label is on the film track's marks only (sound rows draw the mark, no hover); a jump over
a still picture is not skipped in the preview (stills play on their own clock), it is in the export; the preview
jumps on its 50 ms tick, so the first moment of a struck word can be heard before the jump; a struck word on a
voiceover lane jumps the film under it too (one rule: a jump is a jump of the whole program).

## Fixed 11-10 (Studio bugs session, commits 99f8b3ad5 + 3422a7a5a on `claude/studio-bugs-20261110-f15370`)
- ✅ **Fix audio waveform stays unfixed.** Root cause was bigger than the waveform: a Fix/Clean bake wrote only
  the clip's slice, starting at 0, while the clip kept its in-point. On any trimmed or split clip the fixed sound
  played EARLY by the in-point and ran out before the out-point (ffmpeg on the PC: a beep at 9 s landed at 2 s),
  and the waveform lookups asked for a span past the end of the file, so they fell back to the stored (unfixed)
  picture, which nothing ever re-read. Now a bake opens with in-point silence and keeps the source's clock
  (`BakedAudioCache` "Timing", key v2-aligned; all three chains checked with ffmpeg 7 on the PC), and the stored
  waveform is re-read whenever the clip changes file (`audio/SourceWaveform`), on Fix, undo and redo. Also: Fix after
  Clean keeps the true original as its revert target; the Fix dialog's progress bar now moves.
- ✅ **Clean acts on the video under an audio selection.** Clean (cut silences) read only the film's selection,
  which stays set when a layer item is picked. Now a selected audio clip is what Clean works on (same rule as Split,
  Fix audio, Beats): same dialog with a live count, the clip becomes its kept pieces, one undo (`audio/AudioSilenceCut`).
  The film no longer DRAWS as selected while a layer item holds the selection, and a tap on the film takes the
  selection back (it used to toggle the hidden film selection off).
- ✅ **Title tap does not rename.** The title was `focusableInTouchMode`: Android spends the first tap giving such a
  view focus, so only a second tap clicked. Removed (the marquee runs from `setSelected`); hover label added.
- ✅ **Toolbar "Edit" → "Done" with no visible effect.** It is backed: Edit mode lets you hold a tool and drag it to
  reorder, and drag past the bar to pin it. Its only signs were a 2.5° wiggle (gone when animations are off) and a
  slightly greener bar. Now every tool sits on a raised pill while arranging, a one-line hint says what to do, and
  the Edit chip has a hover label.
- ✅ **Tap does not reopen a closed text drawer.** Tap = select, and the box was selected already, so the tap had no
  job; only double-tap and hold opened it. Now a tap on the already-selected text or picture (its tape on the
  timeline or its box in the preview) opens its drawer when no drawer is open. Double-tap and hold unchanged.
- ✅ **Joybot `add_marker` undo gap.** Joybot's chat parks each request's "before" as project.json alone, and marks
  live beside it, so an undo step that a bridge/live write merged into had no marks and Undo left Joybot's mark.
  `swapInProject` (the one door for outside changes) now gives the AI step on top the marks the editor held before the
  swap whenever the step lacks them (`UndoManager.completeTopAiBefore`). `add_marker` switched on. Limits: if a chat
  visit parks several steps and a LATER one adds a mark, undoing that later step leaves the mark until the first
  step is undone too; if Android recreated the Studio while the chat was open, the editor's "before" already holds
  the mark. Both go away if the chat's Step.before carries the marks (`MarkerWorkspaceStore.toSnapshotJson` under the
  editor's undo key): a Joybot-lane change, not made here. No sidecar save code was changed.
- Proof: APK built 11-10 13:54 (and again after the audio-Clean wording). Puppet/sprite hover strings (ANI-1 C7) compile
  with it, nothing broke. Note 9 11-10, throwaway project "Untitled 3": ✅ one tap on the title opens Rename; ✅ Edit puts
  every tool on a raised pill with the hint, Done removes them; ✅ selecting a song lights the audio tools and Clean opens
  on it (a 1:25 song has no gaps, so no cut to see); ✅ a swipe on the film took the selection back from the song.
  Not seen on the phone: the audio cut itself, the text-drawer reopen tap (the phone was taken by another session
  mid-test), Fix audio's waveform, Joybot add_marker undo (needs the bridge). The test sound `stu4_gaps_test.m4a`
  (2 s tone / 2 s silence) is in the Note 9's Downloads for the next check.
- Found, not fixed (outside UI/undo, or not reached): the Clean tab code in `AudioDrawerTabs.cleanTab` is never
  called (the Fix toast says "Revert in Clean tab", which does not exist); inside it, undoing a bake deletes the baked
  file, so Redo would point at a missing file, and Revert's redo uses a bare path. Audio clips' cut spans
  (`removedSpans`) are drawn on the timeline but playback and export ignore them. Clips already pointing at an
  old-style (v1) bake keep its early timing.

## 11-13 (Studio lane, from `tasks/audits/remaining_work_20261113.md`)
- STU-B2 Clean tab: wired into the audio drawer ("Clean": Reduce noise, Normalize loudness, Revert to original), so
  Fix audio's "Revert in Clean tab" points at something real. Its own faults fixed first: Undo of a Revert left the
  original playing (redo and undo were swapped), Revert's redo used a bare path, Undo of a bake deleted the
  processed file so Redo pointed at nothing; every swap now re-reads the waveform and rebuilds the preview players.
- STU-B4 old-style bakes: on open, a clip whose processed file is shorter than its out-point (made before 11-10,
  early by the in-point) plays its original at once and is re-baked in the new style in the background
  (`audio/EarlyBakeRepair`). Not a load-code change: it edits the open project like any other edit.
- STU-E1 audio-only project read 00:00 on reopen: the total-time display returned early when there was no film.
  It now shows where the last sound ends. Whether the clip itself draws on reopen: phone check owed.
- STU-B3 (diagnosis, not fixed; bigger than the audit says): cut spans (`removedSpans`, made by striking transcript
  words or tapping a yellow silence gap) are skipped by the PREVIEW for film clips only and ignored by EXPORT for
  every clip, film and audio alike (no reader under `export/`). So a struck word plays in the file. Two ways out:
  (a) export expands each clip's spans into kept pieces before building the composition, and TimeMap maps
  riders across the closed gaps (preview must then close gaps the same way, today it only jumps the playhead);
  (b) every action that makes a span makes pieces instead, as Clean and Joybot's cut already do (D8), keeping
  strikes editable through the transcript. (b) is the smaller, single-authority change; it needs a decision on
  whether a struck word stays re-instatable after the cut. Rule 5 (preview equals export) is broken until then.
- STU-B5 (diagnosis only, Save/engine row): the chat parks each request's before as `ProjectStorage.toJson`
  without marks (`AIChatState.Step.before`). Fix on the Joybot/save side: add the editor's undo marks payload
  (`MarkerWorkspaceStore.toSnapshotJson` under `com.fadcam.editor.undo.markerWorkspace.v1`) to each Step.before
  when the chat parks it; the editor already restores that key.

## 11-13 afternoon (Studio lane): results by device
- **Note 9:** text-drawer reopen tap (timeline and preview) ✅; Clean cut a 2 s/2 s gap sound into 3 pieces, one
  Undo back ✅ (pieces landed in a new bottom row: fixed, `Timeline.insertAudioClips`, not re-seen); Fix audio's
  waveform follows Fix/Undo/Redo ✅; Clean tab Revert/Undo/Redo ✅ (after Revert its Reduce noise/Normalize chips
  vanished and its status line ignored Undo: fixed, not re-seen). "Untitled audio 3" would not open from the Library
  (a tap did nothing): Library lane.
- **Tab S8 Ultra (landscape, test tablet):** TX-01 "Look sliders" shows while a title wears a look, TextLab's panel
  opens, a slider drag is one undo step ✅; the sheet opened only peeking (fixed: opens expanded, not re-seen). A
  double-tap opens the text drawer and a second double-tap closes it ✅ (S12). The Neon Bar title drew unlit/plain at
  0:00 on the tablet, so the slider's visual effect was not judged (TextLab lane to look).
- **Landscape layout notes (tablet):** the Library's Start New Project sheet only peeks (drag it up to use it); the
  floating pencil button bottom-left covers the tool row's first cell ("1x"); the text drawer's top rows sit over
  the preview's upper third. Studio otherwise lays out well: the whole tool row fits.
- **Also 11-13:** D7 (a seek exactly on a cut now shows the later clip, as selection and file do); Clip.relinked keeps
  the clip's fades (copy-lint); caption style chip is one undo step (video and audio).
- **Test run:** `run-studio-all.sh` 43 pass, 9 fail; the same 9 fail on a clean joy-creator (caption, fx, mesh,
  motionrange, preview-parity, puppet, specq, specr, spect): old breakage, not this work. Needs its own job.
- **Not done:** Joybot add_marker undo (needs the bridge); the audio-only project's clip on reopen; old early bakes on
  open (no such project to hand); D9 rounding, B3 export of cut spans (diagnosed above).

## 11-13 evening (Studio lane, no device reachable)
- **All 52 Studio suites green** (`run-studio-all.sh`), for the first time: the 9 silent ones were a mesh-engine
  annotation import (5 suites), two missing test stubs (2), a stale gradient default in a test (1), and a parity lint
  that did not know the preview routes pictures through `wantsGlExport()` (1; now checked against the model's code).
- **STU-D1 hover labels:** `util/HoverLabels` gives every tappable Studio control that has a spoken name its name as
  a hover label (Android 8+, re-applied after layouts, drawers included; dialogs/sheets in their own windows are not).
  Controls with no name at all still need one by hand: recount owed. Not seen with a stylus yet.

## 11-13 20:15 Note 9 re-check (build 6c1829849)
- ✅ Clean's pieces now stay in the clip's own row ("Removed 2 gaps · saved 3.6s", three pieces in place).
- ✅ After Revert in the Clean tab, Reduce noise and Normalize loudness are back; the note reads in plain words.
- ⚠️ With the Clean tab open and paused, Undo changed the clip but the tab's status line stayed on the old state
  (drawer rows only re-read on the playback tick). Fixed: undo/redo re-reads the open drawer's rows. Not re-seen.
- Seen in passing, not fixed: expanding a collapsed audio row is recorded as an undo step (8 → 9).

## 11-14 morning (Studio lane), Note 9
- ✅ Opening or closing a timeline row is no longer an undo step (undo count stayed 10); hide, lock, mute still are.
- ⚠️ Clean tab after Revert then Undo still showed "original": its row remembered only the state it was BUILT with,
  not each redraw. Fixed on `claude/studio-lane-20261114` (not built yet; build + re-check next turn).
- STU-F1: Text "Fit" is built (width chip cycles Auto width → Wrap → Fit to width; preview and export both read it).
  FUTURE_PLANS S9 "Fit not built" is stale. Phone look still owed.

## What is left (from `tasks/todo.md` on 10-16/17; may already be fixed)
- [ ] Caption motion "Type – word" stuck.
- [ ] Caption hide-eye and outline swatch show no visible response.
- [ ] Invert effect not visible on an image overlay.
- [ ] Puppet RECORDING tab button column clipped.
- [x] Sprite Lanes tab pills sit over the preview edge. 12-11: not so on the emulator, upright or sideways, with both rows (below).
- [ ] Audio envelope Clear / In oddities.
- [x] `OverlayNavUtil.dismiss` hides the whole overlay but pops one level (Library → Trash close path). 12-09 confirmed in source: a child overlay pops back to its parent, only the last one hides the container (`OverlayNavUtil.java:44`, 7ffd27e4b).
      The 10-17 UI handoff says this was fixed for child overlays: confirm.
- [ ] Sprite warp net looks detached from the sprite (owner report 10-15). 12-04: fixed two causes in code (flipped sprite or title: box and bend dots were mirrored; left-corner pulls resized instead of distorting). Tick after a Note 9 look.
- [ ] Drawer helper duplicates (top 10 in `tasks/audits/studio_tools_audit.md`). 11-15 (8048674a6, STU-D5): same-pixel ones done (fix 5 edge/fill/grab aliases, fix 9 grab pill, fix 7 puppet on-fill). Left, each a visible change for the owner: fix 6 (one popover sheet face), fix 7 puppet chip ink (`Kit.inkOn` vs always-dark), fix 8 hand-built rows in Audio/Puppet tabs.
- [ ] Colour picker hex field wraps on the phone. **The owner said do not touch the colour helper**: report only.

## Files and traps
- Check git log for each before fixing; several were worked on after the list was written.

## 11-15 device checks (test Fold, cloud build of joy-creator 4bc535455; full table in [device_checks_20261115](../audits/device_checks_20261115.md))
- ✅ D7: a seek at/after a cut shows the later clip. ❌ F1: a TAP on the trim handle at the cut makes the clock read double and the preview jump to frame 0 (reproduced twice; a swipe recovers).
- ✅ Text Fit chip reaches 'Fit to width' and the title fills the width.
- 🟡 Audio-only project: length 0:06 right on the card and in the editor, but the clip is not drawn on the timeline (the file holds it). On the Fold the audio lane also hid below the pane until the empty top lane was collapsed. Re-look on the Note 9 / tablet.
- ⬜ Not reached: Clean tab after Revert+Undo (could not find the tab in the drawer on this screen), caption-style chip undo (needs the speech model), old-style Fix audio re-time (no such project).

- 11-15 later (tablet): ✅ Clean tab status line after Revert then Undo; ❌ F1 (tap on a cut handle) and F3 (audio clip undrawn until a lane is toggled) both reproduce on the tablet; ✅ SHELL-10 watermark in a saved video and photo (screen recording not run). Details: [device_checks_20261115](../audits/device_checks_20261115.md).

## 11-24 audio envelope Clear on the Note 9 (hover-1 lane, build of joy-creator c0d9d4afc)
- The audio drawer (hold the audio clip; Level, Pan, Envelope, In, Out) on a clip carrying the 17-key ducking envelope: its row reads "Envelope - 10 pts - slider drives the point under" with a Clear button (`n2.png`).
- **Clear removes the envelope line from the clip (the line goes flat) but the drawer still reads "10 pts" and the Undo counter stays at 50, i.e. no new undo step (`n3.png`).** Pressing Undo then took the counter to 49 and the row read "Flat gain" (`n4.png`): that undid the earlier ducking, not the Clear. Redo brought the 10 points back (`n5.png`). So: Clear is probably **not undoable and the row label goes stale**. Reasoned from counters, not proven by an isolated test; a clean repeat (clear a fresh envelope, read Undo's name) would confirm. This is the card's "Audio envelope Clear / In oddities" row; the In slider was not touched.
- Not run from this card: caption motion, hide-eye/outline swatch, puppet recording tab, sprite Lanes pills, warp net, OverlayNavUtil dismiss.

- 11-24 (hover-1 lane): the Note 9 dropped off Wi-Fi debugging while starting the puppet tab check; `Reconnect-Note9.ps1 -Quiet` could not reach it ("may have restarted or changed address": USB plug-in needed). Not run since: puppet recording tab, sprite Lanes pills, caption motion, eye/outline, warp net. Job 18 (puppets) not started.
## 11-24 audio envelope Clear fixed (website lane, from the hover-1 finding above)
- **Cause found in the code, not just from the counters:** the drawer's Clear handler passed its two actions to `Host.recordUndo` in the wrong order (`recordUndo(label, redo, undo)` takes redo first; Clear gave it restore first and clear second). So the step was recorded, but Undo ran "clear" on an already clear line and the earlier ducking was undone next, and Redo brought the points back, exactly as the Note 9 run showed. The row's "10 pts" text was never re-read because Clear only called `host.onChanged()`, which repaints and saves but does not rebuild the drawer's rows.
- **Fix:** the whole press is now one pure step, `tools/EnvelopeClearStep` (clear, record one step with redo first, then re-read the row after the clear, after Undo and after Redo). `AudioDrawerTabs.envelopeStateRow` uses it. The other `recordUndo` calls in that file were checked: all pass redo first.
- **Proof:** `bash tools/jvm-harness/run-envelopeclear.sh` 12 pass (one press is one step, label, Undo restores all 10 points, Redo clears again, the row reads 0 / 10 / 0, undo twice never duplicates); with the old order put back the test crashes on its first Undo check (failed first). Cloud debug build run 45404492834 on `ba0fad5c3`: green. The Note 9 re-check is the phone lane's: clear a 10-point envelope, read Undo's name and counter (+1), press Undo (10 points come back, row says 10 pts), Redo (flat).

## 11-24 the other leftovers read in the code (website lane, no phone)
- **Caption motion "Type – word" stuck:** the 10-28 phone re-check already passed (Type, Fade, back changes the label, tile and preview). The one real defect was the summary cut off on one line ("Type · 25% in / 0% out of this box"): the label now allows two lines (`updateTextMotionState` caller, `FaditorEditorActivity`). Cloud debug build run 45408054991 on `e3aaff0ce`: green. Not looked at on a phone.
- **Caption hide-eye and outline swatch:** read the caption Style tab: the Outline chip flips `style.outline`, and picking a colour from its swatch sets `outlineColor` **and** turns `outline` on (the same for the Box chip and `pill`), then redraws; so the wiring is right. The 10-28 phone check proved it on a Text overlay; a caption has not been tried. No code fault found, no test added (it is a view hookup); still owed: one look at a caption.
- **Invert on an image overlay:** the 10-28 check saw it work, as an adjustment-style effect on everything beneath (an effect added on the Effects tool is a layer over the timeline by design, `fx_layer`). If the owner expects Invert to touch only the picture, that is a design question, not a defect: the per-picture version would be a new control.
- **Sprite Lanes pills over the preview edge, puppet RECORDING tab clipped:** layout faults that need a screenshot to place; not guessed at from code. Still owed on the phone.

## 11-27 puppet Recording scope: tool column over the drawer (hover-1 lane; written up, not fixed)
- On the Note 9 (`tasks/screens/hover1-20261127/p5_recording.png`, against `p4.png`): in the Recording scope the floating tool column (colour, hand, diamond, Z) sits at the LEFT edge on top of the "Record on touch" row and the left end of the Detail and Blend sliders; in Selected scope it sits at the right edge. It is a placement fault, not clipping: nothing is cut off and every control still shows, but the column hides the tick box and slider labels' left part.
- Not fixed here: I could not find the column's own placement code from the drawer file (`PuppetDrawerTabs`, `FaditorEditorActivity` Puppet host), and the dense Studio drawer code is not safe to change blind. Whoever picks it up: find what moves the column to the left when the scope changes, and keep it on the side the Selected scope uses, or reserve its width in the Recording scope's rows.
- Keyed pin, live take and dragged performance: on the owner's hands-on list (adb drags do not register on these handles).

## 11-27 puppet Recording scope overlap: fixed in code (website lane; not seen on a phone)
- **Cause found:** the "tool column" is `PuppetHelperView` (colour, hand, key diamond, Z). It deliberately dodges to the side away from the finger (`dodge`), and `FaditorEditorActivity.parkPuppetHelper` keeps it below the drawer; on a short picture with the tall Recording drawer there is no room below, so it was clamped onto the drawer, on whichever side the last touch had sent it (left in `p5_recording.png`). So it was not scope-specific placement.
- **Fix (smallest):** when it cannot sit below the drawer it now stays on the right edge (as in Selected), and the Recording rows stop 66 dp short of the right (`PuppetDrawerTabs.build`) so the strip no longer covers the slider values (78%, 40%) either. Putting it right alone would have hidden those. A picture tall enough for the strip below the drawer is unchanged. Cloud debug build 46016578015 on `claude/preview1-build`: green. No host test (view placement). **Owed: Note 9 after-shot of the Recording scope** (same steps as `p5_recording.png`).
- **11-27 second try (website lane):** the phone lane's after-shot showed the column still left. Cause: my "lies over the drawer" test asked for the strip's bottom to pass the drawer's lower edge; on a short picture the drawer reaches below the picture, so the bottom never does and the right-edge branch never ran. The test is now just "its top is above the drawer's lower edge". Cloud debug build 46021462445 on `claude/preview1-build`: green. Owed: second Note 9 after-shot.
- **11-27 third try, root cause found on the Note 9 with a log (website lane):** the strip WAS being parked on the right (log: x=946 of 1080, corner 0) and was drawn at the left anyway. `FaditorEditorActivity.applyPictureReflow` writes the picture's shift as `translationX/Y` onto EVERY child of the player container, and the strip's `setX/setY` are translations, so each drawer open or scope change reset it to the container's origin (top left, over the drawer's first rows), whatever side it had been parked on. That is why both earlier fixes changed nothing. **Fix:** the reflow skips the strip and re-parks it afterwards. Cloud debug build 46038838073 on `98fd9c00e`: green. The log line is removed. Not yet seen after the fix: the build download stalled on a flaky connection (the phone lock is released so the phone lane can use the Note 9). Owed: install run 46038838073 and screenshot Selected and Recording.

## 11-28 (Studio phone lane, cloud emulator): audio-only project reopen
- ✅ An audio-only project (one 6 s sound) saves on Close & Save, the Library lists it as 0:06, and it reopens with its length 00:06 (`tasks/screens/stu4-audio-only-reopen-emulator-20261128/`). Not seen: the clip's bar on its row after reopen (dark in the emulator picture; needs the Note 9), the tap-on-a-cut check, caption-style undo and the Clean tab line after Revert then Undo.

## 12-04: leftovers closed as far as a PC and the cloud emulator can (side session)
- Caption eye is one undo step (`captions/CaptionHideStep`). Clearing an envelope refreshes its point count
  (`tools/RowRefreshers`). Drawer scrim colour and press time are defined once (`run-drawerkit.sh`).
- Sprite Lanes pills: fit upright on the cloud emulator (one-lane project, so only the New lane row shows).
- **Phone check owed:** two-line caption motion, Invert on an image, Lanes pills sideways with both rows.
- **Owner pick:** popover face and rows (`BlendPickerPopover` vs `SheetKit`), `PuppetDrawerTabs` chip ink,
  hand-built rows in the audio and puppet tabs, `GradientRampEditorView` checkbox, `LinkTool` chip face.
- Seen on the way, not looked into: a blank audio project holding only one picture layer reads 00:00 on the cloud
  emulator and shows no ruler.

## 12-06 resume note (sound-only timeline, black sides)
Branch `claude/studio-fixes-20261206` (pushed, NOT landed; thread "Fix the open Studio bugs", 12-06, wrapped up early to save credits).
- ✅ built, not phone-checked: **a sound-only project draws its timeline** (ruler, sound rows, playhead). `EditorTimelineView` measured itself by the spine alone and returned early with no clip; new `timeline/DrawnSpan` gives the span (spine, or the last sound's end when there is no spine). Projects with a spine are measured exactly as before. Test `run-drawnspan.sh` (failed 7 of 14 before). Cloud debug build of `bc800f4` green.
- 🔴 **black sides on a one-frame export: cause still not found.** Read so far: the base video arrives at the canvas Presentation already 9:16 (overlays are right, only the picture is pillarboxed), so suspect the decoded frame size/rotation on that path (possibly the motion-blur `recordedAvatarRun` / `FootageFrameProcessor` route, since the narrowed projects without follow-voice keys passed). Next: pull "Untitled 14" from the Note 9 (project JSON, the video's size and rotation, logcat of a single-frame export: `single-frame:` line).
- Owed on the Note 9: the sound-only timeline (scrub, Play), then land.
- Emulator script `tools/cloud/emulator/scripts/studio_bugs.sh` shows all of these; it prints small pictures into the job log (`IMG <name> <base64 jpeg>`) for sessions that cannot download artifacts.

## 12-09: STU-4e wide screen with many tracks (stu4-phonecheck)

- [x] Reproduced on a cloud emulator (`tools/cloud/emulator/scripts/stu4e_wide_tracks.sh`: ten title lanes, three sounds,
  opened upright then turned): column 1080 px, grab bar 55, `controls_section` 1080 and the tool row squeezed to 0 px.
  The editor column has a weighted preview, so LinearLayout measured the controls against the whole column, and inside
  them the timeline (measured first) took the rest. `controls_section` is now `layout/FitBelowSiblingsLayout` (measured
  against the room under the bars above it) and `timeline_scroll` carries `layout_weight`, so the timeline gives way.
  After the fix (run 48402347200) the whole tool row shows, 1x to Transcript, the preview popped out. `WideToolsTest` 9/0
  (fails on the old code), cloud Studio 193/0. Landed c6820a7e6. **Owed after the rush:** the Note 9 look (`wm size
  2220x1080` on "Restore video test", then back to 1080x2220).

## 12-11 Lanes pills held sideways (STU-4a, room-sweep, cloud emulator, Android 13)
- Script `tools/cloud/emulator/scripts/stu4a_lanes_side.sh`: the sprite_fx project, the sprite duplicated (a lone
  sprite moved to a new lane leaves an empty lane, which is pruned, so the Move row never shows), one copy put on a
  new lane above, its drawer opened from the toolbar's Motion Blur tool (a hold or double-tap on the sprite selects it
  only, on these images), Lanes tab; drawer box from the view tree (`viewtree.py`), pills from the screen list.
- ✅ tablet33 sideways: side drawer 1840..2560 x 0..1058, "New lane | Above | Below" and "Move | Down a lane" inside it, apart (run 48799062993).
- ✅ tablet33 upright: drawer across the top 0..1800 x 0..320, both rows inside, apart (run 48797850200).
- ✅ phone33 sideways: side drawer 1511..2220 x 0..349, both rows inside, apart (run 48798347260).
- Fail-first of the check (no bug found, so no app fix): the same measurement with "Down a lane" moved 400 px left reports it outside the drawer.
- **Found (STU-4t, new POINTS row):** on a sideways phone the drawer's tab strip is 145 px wide: only the chosen tab
  shows ("Transf…"), FX and Lanes sit off its edge with no sign they are there; a user has to know to swipe the header.
- Shots: `tasks/screens/stu4a-lanes-sideways-20261211/`.

## 12-11 STU-4t: a sideways phone's drawer hid all but the chosen tab (room-sweep) - fixed d547864e1
- **Cause:** on a phone held sideways the header's tab strip is 145 px (72dp); the chosen pill with its word
  ("Transform") is about 92dp, so it filled the strip and FX and Lanes sat past the edge. The strip already had an edge
  fade (record 06 MAJOR 05), but with nothing of the next tab inside the strip there was nothing for it to fade.
- **Fix (`ObjectDrawer.paintTabs` + `crowdsNextTab`):** when the chosen pill with its word would leave less than a 20dp
  peek of the next tab, the chosen pill keeps its filled icon alone; its name stays its description and hover label.
  Repainted when the strip's width changes. Wide strips (tablet upright, phone upright) are unchanged.
- **Proof (emulator `stu4t_tab_peek`, phone33 sideways):** before (old APK, run 48801834379) FAIL: tabs visible
  129/0/0 px; after (run 48802866902) PASS: 72/51/0 px, FX shows beside the chosen Transform icon. No crashes.
- Shots: `tasks/screens/stu4t-tab-peek-20261211/` (before/after, whole screen and header crop). Not seen on a real phone.

## 12-11 STU-4u: one drawer-place button (owner ask; room-sweep)
Owner: "These two icons don't need to be there at the same time. It should be one icon that toggles between the two."
On a wide window Studio's drawer header and VisLab's editor head showed two place icons (beside, tall column), the
beside one filled when on. Now ONE button (shared `faditor/tools/DrawerSpot` + `DrawerSpotLook`): its icon is where
the drawer is now, a tap moves it on, drop-down -> beside -> tall column -> drop-down, so all three places Studio had
stay one button away. The hover label says both, e.g. "Drawer beside the picture: tap for a tall column". Same size
and style as the eye and lock, never filled. Not an undo step (it never was: a layout choice). Two new icons for the
dropped place (from the top in Studio, along the bottom in VisLab). SpriteLab, Avatar and TextLab have no such pair.
- JVM `run-vislabplace.sh` 85/0 (cycle visits three spots and comes back; each saved spot is the place taken).
- Emulator `drawer_place_one` (Studio sprite drawer) and `vislab_place_one` (VisLab editor head). Old APK: FAIL, two
  buttons, phone33 sideways run 48830553398, tablet33 48830600472, VisLab tablet33 48830645359. Fixed: PASS one and
  cycle, phone33 sideways 48830908374, tablet33 48833123151, VisLab tablet33 48833174479; no crashes.
- Shots `tasks/screens/drawer-place-one-20261211/` (before_*, after_* beside/column/drop).
- Owed (owner look): the button on his tablet.

