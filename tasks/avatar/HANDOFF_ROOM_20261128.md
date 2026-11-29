# Avatar Studio room (slice 1): handoff, 2026-11-28

From the slice 1 room session (Claude Sonnet 5.5) to a successor. Read `tasks/avatar/PARITY.md` (the gap list, status column),
`tasks/avatar/CHANNEL.md` (Landings, newest first: what was proven and what was not), `tasks/avatar/PROGRESS.md`,
`tasks/audits/claude/AVA_X6_20261128.md` (the audit, status column kept by the spec session).

## State
- Everything finished is on `joy-creator`. Nothing is committed-but-unpushed. My worktree branch `claude/priceless-yalow-249f46` equals
  `joy-creator` at the handoff commit.
- Last verified: cloud build green and the Studio harness 110/110 (incl. english-lint) on the tree before the walking-replay test; the
  emulator suites below passed on their last runs (see CHANNEL).

## Still open: PARITY.md rows (⬜ = not started, 🟡 = partly)
- ⬜ 2 eyelids (needs `AL.addLids`: lid pictures are drawn by code, `al-autorig.js` 218-260, `lidPicture`); 6 head angles pad / Move the dots /
  Mirror; 7 limb drawings (numbered, arrows, Resting pose, Flip elbow); 8 limb actions (Copy arm, Move the whole limb, hand/foot carry);
  9 Arrange part and body (Half and half, Comes in front from); 10 limb bending (Motion: elbow/hose, Stretch, Wobble, Bend to reach...);
  11 limb walking (Walker supports it, no UI); 12 Showing now strip; 14 Colour sets (`al-tone.js`; shader and Inputs support them, no UI);
  18 masks; 19 carried by / its looks; 21 round shape per layer; 23 Fit readout and sliders; 24 labelled body map + path tabs (also the
  tablet rail's map); 25 stance row with pictures and the A new stance sheet; 26 named pins; 28/29 stage buttons (Hold this pose, Onion skin);
  33 body's own angles; 36 More to turn pads and Turn right round; 38 take strip words.
- 🟡 1 eyes (Hold the blink, Centre the blink owed); 3 mouth (Same on every angle done; Squash/hinge/swap/Try: talk done); 15 Walking/Floating
  label; 16 shapes (reshape done, named shapes and Handles in Perform owed); 20 Stream; 22 What is this? and Pin it again; 35 Show-off loop and
  voice meter; 39 menu: Create new avatar card, open now / unsaved / built in labels; 40 menu: Add pictures into the open character, One long card toggle.
- Tablet: the body map in the rail, two-column card sections (the 320 dp slider cap is done).
- Sheet cutter: the pilot's real body placement (sockets) is not ported; parts land in Extras.

## Still open: audit items of mine (report AVA_X6_20261128.md)
- P14 (Hold to talk and the brows: unclear against the pilot, check al-inputs.js `held.face`), P17 (the phone never makes a take's voice;
  `TakeVoice`/`Wav` exist and are tested, nothing records mic audio with a pass), B11 (Try: talk slider keeps its value: left as the pilot has it).
- Labels and colours lists in the report: the face session now owns the room's look (icons, radii, sizes, palette, Perform layout); leave
  visual styling to it and claim-check CHANNEL.md first.
- Fixed and landed (do not redo): R1-R7, R10-R13, R15, P1-P3, P7-P9, P11, P12, B1-B7, B9, B10, B12, B13.

## Tests and tricks
- JVM (fast, local, pure Java): `bash tools/jvm-harness/run-avatar-<name>.sh` for take, stick, walk, stack, reshape, whole, sheet, jobs, ledger,
  signalmap, voice, psd, edit, stances, marks, format; all are in `run-studio-all.sh`. Rule: every check is shown to FAIL on a planted fault
  first (copy the file, break the line, run, restore).
- Cloud: `powershell -File tools/cloud-build.ps1 start <branch>` then `wait`; `test <branch> studio` for the JVM suite (english-lint is in it:
  new user-visible English must go in `res/values/strings_avatar_room.xml`, not in `setText("...")`).
- Emulator, ONE RUN AT A TIME (they queue and a run can wait 30+ minutes; the workflow has a 35-minute limit):
  `avatar-emu <branch> AvatarCardsTest none` opens and photographs every card (pictures/cards/*.png): the way to FINISH the room is to add each new
  card to that test and READ its picture (a card you have not seen is not done). Others: AvatarSaveTest (real Joy Creator folder), AvatarVoiceTest,
  AvatarWalkTakeTest, AvatarRoomSmokeTest (`room`), tablet: `... room none pixel_tablet:landscape`. A planted fault uses `-e fault rest`
  (tests read `Emu.fault()`); apply it where the data exists, not before (the voice test's first fault ran too early and changed nothing).
- If the wait command dies on a network blip: `cloud-build.ps1 wait <runId>` then `fetch <runId>` gets the pictures.

## Traps
- The shell collapses double backslashes and breaks on apostrophes in heredocs: write Python edit scripts with the Write tool, use `\uXXXX`
  carefully; a Python `open(p,'w')` that then fails to encode TRUNCATES the file (restore with `git checkout`). Read/write with `newline=''`.
- `git pull --rebase` mid-conflict leaves HEAD detached: check `git status` before pushing; conflicts are almost always `run-studio-all.sh`
  (keep both sides' suite names) and `tasks/avatar/CHANNEL.md` (keep both entries).
- Other sessions edit the same room files (face session: Inputs hooks, PerformPanel, SignalMap; scenes session: AvatarRoomActivity/StageView hooks;
  spec session: TakeRecorder, solver). Small commits, rebase often, read CHANNEL claims first.
- `RoomEdit` now snapshots every top-level key but `pictures`; a step that changes nothing is no step; steps must be ONE undo press (use `setMany`).
- Saves: one at a time through `file/SaveLedger` and `adopt()` (flushes the old character); never set `characterPath` directly.
- Owner rules: no hide lines or off switches (11-28 ruling); ON = solid cyan cut-out; tick box for on/off; hover label on every control; phone-first.

## Update 11-28 night (room session, second pass)
Landed on `joy-creator`: row 1 Hold the blink; rows 15 (Walk/Float settings label), 23 (readout, sliders still owed), 38 (take strip lane bars and "writing:"); audit P14 (Hold to talk owns the brows); P17 (the Mic's sound in a recording pass is kept as `take.voice`, `{rate, n, wav}` inline data URL, over the old voice, undone with Take back; `perform/VoiceCapture`, `perform/TakeVoiceFile.read` for anyone who plays it). Proof: JVM checks that failed on planted faults first (`run-avatar-take.sh` 34, `run-avatar-voice.sh`), cloud APK and Studio suite 111/0; the `room` emulator run passed on an earlier push. NOT proven: rows 15, 23, 38 and the Mic wiring have not been seen on an emulator screen or a phone; P17 has no instrumented test, a voice FILE is not kept, a scene take keeps no voice, and the room does not play the voice back. Next rows: 1 (Centre the blink), 22 (What is this? / Pin it again), 39/40 (the menu words), 28 (Hold this pose: split into hold the pose in the solver, Set up with it held, the Held pose chip to let go), 29, 23's sliders; owed: screenshots of the readout, lane bars and Walk/Float label in Perform after the look session's merge, into `tasks/screens/AVA-LOOK_20261128/`, from the next emulator run. Tell the scenes session where the voice lives (`take.voice`) when it asks.

P17 finished (11-29): the room plays `take.voice` with its take (`perform/VoiceSync` decides each frame, `perform/TakeVoicePlayer` holds one static AudioTrack; play starts from the clock, stop or scrub is silent, the loop and a drift over 0.2 s restart it, silent while recording; a scene's take is not played). Proof: `run-avatar-voice.sh` (the drift check failed on a planted fault first), cloud Studio suite 112/0, emulator `AvatarTakeVoiceTest` PASSED (sounding, 0.97 s then 1.37 s of a 1.9 s take) and FAILED with `-e fault rest` (nothing sounds). Not proven: a real phone's speaker, a voice FILE as a take's voice, a scene's voice.

Update 11-29: landed row 23's Size and Turn sliders and row 39's card captions (open now / open, not saved / built in). `AvatarFitMenuTest` drags the Size slider (1.0 to 2.67 on the emulator; with `-e fault rest` it stays 1.0 and the test fails) and reads the Pip card's caption; pictures in `tasks/screens/AVA-LOOK_20261128/` (AFTER_arrange-size-slider, AFTER_menu-card-captions). The readout, lane bars and Walk/Float label (rows 15, 23, 38) are still NOT photographed. Left out as too big to do properly: row 1 Centre the blink (needs the blink drawing's offset at this angle), row 22 What is this? / Pin it again (the phone has no role-applying step; the pin wizard only makes a new character), row 40 Add pictures / One long card, row 23 Mirror, row 28 (split as in the earlier paragraph).

Update 11-29 (late): row 1 Centre the blink landed (`file/BlinkCentre`, the Eyes card chip appears when a blink drawing at this angle sits well to one side of its eye; `AvatarBlinkShotsTest` pushes 13 eyes' blinks 80 px aside, 84 px off before and 0 after the tap; with `-e fault rest` it stays 84 and fails). The same run photographed the size readout, the take strip's lane bars and the Walk settings chip: `tasks/screens/AVA-LOOK_20261128/AFTER_*` (blink, readout and sliders, lane bars). Noted by eye: while recording, the "writing: ..." line overlaps the top lane bar of the strip (look session's call). Not built: row 23's Mirror (the pilot's meaning is unclear), rows 22, 40, 28 as above.
