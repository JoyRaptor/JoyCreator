# STU-1: Studio phone-test backlog

**Milestone:** M1  ·  **State:** 🟡  ·  **Owner:** open (a careful phone agent; Sonnet is enough)  ·  **Checked:** 2026-10-27 against STATE §2

> **Owner, 2026-12-06:** the "Avatar only until 12-11" pause is **lifted** (new account, full speed on all of Joy Creator). Any "after 11 Dec" / "after 12-11" in this card or in its side branch's resume note no longer applies: resume now. The session that held this job is gone and its BOARD claim was released; claim it afresh. Where it stopped: [move triage](../audits/MOVE_TRIAGE_20261206.md).

## 12-06 evening: Note 9 check (owed-checks session)

- ✅ Back / export arrow fix landed on `joy-creator`. Note 9: after a one-frame PNG export the arrow and the phone's Back both return to the editor; Back in the editor still needs two quick presses ("Press again to exit editor"), as designed. Seen: the finished screen says "Your video is saved" for a picture.

## Why it matters
Studio is the strongest wing, and the owner is happy with it. These are the features that are built but
nobody has driven on a phone. Built-but-unproven is where one-star reviews come from.

## Done when
- [ ] Each item below is driven on the Note 9 (sandbox), the result written here, and its STATE row
      moved to 🟢 (agent) or fixed.

## What is left (each was 🟡 in STATE on 10-27)
- [x] **Undo after closing and reopening:** quick edits keep their own steps after reopening, and a crash no **Agent-checked 10-28 on the Note 9: passes.**
      longer leaves the undo history behind the project (`b2a85dff7`). Test project "Redo test clip": three fast
      rotates, reopen, expect three steps; two edits, wait for autosave, force-stop, reopen, expect a matching history.
- [x] **Adjustment layers really change the layers beneath them**: agent phone-tested 10-27 by the VisLab
  lead on the Note 9 (an effect layer's Flash washes the clip beneath in the preview (visualisers, pictures, text and sprites sit above effect layers in both preview and export);
  Echo Trails and a music-linked Flash in exported videos). Fixed on the way: an export froze a layer's
  keyframed or music-linked values at the first frame. Keyframes themselves not re-tried on the phone;
  owner has not checked.
- [ ] **Bend on text** and **corner-pinned text with an effect** (export must match the preview).
- [x] **Corner pin on sprites**, and sprites on the transform surface: **12-09 Note 9 agent PASS** (flipped, rotated sprite; Free corner; export matches the preview). See the 12-09 section.
- [x] **Single-frame export** (JPG/PNG): agent-checked 10-28, both formats land in the folder.
- [x] **Audio ducking** (12-09: export measured to follow the envelope; the owner's listen is POINTS STU-1f): "Duck under…" from the lane menu, then export and listen. 10-28: on music-only lanes it says "no speech found" (by design); a voice lane is needed for a real test. The fade-in readout showed 24.41 s for a short drag: check.
- [ ] **VisLab in Studio:** the effects and Echo Trails were agent-tested 10-27; the owner wants to look (S12).
- [ ] **Transitions:** the owner wants to check them himself (S12). Prepare a test project with every transition type. 10-28: test project "Untitled audio 5" on the Note 9 has 9 transitions (Glitch, Push Left, Mirror Wipe, Wipe Left, Fade to White, Fade to Black, Crossfade, Radial, TV Channel); the 47 shader ones under "More effects" not yet placed.

## Specs, handoffs and evidence
- [STATE.md §2](../STATE.md) rows; undo detail in LANES history of the "Studio undo history drops steps after export" session (account C, 10-24).

## Files and traps
- Use throwaway projects only ("Restore video test", "Redo test clip"); never the owner's real projects.
- Phone lock and no `monkey`: see [AGENT_START.md](../AGENT_START.md).

## Code read 11-23 (hover-1 lane, no phone run)
- **Fade-in readout "24.41 s"** (`AudioDrawerTabs.fadeMsOf`): the slider maps squared (`f*f*maxFade`) onto 0..half the clip, so 24.41 s is exactly the slider's far end on a 48.8 s clip: a short drag that started at or reached the end reads the maximum. Not a wrong number by itself; whether the thumb sat at the end before the drag is the one thing to check on the phone.
- The rest of this card, the 41-check sweep and STU-6's on-clip checks are still owed (they need a long phone session of their own).

## Note 9 items 11-24 (hover-1 lane, build df093b915, "Restore video test")
- **Bend on text: preview PASS.** "hello 2" selected, Bend is on, the bend path and corner pin handles show and the letters draw curved (`tasks/screens/hover1-20261123/s1_text.png`). Export versus preview NOT compared (not exported): still owed.
- **Sprite transform surface: INCONCLUSIVE.** The sprite layer selects and shows the transform box with rotate handle (`s1_sprite.png`); one drag of its top-right corner by adb swipe changed nothing (`s1_sprite_drag.png`), and there is no corner-pin control in the visible toolbar. Not a pass, not proven a fault: the handle may need a slower press or the pin lives under another button. Owed.
- Not started: ducking with a voice lane, VisLab in Studio, the transitions project, the rest of the 41 checks.

## 11-24 second run (hover-1 lane): audio fade/ducking not reached
- Selecting the project's audio lane and tapping Volume opens a volume bar (113%) with a Keyframe stopwatch, a mute and a close; the fade-in and fade-out sliders and "Duck under" were not found in two taps (they are on another route, probably a drawer opened from the lane or its menu). I toggled Keyframe on and back off, closed it, and changed nothing in the project. Shots `a1.png`-`a3.png`. Ducking and the fade readout remain owed; whoever takes this next should look for the audio drawer first (`AudioDrawerTabs`).

## 11-24 third run (hover-1 lane, Note 9, build df093b915)
- **How to reach the audio drawer:** HOLD (about a second) the audio clip in the timeline; a double-tap by two adb taps did not register. The drawer opens with Level, Pan, In and Out fades, and tabs A/V Sync, FX, Clean (`b3.png`).
- **Fade-in readout: PASS.** A 60 px drag of the In slider from 0 reads 195 ms and draws the fade ramp on the clip (`b4.png`); the slider is squared (`fadeMsOf`), so 24.41 s is only the far end of a 48.8 s clip. I undid the change afterwards (Undo then Redo shows 49 / 1).
- **Ducking: not reachable on this project.** The lane menu on the main track offers only Solo (`b6.png`); Duck under needs a second lane carrying a voice (`duckKeyCandidates`), which this project does not have. Needs a project with a voice lane: owed.
- Still owed: sprite corner pin, transitions project, VisLab in Studio, the rest of the 41 checks, STU-6 on-clip checks.

## 11-24 sprite corner pin, a correction (hover-1 lane)
- My earlier corner drag on the sprite box (`s1_sprite_drag.png`) **did register**: Undo then Redo name the step "Distort sprite" (toast "Redid: Distort sprite", `c1.png`). So the sprite corner pin is wired and undoable. What the drag did to the picture is not proven: the preview looked the same in that shot (the sprite may be off screen at 0:00). Verdict: undo step PASS, visible distortion and export match owed. The test project now carries that Distort sprite step; it is a throwaway project.

## 11-24 transitions project not on the phone (hover-1 lane)
- The Library search "Untitled audio" on the Note 9 finds Untitled audio, 2, 3 and 4 (4 has three layers, 0:05) and **no "Untitled audio 5"**: the 9-transition test project named above is gone from this device (`d0.png`). A new test project with two or more clips and every transition type has to be built (Add two clips, then each cut's transition) before the transitions check; not done.
- VisLab in Studio, ducking (needs a project with a voice lane: add a voice clip), jobs 17 and 18: not started.

## 11-24 a transitions test project made on the phone (hover-1 lane)
- **How:** lobby Project, Browse Device (system chooser: Files, Just once), picked `stu-b3-talk.mp4` from Downloads (a session test file, 18 s, no real voice) as new project **"Untitled 7"** (`e4.png`); Duplicate gives two clips (0:36); with a clip selected the toolbar's **Transitions** opens the picker (Crossfade, Fade Black, Fade White, Wipe, Radial, then More effects; `e8.png`).
- **Radial placed on the cut: PASS for placement.** A blue transition block sits on the joint and the undo count rises (`e9.png`). Not a visual pass: both clips are the same frame-counter picture, so a wipe between them cannot be seen; use two different clips to see each transition draw. The other 8 listed types and the 47 shader transitions under More effects: not tried.
- **Ducking:** this clip has no voice; ducking still needs a project with a real voice lane.
- Still owed: VisLab in Studio, the rest of the 41 checks, jobs 17 and 18.

## 11-24 transitions project played and exported (hover-1 lane, Note 9)
- **Reopen: PASS.** "Untitled 7" reopens with its Radial transition kept (undo count 2, `f0.png`).
- **Play: PASS.** Playback runs; the frame counter at 4.17 s reads frame 127 (30 fps, `f1.png`), no hitch seen. The transition itself was not seen drawing (identical clips).
- **Export: PASS.** The export sheet reads 00:35, 2 clips (36 s minus the 1 s transition overlap), Export Now ran to 99% Finalizing then "Export Complete", saved to the Joy Creator folder (`f2.png`, `f3.png`, `f4.png`). I did not play the exported file back, so export-versus-preview of the transition is not compared.
- Still owed: VisLab in Studio, ducking with a real voice, a transition between two different clips, the other transition types, STU-6 on-clip checks, jobs 17 and 18.

## 11-24 playing "Restore video test" (hover-1 lane, Note 9, build df093b915)
- **Stained Glass on a clip: PASS in the preview (STU-6).** At 3.1 s the adjustment layer I added earlier turns the cat clip into stained-glass panes with dark lead lines; the text, sprites and pictures above it are untouched, as designed (`g2.png`; before it, `g1.png` at 0:00 shows the plain clip). No refusal, no crash, playback kept running. Frame time and export versus preview are not measured.
- **VisLab in Studio: partly seen.** The VIZ lane plays under the picture and a faint dotted cyan line draws along the lower picture (`g1.png`, `g2.png`); its look and the Echo Trails settings were not examined here (only agent-tested 10-27, and the owner has not looked, S12).
- Still owed: ducking with a real voice, other transition types between different clips, the other 11 STU-6 effects on a clip, frame times, jobs 17 and 18.

## 11-24 ducking attempt: voiceover (hover-1 lane, Note 9)
- **Method that is safe:** `uiautomator dump` on the Studio screen lists every control with its content description and id (this also shows the hover labels are in place: Undo, Play or pause, Record voiceover, Export, AI Assistant ...). A helper that finds a control by text or id and taps its bounds worked well in Studio; the lobby is a custom-drawn screen with no text nodes, so only the fixed "Carry on" button position is usable there, after a screenshot.
- **Record voiceover (mic button, id `btn_voiceover`): starts with no permission prompt**, the toast says playback is muted to prevent feedback, and the timeline keeps running (`i1.png`). Stopping with the play button ended it, but **no voice clip appeared and the undo count stayed 49** (`i2.png`): a room with no speech records nothing worth keeping, so ducking still has no voice lane to duck under. A real test needs spoken words into the phone mic, or a voice clip imported.
- Corner pin picture check, jobs 17 and 18 (puppet tab, lanes pills, caption motion): not done.

## 11-24 audio ducking: PASS in the editor (hover-1 lane, Note 9, build df093b915)
- **How:** a spoken test file was made on the PC (Windows speech synthesis, 18 s of counting and a sentence), pushed to the phone's Downloads, and added with Add, Audio, Files, Just once (`j1.png`-`j3.png`). Hold the audio lane's header to open the lane menu: Move up, Move down, Solo, **Duck under...** (`j4.png`); it asks "Duck under which lane?" and lists the two Audio lanes (`j5.png`).
- **Result:** choosing the lane that holds the music gave the toast "Nothing to duck under - no speech found in that lane" (`j7.png`, by design); choosing the voice lane gave **"Ducked - 17 keyframes from levels"** and a cyan volume envelope with dots now dips under the speech on the audio lane (`j8.png`). The test project "Restore video test" keeps that envelope and the voice lane (throwaway).
- **Not done:** listening to the ducked result in an export; "transcript" as the speech source.
- Still owed: corner pin picture check, jobs 17 and 18, other transition types, STU-6 on-clip checks for 11 effects.

## 11-24 corner pin picture check and snapping feel (hover-1 lane, Note 9)
- **Corner pin: still not proven.** With the sprite lane selected, its box and four corner squares show (`k1.png`); an adb swipe of the lower-right corner (700 ms) changed nothing on screen (`k2.png`, same as `k1.png`), twice now. An earlier drag did leave a "Distort sprite" undo step, so the control is wired; a swipe that starts on the handle does not move it reliably. A finger or a scripted touch with a press-and-hold is needed.
- **STU-5 snapping feel: not checked.** Whether a drag snaps "as before" is a feel judgement that scripted swipes cannot give; it needs the owner's hand or a recorded side-by-side with the old build.
- Jobs 17 and 18: not started.

## Owner's hands-on list (things an agent cannot judge or drive; added 11-24)
1. **Corner pin on a sprite by dragging a corner:** three adb swipes (300, 700 and 1400 ms) on the lower-right corner of the selected sprite's box moved nothing on screen (`k2.png`, `k3.png`); an earlier drag left a "Distort sprite" undo step. Try it with a finger and say whether the picture bends.
2. **STU-5 snapping feel:** drag clips, text and sprites and say whether they snap as before.
3. Hear a ducked export (the voice lane and the 17-keyframe envelope are in the "Restore video test" project).
4. A transition between two different clips, each type, played and exported (Untitled 7 only has two identical clips).
5. Jobs 17 (STU-4 leftovers) and 18 (puppets) are not started: they need projects built first and a screen map; see their cards.

## 11-24 preview timing after PreviewClock (hover-1 lane, Note 9, build of joy-creator c0d9d4afc)
- Installed a fresh cloud build over Wi-Fi (data kept) and used "Untitled 7" (two 18 s clips of a frame-counter picture, Radial transition on the cut; the picture shows its own time and frame number, so any jump is visible).
- **Seek: PASS.** Tapping the overview bar at 17 s put the playhead at 16.992 and the picture read 00:00:17.000, frame 510 (`m2.png`): within 8 ms.
- **Play across the cut: mostly clean, one thing to look at.** Playing from 16.99 s: at editor time 19.823 the picture read 1.867 s (frame 56), and at 22.874 it read 4.933 s (frame 148): both fit clip 2 starting at editor time 18 (offset 17.95 to 17.94), the clock only ever rose, nothing froze or went back (`m4.png`, `m5.png`). **But the first frame after the cut (`m3.png`) shows editor time 18.006 with the picture at 1.000 s, frame 30, about 1 s ahead of where the later frames put it, and the transport button still showed Play, not Pause.** One screenshot, not a recording: it may be the transition's incoming frame being drawn from the wrong offset, or the button lagging. A screen recording across the cut would settle it.
- Not checked: audio staying in step, a seek while playing, a seek inside the transition.

## 11-24 the odd frame at the cut: read against the code (Opus, STU-5 lane)
**Not caused by PreviewClock.** Neither PreviewClock commit (`8dc841183`, `b2a9d00a9`) touches the hand-off at the end of a blend (`bOffsetMs`, `transitionNextSourceMs`, `glTransitionHold`, `advanceToSegment`, `seekInClip`: 0 changed lines), and for this project (both clips at normal speed, one transition) the blend window is exactly what it was before: `PreviewClockTest` pins that the old and new windows agree on every such timeline.
**What it is (an older behaviour):** the preview does not overlap the two clips at a transition the way the export does. During the blend it draws clip 2's first second (`transitionNextSourceMs`: clip 2 at progress x the blend's length), so the blend's last frame is clip 2 at 1.000 s, frame 30. At the cut that frame is held over the screen while clip 2 gets ready (`glTransitionHold`, released on clip 2's first rendered frame or after 1.5 s, which is also why the button still read Play), but clip 2 is then started from its beginning (`loadClipForPlayback`; only a LIVE blend seeks clip 2 on to 1 s). So the one frame at 18.006 shows 1.000 s, and from then on clip 2 runs from 0, as the later frames showed. The effect: clip 2's first second is seen twice, once inside the blend and again after it.
**Why not fixed here:** the two halves want opposite things. The editor's timeline puts clip 2's start at 18.0 s (it does not shorten at a transition), so after the cut clip 2 should be at 0; the export overlaps, so its blend shows clip 2's head and goes on from 1 s. Making them agree is the open STU-5 structural item (the timeline does not overlap clips at a transition; code review section A, D4 "structural difference"), a design call because it changes either what the editor's timeline shows or what the blend shows. Recorded on the STU-5 card. A screen recording across a cut, if the phone lane takes one, would show the held frame and then the restart.

## 11-24 corner-pin drag: what the code says (hover-1 lane, phone-free)
- `TransformOverlayView` (studiokit `transform/`) commits a drag as "Distort" only when the finger starts on a corner square and moves past touch slop (`onUp`: kind CORNER, `moved`). A still finger on the box for `LONG_PRESS_MS = 450` opens the long-press ring and ends the drag; a first finger OFF the box is held `PINCH_HOLD_MS = 150` for a possible second finger, then handed to the views beneath.
- So for adb: start **exactly on the corner square's centre** (read it from a screenshot: squares at the box corners), use a **short** swipe (250-350 ms) of **150 px or more**, so slop is passed well inside 450 ms. The drags that worked left a "Distort sprite" step (700 ms is borderline); the ones that did nothing were 700/1400 ms swipes of only 60-90 px, which sit near slop for much of the 450 ms window and can fall into the long-press path. A finger is a cleaner test than adb.
- Next phone attempt: top-right corner square, `swipe x y x-150 y+150 300`, then check Undo's name reads "Distort sprite" and the preview bends.
6. Puppets: a keyed pin (Grab drag at a later time, then scrub), a live take (Recording scope, Record on touch, play and drag) and a dragged performance. Pin placement already passes (tasks/audits/phone_results_hover1_20261127.md).
7. **Ducking, by ear:** play or export "Restore video test" (voice lane plus music with the 17-key ducking envelope) and say whether the music clearly dips under the voice and comes back after it. The audio-only export works since the STU-C3 fix; the level numbers alone could not show the dip (see `tasks/screens/studio-export-20261127-note9/README.md`).

## 11-27 where the remaining Studio launch rows stand (hover-1 lane)
- **STU-F7 (loop / ping-pong, 7 acceptance checks in `PLAN_LOOP_PINGPONG.md` lines ~110-121): not started.** A ready way to run the frame-inversion and no-black checks: the project "Untitled 7" holds a frame-counter picture (the test file `stu-b3-talk.mp4`, each frame prints its own time and number), so an exported ping-pong leg decodes with ffmpeg/OpenCV (the scripts used for the transition export are in the 11-27 evidence folder's README) and the frame numbers must run backwards on the reverse leg. Needs: find the Loop / ping-pong control for a clip (the lane menu string is `studio_label_loop_mode`), set it, export, decode.
- **STU-F6 11-28 on 9e04c1a40: PiP sound now reaches the export but the two PiPs are laid end to end and the audio outlasts the video (tasks/screens/stu-f6-pip-audio-20261127-note9). STU-F7 11-28: export PASS (frame 580 matches 499), preview owed.** Earlier note: STU-F6 half done 11-27, see tasks/screens/stu-f6-pip-audio-20261127-note9 (PiPs are silent by design; the real test is the object menu "Include audio" on both, then export; owed).** **STU-C6 (sweep of unproven rows): started 11-28, drawer-toggle undo steps and drawer hover descriptions pass (tasks/screens/stu-c6-drawer-undo-labels-20261128-note9); bent-sprite link, drag-rotation fold, paused-effect redraw, drawer polish still unrun.** **STU-F1: PASS 11-28** (cycle, side-handle drag, export vs preview within 0.2%; tasks/screens/stu-f1-fit-handle-export-20261128-note9).

## 11-28 hover-1 hand-off: what is left of C6, F6, F7 (Note 9 route notes)
- **Done:** F1 pass (36434c10b), C6 drawer-toggle undo steps and drawer hover descriptions pass (348fd9f08). **F7 and F6 are with the Opus lane**: F7 export still has the return leg forward (frame 580 equals frame 40) on the fix APK `a709b07d8`; F6 with "Include audio" on both PiPs still exports no PiP sound.
- **12-11 (Studio STU worker): C6 rest done on the emulator** (run 48790651369, `stu1d_c6_rest.sh`, 8/8): a text follows Pin 3 of a bent sprite through "Follow what?" (pin map 1-9 and list; saved `emu-star#pin2`; one Undo removes it); the visualiser drawer lays its sliders two to a row. The picker had opened as an EMPTY card since the 12-04 dialog kit (JoyDialog built its card from the builder's spec and dropped `dialog.setView` after `create()`; first run 48784577809): fixed in `JoyDialog.setView`. Paused-effect redraw: proven 12-08. Drag-rotation fold: replaced by SPEC A (HYG5-a, 12-10). **Note 9 queue 1021 (a5a0b68d2): PASS**, the picker titled, 1-9 map + list, Pin 3 saved as `#pin2`, Undo removes it. STU-1d closed.
- **Left in C6 (11-28 list, superseded by the line above):** link to a pin of a bent sprite; drag-rotation fold; paused-effect redraw (11-28: FAULT, a text with Brightness/Exposure shows no change in the preview at all while the export is darkened, see the C6 README; an effect on a paused frame must redraw when its slider moves); drawer polish (visualiser drawer two columns, "Follow what" dialog with the numbered pin diagram, one-button text case cycle, caption drawer above the preset strip, hex colour never wraps).
- **How to drive the phone (works):** `tools/phone.ps1 claim hover-1`, wake with key 224; Joy Creator lobby "Carry on" at about (942,1138) opens the last project; New project > "Select any video" > Files/Just once > pick a video pushed to /sdcard/Download makes a project in one step. Hold a timeline row 900 ms (`swipe x y x y 900`) opens that object's drawer; double-taps need `shell-write "input tap x y & input tap x y & wait"`. uiautomator dumps fail on the Library screen (never idle) but work in the editor; Library taps need screenshot coordinates.
- Test files made on the PC (not in the repo): tone videos (440 / 1320 / 2000 Hz) pushed as h1_pipA_440.mp4, h1_pipB_1320.mp4, h1_main_blue.mp4 in /sdcard/Download; projects "Untitled audio 5" (two PiPs) and "Untitled 8" (text, Fit to width) are throwaways on the Note 9.
- **STU-F7 mirror frames, 11-28 (Studio phone lane, Note 9):** no fault. The baked reversed copy and the export's return leg match the real source frame for frame from the first frame (error 0.02 to 0.04); the earlier "first 7 frames off" was the transition blend at the end of the forward pass. `tasks/screens/stu-f7-mirror-frames-note9-20261128/`. Preview re-run (ba9d74aa7) and F6 on the Note 9 still owed.
- **STU-F7 preview re-run 11-28 (Note 9, build with ba9d74aa7): FAIL.** The preview plays the clip forward, then jumps to the start and plays it FORWARD again through the 18 to 22 s extension (frames 0, 11, 25 ... after 538); the return leg is not reversed in the preview (the export is). It no longer freezes on frame 30. Jump-to-time clamps to 18.021 s. `tasks/screens/stu-f7-preview-rerun-note9-20261128/`.
- **STU-F6 re-run 11-28 (Note 9, build with 6651652ca): PASS.** Two overlapping PiPs with Include audio and a main clip: all three tones sound together at equal level, audio 5.995 s vs video 6.000 s. `tasks/screens/stu-f6-pip-audio-20261128-rerun-note9/`. STATE section 9 row 14 can close.

## 12-04: corner pin, ducking, fade readout (side session, Studio unbuilt asks)
- Sprite corner pin in the live preview: flipped sprites drew unflipped, rotated ones were mis-placed, and the
  sharp-frame route dropped the pins. One conversion now (`compositor/SpriteGlPose`, `run-spriteglpose.sh`).
  **Phone check owed:** set a corner to Free (a corner square only scales otherwise), off-centre rotated sprite, with
  and without an effect, preview against export.
- Ducking: export code and host suites agree; **listening check owed**.
- "24.41 s" fade-in: not a wrong number (squared slider, a tap jumps the thumb). The fine-control drag recorded no
  undo step; it records one now (`tools/FineGesture`, `run-finegesture.sh`).

## Resume note: editor ignored Back and its arrow (Note 9, 12-05); paused 12-06 for the Avatar-only week

- Cause (reproduced on the Note 9, "Untitled 14", one-frame PNG export): the finished export screen covers the
  editor and hid its back arrow (invisible, so a tap there did nothing); Back skipped the screen and only said
  "press again to exit", so slow presses never left.
- Fix: exportScreenBack() shared by the arrow and Back (running export to background, finished one closes);
  arrow stays visible. StudioBackTest 13 (11 fail on old code), in run-studio-all; local and cloud Studio 155/0.
- Branch claude/angry-fermi-378d67 at 8d398c69f (+ this note). NOT landed on joy-creator.
- Next: install that branch's APK on the Note 9 under the lock, repeat export > arrow > Back for the after
  pictures (before pictures were taken in the worktree's build/ folder, untracked), then land, STATE/ROADMAP rows.
- Emulator cannot export (no x86 FFmpegKit), so the phone is the only after-check.

## 12-09: corner pin and ducking on the Note 9 (stu4-phonecheck)
- **Corner pin: PASS** on three kinds of layer in "Restore video test": long-press a corner square (about half a second) to open the role ring, pick **Free**, drag. The text "hello 2", the star-grid picture and the Starguy sprite (flipped and rotated: the ring calls the on-screen top-right corner "bottom-right") all distort in the preview, and a one-frame PNG export matches each in shape and place. Undo restores every one.
- **Ducking: the export follows the envelope.** Solo the ducked lane, export audio only, compare with the source x lane volume: -12.1 dB where the envelope is at 25%, -0.1 dB at 100%, median error 0.1 dB. The owner's listen is POINTS STU-1f. There is no button that clears an envelope from the volume bar (the stopwatch only switches key mode); the 12-04 "envelope Clear" lives elsewhere.
- **New find (STU-1g):** "hello 2" has a per-letter Neon flicker entrance. At 0 s the paused preview draws the whole text bright, while the export draws the entrance state (the "e" faint). Not the corner pin; logged for a decision.
- Still owed: transition types (the "Agent overlap test" project has the same picture on both sides of its dissolve, so a pass needs two different clips), the rest of STU-C6.
- Evidence: `tasks/screens/stu1-corner-duck-note9-20261209/`.
- [x] **STU-1g fixed (12-09, emulator, stu1g lane).** Reproduced first: both surfaces drew the same entrance (the same letters
  lit), but the export's faint letters and glow came out nearly black, the preview's light in the text's colour. Cause: the
  export's GL text route (`GlImageOverlayEffect` text frames) gave the Pip composite a Canvas's premultiplied colour and
  the shader mixed it in by alpha again, so an 18% letter became a dark smudge; that read as "export faint, preview bright".
  Fix: `Pip.premultipliedPicture()` + `uPipPremul` unpremultiply before the blend, for Canvas text only (export text frames
  and ordered titles, the preview's GL text rasters); video, images and captions keep the old maths.
  `motion/emu/TextEntranceParityTest` (plain, pinned, bent+pinned, under an Invert layer; 0 and 300 ms; workflow
  `stu7-motion-emulator.yml` tests=entrance): test-only commit 4/4 fail (preview vs export 8-12% in the text box), fix 4/4
  pass (0.7-2.1%). Not looked at on the Note 9. Side find, not chased: on the emulator, this project's one-frame export at
  300 ms under the Invert layer draws no film (white), with or without the entrance.

## 12-09 (later): preview freeze fixed; transition types found broken (stu4-phonecheck)

- [x] **Preview froze after adding a transition** (also after deleting a clip and undoing): the picture shrank into the top-left corner and never updated, even while playing. The edit took the project off gapless playback, and the screen stayed on the released player. Fixed in 919f80dfb (`FaditorPlayerManager.releaseGaplessEngine` hands the screen back); harness `playerhandback` failed 3/5 first. **Note 9 PASS** after the fix: Crossfade added, the blend at 2.93 s draws a mix and 5.44 s draws the next clip; the picture fills its frame.
- [x] **Transition types (STU-1h, proved later on 12-09, see below):** one export per type of "Agent transitions test" (two 3 s clips), frames across the seam. Crossfade, Wipe and Radial blend; **Fade White exported pixel-for-pixel as a Crossfade** and **Fade Black was a hue blend that never reaches black**. Cause: the export looked shader settings up by `glTransitionId` (only "More effects" sets it), so built-in types drew every setting at 0; the preview set none. Fix e1b227bf6 (`TransitionParams`, FadeBlack/FadeWhite dip shaders, harness `transparams` 9/36 first) waits for its Note 9 pass with the 36 "More effects" shaders.
- The paused preview inside a dissolve shows the outgoing clip while the export blends there: that is STU-5i, already logged.

## 12-09 (afternoon): every transition type exported on the Note 9; three bugs found and fixed (stu4-phonecheck)

- [x] **Built-in types (STU-1h)** at e1b227bf6: Fade Black dips through black, Fade White through white, Radial has its
  soft edge, Crossfade unchanged; Wipe, Mirror Wipe, Push, Glitch and TV Channel each distinct. One export per type of
  "Agent transitions test", frames 1.6-3.4 s.
- [x] **All 36 "More effects" shaders (STU-1c)** exported and drew across the seam (state-aware tap script; one file per
  type). Radial Wipe = Radial and Split Viewer = Mirror Wipe (same shaders). Two bugs:
  - **Kaleidoscope never finished exporting** (33% forever): `powerKaleido.glsl` began with a byte-order mark; in the
    export template it landed outside a comment, the driver refused it and its error log (echoing the raw byte) aborted
    the export process in `glGetShaderInfoLog`. The loader now keeps only ASCII; mark removed. `GlslAsciiTest` 4 fails
    first, 44/44 now. Note 9: Kaleidoscope exports (4df1eebdd).
  - **Push/Wipe Up and Down entered from the wrong edge** (Up from the top). The shaders assumed y grows down; GL's grows
    up. Up and Down bodies swapped. `TransitionDirectionTest` reads each split: 4 fails first, 8/8 now. Note 9: Push Up
    enters at the bottom, Wipe Down from the top (4df1eebdd).
  - **STU-1m, orchestrator decided 12-16; owner can change:** a true Push (slides in place) and Wipe (reveals in place)
    beside the squeeze ("sampled to fill"). The transition's inspector has a Slide / Squeeze chip (one undo step); new
    transitions slide, an older project keeps the squeeze (`squeeze` absent loads as true). Eight `*Slide`/`*Reveal`
    shaders; preview, export and the card resolve the same one. `run-pushslide.sh` 33; emulator pushslide 2/2
    (run 49821237148) shows a slid Push as in its export.
- [x] **Drag trims never rippled (STU-1j, found on the Tab S8):** a handle drag writes in/out live, and the structural
  bracket opened after, so the ripple check saw no change: no "Moved/Left" line, and an Undo of the trim then shifted the
  text after the clip (5.4 s to 6.6 s). The bracket now opens on the pre-drag points (6491e3af2). Tab S8: "Moved 1 layer
  with the clips - 1.1 s shorter / Leave them", the text saved 1.1 s earlier, one Undo puts clip and text back.
  `TrimBracketTest` fails first. The text block kept its old place on screen until reopen: lanes now re-sync after the
  bracket (1f53ecd19, phone look owed under STU-5a).
- [x] **A dead export said "Exporting" forever (STU-1n):** the export runs in its own process and reports by broadcast; a
  process that dies outright sends nothing. The service now writes a start mark before any work (and a cancel as an
  ending); the editor (while its progress shows) and the Library pill (on its tick) ask whether the `:export` process is
  still there, and gone for 10 s with no ending in the ledger means it died (`ExportLiveness`). The editor shows the usual
  failure dialog with Retry ("The export stopped before it finished. Your project is safe..."), also when opened later;
  the pill reads "Export did not finish. Tap to try again" and opens the project. `ExportDeathTest` 17 fail first.
- [x] **Total stale after removing a transition (STU-1o):** no transition path refreshed the total. The refresh now sits in
  the transition resync and the length edit, which every add/remove/change and undo/redo pass through.
  `TransitionTotalTest` 2 fail first. Both: Note 9 look owed after the rush (STU-1p).
- Cloud Studio suite 188/0 at 4df1eebdd.

## 12-09: 12-03 cloud jobs proved (cloud-verify)

- [x] Trim selected at the playhead (STU-F4, run 47244480322): Note 9, 5 objects cut, one Undo restores. Fixed on the way: text titles were selected but skipped; a playhead past a short object's end left it untouched. [cloud-verify-20261208](../cloud-jobs/results/cloud-verify-20261208.md)
- [x] Draft/Low export is H.264 Baseline (run 47245324580): ffprobe profile=Baseline 720x1280 on a Note 9 export.

## 12-09: STU-1e mesh warp is shown to users (stu4-phonecheck, source check)

- [x] Yes. Bend (the mesh warp, `transform/MeshBendSeam`) is offered on pictures, text and sprites: their transform hosts call
  `setBendAvailable(true)` (`FaditorEditorActivity` ~30017 picture, ~30166 text, ~30268 sprite), so the selection's top-right
  Bend switch (`TransformOverlayView.bendPillVisible`, default on; only Joy Brush turns it off) and the long-press ring's
  Bend slot are live. Picture-in-picture, the spine and visualizers say `setBendAvailable(false)` on purpose (no warped
  render path in both surfaces yet; that is STU-G6 in the post-launch list). Joybot tip `studio_bend` and help topic
  `puppet` describe it. Nothing hidden, so no code change.

- 2026-12-09 STU-1q: the transform box Done and Bend pills are screen-reader buttons (TransformPillsAccess; Bend reports on/off). Cloud emulator run 48447099290: found, off, on after a tap. Owed after the rush: a TalkBack pass on a real phone.
- 2026-12-09 SHELL-20 follow-up: the pill percent and the lobby hairline read export progress as the float it is (LiveJobsTest).
- 2026-12-19 STU-1r (owner bug: "not responding" on opening a 1.8 GB, 54-minute raw recording). Cause: `createMediaSource`
  scanned every fragment on the main thread, three times per open (15 s on his SD card), and closing the dialog killed the
  background copy that would have cured it. Now the player's loading thread asks `FragmentedMp4IndexCache` (memory + cache
  folder, keyed by path, size and time); the copy belongs to the app (`FragmentedMp4Remuxer.remuxLater`), runs once per
  recording, starts over on the next open when killed, and a cut-short one is refused. Tests: `run-fmp4open.sh` (20 pass; old
  classes fail 9 of the first 12), emulator `fmp4_long_open` (old build 50556352151 fails, fixed 50557293547 passes). The
  emulator has no FFmpeg library, so the real copy is proven only by the queued device entry `10-stu4-fmp4-long-open`.
- 2026-12-22 STU-1s (found by code reading): Extract audio made the sound as `new AudioClip(file, length)` and nothing
  else, so it played from 0:00, the whole source, at 1x, while its clip was muted. Now `ExtractedSound.make` copies the
  clip's place (read when the work finishes), trim, speed, level before muting, volume curve with its fades, pan and pan
  curve; a clip deleted meanwhile gets no sound. Not carried: loops.
  Test `run-extractsound.sh` (old making: 12 of 14 fail). Landed with the Studio suite 406/406.
- 2026-12-22 STU-1s cut-out silences: my first note said a sound extracted from a clip with silences cut out runs long.
  Wrong: `CutJumps` skips a clip's cut spans on every lane at once, so the sound never played them. It now also carries
  the clip's cuts (`ExtractedSound`), so they stay out if the sound is moved off its clip later. `run-extractsound.sh`
  18/18 (the cuts from the sound alone equal the clip's; it plays the clip's second at every moment; old making fails 16).
  By hand on the emulator (51053797017, `extract_audio_hand.sh`): Extract audio tapped on a trimmed second clip (4-12 s)
  and on a 2x one with a cut: the sound starts with the clip, plays its trimmed part at its speed, carries the cut, the
  clip is muted, and one Undo takes the sound away and unmutes it. The picture shows the sound under its clip with the
  cut in the same place. Note 9 run queued (`1305-stu1s-xaud-any`).
- 2026-12-22 STU-1r proven on the Note 9 (`10-stu4-fmp4-long-open`, 1.1 GB, 34 minutes): one scan off the main thread,
  kept list on reopen, a killed copy leaves nothing under the finished name, the copy finishes with the editor closed
  and the next open uses it. Its one FAIL ("no timeline") was a crash-report card left from an earlier run covering the
  timeline; the pictures show the project open at 34:24. A dead 194 MB `.part` waits for the next sweep (>10 min).
- 2026-12-22 STU-1ta, the first Undo of a title. Two things meet there. (1) The drawer drew all 40 look pictures and went on after it
  closed; fixed (`LookQuiet`, only what is in view). (2) With a title in the project `FxLivePreviewController` takes the film for true
  layer order; when the last title goes it hands the film back, and Redo takes it again. On the Note 9 the paused film slips one frame
  at each move. Re-seeking after the move looked right on the emulator but did nothing on the phone (queue 1296c): out again. The
  emulator never shows the slip, so judge it on a phone. Next: leave the film where it is (`claude/studio-surface-1222`).
- 2026-12-22 STU-1ta, the stall at the first Undo is found and fixed. Undo asked `StudioMirror` whether a file had moved, and that
  waited for the lock held through the whole copy into the folder, which starts 4 s after a save. The same wait sat in `JoyFolder`
  (one lock for every call) and in the Library's edited marks. Now a copy holds only the name of the file it writes.
  Note 9, 1.5 GB file: nine presses (Undo, Redo, Play, a drawer, Leave) during the 16 s copy, longest pause 0.18 s (001-stu-undo-copy-r2-note9). Before, one Undo stood 1.6 s behind the copy (12981).
  Check again with `HeldCopyProbe` (debug builds): it times every folder call the screens make, with a copy held open and without.
- 2026-12-23 STU-1ta: Undo and Redo keep the paused frame. The live preview moved the player to a new surface each time the last title
  went or came back; it now stays (`FxLivePreviewController.sync`). Left: the first title added. Found beside it: STU-1te, the wrong
  frame after Home and back, on the old build too.
- 2026-12-23 STU-1te, STU-1ta closed. A player made again after Home opens AT the place it was left, with its speed, and a paused film is
  drawn again by an exact seek after every change of surface. That seek steps 1 ms aside first: Media3 returns without drawing when it is
  already at that millisecond. The emulator passed without the step and the Note 9 did not, so check such things on the phone.
- 2026-12-23 JF-gone closed: `FolderIndex.findThere` looks before it believes the index. 
- 2026-12-23 STU-1tl: the index of a fragmented film guessed 2 s for a piece that names its frames' length once, and `correctDurationFromPlayer` trimmed the clip to it. Fixed in the index; kept indexes are made again (FM42).
- 2026-12-23 STU-1tl, projects already cut: the index also keeps the length the old one gave (FM43), so a clip whose saved source length is exactly that was cut by the fault. Asked at opening in a pop-up (a passing line was missed in the first walk).
- 2026-12-23 STU-1, real people's projects (300 clips / an hour, five phones' formats, media moved or deleted, old samples v7 to v13, a stopped save): the first part landed as 74b43d8cad, the 4K export rule as afa6b608e2, Play after a refused film with this note. A phone's video chip has room for a few films only. An error leaves Media3's player idle, and an idle player takes Play and seeks and does nothing: ask again (`ChipRetry`), and let waiting work give its place up (`VideoChip.want/wanted`). A test that hopes for the refusal proves nothing: the old build passed a 300-clip walk on the Note 9 by luck. `StudioChipFullTest` fills the chip with readers first.
- 2026-12-23 left open: STU-1tm. In a film with transitions, playback stops at a missing clip with the Missing card. A full hour's export was not measured on a phone.
- 2026-12-23 STU-1tm closed, and it was in exported films too: Media3 stopped reading a clip at the first frame past its end, but a film with B-frames stores up to four frames from before the cut after that one. `tools/cloud/media3-fadcam.patch` reads on, decodes the ones past the end and never shows them (`C.BUFFER_FLAG_PAST_CLIP_END`). Note 9 `1442-stu-cliplast-note9`: before, 7 of 9 pauses near a cut show an earlier picture and a film with one cut comes out with 87 to 90 of its 90 frames; after, all 9 and 90 of 90 each time. The emulator's own decoder drops 4 frames of an uncut film, so only a phone can judge the frame count.
- 2026-12-23 exports that are interrupted: `ExportCarryOn` keeps the list of exports asked for, and the service starts again after its process died (twice at most, then a notice that opens the project). `ExportSpace` asks for the room that is still needed and names a full phone. Walks: `export_killed`, `export_killed_thrice`, `export_fills_up`, `export_busy_phone` (phone33). Traps: `run-as` may not send signal 9, only 15, so a kill that did nothing passed as "carries on"; Android's own storage warning passed as ours; the emulator build has no FFmpeg, so a film made in parts gets no further than the join there.
- 2026-12-23 Note 9 `1440-stu-exptime-sizes-note9`, 40 s in two pieces, twice each: 4K 36 and 39 s, 4K made 1080p 21 and 23 s, 1080p 14 and 15 s.
- 2026-12-23 the motion workflow's `order` cases build for the emulator's own processor: the ARM translation crashed in the first case, so the 27 cases checked nothing. Now 22 pass, 1 needs an arm64 phone, 4 fail (STU-1tn, STU-1to, STU-1tp).
- 2026-12-23 left open: STU-1tn to STU-1tq. A film under 12 minutes is made in one go, so after its process dies it starts from the beginning.
- 2026-12-24 STU-1tn closed. Two faults: the live preview kept captions past the clip's trim (landed in 629524350), and `GlCaptionEffect` handed its Canvas pictures over as if their colour were not yet multiplied by their alpha (the fault STU-1g fixed for text). `order` now compares the words alone: 26.5% off before, 4.4% after.
- 2026-12-24 STU-1to closed: SwiftShader's own GL draws a TextLab look wrong; on ANGLE and on the Note 9 preview and film are the same. STU-1tp (lyrics) matched on the Note 9 too, but the emulator is unsteady about it: 1449b looks again.
- 2026-12-24 STU-1tc closed: `FaditorEditorActivity.startActivityForResult` answers a missing picker with a word and a cancelled result, for every place in Studio that asks for one.
- 2026-12-24 Note 9 `1447`: a 15 minute film whose process is ended after its first part finishes by itself, 900.000 s long, 279 s (217 s unbroken). STU-1tq keeps the hour and the export behind another app.
- 2026-12-24 double-tap on a tape: `LayerGestureController` and the transcript timed the pair by when the app handled each lift, so the work of the first tap (picking, rebuilding the tool row) ate the 320 ms. They go by the event's own time now, as film clips, sprites and captions already did. Emulator `twotaps`: app busy 600 ms between two taps 150 ms apart: drawer closed before, open after; taps 700 ms apart stay two taps. Suite check `doubletapclock`. Studio suite 438/0.
- 2026-12-24 10:55 **After the restart (stu4-phonecheck).**
  - Done, landed: AUD-first, AUD-slow, STU-1tc, STU-1tn, STU-1to (a00cc6fb08), double-taps on a busy phone (6608c2e866).
  - Half done, STU-1tp: the Note 9 matched all seven previews (1449b), but its pictures show Lyric Flight's streaks in the preview and hardly any in the film. The look drawn alone (cloud run 51614306016) has them at every width from 640 to 1920 and loses them at 320: the test's film was 320 x 180. So it looks like the test, not the app; not yet proven on a film. The test now makes a 1280 x 720 film and counts the streaks: branch `claude/stu-lyric-size`, code 6e494d0156, its Note 9 entry one commit later. Nothing landed.
  - Cloud runs to read: 51618337634 (`lyricseek` on 6e494d0156), 51618530369 (phone and test build of the same commit, `defaultDebugTest`).
  - Next: (1) `lyricseek` green, look at its pictures. (2) Fetch 51618530369, copy both APKs to `C:\Temp\phone-queue\apk\1449c-stu-lyrics-note9`, then copy `tools/phone-queue/entries/stu-lyrics-note9.ps1` to pending as `1449c-stu-lyrics-note9.ps1`. (3) Both green: land the branch, close STU-1tp. If the streaks are still missing, it is the app: look at `VisLookGlEffect` and the size the export asks for.
  - STU-1tq: 1490, 1491 (the hour) and 1492 (15 minutes behind Home, the screen on) are still queued. Read `results\<name>\result.txt`, put the times in STATE `studio.export-carries-on` and here, close the row.
  - Worktree `C:\Temp\jc-fmp4`. Then clean up: this session's queue APKs (1447, 1448b, 1449, 1449b, 1490 to 1492), old folders in `C:\Temp\jc-open\build\o1`.
- 2026-12-24 afternoon (stu4-phonecheck). The 10:55 note's guess about STU-1tp was wrong: it was the app, not the test's film.
  - **Paused picture:** with no film, or past its end, nothing told the layers the playhead had moved. `updateCurrentTimeDisplay` / `goPastFilm` do now, and a small picture is asked for its exact frame once as it pauses. Emulator `pausedpicture`, 12 steps; the emulator takes up to 3 s to reach one exact frame, so the test waits for it.
  - **Lyric looks:** particles are numbered by their absolute tick, every tick of a jump hears the song at its own moment (`SoundPast`), and a look drawn before the sound copy was ready is drawn again (`StudioVis.soundReady`). Emulator `lyricseek`.
  - **Marks stepper:** hides while a drawer lies where it is (`marksChipCoversADrawer`), emulator `markschip`; its arrows ask for the text form (U+FE0E), as do the Push transition's tile and Sprite Lab's play.
  - **Double-tap on a sound tape:** 61 traced pairs, 40 of them the step that missed once (`StudioSoundLooksTest`), all opened. The test's lifts were 157 to 222 ms apart, not the 130 it asks for, so a longer stall of the emulator past 320 ms is the likely reason for the one miss; not proven, no fault found in the app.
  - Note 9 1449d, 1449e and 1505 pass, pictures looked at: STU-1tp closed 12-24. STU-1tq closed 12-24 (1492; 1491 only tidied up after 1490, it exports nothing).
  - Landed 12-24 17:10 (code b14cd94267, Studio suite 442/0). Note 9 `1490`: an hour in 984 s, 10 parts made in one go. The check itself then stalled copying 3.85 GB to the PC; the film's index ends exactly at its size on the phone, so it is whole. 1491 only tidies up now.
  - Words hunt, 12-24: captions in the preview against the film (`StudioCaptionsTest`, emulator key `captions`). Three drawers must agree: `CaptionOverlayView`, `CaptionTextureCache`, `CaptionExportRenderer`; all take their paint from `CaptionPaint`. A caption view keeps the whole transcript and the trim and cuts by itself: do not hand it a windowed copy. The 1490 entry's ten silent minutes were its copy of 3.85 GB to the PC; the app had finished and stopped its service.
  - STU-newpic, 12-24: Start new project takes photos too (`NewProjectFlow`), proof `StudioNewFromPictureTest`. Closed.
  - STU-shortanim, 12-25: a short animation arrives as a film of three seconds or more and does not go black as Studio opens, proof `StudioShortAnimTest`. Closed.
  - P110 (cut a person out of a photo) landed 12-29; its phone check is row P110-phone.
  - Preview against film, landed 12-30: STU-stillwhite, STU-pip2 and STU-pipmask closed, and everything else that differed fixed on the way. The check is `every-<method>` in `stu7-motion-emulator.yml` (`StudioEveryEffectTest`): run the method for whatever you change.
  - Looks hunt, 12-24: looks are one picture at any size (`uLookPx`, `Bloom.weights`), resized and softened layers too, proof `VisLookSizeTest` and `StudioManyLooksTest` with one 3% limit for all. Never filmed on the emulator (its encoder waits 1 s for a frame): Tunnel Ticker, Smoke Words, Firework Words, Mandala.
